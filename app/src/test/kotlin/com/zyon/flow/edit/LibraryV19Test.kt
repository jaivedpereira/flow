package com.zyon.flow.edit

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LibraryV19Test {

    // ---- ExportProfile & ExportSettings ----

    @Test
    fun exportSettings_stripExifDefaultsFalse_andBuiltInProfilesMatchSpec() {
        val defaults = ExportSettings()
        assertFalse(defaults.stripExif)

        val builtIn = ExportProfileStore.BUILT_IN
        assertEquals(3, builtIn.size)

        val original = builtIn[0]
        assertEquals("Original · Full", original.name)
        assertEquals(ExportFormat.JPEG, original.settings.format)
        assertEquals(95, original.settings.quality)
        assertEquals(ExportSize.ORIGINAL, original.settings.size)
        assertFalse(original.settings.stripExif)
        assertNull(original.aspect)
        assertTrue(original.builtIn)

        val ig = builtIn[1]
        assertEquals("Instagram 4:5", ig.name)
        assertEquals(ExportFormat.JPEG, ig.settings.format)
        assertEquals(90, ig.settings.quality)
        assertEquals(ExportSize.PX_1080, ig.settings.size)
        assertTrue(ig.settings.stripExif)
        assertEquals(CropRatio.PORTRAIT, ig.aspect)
        assertTrue(ig.summary().contains("4:5"))
        assertTrue(ig.summary().contains("No EXIF"))

        val web = builtIn[2]
        assertEquals("Web · WebP", web.name)
        assertEquals(ExportFormat.WEBP, web.settings.format)
        assertEquals(85, web.settings.quality)
        assertEquals(ExportSize.PX_2048, web.settings.size)
        assertTrue(web.settings.stripExif)
        assertNull(web.aspect)
    }

    @Test
    fun exportProfile_jsonRoundTrip_preservesAllFields() {
        val withAspect = ExportProfile(
            id = "custom_1",
            name = "Print Matte",
            settings = ExportSettings(
                format = ExportFormat.PNG,
                quality = 100,
                size = ExportSize.PX_3000,
                stripExif = true,
            ),
            aspect = CropRatio.CLASSIC,
            builtIn = false,
        )
        val withoutAspect = ExportProfile(
            id = "custom_2",
            name = "Client WebP",
            settings = ExportSettings(
                format = ExportFormat.WEBP,
                quality = 82,
                size = ExportSize.PX_2048,
                stripExif = false,
            ),
            aspect = null,
            builtIn = false,
        )

        val encoded = ExportProfileStore.encodeList(listOf(withAspect, withoutAspect))
        val decoded = ExportProfileStore.decodeList(encoded)
        assertEquals(listOf(withAspect, withoutAspect), decoded)

        val single = ExportProfileStore.fromJson(ExportProfileStore.toJson(withAspect))
        assertEquals(withAspect, single)
    }

    @Test
    fun exportProfile_malformedJsonHandledSafely() {
        assertTrue(ExportProfileStore.decodeList(null).isEmpty())
        assertTrue(ExportProfileStore.decodeList("").isEmpty())
        assertTrue(ExportProfileStore.decodeList("{not-valid").isEmpty())
        assertNull(ExportProfileStore.fromJson(JSONObject().put("id", "").put("name", "Bad")))
        assertNull(ExportProfileStore.fromJson(JSONObject().put("id", "x").put("name", "")))

        // Unknown enum values degrade safely to defaults rather than crashing.
        val degraded = ExportProfileStore.fromJson(
            JSONObject()
                .put("id", "c1")
                .put("name", "Legacy")
                .put("format", "AVIF_FUTURE")
                .put("quality", 150)
                .put("size", "PX_99999")
                .put("aspect", "UNKNOWN_RATIO"),
        )
        assertNotNull(degraded)
        assertEquals(ExportFormat.JPEG, degraded!!.settings.format)
        assertEquals(100, degraded.settings.quality)
        assertEquals(ExportSize.ORIGINAL, degraded.settings.size)
        assertNull(degraded.aspect)
    }

    // ---- ThumbDiskCache ----

    @Test
    fun thumbDiskCache_keyFormatAndParse() {
        val name = ThumbDiskCache.keyFileName(42L, 1700000123L)
        assertEquals("42_1700000123.jpg", name)
        assertEquals(42L to 1700000123L, ThumbDiskCache.parseKey(name))

        assertNull(ThumbDiskCache.parseKey("42_1700000123.tmp"))
        assertNull(ThumbDiskCache.parseKey("random.jpg"))
        assertNull(ThumbDiskCache.parseKey("_123.jpg"))
        assertNull(ThumbDiskCache.parseKey("42_.jpg"))
        assertNull(ThumbDiskCache.parseKey("abc_123.jpg"))
    }

    @Test
    fun thumbDiskCache_evictToBudget_evictsOldestModifiedFirst() {
        val dir = Files.createTempDirectory("flow_thumbs_lru_test").toFile()
        try {
            val f1 = writeSizedFile(dir, ThumbDiskCache.keyFileName(1L, 100L), 400, mtime = 1000L)
            val f2 = writeSizedFile(dir, ThumbDiskCache.keyFileName(2L, 200L), 400, mtime = 2000L)
            val f3 = writeSizedFile(dir, ThumbDiskCache.keyFileName(3L, 300L), 400, mtime = 3000L)

            assertEquals(1200L, ThumbDiskCache.dirSizeBytes(dir))

            // Cap at 850 bytes -> only oldest file (f1) must be evicted.
            val freed = ThumbDiskCache.evictToBudget(dir, maxBytes = 850L)
            assertEquals(400L, freed)
            assertFalse(f1.exists())
            assertTrue(f2.exists())
            assertTrue(f3.exists())
            assertEquals(800L, ThumbDiskCache.dirSizeBytes(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun thumbDiskCache_pruneStale_keepsOnlyCurrentProjectStamps() {
        val dir = Files.createTempDirectory("flow_thumbs_prune_test").toFile()
        try {
            val keep = writeSizedFile(dir, ThumbDiskCache.keyFileName(10L, 500L), 250, mtime = 1000L)
            val oldStamp = writeSizedFile(dir, ThumbDiskCache.keyFileName(10L, 400L), 250, mtime = 900L)
            val deletedProject = writeSizedFile(dir, ThumbDiskCache.keyFileName(99L, 100L), 300, mtime = 800L)
            val leftoverTmp = writeSizedFile(dir, "10_500.jpg.tmp", 120, mtime = 700L)

            val freed = ThumbDiskCache.pruneStale(dir, mapOf(10L to 500L))
            assertEquals(250L + 300L + 120L, freed)
            assertTrue(keep.exists())
            assertFalse(oldStamp.exists())
            assertFalse(deletedProject.exists())
            assertFalse(leftoverTmp.exists())

            val cleared = ThumbDiskCache.clearDir(dir)
            assertEquals(250L, cleared)
            assertEquals(0L, ThumbDiskCache.dirSizeBytes(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun writeSizedFile(dir: File, name: String, bytes: Int, mtime: Long): File {
        val f = File(dir, name)
        f.writeBytes(ByteArray(bytes) { 0x5A })
        f.setLastModified(mtime)
        return f
    }
}
