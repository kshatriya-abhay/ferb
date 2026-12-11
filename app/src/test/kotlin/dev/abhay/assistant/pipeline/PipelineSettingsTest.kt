package dev.abhay.assistant.pipeline

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.testing.FakeApp
import org.junit.Test

/** [PipelineSettings]: the saved choice, and what the phone can use as Gemini Nano and Ferb Link report it. */
class PipelineSettingsTest {
    private fun settings() = PipelineSettings(FakeApp.allocate(FakeApp.PrefsContext::class.java))

    @Test
    fun geminiNanosAnswerLeavesFerbLinksStateAsLastRead() {
        // Review P2-13: geminiChecked read Ferb Link again itself, on the main thread; its caller reads it now.
        val s = settings()
        s.linkChanged(PipelineSettings.LinkState(installed = true, ready = true, audio = true))
        s.geminiChecked(speech = true, rewrite = false)
        val can = s.abilities.value
        assertThat(listOf(can.link, can.linkAudio, can.linkApp, can.geminiSpeech, can.geminiRewrite)).containsExactly(true, true, true, true, false).inOrder()
    }

    @Test
    fun aStepChangedWhileGeminiNanoDownloadsPinsOnlyThatStep() {
        // Review P2-14: setStep saved all three steps as resolved then, so Whistle (a fallback while
        // Gemini Nano downloaded) became a choice, and Ferb never switched when the download ended.
        val s = settings()
        s.setModel(ModelChoice.Gemini)
        s.geminiChecked(speech = false, rewrite = false)
        s.setTools(ToolStep.Link)
        s.geminiChecked(speech = true, rewrite = true)
        assertThat(s.pipeline.value).isEqualTo(Pipeline(AudioStep.Gemini, RewriteStep.Gemini, ToolStep.Link))
    }

    @Test
    fun aStepChangedAfterAFixedModelKeepsThatModelsOtherSteps() {
        val s = settings()
        s.setModel(ModelChoice.Whistle)
        s.setTools(ToolStep.Link)
        s.geminiChecked(speech = true, rewrite = true)
        assertThat(s.pipeline.value).isEqualTo(Pipeline(AudioStep.Whistle, RewriteStep.Off, ToolStep.Link))
    }

    @Test
    fun pickingShrutiMakesItThePhonesHearerUntilWhistleIsPicked() {
        val context = FakeApp.allocate(FakeApp.PrefsContext::class.java)
        val s = PipelineSettings(context)
        s.shrutiChecked(installed = true)
        s.setAudio(AudioStep.Shruti)
        assertThat(s.pipeline.value.audio).isEqualTo(AudioStep.Shruti)
        assertThat(s.abilities.value.phoneEar).isEqualTo(AudioStep.Shruti)
        // Then Gemini Nano, still downloading: Shruti hears meanwhile.
        s.setModel(ModelChoice.Gemini)
        s.geminiChecked(speech = false, rewrite = false)
        assertThat(s.pipeline.value.audio).isEqualTo(AudioStep.Shruti)
        // Whistle picked again: it's the phone's hearer again.
        s.setAudio(AudioStep.Whistle)
        assertThat(s.abilities.value.phoneEar).isEqualTo(AudioStep.Whistle)
        // Kept across a restart.
        s.setAudio(AudioStep.Shruti)
        val again = PipelineSettings(context)
        again.shrutiChecked(installed = true)
        assertThat(again.abilities.value.phoneEar).isEqualTo(AudioStep.Shruti)
    }

    @Test
    fun shrutiGoneKeepsTheChoiceButNotTheStandIn() {
        val s = settings()
        s.shrutiChecked(installed = true)
        s.setAudio(AudioStep.Shruti)
        s.shrutiChecked(installed = false)
        // The choice stays (each request then says Whistle heard instead), but Whistle stands in elsewhere.
        assertThat(s.pipeline.value.audio).isEqualTo(AudioStep.Shruti)
        assertThat(s.abilities.value.phoneEar).isEqualTo(AudioStep.Whistle)
    }
}
