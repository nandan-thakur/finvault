package app.finman.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import app.finman.MainActivity
import app.finman.R

enum class QuickAction(val label: String, val icon: Int, val section: Int? = null) {
    CARDS("Cards", R.drawable.widget_cards, 0),
    ADD_NOTE("Add note", R.drawable.widget_add_note),
    DOCUMENTS("Documents", R.drawable.widget_docs, 3),
    LOGINS("Logins", R.drawable.widget_logins, 1),
    IDS("IDs", R.drawable.widget_ids, 2),
    NOTES("Notes", R.drawable.widget_notes, 4),
    BANKS("Banks", R.drawable.widget_banks, 5);
    companion object {
        fun parse(value: String?): QuickAction? = entries.firstOrNull { it.name == value }
        val defaults get() = listOf(CARDS, ADD_NOTE, DOCUMENTS)
    }
}

/** Stores only action identifiers, never vault rows, names or secret values. */
object WidgetActions {
    const val EXTRA_ACTION = "app.finman.WIDGET_ACTION"
    private fun prefs(context: Context) = context.getSharedPreferences("finman_widgets", Context.MODE_PRIVATE)
    fun load(context: Context, id: Int): List<QuickAction> = QuickAction.defaults.mapIndexed { slot, fallback ->
        QuickAction.parse(prefs(context).getString("${id}_$slot", null)) ?: fallback
    }
    fun save(context: Context, id: Int, actions: List<QuickAction>) {
        require(actions.size == 3)
        check(prefs(context).edit().apply {
            actions.forEachIndexed { slot, action -> putString("${id}_$slot", action.name) }
        }.commit()) { "Could not save widget shortcuts." }
    }
    fun delete(context: Context, id: Int) {
        prefs(context).edit().apply { repeat(3) { remove("${id}_$it") } }.apply()
    }
}

class QuickActionWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(context, manager, it) }
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        update(context, manager, id, options)
    }
    override fun onDeleted(context: Context, ids: IntArray) { ids.forEach { WidgetActions.delete(context, it) } }
    override fun onRestored(context: Context, old: IntArray, new: IntArray) {
        old.zip(new).forEach { (before, after) ->
            WidgetActions.save(context, after, WidgetActions.load(context, before))
            WidgetActions.delete(context, before)
        }
    }
    companion object {
        fun views(context: Context, id: Int, actions: List<QuickAction> = WidgetActions.load(context, id),
            width: Float = 280f, height: Float = 88f, pixelBudget: Int = 1_000_000): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_quick_actions)
            val targets = listOf(R.id.widget_slot_0, R.id.widget_slot_1, R.id.widget_slot_2)
            views.setImageViewBitmap(R.id.widget_artwork, WidgetArtwork.render(context, width, height, actions, pixelBudget))
            actions.forEachIndexed { slot, action ->
                views.setContentDescription(targets[slot], action.label + ", opens FinVault")
                val intent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    data = Uri.parse("finvault://widget/$id/$slot")
                    putExtra(WidgetActions.EXTRA_ACTION, action.name)
                }
                views.setOnClickPendingIntent(targets[slot], PendingIntent.getActivity(context, id * 10 + slot,
                    intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
            return views
        }
        @Suppress("DEPRECATION")
        fun sizedViews(context: Context, id: Int, options: Bundle): RemoteViews {
            val actions = WidgetActions.load(context, id)
            if (Build.VERSION.SDK_INT >= 31) {
                val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                    ?.filter { it.width.isFinite() && it.height.isFinite() && it.width > 0 && it.height > 0 }
                    ?.distinct()?.take(16)
                if (!sizes.isNullOrEmpty()) return RemoteViews(sizes.associateWith {
                    views(context, id, actions, it.width, it.height, 1_000_000 / sizes.size)
                })
            }
            // Android's portrait range is minWidth/maxHeight; landscape is
            // maxWidth/minHeight. Some third-party launchers omit SIZES.
            val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280).coerceAtLeast(120)
            val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minW).coerceAtLeast(minW)
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 88).coerceAtLeast(40)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minH).coerceAtLeast(minH)
            return RemoteViews(views(context, id, actions, maxW.toFloat(), minH.toFloat(), 500_000),
                views(context, id, actions, minW.toFloat(), maxH.toFloat(), 500_000))
        }
        fun update(context: Context, manager: AppWidgetManager, id: Int,
            options: Bundle = manager.getAppWidgetOptions(id)) = manager.updateAppWidget(id, sizedViews(context, id, options))
    }
}
