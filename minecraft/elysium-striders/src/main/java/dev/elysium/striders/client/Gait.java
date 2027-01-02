package dev.elysium.striders.client;

import dev.elysium.striders.Giant;
import dev.elysium.striders.Sway;

import static dev.elysium.striders.ElysiumStriders.DRAW;
import static dev.elysium.striders.ElysiumStriders.PLUNGE;
import static dev.elysium.striders.ElysiumStriders.TREAD;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * How one walks. No keyframes: a foot stays where it was put, on the ground or down in the lava, until the body has left it
 * behind. Then it is drawn up clear of the surface, carried forward and let down again, never two on one side or at one end.
 * The body leans off the leg that is in the air. Kept by the client, which alone needs it.
 */
final class Gait implements Sway {
    static final int FL = 0, FR = 1, BL = 2, BR = 3;
    /** How far below the surface a foot goes when the lava is deeper than that. */
    private static final double DIP = 1.15;

    static final class Foot {
        Vec3 from, to, tip, was;
        float step = 1, time = 12;
        /** The surface it stands in, or NaN on dry ground. */
        double surface = Double.NaN, left = Double.NaN;
        boolean out;
    }

    final Foot[] feet = {new Foot(), new Foot(), new Foot(), new Foot()};
    private Vec3 last, going = Vec3.ZERO;
    private int idle;
    private double ground = Double.NaN;
    float lift, liftO, roll, rollO, pitch, pitchO;

    @Override public double lift() { return lift; }

    void tick(Strider e) {
        Vec3 pos = e.position();
        float build = Giant.build(e, e.isBaby());
        double moved = last == null ? 0 : pos.distanceTo(last);
        if (last == null || moved > 6) {
            for (int i = 0; i < 4; i++) {
                Foot f = feet[i];
                f.tip = f.was = f.from = f.to = land(e, f, home(e, i, build), build);
                f.step = 1;
            }
            last = pos;
            going = Vec3.ZERO;
        }
        going = going.lerp(pos.subtract(last).multiply(1, 0, 1), 0.3);
        last = pos;
        double speed = going.length();
        idle = speed > 0.01 ? 0 : idle + 1;
        float time = (float) Mth.clamp(17 - speed / build * 48, 6, 15);

        Vec3 lead = going.scale(time * 1.4);
        if (lead.length() > 1.7 * build) lead = lead.normalize().scale(1.7 * build);
        int up = 0, last = -1;
        for (int i = 0; i < 4; i++) if (feet[i].step < 1) { up++; last = i; }
        int next = -1;
        double most = (speed > 0.01 ? 0.45 : 0.7) * build;
        for (int i = 0; i < 4; i++) {
            Foot f = feet[i];
            f.was = f.tip;
            if (f.step < 1) continue;
            double off = flat(f.tip, home(e, i, build));
            // Standing about, it now and then shifts its weight.
            if (idle > 60 && up == 0 && e.getRandom().nextInt(900) == 0) off += 1;
            if (off > most) { most = off; next = i; }
        }
        boolean clear = up == 0 || up == 1 && next + last == 3 && feet[last].step > 0.3f;
        if (next >= 0 && (clear || up < 3 && most > 2.3 * build)) {
            Foot f = feet[next];
            f.from = f.tip;
            f.left = f.surface;
            f.to = land(e, f, home(e, next, build).add(lead), build);
            f.step = 0;
            f.time = time;
            f.out = Double.isNaN(f.left);
        }
        Level level = e.level();
        RandomSource r = e.getRandom();
        for (int i = 0; i < 4; i++) {
            Foot f = feet[i];
            if (f.step >= 1) continue;
            if (f.step < 0.55f && f.step > 0) f.to = f.to.lerp(land(e, f, home(e, i, build).add(lead), build), 0.35);
            f.step = Math.min(1, f.step + 1 / f.time);
            double t = f.step, far = Mth.clamp((t - 0.12) / 0.76, 0, 1);
            far = far * far * (3 - 2 * far);
            double deep = Math.max(depth(f.left, f.from), depth(f.surface, f.to));
            double high = Math.sin(Math.PI * Math.pow(t, 0.85)) * (0.9 * build + deep) + Mth.lerp(t, f.from.y, f.to.y);
            f.tip = new Vec3(Mth.lerp(far, f.from.x, f.to.x), high, Mth.lerp(far, f.from.z, f.to.z));
            boolean quiet = e.isSilent();
            if (!f.out && f.tip.y > f.left) {
                f.out = true;
                if (!quiet) level.playLocalSound(f.tip.x, f.left, f.tip.z, DRAW, e.getSoundSource(), 0.5f * build, pitch(r, build), false);
                for (int k = 0; k < 3; k++) level.addParticle(ParticleTypes.LAVA, f.tip.x, f.left + 0.1, f.tip.z, 0, 0, 0);
            }
            if (!Double.isNaN(f.left) && f.out && t < 0.9 && r.nextInt(3) == 0)
                level.addParticle(ParticleTypes.FALLING_LAVA, f.tip.x + (r.nextDouble() - 0.5) * 0.5 * build, f.tip.y, f.tip.z + (r.nextDouble() - 0.5) * 0.5 * build, 0, 0, 0);
            boolean wet = !Double.isNaN(f.surface);
            if (wet && f.was.y > f.surface && f.tip.y <= f.surface && t > 0.5) {
                if (!quiet) level.playLocalSound(f.tip.x, f.surface, f.tip.z, PLUNGE, e.getSoundSource(), 0.8f * build, pitch(r, build), false);
                for (int k = 0; k < 4; k++) level.addParticle(ParticleTypes.LAVA, f.tip.x, f.surface + 0.1, f.tip.z, 0, 0, 0);
            }
            if (!wet && f.step == 1 && !quiet) level.playLocalSound(f.tip.x, f.tip.y, f.tip.z, TREAD, e.getSoundSource(), 0.8f * build, pitch(r, build), false);
        }
        lean(e, pos, build);
        if (((Giant) e).elysium$state() == Giant.MOLTEN && !e.isInvisible()) {
            // It spits and drips and smokes.
            double a = e.yBodyRot * Mth.DEG_TO_RAD, fore = (r.nextDouble() * 4.4 - 2.2) * build, side = (r.nextDouble() * 1.6 - 0.8) * build, mid = e.getY() + (((Giant) e).elysium$height(1) - 1.05) * build;
            double x = pos.x + Math.cos(a) * side - Math.sin(a) * fore, z = pos.z + Math.sin(a) * side + Math.cos(a) * fore;
            if (r.nextInt(14) == 0) level.addParticle(ParticleTypes.LAVA, x, mid + 1.1 * build, z, 0, 0, 0);
            if (r.nextInt(4) == 0) level.addParticle(ParticleTypes.FALLING_LAVA, x, mid - 1.3 * build, z, 0, 0, 0);
            if (r.nextInt(8) == 0) level.addParticle(ParticleTypes.SMOKE, x, mid + 1.2 * build, z, 0, 0.03, 0);
        }
    }

