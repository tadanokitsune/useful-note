package com.usefulnote.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.usefulnote.app.MainActivity
import com.usefulnote.app.R
import com.usefulnote.app.data.NotebookRepository
import kotlinx.coroutines.runBlocking

/**
 * Android Home Screen AppWidget for UsefulNote.
 * Supports pinning:
 *  - Recent notebooks list ("ALL")
 *  - A specific folder's notebooks ("FOLDER")
 *  - A direct shortcut to a single notebook ("NOTEBOOK")
 */
class UsefulNoteWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        for (id in appWidgetIds) {
            prefs.remove(keyMode(id))
            prefs.remove(keyTarget(id))
        }
        prefs.apply()
    }

    companion object {
        const val PREFS_NAME = "useful_note_widgets"
        const val MODE_ALL = "ALL"
        const val MODE_FOLDER = "FOLDER"
        const val MODE_NOTEBOOK = "NOTEBOOK"

        const val EXTRA_OPEN_NOTEBOOK_ID = "com.usefulnote.app.EXTRA_OPEN_NOTEBOOK_ID"
        const val EXTRA_OPEN_FOLDER_NAME = "com.usefulnote.app.EXTRA_OPEN_FOLDER_NAME"

        private val ITEM_VIEW_IDS = intArrayOf(
            R.id.widget_item_1,
            R.id.widget_item_2,
            R.id.widget_item_3,
            R.id.widget_item_4
        )

        fun keyMode(appWidgetId: Int) = "widget_${appWidgetId}_mode"
        fun keyTarget(appWidgetId: Int) = "widget_${appWidgetId}_target"

        fun saveConfig(context: Context, appWidgetId: Int, mode: String, target: String) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(keyMode(appWidgetId), mode)
                .putString(keyTarget(appWidgetId), target)
                .apply()
        }

        fun requestRefreshAll(context: Context) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, UsefulNoteWidgetProvider::class.java))
                for (id in ids) {
                    updateAppWidget(context, mgr, id)
                }
            }
        }

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val mode = prefs.getString(keyMode(appWidgetId), MODE_ALL) ?: MODE_ALL
            val target = prefs.getString(keyTarget(appWidgetId), "") ?: ""

            val repo = NotebookRepository(context.applicationContext)
            val allNotebooks = runBlocking { repo.listNotebooks() }

            val views = RemoteViews(context.packageName, R.layout.widget_useful_note)

            // Header tap intent
            val headerIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                when (mode) {
                    MODE_FOLDER -> putExtra(EXTRA_OPEN_FOLDER_NAME, target)
                    MODE_NOTEBOOK -> putExtra(EXTRA_OPEN_NOTEBOOK_ID, target)
                }
            }
            val headerPending = PendingIntent.getActivity(
                context,
                appWidgetId * 10,
                headerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_header, headerPending)
            views.setOnClickPendingIntent(R.id.widget_root, headerPending)

            val displayed = when (mode) {
                MODE_FOLDER -> {
                    views.setTextViewText(R.id.widget_title, "📁 $target")
                    views.setTextViewText(R.id.widget_subtitle, "フォルダ")
                    allNotebooks.filter { it.folderName == target }.take(4)
                }
                MODE_NOTEBOOK -> {
                    val nb = allNotebooks.firstOrNull { it.id == target }
                    views.setTextViewText(R.id.widget_title, nb?.title ?: "ノート")
                    views.setTextViewText(R.id.widget_subtitle, if (nb != null) "${nb.pages.size}P" else "ショートカット")
                    listOfNotNull(nb)
                }
                else -> {
                    views.setTextViewText(R.id.widget_title, "UsefulNote")
                    views.setTextViewText(R.id.widget_subtitle, "最近のノート")
                    allNotebooks.take(4)
                }
            }

            if (displayed.isEmpty()) {
                views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_empty,
                    if (mode == MODE_FOLDER) "このフォルダにノートがありません" else "タップしてノートを作成"
                )
                for (id in ITEM_VIEW_IDS) {
                    views.setViewVisibility(id, View.GONE)
                }
            } else {
                views.setViewVisibility(R.id.widget_empty, View.GONE)
                ITEM_VIEW_IDS.forEachIndexed { idx, viewId ->
                    val nb = displayed.getOrNull(idx)
                    if (nb != null) {
                        views.setViewVisibility(viewId, View.VISIBLE)
                        val prefix = if (nb.isPdfNotebook) "📄 " else "📝 "
                        views.setTextViewText(viewId, "$prefix${nb.title}  (${nb.pages.size}P)")
                        val itemIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(EXTRA_OPEN_NOTEBOOK_ID, nb.id)
                        }
                        val itemPending = PendingIntent.getActivity(
                            context,
                            appWidgetId * 10 + idx + 1,
                            itemIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        views.setOnClickPendingIntent(viewId, itemPending)
                    } else {
                        views.setViewVisibility(viewId, View.GONE)
                    }
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
