package com.robincartal.mycalendar.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.robincartal.mycalendar.data.MonthGrid
import com.robincartal.mycalendar.data.model.EventInstance
import com.robincartal.mycalendar.render.MonthBitmapRenderer
import com.robincartal.mycalendar.settings.ThemeMode

/**
 * Le rendu de la grille comme sur l'écran d'accueil (format d'un widget 4 × 4 de téléphone, 380 dp de large au plus),
 * sur un fond gris pour voir la transparence.
 */
@Composable
fun WidgetPreview(
    grid: MonthGrid,
    events: List<EventInstance>,
    options: MonthBitmapRenderer.Options = MonthBitmapRenderer.Options(),
    theme: ThemeMode = ThemeMode.SYSTEM,
    opacity: Int = 100,
) {
    val context = LocalContext.current
    val dark = when (theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    BoxWithConstraints(
        modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth().aspectRatio(0.95f).padding(vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp)).background(Color(0xFF7A8088)),
    ) {
        val density = LocalDensity.current
        val width = with(density) { maxWidth.roundToPx() }
        val height = with(density) { maxHeight.roundToPx() }
        val bitmap = remember(grid, events, options, dark, opacity, width, height) {
            val renderer = MonthBitmapRenderer(context)
            val palette = if (dark) MonthBitmapRenderer.Palette.DARK else MonthBitmapRenderer.Palette.LIGHT
            renderer.composite(renderer.render(grid, events, width, height, options = options), palette, opacity).asImageBitmap()
        }
        Image(bitmap = bitmap, contentDescription = "Aperçu du widget", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
    }
}
