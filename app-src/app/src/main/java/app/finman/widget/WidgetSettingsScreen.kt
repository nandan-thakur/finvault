package app.finman.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.finman.ui.fresh.BackTopBar
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** Launcher-independent entry, reached only inside the unlocked settings shell. */
@Composable
fun WidgetSettingsRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    fun placedWidgets(): List<Pair<Int, List<QuickAction>>> =
        AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, QuickActionWidget::class.java))
            .sorted().map { it to WidgetActions.load(context, it) }
    var widgets by remember { mutableStateOf(placedWidgets()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) widgets = placedWidgets()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    WidgetSettingsScreen(widgets, onBack) { id ->
        context.startActivity(Intent(context, WidgetConfigureActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
    }
}

@Composable
fun WidgetSettingsScreen(
    widgets: List<Pair<Int, List<QuickAction>>>,
    onBack: () -> Unit,
    onConfigure: (Int) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        BackTopBar(onBack = onBack, crumb = "Settings")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            Text("Home-screen widgets", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            Text("Choose a strip to change its three shortcuts. No vault contents appear on your home screen.")
            Spacer(Modifier.height(24.dp))
            if (widgets.isEmpty()) {
                Text("No widgets added yet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("Add the FinVault widget from your home screen's widget picker, then return here to customize it.")
            }
            widgets.forEachIndexed { index, (id, actions) ->
                Card(Modifier.fillMaxWidth().padding(bottom = 12.dp).clickable { onConfigure(id) }) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Shortcut strip ${index + 1}", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(actions.joinToString(" · ") { it.label }, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(12.dp))
                        Text("Customize shortcuts", color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(Modifier.height(96.dp))
        }
    }
}
