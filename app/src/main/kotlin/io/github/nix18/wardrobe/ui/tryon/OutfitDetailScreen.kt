package io.github.nix18.wardrobe.ui.tryon

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.model.NormalizedRect
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.PieceChange
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.TryOnView
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.data.ai.OutfitChanges
import io.github.nix18.wardrobe.data.ai.OutfitRechecker
import io.github.nix18.wardrobe.data.ai.OutfitStylistCoordinator
import io.github.nix18.wardrobe.data.ai.OutfitTagger
import io.github.nix18.wardrobe.data.ai.OutfitTip
import io.github.nix18.wardrobe.data.ai.OutfitUpgrader
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.data.ai.changes
import io.github.nix18.wardrobe.data.ai.seasons
import io.github.nix18.wardrobe.data.ai.tipsFor
import io.github.nix18.wardrobe.data.ai.toStylistItems
import io.github.nix18.wardrobe.data.background.BackgroundRepository
import io.github.nix18.wardrobe.data.db.OutfitUpgrade
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.pose.PoseRepository
import io.github.nix18.wardrobe.data.repo.BodyProfileRepository
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.tryon.QueueProblem
import io.github.nix18.wardrobe.data.tryon.TryOnSetup
import io.github.nix18.wardrobe.ui.components.ActionSheet
import io.github.nix18.wardrobe.ui.components.AiLabelledImage
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.ConfirmDialog
import io.github.nix18.wardrobe.ui.components.EmptyState
import io.github.nix18.wardrobe.ui.components.GarmentPartImage
import io.github.nix18.wardrobe.ui.components.InfoRow
import io.github.nix18.wardrobe.ui.components.LoadingBox
import io.github.nix18.wardrobe.ui.components.LocalImage
import io.github.nix18.wardrobe.ui.components.SheetAction
import io.github.nix18.wardrobe.ui.components.SubPageTopBar
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.components.TextTabs
import io.github.nix18.wardrobe.ui.components.atelier.atelierFrame
import io.github.nix18.wardrobe.ui.components.formatDateTime
import io.github.nix18.wardrobe.ui.components.formatUsd
import io.github.nix18.wardrobe.ui.looks.LocalLookTools
import io.github.nix18.wardrobe.ui.looks.PieceRow
import io.github.nix18.wardrobe.ui.looks.ProblemText
import io.github.nix18.wardrobe.ui.looks.QueueButton
import io.github.nix18.wardrobe.ui.looks.QueueProblemText
import io.github.nix18.wardrobe.ui.looks.QueueRequest
import io.github.nix18.wardrobe.ui.looks.RateButtons
import io.github.nix18.wardrobe.ui.looks.SocksLine
import io.github.nix18.wardrobe.ui.navigation.OutfitDetailRoute
import io.github.nix18.wardrobe.ui.outfits.OutfitScoreCard
import io.github.nix18.wardrobe.ui.shopping.shopSearchUrl
import io.github.nix18.wardrobe.ui.theme.extraColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OutfitGarment(val id: String, val name: String, val thumbName: String?, val garmentId: String = id, val bbox: NormalizedRect? = null, val category: String = "")

data class OutfitDetailUiState(
    val loading: Boolean = true,
    val outfit: Outfit? = null,
    val modelName: String? = null,
    val garments: List<OutfitGarment> = emptyList(),
    /** 生成时使用的动作名称；默认姿势或模板已删除时为 null */
    val poseName: String? = null,
    val backgroundName: String? = null,
    val describing: Boolean = false,
    val describeError: String? = null,
    /** A better version with something new, and its clothes */
    val upgrade: OutfitUpgrade? = null,
    val upgradePieces: List<StylistDeckPiece> = emptyList(),
    /** What would improve the outfit, compared with today's wardrobe */
    val tips: List<OutfitTip> = emptyList(),
    /** When it is worn; null as long as that isn't known, empty when its clothes belong to different seasons */
    val seasons: Set<Season>? = null,
    val changes: OutfitChanges? = null,
    /** What a new picture costs in dollars */
    val pictureCost: Double? = null,
)

