package com.phoslit.app.camera

import android.content.ContentValues
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.media.ExifInterface
import android.media.Image
import android.os.Environment
import android.provider.MediaStore
import com.phoslit.app.core.AspectRatio
import com.phoslit.app.core.LookParams
import com.phoslit.app.core.RawEncoder
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.nio.charset.StandardCharsets

class AndroidRawEncoder(
    private val context: Context
) : RawEncoder {

    override fun encodeAndSave(
        baseName: String,
        image: Image,
        characteristics: CameraCharacteristics,
        result: TotalCaptureResult,
        cameraId: String,
        look: LookParams?,
        aspectRatio: AspectRatio
    ) {
        // The DNG is the precious artifact: if only the metadata sidecar fails,
        // log it but let the RAW save still report success (the negative is
        // already published to DCIM; failing the whole call would lie about it).
        writeDngAtomic(baseName, image, characteristics, result)
        try {
            writeSidecarAtomic(baseName, image, result, cameraId, look, aspectRatio)
        } catch (e: Exception) {
            android.util.Log.e("AndroidRawEncoder", "Sidecar write failed for $baseName", e)
        }
    }

    /**
     * Gallery-ready film print baked offscreen by the GPU. The frame arrives
     * already upright (rotation applied before the shader), so no EXIF rotate
     * tag is needed; capture time rides the MediaStore DATE_TAKEN column.
     */
    override fun saveFilmJpeg(baseName: String, jpegBytes: ByteArray, dateTakenMs: Long): Boolean {
        val resolver = context.contentResolver
        val fileName = "$baseName.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/phosLit")
            put(MediaStore.MediaColumns.DATE_TAKEN, dateTakenMs)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Failed to create MediaStore entry for $fileName")

        return try {
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(jpegBytes)
                stream.flush()
            } ?: throw IOException("Failed to open output stream for $uri")
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null
            )
            true
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun writeDngAtomic(
        baseName: String,
        image: Image,
        characteristics: CameraCharacteristics,
        result: TotalCaptureResult
    ) {
        val resolver = context.contentResolver
        val fileName = "$baseName.dng"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/x-adobe-dng")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/phosLit")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Failed to create MediaStore entry for $fileName")

        try {
            val out = resolver.openOutputStream(uri)
                ?: throw IOException("Failed to open output stream for $uri")
            out.use { stream ->
                DngCreator(characteristics, result).use { creator ->
                    val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
                    creator.setOrientation(sensorOrientationToExif(sensorOrientation))
                    creator.writeImage(stream, image)
                }
            }

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, publishValues, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun writeSidecarAtomic(
        baseName: String,
        image: Image,
        result: TotalCaptureResult,
        cameraId: String,
        look: LookParams?,
        aspectRatio: AspectRatio
    ) {
        val resolver = context.contentResolver
        val fileName = "$baseName.json"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/phosLit")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values)
            ?: throw IOException("Failed to create MediaStore entry for $fileName")

        try {
            val json = JSONObject().apply {
                put("dngFile", "$baseName.dng")
                put("cameraId", cameraId)
                put("aspectRatio", aspectRatio.label)
                put("sensorTimestampNs", result.get(CaptureResult.SENSOR_TIMESTAMP) ?: image.timestamp)
                put("iso", result.get(CaptureResult.SENSOR_SENSITIVITY) ?: JSONObject.NULL)
                put("exposureTimeNs", result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: JSONObject.NULL)
                put("focalLengthMm", result.get(CaptureResult.LENS_FOCAL_LENGTH)?.takeIf { it.isFinite() }?.toDouble() ?: JSONObject.NULL)
                if (look != null) {
                    val safe = look.clamped()
                    put(
                        "look",
                        JSONObject().apply {
                            put("lutFileName", safe.lutFileName ?: JSONObject.NULL)
                            put("intensity", safe.intensity.toDouble())
                            put("grain", safe.grain.toDouble())
                            put("halation", safe.halation.toDouble())
                            put("vignette", safe.vignette.toDouble())
                            // Non-destructive tone recipe (applied in-shader before the LUT).
                            put("exposureEv", safe.exposureEv.toDouble())
                            put("brightness", safe.brightness.toDouble())
                            put("contrast", safe.contrast.toDouble())
                            put("highlights", safe.highlights.toDouble())
                            put("shadows", safe.shadows.toDouble())
                            put("warmth", safe.warmth.toDouble())
                            // Optional optical film-emulation layer (neutral = pure LUT path).
                            put("bloom", safe.bloom.toDouble())
                            put("chromaAberration", safe.chromaAberration.toDouble())
                            put("grainSize", safe.grainSize.toDouble())
                            put("fade", safe.fade.toDouble())
                            // Vintage optical/photochemical physics layer.
                            put("lensSoftness", safe.lensSoftness.toDouble())
                            put("highlightRolloff", safe.highlightRolloff.toDouble())
                            put("colorGrain", safe.colorGrain.toDouble())
                            put("lightLeak", safe.lightLeak.toDouble())
                            put("blackFloor", safe.blackFloor.toDouble())
                            // Full grading suite recipe.
                            put("whites", safe.whites.toDouble())
                            put("blacks", safe.blacks.toDouble())
                            put("tint", safe.tint.toDouble())
                            put("vibrance", safe.vibrance.toDouble())
                            put("saturation", safe.saturation.toDouble())
                            put("clarity", safe.clarity.toDouble())
                            put("dehaze", safe.dehaze.toDouble())
                            put("sharpen", safe.sharpen.toDouble())
                            put("splitShadowHue", safe.splitShadowHue.toDouble())
                            put("splitShadowSat", safe.splitShadowSat.toDouble())
                            put("splitShadowLum", safe.splitShadowLum.toDouble())
                            put("splitMidtoneHue", safe.splitMidtoneHue.toDouble())
                            put("splitMidtoneSat", safe.splitMidtoneSat.toDouble())
                            put("splitMidtoneLum", safe.splitMidtoneLum.toDouble())
                            put("splitHighlightHue", safe.splitHighlightHue.toDouble())
                            put("splitHighlightSat", safe.splitHighlightSat.toDouble())
                            put("splitHighlightLum", safe.splitHighlightLum.toDouble())
                            put("splitGlobalHue", safe.splitGlobalHue.toDouble())
                            put("splitGlobalSat", safe.splitGlobalSat.toDouble())
                            put("splitGlobalLum", safe.splitGlobalLum.toDouble())
                            put("splitBlending", safe.splitBlending.toDouble())
                            put("splitBalance", safe.splitBalance.toDouble())
                            put("calibRedHue", safe.calibRedHue.toDouble())
                            put("calibRedSat", safe.calibRedSat.toDouble())
                            put("calibGreenHue", safe.calibGreenHue.toDouble())
                            put("calibGreenSat", safe.calibGreenSat.toDouble())
                            put("calibBlueHue", safe.calibBlueHue.toDouble())
                            put("calibBlueSat", safe.calibBlueSat.toDouble())
                            put("hslHue", bandJson(safe.hslHue))
                            put("hslSat", bandJson(safe.hslSat))
                            put("hslLum", bandJson(safe.hslLum))
                            put("curveLuma", bandJson(safe.curveLuma))
                            put("curveRed", bandJson(safe.curveRed))
                            put("curveGreen", bandJson(safe.curveGreen))
                            put("curveBlue", bandJson(safe.curveBlue))
                            // Advanced analog physics.
                            put("grainClump", safe.grainClump.toDouble())
                            put("halationContrast", safe.halationContrast.toDouble())
                            put("paperDmaxTint", safe.paperDmaxTint.toDouble())
                            put("cornerSoftness", safe.cornerSoftness.toDouble())
                            put("pushPull", safe.pushPull.toDouble())
                            put("colorDensity", safe.colorDensity.toDouble())
                            put("grainSoftness", safe.grainSoftness.toDouble())
                            put("grainColor", safe.grainColor.toDouble())
                        }
                    )
                } else {
                    put("look", JSONObject.NULL)
                }
            }

            val out = resolver.openOutputStream(uri)
                ?: throw IOException("Failed to open output stream for $uri")
            out.use { stream ->
                stream.write(json.toString(2).toByteArray(StandardCharsets.UTF_8))
                stream.flush()
            }

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, publishValues, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun bandJson(values: FloatArray): JSONArray {
        val arr = JSONArray()
        for (v in values) arr.put(v.toDouble())
        return arr
    }

    private fun sensorOrientationToExif(degrees: Int): Int = when ((degrees % 360 + 360) % 360) {
        90 -> ExifInterface.ORIENTATION_ROTATE_90
        180 -> ExifInterface.ORIENTATION_ROTATE_180
        270 -> ExifInterface.ORIENTATION_ROTATE_270
        else -> ExifInterface.ORIENTATION_NORMAL
    }
}
