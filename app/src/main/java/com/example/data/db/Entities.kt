package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MediaKind { PHOTO, VIDEO, AUDIO, DOCUMENT }

enum class SourceAlbum(val displayName: String, val kind: MediaKind?) {
    // Photos
    CAMERA_PHOTOS("Camera Photos", MediaKind.PHOTO),
    WHATSAPP_IMAGES("WhatsApp Images", MediaKind.PHOTO),
    WHATSAPP_SENT_IMAGES("WhatsApp Sent", MediaKind.PHOTO),
    WHATSAPP_RECEIVED_IMAGES("WhatsApp Received", MediaKind.PHOTO),
    DOWNLOADED_IMAGES("Downloaded Images", MediaKind.PHOTO),
    SCREENSHOTS("Screenshots", MediaKind.PHOTO),
    EDITED_PHOTOS("Edited Photos", MediaKind.PHOTO),
    SOCIAL_MEDIA_IMAGES("Social Media Images", MediaKind.PHOTO),
    BLUETOOTH_SHARED_IMAGES("Bluetooth & Shared", MediaKind.PHOTO),
    TELEGRAM_IMAGES("Telegram Images", MediaKind.PHOTO),
    OTHER_IMAGES("Other Images", MediaKind.PHOTO),
    UNCATEGORIZED_IMAGES("Uncategorized Images", MediaKind.PHOTO),

    // Videos
    CAMERA_VIDEOS("Camera Videos", MediaKind.VIDEO),
    WHATSAPP_VIDEOS("WhatsApp Videos", MediaKind.VIDEO),
    WHATSAPP_SENT_VIDEOS("WhatsApp Sent Videos", MediaKind.VIDEO),
    WHATSAPP_RECEIVED_VIDEOS("WhatsApp Received Videos", MediaKind.VIDEO),
    DOWNLOADED_VIDEOS("Downloaded Videos", MediaKind.VIDEO),
    SCREEN_RECORDINGS("Screen Recordings", MediaKind.VIDEO),
    MOVIES("Movies", MediaKind.VIDEO),
    EDITED_VIDEOS("Edited Videos", MediaKind.VIDEO),
    SOCIAL_MEDIA_VIDEOS("Social Media Videos", MediaKind.VIDEO),
    BLUETOOTH_SHARED_VIDEOS("Bluetooth & Shared Videos", MediaKind.VIDEO),
    OTHER_VIDEOS("Other Videos", MediaKind.VIDEO),
    UNCATEGORIZED_VIDEOS("Uncategorized Videos", MediaKind.VIDEO),

    // WhatsApp Specials
    WHATSAPP_GIFS("WhatsApp GIFs", MediaKind.VIDEO),
    WHATSAPP_STICKERS("WhatsApp Stickers", MediaKind.PHOTO),
    WHATSAPP_EDITED("WhatsApp Edited Media", null),

    // Audio
    DOWNLOADED_SONGS("Downloaded Songs", MediaKind.AUDIO),
    RECORDED_AUDIO("Recorded Audio", MediaKind.AUDIO),
    VOICE_NOTES("Voice Notes", MediaKind.AUDIO),
    WHATSAPP_AUDIO("WhatsApp Audio", MediaKind.AUDIO),
    WHATSAPP_VOICE_NOTES("WhatsApp Voice Notes", MediaKind.AUDIO),
    MUSIC("Music", MediaKind.AUDIO),
    RINGTONES("Ringtones", MediaKind.AUDIO),
    PODCASTS("Podcasts", MediaKind.AUDIO),
    OTHER_AUDIO("Other Audio", MediaKind.AUDIO),

