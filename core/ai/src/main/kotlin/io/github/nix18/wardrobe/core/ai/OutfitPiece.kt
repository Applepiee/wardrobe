package io.github.nix18.wardrobe.core.ai

/** A worn piece in words; [key] is its id in the wardrobe, or null when it isn't there anymore */
data class OutfitPiece(val text: String, val key: String? = null)
