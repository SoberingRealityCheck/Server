package dev.elysium.cloaks.client;

import dev.elysium.cloaks.Cut;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * One worn piece of cloth: strips of flat panels, whose hinges are points joined by threads, pulled by weight and pushed by the air. It is worked out in the world's
 * axes, so it swings and trails as the body turns under it, and kept in the torso's frame for drawing.
 */
final class Cloth {
    private static final int STEPS = 4, ROUNDS = 5;
    /** Pixels a second each second: a little under real weight, which reads better at this size. */
    private static final float WEIGHT = 150;
    /** How much air moves each cut, against gravity. */
    private static final float[] LIGHT = {0.95F, 0.8F, 0.6F};

    final Cut cut;
    /** So that two people side by side do not flutter in step. */
    private final int beat;
    final Shape shape;
    final boolean armored, hoodUp;
    final HoodFit fit;
    private final int n;
    /** For each hinge: its strip, its row in the strip, and where it was cut to hang. */
    private final Shape.Strip[] strip;
    private final int[] row;
    private final float[] cx, cy, cz;
    /** Threads: pairs of hinges, how far apart they were cut, and how firmly they keep to it. */
    private final int[] a, b;
    private final float[] length, firm;
    /** World axes: where each hinge is and was a step ago, and the way its panel faces. */
    private final float[] x, y, z, ox, oy, oz, nx, ny, nz;
    /** The torso's frame: after this tick and after the last. */
    private final float[] bx, by, bz, lx, ly, lz;
    private double phase;
    private boolean settled;

    Cloth(Cut cut, int beat, boolean armored, boolean hoodUp, HoodFit fit) {
        this.cut = cut;
        this.beat = beat;
        this.armored = armored;
        this.hoodUp = hoodUp;
        this.fit = fit;
        shape = new Shape(cut, armored, hoodUp, fit);
        n = shape.points;
        strip = new Shape.Strip[n];
        row = new int[n];
        cx = new float[n]; cy = new float[n]; cz = new float[n];
        List<float[]> ties = new ArrayList<>();
        for (Shape.Strip s : shape.strips) {
            for (int r = 0; r <= s.panels; r++) {
                int i = s.first + r;
                strip[i] = s;
                row[i] = r;
                cx[i] = s.top.x + s.out.x * r * 0.4F;
                cy[i] = s.top.y + r * s.length;
                cz[i] = s.top.z + s.out.z * r * 0.4F;
                if (r > 0) ties.add(new float[]{i - 1, i, s.length, 1});
                if (r > 1) ties.add(new float[]{i - 2, i, 2 * s.length, 0.15F});
            }
        }
        // strips side by side pull on each other a little, so that they move as one cloth
        for (Shape.Strip s : shape.strips) {
            for (Shape.Strip t : shape.strips) {
                if (t.first <= s.first || s.top.distance(t.top) > 10 || s.out.dot(t.out) < -0.5F) continue;
                for (int r = 1; r <= Math.min(s.panels, t.panels); r++) {
                    int i = s.first + r, j = t.first + r;
                    ties.add(new float[]{i, j, (float) Math.sqrt(sq(cx[i] - cx[j]) + sq(cy[i] - cy[j]) + sq(cz[i] - cz[j])), 0.12F});
                }
            }
        }
        a = new int[ties.size()];
        b = new int[a.length];
        length = new float[a.length];
        firm = new float[a.length];
        for (int i = 0; i < a.length; i++) {
            a[i] = (int) ties.get(i)[0];
            b[i] = (int) ties.get(i)[1];
            length[i] = ties.get(i)[2];
            firm[i] = ties.get(i)[3];
        }
        x = new float[n]; y = new float[n]; z = new float[n];
        ox = new float[n]; oy = new float[n]; oz = new float[n];
        nx = new float[n]; ny = new float[n]; nz = new float[n];
        bx = cx.clone(); by = cy.clone(); bz = cz.clone();
        lx = bx.clone(); ly = by.clone(); lz = bz.clone();
    }

