package dev.elysium.mounts.client;

import dev.elysium.mounts.Elk;
import dev.elysium.mounts.ElysiumMounts;
import dev.elysium.mounts.Reins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * The reins. Forward rides at the speed the game gives the animal. The sprint key breaks into a gallop and ends it; a gallop
 * lasts as long as the animal has wind, which comes back at any slower pace and hardly goes on a road. The reins key lets the
 * animal go on by itself: it keeps to a road, goes round what is in the way and stops at a drop, left and right turn it, and
 * the rider is free to look about.
 */
public final class Rider implements Reins {
    static final Rider ME = new Rider();
    /** What a gallop adds to the animal's own speed, and the fastest any goes: about 20 blocks a second. */
    private static final float GALLOP = 0.55f, FASTEST = 0.46f;

    private AbstractHorse mount;
    private boolean loose, gallop, spent, sprintWas, forwardWas;
    /** 0 to 1: how far into the gallop it is, and how much wind it has. */
    private float surge, wind = 1;
    /** Where it was told to go, where it is heading to get round something, and where the view turns with it. */
    private float want, aim, view;
    private int held, tick;
    private boolean brake;
    private int asked;

    /** How far a step up still has to be shown: the picture climbs over a few ticks what the animal climbs in one. */
    private double lift, liftWas;
    private boolean grounded;

    boolean riding() { return mount != null; }
    AbstractHorse mount() { return mount; }
    boolean loose() { return loose; }
    boolean galloping() { return gallop; }
    float wind() { return wind; }

    @Override
    public boolean holds(AbstractHorse m, Player rider) { return rider instanceof LocalPlayer && !(m instanceof Camel) && m.isSaddled(); }

    /** The reins key. */
    void toggle() {
        if (mount == null) return;
        loose = !loose;
        want = aim = view = mount.getYRot();
        held = 0;
        brake = false;
        say(loose ? "elysium_mounts.reins_loose" : "elysium_mounts.reins_taken");
    }

    private static void say(String key) { Minecraft.getInstance().player.sendOverlayMessage(Component.translatable(key)); }

    /** Seconds of gallop in it: every animal has its own, and elk last longer. */
    private static float stamina(AbstractHorse m) {
        float own = (m.getUUID().getMostSignificantBits() & 1023) / 1023f;
        return (m instanceof Elk ? 38 : 26) + 16 * own;
    }

    @Override
    public Vec3 input(AbstractHorse m, Player rider, Vec3 usual) {
        Minecraft mc = Minecraft.getInstance();
        if (m != mount) take(m);
        tick++;
        boolean forward = rider.zza > 0, back = rider.zza < 0;
        if (loose && (back || forward && !forwardWas)) { loose = false; say("elysium_mounts.reins_taken"); }
        forwardWas = forward;
        boolean going = loose || forward;

        // With "Sprint: Toggle" in the options the key flips at each press, otherwise it is down while held.
        boolean sprint = mc.options.keySprint.isDown();
        if (sprint != sprintWas && (sprint || mc.options.toggleSprint().get())) {
            if (gallop) gallop = false;
            else asked = 5;
        }
        if (asked > 0 && --asked >= 0 && going && !spent) { gallop = true; asked = 0; }     // also when pressed just before setting off
        sprintWas = sprint;
        if (!going || m.isInWater()) gallop = false;
        if (gallop) {
            wind -= (Pilot.onRoad(m) ? 0.3f : 1) / (stamina(m) * 20);
            if (wind <= 0) { wind = 0; gallop = false; spent = true; }
        } else {
            wind = Math.min(1, wind + 1f / (20 * (going ? 24 : 10)));
            if (wind > 0.3f) spent = false;
        }
        surge += ((gallop ? 1 : 0) - surge) * (gallop ? 0.07f : 0.12f);
        if (usual.equals(Vec3.ZERO) && m.isStanding()) return usual;                       // rearing, as the game has it

        if (loose) {
            float turn = rider.xxa > 0 ? -1 : rider.xxa < 0 ? 1 : 0;
            if (turn != 0) want = aim = m.getYRot() + turn * Mth.lerp(surge, 11, 7);
            else if (tick % 2 == 0) {
                Pilot.Way way = Pilot.look(m, want, surge > 0.4f ? 15 : 10);
                aim = way.yaw();
                if (way.road()) want = Mth.approachDegrees(want, aim, 6);                  // a bend in the road is where it was going
                held = way.clear() < 1.6f ? held + 1 : 0;
                // Room to stop in: what it slides once it pulls up, and the two ticks until the next look. Short of that it turns first.
                double pace = m.getDeltaMovement().horizontalDistance();
                brake = way.ahead() < 1.2 + pace * 5;
                if (brake || way.clear() < 6) gallop = false;
                if (held > 6) {
                    loose = false;
                    m.playSound(SoundEvents.HORSE_BREATHE, 0.8f, 1);
                    say("elysium_mounts.reins_stopped");
                    return Vec3.ZERO;
                }
            }
            if (turn == 0 && (held > 0 || brake)) return Vec3.ZERO;
            return new Vec3(0, 0, 1);
        }
        return forward ? new Vec3(usual.x * (1 - surge), 0, usual.z) : usual;
    }

    @Override
    public Vec2 rotation(AbstractHorse m, Player rider, Vec2 usual) {
        if (m != mount) return usual;
        float now = m.getYRot();
        if (loose) {
            float next = now + Mth.clamp(Mth.wrapDegrees(aim - now) * 0.35f, -9, 9);
            // The view goes round with the animal, but not with each step aside.
            float follow = Mth.wrapDegrees(next - view) * 0.12f;
            view += follow;
            rider.setYRot(rider.getYRot() + follow);
            return new Vec2(0, next);
        }
        // It turns after the rider's eyes: at once when standing, in a wider bend the faster it goes.
        float off = Mth.wrapDegrees(rider.getYRot() - now), most = Mth.lerp(surge, 38, 11);
        view = now;
        return new Vec2(usual.x, now + Mth.clamp(off * Mth.lerp(surge, 0.75f, 0.4f), -most, most));
    }

    @Override
    public float speed(AbstractHorse m, Player rider, float usual) { return Math.max(usual, Math.min(FASTEST, usual * (1 + GALLOP * surge))); }

    private void take(AbstractHorse m) {
        mount = m;
        loose = gallop = spent = false;
        wind = 1;
        surge = 0;
        lift = liftWas = 0;
        grounded = false;
        want = aim = view = m.getYRot();
        sprintWas = Minecraft.getInstance().options.keySprint.isDown();
        forwardWas = true;
    }

    /** After every tick. */
    void tick(Minecraft mc) {
        if (mount != null && (mc.player == null || mc.player.getVehicle() != mount)) { mount = null; loose = gallop = false; surge = 0; lift = liftWas = 0; }
        if (mount == null) return;
        liftWas = lift;
        double rose = mount.getY() - mount.yo;
        boolean ground = mount.onGround();
        if (ground && grounded && rose > 0.3 && rose < 2.3) lift = Math.max(-2.3, lift - rose);
        lift *= 0.68;
        if (lift > -0.005) lift = 0;
        grounded = ground;
    }

    /** How far below its place the mount and its rider are drawn just now. */
    public static double drop(net.minecraft.world.entity.Entity e, float partial) {
        Rider r = ME;
        if (r.mount == null || r.lift == 0 && r.liftWas == 0 || e != r.mount && e.getVehicle() != r.mount) return 0;
        return Mth.lerp(partial, r.liftWas, r.lift);
    }
}
