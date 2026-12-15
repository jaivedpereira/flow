/**
 * Flow — cube tags, search index and display labels.
 *
 * The bundled pack ships 269 LUT cubes across 124 micro-groups. Rather than
 * forcing the user to scroll 124 pills to find Kodak Portra or a B&W film
 * stock, every cube is mapped to curated browsing tags and a bilingual
 * (Portuguese + English) search index.
 */

package com.zyon.flow.edit

import androidx.annotation.StringRes
import com.zyon.flow.R
import java.text.Normalizer

enum class CubeTag(
    @StringRes val labelRes: Int,
    val keywords: List<String>,
) {
    ALL(R.string.tag_all, emptyList()),
    FAVORITES(R.string.tag_favorites, listOf("fav", "favorite", "favorites", "favourite", "favourites", "favorito", "favoritos", "star", "estrela")),
    FILM(R.string.tag_film, listOf("film", "filme", "analog", "analogico", "pelicula", "cinema", "35mm")),
    KODAK(R.string.tag_kodak, listOf("kodak", "portra", "gold", "ektar", "ultramax", "kodachrome", "trix", "tmax")),
    FUJI(R.string.tag_fuji, listOf("fuji", "fujifilm", "velvia", "provia", "superia", "astia", "neopan")),
    BW(R.string.tag_bw, listOf("bw", "b&w", "pb", "p&b", "preto", "branco", "mono", "monochrome", "black", "white", "ilford", "hp5", "tmax", "trix", "neopan")),
    PORTRAIT(R.string.tag_portrait, listOf("portrait", "retrato", "pele", "skin", "rosto", "pessoas", "portra")),
    WARM(R.string.tag_warm, listOf("warm", "quente", "gold", "ouro", "dourado", "sol", "sun", "sunset", "por do sol", "amber", "laranja", "orange", "yellow", "amarelo")),
    COOL(R.string.tag_cool, listOf("cool", "frio", "azul", "blue", "teal", "indigo", "ciano", "cyan", "nublado", "overcast")),
    NATURE(R.string.tag_nature, listOf("nature", "natureza", "paisagem", "landscape", "praia", "beach", "costa", "coast", "montanha", "mountain", "floresta", "forest", "deserto", "desert", "vale", "valley", "verde", "green")),
    MOODY(R.string.tag_moody, listOf("moody", "mood", "escuro", "dark", "darkness", "sombra", "shadow", "muted", "melancolico", "drama", "dramatico", "cinema")),
    VINTAGE(R.string.tag_vintage, listOf("vintage", "retro", "fade", "desbotado", "antigo", "instant", "polaroid", "legacy", "mellow", "agfa")),
    CLEAN(R.string.tag_clean, listOf("clean", "limpo", "moderno", "modern", "minimal", "minimalist", "vibrante", "vibrant", "chromatic", "polychrome", "essence")),
    INFRARED(R.string.tag_infrared, listOf("infrared", "infravermelho", "ir", "aerochrome")),
    TONES(R.string.tag_tones, listOf("tone", "tonal", "tonais", "highlight", "luz", "luzes", "shadow", "sombra", "sombras", "tint", "duotone", "led", "fluorescent", "flash")),
    SPECIAL(R.string.tag_special, listOf("special", "especial", "colab", "collab", "street", "nike", "oakley", "levis", "hypebeast", "dogs", "mtv")),
}

object CubeCatalog {

    private val tagCache = HashMap<String, Set<CubeTag>>()
    private val searchCache = HashMap<String, String>()

