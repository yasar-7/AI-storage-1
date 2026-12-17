package com.example.engine.search

import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaKind
import com.example.data.db.SonicDatabase
import com.example.data.db.SourceAlbum
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ParsedSearchCriteria(
    val rawQuery: String,
    val kindFilter: MediaKind? = null,
    val sourceHints: Set<String> = emptySet(),
    val tagHints: Set<String> = emptySet(),
    val minSizeBytes: Long? = null,
    val afterDateSec: Long? = null,
    val onlyDuplicates: Boolean = false,
    val onlyEdited: Boolean = false,
    val resolutionHint: String? = null,
    val freeTextTerms: List<String> = emptyList()
)

enum class TimelineGranularity(val label: String) {
    DAY("Day"),
    MONTH("Month"),
    YEAR("Year")
}

data class TimelineBucket(
    val key: String,
    val items: List<MediaItemEntity>,
    val totalBytes: Long
)

class SmartSearchEngine(private val db: SonicDatabase) {

    fun parseNaturalQuery(raw: String, nowSec: Long = System.currentTimeMillis() / 1000L): ParsedSearchCriteria =
        Companion.parseNaturalQuery(raw, nowSec)

    companion object {
        fun parseNaturalQuery(raw: String, nowSec: Long = System.currentTimeMillis() / 1000L): ParsedSearchCriteria {
            val q = raw.trim().lowercase()
            if (q.isBlank()) return ParsedSearchCriteria(raw)

            val kind = when {
                "video" in q || "videos" in q || "movie" in q || "movies" in q || "clip" in q -> MediaKind.VIDEO
                "photo" in q || "photos" in q || "image" in q || "images" in q || "picture" in q || "selfie" in q || "screenshot" in q -> MediaKind.PHOTO
                "audio" in q || "song" in q || "songs" in q || "voice" in q || "music" in q -> MediaKind.AUDIO
                "doc" in q || "pdf" in q || "receipt" in q || "bill" in q || "apk" in q -> MediaKind.DOCUMENT
                else -> null
            }

            val sources = mutableSetOf<String>()
            if ("whatsapp" in q) {
                sources += listOf(
                    SourceAlbum.WHATSAPP_IMAGES.name,
                    SourceAlbum.WHATSAPP_SENT_IMAGES.name,
                    SourceAlbum.WHATSAPP_RECEIVED_IMAGES.name,
                    SourceAlbum.WHATSAPP_VIDEOS.name,
                    SourceAlbum.WHATSAPP_SENT_VIDEOS.name,
                    SourceAlbum.WHATSAPP_RECEIVED_VIDEOS.name,
                    SourceAlbum.WHATSAPP_AUDIO.name,
                    SourceAlbum.WHATSAPP_VOICE_NOTES.name,
                    SourceAlbum.WHATSAPP_DOCUMENTS.name,
                    SourceAlbum.WHATSAPP_EDITED.name,
                    SourceAlbum.WHATSAPP_GIFS.name,
                    SourceAlbum.WHATSAPP_STICKERS.name
                )
            }
            if ("camera" in q) {
                sources += listOf(SourceAlbum.CAMERA_PHOTOS.name, SourceAlbum.CAMERA_VIDEOS.name)
            }
            if ("screenshot" in q) {
                sources += SourceAlbum.SCREENSHOTS.name
            }
            if ("screen recording" in q || "screenrecord" in q) {
                sources += SourceAlbum.SCREEN_RECORDINGS.name
            }
            if ("download" in q) {
                sources += listOf(
                    SourceAlbum.DOWNLOADED_IMAGES.name,
                    SourceAlbum.DOWNLOADED_VIDEOS.name,
                    SourceAlbum.DOWNLOADED_SONGS.name
                )
            }

            val tags = mutableSetOf<String>()
            val knownTagWords = listOf(
                "dog", "dogs", "cat", "cats", "bird", "birds", "pet", "pets",
                "college", "office", "home", "beach", "mountain", "road", "nature", "travel",
                "selfie", "portrait", "group", "crowd", "person",
                "receipt", "receipts", "bill", "bills", "certificate", "id card", "note", "notes",
                "car", "cars", "bike", "bikes", "food", "electronics", "clothes", "furniture",
                "gaming", "sports", "cooking", "driving", "dancing", "exercise", "blurry", "meme", "wallpaper"
            )
            knownTagWords.forEach { w ->
                if (w in q) tags += w.trimEnd('s')
            }

            val minSize = when {
                "large" in q || "big" in q || "huge" in q -> 25L * 1024L * 1024L
                else -> null
            }

            val afterSec = when {
                "today" in q -> nowSec - 86_400L
                "last week" in q || "past week" in q || "this week" in q -> nowSec - 7L * 86_400L
                "last month" in q || "past month" in q || "this month" in q -> nowSec - 30L * 86_400L
                "last year" in q -> nowSec - 365L * 86_400L
                else -> null
            }

            val resHint = when {
                "4k" in q -> "4K"
                "1080p" in q || "full hd" in q -> "1080p"
                "720p" in q -> "720p"
                else -> null
            }

            val stopWords = setOf(
                "show", "find", "me", "all", "from", "the", "my", "photos", "photo", "images", "image",
                "videos", "video", "files", "last", "month", "week", "today", "large", "big", "duplicate",
                "duplicates", "edited", "whatsapp", "camera", "screenshots", "screenshot"
            )
            val freeTerms = q.split(Regex("\\s+"))
                .map { it.trim(',', '.', '?', '!') }
                .filter { it.length >= 2 && it !in stopWords }

            return ParsedSearchCriteria(
                rawQuery = raw,
                kindFilter = kind,
                sourceHints = sources,
                tagHints = tags,
                minSizeBytes = minSize,
                afterDateSec = afterSec,
                onlyDuplicates = "duplicate" in q || "similar" in q,
                onlyEdited = "edited" in q,
                resolutionHint = resHint,
                freeTextTerms = freeTerms
            )
        }
    }

