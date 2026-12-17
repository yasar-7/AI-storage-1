package com.example.engine.analysis

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.data.db.ConfidenceTier
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaTagEntity
import com.example.data.db.SourceAlbum
import com.example.data.db.TagCategory
import com.example.data.db.TagOrigin
import com.example.data.preferences.ScanPerformanceProfile
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlin.math.max
import kotlin.math.min

data class VideoAnalysisResult(
    val updatedItem: MediaItemEntity,
    val tags: List<MediaTagEntity>
)

class VideoAnalysisEngine(private val context: Context) {
    private var labeler: ImageLabeler? = null

    private fun getOrCreateLabeler(): ImageLabeler {
        return labeler ?: ImageLabeling.getClient(
            ImageLabelerOptions.Builder().setConfidenceThreshold(0.50f).build()
        ).also { labeler = it }
    }

    fun releaseModels() {
        runCatching { labeler?.close() }
        labeler = null
    }

    suspend fun analyzeVideo(
        item: MediaItemEntity,
        profile: ScanPerformanceProfile
    ): VideoAnalysisResult {
        val uri = Uri.parse(item.contentUri)
        val retriever = MediaMetadataRetriever()
        val tags = mutableListOf<MediaTagEntity>()

        var width = item.width
        var height = item.height
        var durationMs = item.durationMs
        var bitrate = item.bitrate
        var fps = item.fps
        var codec = item.codec
        var hasAudio = item.audioChannels > 0
        var keyframePHash: Long? = item.pHash64
        var sampledFrames = false
        var corrupted = false

        try {
            retriever.setDataSource(context, uri)
            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            durationMs = durStr?.toLongOrNull() ?: durationMs

            val wStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val hStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            width = wStr?.toIntOrNull() ?: width
            height = hStr?.toIntOrNull() ?: height

            val brStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
            bitrate = brStr?.toIntOrNull() ?: bitrate

            val fpsStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
            fps = fpsStr?.toFloatOrNull() ?: fps

            codec = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
            hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"

            // Never decode full video into RAM: extract at most 1-2 tiny keyframes sequentially when enabled
            val shouldSampleFrames = profile != ScanPerformanceProfile.LOW_RAM || item.pHash64 == null
            if (shouldSampleFrames && durationMs > 0L) {
                val sampleTimesUs = if (profile == ScanPerformanceProfile.DETAILED && durationMs > 6000L) {
                    listOf(durationMs * 200L, durationMs * 500L, durationMs * 800L)
                } else {
                    listOf(durationMs * 350L)
                }

                for (timeUs in sampleTimesUs) {
                    val frame = runCatching {
                        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }.getOrNull() ?: continue

                    val tiny = shrinkBitmap(frame, profile.maxThumbnailDim)
                    if (tiny !== frame) frame.recycle()

                    try {
                        sampledFrames = true
                        if (keyframePHash == null) {
                            keyframePHash = LowRamBitmapSampler.computeDHash64(tiny)
                        }
                        if (profile.runDetailedVideoKeyframes) {
                            val input = InputImage.fromBitmap(tiny, 0)
                            val labels = runCatching { getOrCreateLabeler().process(input).awaitTask() }
                                .getOrDefault(emptyList())
                            for (lbl in labels.take(4)) {
                                mapVideoLabel(lbl.text)?.let { (sonicTag, category) ->
                                    tags += MediaTagEntity(
                                        mediaId = item.mediaId,
                                        tag = sonicTag,
                                        category = category.name,
                                        confidence = lbl.confidence,
                                        confidenceTier = if (lbl.confidence >= 0.78f) ConfidenceTier.HIGH.name else ConfidenceTier.MEDIUM.name,
                                        origin = TagOrigin.VIDEO_KEYFRAME.name
                                    )
                                }
                            }
                        }
                    } finally {
                        tiny.recycle()
                    }
                }
            }
        } catch (_: Exception) {
            corrupted = item.sizeBytes <= 0L
        } finally {
            runCatching { retriever.release() }
        }

        // Technical tags
        val maxDim = max(width, height)
        val minDim = min(width, height)
        when {
            maxDim >= 3840 || minDim >= 2160 -> tags += techTag(item.mediaId, "4K", 0.98f)
            maxDim >= 1920 || minDim >= 1080 -> tags += techTag(item.mediaId, "1080p", 0.98f)
            maxDim >= 1280 || minDim >= 720 -> tags += techTag(item.mediaId, "720p", 0.98f)
            minDim in 1 until 480 -> tags += techTag(item.mediaId, "Low Resolution", 0.92f)
        }
        if (fps >= 55f) tags += techTag(item.mediaId, "High FPS", 0.92f)
        if (item.sizeBytes >= 100L * 1024L * 1024L) tags += techTag(item.mediaId, "Large File", 0.95f)
        if (item.sourceAlbum == SourceAlbum.SCREEN_RECORDINGS.name) {
            tags += MediaTagEntity(item.mediaId, "Screen Recordings", TagCategory.CONTENT.name, 0.96f, ConfidenceTier.HIGH.name, TagOrigin.RULE_ENGINE.name)
            if ("game" in item.displayName.lowercase() || "pubg" in item.displayName.lowercase() || "bgmi" in item.displayName.lowercase()) {
                tags += MediaTagEntity(item.mediaId, "Gameplay", TagCategory.CONTENT.name, 0.85f, ConfidenceTier.HIGH.name, TagOrigin.RULE_ENGINE.name)
                tags += MediaTagEntity(item.mediaId, "Gaming", TagCategory.ACTIVITIES.name, 0.85f, ConfidenceTier.HIGH.name, TagOrigin.RULE_ENGINE.name)
            }
        }
        if (item.sourceAlbum == SourceAlbum.MOVIES.name || durationMs >= 45L * 60L * 1000L) {
            tags += MediaTagEntity(item.mediaId, "Movies", TagCategory.CONTENT.name, 0.86f, ConfidenceTier.HIGH.name, TagOrigin.RULE_ENGINE.name)
        }
        if ("trim" in item.displayName.lowercase()) {
            tags += techTag(item.mediaId, "Trimmed", 0.82f)
        }
        if (item.sourceAlbum == SourceAlbum.EDITED_VIDEOS.name || item.sourceAlbum == SourceAlbum.WHATSAPP_EDITED.name) {
            tags += techTag(item.mediaId, "Edited", 0.88f)
        }

        val distinctTags = tags.distinctBy { it.tag.lowercase() }
        val updated = item.copy(
            width = width,
            height = height,
            durationMs = durationMs,
            bitrate = bitrate,
            fps = fps,
            codec = codec.ifBlank { item.mimeType },
            audioChannels = if (hasAudio) 2 else 0,
            pHash64 = keyframePHash,
            isCorrupted = corrupted,
            isLowResolution = minDim in 1 until 480,
            isSampledFrameAnalysis = sampledFrames,
            isAnalyzed = true,
            needsReview = distinctTags.isEmpty(),
            lastAnalyzedAt = System.currentTimeMillis()
        )
        return VideoAnalysisResult(updatedItem = updated, tags = distinctTags)
    }

