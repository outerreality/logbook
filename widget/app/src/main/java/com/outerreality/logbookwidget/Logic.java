package com.outerreality.logbookwidget;

import java.util.List;

/**
 * What the widget shows and when, worked out from the logbook's summary. No Android parts, so it can be tested alone.
 *
 * A leg shows from showAt (4 hours before departure) until it blocks out: FlightAware's actual out time (out), or, without
 * one, the expected out time (until: the new estimate when it's delayed). The next leg comes up as soon as the one before
 * it is gone, if it's within its own 4 hours.
 */
public final class Logic {
    private Logic() {}

    public static final long MIN = 60000L;

    /** One leg from the logbook's summary. */
    public static final class Leg {
        public String key = "", flt = "", from = "", to = "", sched = "", gate = "", term = "", code = "", codeTerm = "", codeGates = "", alt = "";
        public long dep, showAt, until;
        public int late;
        public boolean gchg, out, codeRow = true;
    }

    /** The leg that's next (not blocked out, not past its out time), or null. It may not be showing yet. */
    public static Leg next(List<Leg> legs, long now) {
        if (legs == null) return null;
        Leg best = null;
        for (Leg l : legs) {
            if (l == null || l.out || l.until <= now) continue;
            if (best == null || l.until < best.until) best = l;
        }
        return best;
    }

    /** The leg the widget shows right now, or null (the widget is blank). */
    public static Leg showing(List<Leg> legs, long now) {
        Leg n = next(legs, now);
        return n != null && now >= n.showAt ? n : null;
    }

    /** "In 3h 12m", "In 42m" (rounded up, like the app). */
    public static String countdown(Leg l, long now) {
        long min = (l.until - now + MIN - 1) / MIN;
        if (min < 1) min = 1;
        long h = min / 60, m = min % 60;
        return "In " + (h > 0 ? h + "h " + m + "m" : m + "m");
    }

    /** The departure time shown: the scheduled local time, moved by the delay ("11:55" + 45 = "12:40"). */
    public static String shownTime(Leg l) {
        if (l.sched == null || !l.sched.matches("\\d\\d:\\d\\d")) return "";
        int t = Integer.parseInt(l.sched.substring(0, 2)) * 60 + Integer.parseInt(l.sched.substring(3)) + Math.max(0, l.late);
        t = ((t % 1440) + 1440) % 1440;
        return String.format(java.util.Locale.US, "%02d:%02d", t / 60, t % 60);
    }

    /** When the widget next needs redrawing: the countdown's next change, the leg leaving, or the next leg appearing. 0 = never. */
    public static long nextRedraw(List<Leg> legs, long now) {
        Leg s = showing(legs, now);
        if (s != null) {
            long left = s.until - now;
            long step = left % MIN;
            if (step == 0) step = MIN;
            return Math.min(now + step, s.until);
        }
        Leg n = next(legs, now);
        return n != null ? n.showAt : 0;
    }

    /** How long until the next download of the summary (ms). */
    public static long nextFetchDelay(List<Leg> legs, long now, boolean lastFailed) {
        if (lastFailed) return 15 * MIN;
        Leg n = next(legs, now);
        if (n == null) return 60 * MIN;
        if (now >= n.showAt - 20 * MIN) return 10 * MIN;            // showing (or about to): every 10 minutes
        return Math.max(MIN, Math.min(60 * MIN, n.showAt - now));     // else hourly, and right when it's due to show
    }

    public static String normTerm(String t) {
        if (t == null) return "";
        return t.toUpperCase(java.util.Locale.US).replaceFirst("^TERM(?:INAL)?\\.?\\s*", "").replaceFirst("^T(?=\\d)", "").trim();
    }
}
