package dev.abhay.assistant.chat

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The kept chat: how long it's kept, the days it's grouped under, and its file. */
class ChatLogTest {
    @get:Rule val folder = TemporaryFolder()

    private val now = Instant.parse("2026-11-28T10:00:00Z")
    private fun record(at: Instant, request: String = "turn on the flashlight") =
        ChatRecord(at.toEpochMilli(), request, reply = listOf(RecordLine("Flashlight on", tool = "toggle_flashlight")))
    private fun ago(hours: Long) = now.minus(Duration.ofHours(hours))

    private class Memory(var saved: List<ChatRecord> = emptyList()) : ChatStore {
        var cleared = 0
        override fun load() = saved
        override fun save(records: List<ChatRecord>) { saved = records }
        override fun clear() { cleared++; saved = emptyList() }
    }

    @Test
    fun eachChoiceKeepsWhatIsYoungerThanIt() {
        val records = listOf(ago(24 * 40), ago(24 * 8), ago(25), ago(23), ago(0)).map { record(it) }
        fun kept(keep: Keep) = keep.kept(records, now).map { Duration.between(Instant.ofEpochMilli(it.at), now).toHours() }
        assertThat(kept(Keep.Forever)).containsExactly(24L * 40, 24L * 8, 25L, 23L, 0L).inOrder()
        assertThat(kept(Keep.Month)).containsExactly(24L * 8, 25L, 23L, 0L).inOrder()
        assertThat(kept(Keep.Week)).containsExactly(25L, 23L, 0L).inOrder()
        assertThat(kept(Keep.Day)).containsExactly(23L, 0L).inOrder()
        assertThat(kept(Keep.None)).isEmpty()
    }

    @Test
    fun theBoundaryIsKeptAndAClockSetBackKeepsWhatLooksLikeTheFuture() {
        val exactly = record(now.minus(Duration.ofDays(7)))
        val justOver = record(now.minus(Duration.ofDays(7)).minusMillis(1))
        val ahead = record(now.plus(Duration.ofHours(3)))
        assertThat(Keep.Week.kept(listOf(justOver, exactly, ahead), now)).containsExactly(exactly, ahead).inOrder()
    }

    @Test
    fun sevenDaysIsTheDefaultAndAnUnknownKeyFallsBackToIt() {
        assertThat(Keep.DEFAULT).isEqualTo(Keep.Week)
        assertThat(Keep.of(null)).isEqualTo(Keep.Week)
        assertThat(Keep.of("fortnight")).isEqualTo(Keep.Week)
        Keep.entries.forEach { assertThat(Keep.of(it.key)).isEqualTo(it) }
    }

    @Test
    fun restoringDeletesWhatIsTooOldFromTheFile() {
        val store = Memory(listOf(record(ago(24 * 8), "old"), record(ago(2), "new")))
        val log = ChatLog(store, keep = { Keep.Week }, now = { now })
        assertThat(log.restore().map { it.request }).containsExactly("new")
        assertThat(store.saved.map { it.request }).containsExactly("new")
    }

    @Test
    fun dontKeepStoresNothingAndDeletesWhatWasKept() {
        val store = Memory(listOf(record(ago(2))))
        val log = ChatLog(store, keep = { Keep.None }, now = { now })
        assertThat(log.restore()).isEmpty()
        assertThat(store.cleared).isEqualTo(1)
        log.save(listOf(record(ago(0))))
        assertThat(store.saved).isEmpty()
    }

    @Test
    fun savingKeepsOnlyWhatTheSettingAllows() {
        val store = Memory()
        val log = ChatLog(store, keep = { Keep.Day }, now = { now })
        log.save(listOf(record(ago(30), "old"), record(ago(1), "new")))
        assertThat(store.saved.map { it.request }).containsExactly("new")
        // An empty chat (Clear chat) leaves no file.
        log.save(emptyList())
        assertThat(store.cleared).isEqualTo(1)
    }

