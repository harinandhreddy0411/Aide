package com.aide.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ActionReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        String action = i.getAction();
        if (action == null) return;
        Context app = c.getApplicationContext();
        long rid = i.getLongExtra("rid", -1);
        String day = i.getStringExtra("day");
        int nid = i.getIntExtra("nid", -1);
        long slot = i.getLongExtra("slot", -1);
        String arg = i.getStringExtra("arg");
        long ask = i.getLongExtra("ask", -1);
        PendingResult pr = goAsync();
        Bg.run(() -> {
            try {
                if (Agenda.ROUTINE_DONE.equals(action) && rid > 0 && day != null) {
                    Db.get(app).setStatus(rid, day, 1);
                } else if (Agenda.ROUTINE_SKIP.equals(action) && rid > 0 && day != null) {
                    Db.get(app).setStatus(rid, day, 2);
                } else if (Agenda.FLEX.equals(action) && slot > 0 && day != null && arg != null) {
                    Changes.setFlex(app, slot, day, arg);
                    NextItemWidget.refresh(app);
                } else if (Agenda.ASK_YES.equals(action) && ask > 0) {
                    Db.DayAsk a = Db.get(app).dayAsk(ask);
                    if (a != null && a.state == 0) {
                        Changes.dayMode(app, "holiday", a.from, a.to, a.label);
                        Db.get(app).setAskState(ask, 1);
                        Agenda.rearm(app);
                    }
                } else if (Agenda.ASK_NO.equals(action) && ask > 0) {
                    Db.get(app).setAskState(ask, 2);
                    Agenda.rearm(app);
                } else if (Agenda.MARK.equals(action) && slot > 0 && day != null) {
                    int state = i.getIntExtra("state", 0);
                    if (state >= Marks.PRESENT && state <= Marks.CANCELLED) Marks.set(app, day, slot, state, 0);
                } else if (Agenda.MARK_ALL.equals(action) && day != null) {
                    Attendance.markAllPresent(app, day);
                    NextItemWidget.refresh(app);
                } else if (Agenda.SNOOZE.equals(action)) {
                    Prefs.setSnoozeUntil(app, System.currentTimeMillis() + 3600000L);
                }
                if (nid > 0) Notify.cancel(app, nid);
            } finally {
                pr.finish();
            }
        });
    }
}
