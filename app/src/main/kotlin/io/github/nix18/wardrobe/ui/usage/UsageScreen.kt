package io.github.nix18.wardrobe.ui.usage

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.ai.AiFeature
import io.github.nix18.wardrobe.core.ai.AiPricing
import io.github.nix18.wardrobe.core.ai.image.ImagePreset
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.data.db.AiUsageEntity
import io.github.nix18.wardrobe.data.db.AiUsageTotal
import io.github.nix18.wardrobe.data.settings.AppSettings
import io.github.nix18.wardrobe.ui.components.ActionSheet
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.ConfirmDialog
import io.github.nix18.wardrobe.ui.components.FormBlock
import io.github.nix18.wardrobe.ui.components.FormCard
import io.github.nix18.wardrobe.ui.components.FormDivider
import io.github.nix18.wardrobe.ui.components.FormSwitchRow
import io.github.nix18.wardrobe.ui.components.LoadingBox
import io.github.nix18.wardrobe.ui.components.NoticeCard
import io.github.nix18.wardrobe.ui.components.SegmentedChoice
import io.github.nix18.wardrobe.ui.components.SheetAction
import io.github.nix18.wardrobe.ui.components.SubPageTopBar
import io.github.nix18.wardrobe.ui.components.formatDateTime
import io.github.nix18.wardrobe.ui.components.formatUsd
import io.github.nix18.wardrobe.ui.theme.extraColors
import java.text.NumberFormat

/** What the AI calls cost, per feature, and the choice between cheaper and better image models */
@Composable
fun UsageScreen(onBack: () -> Unit, viewModel: UsageViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    var confirmClear by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { SubPageTopBar(stringResource(R.string.usage_title), onBack) },
    ) { padding ->
        if (state.loading) {
            LoadingBox(Modifier.padding(padding))
        } else {
            UsageContent(
                state = state,
                actions = UsageActions(
                    onPeriod = viewModel::setPeriod,
                    onPreset = viewModel::setPreset,
                    onAutoCatalog = viewModel::setAutoCatalog,
                    onCreateMissing = viewModel::createMissingThumbnails,
                    onSwitchModel = viewModel::useCheaperModel,
                    // Phones without a browser: nothing to open
                    onOpenOpenAi = { runCatching { uriHandler.openUri(OPENAI_USAGE) } },
                    onClear = { confirmClear = true },
                ),
                modifier = Modifier.padding(padding),
            )
        }
    }
    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.usage_clear_title),
            message = stringResource(R.string.usage_clear_message),
            confirmText = stringResource(R.string.action_clear),
            destructive = true,
            onConfirm = viewModel::clear,
            onDismiss = { confirmClear = false },
        )
    }
}

private const val OPENAI_USAGE = "https://platform.openai.com/usage"

/** No-op defaults keep screenshots simple */
internal class UsageActions(
    val onPeriod: (UsagePeriod) -> Unit = {},
    val onPreset: (AiTask, ImagePreset) -> Unit = { _, _ -> },
    val onAutoCatalog: (Boolean) -> Unit = {},
    val onCreateMissing: () -> Unit = {},
    val onSwitchModel: (CheaperModel) -> Unit = {},
    val onOpenOpenAi: () -> Unit = {},
    val onClear: () -> Unit = {},
)

