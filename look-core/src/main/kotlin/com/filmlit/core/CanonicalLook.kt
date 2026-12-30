package com.filmlit.core

import kotlin.math.abs

/**
 * Canonical `schemaVersion: 3` immutable look contract shared by `:phosLit` and `:reelLit`.
 * Every bipolar control uses `0.0` as neutral.
 * Both `grainColor` (3-layer CMY dye cloud) and `colorGrain` (legacy RGB C-41 speckle)
 * are preserved explicitly so existing presets never shift visually.
 */
data class CanonicalLook(
    // LUT
    val lutBuiltinId: String? = null,
    val lutFileName: String? = null,
    val lutIntensity: Float = 1.0f,

    // Light
    val exposureEv: Float = 0.0f,
    val brightness: Float = 0.0f,
    val contrast: Float = 0.0f,
    val highlights: Float = 0.0f,
    val shadows: Float = 0.0f,
    val whites: Float = 0.0f,
    val blacks: Float = 0.0f,
    val blackFloor: Float = 0.0f,
    val clarity: Float = 0.0f,
    val dehaze: Float = 0.0f,
    val highlightRolloff: Float = 0.0f,

    // White Balance
    val warmth: Float = 0.0f,
    val tint: Float = 0.0f,

    // Curves (flat [x0, y0, ...] in 0..1)
    val curveLuma: FloatArray = ToneCurveMath.IDENTITY_CURVE.copyOf(),
    val curveRed: FloatArray = ToneCurveMath.IDENTITY_CURVE.copyOf(),
    val curveGreen: FloatArray = ToneCurveMath.IDENTITY_CURVE.copyOf(),
    val curveBlue: FloatArray = ToneCurveMath.IDENTITY_CURVE.copyOf(),

    // Color
    val vibrance: Float = 0.0f,
    val saturation: Float = 0.0f,
    val colorDensity: Float = 0.0f,
    val hsl: List<HslBandGrade> = DEFAULT_HSL,

    // 4-Zone Color Grading
    val gradingShadows: ColorWheelGrade = ColorWheelGrade(),
    val gradingMidtones: ColorWheelGrade = ColorWheelGrade(),
    val gradingHighlights: ColorWheelGrade = ColorWheelGrade(),
    val gradingGlobal: ColorWheelGrade = ColorWheelGrade(),
    val gradingBlending: Float = 0.5f,
    val gradingBalance: Float = 0.0f,

    // RGB Calibration
    val calibRedHue: Float = 0.0f,
    val calibRedSat: Float = 0.0f,
    val calibGreenHue: Float = 0.0f,
    val calibGreenSat: Float = 0.0f,
    val calibBlueHue: Float = 0.0f,
    val calibBlueSat: Float = 0.0f,

    // Optics
    val sharpen: Float = 0.0f,
    val lensSoftness: Float = 0.0f,
    val cornerSoftness: Float = 0.0f,
    val chromaAberration: Float = 0.0f,
    val halation: Float = 0.0f,
    val halationContrast: Float = 0.0f,
    val bloom: Float = 0.0f,

    // Film Finish
    val grain: Float = 0.0f,
    val grainSize: Float = 0.25f,
    val grainSoftness: Float = 0.0f,
    val grainClump: Float = 0.0f,
    val grainColor: Float = 0.0f,
    val colorGrain: Float = 0.0f,
    val fade: Float = 0.0f,
    val paperDmaxTint: Float = 0.0f,
    val lightLeak: Float = 0.0f,
    val vignette: Float = 0.0f,
    val pushPull: Float = 0.0f,

    // Optional reelLit motion block + lossless raw JSON passthrough for phosLit
    val motion: MotionParams? = null,
    val extraMotionJson: String? = null
) {
    fun isCurveIdentity(): Boolean =
        ToneCurveMath.isIdentity(curveLuma) &&
            ToneCurveMath.isIdentity(curveRed) &&
            ToneCurveMath.isIdentity(curveGreen) &&
            ToneCurveMath.isIdentity(curveBlue)

    fun hasHsl(): Boolean = hsl.any { !it.isNeutral }

    fun hasGrading(): Boolean =
        !gradingShadows.isNeutral ||
            !gradingMidtones.isNeutral ||
            !gradingHighlights.isNeutral ||
            !gradingGlobal.isNeutral

    fun hasCalibration(): Boolean =
        abs(calibRedHue) > 0.001f || abs(calibRedSat) > 0.001f ||
            abs(calibGreenHue) > 0.001f || abs(calibGreenSat) > 0.001f ||
            abs(calibBlueHue) > 0.001f || abs(calibBlueSat) > 0.001f

    fun needsBlurPass(): Boolean =
        halation > 0.001f || bloom > 0.001f || abs(clarity) > 0.001f

    fun isNeutral(): Boolean =
        lutBuiltinId == null && lutFileName == null &&
            abs(exposureEv) < 0.001f && abs(brightness) < 0.001f && abs(contrast) < 0.001f &&
            abs(highlights) < 0.001f && abs(shadows) < 0.001f && abs(whites) < 0.001f &&
            abs(blacks) < 0.001f && abs(blackFloor) < 0.001f && abs(clarity) < 0.001f &&
            abs(dehaze) < 0.001f && abs(highlightRolloff) < 0.001f &&
            abs(warmth) < 0.001f && abs(tint) < 0.001f &&
            isCurveIdentity() &&
            abs(vibrance) < 0.001f && abs(saturation) < 0.001f && abs(colorDensity) < 0.001f &&
            !hasHsl() && !hasGrading() && !hasCalibration() &&
            abs(sharpen) < 0.001f && abs(lensSoftness) < 0.001f && abs(cornerSoftness) < 0.001f &&
            abs(chromaAberration) < 0.001f && abs(halation) < 0.001f &&
            abs(halationContrast) < 0.001f && abs(bloom) < 0.001f &&
            abs(grain) < 0.001f && abs(grainClump) < 0.001f && abs(grainColor) < 0.001f &&
            abs(colorGrain) < 0.001f && abs(fade) < 0.001f && abs(paperDmaxTint) < 0.001f &&
            abs(lightLeak) < 0.001f && abs(vignette) < 0.001f && abs(pushPull) < 0.001f

    fun sanitized(): CanonicalLook = copy(
        lutBuiltinId = lutBuiltinId?.trim()?.ifBlank { null },
        lutFileName = lutFileName?.trim()?.ifBlank { null },
        lutIntensity = lutIntensity.nanOr(1f).coerceIn(0f, 1f),
        exposureEv = exposureEv.nanOr(0f).coerceIn(-2f, 2f),
        brightness = brightness.nanOr(0f).coerceIn(-1f, 1f),
        contrast = contrast.nanOr(0f).coerceIn(-1f, 1f),
        highlights = highlights.nanOr(0f).coerceIn(-1f, 1f),
        shadows = shadows.nanOr(0f).coerceIn(-1f, 1f),
        whites = whites.nanOr(0f).coerceIn(-1f, 1f),
        blacks = blacks.nanOr(0f).coerceIn(-1f, 1f),
        blackFloor = blackFloor.nanOr(0f).coerceIn(0f, 1f),
        clarity = clarity.nanOr(0f).coerceIn(-1f, 1f),
        dehaze = dehaze.nanOr(0f).coerceIn(-1f, 1f),
        highlightRolloff = highlightRolloff.nanOr(0f).coerceIn(0f, 1f),
        warmth = warmth.nanOr(0f).coerceIn(-1f, 1f),
        tint = tint.nanOr(0f).coerceIn(-1f, 1f),
        curveLuma = ToneCurveMath.sanitize(curveLuma),
        curveRed = ToneCurveMath.sanitize(curveRed),
        curveGreen = ToneCurveMath.sanitize(curveGreen),
        curveBlue = ToneCurveMath.sanitize(curveBlue),
        vibrance = vibrance.nanOr(0f).coerceIn(-1f, 1f),
        saturation = saturation.nanOr(0f).coerceIn(-1f, 1f),
        colorDensity = colorDensity.nanOr(0f).coerceIn(0f, 1f),
        hsl = List(HslBand.entries.size) { i -> (hsl.getOrNull(i) ?: HslBandGrade()).sanitized() },
        gradingShadows = gradingShadows.sanitized(),
        gradingMidtones = gradingMidtones.sanitized(),
        gradingHighlights = gradingHighlights.sanitized(),
        gradingGlobal = gradingGlobal.sanitized(),
        gradingBlending = gradingBlending.nanOr(0.5f).coerceIn(0f, 1f),
        gradingBalance = gradingBalance.nanOr(0f).coerceIn(-1f, 1f),
        calibRedHue = calibRedHue.nanOr(0f).coerceIn(-1f, 1f),
        calibRedSat = calibRedSat.nanOr(0f).coerceIn(-1f, 1f),
        calibGreenHue = calibGreenHue.nanOr(0f).coerceIn(-1f, 1f),
        calibGreenSat = calibGreenSat.nanOr(0f).coerceIn(-1f, 1f),
        calibBlueHue = calibBlueHue.nanOr(0f).coerceIn(-1f, 1f),
        calibBlueSat = calibBlueSat.nanOr(0f).coerceIn(-1f, 1f),
        sharpen = sharpen.nanOr(0f).coerceIn(0f, 1f),
        lensSoftness = lensSoftness.nanOr(0f).coerceIn(0f, 1f),
        cornerSoftness = cornerSoftness.nanOr(0f).coerceIn(0f, 1f),
        chromaAberration = chromaAberration.nanOr(0f).coerceIn(0f, 1f),
        halation = halation.nanOr(0f).coerceIn(0f, 1f),
        halationContrast = halationContrast.nanOr(0f).coerceIn(0f, 1f),
        bloom = bloom.nanOr(0f).coerceIn(0f, 1f),
        grain = grain.nanOr(0f).coerceIn(0f, 1f),
        grainSize = grainSize.nanOr(0.25f).coerceIn(0f, 1f),
        grainSoftness = grainSoftness.nanOr(0f).coerceIn(0f, 1f),
        grainClump = grainClump.nanOr(0f).coerceIn(0f, 1f),
        grainColor = grainColor.nanOr(0f).coerceIn(0f, 1f),
        colorGrain = colorGrain.nanOr(0f).coerceIn(0f, 1f),
        fade = fade.nanOr(0f).coerceIn(0f, 1f),
        paperDmaxTint = paperDmaxTint.nanOr(0f).coerceIn(0f, 1f),
        lightLeak = lightLeak.nanOr(0f).coerceIn(0f, 1f),
        vignette = vignette.nanOr(0f).coerceIn(0f, 1f),
        pushPull = pushPull.nanOr(0f).coerceIn(-2f, 2f),
        motion = motion?.sanitized()
    )

    fun deepCopy(): CanonicalLook = copy(
        curveLuma = curveLuma.copyOf(),
        curveRed = curveRed.copyOf(),
        curveGreen = curveGreen.copyOf(),
        curveBlue = curveBlue.copyOf(),
        hsl = hsl.map { it.copy() },
        gradingShadows = gradingShadows.copy(),
        gradingMidtones = gradingMidtones.copy(),
        gradingHighlights = gradingHighlights.copy(),
        gradingGlobal = gradingGlobal.copy(),
        motion = motion?.copy()
    ).sanitized()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CanonicalLook) return false
        return lutBuiltinId == other.lutBuiltinId &&
            lutFileName == other.lutFileName &&
            lutIntensity == other.lutIntensity &&
            exposureEv == other.exposureEv &&
            brightness == other.brightness &&
            contrast == other.contrast &&
            highlights == other.highlights &&
            shadows == other.shadows &&
            whites == other.whites &&
            blacks == other.blacks &&
            blackFloor == other.blackFloor &&
            clarity == other.clarity &&
            dehaze == other.dehaze &&
            highlightRolloff == other.highlightRolloff &&
            warmth == other.warmth &&
            tint == other.tint &&
            curveLuma.contentEquals(other.curveLuma) &&
            curveRed.contentEquals(other.curveRed) &&
            curveGreen.contentEquals(other.curveGreen) &&
            curveBlue.contentEquals(other.curveBlue) &&
            vibrance == other.vibrance &&
            saturation == other.saturation &&
            colorDensity == other.colorDensity &&
            hsl == other.hsl &&
            gradingShadows == other.gradingShadows &&
            gradingMidtones == other.gradingMidtones &&
            gradingHighlights == other.gradingHighlights &&
            gradingGlobal == other.gradingGlobal &&
            gradingBlending == other.gradingBlending &&
            gradingBalance == other.gradingBalance &&
            calibRedHue == other.calibRedHue &&
            calibRedSat == other.calibRedSat &&
            calibGreenHue == other.calibGreenHue &&
            calibGreenSat == other.calibGreenSat &&
            calibBlueHue == other.calibBlueHue &&
            calibBlueSat == other.calibBlueSat &&
            sharpen == other.sharpen &&
            lensSoftness == other.lensSoftness &&
            cornerSoftness == other.cornerSoftness &&
            chromaAberration == other.chromaAberration &&
            halation == other.halation &&
            halationContrast == other.halationContrast &&
            bloom == other.bloom &&
            grain == other.grain &&
            grainSize == other.grainSize &&
            grainSoftness == other.grainSoftness &&
            grainClump == other.grainClump &&
            grainColor == other.grainColor &&
            colorGrain == other.colorGrain &&
            fade == other.fade &&
            paperDmaxTint == other.paperDmaxTint &&
            lightLeak == other.lightLeak &&
            vignette == other.vignette &&
            pushPull == other.pushPull &&
            motion == other.motion &&
            extraMotionJson == other.extraMotionJson
    }

    override fun hashCode(): Int {
        var r = (lutBuiltinId?.hashCode() ?: 0)
        r = 31 * r + (lutFileName?.hashCode() ?: 0)
        r = 31 * r + lutIntensity.hashCode()
        r = 31 * r + exposureEv.hashCode()
        r = 31 * r + contrast.hashCode()
        r = 31 * r + saturation.hashCode()
        r = 31 * r + curveLuma.contentHashCode()
        r = 31 * r + curveRed.contentHashCode()
        r = 31 * r + curveGreen.contentHashCode()
        r = 31 * r + curveBlue.contentHashCode()
        r = 31 * r + hsl.hashCode()
        r = 31 * r + gradingShadows.hashCode()
        r = 31 * r + gradingMidtones.hashCode()
        r = 31 * r + gradingHighlights.hashCode()
        r = 31 * r + gradingGlobal.hashCode()
        r = 31 * r + grain.hashCode()
        r = 31 * r + pushPull.hashCode()
        r = 31 * r + (motion?.hashCode() ?: 0)
        r = 31 * r + (extraMotionJson?.hashCode() ?: 0)
        return r
    }

    companion object {
        val DEFAULT_HSL: List<HslBandGrade> = List(HslBand.entries.size) { HslBandGrade() }

        // phosLit v1 -> canonical v3 normalization helpers
        fun v1BrightnessToV3(v1: Float): Float = (v1.nanOr(0f) * 2f).coerceIn(-1f, 1f)
        fun v1ContrastToV3(v1: Float): Float = ((v1.nanOr(1f) - 1f) * 2f).coerceIn(-1f, 1f)
        fun v1SaturationToV3(v1: Float): Float = (v1.nanOr(1f) - 1f).coerceIn(-1f, 1f)
        fun v1GrainToV3(v1: Float): Float = (v1.nanOr(0f) / 0.4f).coerceIn(0f, 1f)
        fun v1GrainSizeToV3(v1: Float): Float = ((v1.nanOr(1f) - 0.5f) / 2f).coerceIn(0f, 1f)

        // canonical v3 -> phosLit v1 inverse helpers (used by Phase 2 adapters)
        fun v3BrightnessToV1(v3: Float): Float = (v3.nanOr(0f) * 0.5f).coerceIn(-0.5f, 0.5f)
        fun v3ContrastToV1(v3: Float): Float = (1f + v3.nanOr(0f) * 0.5f).coerceIn(0.5f, 1.5f)
        fun v3SaturationToV1(v3: Float): Float = (1f + v3.nanOr(0f)).coerceIn(0f, 2f)
        fun v3GrainToV1(v3: Float): Float = (v3.nanOr(0f) * 0.4f).coerceIn(0f, 0.4f)
        fun v3GrainSizeToV1(v3: Float): Float = (0.5f + v3.nanOr(0.25f) * 2f).coerceIn(0.5f, 2.5f)
    }
}
