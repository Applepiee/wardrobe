package io.github.nix18.wardrobe.ui.usage

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.ai.AiPricing
import io.github.nix18.wardrobe.core.ai.image.ImagePreset
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.data.ai.AiUsageRepository
import io.github.nix18.wardrobe.data.catalog.CatalogGenerator
import io.github.nix18.wardrobe.data.db.AiUsageEntity
import io.github.nix18.wardrobe.data.db.AiUsageTotal
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.settings.AppSettings
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class UsagePeriod(@param:StringRes val label: Int) {
    TODAY(R.string.usage_today),
    MONTH(R.string.usage_month),
    ALL(R.string.usage_all),
    ;

    fun start(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Long = when (this) {
        TODAY -> today.atStartOfDay(zone).toInstant().toEpochMilli()
        MONTH -> today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        ALL -> 0
    }
}

/** The image choices of one task and what drawing one image costs with each of them (without the input photos) */
data class ImageCosts(
    val selected: ImagePreset,
    /** Presets pick OpenAI models, so other services always use their own model */
    val selectable: Boolean,
    val serviceModel: String,
    val cost: Map<ImagePreset, Double?>,
)

/** An AI service that uses a pricier model for reading and tagging than needed */
data class CheaperModel(val providerId: String, val provider: String, val from: String, val to: String)

data class UsageUiState(
    val loading: Boolean = true,
    val period: UsagePeriod = UsagePeriod.MONTH,
    val totals: List<AiUsageTotal> = emptyList(),
    val recent: List<AiUsageEntity> = emptyList(),
    /** Empty when no image service is set up */
    val images: Map<AiTask, ImageCosts> = emptyMap(),
    val autoCatalog: Boolean = true,
    val missingThumbnails: Int = 0,
    val cheaper: List<CheaperModel> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class UsageViewModel @Inject constructor(
    private val usage: AiUsageRepository,
    private val settings: SettingsRepository,
    private val providers: AiProviderRepository,
    private val catalog: CatalogGenerator,
) : ViewModel() {

    private val period = MutableStateFlow(UsagePeriod.MONTH)

    private val spent: Flow<UsageUiState> = combine(
        period.flatMapLatest { p -> usage.totals(p.start()).map { p to it } },
        usage.recent(RECENT),
    ) { (p, totals), recent -> UsageUiState(period = p, totals = totals, recent = recent) }

    val state: StateFlow<UsageUiState> = combine(
        spent,
        settings.settings,
        providers.providers,
        missingThumbnails(),
    ) { spent, s, list, missing ->
        spent.copy(
            loading = false,
            images = AppSettings.PRESET_TASKS.mapNotNull { task ->
                providers.resolveFor(task)?.let { task to imageCosts(task, it, s) }
            }.toMap(),
            autoCatalog = s.autoCatalog,
            missingThumbnails = missing.size,
            cheaper = list.mapNotNull(::cheaperModel),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UsageUiState())

    fun setPeriod(value: UsagePeriod) {
        period.value = value
    }

    fun setPreset(task: AiTask, preset: ImagePreset) {
        viewModelScope.launch { settings.setImagePreset(task, preset) }
    }

    fun setAutoCatalog(enabled: Boolean) {
        viewModelScope.launch { settings.setAutoCatalog(enabled) }
    }

    fun createMissingThumbnails() {
        viewModelScope.launch { catalog.generateAll(missingThumbnails().first()) }
    }

    fun useCheaperModel(tip: CheaperModel) {
        viewModelScope.launch { providers.get(tip.providerId)?.let { providers.save(it.copy(model = tip.to)) } }
    }

    fun clear() {
        viewModelScope.launch { usage.clear() }
    }

    /** Failed ones count as missing again, those being drawn don't */
    private fun missingThumbnails(): Flow<List<String>> =
        combine(catalog.missing, catalog.jobs) { missing, jobs -> missing.filter { jobs[it]?.running != true } }

    companion object {
        private const val RECENT = 20

        /** Reads photos, and is the cheapest current model */
        const val CHEAPEST_TEXT_MODEL = "gpt-6-luna"

        internal fun imageCosts(task: AiTask, config: AiProviderConfig, settings: AppSettings): ImageCosts {
            val selectable = ImagePreset.supports(config)
            return ImageCosts(
                selected = if (selectable) settings.imagePreset(task) else ImagePreset.SERVICE,
                selectable = selectable,
                serviceModel = config.model,
                cost = ImagePreset.entries.associateWith { it.apply(config).outputCost(task) },
            )
        }

        internal fun cheaperModel(config: AiProviderConfig): CheaperModel? {
            if (config.apiFormat.generatesImages || !AiPricing.isOpenAi(config.baseUrl)) return null
            val now = AiPricing.priceOf(config.model) ?: return null
            val cheapest = AiPricing.priceOf(CHEAPEST_TEXT_MODEL) ?: return null
            return if (now.output > cheapest.output) CheaperModel(config.id, config.name, config.model, CHEAPEST_TEXT_MODEL) else null
        }
    }
}