    @Test
    fun theFileRoundTripsARecordWithEveryField() {
        val file = File(folder.root, "chat.json")
        val full = ChatRecord(now.toEpochMilli(), "kal 5 baje yaad dilana", heard = "kal paanch baje yaad dilana", understood = "remind me tomorrow at 5 pm",
            head = Head.NotDone, reply = listOf(
                RecordLine("Remind you: “Call mum” · Sun 29 Nov, 17:00", tool = "add_reminder", kind = RecordLine.Kind.NotDone),
                RecordLine("No calendar", kind = RecordLine.Kind.Failed),
                RecordLine("2 events", tool = "show_agenda", items = listOf(RecordItem("9:00 am", "Standup", "Work"), RecordItem("All day", "Holiday"))),
            ), offTool = "add_event")
        FileChatStore(file).save(listOf(full, record(ago(1))))
        assertThat(FileChatStore(file).load()).containsExactly(full, record(ago(1))).inOrder()
        FileChatStore(file).clear()
        assertThat(file.exists()).isFalse()
        assertThat(FileChatStore(file).load()).isEmpty()
    }

    @Test
    fun aBrokenFileIsAnEmptyChatAndAnUnreadableEntryIsSkipped() {
        val file = File(folder.root, "chat.json")
        file.writeText("not json")
        assertThat(FileChatStore(file).load()).isEmpty()
        file.writeText("""[{"at": "yesterday"}, {"at": 1, "request": "hi", "reply": []}]""")
        assertThat(FileChatStore(file).load().map { it.request }).containsExactly("hi")
    }

    // Days: the separators above each new day, in the phone's zone.

    private val kolkata = ZoneId.of("Asia/Kolkata")
    private fun at(local: String, zone: ZoneId = kolkata) = ZonedDateTime.of(java.time.LocalDateTime.parse(local), zone).toInstant().toEpochMilli()
    private val today = LocalDate.parse("2026-11-28")

    private fun rows(times: List<Long>, zone: ZoneId = kolkata, locale: Locale = Locale.UK) =
        ChatDays.rows(times, { it }, zone, today, locale).map { row ->
            when (row) {
                is ChatDays.Row.Day -> "[${row.label}]"
                is ChatDays.Row.Message -> "m"
            }
        }

    @Test
    fun aSeparatorStartsEachDay() {
        val times = listOf(at("2026-11-20T09:00"), at("2026-11-27T23:59"), at("2026-11-28T00:00"), at("2026-11-28T08:15"))
        assertThat(rows(times)).containsExactly("[Friday, 20 November 2026]", "m", "[Yesterday]", "m", "[Today]", "m", "m").inOrder()
    }

    @Test
    fun theDayIsThePhonesZonesDayNotUtcs() {
        // 20:00 UTC on the 27th is 01:30 on the 28th in Kolkata: Today there, Yesterday in London.
        val late = Instant.parse("2026-11-27T20:00:00Z").toEpochMilli()
        assertThat(rows(listOf(late), kolkata)).containsExactly("[Today]", "m").inOrder()
        assertThat(rows(listOf(late), ZoneId.of("Europe/London"))).containsExactly("[Yesterday]", "m").inOrder()
    }

    @Test
    fun theDateIsWrittenInThePhonesLocale() {
        assertThat(ChatDays.label(LocalDate.parse("2026-11-20"), today, Locale.US)).isEqualTo("Friday, November 20, 2026")
        assertThat(ChatDays.label(LocalDate.parse("2026-11-20"), today, Locale.GERMANY)).isEqualTo("Freitag, 20. November 2026")
        assertThat(ChatDays.label(today.minusDays(1), today, Locale.US)).isEqualTo("Yesterday")
        assertThat(ChatDays.label(today, today, Locale.US)).isEqualTo("Today")
    }

    @Test
    fun noMessagesNoSeparators() {
        assertThat(rows(emptyList())).isEmpty()
    }
}
