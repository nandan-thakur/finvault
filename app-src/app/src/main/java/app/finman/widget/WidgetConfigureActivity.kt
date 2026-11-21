package app.finman.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.finman.ui.theme.FinManTheme

/** Public launcher configuration contains action labels only, no vault access. */
class WidgetConfigureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID ||
            AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.className != QuickActionWidget::class.java.name) {
            finish(); return
        }
        enableEdgeToEdge()
        setContent {
            FinManTheme {
                WidgetConfigureScreen(WidgetActions.load(this, id), onCancel = { finish() }) { actions ->
                    WidgetActions.save(this, id, actions)
                    QuickActionWidget.update(this, AppWidgetManager.getInstance(this), id)
                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                    finish()
                }
            }
        }
    }
}

@Composable
fun WidgetConfigureScreen(initial: List<QuickAction>, onCancel: () -> Unit, onSave: (List<QuickAction>) -> Unit) {
    var names by rememberSaveableActions(initial)
    var selected by remember { mutableIntStateOf(0) }
    val actions = names.map { QuickAction.valueOf(it) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
            TextButton(onClick = onCancel, contentPadding = PaddingValues(0.dp)) { Text("Cancel") }
            Spacer(Modifier.height(12.dp))
            Text("Your shortcuts", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Choose what each shortcut opens.", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(24.dp)).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEachIndexed { index, action ->
                    OutlinedButton(onClick = { selected = index }, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (selected == index) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)) {
                        Text(action.label, style = MaterialTheme.typography.labelMedium, maxLines = 2)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("SHORTCUT ${selected + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                QuickAction.entries.forEach { action ->
                    Row(Modifier.fillMaxWidth().clickable { names = names.toMutableList().also { it[selected] = action.name } }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = actions[selected] == action, onClick = { names = names.toMutableList().also { it[selected] = action.name } })
                        Text(if (action == QuickAction.ADD_NOTE) "Add secure note" else action.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Text("Only shortcuts appear on your home screen. Your vault stays protected by its lock.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { onSave(actions) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Save shortcuts") }
        }
    }
}

@Composable
private fun rememberSaveableActions(initial: List<QuickAction>) = androidx.compose.runtime.saveable.rememberSaveable {
    mutableStateOf(initial.map { it.name })
}
