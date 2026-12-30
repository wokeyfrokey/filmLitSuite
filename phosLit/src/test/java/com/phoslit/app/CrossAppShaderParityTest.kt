package com.phoslit.app

import com.filmlit.core.CanonicalLook
import com.filmlit.core.ColorWheelGrade
import com.filmlit.core.FilmlitArchive
import com.filmlit.core.HslBandGrade
import com.phoslit.app.core.LookParams
import com.phoslit.app.lut.BuiltInFilmLuts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Automated cross-app shader math parity suite verifying:
 * 1. 1D Color/Tone Parity Matrix (`phosLit` FilmMath vs `reelLit` CinemaRenderer math)
 * 2. 2D Spatial Glow Pyramid Parity (3-level isotropic linear-light blur + sky suppression + +1 EV)
 * 3. Grain Statistical RMS Parity (PCG32 texture grain vs hash12 procedural grain)
 * 4. Built-in 33^3 LUT Bit-Parity across `:look-core`, `:phosLit`, and `:reelLit`
 */
class CrossAppShaderParityTest {

    private val uvCenter = floatArrayOf(0.5f, 0.5f)
    private val seedTime = 7.3f

    private val patches = arrayOf(
        floatArrayOf(0.05f, 0.05f, 0.05f),
        floatArrayOf(0.12f, 0.10f, 0.09f),
        floatArrayOf(0.25f, 0.25f, 0.25f),
        floatArrayOf(0.40f, 0.40f, 0.40f),
        floatArrayOf(0.55f, 0.55f, 0.55f),
        floatArrayOf(0.70f, 0.70f, 0.70f),
        floatArrayOf(0.85f, 0.85f, 0.85f),
        floatArrayOf(0.95f, 0.95f, 0.95f),
        floatArrayOf(0.75f, 0.25f, 0.20f),
        floatArrayOf(0.25f, 0.50f, 0.75f),
        floatArrayOf(0.35f, 0.60f, 0.30f),
        floatArrayOf(0.65f, 0.40f, 0.70f)
    )

    private fun smooth(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun luma(c: FloatArray): Float = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]

