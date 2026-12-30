package io.github.nix18.wardrobe.data.ai

import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.BodyProfile
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.data.repo.BodyProfileRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** Whose clothes the AI suggests: what the user chose, and until then the kind of model they try clothes on */
@Singleton
class Wearer @Inject constructor(
    private val settings: SettingsRepository,
    outfits: OutfitRepository,
    private val bodies: BodyProfileRepository,
) {
    val gender: Flow<BodyGender> = combine(settings.settings, outfits.outfits, bodies.profiles) { saved, made, models ->
        saved.clothesFor ?: guess(made, models)
    }.distinctUntilChanged()

    suspend fun current(): BodyGender = gender.first()

    /** For an outfit the model who wears it counts, because one wardrobe can have clothes for two people */
    suspend fun of(modelId: String?): BodyGender =
        modelId?.let { bodies.get(it) }?.gender?.takeIf { it != BodyGender.NEUTRAL } ?: current()

    suspend fun choose(gender: BodyGender) = settings.setClothesFor(gender)

    internal companion object {
        private const val LATEST = 30

        /** The default model says nothing by itself: the app starts with a woman, whoever uses it */
        fun guess(outfits: List<Outfit>, models: List<BodyProfile>): BodyGender {
            val genders = models.associate { it.id to it.gender }
            val worn = outfits.sortedByDescending { it.createdAt }.mapNotNull { genders[it.bodyProfileId] }.take(LATEST)
            val pictured = models.filter { it.frontImage != null }.sortedByDescending { it.isDefault }.map { it.gender }
            return worn.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: pictured.firstOrNull() ?: BodyGender.NEUTRAL
        }
    }
}
