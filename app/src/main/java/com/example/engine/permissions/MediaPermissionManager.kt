package com.example.engine.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat

data class MediaPermissionStatus(
    val hasImages: Boolean,
    val hasVideos: Boolean,
    val hasAudio: Boolean,
    val isPartialVisualAccess: Boolean,
    val hasNotifications: Boolean
) {
    val hasAnyMediaAccess: Boolean get() = hasImages || hasVideos || hasAudio || isPartialVisualAccess
    val hasFullMediaAccess: Boolean get() = hasImages && hasVideos && hasAudio && !isPartialVisualAccess
}

object MediaPermissionManager {
    fun requiredMediaPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
        }
    }

    fun notificationPermissionIfNeeded(): String? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.POST_NOTIFICATIONS
        } else null
    }

    fun checkStatus(context: Context): MediaPermissionStatus {
        fun granted(perm: String): Boolean =
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            granted(Manifest.permission.POST_NOTIFICATIONS)
        } else true

        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                val img = granted(Manifest.permission.READ_MEDIA_IMAGES)
                val vid = granted(Manifest.permission.READ_MEDIA_VIDEO)
                val aud = granted(Manifest.permission.READ_MEDIA_AUDIO)
                val selected = granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                val partial = selected && !(img && vid)
                MediaPermissionStatus(
                    hasImages = img || selected,
                    hasVideos = vid || selected,
                    hasAudio = aud,
                    isPartialVisualAccess = partial,
                    hasNotifications = hasNotif
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                MediaPermissionStatus(
                    hasImages = granted(Manifest.permission.READ_MEDIA_IMAGES),
                    hasVideos = granted(Manifest.permission.READ_MEDIA_VIDEO),
                    hasAudio = granted(Manifest.permission.READ_MEDIA_AUDIO),
                    isPartialVisualAccess = false,
                    hasNotifications = hasNotif
                )
            }
            else -> {
                val legacy = granted(Manifest.permission.READ_EXTERNAL_STORAGE)
                MediaPermissionStatus(
                    hasImages = legacy,
                    hasVideos = legacy,
                    hasAudio = legacy,
                    isPartialVisualAccess = false,
                    hasNotifications = hasNotif
                )
            }
        }
    }

    fun persistTreePermission(context: Context, uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }.onFailure {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }
}