    /** Tags that describe [entry], always excluding [CubeTag.ALL]. */
    fun tagsOf(entry: LutEntry): Set<CubeTag> = tagCache.getOrPut(entry.key) {
        val g = entry.group.lowercase()
        val n = entry.name.lowercase()
        val k = entry.key.lowercase()
        val full = "$g $n $k"
        val out = LinkedHashSet<CubeTag>()

        // Film stocks & analog
        if ("kodak" in full) {
            out += CubeTag.KODAK
            out += CubeTag.FILM
        }
        if ("fuji" in full) {
            out += CubeTag.FUJI
            out += CubeTag.FILM
        }
        if ("agfa" in full || "ilford" in full || "analog" in full || "instant" in full) {
            out += CubeTag.FILM
        }

        // Black & white
        if ("b&w" in full || "ilford" in full || "hp5" in full ||
            "t-max" in full || "tri-x" in full || "neopan" in full ||
            k.startsWith("b") && g.startsWith("b&w") ||
            k.startsWith("x") && g.startsWith("b&w")
        ) {
            out += CubeTag.BW
        }

        // Portraits & skin
        if ("portrait" in full || "portra" in full || "skin" in full ||
            "fuji pro" in full || "astia" in full
        ) {
            out += CubeTag.PORTRAIT
        }

        // Warm
        if ("warm" in full || "gold" in full || "sun" in full || "sunset" in full ||
            "desert" in full || "orange" in full || "yellow" in full || "cream" in full ||
            "ultramax" in full || "colorplus" in full || "kodachrome" in full ||
            "portra" in full || "sumac" in full || "red" in full
        ) {
            out += CubeTag.WARM
        }

        // Cool
        if ("cool" in full || "blue" in full || "indigo" in full || "overcast" in full ||
            "coast" in full || "t64" in full || "pro 400h" in full || "superia" in full ||
            "cyan" in full || "snow" in full
        ) {
            out += CubeTag.COOL
        }

        // Nature / Landscape
        if ("mountain" in full || "forest" in full || "valley" in full || "coast" in full ||
            "beach" in full || "desert" in full || "agave" in full || "sunset" in full ||
            "sun" in full || "velvia" in full || "provia" in full || "ektar" in full ||
            "ektachrome" in full || "landscape" in full || "green" in full
        ) {
            out += CubeTag.NATURE
        }

        // Moody / Dark
        if ("mood" in full || "dark" in full || "in the shadows" in full ||
            "muted" in full || "alchemy" in full || "valence" in full ||
            "minimalist" in full || "distortia" in full || "infatuation" in full
        ) {
            out += CubeTag.MOODY
        }

        // Vintage / Retro
        if ("legacy" in full || "analog" in full || "instant" in full || "fade" in full ||
            "mellow" in full || "cross-processed" in full || "agfa" in full ||
            "duotone" in full || "distortia" in full || "sumac" in full
        ) {
            out += CubeTag.VINTAGE
        }

        // Clean / Modern / Vibrant
        if ("clean" in full || "essence" in full || "new modern" in full ||
            "chromatic" in full || "polychrome" in full || "vibrant" in full ||
            "neutral portrait" in full || "minimalist" in full || "ultra color" in full
        ) {
            out += CubeTag.CLEAN
        }

        // Infrared
        if ("infrared" in full || k.startsWith("ir")) {
            out += CubeTag.INFRARED
        }

        // Tonal utilities & lighting corrections
        if (g.startsWith("highlights") || g.startsWith("shadows") ||
            g in setOf("contrast", "exposure", "fade", "saturation", "temperature", "tint", "skin tone") ||
            "boost" in g || "soften" in g || "duotone" in g ||
            g in setOf("blue high", "blue low", "gold high", "gold low", "green high", "green low")
        ) {
            out += CubeTag.TONES
        }

        // Collaborations / Special packs
        if (g in setOf(
                "hypebeast", "isle of dogs", "levi's", "nike sportswear tech pack",
                "nikelab acg", "oakley prizm road", "oakley prizm snow", "oakley prizm tungsten",
                "street etiquette", "solange", "ta-ku", "mtv", "billboard music awards",
                "krochet kids", "jimmy marble", "model burnbook", "neocha", "on lunch break",
                "opening ceremony", "powerbar", "wwf", "we the creators",
            ) || k in setOf("ch1", "ch2", "ch3")
        ) {
            out += CubeTag.SPECIAL
        }

        // Fallback so every single cube belongs to at least one browsable tag
        if (out.isEmpty()) {
            out += CubeTag.VINTAGE
        }

        out
    }

    /** Short primary code shown on the cube tile (e.g. "KP4", "A1", "B2"). */
    fun codeOf(entry: LutEntry): String =
        entry.name.substringBefore(" / ").ifBlank { entry.key.uppercase() }

    /** Readable subtitle describing the look (e.g. "Portra 400", "Analog", "B&W Fade"). */
    fun subtitleOf(entry: LutEntry): String {
        val g = entry.group.trim()
        if (g.isNotBlank() && !g.equals(codeOf(entry), ignoreCase = true)) {
            return g
                .removePrefix("Kodak ")
                .removePrefix("Fuji ")
                .removePrefix("Agfa ")
                .removePrefix("Oakley PRIZM ")
                .removePrefix("Nike ")
        }
        val after = entry.name.substringAfter(" / ", "").trim()
        return after
    }

    /** Full human-readable name for badges and layer rows (e.g. "KP4 · Kodak Portra 400"). */
    fun fullLabel(entry: LutEntry): String {
        val code = codeOf(entry)
        val g = entry.group.trim()
        return if (g.isNotBlank() && !g.equals(code, ignoreCase = true)) "$code · $g" else code
    }

    /** Filter [entries] by active [tag] and free-text [query] (multi-word AND match). */
    fun filter(
        entries: List<LutEntry>,
        tag: CubeTag,
        query: String,
        favoriteKeys: Set<String> = emptySet(),
    ): List<LutEntry> {
        val qNorm = normalize(query)
        val tokens = if (qNorm.isEmpty()) emptyList() else qNorm.split(' ').filter { it.isNotBlank() }

        return entries.filter { entry ->
            val tagOk = when (tag) {
                CubeTag.ALL -> true
                CubeTag.FAVORITES -> entry.key in favoriteKeys
                else -> tag in tagsOf(entry)
            }
            if (!tagOk) return@filter false
            if (tokens.isEmpty()) return@filter true
            val hay = searchBlob(entry)
            tokens.all { tok -> tok in hay }
        }.sortedWith(
            compareBy<LutEntry> { entry ->
                // Exact code or name prefix matches float to the top when searching
                if (tokens.isEmpty()) 0
                else if (normalize(codeOf(entry)).startsWith(tokens.first())) 0
                else if (normalize(entry.group).startsWith(tokens.first())) 1
                else 2
            }.thenBy { it.group.lowercase() }.thenBy { it.key.lowercase() },
        )
    }

    private fun searchBlob(entry: LutEntry): String = searchCache.getOrPut(entry.key) {
        val sb = StringBuilder()
        sb.append(entry.key).append(' ')
        sb.append(entry.name).append(' ')
        sb.append(entry.group).append(' ')
        tagsOf(entry).forEach { tag ->
            sb.append(tag.name).append(' ')
            tag.keywords.forEach { kw -> sb.append(kw).append(' ') }
        }
        normalize(sb.toString())
    }

    private fun normalize(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase().trim(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{Mn}+"), "")
    }
}
