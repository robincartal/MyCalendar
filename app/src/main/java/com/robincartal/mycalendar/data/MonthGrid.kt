package com.robincartal.mycalendar.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters

/**
 * La grille d'un mois : des semaines complètes, du premier jour de la semaine qui contient le 1er
 * jusqu'au dernier jour de la semaine qui contient le dernier jour du mois (4 à 6 semaines),
 * ou toujours 6 semaines si [fixedWeeks] vaut 6 (le widget garde alors la même hauteur de case d'un mois à l'autre).
 */
data class MonthGrid(
    val month: YearMonth,
    val firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    val fixedWeeks: Int? = null,
) {
    val start: LocalDate = month.atDay(1).with(TemporalAdjusters.previousOrSame(firstDayOfWeek))

    val weekCount: Int = fixedWeeks ?: run {
        val lastDayOfWeek = firstDayOfWeek.minus(1)
        val end = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(lastDayOfWeek))
        ((end.toEpochDay() - start.toEpochDay() + 1) / 7).toInt()
    }

    /** Premier jour après la grille (exclu) */
    val endExclusive: LocalDate = start.plusDays(weekCount * 7L)

    fun day(week: Int, column: Int): LocalDate = start.plusDays(week * 7L + column)

    /** La colonne d'un jour de la grille (0 à 6) */
    fun column(date: LocalDate): Int = Math.floorMod(date.toEpochDay() - start.toEpochDay(), 7L).toInt()

    fun inMonth(date: LocalDate): Boolean = YearMonth.from(date) == month

    /** Numéro de semaine ISO d'une ligne (celui de son jeudi, comme Google Agenda) */
    fun weekNumber(week: Int): Int {
        val monday = day(week, 0).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return monday.plusDays(3).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    }

    /** Les jours de la semaine dans l'ordre des colonnes (lundi d'abord par défaut) */
    val columns: List<DayOfWeek> = (0 until 7).map { firstDayOfWeek.plus(it.toLong()) }
}
