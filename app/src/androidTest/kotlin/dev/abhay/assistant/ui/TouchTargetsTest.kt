package dev.abhay.assistant.ui

import android.content.Intent
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsToggleable
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.chat.Keep
import dev.abhay.assistant.pipeline.Abilities
import dev.abhay.assistant.pipeline.ModelChoice
import dev.abhay.assistant.tools.Flashlight
import dev.abhay.assistant.tools.Line
import dev.abhay.assistant.tools.ToolConfig
import dev.abhay.assistant.voice.GeminiSetup
import dev.abhay.assistant.voice.Part
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The UI polish audit (2026-12-11), on the emulator: names TalkBack reads, targets of at least
 * 48 dp, and labels that fit at the largest font.
 */
@RunWith(AndroidJUnit4::class)
@dev.abhay.assistant.InFront
class TouchTargetsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aToolsSwitchIsNamedForTalkBack() {
        // #2: the split row's switch read "Switch, on", with no tool's name.
        compose.setContent {
            ToolRow(Flashlight, ToolConfig.defaults(Flashlight), blocked = null, shapes = ListItemDefaults.segmentedShapes(0, 1), onOpen = {}, onToggle = {})
        }
        compose.onNodeWithContentDescription(Flashlight.title).assertIsToggleable().assertIsOn()
    }

    @Test
    fun aRepliesTappableLinesAreAtLeast48dpTall() {
        // #4: a day's events were 32 dp rows, each opening its event.
        compose.setContent { ResultLines(listOf(Line("08:00", "Gym", open = { Intent() }), Line("09:00", "Standup", open = { Intent() }))) }
        for (text in listOf("Gym", "Standup")) {
            val row = compose.onNode(hasClickAction() and hasText(text)).getBoundsInRoot()
            assertThat((row.bottom - row.top).value).isAtLeast(48f)
        }
    }

    @Test
    fun chatHistorysChoicesAreAtLeast48dpTall() {
        // #5: the dialog's options were 40 dp.
        compose.setContent { KeepOption(Keep.Day, selected = false, onClick = {}) }
        val row = compose.onNode(hasClickAction() and hasText(str(dev.abhay.assistant.R.string.settings_keep_day))).getBoundsInRoot()
        assertThat((row.bottom - row.top).value).isAtLeast(48f)
    }

    @Test
    fun setupsButtonsKeepTheirLabelsAtTheLargestFont() {
        // #1: at 200% the fixed 56 dp buttons cut "Next" off at the bottom.
        val gemini = Abilities(geminiSpeech = true, geminiRewrite = true)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                OnboardingFlow(ModelChoice.default(gemini), gemini, GeminiSetup(Part.Ready, Part.Ready), assistantHeld = true,
                    onModel = {}, onSetUpGemini = {}, onOpenAssistantSettings = {}, onDone = {})
            }
        }
        compose.onNodeWithText(str(PageText.START)).performClick()
        val label = compose.onNodeWithText(str(PageText.NEXT), useUnmergedTree = true).getBoundsInRoot()
        val button = compose.onNode(hasClickAction() and hasText(str(PageText.NEXT))).getBoundsInRoot()
        // Squeezed into a fixed height, the label keeps its bounds inside the button but loses its
        // height (24 dp). titleMedium's 24 sp line is about 42 dp at 200% (Android scales large
        // text non-linearly).
        assertThat((label.bottom - label.top).value).isAtLeast(40f)
        assertThat(label.bottom.value).isAtMost(button.bottom.value + 0.5f)
        assertThat(label.top.value).isAtLeast(button.top.value - 0.5f)
    }

}
