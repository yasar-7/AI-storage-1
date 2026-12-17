package com.example.engine.analysis

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.data.db.ConfidenceTier
import com.example.data.db.FaceAssignmentEntity
import com.example.data.db.FaceGroupEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaTagEntity
import com.example.data.db.SonicDatabase
import com.example.data.db.SourceAlbum
import com.example.data.db.TagCategory
import com.example.data.db.TagOrigin
import com.example.data.preferences.ScanPerformanceProfile
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.min

data class PhotoAnalysisResult(
    val updatedItem: MediaItemEntity,
    val tags: List<MediaTagEntity>
)

class PhotoAnalysisEngine(
    private val context: Context,
    private val db: SonicDatabase
) {
    private var labeler: ImageLabeler? = null
    private var faceDetector: FaceDetector? = null
    private var textRecognizer: TextRecognizer? = null

    private fun getOrCreateLabeler(): ImageLabeler {
        return labeler ?: ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.45f)
                .build()
        ).also { labeler = it }
    }

    private fun getOrCreateFaceDetector(): FaceDetector {
        return faceDetector ?: FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.15f)
                .build()
        ).also { faceDetector = it }
    }

    private fun getOrCreateTextRecognizer(): TextRecognizer {
        return textRecognizer ?: TextRecognition.getClient(
            TextRecognizerOptions.DEFAULT_OPTIONS
        ).also { textRecognizer = it }
    }

    fun releaseModels() {
        runCatching { labeler?.close() }
        runCatching { faceDetector?.close() }
        runCatching { textRecognizer?.close() }
        labeler = null
        faceDetector = null
        textRecognizer = null
    }

    suspend fun analyzePhoto(
        item: MediaItemEntity,
        profile: ScanPerformanceProfile,
        faceAnalysisEnabled: Boolean,
        ocrEnabled: Boolean
    ): PhotoAnalysisResult {
        val uri = Uri.parse(item.contentUri)
        val useRgb565 = profile == ScanPerformanceProfile.LOW_RAM
        val metrics = LowRamBitmapSampler.inspectPhoto(
            context = context,
            uri = uri,
            targetMaxDim = profile.maxThumbnailDim,
            lowRamRgb565 = useRgb565
        )

        if (metrics == null) {
            return PhotoAnalysisResult(
                updatedItem = item.copy(
                    isCorrupted = true,
                    isAnalyzed = true,
                    needsReview = true,
                    lastAnalyzedAt = System.currentTimeMillis()
                ),
                tags = emptyList()
            )
        }

        val bitmap = metrics.bitmap
        val tags = mutableListOf<MediaTagEntity>()

        try {
            val width = if (item.width > 0) item.width else metrics.originalWidth
            val height = if (item.height > 0) item.height else metrics.originalHeight
            val minSide = min(width, height)
            val isLowRes = minSide in 1 until 480
            val isEdited = item.sourceAlbum == SourceAlbum.EDITED_PHOTOS.name ||
                item.sourceAlbum == SourceAlbum.WHATSAPP_EDITED.name ||
                metrics.isEditedByExif

            // Stage A: Technical & structural photo tags
            if (item.sourceAlbum == SourceAlbum.SCREENSHOTS.name) {
                tags += highTag(item.mediaId, "Screenshot", TagCategory.OTHER, 0.96f, TagOrigin.RULE_ENGINE)
            }
            if (isEdited) {
                tags += highTag(item.mediaId, "Edited", TagCategory.OTHER, 0.88f, TagOrigin.RULE_ENGINE)
            }
            if (metrics.isBlurry) {
                tags += highTag(item.mediaId, "Blurry", TagCategory.OTHER, 0.84f, TagOrigin.RULE_ENGINE)
            }
            if (isLowRes) {
                tags += highTag(item.mediaId, "Low Resolution", TagCategory.OTHER, 0.90f, TagOrigin.RULE_ENGINE)
            }
            if (width >= 1080 && height >= 1920 && abs((height.toFloat() / width.toFloat()) - 1.77f) < 0.3f &&
                item.sourceAlbum == SourceAlbum.DOWNLOADED_IMAGES.name
            ) {
                tags += mediumTag(item.mediaId, "Wallpaper", TagCategory.OTHER, 0.68f, TagOrigin.RULE_ENGINE)
            }

            // Stage B: Lazy on-device ML Kit Image Labeling on tiny sampled bitmap
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val mlLabels = runCatching { getOrCreateLabeler().process(inputImage).awaitTask() }
                .getOrDefault(emptyList())

            for (label in mlLabels.take(6)) {
                val mapped = mapMlLabelToSonicTag(label.text)
                if (mapped != null) {
                    val tier = tierFor(label.confidence)
                    tags += MediaTagEntity(
                        mediaId = item.mediaId,
                        tag = mapped.first,
                        category = mapped.second.name,
                        confidence = label.confidence,
                        confidenceTier = tier.name,
                        origin = TagOrigin.ON_DEVICE_ML.name
                    )
                }
            }

            // Stage C1: Optional local Face Detection & clustering
            if ((faceAnalysisEnabled && profile != ScanPerformanceProfile.LOW_RAM) ||
                (faceAnalysisEnabled && (item.sourceAlbum in listOf(
                    SourceAlbum.CAMERA_PHOTOS.name,
                    SourceAlbum.WHATSAPP_IMAGES.name,
                    SourceAlbum.WHATSAPP_RECEIVED_IMAGES.name
                ) || "selfie" in item.displayName.lowercase()))
            ) {
                val faces = runCatching { getOrCreateFaceDetector().process(inputImage).awaitTask() }
                    .getOrDefault(emptyList())
                if (faces.isNotEmpty()) {
                    when {
                        faces.size >= 5 -> tags += highTag(item.mediaId, "Crowd", TagCategory.PEOPLE, 0.88f, TagOrigin.ON_DEVICE_ML)
                        faces.size >= 2 -> tags += highTag(item.mediaId, "Group Photo", TagCategory.PEOPLE, 0.90f, TagOrigin.ON_DEVICE_ML)
                        else -> {
                            tags += highTag(item.mediaId, "Person", TagCategory.PEOPLE, 0.90f, TagOrigin.ON_DEVICE_ML)
                            val box = faces.first().boundingBox
                            val areaRatio = (box.width() * box.height()).toFloat() / (bitmap.width * bitmap.height).coerceAtLeast(1)
                            if (areaRatio > 0.16f) {
                                tags += mediumTag(item.mediaId, "Portrait", TagCategory.PEOPLE, 0.74f, TagOrigin.ON_DEVICE_ML)
                            }
                            if ("front" in item.cameraMakeModel.lowercase() || "selfie" in item.displayName.lowercase()) {
                                tags += highTag(item.mediaId, "Selfie", TagCategory.PEOPLE, 0.84f, TagOrigin.RULE_ENGINE)
                            }
                        }
                    }
                    assignLocalFaceGroup(item.mediaId, bitmap, faces.first().boundingBox)
                }
            }

            // Stage C2: Optional OCR & Document Detection
            if (ocrEnabled || profile == ScanPerformanceProfile.DETAILED ||
                item.sourceAlbum == SourceAlbum.WHATSAPP_IMAGES.name ||
                item.sourceAlbum == SourceAlbum.SCREENSHOTS.name
            ) {
                val textResult = runCatching { getOrCreateTextRecognizer().process(inputImage).awaitTask() }
                    .getOrNull()
                val text = textResult?.text.orEmpty()
                if (text.length >= 28) {
                    val docTag = classifyDocumentText(text)
                    tags += highTag(item.mediaId, docTag, TagCategory.DOCUMENTS, 0.83f, TagOrigin.OCR_LOCAL)
                }
            }

            // Stage E: Apply user correction hints for this folder without overwriting explicit user tags
            val folderCorrections = db.vaultMetaDao().getCorrectionsForFolder(item.relativePath)
            val rejectedTags = folderCorrections
                .filter { it.correctionType == "REJECT_TAG" }
                .map { it.originalValue.lowercase() }
                .toSet()

            val filteredTags = tags
                .filterNot { it.tag.lowercase() in rejectedTags }
                .distinctBy { it.tag.lowercase() }

            val hasConfirmedTag = filteredTags.any { it.confidenceTier == ConfidenceTier.HIGH.name }
            val hasOnlyLowOrEmpty = filteredTags.isEmpty() || filteredTags.all {
                it.confidenceTier == ConfidenceTier.LOW.name || it.confidenceTier == ConfidenceTier.NEEDS_REVIEW.name
            }

            val updated = item.copy(
                width = width,
                height = height,
                cameraMakeModel = metrics.cameraMakeModel,
                pHash64 = metrics.pHash64,
                isEdited = isEdited,
                isBlurry = metrics.isBlurry,
                isLowResolution = isLowRes,
                qualityScore = metrics.qualityScore,
                isAnalyzed = true,
                needsReview = !hasConfirmedTag && hasOnlyLowOrEmpty,
                lastAnalyzedAt = System.currentTimeMillis()
            )

            return PhotoAnalysisResult(updatedItem = updated, tags = filteredTags)
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun assignLocalFaceGroup(
        mediaId: String,
        bitmap: Bitmap,
        box: android.graphics.Rect
    ) {
        val cx = box.centerX().coerceIn(0, bitmap.width - 1)
        val cy = box.centerY().coerceIn(0, bitmap.height - 1)
        val pixel = bitmap.getPixel(cx, cy)
        val r = ((pixel shr 16) and 0xFF) / 32
        val g = ((pixel shr 8) and 0xFF) / 32
        val b = (pixel and 0xFF) / 32
        val aspectBucket = ((box.width().toFloat() / box.height().coerceAtLeast(1)) * 10).toInt().coerceIn(5, 15)
        val signature = "fg_${r}_${g}_${b}_$aspectBucket"

        val faceDao = db.faceGroupDao()
        val groupId = "person_$signature"
        val existingCount = faceDao.countMembers(groupId)
        if (existingCount == 0) {
            faceDao.upsertGroups(
                listOf(
                    FaceGroupEntity(
                        faceGroupId = groupId,
                        label = "Person ${signature.takeLast(4).uppercase()}",
                        isNamed = false,
                        representativeMediaId = mediaId,
                        memberCount = 1,
                        signatureVector = signature
                    )
                )
            )
        } else {
            faceDao.updateMemberCount(groupId, existingCount + 1)
        }
        faceDao.upsertAssignments(listOf(FaceAssignmentEntity(mediaId, groupId, 0.78f)))
    }

    private fun classifyDocumentText(raw: String): String {
        val text = raw.lowercase()
        return when {
            "invoice" in text || "total" in text && ("tax" in text || "gst" in text || "amount" in text) -> "Receipts"
            "bill" in text || "due date" in text || "electricity" in text || "statement" in text -> "Bills"
            "certificate" in text || "awarded" in text || "diploma" in text || "degree" in text -> "Certificates"
            "identity" in text || "passport" in text || "license" in text || "aadhaar" in text || "pan " in text -> "ID Cards"
            "note" in text || "todo" in text || "lecture" in text || "chapter" in text -> "Notes"
            else -> "Printed Documents"
        }
    }

    private fun tierFor(conf: Float): ConfidenceTier = when {
        conf >= 0.78f -> ConfidenceTier.HIGH
        conf >= 0.56f -> ConfidenceTier.MEDIUM
        else -> ConfidenceTier.NEEDS_REVIEW
    }

    private fun highTag(id: String, tag: String, cat: TagCategory, conf: Float, origin: TagOrigin) =
        MediaTagEntity(id, tag, cat.name, conf, ConfidenceTier.HIGH.name, origin.name)

    private fun mediumTag(id: String, tag: String, cat: TagCategory, conf: Float, origin: TagOrigin) =
        MediaTagEntity(id, tag, cat.name, conf, ConfidenceTier.MEDIUM.name, origin.name)

    companion object {
        fun mapMlLabelToSonicTag(rawLabel: String): Pair<String, TagCategory>? {
            val l = rawLabel.lowercase()
            return when {
                "dog" in l || "puppy" in l -> "Dogs" to TagCategory.ANIMALS
                "cat" in l || "kitten" in l -> "Cats" to TagCategory.ANIMALS
                "bird" in l -> "Birds" to TagCategory.ANIMALS
                "pet" in l -> "Pets" to TagCategory.ANIMALS
                "animal" in l || "wildlife" in l || "horse" in l || "deer" in l -> "Wildlife" to TagCategory.ANIMALS
                "person" in l || "human" in l || "smile" in l || "face" in l -> "Person" to TagCategory.PEOPLE
                "selfie" in l -> "Selfie" to TagCategory.PEOPLE
                "crowd" in l || "audience" in l -> "Crowd" to TagCategory.PEOPLE
                "beach" in l || "ocean" in l || "sea" in l || "sand" in l -> "Beach" to TagCategory.PLACES
                "mountain" in l || "hill" in l || "peak" in l -> "Mountain" to TagCategory.PLACES
                "road" in l || "highway" in l || "street" in l -> "Road" to TagCategory.PLACES
                "building" in l || "architecture" in l || "skyscraper" in l -> "Buildings" to TagCategory.PLACES
                "tree" in l || "forest" in l || "flower" in l || "plant" in l || "sky" in l -> "Nature" to TagCategory.PLACES
                "room" in l || "bed" in l || "kitchen" in l || "couch" in l -> "Home" to TagCategory.PLACES
                "desk" in l || "office" in l || "meeting" in l -> "Office" to TagCategory.PLACES
                "car" in l || "vehicle" in l || "sedan" in l || "suv" in l -> "Cars" to TagCategory.OBJECTS
                "motorcycle" in l || "bicycle" in l || "bike" in l -> "Bikes" to TagCategory.OBJECTS
                "phone" in l || "laptop" in l || "computer" in l || "monitor" in l || "electronic" in l -> "Electronics" to TagCategory.OBJECTS
                "food" in l || "meal" in l || "dish" in l || "pizza" in l || "cake" in l || "fruit" in l -> "Food" to TagCategory.OBJECTS
                "shirt" in l || "dress" in l || "shoe" in l || "clothing" in l || "fashion" in l -> "Clothes" to TagCategory.OBJECTS
                "chair" in l || "table" in l || "furniture" in l || "sofa" in l -> "Furniture" to TagCategory.OBJECTS
                "document" in l || "paper" in l || "book" in l || "text" in l -> "Printed Documents" to TagCategory.DOCUMENTS
                "poster" in l -> "Poster" to TagCategory.OTHER
                else -> null
            }
        }
    }
}

suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { e ->
        if (cont.isActive) cont.resumeWithException(e)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}
