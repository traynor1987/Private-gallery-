package uk.co.traynor.privategallery.launcher;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;
import android.widget.RemoteViews;

/** The provider process has no access to the instrumented app's Kotlin runtime. */
public final class LauncherWidgetFixture70 extends AppWidgetProvider {
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) onAppWidgetOptionsChanged(context, manager, id, manager.getAppWidgetOptions(id));
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        int width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        int layout = context.getResources().getIdentifier("launcher_widget_fixture70", "layout", context.getPackageName());
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        views.setTextViewText(android.R.id.text1, "Playback · " + width + " × " + height + " dp");
        manager.updateAppWidget(id, views);
    }
}
