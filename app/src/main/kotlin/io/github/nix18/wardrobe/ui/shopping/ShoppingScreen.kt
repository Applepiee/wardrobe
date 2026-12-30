package io.github.nix18.wardrobe.ui.shopping

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.ai.OwnedClothes
import io.github.nix18.wardrobe.core.ai.ShoppingSuggestion
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.data.ai.OutfitStylistCoordinator
import io.github.nix18.wardrobe.data.ai.ShoppingCoordinator
import io.github.nix18.wardrobe.data.ai.ShoppingState
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.data.ai.Wearer
import io.github.nix18.wardrobe.data.ai.toStylistItems
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.AppTextField
import io.github.nix18.wardrobe.ui.components.ConfirmDialog
import io.github.nix18.wardrobe.ui.components.GarmentPartImage
import io.github.nix18.wardrobe.ui.components.NoticeCard
import io.github.nix18.wardrobe.ui.components.SectionCard
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.components.atelier.AtelierBackdrop
import io.github.nix18.wardrobe.ui.components.formatDate
import io.github.nix18.wardrobe.ui.looks.StyleMeButton
import io.github.nix18.wardrobe.ui.theme.extraColors
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ShoppingUiState(
    val shopping: ShoppingState = ShoppingState(),
    /** Owned pieces by the id the AI refers to them with */
    val owned: Map<String, StylistDeckPiece> = emptyMap(),
    /** True until the services are read, so the notice doesn't flash */
    val hasChatProvider: Boolean = true,
    /** Whose clothes are suggested */
    val wearer: BodyGender = BodyGender.NEUTRAL,
    /** Ideas the user has something of, by title: bought since then, or suggested by mistake */
    val have: Map<String, StylistDeckPiece> = emptyMap(),
)

@HiltViewModel
class ShoppingViewModel @Inject constructor(
    private val coordinator: ShoppingCoordinator,
    private val wearer: Wearer,
    stylist: OutfitStylistCoordinator,
    providers: AiProviderRepository,
    garments: GarmentRepository,
    taxonomy: TaxonomyRepository,
) : ViewModel() {
    private val have = combine(coordinator.state.map { it.suggestions }.distinctUntilChanged(), stylist.deckPieces) { ideas, pieces ->
        val items = garments.getAll().toStylistItems(taxonomy.current())
        val byKey = pieces.associateBy { it.key }
        ideas.mapNotNull { idea -> OwnedClothes.find(idea.title, items)?.let { byKey[it.id] }?.let { idea.title to it } }.toMap()
    }

    val state: StateFlow<ShoppingUiState> = combine(coordinator.state, stylist.deckPieces, providers.providers, wearer.gender, have) { shopping, pieces, list, gender, have ->
        ShoppingUiState(shopping, pieces.associateBy { it.key }, list.any { !it.apiFormat.generatesImages }, gender, have)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShoppingUiState(coordinator.state.value))

    fun setWish(wish: String) = coordinator.setWish(wish)

    fun suggest() = coordinator.suggest()

    fun remove(title: String) = coordinator.remove(title)

    fun removeRound(at: Long) = coordinator.removeRound(at)

    fun chooseWearer(gender: BodyGender) {
        viewModelScope.launch { wearer.choose(gender) }
    }
}

@Composable
fun ShoppingScreen(
    onOpenPiece: (String, String?) -> Unit,
    onOpenAiSettings: () -> Unit,
    viewModel: ShoppingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    ShoppingContent(
        state = state,
        onWish = viewModel::setWish,
        onSuggest = viewModel::suggest,
        onRemove = viewModel::remove,
        onRemoveRound = viewModel::removeRound,
        onWearer = viewModel::chooseWearer,
        onOpenPiece = onOpenPiece,
        // Phones without a browser: nothing to open
        onSearchShops = { query -> runCatching { uriHandler.openUri(shopSearchUrl(query)) } },
        onOpenAiSettings = onOpenAiSettings,
    )
}

