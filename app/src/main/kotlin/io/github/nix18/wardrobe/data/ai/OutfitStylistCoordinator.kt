package io.github.nix18.wardrobe.data.ai

import dagger.Lazy
import io.github.nix18.wardrobe.core.ai.AiException
import io.github.nix18.wardrobe.core.ai.AiOutfitProposal
import io.github.nix18.wardrobe.core.ai.ClosetStylistItem
import io.github.nix18.wardrobe.core.ai.Time
import io.github.nix18.wardrobe.core.ai.sharedSeasons
import io.github.nix18.wardrobe.core.ai.suits
import io.github.nix18.wardrobe.core.domain.TryOnResolver
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.NormalizedRect
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.core.model.TryOnSlot
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRatingRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.repo.TaxonomySnapshot
import io.github.nix18.wardrobe.data.weather.WeatherRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 经 [TryOnResolver.resolveParts] 解析出的单件可试穿衣物（与试穿页同源）：
 * 多件叠穿照片中的每一件启用单品都拥有独立的 [key] 与 [worn]（含 [partId] 与 [bbox]），
 * 已禁用或不可试穿（[TryOnSlot.NONE]）的条目不会出现在灵感搭配或随心翻牌中。
 */
data class StylistDeckPiece(
    val key: String,
    val worn: WornGarment,
    val garmentId: String,
    val partId: String?,
    val name: String,
    val thumbName: String?,
    val bbox: NormalizedRect?,
    val slot: TryOnSlot,
    val categoryIds: List<String>,
    /** Empty when nobody said when it is worn */
    val seasons: Set<Season> = emptySet(),
)

fun Garment.toStylistDeckPieces(taxonomy: TaxonomySnapshot): List<StylistDeckPiece> =
    TryOnResolver.resolveParts(tryOn, taxonomy.garmentTypesOf(categoryIds), tags).mapNotNull { part ->
        val source = imageFor(part) ?: return@mapNotNull null
        val slot = part.type.slot.takeIf { it != TryOnSlot.NONE } ?: return@mapNotNull null
        val worn = WornGarment(id, part.type, part.id)
        StylistDeckPiece(
            key = worn.key,
            worn = worn,
            garmentId = id,
            partId = part.id,
            name = part.name.ifBlank { displayName },
            thumbName = source.thumbName.ifBlank { source.fileName },
            bbox = part.bbox,
            slot = slot,
            categoryIds = listOfNotNull(part.categoryId).ifEmpty { categoryIds },
            seasons = Season.of(tagsOf(part, TagDimension.SEASON)),
        )
    }

/** Every wearable piece in the compact form the AI stylists read; ids are [WornGarment.key] */
fun List<Garment>.toStylistItems(taxonomy: TaxonomySnapshot): List<ClosetStylistItem> = flatMap { g ->
    TryOnResolver.resolveParts(g.tryOn, taxonomy.garmentTypesOf(g.categoryIds), g.tags).mapNotNull { part ->
        if (g.imageFor(part) == null) return@mapNotNull null
        val slot = part.type.slot.takeIf { it != TryOnSlot.NONE } ?: return@mapNotNull null
        fun mergedTag(dim: TagDimension): List<String> = (part.tags[dim] + g.tags[dim]).distinct()
        ClosetStylistItem(
            id = WornGarment(g.id, part.type, part.id).key,
            name = part.name.ifBlank { g.displayName },
            slot = slot.name,
            categories = taxonomy.names(listOfNotNull(part.categoryId).ifEmpty { g.categoryIds }),
            colors = mergedTag(TagDimension.COLOR),
            seasons = g.tagsOf(part, TagDimension.SEASON),
            styles = (taxonomy.names(g.styleIds) + mergedTag(TagDimension.STYLE)).distinct(),
            materials = mergedTag(TagDimension.MATERIAL),
            occasions = mergedTag(TagDimension.OCCASION),
            description = part.description.ifBlank { g.tags.description.ifBlank { g.notes } },
            favorite = g.favorite,
            cut = mergedTag(TagDimension.FIT) + mergedTag(TagDimension.LENGTH),
        )
    }
}

