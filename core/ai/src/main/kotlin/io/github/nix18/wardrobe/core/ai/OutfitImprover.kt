package io.github.nix18.wardrobe.core.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** An outfit the user has; [garmentIds] are ids of [ClosetStylistItem]s from inner to outer */
data class SavedLook(val id: String, val garmentIds: List<String>, val liked: Boolean = false, val occasion: String = "")

/** [garmentIds] is the whole outfit with [added] in it */
data class OutfitImprovement(val outfitId: String, val garmentIds: List<String>, val added: List<String>, val reason: String)

/** Finds outfits that get better with something the user just bought */
object OutfitImprover {
    const val MAX_LOOKS = 60
    const val MAX_NEW = 12

    /** Of these an outfit has one at most */
    private val SINGLE_SLOTS = setOf("BOTTOM", "SHOES", "HAT")
    private val ORDER = listOf("TOP", "DRESS", "OUTER", "BOTTOM", "SHOES", "HAT", "ACCESSORY")

    val SYSTEM_PROMPT = """
You are an honest personal stylist. The user added new clothes to the wardrobe and wants to know which of the outfits they already have get clearly better with one of them.

Rules:
1. Look at every outfit in the list. Suggest a new version only when the difference is worth trying on: better colour harmony, proportions, formality or season fit, or a missing piece such as shoes or a layer. "Also possible" is not enough. Most outfits are fine as they are, and an empty list is a good answer.
2. A new version is the outfit with one new piece ("use") added or put in the place of others ("instead_of"). Everything else stays.
3. A new BOTTOM, SHOES or HAT replaces the one in the outfit. A new DRESS replaces the TOP and the BOTTOM. A new TOP replaces a TOP unless they are meant to be layered.
4. Use only the ids from the lists. At most one new version per outfit and at most 8 in total, the best first.
5. "reason" is one short English sentence for the user, at most 20 words: what gets better, in plain words and without ids.
Output only json: {"upgrades": [{"outfit": "o1", "use": "n1", "instead_of": ["p3"], "reason": "..."}]}
""".trimIndent()

    fun buildUserPrompt(added: List<ClosetStylistItem>, others: List<ClosetStylistItem>, looks: List<SavedLook>, taste: String = ""): String = buildString {
        append("New clothes:\n").append(OutfitInspirationStylist.catalogLines(added))
        append("\n\nClothes in the outfits:\n").append(OutfitInspirationStylist.catalogLines(others))
        append("\n\nOutfits:\n")
        append(
            looks.joinToString("\n") { look ->
                val about = listOfNotNull(look.occasion.ifBlank { null }, "liked by the user".takeIf { look.liked })
                "- ${look.id}: ${look.garmentIds.joinToString(" + ")}" + if (about.isEmpty()) "" else about.joinToString("; ", " (", ")")
            },
        )
        append(taste)
        append("\n\nReturn the json now.")
    }

    /** Leaves out what doesn't add up, such as ids that don't exist or a "new" version without something new */
    fun parse(root: JsonObject, looks: List<SavedLook>, added: Set<String>, slotOf: (String) -> String?): List<OutfitImprovement> {
        val byId = looks.associateBy { it.id }
        val list = (root["upgrades"] ?: root["outfits"] ?: root["improvements"]) as? JsonArray ?: return emptyList()
        return list.filterIsInstance<JsonObject>().mapNotNull { entry ->
            val look = byId[ids(entry["outfit"]).firstOrNull()] ?: return@mapNotNull null
            val new = ids(entry["use"]).firstOrNull { it in added && it !in look.garmentIds } ?: return@mapNotNull null
            val pieces = swap(look.garmentIds, new, ids(entry["instead_of"]).toSet(), slotOf) ?: return@mapNotNull null
            OutfitImprovement(look.id, pieces, listOf(new), (entry["reason"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty())
        }.distinctBy { it.outfitId }
    }

    /** Null when nothing of the outfit would be left */
    internal fun swap(pieces: List<String>, new: String, insteadOf: Set<String>, slotOf: (String) -> String?): List<String>? {
        val slot = slotOf(new) ?: return null
        val gone = pieces.filterTo(HashSet()) {
            val old = slotOf(it)
            it in insteadOf || slot in SINGLE_SLOTS && old == slot || slot == "DRESS" && old in setOf("DRESS", "TOP", "BOTTOM") ||
                slot == "BOTTOM" && old == "DRESS"
        }
        val kept = pieces.filter { it !in gone }
        if (kept.isEmpty()) return null
        // In the place of what it replaces, otherwise behind the last piece that is worn under or before it
        val at = if (gone.isNotEmpty()) pieces.takeWhile { it !in gone }.size else kept.indexOfLast { ORDER.indexOf(slotOf(it)) <= ORDER.indexOf(slot) } + 1
        return kept.toMutableList().apply { add(at, new) }
    }

    private fun ids(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
        is JsonPrimitive -> listOfNotNull(element.contentOrNull?.trim())
        else -> emptyList()
    }
}
