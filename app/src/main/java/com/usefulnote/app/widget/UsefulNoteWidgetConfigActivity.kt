package com.usefulnote.app.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.usefulnote.app.data.NotebookRepository
import com.usefulnote.app.model.Notebook
import com.usefulnote.app.ui.theme.UsefulNoteTheme

/**
 * Configuration activity launched when the user places a UsefulNote widget on their Android home screen.
 * Allows selecting Recent Notes, a specific Folder, or a direct Notebook shortcut.
 */
class UsefulNoteWidgetConfigActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val repository = NotebookRepository(applicationContext)

        setContent {
            var notebooks by remember { mutableStateOf<List<Notebook>>(emptyList()) }
            var folders by remember { mutableStateOf<List<String>>(emptyList()) }

            LaunchedEffect(Unit) {
                val nbs = repository.listNotebooks()
                val prefs = repository.loadPreferences()
                notebooks = nbs
                folders = (prefs.customFolders + nbs.map { it.folderName })
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .sorted()
            }

            UsefulNoteTheme {
                Scaffold(
                    topBar = {
                        TopAppBar(title = { Text("ウィジェットに表示する内容") })
                    }
                ) { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "ホーム画面に置くウィジェットの内容を選んでください。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Option 1: Recent notebooks
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    finishWithSelection(UsefulNoteWidgetProvider.MODE_ALL, "")
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.History, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("最近のノート一覧", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "最近使ったノート最大4件をすぐ開けます",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }

                        if (folders.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("フォルダをウィジェットにする", style = MaterialTheme.typography.labelLarge)
                            folders.forEach { folder ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            finishWithSelection(UsefulNoteWidgetProvider.MODE_FOLDER, folder)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Folder, contentDescription = null)
                                        Spacer(Modifier.width(10.dp))
                                        Text(folder, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }

                        if (notebooks.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("特定のノートをショートカットにする", style = MaterialTheme.typography.labelLarge)
                            notebooks.forEach { nb ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            finishWithSelection(UsefulNoteWidgetProvider.MODE_NOTEBOOK, nb.id)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Description, contentDescription = null)
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = nb.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${nb.pages.size}P",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun finishWithSelection(mode: String, target: String) {
        UsefulNoteWidgetProvider.saveConfig(this, appWidgetId, mode, target)
        val mgr = AppWidgetManager.getInstance(this)
        UsefulNoteWidgetProvider.updateAppWidget(this, mgr, appWidgetId)
        val resultIntent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }
}
