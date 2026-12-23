package uk.co.traynor.privategallery.launcher;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.util.SizeF;
import android.widget.RemoteViews;
import java.util.LinkedHashMap;
import java.util.Map;

/** The provider process has no access to the instrumented app's Kotlin runtime. */
public final class LauncherWidgetFixture70 extends AppWidgetProvider {
    private static final String TAG = "NovaWidgetFixture70";

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) publish(context, manager, id);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        // A queued options broadcast may describe an older size than the one now registered.
        // Always publish both actual provider variants and read the authoritative current options.
        publish(context, manager, id);
    }

    private void publish(Context context, AppWidgetManager manager, int id) {
        Bundle options = manager.getAppWidgetOptions(id);
        int width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        Map<SizeF, RemoteViews> sizes = new LinkedHashMap<>();
        sizes.put(new SizeF(1, 1), render(context, width, height, false));
        sizes.put(new SizeF(300, 60), render(context, width, height, true));
        // Framework responsive RemoteViews choose a layout from the native host's measured
        // viewport, even if onUpdate and onAppWidgetOptionsChanged delivery is reordered.
        // Both layouts are provided by this separate synthetic provider, never by Nova.
        manager.updateAppWidget(id, new RemoteViews(sizes));
        Log.i(TAG, "Published provider variants for widget " + id + " at " + width + "x" + height + "dp");
    }

    private RemoteViews render(Context context, int width, int height, boolean detailed) {
        int layout = context.getResources().getIdentifier("launcher_widget_fixture70", "layout", context.getPackageName());
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        views.setTextViewText(android.R.id.text1, "Playback · " + width + " × " + height + " dp");
        int title = context.getResources().getIdentifier("launcher_widget_fixture_title", "id", context.getPackageName());
        int artist = context.getResources().getIdentifier("launcher_widget_fixture_artist", "id", context.getPackageName());
        views.setTextViewText(title, "Fixture track title");
        views.setTextViewText(artist, "Fixture artist");
        views.setViewVisibility(title, detailed ? android.view.View.VISIBLE : android.view.View.GONE);
        views.setViewVisibility(artist, detailed ? android.view.View.VISIBLE : android.view.View.GONE);
        return views;
    }
}
