package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.ai.prompt.WearerPrompts
import io.github.nix18.wardrobe.core.model.BodyGender
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 提供给 AI 穿搭灵感师的单件衣橱摘要（紧凑文本结构，省 Token 且保留色彩/季节/材质/槽位信息）。
 */
data class ClosetStylistItem(
    val id: String,
    val name: String,
    val slot: String,
    val categories: List<String> = emptyList(),
    val colors: List<String> = emptyList(),
    val seasons: List<String> = emptyList(),
    val styles: List<String> = emptyList(),
    val materials: List<String> = emptyList(),
    val occasions: List<String> = emptyList(),
    val description: String = "",
    val favorite: Boolean = false,
    /** Fit and length, such as loose and cropped */
    val cut: List<String> = emptyList(),
)

/** How a top is worn at the waist */
enum class Tuck {
    IN, HALF, OUT;

    companion object {
        fun parse(raw: String?): Tuck? {
            val text = raw?.trim()?.lowercase().orEmpty()
            return when {
                listOf("half", "front", "french").any { it in text } -> HALF
                listOf("out", "untuck", "not", "no", "false").any { text.startsWith(it) } -> OUT
                listOf("in", "tuck", "full", "yes", "true").any { text.startsWith(it) } -> IN
                else -> null
            }
        }
    }
}

/**
 * AI 穿搭灵感师推荐的一套完整穿搭组合。
 * 用户可在界面切换不同推荐套系，并自由勾选或取消组合中的任意单品后再送入 AI 试穿。
 */
@Serializable
data class AiOutfitProposal(
    val title: String,
    val vibe: String,
    val reason: String,
    val garmentIds: List<String>,
    /** For each top how it is worn */
    val tuck: Map<String, Tuck> = emptyMap(),
    /** Color and length of the socks to wear with it, without the word socks */
    val socks: String = "",
)

object OutfitInspirationStylist {

    /** Every item is one short line, so a whole wardrobe fits */
    internal const val MAX_CATALOG_ITEMS = 250
    const val LOOKS_PER_ROUND = 6

