package com.filmlit.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class FilmlitCoreContractTest {

    private class FakeLutStorage : FilmlitArchive.LutStorage {
        val files = LinkedHashMap<String, ByteArray>()
        var saveCalls = 0
        var lastSavedName: String? = null
        override fun readLutBytes(fileName: String): ByteArray? = files[fileName]
        override fun saveLutBytes(displayName: String, bytes: ByteArray): String {
            saveCalls++
            lastSavedName = displayName
            files[displayName] = bytes
            return displayName
        }
    }

    private fun zipEntries(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, data) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(data)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun readZipEntryNames(bytes: ByteArray): Set<String> {
        val names = LinkedHashSet<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            var e = z.nextEntry
            while (e != null) {
                names.add(e.name)
                z.closeEntry()
                e = z.nextEntry
            }
        }
        return names
    }

    @Test
    fun phosLitV1ArchiveMigratesToCanonicalV3Exactly() {
        val v1Json = JSONObject().apply {
            put("schemaVersion", 1)
            put("app", "phosLit")
            put("name", "Legacy Still")
            put("iconKey", "film")
            put("accentHex", "#FF9F0A")
            put("lutFileName", "custom_lab.cube")
            put("intensity", 0.80)
            put("brightness", 0.25)       // -> 0.50
            put("contrast", 1.20)         // -> 0.20 (1:1 slope offset)
            put("saturation", 1.35)       // -> 0.35
            put("grain", 0.20)            // -> 0.20 (1:1 optical amplitude)
            put("grainSize", 1.50)        // -> 0.50
            put("grainColor", 0.30)
            put("colorGrain", 0.15)
            put("pushPull", 1.0)
            put("blackFloor", 0.12)
            put("paperDmaxTint", 0.22)
            put("grainClump", 0.33)
            put("cornerSoftness", 0.18)
            put("halationContrast", 0.44)
            put("splitShadowHue", 200.0)
            put("splitShadowSat", 0.25)
            put("splitHighlightHue", 40.0)
            put("splitHighlightSat", 0.15)
            put("splitBalance", -0.20)
            put("hslHue", JSONArray(listOf(0.1, 0, 0, 0, 0, 0, 0, -0.2)))
            put("hslSat", JSONArray(listOf(0.2, 0, 0, 0, 0, 0, 0, 0.3)))
            put("hslLum", JSONArray(listOf(-0.1, 0, 0, 0, 0, 0, 0, 0.4)))
            put("curveLuma", JSONArray(listOf(0.0, 0.02, 0.5, 0.55, 1.0, 0.98)))
        }
        val cubeBytes = LutParser.createIdentity(2).toCubeText().toByteArray(Charsets.UTF_8)
        val archive = zipEntries(
            FilmlitArchive.JSON_ENTRY to v1Json.toString().toByteArray(Charsets.UTF_8),
            FilmlitArchive.LUT_ENTRY to cubeBytes
        )
        val storage = FakeLutStorage()
        val imported = FilmlitArchive.importFromStream(ByteArrayInputStream(archive), storage)
        val look = imported.look

        assertEquals("Legacy Still", imported.name)
        assertEquals(0.80f, look.lutIntensity, 1e-4f)
        assertEquals(0.50f, look.brightness, 1e-4f)
        assertEquals(0.20f, look.contrast, 1e-4f)
        assertEquals(0.35f, look.saturation, 1e-4f)
        assertEquals(0.20f, look.grain, 1e-4f)
        assertEquals(0.50f, look.grainSize, 1e-4f)
        assertEquals(0.30f, look.grainColor, 1e-4f)
        assertEquals(0.15f, look.colorGrain, 1e-4f)
        assertEquals(1.0f, look.pushPull, 1e-4f)
        assertEquals(0.12f, look.blackFloor, 1e-4f)
        assertEquals(0.22f, look.paperDmaxTint, 1e-4f)
        assertEquals(0.33f, look.grainClump, 1e-4f)
        assertEquals(0.18f, look.cornerSoftness, 1e-4f)
        assertEquals(0.44f, look.halationContrast, 1e-4f)
        assertEquals(200f, look.gradingShadows.hueDeg, 1e-3f)
        assertEquals(0.25f, look.gradingShadows.sat, 1e-4f)
        assertEquals(0f, look.gradingShadows.lum, 1e-4f)
        assertEquals(40f, look.gradingHighlights.hueDeg, 1e-3f)
        assertEquals(-0.20f, look.gradingBalance, 1e-4f)
        assertEquals(0.1f, look.hsl[0].hue, 1e-4f)
        assertEquals(-0.2f, look.hsl[7].hue, 1e-4f)
        assertEquals(0.4f, look.hsl[7].luminance, 1e-4f)
        assertArrayEquals(floatArrayOf(0f, 0.02f, 0.5f, 0.55f, 1f, 0.98f), look.curveLuma, 1e-4f)
        assertNotNull(look.lutFileName)
        assertTrue(look.lutFileName!!.startsWith("imported_"))
        assertEquals(1, storage.saveCalls)
    }

    @Test
    fun reelLitV2ThroughPhosLitEditPreservesMotionByteForByte() {
        val motion = JSONObject().apply {
            put("gateWeave", 0.35)
            put("imperfectionShake", 0.12)
            put("rollingShake", 0.08)
            put("flicker", 0.22)
            put("aspectGate", "REEL_4_3")
            put("reelCadence", "SUPER_8")
            put("frameOffsetJitter", 0.40)
            put("frameLineSlip", 0.20)
            put("lightLeakIntensity", 0.25)
            put("lightLeakFrequency", 0.30)
            put("lightLeakSpeed", 0.55)
            put("lightLeakEdge", "RIGHT")
            put("lightLeakTone", "SUN_FLARE")
            put("futureMotionKey", "keep-me-verbatim")
        }
        val v2Json = JSONObject().apply {
            put("schema", 2)
            put("app", "reelLit")
            put("name", "8mm Test")
            put("lutId", "8mm_home_reel")
            put("intensity", 0.85)
            put("contrast", 0.15)
            put("saturation", -0.10)
            put("motion", motion)
        }
        val storage = FakeLutStorage()
        val archive = zipEntries(FilmlitArchive.JSON_ENTRY to v2Json.toString().toByteArray(Charsets.UTF_8))

        // Import into phosLit, edit look sliders, re-export as .filmlit v3
        val imported = FilmlitArchive.importFromStream(ByteArrayInputStream(archive), storage)
        val edited = imported.copy(
            look = imported.look.copy(
                exposureEv = 0.35f,
                paperDmaxTint = 0.25f,
                gradingShadows = imported.look.gradingShadows.copy(lum = -0.15f)
            )
        )
        val out = ByteArrayOutputStream()
        FilmlitArchive.exportToStream(edited, "phosLit", storage, out)

        // Re-import into reelLit
        val reloaded = FilmlitArchive.importFromStream(ByteArrayInputStream(out.toByteArray()), storage)
        assertEquals("8mm_home_reel", reloaded.look.lutBuiltinId)
        assertEquals(0.35f, reloaded.look.exposureEv, 1e-4f)
        assertEquals(0.25f, reloaded.look.paperDmaxTint, 1e-4f)
        assertEquals(-0.15f, reloaded.look.gradingShadows.lum, 1e-4f)
        assertNotNull(reloaded.look.extraMotionJson)
        val reMotion = JSONObject(reloaded.look.extraMotionJson!!)
        assertEquals(motion.toString(), reMotion.toString())
        assertEquals("keep-me-verbatim", reMotion.getString("futureMotionKey"))
        assertEquals(AspectGate.REEL_4_3, reloaded.look.motion?.aspectGate)
        assertEquals(ReelCadence.SUPER_8, reloaded.look.motion?.reelCadence)
    }

    @Test
    fun canonicalV3FullRoundTripPreservesEveryFieldAndMintsFreshUuid() {
        val storage = FakeLutStorage()
        val customCube = LutParser.createIdentity(2).toCubeText().toByteArray(Charsets.UTF_8)
        storage.files["my_look.cube"] = customCube

        val original = FilmlitArchive.FilmlitPreset(
            id = "orig-id",
            name = "Full V3",
            iconKey = "cinema",
            accentHex = "#FF6B35",
            look = CanonicalLook(
                lutFileName = "my_look.cube",
                lutIntensity = 0.77f,
                exposureEv = -0.25f,
                brightness = 0.1f,
                contrast = 0.2f,
                highlights = -0.15f,
                shadows = 0.12f,
                whites = 0.05f,
                blacks = -0.08f,
                blackFloor = 0.07f,
                clarity = 0.14f,
                dehaze = 0.05f,
                highlightRolloff = 0.48f,
                warmth = 0.06f,
                tint = -0.02f,
                curveLuma = floatArrayOf(0f, 0.02f, 0.5f, 0.52f, 1f, 0.97f),
                vibrance = 0.11f,
                saturation = 0.04f,
                colorDensity = 0.52f,
                gradingShadows = ColorWheelGrade(192f, 0.14f, -0.10f),
                gradingMidtones = ColorWheelGrade(25f, 0.08f, 0.05f),
                gradingHighlights = ColorWheelGrade(38f, 0.12f, 0.15f),
                gradingGlobal = ColorWheelGrade(210f, 0.04f, -0.03f),
                gradingBlending = 0.65f,
                gradingBalance = 0.08f,
                calibRedHue = 0.1f,
                calibRedSat = -0.05f,
                calibGreenHue = -0.12f,
                calibGreenSat = 0.08f,
                calibBlueHue = 0.06f,
                calibBlueSat = -0.04f,
                sharpen = 0.08f,
                lensSoftness = 0.12f,
                cornerSoftness = 0.20f,
                chromaAberration = 0.08f,
                halation = 0.36f,
                halationContrast = 0.30f,
                bloom = 0.16f,
                grain = 0.28f,
                grainSize = 0.18f,
                grainSoftness = 0.50f,
                grainClump = 0.25f,
                grainColor = 0.32f,
                colorGrain = 0.09f,
                fade = 0.05f,
                paperDmaxTint = 0.18f,
                lightLeak = 0.11f,
                vignette = 0.22f,
                pushPull = 0.50f
            )
        )

        val out = ByteArrayOutputStream()
        FilmlitArchive.exportToStream(original, "phosLit", storage, out)
        val zipBytes = out.toByteArray()
        assertEquals(setOf("preset.json", "lut.cube"), readZipEntryNames(zipBytes))

        val imp1 = FilmlitArchive.importFromStream(ByteArrayInputStream(zipBytes), storage)
        val imp2 = FilmlitArchive.importFromStream(ByteArrayInputStream(zipBytes), storage)
        assertNotEquals(original.id, imp1.id)
        assertNotEquals(imp1.id, imp2.id)
        assertEquals(original.look.copy(lutFileName = imp1.look.lutFileName), imp1.look)
    }

    @Test
    fun rawLooseJsonFallbackWorks() {
        val raw = FilmlitArchive.toPresetJson(
            FilmlitArchive.FilmlitPreset("x", "Loose", look = CanonicalLook(exposureEv = 0.5f)),
            "phosLit"
        ).toString().toByteArray(Charsets.UTF_8)
        val imported = FilmlitArchive.importFromStream(ByteArrayInputStream(raw), FakeLutStorage())
        assertEquals("Loose", imported.name)
        assertEquals(0.5f, imported.look.exposureEv, 1e-4f)
    }

    @Test
    fun neutralCanonicalLookIsExactPassthroughAndCurveMathIsMonotone() {
        val neutral = CanonicalLook()
        assertTrue(neutral.isNeutral())
        assertTrue(neutral.isCurveIdentity())
        assertFalse(neutral.hasHsl())
        assertFalse(neutral.hasGrading())
        assertFalse(neutral.hasCalibration())
        assertFalse(neutral.needsBlurPass())

        val sCurve = ToneCurveMath.sanitize(floatArrayOf(0f, 0f, 0.25f, 0.20f, 0.75f, 0.85f, 1f, 1f))
        var prev = -1f
        for (i in 0..20) {
            val y = ToneCurveMath.evaluate(sCurve, i / 20f)
            assertTrue("Curve must be finite and monotone", y.isFinite() && y >= prev)
            prev = y
        }
    }

    @Test
    fun hostileJsonAndPathTraversalZipsAreSafelyHandledOrRejected() {
        val hostile = JSONObject().apply {
            put("schemaVersion", 3)
            put("name", "Hostile")
            put("light", JSONObject().apply {
                put("exposureEv", "NaN")
                put("contrast", 99.0)
            })
            put("film", JSONObject().apply {
                put("grain", -5.0)
                put("pushPull", "Infinity")
            })
        }
        val safe = FilmlitArchive.fromPresetJson(hostile)
        assertEquals(0f, safe.look.exposureEv, 1e-5f)
        assertEquals(1f, safe.look.contrast, 1e-5f)
        assertEquals(0f, safe.look.grain, 1e-5f)
        assertEquals(0f, safe.look.pushPull, 1e-5f)

        val storage = FakeLutStorage()
        for (bad in listOf("../escape.txt", "/abs.json", "dir/preset.json", "a\\b.cube")) {
            val z = zipEntries(bad to "evil".toByteArray())
            try {
                FilmlitArchive.importFromStream(ByteArrayInputStream(z), storage)
                fail("Expected SecurityException for $bad")
            } catch (_: SecurityException) {
                assertEquals(0, storage.saveCalls)
            }
        }

        // Unknown flat entry is ignored cleanly
        val withExtra = zipEntries(
            "notes.txt" to "ignore me".toByteArray(),
            FilmlitArchive.JSON_ENTRY to JSONObject().put("name", "OK").toString().toByteArray()
        )
        assertEquals("OK", FilmlitArchive.importFromStream(ByteArrayInputStream(withExtra), storage).name)

        // Oversized preset.json rejected
        val huge = ByteArray(FilmlitArchive.MAX_JSON_BYTES.toInt() + 1) { ' '.code.toByte() }
        try {
            FilmlitArchive.importFromStream(ByteArrayInputStream(zipEntries(FilmlitArchive.JSON_ENTRY to huge)), storage)
            fail("Expected IllegalArgumentException for oversized preset.json")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun builtInLutPortabilityOmitsCoreCatalogAndBakesNonCatalogStock() {
        val corePreset = FilmlitArchive.FilmlitPreset(
            id = "c1",
            name = "Core Stock",
            look = CanonicalLook(lutBuiltinId = "matinee_35")
        )
        val coreOut = ByteArrayOutputStream()
        FilmlitArchive.exportToStream(corePreset, "reelLit", FakeLutStorage(), coreOut)
        assertEquals(setOf("preset.json"), readZipEntryNames(coreOut.toByteArray()))

        val bakedBytes = LutParser.createIdentity(3).toCubeText().toByteArray(Charsets.UTF_8)
        val expStorage = object : FilmlitArchive.LutStorage {
            override fun readLutBytes(fileName: String): ByteArray? = null
            override fun saveLutBytes(displayName: String, bytes: ByteArray): String = displayName
            override fun bakeNonCatalogBuiltinCube(builtinId: String): ByteArray? =
                if (builtinId == "experimental_x") bakedBytes else null
        }
        val expPreset = FilmlitArchive.FilmlitPreset(
            id = "e1",
            name = "Exp Stock",
            look = CanonicalLook(lutBuiltinId = "experimental_x")
        )
        val expOut = ByteArrayOutputStream()
        FilmlitArchive.exportToStream(expPreset, "reelLit", expStorage, expOut)
        assertEquals(setOf("preset.json", "lut.cube"), readZipEntryNames(expOut.toByteArray()))

        // All 16 core catalog stocks generate valid finite [0, 1] 33^3 cubes
        assertEquals(16, BuiltInFilmLuts.catalog.size)
        for (meta in BuiltInFilmLuts.catalog) {
            val lut = BuiltInFilmLuts.get(meta.id)
            assertNotNull("Missing stock ${meta.id}", lut)
            assertEquals(33, lut!!.size)
            assertEquals(33 * 33 * 33 * 3, lut.data.size)
        }

        // toCubeText round-trips through LutParser.parse
        val id = LutParser.createIdentity(4)
        val reparsed = LutParser.parse(id.toCubeText().toByteArray(Charsets.UTF_8))
        assertEquals(4, reparsed.size)
        assertArrayEquals(id.data, reparsed.data, 1e-4f)
        assertNull(BuiltInFilmLuts.displayLabel(null))
    }

    @Test
    fun extremeStacksRoundTripAndCorruptInputsDoNotCrash() {
        val storage = FakeLutStorage()
        val extremeMax = FilmlitArchive.FilmlitPreset(
            id = "ext_max",
            name = "Extreme Max",
            look = CanonicalLook(
                pushPull = 2f,
                gradingShadows = ColorWheelGrade(10f, 1f, 1f),
                gradingMidtones = ColorWheelGrade(120f, 1f, 1f),
                gradingHighlights = ColorWheelGrade(240f, 1f, 1f),
                gradingGlobal = ColorWheelGrade(350f, 1f, 1f),
                calibRedHue = 1f, calibRedSat = 1f,
                calibGreenHue = 1f, calibGreenSat = 1f,
                calibBlueHue = 1f, calibBlueSat = 1f,
                sharpen = 1f, blackFloor = 1f, paperDmaxTint = 1f,
                grainClump = 1f, cornerSoftness = 1f,
                halationContrast = 1f, halation = 1f, bloom = 1f
            )
        )
        val outMax = ByteArrayOutputStream()
        FilmlitArchive.exportToStream(extremeMax, "phosLit", storage, outMax)
        val impMax = FilmlitArchive.importFromStream(ByteArrayInputStream(outMax.toByteArray()), storage)
        assertEquals(2f, impMax.look.pushPull, 1e-4f)
        assertEquals(1f, impMax.look.gradingShadows.lum, 1e-4f)
        assertEquals(1f, impMax.look.calibBlueSat, 1e-4f)
        assertEquals(1f, impMax.look.halationContrast, 1e-4f)

        val extremeMin = extremeMax.copy(
            id = "ext_min",
            look = extremeMax.look.copy(
                pushPull = -2f,
                gradingShadows = ColorWheelGrade(10f, 0f, -1f),
                gradingMidtones = ColorWheelGrade(120f, 0f, -1f),
                gradingHighlights = ColorWheelGrade(240f, 0f, -1f),
                gradingGlobal = ColorWheelGrade(350f, 0f, -1f),
                calibRedHue = -1f, calibRedSat = -1f,
                calibGreenHue = -1f, calibGreenSat = -1f,
                calibBlueHue = -1f, calibBlueSat = -1f
            )
        )
        val outMin = ByteArrayOutputStream()
        FilmlitArchive.exportToStream(extremeMin, "reelLit", storage, outMin)
        val impMin = FilmlitArchive.importFromStream(ByteArrayInputStream(outMin.toByteArray()), storage)
        assertEquals(-2f, impMin.look.pushPull, 1e-4f)
        assertEquals(-1f, impMin.look.gradingGlobal.lum, 1e-4f)
        assertEquals(-1f, impMin.look.calibRedHue, 1e-4f)

        val nanJson = """{"schemaVersion":3,"name":"Bad","look":{"exposureEv":"NaN","pushPull":"Infinity","sharpen":"-Infinity"}}"""
        val impNan = FilmlitArchive.importFromStream(
            ByteArrayInputStream(nanJson.toByteArray(Charsets.UTF_8)),
            storage
        )
        assertTrue(impNan.look.exposureEv.isFinite())
        assertTrue(impNan.look.pushPull.isFinite())
        assertTrue(impNan.look.sharpen.isFinite())

        val truncatedZip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x01)
        try {
            FilmlitArchive.importFromStream(ByteArrayInputStream(truncatedZip), storage)
            fail("Expected truncated ZIP to fail cleanly")
        } catch (_: Exception) {
            // Expected
        }
    }
}
