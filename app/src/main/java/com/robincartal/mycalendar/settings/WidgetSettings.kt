package com.robincartal.mycalendar.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.robincartal.mycalendar.data.MonthGrid
import com.robincartal.mycalendar.render.MonthBitmapRenderer
import java.time.DayOfWeek
import java.time.YearMonth

enum class ThemeMode(val label: String) { SYSTEM("Système"), LIGHT("Clair"), DARK("Sombre") }

/**
 * Les réglages d'un widget. Chaque widget a les siens, gardés dans son état Glance (un DataStore par widget) :
 * on peut poser deux widgets avec des agendas différents.
 */
data class WidgetSettings(
    /** Agendas affichés ; null : ceux qui sont visibles dans l'appli Agenda */
    val calendarIds: Set<Long>? = null,
    /** Taille du texte des événements, en sp (7 à 12) */
    val fontSp: Float = 9f,
    val showTime: Boolean = false,
    val firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    val weekNumbers: Boolean = false,
    /** Toujours 6 semaines (cases de même hauteur d'un mois à l'autre), sinon 4 à 6 selon le mois */
    val alwaysSixWeeks: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Opacité du fond, en % (0 : transparent) */
    val opacity: Int = 100,
) {
    val renderOptions: MonthBitmapRenderer.Options
        get() = MonthBitmapRenderer.Options(fontSp = fontSp, showTime = showTime, weekNumbers = weekNumbers)

    fun grid(month: YearMonth) = MonthGrid(month, firstDayOfWeek, if (alwaysSixWeeks) 6 else null)

    companion object {
        const val MIN_FONT = 7f
        const val MAX_FONT = 12f

        private val CALENDARS = stringSetPreferencesKey("calendars")
        private val FONT = floatPreferencesKey("font")
        private val SHOW_TIME = booleanPreferencesKey("showTime")
        private val FIRST_DAY = stringPreferencesKey("firstDay")
        private val WEEK_NUMBERS = booleanPreferencesKey("weekNumbers")
        private val SIX_WEEKS = booleanPreferencesKey("sixWeeks")
        private val THEME = stringPreferencesKey("theme")
        private val OPACITY = intPreferencesKey("opacity")

        fun read(prefs: Preferences): WidgetSettings {
            val default = WidgetSettings()
            return WidgetSettings(
                calendarIds = prefs[CALENDARS]?.mapNotNull { it.toLongOrNull() }?.toSet(),
                fontSp = (prefs[FONT] ?: default.fontSp).coerceIn(MIN_FONT, MAX_FONT),
                showTime = prefs[SHOW_TIME] ?: default.showTime,
                firstDayOfWeek = prefs[FIRST_DAY]?.let { runCatching { DayOfWeek.valueOf(it) }.getOrNull() } ?: default.firstDayOfWeek,
                weekNumbers = prefs[WEEK_NUMBERS] ?: default.weekNumbers,
                alwaysSixWeeks = prefs[SIX_WEEKS] ?: default.alwaysSixWeeks,
                theme = prefs[THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: default.theme,
                opacity = (prefs[OPACITY] ?: default.opacity).coerceIn(0, 100),
            )
        }

        fun write(prefs: MutablePreferences, settings: WidgetSettings) {
            if (settings.calendarIds == null) prefs.remove(CALENDARS)
            else prefs[CALENDARS] = settings.calendarIds.map { it.toString() }.toSet()
            prefs[FONT] = settings.fontSp
            prefs[SHOW_TIME] = settings.showTime
            prefs[FIRST_DAY] = settings.firstDayOfWeek.name
            prefs[WEEK_NUMBERS] = settings.weekNumbers
            prefs[SIX_WEEKS] = settings.alwaysSixWeeks
            prefs[THEME] = settings.theme.name
            prefs[OPACITY] = settings.opacity
        }
    }
}