@Composable
internal fun UsageContent(state: UsageUiState, actions: UsageActions, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FormCard {
            FormBlock {
                SegmentedChoiceRow(state.period, actions.onPeriod)
                Spacer(Modifier.height(14.dp))
                Total(state.totals)
            }
            FormDivider()
            if (state.totals.isEmpty()) {
                FormBlock {
                    Text(
                        stringResource(R.string.usage_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            state.totals.forEach { FeatureRow(it) }
        }

        Column(Modifier.padding(horizontal = 24.dp)) {
            Text(
                stringResource(R.string.usage_estimate_note, AiPricing.AS_OF),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = actions.onOpenOpenAi, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.usage_open_openai))
                Spacer(Modifier.width(6.dp))
                AppIcon(R.drawable.ic_open_external, null, size = 16.dp)
            }
        }

        state.cheaper.forEach { tip ->
            NoticeCard(
                text = stringResource(R.string.usage_cheaper_model, tip.provider, tip.from, tip.to),
                icon = R.drawable.ic_sparkle,
                onCanvas = true,
                modifier = Modifier.padding(horizontal = 12.dp),
                action = { TextButton(onClick = { actions.onSwitchModel(tip) }) { Text(stringResource(R.string.usage_switch)) } },
            )
        }

        if (state.images.isNotEmpty()) {
            FormCard(title = stringResource(R.string.usage_section_images), footer = stringResource(R.string.usage_images_note)) {
                AppSettings.PRESET_TASKS.forEach { task -> state.images[task]?.let { PresetRow(task, it, actions.onPreset) } }
            }
            ThumbnailCard(state, actions)
        }

        if (state.recent.isNotEmpty()) {
            FormCard(title = stringResource(R.string.usage_section_recent)) { state.recent.forEach { RecentRow(it) } }
            TextButton(onClick = actions.onClear, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.usage_clear))
            }
        }
    }
}

@Composable
private fun SegmentedChoiceRow(period: UsagePeriod, onPeriod: (UsagePeriod) -> Unit) =
    SegmentedChoice(UsagePeriod.entries, period, { stringResource(it.label) }, onPeriod, Modifier.fillMaxWidth())

