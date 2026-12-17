package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.AlbumSummaryRow
import com.example.data.db.ConfidenceTier
import com.example.data.db.DuplicateGroupEntity
import com.example.data.db.FavouriteMediaEntity
import com.example.data.db.KindStorageRow
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaKind
import com.example.data.db.MediaTagEntity
import com.example.data.db.ProtectedMediaEntity
import com.example.data.db.SafFolderEntity
import com.example.data.db.ScanCheckpointEntity
import com.example.data.db.ScanErrorEntity
import com.example.data.db.ScanSessionEntity
import com.example.data.db.SonicDatabase
import com.example.data.db.StorageHistoryEntity
import com.example.data.db.TagCategory
import com.example.data.db.TagOrigin
import com.example.data.db.TagSummaryRow
import com.example.data.db.UserCorrectionEntity
import kotlinx.coroutines.flow.Flow

class MediaVaultRepository(private val db: SonicDatabase) {
    private val mediaDao = db.mediaItemDao()
    private val tagDao = db.mediaTagDao()
    private val dupDao = db.duplicateDao()
    private val faceDao = db.faceGroupDao()
    private val scanDao = db.scanStateDao()
    private val metaDao = db.vaultMetaDao()

    val accessibleCount: Flow<Int> = mediaDao.observeAccessibleCount()
    val needsReviewCount: Flow<Int> = mediaDao.observeNeedsReviewCount()
    val needsReviewItems: Flow<List<MediaItemEntity>> = mediaDao.observeNeedsReviewItems()
    val storageByKind: Flow<List<KindStorageRow>> = mediaDao.observeStorageByKind()
    val topTags: Flow<List<TagSummaryRow>> = tagDao.observeTopTags()
    val totalTagCount: Flow<Int> = tagDao.observeTotalTagCount()
    val duplicateGroups: Flow<List<DuplicateGroupEntity>> = dupDao.observeAllGroups()
    val duplicateSavingsBytes: Flow<Long> = dupDao.observeTotalPotentialSavings()
    val duplicateGroupCount: Flow<Int> = dupDao.observeGroupCount()
    val latestScanSession: Flow<ScanSessionEntity?> = scanDao.observeLatestSession()
    val scanHistory: Flow<List<ScanSessionEntity>> = scanDao.observeSessionHistory()
    val unresolvedErrors: Flow<List<ScanErrorEntity>> = scanDao.observeUnresolvedErrors()
    val favouriteIds: Flow<List<String>> = metaDao.observeFavouriteIds()
    val protectedIds: Flow<List<String>> = metaDao.observeProtectedIds()
    val favouriteMedia: Flow<List<MediaItemEntity>> = metaDao.observeFavouriteMedia()
    val protectedMedia: Flow<List<MediaItemEntity>> = metaDao.observeProtectedMedia()
    val safFolders: Flow<List<SafFolderEntity>> = metaDao.observeSafFolders()
    val storageHistory: Flow<List<StorageHistoryEntity>> = metaDao.observeStorageHistory()
    val faceGroups = faceDao.observeAllGroups()
    val corrections = metaDao.observeCorrections()
    val thumbnailCacheBytes = metaDao.observeThumbnailCacheBytes()

    fun observeAlbums(kind: MediaKind): Flow<List<AlbumSummaryRow>> =
        mediaDao.observeAlbumSummariesByKind(kind.name)

    fun observeWhatsAppAlbums(): Flow<List<AlbumSummaryRow>> =
        mediaDao.observeWhatsAppSummaries()

    fun observeByKind(kind: MediaKind): Flow<List<MediaItemEntity>> =
        mediaDao.observeByKind(kind.name)

    fun observeByAlbum(album: String): Flow<List<MediaItemEntity>> =
        mediaDao.observeByAlbum(album)

    fun observeByTag(tag: String): Flow<List<MediaItemEntity>> =
        tagDao.observeMediaByTag(tag)

    fun observeTagsForMedia(mediaId: String): Flow<List<MediaTagEntity>> =
        tagDao.observeForMedia(mediaId)

    fun observeFaceGroupMedia(groupId: String): Flow<List<MediaItemEntity>> =
        faceDao.observeMediaForFaceGroup(groupId)

    fun observeLargeFiles(): Flow<List<MediaItemEntity>> = mediaDao.observeLargeFiles()
    fun observeCorruptedFiles(): Flow<List<MediaItemEntity>> = mediaDao.observeCorruptedFiles()
    fun observeApks(): Flow<List<MediaItemEntity>> = mediaDao.observeApks()
    fun observeOldDownloads(olderThanSec: Long): Flow<List<MediaItemEntity>> =
        mediaDao.observeOldDownloads(olderThanSec)

    suspend fun commitDiscoveryBatch(
        items: List<MediaItemEntity>,
        session: ScanSessionEntity,
        checkpoint: ScanCheckpointEntity
    ) {
        db.withTransaction {
            if (items.isNotEmpty()) {
                mediaDao.upsertAll(items)
            }
            scanDao.upsertSession(session)
            scanDao.upsertCheckpoint(checkpoint)
        }
    }

