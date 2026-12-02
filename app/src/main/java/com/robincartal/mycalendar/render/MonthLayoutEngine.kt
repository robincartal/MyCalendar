package com.robincartal.mycalendar.render

import com.robincartal.mycalendar.data.MonthGrid
import com.robincartal.mycalendar.data.model.EventInstance
import java.time.LocalDate
import java.time.LocalTime

/** Un élément à dessiner dans la grille : un événement (ou « +N ») sur une ligne d'une semaine, sur une ou plusieurs colonnes. */
data class Block(
    val week: Int,
    val colStart: Int,
    /** Dernière colonne (comprise) : plus loin que colStart pour un bandeau sur plusieurs jours */
    val colEnd: Int,
    val row: Int,
    val text: String,
    val color: Int,
    val style: Style,
    /** Le bandeau continue avant cette colonne (semaine précédente, ou case masquée par « +N ») : bord droit, sans arrondi */
    val openStart: Boolean = false,
    /** Le bandeau continue après cette colonne */
    val openEnd: Boolean = false,
) {
    enum class Style { ALL_DAY, TIMED, MORE }
}

/**
 * Place les événements dans les cases du mois, semaine par semaine, comme la vue mois de Google Agenda :
 * 1. les bandeaux (journée entière ou plusieurs jours), coupés par semaine, prennent chacun la première ligne libre sur
 *    toute leur durée ; les premiers arrivés, puis les plus longs, d'abord ;
 * 2. les événements horaires, dans l'ordre de l'heure, prennent les lignes restantes de leur jour ;
 * 3. une case qui n'a pas assez de lignes garde les premières et remplace la dernière par « +N » ; un bandeau qui
 *    traverse cette case y est interrompu, et reste visible dans les autres.
 */
object MonthLayoutEngine {

    private class Placed(val colStart: Int, val colEnd: Int, val row: Int, val event: EventInstance, val day: LocalDate)

    fun layout(grid: MonthGrid, events: List<EventInstance>, rowsPerCell: Int, showTime: Boolean = false): List<Block> {
        if (rowsPerCell <= 0) return emptyList()
        val blocks = mutableListOf<Block>()
        for (week in 0 until grid.weekCount) {
            val weekStart = grid.day(week, 0)
            val weekEnd = grid.day(week, 6)
            val used = Array(7) { sortedSetOf<Int>() } // lignes occupées dans chaque colonne
            val placed = mutableListOf<Placed>()

            // 1. bandeaux
            val banners = events
                .filter { it.isBanner && !it.endDate.isBefore(weekStart) && !it.startDate.isAfter(weekEnd) }
                .sortedWith(
                    compareBy<EventInstance> { it.startDate }
                        .thenByDescending { it.endDate.toEpochDay() - it.startDate.toEpochDay() }
                        .thenBy { it.beginMillis }
                        .thenBy { it.title }
                )
            for (event in banners) {
                val from = grid.column(maxOf(event.startDate, weekStart))
                val to = grid.column(minOf(event.endDate, weekEnd))
                var row = 0
                while ((from..to).any { row in used[it] }) row++
                for (column in from..to) used[column] += row
                placed += Placed(from, to, row, event, weekStart)
            }

            // 2. événements horaires
            for (column in 0 until 7) {
                val day = weekStart.plusDays(column.toLong())
                val timed = events.filter { !it.isBanner && it.startDate == day }.sortedWith(compareBy({ it.beginMillis }, { it.title }))
                for (event in timed) {
                    var row = 0
                    while (row in used[column]) row++
                    used[column] += row
                    placed += Placed(column, column, row, event, day)
                }
            }

            // 3. débordement : dans une case trop pleine, la dernière ligne visible devient « +N »
            val last = rowsPerCell - 1
            val overflow = BooleanArray(7) { column -> used[column].any { it > last } }
            fun visible(row: Int, column: Int) = row < last || (row == last && !overflow[column])

            for (item in placed) {
                val event = item.event
                val text = if (event.isBanner) event.title.ifBlank { "(sans titre)" } else label(event, item.day, showTime)
                val style = if (event.isBanner) Block.Style.ALL_DAY else Block.Style.TIMED
                // les colonnes où l'élément se voit, en morceaux continus
                var runStart = -1
                for (column in item.colStart..item.colEnd + 1) {
                    val shown = column <= item.colEnd && visible(item.row, column)
                    if (shown && runStart < 0) runStart = column
                    if (!shown && runStart >= 0) {
                        val runEnd = column - 1
                        blocks += Block(
                            week = week, colStart = runStart, colEnd = runEnd, row = item.row, text = text,
                            color = event.color, style = style,
                            openStart = runStart > item.colStart || (runStart == item.colStart && event.startDate < weekStart),
                            openEnd = runEnd < item.colEnd || (runEnd == item.colEnd && event.endDate > weekEnd),
                        )
                        runStart = -1
                    }
                }
            }
            for (column in 0 until 7) {
                if (!overflow[column]) continue
                val hidden = used[column].count { it >= last }
                blocks += Block(week, column, column, last, "+$hidden", 0, Block.Style.MORE)
            }
        }
        return blocks
    }

    /** Le texte d'un événement horaire : son titre, précédé de l'heure si on l'a demandé. */
    fun label(event: EventInstance, day: LocalDate, showTime: Boolean): String {
        val title = event.title.ifBlank { "(sans titre)" }
        val time = event.startTime
        return if (showTime && time != null && day == event.startDate) timeLabel(time) + " " + title else title
    }

    /** « 9h », « 9h30 » : court, comme on l'écrit en français */
    fun timeLabel(time: LocalTime): String =
        if (time.minute == 0) "${time.hour}h" else "${time.hour}h" + time.minute.toString().padStart(2, '0')
}