@HiltViewModel
class OutfitDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val outfits: OutfitRepository,
    private val bodies: BodyProfileRepository,
    private val garmentRepository: GarmentRepository,
    private val imageStore: ImageStore,
    private val poses: PoseRepository,
    private val backgrounds: BackgroundRepository,
    private val taxonomy: TaxonomyRepository,
    private val tagger: OutfitTagger,
    private val upgrader: OutfitUpgrader,
    private val rechecker: OutfitRechecker,
    stylist: OutfitStylistCoordinator,
) : ViewModel() {
    private val id = savedStateHandle.toRoute<OutfitDetailRoute>().id
    private val _state = MutableStateFlow(OutfitDetailUiState())
    val state: StateFlow<OutfitDetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            outfits.observe(id).collect { outfit ->
                val modelName = outfit?.bodyProfileId?.let { bodies.get(it)?.name }
                val catalog = taxonomy.current().catalog
                val byId = garmentRepository.getMany(outfit?.garmentIds.orEmpty()).associateBy { it.id }
                val garments = outfit?.worn.orEmpty().flatMap { worn ->
                    val original = byId[worn.garmentId]
                    val selected = worn.snapshot?.let(::listOf) ?: original?.let { g ->
                        val parts = g.tryOn.identifiedParts
                        when {
                            worn.partId != null -> parts.filter { it.id == worn.partId }
                            worn.type != null -> parts.filter { it.type == worn.type }
                            else -> parts
                        }
                    }.orEmpty()
                    if (selected.isEmpty()) listOf(OutfitGarment(worn.key, "Item removed", null, worn.garmentId))
                    else selected.map { part -> OutfitGarment("${worn.garmentId}#${part.id}", part.name,
                        worn.sourceFile ?: original?.imageFor(part)?.fileName, worn.garmentId, part.bbox, catalog.name(part.categoryId)) }
                }.distinctBy { it.id }
                val poseName = poses.guide(outfit?.poseId)?.name
                val backgroundName = backgrounds.get(outfit?.backgroundId)?.name
                _state.update { it.copy(loading = false, outfit = outfit, modelName = modelName, garments = garments, poseName = poseName, backgroundName = backgroundName) }
            }
        }
        viewModelScope.launch {
            tagger.state.collect { t -> _state.update { it.copy(describing = id in t.running, describeError = t.failed[id]) } }
        }
    }

    init {
        viewModelScope.launch {
            combine(upgrader.upgrades, stylist.deckPieces) { all, pieces ->
                val upgrade = all[id]
                val worn = upgrade?.pieces.orEmpty().mapNotNull { key -> pieces.firstOrNull { it.key == key } }
                upgrade?.takeIf { worn.size == it.pieces.size } to worn
            }.collect { (upgrade, worn) -> _state.update { it.copy(upgrade = upgrade, upgradePieces = worn) } }
        }
    }

    init {
        viewModelScope.launch {
            combine(outfits.observe(id), stylist.deckPieces) { outfit, pieces ->
                if (outfit?.tags?.buys.isNullOrEmpty()) emptyList() else tipsFor(outfit, garmentRepository.getAll().toStylistItems(taxonomy.current()), pieces)
            }.collect { tips -> _state.update { it.copy(tips = tips) } }
        }
    }

    init {
        viewModelScope.launch {
            combine(outfits.observe(id), garmentRepository.byId, rechecker.cost) { outfit, clothes, cost -> Triple(outfit?.seasons(clothes), outfit?.changes(clothes), cost) }
                .collect { (seasons, changes, cost) -> _state.update { it.copy(seasons = seasons, changes = changes, pictureCost = cost) } }
        }
    }

    fun dismissUpgrade() = upgrader.dismiss(id)

    /** The picture is still right, although clothes in it changed */
    fun keepPicture() = rechecker.keep(id)

    fun describe() = tagger.describe(listOf(id))

    /** Only the score, for an outfit that was described before there were scores */
    fun rate() = tagger.complete(listOf(id))

    fun changeTags(transform: (OutfitTags) -> OutfitTags) {
        viewModelScope.launch { outfits.update(id) { it.copy(tags = transform(it.tags ?: OutfitTags())) } }
    }

    /** 已生成视角的可分享地址 */
    suspend fun shareUris(): List<Uri> {
        val outfit = _state.value.outfit ?: return emptyList()
        return outfit.views.mapNotNull { view ->
            outfit.image(view)?.let { imageStore.shareableUri(it, exportName(outfit, view), aiGenerated = true) }
        }
    }

    /** 保存到相册，返回 null 表示成功、否则为失败原因（空字符串表示系统版本不支持） */
    suspend fun saveToGallery(view: TryOnView): String? {
        val outfit = _state.value.outfit ?: return null
        val file = outfit.image(view) ?: return null
        return try {
            if (imageStore.saveToGallery(file, exportName(outfit, view), aiGenerated = true)) null else ""
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            outfits.delete(id)
            onDeleted()
        }
    }

    private fun exportName(outfit: Outfit, view: TryOnView) =
        "tryon_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(outfit.createdAt)) + "_" + view.name.lowercase()
}

