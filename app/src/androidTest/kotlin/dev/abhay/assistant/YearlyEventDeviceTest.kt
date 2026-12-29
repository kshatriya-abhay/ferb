package dev.abhay.assistant

import android.accounts.Account
import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.tools.AddEvent
import dev.abhay.assistant.tools.CalendarBook
import dev.abhay.assistant.tools.DateGate
import dev.abhay.assistant.tools.Outcome
import dev.abhay.assistant.tools.PrepareEnv
import dev.abhay.assistant.tools.Prepared
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A yearly event as Ferb adds it (DateGate, then AddEvent's own confirm), in a calendar of its own on
 * the test emulator: the provider keeps its RRULE and DURATION, and shows the next year's occurrence.
 * Needs the calendar permissions granted (`pm grant`); never on the phone.
 */
@RunWith(AndroidJUnit4::class)
class YearlyEventDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val account = Account("Ferb yearly test", CalendarContract.ACCOUNT_TYPE_LOCAL)
    private var calendar = -1L

    private fun asSyncAdapter(uri: Uri) = uri.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, account.name).appendQueryParameter(Calendars.ACCOUNT_TYPE, account.type).build()

    @Before
    fun aCalendarOfItsOwn() {
        val values = ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, account.name); put(Calendars.ACCOUNT_TYPE, account.type)
            put(Calendars.NAME, account.name); put(Calendars.CALENDAR_DISPLAY_NAME, account.name)
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER); put(Calendars.OWNER_ACCOUNT, account.name)
            put(Calendars.VISIBLE, 1); put(Calendars.SYNC_EVENTS, 1); put(Calendars.CALENDAR_TIME_ZONE, ZoneId.systemDefault().id)
        }
        calendar = ContentUris.parseId(context.contentResolver.insert(asSyncAdapter(Calendars.CONTENT_URI), values)!!)
    }

    @After
    fun goes() {
        // Its events go with it.
        context.contentResolver.delete(asSyncAdapter(ContentUris.withAppendedId(Calendars.CONTENT_URI, calendar)), null, null)
    }

    private fun add(title: String, said: String): Long {
        val now = ZonedDateTime.now()
        val gated = DateGate.apply(AddEvent.name, mapOf("title" to title), said, null, now)
        assertThat(gated.agreed).isTrue()
        val env = PrepareEnv(calendar = CalendarBook.from(context), now = now, calendarChoice = calendar.toString(), time = gated.time)
        val ready = AddEvent.prepare(mapOf("title" to title), env) as Prepared.Ready
        assertThat(ready.summary).endsWith("every year")
        assertThat(ready.run(context)).isInstanceOf(Outcome.Done::class.java)
        return context.contentResolver.query(Events.CONTENT_URI, arrayOf(Events._ID), "${Events.CALENDAR_ID} = ? AND ${Events.TITLE} = ?", arrayOf(calendar.toString(), title), null)!!
            .use { it.moveToFirst(); it.getLong(0) }
    }

    private fun stored(id: Long): List<String?> = context.contentResolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, id),
        arrayOf(Events.RRULE, Events.DURATION, Events.DTEND, Events.ALL_DAY), null, null, null)!!.use { c ->
        c.moveToFirst(); listOf(c.getString(0), c.getString(1), if (c.isNull(2)) null else c.getString(2), c.getString(3))
    }

    /** The years in which [id] has an occurrence, from now to three years on. */
    private fun years(id: Long): List<Int> {
        val from = System.currentTimeMillis()
        val to = ZonedDateTime.now().plusYears(3).toInstant().toEpochMilli()
        val uri = Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from); ContentUris.appendId(it, to) }.build()
        return context.contentResolver.query(uri, arrayOf(Instances.BEGIN), "${Instances.EVENT_ID} = ?", arrayOf(id.toString()), "${Instances.BEGIN} ASC")!!.use { c ->
            buildList { while (c.moveToNext()) add(java.time.Instant.ofEpochMilli(c.getLong(0)).atZone(java.time.ZoneOffset.UTC).year) }
        }
    }

    @Test
    fun anAllDayYearlyEventRepeatsInTheCalendar() {
        val id = add("Maa's birthday", "add Maa's birthday on 9 March every year")
        assertThat(stored(id)).containsExactly("FREQ=YEARLY", "P1D", null, "1").inOrder()
        val first = LocalDate.now().let { today -> LocalDate.of(today.year, 3, 9).let { if (it.isBefore(today)) it.plusYears(1) else it } }.year
        assertThat(years(id)).containsAtLeast(first, first + 1, first + 2).inOrder()
    }

    @Test
    fun aTimedYearlyEventRepeatsInTheCalendar() {
        val id = add("Anniversary dinner", "anniversary dinner every year on 2 February at 8 pm")
        assertThat(stored(id)).containsExactly("FREQ=YEARLY", "PT3600S", null, "0").inOrder()
        assertThat(years(id).size).isAtLeast(3)
    }
}
