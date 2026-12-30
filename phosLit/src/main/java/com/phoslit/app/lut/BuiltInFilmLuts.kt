package com.phoslit.app.lut

import com.phoslit.app.core.CubeLut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Delegates 100% to `:look-core`'s unified 16-stock 33^3 procedural film LUT catalog
 * so `:phosLit` and `:reelLit` produce bit-identical 3D LUT tables for every shared
 * `builtin:<id>` stock.
 */
object BuiltInFilmLuts {

    const val PREFIX = com.filmlit.core.BuiltInFilmLuts.PREFIX
    private val cached = ConcurrentHashMap<String, CubeLut>()

    fun isBuiltin(fileName: String?): Boolean =
        com.filmlit.core.BuiltInFilmLuts.isBuiltin(fileName)

    fun keyOf(fileName: String): String =
        com.filmlit.core.BuiltInFilmLuts.keyOf(fileName)

    fun displayLabel(fileName: String?): String? =
        com.filmlit.core.BuiltInFilmLuts.displayLabel(fileName)

    suspend fun get(key: String): CubeLut? = withContext(Dispatchers.Default) {
        val normalized = keyOf(key)
        cached[normalized]?.let { return@withContext it }
        val core = com.filmlit.core.BuiltInFilmLuts.get(normalized) ?: return@withContext null
        CubeLut(
            title = core.title,
            size = core.size,
            data = core.toDirectFloatBuffer()
        ).also { cached[normalized] = it }
    }
}
