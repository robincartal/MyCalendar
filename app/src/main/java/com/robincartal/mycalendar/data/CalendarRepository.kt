package com.robincartal.mycalendar.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.robincartal.mycalendar.data.model.CalendarInfo
import com.robincartal.mycalendar.data.model.EventInstance
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Lecture seule des agendas déjà synchronisés sur le téléphone (CalendarContract), sans API Google ni compte à saisir.
 * Les événements récurrents passent par Instances : une ligne par occurrence.
 */
class CalendarRepository(private val context: Context) {

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Les agendas, regroupés par compte puis par nom. */
    fun calendars(): List<CalendarInfo> {
        if (!hasPermission()) return emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.VISIBLE,
        )
        val result = mutableListOf<CalendarInfo>()
        context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                result += CalendarInfo(
                    id = c.getLong(0),
                    name = c.getString(1) ?: "",
                    account = c.getString(2) ?: "",
                    color = c.getInt(3),
                    visible = c.getInt(4) != 0,
                )
            }
        }
        return result.sortedWith(compareBy({ it.account.lowercase() }, { it.name.lowercase() }))
    }

    /**
     * Les occurrences qui touchent les jours [from, toExclusive[, triées par début.
     * @param calendarIds agendas à garder (null : les agendas visibles dans l'appli Agenda)
     */
    fun instances(
        from: LocalDate,
        toExclusive: LocalDate,
        calendarIds: Set<Long>? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<EventInstance> {
        if (!hasPermission()) return emptyList()
        // Fenêtre élargie d'un jour de chaque côté : les « toute la journée » sont en UTC, pas dans le fuseau local.
        // Le tri par dates locales se fait ensuite.
        val begin = from.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = toExclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, begin)
            ContentUris.appendId(it, end)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.VISIBLE,
        )
        val result = mutableListOf<EventInstance>()
        context.contentResolver.query(uri, projection, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            while (c.moveToNext()) {
                val calendarId = c.getLong(5)
                val visible = c.getInt(7) != 0
                if (calendarIds != null) {
                    if (calendarId !in calendarIds) continue
                } else if (!visible) continue
                val event = toInstance(
                    eventId = c.getLong(0),
                    title = c.getString(1) ?: "",
                    beginMillis = c.getLong(2),
                    endMillis = c.getLong(3),
                    allDay = c.getInt(4) != 0,
                    calendarId = calendarId,
                    color = c.getInt(6),
                    zone = zone,
                )
                if (event.endDate >= from && event.startDate < toExclusive) result += event
            }
        }
        return result.sortedWith(compareBy({ it.startDate }, { !it.allDay }, { it.beginMillis }, { it.title }))
    }

    companion object {
        /**
         * Dates locales d'une occurrence. Les « toute la journée » sont enregistrés à minuit UTC : on les lit en UTC,
         * sinon ils glissent d'un jour selon le fuseau. Leur fin est exclusive (le lendemain du dernier jour).
         */
        fun toInstance(
            eventId: Long, title: String, beginMillis: Long, endMillis: Long, allDay: Boolean,
            calendarId: Long, color: Int, zone: ZoneId,
        ): EventInstance {
            val startDate: LocalDate
            val endDate: LocalDate
            if (allDay) {
                startDate = Instant.ofEpochMilli(beginMillis).atZone(ZoneOffset.UTC).toLocalDate()
                val endExclusive = Instant.ofEpochMilli(endMillis).atZone(ZoneOffset.UTC).toLocalDate()
                endDate = maxOf(startDate, endExclusive.minusDays(1))
            } else {
                val start = Instant.ofEpochMilli(beginMillis).atZone(zone)
                // un événement qui finit pile à minuit ne déborde pas sur le lendemain
                val end = Instant.ofEpochMilli(maxOf(beginMillis, endMillis - 1)).atZone(zone)
                startDate = start.toLocalDate()
                endDate = maxOf(startDate, end.toLocalDate())
            }
            return EventInstance(
                eventId = eventId,
                title = title,
                calendarId = calendarId,
                color = color,
                allDay = allDay,
                startDate = startDate,
                endDate = endDate,
                startTime = if (allDay) null else Instant.ofEpochMilli(beginMillis).atZone(zone).toLocalTime(),
                beginMillis = beginMillis,
                endMillis = endMillis,
            )
        }
    }
}
