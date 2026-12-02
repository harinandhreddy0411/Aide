package com.aide.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import androidx.core.app.NotificationCompat;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class Agenda {
    static final String TICK = "com.aide.app.TICK";
    static final String ROUTINE_DONE = "com.aide.app.ROUTINE_DONE";
    static final String ROUTINE_SKIP = "com.aide.app.ROUTINE_SKIP";
    static final String SNOOZE = "com.aide.app.SNOOZE";
    static final String FLEX = "com.aide.app.FLEX";
    static final String DISMISS = "com.aide.app.DISMISS";
    static final String ASK_YES = "com.aide.app.ASK_YES";
    static final String ASK_NO = "com.aide.app.ASK_NO";
    static final String MARK = "com.aide.app.MARK";
    static final String MARK_ALL = "com.aide.app.MARK_ALL";

    private static final int BRIEF = 1;
    private static final int START = 2;
    private static final int NUDGE = 3;
    private static final int ASK = 4;
    private static final int AGAIN = 5;
    private static final int SYNC = 7;
    private static final int DOUBT = 8;
    private static final int CLASSES_OVER = 9;
    private static final int DAYASK = 10;
    private static final int CLASSEND = 11;
    private static final int EVENING_MIN = 1230;

    private static final long HOUR = 3600000L;
    private static final int LAST_ASK_MIN = 1410;
    private static final int SYNC_MIN = 300;

    private static final class Ev {
        long time;
        int type;
        Db.Routine routine;
        String day;
        long endMs;
        long slotId;
    }

    private Agenda() {}

    static String dayKey(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(ms));
    }

    static int doubtId(long slotId) {
        return 30000 + (int) (slotId % 5000);
    }

    static int notifId(long routineId) {
        return 20000 + (int) (routineId % 5000);
    }

    private static Calendar at(Calendar day, int min) {
        Calendar c = (Calendar) day.clone();
        c.set(Calendar.HOUR_OF_DAY, min / 60);
        c.set(Calendar.MINUTE, min % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    private static Calendar midnight(int offsetDays) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_MONTH, offsetDays);
        return c;
    }

    private static List<Ev> events(Context c) {
        Db db = Db.get(c);
        List<Db.Routine> routines = db.routines();
        boolean brief = Prefs.briefOn(c);
        int briefMin = Prefs.briefMin(c);
        List<Ev> out = new ArrayList<>();
        List<Db.DayAsk> asks = db.dayAsks();
        for (int d = -1; d <= 8; d++) {
            Calendar day = midnight(d);
            String key = dayKey(day.getTimeInMillis());
            String nextKey = dayKey(midnight(d + 1).getTimeInMillis());
            for (Db.DayAsk a : asks) {
                if (a.state != 0 || !a.from.equals(nextKey)) continue;
                Ev e = new Ev();
                e.type = DAYASK;
                e.day = key;
                e.slotId = a.id;
                e.time = at(day, 1110).getTimeInMillis();
                out.add(e);
            }
            if (brief) {
                Ev e = new Ev();
                e.type = BRIEF;
                e.time = at(day, briefMin).getTimeInMillis();
                e.day = key;
                out.add(e);
            }
            if (d >= 0 && d <= 1) classEvents(c, out, day, key);
            Ev sy = new Ev();
            sy.type = SYNC;
            sy.time = at(day, SYNC_MIN).getTimeInMillis();
            sy.day = key;
            out.add(sy);
            for (Db.Routine r : routines) {
                if (!r.runsOn(day)) continue;
                long endMs = at(day, r.endMin).getTimeInMillis();
                add(out, START, r, key, at(day, r.startMin).getTimeInMillis(), endMs);
                if (r.nudgeMin > 0) {
                    for (int m = r.startMin + r.nudgeMin; m <= r.endMin - 5; m += r.nudgeMin) {
                        add(out, NUDGE, r, key, at(day, m).getTimeInMillis(), endMs);
                    }
                }
                add(out, ASK, r, key, endMs, endMs);
                for (int k = 1; k <= 2; k++) {
                    int m = r.endMin + 30 * k;
                    if (m <= LAST_ASK_MIN) add(out, AGAIN, r, key, at(day, m).getTimeInMillis(), endMs);
                }
            }
        }
        return out;
    }

    private static void classEvents(Context c, List<Ev> out, Calendar day, String key) {
        Schedule.DayInfo info = Schedule.resolve(c, day);
        int last = -1;
        for (Schedule.Block b : info.blocks) {
            if (b.unresolved && !b.cancelled && b.slotId > 0) {
                Ev e = new Ev();
                e.type = DOUBT;
                e.day = key;
                e.slotId = b.slotId;
                e.time = at(day, b.start).getTimeInMillis();
                out.add(e);
            }
            if (Attendance.counts(b)) last = Math.max(last, b.end);
        }
        if (last > 0 && Attendance.on(c) && Prefs.attendAsk(c)) {
            for (Schedule.Block b : info.blocks) {
                if (!Attendance.counts(b)) continue;
                Ev ce = new Ev();
                ce.type = CLASSEND;
                ce.day = key;
                ce.slotId = b.slotId;
                ce.time = at(day, b.end).getTimeInMillis();
                out.add(ce);
            }
            Ev e = new Ev();
            e.type = CLASSES_OVER;
            e.day = key;
            e.time = at(day, Math.max(EVENING_MIN, last + 30)).getTimeInMillis();
            out.add(e);
        }
    }

    private static void add(List<Ev> out, int type, Db.Routine r, String day, long time, long endMs) {
        Ev e = new Ev();
        e.type = type;
        e.routine = r;
        e.day = day;
        e.time = time;
        e.endMs = endMs;
        out.add(e);
    }

    private static long grace(int type) {
        return type == BRIEF || type == DAYASK ? 4 * HOUR : 2 * HOUR;
    }

    static synchronized void tick(Context c) {
        Context app = c.getApplicationContext();
        long now = System.currentTimeMillis();
        long last = Prefs.lastTick(app);
        if (last <= 0 || last > now) last = now;
        long next = Long.MAX_VALUE;
        for (Ev e : events(app)) {
            if (e.time > last && e.time <= now) {
                if (now - e.time <= grace(e.type)) fire(app, e, now);
            } else if (e.time > now && e.time < next) {
                next = e.time;
            }
        }
        Prefs.setLastTick(app, now);
        arm(app, next);
        Db.get(app).trimLog(dayKey(now - 400L * 24 * HOUR));
    }

    static synchronized void rearm(Context c) {
        Prefs.setLastTick(c.getApplicationContext(), System.currentTimeMillis());
        tick(c);
    }

    private static void arm(Context c, long next) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 77, new Intent(c, AgendaReceiver.class).setAction(TICK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (next == Long.MAX_VALUE) {
            am.cancel(pi);
            return;
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi);
    }

    private static void fire(Context c, Ev e, long now) {
        if (e.type == BRIEF) {
            brief(c, now);
            return;
        }
        if (e.type == DOUBT) {
            doubt(c, e);
            return;
        }
        if (e.type == CLASSES_OVER) {
            classesOver(c, e);
            return;
        }
        if (e.type == DAYASK) {
            dayAsk(c, e);
            return;
        }
        if (e.type == CLASSEND) {
            classEnd(c, e);
            return;
        }
        if (e.type == SYNC) {
            CalSync.run(c);
            return;
        }
        Db.Routine r = e.routine;
        if (Db.get(c).status(r.id, e.day) != 0) return;
        int id = notifId(r.id);
        String slot = Ui.clock(r.startMin) + " to " + Ui.clock(r.endMin);
        Intent open = Notify.home(c);
        if (e.type == START) {
            Notify.post(c, Notify.PRACTICE, id, "Time for " + r.title,
                    "Your slot is " + slot + ". Tick it off when you finish.", open,
                    answer(c, r, e.day, id, "Done", ROUTINE_DONE, 1), answer(c, r, e.day, id, "Skip today", ROUTINE_SKIP, 2));
        } else if (e.type == NUDGE) {
            long left = Math.max(1, (e.endMs - e.time) / 60000L);
            Notify.post(c, Notify.PRACTICE, id, "Keep going: " + r.title,
                    left + " min left in your slot (" + slot + ").", open,
                    answer(c, r, e.day, id, "Done", ROUTINE_DONE, 1), answer(c, r, e.day, id, "Skip today", ROUTINE_SKIP, 2));
        } else {
            String body = e.type == ASK
                    ? "Your slot (" + slot + ") is over. Did you do it?"
                    : "Still waiting for your answer. Did you get it done today?";
            Notify.post(c, Notify.PRACTICE, id, "Did you finish " + r.title + "?", body, open,
                    answer(c, r, e.day, id, "Done", ROUTINE_DONE, 1), answer(c, r, e.day, id, "Not done", ROUTINE_SKIP, 2));
        }
    }

    private static androidx.core.app.NotificationCompat.Action answer(Context c, Db.Routine r, String day, int nid,
                                                                       String label, String action, int slot) {
        Intent i = new Intent(c, ActionReceiver.class).setAction(action)
                .putExtra("rid", r.id).putExtra("day", day).putExtra("nid", nid);
        return Notify.broadcastAction(c, nid * 4 + slot, label, i);
    }

    static List<String> pendingToday(Context c, int max) {
        List<String> out = new ArrayList<>();
        Calendar today = midnight(0);
        String key = dayKey(today.getTimeInMillis());
        Db db = Db.get(c);
        for (Db.Routine r : db.routines()) {
            if (out.size() >= max) break;
            if (r.runsOn(today) && db.status(r.id, key) == 0) out.add(r.title + " (" + Ui.clock(r.startMin) + ")");
        }
        return out;
    }

    static int streak(Db db, Db.Routine r) {
        Set<String> done = db.doneDays(r.id);
        Calendar d = midnight(0);
        if (!done.contains(dayKey(d.getTimeInMillis()))) d.add(Calendar.DAY_OF_MONTH, -1);
        int n = 0;
        for (int i = 0; i < 400; i++) {
            if (r.runsOn(d)) {
                if (!done.contains(dayKey(d.getTimeInMillis()))) break;
                n++;
            }
            d.add(Calendar.DAY_OF_MONTH, -1);
        }
        return n;
    }

    private static NotificationCompat.Action flexAnswer(Context c, Ev e, int nid, String label, String arg, int slot) {
        Intent i = new Intent(c, ActionReceiver.class).setAction(FLEX)
                .putExtra("slot", e.slotId).putExtra("day", e.day).putExtra("arg", arg).putExtra("nid", nid);
        return Notify.broadcastAction(c, nid * 4 + slot, label, i);
    }

    private static void doubt(Context c, Ev e) {
        Calendar day = Schedule.parseDay(e.day);
        if (day == null) return;
        Schedule.Block hit = null;
        for (Schedule.Block b : Schedule.resolve(c, day).blocks) {
            if (b.slotId == e.slotId && b.unresolved && !b.cancelled) hit = b;
        }
        if (hit == null || !(hit.ref instanceof Db.Slot)) return;
        Db.Slot s = (Db.Slot) hit.ref;
        int nid = doubtId(e.slotId);
        String title = hit.title + ", " + Ui.clock(hit.start);
        Intent open = Notify.home(c).putExtra("confirm", e.day).putExtra("slot", e.slotId);
        Intent pick = Notify.home(c).putExtra("confirm", e.day).putExtra("slot", e.slotId).putExtra("pick", true);
        if (s.type.equals("lunch") || s.type.equals("advisory")) {
            Notify.post(c, Notify.CLASSQ, nid, title, "Is a faculty taking this as a class, or is it free?", open,
                    flexAnswer(c, e, nid, "Free", "free", 1),
                    Notify.activityAction(c, nid * 4 + 3, "A faculty took it", pick));
        } else if (s.type.equals("tutorial")) {
            Notify.post(c, Notify.CLASSQ, nid, title, "Is the tutorial happening, free, or taken by another subject?", open,
                    flexAnswer(c, e, nid, "As usual", "usual", 1),
                    flexAnswer(c, e, nid, "Free", "free", 2),
                    Notify.activityAction(c, nid * 4 + 3, "Another subject", pick));
        } else {
            Notify.post(c, Notify.CLASSQ, nid, title, "This one is optional. Will you attend?", open,
                    flexAnswer(c, e, nid, "I will attend", "attend", 1),
                    flexAnswer(c, e, nid, "Skip it", "usual", 2));
        }
    }

    static int askId(long id) {
        return 31000 + (int) (id % 900);
    }

    private static void dayAsk(Context c, Ev e) {
        Db.DayAsk a = Db.get(c).dayAsk(e.slotId);
        if (a == null || a.state != 0) return;
        int nid = askId(a.id);
        Intent open = Notify.home(c);
        String name = a.label.isEmpty() ? "Holiday" : a.label;
        String when = Schedule.dayLabel(a.from) + (a.from.equals(a.to) ? "" : " to " + Schedule.dayLabel(a.to));
        Intent yes = new Intent(c, ActionReceiver.class).setAction(ASK_YES).putExtra("ask", a.id).putExtra("nid", nid);
        Intent no = new Intent(c, ActionReceiver.class).setAction(ASK_NO).putExtra("ask", a.id).putExtra("nid", nid);
        if (a.kind.equals("holiday")) {
            Notify.post(c, Notify.CLASSQ, nid, name + " tomorrow?", when + ". Is there no college?", open,
                    Notify.broadcastAction(c, nid * 4 + 1, "Yes, holiday", yes),
                    Notify.broadcastAction(c, nid * 4 + 2, "No, classes on", no));
        } else {
            Notify.post(c, Notify.CLASSQ, nid, "Classes tomorrow?", when + " is a working day on the college calendar. Is it a class day for you?", open.putExtra("ask", a.id),
                    Notify.activityAction(c, nid * 4 + 1, "Yes, pick timetable", open.putExtra("ask", a.id)),
                    Notify.broadcastAction(c, nid * 4 + 2, "No class", no));
        }
    }

    static int markId(long slotId, String day) {
        return 50000 + Math.abs((day + "|" + slotId).hashCode() % 40000);
    }

    private static void classEnd(Context c, Ev e) {
        if (!Attendance.on(c) || !Prefs.attendAsk(c)) return;
        Db db = Db.get(c);
        if (db.mark(e.day, e.slotId) != null || db.absencesOn(e.day).contains(e.slotId)) return;
        Calendar day = Schedule.parseDay(e.day);
        if (day == null) return;
        Schedule.Block hit = null;
        for (Schedule.Block b : Attendance.countedOn(c, day)) if (b.slotId == e.slotId) hit = b;
        if (hit == null) return;
        int nid = markId(e.slotId, e.day);
        Intent open = Notify.home(c).putExtra("mark", e.slotId).putExtra("markDay", e.day);
        Notify.post(c, Notify.CLASSQ, nid, "Did you attend " + hit.title + "?", Ui.clock(hit.start) + " to " + Ui.clock(hit.end)
                        + ". Tap for taken by other faculty.", open,
                Notify.broadcastAction(c, nid * 4 + 1, "Present", markIntent(c, e, Marks.PRESENT, nid)),
                Notify.broadcastAction(c, nid * 4 + 2, "Bunked", markIntent(c, e, Marks.BUNKED, nid)),
                Notify.broadcastAction(c, nid * 4 + 3, "Cancelled", markIntent(c, e, Marks.CANCELLED, nid)));
    }

    private static Intent markIntent(Context c, Ev e, int state, int nid) {
        return new Intent(c, ActionReceiver.class).setAction(MARK).putExtra("slot", e.slotId).putExtra("day", e.day)
                .putExtra("state", state).putExtra("nid", nid);
    }

    private static void classesOver(Context c, Ev e) {
        if (!Attendance.on(c) || !Prefs.attendAsk(c)) return;
        if (e.day.equals(Prefs.attendAsked(c))) return;
        int left = Attendance.pending(c, e.day).size();
        if (left == 0) return;
        Prefs.setAttendAsked(c, e.day);
        int nid = 9210;
        Intent open = Notify.home(c).putExtra("attend", e.day);
        Intent all = new Intent(c, ActionReceiver.class).setAction(MARK_ALL).putExtra("day", e.day).putExtra("nid", nid);
        Notify.post(c, Notify.CLASSQ, nid, left == 1 ? "1 class is still unmarked" : left + " classes are still unmarked",
                "Mark them so your attendance stays right.", open,
                Notify.activityAction(c, nid * 4 + 1, "Mark now", open),
                Notify.broadcastAction(c, nid * 4 + 2, "All present", all));
    }

    private static String tag(Db db, Db.Item it) {
        if (it.subjectId <= 0) return "";
        Db.Subject s = db.subject(it.subjectId);
        return s == null ? "" : " (" + s.name + ")";
    }

    private static void brief(Context c, long now) {
        Db db = Db.get(c);
        Calendar today = midnight(0);
        long start = today.getTimeInMillis();
        long end = midnight(1).getTimeInMillis();
        String key = dayKey(start);
        SimpleDateFormat f = new SimpleDateFormat("h:mm a", Locale.getDefault());
        StringBuilder sb = new StringBuilder();
        int overdue = 0;
        int count = 0;
        for (Db.Item it : db.open()) {
            if (it.start < start) {
                overdue++;
            } else if (it.start < end && count < 6) {
                sb.append(f.format(new Date(it.start))).append("  ").append(it.title).append(tag(db, it)).append('\n');
                count++;
            }
        }
        StringBuilder pr = new StringBuilder();
        for (Db.Routine r : db.routines()) {
            if (r.runsOn(today) && db.status(r.id, key) == 0) {
                pr.append(Ui.clock(r.startMin)).append("  ").append(r.title).append('\n');
            }
        }
        StringBuilder body = new StringBuilder();
        Schedule.DayInfo info = Schedule.resolve(c, today);
        StringBuilder classes = new StringBuilder();
        StringBuilder cancelled = new StringBuilder();
        int shown = 0;
        for (Schedule.Block b : info.blocks) {
            if (b.cancelled && b.cat.equals("class")) {
                if (cancelled.length() > 0) cancelled.append(", ");
                cancelled.append(b.title);
            } else if (Schedule.isClass(b) && shown < 9) {
                classes.append(Ui.clock(b.start)).append("  ").append(b.title).append('\n');
                shown++;
            }
        }
        if (!info.banner.isEmpty()) body.append(info.banner).append('\n');
        if (classes.length() > 0) body.append("Classes\n").append(classes);
        if (cancelled.length() > 0) body.append("Cancelled: ").append(cancelled).append('\n');
        if (classes.length() == 0 && info.banner.isEmpty() && cancelled.length() == 0) {
            body.append("No classes today.\n");
        }
        String warn = Attendance.warning(c);
        if (!warn.isEmpty()) body.append(warn).append('\n');
        if (sb.length() > 0) body.append("Today\n").append(sb);
        if (pr.length() > 0) body.append("Practice\n").append(pr);
        if (overdue > 0) body.append("Overdue: ").append(overdue).append('\n');
        List<String> doubts = new ArrayList<>();
        for (Schedule.Block b : info.blocks) {
            if (b.unresolved && !b.cancelled) doubts.add(b.title + " " + Ui.clock(b.start));
        }
        if (!doubts.isEmpty()) {
            body.append("I will ask when it starts: ")
                    .append(String.join(", ", doubts.subList(0, Math.min(4, doubts.size())))).append('\n');
        }
        boolean planned = classes.length() > 0 || sb.length() > 0 || pr.length() > 0;
        String title = new SimpleDateFormat("'Your day,' EEE d MMM", Locale.getDefault()).format(new Date(now));
        Intent plan = Notify.home(c).putExtra("plan", true);
        if (!planned) {
            Notify.post(c, Notify.BRIEF, 9000, title, body.toString().trim(), Notify.home(c),
                    Notify.activityAction(c, 9001, "Plan my day", plan));
            return;
        }
        body.append("Is this plan OK, or should I change something?");
        Intent change = Notify.home(c).putExtra("change", key);
        Intent ok = new Intent(c, ActionReceiver.class).setAction(DISMISS).putExtra("nid", 9000);
        Notify.post(c, Notify.BRIEF, 9000, title, body.toString().trim(), Notify.home(c),
                Notify.broadcastAction(c, 9002, "Looks good", ok),
                Notify.activityAction(c, 9003, "Change something", change),
                Notify.activityAction(c, 9001, "Plan my day", plan));
    }
}
