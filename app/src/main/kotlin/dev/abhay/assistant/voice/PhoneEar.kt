package dev.abhay.assistant.voice

import dev.abhay.assistant.engine.SpeechModel
import dev.abhay.assistant.pipeline.AudioStep
import dev.abhay.assistant.pipeline.Fallback
import java.io.File

/** Which model hears a recording on the phone, for each request. */
object PhoneEar {
    data class Pick(val model: SpeechModel, val fallback: Fallback?)

    /**
     * [wanted] is Whistle or Shruti: the audio step, or the phone's hearer standing in for Ferb Link.
     * Shruti needs its file ([shruti], null when it isn't on the phone): without it, Whistle hears and
     * the reply's details say why.
     */
    fun pick(wanted: AudioStep, shruti: File?): Pick = when {
        wanted != AudioStep.Shruti -> Pick(SpeechModel.Whistle, null)
        shruti != null -> Pick(SpeechModel.Shruti(shruti), null)
        else -> Pick(SpeechModel.Whistle, Fallback("Audio", "Whistle", SHRUTI_GONE))
    }

    const val SHRUTI_GONE = "Shruti isn't on this phone"
}
