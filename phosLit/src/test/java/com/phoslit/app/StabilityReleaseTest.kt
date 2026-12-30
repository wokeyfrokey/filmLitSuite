package com.phoslit.app

import com.phoslit.app.core.LookParams
import com.phoslit.app.core.ToneCurveMath
import com.phoslit.app.templates.FilmTemplate
import com.phoslit.app.templates.PresetArchive
import com.phoslit.app.templates.TemplateStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class StabilityReleaseTest {

    private val noopStorage = object : PresetArchive.PresetLutStorage {
        override fun readLutBytes(fileName: String): ByteArray? = null
        override fun saveLutBytes(displayName: String, bytes: ByteArray): String = displayName
    }

    @Test
    fun filmTemplateDeepCopyIsolatesAllMutableArrays() {
        val original = FilmTemplate(
            id = "orig",
            name = "35mm Pierce",
            iconKey = "film",
            accentHex = "#FF9F0A",
            lutFileName = "builtin:matinee_35",
            intensity = 0.58f,
            grain = 0.28f,
            halation = 0.36f,
            vignette = 0.22f
        )
        val dup = original.deepCopy(id = "dup", name = "35mm Pierce Copy")
        dup.hslHue[0] = 0.9f
        dup.hslSat[0] = 0.8f
        dup.hslLum[0] = -0.7f
        dup.curveLuma[1] = 0.5f
        dup.curveRed[1] = 0.4f
        dup.curveGreen[1] = 0.3f
        dup.curveBlue[1] = 0.2f

        assertEquals(0f, original.hslHue[0], 1e-5f)
        assertEquals(0f, original.hslSat[0], 1e-5f)
        assertEquals(0f, original.hslLum[0], 1e-5f)
        assertEquals(0f, original.curveLuma[1], 1e-5f)
        assertEquals(0f, original.curveRed[1], 1e-5f)
        assertEquals(0f, original.curveGreen[1], 1e-5f)
        assertEquals(0f, original.curveBlue[1], 1e-5f)
    }

    @Test
    fun nextDuplicateNameAvoidsCollisions() {
        val existing = mutableListOf("HK 1986 Print", "HK 1986 Print Copy")
        assertEquals("HK 1986 Print Copy 2", TemplateStore.nextDuplicateName("HK 1986 Print", existing))
        assertEquals("HK 1986 Print Copy 2", TemplateStore.nextDuplicateName("HK 1986 Print Copy", existing))
    }

    @Test
    fun lookParamsClampedNeutralizesNonFiniteAndShortHslArrays() {
        val bad = LookParams(
            exposureEv = Float.POSITIVE_INFINITY,
            contrast = Float.NaN,
            colorDensity = Float.NEGATIVE_INFINITY,
            hslHue = floatArrayOf(Float.NaN, 5f),
            hslSat = FloatArray(0),
            hslLum = floatArrayOf(Float.POSITIVE_INFINITY)
        ).clamped()

        assertEquals(0f, bad.exposureEv, 1e-5f)
        assertEquals(1f, bad.contrast, 1e-5f)
        assertEquals(0f, bad.colorDensity, 1e-5f)
        assertEquals(LookParams.HSL_BANDS, bad.hslHue.size)
        assertEquals(LookParams.HSL_BANDS, bad.hslSat.size)
        assertEquals(LookParams.HSL_BANDS, bad.hslLum.size)
        assertEquals(0f, bad.hslHue[0], 1e-5f)
        assertEquals(1f, bad.hslHue[1], 1e-5f)
        assertEquals(0f, bad.hslLum[0], 1e-5f)
    }

    @Test
    fun toneCurveSanitizeEnforcesStrictlyIncreasingXAndFiniteOutputs() {
        val raw = floatArrayOf(
            Float.NaN, 0.2f,
            0f, 0f,
            1f, 0.7f,
            1f, 0.8f,
            1f, 0.9f,
            Float.POSITIVE_INFINITY, 0.5f
        )
        val clean = ToneCurveMath.sanitize(raw)
        assertTrue(clean.size >= 4)
        var prevX = -1f
        for (i in 0 until clean.size step 2) {
            val x = clean[i]
            val y = clean[i + 1]
            assertTrue(x.isFinite() && y.isFinite())
            assertTrue("expected strictly increasing x: $x > $prevX", x > prevX)
            prevX = x
        }
        assertEquals(0f, ToneCurveMath.evaluate(clean, Float.NaN), 1e-5f)
        assertTrue(ToneCurveMath.evaluate(clean, 0.5f) in 0f..1f)
    }

    @Test
    fun presetArchiveImportsReelLitContrastAndGrainSizeExact() {
        val reelJson = JSONObject().apply {
            put("app", "reelLit")
            put("name", "Reel 35mm")
            put("lutId", "matinee_35")
            put("contrast", 0.16)
            put("saturation", 0.04)
            put("grainSize", 0.18)
        }
        val imported = PresetArchive.importFromStream(
            ByteArrayInputStream(reelJson.toString().toByteArray(Charsets.UTF_8)),
            noopStorage
        )
        assertEquals("builtin:matinee_35", imported.lutFileName)
        assertEquals(1.16f, imported.contrast, 1e-4f)
        assertEquals(1.04f, imported.saturation, 1e-4f)
        assertEquals(0.86f, imported.grainSize, 1e-4f)
    }
}
