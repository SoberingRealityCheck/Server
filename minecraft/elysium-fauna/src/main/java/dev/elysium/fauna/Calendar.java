package dev.elysium.fauna;

/** When each species is in its region. Terms are solar terms, 0 (early February) to 23. */
final class Calendar {
    /** The term it is now in the Overworld, or -1 without seasons. Kept by {@link ElysiumFauna}. */
    static volatile int now = -1;

    /** How much of a species is there in a term, from 0 (gone) to 1. Everyone stays all year so far. */
    static double here(Forms.Form form, int term) { return 1; }

    static boolean ever(Forms.Form form) {
        if (here(form, -1) > 0) return true;
        for (int term = 0; term < 24; term++) if (here(form, term) > 0) return true;
        return false;
    }

    private Calendar() {}
}
