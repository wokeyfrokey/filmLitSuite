package com.filmlit.core

import org.json.JSONObject
import kotlin.math.abs

enum class AspectGate(val label: String, val ratio: Float) {
    FULL_16_9("Full", 16f / 9f),
    ACADEMY_1_85("1.85", 1.85f),
    SCOPE_2_39("2.39", 2.39f),
    REEL_4_3("4:3", 4f / 3f),
    SQUARE_1_1("1:1", 1f),
    VERTICAL_9_16("9:16", 9f / 16f);

    companion object {
        fun fromKey(raw: String?): AspectGate =
            if (raw.isNullOrBlank()) FULL_16_9
            else entries.find { it.name == raw || it.label == raw } ?: FULL_16_9
    }
}

enum class ReelCadence(val label: String, val fps: Float) {
    NATIVE("Native", 0f),
    SUPER_8("18 fps", 18f),
    SILENT_16("16 fps", 16f);

    companion object {
        fun fromKey(raw: String?): ReelCadence =
            if (raw.isNullOrBlank()) NATIVE
            else entries.find { it.name == raw || it.label == raw } ?: NATIVE
    }
}

enum class LightLeakEdge(val label: String) {
    LEFT("Left"),
    RIGHT("Right"),
    TOP_BOTTOM("Gate"),
    RANDOM("Random");

    companion object {
        fun fromKey(raw: String?): LightLeakEdge =
            if (raw.isNullOrBlank()) LEFT
            else entries.find { it.name == raw || it.label == raw } ?: LEFT
    }
}

enum class LightLeakTone(val label: String) {
    AMBER_BURN("Amber"),
    SUN_FLARE("Solar"),
    MAGENTA_BLEED("Magenta");

    companion object {
        fun fromKey(raw: String?): LightLeakTone =
            if (raw.isNullOrBlank()) AMBER_BURN
            else entries.find { it.name == raw || it.label == raw } ?: AMBER_BURN
    }
}

/**
 * Typed `reelLit` motion-picture block carried optionally inside `.filmlit` v3.
 * Pure Kotlin (`org.json` compileOnly) with zero Android/GL imports.
 */
data class MotionParams(
    val gateWeave: Float = 0f,
    val imperfectionShake: Float = 0f,
    val rollingShake: Float = 0f,
    val flicker: Float = 0f,
    val aspectGate: AspectGate = AspectGate.FULL_16_9,
    val reelCadence: ReelCadence = ReelCadence.NATIVE,
    val frameOffsetJitter: Float = 0f,
    val frameLineSlip: Float = 0f,
    val lightLeakIntensity: Float = 0f,
    val lightLeakFrequency: Float = 0.35f,
    val lightLeakSpeed: Float = 0.4f,
    val lightLeakEdge: LightLeakEdge = LightLeakEdge.LEFT,
    val lightLeakTone: LightLeakTone = LightLeakTone.AMBER_BURN
) {
    val isNeutral: Boolean
        get() = abs(gateWeave) < 0.001f &&
            abs(imperfectionShake) < 0.001f &&
            abs(rollingShake) < 0.001f &&
            abs(flicker) < 0.001f &&
            aspectGate == AspectGate.FULL_16_9 &&
            reelCadence == ReelCadence.NATIVE &&
            abs(frameOffsetJitter) < 0.001f &&
            abs(frameLineSlip) < 0.001f &&
            abs(lightLeakIntensity) < 0.001f

    fun sanitized(): MotionParams = MotionParams(
        gateWeave = gateWeave.nanOr(0f).coerceIn(0f, 1f),
        imperfectionShake = imperfectionShake.nanOr(0f).coerceIn(0f, 1f),
        rollingShake = rollingShake.nanOr(0f).coerceIn(0f, 1f),
        flicker = flicker.nanOr(0f).coerceIn(0f, 1f),
        aspectGate = aspectGate,
        reelCadence = reelCadence,
        frameOffsetJitter = frameOffsetJitter.nanOr(0f).coerceIn(0f, 1f),
        frameLineSlip = frameLineSlip.nanOr(0f).coerceIn(0f, 1f),
        lightLeakIntensity = lightLeakIntensity.nanOr(0f).coerceIn(0f, 1f),
        lightLeakFrequency = lightLeakFrequency.nanOr(0.35f).coerceIn(0f, 1f),
        lightLeakSpeed = lightLeakSpeed.nanOr(0.4f).coerceIn(0f, 1f),
        lightLeakEdge = lightLeakEdge,
        lightLeakTone = lightLeakTone
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("gateWeave", gateWeave.toDouble())
        put("imperfectionShake", imperfectionShake.toDouble())
        put("rollingShake", rollingShake.toDouble())
        put("flicker", flicker.toDouble())
        put("aspectGate", aspectGate.name)
        put("reelCadence", reelCadence.name)
        put("frameOffsetJitter", frameOffsetJitter.toDouble())
        put("frameLineSlip", frameLineSlip.toDouble())
        put("lightLeakIntensity", lightLeakIntensity.toDouble())
        put("lightLeakFrequency", lightLeakFrequency.toDouble())
        put("lightLeakSpeed", lightLeakSpeed.toDouble())
        put("lightLeakEdge", lightLeakEdge.name)
        put("lightLeakTone", lightLeakTone.name)
    }

    companion object {
        fun fromJson(obj: JSONObject): MotionParams = MotionParams(
            gateWeave = obj.optDouble("gateWeave", 0.0).toFloat(),
            imperfectionShake = obj.optDouble("imperfectionShake", 0.0).toFloat(),
            rollingShake = obj.optDouble("rollingShake", 0.0).toFloat(),
            flicker = obj.optDouble("flicker", 0.0).toFloat(),
            aspectGate = AspectGate.fromKey(
                obj.optString("aspectGate", obj.optString("aspectRatio", AspectGate.FULL_16_9.name))
            ),
            reelCadence = ReelCadence.fromKey(obj.optString("reelCadence", ReelCadence.NATIVE.name)),
            frameOffsetJitter = obj.optDouble("frameOffsetJitter", 0.0).toFloat(),
            frameLineSlip = obj.optDouble("frameLineSlip", 0.0).toFloat(),
            lightLeakIntensity = obj.optDouble("lightLeakIntensity", 0.0).toFloat(),
            lightLeakFrequency = obj.optDouble("lightLeakFrequency", 0.35).toFloat(),
            lightLeakSpeed = obj.optDouble("lightLeakSpeed", 0.4).toFloat(),
            lightLeakEdge = LightLeakEdge.fromKey(obj.optString("lightLeakEdge", LightLeakEdge.LEFT.name)),
            lightLeakTone = LightLeakTone.fromKey(obj.optString("lightLeakTone", LightLeakTone.AMBER_BURN.name))
        ).sanitized()
    }
}
