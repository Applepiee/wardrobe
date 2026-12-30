package io.github.nix18.wardrobe.ui.tasks

import io.github.nix18.wardrobe.data.tryon.StepState
import io.github.nix18.wardrobe.data.catalog.CatalogGenerator
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.nix18.wardrobe.core.model.AnalysisStatus
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.BodyProfileRepository
import io.github.nix18.wardrobe.data.tasks.AnalysisTask
import io.github.nix18.wardrobe.data.tasks.AnalysisTaskRepository
import io.github.nix18.wardrobe.data.tasks.ImageTaskRunner
import io.github.nix18.wardrobe.data.background.BackgroundGenerator
import io.github.nix18.wardrobe.data.tryon.ModelImageGenerator
import io.github.nix18.wardrobe.data.tryon.TryOnGenerator
import io.github.nix18.wardrobe.data.tryon.ImageProgress
import io.github.nix18.wardrobe.ui.navigation.TaskCenterRoute
import io.github.nix18.wardrobe.work.WorkScheduler
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 生图任务的一项（试穿或模特形象） */
data class ImageTaskItem(
    val key: String,
    val kind: Kind,
    val title: String,
    val thumbPath: String?,
    val progress: ImageProgress,
    val state: State,
    /** 排队位置（1 起） */
    val position: Int?,
    /** The item of a thumbnail */
    val garmentId: String?,
    val modelId: String,
) {
    enum class Kind { TRY_ON, MODEL, BACKGROUND, THUMBNAIL }
    enum class State { RUNNING, QUEUED, FAILED }
}

data class TaskCenterUiState(
    val loading: Boolean = true,
    val analysis: List<AnalysisTask> = emptyList(),
    val images: List<ImageTaskItem> = emptyList(),
    /** 有可用于识图的 AI 服务 */
    val aiConfigured: Boolean = true,
    /** 后台识别在运行或等待运行 */
    val analysisWorking: Boolean = true,
) {
    val analysisFailed: Int get() = analysis.count { it.status == AnalysisStatus.FAILED }
    val analysisQueued: Int get() = analysis.count { it.status == AnalysisStatus.PENDING }
    val imagesFailed: Int get() = images.count { it.state == ImageTaskItem.State.FAILED }
    val imagesQueued: Int get() = images.count { it.state == ImageTaskItem.State.QUEUED }

    /** 有排队的衣物但后台识别没有运行（上次因 AI 服务错误停止等），需要手动开始 */
    val analysisStalled: Boolean get() = aiConfigured && !analysisWorking && analysisQueued > 0
}

/**
 * 后台任务：识图打标与生图（试穿、模特形象）分开查看，可以重试失败的任务、取消排队中或进行中的任务。
 * 成功完成的任务不保留记录。
 */
