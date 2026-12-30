package com.filmlit.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Canonical `.filmlit` (`schemaVersion: 3`) ZIP container writer & universal reader
 * supporting `.filmlit` v3, legacy `.phoslit` (v1/v2), and bare UTF-8 `.json`.
 *
 * Security invariants:
 * - Strict allowlist: only `preset.json` (<= 256 KB) and `lut.cube` (<= 16 MB).
 * - Path-traversal rejection (`..`, `/`, `\`) before any disk write.
 * - Fresh UUID and collision-safe sanitized `.cube` filename on every import.
 * - Lossless `motion` JSON passthrough via `extraMotionJson`.
 */
object FilmlitArchive {

    const val EXTENSION = "filmlit"
    const val LEGACY_EXTENSION = "phoslit"
    const val SCHEMA_VERSION = 3
    const val JSON_ENTRY = "preset.json"
    const val LUT_ENTRY = "lut.cube"

    const val MAX_JSON_BYTES = 256L * 1024L
    const val MAX_LUT_BYTES = 16L * 1024L * 1024L

    private const val ZIP_MAGIC = 0x50
    private val ACCENT_REGEX = Regex("#[0-9A-Fa-f]{6}")
    private val UNSAFE_FILE_CHARS = Regex("[^A-Za-z0-9._-]")

    interface LutStorage {
        fun readLutBytes(fileName: String): ByteArray?
        fun saveLutBytes(displayName: String, bytes: ByteArray): String
        fun bakeNonCatalogBuiltinCube(builtinId: String): ByteArray? = null
    }

    data class FilmlitPreset(
        val id: String,
        val name: String,
        val iconKey: String = "film",
        val accentHex: String = "#FF9F0A",
        val look: CanonicalLook
    )

    // ------------------------------------------------------------------ export

    fun exportToStream(
        preset: FilmlitPreset,
        appName: String,
        storage: LutStorage,
        out: OutputStream
    ) {
        val jsonText = toPresetJson(preset, appName).toString(2)
        val lutBytes = resolveExportLutBytes(preset.look, storage)
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_ENTRY))
            zip.write(jsonText.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            if (lutBytes != null && lutBytes.size <= MAX_LUT_BYTES) {
                zip.putNextEntry(ZipEntry(LUT_ENTRY))
                zip.write(lutBytes)
                zip.closeEntry()
            }
        }
    }

    private fun resolveExportLutBytes(look: CanonicalLook, storage: LutStorage): ByteArray? {
        val builtinId = look.lutBuiltinId
        if (builtinId != null) {
            return if (BuiltInFilmLuts.isCoreCatalogId(builtinId)) {
                null
            } else {
                storage.bakeNonCatalogBuiltinCube(builtinId) ?: BuiltInFilmLuts.bakeCubeBytes(builtinId)
            }
        }
        val fileName = look.lutFileName ?: return null
        if (fileName.isBlank()) return null
        return runCatching { storage.readLutBytes(fileName) }.getOrNull()
    }

    fun toPresetJson(preset: FilmlitPreset, appName: String): JSONObject {
        val l = preset.look.sanitized()
        return JSONObject().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("app", appName)
            put("name", preset.name.ifBlank { "Preset" })
            put("iconKey", preset.iconKey.ifBlank { "film" })
            put("accentHex", if (ACCENT_REGEX.matches(preset.accentHex)) preset.accentHex else "#FF9F0A")

            put("lut", JSONObject().apply {
                put("builtinId", l.lutBuiltinId ?: JSONObject.NULL)
                put("fileName", l.lutFileName ?: JSONObject.NULL)
                put("intensity", l.lutIntensity.toDouble())
            })

            put("light", JSONObject().apply {
                put("exposureEv", l.exposureEv.toDouble())
                put("brightness", l.brightness.toDouble())
                put("contrast", l.contrast.toDouble())
                put("highlights", l.highlights.toDouble())
                put("shadows", l.shadows.toDouble())
                put("whites", l.whites.toDouble())
                put("blacks", l.blacks.toDouble())
                put("blackFloor", l.blackFloor.toDouble())
                put("clarity", l.clarity.toDouble())
                put("dehaze", l.dehaze.toDouble())
                put("highlightRolloff", l.highlightRolloff.toDouble())
            })

            put("whiteBalance", JSONObject().apply {
                put("warmth", l.warmth.toDouble())
                put("tint", l.tint.toDouble())
            })

            put("curves", JSONObject().apply {
                put("luma", floatArrayToJson(l.curveLuma))
                put("red", floatArrayToJson(l.curveRed))
                put("green", floatArrayToJson(l.curveGreen))
                put("blue", floatArrayToJson(l.curveBlue))
            })

            put("color", JSONObject().apply {
                put("vibrance", l.vibrance.toDouble())
                put("saturation", l.saturation.toDouble())
                put("colorDensity", l.colorDensity.toDouble())
                put("hsl", JSONArray().apply {
                    l.hsl.forEach { adj ->
                        put(JSONObject().apply {
                            put("h", adj.hue.toDouble())
                            put("s", adj.saturation.toDouble())
                            put("l", adj.luminance.toDouble())
                        })
                    }
                })
            })

            put("grading", JSONObject().apply {
                put("shadows", wheelToJson(l.gradingShadows))
                put("midtones", wheelToJson(l.gradingMidtones))
                put("highlights", wheelToJson(l.gradingHighlights))
                put("global", wheelToJson(l.gradingGlobal))
                put("blending", l.gradingBlending.toDouble())
                put("balance", l.gradingBalance.toDouble())
            })

            put("calibration", JSONObject().apply {
                put("redHue", l.calibRedHue.toDouble())
                put("redSat", l.calibRedSat.toDouble())
                put("greenHue", l.calibGreenHue.toDouble())
                put("greenSat", l.calibGreenSat.toDouble())
                put("blueHue", l.calibBlueHue.toDouble())
                put("blueSat", l.calibBlueSat.toDouble())
            })

            put("optics", JSONObject().apply {
                put("sharpen", l.sharpen.toDouble())
                put("lensSoftness", l.lensSoftness.toDouble())
                put("cornerSoftness", l.cornerSoftness.toDouble())
                put("chromaAberration", l.chromaAberration.toDouble())
                put("halation", l.halation.toDouble())
                put("halationContrast", l.halationContrast.toDouble())
                put("bloom", l.bloom.toDouble())
            })

            put("film", JSONObject().apply {
                put("grain", l.grain.toDouble())
                put("grainSize", l.grainSize.toDouble())
                put("grainSoftness", l.grainSoftness.toDouble())
                put("grainClump", l.grainClump.toDouble())
                put("grainColor", l.grainColor.toDouble())
                put("colorGrain", l.colorGrain.toDouble())
                put("fade", l.fade.toDouble())
                put("paperDmaxTint", l.paperDmaxTint.toDouble())
                put("lightLeak", l.lightLeak.toDouble())
                put("vignette", l.vignette.toDouble())
                put("pushPull", l.pushPull.toDouble())
            })

            val rawMotion = l.extraMotionJson
            if (!rawMotion.isNullOrBlank()) {
                runCatching { JSONObject(rawMotion) }.getOrNull()?.let { put("motion", it) }
            } else if (l.motion != null) {
                put("motion", l.motion.toJson())
            }
        }
    }

    // ------------------------------------------------------------------ import

    fun importFromStream(input: InputStream, storage: LutStorage): FilmlitPreset {
        val source = if (input.markSupported()) input else BufferedInputStream(input)
        source.mark(4)
        val firstByte = source.read()
        source.reset()
        return if (firstByte == ZIP_MAGIC) {
            importZip(source, storage)
        } else {
            val raw = readLimited(source, MAX_JSON_BYTES).toString(Charsets.UTF_8)
            fromPresetJson(JSONObject(raw), importedLutFileName = null)
        }
    }

    private fun importZip(source: InputStream, storage: LutStorage): FilmlitPreset {
        var jsonBytes: ByteArray? = null
        var lutBytes: ByteArray? = null
        ZipInputStream(source).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val entryName = entry.name
                if (isUnsafePath(entryName)) {
                    throw SecurityException("Rejected unsafe archive entry path: $entryName")
                }
                when (entryName) {
                    JSON_ENTRY -> jsonBytes = readLimited(zip, MAX_JSON_BYTES)
                    LUT_ENTRY -> lutBytes = readLimited(zip, MAX_LUT_BYTES)
                }
                zip.closeEntry()
            }
        }

        val raw = jsonBytes ?: throw IllegalArgumentException("Missing $JSON_ENTRY in preset archive")
        val json = JSONObject(String(raw, Charsets.UTF_8))

        val declaredFile = extractDeclaredCustomLutFile(json)
        if (declaredFile != null && isUnsafePath(declaredFile)) {
            throw SecurityException("Unsafe lut filename in archive: $declaredFile")
        }

        val importedName = lutBytes?.let { bytes ->
            val safeBase = sanitizeFilename(declaredFile ?: "lut.cube").ifBlank { "lut.cube" }
            storage.saveLutBytes("imported_${System.currentTimeMillis()}_$safeBase", bytes)
        }

        return fromPresetJson(json, importedLutFileName = importedName)
    }

    fun fromPresetJson(json: JSONObject, importedLutFileName: String? = null): FilmlitPreset {
        val version = json.optInt("schemaVersion", json.optInt("schema", 1))
        val look = when {
            version >= 3 || json.has("light") || json.has("whiteBalance") -> parseV3(json, importedLutFileName)
            isReelLitV2(json) -> parseReelLitV2(json, importedLutFileName)
            else -> parsePhosLitV1(json, importedLutFileName)
        }
        val accent = json.optString("accentHex", "#FF9F0A")
        return FilmlitPreset(
            id = UUID.randomUUID().toString(),
            name = json.optString("name").ifBlank { "Imported Preset" },
            iconKey = json.optString("iconKey", "film").ifBlank { "film" },
            accentHex = if (ACCENT_REGEX.matches(accent)) accent else "#FF9F0A",
            look = look.sanitized()
        )
    }

    private fun isReelLitV2(json: JSONObject): Boolean =
        json.optInt("schema", 0) == 2 ||
            json.optString("app").equals("reelLit", ignoreCase = true) ||
            (json.has("lutId") && !json.has("lutFileName"))

    // ------------------------------------------------------------- v3 parser

    private fun parseV3(json: JSONObject, importedLutFileName: String?): CanonicalLook {
        val lut = json.optJSONObject("lut")
        val light = json.optJSONObject("light")
        val wb = json.optJSONObject("whiteBalance")
        val curves = json.optJSONObject("curves")
        val color = json.optJSONObject("color")
        val grading = json.optJSONObject("grading")
        val calib = json.optJSONObject("calibration")
        val optics = json.optJSONObject("optics")
        val film = json.optJSONObject("film")
        val motionObj = json.optJSONObject("motion")

        val builtinId = lut?.optNullableString("builtinId")
        val fileName = importedLutFileName ?: lut?.optNullableString("fileName")

        return CanonicalLook(
            lutBuiltinId = builtinId,
            lutFileName = fileName,
            lutIntensity = lut.optFiniteFloat("intensity", 1f),
            exposureEv = light.optFiniteFloat("exposureEv", 0f),
            brightness = light.optFiniteFloat("brightness", 0f),
            contrast = light.optFiniteFloat("contrast", 0f),
            highlights = light.optFiniteFloat("highlights", 0f),
            shadows = light.optFiniteFloat("shadows", 0f),
            whites = light.optFiniteFloat("whites", 0f),
            blacks = light.optFiniteFloat("blacks", 0f),
            blackFloor = light.optFiniteFloat("blackFloor", 0f),
            clarity = light.optFiniteFloat("clarity", 0f),
            dehaze = light.optFiniteFloat("dehaze", 0f),
            highlightRolloff = light.optFiniteFloat("highlightRolloff", 0f),
            warmth = wb.optFiniteFloat("warmth", 0f),
            tint = wb.optFiniteFloat("tint", 0f),
            curveLuma = parseCurve(curves?.optJSONArray("luma")),
            curveRed = parseCurve(curves?.optJSONArray("red")),
            curveGreen = parseCurve(curves?.optJSONArray("green")),
            curveBlue = parseCurve(curves?.optJSONArray("blue")),
            vibrance = color.optFiniteFloat("vibrance", 0f),
            saturation = color.optFiniteFloat("saturation", 0f),
            colorDensity = color.optFiniteFloat("colorDensity", 0f),
            hsl = parseHslObjects(color?.optJSONArray("hsl")),
            gradingShadows = parseWheel(grading?.optJSONObject("shadows")),
            gradingMidtones = parseWheel(grading?.optJSONObject("midtones")),
            gradingHighlights = parseWheel(grading?.optJSONObject("highlights")),
            gradingGlobal = parseWheel(grading?.optJSONObject("global")),
            gradingBlending = grading.optFiniteFloat("blending", 0.5f),
            gradingBalance = grading.optFiniteFloat("balance", 0f),
            calibRedHue = calib.optFiniteFloat("redHue", 0f),
            calibRedSat = calib.optFiniteFloat("redSat", 0f),
            calibGreenHue = calib.optFiniteFloat("greenHue", 0f),
            calibGreenSat = calib.optFiniteFloat("greenSat", 0f),
            calibBlueHue = calib.optFiniteFloat("blueHue", 0f),
            calibBlueSat = calib.optFiniteFloat("blueSat", 0f),
            sharpen = optics.optFiniteFloat("sharpen", 0f),
            lensSoftness = optics.optFiniteFloat("lensSoftness", 0f),
            cornerSoftness = optics.optFiniteFloat("cornerSoftness", 0f),
            chromaAberration = optics.optFiniteFloat("chromaAberration", 0f),
            halation = optics.optFiniteFloat("halation", 0f),
            halationContrast = optics.optFiniteFloat("halationContrast", 0f),
            bloom = optics.optFiniteFloat("bloom", 0f),
            grain = film.optFiniteFloat("grain", 0f),
            grainSize = film.optFiniteFloat("grainSize", 0.25f),
            grainSoftness = film.optFiniteFloat("grainSoftness", 0f),
            grainClump = film.optFiniteFloat("grainClump", 0f),
            grainColor = film.optFiniteFloat("grainColor", 0f),
            colorGrain = film.optFiniteFloat("colorGrain", 0f),
            fade = film.optFiniteFloat("fade", 0f),
            paperDmaxTint = film.optFiniteFloat("paperDmaxTint", 0f),
            lightLeak = film.optFiniteFloat("lightLeak", 0f),
            vignette = film.optFiniteFloat("vignette", 0f),
            pushPull = film.optFiniteFloat("pushPull", 0f),
            motion = motionObj?.let { MotionParams.fromJson(it) },
            extraMotionJson = motionObj?.toString()
        )
    }

    // ------------------------------------------------------------- v2 parser

    private fun parseReelLitV2(json: JSONObject, importedLutFileName: String?): CanonicalLook {
        val rawLutId = json.optNullableString("lutId")
        val builtinId = rawLutId?.takeIf { it != "raw_clean" && BuiltInFilmLuts.isCoreCatalogId(it) }
        val fileName = importedLutFileName ?: rawLutId?.takeIf {
            it != "raw_clean" && !BuiltInFilmLuts.isCoreCatalogId(it) && it.endsWith(".cube")
        }

        val motionObj = json.optJSONObject("motion") ?: extractLegacyMotionObject(json)
        return CanonicalLook(
            lutBuiltinId = builtinId,
            lutFileName = fileName,
            lutIntensity = json.optFiniteFloat("intensity", 1f),
            exposureEv = json.optFiniteFloat("exposureEv", 0f),
            brightness = json.optFiniteFloat("brightness", 0f),
            contrast = json.optFiniteFloat("contrast", 0f),
            highlights = json.optFiniteFloat("highlights", 0f),
            shadows = json.optFiniteFloat("shadows", 0f),
            whites = json.optFiniteFloat("whites", 0f),
            blacks = json.optFiniteFloat("blacks", 0f),
            blackFloor = json.optFiniteFloat("blackFloor", 0f),
            clarity = json.optFiniteFloat("clarity", 0f),
            dehaze = json.optFiniteFloat("dehaze", 0f),
            highlightRolloff = json.optFiniteFloat("highlightRolloff", 0f),
            warmth = json.optFiniteFloat("warmth", 0f),
            tint = json.optFiniteFloat("tint", 0f),
            curveLuma = parseCurve(json.optJSONArray("lumaCurve") ?: json.optJSONArray("curveLuma")),
            curveRed = parseCurve(json.optJSONArray("redCurve") ?: json.optJSONArray("curveRed")),
            curveGreen = parseCurve(json.optJSONArray("greenCurve") ?: json.optJSONArray("curveGreen")),
            curveBlue = parseCurve(json.optJSONArray("blueCurve") ?: json.optJSONArray("curveBlue")),
            vibrance = json.optFiniteFloat("vibrance", 0f),
            saturation = json.optFiniteFloat("saturation", 0f),
            colorDensity = json.optFiniteFloat("colorDensity", 0f),
            hsl = parseHslObjects(json.optJSONArray("hslBands")),
            gradingShadows = ColorWheelGrade(
                hueDeg = json.optFiniteFloat("shadowHue", 0f),
                sat = json.optFiniteFloat("shadowSat", 0f),
                lum = json.optFiniteFloat("shadowLum", 0f)
            ),
            gradingMidtones = ColorWheelGrade(
                hueDeg = json.optFiniteFloat("midtoneHue", 0f),
                sat = json.optFiniteFloat("midtoneSat", 0f),
                lum = json.optFiniteFloat("midtoneLum", 0f)
            ),
            gradingHighlights = ColorWheelGrade(
                hueDeg = json.optFiniteFloat("highlightHue", 0f),
                sat = json.optFiniteFloat("highlightSat", 0f),
                lum = json.optFiniteFloat("highlightLum", 0f)
            ),
            gradingGlobal = ColorWheelGrade(
                hueDeg = json.optFiniteFloat("globalHue", 0f),
                sat = json.optFiniteFloat("globalSat", 0f),
                lum = json.optFiniteFloat("globalLum", 0f)
            ),
            gradingBlending = json.optFiniteFloat("splitBlending", 0.5f),
            gradingBalance = json.optFiniteFloat("splitBalance", 0f),
            calibRedHue = json.optFiniteFloat("calibRedHue", 0f),
            calibRedSat = json.optFiniteFloat("calibRedSat", 0f),
            calibGreenHue = json.optFiniteFloat("calibGreenHue", 0f),
            calibGreenSat = json.optFiniteFloat("calibGreenSat", 0f),
            calibBlueHue = json.optFiniteFloat("calibBlueHue", 0f),
            calibBlueSat = json.optFiniteFloat("calibBlueSat", 0f),
            sharpen = json.optFiniteFloat("sharpen", 0f),
            lensSoftness = json.optFiniteFloat("lensSoftness", 0f),
            cornerSoftness = json.optFiniteFloat("cornerSoftness", 0f),
            chromaAberration = json.optFiniteFloat("chromaAberration", 0f),
            halation = json.optFiniteFloat("halation", 0f),
            halationContrast = json.optFiniteFloat("halationContrast", 0f),
            bloom = json.optFiniteFloat("bloom", 0f),
            grain = json.optFiniteFloat("grain", 0f),
            grainSize = json.optFiniteFloat("grainSize", 0.25f),
            grainSoftness = json.optFiniteFloat("grainSoftness", 0f),
            grainClump = json.optFiniteFloat("grainClump", 0f),
            grainColor = json.optFiniteFloat("grainColor", 0f),
            colorGrain = json.optFiniteFloat("colorGrain", 0f),
            fade = json.optFiniteFloat("fade", 0f),
            paperDmaxTint = json.optFiniteFloat("paperDmaxTint", 0f),
            lightLeak = json.optFiniteFloat("lightLeak", 0f),
            vignette = json.optFiniteFloat("vignette", 0f),
            pushPull = json.optFiniteFloat("pushPull", 0f),
            motion = motionObj?.let { MotionParams.fromJson(it) },
            extraMotionJson = motionObj?.toString()
        )
    }

    // ------------------------------------------------------------- v1 parser

    private fun parsePhosLitV1(json: JSONObject, importedLutFileName: String?): CanonicalLook {
        val rawLut = json.optNullableString("lutFileName")
        val builtinId = rawLut?.takeIf { BuiltInFilmLuts.isBuiltin(it) }?.let { BuiltInFilmLuts.keyOf(it) }
        val fileName = importedLutFileName ?: rawLut?.takeUnless { BuiltInFilmLuts.isBuiltin(it) }

        val hslHue = json.optJSONArray("hslHue")
        val hslSat = json.optJSONArray("hslSat")
        val hslLum = json.optJSONArray("hslLum")
        val hsl = List(HslBand.entries.size) { i ->
            HslBandGrade(
                hue = hslHue.optFiniteFloatAt(i, 0f),
                saturation = hslSat.optFiniteFloatAt(i, 0f),
                luminance = hslLum.optFiniteFloatAt(i, 0f)
            )
        }

        val motionObj = json.optJSONObject("motion")
        return CanonicalLook(
            lutBuiltinId = builtinId,
            lutFileName = fileName,
            lutIntensity = json.optFiniteFloat("intensity", 1f),
            exposureEv = json.optFiniteFloat("exposureEv", 0f),
            brightness = CanonicalLook.v1BrightnessToV3(json.optFiniteFloat("brightness", 0f)),
            contrast = CanonicalLook.v1ContrastToV3(json.optFiniteFloat("contrast", 1f)),
            highlights = json.optFiniteFloat("highlights", 0f),
            shadows = json.optFiniteFloat("shadows", 0f),
            whites = json.optFiniteFloat("whites", 0f),
            blacks = json.optFiniteFloat("blacks", 0f),
            blackFloor = json.optFiniteFloat("blackFloor", 0f),
            clarity = json.optFiniteFloat("clarity", 0f),
            dehaze = json.optFiniteFloat("dehaze", 0f),
            highlightRolloff = json.optFiniteFloat("highlightRolloff", 0f),
            warmth = json.optFiniteFloat("warmth", 0f),
            tint = json.optFiniteFloat("tint", 0f),
            curveLuma = parseCurve(json.optJSONArray("curveLuma")),
            curveRed = parseCurve(json.optJSONArray("curveRed")),
            curveGreen = parseCurve(json.optJSONArray("curveGreen")),
            curveBlue = parseCurve(json.optJSONArray("curveBlue")),
            vibrance = json.optFiniteFloat("vibrance", 0f),
            saturation = CanonicalLook.v1SaturationToV3(json.optFiniteFloat("saturation", 1f)),
            colorDensity = json.optFiniteFloat("colorDensity", 0f),
            hsl = hsl,
            gradingShadows = ColorWheelGrade(
                hueDeg = json.optFiniteFloat("splitShadowHue", 30f),
                sat = json.optFiniteFloat("splitShadowSat", 0f),
                lum = 0f
            ),
            gradingMidtones = ColorWheelGrade(),
            gradingHighlights = ColorWheelGrade(
                hueDeg = json.optFiniteFloat("splitHighlightHue", 210f),
                sat = json.optFiniteFloat("splitHighlightSat", 0f),
                lum = 0f
            ),
            gradingGlobal = ColorWheelGrade(),
            gradingBlending = 0.5f,
            gradingBalance = json.optFiniteFloat("splitBalance", 0f),
            sharpen = json.optFiniteFloat("sharpen", 0f),
            lensSoftness = json.optFiniteFloat("lensSoftness", 0f),
            cornerSoftness = json.optFiniteFloat("cornerSoftness", 0f),
            chromaAberration = json.optFiniteFloat("chromaAberration", 0f),
            halation = json.optFiniteFloat("halation", 0f),
            halationContrast = json.optFiniteFloat("halationContrast", 0f),
            bloom = json.optFiniteFloat("bloom", 0f),
            grain = CanonicalLook.v1GrainToV3(json.optFiniteFloat("grain", 0f)),
            grainSize = CanonicalLook.v1GrainSizeToV3(json.optFiniteFloat("grainSize", 1f)),
            grainSoftness = json.optFiniteFloat("grainSoftness", 0f),
            grainClump = json.optFiniteFloat("grainClump", 0f),
            grainColor = json.optFiniteFloat("grainColor", 0f),
            colorGrain = json.optFiniteFloat("colorGrain", 0f),
            fade = json.optFiniteFloat("fade", 0f),
            paperDmaxTint = json.optFiniteFloat("paperDmaxTint", 0f),
            lightLeak = json.optFiniteFloat("lightLeak", 0f),
            vignette = json.optFiniteFloat("vignette", 0f),
            pushPull = json.optFiniteFloat("pushPull", 0f),
            motion = motionObj?.let { MotionParams.fromJson(it) },
            extraMotionJson = motionObj?.toString()
        )
    }

    // -------------------------------------------------------------- helpers

    private fun extractLegacyMotionObject(json: JSONObject): JSONObject? {
        val keys = listOf(
            "gateWeave", "imperfectionShake", "rollingShake", "flicker",
            "aspectGate", "reelCadence", "frameOffsetJitter", "frameLineSlip",
            "lightLeakIntensity", "lightLeakFrequency", "lightLeakSpeed",
            "lightLeakEdge", "lightLeakTone"
        )
        if (keys.none { json.has(it) }) return null
        return JSONObject().apply {
            for (k in keys) {
                if (json.has(k)) put(k, json.get(k))
            }
        }
    }

    private fun extractDeclaredCustomLutFile(json: JSONObject): String? {
        val v3File = json.optJSONObject("lut")?.optNullableString("fileName")
        if (v3File != null) return v3File
        val v1File = json.optNullableString("lutFileName")
        if (v1File != null && !BuiltInFilmLuts.isBuiltin(v1File)) return v1File
        return null
    }

    private fun wheelToJson(w: ColorWheelGrade): JSONObject = JSONObject().apply {
        put("hueDeg", w.hueDeg.toDouble())
        put("sat", w.sat.toDouble())
        put("lum", w.lum.toDouble())
    }

    private fun parseWheel(obj: JSONObject?): ColorWheelGrade =
        if (obj == null) ColorWheelGrade()
        else ColorWheelGrade(
            hueDeg = obj.optFiniteFloat("hueDeg", 0f),
            sat = obj.optFiniteFloat("sat", 0f),
            lum = obj.optFiniteFloat("lum", 0f)
        ).sanitized()

    private fun parseHslObjects(arr: JSONArray?): List<HslBandGrade> =
        List(HslBand.entries.size) { i ->
            val item = arr?.optJSONObject(i) ?: return@List HslBandGrade()
            HslBandGrade(
                hue = item.optFiniteFloat("h", 0f),
                saturation = item.optFiniteFloat("s", 0f),
                luminance = item.optFiniteFloat("l", 0f)
            ).sanitized()
        }

    private fun floatArrayToJson(arr: FloatArray): JSONArray = JSONArray().apply {
        for (v in arr) put(v.toDouble())
    }

    private fun parseCurve(arr: JSONArray?): FloatArray {
        if (arr == null || arr.length() < 2) return ToneCurveMath.IDENTITY_CURVE.copyOf()
        if (arr.optJSONArray(0) != null) {
            val flat = FloatArray(arr.length() * 2)
            var count = 0
            for (i in 0 until arr.length()) {
                val pt = arr.optJSONArray(i) ?: continue
                if (pt.length() >= 2) {
                    val x = pt.optFiniteFloatAt(0, Float.NaN)
                    val y = pt.optFiniteFloatAt(1, Float.NaN)
                    if (x.isFinite() && y.isFinite()) {
                        flat[count++] = x
                        flat[count++] = y
                    }
                }
            }
            return if (count >= 4) ToneCurveMath.sanitize(flat.copyOf(count))
            else ToneCurveMath.IDENTITY_CURVE.copyOf()
        }
        if (arr.length() < 4 || arr.length() % 2 != 0) return ToneCurveMath.IDENTITY_CURVE.copyOf()
        val flat = FloatArray(arr.length()) { idx -> arr.optFiniteFloatAt(idx, Float.NaN) }
        return ToneCurveMath.sanitize(flat)
    }

    private fun JSONObject?.optFiniteFloat(key: String, neutral: Float): Float {
        if (this == null || !has(key) || isNull(key)) return neutral
        val raw = opt(key)
        val parsed = when (raw) {
            is Number -> raw.toFloat()
            is String -> raw.toFloatOrNull() ?: neutral
            else -> neutral
        }
        return parsed.nanOr(neutral)
    }

    private fun JSONArray?.optFiniteFloatAt(index: Int, neutral: Float): Float {
        if (this == null || index < 0 || index >= length() || isNull(index)) return neutral
        val raw = opt(index)
        val parsed = when (raw) {
            is Number -> raw.toFloat()
            is String -> raw.toFloatOrNull() ?: neutral
            else -> neutral
        }
        return parsed.nanOr(neutral)
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().ifBlank { null }
    }

    fun isUnsafePath(entryName: String): Boolean =
        entryName.contains("..") ||
            entryName.contains('/') ||
            entryName.contains('\\') ||
            entryName.contains(":/")

    fun sanitizeFilename(name: String): String =
        name.replace(UNSAFE_FILE_CHARS, "_")

    private fun readLimited(stream: InputStream, max: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = stream.read(buf)
            if (n == -1) break
            total += n
            if (total > max) {
                throw IllegalArgumentException("Preset entry exceeds size limit ($max bytes)")
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    fun suggestedFileName(name: String): String {
        val safe = name
            .trim()
            .ifBlank { "filmlit-preset" }
            .replace(Regex("[^a-zA-Z0-9 ._()-]"), "")
            .replace(Regex("\\s+"), " ")
        return "$safe.$EXTENSION"
    }
}
