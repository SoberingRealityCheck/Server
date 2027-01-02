package dev.elysium.fauna;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.elysium.guide.Almanac;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** When each species is in its region. Terms are solar terms, 0 (early February) to 23. The birds' dates are in birds.yaml (arrivals.py). */
final class Calendar {
    /** The term it is now in the Overworld, or -1 without seasons. Kept by {@link #turn}. */
    static volatile int now = -1;
    /** The day of the year, 0 to 365 from 1 January, and the year. */
    static volatile double day = -1;
    private static volatile int year;

    /** Days from the first birds to half of them, and again to the last; days a species may be early or late, and its region with it. */
    static final double CHANGE = 11, EARLY = 6, LOCAL = 2;

    /** days: when the numbers of a species change, in order. share: how much of it is there from then on. west: it leaves that way. */
    private record Year(double[] days, double[] share, boolean west, int seed, int local) {}
    private static final Map<String, Year> YEARS = new ConcurrentHashMap<>();

    /** Takes a form's dates from forms.json. One without any is there all year. */
    static void read(String id, JsonObject form) {
        if (!form.has("turns")) return;
        JsonArray turns = form.getAsJsonArray("turns");
        double[] days = new double[turns.size()], share = new double[days.length];
        for (int i = 0; i < days.length; i++) {
            JsonArray turn = turns.get(i).getAsJsonArray();
            days[i] = turn.get(0).getAsDouble();
            share[i] = turn.get(1).getAsDouble();
        }
        JsonElement west = form.get("west");
        YEARS.put(id, new Year(days, share, west != null && west.getAsBoolean(), form.get("species").getAsString().hashCode(), id.hashCode()));
    }

    /** Looks at the calendar. True when enough time has gone by for the animals to have changed. */
    static boolean turn(Level level) {
        int term = Almanac.term(level);
        double today = Almanac.day(level);
        if (term == now && Math.abs(today - day) < 1) return false;
        year = Almanac.year(level);
        day = today;
        now = term;
        return true;
    }

    static void forget() { now = -1; day = -1; }

    /** How much of a species is there in a term, from 0 (gone) to 1; in the present one, today. */
    static double here(Forms.Form form, int term) {
        return term < 0 ? 1 : on(form, term == now && day >= 0 ? day : (35 + (term + 0.5) * 365 / 24) % 365);
    }

    /** The same on a day of this year. */
    static double on(Forms.Form form, double day) {
        Year y = YEARS.get(form.id());
        if (y == null) return 1;
        int n = y.days.length;
        double late = (unit(y.seed, year) * 2 - 1) * EARLY + (unit(y.local, year) * 2 - 1) * LOCAL, at = Math.floorMod((long) Math.floor(day - late), 365L) + (day - late - Math.floor(day - late));
        for (int i = 0; i < n; i++) {
            double since = at - y.days[i];
            since -= 365 * Math.round(since / 365);
            if (Math.abs(since) >= CHANGE) continue;
            double t = (since + CHANGE) / (2 * CHANGE), before = y.share[(i + n - 1) % n];
            return before + (y.share[i] - before) * t * t * (3 - 2 * t);
        }
        int last = n - 1;
        for (int i = 0; i < n; i++) if (y.days[i] <= at) last = i;
        return y.share[last];
    }

    /** Whether a species comes and goes at all. */
    static boolean moves(Forms.Form form) { return form != null && YEARS.containsKey(form.id()); }

    /** How many of a species are on the move: 1 in the middle of their coming or going, and less for one that stops here on its way. */
    static double passing(Forms.Form form) {
        Year y = YEARS.get(form.id());
        if (y == null || day < 0) return 0;
        double change = Math.abs(on(form, day + CHANGE / 2) - on(form, day - CHANGE / 2));
        return y.days.length > 2 ? Math.max(change, on(form, day) * 0.5) : change;
    }

    /** Where all meridians of the 1:1 map meet, in blocks north of its middle (elysium-tiles/FORMAT.md). */
    private static final double POLE = 7_436_000;

    /** The way birds fly from a place at this time of year, in radians from east over south: south from mid July, and back from January. */
    static double way(Forms.Form form, double x, double z) {
        Year y = form == null ? null : YEARS.get(form.id());
        double south = Math.atan2(z + POLE, x);
        return south + (y != null && y.west ? Math.PI / 2 : 0) + (day > 195 ? 0 : Math.PI);
    }

    static boolean ever(Forms.Form form) {
        for (int term = 0; term < 24; term++) if (here(form, term) > 0) return true;
        return false;
    }

    /** 0 to 1, always the same for the same two numbers. */
    static double unit(long a, long b) {
        long h = a * 0x9E3779B97F4A7C15L ^ (b + 0x632BE59BD9B4E019L) * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ h >>> 31) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 29) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 32) & 0xffffffL) / (double) 0x1000000L;
    }

    private Calendar() {}
}