    private static float sq(float v) { return v * v; }

    void tick(Body body) {
        if (body.lying) {
            settled = false;
            for (int i = 0; i < n; i++) keep(i, cx[i], cy[i], cz[i]);
            return;
        }
        if (!settled) {
            // put on, or got up: start as it was cut and let it fall before anyone sees it
            Vector3f p = new Vector3f();
            for (int i = 0; i < n; i++) {
                body.now.transformPosition(p.set(cx[i], cy[i], cz[i]));
                x[i] = ox[i] = p.x; y[i] = oy[i] = p.y; z[i] = oz[i] = p.z;
            }
            settled = true;
            for (int k = 0; k < 20; k++) steps(body, true);
        }
        steps(body, false);
        Vector3f p = new Vector3f();
        for (int i = 0; i < n; i++) {
            body.back.transformPosition(p.set(x[i], y[i], z[i]));
            keep(i, p.x, p.y, p.z);
        }
    }

    private void keep(int i, float px, float py, float pz) {
        lx[i] = bx[i]; ly[i] = by[i]; lz[i] = bz[i];
        bx[i] = px; by[i] = py; bz[i] = pz;
    }

    private void steps(Body body, boolean still) {
        float dt = 0.05F / STEPS, drag = 0.985F;
        Vector3f p = new Vector3f(), air = new Vector3f();
        float hug = body.armored ? Shape.ARMOR + 0.2F : 0.4F;
        for (int step = 1; step <= STEPS; step++) {
            float t = still ? 1 : step / (float) STEPS;
            body.airBefore.lerp(body.air, t, air);
            float speed = air.length();
            // gusts run along the cloth from the shoulders down, quicker in faster air
            phase += dt * (3.5 + 1.9 * speed);
            normals(body);
            float across = (float) Math.sqrt(air.x * air.x + air.z * air.z) + 1e-3F, sideX = -air.z / across, sideZ = air.x / across;
            for (int i = 0; i < n; i++) {
                if (row[i] == 0) continue;
                int r = row[i] * 3;
                float c = strip[i].column * 0.45F;
                float vx = (x[i] - ox[i]) * drag, vy = (y[i] - oy[i]) * drag, vz = (z[i] - oz[i]) * drag;
                double ph = phase - r * 0.75 + c * 0.35;
                float gust = speed * (0.30F * (float) Math.sin(ph) + 0.16F * (float) Math.sin(ph * 2.3 + c * 1.1 + beat % 7));
                float lift = speed * 0.22F * (float) Math.sin(ph * 1.4 + c * 0.9);
                float swell = 1 + 0.25F * (float) Math.sin(ph * 0.37);
                float ax = (air.x * swell + sideX * gust) * Body.PX - vx / dt, ay = (air.y + lift) * Body.PX - vy / dt,
                        az = (air.z * swell + sideZ * gust) * Body.PX - vz / dt;
                float into = (ax * nx[i] + ay * ny[i] + az * nz[i]) * 2.3F * LIGHT[cut.ordinal()];
                float slip = 0.45F * LIGHT[cut.ordinal()];
                float fx = into * nx[i] + slip * ax, fy = into * ny[i] + slip * ay - WEIGHT, fz = into * nz[i] + slip * az;
                if (!still) {
                    fx += body.jolt.x;
                    fy += body.jolt.y * 0.6F;
                    fz += body.jolt.z;
                }
                ox[i] = x[i]; oy[i] = y[i]; oz[i] = z[i];
                x[i] += vx + fx * dt * dt;
                y[i] += vy + fy * dt * dt;
                z[i] += vz + fz * dt * dt;
            }
            Vector3f q = new Vector3f();
            for (int i = 0; i < n; i++) {
                if (row[i] != 0) continue;
                body.before.transformPosition(p.set(cx[i], cy[i], cz[i]));
                body.now.transformPosition(q.set(cx[i], cy[i], cz[i]));
                p.lerp(q, t);
                x[i] = ox[i] = p.x; y[i] = oy[i] = p.y; z[i] = oz[i] = p.z;
            }
            for (int round = 0; round < ROUNDS; round++) {
                threads();
                if (round >= ROUNDS - 2) outside(body, hug);
            }
        }
    }

