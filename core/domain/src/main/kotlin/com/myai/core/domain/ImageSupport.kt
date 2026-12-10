package com.myai.core.domain

import com.myai.core.model.ModelInfo
import com.myai.core.model.ModelSource

/** Whether a model can be asked about an image, and if not, why (the text is shown to the user as is). */
sealed interface ImageSupport {
    data object Ready : ImageSupport
    data class Unavailable(val reason: String) : ImageSupport
}

/**
 * Images are only ever sent to an on-device vision-language model that has its projector (mmproj) file.
 * Anything else is explained to the user; an image is never silently dropped or "analysed" by a text-only model.
 */
fun imageSupportOf(model: ModelInfo?): ImageSupport = when {
    model == null -> ImageSupport.Unavailable(
        "Choose a model first. Image questions need an on-device vision-language model with its mmproj file.",
    )
    model.source == ModelSource.REMOTE -> ImageSupport.Unavailable(
        "Online models cannot receive images in this version. Choose an on-device vision model " +
            "(a vision-language .gguf plus its matching mmproj .gguf).",
    )
    !model.supportsImages -> ImageSupport.Unavailable(
        "\"${model.displayName}\" cannot look at images because it has no vision file (mmproj). " +
            "Open Models and add the matching mmproj .gguf, or choose a vision-language model.",
    )
    else -> ImageSupport.Ready
}

/** Text used when the user sends images without typing a question. */
const val DEFAULT_IMAGE_QUESTION = "Describe this image."
