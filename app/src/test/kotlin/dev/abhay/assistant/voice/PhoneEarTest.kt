package dev.abhay.assistant.voice

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.engine.SpeechModel
import dev.abhay.assistant.pipeline.AudioStep
import dev.abhay.assistant.pipeline.Fallback
import java.io.File
import org.junit.Test

/** Which model hears a recording on the phone, and what the reply's details say when it isn't the one picked. */
class PhoneEarTest {
    private val file = File("/data/models/shruti.cact")

    @Test
    fun shrutiHearsWhenItsThere() {
        assertThat(PhoneEar.pick(AudioStep.Shruti, file)).isEqualTo(PhoneEar.Pick(SpeechModel.Shruti(file), null))
        assertThat(PhoneEar.pick(AudioStep.Whistle, file)).isEqualTo(PhoneEar.Pick(SpeechModel.Whistle, null))
    }

    @Test
    fun shrutiGoneMeansWhistleAndTheDetailsSaySo() {
        assertThat(PhoneEar.pick(AudioStep.Shruti, null))
            .isEqualTo(PhoneEar.Pick(SpeechModel.Whistle, Fallback("Audio", "Whistle", "Shruti isn't on this phone")))
        assertThat(PhoneEar.pick(AudioStep.Shruti, null).fallback!!.line).isEqualTo("Audio: Whistle instead (Shruti isn't on this phone)")
    }
}
