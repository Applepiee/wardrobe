package io.github.nix18.wardrobe.core.ai

/** A look the user gave a thumbs up or down; [garmentIds] are ids of [ClosetStylistItem]s, [occasion] is free text */
data class RatedLook(val garmentIds: List<String>, val liked: Boolean, val occasion: String = "")

/** Puts what the user's ratings say into words for the stylist */
internal object OutfitTaste {
    private const val MAX_LIKED = 20
    private const val MAX_DISLIKED = 15

    /** A trait says something once it was in this many rated looks, most of them with the same rating */
    private const val MIN_LIKED = 3
    private const val MIN_DISLIKED = 2
    private const val CLEAR_SHARE = 0.7
    private const val MAX_TRAITS = 10

    /** [rated] comes with the latest first; empty when nobody rated anything that is still in the [catalog] */
    fun promptBlock(rated: List<RatedLook>, catalog: List<ClosetStylistItem>, wish: String): String {
        val items = catalog.associateBy { it.id }
        val known = rated.filter { look -> look.garmentIds.isNotEmpty() && look.garmentIds.all { it in items } }
        if (known.isEmpty()) return ""
        val chosen = byOccasion(known, wish)
        fun lines(liked: Boolean, limit: Int) = chosen.filter { it.liked == liked }.take(limit).joinToString("\n") { look ->
            "- " + look.garmentIds.joinToString(" + ") + if (look.occasion.isBlank()) "" else " (${look.occasion})"
        }
        val liked = lines(liked = true, MAX_LIKED)
        val disliked = lines(liked = false, MAX_DISLIKED)
        val traits = traits(known, items)
        return buildString {
            append("\n\nThe user rated earlier outfits. Work out the taste behind it (colors and how they are combined, cuts, layering, formality) ")
            append("and let it guide every outfit. Ratings for the same occasion as today's count most: something disliked for work can be right for a party.")
            if (liked.isNotEmpty()) append("\nLiked (examples of the taste, not outfits to repeat):\n").append(liked)
            if (disliked.isNotEmpty()) append("\nDisliked (never suggest these again, nor close variations):\n").append(disliked)
            traits.forEach { append("\n").append(it) }
        }
    }

    /** Those for the same occasion first, otherwise the latest */
    fun byOccasion(rated: List<RatedLook>, wish: String): List<RatedLook> {
        val words = OutfitInspirationStylist.extractWishTokens(wish)
        return rated.sortedByDescending { look -> look.occasion.lowercase().let { o -> words.count { it in o } } }
    }

    /** What clearly comes with one kind of rating, over all of them and not only over those that fit in the prompt */
    fun traits(rated: List<RatedLook>, items: Map<String, ClosetStylistItem>): List<String> {
        val likes = HashMap<String, Int>()
        val all = HashMap<String, Int>()
        rated.forEach { look ->
            traitsOf(look.garmentIds.mapNotNull(items::get)).forEach { trait ->
                all.merge(trait, 1, Int::plus)
                if (look.liked) likes.merge(trait, 1, Int::plus)
            }
        }
        fun clear(count: (String) -> Int, min: Int) = all.entries
            .filter { (trait, n) -> count(trait) >= min && count(trait) >= n * CLEAR_SHARE }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { count(it.key) }.thenBy { it.key })
            .take(MAX_TRAITS)
            .joinToString(", ") { (trait, n) -> "$trait (${count(trait)} of $n)" }
        val liked = clear({ likes[it] ?: 0 }, MIN_LIKED)
        val disliked = clear({ all.getValue(it) - (likes[it] ?: 0) }, MIN_DISLIKED)
        return listOfNotNull(
            liked.takeIf { it.isNotEmpty() }?.let { "Often in what the user likes: $it" },
            disliked.takeIf { it.isNotEmpty() }?.let { "Often in what the user dislikes: $it" },
        )
    }

    private fun traitsOf(pieces: List<ClosetStylistItem>): Set<String> = buildSet {
        pieces.forEach { p ->
            p.colors.forEach { add("color ${it.lowercase()}") }
            p.styles.forEach { add("style ${it.lowercase()}") }
            p.cut.forEach { add("${it.lowercase()} ${p.slot.lowercase()}") }
        }
        val top = pieces.firstOrNull { it.slot == "TOP" }?.colors?.firstOrNull()
        val bottom = pieces.firstOrNull { it.slot == "BOTTOM" }?.colors?.firstOrNull()
        if (top != null && bottom != null) add("${top.lowercase()} top with ${bottom.lowercase()} bottom")
        if (pieces.any { it.slot == "OUTER" }) add("a layer on top")
        if (pieces.any { it.slot == "DRESS" }) add("a dress")
    }
}
