package dev.abhay.assistant.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.pipeline.Abilities
import dev.abhay.assistant.pipeline.ModelChoice
import dev.abhay.assistant.voice.GeminiSetup
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The model choice's rows (Compose, on the phone): in Settings, Advanced is the last radio row,
 * naming the steps in use, selected when they're the user's own, and it opens its page without
 * changing the choice; setup has no Advanced row.
 */
@RunWith(AndroidJUnit4::class)
@dev.abhay.assistant.InFront
class ModelOptionsTest {
    @get:Rule val compose = createComposeRule()
    private var picked: ModelChoice? = null
    private var opened = 0

    private fun show(selected: ModelChoice?, advanced: Boolean = true, brief: Boolean = false) = compose.setContent {
        ModelOptions(selected, Abilities(), { picked = it }, GeminiSetup(), {}, {}, null,
            advanced = if (advanced) AdvancedRow(STEPS) { opened++ } else null, brief = brief)
    }

    private val STEPS = "Whistle + Gemini Nano + Jev"

    private val opensAPage = SemanticsMatcher("its click opens a page") {
        it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == str(OPEN)
    }

    @Test
    fun ownStepsSelectAdvancedAndItOpensItsPage() {
        show(selected = null)
        compose.onNode(hasText(str(ADVANCED))).assertIsSelected().assert(opensAPage)
        compose.onNodeWithText(STEPS).assertExists()
        compose.onNode(hasText(ModelChoice.Whistle.title)).assertIsNotSelected()
        compose.onNode(hasText(str(ADVANCED))).performClick()
        assertThat(opened).isEqualTo(1)
        assertThat(picked).isNull()
        // A built-in choice still goes back from the user's own steps.
        compose.onNode(hasText(ModelChoice.Whistle.title)).performClick()
        assertThat(picked).isEqualTo(ModelChoice.Whistle)
    }

    @Test
    fun aBuiltInChoiceLeavesAdvancedUnselected() {
        show(selected = ModelChoice.Whistle)
        compose.onNode(hasText(ModelChoice.Whistle.title)).assertIsSelected()
        compose.onNode(hasText(str(ADVANCED))).assertIsNotSelected().assert(opensAPage)
        // What Advanced would start from: the steps in use.
        compose.onNodeWithText(STEPS).assertExists()
    }

    @Test
    fun setupHasNoAdvancedRow() {
        show(selected = ModelChoice.Whistle, advanced = false, brief = true)
        compose.onNode(hasText(str(ADVANCED))).assertDoesNotExist()
    }
}
