package io.github.nix18.wardrobe.ui.outfits

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.data.weather.Today
import io.github.nix18.wardrobe.data.weather.WeatherPlace
import io.github.nix18.wardrobe.ui.components.AppDialog
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.AppTextField
import io.github.nix18.wardrobe.ui.theme.extraColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The name of a season, marked when it is the one of [now] */
@Composable
fun seasonLabel(season: Season, now: Season?): String = if (season == now) stringResource(R.string.season_now, season.label) else season.label

/** The weather the outfits of today are chosen for, or a way to say where that is */
@Composable
internal fun WeatherLine(today: Today, onCity: () -> Unit, onRetry: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val uri = LocalUriHandler.current
    val weather = today.weather
    val place = today.place?.name
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (today.loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else AppIcon(R.drawable.ic_cloud, null, tint = MaterialTheme.extraColors.brand, size = 22.dp)
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    place == null -> stringResource(R.string.weather_no_city)
                    weather != null -> stringResource(R.string.weather_now, place, weather.now, weather.low, weather.high)
                    today.loading -> stringResource(R.string.weather_loading, place)
                    else -> stringResource(R.string.weather_failed, place)
                },
                style = if (weather != null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            )
            if (weather != null) {
                Text(
                    listOfNotNull(
                        stringResource(R.string.weather_feels, weather.feels),
                        if (weather.snow) stringResource(R.string.weather_snow) else null,
                        if (weather.rain) stringResource(R.string.weather_rain) else null,
                    ).joinToString(" "),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
                Text(
                    stringResource(R.string.weather_source),
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable { runCatching { uri.openUri(WEATHER_SITE) } }.padding(vertical = 2.dp),
                )
            }
        }
        if (today.failed) TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        else TextButton(onClick = onCity) { Text(stringResource(if (place == null) R.string.weather_set_city else R.string.weather_change)) }
    }
}

/** Finds a city by its name; the position of the phone isn't asked for */
@Composable
internal fun CityDialog(
    current: WeatherPlace?,
    onSearch: suspend (String) -> List<WeatherPlace>,
    onChoose: (WeatherPlace?) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<WeatherPlace>?>(null) }
    val search: () -> Unit = {
        if (name.isNotBlank() && !searching) scope.launch {
            searching = true
            failed = false
            found = null
            try {
                found = onSearch(name)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                searching = false
            }
        }
    }
    AppDialog(onDismissRequest = onDismiss, title = stringResource(R.string.weather_city_title)) {
        CityPicker(current, name, { name = it }, searching, failed, found, search, onChoose = { onChoose(it); onDismiss() })
    }
}

@Composable
internal fun CityPicker(
    current: WeatherPlace?,
    name: String,
    onName: (String) -> Unit,
    searching: Boolean,
    failed: Boolean,
    found: List<WeatherPlace>?,
    onSearch: () -> Unit,
    onChoose: (WeatherPlace?) -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppTextField(
            value = name,
            onValueChange = onName,
            label = { Text(stringResource(R.string.weather_city_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            trailingIcon = {
                if (searching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else IconButton(onClick = onSearch, enabled = name.isNotBlank()) { AppIcon(R.drawable.ic_search, stringResource(R.string.weather_city_search), size = 18.dp) }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (failed) Text(stringResource(R.string.weather_city_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        if (found?.isEmpty() == true) Text(stringResource(R.string.weather_city_none), style = MaterialTheme.typography.bodySmall, color = muted)
        if (!found.isNullOrEmpty()) {
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                found.forEach { place ->
                    Column(Modifier.fillMaxWidth().clickable { onChoose(place) }.heightIn(min = 48.dp).padding(vertical = 6.dp, horizontal = 4.dp), verticalArrangement = Arrangement.Center) {
                        Text(place.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (place.area.isNotBlank()) Text(place.area, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Text(stringResource(R.string.weather_city_privacy), style = MaterialTheme.typography.bodySmall, color = muted)
        if (current != null) TextButton(onClick = { onChoose(null) }) { Text(stringResource(R.string.weather_city_forget)) }
    }
}

private const val WEATHER_SITE = "https://open-meteo.com/"