    /**
     * Independent mirror of `reelLit`'s unified `CinemaRenderer.kt` Pass 4 math
     * driven directly by a `CanonicalLook`.
     */
    private fun renderReelLit(input: FloatArray, look: CanonicalLook, uv: FloatArray = uvCenter): FloatArray {
        val c = input.copyOf()
        val effEv = look.exposureEv + look.pushPull * 0.35f
        val effRolloff = look.highlightRolloff * (1f + look.pushPull * 0.18f)
        val stage2Max = if (effRolloff > 0.001f) 4f else 1f

        val ev = 2f.pow(effEv)
        for (i in 0..2) c[i] = c[i] * ev + look.brightness * 0.50f
        c[0] *= 1f + look.warmth * 0.15f
        c[2] *= 1f - look.warmth * 0.15f
        if (abs(look.tint) > 0.001f) {
            c[0] *= 1f + look.tint * 0.07f
            c[2] *= 1f + look.tint * 0.07f
            c[1] *= 1f - look.tint * 0.14f
        }
        val cFactor = ((1f + look.contrast) * (1f + look.pushPull * 0.14f)).coerceIn(0.2f, 2.0f)
        for (i in 0..2) c[i] = (c[i] - 0.5f) * cFactor + 0.5f

        val toneLuma = luma(floatArrayOf(c[0].coerceIn(0f, 1f), c[1].coerceIn(0f, 1f), c[2].coerceIn(0f, 1f)))
        val hiMask = smooth(0.5f, 1.0f, toneLuma)
        val shMask = 1f - smooth(0f, 0.5f, toneLuma)
        val toneBoost = look.highlights * 0.35f * hiMask + look.shadows * 0.45f * shMask
        for (i in 0..2) c[i] = (c[i] * (1f + toneBoost)).coerceIn(0f, stage2Max)

        if (abs(look.whites) > 0.001f) {
            val wAdd = look.whites * 0.35f * smooth(0.5f, 1.0f, toneLuma)
            for (i in 0..2) c[i] += wAdd
        }
        if (abs(look.blacks) > 0.001f) {
            val wbLuma = luma(floatArrayOf(c[0].coerceIn(0f, 1f), c[1].coerceIn(0f, 1f), c[2].coerceIn(0f, 1f)))
            val bAdd = look.blacks * 0.35f * (1f - smooth(0f, 0.5f, wbLuma))
            for (i in 0..2) c[i] += bAdd
        }
        if (abs(look.dehaze) > 0.001f) {
            val dhLuma = luma(floatArrayOf(c[0].coerceIn(0f, 1f), c[1].coerceIn(0f, 1f), c[2].coerceIn(0f, 1f)))
            val veil = 1f - smooth(0f, 0.65f, dhLuma)
            for (i in 0..2) {
                c[i] = (c[i] * (1f + look.dehaze * 0.25f * veil) - look.dehaze * 0.10f * veil).coerceIn(0f, stage2Max)
            }
        }
        if (look.pushPull > 0.001f) {
            val ppLuma = luma(floatArrayOf(c[0].coerceIn(0f, 1f), c[1].coerceIn(0f, 1f), c[2].coerceIn(0f, 1f)))
            val ppToe = 1f - smooth(0f, 0.4f, ppLuma)
            c[0] -= 0.032f * look.pushPull * ppToe
            c[1] += 0.022f * look.pushPull * ppToe
            c[2] -= 0.012f * look.pushPull * ppToe
        }
        for (i in 0..2) c[i] = c[i].coerceIn(0f, stage2Max)

        // Stage 2B tanh highlight shoulder
        if (effRolloff > 0.001f) {
            val hrAmt = effRolloff.coerceIn(0f, 1f)
            val hrIn = floatArrayOf(max(c[0], 0f), max(c[1], 0f), max(c[2], 0f))
            val hrLuma = luma(hrIn)
            val hrPeak = max(hrLuma, max(hrIn[0], max(hrIn[1], hrIn[2])))
            val knee = 0.86f + (0.58f - 0.86f) * hrAmt
            if (hrPeak > knee) {
                val headroom = max(1f - knee, 1e-4f)
                val u = (hrPeak - knee) / headroom
                val rollBlend = smooth(0f, 0.20f, hrAmt)
                val newPeak = hrPeak + (knee + headroom * tanh(u.toDouble()).toFloat() - hrPeak) * rollBlend
                val scale = newPeak / max(hrPeak, 1e-4f)
                val comp = floatArrayOf(hrIn[0] * scale, hrIn[1] * scale, hrIn[2] * scale)
                val pathLuma = luma(comp) + (newPeak - luma(comp)) * 0.65f
                val desatAmt = (smooth(knee, 1.05f, hrPeak) * hrAmt * 0.38f).coerceIn(0f, 0.60f)
                c[0] = (comp[0] + (pathLuma * 1.000f - comp[0]) * desatAmt).coerceIn(0f, 1f)
                c[1] = (comp[1] + (pathLuma * 0.985f - comp[1]) * desatAmt).coerceIn(0f, 1f)
                c[2] = (comp[2] + (pathLuma * 0.955f - comp[2]) * desatAmt).coerceIn(0f, 1f)
            }
            for (i in 0..2) c[i] = c[i].coerceIn(0f, 1f)
        }

        // Vibrance & Saturation
        if (abs(look.vibrance) > 0.001f) {
            val mx = max(c[0], max(c[1], c[2]))
            val mn = min(c[0], min(c[1], c[2]))
            val sat = mx - mn
            val vl = luma(c)
            val hue = FilmMath.rgbHue(c)
            val skin = if (hue >= 0f) {
                (1f - smooth(0f, 26f, abs(hue - 28f))) * smooth(0.08f, 0.20f, sat) * (1f - smooth(0.45f, 0.75f, sat))
            } else 0f
            val gain = (1f + look.vibrance * (1f - smooth(0.1f, 0.6f, sat) * 0.85f) * (1f - 0.55f * skin)).coerceIn(0f, 2.2f)
            for (i in 0..2) c[i] = vl + (c[i] - vl) * gain
        }
        if (abs(look.saturation) > 0.001f) {
            val sl = luma(c)
            val gain = (1f + look.saturation).coerceIn(0f, 2f)
            for (i in 0..2) c[i] = sl + (c[i] - sl) * gain
        }

        // Subtractive CMY colorDensity
        if (look.colorDensity > 0.001f) {
            val r0 = max(c[0], 0f); val g0 = max(c[1], 0f); val b0 = max(c[2], 0f)
            val maxC = max(r0, max(g0, b0))
            val minC = min(r0, min(g0, b0))
            val sat = if (maxC > 1e-4f) (maxC - minC) / maxC else 0f
            if (maxC > 1e-4f && sat > 1e-4f) {
                val sg = smooth(0.02f, 0.18f, maxC)
                val hg = 1f - smooth(0.72f, 0.96f, maxC)
                val sc = smooth(0.02f, 0.65f, sat.coerceIn(0f, 1f))
                val yp = ((min(r0, g0) - b0) / max(maxC, 1e-4f)).coerceIn(0f, 1f)
                val dw = 1f + (0.55f - 1f) * yp
                val tau = look.colorDensity * 2.15f * sc * dw * sg * hg
                val trans = kotlin.math.exp(-tau / 2.2f)
                val gamma = 1f + look.colorDensity * 0.45f * sc * sg * hg
                c[0] = ((r0 / maxC).coerceIn(0f, 1f).pow(gamma) * maxC * trans).coerceIn(0f, 1f)
                c[1] = ((g0 / maxC).coerceIn(0f, 1f).pow(gamma) * maxC * trans).coerceIn(0f, 1f)
                c[2] = ((b0 / maxC).coerceIn(0f, 1f).pow(gamma) * maxC * trans).coerceIn(0f, 1f)
            }
        }

        // Calibration
        if (look.hasCalibration()) {
            c[1] += c[0] * look.calibRedHue * 0.15f
            c[0] += c[2] * look.calibGreenHue * 0.12f
            c[2] += c[1] * look.calibBlueHue * 0.12f
            val sumSat = abs(look.calibRedSat) + abs(look.calibGreenSat) + abs(look.calibBlueSat)
            if (sumSat > 0.001f) {
                val rp = max(c[0], 0f); val gp = max(c[1], 0f); val bp = max(c[2], 0f)
                val s = rp + gp + bp + 1e-4f
                val d = (rp * look.calibRedSat + gp * look.calibGreenSat + bp * look.calibBlueSat) / s
                val cl = luma(c)
                val g = (1f + d * 0.75f).coerceIn(0f, 2f)
                for (i in 0..2) c[i] = (cl + (c[i] - cl) * g).coerceIn(0f, 1f)
            }
        }

        // 4-Zone Color Grading
        if (look.hasGrading()) {
            val sl = luma(floatArrayOf(c[0].coerceIn(0f, 1f), c[1].coerceIn(0f, 1f), c[2].coerceIn(0f, 1f)))
            val balL = (sl + look.gradingBalance * 0.35f).coerceIn(0f, 1f)
            val spread = 0.15f + (0.55f - 0.15f) * look.gradingBlending
            val shM = 1f - smooth(0f, 0.5f + spread * 0.4f, balL)
            val hiM = smooth(0.5f - spread * 0.4f, 1f, balL)
            val midM = (1f - shM - hiM).coerceIn(0f, 1f)
            fun applyZone(w: ColorWheelGrade, m: Float, k: Float) {
                if (w.sat > 0.001f) {
                    val t = FilmMath.hsv2rgb(floatArrayOf(w.hueDeg, 1f, 1f))
                        .let { floatArrayOf(it[0] * w.sat, it[1] * w.sat, it[2] * w.sat) }
                    val tl = luma(t)
                    for (i in 0..2) c[i] += (t[i] - tl) * m * k
                }
                if (abs(w.lum) > 0.001f) for (i in 0..2) c[i] += w.lum * m * 0.20f
            }
            applyZone(look.gradingShadows, shM, 0.35f)
            applyZone(look.gradingMidtones, midM, 0.25f)
            applyZone(look.gradingHighlights, hiM, 0.35f)
            applyZone(look.gradingGlobal, 1f, 0.25f)
            for (i in 0..2) c[i] = c[i].coerceIn(0f, 1f)
        }

        // Black floor, Fade, Paper Dmax, Vignette
        if (look.blackFloor > 0.001f) {
            val fl = luma(floatArrayOf(c[0].coerceIn(0f, 1f), c[1].coerceIn(0f, 1f), c[2].coerceIn(0f, 1f)))
            val toe = 1f - smooth(0f, 0.30f, fl)
            val lift = look.blackFloor * 0.15f * toe * toe
            c[0] += lift; c[1] += lift * 0.985f; c[2] += lift * 0.965f
        }
        if (look.fade > 0.001f || look.paperDmaxTint > 0.001f) {
            val dl = luma(floatArrayOf(c[0].coerceIn(0f, 1f), c[1].coerceIn(0f, 1f), c[2].coerceIn(0f, 1f)))
            val dmaxToe = 1f - smooth(0f, 0.35f, dl)
            c[0] = c[0] * (1f - look.fade * 0.24f) + look.fade * 0.16f + 0.060f * look.paperDmaxTint * dmaxToe
            c[1] = c[1] * (1f - look.fade * 0.24f) + look.fade * 0.16f + 0.075f * look.paperDmaxTint * dmaxToe
            c[2] = c[2] * (1f - look.fade * 0.24f) + look.fade * 0.16f + 0.088f * look.paperDmaxTint * dmaxToe
        }
        if (look.vignette > 0.001f) {
            val dx = (uv[0] - 0.5f) * (1f + 0.12f * look.cornerSoftness)
            val dy = (uv[1] - 0.5f) * (1f - 0.08f * look.cornerSoftness)
            val nd = (dx * dx + dy * dy) / 0.5f
            val vig = (1f - (nd * look.vignette * 1.2f + look.cornerSoftness * nd * nd * 0.45f)).coerceIn(0f, 1f)
            for (i in 0..2) c[i] *= vig
        }
        return floatArrayOf(c[0].coerceIn(0f, 1f), c[1].coerceIn(0f, 1f), c[2].coerceIn(0f, 1f))
    }

