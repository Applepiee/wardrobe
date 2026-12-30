package io.github.nix18.wardrobe.data.tryon

import io.github.nix18.wardrobe.core.ai.AiException

/** State of an image being generated */
sealed interface StepState {
    data object Pending : StepState
    data object Running : StepState
    data object Done : StepState
    data class Failed(val message: String) : StepState

    val finished: Boolean get() = this is Done || this is Failed
}

/** Progress of one image task: a try-on, a model or a background */
interface ImageProgress {
    val step: StepState

    val running: Boolean get() = !step.finished
    val error: String? get() = (step as? StepState.Failed)?.message
}

/** The reason of a failure, for the user */
internal fun Throwable.toUserMessage(): String = when (this) {
    is AiException -> userMessage
    is OutOfMemoryError -> "Not enough memory. Close other apps and try again"
    else -> message ?: javaClass.simpleName
}
