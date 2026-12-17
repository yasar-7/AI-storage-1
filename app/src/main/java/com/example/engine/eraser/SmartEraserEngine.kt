package com.example.engine.eraser

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.db.MediaItemEntity
import com.example.data.db.SonicDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

sealed interface DeletionOutcome {
    data class RequiresSystemConfirmation(val intentSender: IntentSender, val pendingIds: List<String>) : DeletionOutcome
    data class Completed(val deletedCount: Int, val freedBytes: Long) : DeletionOutcome
    data class BlockedProtected(val protectedCount: Int, val message: String) : DeletionOutcome
    data class Failed(val message: String) : DeletionOutcome
}

data class EmptyFolderCandidate(
    val path: String,
    val name: String
)

class SmartEraserEngine(
    private val context: Context,
    private val db: SonicDatabase
) {
    suspend fun filterProtected(
        items: List<MediaItemEntity>,
        allowOverrideProtected: Boolean
    ): Pair<List<MediaItemEntity>, Int> = withContext(Dispatchers.IO) {
        if (allowOverrideProtected) return@withContext items to 0
        val favSet = mutableSetOf<String>()
        val protSet = mutableSetOf<String>()
        db.openHelper.readableDatabase.query("SELECT mediaId FROM favourite_media").use { c ->
            while (c.moveToNext()) favSet.add(c.getString(0))
        }
        db.openHelper.readableDatabase.query("SELECT mediaId FROM protected_media").use { c ->
            while (c.moveToNext()) protSet.add(c.getString(0))
        }
        val protectedIds = favSet + protSet
        val allowed = items.filterNot { it.mediaId in protectedIds }
        val skipped = items.size - allowed.size
        allowed to skipped
    }

    suspend fun requestDeletion(
        items: List<MediaItemEntity>,
        allowOverrideProtected: Boolean = false
    ): DeletionOutcome = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext DeletionOutcome.Failed("No files selected.")
        val (allowed, skippedCount) = filterProtected(items, allowOverrideProtected)
        if (allowed.isEmpty()) {
            return@withContext DeletionOutcome.BlockedProtected(
                skippedCount,
                "All selected items are marked Favourite or Protected. Enable explicit override to delete."
            )
        }

        val mediaStoreUris = allowed
            .filter { it.mediaStoreId != null }
            .mapNotNull { runCatching { Uri.parse(it.contentUri) }.getOrNull() }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mediaStoreUris.isNotEmpty()) {
            return@withContext runCatching {
                val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, mediaStoreUris)
                DeletionOutcome.RequiresSystemConfirmation(
                    intentSender = pendingIntent.intentSender,
                    pendingIds = allowed.map { it.mediaId }
                )
            }.getOrElse { e ->
                DeletionOutcome.Failed(e.localizedMessage ?: "OS rejected delete request.")
            }
        }

        // SAF or Pre-R deletion
        var deletedCount = 0
        var freedBytes = 0L
        val deletedIds = mutableListOf<String>()

        for (item in allowed) {
            val uri = runCatching { Uri.parse(item.contentUri) }.getOrNull() ?: continue
            try {
                val deleted = if (item.mediaId.startsWith("saf_")) {
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
                } else {
                    context.contentResolver.delete(uri, null, null) > 0
                }
                if (deleted) {
                    deletedCount++
                    freedBytes += item.sizeBytes
                    deletedIds += item.mediaId
                }
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                    return@withContext DeletionOutcome.RequiresSystemConfirmation(
                        intentSender = e.userAction.actionIntent.intentSender,
                        pendingIds = listOf(item.mediaId)
                    )
                }
            }
        }

        if (deletedIds.isNotEmpty()) {
            db.mediaItemDao().deleteByIds(deletedIds)
        }
        if (deletedCount == 0) {
            DeletionOutcome.Failed("Android denied deletion permission for the selected files.")
        } else {
            DeletionOutcome.Completed(deletedCount, freedBytes)
        }
    }

    suspend fun confirmSystemDeletionResult(
        confirmedByOs: Boolean,
        pendingIds: List<String>
    ): DeletionOutcome = withContext(Dispatchers.IO) {
        if (!confirmedByOs) {
            return@withContext DeletionOutcome.Failed("Deletion cancelled — no files were removed.")
        }
        val items = db.mediaItemDao().getByIds(pendingIds)
        var verifiedDeleted = 0
        var freed = 0L
        val toRemove = mutableListOf<String>()
        for (item in items) {
            val stillExists = runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(item.contentUri), "r")?.use { true } ?: false
            }.getOrDefault(false)
            if (!stillExists) {
                verifiedDeleted++
                freed += item.sizeBytes
                toRemove += item.mediaId
            }
        }
        if (toRemove.isNotEmpty()) {
            db.mediaItemDao().deleteByIds(toRemove)
        }
        if (verifiedDeleted == 0) {
            DeletionOutcome.Failed("OS confirmation returned, but files are still present.")
        } else {
            DeletionOutcome.Completed(verifiedDeleted, freed)
        }
    }

    suspend fun renameMediaItem(item: MediaItemEntity, newName: String): Boolean = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isEmpty()) return@withContext false
        val uri = runCatching { Uri.parse(item.contentUri) }.getOrNull() ?: return@withContext false
        val ok = runCatching {
            if (item.mediaId.startsWith("saf_")) {
                DocumentsContract.renameDocument(context.contentResolver, uri, clean) != null
            } else {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, clean)
                }
                context.contentResolver.update(uri, values, null, null) > 0
            }
        }.getOrDefault(false)
        if (ok) {
            db.mediaItemDao().updateDisplayName(item.mediaId, clean)
        }
        ok
    }

    suspend fun findEmptyFolders(): List<EmptyFolderCandidate> = withContext(Dispatchers.IO) {
        val roots = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        )
        val empties = mutableListOf<EmptyFolderCandidate>()
        for (root in roots) {
            if (root == null || !root.exists() || !root.canRead()) continue
            root.listFiles()?.forEach { child ->
                if (child.isDirectory && child.canRead()) {
                    val entries = child.listFiles()
                    if (entries != null && entries.isEmpty()) {
                        empties += EmptyFolderCandidate(child.absolutePath, child.name)
                    }
                }
            }
        }
        empties
    }

    suspend fun exportScanReportJson(): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, "sonic_scan_report_${System.currentTimeMillis()}.json")
            val items = db.mediaItemDao().getAccessiblePaged(limit = 5000, offset = 0)
            val session = db.scanStateDao().getLatestSession()
            val root = JSONObject().apply {
                put("app", "Sonic AI Storage")
                put("exportedAt", System.currentTimeMillis())
                put("indexedItems", items.size)
                if (session != null) {
                    put("lastScanStatus", session.status)
                    put("photosAnalysed", session.photosAnalysed)
                    put("videosAnalysed", session.videosAnalysed)
                    put("audioAnalysed", session.audioAnalysed)
                    put("documentsAnalysed", session.documentsAnalysed)
                    put("duplicatesFound", session.duplicatesFound)
                    put("peakRamMb", session.peakRamMb)
                }
                val arr = JSONArray()
                items.take(1000).forEach { m ->
                    arr.put(
                        JSONObject().apply {
                            put("name", m.displayName)
                            put("kind", m.mediaKind)
                            put("source", m.userCorrectedSource ?: m.sourceAlbum)
                            put("sizeBytes", m.sizeBytes)
                            put("path", m.relativePath)
                            put("needsReview", m.needsReview)
                        }
                    )
                }
                put("sampleItems", arr)
            }
            file.writeText(root.toString(2))
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

    suspend fun clearAppThumbnailCache(): Long = withContext(Dispatchers.IO) {
        var freed = 0L
        context.cacheDir.listFiles()?.forEach { f ->
            if (f.name != "exports") {
                freed += folderSize(f)
                f.deleteRecursively()
            }
        }
        db.vaultMetaDao().clearThumbnailCacheIndex()
        freed
    }

    private fun folderSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { folderSize(it) } ?: 0L
    }
}
