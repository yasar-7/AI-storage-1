package com.example.engine.discovery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaKind
import com.example.data.db.SafFolderEntity
import com.example.engine.permissions.MediaPermissionStatus

class MediaDiscoveryEngine(private val context: Context) {

    fun discoverBatchFromMediaStore(
        kind: MediaKind,
        offset: Int,
        limit: Int
    ): List<MediaItemEntity> {
        val resolver = context.contentResolver
        val (collectionUri, projection, selection, selectionArgs) = when (kind) {
            MediaKind.PHOTO -> Quad(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.MIME_TYPE,
                    MediaStore.Images.Media.SIZE,
                    MediaStore.Images.Media.DATE_ADDED,
                    MediaStore.Images.Media.DATE_MODIFIED,
                    MediaStore.Images.Media.WIDTH,
                    MediaStore.Images.Media.HEIGHT,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                    relativePathColumn()
                ),
                null,
                null
            )
            MediaKind.VIDEO -> Quad(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.MIME_TYPE,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_ADDED,
                    MediaStore.Video.Media.DATE_MODIFIED,
                    MediaStore.Video.Media.WIDTH,
                    MediaStore.Video.Media.HEIGHT,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                    relativePathColumn()
                ),
                null,
                null
            )
            MediaKind.AUDIO -> Quad(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.MIME_TYPE,
                    MediaStore.Audio.Media.SIZE,
                    MediaStore.Audio.Media.DATE_ADDED,
                    MediaStore.Audio.Media.DATE_MODIFIED,
                    MediaStore.Audio.Media.DURATION,
                    relativePathColumn()
                ),
                null,
                null
            )
            MediaKind.DOCUMENT -> Quad(
                MediaStore.Files.getContentUri("external"),
                arrayOf(
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.MIME_TYPE,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.DATE_ADDED,
                    MediaStore.Files.FileColumns.DATE_MODIFIED,
                    relativePathColumn()
                ),
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} = ? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE} = ?",
                arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_NONE.toString(),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        MediaStore.Files.FileColumns.MEDIA_TYPE_DOCUMENT.toString()
                    } else {
                        MediaStore.Files.FileColumns.MEDIA_TYPE_NONE.toString()
                    }
                )
            )
        }

        val items = mutableListOf<MediaItemEntity>()
        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"

        runCatching {
            resolver.query(collectionUri, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
                if (!cursor.moveToPosition(offset)) return@use

                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val addedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val widthIdx = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightIdx = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val durIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
                val bucketIdx = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val relPathIdx = cursor.getColumnIndex(relativePathColumn())

                var count = 0
                do {
                    val storeId = if (idIdx >= 0) cursor.getLong(idIdx) else -1L
                    if (storeId < 0L) continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val added = if (addedIdx >= 0) cursor.getLong(addedIdx) else 0L
                    val modified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                    val width = if (widthIdx >= 0) cursor.getInt(widthIdx) else 0
                    val height = if (heightIdx >= 0) cursor.getInt(heightIdx) else 0
                    val duration = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                    val bucket = if (bucketIdx >= 0) cursor.getString(bucketIdx).orEmpty() else ""
                    val relPath = if (relPathIdx >= 0) cursor.getString(relPathIdx).orEmpty() else ""

                    if (kind == MediaKind.DOCUMENT && !isDocumentCandidate(name, mime)) {
                        continue
                    }

                    val uri = ContentUris.withAppendedId(collectionUri, storeId).toString()
                    val sourceAlbum = SourceClassifier.classify(kind, relPath, bucket, name, mime)
                    val stableId = "ms_${kind.name.lowercase()}_$storeId"

                    items += MediaItemEntity(
                        mediaId = stableId,
                        mediaStoreId = storeId,
                        contentUri = uri,
                        displayName = name.ifBlank { "media_$storeId" },
                        relativePath = relPath,
                        bucketName = bucket,
                        mediaKind = kind.name,
                        mimeType = mime,
                        sizeBytes = size,
                        dateAddedSec = added,
                        dateModifiedSec = modified,
                        width = width,
                        height = height,
                        durationMs = duration,
                        sourceAlbum = sourceAlbum.name,
                        isAccessible = true,
                        isCorrupted = size <= 0L
                    )
                    count++
                } while (count < limit && cursor.moveToNext())
            }
        }
        return items
    }

    fun countAvailableInMediaStore(kind: MediaKind, permissions: MediaPermissionStatus): Int {
        if (!hasPermissionForKind(kind, permissions)) return 0
        val uri = when (kind) {
            MediaKind.PHOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            MediaKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            MediaKind.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            MediaKind.DOCUMENT -> MediaStore.Files.getContentUri("external")
        }
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns._ID),
                null,
                null,
                null
            )?.use { it.count } ?: 0
        }.getOrDefault(0)
    }

    fun discoverSafFolder(folder: SafFolderEntity, maxItems: Int = 500): List<MediaItemEntity> {
        val treeUri = runCatching { Uri.parse(folder.treeUri) }.getOrNull() ?: return emptyList()
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        if (!root.canRead()) return emptyList()

        val results = mutableListOf<MediaItemEntity>()
        val queue = ArrayDeque<Pair<DocumentFile, String>>()
        queue.add(root to folder.displayName)

        while (queue.isNotEmpty() && results.size < maxItems) {
            val (dir, pathPrefix) = queue.removeFirst()
            val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
            for (child in children) {
                if (results.size >= maxItems) break
                val childName = child.name ?: continue
                if (child.isDirectory) {
                    queue.add(child to "$pathPrefix/$childName")
                } else if (child.isFile) {
                    val mime = child.type ?: guessMime(childName)
                    val kind = inferKind(childName, mime) ?: continue
                    val size = child.length()
                    val modifiedSec = child.lastModified() / 1000L
                    val source = SourceClassifier.classify(kind, pathPrefix, dir.name.orEmpty(), childName, mime)
                    val uriStr = child.uri.toString()
                    results += MediaItemEntity(
                        mediaId = "saf_${uriStr.hashCode()}",
                        mediaStoreId = null,
                        contentUri = uriStr,
                        displayName = childName,
                        relativePath = pathPrefix,
                        bucketName = dir.name.orEmpty(),
                        mediaKind = kind.name,
                        mimeType = mime,
                        sizeBytes = size,
                        dateAddedSec = modifiedSec,
                        dateModifiedSec = modifiedSec,
                        sourceAlbum = source.name,
                        isAccessible = true,
                        isCorrupted = size <= 0L
                    )
                }
            }
        }
        return results
    }

    private fun hasPermissionForKind(kind: MediaKind, status: MediaPermissionStatus): Boolean {
        return when (kind) {
            MediaKind.PHOTO -> status.hasImages
            MediaKind.VIDEO -> status.hasVideos
            MediaKind.AUDIO -> status.hasAudio
            MediaKind.DOCUMENT -> status.hasAnyMediaAccess
        }
    }

    private fun isDocumentCandidate(name: String, mime: String): Boolean {
        val lower = name.lowercase()
        val m = mime.lowercase()
        if (m.startsWith("image/") || m.startsWith("video/") || m.startsWith("audio/")) return false
        return lower.endsWith(".pdf") || lower.endsWith(".apk") || lower.endsWith(".zip") ||
            lower.endsWith(".rar") || lower.endsWith(".7z") || lower.endsWith(".doc") ||
            lower.endsWith(".docx") || lower.endsWith(".xls") || lower.endsWith(".xlsx") ||
            lower.endsWith(".csv") || lower.endsWith(".ppt") || lower.endsWith(".pptx") ||
            lower.endsWith(".txt") || m.startsWith("application/") || m.startsWith("text/")
    }

    private fun inferKind(name: String, mime: String): MediaKind? {
        val m = mime.lowercase()
        val lower = name.lowercase()
        return when {
            m.startsWith("image/") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".heic") -> MediaKind.PHOTO
            m.startsWith("video/") || lower.endsWith(".mp4") || lower.endsWith(".mkv") ||
                lower.endsWith(".mov") || lower.endsWith(".3gp") -> MediaKind.VIDEO
            m.startsWith("audio/") || lower.endsWith(".mp3") || lower.endsWith(".m4a") ||
                lower.endsWith(".ogg") || lower.endsWith(".opus") || lower.endsWith(".wav") -> MediaKind.AUDIO
            isDocumentCandidate(name, mime) -> MediaKind.DOCUMENT
            else -> null
        }
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    @Suppress("DEPRECATION")
    private fun relativePathColumn(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.MediaColumns.RELATIVE_PATH
        } else {
            MediaStore.MediaColumns.DATA
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
