package com.robincartal.mycalendar.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import androidx.core.graphics.ColorUtils
import com.robincartal.mycalendar.data.MonthGrid
import com.robincartal.mycalendar.data.model.EventInstance
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Dessine le mois : en-tête des jours, numéros, événements. Un dessin libre (Canvas) permet un texte petit et dense,
 * les couleurs et les emojis des événements, et des bandeaux continus sur plusieurs jours, ce que les vues de widget
 * ne permettent pas.
 *
 * Le dessin est fait en trois calques pour suivre le thème clair ou sombre du téléphone sans être redessiné :
 * - [Layers.colors] : ce qui ne change pas avec le thème (événements, cercle d'aujourd'hui), sur fond transparent ;
 * - [Layers.ink] : le texte principal (numéros des jours), un masque que le widget colore selon le thème ;
 * - [Layers.muted] : le texte secondaire (lettres des jours, jours hors du mois, numéros de semaine, « +N ») et les
 *   traits de la grille, un masque coloré lui aussi selon le thème.
 */
class MonthBitmapRenderer(private val context: Context) {

    data class Options(
        /** Taille du texte des événements, en sp */
        val fontSp: Float = 9f,
        /** L'heure devant les événements horaires : non par défaut, le nom de l'événement a besoin de la place */
        val showTime: Boolean = false,
        /** Une colonne à gauche avec le numéro de chaque semaine */
        val weekNumbers: Boolean = false,
    )

    /** Les trois calques du mois (voir la description de la classe) */
    class Layers(val colors: Bitmap, val ink: Bitmap, val muted: Bitmap)

    /** Les couleurs d'un thème : fond, texte principal, texte secondaire */
    data class Palette(val background: Int, val ink: Int, val muted: Int) {
        companion object {
            val LIGHT = Palette(background = 0xFFFFFFFF.toInt(), ink = 0xFF1F1F1F.toInt(), muted = 0xFF80868B.toInt())
            val DARK = Palette(background = 0xFF1E1F20.toInt(), ink = 0xFFE3E3E3.toInt(), muted = 0xFF9AA0A6.toInt())
        }
    }

