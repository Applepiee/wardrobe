package io.github.nix18.wardrobe.core.ai.image

/**
 * 所有模式都保留用户选择的动作和场景；只有衣物可本地拼图，特写在有空位时附加。
 * Close-ups of the fabric come after the garments and before the face: with enough places, garments share a collage
 * rather than leave no room for them, and close-ups that don't fit one by one share a collage too.
 */
object ReferenceBudget {
    data class Plan(val garmentImages: Int, val identity: Boolean, val closeUpImages: Int = 0)
    fun plan(limit: Int, bases: Int, pose: Boolean, scene: Boolean, garments: Int, identity: Boolean, closeUps: Int = 0): Plan? {
        require(bases > 0 && garments > 0)
        val fixed = bases + (if (pose) 1 else 0) + (if (scene) 1 else 0)
        val budget = limit - fixed
        if (budget < 1) return null
        val clothing = minOf(garments, if (closeUps > 0 && budget >= ROOM_FOR_CLOSE_UPS) budget - 1 else budget)
        val left = budget - clothing
        val details = minOf(closeUps, if (identity && left > 1) left - 1 else left)
        return Plan(clothing, identity && details < left, details)
    }

    private const val ROOM_FOR_CLOSE_UPS = 4
}
