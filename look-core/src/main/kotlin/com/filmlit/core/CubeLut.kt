package com.filmlit.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Locale

/**
 * Shared 3D LUT container in Adobe `.cube` Red-fastest packing order.
 */
data class CubeLut(
    val id: String,
    val title: String,
    val size: Int,
    val data: FloatArray,
    val domainMin: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMax: FloatArray = floatArrayOf(1f, 1f, 1f),
    val isBuiltIn: Boolean = false
) {
    fun toDirectFloatBuffer(): FloatBuffer {
        val buf = ByteBuffer
            .allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        buf.put(data)
        buf.position(0)
        return buf
    }

    /** Serializes this 3D LUT to valid Adobe `.cube` text in Red-fastest order. */
    fun toCubeText(): String {
        val sb = StringBuilder(data.size * 10 + 128)
        sb.append("TITLE \"").append(title.replace("\"", "")).append("\"\n")
        sb.append("LUT_3D_SIZE ").append(size).append('\n')
        var i = 0
        while (i + 2 < data.size) {
            sb.append(
                String.format(
                    Locale.US,
                    "%.6f %.6f %.6f\n",
                    data[i].coerceIn(0f, 1f),
                    data[i + 1].coerceIn(0f, 1f),
                    data[i + 2].coerceIn(0f, 1f)
                )
            )
            i += 3
        }
        return sb.toString()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CubeLut) return false
        return id == other.id &&
            title == other.title &&
            size == other.size &&
            isBuiltIn == other.isBuiltIn &&
            data.contentEquals(other.data) &&
            domainMin.contentEquals(other.domainMin) &&
            domainMax.contentEquals(other.domainMax)
    }

    override fun hashCode(): Int {
        var r = id.hashCode()
        r = 31 * r + title.hashCode()
        r = 31 * r + size
        r = 31 * r + data.contentHashCode()
        r = 31 * r + domainMin.contentHashCode()
        r = 31 * r + domainMax.contentHashCode()
        r = 31 * r + isBuiltIn.hashCode()
        return r
    }
}