/** The time of the year Style Me makes looks for, when the user chose it */
enum class SeasonChoice(val season: Season?) {
    SPRING(Season.SPRING), SUMMER(Season.SUMMER), AUTUMN(Season.AUTUMN), WINTER(Season.WINTER), ANY(null);

    companion object {
        fun of(season: Season): SeasonChoice = entries.first { it.season == season }
    }
}

data class AiStylistUiState(
    val wish: String = "",
    /** Null follows the wish, and otherwise the calendar */
    val season: SeasonChoice? = null,
    val generating: Boolean = false,
    val proposals: List<AiOutfitProposal> = emptyList(),
    /** The wish [proposals] were made for */
    val proposalsWish: String = "",
    /** When the list of [proposals] was started, which tells it from others, also after a restart */
    val list: Long = 0,
    val activeIndex: Int = 0,
    /** 每套推荐方案中当前被用户勾选准备带去 AI 试穿的单品 key（[WornGarment.key]） */
    val checkedIdsByProposal: Map<Int, Set<String>> = emptyMap(),
    /** 用户指定「必穿主角」的单品 key（换一批灵感时围绕它搭配） */
    val pinnedIds: Set<String> = emptySet(),
    val error: String? = null,
) {
    /** More looks for the same wish go behind the ones that are there, so none is lost; another wish starts a new list */
    fun withNewLooks(looks: List<AiOutfitProposal>, wish: String, at: Long = 0): AiStylistUiState {
        val before = if (wish == proposalsWish && proposals.size + looks.size <= MAX_LOOKS) proposals else emptyList()
        return copy(
            generating = false,
            proposals = before + looks,
            proposalsWish = wish,
            list = if (before.isEmpty()) at else list,
            activeIndex = before.size,
            checkedIdsByProposal = checkedIdsByProposal.filterKeys { it < before.size } +
                looks.mapIndexed { i, look -> before.size + i to look.garmentIds.toSet() },
            error = null,
        )
    }

    /** What new looks will be for; the wish may name a season, such as "a summer wedding" */
    fun seasonFor(now: Season): SeasonChoice = season ?: Season.named(wish).singleOrNull()?.let(SeasonChoice::of) ?: SeasonChoice.of(now)

    val activeProposal: AiOutfitProposal?
        get() = proposals.getOrNull(activeIndex)

    /** 当前选中方案里被用户勾选的单品 key 列表（保持由内到外的叠穿顺序） */
    val activeCheckedIds: List<String>
        get() {
            val proposal = activeProposal ?: return emptyList()
            val checked = checkedIdsByProposal[activeIndex] ?: proposal.garmentIds.toSet()
            return proposal.garmentIds.filter { it in checked }
        }

    private companion object {
        const val MAX_LOOKS = 30
    }
}

/**
 * 跨「衣柜首页」与「AI 试穿页」共享的 AI 穿搭灵感师状态协调器：
 * 1. 按 [TryOnResolver.resolveParts] 逐件读取用户真实衣橱中的启用可试穿单品（保留多件照片中各单品的独立 [WornGarment.key]）；
 * 2. 调用用户配置的对话模型生成有穿搭理由的完整方案，并记住已经展示过的搭配，不再重复；
 * 3. 支持用户在任意方案内自由勾选/取消单件衣服，再按精确的 [WornGarment] 预填到 AI 试穿模特身上。
 */
