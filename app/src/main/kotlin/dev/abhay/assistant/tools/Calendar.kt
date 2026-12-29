package dev.abhay.assistant.tools

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * One of the phone's calendars. [writable]: events can be added to it; [primary]: the account's
 * own calendar, where new events go unless the user picks another.
 */
data class CalendarInfo(val id: Long, val name: String, val account: String, val writable: Boolean, val primary: Boolean = false, val local: Boolean = false)

/**
 * One occurrence of an event (a repeating event has one per day it's on), times in epoch milliseconds.
 * For changing it ([ChangeEvent]): its [calendarId] and [calendar] name; [changeable], in a calendar
 * Ferb may write to and organised by the user (not someone else's invitation); [repeating], one
 * occurrence of a series; [zone] and [description], to put a deleted one back as it was.
 */
data class CalendarEvent(
    val id: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean = false, val location: String? = null,
    val calendarId: Long = 0, val calendar: String? = null, val changeable: Boolean = false, val repeating: Boolean = false,
    val zone: String? = null, val description: String? = null,
)

/** Changing the phone's events in place ([ChangeEvent]): Android's calendar provider, or a fake in tests. */
interface CalendarEdits {
    /** How many guests [event] has besides the user (a deleted event with guests can't be put back with their replies). */
    fun guests(event: Long): Int?
    fun move(event: Long, begin: Long, end: Long): Boolean
    fun delete(event: Long): Boolean
    /** Adds [event] again as it was (an Undo after deleting it); its new id. */
    fun restore(event: CalendarEvent): Long?

    companion object {
        val NONE = object : CalendarEdits {
            override fun guests(event: Long): Int? = null
            override fun move(event: Long, begin: Long, end: Long) = false
            override fun delete(event: Long) = false
            override fun restore(event: CalendarEvent): Long? = null
        }
    }
}

/**
 * The phone's calendars and their events, as Android's calendar provider has them (synced by
 * Google Calendar and others, so this app stays offline), read on every lookup; null without the
 * calendar permission.
 */