    private val metrics = context.resources.displayMetrics
    private fun dp(value: Float) = value * metrics.density
    private fun sp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, metrics)

    private val todayColor = 0xFF1A73E8.toInt()
    /** Les traits de la grille : le texte secondaire, très atténué */
    private val gridLineAlpha = 70

    /** Hauteur de l'en-tête des jours (L M M J V S D), en pixels : les zones cliquables du widget commencent dessous */
    fun headerHeight(options: Options = Options()): Float = sp(options.fontSp) * 2.1f

    /** Largeur de la colonne des numéros de semaine, en pixels (0 sans elle) */
    fun weekNumberWidth(options: Options = Options()): Float = if (options.weekNumbers) sp(options.fontSp) * 2.0f else 0f

    /**
     * @param width largeur du dessin en pixels
     * @param height hauteur du dessin en pixels
     */
    fun render(
        grid: MonthGrid,
        events: List<EventInstance>,
        width: Int,
        height: Int,
        today: LocalDate = LocalDate.now(),
        options: Options = Options(),
    ): Layers {
        val w = max(1, width)
        val h = max(1, height)
        // les masques n'ont qu'une valeur par pixel (ALPHA_8) : 4 fois plus légers, la mémoire des widgets est comptée
        val layers = Layers(
            colors = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888),
            ink = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8),
            muted = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8),
        )
        val colors = Canvas(layers.colors)
        val ink = Canvas(layers.ink)
        val muted = Canvas(layers.muted)
        val opaque = 0xFF000000.toInt() // dans un masque, seule l'opacité compte

        val fontPx = sp(options.fontSp)
        val headerHeight = headerHeight(options)
        val left = weekNumberWidth(options)
        val cellWidth = (w - left) / 7f
        val cellHeight = (h - headerHeight) / grid.weekCount
        val dayNumberHeight = fontPx * 1.9f
        val rowHeight = fontPx * 1.38f
        val rowsPerCell = max(0, floor((cellHeight - dayNumberHeight - dp(1f)) / rowHeight).toInt())
        fun x(column: Int) = left + column * cellWidth

        val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = fontPx }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)

        // en-tête : L M M J V S D
        text.color = opaque
        text.typeface = Typeface.DEFAULT_BOLD
        text.textAlign = Paint.Align.CENTER
        grid.columns.forEachIndexed { column, dayOfWeek ->
            val name = dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.FRENCH).uppercase()
            muted.drawText(name, x(column) + cellWidth / 2, headerHeight * 0.68f, text)
        }

        // traits de la grille
        fill.color = opaque
        fill.alpha = gridLineAlpha
        fill.strokeWidth = max(1f, dp(0.5f))
        for (week in 0..grid.weekCount) {
            val y = headerHeight + week * cellHeight
            muted.drawLine(0f, y, w.toFloat(), y, fill)
        }
        for (column in (if (left > 0) 0 else 1) until 7) {
            muted.drawLine(x(column), headerHeight, x(column), h.toFloat(), fill)
        }
        fill.alpha = 255

        // numéros de semaine
        if (left > 0) {
            text.textSize = fontPx * 0.9f
            text.typeface = Typeface.DEFAULT
            for (week in 0 until grid.weekCount) {
                val cy = headerHeight + week * cellHeight + dayNumberHeight / 2
                muted.drawText(grid.weekNumber(week).toString(), left / 2, cy - (text.descent() + text.ascent()) / 2, text)
            }
        }

        // numéros des jours : cercle bleu pour aujourd'hui, texte secondaire hors du mois
        text.textSize = fontPx * 1.1f
        for (week in 0 until grid.weekCount) {
            for (column in 0 until 7) {
                val day = grid.day(week, column)
                val cx = x(column) + cellWidth / 2
                val cy = headerHeight + week * cellHeight + dayNumberHeight / 2
                val number = day.dayOfMonth.toString()
                if (day == today) {
                    fill.color = todayColor
                    colors.drawCircle(cx, cy, min(dayNumberHeight * 0.46f, cellWidth * 0.4f), fill)
                    text.color = 0xFFFFFFFF.toInt()
                    text.typeface = Typeface.DEFAULT_BOLD
                    colors.drawText(number, cx, cy - (text.descent() + text.ascent()) / 2, text)
                } else {
                    text.color = opaque
                    text.typeface = Typeface.DEFAULT
                    (if (grid.inMonth(day)) ink else muted).drawText(number, cx, cy - (text.descent() + text.ascent()) / 2, text)
                }
            }
        }

        // événements et bandeaux
        text.textSize = fontPx
        text.textAlign = Paint.Align.LEFT
        val inset = dp(1.5f)
        val radius = dp(3f)
        val padding = dp(3f)
        val rect = RectF()
        for (block in MonthLayoutEngine.layout(grid, events, rowsPerCell, options.showTime)) {
            // un bandeau qui continue avant ou après touche le bord de la case
            val l = x(block.colStart) + if (block.openStart) 0f else inset
            val r = x(block.colEnd + 1) - if (block.openEnd) 0f else inset
            val top = headerHeight + block.week * cellHeight + dayNumberHeight + block.row * rowHeight
            rect.set(l, top, r, top + rowHeight - dp(1f))
            val available = rect.width() - 2 * padding
            if (available <= 0) continue
            val target: Canvas
            if (block.style == Block.Style.MORE) {
                target = muted
                text.color = opaque
                text.typeface = Typeface.DEFAULT_BOLD
            } else {
                target = colors
                fill.color = block.color or opaque
                colors.drawRoundRect(rect, radius, radius, fill)
                // côtés qui continuent : angles droits
                if (block.openStart) colors.drawRect(rect.left, rect.top, rect.left + radius, rect.bottom, fill)
                if (block.openEnd) colors.drawRect(rect.right - radius, rect.top, rect.right, rect.bottom, fill)
                text.color = contrastOn(block.color)
                text.typeface = Typeface.DEFAULT
            }
            val shown = TextUtils.ellipsize(block.text, text, available, TextUtils.TruncateAt.END).toString()
            val baseline = rect.centerY() - (text.descent() + text.ascent()) / 2
            target.drawText(shown, rect.left + padding, baseline, text)
        }
        return layers
    }

    /** Les calques réunis en une image, dans un thème, avec un fond plus ou moins opaque (aperçus de l'appli) */
    fun composite(layers: Layers, palette: Palette, opacity: Int = 100): Bitmap {
        val result = Bitmap.createBitmap(layers.colors.width, layers.colors.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(ColorUtils.setAlphaComponent(palette.background, opacity.coerceIn(0, 100) * 255 / 100))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = PorterDuffColorFilter(palette.muted, PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(layers.muted, 0f, 0f, paint)
        paint.colorFilter = PorterDuffColorFilter(palette.ink, PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(layers.ink, 0f, 0f, paint)
        paint.colorFilter = null
        canvas.drawBitmap(layers.colors, 0f, 0f, paint)
        return result
    }

    /** Texte blanc sur une couleur foncée, noir sur une couleur claire */
    private fun contrastOn(color: Int): Int =
        if (ColorUtils.calculateLuminance(color or 0xFF000000.toInt()) > 0.5) 0xFF1F1F1F.toInt() else 0xFFFFFFFF.toInt()
}
