package dev.abhay.assistant.ui

import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.material3.Scaffold
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Reminders tab's "New reminder" button, as TalkBack and uiautomator see it: Android's
 * accessibility tree, not Compose's own semantics. In 0.2 its label was drawn but missing from
 * that tree (an empty node in uiautomator's dump), so a screen reader read an unnamed button.
 */
@RunWith(AndroidJUnit4::class)
@dev.abhay.assistant.InFront
class NewReminderButtonTest {
    @get:Rule val compose = createComposeRule()

    private fun clickableNamed(label: String, expanded: Boolean): Boolean {
        compose.setContent { Scaffold(floatingActionButton = { NewReminderButton(expanded = expanded, onClick = {}) }) { } }
        compose.waitForIdle()
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        // The window's tree arrives a moment after Compose is idle.
        var root = ui.rootInActiveWindow
        repeat(50) { if (root == null) { Thread.sleep(100); root = ui.rootInActiveWindow } }
        assertThat(root).isNotNull()
        // Walked as uiautomator's dump does: findAccessibilityNodeInfosByText doesn't search Compose's nodes.
        fun all(n: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> =
            sequenceOf(n) + (0 until n.childCount).asSequence().mapNotNull(n::getChild).flatMap(::all)
        val named = all(root!!).filter { it.text?.toString() == label || it.contentDescription?.toString() == label }
        // The node with the label, or its parent, is the one that clicks (as for a plain Button's Text).
        return named.any { node -> node.isClickable || node.parent?.isClickable == true }
    }

    @Test
    fun itsLabelIsInTheAccessibilityTree() {
        assertThat(clickableNamed("New reminder", expanded = true)).isTrue()
    }

    @Test
    fun itKeepsItsNameWhenShrunkToTheIcon() {
        assertThat(clickableNamed("New reminder", expanded = false)).isTrue()
    }
}
