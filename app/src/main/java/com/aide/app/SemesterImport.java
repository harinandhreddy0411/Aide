package com.aide.app;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class SemesterImport {

    private SemesterImport() {}

    static String read(Context c, Uri uri) throws Exception {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("no stream");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 2000000) throw new IllegalStateException("too big");
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static String apply(Context c, String json) {
        JSONObject root;
        try {
            String s = json == null ? "" : json.trim();
            if (s.startsWith("﻿")) s = s.substring(1);
            root = new JSONObject(s);
        } catch (Exception e) {
            return "That file is not a valid Aide semester file.";
        }
        TimetableImport.Result r = TimetableImport.fromJson(root.toString());
        if (r.error != null) return r.error;

        String start = "";
        String end = "";
        JSONObject sem = root.optJSONObject("semester");
        if (sem != null) {
            start = valid(sem.optString("start", ""));
            end = valid(sem.optString("end", ""));
            if (start == null || end == null || !start.isEmpty() && !end.isEmpty() && start.compareTo(end) > 0) return "The semester dates in that file are not valid.";
        }

        Db db = Db.get(c);
        db.deleteAllSlots();
        db.deleteAllSubjects();
        db.clearAbsences();

        JSONArray subs = root.optJSONArray("subjects");
        if (subs != null) {
            for (int i = 0; i < subs.length(); i++) {
                JSONObject o = subs.optJSONObject(i);
                if (o == null) continue;
                String code = o.optString("code", "").trim();
                String name = o.optString("name", "").trim();
                if (code.isEmpty() && name.isEmpty()) continue;
                Db.Subject sub = new Db.Subject();
                sub.code = code.isEmpty() ? name : code;
                sub.name = name.isEmpty() ? code : name;
                sub.kind = "lab".equalsIgnoreCase(o.optString("kind", "")) ? "lab" : "theory";
                int pct = o.optInt("pct", 75);
                sub.minPct = pct >= 1 && pct <= 100 ? pct : 75;
                db.saveSubject(sub);
            }
        }

        TimetableImport.replace(c, r.entries);

        JSONObject meals = root.optJSONObject("meals");
        if (meals != null) {
            for (String kind : new String[]{"breakfast", "lunch", "dinner"}) {
                JSONObject perDay = meals.optJSONObject(kind);
                if (perDay == null) continue;
                for (int dow = 2; dow <= 6; dow++) {
                    String v = perDay.optString(Schedule.dayName(dow).substring(0, 3), "");
                    String[] p = v.split("-");
                    if (p.length != 2) continue;
                    int a = Changes.minutes(p[0]);
                    int b = Changes.minutes(p[1]);
                    if (a < 0 || b <= a) continue;
                    Db.Meal m = new Db.Meal();
                    m.kind = kind;
                    m.dow = dow;
                    m.startMin = a;
                    m.endMin = b;
                    db.saveMeal(m);
                }
            }
        }

        if (!start.isEmpty()) {
            Prefs.setSemester(c, start, end);
            Prefs.setAttendFrom(c, start);
            db.deleteDayModesFrom(start);
        }

        db.clearDayAsks();
        int asks = 0;
        JSONArray arr = root.optJSONArray("asks");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String kind = o.optString("kind", "").trim();
                String from = valid(o.optString("from", ""));
                String to = valid(o.optString("to", o.optString("from", "")));
                if (from == null || to == null || from.isEmpty() || to.isEmpty() || from.compareTo(to) > 0) continue;
                if (!kind.equals("holiday") && !kind.equals("workday")) continue;
                Db.DayAsk a = new Db.DayAsk();
                a.from = from;
                a.to = to;
                a.kind = kind;
                a.label = o.optString("label", "").trim();
                db.saveDayAsk(a);
                asks++;
            }
        }

        Agenda.rearm(c);
        Schedule.changed(c);
        List<Db.Subject> all = db.subjects();
        return "Imported " + r.entries.size() + " slots, " + all.size() + " subjects and " + asks + " day questions."
                + (start.isEmpty() ? "" : " Attendance counts from " + start + ".");
    }

    private static String valid(String s) {
        String t = s == null ? "" : s.trim();
        if (t.isEmpty()) return "";
        return Schedule.parseDay(t) == null ? null : t;
    }
}
