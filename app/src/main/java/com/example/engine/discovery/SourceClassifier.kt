package com.example.engine.discovery

import com.example.data.db.MediaKind
import com.example.data.db.SourceAlbum

object SourceClassifier {
    fun classify(
        kind: MediaKind,
        relativePath: String,
        bucketName: String,
        displayName: String,
        mimeType: String
    ): SourceAlbum {
        val path = relativePath.lowercase()
        val bucket = bucketName.lowercase()
        val name = displayName.lowercase()
        val mime = mimeType.lowercase()

        val isWhatsApp = "whatsapp" in path || "whatsapp" in bucket
        val isSent = "/sent" in path || "\\sent" in path || bucket == "sent"
        val isEdited = "edited" in path || "snapseed" in path || "lightroom" in path ||
            "picsart" in path || "inshot" in path || "capcut" in path ||
            "kinemaster" in path || name.contains("edited") || name.contains("_edit")
        val isTelegram = "telegram" in path || "telegram" in bucket
        val isBluetooth = "bluetooth" in path || "nearby" in path || "shareme" in path ||
            "quickshare" in path || "xender" in path || "shareit" in path
        val isDownload = "download" in path || bucket == "downloads" || bucket == "download"
        val isSocial = "instagram" in path || "facebook" in path || "snapchat" in path ||
            "twitter" in path || "reddit" in path || "pinterest" in path || "threads" in path
        val isScreenshot = "screenshot" in path || "screenshots" in bucket || name.startsWith("screenshot")
        val isScreenRecording = "screenrecord" in path || "screen_record" in path ||
            "screen recording" in path || name.startsWith("screenrecording") ||
            name.startsWith("screen_recording") || "azrecorder" in path
        val isCamera = "dcim/camera" in path || "dcim" in path && !isScreenshot ||
            bucket == "camera" || name.startsWith("img_") && "dcim" in path

        return when (kind) {
            MediaKind.PHOTO -> when {
                isWhatsApp && ("sticker" in path || mime == "image/webp" && "whatsapp" in path) ->
                    SourceAlbum.WHATSAPP_STICKERS
                isWhatsApp && isSent -> SourceAlbum.WHATSAPP_SENT_IMAGES
                isWhatsApp && isEdited -> SourceAlbum.WHATSAPP_EDITED
                isWhatsApp && ("whatsapp images" in path || "private" in path) ->
                    SourceAlbum.WHATSAPP_RECEIVED_IMAGES
                isWhatsApp -> SourceAlbum.WHATSAPP_IMAGES
                isScreenshot -> SourceAlbum.SCREENSHOTS
                isCamera -> SourceAlbum.CAMERA_PHOTOS
                isEdited -> SourceAlbum.EDITED_PHOTOS
                isTelegram -> SourceAlbum.TELEGRAM_IMAGES
                isSocial -> SourceAlbum.SOCIAL_MEDIA_IMAGES
                isBluetooth -> SourceAlbum.BLUETOOTH_SHARED_IMAGES
                isDownload -> SourceAlbum.DOWNLOADED_IMAGES
                path.isBlank() && bucket.isBlank() -> SourceAlbum.UNKNOWN_SOURCE
                else -> SourceAlbum.OTHER_IMAGES
            }

            MediaKind.VIDEO -> when {
                isWhatsApp && ("animated gif" in path || "gifs" in path) -> SourceAlbum.WHATSAPP_GIFS
                isWhatsApp && isSent -> SourceAlbum.WHATSAPP_SENT_VIDEOS
                isWhatsApp && isEdited -> SourceAlbum.WHATSAPP_EDITED
                isWhatsApp && ("whatsapp video" in path || "private" in path) ->
                    SourceAlbum.WHATSAPP_RECEIVED_VIDEOS
                isWhatsApp -> SourceAlbum.WHATSAPP_VIDEOS
                isScreenRecording -> SourceAlbum.SCREEN_RECORDINGS
                isCamera -> SourceAlbum.CAMERA_VIDEOS
                isEdited -> SourceAlbum.EDITED_VIDEOS
                "movies" in path || bucket == "movies" || "films" in path -> SourceAlbum.MOVIES
                isSocial -> SourceAlbum.SOCIAL_MEDIA_VIDEOS
                isBluetooth -> SourceAlbum.BLUETOOTH_SHARED_VIDEOS
                isDownload -> SourceAlbum.DOWNLOADED_VIDEOS
                path.isBlank() && bucket.isBlank() -> SourceAlbum.UNKNOWN_SOURCE
                else -> SourceAlbum.OTHER_VIDEOS
            }

            MediaKind.AUDIO -> when {
                isWhatsApp && ("voice" in path || mime == "audio/ogg" || name.startsWith("ptt-")) ->
                    SourceAlbum.WHATSAPP_VOICE_NOTES
                isWhatsApp -> SourceAlbum.WHATSAPP_AUDIO
                "voice" in path || "voicenote" in path || name.startsWith("ptt") -> SourceAlbum.VOICE_NOTES
                "record" in path || "soundrecorder" in path -> SourceAlbum.RECORDED_AUDIO
                "ringtone" in path -> SourceAlbum.RINGTONES
                "podcast" in path -> SourceAlbum.PODCASTS
                isDownload -> SourceAlbum.DOWNLOADED_SONGS
                "music" in path || bucket == "music" -> SourceAlbum.MUSIC
                path.isBlank() && bucket.isBlank() -> SourceAlbum.UNKNOWN_SOURCE
                else -> SourceAlbum.OTHER_AUDIO
            }

            MediaKind.DOCUMENT -> when {
                isWhatsApp -> SourceAlbum.WHATSAPP_DOCUMENTS
                "receipt" in name -> SourceAlbum.DOC_RECEIPTS
                "bill" in name || "invoice" in name -> SourceAlbum.DOC_BILLS
                "certificate" in name || "cert_" in name -> SourceAlbum.DOC_CERTIFICATES
                "note" in name -> SourceAlbum.DOC_NOTES
                name.endsWith(".pdf") || mime == "application/pdf" -> SourceAlbum.DOC_PDF
                name.endsWith(".apk") || mime == "application/vnd.android.package-archive" -> SourceAlbum.DOC_APK
                name.endsWith(".zip") || name.endsWith(".rar") || name.endsWith(".7z") -> SourceAlbum.DOC_ZIP
                name.endsWith(".doc") || name.endsWith(".docx") -> SourceAlbum.DOC_WORD
                name.endsWith(".xls") || name.endsWith(".xlsx") || name.endsWith(".csv") -> SourceAlbum.DOC_EXCEL
                name.endsWith(".ppt") || name.endsWith(".pptx") -> SourceAlbum.DOC_PPT
                name.endsWith(".txt") || mime == "text/plain" -> SourceAlbum.DOC_TXT
                else -> SourceAlbum.OTHER_DOCUMENTS
            }
        }
    }
}