@HiltViewModel
class TaskCenterViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val analysisTasks: AnalysisTaskRepository,
    private val tryOn: TryOnGenerator,
    private val models: ModelImageGenerator,
    private val backgrounds: BackgroundGenerator,
    private val catalog: CatalogGenerator,
    private val runner: ImageTaskRunner,
    private val scheduler: WorkScheduler,
    bodies: BodyProfileRepository,
    providers: AiProviderRepository,
) : ViewModel() {

    /** 当前标签页（屏幕旋转等重建后保持） */
    val tab: StateFlow<Int> = savedStateHandle.getStateFlow(KEY_TAB, savedStateHandle.toRoute<TaskCenterRoute>().tab)

    private val imageTasks = combine(tryOn.jobs, models.jobs, runner.waiting, bodies.profiles, combine(backgrounds.jobs, catalog.jobs, ::Pair)) { tryOnJobs, modelJobs, waiting, profiles, (backgroundJobs, thumbnails) ->
        val byId = profiles.associateBy { it.id }
        fun state(queued: Boolean, progress: ImageProgress) = when {
            queued && progress.error == null -> ImageTaskItem.State.QUEUED
            progress.running -> ImageTaskItem.State.RUNNING
            else -> ImageTaskItem.State.FAILED
        }
        fun position(id: String) = waiting.indexOf(id).takeIf { it >= 0 }?.plus(1)
        val items = tryOnJobs.map { job ->
            val profile = byId[job.modelId]
            ImageTaskItem(
                key = job.id,
                kind = ImageTaskItem.Kind.TRY_ON,
                title = job.title.ifBlank { profile?.name.orEmpty() },
                thumbPath = profile?.frontImage,
                progress = job,
                state = state(job.queued, job),
                position = position(job.id),
                garmentId = null,
                modelId = job.modelId,
            )
        } + modelJobs.values.map { job ->
            val profile = byId[job.modelId]
            ImageTaskItem(
                key = job.id,
                kind = ImageTaskItem.Kind.MODEL,
                title = profile?.name.orEmpty(),
                thumbPath = profile?.frontImage ?: profile?.sourceImage,
                progress = job,
                state = state(job.queued, job),
                position = position(job.id),
                garmentId = null,
                modelId = job.modelId,
            )
        }
        val backgroundItems = backgroundJobs.map { job ->
            ImageTaskItem(job.id, ImageTaskItem.Kind.BACKGROUND, job.name, job.sourceImage, job,
                state(job.queued, job), position(job.id), null, "")
        }
        val thumbnailItems = thumbnails.values.map { job ->
            ImageTaskItem(job.garmentId, ImageTaskItem.Kind.THUMBNAIL, job.name, job.photo, job,
                state(job.step == StepState.Pending, job), null, job.garmentId, "")
        }
        // 进行中 → 排队中（按位置）→ 失败
        (items + backgroundItems + thumbnailItems).sortedWith(compareBy({ it.state.ordinal }, { it.position ?: Int.MAX_VALUE }))
    }

    val state: StateFlow<TaskCenterUiState> = combine(
        analysisTasks.tasks,
        imageTasks,
        providers.providers,
        scheduler.observeAnalysisActive(),
    ) { analysis, images, providerList, working ->
        // 识别中 → 排队中 → 失败
        val ordered = analysis.sortedWith(
            compareBy<AnalysisTask>({
                when (it.status) {
                    AnalysisStatus.RUNNING -> 0
                    AnalysisStatus.PENDING -> 1
                    else -> 2
                }
            }, { it.position ?: Int.MAX_VALUE }),
        )
        TaskCenterUiState(
            loading = false,
            analysis = ordered,
            images = images,
            aiConfigured = providerList.any { !it.apiFormat.generatesImages },
            analysisWorking = working,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaskCenterUiState())

    fun selectTab(index: Int) {
        savedStateHandle[KEY_TAB] = index
    }

    // ------------------------------------------------------------ 识图打标

    fun retryAnalysis(garmentId: String) = launchThenAnalyze { analysisTasks.retry(garmentId) }

    fun retryAllAnalysis() = launchThenAnalyze { analysisTasks.retryAllFailed() > 0 }

    /** 重新启动后台识别（之前因错误停止时） */
    fun resumeAnalysis() = scheduler.enqueuePendingAnalysis()

    fun cancelAnalysis(garmentId: String) {
        viewModelScope.launch { analysisTasks.cancel(garmentId) }
    }

    fun cancelAllQueuedAnalysis() {
        viewModelScope.launch { analysisTasks.cancelAllQueued() }
    }

    fun dismissAnalysis(garmentId: String) {
        viewModelScope.launch { analysisTasks.dismiss(garmentId) }
    }

    fun dismissAllFailedAnalysis() {
        viewModelScope.launch { analysisTasks.dismissAllFailed() }
    }

    private fun launchThenAnalyze(block: suspend () -> Boolean) {
        viewModelScope.launch { if (block()) scheduler.enqueuePendingAnalysis() }
    }

    // ------------------------------------------------------------ 生图

    fun cancelImage(item: ImageTaskItem) = when (item.kind) {
        ImageTaskItem.Kind.TRY_ON -> tryOn.cancel(item.key)
        ImageTaskItem.Kind.MODEL -> models.cancel(item.modelId)
        ImageTaskItem.Kind.BACKGROUND -> backgrounds.cancel(item.key)
        ImageTaskItem.Kind.THUMBNAIL -> catalog.cancel(item.key)
    }

    fun retryImage(item: ImageTaskItem) {
        when (item.kind) {
            ImageTaskItem.Kind.TRY_ON -> tryOn.retry(item.key)
            ImageTaskItem.Kind.MODEL -> models.retryFailed(item.modelId)
            ImageTaskItem.Kind.BACKGROUND -> backgrounds.retry(item.key)
            ImageTaskItem.Kind.THUMBNAIL -> catalog.generate(item.key)
        }
    }

    fun dismissImage(item: ImageTaskItem) = when (item.kind) {
        ImageTaskItem.Kind.TRY_ON -> tryOn.dismiss(item.key)
        ImageTaskItem.Kind.MODEL -> models.dismiss(item.modelId)
        ImageTaskItem.Kind.BACKGROUND -> backgrounds.dismiss(item.key)
        ImageTaskItem.Kind.THUMBNAIL -> catalog.cancel(item.key)
    }

    fun cancelAllQueuedImages() {
        state.value.images.filter { it.state == ImageTaskItem.State.QUEUED }.forEach(::cancelImage)
    }

    fun retryAllFailedImages() {
        state.value.images.filter { it.state == ImageTaskItem.State.FAILED }.forEach(::retryImage)
    }

    fun dismissAllFailedImages() {
        state.value.images.filter { it.state == ImageTaskItem.State.FAILED }.forEach(::dismissImage)
    }

    private companion object {
        const val KEY_TAB = "selectedTab"
    }
}
