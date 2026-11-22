package app.finman.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import app.finman.R
import kotlin.math.min

/** Uses the launcher's actual bounds. All three targets keep a square face. */
internal data class WidgetGeometry(val width: Float, val height: Float, val side: Float,
    val padding: Float, val barHeight: Float) {
    companion object {
        fun fit(width: Float, height: Float): WidgetGeometry {
            val w = width.coerceIn(120f, 1000f)
            val h = height.coerceIn(40f, 1000f)
            val pad = min(w / 30f, h / 9f).coerceAtLeast(4f)
            val side = min((w - 4 * pad) / 3, h - 2 * pad).coerceAtLeast(24f)
            return WidgetGeometry(w, h, side, pad, side + 2 * pad)
        }
    }
}

/** One local bitmap keeps circles square on RemoteViews hosts that stretch children.
 * It contains public action symbols only, never any vault content. Click targets and
 * accessibility descriptions remain real RemoteViews views over the artwork. */
internal object WidgetArtwork {
    fun render(context: Context, width: Float, height: Float, actions: List<QuickAction>, pixelBudget: Int = 1_000_000): Bitmap {
        val g = WidgetGeometry.fit(width, height)
        val scale = min(context.resources.displayMetrics.density.coerceAtMost(3f),
            kotlin.math.sqrt(pixelBudget / (g.width * g.height)))
        val bitmap = Bitmap.createBitmap((g.width * scale).toInt().coerceAtLeast(1),
            (g.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val top = (g.height - g.barHeight) / 2
        paint.color = context.getColor(R.color.widget_surface)
        canvas.drawRoundRect(RectF(0f, top, g.width, top + g.barHeight),
            g.barHeight * .29f, g.barHeight * .29f, paint)
        actions.forEachIndexed { index, action ->
            // Equal columns keep hit targets aligned with the artwork even on
            // wide, short launchers. Extra width becomes balanced spacing.
            val cx = (index + .5f) * g.width / 3
            val cy = g.height / 2
            val box = RectF(cx - g.side / 2, cy - g.side / 2, cx + g.side / 2, cy + g.side / 2)
            paint.color = context.getColor(if (index == 0) R.color.widget_primary else R.color.widget_tile)
            val radius = if (index == 0) g.side / 2 else g.side * .28f
            canvas.drawRoundRect(box, radius, radius, paint)
            val icon = context.getDrawable(action.icon)!!.mutate()
            icon.setTint(context.getColor(if (index == 0) R.color.widget_primary_ink else R.color.widget_accent))
            val size = g.side * .36f
            icon.setBounds((cx - size / 2).toInt(), (cy - size / 2).toInt(),
                (cx + size / 2).toInt(), (cy + size / 2).toInt())
            icon.draw(canvas)
        }
        return bitmap
    }
}
