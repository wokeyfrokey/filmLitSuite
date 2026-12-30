package com.filmlit.core

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow

/**
 * Unified 16-stock 33^3 procedural film LUT catalog shared across `:phosLit` and `:reelLit`.
 * Color-science-only 3D matrices (no brand/film trademarks). Zero Android/GL imports.
 */
object BuiltInFilmLuts {

    const val PREFIX = "builtin:"
    const val SIZE = 33

    data class StockMeta(
        val id: String,
        val title: String,
        val iconKey: String,
        val accentHex: String
    )

    val catalog: List<StockMeta> = listOf(
        StockMeta("raw_clean", "RAW Clean", "raw", "#FFFFFF"),
        StockMeta("8mm_home_reel", "8mm Home Reel", "reel", "#FF9F0A"),
        StockMeta("matinee_35", "Matinee 35", "cinema", "#FFD60A"),
        StockMeta("tungsten_800", "Tungsten 800", "night", "#64D2FF"),
        StockMeta("shoebox_94", "Shoebox 94", "warm", "#FF9F68"),
        StockMeta("instant_matte", "Instant Matte", "matte", "#D1D1D6"),
        StockMeta("sunlit_400", "Sunlit 400", "daylight", "#FFB340"),
        StockMeta("jade_transit", "Jade Transit", "transit", "#30D158"),
        StockMeta("neon_fluor", "Neon Fluor", "neon", "#5AC8FA"),
        StockMeta("cobalt_98", "Cobalt 98", "cool", "#0A84FF"),
        StockMeta("overpass_bleach", "Overpass Bleach", "mono", "#A1A1A6"),
        StockMeta("rust_coast", "Rust & Coast", "warm", "#FF6B35"),
        StockMeta("seaside_air", "Seaside Air", "daylight", "#70D7FF"),
        StockMeta("lobby_pastel", "Lobby Pastel", "warm", "#F4A2B8"),
        StockMeta("yellow_train", "Yellow Train", "daylight", "#E5B94C"),
        StockMeta("velvet_parlor", "Velvet Parlor", "night", "#B56B7A")
    )

    val CORE_CATALOG_IDS: Set<String> = catalog.map { it.id }.toSet()

    private val metaById: Map<String, StockMeta> = catalog.associateBy { it.id }
    private val cache = ConcurrentHashMap<String, CubeLut>()

    fun isCoreCatalogId(id: String): Boolean = id in CORE_CATALOG_IDS

    fun isBuiltin(ref: String?): Boolean = ref?.startsWith(PREFIX) == true

    fun keyOf(ref: String): String = ref.removePrefix(PREFIX)

    fun displayLabel(ref: String?): String? = when {
        ref.isNullOrBlank() -> null
        isBuiltin(ref) -> metaById[keyOf(ref)]?.title ?: keyOf(ref)
        else -> ref.removeSuffix(".cube")
    }

    fun get(id: String): CubeLut? {
        val key = keyOf(id)
        val meta = metaById[key] ?: return null
        return cache.computeIfAbsent(key) { generate(meta) }
    }

    fun getOrCreate(id: String): CubeLut {
        val key = keyOf(id)
        val meta = metaById[key] ?: catalog.first()
        return cache.computeIfAbsent(meta.id) { generate(meta) }
    }

    /** Bakes a core catalog stock to UTF-8 Adobe `.cube` bytes (33^3). */
    fun bakeCubeBytes(id: String): ByteArray? = get(id)?.toCubeText()?.toByteArray(Charsets.UTF_8)

    private fun generate(meta: StockMeta): CubeLut {
        val n = SIZE
        val data = FloatArray(n * n * n * 3)
        val inv = 1f / (n - 1f)
        var idx = 0
        for (bi in 0 until n) {
            val b0 = bi * inv
            for (gi in 0 until n) {
                val g0 = gi * inv
                for (ri in 0 until n) {
                    val r0 = ri * inv
                    val (r, g, b) = applyStock(meta.id, r0, g0, b0)
                    data[idx++] = r.nanOr(r0).coerceIn(0f, 1f)
                    data[idx++] = g.nanOr(g0).coerceIn(0f, 1f)
                    data[idx++] = b.nanOr(b0).coerceIn(0f, 1f)
                }
            }
        }
        return CubeLut(
            id = meta.id,
            title = meta.title,
            size = n,
            data = data,
            isBuiltIn = true
        )
    }

