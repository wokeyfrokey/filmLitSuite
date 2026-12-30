package com.reellits.app.templates

import android.content.Context
import com.filmlit.core.FilmlitArchive
import com.reellits.app.core.AspectGate
import com.reellits.app.core.CinemaLookParams
import com.reellits.app.core.CubeLut
import com.reellits.app.core.CurvePoint
import com.reellits.app.core.HslAdjustment
import com.reellits.app.core.HslBand
import com.reellits.app.core.LightLeakEdge
import com.reellits.app.core.LightLeakTone
import com.reellits.app.core.ReelCadence
import com.reellits.app.lut.CubeLutParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Adapter around `:look-core`'s canonical [FilmlitArchive] (`.filmlit`, `schemaVersion: 3`).
 * Exports `.filmlit` v3 archives and imports `.filmlit`, legacy `.phoslit` (v1/v2),
 * and loose UTF-8 `.json`.
 */
object PresetArchive {

    const val EXTENSION = FilmlitArchive.EXTENSION
    const val LEGACY_EXTENSION = FilmlitArchive.LEGACY_EXTENSION
    const val SCHEMA_VERSION = FilmlitArchive.SCHEMA_VERSION

    data class ImportedPreset(
        val params: CinemaLookParams,
        val customLut: CubeLut?
    )

    fun exportTo(
        out: OutputStream,
        params: CinemaLookParams,
        customLutBytes: ByteArray? = null
    ) {
        val storage = object : FilmlitArchive.LutStorage {
            override fun readLutBytes(fileName: String): ByteArray? = customLutBytes
            override fun saveLutBytes(displayName: String, bytes: ByteArray): String = displayName
        }
        val preset = FilmlitArchive.FilmlitPreset(
            id = params.id,
            name = params.name,
            iconKey = params.iconKey,
            accentHex = params.accentHex,
            look = params.toCanonicalLook()
        )
        FilmlitArchive.exportToStream(preset, appName = "reelLit", storage = storage, out = out)
    }

