package io.github.nix18.wardrobe.ui.store

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.data.ai.OutfitStylistCoordinator
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.data.ai.toStylistDeckPieces
import io.github.nix18.wardrobe.data.db.StoreItem
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.store.StoreCoordinator
import io.github.nix18.wardrobe.data.store.StoreRepository
import io.github.nix18.wardrobe.data.store.StoreStep
import io.github.nix18.wardrobe.data.tryon.TryOnGenerator
import io.github.nix18.wardrobe.ui.components.AiLabelledImage
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.ConfirmDialog
import io.github.nix18.wardrobe.ui.components.EmptyState
import io.github.nix18.wardrobe.ui.components.LoadingBox
import io.github.nix18.wardrobe.ui.components.LocalImage
import io.github.nix18.wardrobe.ui.components.NoticeCard
import io.github.nix18.wardrobe.ui.components.SubPageTopBar
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.components.rememberImagePickers
import io.github.nix18.wardrobe.ui.looks.LookCard
import io.github.nix18.wardrobe.ui.navigation.StoreItemRoute
import io.github.nix18.wardrobe.ui.theme.extraColors
import io.github.nix18.wardrobe.ui.tryon.ZoomDialog
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StoreItemUiState(
    val loading: Boolean = true,
    val item: StoreItem? = null,
    val step: StoreStep? = null,
    val error: String? = null,
    /** The clothes in the photo; the user chooses one when there are several */
    val own: List<StylistDeckPiece> = emptyList(),
    /** Those and the clothes in the wardrobe, by [StylistDeckPiece.key] */
    val pieces: Map<String, StylistDeckPiece> = emptyMap(),
    val hasChatProvider: Boolean = true,
)

