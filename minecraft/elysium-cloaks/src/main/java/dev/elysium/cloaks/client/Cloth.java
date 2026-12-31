package dev.elysium.cloaks.client;

import dev.elysium.cloaks.Cut;
import org.joml.Vector3f;

/**
 * One worn piece of cloth: points joined by threads, pulled by weight and pushed by the air. It is worked out in the world's
 * axes, so it swings and trails as the body turns under it, and kept in the torso's frame for drawing.
 */
final class Cloth {
    private static final int STEPS = 4, ROUNDS = 5;
    /** Pixels a second each second: a little under real weight, which reads better at this size. */
    private static final float WEIGHT = 150;

    final Cut cut;
    final int weave;
    final Shape shape;
    final Trim[] trims;
    final boolean armored, hoodUp;
    private final int n;
    /** World axes: where each point is and was a step ago. */
    private final float[] x, y, z, ox, oy, oz, nx, ny, nz;
    /** The torso's frame: after this tick and after the last. */
    private final float[] bx, by, bz, lx, ly, lz;
    private double phase;
    private boolean settled;

    Cloth(Cut cut, int weave, boolean armored, boolean hoodUp) {
        this.hoodUp = hoodUp;
        this.armored = armored;
        float grow = armored ? Trim.ARMOR : 0;
        this.cut = cut;
        this.weave = weave;
        shape = Shape.of(cut, weave, grow);
        trims = Trim.of(cut, grow, hoodUp);
        n = shape.x.length;
        x = new float[n]; y = new float[n]; z = new float[n];
        ox = new float[n]; oy = new float[n]; oz = new float[n];
        nx = new float[n]; ny = new float[n]; nz = new float[n];
        bx = shape.x.clone(); by = shape.y.clone(); bz = shape.z.clone();
        lx = bx.clone(); ly = by.clone(); lz = bz.clone();
    }

