package com.example

import com.example.data.db.MediaKind
import com.example.data.db.SourceAlbum
import com.example.data.db.TagCategory
import com.example.data.preferences.ScanPerformanceProfile
import com.example.data.preferences.SonicAccentPreset
import com.example.data.preferences.SonicSettingsState
import com.example.data.preferences.SonicSurfaceMode
import com.example.engine.analysis.LowRamBitmapSampler
import com.example.engine.analysis.PhotoAnalysisEngine
import com.example.engine.discovery.SourceClassifier
import com.example.engine.search.SmartSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SonicStorageUnitTest {

    @Test
    fun `source classifier separates camera, whatsapp sent received, screenshots, and unknown`() {
        assertEquals(
            SourceAlbum.CAMERA_PHOTOS,
            SourceClassifier.classify(MediaKind.PHOTO, "DCIM/Camera/", "Camera", "IMG_2026.jpg", "image/jpeg")
        )
        assertEquals(
            SourceAlbum.WHATSAPP_SENT_IMAGES,
            SourceClassifier.classify(
                MediaKind.PHOTO,
                "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/",
                "Sent",
                "IMG-WA.jpg",
                "image/jpeg"
            )
        )
        assertEquals(
            SourceAlbum.WHATSAPP_VOICE_NOTES,
            SourceClassifier.classify(
                MediaKind.AUDIO,
                "WhatsApp/Media/WhatsApp Voice Notes/",
                "WhatsApp Voice Notes",
                "PTT-2026.opus",
                "audio/ogg"
            )
        )
        assertEquals(
            SourceAlbum.SCREENSHOTS,
            SourceClassifier.classify(MediaKind.PHOTO, "Pictures/Screenshots/", "Screenshots", "Screenshot_2026.png", "image/png")
        )
        assertEquals(
            SourceAlbum.SCREEN_RECORDINGS,
            SourceClassifier.classify(MediaKind.VIDEO, "Movies/ScreenRecords/", "ScreenRecords", "screenrecording_1.mp4", "video/mp4")
        )
        assertEquals(
            SourceAlbum.UNKNOWN_SOURCE,
            SourceClassifier.classify(MediaKind.PHOTO, "", "", "blob_123.jpg", "image/jpeg")
        )
    }

    @Test
    fun `smart search parser extracts source, tag, kind, size, and duplicate filters`() {
        val q1 = SmartSearchEngine.parseNaturalQuery("Show WhatsApp dog photos")
        assertEquals(MediaKind.PHOTO, q1.kindFilter)
        assertTrue(SourceAlbum.WHATSAPP_IMAGES.name in q1.sourceHints)
        assertTrue("dog" in q1.tagHints)

        val q2 = SmartSearchEngine.parseNaturalQuery("Find large duplicate videos")
        assertEquals(MediaKind.VIDEO, q2.kindFilter)
        assertTrue(q2.onlyDuplicates)
        assertNotNull(q2.minSizeBytes)
    }

    @Test
    fun `ml label mapper classifies animals, places, objects, and documents accurately`() {
        assertEquals("Dogs" to TagCategory.ANIMALS, PhotoAnalysisEngine.mapMlLabelToSonicTag("Golden Retriever Dog"))
        assertEquals("Beach" to TagCategory.PLACES, PhotoAnalysisEngine.mapMlLabelToSonicTag("Sandy Beach"))
        assertEquals("Food" to TagCategory.OBJECTS, PhotoAnalysisEngine.mapMlLabelToSonicTag("Pizza Meal"))
        assertEquals("Printed Documents" to TagCategory.DOCUMENTS, PhotoAnalysisEngine.mapMlLabelToSonicTag("Paper Document"))
    }

    @Test
    fun `hamming distance accurately scores identical and divergent 64-bit hashes`() {
        val h1 = 0x0F0F0F0F0F0F0F0FL
        val h2 = 0x0F0F0F0F0F0F0F0EL
        val h3 = -0x0F0F0F0F0F0F0F10L
        assertEquals(0, LowRamBitmapSampler.hammingDistance(h1, h1))
        assertEquals(1, LowRamBitmapSampler.hammingDistance(h1, h2))
        assertTrue(LowRamBitmapSampler.hammingDistance(h1, h3) > 10)
    }

    @Test
    fun `sonic settings json export and import round trip preserves customization`() {
        val original = SonicSettingsState(
            surfaceMode = SonicSurfaceMode.AMOLED_BLACK,
            accentPreset = SonicAccentPreset.EMERALD_PULSE,
            scanProfile = ScanPerformanceProfile.BALANCED,
            appLockEnabled = true
        )
        val restored = SonicSettingsState.fromJsonString(original.toJsonString())
        assertEquals(original.surfaceMode, restored?.surfaceMode)
        assertEquals(original.accentPreset, restored?.accentPreset)
        assertEquals(original.scanProfile, restored?.scanProfile)
        assertEquals(original.appLockEnabled, restored?.appLockEnabled)
    }
}
