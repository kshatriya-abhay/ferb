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
    fun aSavedShrutiChoiceReadsAsWhistle() {
        // Shruti was removed in 0.3-beta.2 (the user's decision): a phone that picked it under
        // Advanced keeps its own steps, with Whistle hearing.
        val context = FakeApp.allocate(FakeApp.PrefsContext::class.java)
        PipelineSettings(context).setAudio(AudioStep.Whistle)
        context.getSharedPreferences("pipeline", android.content.Context.MODE_PRIVATE).edit().putString("audio", "shruti").putString("phone_ear", "shruti").apply()
        val again = PipelineSettings(context)
        assertThat(again.saved.value.audio).isEqualTo(AudioStep.Whistle)
        assertThat(again.saved.value.custom).isTrue()
        assertThat(again.pipeline.value.audio).isEqualTo(AudioStep.Whistle)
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
}
