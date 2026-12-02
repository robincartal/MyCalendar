package com.robincartal.mycalendar.settings

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.lifecycleScope
import com.robincartal.mycalendar.data.CalendarRepository
import com.robincartal.mycalendar.data.model.CalendarInfo
import com.robincartal.mycalendar.render.DemoEvents
import com.robincartal.mycalendar.ui.WidgetPreview
import com.robincartal.mycalendar.widget.MonthWidget
import com.robincartal.mycalendar.work.WidgetRefresh
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.YearMonth
import kotlin.math.roundToInt

/**
 * Les réglages d'un widget. S'ouvre quand on pose le widget, par appui long → « Reconfigurer » (Android 12+),
 * ou depuis l'appli MyCalendar.
 */
class ConfigActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appWidgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // « Annuler » à la pose du widget : le widget n'est pas ajouté
        setResult(Activity.RESULT_CANCELED, resultIntent())
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        lifecycleScope.launch {
            val glanceId = GlanceAppWidgetManager(this@ConfigActivity).getGlanceIdBy(appWidgetId)
            val saved = WidgetSettings.read(getAppWidgetState(this@ConfigActivity, PreferencesGlanceStateDefinition, glanceId))
            setContent {
                MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        SettingsScreen(saved, onCancel = { finish() }, onSave = { settings -> save(settings) })
                    }
                }
            }
        }
    }

    private fun resultIntent() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)

    private fun save(settings: WidgetSettings) {
        lifecycleScope.launch {
            val glanceId = GlanceAppWidgetManager(this@ConfigActivity).getGlanceIdBy(appWidgetId)
            updateAppWidgetState(this@ConfigActivity, glanceId) { prefs -> WidgetSettings.write(prefs, settings) }
            MonthWidget().update(this@ConfigActivity, glanceId)
            WidgetRefresh.start(this@ConfigActivity)
            setResult(Activity.RESULT_OK, resultIntent())
            finish()
        }
    }
}

@Composable
private fun SettingsScreen(saved: WidgetSettings, onCancel: () -> Unit, onSave: (WidgetSettings) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repository = remember { CalendarRepository(context) }
    var granted by remember { mutableStateOf(repository.hasPermission()) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val calendars = remember(granted) { repository.calendars() }
    val visibleIds = remember(calendars) { calendars.filter { it.visible }.map { it.id }.toSet() }

    var settings by remember { mutableStateOf(saved) }
    // agendas cochés : ceux du réglage, sinon ceux qui sont visibles dans l'appli Agenda
    var selected by remember(calendars) { mutableStateOf(saved.calendarIds ?: visibleIds) }
    val scope = rememberCoroutineScope()

    val month = YearMonth.now()
    val grid = settings.grid(month)
    val events = remember(granted, selected, grid) { if (granted) repository.instances(grid.start, grid.endExclusive, selected) else emptyList() }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Réglages du widget", style = MaterialTheme.typography.headlineSmall)

        WidgetPreview(
            grid = grid,
            events = if (events.isEmpty()) DemoEvents.of(month) else events,
            options = settings.renderOptions,
            theme = settings.theme,
            opacity = settings.opacity,
        )
        if (events.isEmpty()) {
            Text("Aperçu avec des événements d'exemple (aucun événement ce mois-ci dans les agendas choisis).",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }

        Section("Agendas affichés")
        if (!granted) {
            Text("MyCalendar doit pouvoir lire l'agenda du téléphone (lecture seule).")
            Button(onClick = { askPermission.launch(Manifest.permission.READ_CALENDAR) }) { Text("Autoriser l'accès à l'agenda") }
        } else {
            Row {
                TextButton(onClick = { selected = calendars.map { it.id }.toSet() }) { Text("Tous") }
                TextButton(onClick = { selected = emptySet() }) { Text("Aucun") }
            }
            calendars.groupBy { it.account }.forEach { (account, list) ->
                Text(account.ifBlank { "Sur le téléphone" }, style = MaterialTheme.typography.labelMedium, color = Color.Gray,
                    modifier = Modifier.padding(top = 6.dp))
                list.forEach { calendar ->
                    CalendarRow(calendar, checked = calendar.id in selected) { on ->
                        selected = if (on) selected + calendar.id else selected - calendar.id
                    }
                }
            }
        }

        Section("Texte des événements : ${"%.1f".format(settings.fontSp).replace(".0", "").replace('.', ',')} sp")
        Slider(
            value = settings.fontSp,
            onValueChange = { settings = settings.copy(fontSp = (it * 2).roundToInt() / 2f) },
            valueRange = WidgetSettings.MIN_FONT..WidgetSettings.MAX_FONT,
            steps = ((WidgetSettings.MAX_FONT - WidgetSettings.MIN_FONT) * 2).toInt() - 1,
        )
        Text("Plus petit : plus d'événements par jour.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)

        SwitchRow("Afficher l'heure des événements", settings.showTime) { settings = settings.copy(showTime = it) }
        SwitchRow("Numéros de semaine", settings.weekNumbers) { settings = settings.copy(weekNumbers = it) }
        SwitchRow("Toujours 6 semaines (même hauteur de case chaque mois)", settings.alwaysSixWeeks) { settings = settings.copy(alwaysSixWeeks = it) }

        Section("Premier jour de la semaine")
        Choices(listOf(DayOfWeek.MONDAY to "Lundi", DayOfWeek.SUNDAY to "Dimanche"), settings.firstDayOfWeek) {
            settings = settings.copy(firstDayOfWeek = it)
        }

        Section("Thème")
        Choices(ThemeMode.entries.map { it to it.label }, settings.theme) { settings = settings.copy(theme = it) }

        Section("Opacité du fond : ${settings.opacity} %")
        Slider(
            value = settings.opacity.toFloat(),
            onValueChange = { settings = settings.copy(opacity = (it / 5).roundToInt() * 5) },
            valueRange = 0f..100f,
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onCancel) { Text("Annuler") }
            Button(onClick = {
                // tous les agendas visibles cochés : on garde « les agendas visibles », qui suit les nouveaux agendas
                val ids = if (selected == visibleIds) null else selected
                scope.launch { onSave(settings.copy(calendarIds = ids)) }
            }) { Text("Enregistrer") }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun Section(title: String) {
    Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@Composable
private fun CalendarRow(calendar: CalendarInfo, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) },
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(Color(calendar.color)))
        Text(calendar.name, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> Choices(options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == chosen, onClick = { onChoose(value) }, label = { Text(label) })
        }
    }
}
