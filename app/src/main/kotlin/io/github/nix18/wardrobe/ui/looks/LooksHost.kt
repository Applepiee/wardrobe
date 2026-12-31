package io.github.nix18.wardrobe.ui.looks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.ai.AiStylistUiState
import io.github.nix18.wardrobe.data.ai.EarlierLook
import io.github.nix18.wardrobe.data.ai.LookHistory
import io.github.nix18.wardrobe.data.ai.OutfitRechecker
import io.github.nix18.wardrobe.data.ai.OutfitStylistCoordinator
import io.github.nix18.wardrobe.data.ai.SeasonChoice
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.OutfitRatingRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.Ratings
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.repo.TaxonomySnapshot
import io.github.nix18.wardrobe.data.tryon.QueueProblem
import io.github.nix18.wardrobe.data.tryon.TryOnGenerator
import io.github.nix18.wardrobe.data.tryon.TryOnJob
import io.github.nix18.wardrobe.data.tryon.TryOnStarter
import io.github.nix18.wardrobe.data.weather.WeatherRepository
import io.github.nix18.wardrobe.ui.components.atelier.OutfitDeckSheet
import io.github.nix18.wardrobe.ui.settings.rememberPortraitConsent
import io.github.nix18.wardrobe.ui.tryon.TryOnRequests
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What is known about looks everywhere in the app, see [LookTools] */
data class LooksState(val ratings: Ratings = emptyMap(), val jobs: List<TryOnJob> = emptyList(), val made: Map<Set<String>, String> = emptyMap())

/** What the Style Me sheet shows */
data class StyleMeState(val pieces: List<StylistDeckPiece> = emptyList(), val taxonomy: TaxonomySnapshot = TaxonomySnapshot(emptyList()), val aiConfigured: Boolean = true, val earlier: List<EarlierLook> = emptyList(), val now: Season? = null)

@HiltViewModel
class LooksViewModel @Inject constructor(
    private val ratings: OutfitRatingRepository,
    outfits: OutfitRepository,
    generator: TryOnGenerator,
    private val starter: TryOnStarter,
    private val requests: TryOnRequests,
    private val stylist: OutfitStylistCoordinator,
    taxonomy: TaxonomyRepository,
    private val providers: AiProviderRepository,
    private val history: LookHistory,
    private val rechecker: OutfitRechecker,
    weather: WeatherRepository,
) : ViewModel() {
    val state: StateFlow<LooksState> = combine(ratings.ratings, generator.jobs, outfits.outfits) { rated, jobs, all ->
        LooksState(rated, jobs, all.sortedBy { it.createdAt }.associate { it.pieceKeys.toSet() to it.id })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LooksState())

    val looks: StateFlow<AiStylistUiState> = stylist.state

    /** Only read while the sheet is open */
    val styleMe: Flow<StyleMeState> = combine(stylist.deckPieces, taxonomy.snapshot, providers.providers, history.looks, weather.today) { pieces, snapshot, services, earlier, today ->
        StyleMeState(pieces, snapshot, services.any { !it.apiFormat.generatesImages }, earlier, today.season)
    }

    fun rate(pieces: List<String>, liked: Boolean?, occasion: String) {
        viewModelScope.launch { ratings.rate(pieces, liked, occasion) }
    }

    fun queue(request: QueueRequest, onProblem: (QueueProblem) -> Unit) {
        viewModelScope.launch {
            starter.queue(request.worn, request.title, request.note, request.storeItemId, request.setup)?.let(onProblem)
        }
    }

    fun makeAgain(outfits: List<String>, onProblem: (QueueProblem) -> Unit) {
        viewModelScope.launch { rechecker.makeAgain(outfits)?.let(onProblem) }
    }

    fun prefillTryOn(items: List<WornGarment>, wearNote: String) = requests.prefillGarments(items, wearNote)

    /** The looks of last time are there again when Style Me opens */
    fun open() {
        viewModelScope.launch { stylist.restore() }
    }

    fun forget(look: EarlierLook) {
        viewModelScope.launch { history.forget(look) }
    }

    fun styleAround(pieceKey: String, languageTag: String) {
        viewModelScope.launch {
            if (providers.getAll().any { !it.apiFormat.generatesImages }) stylist.styleAround(pieceKey, languageTag)
        }
    }

    fun generate(wish: String?, languageTag: String) {
        viewModelScope.launch { stylist.generate(wishOverride = wish, languageTag = languageTag) }
    }

    fun setWish(wish: String) = stylist.setWish(wish)

    fun setSeason(season: SeasonChoice) = stylist.setSeason(season)

    fun select(index: Int) = stylist.selectProposal(index)

    fun toggle(pieceKey: String) = stylist.toggleChecked(pieceKey)

    fun selectAll() = stylist.selectAllInActiveProposal()

    fun togglePin(pieceKey: String) = stylist.togglePinned(pieceKey)
}

/** Gives every page inside [content] the [LookTools] and shows the Style Me sheet on top of it */
@Composable
fun LooksHost(
    onOpenTryOn: () -> Unit,
    onOpenOutfit: (String) -> Unit,
    onOpenPiece: (garmentId: String, partId: String?) -> Unit,
    onOpenAiSettings: () -> Unit,
    viewModel: LooksViewModel = hiltViewModel(),
    // A try-on sends the picture of the model, who may be the user, to the AI
    withConsent: (() -> Unit) -> Unit = rememberPortraitConsent(),
    content: @Composable () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val languageTag = currentLanguageTag()
    var open by rememberSaveable { mutableStateOf(false) }
    val tools = LookTools(
        ratings = state.ratings,
        jobs = state.jobs,
        made = state.made,
        onRate = viewModel::rate,
        onQueue = { request, onProblem -> withConsent { viewModel.queue(request, onProblem) } },
        onTryOn = { items, wearNote ->
            open = false
            viewModel.prefillTryOn(items, wearNote)
            onOpenTryOn()
        },
        onMakeAgain = { ids, onProblem -> withConsent { viewModel.makeAgain(ids, onProblem) } },
        onOpenOutfit = { open = false; onOpenOutfit(it) },
        onOpenPiece = { id, partId -> open = false; onOpenPiece(id, partId) },
        onOpenAiSettings = { open = false; onOpenAiSettings() },
        onStyleMe = { viewModel.open(); open = true },
        onStyleAround = { key -> viewModel.styleAround(key, languageTag); open = true },
    )
    CompositionLocalProvider(LocalLookTools provides tools) {
        content()
        if (open) {
            val looks by viewModel.looks.collectAsStateWithLifecycle()
            val sheet by viewModel.styleMe.collectAsStateWithLifecycle(StyleMeState())
            OutfitDeckSheet(
                pieces = sheet.pieces,
                taxonomy = sheet.taxonomy,
                aiConfigured = sheet.aiConfigured,
                stylistState = looks,
                onStylistWishChange = viewModel::setWish,
                onGenerateAiOutfits = { viewModel.generate(it, languageTag) },
                onSelectProposal = viewModel::select,
                onToggleStylistGarment = viewModel::toggle,
                onSelectAllStylistGarments = viewModel::selectAll,
                onTogglePinGarment = viewModel::togglePin,
                onOpenAiSettings = tools.onOpenAiSettings,
                onDismiss = { open = false },
                onOpenPiece = tools.onOpenPiece,
                onSendToTryOn = tools.onTryOn,
                earlier = sheet.earlier,
                onRemoveEarlier = viewModel::forget,
                now = sheet.now,
                onSeason = viewModel::setSeason,
            )
        }
    }
}
