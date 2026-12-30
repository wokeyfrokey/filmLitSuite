package com.filmlit.core

import kotlin.math.abs

/**
 * Neutralizes non-finite floats (`NaN`, `+/-Infinity`) before range clamping.
 * Kotlin's `coerceIn` allows `NaN` through untouched because every NaN comparison is false.
 */
fun Float.nanOr(neutral: Float): Float = if (isFinite()) this else neutral

/** Wraps a finite angle in degrees into `[0f, 360f)`; non-finite becomes `0f`. */
fun Float.wrapHueDeg(): Float {
    val v = nanOr(0f)
    return ((v % 360f) + 360f) % 360f
}

/**
 * Single zone of the 4-zone Color Grading stage (Shadows, Midtones, Highlights, Global).
 * - [hueDeg]: 0..360°
 * - [sat]: 0..1
 * - [lum]: -1..1 (per-wheel luminance lift/dip)
 */
data class ColorWheelGrade(
    val hueDeg: Float = 0f,
    val sat: Float = 0f,
    val lum: Float = 0f
) {
    val isNeutral: Boolean
        get() = abs(sat) < 0.001f && abs(lum) < 0.001f

    fun sanitized(): ColorWheelGrade = ColorWheelGrade(
        hueDeg = hueDeg.wrapHueDeg(),
        sat = sat.nanOr(0f).coerceIn(0f, 1f),
        lum = lum.nanOr(0f).coerceIn(-1f, 1f)
    )
}

/**
 * Locked 8-band HSL hue centers shared identically by `:phosLit` and `:reelLit`.
 */
enum class HslBand(val label: String, val centerHueDeg: Float) {
    RED("Red", 0f),
    ORANGE("Orange", 30f),
    YELLOW("Yellow", 60f),
    GREEN("Green", 120f),
    AQUA("Aqua", 180f),
    BLUE("Blue", 240f),
    PURPLE("Purple", 275f),
    MAGENTA("Magenta", 315f)
}

/** Per-band HSL adjustment; all three axes are bipolar `-1..1` with `0` neutral. */
data class HslBandGrade(
    val hue: Float = 0f,
    val saturation: Float = 0f,
    val luminance: Float = 0f
) {
    val isNeutral: Boolean
        get() = abs(hue) < 0.001f && abs(saturation) < 0.001f && abs(luminance) < 0.001f

    fun sanitized(): HslBandGrade = HslBandGrade(
        hue = hue.nanOr(0f).coerceIn(-1f, 1f),
        saturation = saturation.nanOr(0f).coerceIn(-1f, 1f),
        luminance = luminance.nanOr(0f).coerceIn(-1f, 1f)
    )
}