    private fun shrinkBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val m = max(src.width, src.height)
        if (m <= maxDim) return src
        val scale = maxDim.toFloat() / m.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            max(1, (src.width * scale).toInt()),
            max(1, (src.height * scale).toInt()),
            true
        )
    }

    private fun techTag(mediaId: String, label: String, conf: Float) =
        MediaTagEntity(mediaId, label, TagCategory.TECHNICAL.name, conf, ConfidenceTier.HIGH.name, TagOrigin.RULE_ENGINE.name)

    private fun mapVideoLabel(raw: String): Pair<String, TagCategory>? {
        val l = raw.lowercase()
        return when {
            "sport" in l || "ball" in l || "stadium" in l -> "Sports" to TagCategory.ACTIVITIES
            "cook" in l || "kitchen" in l || "food" in l -> "Cooking" to TagCategory.ACTIVITIES
            "car" in l || "vehicle" in l || "road" in l -> "Driving" to TagCategory.ACTIVITIES
            "dance" in l || "stage" in l -> "Dancing" to TagCategory.ACTIVITIES
            "concert" in l || "party" in l -> "Events" to TagCategory.ACTIVITIES
            "gym" in l || "fitness" in l -> "Exercise" to TagCategory.ACTIVITIES
            "person" in l -> "Single Person" to TagCategory.PEOPLE
            "crowd" in l -> "Crowd" to TagCategory.PEOPLE
            else -> PhotoAnalysisEngine.mapMlLabelToSonicTag(raw)
        }
    }
}
