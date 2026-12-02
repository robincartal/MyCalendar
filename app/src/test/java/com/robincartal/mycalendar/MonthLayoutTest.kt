package com.robincartal.mycalendar

import com.robincartal.mycalendar.data.CalendarRepository
import com.robincartal.mycalendar.data.MonthGrid
import com.robincartal.mycalendar.data.model.EventInstance
import com.robincartal.mycalendar.render.Block
import com.robincartal.mycalendar.render.MonthLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.robincartal.mycalendar.settings.ThemeMode
import com.robincartal.mycalendar.settings.WidgetSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

class MonthLayoutTest {

    private val paris = ZoneId.of("Europe/Paris")

    private fun timed(title: String, date: LocalDate, hour: Int, minute: Int = 0, color: Int = 0xFF33B679.toInt()) =
        CalendarRepository.toInstance(
            eventId = title.hashCode().toLong(), title = title,
            beginMillis = date.atTime(hour, minute).atZone(paris).toInstant().toEpochMilli(),
            endMillis = date.atTime(hour + 1, minute).atZone(paris).toInstant().toEpochMilli(),
            allDay = false, calendarId = 1, color = color, zone = paris,
        )

    private fun allDay(title: String, from: LocalDate, toInclusive: LocalDate) =
        CalendarRepository.toInstance(
            eventId = title.hashCode().toLong(), title = title,
            // stockés à minuit UTC, fin exclusive (comme dans CalendarContract)
            beginMillis = from.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            endMillis = toInclusive.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            allDay = true, calendarId = 1, color = 0xFFD50000.toInt(), zone = paris,
        )

    @Test
    fun `grille de novembre 2026 - du lundi 26 octobre au dimanche 6 decembre`() {
        val grid = MonthGrid(YearMonth.of(2026, 11))
        assertEquals(LocalDate.of(2026, 10, 26), grid.start)
        assertEquals(6, grid.weekCount)
        assertEquals(LocalDate.of(2026, 12, 7), grid.endExclusive)
        assertEquals(DayOfWeek.MONDAY, grid.columns.first())
        assertEquals(LocalDate.of(2026, 11, 1), grid.day(0, 6))
    }

    @Test
    fun `fevrier 2027 commence un lundi - 4 semaines`() {
        assertEquals(4, MonthGrid(YearMonth.of(2027, 2)).weekCount)
    }

