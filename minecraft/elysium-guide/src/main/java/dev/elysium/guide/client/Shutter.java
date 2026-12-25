package dev.elysium.guide.client;

/** The camera while a photograph is being taken; read by FovMixin. */
public final class Shutter {
    /** Field-of-view multiplier to hold, or 0 to leave the view alone. */
    public static float zoom;
    static boolean hid;

    private Shutter() {}
}
