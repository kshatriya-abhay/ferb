package dev.abhay.assistant.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The chat's subtitle says where Ferb runs in full, never cut: "On this phone · offline" where it
 * fits, else "Offline" (follow-up to the UI audit, 2026-12-11: at 200% font it read "On this phone · offl…").
 */
@RunWith(AndroidJUnit4::class)
@dev.abhay.assistant.InFront
class SubtitleTest {
    @get:Rule val compose = createComposeRule()

    private fun show(width: Int, fontScale: Float) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            Box(Modifier.width(width.dp)) { Subtitle(Where.offline) }
        }
    }

    private fun overflows(text: String): Boolean {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return layouts.single().hasVisualOverflow
    }

    @Test
    fun wideEnoughItSaysItAll() {
        show(width = 360, fontScale = 1f)
        assertThat(overflows(Where.offline.full)).isFalse()
    }

    @Test
    fun tooNarrowAtTheLargestFontItSaysTheShortFormWhole() {
        // The title column beside the chat's three actions, at 200%.
        show(width = 150, fontScale = 2f)
        compose.onNodeWithText(Where.offline.full).assertDoesNotExist()
        assertThat(overflows(Where.offline.short)).isFalse()
    }
}