    private void threads() {
        for (int k = 0; k < a.length; k++) {
            int i = a[k], j = b[k];
            float dx = x[j] - x[i], dy = y[j] - y[i], dz = z[j] - z[i];
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 1e-5F) continue;
            float pull = (d - length[k]) / d * firm[k];
            boolean hi = row[i] == 0, hj = row[j] == 0;
            float wi = hi ? 0 : hj ? 1 : 0.5F, wj = hj ? 0 : hi ? 1 : 0.5F;
            x[i] += dx * pull * wi; y[i] += dy * pull * wi; z[i] += dz * pull * wi;
            x[j] -= dx * pull * wj; y[j] -= dy * pull * wj; z[j] -= dz * pull * wj;
        }
    }

    /** Keeps each point on its own side of the torso, arms and legs, and off the ground. */
    private void outside(Body body, float hug) {
        Vector3f p = new Vector3f();
        for (int i = 0; i < n; i++) {
            if (row[i] == 0) continue;
            body.back.transformPosition(p.set(x[i], y[i], z[i]));
            float dx = strip[i].out.x, dz = strip[i].out.z;
            float hx = p.y < 12.5F ? armored ? 10 : 8.2F : armored ? 5.4F : 4.2F, room = hx * Math.abs(dx) + (2.1F + hug) * Math.abs(dz);
            if (armored && dz < 0) room += 1.3F;                         // the chest
            room += Math.min(body.reach(p.x, p.y, dz > 0) , 8) * Math.abs(dz);
            float in = room - (p.x * dx + p.z * dz);
            boolean moved = in > 0;
            if (moved) {
                p.x += dx * in;
                p.z += dz * in;
            }
            // a blanket is too heavy to turn over
            float highest = cy[i] * 0.6F;
            if (cut == Cut.SERAPE && p.y < highest) {
                p.y = highest;
                moved = true;
            }
            if (moved) {
                body.now.transformPosition(p);
                // rub: what slides along the body loses some of its speed
                ox[i] += (x[i] - ox[i]) * 0.2F; oy[i] += (y[i] - oy[i]) * 0.2F; oz[i] += (z[i] - oz[i]) * 0.2F;
                x[i] = p.x; y[i] = p.y; z[i] = p.z;
            }
            if (y[i] < 0.6F) y[i] = Math.max(y[i], 0.6F);
        }
    }

    /** The way each panel faces: square to its strip's width and to the way it hangs. */
    private void normals(Body body) {
        Vector3f w = new Vector3f(), d = new Vector3f();
        for (int i = 0; i < n; i++) {
            if (row[i] == 0) continue;
            body.now.transformDirection(strip[i].across, w);
            d.set(x[i] - x[i - 1], y[i] - y[i - 1], z[i] - z[i - 1]);
            w.cross(d).normalize();
            nx[i] = w.x; ny[i] = w.y; nz[i] = w.z;
        }
    }

    /** The cloth at one moment, in the torso's frame: every hinge. */
    record Frame(Cloth cloth, float[] x, float[] y, float[] z) {}

    Frame at(float partial) {
        float[] px = new float[n], py = new float[n], pz = new float[n];
        for (int i = 0; i < n; i++) {
            px[i] = lx[i] + (bx[i] - lx[i]) * partial;
            py[i] = ly[i] + (by[i] - ly[i]) * partial;
            pz[i] = lz[i] + (bz[i] - lz[i]) * partial;
        }
        return new Frame(this, px, py, pz);
    }
}
