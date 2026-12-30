package com.filmlit.core

import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Pure-Kotlin Adobe/Resolve `.cube` 3D LUT parser (`LUT_3D_SIZE` 2..129).
 */
object LutParser {

    private val WHITESPACE = Regex("\\s+")

    fun parse(
        bytes: ByteArray,
        fallbackTitle: String = "Untitled LUT",
        id: String = "custom_${UUID.randomUUID().toString().take(8)}"
    ): CubeLut = parse(ByteArrayInputStream(bytes), fallbackTitle, id)

    fun parse(
        inputStream: InputStream,
        fallbackTitle: String = "Untitled LUT",
        id: String = "custom_${UUID.randomUUID().toString().take(8)}"
    ): CubeLut {
        var title = fallbackTitle
        var size = -1
        val domainMin = floatArrayOf(0f, 0f, 0f)
        val domainMax = floatArrayOf(1f, 1f, 1f)
        var values: FloatArray? = null
        var valueCount = 0
        val preHeaderValues = ArrayList<Float>()

        BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).use { reader ->
            var rawLine: String? = reader.readLine()
            while (rawLine != null) {
                val commentIndex = rawLine.indexOf('#')
                val line = (if (commentIndex >= 0) rawLine.substring(0, commentIndex) else rawLine).trim()
                if (line.isNotEmpty()) {
                    when {
                        line.startsWith("TITLE", ignoreCase = true) -> {
                            val parsedTitle = line.substring(5).trim().trim('"').trim()
                            if (parsedTitle.isNotEmpty()) title = parsedTitle
                        }
                        line.startsWith("LUT_3D_SIZE", ignoreCase = true) -> {
                            val tokens = line.split(WHITESPACE)
                            require(tokens.size >= 2) { "Invalid LUT_3D_SIZE directive: $line" }
                            val parsedSize = tokens[1].toIntOrNull()
                                ?: throw IllegalArgumentException("Invalid LUT_3D_SIZE value: ${tokens[1]}")
                            require(parsedSize in 2..129) { "Unsupported LUT_3D_SIZE: $parsedSize" }
                            size = parsedSize
                            val expected = size * size * size * 3
                            values = FloatArray(expected)
                            if (preHeaderValues.isNotEmpty()) {
                                for (v in preHeaderValues) {
                                    require(valueCount < expected) {
                                        "LUT contains more entries than expected for ${size}x${size}x${size}"
                                    }
                                    values!![valueCount++] = v
                                }
                                preHeaderValues.clear()
                            }
                        }
                        line.startsWith("DOMAIN_MIN", ignoreCase = true) -> {
                            val parts = line.split(WHITESPACE)
                            if (parts.size >= 4) {
                                domainMin[0] = parts[1].toFloatOrNull()?.nanOr(0f) ?: 0f
                                domainMin[1] = parts[2].toFloatOrNull()?.nanOr(0f) ?: 0f
                                domainMin[2] = parts[3].toFloatOrNull()?.nanOr(0f) ?: 0f
                            }
                        }
                        line.startsWith("DOMAIN_MAX", ignoreCase = true) -> {
                            val parts = line.split(WHITESPACE)
                            if (parts.size >= 4) {
                                domainMax[0] = parts[1].toFloatOrNull()?.nanOr(1f) ?: 1f
                                domainMax[1] = parts[2].toFloatOrNull()?.nanOr(1f) ?: 1f
                                domainMax[2] = parts[3].toFloatOrNull()?.nanOr(1f) ?: 1f
                            }
                        }
                        line.startsWith("LUT_1D_SIZE", ignoreCase = true) ||
                            line.startsWith("LUT_1D_INPUT_RANGE", ignoreCase = true) ||
                            line.startsWith("LUT_3D_INPUT_RANGE", ignoreCase = true) -> Unit
                        else -> {
                            val parts = line.split(WHITESPACE)
                            if (parts.size == 3) {
                                val r = parts[0].toFloatOrNull()
                                val g = parts[1].toFloatOrNull()
                                val b = parts[2].toFloatOrNull()
                                if (r != null && g != null && b != null) {
                                    val arr = values
                                    if (arr != null) {
                                        if (valueCount + 3 <= arr.size) {
                                            arr[valueCount++] = r.nanOr(0f).coerceIn(0f, 1f)
                                            arr[valueCount++] = g.nanOr(0f).coerceIn(0f, 1f)
                                            arr[valueCount++] = b.nanOr(0f).coerceIn(0f, 1f)
                                        } else {
                                            valueCount += 3
                                        }
                                    } else {
                                        preHeaderValues.add(r.nanOr(0f).coerceIn(0f, 1f))
                                        preHeaderValues.add(g.nanOr(0f).coerceIn(0f, 1f))
                                        preHeaderValues.add(b.nanOr(0f).coerceIn(0f, 1f))
                                    }
                                }
                            }
                        }
                    }
                }
                rawLine = reader.readLine()
            }
        }

        require(size > 1) { "Missing or invalid LUT_3D_SIZE in .cube file" }
        val expectedCount = size * size * size * 3
        val dataArray = values
        require(dataArray != null && valueCount == expectedCount) {
            "Invalid 3D LUT entry count: expected $expectedCount floats (${size}^3 * 3), found $valueCount"
        }

        return CubeLut(
            id = id,
            title = title,
            size = size,
            data = dataArray,
            domainMin = domainMin,
            domainMax = domainMax,
            isBuiltIn = false
        )
    }

    fun createIdentity(size: Int = 17): CubeLut {
        require(size >= 2) { "Identity LUT size must be >= 2" }
        val data = FloatArray(size * size * size * 3)
        val invMax = 1.0f / (size - 1).toFloat()
        var idx = 0
        for (b in 0 until size) {
            val bf = b * invMax
            for (g in 0 until size) {
                val gf = g * invMax
                for (r in 0 until size) {
                    data[idx++] = r * invMax
                    data[idx++] = gf
                    data[idx++] = bf
                }
            }
        }
        return CubeLut(id = "identity_$size", title = "Identity", size = size, data = data, isBuiltIn = true)
    }
}
