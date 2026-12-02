package com.robincartal.mycalendar.render

import com.robincartal.mycalendar.data.CalendarRepository
import com.robincartal.mycalendar.data.model.EventInstance
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

/** Des événements fictifs pour vérifier le rendu sans agenda (aperçu « exemple » de l'écran de l'appli). */
object DemoEvents {
    private const val BLUE = 0xFF039BE5.toInt()
    private const val GREEN = 0xFF33B679.toInt()
    private const val RED = 0xFFD50000.toInt()
    private const val YELLOW = 0xFFF6BF26.toInt()
    private const val PURPLE = 0xFF8E24AA.toInt()
    private const val ORANGE = 0xFFF4511E.toInt()

    fun of(month: YearMonth, zone: ZoneId = ZoneId.systemDefault()): List<EventInstance> {
        val events = mutableListOf<EventInstance>()
        var id = 1L
        fun timed(day: Int, hour: Int, minute: Int, title: String, color: Int) {
            if (day > month.lengthOfMonth()) return
            val start = month.atDay(day).atTime(hour, minute).atZone(zone)
            events += CalendarRepository.toInstance(id++, title, start.toInstant().toEpochMilli(), start.plusHours(1).toInstant().toEpochMilli(), false, 1, color, zone)
        }
        fun allDay(from: LocalDate, toInclusive: LocalDate, title: String, color: Int) {
            events += CalendarRepository.toInstance(
                id++, title, from.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                toInclusive.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), true, 2, color, zone,
            )
        }
        val d = { day: Int -> month.atDay(minOf(day, month.lengthOfMonth())) }
        allDay(d(2), d(6), "Vacances 🏖️", YELLOW)
        allDay(d(11), d(11), "🎂 Anniv Léa", PURPLE)
        allDay(d(18), d(20), "Congés", ORANGE)
        allDay(d(24), d(24), "🎂 Anniv Tom", PURPLE)
        for (day in listOf(3, 10, 17, 24)) timed(day, 9, 0, "TT 🏠", GREEN)
        for (day in listOf(5, 12, 19, 26)) timed(day, 19, 30, "Batterie 🥁", BLUE)
        timed(9, 8, 30, "Réunion d'équipe", BLUE)
        timed(9, 12, 0, "Déjeuner Paul", GREEN)
        timed(9, 14, 0, "Dentiste", RED)
        timed(9, 17, 15, "Courses", YELLOW)
        timed(9, 18, 0, "Sport 💪", ORANGE)
        timed(9, 20, 45, "Ciné 🎬", PURPLE)
        timed(14, 10, 0, "Marché", GREEN)
        timed(14, 15, 0, "Anniversaire Max", PURPLE)
        timed(21, 9, 30, "Garage 🚗", RED)
        timed(27, 18, 30, "Apéro voisins 🍷", ORANGE)
        return events
    }
}