    /** Looks that are remembered so that they don't come back */
    const val MAX_SEEN = 40
    private const val ENOUGH_NEW_LOOKS = 3
    private const val MAX_ITEMS_PER_OUTFIT = 7
    private val CJK_RUN_REGEX = Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]{2,}")

    internal fun extractWishTokens(wish: String): List<String> {
        val lower = wish.lowercase()
        val wordTokens = lower.split(Regex("[\\s,，。、/·!！?？~～]+")).filter { it.length >= 2 }
        val cjkBigrams = CJK_RUN_REGEX.findAll(lower)
            .flatMap { m -> m.value.windowed(size = 2, step = 1).asSequence() }
            .toList()
        return (wordTokens + cjkBigrams).distinct()
    }

    fun selectCatalogForPrompt(
        allItems: List<ClosetStylistItem>,
        wish: String,
        pinnedIds: Set<String> = emptySet(),
        limit: Int = MAX_CATALOG_ITEMS,
        seenCounts: Map<String, Int> = emptyMap(),
    ): List<ClosetStylistItem> {
        if (allItems.size <= limit) return allItems
        val wishTokens = extractWishTokens(wish)
        return allItems
            .sortedWith(
                compareByDescending<ClosetStylistItem> { it.id in pinnedIds }
                    .thenByDescending { item ->
                        if (wishTokens.isEmpty()) 0 else {
                            val hay = buildString {
                                append(item.name).append(' ')
                                append(item.categories.joinToString(" ")).append(' ')
                                append(item.colors.joinToString(" ")).append(' ')
                                append(item.seasons.joinToString(" ")).append(' ')
                                append(item.styles.joinToString(" ")).append(' ')
                                append(item.materials.joinToString(" ")).append(' ')
                                append(item.occasions.joinToString(" "))
                            }.lowercase()
                            wishTokens.count { hay.contains(it) }
                        }
                    }
                    // The rest takes turns
                    .thenBy { seenCounts[it.id] ?: 0 }
                    .thenByDescending { it.favorite },
            )
            .take(limit)
    }

    /** The app is translated into Chinese and Japanese; every other device language shows it in English */
    private fun languageOf(tag: String): String = when {
        tag.startsWith("zh-Hant", ignoreCase = true) || tag.startsWith("zh-TW", ignoreCase = true) || tag.startsWith("zh-HK", ignoreCase = true) -> "Traditional Chinese"
        tag.startsWith("zh", ignoreCase = true) -> "Simplified Chinese"
        tag.startsWith("ja", ignoreCase = true) -> "Japanese"
        else -> "English"
    }

    fun buildSystemPrompt(languageTag: String, looks: Int = LOOKS_PER_ROUND): String = """
You are a warm, tasteful personal wardrobe stylist.
Your job is to curate $looks wearable, flattering outfit combinations strictly from the user's actual closet catalog.

Rules:
1. ONLY use exact garment `id` values provided in the closet catalog. Never invent IDs or outside clothes.
2. Each outfit MUST contain 2 to 7 pieces that form a coherent, finished look:
   - Either (TOP + BOTTOM) or (DRESS), layered with OUTER (cardigan/blazer/coat) where it helps, with SHOES whenever the closet has a pair that suits it, and with the HAT or ACCESSORY (belt, bag, scarf...) that finishes it. Leave out what adds nothing.
   - Order `garment_ids` from inner layer to outer layer (e.g. inner top -> shirt/cardigan -> coat, followed by bottoms, shoes, accessories) so virtual AI try-on layers them naturally.
   - Avoid putting two incompatible one-piece dresses in the same outfit.
3. If `pinned_ids` are provided, EVERY proposed outfit should include those pinned pieces as the centerpiece and style harmoniously around them.
4. Give $looks genuinely different outfits: vary silhouette, color mood, formality and layering. Never use the same TOP + BOTTOM pair or the same DRESS twice, and use a TOP, BOTTOM, DRESS or OUTER that isn't pinned in at most 2 outfits. Only when the closet is too small for that, give fewer. This doesn't count for SHOES, HAT and ACCESSORY: they finish a look, so take the best ones for each outfit, however often that is the same pair or belt.
5. Use the whole closet, not just the safest pieces. `seen=N` tells how often the user was already shown a piece of clothing: build most outfits around pieces without it.
6. Never repeat an outfit from the "Already shown" list, and don't just swap its shoes, bag or accessories: at least the TOP, the BOTTOM or the DRESS must be different.
7. Say for EVERY piece with slot=TOP in `tuck` how it is worn at the waist: "in" (tucked in), "half" (only the front tucked in) or "out" (untucked). Decide per outfit from cut, length, fabric, the bottoms and the occasion: fine shirts and slim tops with high-waisted or tailored bottoms usually go in; cropped, boxy or chunky tops, sweatshirts and hoodies usually stay out. Two layered TOPs each get their own. Mention why in a few words in `reason`.
8. Say for EVERY outfit in `socks` which socks to wear: the colour first, then the length (no-show, ankle, crew or knee-high), at most 5 words and without the word socks. Decide per outfit: close to the trousers or the shoes for a calm, longer leg line, or picking up a colour of the top when the look can take an accent; no-show when the ankles should look bare; "none" for open shoes. When the closet has socks that fit, put them in `garment_ids` and describe those.
9. Check every outfit before you answer, as a critic who will judge a photo of it. A good outfit: ${OutfitStandard.TEXT}. Compare each piece with the others of its slot in the closet, and look for a belt, shoes or a layer that is missing. When something else from the closet makes the outfit clearly better, put it in now: the user has a picture made of your outfit and shouldn't hear afterwards that they already own something that suits it better.
10. When a season is given, every outfit has to look right in that season, also when it is worn inside or to something formal. Clothes that are tagged for other seasons were already left out; judge the rest by fabric, weight and colour. Weather, when it is given, tells how warm the layers and how sturdy the shoes have to be.
11. Write `title`, `vibe`, `reason` and `socks` in ${languageOf(languageTag)}, the first three with warm, encouraging fashion-journal phrasing.
12. Output ONLY a valid JSON object matching this exact schema:
{
  "outfits": [
    {
      "title": "Short poetic outfit title (max 16 chars/words)",
      "vibe": "2-4 word color/style mood tag",
      "reason": "1-2 warm sentences explaining color harmony, proportions, and why this suits the occasion",
      "garment_ids": ["id1", "id2", "id3"],
      "tuck": {"id1": "in"},
      "socks": "colour, length"
    }
  ]
}
""".trimIndent()

    /** The closet as one compact line per item */
    fun catalogLines(catalog: List<ClosetStylistItem>, seenCounts: Map<String, Int> = emptyMap()): String = catalog.joinToString("\n") { item ->
        val attrs = buildList {
            add("slot=${item.slot}")
            if (item.categories.isNotEmpty()) add("cat=${item.categories.joinToString("/")}")
            if (item.colors.isNotEmpty()) add("color=${item.colors.joinToString("/")}")
            if (item.seasons.isNotEmpty()) add("season=${item.seasons.joinToString("/")}")
            if (item.styles.isNotEmpty()) add("style=${item.styles.joinToString("/")}")
            if (item.cut.isNotEmpty()) add("cut=${item.cut.joinToString("/")}")
            if (item.materials.isNotEmpty()) add("mat=${item.materials.joinToString("/")}")
            if (item.occasions.isNotEmpty()) add("occ=${item.occasions.joinToString("/")}")
            if (item.favorite) add("fav=yes")
            seenCounts[item.id]?.let { add("seen=$it") }
            if (item.description.isNotBlank()) add("desc=${item.description.take(48)}")
        }.joinToString(", ")
        "- id=\"${item.id}\" | name=\"${item.name.ifBlank { "Unnamed item" }}\" | $attrs"
    }

    fun buildUserPrompt(
        catalog: List<ClosetStylistItem>,
        wish: String,
        pinnedIds: List<String>,
        seen: List<List<String>> = emptyList(),
        rated: List<RatedLook> = emptyList(),
        looks: Int = LOOKS_PER_ROUND,
        wearer: BodyGender = BodyGender.NEUTRAL,
        time: Time = Time(),
    ): String {
        val cleanWish = wish.trim().ifEmpty { "Everyday outfits that look good, with colors that work well together" }
        val lines = catalogLines(catalog, seenCounts(catalog, seen))
        val pinBlock = if (pinnedIds.isNotEmpty()) {
            "\nMust-include pinned garment IDs (pinned_ids): ${pinnedIds.joinToString(", ")}"
        } else {
            ""
        }
        val wearerBlock = WearerPrompts.styling(wearer).let { if (it.isEmpty()) "" else "\n$it" }
        val seenBlock = if (seen.isEmpty()) "" else seen.joinToString("\n", prefix = "\n\nAlready shown:\n") { "- " + it.joinToString(" + ") }
        return """
Styling wish / occasion: $cleanWish$pinBlock${timeLine(time)}$wearerBlock

Closet catalog (${catalog.size} items):
$lines$seenBlock${OutfitTaste.promptBlock(rated, catalog, wish)}

Return JSON with $looks outfit proposals now.
""".trimIndent()
    }

    private fun timeLine(time: Time): String = buildString {
        if (time.seasons.isNotEmpty()) append("\nSeason: ").append(time.seasons.joinToString(" or ") { it.key })
        if (time.weather.isNotBlank()) append("\nWeather: ").append(time.weather.trim())
    }

    /** How many of the [seen] looks each piece of clothing is in. Shoes and accessories don't count: the stylist would avoid the ones that suit best. */
    fun seenCounts(items: List<ClosetStylistItem>, seen: List<List<String>>): Map<String, Int> {
        val clothes = items.filter { it.slot in BASE_SLOTS || it.slot == "OUTER" }.mapTo(HashSet()) { it.id }
        return seen.flatMap { it.distinct() }.filter { it in clothes }.groupingBy { it }.eachCount()
    }

    /** The clothes that make a look what it is, without layers, shoes and accessories */
    fun baseOf(ids: Collection<String>, slotOf: (String) -> String?): Set<String> =
        ids.filterTo(HashSet()) { slotOf(it) in BASE_SLOTS }.ifEmpty { ids.toSet() }

    /**
     * Leaves out what the user has seen before. Another top, bottom or dress makes a look new. When a small closet
     * doesn't have enough of those left, the same clothes with another coat, shoes or accessories count as well.
     */
    fun newLooks(proposals: List<AiOutfitProposal>, seen: List<List<String>>, slotOf: (String) -> String?): List<AiOutfitProposal> {
        fun base(ids: List<String>) = baseOf(ids, slotOf)
        val seenBases = seen.mapTo(HashSet(), ::base)
        val fresh = proposals.filter { base(it.garmentIds) !in seenBases }.distinctBy { base(it.garmentIds) }
        if (fresh.size >= ENOUGH_NEW_LOOKS) return fresh
        val seenLooks = seen.mapTo(HashSet()) { it.toSet() }
        return fresh + proposals.filter { it !in fresh && it.garmentIds.toSet() !in seenLooks }
    }

    /** A look the user disliked doesn't come back, also not with something added to it */
    fun withoutDisliked(proposals: List<AiOutfitProposal>, rated: List<RatedLook>): List<AiOutfitProposal> {
        val disliked = rated.filter { !it.liked && it.garmentIds.isNotEmpty() }.map { it.garmentIds }
        return proposals.filter { look -> disliked.none { look.garmentIds.containsAll(it) } }
    }

    /** Models sometimes forget a pinned piece. Keeps the looks with the most of them, and none without any. */
    fun withPinned(proposals: List<AiOutfitProposal>, pinnedIds: Collection<String>): List<AiOutfitProposal> {
        if (pinnedIds.isEmpty()) return proposals
        val most = proposals.maxOfOrNull { look -> pinnedIds.count { it in look.garmentIds } } ?: 0
        return if (most == 0) emptyList() else proposals.filter { look -> pinnedIds.count { it in look.garmentIds } == most }
    }

    internal val BASE_SLOTS = setOf("TOP", "BOTTOM", "DRESS")

    fun parseProposals(root: JsonObject, validIds: Set<String>, looks: Int = LOOKS_PER_ROUND): List<AiOutfitProposal> {
        val arr = (root["outfits"] ?: root["proposals"] ?: root["recommendations"] ?: root["looks"]) as? JsonArray
            ?: return emptyList()

        val proposals = mutableListOf<AiOutfitProposal>()
        val seenSets = mutableSetOf<Set<String>>()

        for (elem in arr) {
            val obj = elem as? JsonObject ?: continue
            val rawIds = extractStringList(obj["garment_ids"] ?: obj["garmentIds"] ?: obj["ids"] ?: obj["items"])
            val filteredIds = rawIds
                .map { it.trim() }
                .filter { it in validIds }
                .distinct()
                .take(MAX_ITEMS_PER_OUTFIT)

            if (filteredIds.isEmpty()) continue
            val idSet = filteredIds.toSet()
            if (!seenSets.add(idSet)) continue

            val title = obj.str("title")
                ?: obj.str("name")
                ?: "Outfit ${proposals.size + 1}"
            val vibe = obj.str("vibe")
                ?: obj.str("mood")
                ?: obj.str("style")
                ?: ""
            val reason = obj.str("reason")
                ?: obj.str("comment")
                ?: obj.str("description")
                ?: ""

            proposals += AiOutfitProposal(
                title = title.trim(),
                vibe = vibe.trim(),
                reason = reason.trim(),
                garmentIds = filteredIds,
                tuck = parseTuck(obj["tuck"]).filterKeys { it in idSet },
                socks = socksIn(obj.str("socks")),
            )
            if (proposals.size >= looks) break
        }
        return proposals
    }

    /** `{"g1": "in"}`, or a list of objects with an id */
    private fun parseTuck(element: JsonElement?): Map<String, Tuck> = when (element) {
        is JsonObject -> element.mapNotNull { (id, value) -> Tuck.parse((value as? JsonPrimitive)?.contentOrNull)?.let { id.trim() to it } }
        is JsonArray -> element.filterIsInstance<JsonObject>().mapNotNull { item ->
            val id = item.str("id") ?: item.str("garment_id") ?: return@mapNotNull null
            Tuck.parse(item.str("tuck") ?: item.str("value"))?.let { id.trim() to it }
        }
        else -> emptyList()
    }.toMap()

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun extractStringList(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.mapNotNull { item ->
            when (item) {
                is JsonPrimitive -> item.contentOrNull
                is JsonObject -> item.str("id") ?: item.str("garment_id")
                else -> null
            }
        }
        is JsonPrimitive -> element.contentOrNull
            ?.split(Regex("[,，\\s]+"))
            ?.filter { it.isNotBlank() }
            .orEmpty()
        else -> emptyList()
    }
}