    @Test
    fun `toute la journee - lu en UTC, ne glisse pas d'un jour`() {
        val event = allDay("Congés", LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5))
        assertEquals(LocalDate.of(2026, 11, 3), event.startDate)
        assertEquals(LocalDate.of(2026, 11, 5), event.endDate)
        assertTrue(event.isBanner)
        // même résultat depuis un fuseau très décalé
        val far = CalendarRepository.toInstance(1, "x", 1_793_664_000_000, 1_793_750_400_000, true, 1, 0, ZoneId.of("America/Los_Angeles"))
        assertEquals(far.startDate, far.endDate)
    }

    @Test
    fun `evenement qui finit a minuit - un seul jour`() {
        val day = LocalDate.of(2026, 11, 10)
        val event = CalendarRepository.toInstance(
            1, "Soirée", day.atTime(22, 0).atZone(paris).toInstant().toEpochMilli(),
            day.plusDays(1).atStartOfDay(paris).toInstant().toEpochMilli(), false, 1, 0, paris,
        )
        assertEquals(day, event.endDate)
    }

    /** Les éléments visibles dans une case (bandeaux qui la couvrent compris), de haut en bas */
    private fun cell(blocks: List<Block>, week: Int, column: Int) =
        blocks.filter { it.week == week && column in it.colStart..it.colEnd }.sortedBy { it.row }.map { it.text }

    @Test
    fun `chaque case - bandeaux d'abord puis l'heure, et +N si ca deborde`() {
        val grid = MonthGrid(YearMonth.of(2026, 11))
        val day = LocalDate.of(2026, 11, 4) // mercredi de la 2e semaine
        val events = listOf(
            timed("Dentiste", day, 14, 30),
            timed("TT", day, 9),
            allDay("Congés", LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5)),
            timed("Sport", day, 18),
            timed("Ciné 🎬", day, 20),
        )
        val blocks = MonthLayoutEngine.layout(grid, events, rowsPerCell = 4, showTime = true)
        assertEquals(listOf("Congés", "9h TT", "14h30 Dentiste", "+2"), cell(blocks, 1, 2))
        assertEquals(Block.Style.MORE, blocks.first { it.text == "+2" }.style)

        // assez de place : tout s'affiche, emoji compris
        val all = MonthLayoutEngine.layout(grid, events, rowsPerCell = 8, showTime = true)
        assertEquals(5, cell(all, 1, 2).size)
        assertTrue(all.any { it.text == "20h Ciné 🎬" })
        // par défaut, pas d'heure : le nom de l'événement a toute la place
        assertEquals(listOf("Congés", "TT", "Dentiste", "+2"), cell(MonthLayoutEngine.layout(grid, events, 4), 1, 2))
    }

    @Test
    fun `bandeau continu - un seul bloc du mardi au jeudi`() {
        val grid = MonthGrid(YearMonth.of(2026, 11))
        val events = listOf(allDay("Congés", LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5)))
        val blocks = MonthLayoutEngine.layout(grid, events, 4)
        assertEquals(1, blocks.size)
        val banner = blocks.single()
        assertEquals(listOf(1, 1, 3, 0), listOf(banner.week, banner.colStart, banner.colEnd, banner.row))
        assertEquals(Block.Style.ALL_DAY, banner.style)
        assertTrue(!banner.openStart && !banner.openEnd)
    }

    @Test
    fun `bandeau sur deux semaines - coupe en deux morceaux ouverts au milieu`() {
        val grid = MonthGrid(YearMonth.of(2026, 11))
        // du samedi 7 au mardi 10 novembre
        val blocks = MonthLayoutEngine.layout(grid, listOf(allDay("Vacances 🏖️", LocalDate.of(2026, 11, 7), LocalDate.of(2026, 11, 10))), 4)
        assertEquals(2, blocks.size)
        val first = blocks.first { it.week == 1 }
        val second = blocks.first { it.week == 2 }
        assertEquals(5 to 6, first.colStart to first.colEnd)
        assertEquals(0 to 1, second.colStart to second.colEnd)
        assertTrue(first.openEnd && !first.openStart)
        assertTrue(second.openStart && !second.openEnd)
    }

    @Test
    fun `lignes des bandeaux - premiere ligne libre sur toute la duree, les plus longs d'abord`() {
        val grid = MonthGrid(YearMonth.of(2026, 11))
        val d = { n: Int -> LocalDate.of(2026, 11, n) }
        val events = listOf(
            allDay("Court", d(9), d(10)),      // lundi-mardi
            allDay("Long", d(9), d(13)),       // lundi-vendredi : même début, plus long, passe devant
            allDay("Jeudi", d(12), d(12)),     // libre en ligne 1 le jeudi
            timed("RDV", d(11), 10),           // mercredi : ligne 1 libre
        )
        val blocks = MonthLayoutEngine.layout(grid, events, 6)
        assertEquals(0, blocks.first { it.text == "Long" }.row)
        assertEquals(1, blocks.first { it.text == "Court" }.row)
        assertEquals(1, blocks.first { it.text == "Jeudi" }.row)
        assertEquals(1, blocks.first { it.text == "RDV" }.row)
    }

    @Test
    fun `debordement - le bandeau est interrompu seulement dans la case pleine`() {
        val grid = MonthGrid(YearMonth.of(2026, 11))
        val d = { n: Int -> LocalDate.of(2026, 11, n) }
        val events = listOf(
            allDay("A", d(9), d(11)),   // lundi-mercredi, ligne 0
            allDay("B", d(10), d(12)),  // mardi-jeudi, ligne 1
            timed("RDV", d(11), 10),    // mercredi, ligne 2 : la case du mercredi déborde
        )
        val blocks = MonthLayoutEngine.layout(grid, events, rowsPerCell = 2)
        assertEquals(listOf("A", "+2"), cell(blocks, 2, 2))
        val pieces = blocks.filter { it.text == "B" }.map { it.colStart to it.colEnd }.sortedBy { it.first }
        assertEquals(listOf(1 to 1, 3 to 3), pieces)
        assertTrue(blocks.first { it.text == "B" && it.colStart == 1 }.openEnd)
        assertTrue(blocks.first { it.text == "B" && it.colStart == 3 }.openStart)
    }

    @Test
    fun `grille - dimanche en premier, toujours 6 semaines, numeros de semaine`() {
        val sunday = MonthGrid(YearMonth.of(2026, 11), DayOfWeek.SUNDAY)
        assertEquals(LocalDate.of(2026, 11, 1), sunday.start)
        assertEquals(5, sunday.weekCount)
        assertEquals(DayOfWeek.SUNDAY, sunday.columns.first())
        assertEquals(6, MonthGrid(YearMonth.of(2027, 2), fixedWeeks = 6).weekCount)
        assertEquals(44, MonthGrid(YearMonth.of(2026, 11)).weekNumber(0)) // semaine du 26 octobre
        assertEquals(2, MonthGrid(YearMonth.of(2026, 11)).column(LocalDate.of(2026, 11, 4)))
    }

    @Test
    fun `reglages - relus a l'identique, valeurs par defaut et bornes`() {
        val settings = WidgetSettings(
            calendarIds = setOf(3L, 7L), fontSp = 8.5f, showTime = true, firstDayOfWeek = DayOfWeek.SUNDAY,
            weekNumbers = true, alwaysSixWeeks = true, theme = ThemeMode.DARK, opacity = 60,
        )
        val prefs = mutablePreferencesOf()
        WidgetSettings.write(prefs, settings)
        assertEquals(settings, WidgetSettings.read(prefs))
        assertEquals(WidgetSettings(), WidgetSettings.read(mutablePreferencesOf()))
        WidgetSettings.write(prefs, settings.copy(calendarIds = null))
        assertEquals(null, WidgetSettings.read(prefs).calendarIds)
        assertEquals(6, settings.grid(YearMonth.of(2027, 2)).weekCount)
    }
}
