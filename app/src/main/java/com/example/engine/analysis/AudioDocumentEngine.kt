package com.example.engine.analysis

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.data.db.ConfidenceTier
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaKind
import com.example.data.db.MediaTagEntity
import com.example.data.db.SourceAlbum
import com.example.data.db.TagCategory
import com.example.data.db.TagOrigin

class AudioDocumentEngine(private val context: Context) {

    fun analyzeAudio(item: MediaItemEntity): Pair<MediaItemEntity, List<MediaTagEntity>> {
        val tags = mutableListOf<MediaTagEntity>()
        var duration = item.durationMs
        var bitrate = item.bitrate
        var corrupted = item.sizeBytes <= 0L

        if (duration <= 0L && item.sizeBytes > 0L) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(item.contentUri))
                duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toIntOrNull() ?: 0
            } catch (_: Exception) {
                corrupted = true
            } finally {
                runCatching { retriever.release() }
            }
        }

        val albumLabel = SourceAlbum.entries.firstOrNull { it.name == item.sourceAlbum }?.displayName ?: "Audio"
        tags += MediaTagEntity(
            mediaId = item.mediaId,
            tag = albumLabel,
            category = TagCategory.CONTENT.name,
            confidence = 0.90f,
            confidenceTier = ConfidenceTier.HIGH.name,
            origin = TagOrigin.RULE_ENGINE.name
        )
        if (duration >= 15L * 60L * 1000L) {
            tags += MediaTagEntity(item.mediaId, "Long Audio", TagCategory.TECHNICAL.name, 0.95f, ConfidenceTier.HIGH.name, TagOrigin.RULE_ENGINE.name)
        }

        return item.copy(
            durationMs = duration,
            bitrate = bitrate,
            isCorrupted = corrupted,
            isAnalyzed = true,
            lastAnalyzedAt = System.currentTimeMillis()
        ) to tags
    }

    fun analyzeDocument(item: MediaItemEntity): Pair<MediaItemEntity, List<MediaTagEntity>> {
        val tags = mutableListOf<MediaTagEntity>()
        val name = item.displayName.lowercase()
        val readable = runCatching {
            context.contentResolver.openInputStream(Uri.parse(item.contentUri))?.use { stream ->
                val buf = ByteArray(16)
                stream.read(buf) > 0
            } ?: false
        }.getOrDefault(false)

        val corrupted = item.sizeBytes <= 0L || !readable
        val albumLabel = SourceAlbum.entries.firstOrNull { it.name == item.sourceAlbum }?.displayName ?: "Document"
        tags += MediaTagEntity(
            mediaId = item.mediaId,
            tag = albumLabel,
            category = TagCategory.DOCUMENTS.name,
            confidence = 0.94f,
            confidenceTier = ConfidenceTier.HIGH.name,
            origin = TagOrigin.RULE_ENGINE.name
        )

        when {
            "receipt" in name -> tags += docTag(item.mediaId, "Receipts")
            "bill" in name || "invoice" in name -> tags += docTag(item.mediaId, "Bills")
            "cert" in name -> tags += docTag(item.mediaId, "Certificates")
            "note" in name -> tags += docTag(item.mediaId, "Notes")
            name.endsWith(".apk") -> tags += docTag(item.mediaId, "Installer APK")
        }

        return item.copy(
            isCorrupted = corrupted,
            isAnalyzed = true,
            needsReview = corrupted,
            lastAnalyzedAt = System.currentTimeMillis()
        ) to tags
    }

    private fun docTag(id: String, tag: String) =
        MediaTagEntity(id, tag, TagCategory.DOCUMENTS.name, 0.86f, ConfidenceTier.HIGH.name, TagOrigin.RULE_ENGINE.name)

    fun isAudioOrDoc(kind: String): Boolean =
        kind == MediaKind.AUDIO.name || kind == MediaKind.DOCUMENT.name
}
