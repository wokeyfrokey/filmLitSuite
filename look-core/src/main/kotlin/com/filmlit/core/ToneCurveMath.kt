package com.filmlit.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Monotone cubic spline (Fritsch-Carlson) shared across `:phosLit` and `:reelLit`.
 * Both apps' live renderers and export bakers call [bakeCurveRampBytes] so tone
 * curves stay bit-consistent across preview, still JPG, and video MP4.
 */
object ToneCurveMath {

    const val RAMP_SIZE = 256
    private const val MAX_POINTS = 12
    private const val MIN_DX = 0.008f

    val IDENTITY_CURVE: FloatArray = floatArrayOf(0f, 0f, 1f, 1f)

    fun isIdentity(points: FloatArray): Boolean =
        points.size == 4 &&
            points[0] == 0f && points[1] == 0f &&
            points[2] == 1f && points[3] == 1f

    fun sanitize(points: FloatArray): FloatArray {
        if (points.size < 4 || points.size % 2 != 0) return IDENTITY_CURVE.copyOf()
        val pairs = ArrayList<Pair<Float, Float>>(points.size / 2)
        var i = 0
        while (i + 1 < points.size && pairs.size < MAX_POINTS) {
            val x = points[i]
            val y = points[i + 1]
            if (x.isFinite() && y.isFinite()) {
                pairs += x.coerceIn(0f, 1f) to y.coerceIn(0f, 1f)
            }
            i += 2
        }
        if (pairs.size < 2) return IDENTITY_CURVE.copyOf()
        pairs.sortBy { it.first }
        pairs[0] = 0f to pairs[0].second
        pairs[pairs.lastIndex] = 1f to pairs[pairs.lastIndex].second
        for (j in 1 until pairs.lastIndex) {
            val maxX = 1f - MIN_DX * (pairs.lastIndex - j)
            val minX = min(pairs[j - 1].first + MIN_DX, maxX)
            pairs[j] = pairs[j].first.coerceIn(minX, maxX) to pairs[j].second
        }
        for (j in pairs.lastIndex - 1 downTo 1) {
            val maxX = pairs[j + 1].first - MIN_DX
            val minX = min(MIN_DX * j, maxX)
            val x = min(pairs[j].first, maxX).coerceAtLeast(minX)
            pairs[j] = x to pairs[j].second
        }
        val out = FloatArray(pairs.size * 2)
        pairs.forEachIndexed { j, (x, y) ->
            out[j * 2] = x
            out[j * 2 + 1] = y
        }
        return out
    }

    fun evaluate(points: FloatArray, x: Float): Float {
        if (!x.isFinite()) return 0f
        val n = points.size / 2
        if (n < 2) return x.coerceIn(0f, 1f)
        val cx = FloatArray(n)
        val cy = FloatArray(n)
        for (i in 0 until n) {
            cx[i] = points[i * 2]
            cy[i] = if (points[i * 2 + 1].isFinite()) points[i * 2 + 1].coerceIn(0f, 1f) else 0f
        }
        val xi = x.coerceIn(0f, 1f)
        if (xi <= cx[0]) return cy[0]
        if (xi >= cx[n - 1]) return cy[n - 1]

        val delta = FloatArray(n - 1)
        for (i in 0 until n - 1) {
            delta[i] = (cy[i + 1] - cy[i]) / max(cx[i + 1] - cx[i], 1e-6f)
        }
        val m = FloatArray(n)
        m[0] = delta[0]
        m[n - 1] = delta[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (delta[i - 1] * delta[i] <= 0f) 0f
            else (delta[i - 1] + delta[i]) / 2f
        }
        for (i in 0 until n - 1) {
            if (delta[i] == 0f) {
                m[i] = 0f
                m[i + 1] = 0f
                continue
            }
            val alpha = m[i] / delta[i]
            val beta = m[i + 1] / delta[i]
            val hyp = alpha * alpha + beta * beta
            if (hyp > 9f) {
                val tau = 3f / sqrt(hyp)
                m[i] = tau * alpha * delta[i]
                m[i + 1] = tau * beta * delta[i]
            }
        }
        var seg = 0
        while (seg < n - 2 && xi > cx[seg + 1]) seg++
        val h = max(cx[seg + 1] - cx[seg], 1e-6f)
        val t = (xi - cx[seg]) / h
        val t2 = t * t
        val t3 = t2 * t
        val y = (2f * t3 - 3f * t2 + 1f) * cy[seg] +
            (t3 - 2f * t2 + t) * h * m[seg] +
            (-2f * t3 + 3f * t2) * cy[seg + 1] +
            (t3 - t2) * h * m[seg + 1]
        return if (y.isFinite()) y.coerceIn(0f, 1f) else xi
    }

    fun bakeChannel(points: FloatArray, out: FloatArray, offset: Int) {
        require(out.size - offset >= RAMP_SIZE)
        val p = sanitize(points)
        for (i in 0 until RAMP_SIZE) {
            out[offset + i] = evaluate(p, i / (RAMP_SIZE - 1).toFloat())
        }
    }

    fun bakeCurveRamp(
        luma: FloatArray,
        red: FloatArray,
        green: FloatArray,
        blue: FloatArray
    ): FloatArray {
        val ramp = FloatArray(RAMP_SIZE * 4)
        val r = FloatArray(RAMP_SIZE)
        val g = FloatArray(RAMP_SIZE)
        val b = FloatArray(RAMP_SIZE)
        val a = FloatArray(RAMP_SIZE)
        bakeChannel(luma, r, 0)
        bakeChannel(red, g, 0)
        bakeChannel(green, b, 0)
        bakeChannel(blue, a, 0)
        for (i in 0 until RAMP_SIZE) {
            ramp[i * 4] = r[i]
            ramp[i * 4 + 1] = g[i]
            ramp[i * 4 + 2] = b[i]
            ramp[i * 4 + 3] = a[i]
        }
        return ramp
    }

    fun bakeCurveRampBytes(
        luma: FloatArray,
        red: FloatArray,
        green: FloatArray,
        blue: FloatArray
    ): ByteArray {
        val ramp = bakeCurveRamp(luma, red, green, blue)
        val bytes = ByteArray(ramp.size)
        for (i in ramp.indices) {
            bytes[i] = (ramp[i] * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
        }
        return bytes
    }
}
