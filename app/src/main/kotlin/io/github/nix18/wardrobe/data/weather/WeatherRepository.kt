package io.github.nix18.wardrobe.data.weather

import android.util.Log
import io.github.nix18.wardrobe.core.ai.Time
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.data.AppJson
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.di.ApplicationScope
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** A city the user chose; [area] tells it from others with the same name */
@Serializable
data class WeatherPlace(val name: String, val area: String = "", val latitude: Double, val longitude: Double)

/** The weather of one day, in °C. [feels] is what it feels like on average between 8:00 and 20:00, which decides what to wear. */
@Serializable
data class DayWeather(
    val day: String,
    val at: Long,
    val now: Int,
    val low: Int,
    val high: Int,
    val feels: Int,
    val rain: Boolean = false,
    val snow: Boolean = false,
) {
    val band: Weather get() = Weather.at(feels)
    val wet: Boolean get() = rain || snow
}

@Serializable
data class SavedWeather(val place: WeatherPlace? = null, val last: DayWeather? = null)

/** What to dress for. Without a city or a connection there is no [weather], and the season has to do. */
data class Today(
    val season: Season,
    val place: WeatherPlace? = null,
    val weather: DayWeather? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
) {
    /** The season of the calendar, and the one next to it when the weather says so */
    val seasons: Set<Season> get() = season.wornWhen(weather?.band)

    /** For the stylist */
    val time: Time
        get() = Time(
            seasons,
            weather?.run {
                listOfNotNull(
                    "$low to $high °C today, feels like $feels °C (${band.label.lowercase()})",
                    "snow".takeIf { snow },
                    "rain".takeIf { rain },
                ).joinToString(", ")
            }.orEmpty(),
        )
}

/**
 * The season and the weather of today. The forecast comes from Open-Meteo, which needs no account; it gets the position of
 * the city the user typed in, rounded to about 10 km, and nothing else. The app never asks for the position of the phone.
 */
@Singleton
class WeatherRepository @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    http: OkHttpClient,
    private val settings: SettingsRepository,
) {
    internal var day: () -> LocalDate = LocalDate::now
    internal var clock: () -> Long = System::currentTimeMillis
    internal var forecastUrl: HttpUrl = "https://api.open-meteo.com/v1/forecast".toHttpUrl()
    internal var searchUrl: HttpUrl = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl()

    private val http by lazy { http.newBuilder().callTimeout(10, TimeUnit.SECONDS).build() }
    private val mutex = Mutex()
    private val _today = MutableStateFlow(Today(season()))
    val today: StateFlow<Today> = _today.asStateFlow()

    private fun season() = Season.on(day(), ZoneId.systemDefault())

    /** Called whenever today's weather comes into view */
    fun refresh() {
        scope.launch { current() }
    }

    /** Today as it is known now; asks for the weather when that is still open or a few hours old */
    suspend fun current(): Today = mutex.withLock {
        val saved = settings.weather()
        val date = day().toString()
        val last = saved.last?.takeIf { it.day == date }
        _today.update { Today(season(), saved.place, last, loading = saved.place != null && last == null) }
        val place = saved.place ?: return@withLock _today.value
        if (last != null && clock() - last.at < FRESH_MS) return@withLock _today.value
        try {
            val weather = forecast(place)
            settings.saveWeather(SavedWeather(place, weather))
            _today.update { it.copy(weather = weather, loading = false) }
        } catch (e: CancellationException) {
            _today.update { it.copy(loading = false) }
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "the weather couldn't be read", e)
            // This morning's forecast is better than none
            _today.update { it.copy(loading = false, failed = last == null) }
        }
        _today.value
    }

    /** Null forgets the city */
    suspend fun choose(place: WeatherPlace?) {
        mutex.withLock { settings.saveWeather(SavedWeather(place)) }
        current()
    }

    suspend fun search(name: String): List<WeatherPlace> {
        val text = name.trim().ifEmpty { return emptyList() }
        val url = searchUrl.newBuilder().addQueryParameter("name", text.take(80)).addQueryParameter("count", "8").addQueryParameter("language", "en").addQueryParameter("format", "json").build()
        return AppJson.decodeFromString(Places.serializer(), read(url)).results.map {
            WeatherPlace(it.name, listOfNotNull(it.admin1, it.country).filter { area -> area.isNotBlank() && area != it.name }.joinToString(", "), it.latitude, it.longitude)
        }.distinctBy { it.name to it.area }
    }

    private suspend fun forecast(place: WeatherPlace): DayWeather {
        val url = forecastUrl.newBuilder()
            .addQueryParameter("latitude", place.latitude.rounded()).addQueryParameter("longitude", place.longitude.rounded())
            .addQueryParameter("current", "temperature_2m")
            .addQueryParameter("hourly", "temperature_2m,apparent_temperature,precipitation_probability,precipitation,snowfall")
            .addQueryParameter("timezone", "auto").addQueryParameter("forecast_days", "1").build()
        val answer = AppJson.decodeFromString(Forecast.serializer(), read(url))
        fun List<Double?>.daytime() = filterIndexed { hour, _ -> hour in DAYTIME }.filterNotNull()
        val hours = answer.hourly
        val feels = hours.apparent.daytime().ifEmpty { throw IOException("The forecast is empty") }
        val wet = DAYTIME.any { (hours.chance.getOrNull(it) ?: 0.0) >= 50 && (hours.rain.getOrNull(it) ?: 0.0) >= 0.1 } || hours.rain.daytime().sum() >= 1
        val snow = hours.snow.daytime().sum() > 0
        val all = hours.temperature.filterNotNull().ifEmpty { feels }
        return DayWeather(
            day = day().toString(),
            at = clock(),
            now = (answer.current?.temperature ?: feels.first()).roundToInt(),
            low = all.min().roundToInt(),
            high = all.max().roundToInt(),
            feels = feels.average().roundToInt(),
            rain = wet && !snow,
            snow = snow,
        )
    }

    private suspend fun read(url: HttpUrl): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("The weather service answered with ${response.code}")
            response.body.string()
        }
    }

    private fun Double.rounded() = String.format(Locale.US, "%.1f", this)

    @Serializable
    private data class Places(val results: List<Place> = emptyList())

    @Serializable
    private data class Place(val name: String, val latitude: Double, val longitude: Double, val admin1: String? = null, val country: String? = null)

    @Serializable
    private data class Forecast(val current: Current? = null, val hourly: Hourly)

    @Serializable
    private data class Current(@SerialName("temperature_2m") val temperature: Double? = null)

    @Serializable
    private data class Hourly(
        @SerialName("temperature_2m") val temperature: List<Double?> = emptyList(),
        @SerialName("apparent_temperature") val apparent: List<Double?> = emptyList(),
        @SerialName("precipitation_probability") val chance: List<Double?> = emptyList(),
        @SerialName("precipitation") val rain: List<Double?> = emptyList(),
        @SerialName("snowfall") val snow: List<Double?> = emptyList(),
    )

    private companion object {
        const val TAG = "Weather"
        const val FRESH_MS = 2 * 60 * 60_000L
        val DAYTIME = 8..20
    }
}