@Composable
fun OutfitDetailScreen(
    onBack: () -> Unit,
    onOpenGarment: (String) -> Unit,
    onTryAgain: (String) -> Unit,
    onOpenPiece: (String, String?) -> Unit = { id, _ -> onOpenGarment(id) },
    viewModel: OutfitDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var deleting by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf<String?>(null) }
    val outfit = state.outfit
    val views = outfit?.views.orEmpty()
    val pager = rememberPagerState { views.size }
    val shareTitle = stringResource(R.string.outfit_share_title)
    val savedText = stringResource(R.string.outfit_saved)
    val unsupportedText = stringResource(R.string.outfit_save_unsupported)

    var menu by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            SubPageTopBar(outfit?.displayName ?: stringResource(R.string.outfit_title), onBack, containerColor = MaterialTheme.colorScheme.surface) {
                if (outfit != null) {
                    IconButton(onClick = {
                        scope.launch {
                            val uris = viewModel.shareUris()
                            if (uris.isEmpty()) return@launch
                            val intent = if (uris.size == 1) {
                                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
                            } else {
                                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                            }
                            intent.setType("image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            try {
                                context.startActivity(Intent.createChooser(intent, shareTitle))
                            } catch (e: ActivityNotFoundException) {
                                snackbar.showSnackbar(e.message ?: shareTitle)
                            }
                        }
                    }) { AppIcon(R.drawable.ic_share, stringResource(R.string.outfit_share)) }
                    IconButton(onClick = { menu = true }) { AppIcon(R.drawable.ic_more_horiz, stringResource(R.string.action_more)) }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            state.loading -> LoadingBox(Modifier.padding(padding))
            outfit == null -> EmptyState(
                icon = R.drawable.ic_history,
                title = stringResource(R.string.outfit_not_found),
                message = "",
                modifier = Modifier.padding(padding),
            )
            else -> Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
                if (views.size > 1) {
                    TextTabs(
                        titles = views.map { stringResource(it.labelRes()) },
                        selected = pager.currentPage.coerceIn(0, views.lastIndex),
                        onSelect = { index -> scope.launch { pager.animateScrollToPage(index) } },
                        fontSize = 15,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    )
                }
                HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f)) { page ->
                    val file = views.getOrNull(page)?.let(outfit::image)
                    Box(
                        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant).clickable { zoomed = file },
                    ) {
                        AiLabelledImage(file, Modifier.fillMaxSize())
                    }
                }
                // Without tags the button below describes and rates it at once
                if (outfit.tags != null && outfit.frontImage != null) {
                    OutfitScoreCard(state, onRate = viewModel::rate, onSearchShops = { query -> runCatching { uriHandler.openUri(shopSearchUrl(query)) } })
                }
                OutfitChangedCard(state, onKeep = viewModel::keepPicture)
                OutfitUpgradeCard(state, onDismiss = viewModel::dismissUpgrade)
                OutfitTagsCard(state, onDescribe = viewModel::describe, onChange = viewModel::changeTags)
                OutfitInfo(state, onOpenPiece)
                Button(
                    onClick = { onTryAgain(outfit.id) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.extraColors.brand),
                    modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp),
                ) {
                    AppIcon(R.drawable.ic_camellia_blossom, null, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.outfit_try_again))
                }
            }
        }
    }

    if (menu && outfit != null) {
        ActionSheet(
            onDismissRequest = { menu = false },
            actions = listOf(
                SheetAction(stringResource(R.string.outfit_save), {
                    views.getOrNull(pager.currentPage)?.let { view ->
                        scope.launch {
                            val message = when (val error = viewModel.saveToGallery(view)) {
                                null -> savedText
                                "" -> unsupportedText
                                else -> context.getString(R.string.outfit_save_failed, error)
                            }
                            snackbar.showSnackbar(message)
                        }
                    }
                }),
                SheetAction(stringResource(R.string.action_delete), { deleting = true }, destructive = true),
            ),
        )
    }

    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.outfit_delete_title),
            message = stringResource(R.string.outfit_delete_message),
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = { viewModel.delete(onBack) },
            onDismiss = { deleting = false },
        )
    }
    zoomed?.let { file -> ZoomDialog(file, onDismiss = { zoomed = null }) }
}