    private fun applyStock(id: String, r0: Float, g0: Float, b0: Float): Triple<Float, Float, Float> {
        var r = r0
        var g = g0
        var b = b0
        val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b

        when (id) {
            "raw_clean" -> Unit
            "8mm_home_reel" -> {
                r *= 1.07f
                g *= 1.01f
                b *= 0.86f
                val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = lerp(l, r, 0.92f)
                g = lerp(l, g, 0.92f)
                b = lerp(l, b, 0.92f)
                val sh = (1f - luma).pow(2f)
                r += sh * 0.020f
                b -= sh * 0.015f
            }
            "matinee_35" -> {
                val sh = (1f - luma).pow(2f)
                val hi = luma.pow(1.6f)
                r += hi * 0.08f - sh * 0.045f
                g += hi * 0.03f + sh * 0.015f
                b -= hi * 0.06f - sh * 0.06f
            }
            "tungsten_800" -> {
                r *= 0.90f
                g *= 0.98f
                b *= 1.14f
                val hi = smoothstep(0.65f, 1.0f, luma)
                r += hi * 0.09f
                b -= hi * 0.04f
            }
            "shoebox_94" -> {
                r *= 1.06f
                g *= 1.02f
                b *= 0.91f
            }
            "instant_matte" -> {
                r += luma * 0.03f
                g += (1f - luma) * 0.03f
                b += (1f - luma) * 0.025f
            }
            "sunlit_400" -> {
                r *= 1.08f
                g *= 1.03f
                b *= 0.92f
                val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = lerp(l, r, 1.14f)
                g = lerp(l, g, 1.12f)
                b = lerp(l, b, 1.04f)
            }
            "jade_transit" -> {
                r *= 0.94f
                g *= 1.05f
                b *= 1.02f
                val sh = (1f - luma).pow(1.8f)
                g += sh * 0.045f
                r -= sh * 0.02f
            }
            "neon_fluor" -> {
                r *= 0.96f
                g *= 1.06f
                b *= 1.10f
                val hi = smoothstep(0.6f, 1.0f, luma)
                r += hi * 0.07f
                b += hi * 0.05f
            }
            "cobalt_98" -> {
                r *= 0.91f
                g *= 0.97f
                b *= 1.12f
                val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = lerp(l, r, 0.90f)
                g = lerp(l, g, 0.95f)
                b = lerp(l, b, 1.10f)
            }
            "overpass_bleach" -> {
                r = lerp(r, luma, 0.72f) * 0.98f
                g = lerp(g, luma, 0.72f)
                b = lerp(b, luma, 0.72f) * 1.03f
            }
            "rust_coast" -> {
                r *= 1.10f
                g *= 0.99f
                b *= 0.88f
                val sh = (1f - luma).pow(2.0f)
                b += sh * 0.06f
                r += smoothstep(0.3f, 0.8f, luma) * 0.05f
            }
            "seaside_air" -> {
                r *= 0.95f
                g *= 0.98f
                b *= 1.01f
                val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = lerp(l, r, 0.88f)
                g = lerp(l, g, 0.93f)
                b = lerp(l, b, 1.00f)
            }
            "lobby_pastel" -> {
                val shW = (1f - luma) * (1f - luma)
                val hiW = smoothstep(0.55f, 0.95f, luma)
                val blueDom = smoothstep(0.02f, 0.18f, b - maxOf(r, g * 0.92f))
                g += 0.035f * blueDom; b += 0.030f * blueDom
                val redDom = smoothstep(0.02f, 0.18f, r - maxOf(g, b * 0.92f))
                r += 0.030f * redDom; g += 0.008f * redDom; b += 0.012f * redDom
                val greenDom = smoothstep(0.02f, 0.16f, g - maxOf(r, b))
                r += 0.015f * greenDom; g += 0.010f * greenDom; b += 0.018f * greenDom
                r += 0.030f * hiW; g += 0.024f * hiW; b -= 0.028f * hiW
                r -= 0.010f * shW; g += 0.015f * shW; b += 0.022f * shW
            }
            "yellow_train" -> {
                val shW = (1f - luma) * (1f - luma)
                val midW = 4f * luma * (1f - luma)
                val hiW = smoothstep(0.58f, 0.96f, luma)
                val yellowW = (smoothstep(0.02f, 0.18f, minOf(r, g) - b) + 0.35f * midW).coerceAtMost(1f)
                r += 0.045f * yellowW; g += 0.032f * yellowW; b -= 0.048f * yellowW
                val blueDom = smoothstep(0.02f, 0.18f, b - maxOf(r, g * 0.90f))
                g += 0.040f * blueDom; b += 0.025f * blueDom
                val redDom = smoothstep(0.02f, 0.18f, r - maxOf(g, b))
                r += 0.040f * redDom; b -= 0.018f * redDom
                r += 0.024f * hiW; g += 0.018f * hiW; b -= 0.022f * hiW
                r += 0.004f * shW; g += 0.010f * shW; b += 0.008f * shW
            }
            "velvet_parlor" -> {
                val shW = (1f - luma) * (1f - luma)
                val midW = 4f * luma * (1f - luma)
                val hiW = smoothstep(0.56f, 0.95f, luma)
                r += 0.042f * midW; g += 0.014f * midW; b -= 0.035f * midW
                val roseDom = smoothstep(0.02f, 0.20f, r - g)
                r += 0.028f * roseDom; b += 0.012f * roseDom
                val blueDom = smoothstep(0.03f, 0.20f, b - maxOf(r, g))
                r = lerp(r, luma, 0.28f * blueDom)
                g = lerp(g, luma, 0.20f * blueDom)
                b = lerp(b, luma, 0.30f * blueDom)
                r += 0.035f * hiW; g += 0.020f * hiW; b -= 0.032f * hiW
                r += 0.010f * shW; g += 0.016f * shW; b -= 0.015f * shW
            }
        }
        return Triple(r, g, b)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
