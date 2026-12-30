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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.getValue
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
import io.github.nix18.wardrobe.core.ai.ShoppingSuggestion
import io.github.nix18.wardrobe.data.ai.OutfitStylistCoordinator
import io.github.nix18.wardrobe.data.ai.ShoppingCoordinator
import io.github.nix18.wardrobe.data.ai.ShoppingState
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.AppTextField
import io.github.nix18.wardrobe.ui.components.GarmentPartImage
import io.github.nix18.wardrobe.ui.components.NoticeCard
import io.github.nix18.wardrobe.ui.components.SectionCard
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.components.atelier.AtelierBackdrop
import io.github.nix18.wardrobe.ui.components.formatDate
import io.github.nix18.wardrobe.ui.theme.extraColors
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ShoppingUiState(
    val shopping: ShoppingState = ShoppingState(),
    /** Owned pieces by the id the AI refers to them with */
    val owned: Map<String, StylistDeckPiece> = emptyMap(),
    /** True until the services are read, so the notice doesn't flash */
    val hasChatProvider: Boolean = true,
)

@HiltViewModel
class ShoppingViewModel @Inject constructor(
    private val coordinator: ShoppingCoordinator,
    stylist: OutfitStylistCoordinator,
    providers: AiProviderRepository,
) : ViewModel() {
    val state: StateFlow<ShoppingUiState> = combine(coordinator.state, stylist.deckPieces, providers.providers) { shopping, pieces, list ->
        ShoppingUiState(shopping, pieces.associateBy { it.key }, list.any { !it.apiFormat.generatesImages })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShoppingUiState(coordinator.state.value))

    fun setWish(wish: String) = coordinator.setWish(wish)

    fun suggest(others: Boolean) = coordinator.suggest(others)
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
    onSuggest: (others: Boolean) -> Unit = {},
    onOpenPiece: (String, String?) -> Unit = { _, _ -> },
    onSearchShops: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
) {
    val shopping = state.shopping
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AtelierBackdrop(Modifier.fillMaxWidth()) {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(R.string.shopping_title)) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                )
            }
        },
    ) { padding ->
        LazyColumn(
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
                WishCard(shopping, enabled = state.hasChatProvider, onWish = onWish, onSuggest = { onSuggest(false) })
            }
            val problem = shopping.error
            if (shopping.closetTooSmall || problem != null) {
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
            itemsIndexed(shopping.suggestions, key = { index, s -> "$index:${s.title}" }) { _, suggestion ->
                SuggestionCard(suggestion, suggestion.pairsWith.mapNotNull(state.owned::get), onOpenPiece, onSearchShops)
            }
            if (shopping.suggestions.isNotEmpty()) {
                item(key = "more") {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        TextButton(onClick = { onSuggest(true) }, enabled = state.hasChatProvider && !shopping.generating) {
                            AppIcon(R.drawable.ic_refresh, null, size = 17.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.shopping_others))
                        }
                        if (shopping.at > 0) {
                            Text(
                                stringResource(R.string.shopping_made_on, formatDate(shopping.at)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WishCard(shopping: ShoppingState, enabled: Boolean, onWish: (String) -> Unit, onSuggest: () -> Unit) {
    SectionCard(title = stringResource(R.string.shopping_intro)) {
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
    pairsWith: List<StylistDeckPiece>,
    onOpenPiece: (String, String?) -> Unit,
    onSearchShops: (String) -> Unit,
) {
    SectionCard(title = suggestion.title) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val tags = (listOf(suggestion.type) + suggestion.colors).filter { it.isNotBlank() }.distinct()
            if (tags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { TagPill(it, selected = false, onClick = null) }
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
        Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), contentAlignment = Alignment.CenterEnd) {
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
