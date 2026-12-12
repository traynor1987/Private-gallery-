package uk.co.traynor.privategallery.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import android.widget.RemoteViews

/** Runs in the test APK's own process. Echo the options delivered by the system to the provider. */
class LauncherWidgetFixture70 : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { onAppWidgetOptionsChanged(context, manager, it, manager.getAppWidgetOptions(it)) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val layout = context.resources.getIdentifier("launcher_widget_fixture70", "layout", context.packageName)
        val views = RemoteViews(context.packageName, layout)
        views.setTextViewText(android.R.id.text1, "Playback · $width × $height dp")
        manager.updateAppWidget(id, views)
    }
}