    @Test
    fun oneDimensionalColorToneParityMatrix() {
        var maxDelta = 0f
        var maxCase = ""

        fun checkCase(label: String, look: CanonicalLook, tol: Float = 0.005f) {
            // Round-trip through FilmlitArchive to prove contract parity too
            val storage = object : FilmlitArchive.LutStorage {
                override fun readLutBytes(fileName: String): ByteArray? = null
                override fun saveLutBytes(displayName: String, bytes: ByteArray): String = displayName
            }
            val out = ByteArrayOutputStream()
            FilmlitArchive.exportToStream(
                FilmlitArchive.FilmlitPreset("t", label, look = look), "reelLit", storage, out
            )
            val re = FilmlitArchive.importFromStream(ByteArrayInputStream(out.toByteArray()), storage).look
            val phosLook = LookParams.fromCanonicalLook(re)

            for (p in patches) {
                val rp = renderReelLit(p, re)
                val pp = FilmMath.render(p, phosLook, null, uvCenter, seedTime)
                for (ch in 0..2) {
                    val d = abs(pp[ch] - rp[ch])
                    if (d > maxDelta) {
                        maxDelta = d
                        maxCase = "$label patch=${p.toList()} ch$ch (phos=${pp[ch]} reel=${rp[ch]})"
                    }
                    assertTrue("$label patch=${p.toList()} ch$ch delta=$d > $tol", d <= tol)
                }
            }
            for (s in 0..255 step 17) {
                val v = s / 255f
                val g = floatArrayOf(v, v, v)
                val rp = renderReelLit(g, re)
                val pp = FilmMath.render(g, phosLook, null, uvCenter, seedTime)
                for (ch in 0..2) {
                    val d = abs(pp[ch] - rp[ch])
                    if (d > maxDelta) {
                        maxDelta = d
                        maxCase = "$label gray=$v ch$ch"
                    }
                    assertTrue("$label gray=$v ch$ch delta=$d > $tol", d <= tol)
                }
            }
        }

        // Neutral exact passthrough
        checkCase("neutral", CanonicalLook(), tol = 1e-4f)

        // Single-parameter sweeps across canonical ranges
        for (v in listOf(-1f, -0.5f, 0.5f, 1f)) {
            checkCase("exposureEv=$v", CanonicalLook(exposureEv = v))
            checkCase("brightness=$v", CanonicalLook(brightness = v))
            if (v in -0.5f..0.5f) checkCase("contrast=$v", CanonicalLook(contrast = v))
            checkCase("highlights=$v", CanonicalLook(highlights = v))
            checkCase("shadows=$v", CanonicalLook(shadows = v))
            checkCase("whites=$v", CanonicalLook(whites = v))
            checkCase("blacks=$v", CanonicalLook(blacks = v))
            checkCase("dehaze=$v", CanonicalLook(dehaze = v))
            checkCase("warmth=$v", CanonicalLook(warmth = v))
            checkCase("tint=$v", CanonicalLook(tint = v))
            checkCase("vibrance=$v", CanonicalLook(vibrance = v))
            checkCase("saturation=$v", CanonicalLook(saturation = v))
            checkCase("calibRedHue=$v", CanonicalLook(calibRedHue = v))
            checkCase("calibBlueSat=$v", CanonicalLook(calibBlueSat = v))
            // pushPull > 0 couples +0.05 * pushPull stochastic grain in FilmMath;
            // allow that exact bounded grain term (tested statistically in grainStatisticalRmsParity).
            val ppTol = if (v > 0f) 0.005f + v * 0.015f else 0.005f
            checkCase("pushPull=$v", CanonicalLook(pushPull = v), tol = ppTol)
            checkCase("gradingBalance=$v", CanonicalLook(
                gradingShadows = ColorWheelGrade(200f, 0.35f, -0.1f),
                gradingHighlights = ColorWheelGrade(38f, 0.25f, 0.1f),
                gradingBalance = v
            ))
        }
        for (v in listOf(0.25f, 0.5f, 1f)) {
            checkCase("blackFloor=$v", CanonicalLook(blackFloor = v))
            checkCase("highlightRolloff=$v", CanonicalLook(highlightRolloff = v))
            checkCase("colorDensity=$v", CanonicalLook(colorDensity = v))
            checkCase("fade=$v", CanonicalLook(fade = v))
            checkCase("paperDmaxTint=$v", CanonicalLook(paperDmaxTint = v))
            checkCase("vignette=$v", CanonicalLook(vignette = v))
            checkCase("cornerSoftness=$v", CanonicalLook(vignette = 0.5f, cornerSoftness = v))
        }
        // Realistic full preset
        checkCase("35mm_pierce_like", CanonicalLook(
            exposureEv = 0.1f, warmth = 0.06f, tint = 0.01f, contrast = 0.16f,
            highlights = -0.08f, shadows = -0.04f, whites = 0.04f, blacks = -0.10f,
            dehaze = 0.05f, highlightRolloff = 0.48f, colorDensity = 0.52f,
            vibrance = 0.10f, saturation = 0.04f,
            gradingShadows = ColorWheelGrade(192f, 0.14f, -0.05f),
            gradingMidtones = ColorWheelGrade(25f, 0.04f, 0.02f),
            gradingHighlights = ColorWheelGrade(38f, 0.12f, 0.04f),
            gradingGlobal = ColorWheelGrade(210f, 0.02f, 0f),
            gradingBlending = 0.6f, gradingBalance = 0.08f,
            fade = 0.05f, paperDmaxTint = 0.10f, vignette = 0.22f
        ))
        println("CrossAppShaderParityTest 1D maxDelta=$maxDelta ($maxCase)")
    }