    suspend fun commitAnalysisBatch(
        items: List<MediaItemEntity>,
        tags: List<MediaTagEntity>,
        session: ScanSessionEntity,
        checkpoint: ScanCheckpointEntity
    ) {
        db.withTransaction {
            if (items.isNotEmpty()) {
                mediaDao.upsertAll(items)
            }
            if (tags.isNotEmpty()) {
                tagDao.upsertAll(tags)
            }
            scanDao.upsertSession(session)
            scanDao.upsertCheckpoint(checkpoint)
        }
    }

    suspend fun toggleFavourite(mediaId: String, makeFavourite: Boolean) {
        if (makeFavourite) {
            metaDao.addFavourite(FavouriteMediaEntity(mediaId, System.currentTimeMillis()))
        } else {
            metaDao.removeFavourite(mediaId)
        }
    }

    suspend fun toggleProtected(mediaId: String, makeProtected: Boolean, reason: String = "User Vault") {
        if (makeProtected) {
            metaDao.addProtected(ProtectedMediaEntity(mediaId, reason, System.currentTimeMillis()))
        } else {
            metaDao.removeProtected(mediaId)
        }
    }

    suspend fun addUserTag(mediaId: String, tag: String, category: TagCategory) {
        val clean = tag.trim()
        if (clean.isEmpty()) return
        val item = mediaDao.getById(mediaId)
        db.withTransaction {
            tagDao.upsertAll(
                listOf(
                    MediaTagEntity(
                        mediaId = mediaId,
                        tag = clean,
                        category = category.name,
                        confidence = 1.0f,
                        confidenceTier = ConfidenceTier.HIGH.name,
                        origin = TagOrigin.USER_ADDED.name,
                        isUserVerified = true,
                        isRejected = false
                    )
                )
            )
            metaDao.insertCorrection(
                UserCorrectionEntity(
                    mediaId = mediaId,
                    correctionType = "ADD_TAG",
                    originalValue = "",
                    correctedValue = clean,
                    folderHint = item?.relativePath.orEmpty(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun rejectTag(mediaId: String, tag: String) {
        val item = mediaDao.getById(mediaId)
        db.withTransaction {
            tagDao.rejectTag(mediaId, tag)
            metaDao.insertCorrection(
                UserCorrectionEntity(
                    mediaId = mediaId,
                    correctionType = "REJECT_TAG",
                    originalValue = tag,
                    correctedValue = "",
                    folderHint = item?.relativePath.orEmpty(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun renameTag(mediaId: String, oldTag: String, newTag: String) {
        val clean = newTag.trim()
        if (clean.isEmpty()) return
        val item = mediaDao.getById(mediaId)
        db.withTransaction {
            tagDao.renameTag(mediaId, oldTag, clean)
            metaDao.insertCorrection(
                UserCorrectionEntity(
                    mediaId = mediaId,
                    correctionType = "RENAME_TAG",
                    originalValue = oldTag,
                    correctedValue = clean,
                    folderHint = item?.relativePath.orEmpty(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun correctSourceAlbum(mediaId: String, newAlbumName: String) {
        val item = mediaDao.getById(mediaId)
        db.withTransaction {
            mediaDao.updateUserSource(mediaId, newAlbumName)
            metaDao.insertCorrection(
                UserCorrectionEntity(
                    mediaId = mediaId,
                    correctionType = "CORRECT_SOURCE",
                    originalValue = item?.sourceAlbum.orEmpty(),
                    correctedValue = newAlbumName,
                    folderHint = item?.relativePath.orEmpty(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun renameFaceGroup(groupId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isNotEmpty()) {
            faceDao.renameGroup(groupId, clean)
        }
    }

    suspend fun mergeFaceGroups(sourceGroupId: String, targetGroupId: String) {
        if (sourceGroupId == targetGroupId) return
        db.withTransaction {
            faceDao.reassignGroup(sourceGroupId, targetGroupId)
            faceDao.deleteGroup(sourceGroupId)
            val newCount = faceDao.countMembers(targetGroupId)
            faceDao.updateMemberCount(targetGroupId, newCount)
        }
    }

    suspend fun separateFromFaceGroup(mediaId: String, groupId: String) {
        db.withTransaction {
            faceDao.removeFromGroup(mediaId, groupId)
            val newCount = faceDao.countMembers(groupId)
            if (newCount == 0) {
                faceDao.deleteGroup(groupId)
            } else {
                faceDao.updateMemberCount(groupId, newCount)
            }
        }
    }

    suspend fun getDuplicateMembers(groupId: String): List<MediaItemEntity> =
        dupDao.getMembersForGroup(groupId)

    suspend fun clearScanDatabase() {
        db.withTransaction {
            mediaDao.clearAll()
            scanDao.clearErrors()
            metaDao.clearThumbnailCacheIndex()
        }
    }
}
