package com.reellits.app.lut

import com.reellits.app.core.CubeLut

/**
 * Delegates to `:look-core`'s unified 16-stock 33^3 procedural film LUT catalog
 * so `:phosLit` and `:reelLit` resolve identical built-in stocks.
 */
object BuiltInFilmLuts {

    const val SIZE = com.filmlit.core.BuiltInFilmLuts.SIZE

    data class StockMeta(
        val id: String,
        val title: String,
        val iconKey: String,
        val accentHex: String
    )

    val catalog: List<StockMeta> = com.filmlit.core.BuiltInFilmLuts.catalog.map {
        StockMeta(id = it.id, title = it.title, iconKey = it.iconKey, accentHex = it.accentHex)
    }

    private val cache = mutableMapOf<String, CubeLut>()

    fun getOrCreate(id: String): CubeLut {
        cache[id]?.let { return it }
        val core = com.filmlit.core.BuiltInFilmLuts.getOrCreate(id)
        return CubeLut(
            id = core.id,
            title = core.title,
            size = core.size,
            data = core.data,
            domainMin = core.domainMin,
            domainMax = core.domainMax,
            isBuiltIn = true
        ).also { cache[core.id] = it }
    }
}
