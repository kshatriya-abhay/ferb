package dev.abhay.assistant.voice

import kotlin.math.roundToLong

/**
 * Getting an optional model onto the phone, as Settings → Audio processing shows it: Ferb has no
 * internet, so the user downloads the file in the browser (or anywhere), picks it, and Ferb copies
 * it in ([ModelStore]), then offers to delete the download.
 */
sealed interface ModelGet {
    /** The first page: download it, or pick a file already downloaded. */
    data object Start : ModelGet

    /** Copying a picked file: [copied] bytes of [total] (null when the file's provider didn't say). */
    data class Copying(val copied: Long, val total: Long?) : ModelGet {
        val fraction: Float? get() = total?.let { copied.toFloat() / it }
        fun line(model: OptionalModel) = "Copying ${model.title}… ${mb(copied)}${total?.let { " of ${mb(it)}" } ?: ""} MB"
    }

    /** The picked file wasn't taken, and why. */
    data class Refused(val message: String) : ModelGet

    /** Copied in. [canDelete]: the download can be deleted from here; [deleted]: it was (null: not asked yet). */
    data class Ready(val canDelete: Boolean, val deleted: Boolean? = null) : ModelGet

    companion object {
        fun after(model: OptionalModel, result: ModelStore.Import, canDelete: Boolean): ModelGet = when (result) {
            is ModelStore.Import.Done -> Ready(canDelete)
            ModelStore.Import.WrongFile -> Refused("This isn't ${model.title}'s file. Pick ${model.file} (${size(model)}).")
            ModelStore.Import.CutShort -> Refused("This download isn't finished, or was cut short. Download it again.")
            ModelStore.Import.Damaged -> Refused("This file doesn't match ${model.title} ${model.latest.name}: it may be damaged. Download it again.")
            is ModelStore.Import.Failed -> Refused("Couldn't copy it: ${result.message}")
        }

        private fun mb(bytes: Long) = (bytes / 1_000_000.0).roundToLong()
        fun size(model: OptionalModel) = "${mb(model.latest.size)} MB"

        const val START = "Shruti hears English and Hindi on this phone. Ferb has no internet, so download its file in your " +
            "browser, then pick it here. Ferb checks it and keeps its own copy."
        const val CREDIT = "Shruti by Udgam Labs, Apache-2.0"
        const val YOURSELF = "Or download it yourself:"
        const val READY = "Shruti is ready, and now hears you."
        const val DELETE_ASK = "Delete the downloaded copy? Ferb has its own."
        const val DELETE_YOURSELF = "You can delete the downloaded shruti.cact now: Ferb has its own copy."
        const val DELETED = "The downloaded copy is deleted."
        const val NOT_DELETED = "Couldn't delete it: you can delete shruti.cact from Downloads."
        const val NO_BROWSER = "No browser to open it: copy the link instead."
        const val REWRITE_NOTE = "Hindi needs a prompt rewrite: Needle 3 picks the action in English."
    }
}
