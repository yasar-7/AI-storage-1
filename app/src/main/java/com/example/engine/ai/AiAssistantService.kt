package com.example.engine.ai

import android.content.Context
import android.util.Log
import com.example.core.device.DeviceResourceMonitor
import com.example.core.device.StorageStatsProvider
import com.example.core.device.formatBytes
import com.example.data.db.SonicDatabase
import com.example.data.preferences.AiProviderConfigState
import com.example.data.preferences.AiProviderConfigStore
import com.example.data.preferences.AiProviderType
import com.example.data.preferences.ThemeSettingsStore
import com.example.engine.search.SmartSearchEngine
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "SonicAiAssistant"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

data class AiAssistantReply(
    val text: String,
    val providerUsed: String,
    val isOfflineFallback: Boolean,
    val matchedMediaCount: Int = 0
)

class AiAssistantService(
    private val context: Context,
    private val db: SonicDatabase,
    private val configStore: AiProviderConfigStore,
    private val settingsStore: ThemeSettingsStore
) {
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private fun createGeminiModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are Sonic Storage Assistant, an accurate, concise Android storage and media " +
                        "intelligence advisor. Never invent file sizes or counts; rely strictly on provided stats " +
                        "or general Android storage guidance."
                )
            }
        )
    }

    private val primaryGeminiModel by lazy {
        createGeminiModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackGeminiModel by lazy {
        createGeminiModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    suspend fun ask(
        userPrompt: String,
        onStreamChunk: (String) -> Unit = {}
    ): AiAssistantReply {
        val config = configStore.stateFlow.first()
        val settings = settingsStore.settingsFlow.first()
        val telemetry = DeviceResourceMonitor(context).snapshot()

        // Always run local SmartSearch first so offline or hybrid answers are grounded
        val localMatches = SmartSearchEngine(db).search(userPrompt)

        if (config.activeProvider == AiProviderType.LOCAL_OFFLINE || !telemetry.isOnline) {
            val offlineText = buildOfflineSummary(userPrompt, localMatches.size)
            configStore.recordUsage("Answered locally (Offline Engine)")
            return AiAssistantReply(offlineText, "Offline Local Engine", true, localMatches.size)
        }

        if (settings.wifiOnlyCloudAi && !telemetry.isWifiConnected) {
            val wifiBlockedText = buildOfflineSummary(
                userPrompt,
                localMatches.size,
                prefixNote = "Wi-Fi-only Cloud AI is enabled and device is on cellular/no Wi-Fi. Answered offline instead:\n\n"
            )
            configStore.recordUsage("Wi-Fi guard active -> Offline fallback")
            return AiAssistantReply(wifiBlockedText, "Offline Fallback (Wi-Fi Guard)", true, localMatches.size)
        }

        val now = System.currentTimeMillis()
        if (config.cooldownUntilMs > now) {
            val remainingSec = ((config.cooldownUntilMs - now) / 1000L).coerceAtLeast(1L)
            val cooldownText = buildOfflineSummary(
                userPrompt,
                localMatches.size,
                prefixNote = "Provider cooldown active (${remainingSec}s remaining after rate-limit). Answered offline:\n\n"
            )
            return AiAssistantReply(cooldownText, "Offline Fallback (Cooldown)", true, localMatches.size)
        }

        val promptWithConsentContext = if (config.allowMetadataSharing) {
            val stats = buildStorageContextBlock(localMatches.size)
            "$userPrompt\n\n[Consented Local Storage Summary]\n$stats"
        } else {
            userPrompt
        }

        return try {
            when (config.activeProvider) {
                AiProviderType.GEMINI_FIREBASE -> {
                    val replyText = callGeminiWithFailover(promptWithConsentContext, onStreamChunk)
                    configStore.recordUsage("Gemini Firebase AI OK")
                    AiAssistantReply(replyText, "Gemini (Firebase AI Logic)", false, localMatches.size)
                }
                AiProviderType.GROQ,
                AiProviderType.OPENROUTER,
                AiProviderType.CLOUDFLARE_WORKERS_AI,
                AiProviderType.OPENAI_COMPATIBLE -> {
                    val text = callOpenAiCompatibleProvider(config, promptWithConsentContext)
                    configStore.recordUsage("${config.activeProvider.displayName} OK")
                    AiAssistantReply(text, config.activeProvider.displayName, false, localMatches.size)
                }
                AiProviderType.LOCAL_OFFLINE -> {
                    val offlineText = buildOfflineSummary(userPrompt, localMatches.size)
                    AiAssistantReply(offlineText, "Offline Local Engine", true, localMatches.size)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cloud AI request failed", e)
            val isRateLimit = isRateLimitError(e)
            configStore.recordUsage(
                statusMessage = "Error: ${e.localizedMessage ?: "Request failed"}",
                isRateLimited = isRateLimit,
                cooldownMs = if (isRateLimit) 60_000L else 0L
            )
            val fallbackText = buildOfflineSummary(
                userPrompt,
                localMatches.size,
                prefixNote = "Cloud AI unavailable (${e.localizedMessage ?: "Error"}). Local offline answer:\n\n"
            )
            AiAssistantReply(fallbackText, "Offline Fallback", true, localMatches.size)
        }
    }

    suspend fun checkProviderConnection(provider: AiProviderType): String = withContext(Dispatchers.IO) {
        val telemetry = DeviceResourceMonitor(context).snapshot()
        if (provider == AiProviderType.LOCAL_OFFLINE) {
            return@withContext "Available • 100% Offline SQLite & Tag Engine"
        }
        if (!telemetry.isOnline) {
            return@withContext "Offline • No internet connection"
        }
        val config = configStore.stateFlow.first()
        if (provider.requiresApiKey && configStore.getApiKey(provider).isNullOrBlank()) {
            return@withContext "Missing API Key • Add key in Provider Settings"
        }
        if (provider == AiProviderType.GEMINI_FIREBASE) {
            return@withContext runCatching {
                val res = withTimeout(12_000L) {
                    fallbackGeminiModel.generateContent("Reply with OK only.")
                }
                if (!res.text.isNullOrBlank()) "Connected • Firebase AI Logic Ready"
                else "Empty response from Gemini"
            }.getOrElse { e ->
                "Unavailable: ${e.localizedMessage ?: "Check App Check / Network"}"
            }
        }
        if (provider == AiProviderType.CLOUDFLARE_WORKERS_AI && config.cloudflareAccountId.isBlank()) {
            return@withContext "Missing Cloudflare Account ID"
        }
        if (provider == AiProviderType.OPENAI_COMPATIBLE && config.customBaseUrl.isBlank()) {
            return@withContext "Missing Custom Endpoint URL"
        }
        return@withContext "Key Configured • Ready to Query"
    }

    private suspend fun callGeminiWithFailover(
        prompt: String,
        onStreamChunk: (String) -> Unit
    ): String {
        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                streamGemini(primaryGeminiModel, prompt, onStreamChunk)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out; failing over to Flash-Lite", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                streamGemini(fallbackGeminiModel, prompt, onStreamChunk)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary Gemini transient error; failing over to Flash-Lite", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                streamGemini(fallbackGeminiModel, prompt, onStreamChunk)
            }
        }
    }

    private suspend fun streamGemini(
        model: GenerativeModel,
        prompt: String,
        onStreamChunk: (String) -> Unit
    ): String {
        val sb = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                sb.append(delta)
                onStreamChunk(sb.toString())
            }
        }
        return sb.toString().ifBlank { throw IllegalStateException("Gemini returned an empty response.") }
    }

    private suspend fun callOpenAiCompatibleProvider(
        config: AiProviderConfigState,
        prompt: String
    ): String = withContext(Dispatchers.IO) {
        val apiKey = configStore.getApiKey(config.activeProvider)
            ?: throw IllegalStateException("No API key saved for ${config.activeProvider.displayName}.")

        val (url, model) = when (config.activeProvider) {
            AiProviderType.GROQ ->
                "https://api.groq.com/openai/v1/chat/completions" to
                    (config.customModelId.ifBlank { AiProviderType.GROQ.defaultModel })
            AiProviderType.OPENROUTER -> {
                val chosen = config.customModelId.ifBlank { AiProviderType.OPENROUTER.defaultModel }
                val safeModel = if (config.freeOnlyMode && !chosen.endsWith(":free")) {
                    AiProviderType.OPENROUTER.defaultModel
                } else chosen
                "https://openrouter.ai/api/v1/chat/completions" to safeModel
            }
            AiProviderType.CLOUDFLARE_WORKERS_AI -> {
                val acct = config.cloudflareAccountId
                if (acct.isBlank()) throw IllegalStateException("Cloudflare Account ID is required.")
                val m = config.customModelId.ifBlank { AiProviderType.CLOUDFLARE_WORKERS_AI.defaultModel }
                "https://api.cloudflare.com/client/v4/accounts/$acct/ai/v1/chat/completions" to m
            }
            AiProviderType.OPENAI_COMPATIBLE -> {
                val base = config.customBaseUrl.trimEnd('/')
                if (base.isBlank()) throw IllegalStateException("Custom Base URL is required.")
                val m = config.customModelId.ifBlank { AiProviderType.OPENAI_COMPATIBLE.defaultModel }
                "$base/chat/completions" to m
            }
            else -> throw IllegalStateException("Unsupported REST provider.")
        }

        val payload = JSONObject().apply {
            put("model", model)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", "You are Sonic Storage Assistant."))
                    put(JSONObject().put("role", "user").put("content", prompt))
                }
            )
            put("temperature", 0.3)
        }

        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val rawBody = resp.body?.string().orEmpty()
            if (resp.code == 429) {
                throw IllegalStateException("HTTP 429 Rate limit reached for ${config.activeProvider.displayName}.")
            }
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: ${rawBody.take(180)}")
            }
            val json = JSONObject(rawBody)
            val choices = json.optJSONArray("choices")
            val content = choices?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            content?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Empty reply from ${config.activeProvider.displayName}.")
        }
    }

    private suspend fun buildStorageContextBlock(matchedCount: Int): String {
        val snap = StorageStatsProvider(context).readSnapshot()
        val kinds = db.mediaItemDao().observeStorageByKind().first()
        val dupSavings = db.duplicateDao().observeTotalPotentialSavings().first()
        val kindSummary = kinds.joinToString(", ") {
            "${it.mediaKind}: ${it.itemCount} files (${formatBytes(it.totalBytes)})"
        }
        return "Device Total: ${formatBytes(snap.primaryTotalBytes)}, Free: ${formatBytes(snap.primaryFreeBytes)}. " +
            "Indexed Categories: ${kindSummary.ifBlank { "None scanned yet" }}. " +
            "Estimated Duplicate Savings: ${formatBytes(dupSavings)}. " +
            "Query local matches: $matchedCount items."
    }

    private suspend fun buildOfflineSummary(
        query: String,
        matchedCount: Int,
        prefixNote: String = ""
    ): String {
        val contextBlock = buildStorageContextBlock(matchedCount)
        return buildString {
            append(prefixNote)
            append("Local Storage Intelligence Summary:\n")
            append("• ").append(contextBlock).append("\n")
            if (matchedCount > 0) {
                append("• Found $matchedCount indexed local item(s) matching \"$query\". Open Explore -> Smart Search to view them.")
            } else {
                append("• No indexed items matched \"$query\" yet. Run a Smart Scan from Vault to index photos, videos, WhatsApp media, and duplicates.")
            }
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || Regex("\\b(?:400|401|403)\\b").containsMatchIn(msg)) return false
            return Regex("\\b(?:429|503|504)\\b").containsMatchIn(msg) ||
                "quota" in msg || "unavailable" in msg || "overloaded" in msg || "rate limit" in msg
        }
        return false
    }

    private fun isRateLimitError(e: Exception): Boolean {
        val msg = e.message.orEmpty().lowercase()
        return e is QuotaExceededException || "429" in msg || "rate limit" in msg || "quota" in msg
    }
}