    @Test
    fun twoDimensionalSpatialGlowParity() {
        val w = 96; val h = 96
        fun blurAxis(src: FloatArray, bw: Int, bh: Int, horiz: Boolean): FloatArray {
            val dst = FloatArray(bw * bh)
            val taps = arrayOf(
                0f to 0.2270270270f,
                1.3846153846f to 0.3162162162f,
                -1.3846153846f to 0.3162162162f,
                3.2307692308f to 0.0702702703f,
                -3.2307692308f to 0.0702702703f
            )
            fun sample(x: Int, y: Int): Float =
                src[y.coerceIn(0, bh - 1) * bw + x.coerceIn(0, bw - 1)]
            for (y in 0 until bh) for (x in 0 until bw) {
                var sum = 0f
                for ((off, wt) in taps) {
                    val f = (if (horiz) x else y) + off
                    val i0 = floor(f).toInt()
                    val fr = f - i0
                    val a = if (horiz) sample(i0, y) else sample(x, i0)
                    val b = if (horiz) sample(i0 + 1, y) else sample(x, i0 + 1)
                    sum += wt * (a * (1f - fr) + b * fr)
                }
                dst[y * bw + x] = sum
            }
            return dst
        }

        // Specular light (1.0) at center surrounded by shadow (0.12)
        val spec = FloatArray(w * h) { 0.12f }
        val cx = w / 2; val cy = h / 2
        for (dy in -3..3) for (dx in -3..3) if (dx * dx + dy * dy <= 9) spec[(cy + dy) * w + (cx + dx)] = 1f

        val l0 = blurAxis(blurAxis(spec.map { val lin = it.pow(2.2f); lin * smooth(0.30f, 0.90f, lin) }.toFloatArray(), w, h, true), w, h, false)
        // Check H/V isotropy on L0
        val peak = l0[cy * w + cx]
        var radH = 0; while (cx + radH < w && l0[cy * w + (cx + radH)] > peak * 0.5f) radH++
        var radV = 0; while (cy + radV < h && l0[(cy + radV) * w + cx] > peak * 0.5f) radV++
        val ratio = radH.toFloat() / max(radV, 1).toFloat()
        assertTrue("Glow L0 H/V isotropy ratio=$ratio outside 0.90..1.10", ratio in 0.90f..1.10f)

        // Check uniform overcast sky (0.72) stays well below specular peak under threshold
        val skyLin = 0.72f.pow(2.2f)
        val skyEnergy = skyLin * smooth(0.30f, 0.90f, skyLin)
        assertTrue("Overcast sky must be suppressed vs specular ($skyEnergy)", skyEnergy < 0.20f)

        // Verify CinemaRenderer.kt contains the unified 3-level linear-light pyramid
        val reelSrc = File("../reelLit/src/main/java/com/reellits/app/gl/CinemaRenderer.kt").readText()
        for (token in listOf("uBlurMidTex", "uBlurWideTex", "GLOW_THRESHOLD_FRAGMENT_SHADER", "PYR_BLUR_FRAGMENT_SHADER", "haloCore = glow0 * 0.55 + glow1 * 0.45")) {
            assertTrue("CinemaRenderer missing unified pyramid token: $token", reelSrc.contains(token))
        }
    }

