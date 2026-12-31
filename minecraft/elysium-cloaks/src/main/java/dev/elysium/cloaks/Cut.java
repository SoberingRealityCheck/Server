package dev.elysium.cloaks;

/** The three pieces. The colour is that of undyed cloth. */
public enum Cut {
    CAPE("cape", 0xB9A98C), CLOAK("cloak", 0x6E5440), SERAPE("serape", 0xB98A46);

    public final String id;
    public final int undyed;

    Cut(String id, int undyed) {
        this.id = id;
        this.undyed = undyed;
    }
}