    suspend fun search(rawQuery: String): List<MediaItemEntity> {
        val criteria = parseNaturalQuery(rawQuery)
        val basePool = db.mediaItemDao().getAccessiblePaged(limit = 3000, offset = 0)

        val tagMatchedIds = if (criteria.tagHints.isNotEmpty() || criteria.freeTextTerms.isNotEmpty()) {
            val lookupTerms = (criteria.tagHints + criteria.freeTextTerms).distinct()
            lookupTerms.flatMap { term ->
                db.mediaTagDao().findMediaIdsByTagLike(term)
            }.toSet()
        } else emptySet()

        val duplicateIds = if (criteria.onlyDuplicates) {
            val ids = mutableSetOf<String>()
            db.openHelper.readableDatabase.query("SELECT DISTINCT mediaId FROM duplicate_members").use { c ->
                while (c.moveToNext()) ids.add(c.getString(0))
            }
            ids
        } else emptySet()

        return basePool.filter { item ->
            if (criteria.onlyDuplicates && item.mediaId !in duplicateIds) return@filter false
            if (criteria.kindFilter != null && item.mediaKind != criteria.kindFilter.name) return@filter false
            if (criteria.sourceHints.isNotEmpty()) {
                val effectiveSource = item.userCorrectedSource ?: item.sourceAlbum
                if (effectiveSource !in criteria.sourceHints) return@filter false
            }
            if (criteria.minSizeBytes != null && item.sizeBytes < criteria.minSizeBytes) return@filter false
            if (criteria.afterDateSec != null && item.dateModifiedSec < criteria.afterDateSec) return@filter false
            if (criteria.onlyEdited && !item.isEdited && "EDITED" !in item.sourceAlbum) return@filter false
            if (criteria.resolutionHint != null) {
                val maxDim = maxOf(item.width, item.height)
                val matchesRes = when (criteria.resolutionHint) {
                    "4K" -> maxDim >= 3840
                    "1080p" -> maxDim in 1920..3839
                    "720p" -> maxDim in 1280..1919
                    else -> true
                }
                if (!matchesRes) return@filter false
            }

            if (criteria.tagHints.isNotEmpty()) {
                val inTags = item.mediaId in tagMatchedIds
                val inNameOrPath = criteria.tagHints.any {
                    it in item.displayName.lowercase() || it in item.relativePath.lowercase()
                }
                if (!inTags && !inNameOrPath) return@filter false
            } else if (criteria.freeTextTerms.isNotEmpty()) {
                val matchesTerm = criteria.freeTextTerms.any { term ->
                    term in item.displayName.lowercase() ||
                        term in item.relativePath.lowercase() ||
                        term in item.bucketName.lowercase() ||
                        term in (item.userCorrectedSource ?: item.sourceAlbum).lowercase() ||
                        item.mediaId in tagMatchedIds
                }
                if (!matchesTerm) return@filter false
            }
            true
        }.take(250)
    }

    fun groupByTimeline(
        items: List<MediaItemEntity>,
        granularity: TimelineGranularity
    ): List<TimelineBucket> {
        val pattern = when (granularity) {
            TimelineGranularity.DAY -> "dd MMM yyyy"
            TimelineGranularity.MONTH -> "MMMM yyyy"
            TimelineGranularity.YEAR -> "yyyy"
        }
        val fmt = SimpleDateFormat(pattern, Locale.getDefault())
        return items
            .groupBy { item ->
                val ms = (if (item.dateModifiedSec > 0L) item.dateModifiedSec else item.dateAddedSec) * 1000L
                if (ms <= 0L) "Unknown Date" else fmt.format(Date(ms))
            }
            .map { (key, group) ->
                TimelineBucket(
                    key = key,
                    items = group,
                    totalBytes = group.sumOf { it.sizeBytes }
                )
            }
    }
}
