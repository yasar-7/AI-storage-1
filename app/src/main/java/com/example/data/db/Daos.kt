package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class AlbumSummaryRow(
    val sourceAlbum: String,
    val itemCount: Int,
    val totalBytes: Long
)

data class KindStorageRow(
    val mediaKind: String,
    val itemCount: Int,
    val totalBytes: Long
)

data class TagSummaryRow(
    val tag: String,
    val category: String,
    val itemCount: Int
)

@Dao
interface MediaItemDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaItemEntity)

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 ORDER BY dateModifiedSec DESC LIMIT :limit OFFSET :offset")
    suspend fun getAccessiblePaged(limit: Int, offset: Int): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND isAnalyzed = 0 ORDER BY dateModifiedSec DESC LIMIT :limit")
    suspend fun getUnanalyzedBatch(limit: Int): List<MediaItemEntity>

    @Query("SELECT COUNT(*) FROM media_items WHERE isAccessible = 1")
    fun observeAccessibleCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM media_items WHERE isAccessible = 1 AND isAnalyzed = 0")
    suspend fun countUnanalyzed(): Int

    @Query("SELECT COUNT(*) FROM media_items WHERE isAccessible = 1 AND needsReview = 1")
    fun observeNeedsReviewCount(): Flow<Int>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND needsReview = 1 ORDER BY dateModifiedSec DESC LIMIT 250")
    fun observeNeedsReviewItems(): Flow<List<MediaItemEntity>>

    @Query("SELECT mediaKind, COUNT(*) AS itemCount, COALESCE(SUM(sizeBytes), 0) AS totalBytes FROM media_items WHERE isAccessible = 1 GROUP BY mediaKind")
    fun observeStorageByKind(): Flow<List<KindStorageRow>>

    @Query("SELECT COALESCE(userCorrectedSource, sourceAlbum) AS sourceAlbum, COUNT(*) AS itemCount, COALESCE(SUM(sizeBytes), 0) AS totalBytes FROM media_items WHERE isAccessible = 1 AND mediaKind = :kind GROUP BY COALESCE(userCorrectedSource, sourceAlbum) ORDER BY itemCount DESC")
    fun observeAlbumSummariesByKind(kind: String): Flow<List<AlbumSummaryRow>>

    @Query("SELECT COALESCE(userCorrectedSource, sourceAlbum) AS sourceAlbum, COUNT(*) AS itemCount, COALESCE(SUM(sizeBytes), 0) AS totalBytes FROM media_items WHERE isAccessible = 1 AND (sourceAlbum LIKE 'WHATSAPP%' OR userCorrectedSource LIKE 'WHATSAPP%' OR relativePath LIKE '%WhatsApp%') GROUP BY COALESCE(userCorrectedSource, sourceAlbum) ORDER BY itemCount DESC")
    fun observeWhatsAppSummaries(): Flow<List<AlbumSummaryRow>>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND mediaKind = :kind ORDER BY dateModifiedSec DESC LIMIT :limit")
    fun observeByKind(kind: String, limit: Int = 300): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND COALESCE(userCorrectedSource, sourceAlbum) = :album ORDER BY dateModifiedSec DESC LIMIT :limit")
    fun observeByAlbum(album: String, limit: Int = 300): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND sizeBytes >= :minBytes ORDER BY sizeBytes DESC LIMIT :limit")
    fun observeLargeFiles(minBytes: Long = 25L * 1024L * 1024L, limit: Int = 150): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND isCorrupted = 1 ORDER BY dateModifiedSec DESC")
    fun observeCorruptedFiles(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND (LOWER(displayName) LIKE '%.apk' OR mimeType = 'application/vnd.android.package-archive') ORDER BY sizeBytes DESC")
    fun observeApks(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND (relativePath LIKE '%Download%' OR sourceAlbum LIKE 'DOWNLOADED%') AND dateModifiedSec < :olderThanSec ORDER BY sizeBytes DESC")
    fun observeOldDownloads(olderThanSec: Long): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getById(mediaId: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE mediaId IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND sizeBytes > 0 AND sizeBytes IN (SELECT sizeBytes FROM media_items WHERE isAccessible = 1 AND mediaKind = :kind GROUP BY sizeBytes HAVING COUNT(*) > 1) AND mediaKind = :kind")
    suspend fun getSizeCollisionCandidates(kind: String): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND mediaKind = :kind AND pHash64 IS NOT NULL ORDER BY dateModifiedSec DESC LIMIT :limit")
    suspend fun getItemsWithPHash(kind: String, limit: Int = 5000): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND mediaKind = 'VIDEO' AND durationMs > 0 AND pHash64 IS NOT NULL ORDER BY durationMs ASC LIMIT :limit")
    suspend fun getVideoSimilarityCandidates(limit: Int = 3000): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE isAccessible = 1 AND (LOWER(displayName) LIKE '%' || :query || '%' OR LOWER(relativePath) LIKE '%' || :query || '%' OR LOWER(sourceAlbum) LIKE '%' || :query || '%') ORDER BY dateModifiedSec DESC LIMIT 200")
    suspend fun searchBasic(query: String): List<MediaItemEntity>

    @Query("UPDATE media_items SET isAccessible = 0 WHERE mediaKind = :kind AND mediaId NOT IN (:seenIds)")
    suspend fun markUnseenKindInaccessible(kind: String, seenIds: List<String>)

    @Query("UPDATE media_items SET isAccessible = 0 WHERE mediaKind = :kind")
    suspend fun markAllKindInaccessible(kind: String)

    @Query("UPDATE media_items SET userCorrectedSource = :album, needsReview = 0 WHERE mediaId = :mediaId")
    suspend fun updateUserSource(mediaId: String, album: String)

    @Query("UPDATE media_items SET displayName = :newName WHERE mediaId = :mediaId")
    suspend fun updateDisplayName(mediaId: String, newName: String)

    @Query("DELETE FROM media_items WHERE mediaId IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM media_items")
    suspend fun clearAll()
}

@Dao
interface MediaTagDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tags: List<MediaTagEntity>)

    @Query("SELECT * FROM media_tags WHERE mediaId = :mediaId AND isRejected = 0 ORDER BY confidence DESC")
    fun observeForMedia(mediaId: String): Flow<List<MediaTagEntity>>

    @Query("SELECT * FROM media_tags WHERE mediaId = :mediaId AND isRejected = 0 ORDER BY confidence DESC")
    suspend fun getForMedia(mediaId: String): List<MediaTagEntity>

    @Query("SELECT tag, category, COUNT(*) AS itemCount FROM media_tags WHERE isRejected = 0 AND confidenceTier != 'LOW' GROUP BY tag, category ORDER BY itemCount DESC LIMIT 120")
    fun observeTopTags(): Flow<List<TagSummaryRow>>

    @Query("SELECT COUNT(*) FROM media_tags WHERE isRejected = 0")
    fun observeTotalTagCount(): Flow<Int>

    @Query("SELECT m.* FROM media_items m INNER JOIN media_tags t ON m.mediaId = t.mediaId WHERE m.isAccessible = 1 AND t.isRejected = 0 AND LOWER(t.tag) = LOWER(:tag) ORDER BY t.confidence DESC, m.dateModifiedSec DESC LIMIT 250")
    fun observeMediaByTag(tag: String): Flow<List<MediaItemEntity>>

    @Query("UPDATE media_tags SET isRejected = 1 WHERE mediaId = :mediaId AND tag = :tag")
    suspend fun rejectTag(mediaId: String, tag: String)

    @Query("UPDATE media_tags SET tag = :newTag, isUserVerified = 1, confidence = 1.0, confidenceTier = 'HIGH', origin = 'USER_ADDED' WHERE mediaId = :mediaId AND tag = :oldTag")
    suspend fun renameTag(mediaId: String, oldTag: String, newTag: String)

    @Query("DELETE FROM media_tags WHERE mediaId = :mediaId AND origin != 'USER_ADDED' AND isUserVerified = 0")
    suspend fun deleteAutoTagsForMedia(mediaId: String)

    @Query("SELECT DISTINCT mediaId FROM media_tags WHERE isRejected = 0 AND LOWER(tag) LIKE '%' || LOWER(:tagQuery) || '%'")
    suspend fun findMediaIdsByTagLike(tagQuery: String): List<String>
}

