package io.github.nix18.wardrobe.data.ai

import io.github.nix18.wardrobe.core.ai.AiOutfitProposal
import io.github.nix18.wardrobe.core.ai.OutfitInspirationStylist
import io.github.nix18.wardrobe.core.ai.StylistBrief
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

/** A look the stylist came up with before */
@Serializable
data class EarlierLook(
    val look: AiOutfitProposal,
    /** What it was meant for */
    val wish: String = "",
    /** The same for all looks of one round; 0 when the app didn't write it down yet */
    val at: Long = 0,
    /** The same for all looks that were in one list; 0 when they weren't in Style Me */
    val list: Long = 0,
    /** The pieces the user wanted it to be built around */
    val pinned: List<String> = emptyList(),
    /** Style Me may come up with it again */
    val again: Boolean = false,
    /** One of the looks for today */
    val daily: Boolean = false,
    /** Set when the user wanted it for this season and not for the day it was made */
    val season: SeasonChoice? = null,
) {
    val pieces: Set<String> get() = look.garmentIds.toSet()
}

/**
 * The looks the stylist made. What Style Me leaves out because it was shown before is always taken from here,
 * and the user can look all of it up, so no look is both gone and never suggested again.
 */
@Singleton
class LookHistory @Inject constructor(private val settings: SettingsRepository) {
    /** The oldest first */
    val looks: Flow<List<EarlierLook>> = settings.earlierLooks

    /** A look that comes back counts as new */
    suspend fun add(new: List<EarlierLook>) = settings.editEarlierLooks { old ->
        val pieces = new.mapTo(HashSet()) { it.pieces }
        (old.filter { it.pieces !in pieces } + new).takeLast(MAX_LOOKS)
    }

    /** Style Me may come up with it again after this */
    suspend fun forget(look: EarlierLook) = settings.editEarlierLooks { old -> old.filter { it.pieces != look.pieces } }

    /** What Style Me doesn't show again, the oldest first */
    suspend fun seen(): List<List<String>> =
        looks.first().filter { !it.again && !it.daily }.takeLast(OutfitInspirationStylist.MAX_SEEN).map { it.look.garmentIds }

    /** For when nothing new is left: the looks stay in the list, but no longer count as shown */
    suspend fun allowAgain() = settings.editEarlierLooks { old -> old.map { it.copy(again = true) } }

    /** The looks that were open in Style Me last */
    suspend fun lastList(): List<EarlierLook> = looks.first().filter { it.list > 0 }.let { all ->
        val last = all.maxOfOrNull { it.list }
        all.filter { it.list == last }
    }

    /**
     * What the stylist had in mind with this outfit, and the look it was; null when the user put it together.
     * With other shoes or without the belt it still is the stylist's outfit.
     */
    suspend fun briefFor(outfit: Outfit, slotOf: (String) -> String?): Pair<StylistBrief, EarlierLook?>? {
        val worn = outfit.pieceKeys.toSet()
        val all = looks.first().asReversed()
        val same = all.firstOrNull { it.pieces == worn }
        val base = OutfitInspirationStylist.baseOf(worn, slotOf)
        val look = same ?: all.firstOrNull { OutfitInspirationStylist.baseOf(it.pieces, slotOf) == base } ?: return null
        return StylistBrief(look.wish, same?.look?.reason.orEmpty(), look.pinned.toSet(), look.pieces - worn) to same
    }

    private companion object {
        const val MAX_LOOKS = 100
    }
}
