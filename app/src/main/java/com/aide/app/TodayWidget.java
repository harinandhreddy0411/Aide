package com.aide.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

public class TodayWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        RemoteViews v = build(c);
        for (int id : ids) m.updateAppWidget(id, v);
    }

    static void refresh(Context c) {
        Context app = c.getApplicationContext();
        AppWidgetManager m = AppWidgetManager.getInstance(app);
        int[] ids = m.getAppWidgetIds(new ComponentName(app, TodayWidget.class));
        if (ids.length == 0) return;
        Bg.run(() -> {
            RemoteViews v = build(app);
            for (int id : ids) m.updateAppWidget(id, v);
        });
    }

    private static RemoteViews build(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_today);
        Calendar today = Calendar.getInstance();
        Schedule.DayInfo info = Schedule.resolve(c, today);
        StringBuilder body = new StringBuilder();
        int shown = 0;
        for (Schedule.Block b : info.blocks) {
            if (!b.cat.equals("class") || b.cancelled) continue;
            if (shown >= 7) break;
            if (body.length() > 0) body.append('\n');
            body.append(Ui.clock(b.start)).append("  ").append(b.title);
            if (b.optional) body.append(" (optional)");
            else if (b.unresolved) body.append(" (to confirm)");
            shown++;
        }
        if (body.length() == 0) body.append(info.banner.isEmpty() ? "No classes today" : info.banner);

        String att = "";
        if (Attendance.on(c)) {
            Attendance.Row worst = null;
            for (Attendance.Row r : Attendance.compute(c)) {
                if (r.held == 0) continue;
                if (worst == null || r.pct < worst.pct) worst = r;
            }
            if (worst != null) {
                att = (worst.low ? "Low: " : "Lowest: ") + worst.subject.name + " " + Math.round(worst.pct) + "%";
            }
        }

        v.setTextViewText(R.id.wt_title, new SimpleDateFormat("'Today,' EEE d MMM", Locale.getDefault()).format(today.getTime()));
        v.setTextViewText(R.id.wt_body, body.toString());
        v.setTextViewText(R.id.wt_att, att);
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        v.setOnClickPendingIntent(R.id.wt_root, PendingIntent.getActivity(c, 20, new Intent(c, MainActivity.class), flags));
        v.setOnClickPendingIntent(R.id.wt_att, PendingIntent.getActivity(c, 21, new Intent(c, AttendanceActivity.class), flags));
        return v;
    }
}
