package com.phoslit.app.templates

import com.filmlit.core.FilmlitArchive
import com.phoslit.app.core.LookParams
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream

/**
 * Adapter around `:look-core`'s canonical [FilmlitArchive] (`.filmlit`, `schemaVersion: 3`).
 * Exports `.filmlit` v3 archives and imports `.filmlit`, legacy `.phoslit` (v1/v2),
 * and loose UTF-8 `.json`, preserving `extraMotionJson` losslessly.
 */
object PresetArchive {

    const val EXTENSION = FilmlitArchive.EXTENSION
    const val LEGACY_EXTENSION = FilmlitArchive.LEGACY_EXTENSION
    const val SCHEMA_VERSION = FilmlitArchive.SCHEMA_VERSION
    const val JSON_ENTRY = FilmlitArchive.JSON_ENTRY
    const val LUT_ENTRY = FilmlitArchive.LUT_ENTRY

    const val MAX_JSON_BYTES = FilmlitArchive.MAX_JSON_BYTES
    const val MAX_LUT_BYTES = FilmlitArchive.MAX_LUT_BYTES

    interface PresetLutStorage {
        fun readLutBytes(fileName: String): ByteArray?
        fun saveLutBytes(displayName: String, bytes: ByteArray): String
    }

    private fun adaptStorage(store: PresetLutStorage): FilmlitArchive.LutStorage =
        object : FilmlitArchive.LutStorage {
            override fun readLutBytes(fileName: String): ByteArray? = store.readLutBytes(fileName)
            override fun saveLutBytes(displayName: String, bytes: ByteArray): String =
                store.saveLutBytes(displayName, bytes)
        }

    fun toFilmlitPreset(template: FilmTemplate): FilmlitArchive.FilmlitPreset =
        FilmlitArchive.FilmlitPreset(
            id = template.id,
            name = template.name,
            iconKey = template.iconKey,
            accentHex = template.accentHex,
            look = template.toLookParams().toCanonicalLook(extraMotionJson = template.extraMotionJson)
        )

    fun exportToStream(
        template: FilmTemplate,
        templateStore: PresetLutStorage,
        out: OutputStream
    ) {
        FilmlitArchive.exportToStream(
            preset = toFilmlitPreset(template),
            appName = "phosLit",
            storage = adaptStorage(templateStore),
            out = out
        )
    }

    fun presetJson(template: FilmTemplate): JSONObject =
        FilmlitArchive.toPresetJson(toFilmlitPreset(template), appName = "phosLit")

    fun importFromStream(
        `in`: InputStream,
        templateStore: PresetLutStorage
    ): FilmTemplate {
        val imported = FilmlitArchive.importFromStream(`in`, adaptStorage(templateStore))
        val params = LookParams.fromCanonicalLook(imported.look)
        val iconKey = PresetIcon.fromKey(imported.iconKey).key
        return FilmTemplate(
            id = imported.id,
            name = imported.name,
            iconKey = iconKey,
            accentHex = imported.accentHex,
            lutFileName = params.lutFileName,
            intensity = params.intensity,
            grain = params.grain,
            halation = params.halation,
            vignette = params.vignette,
            exposureEv = params.exposureEv,
            brightness = params.brightness,
            contrast = params.contrast,
            highlights = params.highlights,
            shadows = params.shadows,
            warmth = params.warmth,
            bloom = params.bloom,
            chromaAberration = params.chromaAberration,
            grainSize = params.grainSize,
            fade = params.fade,
            lensSoftness = params.lensSoftness,
            highlightRolloff = params.highlightRolloff,
            colorGrain = params.colorGrain,
            lightLeak = params.lightLeak,
            blackFloor = params.blackFloor,
            whites = params.whites,
            blacks = params.blacks,
            tint = params.tint,
            vibrance = params.vibrance,
            saturation = params.saturation,
            clarity = params.clarity,
            dehaze = params.dehaze,
            splitShadowHue = params.splitShadowHue,
            splitShadowSat = params.splitShadowSat,
            splitShadowLum = params.splitShadowLum,
            splitMidtoneHue = params.splitMidtoneHue,
            splitMidtoneSat = params.splitMidtoneSat,
            splitMidtoneLum = params.splitMidtoneLum,
            splitHighlightHue = params.splitHighlightHue,
            splitHighlightSat = params.splitHighlightSat,
            splitHighlightLum = params.splitHighlightLum,
            splitGlobalHue = params.splitGlobalHue,
            splitGlobalSat = params.splitGlobalSat,
            splitGlobalLum = params.splitGlobalLum,
            splitBlending = params.splitBlending,
            splitBalance = params.splitBalance,
            calibRedHue = params.calibRedHue,
            calibRedSat = params.calibRedSat,
            calibGreenHue = params.calibGreenHue,
            calibGreenSat = params.calibGreenSat,
            calibBlueHue = params.calibBlueHue,
            calibBlueSat = params.calibBlueSat,
            sharpen = params.sharpen,
            hslHue = params.hslHue,
            hslSat = params.hslSat,
            hslLum = params.hslLum,
            curveLuma = params.curveLuma,
            curveRed = params.curveRed,
            curveGreen = params.curveGreen,
            curveBlue = params.curveBlue,
            grainClump = params.grainClump,
            halationContrast = params.halationContrast,
            paperDmaxTint = params.paperDmaxTint,
            cornerSoftness = params.cornerSoftness,
            pushPull = params.pushPull,
            colorDensity = params.colorDensity,
            grainSoftness = params.grainSoftness,
            grainColor = params.grainColor,
            extraMotionJson = imported.look.extraMotionJson
        )
    }

    fun suggestedFileName(template: FilmTemplate): String =
        FilmlitArchive.suggestedFileName(template.name)
}
