package io.github.nix18.wardrobe.data.ai

import io.github.nix18.wardrobe.core.ai.ClosetStylistItem
import io.github.nix18.wardrobe.core.ai.OutfitImprover
import io.github.nix18.wardrobe.core.ai.OwnedClothes
import io.github.nix18.wardrobe.core.ai.sharedSeasons
import io.github.nix18.wardrobe.core.ai.suits
import io.github.nix18.wardrobe.core.model.BuyTip
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.data.repo.PieceFinder

/**
 * A tip as it stands today. [piece] is what the user has of it, or null when it has to be bought;
 * [look] is the whole outfit with it, and empty when something of the outfit is gone.
 */
data class OutfitTip(val tip: BuyTip, val piece: StylistDeckPiece? = null, val look: List<StylistDeckPiece> = emptyList())

/**
 * Compares the tips with the wardrobe each time they are shown: what was bought since then is no longer something to buy,
 * and tips the AI made without looking at the wardrobe are put right. What the user has comes first.
 */
fun tipsFor(outfit: Outfit, items: List<ClosetStylistItem>, pieces: List<StylistDeckPiece>): List<OutfitTip> {
    val finder = PieceFinder(items.map { it.id })
    val byId = items.associateBy { it.id }
    val deck = pieces.associateBy { it.key }
    val worn = outfit.pieceKeys.mapNotNull(finder::find).distinct()
    val whole = finder.findAll(outfit.pieceKeys) != null
    val (wornItems, others) = items.partition { it.id in worn }
    // A blazer for the summer doesn't help an outfit for the winter
    val seasons = outfit.tags?.seasons?.let(Season::of) ?: wornItems.sortedBy { worn.indexOf(it.id) }.sharedSeasons()
    val spare = others.filter { it.suits(seasons) }
    val offSeason = others.mapTo(HashSet()) { it.id } - spare.mapTo(HashSet()) { it.id }
    return outfit.tags?.buys.orEmpty().mapNotNull { tip ->
        if (tip.owned in worn || tip.owned in offSeason || tip.owned == null && OwnedClothes.find(tip.title, wornItems) != null) return@mapNotNull null
        val piece = (tip.owned?.let(deck::get) ?: OwnedClothes.find(tip.title, spare)?.let { deck[it.id] }) ?: return@mapNotNull OutfitTip(tip)
        // One belt takes the place of the other, also when the AI didn't say so
        val gone = tip.replaces?.let(finder::find)?.let(::setOf) ?: wornItems.filter { OwnedClothes.sameKind(piece.name, it) }.mapTo(HashSet()) { it.id }
        val look = if (whole) OutfitImprover.swap(worn, piece.key, gone) { byId[it]?.slot } else null
        OutfitTip(tip, piece, look.orEmpty().mapNotNull(deck::get).takeIf { it.size == look?.size }.orEmpty())
    }.distinctBy { it.piece?.key ?: it.tip.title.lowercase() }.sortedBy { it.piece == null }
}
