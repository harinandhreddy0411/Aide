package com.aide.app;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Attendance {

    static final class Row {
        Db.Subject subject;
        int held;
        int absent;
        int present;
        int unmarked;
        double pct = 100;
        int skip = -1;
        int need;
        boolean low;
    }

    private Attendance() {}

    static boolean on(Context c) {
        return !Prefs.attendFrom(c).isEmpty();
    }

    private static Calendar midnight() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    static boolean counts(Schedule.Block b) {
        if (!b.cat.equals("class") || b.cancelled || b.slotId <= 0 || b.subjectId <= 0) return false;
        if (!(b.ref instanceof Db.Slot)) return false;
        return !((Db.Slot) b.ref).optional;
    }

    static List<Schedule.Block> countedOn(Context c, Calendar day) {
        List<Schedule.Block> out = new ArrayList<>();
        for (Schedule.Block b : Schedule.resolve(c, day).blocks) if (counts(b)) out.add(b);
        return out;
    }

    static final class Pending {
        String day;
        Schedule.Block block;
    }

    static List<Schedule.Block> classesOn(Context c, Calendar day) {
        List<Schedule.Block> out = new ArrayList<>();
        for (Schedule.Block b : Schedule.resolve(c, day).blocks) {
            if (!b.cat.equals("class") || b.slotId <= 0 || b.subjectId <= 0) continue;
            if (!(b.ref instanceof Db.Slot) || ((Db.Slot) b.ref).optional) continue;
            out.add(b);
        }
        return out;
    }

    static List<Pending> pending(Context c, String onlyDay) {
        List<Pending> out = new ArrayList<>();
        if (!on(c)) return out;
        Db db = Db.get(c);
        String from = Prefs.attendFrom(c);
        Calendar d = Schedule.parseDay(from);
        if (d == null) return out;
        Set<String> abs = db.absences(from);
        Map<String, int[]> marks = db.marks(from);
        Calendar today = midnight();
        Calendar now = Calendar.getInstance();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        while (!d.after(today)) {
            String key = Agenda.dayKey(d.getTimeInMillis());
            boolean isToday = d.getTimeInMillis() == today.getTimeInMillis();
            if (onlyDay == null || onlyDay.equals(key)) {
                for (Schedule.Block b : countedOn(c, d)) {
                    if (isToday && b.end > nowMin) continue;
                    String mk = key + "|" + b.slotId;
                    if (marks.containsKey(mk) || abs.contains(mk)) continue;
                    Pending p = new Pending();
                    p.day = key;
                    p.block = b;
                    out.add(p);
                }
            }
            d.add(Calendar.DAY_OF_MONTH, 1);
        }
        return out;
    }

    static boolean hasClasses(Context c, Calendar day) {
        return !countedOn(c, day).isEmpty();
    }

    static int units(Schedule.Block b) {
        return Math.max(1, ((Db.Slot) b.ref).units);
    }

    private static String weekKey(Calendar d) {
        Calendar w = (Calendar) d.clone();
        int back = (d.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        w.add(Calendar.DAY_OF_MONTH, -back);
        return Agenda.dayKey(w.getTimeInMillis());
    }

    static List<Row> compute(Context c) {
        return compute(c, null, false);
    }

    static List<Row> compute(Context c, Set<String> extraAbs, boolean wholeToday) {
        List<Row> out = new ArrayList<>();
        String from = Prefs.attendFrom(c);
        Calendar d = Schedule.parseDay(from);
        if (d == null) return out;
        Db db = Db.get(c);
        Map<Long, Row> rows = new LinkedHashMap<>();
        for (Db.Subject s : db.subjects()) {
            Row r = new Row();
            r.subject = s;
            rows.put(s.id, r);
        }
        Set<String> abs = new HashSet<>(db.absences(from));
        Map<String, int[]> marks = db.marks(from);
        Calendar today = midnight();
        int nowMin = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) * 60 + Calendar.getInstance().get(Calendar.MINUTE);
        Map<String, int[]> weekly = new HashMap<>();
        Map<String, Long> weeklySubject = new HashMap<>();

        while (!d.after(today)) {
            boolean isToday = d.getTimeInMillis() == today.getTimeInMillis();
            String key = Agenda.dayKey(d.getTimeInMillis());
            String wk = weekKey(d);
            for (Schedule.Block b : Schedule.resolve(c, d).blocks) {
                if (!b.cat.equals("class") || b.cancelled || b.slotId <= 0 || b.subjectId <= 0) continue;
                if (!(b.ref instanceof Db.Slot)) continue;
                if (isToday && !wholeToday && b.end > nowMin) continue;
                Db.Slot s = (Db.Slot) b.ref;
                Row r = rows.get(b.subjectId);
                if (r == null) continue;
                int u = Math.max(1, s.units);
                String wkey = wk + "|" + b.subjectId;
                int[] w = weekly.get(wkey);
                if (w == null) {
                    w = new int[2];
                    weekly.put(wkey, w);
                    weeklySubject.put(wkey, b.subjectId);
                }
                if (s.optional) {
                    if (!b.optional) w[1] += u;
                    continue;
                }
                String mk = key + "|" + b.slotId;
                int[] m = marks.get(mk);
                int state = 0;
                if (m != null) state = m[0];
                else if (extraAbs != null && extraAbs.contains(mk)) state = Marks.BUNKED;
                else if (abs.contains(mk)) state = Marks.BUNKED;
                else if (isToday && wholeToday && b.end > nowMin) state = Marks.PRESENT;
                if (state == Marks.CANCELLED) continue;
                if (state == 0) {
                    r.unmarked++;
                    continue;
                }
                if (state == Marks.OTHER) {
                    Row o = rows.get((long) m[1]);
                    if (o != null) o.held += u;
                    continue;
                }
                r.held += u;
                if (state == Marks.BUNKED) w[0] += u;
            }
            d.add(Calendar.DAY_OF_MONTH, 1);
        }

        for (Map.Entry<String, int[]> e : weekly.entrySet()) {
            Row r = rows.get(weeklySubject.get(e.getKey()));
            if (r != null) r.absent += Math.max(0, e.getValue()[0] - e.getValue()[1]);
        }

        for (Row r : rows.values()) {
            r.present = r.held - r.absent;
            int min = r.subject.minPct;
            if (r.held > 0) {
                r.pct = 100.0 * r.present / r.held;
                if (r.present * 100 >= min * r.held) {
                    r.skip = (r.present * 100) / Math.max(1, min) - r.held;
                } else {
                    r.low = true;
                    r.need = min >= 100 ? -1 : (min * r.held - 100 * r.present + (100 - min) - 1) / (100 - min);
                }
            }
            if (r.held > 0 || Db.get(c).slotsUse(r.subject.id)) out.add(r);
        }
        return out;
    }

    private static Map<Long, Row> byId(List<Row> rows) {
        Map<Long, Row> m = new HashMap<>();
        for (Row r : rows) m.put(r.subject.id, r);
        return m;
    }

    static String skipToday(Context c) {
        if (!on(c)) return "";
        Calendar today = midnight();
        String key = Agenda.dayKey(today.getTimeInMillis());
        Calendar now = Calendar.getInstance();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        Set<String> extra = new HashSet<>();
        Set<Long> subjects = new LinkedHashSet<>();
        for (Schedule.Block b : countedOn(c, today)) {
            if (b.end <= nowMin) continue;
            extra.add(key + "|" + b.slotId);
            subjects.add(b.subjectId);
        }
        if (extra.isEmpty()) return "";
        Map<Long, Row> base = byId(compute(c, null, true));
        Map<Long, Row> sim = byId(compute(c, extra, true));
        StringBuilder risky = new StringBuilder();
        StringBuilder tight = new StringBuilder();
        StringBuilder safe = new StringBuilder();
        for (long id : subjects) {
            Row b = base.get(id);
            Row s = sim.get(id);
            if (b == null || s == null) continue;
            String name = s.subject.name;
            String pct = s.low ? String.format(java.util.Locale.US, "%.1f%%", s.pct) : Math.round(s.pct) + "%";
            if (s.low) {
                if (b.low) risky.append(name).append(" is already below ").append(s.subject.minPct).append("%, skipping takes it to ").append(pct).append('\n');
                else risky.append(name).append(" would drop to ").append(pct).append(", below ").append(s.subject.minPct).append("%\n");
            } else if (s.skip <= 0) {
                tight.append(name).append(" would sit at ").append(pct).append(" with nothing to spare\n");
            } else {
                if (safe.length() > 0) safe.append(", ");
                safe.append(name).append(' ').append(pct);
            }
        }
        StringBuilder out = new StringBuilder();
        if (risky.length() == 0 && tight.length() == 0) {
            out.append("You can skip the rest of today and every subject stays above its minimum (").append(safe).append(").");
            return out.toString();
        }
        out.append("If you skip the rest of today:\n").append(risky).append(tight);
        if (safe.length() > 0) out.append("Still fine: ").append(safe);
        return out.toString().trim();
    }

    static String line(Row r) {
        if (r.held == 0) return r.unmarked > 0 ? r.unmarked + " unmarked, nothing counted yet" : "No classes counted yet";
        String unit = r.subject.kind.equals("lab") ? "sessions" : "periods";
        String base = r.present + " of " + r.held + " " + unit + ", " + Math.round(r.pct) + "%";
        if (r.low) {
            if (r.need < 0) return base + ". Cannot reach " + r.subject.minPct + "%.";
            return base + ". Attend the next " + r.need + " to get back to " + r.subject.minPct + "%.";
        }
        if (r.skip <= 0) return base + ". You cannot skip any more.";
        return base + ". You can skip " + r.skip + " more.";
    }

    static String warning(Context c) {
        if (!on(c)) return "";
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Row r : compute(c)) {
            if (r.held == 0 || n >= 3) continue;
            if (r.low || r.skip <= 1) {
                sb.append(r.subject.name).append(" ").append(Math.round(r.pct)).append("%");
                sb.append(r.low ? ", below " + r.subject.minPct + "%" : ", " + Math.max(0, r.skip) + " to spare").append('\n');
                n++;
            }
        }
        return sb.length() == 0 ? "" : "Attendance\n" + sb;
    }

    static Schedule.Block find(Context c, String dayKey, long slotId) {
        Calendar day = Schedule.parseDay(dayKey);
        if (day == null) return null;
        for (Schedule.Block b : classesOn(c, day)) if (b.slotId == slotId) return b;
        return null;
    }

    static void markSheet(Activity a, String dayKey, long slotId, Runnable done) {
        Schedule.Block b = find(a, dayKey, slotId);
        if (b == null) {
            if (done != null) done.run();
            return;
        }
        String[] items = {"Present", "Bunked", "Cancelled", "Taken by other faculty"};
        new MaterialAlertDialogBuilder(a)
                .setTitle(b.title + ", " + Ui.clock(b.start) + " to " + Ui.clock(b.end))
                .setItems(items, (d, i) -> {
                    if (i < 3) {
                        Marks.set(a, dayKey, slotId, i + 1, 0);
                        if (done != null) done.run();
                    } else {
                        pickOther(a, dayKey, b, done);
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    static void pickOther(Activity a, String dayKey, Schedule.Block b, Runnable done) {
        List<Db.Subject> subs = new ArrayList<>();
        for (Db.Subject s : Db.get(a).subjects()) if (s.id != b.subjectId) subs.add(s);
        String[] names = new String[subs.size()];
        for (int i = 0; i < names.length; i++) names[i] = subs.get(i).name;
        new MaterialAlertDialogBuilder(a)
                .setTitle("Which subject was taught?")
                .setItems(names, (d, i) -> {
                    Marks.set(a, dayKey, b.slotId, Marks.OTHER, subs.get(i).id);
                    if (done != null) done.run();
                })
                .setNegativeButton("Back", (d, w) -> markSheet(a, dayKey, b.slotId, done))
                .show();
    }

    static void dayDialog(Activity a, String dayKey, Runnable done) {
        Calendar day = Schedule.parseDay(dayKey);
        if (day == null) return;
        List<Schedule.Block> list = classesOn(a, day);
        if (list.isEmpty()) {
            Toast.makeText(a, "No counted classes on that day.", Toast.LENGTH_LONG).show();
            if (done != null) done.run();
            return;
        }
        Db db = Db.get(a);
        Set<Long> legacy = db.absencesOn(dayKey);
        String[] labels = new String[list.size()];
        for (int i = 0; i < labels.length; i++) {
            Schedule.Block b = list.get(i);
            String st = Marks.label(a, db.mark(dayKey, b.slotId), legacy.contains(b.slotId));
            labels[i] = Ui.clock(b.start) + "  " + b.title + "   " + (st.isEmpty() ? "Unmarked" : st);
        }
        new MaterialAlertDialogBuilder(a)
                .setTitle("Mark classes")
                .setItems(labels, (d, i) -> markSheet(a, dayKey, list.get(i).slotId, () -> {
                    if (done != null) done.run();
                    dayDialog(a, dayKey, done);
                }))
                .setPositiveButton("All unmarked present", (d, w) -> {
                    markAllPresent(a, dayKey);
                    if (done != null) done.run();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    static int markAllPresent(Context c, String dayKey) {
        int n = 0;
        for (Pending p : pending(c, dayKey)) {
            Marks.set(c, p.day, p.block.slotId, Marks.PRESENT, 0);
            n++;
        }
        return n;
    }

    static int markEveryPendingPresent(Context c) {
        int n = 0;
        for (Pending p : pending(c, null)) {
            Marks.set(c, p.day, p.block.slotId, Marks.PRESENT, 0);
            n++;
        }
        return n;
    }

    static int unmarkedTotal(Context c) {
        return pending(c, null).size();
    }
}