@Dao
interface DuplicateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroups(groups: List<DuplicateGroupEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembers(members: List<DuplicateMemberEntity>)

    @Query("SELECT * FROM duplicate_groups ORDER BY potentialSavingsBytes DESC")
    fun observeAllGroups(): Flow<List<DuplicateGroupEntity>>

    @Query("SELECT * FROM duplicate_groups WHERE matchType = :matchType ORDER BY potentialSavingsBytes DESC")
    fun observeGroupsByType(matchType: String): Flow<List<DuplicateGroupEntity>>

    @Query("SELECT COALESCE(SUM(potentialSavingsBytes), 0) FROM duplicate_groups")
    fun observeTotalPotentialSavings(): Flow<Long>

    @Query("SELECT COUNT(*) FROM duplicate_groups")
    fun observeGroupCount(): Flow<Int>

    @Query("SELECT m.* FROM media_items m INNER JOIN duplicate_members dm ON m.mediaId = dm.mediaId WHERE dm.groupId = :groupId AND m.isAccessible = 1 ORDER BY dm.isSuggestedKeep DESC, m.sizeBytes DESC")
    suspend fun getMembersForGroup(groupId: String): List<MediaItemEntity>

    @Query("SELECT * FROM duplicate_members WHERE groupId = :groupId")
    suspend fun getMemberMeta(groupId: String): List<DuplicateMemberEntity>

    @Query("DELETE FROM duplicate_groups WHERE matchType = :matchType")
    suspend fun clearByType(matchType: String)

    @Transaction
    suspend fun replaceDuplicatesForType(
        matchType: String,
        groups: List<DuplicateGroupEntity>,
        members: List<DuplicateMemberEntity>
    ) {
        clearByType(matchType)
        if (groups.isNotEmpty()) {
            upsertGroups(groups)
            upsertMembers(members)
        }
    }
}