@Composable
private fun Total(totals: List<AiUsageTotal>) {
    val unpriced = totals.sumOf { it.unpriced }
    Text(
        formatUsd(totals.sumOf { it.cost }),
        fontSize = 34.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.extraColors.brand,
    )
    Text(
        stringResource(R.string.usage_total_line, totals.sumOf { it.calls }, totals.sumOf { it.images }),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (unpriced > 0) {
        Text(
            stringResource(R.string.usage_unpriced, unpriced),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FeatureRow(total: AiUsageTotal) {
    val priced = total.calls - total.unpriced
    UsageRow(
        title = stringResource(featureLabel(total.feature)),
        detail = listOfNotNull(
            if (total.images > 0) stringResource(R.string.usage_images, total.images) else stringResource(R.string.usage_requests, total.calls),
            total.tokens.takeIf { it > 0 }?.let { stringResource(R.string.usage_tokens, NumberFormat.getIntegerInstance().format(it)) },
            if (priced > 1) stringResource(R.string.usage_average, formatUsd(total.cost / priced)) else null,
        ).joinToString(" · "),
        cost = total.cost.takeIf { priced > 0 },
    )
}

@Composable
private fun RecentRow(call: AiUsageEntity) {
    val time = formatDateTime(call.at)
    val tokens = (call.inputTokens ?: 0) + (call.outputTokens ?: 0)
    UsageRow(
        title = stringResource(featureLabel(call.feature)),
        detail = listOfNotNull(
            time,
            call.model,
            tokens.takeIf { it > 0 }?.let { stringResource(R.string.usage_tokens, NumberFormat.getIntegerInstance().format(it)) },
        ).joinToString(" · "),
        cost = call.cost,
    )
}

@Composable
private fun UsageRow(title: String, detail: String, cost: Double?) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(cost?.let(::formatUsd) ?: "—", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        }
        FormDivider()
    }
}

@Composable
private fun PresetRow(task: AiTask, images: ImageCosts, onPreset: (AiTask, ImagePreset) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    val cost = images.cost[images.selected]
    ActionRow(
        title = stringResource(taskLabel(task)),
        detail = cost?.let { stringResource(R.string.usage_per_image, formatUsd(it)) },
        value = if (images.selectable) stringResource(presetLabel(images.selected)) else images.serviceModel,
        onClick = if (images.selectable) ({ choosing = true }) else null,
    )
    if (choosing) {
        ActionSheet(
            onDismissRequest = { choosing = false },
            title = stringResource(taskLabel(task)),
            actions = ImagePreset.entries.map { preset ->
                SheetAction(
                    label = stringResource(presetLabel(preset)) + if (preset == ImagePreset.recommended(task)) " " + stringResource(R.string.usage_recommended) else "",
                    onClick = { onPreset(task, preset) },
                    description = listOfNotNull(
                        images.cost[preset]?.let { stringResource(R.string.usage_per_image, formatUsd(it)) },
                        preset.model ?: images.serviceModel,
                    ).joinToString(" · "),
                    selected = preset == images.selected,
                )
            },
        )
    }
}

@Composable
private fun ThumbnailCard(state: UsageUiState, actions: UsageActions) {
    FormCard(title = stringResource(R.string.usage_section_thumbnails), footer = stringResource(R.string.usage_thumbnails_note)) {
        FormSwitchRow(
            label = stringResource(R.string.usage_auto_thumbnails),
            description = stringResource(R.string.usage_auto_thumbnails_desc),
            checked = state.autoCatalog,
            onCheckedChange = actions.onAutoCatalog,
        )
        if (state.missingThumbnails > 0) {
            val each = state.images[AiTask.CATALOG]?.let { it.cost[it.selected] }
            ActionRow(
                title = stringResource(R.string.usage_create_missing, state.missingThumbnails),
                detail = each?.let { stringResource(R.string.usage_missing_cost, formatUsd(it * state.missingThumbnails)) },
                onClick = actions.onCreateMissing,
            )
        }
    }
}

/** Like [UsageRow], for a choice or an action; the labels are too long for the narrow label column of a form row */
@Composable
private fun ActionRow(title: String, detail: String?, value: String? = null, onClick: (() -> Unit)?) {
    Column(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (value != null) {
                Spacer(Modifier.width(12.dp))
                Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.extraColors.brand, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
            }
            if (onClick != null) {
                Spacer(Modifier.width(4.dp))
                AppIcon(R.drawable.ic_chevron_right, null, tint = MaterialTheme.colorScheme.outline, size = 18.dp)
            }
        }
        FormDivider()
    }
}

@StringRes
private fun taskLabel(task: AiTask): Int = when (task) {
    AiTask.CATALOG -> R.string.usage_task_thumbnails
    AiTask.TRY_ON -> R.string.usage_task_tryon
    else -> R.string.usage_task_models
}

@StringRes
private fun presetLabel(preset: ImagePreset): Int = when (preset) {
    ImagePreset.FAST -> R.string.usage_preset_fast
    ImagePreset.BALANCED -> R.string.usage_preset_balanced
    ImagePreset.BEST -> R.string.usage_preset_best
    ImagePreset.SERVICE -> R.string.usage_preset_service
}

@StringRes
private fun featureLabel(name: String): Int = when (AiFeature.entries.firstOrNull { it.name == name }) {
    AiFeature.TAGGING -> R.string.usage_feature_tagging
    AiFeature.THUMBNAIL -> R.string.usage_feature_thumbnail
    AiFeature.TRY_ON -> R.string.usage_feature_tryon
    AiFeature.SHOPPING -> R.string.usage_feature_shopping
    AiFeature.OUTFIT_IDEAS -> R.string.usage_feature_outfits
    AiFeature.MODEL -> R.string.usage_feature_model
    AiFeature.BACKGROUND -> R.string.usage_feature_background
    AiFeature.SEARCH -> R.string.usage_feature_search
    AiFeature.DUPLICATE_CHECK -> R.string.usage_feature_duplicates
    AiFeature.TRANSLATION -> R.string.usage_feature_translation
    AiFeature.EMBEDDING -> R.string.usage_feature_embedding
    AiFeature.TEST -> R.string.usage_feature_test
    null -> R.string.usage_feature_other
}