@HiltViewModel
class StoreItemViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    store: StoreRepository,
    private val coordinator: StoreCoordinator,
    private val generator: TryOnGenerator,
    stylist: OutfitStylistCoordinator,
    taxonomy: TaxonomyRepository,
    providers: AiProviderRepository,
) : ViewModel() {
    private val id = savedStateHandle.toRoute<StoreItemRoute>().id

    val state: StateFlow<StoreItemUiState> = combine(
        store.items, coordinator.work, stylist.deckPieces, taxonomy.snapshot, providers.providers,
    ) { items, work, owned, snapshot, services ->
        val item = items.firstOrNull { it.id == id }
        val own = item?.garment?.toStylistDeckPieces(snapshot).orEmpty()
        StoreItemUiState(
            false, item, work.running[id], work.failed[id], own, (owned + own).associateBy { it.key }, services.any { !it.apiFormat.generatesImages },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StoreItemUiState())

    fun suggest() = coordinator.suggest(id)

    fun choose(piece: String) = coordinator.choose(id, piece)

    fun addPhotos(photos: List<Uri>) = coordinator.addPhotos(id, photos)

    fun removeTryOn(tryOnId: String) = coordinator.removeTryOn(id, tryOnId)

    fun bought(onDone: (String) -> Unit) {
        viewModelScope.launch { coordinator.bought(id)?.let(onDone) }
    }

    fun remove() {
        // Pictures that nobody will see don't have to be paid for
        generator.jobs.value.filter { it.storeItemId == id }.forEach { generator.cancel(it.id) }
        coordinator.remove(id)
    }
}

internal class StoreItemActions(
    val onBack: () -> Unit = {},
    val onOpenAiSettings: () -> Unit = {},
    val onSuggest: () -> Unit = {},
    val onChoose: (String) -> Unit = {},
    val onAddCloseUp: () -> Unit = {},
    val onRemoveTryOn: (String) -> Unit = {},
    val onBought: () -> Unit = {},
    val onRemove: () -> Unit = {},
)

@Composable
fun StoreItemScreen(
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onBought: (String) -> Unit,
    viewModel: StoreItemViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val closeUp = rememberImagePickers { viewModel.addPhotos(it) }
    StoreItemContent(
        state,
        StoreItemActions(
            onBack, onOpenAiSettings,
            onSuggest = viewModel::suggest,
            onChoose = viewModel::choose,
            onAddCloseUp = closeUp.takePhoto,
            onRemoveTryOn = viewModel::removeTryOn,
            onBought = { viewModel.bought(onBought) },
            onRemove = { viewModel.remove(); onBack() },
        ),
    )
}

@Composable
internal fun StoreItemContent(state: StoreItemUiState, actions: StoreItemActions = StoreItemActions()) {
    var buying by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deletingTryOn by remember { mutableStateOf<Outfit?>(null) }
    var zoomed by remember { mutableStateOf<String?>(null) }
    val item = state.item
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            SubPageTopBar(item?.garment?.name?.ifBlank { null } ?: stringResource(R.string.store_new), actions.onBack) {
                if (item != null) IconButton(onClick = { deleting = true }) { AppIcon(R.drawable.ic_delete, stringResource(R.string.action_delete)) }
            }
        },
        bottomBar = {
            if (item != null && item.piece != null) {
                Surface(color = MaterialTheme.extraColors.card) {
                    Button(
                        onClick = { buying = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.extraColors.brand),
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 48.dp),
                    ) {
                        AppIcon(R.drawable.ic_shopping_bag, null, size = 18.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.store_bought))
                    }
                }
            }
        },
    ) { padding ->
        when {
            state.loading -> LoadingBox(Modifier.padding(padding))
            item == null -> EmptyState(R.drawable.ic_store, stringResource(R.string.store_gone), "", Modifier.padding(padding))
            else -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                item(key = "photos") { Photos(item, actions.onAddCloseUp) { zoomed = it } }
                if (state.own.size > 1) {
                    item(key = "which") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.store_which), style = MaterialTheme.typography.titleSmall)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.own.forEach { TagPill(it.name, selected = it.key == item.piece, onClick = { actions.onChoose(it.key) }, onCanvas = true) }
                            }
                        }
                    }
                }
                if (item.tryOns.isNotEmpty()) {
                    item(key = "try-ons") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.store_try_ons), style = MaterialTheme.typography.titleMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(item.tryOns, key = { it.id }) { tryOn -> TryOnPicture(tryOn, onOpen = { zoomed = tryOn.frontImage }, onDelete = { deletingTryOn = tryOn }) }
                            }
                        }
                    }
                }
                item(key = "looks-title") { Text(stringResource(R.string.store_looks), style = MaterialTheme.typography.titleMedium) }
                when {
                    state.step != null -> item(key = "working") {
                        NoticeCard(
                            text = stepText(state.step),
                            icon = R.drawable.ic_sparkle,
                            onCanvas = true,
                            action = { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) },
                        )
                    }
                    state.error != null -> item(key = "error") { NoticeCard(text = state.error, isError = true, icon = R.drawable.ic_error, onCanvas = true) }
                    !state.hasChatProvider -> item(key = "setup") {
                        NoticeCard(
                            text = stringResource(R.string.store_need_ai),
                            icon = R.drawable.ic_warning,
                            onCanvas = true,
                            action = { TextButton(onClick = actions.onOpenAiSettings) { Text(stringResource(R.string.tasks_setup_ai)) } },
                        )
                    }
                }
                itemsIndexed(item.looks) { _, look ->
                    // Something from the wardrobe may be gone by now
                    val worn = look.garmentIds.mapNotNull(state.pieces::get)
                    if (worn.size == look.garmentIds.size) {
                        val made = item.tryOns.firstOrNull { it.pieceKeys.toSet() == look.garmentIds.toSet() }?.frontImage
                        LookCard(look, worn, Modifier.fillMaxWidth(), storeItemId = item.id, onSee = made?.let { { zoomed = it } })
                    }
                }
                if (state.step == null && state.hasChatProvider) {
                    item(key = "more") {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TextButton(onClick = actions.onSuggest) {
                                AppIcon(R.drawable.ic_sparkle, null, size = 17.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(if (item.looks.isEmpty()) R.string.store_find else R.string.store_more))
                            }
                        }
                    }
                }
            }
        }
    }
    zoomed?.let { ZoomDialog(it, onDismiss = { zoomed = null }) }
    if (buying) {
        ConfirmDialog(
            title = stringResource(R.string.store_bought_title),
            message = stringResource(R.string.store_bought_message),
            confirmText = stringResource(R.string.store_bought_confirm),
            onConfirm = actions.onBought,
            onDismiss = { buying = false },
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.store_delete_title),
            message = stringResource(R.string.store_delete_message),
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = actions.onRemove,
            onDismiss = { deleting = false },
        )
    }
    deletingTryOn?.let { tryOn ->
        ConfirmDialog(
            title = stringResource(R.string.store_try_on_delete),
            message = "",
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = { actions.onRemoveTryOn(tryOn.id) },
            onDismiss = { deletingTryOn = null },
        )
    }
}

@Composable
private fun Photos(item: StoreItem, onAddCloseUp: () -> Unit, onOpen: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        items(item.garment.images.sortedBy { it.sortOrder }, key = { it.id }) { photo ->
            LocalImage(
                photo.thumbName, item.garment.name,
                Modifier.width(150.dp).aspectRatio(3f / 4f).clip(MaterialTheme.shapes.large).clickable { onOpen(photo.fileName) },
            )
        }
        item(key = "add") {
            TextButton(onClick = onAddCloseUp) {
                AppIcon(R.drawable.ic_photo_camera, null, size = 18.dp)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.store_add_close_up))
            }
        }
    }
}

@Composable
private fun TryOnPicture(tryOn: Outfit, onOpen: () -> Unit, onDelete: () -> Unit) {
    Box(contentAlignment = Alignment.TopEnd) {
        AiLabelledImage(tryOn.frontImage, Modifier.width(190.dp).aspectRatio(3f / 4f).clip(MaterialTheme.shapes.large).clickable(onClick = onOpen))
        IconButton(onClick = onDelete, modifier = Modifier.padding(4.dp).size(32.dp)) {
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.extraColors.card) {
                AppIcon(R.drawable.ic_delete, stringResource(R.string.action_delete), Modifier.padding(6.dp), size = 16.dp)
            }
        }
    }
}
