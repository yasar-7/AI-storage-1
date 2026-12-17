package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.security.SecureKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aiPrefsDataStore by preferencesDataStore(name = "sonic_ai_providers")

enum class AiProviderType(
    val displayName: String,
    val requiresApiKey: Boolean,
    val defaultModel: String,
    val freeTierHint: String
) {
    GEMINI_FIREBASE(
        displayName = "Gemini (Firebase AI Logic)",
        requiresApiKey = false,
        defaultModel = "gemini-4-hydrogen",
        freeTierHint = "App Check attested • no key needed"
    ),
    GROQ(
        displayName = "Groq Cloud",
        requiresApiKey = true,
        defaultModel = "llama-3.1-8b-instant",
        freeTierHint = "Free rate-limited tier with user key"
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        requiresApiKey = true,
        defaultModel = "meta-llama/llama-3.1-8b-instruct:free",
        freeTierHint = "Supports :free community models"
    ),
    CLOUDFLARE_WORKERS_AI(
        displayName = "Cloudflare Workers AI",
        requiresApiKey = true,
        defaultModel = "@cf/meta/llama-3.1-8b-instruct",
        freeTierHint = "10,000 neurons/day free tier"
    ),
    OPENAI_COMPATIBLE(
        displayName = "Custom Compatible API",
        requiresApiKey = true,
        defaultModel = "gpt-4o-mini",
        freeTierHint = "Self-hosted or custom endpoint"
    ),
    LOCAL_OFFLINE(
        displayName = "Offline Local Engine",
        requiresApiKey = false,
        defaultModel = "On-Device SQLite + Smart Tags",
        freeTierHint = "100% offline • zero network usage"
    )
}

data class AiProviderConfigState(
    val activeProvider: AiProviderType = AiProviderType.GEMINI_FIREBASE,
    val freeOnlyMode: Boolean = true,
    val allowMetadataSharing: Boolean = false,
    val cloudflareAccountId: String = "",
    val customBaseUrl: String = "",
    val customModelId: String = "",
    val totalRequests: Int = 0,
    val rateLimitHits: Int = 0,
    val cooldownUntilMs: Long = 0L,
    val lastStatusMessage: String = "Ready"
)

class AiProviderConfigStore(context: Context) {
    private val appContext = context.applicationContext
    val keyStore = SecureKeyStore(appContext)

    private object Keys {
        val ACTIVE_PROVIDER = stringPreferencesKey("active_provider")
        val FREE_ONLY = booleanPreferencesKey("free_only_mode")
        val ALLOW_META_SHARE = booleanPreferencesKey("allow_metadata_sharing")
        val CF_ACCOUNT_ID = stringPreferencesKey("cf_account_id")
        val CUSTOM_BASE_URL = stringPreferencesKey("custom_base_url")
        val CUSTOM_MODEL_ID = stringPreferencesKey("custom_model_id")
        val TOTAL_REQUESTS = intPreferencesKey("total_requests")
        val RATE_LIMIT_HITS = intPreferencesKey("rate_limit_hits")
        val COOLDOWN_UNTIL_MS = longPreferencesKey("cooldown_until_ms")
        val LAST_STATUS = stringPreferencesKey("last_status_message")
    }

    val stateFlow: Flow<AiProviderConfigState> = appContext.aiPrefsDataStore.data.map { prefs ->
        AiProviderConfigState(
            activeProvider = prefs[Keys.ACTIVE_PROVIDER]
                ?.let { runCatching { AiProviderType.valueOf(it) }.getOrNull() }
                ?: AiProviderType.GEMINI_FIREBASE,
            freeOnlyMode = prefs[Keys.FREE_ONLY] ?: true,
            allowMetadataSharing = prefs[Keys.ALLOW_META_SHARE] ?: false,
            cloudflareAccountId = prefs[Keys.CF_ACCOUNT_ID].orEmpty(),
            customBaseUrl = prefs[Keys.CUSTOM_BASE_URL].orEmpty(),
            customModelId = prefs[Keys.CUSTOM_MODEL_ID].orEmpty(),
            totalRequests = prefs[Keys.TOTAL_REQUESTS] ?: 0,
            rateLimitHits = prefs[Keys.RATE_LIMIT_HITS] ?: 0,
            cooldownUntilMs = prefs[Keys.COOLDOWN_UNTIL_MS] ?: 0L,
            lastStatusMessage = prefs[Keys.LAST_STATUS] ?: "Ready"
        )
    }

    suspend fun setProvider(provider: AiProviderType) {
        appContext.aiPrefsDataStore.edit { it[Keys.ACTIVE_PROVIDER] = provider.name }
    }

    suspend fun setFreeOnlyMode(enabled: Boolean) {
        appContext.aiPrefsDataStore.edit { it[Keys.FREE_ONLY] = enabled }
    }

    suspend fun setAllowMetadataSharing(allowed: Boolean) {
        appContext.aiPrefsDataStore.edit { it[Keys.ALLOW_META_SHARE] = allowed }
    }

    suspend fun updateEndpoints(cfAccountId: String, customUrl: String, customModel: String) {
        appContext.aiPrefsDataStore.edit {
            it[Keys.CF_ACCOUNT_ID] = cfAccountId.trim()
            it[Keys.CUSTOM_BASE_URL] = customUrl.trim()
            it[Keys.CUSTOM_MODEL_ID] = customModel.trim()
        }
    }

    suspend fun recordUsage(statusMessage: String, isRateLimited: Boolean = false, cooldownMs: Long = 0L) {
        appContext.aiPrefsDataStore.edit { prefs ->
            prefs[Keys.TOTAL_REQUESTS] = (prefs[Keys.TOTAL_REQUESTS] ?: 0) + 1
            if (isRateLimited) {
                prefs[Keys.RATE_LIMIT_HITS] = (prefs[Keys.RATE_LIMIT_HITS] ?: 0) + 1
                prefs[Keys.COOLDOWN_UNTIL_MS] = System.currentTimeMillis() + cooldownMs
            }
            prefs[Keys.LAST_STATUS] = statusMessage
        }
    }

    fun saveApiKey(provider: AiProviderType, key: String) {
        keyStore.saveSecret("api_key_${provider.name}", key.trim())
    }

    fun getApiKey(provider: AiProviderType): String? = keyStore.readSecret("api_key_${provider.name}")

    fun hasApiKey(provider: AiProviderType): Boolean = keyStore.hasSecret("api_key_${provider.name}")
}