@Dao
interface FaceGroupDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroups(groups: List<FaceGroupEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAssignments(assignments: List<FaceAssignmentEntity>)

    @Query("SELECT * FROM face_groups ORDER BY memberCount DESC")
    fun observeAllGroups(): Flow<List<FaceGroupEntity>>

    @Query("SELECT m.* FROM media_items m INNER JOIN face_assignments fa ON m.mediaId = fa.mediaId WHERE fa.faceGroupId = :groupId AND m.isAccessible = 1 ORDER BY m.dateModifiedSec DESC")
    fun observeMediaForFaceGroup(groupId: String): Flow<List<MediaItemEntity>>

    @Query("UPDATE face_groups SET label = :newLabel, isNamed = 1 WHERE faceGroupId = :groupId")
    suspend fun renameGroup(groupId: String, newLabel: String)

    @Query("UPDATE face_assignments SET faceGroupId = :targetGroupId WHERE faceGroupId = :sourceGroupId")
    suspend fun reassignGroup(sourceGroupId: String, targetGroupId: String)

    @Query("DELETE FROM face_assignments WHERE mediaId = :mediaId AND faceGroupId = :groupId")
    suspend fun removeFromGroup(mediaId: String, groupId: String)

    @Query("DELETE FROM face_groups WHERE faceGroupId = :groupId")
    suspend fun deleteGroup(groupId: String)

    @Query("SELECT COUNT(*) FROM face_assignments WHERE faceGroupId = :groupId")
    suspend fun countMembers(groupId: String): Int

    @Query("UPDATE face_groups SET memberCount = :count WHERE faceGroupId = :groupId")
    suspend fun updateMemberCount(groupId: String, count: Int)
}

