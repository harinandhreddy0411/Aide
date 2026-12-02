package com.aide.app;

import android.content.Context;

final class Marks {

    static final int PRESENT = 1;
    static final int BUNKED = 2;
    static final int CANCELLED = 3;
    static final int OTHER = 4;

    private Marks() {}

    static void set(Context c, String day, long slotId, int state, long subjectId) {
        Db db = Db.get(c);
        int[] old = db.mark(day, slotId);
        boolean wasCancelled = old != null && old[0] == CANCELLED;
        db.setAbsent(day, slotId, false);
        db.setMark(day, slotId, state, state == OTHER ? subjectId : 0);
        Notify.cancel(c, Agenda.markId(slotId, day));
        if (state == CANCELLED) {
            Changes.cancelSlot(c, slotId, day, true);
        } else if (wasCancelled) {
            Changes.cancelSlot(c, slotId, day, false);
        }
        NextItemWidget.refresh(c);
    }

    static void clear(Context c, String day, long slotId) {
        Db db = Db.get(c);
        int[] old = db.mark(day, slotId);
        db.setAbsent(day, slotId, false);
        db.clearMark(day, slotId);
        Notify.cancel(c, Agenda.markId(slotId, day));
        if (old != null && old[0] == CANCELLED) Changes.cancelSlot(c, slotId, day, false);
        NextItemWidget.refresh(c);
    }

    static String label(Context c, int[] m, boolean legacyAbsent) {
        if (m == null) return legacyAbsent ? "Bunked" : "";
        if (m[0] == PRESENT) return "Present";
        if (m[0] == BUNKED) return "Bunked";
        if (m[0] == CANCELLED) return "Cancelled";
        Db.Subject s = Db.get(c).subject(m[1]);
        return s == null ? "Other faculty" : "Taught as " + s.name;
    }
}