internal fun shopSearchUrl(query: String): String =
    Uri.Builder().scheme("https").authority("www.google.com").path("search")
        .appendQueryParameter("tbm", "shop").appendQueryParameter("q", query).build().toString()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShoppingContent(
    state: ShoppingUiState,
    onWish: (String) -> Unit = {},
    onSuggest: () -> Unit = {},
    onRemove: (title: String) -> Unit = {},
    onRemoveRound: (at: Long) -> Unit = {},
    onWearer: (BodyGender) -> Unit = {},
    onOpenPiece: (String, String?) -> Unit = { _, _ -> },
    onSearchShops: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
) {
    val shopping = state.shopping
    val problem = shopping.error
    val hasProblem = shopping.closetTooSmall || problem != null
    // Each request is a group with its own heading
    val rounds = remember(shopping.suggestions) { shopping.suggestions.groupBy { it.at }.toList() }
    val list = rememberLazyListState()
    var clearing by remember { mutableStateOf<Long?>(null) }
    // New ideas go to the end, so show where they start. Not when the page opens: 0 means nothing was read yet.
    var seen by rememberSaveable { mutableLongStateOf(shopping.at) }
    LaunchedEffect(shopping.at) {
        if (shopping.at > seen && seen > 0) {
            val above = (if (state.hasChatProvider) 1 else 2) + (if (hasProblem) 1 else 0)
            list.animateScrollToItem(above + rounds.dropLast(1).sumOf { (_, ideas) -> ideas.size + 1 })
        }
        seen = shopping.at
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AtelierBackdrop(Modifier.fillMaxWidth()) {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(R.string.shopping_title)) },
                    actions = {
                        StyleMeButton()
                        Spacer(Modifier.width(8.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                )
            }
        },
    ) { padding ->
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            if (!state.hasChatProvider) {
                item(key = "setup") {
                    NoticeCard(
                        text = stringResource(R.string.shopping_need_ai),
                        icon = R.drawable.ic_warning,
                        onCanvas = true,
                        modifier = Modifier.padding(horizontal = 12.dp),
                        action = { TextButton(onClick = onOpenAiSettings) { Text(stringResource(R.string.tasks_setup_ai)) } },
                    )
                }
            }
            item(key = "wish") {
                WishCard(shopping, state.wearer, enabled = state.hasChatProvider, onWish = onWish, onWearer = onWearer, onSuggest = onSuggest)
            }
            if (hasProblem) {
                item(key = "problem") {
                    NoticeCard(
                        text = if (shopping.closetTooSmall) stringResource(R.string.shopping_too_small) else problem.orEmpty(),
                        isError = !shopping.closetTooSmall,
                        icon = if (shopping.closetTooSmall) R.drawable.ic_hanger else R.drawable.ic_error,
                        onCanvas = true,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
            rounds.forEach { (at, ideas) ->
                item(key = "round:$at") {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            listOf(formatDate(at), ideas.first().wish).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { clearing = at }) { Text(stringResource(R.string.shopping_clear)) }
                    }
                }
                items(ideas, key = { it.title }) { idea ->
                    SuggestionCard(idea, state.have[idea.title], idea.pairsWith.mapNotNull(state.owned::get), onOpenPiece, onSearchShops, onRemove = { onRemove(idea.title) }, Modifier.animateItem())
                }
            }
            if (shopping.suggestions.isNotEmpty()) {
                item(key = "more") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = onSuggest, enabled = state.hasChatProvider && !shopping.generating) {
                            if (shopping.generating) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp) else AppIcon(R.drawable.ic_sparkle, null, size = 17.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(if (shopping.generating) R.string.shopping_running else R.string.shopping_others))
                        }
                    }
                }
            }
        }
    }
    clearing?.let { at ->
        ConfirmDialog(
            title = stringResource(R.string.shopping_clear_title),
            message = stringResource(R.string.shopping_clear_message),
            confirmText = stringResource(R.string.shopping_clear),
            onConfirm = { onRemoveRound(at) },
            onDismiss = { clearing = null },
        )
    }
}

@Composable
private fun WishCard(
    shopping: ShoppingState,
    wearer: BodyGender,
    enabled: Boolean,
    onWish: (String) -> Unit,
    onWearer: (BodyGender) -> Unit,
    onSuggest: () -> Unit,
) {
    SectionCard(title = stringResource(R.string.shopping_intro)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.shopping_for), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(end = 4.dp))
            listOf(BodyGender.MALE to R.string.shopping_for_men, BodyGender.FEMALE to R.string.shopping_for_women, BodyGender.NEUTRAL to R.string.shopping_for_any).forEach { (gender, label) ->
                TagPill(stringResource(label), selected = gender == wearer, onClick = { onWearer(gender) })
            }
        }
        AppTextField(
            value = shopping.wish,
            onValueChange = onWish,
            label = { Text(stringResource(R.string.shopping_wish)) },
            placeholder = { Text(stringResource(R.string.shopping_wish_hint)) },
            maxLines = 3,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Button(
            onClick = onSuggest,
            enabled = enabled && !shopping.generating,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.extraColors.brand),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp).heightIn(min = 48.dp),
        ) {
            if (shopping.generating) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.shopping_running))
            } else {
                AppIcon(R.drawable.ic_sparkle, null, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.shopping_suggest))
            }
        }
    }
}

@Composable
private fun SuggestionCard(
    suggestion: ShoppingSuggestion,
    have: StylistDeckPiece?,
    pairsWith: List<StylistDeckPiece>,
    onOpenPiece: (String, String?) -> Unit,
    onSearchShops: (String) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(title = suggestion.title, modifier = modifier) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val tags = (listOf(suggestion.type) + suggestion.colors).filter { it.isNotBlank() }.distinct()
            if (tags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { TagPill(it, selected = false, onClick = null) }
                }
            }
            if (have != null) {
                Row(
                    Modifier.clickable { onOpenPiece(have.garmentId, have.partId) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GarmentPartImage(have.thumbName, have.bbox, have.name, Modifier.size(48.dp).clip(MaterialTheme.shapes.small))
                    Text(stringResource(R.string.shopping_have, have.name), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extraColors.brand)
                }
            }
            if (suggestion.details.isNotBlank()) Text(suggestion.details, style = MaterialTheme.typography.bodyMedium)
            if (suggestion.reason.isNotBlank()) {
                Text(suggestion.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (pairsWith.isNotEmpty()) {
            Text(
                stringResource(R.string.shopping_pairs_with),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
            )
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(pairsWith, key = { it.key }) { piece -> OwnedPiece(piece) { onOpenPiece(piece.garmentId, piece.partId) } }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onRemove) { Text(stringResource(R.string.shopping_remove), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            OutlinedButton(onClick = { onSearchShops(suggestion.search.ifBlank { suggestion.title }) }, shape = CircleShape) {
                AppIcon(R.drawable.ic_search, null, size = 16.dp)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.shopping_search_shops))
            }
        }
    }
}

@Composable
private fun OwnedPiece(piece: StylistDeckPiece, onClick: () -> Unit) {
    Column(
        Modifier.width(76.dp).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GarmentPartImage(piece.thumbName, piece.bbox, piece.name, Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium))
        Text(
            piece.name,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
        )
    }
}
