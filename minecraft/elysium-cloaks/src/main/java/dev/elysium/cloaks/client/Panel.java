package dev.elysium.cloaks.client;

import org.joml.Vector3f;

/** One flat, stiff piece: a corner, the way across and the way down, in the frame of the torso or the head, and its size in dots. */
final class Panel {
    enum Kind { PLAIN, ROLL, HOOD_SIDE, HOOD_ROOF, HOOD_BACK, ARCH, RIM, YOKE, HIDDEN }

    final Vector3f corner, across, down, normal = new Vector3f();
    final boolean flipped, onHead;
    final int w, h;
    final Kind kind;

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
}
