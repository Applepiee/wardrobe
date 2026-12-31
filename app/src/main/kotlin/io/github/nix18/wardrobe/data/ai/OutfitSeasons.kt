package io.github.nix18.wardrobe.data.ai

import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.TagDimension

/**
 * When an outfit is right to wear: what the user chose, and otherwise the seasons its clothes are tagged with. Read from
 * the clothes each time, so correcting a tag puts all outfits with it in the right place at once and without AI.
 */
fun Outfit.seasons(garments: Map<String, Garment>): Set<Season> = tags?.seasons?.let(Season::of) ?: Season.shared(
    worn.map { piece ->
        val garment = garments[piece.garmentId]
        val part = garment?.pieceOf(piece) ?: piece.snapshot
        val tags = garment?.tagsOf(part, TagDimension.SEASON) ?: part?.tags?.get(TagDimension.SEASON).orEmpty()
        Season.Piece((piece.type ?: part?.type)?.slot, Season.of(tags))
    },
)