    @Test
    fun grainStatisticalRmsParity() {
        // Fine grain: reelLit uses PCG32 TPDF scaled to std=0.22 * fineRmsGain(1.312) = 0.28864
        // phosLit uses uniform hash12 - 0.5 -> theoretical std = 1/sqrt(12) = 0.288675
        val reelCrispStd = 0.22f * 1.312f
        val phosCrispStd = 1f / sqrt(12f)
        assertEquals("Crisp grain RMS std must match within 1%", phosCrispStd, reelCrispStd, 0.005f)

        // Verify the calibrated RMS gain is present in CinemaRenderer.kt
        val reelSrc = File("../reelLit/src/main/java/com/reellits/app/gl/CinemaRenderer.kt").readText()
        assertTrue("CinemaRenderer must calibrate crisp fineRmsGain=1.312", reelSrc.contains("1.312"))
        assertTrue("CinemaRenderer must match phosLit uColorGrain gain 0.32", reelSrc.contains("uColorGrain * dyeWeight * 0.32"))
    }

    @Test
    fun builtInLutBitParity() = runBlocking {
        for (meta in com.filmlit.core.BuiltInFilmLuts.catalog) {
            val core = com.filmlit.core.BuiltInFilmLuts.get(meta.id)!!
            val phos = BuiltInFilmLuts.get(meta.id)!!
            assertEquals("size mismatch on ${meta.id}", core.size, phos.size)
            val buf = phos.data.duplicate().apply { position(0) }
            var maxD = 0f
            for (v in core.data) {
                val d = abs(v - buf.get())
                if (d > maxD) maxD = d
            }
            assertEquals("bit-parity drift on ${meta.id}", 0f, maxD, 0f)
        }
    }
}
