package dev.abhay.assistant.notes

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.providers.MarkdownNotes
import dev.abhay.assistant.providers.NotesApp
import dev.abhay.assistant.testing.unusedContext
import dev.abhay.assistant.tools.CreateNote
import dev.abhay.assistant.tools.FollowUpEnv
import dev.abhay.assistant.tools.Outcome
import dev.abhay.assistant.tools.PrepareEnv
import dev.abhay.assistant.tools.Prepared
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Notes go to the notes app, or, with Markdown notes chosen in Providers, to Markdown files in the notes folder. */
class CreateNoteTest {
    private val toFolder = MarkdownNotes
    private val note = mapOf("text" to "the car is parked on level 3")

    @Test
    fun aNotesFileNameIsntHiddenOrCutInsideACharacter() {
        // Review P2-49: a leading dot made a hidden file; take(80) could split an emoji.
        assertThat(NoteStore.fileName(".net migration plan")).isEqualTo("net migration plan")
        val name = NoteStore.fileName("a".repeat(79) + "😀 party")
        assertThat(String(name.toByteArray(Charsets.UTF_8), Charsets.UTF_8)).isEqualTo(name)
    }

    @Test
    fun toTheFolderAsAMarkdownFileWithFerbsId() {
        val folder = MemoryNotes()
        val ready = CreateNote.prepare(note, PrepareEnv(notes = folder, provider = toFolder)) as Prepared.Ready
        val done = ready.run(unusedContext()) as Outcome.Done
        assertThat(done.message).isEqualTo("Saved “the car is parked on level” in your notes")
        val text = folder.files.getValue("the car is parked on level")
        assertThat(NoteText.get(text, NoteText.ID)).isNotEmpty()
        assertThat(text).endsWith("---\nthe car is parked on level 3\n")
        // Undo removes it, as Ferb wrote it.
        val undo = runBlocking { done.actions.first { it.label == "Undo" }.run(FollowUpEnv(unusedContext()) { true }) }
        assertThat(undo).isInstanceOf(Outcome.Done::class.java)
        assertThat(folder.files).isEmpty()
    }

    @Test
    fun undoLeavesANoteChangedSince() {
        val folder = MemoryNotes()
        val done = (CreateNote.prepare(note, PrepareEnv(notes = folder, provider = toFolder)) as Prepared.Ready).run(unusedContext()) as Outcome.Done
        folder.files.replaceAll { _, text -> text + "edited in Obsidian\n" }
        assertThat(runBlocking { done.actions.first { it.label == "Undo" }.run(FollowUpEnv(unusedContext()) { true }) }).isInstanceOf(Outcome.Failed::class.java)
        assertThat(folder.files).hasSize(1)
    }

    @Test
    fun markdownWithoutAFolderAsksForOneAndDoesntGoToTheNotesApp() {
        // The user's decision (2026-11-28): Markdown stays Markdown; before, it opened the notes app and asked too.
        val none = CreateNote.prepare(note, PrepareEnv(notes = MemoryNotes(ready = false), provider = toFolder)) as Prepared.Invalid
        assertThat(none.reason).isEqualTo(CreateNote.NO_FOLDER)
        assertThat(none.needs).containsExactly(NoteStore.NEEDS_FOLDER)
        // The notes app: as before, nothing asked.
        val app = CreateNote.prepare(note, PrepareEnv(provider = NotesApp)) as Prepared.Ready
        assertThat(app.summary).startsWith("Take a note")
        assertThat(app.needs).isEmpty()
        assertThat((CreateNote.prepare(note, PrepareEnv()) as Prepared.Ready).needs).isEmpty()
    }

    @Test
    fun namesAreWhatObsidianAllows() {
        assertThat(NoteStore.fileName("Ideas: 2026/10 #work?")).isEqualTo("Ideas 202610 work")
        assertThat(NoteStore.fileName("   ")).isEqualTo("Note")
        // Review P2-180: the app's rule, not the fake's; a name that differs only by case is taken.
        assertThat(NoteStore.freeName("Shopping", listOf("Shopping"))).isEqualTo("Shopping 2")
        assertThat(NoteStore.freeName("shopping", listOf("Shopping", "Shopping 2"))).isEqualTo("shopping 3")
        assertThat(NoteStore.freeName("Ideas", listOf("Shopping"))).isEqualTo("Ideas")
        assertThat(NoteStore.isNote("Shopping.sync-conflict-20261014-120000-ABC.md")).isFalse()
    }

}
