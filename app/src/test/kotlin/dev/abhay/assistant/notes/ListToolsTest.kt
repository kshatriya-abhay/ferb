package dev.abhay.assistant.notes

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.testing.unusedContext
import dev.abhay.assistant.tools.AddToList
import dev.abhay.assistant.tools.CheckOff
import dev.abhay.assistant.tools.FollowUp
import dev.abhay.assistant.tools.FollowUpEnv
import dev.abhay.assistant.tools.Outcome
import dev.abhay.assistant.tools.PrepareEnv
import dev.abhay.assistant.tools.Prepared
import dev.abhay.assistant.tools.ShowList
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Lists are notes with tasks; Ferb appends tasks and ticks boxes, and changes nothing else. */
class ListToolsTest {
    private val shopping = "---\ntags: [home]\n---\n# Shopping\r\n- [ ] milk\r\n- [x] eggs\r\n"
    private fun folder() = MemoryNotes("Shopping" to shopping, "Ideas" to "no tasks here")
    private fun run(prepared: Prepared) = (prepared as Prepared.Ready).run(unusedContext())
    private fun follow(action: FollowUp) = runBlocking { action.run(FollowUpEnv(unusedContext()) { true }) }

    @Test
    fun aPauseSeparatesItemsAsACommaDoes() {
        // The voice bench (2026-10-29): Gemini Nano writes a list without commas, and a pause as a double space.
        assertThat(dev.abhay.assistant.tools.Lists.items("milk  eggs  bread")).containsExactly("milk", "eggs", "bread").inOrder()
        assertThat(dev.abhay.assistant.tools.Lists.items("peanut butter  jam")).containsExactly("peanut butter", "jam").inOrder()
        // One space is no pause.
        assertThat(dev.abhay.assistant.tools.Lists.items("peanut butter")).containsExactly("peanut butter")
    }

    @Test
    fun itemsSplitOnHindisAndToo() {
        // Review P2-25: list items are kept as said, so "aur" and "और" separate them as "and" does.
        assertThat(dev.abhay.assistant.tools.Lists.items("chawal aur dal")).containsExactly("chawal", "dal").inOrder()
        assertThat(dev.abhay.assistant.tools.Lists.items("चावल और दाल")).containsExactly("चावल", "दाल").inOrder()
        assertThat(dev.abhay.assistant.tools.Lists.items("milk, eggs and bread")).containsExactly("milk", "eggs", "bread").inOrder()
        // Inside a word it's no "and".
        assertThat(dev.abhay.assistant.tools.Lists.items("aurora lamp")).containsExactly("aurora lamp")
    }

    @Test
    fun anItemNotOnTheListTicksNothing() {
        // Review P2-73: a blank task ("- [ ] ", left by Enter) was "contained" in every item, so it got ticked.
        val notes = MemoryNotes("Shopping" to "- [ ] milk\n- [ ] \n- [ ] steak\n")
        assertThat(CheckOff.prepare(mapOf("list" to "shopping", "item" to "eggs"), PrepareEnv(notes = notes))).isInstanceOf(Prepared.Invalid::class.java)
        // Whole words: "tea" isn't in "steak".
        assertThat(CheckOff.prepare(mapOf("list" to "shopping", "item" to "tea"), PrepareEnv(notes = notes))).isInstanceOf(Prepared.Invalid::class.java)
        assertThat((CheckOff.prepare(mapOf("list" to "shopping", "item" to "milk"), PrepareEnv(notes = notes)) as Prepared.Ready).summary).isEqualTo("Tick “milk” on Shopping")
    }

    @Test
    fun withNoListNamedTheBestMatchWins() {
        // Review P2-74: the first note with any match won, so "oat milk" on Groceries beat "milk" on Shopping.
        val notes = MemoryNotes("Groceries" to "- [ ] oat milk\n", "Shopping" to "- [ ] milk\n")
        assertThat((CheckOff.prepare(mapOf("item" to "milk"), PrepareEnv(notes = notes)) as Prepared.Ready).summary).isEqualTo("Tick “milk” on Shopping")
        // As good a match on two lists: which one?
        val two = MemoryNotes("Groceries" to "- [ ] milk\n", "Shopping" to "- [ ] milk\n")
        assertThat((CheckOff.prepare(mapOf("item" to "milk"), PrepareEnv(notes = two)) as Prepared.Invalid).reason).contains("which list")
    }

    @Test
    fun aListIsFoundByTheNameItWasMadeWith() {
        // Review P2-75: "My Shopping List" made a note find() couldn't match to "the shopping list", so a second one was made.
        val notes = MemoryNotes()
        run(AddToList.prepare(mapOf("list" to "My Shopping List", "items" to "bread"), PrepareEnv(notes = notes)))
        run(AddToList.prepare(mapOf("list" to "the shopping list", "items" to "tea"), PrepareEnv(notes = notes)))
        assertThat(notes.files.keys).containsExactly("Shopping")
    }

    @Test
    fun oneMoreIsOneItem() {
        // Review P2-76: "ek aur doodh" (one more milk) split into "ek" and "doodh".
        assertThat(dev.abhay.assistant.tools.Lists.items("ek aur doodh")).containsExactly("ek aur doodh")
        assertThat(dev.abhay.assistant.tools.Lists.items("2 aur ande")).containsExactly("2 aur ande")
        assertThat(dev.abhay.assistant.tools.Lists.items("chawal aur dal")).containsExactly("chawal", "dal").inOrder()
    }

