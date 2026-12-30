package io.github.nix18.wardrobe.ui.store

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.data.db.StoreItem
import io.github.nix18.wardrobe.data.image.importErrorMessage
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.store.StoreCoordinator
import io.github.nix18.wardrobe.data.store.StoreRepository
import io.github.nix18.wardrobe.data.store.StoreStep
import io.github.nix18.wardrobe.data.store.StoreWork
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.LoadingBox
import io.github.nix18.wardrobe.ui.components.LocalImage
import io.github.nix18.wardrobe.ui.components.NoticeCard
import io.github.nix18.wardrobe.ui.components.SubPageTopBar
import io.github.nix18.wardrobe.ui.components.rememberImagePickers
import io.github.nix18.wardrobe.ui.theme.extraColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StoreUiState(
    val loading: Boolean = true,
    val items: List<StoreItem> = emptyList(),
    val work: StoreWork = StoreWork(),
    val hasChatProvider: Boolean = true,
    /** The photo is being saved */
    val adding: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class StoreViewModel @Inject constructor(
    store: StoreRepository,
    private val coordinator: StoreCoordinator,
    providers: AiProviderRepository,
) : ViewModel() {
    private data class Adding(val busy: Boolean = false, val error: String? = null)

    private val adding = MutableStateFlow(Adding())

    val state: StateFlow<StoreUiState> = combine(store.items, coordinator.work, providers.providers, adding) { items, work, services, adding ->
        StoreUiState(false, items, work, services.any { !it.apiFormat.generatesImages }, adding.busy, adding.error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StoreUiState())

    /** Photos of one item: the first shows all of it */
    fun add(photos: List<Uri>, onAdded: (String) -> Unit) {
        if (adding.value.busy) return
        adding.value = Adding(busy = true)
        viewModelScope.launch {
            try {
                onAdded(coordinator.add(photos))
                adding.value = Adding()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                adding.value = Adding(error = e.importErrorMessage())
            }
        }
    }
}

/** Clothes the user saw in a store and what they go with, apart from the wardrobe */
@Composable
fun StoreScreen(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenAiSettings: () -> Unit,
    viewModel: StoreViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pickers = rememberImagePickers(maxItems = 6) { uris -> viewModel.add(uris, onOpenItem) }
    StoreContent(state, onBack, onOpenItem, onOpenAiSettings, onCamera = pickers.takePhoto, onGallery = pickers.pickMultiple)
}

@Composable
internal fun StoreContent(
    state: StoreUiState,
    onBack: () -> Unit = {},
    onOpenItem: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onCamera: () -> Unit = {},
    onGallery: () -> Unit = {},
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { SubPageTopBar(stringResource(R.string.store_title), onBack) },
    ) { padding ->
        if (state.loading) return@Scaffold LoadingBox(Modifier.padding(padding))
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            if (!state.hasChatProvider) {
                item(key = "setup", span = { GridItemSpan(maxLineSpan) }) {
                    NoticeCard(
                        text = stringResource(R.string.store_need_ai),
                        icon = R.drawable.ic_warning,
                        onCanvas = true,
                        action = { TextButton(onClick = onOpenAiSettings) { Text(stringResource(R.string.tasks_setup_ai)) } },
                    )
                }
            }
            item(key = "add", span = { GridItemSpan(maxLineSpan) }) { AddCard(state, onCamera, onGallery) }
            items(state.items, key = { it.id }) { item -> StoreTile(item, state.work, Modifier.animateItem()) { onOpenItem(item.id) } }
        }
    }
}

@Composable
private fun AddCard(state: StoreUiState, onCamera: () -> Unit, onGallery: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val enabled = state.hasChatProvider && !state.adding
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.extraColors.card,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.store_intro), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.store_intro_text), style = MaterialTheme.typography.bodyMedium, color = muted)
            Button(
                onClick = onCamera,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.extraColors.brand),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                if (state.adding) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else AppIcon(R.drawable.ic_photo_camera, null, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_take_photo))
            }
            OutlinedButton(onClick = onGallery, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
                AppIcon(R.drawable.ic_photo_library, null, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_pick_photos))
            }
            state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Text(stringResource(R.string.store_apart), style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
}

@Composable
private fun StoreTile(item: StoreItem, work: StoreWork, modifier: Modifier, onClick: () -> Unit) {
    val step = work.running[item.id]
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.extraColors.card,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.clip(MaterialTheme.shapes.large).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(contentAlignment = Alignment.Center) {
                LocalImage(item.garment.coverImage?.thumbName, item.garment.name, Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.medium))
                if (step != null) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            }
            Text(
                item.garment.name.ifBlank { stringResource(R.string.store_new) },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Row(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp)) {
                val failed = work.failed[item.id]
                Text(
                    when {
                        step != null -> stepText(step)
                        failed != null && item.looks.isEmpty() -> failed
                        else -> listOfNotNull(
                            pluralStringResource(R.plurals.store_look_count, item.looks.size, item.looks.size),
                            if (item.tryOns.isEmpty()) null else pluralStringResource(R.plurals.store_try_on_count, item.tryOns.size, item.tryOns.size),
                        ).joinToString(" · ")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (step == null && failed != null && item.looks.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun stepText(step: StoreStep): String = stringResource(
    when (step) {
        StoreStep.READING -> R.string.store_reading
        StoreStep.MATCHING -> R.string.store_matching
    },
)
