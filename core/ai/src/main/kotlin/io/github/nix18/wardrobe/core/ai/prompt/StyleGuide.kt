package io.github.nix18.wardrobe.core.ai.prompt

import io.github.nix18.wardrobe.core.model.TagDimension

/**
 * Reference for judging style: a one-line definition and synonyms for common styles.
 *
 * Style is the most subjective dimension and the one models get wrong most often (an asymmetric, deconstructed design
 * called "vintage", for example). The definitions go into the tagging prompt so the model judges by visible design
 * features, and the synonyms map its answer to the user's own styles. Chinese synonyms only serve older data.
 */
object StyleGuide {

    private class Entry(val definition: String, val synonyms: List<String> = emptyList())

    private val entries: Map<String, Entry> = linkedMapOf(
        "Casual" to Entry("relaxed, comfortable everyday basics", listOf("everyday", "休闲", "日常")),
        "Minimalist" to Entry("clean lines, little decoration, restrained colors", listOf("minimal", "clean", "basic", "简约", "极简", "简洁", "基础款")),
        "Workwear" to Entry("neat and polished for the office, more relaxed than business", listOf("office", "smart casual", "commute", "work wear", "通勤", "职场")),
        "Business" to Entry("formal office dress: suits, shirts, dress trousers and other structured pieces", listOf("suiting", "商务", "正装", "商务正装")),
        "Sport" to Entry("sports function or sportswear look: quick-dry fabric, athletic cut, sports logos", listOf("sporty", "athletic", "athleisure", "运动", "运动风")),
        "Streetwear" to Entry("street culture: big logos, graffiti or large prints, loose sweatshirts", listOf("street", "街头", "潮牌", "潮流")),
        "Vintage" to Entry(
            "clearly borrows from past decades: 1960s-90s silhouettes, retro prints and colors, distressed washes, old-fashioned cuts or fabrics. " +
                "Dark colors, an unusual shape or a dramatic design do not make something vintage",
            listOf("retro", "nostalgic", "复古", "怀旧", "年代感", "港风"),
        ),
        "Avant-garde" to Entry(
            "experimental design: asymmetric, deconstructed, exaggerated or irregular silhouettes, unusual materials or construction. It is about being new, not nostalgic",
            listOf("avant garde", "experimental", "deconstructed", "前卫", "先锋", "解构", "实验性", "设计感", "设计师款"),
        ),
        "Dark" to Entry("mostly black and moody, with gothic, irregular or distressed elements", listOf("gothic", "goth", "暗黑", "哥特", "暗黑风")),
        "Techwear" to Entry("functional fabrics and construction: buckles, webbing, many pockets, wind- and waterproof, usually black or gray", listOf("机能", "机能风")),
        "Utility" to Entry("work-clothing elements: many pockets, hard-wearing fabric, earth tones, loose fit", listOf("cargo", "工装", "工装风")),
        "Punk" to Entry("rebellious elements: studs, leather, tartan, rips, safety pins", listOf("rock", "朋克", "摇滚")),
        "Hip-hop" to Entry("oversized silhouettes, jerseys, large prints and accessories", listOf("hiphop", "hip hop", "嘻哈")),
        "Elegant" to Entry("refined: draping fabric, fitted cut, muted colors", listOf("classy", "ladylike", "优雅", "气质", "名媛")),
        "Sweet" to Entry("cute and soft: pastels, bows, ruffles, lace, small florals", listOf("cute", "girly", "romantic", "甜美", "可爱", "少女")),
        "Preppy" to Entry("school and British college elements: knit vests, pleated skirts, plaid, polo collars, a uniform look", listOf("collegiate", "学院", "学院风", "英伦")),
        "Gender-neutral" to Entry("cut and colors that do not stress gender", listOf("unisex", "androgynous", "中性", "无性别")),
        "Japanese-inspired" to Entry("Japanese style: loose layers, natural colors, cotton and linen", listOf("japanese", "日系", "日式", "森系")),
        "Korean-inspired" to Entry("Korean style: clean, soft and flattering simple shapes", listOf("korean", "韩系", "韩式", "韩风")),
        "French-inspired" to Entry("effortless French romance: small florals, square necklines, stripes", listOf("french", "parisian", "法式", "法式风")),
        "Outdoor" to Entry("made for outdoor activities: shell jackets, fleece, wind- and waterproof fabric", listOf("gorpcore", "户外", "山系")),
        "Vacation" to Entry("seaside travel: bright or tropical prints, light flowing fabric, straw", listOf("resort", "beach", "holiday", "度假", "度假风", "海边")),
    )

    /** Style notes for the prompt: the user's styles and the common ones, with a definition where there is one. */
    fun promptBlock(userStyles: List<String>): String {
        val names = (userStyles + TagDimension.STYLE.examples + entries.keys).map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        return names.joinToString("\n") { name ->
            val definition = canonical(name)?.let { entries.getValue(it).definition }
            if (definition != null) "   - $name: $definition" else "   - $name"
        }
    }

    /** Maps a style named by the model to the user's styles (possibly several): equal, one contains the other, or the same standard style. */
    fun match(value: String, userStyles: List<String>): List<String> {
        val v = value.trim()
        if (v.isEmpty()) return emptyList()
        userStyles.firstOrNull { it.equals(v, ignoreCase = true) }?.let { return listOf(it) }
        val groups = groupsOf(v)
        return userStyles.filter { option ->
            option.isNotBlank() && (
                v.contains(option, ignoreCase = true) ||
                    option.contains(v, ignoreCase = true) ||
                    canonical(option)?.let { it in groups } == true
                )
        }
    }

    /** Standard styles a term refers to: it equals or contains the name or a synonym ("retro look" → Vintage) */
    private fun groupsOf(term: String): Set<String> = entries.filter { (name, e) ->
        (listOf(name) + e.synonyms).any { term.contains(it, ignoreCase = true) }
    }.keys

    /** The standard style of a term (itself or a synonym), or null */
    private fun canonical(term: String): String? {
        val t = term.trim()
        if (t.isEmpty()) return null
        entries.keys.firstOrNull { it.equals(t, ignoreCase = true) }?.let { return it }
        return entries.entries.firstOrNull { (_, e) -> e.synonyms.any { it.equals(t, ignoreCase = true) } }?.key
    }
}