    // Documents
    DOC_PDF("PDF", MediaKind.DOCUMENT),
    DOC_APK("APK", MediaKind.DOCUMENT),
    DOC_ZIP("ZIP Archives", MediaKind.DOCUMENT),
    DOC_WORD("DOC / DOCX", MediaKind.DOCUMENT),
    DOC_EXCEL("XLS / XLSX", MediaKind.DOCUMENT),
    DOC_PPT("PPT / PPTX", MediaKind.DOCUMENT),
    DOC_TXT("TXT", MediaKind.DOCUMENT),
    DOC_RECEIPTS("Receipts", MediaKind.DOCUMENT),
    DOC_BILLS("Bills", MediaKind.DOCUMENT),
    DOC_CERTIFICATES("Certificates", MediaKind.DOCUMENT),
    DOC_NOTES("Notes", MediaKind.DOCUMENT),
    WHATSAPP_DOCUMENTS("WhatsApp Documents", MediaKind.DOCUMENT),
    OTHER_DOCUMENTS("Other Documents", MediaKind.DOCUMENT),

    UNKNOWN_SOURCE("Unknown Source", null)
}

enum class TagCategory {
    PEOPLE, ANIMALS, PLACES, DOCUMENTS, OBJECTS, ACTIVITIES, CONTENT, TECHNICAL, OTHER
}

enum class ConfidenceTier {
    HIGH, MEDIUM, LOW, NEEDS_REVIEW
}

enum class TagOrigin {
    RULE_ENGINE, ON_DEVICE_ML, VIDEO_KEYFRAME, OCR_LOCAL, USER_ADDED
}

enum class ScanStatus(val label: String) {
    RUNNING("Running"),
    PAUSED("Paused"),
    INTERRUPTED("Interrupted"),
    RESUMING("Resuming"),
    COMPLETED("Completed"),
    PARTIAL("Partial"),
    PERMISSION_REQUIRED("Permission Required"),
    NEEDS_REVIEW("Needs Review"),
    FAILED("Failed")
}

enum class DuplicateMatchType(val label: String) {
    EXACT_PHOTO("Exact Photo Duplicates"),
    SIMILAR_PHOTO("Similar Photos"),
    EXACT_VIDEO("Exact Video Duplicates"),
    SIMILAR_VIDEO("Similar Videos"),
    AUDIO_DUPLICATE("Audio Duplicates"),
    DOCUMENT_DUPLICATE("Document Duplicates")
}

@Entity(
    tableName = "media_items",
    indices = [
        Index("mediaKind"),
        Index("sourceAlbum"),
        Index("sizeBytes"),
        Index("dateModifiedSec"),
        Index("sha256Hash"),
        Index("pHash64"),
        Index("isAccessible")
    ]
)
data class MediaItemEntity(
    @PrimaryKey val mediaId: String,
    val mediaStoreId: Long?,
    val contentUri: String,
    val displayName: String,
    val relativePath: String,
    val bucketName: String,
    val mediaKind: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val fps: Float = 0f,
    val codec: String = "",
    val bitrate: Int = 0,
    val audioChannels: Int = 0,
    val cameraMakeModel: String = "",
    val sourceAlbum: String = SourceAlbum.UNKNOWN_SOURCE.name,
    val userCorrectedSource: String? = null,
    val sha256Hash: String? = null,
    val pHash64: Long? = null,
    val isAccessible: Boolean = true,
    val isCorrupted: Boolean = false,
    val isEdited: Boolean = false,
    val isBlurry: Boolean = false,
    val isLowResolution: Boolean = false,
    val qualityScore: Int = 0,
    val isSampledFrameAnalysis: Boolean = false,
    val isAnalyzed: Boolean = false,
    val needsReview: Boolean = false,
    val lastAnalyzedAt: Long = 0L
)

