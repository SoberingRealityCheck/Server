package dev.elysium.cloaks.client;

import org.joml.Vector3f;

/** One flat, stiff piece: a corner, the way across and the way down, in the frame of the torso or the head, and its size in dots. */
final class Panel {
    enum Kind { PLAIN, ROLL, HOOD_SIDE, HOOD_ROOF, HOOD_SLANT, HOOD_BACK, ARCH, RIM, YOKE, HIDDEN }

    final Vector3f corner, across, down, normal = new Vector3f();
    final boolean flipped, onHead;
    final int w, h;
    final Kind kind;
    /** What is drawn of it: each part four corners, as shares of the way across and down. */
    static final float[] WHOLE = {0, 0, 1, 0, 1, 1, 0, 1};
    float[][] parts = {WHOLE};
    /** The band under the chin, or a scarf below a mask, which slide over the chest when the head bends. */
    boolean slides;

    /** Out: roughly the way its good side faces. */
    Panel(Vector3f corner, Vector3f across, Vector3f down, Vector3f out, Kind kind, boolean onHead) {
        this.corner = corner;
        this.across = across;
        this.down = down;
        this.kind = kind;
        this.onHead = onHead;
        w = Math.max(1, Math.round(across.length()));
        h = Math.max(1, Math.round(down.length()));
        across.cross(down, normal).normalize();
        flipped = normal.dot(out) < 0;
        if (flipped) normal.negate();
    }

    /** Cuts its upper corners off on a slant: so far in at the top, reaching so far down the sides. */
    Panel gable(float in, float low) {
        float a = in / across.length(), b = low / down.length();
        parts = new float[][]{{a, 0, 1 - a, 0, 1, b, 0, b}, {0, b, 1, b, 1, 1, 0, 1}};
        return this;
    }
}