    /** The body: lower on the side whose leg is up, tilted with the ground its feet are on. */
    private void lean(Strider e, Vec3 pos, float build) {
        double[] y = new double[4], air = new double[4];
        for (int i = 0; i < 4; i++) {
            Foot f = feet[i];
            y[i] = Mth.clamp((Double.isNaN(f.surface) ? f.to.y : f.surface) - pos.y, -1.2, 1.2) / build;
            air[i] = f.step < 1 ? Math.sin(Math.PI * f.step) : 0;
        }
        double mean = (y[0] + y[1] + y[2] + y[3]) / 4, breath = Math.sin((e.tickCount + e.getId() * 7) * 0.045) * 0.035;
        double up = mean * 0.45 + breath - 0.07 * (air[0] + air[1] + air[2] + air[3]);
        double side = (air[FL] + air[BL] - air[FR] - air[BR]) * 0.045 + (y[FR] + y[BR] - y[FL] - y[BL]) * 0.09;
        double nose = (air[FL] + air[FR] - air[BL] - air[BR]) * 0.030 + (y[BL] + y[BR] - y[FL] - y[FR]) * 0.10;
        liftO = lift; rollO = roll; pitchO = pitch;
        lift = Mth.lerp(0.14f, lift, (float) up * build);
        roll = Mth.lerp(0.12f, roll, (float) side);
        pitch = Mth.lerp(0.12f, pitch, (float) nose);
    }

    private static float pitch(RandomSource r, float build) { return (0.92f + r.nextFloat() * 0.16f) / (float) Math.sqrt(build); }
    private static double depth(double surface, Vec3 foot) { return Double.isNaN(surface) ? 0 : Math.max(0, surface - foot.y); }
    private static double flat(Vec3 a, Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); }

    /** Where a foot belongs when it stands square. Folded down, the feet go wider. */
    private static Vec3 home(Strider e, int i, float build) {
        float fold = (Giant.STAND - ((Giant) e).elysium$height(1)) / (Giant.STAND - Giant.LOW);
        double side = (i % 2 == 0 ? 1 : -1) * (1.1 + 0.9 * fold) * build, fore = (i < 2 ? 1.5 + 0.35 * fold : -1.6 - 0.35 * fold) * build;
        double a = e.yBodyRot * Mth.DEG_TO_RAD, cos = Math.cos(a), sin = Math.sin(a);
        return new Vec3(e.getX() + cos * side - sin * fore, e.getY(), e.getZ() + sin * side + cos * fore);
    }

    /** Sets the foot's surface and returns where the sole goes. Where a wall is in the way the foot is put nearer the body. */
    private static Vec3 land(Strider e, Foot f, Vec3 at, float build) {
        Level level = e.level();
        for (double near : new double[]{1, 0.6, 0.3}) {
            double x = Mth.lerp(near, e.getX(), at.x), z = Mth.lerp(near, e.getZ(), at.z);
            double top = e.getY() + 2.4 * build;
            BlockPos.MutableBlockPos p = BlockPos.containing(x, top, z).mutable();
            if (near > 0.3 && solid(level, p, x, z) > 0) continue;
            for (double low = e.getY() - 3.2 * build; p.getY() >= Mth.floor(low); p.move(0, -1, 0)) {
                if (level.getFluidState(p).is(FluidTags.LAVA)) {
                    double surface = p.getY() + level.getFluidState(p).getHeight(level, p), sole = surface - DIP * build;
                    while (p.getY() > sole) {
                        p.move(0, -1, 0);
                        double floor = solid(level, p, x, z);
                        if (floor > 0) { sole = Math.max(sole, p.getY() + floor); break; }
                    }
                    f.surface = surface;
                    return new Vec3(x, sole, z);
                }
                double floor = solid(level, p, x, z);
                if (floor > 0) {
                    f.surface = Double.NaN;
                    return new Vec3(x, p.getY() + floor, z);
                }
            }
        }
        f.surface = Double.NaN;
        return new Vec3(at.x, e.getY() - 0.6 * build, at.z);      // nothing under it: it hangs
    }

    private static double solid(Level level, BlockPos p, double x, double z) {
        BlockState s = level.getBlockState(p);
        if (s.isAir()) return 0;
        VoxelShape shape = s.getCollisionShape(level, p);
        return shape.isEmpty() ? 0 : shape.max(net.minecraft.core.Direction.Axis.Y);
    }
}