/** What is different about the clothes since the picture was made */
@Composable
internal fun OutfitChangedCard(state: OutfitDetailUiState, onKeep: () -> Unit) {
    val outfit = state.outfit ?: return
    val changes = state.changes?.takeIf { it.drawn } ?: return
    val tools = LocalLookTools.current
    val job = tools.jobs.firstOrNull { it.replaces == outfit.id }
    val busy = job != null && job.error == null
    var problem by remember { mutableStateOf<QueueProblem?>(null) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.extraColors.card,
        border = BorderStroke(1.2.dp, MaterialTheme.extraColors.brand),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppIcon(R.drawable.ic_refresh, null, tint = MaterialTheme.extraColors.brand, size = 18.dp)
                Text(stringResource(R.string.changed_title), style = MaterialTheme.typography.titleSmall)
            }
            changes.pieces.forEach { piece ->
                piece.changes.mapNotNull { it.textRes }.forEach { Text(stringResource(it, piece.name), style = MaterialTheme.typography.bodyMedium) }
            }
            Text(stringResource(R.string.changed_explain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onKeep, enabled = !busy, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(stringResource(R.string.changed_keep), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    onClick = {
                        problem = null
                        tools.onMakeAgain(listOf(outfit.id)) { problem = it }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.extraColors.brand),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        when {
                            busy -> stringResource(R.string.changed_on_its_way)
                            state.pictureCost != null -> stringResource(R.string.changed_make_cost, formatUsd(state.pictureCost))
                            else -> stringResource(R.string.changed_make)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            job?.error?.let { ProblemText(it) }
            problem?.let { QueueProblemText(it) }
        }
    }
}

@get:StringRes
private val PieceChange.textRes: Int?
    get() = when (this) {
        PieceChange.COLORS -> R.string.changed_colors
        PieceChange.PHOTO -> R.string.changed_photo
        PieceChange.FIT -> R.string.changed_fit
        PieceChange.DETAILS -> null
    }

/** The outfit with something the user added later, which the AI thinks makes it better */
@Composable
internal fun OutfitUpgradeCard(state: OutfitDetailUiState, onDismiss: () -> Unit) {
    val outfit = state.outfit ?: return
    val upgrade = state.upgrade ?: return
    val pieces = state.upgradePieces.ifEmpty { return }
    val new = pieces.filter { it.key in upgrade.added }.joinToString(" + ") { it.name }
    val newTag = stringResource(R.string.upgrade_new)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.extraColors.card,
        border = BorderStroke(1.2.dp, MaterialTheme.extraColors.brand),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppIcon(R.drawable.ic_sparkle, null, tint = MaterialTheme.extraColors.brand, size = 18.dp)
                Text(
                    if (new.isBlank()) stringResource(R.string.upgrade_title_plain) else stringResource(R.string.upgrade_title, new),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            if (upgrade.reason.isNotBlank()) Text(upgrade.reason, style = MaterialTheme.typography.bodyMedium)
            PieceRow(pieces, tag = { newTag.takeIf { _ -> it.key in upgrade.added } })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(stringResource(R.string.upgrade_dismiss), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                QueueButton(
                    // Made like this one, so that the two can be compared
                    QueueRequest(
                        pieces.map { it.worn }, pieces.joinToString(" + ") { it.name },
                        setup = TryOnSetup(outfit.bodyProfileId, outfit.poseId, outfit.backgroundId),
                    ),
                    Modifier.weight(1f),
                    label = R.string.upgrade_make,
                    primary = true,
                )
            }
        }
    }
}

/** What the outfit is and when to wear it; a tap on an occasion or weather adds or removes it */
@Composable
internal fun OutfitTagsCard(state: OutfitDetailUiState, onDescribe: () -> Unit, onChange: ((OutfitTags) -> OutfitTags) -> Unit) {
    val outfit = state.outfit ?: return
    val tags = outfit.tags
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tags?.title?.ifBlank { null } ?: stringResource(R.string.outfits_about), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            RateButtons(outfit.pieceKeys, occasion = tags?.occasionLabels.orEmpty().joinToString(", "))
        }
        Text(
            tags?.description?.ifBlank { null } ?: stringResource(R.string.outfits_not_described),
            style = MaterialTheme.typography.bodyMedium,
            color = if (tags?.description.isNullOrBlank()) muted else MaterialTheme.colorScheme.onSurface,
        )
        if (!tags?.styles.isNullOrEmpty()) Text(tags.styles.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted)
        SocksLine(tags?.socks.orEmpty())
        if (outfit.frontImage != null) {
            OutlinedButton(onClick = onDescribe, enabled = !state.describing) {
                if (state.describing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else AppIcon(R.drawable.ic_sparkle, null, size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (tags == null) R.string.outfits_describe else R.string.outfits_describe_again))
            }
        }
        if (!state.describing) state.describeError?.let {
            Text(stringResource(R.string.outfits_describe_failed, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        state.seasons?.let { seasons ->
            Text(stringResource(R.string.season_label), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Season.entries.forEach { s -> TagPill(s.label, selected = s in seasons, onClick = { onChange { it.toggle(s, seasons) } }) }
            }
            if (tags?.seasons == null) {
                Text(stringResource(if (seasons.isEmpty()) R.string.season_from_clothes_none else R.string.season_from_clothes), style = MaterialTheme.typography.bodySmall, color = muted)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.season_chosen), style = MaterialTheme.typography.bodySmall, color = muted)
                    TextButton(onClick = { onChange { it.copy(seasons = null) } }) { Text(stringResource(R.string.season_follow_clothes)) }
                }
            }
        }
        Text(stringResource(R.string.outfits_occasion), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Occasion.entries.forEach { o -> TagPill(o.label, selected = tags?.fits(o) == true, onClick = { onChange { it.toggle(o) } }) }
        }
        Text(stringResource(R.string.outfits_weather), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Weather.entries.forEach { w -> TagPill(w.label, selected = tags?.fits(w) == true, onClick = { onChange { it.toggle(w) } }) }
        }
        Text(stringResource(R.string.outfits_tap_hint), style = MaterialTheme.typography.bodySmall, color = muted)
    }
}

