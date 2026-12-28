package vn.jovi.assistant;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

public final class JoviWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) {
            render(context, manager, id, manager.getAppWidgetOptions(id));
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                          int id, Bundle options) {
        render(context, manager, id, options);
    }

    private static void render(Context context, AppWidgetManager manager, int id, Bundle options) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_home);
        int width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        float scale = Math.max(1f, context.getResources().getConfiguration().fontScale);
        boolean labels = width >= 96 + 228 * scale;
        bind(context, views, R.id.widget_type, R.id.widget_type_label, labels, "TYPE");
        bind(context, views, R.id.widget_tools, R.id.widget_tools_label, labels, "TOOLS");
        bind(context, views, R.id.widget_chat, R.id.widget_chat_label, labels, "CHAT");
        manager.updateAppWidget(id, views);
    }

    private static void bind(Context context, RemoteViews views, int button, int label,
                             boolean showLabel, String action) {
        Intent intent = new Intent(context, MainActivity.class)
                .setAction("vn.jovi.assistant." + action)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        views.setOnClickPendingIntent(button, PendingIntent.getActivity(
                context, button, intent, PendingIntent.FLAG_IMMUTABLE));
        views.setViewVisibility(label, showLabel ? View.VISIBLE : View.GONE);
    }
}
