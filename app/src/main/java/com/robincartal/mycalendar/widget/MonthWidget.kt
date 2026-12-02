package com.robincartal.mycalendar.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity as actionStartIntent
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider as FixedColor
import com.robincartal.mycalendar.MainActivity
import com.robincartal.mycalendar.data.CalendarRepository
import com.robincartal.mycalendar.data.MonthGrid
import com.robincartal.mycalendar.render.MonthBitmapRenderer
import com.robincartal.mycalendar.settings.ThemeMode
import com.robincartal.mycalendar.settings.WidgetSettings
import com.robincartal.mycalendar.work.WidgetRefresh
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Le widget « Agenda mois » : une barre (‹ mois › + ↻), puis la grille dessinée en image à la taille exacte du widget.
 * Par-dessus l'image, une case transparente par jour : la toucher ouvre Google Agenda à cette date.
 * Le mois affiché et les réglages (ConfigActivity) sont gardés pour chaque widget (état Glance).
 */
class MonthWidget : GlanceAppWidget() {

    // taille exacte du widget : le dessin est fait au pixel près, et refait quand on le redimensionne
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { Content() }
    }

    /** Les couleurs du widget selon son thème : jour / nuit pour suivre le téléphone, ou fixes */
    private class Colors(val background: androidx.glance.unit.ColorProvider, val ink: androidx.glance.unit.ColorProvider,
                         val muted: androidx.glance.unit.ColorProvider, val accent: androidx.glance.unit.ColorProvider)

    private fun colors(settings: WidgetSettings): Colors {
        val light = MonthBitmapRenderer.Palette.LIGHT
        val dark = MonthBitmapRenderer.Palette.DARK
        val alpha = settings.opacity / 100f
        fun bg(p: MonthBitmapRenderer.Palette) = Color(p.background).copy(alpha = alpha)
        val lightAccent = Color(0xFF1A73E8)
        val darkAccent = Color(0xFF8AB4F8)
        return when (settings.theme) {
            ThemeMode.SYSTEM -> Colors(
                ColorProvider(day = bg(light), night = bg(dark)),
                ColorProvider(day = Color(light.ink), night = Color(dark.ink)),
                ColorProvider(day = Color(light.muted), night = Color(dark.muted)),
                ColorProvider(day = lightAccent, night = darkAccent),
            )
            ThemeMode.LIGHT -> Colors(FixedColor(bg(light)), FixedColor(Color(light.ink)), FixedColor(Color(light.muted)), FixedColor(lightAccent))
            ThemeMode.DARK -> Colors(FixedColor(bg(dark)), FixedColor(Color(dark.ink)), FixedColor(Color(dark.muted)), FixedColor(darkAccent))
        }
    }

    @Composable
    private fun Content() {
        val context = LocalContext.current
        val size = LocalSize.current
        val state = currentState<Preferences>()
        state[REFRESHED_KEY] // lu pour que ↻ redessine le widget
        val settings = WidgetSettings.read(state)
        val colors = colors(settings)
        val month = state[MONTH_KEY]?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.now()
        val grid = settings.grid(month)
        val repository = CalendarRepository(context)
        val granted = repository.hasPermission()
        // relu à chaque mise à jour du widget (changement de mois, agenda modifié…) : quelques millisecondes
        val events = if (granted) repository.instances(grid.start, grid.endExclusive, settings.calendarIds) else emptyList()
        val title = month.month.getDisplayName(JavaTextStyle.FULL_STANDALONE, Locale.FRENCH)
            .replaceFirstChar { it.uppercase() } + " " + month.year

        Column(modifier = GlanceModifier.fillMaxSize().background(colors.background).cornerRadius(16.dp)) {
            val bar = BarSize.of(size)
            TopBar(context, title, isCurrent = month == YearMonth.now(), colors, bar)
            if (!granted) {
                Box(
                    modifier = GlanceModifier.fillMaxSize().padding(16.dp).clickable(actionStartActivity<MainActivity>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Touchez ici pour autoriser MyCalendar à lire l'agenda.", style = TextStyle(fontSize = 13.sp, color = colors.ink))
                }
                return@Column
            }
            val renderer = MonthBitmapRenderer(context)
            val options = settings.renderOptions
            val gridWidth = size.width
            val gridHeight = size.height - bar.height
            val layers = renderer.render(grid, events, pixels(context, gridWidth.value), pixels(context, gridHeight.value), LocalDate.now(), options)
            val density = context.resources.displayMetrics.density
            Box(modifier = GlanceModifier.fillMaxSize()) {
                // texte secondaire et grille, puis texte principal : des masques colorés selon le thème ; puis les événements
                Image(
                    provider = ImageProvider(layers.muted),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    colorFilter = ColorFilter.tint(colors.muted),
                    modifier = GlanceModifier.fillMaxSize(),
                )
                Image(
                    provider = ImageProvider(layers.ink),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    colorFilter = ColorFilter.tint(colors.ink),
                    modifier = GlanceModifier.fillMaxSize(),
                )
                Image(
                    provider = ImageProvider(layers.colors),
                    contentDescription = "Agenda de $title",
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxSize(),
                )
                DayTargets(
                    context, grid,
                    headerHeight = (renderer.headerHeight(options) / density).dp,
                    leftInset = (renderer.weekNumberWidth(options) / density).dp,
                )
            }
        }
    }

    /** ‹  Novembre 2026  ›  +  ↻ : changer de mois (le titre revient au mois en cours), nouvel événement, actualiser. */
    @Composable
    private fun TopBar(context: Context, title: String, isCurrent: Boolean, colors: Colors, bar: BarSize) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().height(bar.height),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarButton("‹", actionRunCallback<ChangeMonthAction>(actionParametersOf(DELTA_KEY to -1)), colors, bar.button, 22 * bar.scale)
            Text(
                title + if (isCurrent) "" else "  ·  aujourd'hui",
                style = TextStyle(fontSize = (15 * bar.textScale).sp, fontWeight = FontWeight.Bold, color = colors.ink, textAlign = TextAlign.Center),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight().clickable(actionRunCallback<ChangeMonthAction>(actionParametersOf(DELTA_KEY to 0))),
            )
            BarButton("›", actionRunCallback<ChangeMonthAction>(actionParametersOf(DELTA_KEY to 1)), colors, bar.button, 22 * bar.scale)
            BarButton("+", actionStartIntent(newEvent(context)), colors, bar.button, 22 * bar.scale)
            BarButton("↻", actionRunCallback<RefreshAction>(), colors, bar.button, 19 * bar.scale)
        }
    }

    @Composable
    private fun BarButton(label: String, action: Action, colors: Colors, width: Dp, fontSize: Float) {
        Box(
            modifier = GlanceModifier.width(width).fillMaxHeight().clickable(action),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = TextStyle(fontSize = fontSize.sp, fontWeight = FontWeight.Bold, color = colors.accent))
        }
    }

    /**
     * Taille de la barre du haut selon le widget : environ 8 % de sa hauteur, de 44 dp (au moins la taille d'un doigt) à
     * 64 dp sur un grand widget ; boutons aussi larges que hauts, sans prendre plus de la moitié de la largeur.
     */
    private class BarSize(val height: Dp, val button: Dp, val scale: Float, val textScale: Float) {
        companion object {
            private val MIN = 44.dp
            private val MAX = 64.dp
            fun of(size: androidx.compose.ui.unit.DpSize): BarSize {
                val height = (size.height * 0.08f).coerceIn(MIN, MAX)
                val button = minOf(height, size.width * 0.125f)
                val scale = height / MIN
                return BarSize(height, button, scale, minOf(scale, 1.3f))
            }
        }
    }

    /** Une case transparente par jour, alignée sur le dessin : la toucher ouvre Google Agenda à cette date. */
    @Composable
    private fun DayTargets(context: Context, grid: MonthGrid, headerHeight: Dp, leftInset: Dp) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Spacer(modifier = GlanceModifier.height(headerHeight))
            for (week in 0 until grid.weekCount) {
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                    if (leftInset > 0.dp) Spacer(modifier = GlanceModifier.width(leftInset))
                    for (column in 0 until 7) {
                        Box(
                            modifier = GlanceModifier.defaultWeight().fillMaxHeight()
                                .clickable(actionStartIntent(openCalendarAt(context, grid.day(week, column)))),
                        ) {}
                    }
                }
            }
        }
    }

    /**
     * Taille en pixels, plafonnée : un widget ne peut pas transporter une image plus grande que l'écran (limite mémoire
     * des widgets). Au-delà, l'image est dessinée plus petite et agrandie à l'affichage.
     */
    private fun pixels(context: Context, dp: Float): Int {
        val metrics = context.resources.displayMetrics
        val limit = min(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1) * 2
        return (dp * metrics.density).roundToInt().coerceIn(1, limit)
    }

    companion object {
        /** Le mois affiché par ce widget (« 2026-11 ») ; absent : le mois en cours */
        val MONTH_KEY = stringPreferencesKey("month")
        val DELTA_KEY = ActionParameters.Key<Int>("delta")
        /** Heure de la dernière actualisation demandée par ↻ : la changer fait relire l'agenda et redessiner */
        val REFRESHED_KEY = longPreferencesKey("refreshed")

        private const val GOOGLE_CALENDAR = "com.google.android.calendar"

        /** Google Agenda s'il est installé, sinon l'appli Agenda par défaut */
        private fun preferGoogle(context: Context, intent: Intent): Intent {
            val google = Intent(intent).setPackage(GOOGLE_CALENDAR)
            return if (google.resolveActivity(context.packageManager) != null) google else intent
        }

        /** Ouvre l'appli Agenda au jour donné, à 9 h. */
        fun openCalendarAt(context: Context, day: LocalDate): Intent {
            val millis = day.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val uri: Uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(millis.toString()).build()
            return preferGoogle(context, Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        /** Nouvel événement dans l'appli Agenda (le widget lui-même ne modifie jamais l'agenda) */
        fun newEvent(context: Context): Intent =
            preferGoogle(context, Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** ‹ et › : mois précédent ou suivant ; delta 0 : retour au mois en cours. */
class ChangeMonthAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val delta = parameters[MonthWidget.DELTA_KEY] ?: 0
        updateAppWidgetState(context, glanceId) { prefs ->
            if (delta == 0) prefs.remove(MonthWidget.MONTH_KEY)
            else {
                val shown = prefs[MonthWidget.MONTH_KEY]?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.now()
                prefs[MonthWidget.MONTH_KEY] = shown.plusMonths(delta.toLong()).toString()
            }
        }
        MonthWidget().update(context, glanceId)
    }
}

/** ↻ : relit l'agenda et redessine ce widget tout de suite. */
class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs -> prefs[MonthWidget.REFRESHED_KEY] = System.currentTimeMillis() }
        MonthWidget().update(context, glanceId)
        WidgetRefresh.start(context) // au cas où les mises à jour automatiques auraient été arrêtées par le téléphone
    }
}

class MonthWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonthWidget()

    /** Premier widget posé : les mises à jour automatiques démarrent */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefresh.start(context)
    }

    /** Mise à jour du système (redémarrage, nouvelle version de l'appli…) : on s'assure qu'elles tournent */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetRefresh.start(context)
    }

    /** Dernier widget retiré : plus de mises à jour */
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetRefresh.stop(context)
    }
}