@Dao
interface ScanStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ScanSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckpoint(checkpoint: ScanCheckpointEntity)

    @Insert
    suspend fun insertError(error: ScanErrorEntity)

    @Query("SELECT * FROM scan_sessions ORDER BY startedAt DESC LIMIT 1")
    fun observeLatestSession(): Flow<ScanSessionEntity?>

    @Query("SELECT * FROM scan_sessions ORDER BY startedAt DESC LIMIT 1")
    suspend fun getLatestSession(): ScanSessionEntity?

    @Query("SELECT * FROM scan_sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: String): ScanSessionEntity?

    @Query("SELECT * FROM scan_sessions ORDER BY startedAt DESC LIMIT 20")
    fun observeSessionHistory(): Flow<List<ScanSessionEntity>>

    @Query("SELECT * FROM scan_checkpoints WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getCheckpoint(sessionId: String): ScanCheckpointEntity?

    @Query("SELECT * FROM scan_errors WHERE isResolved = 0 ORDER BY occurredAt DESC LIMIT 100")
    fun observeUnresolvedErrors(): Flow<List<ScanErrorEntity>>

    @Query("UPDATE scan_errors SET isResolved = 1 WHERE id = :id")
    suspend fun resolveError(id: Long)

    @Query("DELETE FROM scan_errors")
    suspend fun clearErrors()
}

@Dao
interface VaultMetaDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavourite(fav: FavouriteMediaEntity)

    @Query("DELETE FROM favourite_media WHERE mediaId = :mediaId")
    suspend fun removeFavourite(mediaId: String)

    @Query("SELECT mediaId FROM favourite_media")
    fun observeFavouriteIds(): Flow<List<String>>

    @Query("SELECT m.* FROM media_items m INNER JOIN favourite_media f ON m.mediaId = f.mediaId WHERE m.isAccessible = 1 ORDER BY f.addedAt DESC")
    fun observeFavouriteMedia(): Flow<List<MediaItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addProtected(item: ProtectedMediaEntity)

    @Query("DELETE FROM protected_media WHERE mediaId = :mediaId")
    suspend fun removeProtected(mediaId: String)

    @Query("SELECT mediaId FROM protected_media")
    fun observeProtectedIds(): Flow<List<String>>

    @Query("SELECT m.* FROM media_items m INNER JOIN protected_media p ON m.mediaId = p.mediaId WHERE m.isAccessible = 1 ORDER BY p.addedAt DESC")
    fun observeProtectedMedia(): Flow<List<MediaItemEntity>>

    @Insert
    suspend fun insertCorrection(correction: UserCorrectionEntity)

    @Query("SELECT * FROM user_corrections ORDER BY createdAt DESC LIMIT 200")
    fun observeCorrections(): Flow<List<UserCorrectionEntity>>

    @Query("SELECT * FROM user_corrections WHERE folderHint = :folderHint ORDER BY createdAt DESC LIMIT 10")
    suspend fun getCorrectionsForFolder(folderHint: String): List<UserCorrectionEntity>

    @Insert
    suspend fun insertStorageHistory(entry: StorageHistoryEntity)

    @Query("SELECT * FROM storage_history ORDER BY timestamp DESC LIMIT 30")
    fun observeStorageHistory(): Flow<List<StorageHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addSafFolder(folder: SafFolderEntity)

    @Query("DELETE FROM saf_folders WHERE treeUri = :uri")
    suspend fun removeSafFolder(uri: String)

    @Query("SELECT * FROM saf_folders ORDER BY addedAt DESC")
    fun observeSafFolders(): Flow<List<SafFolderEntity>>

    @Query("SELECT * FROM saf_folders")
    suspend fun getSafFolders(): List<SafFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThumbnailCache(entry: ThumbnailCacheEntity)

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM thumbnail_cache")
    fun observeThumbnailCacheBytes(): Flow<Long>

    @Query("DELETE FROM thumbnail_cache")
    suspend fun clearThumbnailCacheIndex()
}
