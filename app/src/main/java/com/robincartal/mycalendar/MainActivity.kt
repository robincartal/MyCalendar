package com.robincartal.mycalendar

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import com.robincartal.mycalendar.data.CalendarRepository
import com.robincartal.mycalendar.data.MonthGrid
import com.robincartal.mycalendar.data.model.CalendarInfo
import com.robincartal.mycalendar.data.model.EventInstance
import com.robincartal.mycalendar.render.DemoEvents
import com.robincartal.mycalendar.render.MonthBitmapRenderer
import com.robincartal.mycalendar.widget.MonthWidget
import com.robincartal.mycalendar.ui.WidgetPreview
import com.robincartal.mycalendar.settings.ConfigActivity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.ComponentName
import com.robincartal.mycalendar.widget.MonthWidgetReceiver
import androidx.glance.appwidget.GlanceAppWidgetManager
import com.robincartal.mycalendar.work.WidgetRefresh
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Écran de l'appli : accès à l'agenda, réglages des widgets posés, et, pour vérifier, les agendas et les événements du mois
 * avec un aperçu du rendu.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WidgetRefresh.start(this) // sans effet si elles tournent déjà
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) { DebugScreen() }
            }
        }
    }
}

@Composable
private fun DebugScreen() {
    val context = LocalContext.current
    val repository = remember { CalendarRepository(context) }
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(repository.hasPermission()) }
    var offset by remember { mutableIntStateOf(0) }
    val month = YearMonth.now().plusMonths(offset.toLong())
    var calendars by remember { mutableStateOf(emptyList<CalendarInfo>()) }
    var events by remember { mutableStateOf(emptyList<EventInstance>()) }
    var demo by remember { mutableStateOf(false) }
    // les widgets posés sur l'écran d'accueil, pour ouvrir leurs réglages
    var widgetIds by remember { mutableStateOf(emptyList<Int>()) }
    LaunchedEffect(Unit) {
        val manager = GlanceAppWidgetManager(context)
        widgetIds = manager.getGlanceIds(MonthWidget::class.java).map { manager.getAppWidgetId(it) }
    }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (ok) scope.launch { MonthWidget().updateAll(context) } // le widget peut maintenant lire l'agenda
    }

    LaunchedEffect(granted, month) {
        if (granted) {
            calendars = repository.calendars()
            val grid = MonthGrid(month)
            events = repository.instances(grid.start, grid.endExclusive)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("MyCalendar", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Widget : appui long sur l'écran d'accueil → Widgets → MyCalendar → « Agenda mois ».",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        if (!granted) {
            Text("Pour afficher vos événements, l'appli doit pouvoir lire l'agenda du téléphone (lecture seule).")
            Button(onClick = { askPermission.launch(Manifest.permission.READ_CALENDAR) }, modifier = Modifier.padding(top = 8.dp)) {
                Text("Autoriser l'accès à l'agenda")
            }
            return@Column
        }

        val calendarNames = calendars.associate { it.id to it.name }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                SectionTitle(if (widgetIds.isEmpty()) "Aucun widget posé pour l'instant" else "Mes widgets")
                // poser le widget sans passer par la liste des widgets (si le lanceur d'applis le permet)
                val pinManager = AppWidgetManager.getInstance(context)
                if (pinManager.isRequestPinAppWidgetSupported) {
                    Button(onClick = {
                        pinManager.requestPinAppWidget(ComponentName(context, MonthWidgetReceiver::class.java), null, null)
                    }) { Text("Ajouter le widget à l'écran d'accueil") }
                }
                widgetIds.forEachIndexed { index, id ->
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(context, ConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                    }) { Text("Régler le widget" + if (widgetIds.size > 1) " n° ${index + 1}" else "") }
                }
                Text(
                    "Aussi : appui long sur le widget → Reconfigurer (Android 12 et plus).",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            item { SectionTitle("Agendas (${calendars.size})") }
            items(calendars) { calendar ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    ColorDot(calendar.color)
                    Column(modifier = Modifier.padding(start = 8.dp)) {
                        Text(calendar.name + if (calendar.visible) "" else " (masqué)")
                        Text(calendar.account, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                    }
                }
            }
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                ) {
                    TextButton(onClick = { offset-- }) { Text("‹") }
                    SectionTitle(
                        month.month.getDisplayName(TextStyle.FULL, Locale.FRENCH).replaceFirstChar { it.uppercase() } +
                            " ${month.year} — ${events.size} événements (agendas visibles)"
                    )
                    TextButton(onClick = { offset++ }) { Text("›") }
                }
                Button(onClick = { scope.launch { MonthWidget().updateAll(context) } }) { Text("Mettre à jour le widget") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = demo, onCheckedChange = { demo = it })
                    Text("Aperçu avec des événements d'exemple")
                }
                WidgetPreview(MonthGrid(month), if (demo) DemoEvents.of(month) else events)
                HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
            }
            items(events) { event -> EventLine(event, calendarNames[event.calendarId] ?: "?") }
        }
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.FRENCH)
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun EventLine(event: EventInstance, calendarName: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        ColorDot(event.color)
        Column(modifier = Modifier.padding(start = 8.dp)) {
            Text(event.title.ifBlank { "(sans titre)" })
            val dates = if (event.endDate == event.startDate) event.startDate.format(dayFormat)
            else event.startDate.format(dayFormat) + " → " + event.endDate.format(dayFormat)
            val time = if (event.allDay) "toute la journée" else event.startTime!!.format(timeFormat)
            Text("$dates · $time · $calendarName", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 6.dp))
}

@Composable
private fun ColorDot(argb: Int) {
    Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(Color(argb)))
}