class CalendarBook(
    private val loadCalendars: () -> List<CalendarInfo>?,
    private val loadEvents: (from: Long, to: Long) -> List<CalendarEvent>?,
    val zone: ZoneId = ZoneId.systemDefault(),
    /** Moving, deleting and putting back events ([ChangeEvent]). */
    val edits: CalendarEdits = CalendarEdits.NONE,
) {
    /** The calendars shown in the calendar app. */
    fun calendars(): List<CalendarInfo>? = loadCalendars()

    /**
     * Where a new event goes: the calendar [chosen] (its id, from the tool's settings) if it can
     * still take events, else the account's own (primary) one, else the first that can.
     */
    fun target(chosen: String?): CalendarInfo? = calendars()?.let { target(it, chosen) }

    /** The events on [day], all-day ones first, then by start; null without the permission. */
    fun day(day: LocalDate): List<CalendarEvent>? {
        // A day either side: all-day events are stored in UTC, which isn't the day here.
        val from = day.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        return loadEvents(from, to)?.let { onDay(it, day, zone) }
    }

    /** Every event that overlaps [from]..[to] (epoch milliseconds), one entry per event; null without the permission. */
    fun window(from: Long, to: Long): List<CalendarEvent>? =
        loadEvents(from, to)?.filter { it.begin < to && it.end > from }?.distinctBy { it.id }?.sortedBy { it.begin }

    /** The timed events that overlap [begin]..[end] (epoch milliseconds), for a clash warning. */
    fun overlapping(begin: Long, end: Long): List<CalendarEvent>? =
        loadEvents(begin, end)?.filter { !it.allDay && it.begin < end && it.end > begin }?.sortedBy { it.begin }

    companion object {
        /** [CalendarBook.target]'s rule on calendars already read: the settings' picker shows it (review P2-137). */
        fun target(calendars: List<CalendarInfo>, chosen: String?): CalendarInfo? {
            val writable = calendars.filter { it.writable }
            return writable.firstOrNull { it.id.toString() == chosen }
                ?: writable.firstOrNull { it.primary }
                ?: writable.firstOrNull { !it.local }
                ?: writable.firstOrNull()
        }

        val NONE = CalendarBook({ null }, { _, _ -> null })

        fun canRead(context: Context) = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        fun canWrite(context: Context) = context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

        /**
         * Of [events], the ones on [day] in [zone], sorted. An all-day event's times are midnights
         * in UTC (Android's rule), so it's on the UTC dates it spans, not on the hours it overlaps
         * here: in India, yesterday's holiday would otherwise run into this morning.
         */
        fun onDay(events: List<CalendarEvent>, day: LocalDate, zone: ZoneId): List<CalendarEvent> {
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            return events.filter { e ->
                if (e.allDay) {
                    val first = Instant.ofEpochMilli(e.begin).atOffset(ZoneOffset.UTC).toLocalDate()
                    val last = Instant.ofEpochMilli(maxOf(e.end - 1, e.begin)).atOffset(ZoneOffset.UTC).toLocalDate()
                    !day.isBefore(first) && !day.isAfter(last)
                } else {
                    (e.begin < end && e.end > start) || (e.begin == e.end && e.begin in start until end)
                }
            }.distinctBy { Triple(it.id, it.begin, it.title) }.sortedWith(compareByDescending<CalendarEvent> { it.allDay }.thenBy { it.begin })
        }

        fun from(context: Context): CalendarBook = CalendarBook(
            loadCalendars = { if (canRead(context)) calendars(context) else null },
            loadEvents = { from, to -> if (canRead(context)) events(context, from, to) else null },
            edits = ProviderEdits(context),
        )

        /** [CalendarEdits] on Android's calendar provider; each needs the calendar permissions, else it does nothing. */
        private class ProviderEdits(private val context: Context) : CalendarEdits {
            private fun uri(event: Long) = ContentUris.withAppendedId(Events.CONTENT_URI, event)

            override fun guests(event: Long): Int? {
                if (!canRead(context)) return null
                val where = "${Attendees.EVENT_ID} = ? AND (${Attendees.ATTENDEE_RELATIONSHIP} IS NULL OR ${Attendees.ATTENDEE_RELATIONSHIP} != ${Attendees.RELATIONSHIP_ORGANIZER})"
                return context.contentResolver.query(Attendees.CONTENT_URI, arrayOf(Attendees._ID), where, arrayOf(event.toString()), null)?.use { it.count }
            }

            override fun move(event: Long, begin: Long, end: Long): Boolean = canWrite(context) &&
                context.contentResolver.update(uri(event), ContentValues().apply { put(Events.DTSTART, begin); put(Events.DTEND, end) }, null, null) > 0

            override fun delete(event: Long): Boolean = canWrite(context) && delete(context, event)

            override fun restore(event: CalendarEvent): Long? {
                if (!canWrite(context)) return null
                val values = ContentValues().apply {
                    put(Events.CALENDAR_ID, event.calendarId)
                    put(Events.TITLE, event.title)
                    put(Events.DTSTART, event.begin)
                    put(Events.DTEND, event.end)
                    put(Events.ALL_DAY, if (event.allDay) 1 else 0)
                    put(Events.EVENT_TIMEZONE, event.zone ?: if (event.allDay) "UTC" else ZoneId.systemDefault().id)
                    event.location?.let { put(Events.EVENT_LOCATION, it) }
                    event.description?.let { put(Events.DESCRIPTION, it) }
                }
                return context.contentResolver.insert(Events.CONTENT_URI, values)?.let(ContentUris::parseId)?.takeIf { it >= 0 }
            }
        }

        private fun calendars(context: Context): List<CalendarInfo> {
            val columns = arrayOf(
                Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE,
                Calendars.CALENDAR_ACCESS_LEVEL, Calendars.IS_PRIMARY, Calendars.OWNER_ACCOUNT,
            )
            val found = mutableListOf<CalendarInfo>()
            context.contentResolver.query(Calendars.CONTENT_URI, columns, "${Calendars.VISIBLE} = 1", null, null)?.use { c ->
                while (c.moveToNext()) {
                    val account = c.getString(2).orEmpty()
                    val local = c.getString(3) == CalendarContract.ACCOUNT_TYPE_LOCAL
                    // HyperOS's own calendar is named by a resource key ("calendar_displayname_local").
                    val name = c.getString(1)?.takeUnless { it.startsWith("calendar_displayname") } ?: if (local) "On this phone" else account
                    val primary = c.getInt(5) == 1 || (!local && c.getString(6) == account && name == account)
                    found += CalendarInfo(c.getLong(0), name, account, c.getInt(4) >= Calendars.CAL_ACCESS_CONTRIBUTOR, primary, local)
                }
            }
            return found
        }

        private fun events(context: Context, from: Long, to: Long): List<CalendarEvent> {
            val uri = Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from); ContentUris.appendId(it, to) }.build()
            val columns = arrayOf(
                Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY,
                Instances.EVENT_LOCATION, Instances.CALENDAR_ID, Instances.CALENDAR_DISPLAY_NAME, Instances.CALENDAR_ACCESS_LEVEL,
                Instances.ORGANIZER, Instances.OWNER_ACCOUNT, Instances.RRULE, Instances.ORIGINAL_ID, Instances.EVENT_TIMEZONE, Instances.DESCRIPTION,
            )
            // Shown calendars only, and not the events the user declined or that were cancelled
            // (either may be unset, which SQL's != would also leave out).
            val where = "${Instances.VISIBLE} = 1" +
                " AND (${Instances.SELF_ATTENDEE_STATUS} IS NULL OR ${Instances.SELF_ATTENDEE_STATUS} != ${Attendees.ATTENDEE_STATUS_DECLINED})" +
                " AND (${Instances.STATUS} IS NULL OR ${Instances.STATUS} != ${Events.STATUS_CANCELED})"
            val found = mutableListOf<CalendarEvent>()
            context.contentResolver.query(uri, columns, where, null, "${Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    found += CalendarEvent(
                        id = c.getLong(0), title = c.getString(1)?.ifBlank { null } ?: "(No title)",
                        begin = c.getLong(2), end = c.getLong(3), allDay = c.getInt(4) == 1,
                        location = c.getString(5)?.ifBlank { null },
                        calendarId = c.getLong(6), calendar = c.getString(7),
                        // Ferb changes only what the user organised, in a calendar it may write to.
                        changeable = c.getInt(8) >= Calendars.CAL_ACCESS_CONTRIBUTOR && c.getString(9).let { it.isNullOrBlank() || it == c.getString(10) },
                        repeating = !c.getString(11).isNullOrBlank() || (!c.isNull(12) && c.getLong(12) > 0),
                        zone = c.getString(13), description = c.getString(14)?.ifBlank { null },
                    )
                }
            }
            return found
        }

        /** An event's start and how it ends: [end], or for a repeating one its [rrule] and [duration]. */
        data class Timing(val begin: Long, val end: Long?, val rrule: String?, val duration: String?)

        /**
         * The provider's fields for an event from [begin] to [end]: a repeating one has an RRULE and
         * a DURATION in place of DTEND (CalendarContract.Events), in days when it's all day.
         */
        fun timing(begin: Long, end: Long, allDay: Boolean, repeat: dev.abhay.assistant.reminders.Repeat?): Timing {
            repeat ?: return Timing(begin, end, null, null)
            val length = if (allDay) "P${(end - begin) / 86_400_000}D" else "PT${(end - begin) / 1000}S"
            return Timing(begin, null, "FREQ=${repeat.name.uppercase(java.util.Locale.ROOT)}", length)
        }

        /** Adds an event to [calendar]; its id, or null if the provider refused it. All-day events are UTC midnights. */
        fun add(context: Context, calendar: Long, title: String, begin: Long, end: Long, allDay: Boolean, zone: ZoneId = ZoneId.systemDefault(), repeat: dev.abhay.assistant.reminders.Repeat? = null): Long? {
            val timing = timing(begin, end, allDay, repeat)
            val values = ContentValues().apply {
                put(Events.CALENDAR_ID, calendar)
                put(Events.TITLE, title)
                put(Events.DTSTART, timing.begin)
                timing.end?.let { put(Events.DTEND, it) }
                timing.rrule?.let { put(Events.RRULE, it) }
                timing.duration?.let { put(Events.DURATION, it) }
                put(Events.ALL_DAY, if (allDay) 1 else 0)
                put(Events.EVENT_TIMEZONE, if (allDay) "UTC" else zone.id)
            }
            return context.contentResolver.insert(Events.CONTENT_URI, values)?.let(ContentUris::parseId)?.takeIf { it >= 0 }
        }

        /** Deletes the event [id] (an Undo right after adding it). */
        fun delete(context: Context, id: Long): Boolean =
            context.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null) > 0

        /** The calendar app showing event [id] (at the occurrence from [begin]). */
        fun viewEvent(id: Long, begin: Long, end: Long) = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(Events.CONTENT_URI, id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)

        /** The calendar app at [day]. */
        fun viewDay(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()) = Intent(Intent.ACTION_VIEW,
            CalendarContract.CONTENT_URI.buildUpon().appendPath("time").also { ContentUris.appendId(it, day.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()) }.build())

        /**
         * The calendar app's new-event screen, filled in (ACTION_INSERT needs no permission; the user
         * saves it there): for when Ferb may not add events itself.
         */
        fun insertIntent(title: String, begin: Long, end: Long, allDay: Boolean, repeat: dev.abhay.assistant.reminders.Repeat? = null) = Intent(Intent.ACTION_INSERT, Events.CONTENT_URI)
            .putExtra(Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
            .apply { timing(begin, end, allDay, repeat).rrule?.let { putExtra(Events.RRULE, it) } }
    }
}