@Singleton
class OutfitStylistCoordinator @Inject constructor(
    private val aiService: Lazy<AiService>,
    private val garments: GarmentRepository,
    private val taxonomy: TaxonomyRepository,
    private val history: LookHistory,
    private val ratings: OutfitRatingRepository,
    private val weather: WeatherRepository,
) {
    private val _state = MutableStateFlow(AiStylistUiState())
    val state: StateFlow<AiStylistUiState> = _state.asStateFlow()

    /** 与试穿页严格一致的可试穿单品流（供 AI 灵感搭配卡片展示与 3D 随心翻牌发牌共用） */
    val deckPieces: Flow<List<StylistDeckPiece>> =
        combine(garments.summaries, taxonomy.snapshot) { summaries, snap -> summaries.isEmpty() to snap }
            .mapLatest { (isEmpty, snap) ->
                val list = if (isEmpty) emptyList() else garments.getAll().flatMap { it.toStylistDeckPieces(snap) }
                val validKeys = list.mapTo(mutableSetOf()) { it.key }
                _state.update { s ->
                    val prunedPinned = s.pinnedIds.intersect(validKeys)
                    val prunedChecked = s.checkedIdsByProposal.mapValues { (_, set) -> set.intersect(validKeys) }
                    if (prunedPinned == s.pinnedIds && prunedChecked == s.checkedIdsByProposal) {
                        s
                    } else {
                        s.copy(pinnedIds = prunedPinned, checkedIdsByProposal = prunedChecked)
                    }
                }
                list
            }

    fun setWish(wish: String) {
        _state.update { it.copy(wish = wish.take(120), error = null) }
    }

    fun setSeason(season: SeasonChoice) {
        // What it would be anyway isn't a choice: next month it is another season. With a pinned piece it may not be what it would be.
        _state.update { it.copy(season = season.takeIf { s -> it.pinnedIds.isNotEmpty() || s != it.copy(season = null).seasonFor(weather.today.value.season) }, error = null) }
    }

    fun selectProposal(index: Int) {
        _state.update { s ->
            if (index in s.proposals.indices) s.copy(activeIndex = index) else s
        }
    }

    /** 用户点击某件灵感单品：勾选或取消勾选该单品进入本次 AI 试穿组合 */
    fun toggleChecked(pieceKey: String) {
        _state.update { s ->
            val proposal = s.activeProposal ?: return@update s
            val current = s.checkedIdsByProposal[s.activeIndex] ?: proposal.garmentIds.toSet()
            val next = if (pieceKey in current) current - pieceKey else current + pieceKey
            s.copy(checkedIdsByProposal = s.checkedIdsByProposal + (s.activeIndex to next))
        }
    }

    /** 一键全选当前推荐套系中的所有单品 */
    fun selectAllInActiveProposal() {
        _state.update { s ->
            val proposal = s.activeProposal ?: return@update s
            s.copy(checkedIdsByProposal = s.checkedIdsByProposal + (s.activeIndex to proposal.garmentIds.toSet()))
        }
    }

    /** 用户将某件衣服设为/取消「必穿主角」，让 AI 围绕这件衣服重新搭配 */
    fun togglePinned(pieceKey: String) {
        _state.update { s ->
            val next = if (pieceKey in s.pinnedIds) s.pinnedIds - pieceKey else (s.pinnedIds + pieceKey).take(3).toSet()
            s.copy(pinnedIds = next)
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    /** Shows the looks that were open when the app was closed, unless something else was started already */
    suspend fun restore() {
        fun AiStylistUiState.untouched() = proposals.isEmpty() && !generating && wish.isBlank() && pinnedIds.isEmpty() && season == null
        if (!_state.value.untouched()) return
        val items = garments.getAll().toStylistItems(taxonomy.current()).associateBy { it.id }
        val here = items.keys
        val now = weather.today.value.seasons
        val last = history.lastList().filter { here.containsAll(it.pieces) }
            // Looks from another time of the year are only found under the earlier looks
            .filter { look -> look.season != null || Season.named(look.wish).isNotEmpty() || look.look.garmentIds.mapNotNull(items::get).sharedSeasons().any { it in now } }.ifEmpty { return }
        val newest = last.maxOf { it.at }
        _state.update { now ->
            if (!now.untouched()) now else now.copy(
                wish = last.last().wish,
                season = last.last().season,
                proposals = last.map { it.look },
                proposalsWish = last.last().wish,
                list = last.last().list,
                activeIndex = last.indexOfFirst { it.at == newest },
                pinnedIds = last.last().pinned.filterTo(HashSet()) { it in here },
            )
        }
    }

    /** The round that may still change the state */
    @Volatile private var round: Any? = null

    /**
     * Looks around one piece, in a new list and without the last wish. When the open looks were already made around it
     * they simply stay: asking again would only cost money.
     */
    suspend fun styleAround(pieceKey: String, languageTag: String = "en") {
        restore()
        val now = _state.value
        val madeForIt = now.generating || now.proposals.isNotEmpty() && now.proposals.all { pieceKey in it.garmentIds }
        if (now.pinnedIds == setOf(pieceKey) && madeForIt) return
        _state.value = AiStylistUiState(pinnedIds = setOf(pieceKey))
        // Looks from before are better than none for a piece that was just chosen
        generate(languageTag = languageTag, repeatsAllowed = true)
    }

    /**
     * The season new looks are for. Around a summer blazer looks for the winter make no sense, so then it is the next
     * season the [pinned] pieces are worn in, which also shows on the page.
     */
    private suspend fun timeFor(pinned: List<ClosetStylistItem>): Time {
        val today = weather.current()
        val now = _state.value
        val choice = now.seasonFor(today.season).season
        val time = if (choice == today.season) today.time else Time(setOfNotNull(choice))
        if (now.season != null || Season.named(now.wish).isNotEmpty() || pinned.all { it.suits(time.seasons) }) return time
        val next = today.season.andNext().firstOrNull { s -> pinned.all { it.suits(setOf(s)) } } ?: today.season.andNext().first { s -> pinned.any { !it.suits(time.seasons) && it.suits(setOf(s)) } }
        _state.update { it.copy(season = SeasonChoice.of(next)) }
        return Time(setOf(next))
    }

    suspend fun generate(
        wishOverride: String? = null,
        languageTag: String = "en",
        repeatsAllowed: Boolean = false,
    ) {
        if (_state.value.generating) return
        val mine = Any()
        round = mine
        // What an abandoned round finds is of no use anymore
        fun update(change: (AiStylistUiState) -> AiStylistUiState) {
            if (round === mine) _state.update(change)
        }
        val effectiveWish = (wishOverride ?: _state.value.wish).trim()
        update { it.copy(wish = effectiveWish, generating = true, error = null) }

        try {
            val stylistItems = garments.getAll().toStylistItems(taxonomy.current())

            if (stylistItems.size < 2) {
                update {
                    it.copy(
                        generating = false,
                        error = "EMPTY_WEARABLE",
                    )
                }
                return
            }

            val pinned = stylistItems.filter { it.id in _state.value.pinnedIds }
            val validPinIds = pinned.map { it.id }
            val time = timeFor(pinned)
            val seen = history.seen()
            val proposals = withContext(Dispatchers.IO) {
                aiService.get().recommendOutfits(
                    items = stylistItems,
                    wish = effectiveWish,
                    pinnedIds = validPinIds,
                    languageTag = languageTag,
                    seen = seen,
                    repeatsAllowed = repeatsAllowed,
                    rated = ratings.forStylist(stylistItems),
                    time = time,
                )
            }
            if (round !== mine) return

            if (proposals.isEmpty()) {
                // Nothing new is left: say so, and let the next try start over
                if (seen.isNotEmpty()) history.allowAgain()
                update {
                    it.copy(
                        generating = false,
                        error = if (seen.isEmpty()) "NO_PROPOSALS" else "ALL_SEEN",
                    )
                }
                return
            }

            val at = System.currentTimeMillis()
            update { it.withNewLooks(proposals, effectiveWish, at) }
            val list = _state.value.list
            history.add(proposals.map { EarlierLook(it, effectiveWish, at, list, validPinIds, season = _state.value.season) })
        } catch (ce: CancellationException) {
            update { it.copy(generating = false) }
            throw ce
        } catch (ae: AiException) {
            update { it.copy(generating = false, error = ae.message ?: "Couldn't create outfit ideas") }
        } catch (e: Exception) {
            update { it.copy(generating = false, error = e.message ?: e.javaClass.simpleName) }
        }
    }
}
