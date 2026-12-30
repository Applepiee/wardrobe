package io.github.nix18.wardrobe.data.ai

import io.github.nix18.wardrobe.core.model.BodyProfile
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.GarmentTags
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.TaxonomyItem
import io.github.nix18.wardrobe.core.model.TryOnPart
import io.github.nix18.wardrobe.core.model.hasChinese
import io.github.nix18.wardrobe.data.repo.BodyProfileRepository
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.tryon.toUserMessage
import io.github.nix18.wardrobe.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class TranslationState(val running: Boolean = false, val error: String? = null)

/**
 * Earlier versions let the AI name and describe everything in Chinese. This translates what is already stored:
 * items, their parts and tags, custom categories, models and saved outfits. Notes and brands are the user's own text and stay.
 */
@Singleton
class WardrobeTranslator @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val garments: GarmentRepository,
    private val taxonomy: TaxonomyRepository,
    private val bodies: BodyProfileRepository,
    private val outfits: OutfitRepository,
) {
    private val _state = MutableStateFlow(TranslationState())
    val state: StateFlow<TranslationState> = _state.asStateFlow()

    /** Items with Chinese text; the reason to offer the translation */
    val chineseItems: Flow<Int> = garments.summaries
        .map { list -> list.count { item -> item.name.hasChinese() || item.parts.any { it.name.hasChinese() } } }
        .distinctUntilChanged()

    fun translate() {
        if (_state.value.running) return
        _state.value = TranslationState(running = true)
        scope.launch {
            _state.value = try {
                run()
                TranslationState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TranslationState(error = e.toUserMessage())
            }
        }
    }

    private suspend fun run() {
        val texts = LinkedHashSet<String>()
        val collect: (String) -> String = { text -> text.also { if (it.hasChinese()) texts += it } }
        garments.getAll().forEach { it.mapTexts(collect) }
        taxonomy.current().items.forEach { it.mapTexts(collect) }
        bodies.profiles.first().forEach { it.mapTexts(collect) }
        outfits.outfits.first().forEach { it.mapTexts(collect) }

        texts.chunked(BATCH).forEach { batch ->
            val translated = batch.zip(ai.translateToEnglish(batch)).mapNotNull { (from, to) -> to?.let { from to it } }.toMap()
            // Saved per batch, so a failure halfway doesn't lose what is already paid for
            apply { translated[it] ?: it }
        }
    }

    private suspend fun apply(translate: (String) -> String) {
        taxonomy.current().items.forEach { item -> item.mapTexts(translate).takeIf { it != item }?.let { taxonomy.update(it) } }
        garments.rewriteTexts { it.mapTexts(translate) }
        bodies.profiles.first().forEach { body -> if (body.mapTexts(translate) != body) bodies.update(body.id) { it.mapTexts(translate) } }
        outfits.outfits.first().forEach { outfit -> if (outfit.mapTexts(translate) != outfit) outfits.update(outfit.id) { it.mapTexts(translate) } }
    }

    private companion object {
        /** Texts per request: small enough that the reply isn't cut off */
        const val BATCH = 40
    }
}

private fun GarmentTags.mapTexts(f: (String) -> String) =
    copy(values = values.mapValues { (_, list) -> list.map(f).distinct() }, description = f(description))

private fun TryOnPart.mapTexts(f: (String) -> String) = copy(name = f(name), description = f(description), tags = tags.mapTexts(f))

internal fun Garment.mapTexts(f: (String) -> String) =
    copy(name = f(name), tags = tags.mapTexts(f), tryOn = tryOn.copy(detected = tryOn.detected.map { it.mapTexts(f) }))

private fun TaxonomyItem.mapTexts(f: (String) -> String) = copy(name = f(name), note = f(note))

private fun BodyProfile.mapTexts(f: (String) -> String) = copy(name = f(name), appearance = f(appearance))

private fun Outfit.mapTexts(f: (String) -> String) =
    copy(name = f(name), garmentSelection = garmentSelection.map { it.copy(snapshot = it.snapshot?.mapTexts(f)) })