    suspend fun importFrom(
        context: Context,
        inputStream: InputStream
    ): Result<ImportedPreset> = runCatching {
        val lutsDir = File(context.filesDir, "luts").apply { mkdirs() }
        var savedCubeBytes: ByteArray? = null
        val storage = object : FilmlitArchive.LutStorage {
            override fun readLutBytes(fileName: String): ByteArray? = null
            override fun saveLutBytes(displayName: String, bytes: ByteArray): String {
                val safeName = FilmlitArchive.sanitizeFilename(displayName)
                File(lutsDir, safeName).writeBytes(bytes)
                savedCubeBytes = bytes
                return safeName
            }
        }
        val imported = FilmlitArchive.importFromStream(inputStream, storage)
        val c = imported.look
        val freshId = "imp_${UUID.randomUUID().toString().take(8)}"

        var importedLut: CubeLut? = null
        val rawCube = savedCubeBytes
        if (rawCube != null) {
            importedLut = CubeLutParser.parse(
                ByteArrayInputStream(rawCube),
                fallbackTitle = imported.name,
                id = freshId
            ).getOrNull()
        }

        val resolvedLutId = when {
            importedLut != null -> importedLut.id
            c.lutBuiltinId != null -> c.lutBuiltinId!!
            else -> "raw_clean"
        }
        fun toCurve(arr: FloatArray): List<CurvePoint> {
            if (arr.size < 4 || arr.size % 2 != 0) return CinemaLookParams.DEFAULT_CURVE
            val pts = ArrayList<CurvePoint>(arr.size / 2)
            var i = 0
            while (i + 1 < arr.size) {
                pts.add(CurvePoint(arr[i], arr[i + 1]))
                i += 2
            }
            return CinemaLookParams.sanitizeCurve(pts)
        }
        val mp = c.motion
        val params = CinemaLookParams(
            id = freshId,
            name = imported.name,
            iconKey = imported.iconKey,
            accentHex = imported.accentHex,
            lutId = resolvedLutId,
            intensity = c.lutIntensity,
            exposureEv = c.exposureEv,
            warmth = c.warmth,
            tint = c.tint,
            brightness = c.brightness,
            contrast = c.contrast,
            whites = c.whites,
            blacks = c.blacks,
            shadows = c.shadows,
            highlights = c.highlights,
            dehaze = c.dehaze,
            clarity = c.clarity,
            chromaAberration = c.chromaAberration,
            sharpen = c.sharpen,
            lensSoftness = c.lensSoftness,
            cornerSoftness = c.cornerSoftness,
            lumaCurve = toCurve(c.curveLuma),
            redCurve = toCurve(c.curveRed),
            greenCurve = toCurve(c.curveGreen),
            blueCurve = toCurve(c.curveBlue),
            vibrance = c.vibrance,
            saturation = c.saturation,
            colorDensity = c.colorDensity,
            hslBands = List(HslBand.entries.size) { i ->
                val h = c.hsl.getOrNull(i)
                HslAdjustment(h?.hue ?: 0f, h?.saturation ?: 0f, h?.luminance ?: 0f)
            },
            shadowHue = c.gradingShadows.hueDeg,
            shadowSat = c.gradingShadows.sat,
            shadowLum = c.gradingShadows.lum,
            midtoneHue = c.gradingMidtones.hueDeg,
            midtoneSat = c.gradingMidtones.sat,
            midtoneLum = c.gradingMidtones.lum,
            highlightHue = c.gradingHighlights.hueDeg,
            highlightSat = c.gradingHighlights.sat,
            highlightLum = c.gradingHighlights.lum,
            globalHue = c.gradingGlobal.hueDeg,
            globalSat = c.gradingGlobal.sat,
            globalLum = c.gradingGlobal.lum,
            splitBlending = c.gradingBlending,
            splitBalance = c.gradingBalance,
            calibRedHue = c.calibRedHue,
            calibRedSat = c.calibRedSat,
            calibGreenHue = c.calibGreenHue,
            calibGreenSat = c.calibGreenSat,
            calibBlueHue = c.calibBlueHue,
            calibBlueSat = c.calibBlueSat,
            halation = c.halation,
            halationContrast = c.halationContrast,
            bloom = c.bloom,
            highlightRolloff = c.highlightRolloff,
            blackFloor = c.blackFloor,
            paperDmaxTint = c.paperDmaxTint,
            pushPull = c.pushPull,
            grain = c.grain,
            grainSize = c.grainSize,
            grainSoftness = c.grainSoftness,
            grainClump = c.grainClump,
            grainColor = c.grainColor,
            colorGrain = c.colorGrain,
            lightLeak = c.lightLeak,
            fade = c.fade,
            vignette = c.vignette,
            gateWeave = mp?.gateWeave ?: 0f,
            imperfectionShake = mp?.imperfectionShake ?: 0f,
            rollingShake = mp?.rollingShake ?: 0f,
            flicker = mp?.flicker ?: 0f,
            aspectGate = AspectGate.entries.find { it.name == mp?.aspectGate?.name } ?: AspectGate.FULL_16_9,
            reelCadence = ReelCadence.entries.find { it.name == mp?.reelCadence?.name } ?: ReelCadence.NATIVE,
            frameOffsetJitter = mp?.frameOffsetJitter ?: 0f,
            frameLineSlip = mp?.frameLineSlip ?: 0f,
            lightLeakIntensity = mp?.lightLeakIntensity ?: 0f,
            lightLeakFrequency = mp?.lightLeakFrequency ?: 0.35f,
            lightLeakSpeed = mp?.lightLeakSpeed ?: 0.4f,
            lightLeakEdge = LightLeakEdge.entries.find { it.name == mp?.lightLeakEdge?.name } ?: LightLeakEdge.LEFT,
            lightLeakTone = LightLeakTone.entries.find { it.name == mp?.lightLeakTone?.name } ?: LightLeakTone.AMBER_BURN
        ).sanitized()
        ImportedPreset(params = params, customLut = importedLut)
    }

    fun suggestedFileName(name: String): String = FilmlitArchive.suggestedFileName(name)
}
