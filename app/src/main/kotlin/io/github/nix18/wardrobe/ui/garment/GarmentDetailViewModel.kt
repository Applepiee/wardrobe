package io.github.nix18.wardrobe.ui.garment

import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.ai.AiStylistUiState
import io.github.nix18.wardrobe.data.ai.OutfitStylistCoordinator
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.data.ai.toStylistDeckPieces
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.catalog.CatalogGenerator
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.nix18.wardrobe.core.model.ColorAdjust
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.image.importErrorMessage
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.repo.TaxonomySnapshot
import io.github.nix18.wardrobe.ui.navigation.GarmentDetailRoute
import io.github.nix18.wardrobe.ui.tryon.TryOnRequests
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class GarmentDetailUiState(
    val loading: Boolean = true,
    val garment: Garment? = null,
    val taxonomy: TaxonomySnapshot = TaxonomySnapshot(emptyList()),
    val missingImageCount: Int = 0,
)

/** What can be done with the item in outfits */
data class GarmentStyling(
    /** The wearable pieces: usually one, several for a photo of a whole outfit */
    val pieces: List<StylistDeckPiece> = emptyList(),
    /** Outfits it was already tried on in, the newest first */
    val outfits: List<Outfit> = emptyList(),
    val aiConfigured: Boolean = false,
)

@HiltViewModel
class GarmentDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val garments: GarmentRepository,
    private val imageStore: ImageStore,
    taxonomy: TaxonomyRepository,
    private val catalog: CatalogGenerator,
    providers: AiProviderRepository,
    outfits: OutfitRepository,
    private val stylist: OutfitStylistCoordinator,
    private val tryOnRequests: TryOnRequests,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<GarmentDetailRoute>()
    private val id = route.id
    val focusedPartId = route.partId
    private val auditRefresh = MutableStateFlow(0)
    @Volatile private var needsAuditOnResume = false

    val state: StateFlow<GarmentDetailUiState> = combine(
        garments.observe(id),
        taxonomy.snapshot,
        auditRefresh,
    ) { garment, snapshot, _ ->
        val missing = if (garment == null || garment.images.isEmpty()) {
            0
        } else {
            withContext(Dispatchers.IO) {
                val missingFiles = garment.images.map { it.fileName }.filterNot { imageStore.exists(it) }
                if (missingFiles.isNotEmpty()) {
                    Log.w(TAG, "Garment ${garment.id} has ${missingFiles.size} missing original images: ${missingFiles.joinToString()}")
                }
                missingFiles.size
            }
        }
        GarmentDetailUiState(
            loading = false,
            garment = garment,
            taxonomy = snapshot,
            missingImageCount = missing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GarmentDetailUiState())

    /** The thumbnail section; null while the item loads */
    val thumbnail: StateFlow<CatalogThumbnail?> = combine(garments.observe(id), catalog.jobs, providers.providers) { garment, jobs, list ->
        garment?.takeIf { it.images.isNotEmpty() }
            ?.let { CatalogThumbnail(it.catalogImage, jobs[id], canDraw = list.any { p -> p.apiFormat.generatesImages }) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val styling: StateFlow<GarmentStyling> = combine(garments.observe(id), taxonomy.snapshot, outfits.outfits, providers.providers) { garment, snapshot, all, list ->
        val pieces = garment?.toStylistDeckPieces(snapshot).orEmpty()
        val focused = pieces.firstOrNull { it.partId == focusedPartId }?.takeIf { pieces.size > 1 }
        GarmentStyling(
            pieces = focused?.let(::listOf) ?: pieces,
            outfits = all.filter { it.wears(id, focused?.partId, focused?.worn?.type) }.sortedByDescending { it.createdAt },
            aiConfigured = list.any { !it.apiFormat.generatesImages },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GarmentStyling())

    /** Style Me, shared with the wardrobe and the try-on */
    val stylistState: StateFlow<AiStylistUiState> = stylist.state
    val deckPieces: Flow<List<StylistDeckPiece>> = stylist.deckPieces

    /** Opens Style Me with looks around [piece] */
    fun style(piece: StylistDeckPiece, languageTag: String) {
        if (styling.value.aiConfigured) viewModelScope.launch { stylist.styleAround(piece.key, languageTag) }
    }

    fun generateLooks(wish: String?, languageTag: String) {
        viewModelScope.launch { stylist.generate(wishOverride = wish, languageTag = languageTag) }
    }

    fun setStylistWish(wish: String) = stylist.setWish(wish)

    fun selectLook(index: Int) = stylist.selectProposal(index)

    fun toggleLookPiece(key: String) = stylist.toggleChecked(key)

    fun selectWholeLook() = stylist.selectAllInActiveProposal()

    fun togglePinned(key: String) = stylist.togglePinned(key)

    fun prefillTryOn(items: List<WornGarment>, wearNote: String) = tryOnRequests.prefillGarments(items, wearNote)

    private val _photoError = MutableStateFlow<String?>(null)

    /** Why the last color correction failed */
    val photoError: StateFlow<String?> = _photoError.asStateFlow()

    fun consumePhotoError() {
        _photoError.value = null
    }

    /** Other colors for one photo, or with [others] for all photos of the item; the originals stay as they are */
    fun recolor(imageId: String, adjust: ColorAdjust, others: Boolean) {
        viewModelScope.launch {
            try {
                // Finish even when the page is left right after "Apply"
                withContext(NonCancellable) {
                    val before = garments.get(id) ?: return@withContext
                    val saved = garments.recolor(id, before.images.filter { it.id == imageId || others }.associate { it.id to adjust })
                    // The thumbnail showed the old colors, so it is drawn again
                    if (before.catalogImage != null && saved != null && saved.catalogImage == null) catalog.onItemReady(id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "changing the colors failed", e)
                _photoError.value = e.importErrorMessage()
            }
        }
    }

    fun setFit(fit: String?) {
        viewModelScope.launch { garments.setFit(id, fit) }
    }

    fun drawThumbnail() = catalog.generate(id)

    fun cancelThumbnail() = catalog.cancel(id)

    fun removeThumbnail() {
        viewModelScope.launch { catalog.remove(id) }
    }

    /** 离开详情页（退到后台或导航进入编辑/备份页）时标记，返回恢复时执行一次磁盘存在性复检 */
    fun markNeedsImageAudit() {
        needsAuditOnResume = true
    }

    /** 仅在真正离开并返回后复检原图存在性，避免首次进入页面时重复检查 */
    fun refreshImageAuditIfNeeded() {
        if (needsAuditOnResume) {
            needsAuditOnResume = false
            auditRefresh.update { it + 1 }
        }
    }

    fun toggleFavorite() {
        val garment = state.value.garment ?: return
        viewModelScope.launch { garments.setFavorite(garment.id, !garment.favorite) }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            garments.delete(id)
            onDone()
        }
    }

    private companion object {
        const val TAG = "GarmentDetailVM"
    }
}