    void tick(Body body) {
        if (body.lying) {
            settled = false;
            for (int i = 0; i < n; i++) keep(i, shape.x[i], shape.y[i], shape.z[i]);
            return;
        }
        if (!settled) {
            // put on, or got up: start as it was cut and let it fall before anyone sees it
            Vector3f p = new Vector3f();
            for (int i = 0; i < n; i++) {
                body.now.transformPosition(p.set(shape.x[i], shape.y[i], shape.z[i]));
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
        float hug = body.armored ? Trim.ARMOR + 0.2F : 0.4F;
        for (int step = 1; step <= STEPS; step++) {
            float t = still ? 1 : step / (float) STEPS;
            body.airBefore.lerp(body.air, t, air);
            float speed = air.length();
            // gusts run along the cloth from the shoulders down, quicker in faster air
            phase += dt * (3.5 + 1.9 * speed);
            normals();
            float across = (float) Math.sqrt(air.x * air.x + air.z * air.z) + 1e-3F, sideX = -air.z / across, sideZ = air.x / across;
            for (int i = 0; i < n; i++) {
                if (shape.held[i]) continue;
                int r = i / shape.cols, c = i % shape.cols;
                float vx = (x[i] - ox[i]) * drag, vy = (y[i] - oy[i]) * drag, vz = (z[i] - oz[i]) * drag;
                double ph = phase - r * 0.75 + c * 0.35;
                float gust = speed * (0.30F * (float) Math.sin(ph) + 0.16F * (float) Math.sin(ph * 2.3 + c * 1.1 + weave % 7));
                float lift = speed * 0.22F * (float) Math.sin(ph * 1.4 + c * 0.9);
                float swell = 1 + 0.25F * (float) Math.sin(ph * 0.37);
                float ax = (air.x * swell + sideX * gust) * Body.PX - vx / dt, ay = (air.y + lift) * Body.PX - vy / dt,
                        az = (air.z * swell + sideZ * gust) * Body.PX - vz / dt;
                float into = (ax * nx[i] + ay * ny[i] + az * nz[i]) * 2.3F * shape.light;
                float slip = 0.45F * shape.light;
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
                if (!shape.held[i]) continue;
                body.before.transformPosition(p.set(shape.x[i], shape.y[i], shape.z[i]));
                body.now.transformPosition(q.set(shape.x[i], shape.y[i], shape.z[i]));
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
        for (int k = 0; k < shape.a.length; k++) {
            int i = shape.a[k], j = shape.b[k];
            float dx = x[j] - x[i], dy = y[j] - y[i], dz = z[j] - z[i];
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 1e-5F) continue;
            float firm = shape.firm[k];
            // cloth folds freely but does not stretch
            if (d < shape.length[k]) firm *= 0.35F;
            float pull = (d - shape.length[k]) / d * firm;
            boolean hi = shape.held[i], hj = shape.held[j];
            float wi = hi ? 0 : hj ? 1 : 0.5F, wj = hj ? 0 : hi ? 1 : 0.5F;
            x[i] += dx * pull * wi; y[i] += dy * pull * wi; z[i] += dz * pull * wi;
            x[j] -= dx * pull * wj; y[j] -= dy * pull * wj; z[j] -= dz * pull * wj;
        }
    }

    /** Keeps each point on its own side of the torso, arms and legs, and off the ground. */
    private void outside(Body body, float hug) {
        Vector3f p = new Vector3f();
        for (int i = 0; i < n; i++) {
            if (shape.held[i]) continue;
            body.back.transformPosition(p.set(x[i], y[i], z[i]));
            float dx = shape.outX[i], dz = shape.outZ[i];
            float hx = p.y < 12.5F ? armored ? 10 : 8.2F : armored ? 5.4F : 4.2F, room = hx * Math.abs(dx) + (2.1F + hug) * Math.abs(dz);
            room += Math.min(body.reach(p.x, p.y, dz > 0) , 8) * Math.abs(dz);
            float in = room - (p.x * dx + p.z * dz);
            boolean moved = in > 0;
            if (moved) {
                p.x += dx * in;
                p.z += dz * in;
            }
            // and under the mantle, where there is one
            float side = (float) Math.pow(Math.abs(dx), 1.7), behind = (float) Math.pow(Math.abs(dz), 1.7);
            float under = cut == Cut.CLOAK && p.y < 7.4F ? 9.5F * side + 4.1F * behind + (dz > 0 ? 0.5F * dz : 0) : cut == Cut.CAPE && p.y < 3.5F ? 3.5F : 99;
            float over = p.x * dx + p.z * dz - under - (armored ? Trim.ARMOR : 0);
            if (over > 0 && in <= 0) {
                p.x -= dx * over;
                p.z -= dz * over;
                moved = true;
            }
            // a blanket is too heavy to turn over
            float highest = shape.y[i] * 0.6F;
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

    private void normals() { normals(shape.rows, shape.cols, x, y, z, nx, ny, nz); }

    static void normals(int rows, int cols, float[] x, float[] y, float[] z, float[] nx, float[] ny, float[] nz) {
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int i = r * cols + c, l = c > 0 ? i - 1 : i, rt = c < cols - 1 ? i + 1 : i, u = r > 0 ? i - cols : i, d = r < rows - 1 ? i + cols : i;
                float ax = x[rt] - x[l], ay = y[rt] - y[l], az = z[rt] - z[l], bx = x[d] - x[u], by = y[d] - y[u], bz = z[d] - z[u];
                float X = ay * bz - az * by, Y = az * bx - ax * bz, Z = ax * by - ay * bx;
                float len = (float) Math.sqrt(X * X + Y * Y + Z * Z);
                if (len < 1e-5F) len = 1;
                nx[i] = X / len; ny[i] = Y / len; nz[i] = Z / len;
            }
        }
    }

    /** The cloth at one moment, in the torso's frame: x, y, z and the normal of every point. */
    record Frame(Cloth cloth, float[] x, float[] y, float[] z, float[] nx, float[] ny, float[] nz) {}

    Frame at(float partial) {
        float[] px = new float[n], py = new float[n], pz = new float[n];
        for (int i = 0; i < n; i++) {
            px[i] = lx[i] + (bx[i] - lx[i]) * partial;
            py[i] = ly[i] + (by[i] - ly[i]) * partial;
            pz[i] = lz[i] + (bz[i] - lz[i]) * partial;
        }
        Frame f = new Frame(this, px, py, pz, new float[n], new float[n], new float[n]);
        normals(shape.rows, shape.cols, px, py, pz, f.nx, f.ny, f.nz);
        return f;
    }
}
