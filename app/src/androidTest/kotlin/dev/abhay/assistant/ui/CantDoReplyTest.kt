package dev.abhay.assistant.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.R
import dev.abhay.assistant.engine.Decision
import dev.abhay.assistant.engine.NeedleReply
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * "I can't do that yet." with a way forward (the UI audit, 2026-12-11): other words, or what Ferb
 * can do, which opens the tools.
 */
@RunWith(AndroidJUnit4::class)
@dev.abhay.assistant.InFront
class CantDoReplyTest {
    @get:Rule val compose = createComposeRule()

    private val noTool = AssistantViewModel.Exchange(
        1, "book me a flight to Goa",
        NeedleReply(calls = emptyList(), suppressed = emptyList(), reasoning = "", confidence = 0.2, prefillTps = 0.0, decodeTps = 0.0, error = null),
        Decision.Run, 0.5, null, emptyList(), emptyList(), 100,
    )

    @Test
    fun aRequestNoToolDoesSaysWhatToTryAndOpensTheTools() {
        var opened = 0
        compose.setContent {
            ReplyBubble(noTool, onRun = {}, onSkip = {}, onChoose = { _, _ -> }, onFollowUp = { _, _ -> }, onAdjust = { _, _ -> }, onDetails = {},
                onOpenTools = { opened++ })
        }
        compose.onNodeWithText(str(R.string.assistant_i_can_t_do_that)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.assistant_cant_do_hint)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.assistant_what_i_can_do)).performClick()
        assertThat(opened).isEqualTo(1)
    }
}
