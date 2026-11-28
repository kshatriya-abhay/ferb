package dev.abhay.assistant.onboarding

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The first launch's pages: their order, the notes folder's page only while none is picked, the
 * assistant page only when needed, and setup again.
 */
class PagesTest {
    @Test
    fun theWelcomeThenTheModelThenTheFolderThenToolsThenTheAssistant() {
        assertThat(Page.shown(assistantHeld = false, folderPicked = false))
            .containsExactly(Page.Welcome, Page.Model, Page.Folder, Page.Tools, Page.Assistant).inOrder()
        assertThat(Page.next(Page.Welcome, false, false)).isEqualTo(Page.Model)
        assertThat(Page.next(Page.Model, false, false)).isEqualTo(Page.Folder)
        assertThat(Page.next(Page.Folder, false, false)).isEqualTo(Page.Tools)
        assertThat(Page.next(Page.Tools, false, false)).isEqualTo(Page.Assistant)
        assertThat(Page.previous(Page.Assistant, false, false)).isEqualTo(Page.Tools)
        assertThat(Page.previous(Page.Tools, false, false)).isEqualTo(Page.Folder)
        assertThat(Page.previous(Page.Folder, false, false)).isEqualTo(Page.Model)
        assertThat(Page.next(Page.Assistant, false, false)).isNull()
        assertThat(Page.previous(Page.Model, false, false)).isEqualTo(Page.Welcome)
        assertThat(Page.previous(Page.Welcome, false, false)).isNull()
    }

    @Test
    fun aFolderAlreadyPickedIsntAskedForAgain() {
        // Setup again (or an upgrade's user who picked one on the Notes page): straight from the model to the tools.
        assertThat(Page.shown(assistantHeld = false, folderPicked = true)).containsExactly(Page.Welcome, Page.Model, Page.Tools, Page.Assistant).inOrder()
        assertThat(Page.next(Page.Model, false, true)).isEqualTo(Page.Tools)
        assertThat(Page.previous(Page.Tools, false, true)).isEqualTo(Page.Model)
    }

    @Test
    fun ferbAlreadyTheAssistantSkipsThatPage() {
        assertThat(Page.shown(assistantHeld = true, folderPicked = true)).doesNotContain(Page.Assistant)
        assertThat(Page.next(Page.Model, true, true)).isEqualTo(Page.Tools)
        assertThat(Page.next(Page.Tools, true, true)).isNull()
        // Made the assistant from its own page: that page ends it, and back goes to the tools.
        assertThat(Page.next(Page.Assistant, true, true)).isNull()
        assertThat(Page.previous(Page.Assistant, true, true)).isEqualTo(Page.Tools)
    }

    @Test
    fun setupAgainKeepsTheTipsSeen() {
        var stored = OnboardingState(welcomed = true, seen = setOf(Tip.Details))
        val onboarding = Onboarding(load = { stored }, store = { stored = it })
        onboarding.rerun()
        assertThat(stored).isEqualTo(OnboardingState(welcomed = false, seen = setOf(Tip.Details)))
        onboarding.reset()
        assertThat(stored).isEqualTo(OnboardingState())
    }
}