@Entity(
    tableName = "media_tags",
    primaryKeys = ["mediaId", "tag"],
    foreignKeys = [
        ForeignKey(
            entity = MediaItemEntity::class,
            parentColumns = ["mediaId"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("mediaId"), Index("tag"), Index("confidenceTier"), Index("category")]
)
data class MediaTagEntity(
    val mediaId: String,
    val tag: String,
    val category: String,
    val confidence: Float,
    val confidenceTier: String,
    val origin: String,
    val isUserVerified: Boolean = false,
    val isRejected: Boolean = false
)

@Entity(
    tableName = "duplicate_groups",
    indices = [Index("matchType"), Index("potentialSavingsBytes")]
)
data class DuplicateGroupEntity(
    @PrimaryKey val groupId: String,
    val matchType: String,
    val confidence: Float,
    val reason: String,
    val totalBytes: Long,
    val potentialSavingsBytes: Long,
    val itemCount: Int,
    val createdAt: Long
)

@Entity(
    tableName = "duplicate_members",
    primaryKeys = ["groupId", "mediaId"],
    foreignKeys = [
        ForeignKey(
            entity = DuplicateGroupEntity::class,
            parentColumns = ["groupId"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MediaItemEntity::class,
            parentColumns = ["mediaId"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("groupId"), Index("mediaId")]
)
data class DuplicateMemberEntity(
    val groupId: String,
    val mediaId: String,
    val isSuggestedKeep: Boolean,
    val similarityScore: Float
)

@Entity(tableName = "face_groups")
data class FaceGroupEntity(
    @PrimaryKey val faceGroupId: String,
    val label: String,
    val isNamed: Boolean = false,
    val representativeMediaId: String,
    val memberCount: Int = 1,
    val signatureVector: String = ""
)

@Entity(
    tableName = "face_assignments",
    primaryKeys = ["mediaId", "faceGroupId"],
    foreignKeys = [
        ForeignKey(
            entity = MediaItemEntity::class,
            parentColumns = ["mediaId"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("faceGroupId"), Index("mediaId")]
)
data class FaceAssignmentEntity(
    val mediaId: String,
    val faceGroupId: String,
    val confidence: Float
)

@Entity(tableName = "scan_sessions")
data class ScanSessionEntity(
    @PrimaryKey val sessionId: String,
    val profile: String,
    val status: String,
    val currentStage: String,
    val currentCategory: String,
    val startedAt: Long,
    val updatedAt: Long,
    val endedAt: Long? = null,
    val discoveredCount: Int = 0,
    val indexedCount: Int = 0,
    val photosAnalysed: Int = 0,
    val videosAnalysed: Int = 0,
    val audioAnalysed: Int = 0,
    val documentsAnalysed: Int = 0,
    val tagsAssigned: Int = 0,
    val duplicatesFound: Int = 0,
    val needsReviewCount: Int = 0,
    val failedCount: Int = 0,
    val remainingCount: Int = 0,
    val peakRamMb: Long = 0L,
    val chargingOnly: Boolean = false,
    val wifiOnlyAi: Boolean = true,
    val includeFaceAnalysis: Boolean = true
)

@Entity(tableName = "scan_checkpoints")
data class ScanCheckpointEntity(
    @PrimaryKey val sessionId: String,
    val stage: String,
    val lastProcessedOffset: Int,
    val lastProcessedMediaId: String?,
    val committedCount: Int,
    val updatedAt: Long
)

@Entity(
    tableName = "scan_errors",
    indices = [Index("sessionId"), Index("isResolved")]
)
data class ScanErrorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val mediaUri: String,
    val displayName: String,
    val stage: String,
    val errorMessage: String,
    val retryCount: Int = 0,
    val isResolved: Boolean = false,
    val occurredAt: Long
)

@Entity(
    tableName = "user_corrections",
    indices = [Index("mediaId"), Index("folderHint")]
)
data class UserCorrectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    val correctionType: String,
    val originalValue: String,
    val correctedValue: String,
    val folderHint: String,
    val createdAt: Long
)

@Entity(tableName = "favourite_media")
data class FavouriteMediaEntity(
    @PrimaryKey val mediaId: String,
    val addedAt: Long
)

@Entity(tableName = "protected_media")
data class ProtectedMediaEntity(
    @PrimaryKey val mediaId: String,
    val reason: String,
    val addedAt: Long
)

@Entity(tableName = "thumbnail_cache")
data class ThumbnailCacheEntity(
    @PrimaryKey val mediaId: String,
    val cachePath: String,
    val sizeBytes: Long,
    val lastAccessedAt: Long
)

@Entity(tableName = "storage_history")
data class StorageHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val photoBytes: Long,
    val videoBytes: Long,
    val audioBytes: Long,
    val documentBytes: Long,
    val duplicateBytes: Long
)

@Entity(tableName = "saf_folders")
data class SafFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val purpose: String,
    val addedAt: Long
)
