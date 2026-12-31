package dev.elysium.robots;

import net.minecraft.world.phys.Vec3;

/** A torn cable: a few weights on a string, hung from the hull and dragged about by it. Client only. */
public final class Cable {
    private static final double SAG = 0.035, KEEP = 0.93;
    public final double x, y, z;
    private final double link;
    public final Vec3[] at, was;

    public Cable(double x, double y, double z, double length, int links) {
        this.x = x;
        this.y = y;
        this.z = z;
        link = length / links;
        at = new Vec3[links + 1];
        was = new Vec3[links + 1];
    }

    public void tick(Vec3 root, double floor) {
        if (at[0] == null || at[0].distanceTo(root) > 4) {
            for (int i = 0; i < at.length; i++) at[i] = was[i] = root.add(0, -link * i, 0);
            return;
        }
        for (int i = 1; i < at.length; i++) {
            Vec3 now = at[i];
            at[i] = now.add(now.subtract(was[i]).scale(KEEP)).add(0, -SAG, 0);
            was[i] = now;
        }
        was[0] = at[0];
        at[0] = root;
        for (int round = 0; round < 4; round++) for (int i = 1; i < at.length; i++) {
            Vec3 gap = at[i].subtract(at[i - 1]);
            double off = gap.length() - link;
            Vec3 fix = gap.normalize().scale(off);
            if (i == 1) at[i] = at[i].subtract(fix);
            else {
                at[i] = at[i].subtract(fix.scale(0.5));
                at[i - 1] = at[i - 1].add(fix.scale(0.5));
            }
            if (at[i].y < floor) at[i] = new Vec3(at[i].x, floor, at[i].z);
        }
    }
}
