package com.example.engine.analysis

import android.content.Context
import android.net.Uri
import com.example.data.db.DuplicateGroupEntity
import com.example.data.db.DuplicateMatchType
import com.example.data.db.DuplicateMemberEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaKind
import com.example.data.db.SonicDatabase
import java.security.MessageDigest
import kotlin.math.abs

class DuplicateAnalysisEngine(
    private val context: Context,
    private val db: SonicDatabase
) {
    private val mediaDao = db.mediaItemDao()
    private val dupDao = db.duplicateDao()

    suspend fun runAllEngines(): Int {
        var totalGroups = 0
        totalGroups += detectExactDuplicates(MediaKind.PHOTO, DuplicateMatchType.EXACT_PHOTO)
        totalGroups += detectSimilarPhotos()
        totalGroups += detectExactDuplicates(MediaKind.VIDEO, DuplicateMatchType.EXACT_VIDEO)
        totalGroups += detectSimilarVideos()
        totalGroups += detectExactDuplicates(MediaKind.AUDIO, DuplicateMatchType.AUDIO_DUPLICATE)
        totalGroups += detectExactDuplicates(MediaKind.DOCUMENT, DuplicateMatchType.DOCUMENT_DUPLICATE)
        return totalGroups
    }

    suspend fun detectExactDuplicates(
        kind: MediaKind,
        matchType: DuplicateMatchType
    ): Int {
        val candidates = mediaDao.getSizeCollisionCandidates(kind.name)
        if (candidates.size < 2) {
            dupDao.replaceDuplicatesForType(matchType.name, emptyList(), emptyList())
            return 0
        }

        val updatedHashes = mutableListOf<MediaItemEntity>()
        val byHash = mutableMapOf<String, MutableList<MediaItemEntity>>()

        for (item in candidates) {
            val hash = item.sha256Hash ?: computeSha256(Uri.parse(item.contentUri))?.also { computed ->
                updatedHashes += item.copy(sha256Hash = computed)
            }
            if (!hash.isNullOrBlank()) {
                byHash.getOrPut(hash) { mutableListOf() }.add(item.copy(sha256Hash = hash))
            }
        }
        if (updatedHashes.isNotEmpty()) {
            mediaDao.upsertAll(updatedHashes)
        }

        val groups = mutableListOf<DuplicateGroupEntity>()
        val members = mutableListOf<DuplicateMemberEntity>()
        val now = System.currentTimeMillis()

        for ((hash, list) in byHash) {
            if (list.size < 2) continue
            val sorted = list.sortedWith(
                compareBy<MediaItemEntity> { it.isEdited }
                    .thenBy { it.dateAddedSec }
            )
            val totalBytes = sorted.sumOf { it.sizeBytes }
            val keep = sorted.first()
            val savings = (totalBytes - keep.sizeBytes).coerceAtLeast(0L)
            val groupId = "${matchType.name}_${hash.take(16)}"

            groups += DuplicateGroupEntity(
                groupId = groupId,
                matchType = matchType.name,
                confidence = 1.0f,
                reason = "100% identical file bytes (SHA-256 ${hash.take(10)}…) • same size (${sorted.first().sizeBytes} B)",
                totalBytes = totalBytes,
                potentialSavingsBytes = savings,
                itemCount = sorted.size,
                createdAt = now
            )
            sorted.forEachIndexed { idx, item ->
                members += DuplicateMemberEntity(
                    groupId = groupId,
                    mediaId = item.mediaId,
                    isSuggestedKeep = idx == 0,
                    similarityScore = 1.0f
                )
            }
        }

        dupDao.replaceDuplicatesForType(matchType.name, groups, members)
        return groups.size
    }

    suspend fun detectSimilarPhotos(maxHammingDistance: Int = 6): Int {
        val items = mediaDao.getItemsWithPHash(MediaKind.PHOTO.name, limit = 4000)
        if (items.size < 2) {
            dupDao.replaceDuplicatesForType(DuplicateMatchType.SIMILAR_PHOTO.name, emptyList(), emptyList())
            return 0
        }

        val visited = HashSet<String>()
        val groups = mutableListOf<DuplicateGroupEntity>()
        val members = mutableListOf<DuplicateMemberEntity>()
        val now = System.currentTimeMillis()

        for (i in items.indices) {
            val anchor = items[i]
            if (anchor.mediaId in visited) continue
            val anchorHash = anchor.pHash64 ?: continue
            val anchorRatio = aspectRatio(anchor)

            val cluster = mutableListOf(anchor to 1.0f)
            for (j in (i + 1) until items.size) {
                val cand = items[j]
                if (cand.mediaId in visited) continue
                // Skip if exact SHA-256 already matches
                if (anchor.sha256Hash != null && anchor.sha256Hash == cand.sha256Hash) continue
                val candHash = cand.pHash64 ?: continue
                val dist = LowRamBitmapSampler.hammingDistance(anchorHash, candHash)
                if (dist <= maxHammingDistance) {
                    val ratioDiff = abs(anchorRatio - aspectRatio(cand))
                    if (ratioDiff <= 0.45f) {
                        val sim = ((64 - dist) / 64f).coerceIn(0.75f, 0.99f)
                        cluster += cand to sim
                    }
                }
            }

            if (cluster.size >= 2) {
                cluster.forEach { visited.add(it.first.mediaId) }
                val sorted = cluster.sortedByDescending {
                    (it.first.width.toLong() * it.first.height.toLong()) + it.first.qualityScore
                }
                val totalBytes = sorted.sumOf { it.first.sizeBytes }
                val keepBytes = sorted.first().first.sizeBytes
                val avgSim = sorted.map { it.second }.average().toFloat()
                val groupId = "SIMILAR_PHOTO_${anchor.mediaId}"

                val reasonParts = buildList {
                    add("${(avgSim * 100).toInt()}% visual match (64-bit dHash)")
                    val sizesDiffer = sorted.map { it.first.sizeBytes }.distinct().size > 1
                    val dimsDiffer = sorted.map { "${it.first.width}x${it.first.height}" }.distinct().size > 1
                    if (dimsDiffer) add("resized copy")
                    else if (sizesDiffer) add("recompressed copy")
                }.joinToString(" • ")

                groups += DuplicateGroupEntity(
                    groupId = groupId,
                    matchType = DuplicateMatchType.SIMILAR_PHOTO.name,
                    confidence = avgSim,
                    reason = reasonParts,
                    totalBytes = totalBytes,
                    potentialSavingsBytes = (totalBytes - keepBytes).coerceAtLeast(0L),
                    itemCount = sorted.size,
                    createdAt = now
                )
                sorted.forEachIndexed { idx, pair ->
                    members += DuplicateMemberEntity(
                        groupId = groupId,
                        mediaId = pair.first.mediaId,
                        isSuggestedKeep = idx == 0,
                        similarityScore = pair.second
                    )
                }
            }
        }

        dupDao.replaceDuplicatesForType(DuplicateMatchType.SIMILAR_PHOTO.name, groups, members)
        return groups.size
    }

    suspend fun detectSimilarVideos(): Int {
        val videos = mediaDao.getVideoSimilarityCandidates(limit = 2500)
        if (videos.size < 2) {
            dupDao.replaceDuplicatesForType(DuplicateMatchType.SIMILAR_VIDEO.name, emptyList(), emptyList())
            return 0
        }

        val visited = HashSet<String>()
        val groups = mutableListOf<DuplicateGroupEntity>()
        val members = mutableListOf<DuplicateMemberEntity>()
        val now = System.currentTimeMillis()

        for (i in videos.indices) {
            val anchor = videos[i]
            if (anchor.mediaId in visited) continue
            val anchorHash = anchor.pHash64 ?: continue
            val cluster = mutableListOf<Pair<MediaItemEntity, Float>>(anchor to 1.0f)

            for (j in (i + 1) until videos.size) {
                val cand = videos[j]
                if (cand.mediaId in visited) continue
                if (anchor.sha256Hash != null && anchor.sha256Hash == cand.sha256Hash) continue
                val candHash = cand.pHash64 ?: continue
                val durDiff = abs(anchor.durationMs - cand.durationMs)
                val dist = LowRamBitmapSampler.hammingDistance(anchorHash, candHash)
                if (dist <= 8 && (durDiff <= 3000L || durDiff <= (anchor.durationMs * 0.25f).toLong())) {
                    val sim = ((64 - dist) / 64f).coerceIn(0.72f, 0.98f)
                    cluster += cand to sim
                }
            }

            if (cluster.size >= 2) {
                cluster.forEach { visited.add(it.first.mediaId) }
                val sorted = cluster.sortedByDescending { it.first.sizeBytes }
                val totalBytes = sorted.sumOf { it.first.sizeBytes }
                val keep = sorted.first().first
                val avgSim = sorted.map { it.second }.average().toFloat()
                val durSpread = sorted.maxOf { it.first.durationMs } - sorted.minOf { it.first.durationMs }
                val reason = if (durSpread > 2500L) {
                    "Possible trimmed copy • keyframe ${(avgSim * 100).toInt()}% match"
                } else {
                    "Possible re-encoded copy • duration & keyframe ${(avgSim * 100).toInt()}% match"
                }
                val groupId = "SIMILAR_VIDEO_${anchor.mediaId}"

                groups += DuplicateGroupEntity(
                    groupId = groupId,
                    matchType = DuplicateMatchType.SIMILAR_VIDEO.name,
                    confidence = avgSim,
                    reason = reason,
                    totalBytes = totalBytes,
                    potentialSavingsBytes = (totalBytes - keep.sizeBytes).coerceAtLeast(0L),
                    itemCount = sorted.size,
                    createdAt = now
                )
                sorted.forEachIndexed { idx, pair ->
                    members += DuplicateMemberEntity(
                        groupId = groupId,
                        mediaId = pair.first.mediaId,
                        isSuggestedKeep = idx == 0,
                        similarityScore = pair.second
                    )
                }
            }
        }

        dupDao.replaceDuplicatesForType(DuplicateMatchType.SIMILAR_VIDEO.name, groups, members)
        return groups.size
    }

    private fun aspectRatio(item: MediaItemEntity): Float {
        if (item.width <= 0 || item.height <= 0) return 1.0f
        return item.width.toFloat() / item.height.toFloat()
    }

    private fun computeSha256(uri: Uri): String? {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(32 * 1024)
            context.contentResolver.openInputStream(uri)?.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            } ?: return null
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
