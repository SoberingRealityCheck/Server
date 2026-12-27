package dev.elysium.longlegs;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Where the tips of the legs are. Nothing here is keyframed: each leg holds on where it is until the body has left
 * that hold behind, then swings to a new one found by feeling out in its own direction and toward where the body is
 * going. Each animal has its own number and lengths of leg. Kept by the client, which alone needs it.
 */
public final class Legs {
    public static final class Leg {
        final Vec3 way;
        public final float length, thick, beat;
        Vec3 from, to;
        float step = 1;
        public Vec3 tip, was;
        public boolean holding;

        Leg(Vec3 way, float length, float thick, float beat) {
            this.way = way;
            this.length = length;
            this.thick = thick;
            this.beat = beat;
        }
    }

    public final Leg[] legs;

    Legs(int seed) {
        RandomSource r = RandomSource.create(seed);
        legs = new Leg[7 + r.nextInt(4)];
        for (int i = 0; i < legs.length; i++) {
            // Spread evenly round a ball, then shaken.
            double y = 1 - 2 * (i + 0.5) / legs.length, ring = Math.sqrt(1 - y * y), turn = i * 2.39996 + r.nextDouble() * 0.7;
            Vec3 way = new Vec3(Math.cos(turn) * ring, y * 0.8 - 0.25, Math.sin(turn) * ring).normalize();
            legs[i] = new Leg(way, 4.5f + r.nextFloat() * 4, 0.13f + r.nextFloat() * 0.09f, r.nextFloat() * 6.28f);
        }
    }

    void tick(Level level, Vec3 body, Vec3 going, int age) {
        int swinging = 0;
        for (Leg leg : legs) if (leg.step < 1) swinging++;
        for (Leg leg : legs) {
            boolean lost = leg.tip == null || leg.tip.distanceTo(body) > leg.length * 1.4;
            if (lost) {
                leg.to = leg.tip = leg.was = feel(level, leg, body, going);
                leg.from = leg.to;
                leg.step = 1;
                continue;
            }
            leg.was = leg.tip;
            if (leg.step < 1) {
                leg.step = Math.min(1, leg.step + 0.17f);
                double arc = Math.sin(leg.step * Math.PI) * 1.1;
                leg.tip = leg.from.lerp(leg.to, leg.step).add(body.subtract(leg.to).normalize().scale(arc));
                continue;
            }
            if (!leg.holding) {
                // Nothing to hold: it trails, and waves about looking.
                double t = age * 0.11 + leg.beat;
                leg.tip = leg.tip.lerp(body.add(leg.way.scale(leg.length * 0.6)).add(Math.sin(t) * 0.8, Math.cos(t * 0.7) * 0.6, Math.cos(t) * 0.8), 0.15);
            }
            boolean due = leg.tip.distanceTo(body) > leg.length || (age + (int) (leg.beat * 20)) % 37 == 0;
            if (due && swinging < 2 + legs.length / 4) {
                Vec3 next = feel(level, leg, body, going);
                if (next.distanceTo(leg.tip) > 0.8) {
                    leg.from = leg.tip;
                    leg.to = next;
                    leg.step = 0;
                    swinging++;
                }
            }
        }
    }

    private static Vec3 feel(Level level, Leg leg, Vec3 body, Vec3 going) {
        Vec3 way = leg.way.add(going.scale(6)).normalize();
        BlockHitResult hit = level.clip(new ClipContext(body, body.add(way.scale(leg.length)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        leg.holding = hit.getType() == HitResult.Type.BLOCK;
        return leg.holding ? hit.getLocation() : body.add(way.scale(leg.length * 0.6));
    }
}
