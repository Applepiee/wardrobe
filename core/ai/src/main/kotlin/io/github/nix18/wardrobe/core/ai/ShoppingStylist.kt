package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.ai.prompt.WearerPrompts
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.Season
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A type of clothing worth buying, and which owned items it goes with */
@Serializable
data class ShoppingSuggestion(
    val title: String,
    /** Kind of garment, e.g. "Blazer" */
    val type: String = "",
    val colors: List<String> = emptyList(),
    val details: String = "",
    val reason: String = "",
    /** Words to type into a shop's search box */
    val search: String = "",
    /** Ids of owned items ([ClosetStylistItem.id]) */
    val pairsWith: List<String> = emptyList(),
    /** What the user was looking for, and when; the app fills these in */
    val wish: String = "",
    val at: Long = 0,
)

/** Prompt and parser of the shopping suggestions */
object ShoppingStylist {
    /** One line per item is cheap, and the more the model knows the fewer duplicates it suggests */
    const val MAX_CATALOG_ITEMS = 150
    private const val MAX_SUGGESTIONS = 6
    private const val MAX_PAIRS = 6

    val SYSTEM_PROMPT: String = """
You are a personal shopper with excellent taste. You see everything in the user's closet and suggest what to buy next.

Rules:
1. Suggest 4 to 6 TYPES of clothing, shoes or accessories, never brands, shops or prices.
2. Every suggestion must go well with what is already there: list 2 to 6 closet items it pairs with, using ONLY exact `id` values from the closet catalog.
3. Look for real gaps: a missing layer, shoes or an accessory that would complete several outfits, a color that ties pieces together, a season or occasion that is not covered. `season` in the catalog tells when an item is worn: a jacket for the summer leaves the winter without one. When it is said which season it is now, most suggestions should be useful right away. Prefer pieces that create the most new outfits.
4. Never suggest something the user already owns or a near-duplicate of it.
5. Follow the colors, styles and fits the user clearly likes; at most one suggestion may be a bolder step.
6. If the user gives a wish, every suggestion must serve it.
7. Be specific enough to shop for: color, material, cut and length.
8. The user's message says who the clothes are for. Every suggestion must be right for that person, unless the wish names somebody else.
9. Write everything in English. Output ONLY one valid JSON object:
{
  "suggestions": [
    {
      "title": "Camel wool-blend blazer",
      "type": "Blazer",
      "colors": ["camel"],
      "details": "Single-breasted, relaxed fit, hip length",
      "reason": "One or two sentences: which gap it fills and why it works with these pieces",
      "search": "camel wool blend relaxed blazer",
      "pairs_with": ["id1", "id2", "id3"]
    }
  ]
}
Put the most useful suggestion first.
""".trimIndent()

    fun buildUserPrompt(catalog: List<ClosetStylistItem>, wish: String, avoid: List<String> = emptyList(), wearer: BodyGender = BodyGender.NEUTRAL, season: Season? = null): String = buildString {
        append("Who it is for: ").append(WearerPrompts.shopping(wearer)).append('\n')
        append("Wish: ").append(wish.trim().ifEmpty { "whatever adds the most to this closet" }).append('\n')
        if (season != null) append("Season now: ").append(season.key).append('\n')
        if (avoid.isNotEmpty()) append("Already suggested, so suggest something else: ").append(avoid.joinToString("; ")).append('\n')
        append("\nCloset catalog (").append(catalog.size).append(" items):\n")
        append(OutfitInspirationStylist.catalogLines(catalog))
        append("\n\nReturn the JSON object with 4 to 6 suggestions now.")
    }

    /** Suggestions without a title are dropped, and so are ids that are not in the closet */
    fun parse(root: JsonObject, validIds: Set<String>, wearer: BodyGender = BodyGender.NEUTRAL): List<ShoppingSuggestion> {
        val items = listOf("suggestions", "items", "recommendations").firstNotNullOfOrNull { root[it] as? JsonArray } ?: return emptyList()
        return items.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val type = obj.text("type")
            val title = obj.text("title").ifEmpty { type }.ifEmpty { return@mapNotNull null }
            ShoppingSuggestion(
                title = title,
                type = type,
                colors = obj.list("colors"),
                details = obj.text("details"),
                reason = obj.text("reason"),
                search = WearerPrompts.search(obj.text("search").ifEmpty { title }, wearer),
                pairsWith = obj.list("pairs_with").filter { it in validIds }.distinct().take(MAX_PAIRS),
            )
        }.distinctBy { it.title.lowercase() }.take(MAX_SUGGESTIONS)
    }

    private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    private fun JsonObject.list(key: String): List<String> = when (val value = this[key]) {
        is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null } }
        is JsonPrimitive -> value.contentOrNull?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        else -> emptyList()
    }
}