    @Test
    fun addingAppendsTasksToTheListFoundByName() {
        val notes = folder()
        val done = run(AddToList.prepare(mapOf("list" to "the shopping list", "items" to "bread, tea and rice"), PrepareEnv(notes = notes))) as Outcome.Done
        assertThat(done.message).isEqualTo("Added bread, tea, rice to Shopping")
        // In the file's own line ending (this one's body is CRLF after an LF frontmatter: the first line decides).
        assertThat(notes.files["Shopping"]).isEqualTo("$shopping- [ ] bread\n- [ ] tea\n- [ ] rice\n")
        // Undo: exactly the file as it was.
        follow(done.actions.first { it.label == "Undo" })
        assertThat(notes.files["Shopping"]).isEqualTo(shopping)
    }

    @Test
    fun aNewListIsANewNote() {
        val notes = folder()
        val prepared = AddToList.prepare(mapOf("list" to "packing", "items" to "charger"), PrepareEnv(notes = notes)) as Prepared.Ready
        assertThat(prepared.detail).isEqualTo("A new list")
        run(prepared)
        val text = notes.files.getValue("Packing")
        assertThat(NoteText.get(text, NoteText.ID)).isNotEmpty()
        assertThat(NoteText.tasks(text).map { it.text }).containsExactly("charger")
    }

    @Test
    fun showingListsTheUntickedItemsEachTickable() {
        val notes = folder()
        val shown = run(ShowList.prepare(mapOf("list" to "shopping"), PrepareEnv(notes = notes))) as Outcome.Done
        assertThat(shown.message).isEqualTo("Shopping: 1 item")
        assertThat(shown.lines.map { it.text }).containsExactly("milk")
        val after = follow(shown.lines.single().tick!!) as Outcome.Done
        assertThat(after.message).isEqualTo("Shopping: nothing left")
        assertThat(notes.files["Shopping"]).isEqualTo(shopping.replace("- [ ] milk", "- [x] milk"))
    }

    @Test
    fun tickingOffFindsTheItemAndUndoUnticksIt() {
        val notes = folder()
        // No list named: the one with that item; said a little differently.
        val prepared = CheckOff.prepare(mapOf("item" to "the milk"), PrepareEnv(notes = notes)) as Prepared.Ready
        assertThat(prepared.summary).isEqualTo("Tick “milk” on Shopping")
        val done = run(prepared) as Outcome.Done
        assertThat(notes.files["Shopping"]).isEqualTo(shopping.replace("- [ ] milk", "- [x] milk"))
        follow(done.actions.first { it.label == "Undo" })
        assertThat(notes.files["Shopping"]).isEqualTo(shopping)
        // Ticked already, or not there: nothing to do.
        assertThat(CheckOff.prepare(mapOf("list" to "shopping", "item" to "eggs"), PrepareEnv(notes = notes))).isInstanceOf(Prepared.Invalid::class.java)
        assertThat(CheckOff.prepare(mapOf("list" to "shopping", "item" to "butter"), PrepareEnv(notes = notes))).isInstanceOf(Prepared.Invalid::class.java)
    }

    @Test
    fun withoutAFolderTheReplyAsksForOne() {
        val none = PrepareEnv(notes = MemoryNotes(ready = false))
        listOf(
            AddToList.prepare(mapOf("list" to "shopping", "items" to "milk"), none),
            ShowList.prepare(mapOf("list" to "shopping"), none),
            CheckOff.prepare(mapOf("item" to "milk"), none),
        ).forEach { assertThat((it as Prepared.Invalid).needs).containsExactly(NoteStore.NEEDS_FOLDER) }
    }

    @Test
    fun twoAddsPreparedBeforeEitherRunsMakeOneNewList() {
        // The phone's build made "add milk and eggs to the shopping list" two calls, both prepared
        // before either ran: the second, sure there was no list, made "Shopping 2" (2026-12-04).
        val notes = MemoryNotes()
        val env = PrepareEnv(notes = notes)
        val milk = AddToList.prepare(mapOf("list" to "shopping list", "items" to "milk"), env) as Prepared.Ready
        val eggs = AddToList.prepare(mapOf("list" to "shopping list", "items" to "eggs"), env) as Prepared.Ready
        // Both cards name the list it will be.
        assertThat(milk.summary).isEqualTo("Add milk to Shopping")
        assertThat(eggs.summary).isEqualTo("Add eggs to Shopping")
        assertThat((run(milk) as Outcome.Done).message).isEqualTo("Added milk to Shopping")
        assertThat((run(eggs) as Outcome.Done).message).isEqualTo("Added eggs to Shopping")
        assertThat(notes.files.keys).containsExactly("Shopping")
        assertThat(dev.abhay.assistant.notes.NoteText.tasks(notes.files.getValue("Shopping")).map { it.text }).containsExactly("milk", "eggs").inOrder()
        // Run again (a retry): it adds to the same list, it doesn't make another.
        run(AddToList.prepare(mapOf("list" to "shopping", "items" to "bread"), PrepareEnv(notes = notes)))
        assertThat(notes.files.keys).containsExactly("Shopping")
    }

    @Test
    fun twoTicksPreparedBeforeEitherRunsBothTick() {
        // check_off finds its list at prepare but ticks the file as it is at run time: no race.
        val notes = MemoryNotes("Shopping" to "- [ ] milk\n- [ ] eggs\n")
        val env = PrepareEnv(notes = notes)
        val milk = CheckOff.prepare(mapOf("list" to "shopping", "item" to "milk"), env)
        val eggs = CheckOff.prepare(mapOf("list" to "shopping", "item" to "eggs"), env)
        run(milk); run(eggs)
        assertThat(notes.files.getValue("Shopping")).isEqualTo("- [x] milk\n- [x] eggs\n")
    }
}