@Composable
internal fun OutfitInfo(state: OutfitDetailUiState, onOpenPiece: (String, String?) -> Unit) {
    val outfit = state.outfit ?: return
    val extra = MaterialTheme.extraColors
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .atelierFrame(
                    color = extra.starAmber.copy(alpha = 0.34f),
                    inset = 4.5.dp,
                    cornerRadius = 14.dp,
                ),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                InfoRow(stringResource(R.string.outfit_model), state.modelName ?: stringResource(R.string.outfit_model_deleted))
                state.poseName?.let { InfoRow(stringResource(R.string.outfit_pose), it) }
                if (outfit.backgroundId != null) InfoRow(stringResource(R.string.outfit_background), state.backgroundName ?: stringResource(R.string.outfit_deleted_background))
                if (outfit.note.isNotBlank()) InfoRow(stringResource(R.string.outfit_note), outfit.note)
                if (outfit.generatedBy.isNotBlank()) InfoRow(stringResource(R.string.outfit_generated_by), outfit.generatedBy)
                InfoRow(stringResource(R.string.outfit_time), formatDateTime(outfit.createdAt))
            }
        }
        if (state.garments.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.outfit_garments), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(0.dp)) {
                items(state.garments, key = { it.id }) { garment ->
                    Column(Modifier.width(96.dp).clickable { onOpenPiece(garment.garmentId, garment.id.substringAfter("#", "").ifBlank { null }) }) {
                        GarmentPartImage(
                            garment.thumbName, garment.bbox,
                            name = garment.name,
                            modifier = Modifier
                                .size(96.dp)
                                .clip(MaterialTheme.shapes.small)
                                .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small),
                        )
                        Text(
                            garment.name,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        if (garment.category.isNotBlank()) Text(garment.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** 全屏查看大图：双指缩放、拖动，双击还原，单击关闭 */
@Composable
internal fun ZoomDialog(file: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onDismiss() },
                        onDoubleTap = {
                            scale = 1f
                            offset = Offset.Zero
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            // 标识贴在图片上，随图片一起缩放、拖动
            AiLabelledImage(
                file,
                Modifier
                    .fillMaxSize()
                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
            )
        }
    }
}
