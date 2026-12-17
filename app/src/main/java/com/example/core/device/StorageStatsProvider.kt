package com.example.core.device

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import java.io.File
import java.util.UUID

data class VolumeStorageInfo(
    val label: String,
    val path: String,
    val isRemovable: Boolean,
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long
)

data class RealDeviceStorageSnapshot(
    val primaryTotalBytes: Long,
    val primaryUsedBytes: Long,
    val primaryFreeBytes: Long,
    val volumes: List<VolumeStorageInfo>,
    val sdCardInfo: VolumeStorageInfo?
)

class StorageStatsProvider(private val context: Context) {
    fun readSnapshot(): RealDeviceStorageSnapshot {
        val volumes = mutableListOf<VolumeStorageInfo>()

        // Primary internal shared storage
        val internalDir = Environment.getExternalStorageDirectory()
        val (primaryTotal, primaryFree) = readTotalAndFree(internalDir)
        val primaryUsed = (primaryTotal - primaryFree).coerceAtLeast(0L)
        volumes += VolumeStorageInfo(
            label = "Internal Storage",
            path = internalDir.absolutePath,
            isRemovable = false,
            totalBytes = primaryTotal,
            usedBytes = primaryUsed,
            freeBytes = primaryFree
        )

        // Check removable SD card / secondary volumes via StorageManager & getExternalFilesDirs
        var sdCard: VolumeStorageInfo? = null
        val externalDirs = context.getExternalFilesDirs(null)
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        externalDirs.drop(1).filterNotNull().forEachIndexed { idx, dir ->
            val rootPath = dir.absolutePath.substringBefore("/Android/")
            val rootFile = File(rootPath)
            if (rootFile.exists()) {
                val isRemovable = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        storageManager.getStorageVolume(rootFile)?.isRemovable == true
                    } else {
                        Environment.isExternalStorageRemovable(rootFile)
                    }
                }.getOrDefault(true)
                val (total, free) = readStatFs(rootFile)
                if (total > 0L) {
                    val info = VolumeStorageInfo(
                        label = if (isRemovable) "SD Card" else "Volume ${idx + 2}",
                        path = rootPath,
                        isRemovable = isRemovable,
                        totalBytes = total,
                        usedBytes = (total - free).coerceAtLeast(0L),
                        freeBytes = free
                    )
                    volumes += info
                    if (isRemovable && sdCard == null) {
                        sdCard = info
                    }
                }
            }
        }

        return RealDeviceStorageSnapshot(
            primaryTotalBytes = primaryTotal,
            primaryUsedBytes = primaryUsed,
            primaryFreeBytes = primaryFree,
            volumes = volumes,
            sdCardInfo = sdCard
        )
    }

    private fun readTotalAndFree(dir: File): Pair<Long, Long> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val statsResult = runCatching {
                val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
                val uuid: UUID = StorageManager.UUID_DEFAULT
                val total = ssm.getTotalBytes(uuid)
                val free = ssm.getFreeBytes(uuid)
                if (total > 0L) total to free else null
            }.getOrNull()
            if (statsResult != null) return statsResult
        }
        return readStatFs(dir)
    }

    private fun readStatFs(dir: File): Pair<Long, Long> {
        return runCatching {
            val stat = StatFs(dir.absolutePath)
            stat.totalBytes to stat.availableBytes
        }.getOrDefault(0L to 0L)
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIdx = 0
    while (value >= 1024.0 && unitIdx < units.lastIndex) {
        value /= 1024.0
        unitIdx++
    }
    return if (unitIdx <= 1) {
        "${value.toLong()} ${units[unitIdx]}"
    } else {
        String.format("%.2f %s", value, units[unitIdx])
    }
}
