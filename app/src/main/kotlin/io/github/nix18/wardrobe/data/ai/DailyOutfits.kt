package io.github.nix18.wardrobe.data.ai

import android.util.Log
import io.github.nix18.wardrobe.core.ai.AiOutfitProposal
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRatingRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.tryon.toUserMessage
import io.github.nix18.wardrobe.data.weather.WeatherRepository
import io.github.nix18.wardrobe.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Today's looks as they are saved; [looks] is by [Occasion.key] and belongs to [day] only */
@Serializable
data class SavedDaily(
    val day: String = "",
    /** Versions up to 0.2.133 made [looks] without minding the season */
    val seasonal: Boolean = false,
    val looks: Map<String, List<AiOutfitProposal>> = emptyMap(),
    /** What the user dresses for, on weekdays and in the weekend */
    val weekday: String = Occasion.EVERYDAY.key,
    val weekend: String = Occasion.EVERYDAY.key,
    /** Looks of the last days, so that they don't come back too soon */
    val recent: List<List<String>> = emptyList(),
    val off: Boolean = false,
)

data class DailyState(
    val loading: Boolean = true,
    val occasion: Occasion = Occasion.EVERYDAY,
    val looks: List<AiOutfitProposal> = emptyList(),
    val generating: Boolean = false,
    val error: String? = null,
    val off: Boolean = false,
)

/** A few looks for today, once a day, for what the user usually does on such a day and shaped by the ratings */
@Singleton
class DailyOutfits @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val garments: GarmentRepository,
    private val taxonomy: TaxonomyRepository,
    private val settings: SettingsRepository,
    private val ratings: OutfitRatingRepository,
    private val history: LookHistory,
    private val weather: WeatherRepository,
) {
    internal var today: () -> LocalDate = LocalDate::now

    private data class Run(val busy: Set<Occasion> = emptySet(), val failed: Map<Occasion, String> = emptyMap())

    private val mutex = Mutex()
    private val saved = MutableStateFlow<SavedDaily?>(null)
    private val run = MutableStateFlow(Run())

    /** Day and occasion that were already tried without being asked, so that a failure doesn't cost a request on every visit */
    private val tried = HashSet<Pair<String, Occasion>>()

    val state: StateFlow<DailyState> = combine(saved, run) { s, r ->
        if (s == null) DailyState() else {
            val occasion = s.occasion()
            DailyState(false, occasion, s.looks[occasion.key].orEmpty(), occasion in r.busy, r.failed[occasion], s.off)
        }
    }.stateIn(scope, SharingStarted.Eagerly, DailyState())

    private fun SavedDaily.occasion(): Occasion = (if (isWeekend()) weekend else weekday).let { key -> Occasion.entries.firstOrNull { it.key == key } } ?: Occasion.EVERYDAY

    private fun isWeekend() = today().dayOfWeek.let { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY }

    /** Reads what is saved, throws yesterday's looks away and applies [change] */
    private suspend fun edit(change: (SavedDaily) -> SavedDaily = { it }): SavedDaily = mutex.withLock {
        val before = saved.value ?: settings.dailyOutfits()
        val day = today().toString()
        val next = change(if (before.day == day && before.seasonal) before else before.copy(day = day, looks = emptyMap(), seasonal = true))
        if (next != before) settings.saveDailyOutfits(next)
        next.also { saved.value = it }
    }

    /** Called whenever the looks come into view: makes them the first time on a day */
    fun open(languageTag: String) {
        scope.launch { makeIfMissing(edit(), languageTag) }
    }

    private suspend fun makeIfMissing(now: SavedDaily, languageTag: String) {
        val occasion = now.occasion()
        if (now.off || !now.looks[occasion.key].isNullOrEmpty() || !ai.isConfigured()) return
        val first = mutex.withLock { tried.add(now.day to occasion) }
        if (first) make(occasion, languageTag)
    }

    /** Remembered for all weekdays or for the weekend, depending on what today is */
    fun choose(occasion: Occasion, languageTag: String) {
        scope.launch { makeIfMissing(edit { if (isWeekend()) it.copy(weekend = occasion.key) else it.copy(weekday = occasion.key) }, languageTag) }
    }

    /** Adds other looks behind those that are there */
    fun more(languageTag: String) {
        scope.launch { make(edit().occasion(), languageTag) }
    }

    fun setOff(off: Boolean, languageTag: String) {
        scope.launch { makeIfMissing(edit { it.copy(off = off) }, languageTag) }
    }

    private suspend fun make(occasion: Occasion, languageTag: String) {
        val mine = mutex.withLock {
            (occasion !in run.value.busy).also { free -> if (free) run.update { Run(it.busy + occasion, it.failed - occasion) } }
        }
        if (!mine) return
        try {
            val items = garments.getAll().toStylistItems(taxonomy.current())
            if (items.size < 2) return
            val day = today()
            val before = edit()
            val shown = before.looks.values.flatten().map { it.garmentIds }
            val now = weather.current()
            val looks = ai.recommendOutfits(
                items = items,
                wish = "${occasion.label} (${occasion.meaning}), to wear today. It is ${timeOfYear(day, ZoneId.systemDefault())}",
                languageTag = languageTag,
                seen = (before.recent + shown).distinct(),
                repeatsAllowed = true,
                rated = ratings.forStylist(items),
                count = LOOKS,
                time = now.time,
            )
            if (looks.isEmpty()) error("The AI found no look for today. Try again")
            val at = System.currentTimeMillis()
            history.add(looks.map { EarlierLook(it, occasion.label, at, daily = true) })
            edit {
                // It turned midnight in the meantime: these are not for today anymore
                if (it.day != day.toString()) it else it.copy(
                    looks = it.looks + (occasion.key to it.looks[occasion.key].orEmpty() + looks),
                    recent = (it.recent + looks.map { look -> look.garmentIds }).distinct().takeLast(MAX_RECENT),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "today's looks failed", e)
            run.update { it.copy(failed = it.failed + (occasion to e.toUserMessage())) }
        } finally {
            run.update { it.copy(busy = it.busy - occasion) }
        }
    }

    private companion object {
        const val TAG = "DailyOutfits"
        const val LOOKS = 3
        const val MAX_RECENT = 30
    }
}

/** Season and month where the phone is */
internal fun timeOfYear(date: LocalDate, zone: ZoneId): String = "${Season.on(date, zone).key} (${date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)})"
