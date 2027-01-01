package dev.elysium.mounts.client;

import dev.elysium.mounts.Elk;
import dev.elysium.mounts.Deck;
import dev.elysium.mounts.ElysiumMounts;
import dev.elysium.mounts.ElysiumMounts.Act;
import dev.elysium.mounts.Prayers;
import dev.elysium.mounts.Reins;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Rider and animal. The rider asks: forward heads it where they look and brings it up to a canter, which is the speed the
 * game gives it; the sprint key asks for one pace more, back for one less and held for a halt; left and right turn it. It keeps
 * the pace and heading it was given, and the rider is free to look about. How it carries that out is its own affair (Mind): it
 * goes round what is in the way, slows for bad ground, leaps fences, balks at a drop and shies from monsters. A rider who keeps
 * asking always gets their way.
 */
public final class Rider implements Reins {
    static final Rider ME = new Rider();
    static final int HALT = 0, WALK = 1, TROT = 2, CANTER = 3, GALLOP = 4;
    /** Each pace as a part of the animal's own speed, and the fastest any goes: about 20 blocks a second. */
    private static final float[] PACES = {0, 0.3f, 0.62f, 1, 1.55f};
    static final float FASTEST = 0.46f;
    /** The wind it needs back, once spent, before it gallops again. */
    static final float RESTED = 0.3f;

    private AbstractHorse mount;
    private Mind mind;
    /** What the rider has asked for, how fast it is going (as in PACES), and how much wind it has, 0 to 1. */
    private int pace, took;
    private float go, wind = 1;
    private boolean spent, sprintWas, forward, forwardWas, sprung;
    /** For how long forward and back have been held, and how long until it answers. */
    private int pressed, pulled, answer, asked;
    /** The heading it was given, the one it takes to get there, and the one the view turns with. */
    private float want, aim, view;
    private Pilot.Way way;
    /** Ticks it has stood at a drop, ticks it does as told whatever is ahead, and ticks it backs away. */
    private int balked, forced, backing;
    private int tick, still, leapt, calmed, patted;

    /** How far a step up still has to be shown: the picture climbs over a few ticks what the animal climbs in one. */
    private double lift, liftWas;
    private boolean grounded;
    /** Whether it stood on the ground a tick ago, and for how many ticks since it has been going over an edge. */
    private boolean onFoot;
    private int over, held;
    /** For how long yet it counts as on a ship. */
    private int aboard;

    boolean riding() { return mount != null; }
    AbstractHorse mount() { return mount; }
    float going() { return go; }
    float wind() { return wind; }
    /** The pace asked for, and the one it takes. */
    int pace() { return pace; }
    int took() { return took; }
    boolean spent() { return spent; }
    public static boolean rides(net.minecraft.world.entity.Entity e) { return ME.mount != null && e == ME.mount; }

    /** For the tests. */
    public static String state() {
        return ME.mount == null ? "not riding" : Gauge.state() + " " + String.format("pace %d took %d quick %.2f clear %.0f rough %d going %.2f want %.0f aim %.0f facing %.0f balked %d forced %d fear %.2f trust %.3f wind %.2f leaps %d | %s", ME.pace, ME.took, Gait.quick(), ME.way == null ? -1 : ME.way.clear(), ME.way == null ? -1 : ME.way.rough(), ME.go, Mth.wrapDegrees(ME.want),
                Mth.wrapDegrees(ME.aim), Mth.wrapDegrees(ME.mount.getYRot()), ME.balked, ME.forced, ME.mind.fear, ElysiumMounts.trust(ME.mount), ME.wind, ME.mind.leaps, ME.mind);
    }

    /** For the tests: almost out of wind. */
    public static String tire() { ME.wind = 0.04f; return "tired"; }

    @Override
    public boolean holds(AbstractHorse m, Player rider) { return rider instanceof LocalPlayer && !(m instanceof Camel) && m.isSaddled(); }

    private static void act(byte what) { ClientPlayNetworking.send(new Act(what)); }

    /** The whistle key, in the saddle: a pat settles it. */
    void pat() {
        if (mount == null || patted > 0) return;
        patted = 8;
        calmed = 30;
        Minecraft.getInstance().player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        mind.fear = 0;
        mind.bolt = 0;
        balked = 0;
        act(Act.PAT);
    }

    /** An animal's own character, the same every time it is ridden, and what it is feeling. What it shares with its rider is trust. */
    private static final class Mind {
        final float bold, eager, steady, seconds;
        float fear;
        int bolt, snorted, reared, leaps;
        /** Where fear comes from, and what it has noticed already. */
        Vec3 from;
        final Map<Integer, Integer> seen = new HashMap<>();

        Mind(AbstractHorse m) {
            long own = m.getUUID().getMostSignificantBits() ^ m.getUUID().getLeastSignificantBits() * 31;
            float b = (own & 255) / 255f;
            bold = m instanceof Elk ? 0.4f + 0.6f * b : b;
            eager = (own >> 8 & 255) / 255f;
            steady = (own >> 16 & 255) / 255f;
            seconds = (m instanceof Elk ? 38 : 26) + 16 * ((own >> 24 & 255) / 255f);
        }

        /** 0 for a timid animal that hardly knows its rider, 1 for one that would follow them anywhere. */
        float nerve(AbstractHorse m) { return Mth.clamp(0.4f * bold + 0.7f * ElysiumMounts.trust(m) + (Prayers.has(m, Prayers.KINSHIP) ? 0.2f : 0), 0, 1); }

        @Override public String toString() { return String.format("bold %.2f eager %.2f steady %.2f", bold, eager, steady); }
    }

    @Override
    public Vec3 input(AbstractHorse m, Player rider, Vec3 usual) {
        if (m != mount) take(m);
        tick++;
        float nerve = mind.nerve(m);
        listen(m, rider, nerve);
        if (tick % 5 == 0) feel(m, rider, nerve);
        if (usual.equals(Vec3.ZERO) && m.isStanding()) { go *= 0.6f; return usual; }                      // rearing, as the game has it

        // A ship's deck it sees as it does the land (Deck). On anything else that the world knows nothing of, it goes where it is told, as in the game.
        if (ElysiumMounts.aboard(m)) aboard = 20; else if (aboard > 0) aboard = m.onGround() ? 0 : aboard - 1;
        if (aboard > 0 && Deck.on(m) == null) { way = null; balked = 0; if (forward || turning(rider)) aim = want = rider.getYRot() + (turning(rider) ? rider.xxa > 0 ? -40 : 40 : 0); }
        else steer(m, rider, nerve);
        if (backing > 0) { backing--; go = 0; return new Vec3(0, 0, -0.35); }

        // Run up against something and left to itself, it gives up. Held forward it pushes on, as in the game.
        held = !forward && go > 0.5f && m.getDeltaMovement().horizontalDistance() < 0.05 ? held + 1 : 0;
        if (held > 12) { pace = HALT; held = 0; }

        // The pace it takes: what was asked, less what the ground, its wind and its nerves take off.
        int can = pace;
        if (answer > 0) { answer--; can = Math.min(can, Math.max(WALK, nearest(go))); }
        if (mind.bolt > 0 && pace > HALT) { mind.bolt--; can = Math.min(GALLOP, can + 1); }
        if (m.isInWater() && !Prayers.has(m, Prayers.WAVE_RIDER)) can = Math.min(can, CANTER);
        if (pace > HALT && m.getFluidHeight(net.minecraft.tags.FluidTags.WATER) >= 0.3 && Prayers.has(m, Prayers.WAVE_RIDER)) m.setDeltaMovement(m.getDeltaMovement().with(net.minecraft.core.Direction.Axis.Y, 0.25));
        if (way != null && forced == 0 && pace > HALT) {
            // Ordinary hills are no reason to slow down, least of all when it is sent at them.
            boolean tight = way.clear() < 7;
            can = Math.min(can, forward ? tight || way.rough() > 14 ? CANTER : GALLOP : tight || way.rough() > 12 ? TROT : way.rough() > 8 ? CANTER : GALLOP);
            if (stopping()) can = HALT;
        }
        if (can == GALLOP && spent) can = CANTER;
        wind(m, can);
        took = can;
        float to = PACES[can], change = to - go;
        go += Mth.clamp(change, forward || pace > HALT && !stopping() ? -0.09f : -0.14f, 0.05f + 0.035f * mind.eager);
        if (Math.abs(to - go) < 0.01f) go = to;

        if (go < 0.02f && rider.zza < 0 && pulled > 8) return new Vec3(0, 0, usual.z);                     // backs up, as the game has it
        leap(m, nerve);
        descend(m);
        if (go > 0.02f) { if (still > 0) act(Act.LOOK_UP); still = 0; return new Vec3(0, 0, 1); }
        if (++still % 240 == 160) act(Act.GRAZE);
        return Vec3.ZERO;
    }

    /**
     * The game lets a mount fall off every step down and lose half its speed in the air, so on a hillside a gallop was no faster than a
     * canter. Here it keeps its speed over an edge, and its feet on the ground where that is no more than two blocks down.
     */
    private void descend(AbstractHorse m) {
        Vec3 d = m.getDeltaMovement();
        boolean ground = m.onGround();
        if (aboard > 0) { onFoot = false; over = 0; return; }
        double v = 2.2 * speed(m, null, (float) m.getAttributeValue(Attributes.MOVEMENT_SPEED)), dx = -Mth.sin(m.getYRot() * Mth.DEG_TO_RAD), dz = Mth.cos(m.getYRot() * Mth.DEG_TO_RAD);
        if (ground || go < 0.5f || m.isInWater() || leapt > 10) {
            if (ground && over > 0 && d.horizontalDistance() > v * 0.55) m.setDeltaMovement(dx * v * 0.546, d.y, dz * v * 0.546);      // what it would have had on the flat
            over = 0;
        } else if (onFoot && d.y <= 0 || over > 0 && over < 8) {
            over++;
            double down = d.y;
            if (over == 1) for (double far = 2.1; far > 1; far--) if (!m.level().noCollision(m, m.getBoundingBox().move(0, -far, 0))) down = -far;
            m.setDeltaMovement(dx * v * 0.94, down, dz * v * 0.94);
        }
        onFoot = ground;
    }

    private static boolean turning(Player rider) { return rider.xxa != 0; }

    private static int nearest(float go) { int p = 0; while (p < GALLOP && PACES[p] < go - 0.05f) p++; return p; }

    /** What the rider asks for. */
    private void listen(AbstractHorse m, Player rider, float nerve) {
        Minecraft mc = Minecraft.getInstance();
        forwardWas = forward;
        forward = rider.zza > 0;
        boolean back = rider.zza < 0;
        int was = pace;
        if (forward) {
            pressed++;
            if (pace < WALK) pace = WALK;
            else if (pressed > 6 && pace < CANTER && go >= PACES[pace] - 0.1f) pace++;                     // held, it goes on up to a canter
        } else pressed = 0;
        // Let go of at a drop it would not take, it stands and waits; pressed again soon after, it knows its rider means it.
        if (forwardWas && !forward && balked > 4) { refused = tick; pace = HALT; }
        if (forward && !forwardWas) urged = tick - refused < 100;
        if (back) {
            if (pulled++ == 0 && pace > HALT) pace = Math.min(pace, Math.max(WALK, nearest(go))) - 1;
            if (pulled > 7) pace = HALT;
            mind.bolt = 0;
        } else pulled = 0;
        // With "Sprint: Toggle" in the options the key flips at each press, otherwise it is down while held.
        boolean sprint = mc.options.keySprint.isDown();
        boolean clicked = false;
        while (mc.options.keySprint.consumeClick()) clicked = true;                                        // a tap can fall between two ticks
        if (clicked && !sprintWas || sprint != sprintWas && (sprint || mc.options.toggleSprint().get())) asked = 5;
        sprintWas = sprint;
        if (asked == 5) askedAt = tick;
        if (forward && !forwardWas && tick - askedAt < 6 && !back) pace = GALLOP;                          // both keys at once, whichever is seen first
        if (asked > 0) {
            asked--;
            // With forward held it is wanted flat out; without, one pace more.
            if (!back) { pace = forward ? GALLOP : Math.min(GALLOP, pace + 1); asked = 0; }
        }
        if (pace > was && !forward) answer = Math.round((1 - nerve) * 8 * (1.2f - mind.eager));            // a green horse thinks about it
    }

    private void wind(AbstractHorse m, int can) {
        if (go > 1.1f) {
            wind -= (Pilot.onRoad(m) ? 0.3f : 1) * (Prayers.has(m, Prayers.LONG_WIND) ? 0.5f : 1) / (mind.seconds * 20);
            if (wind <= 0 && !spent) { wind = 0; spent = true; mind.snorted = -1000; snort(); }
        } else {
            wind = Math.min(1, wind + 1f / (20 * (go > 0.1f ? 24 : 10)));
            if (wind > RESTED) spent = false;
        }
        if (spent && pace == GALLOP) { pace = CANTER; Gauge.refuse(); winded(); }
    }

    /** Room to stop in: what it slides once it pulls up, and the two ticks until the next look. */
    private double room(AbstractHorse m) { return 1.2 + m.getDeltaMovement().horizontalDistance() * 5; }

    private boolean stopping() { return forced == 0 && way != null && way.ahead() < room(mount) && (way.drop() || !forward); }

    /** Where to: the heading it was given, and the way it finds along it. */
    private void steer(AbstractHorse m, Player rider, float nerve) {
        float turn = rider.xxa > 0 ? -1 : rider.xxa < 0 ? 1 : 0;
        if (forward) want = rider.getYRot() + turn * 40;
        else if (turn != 0) want = m.getYRot() + turn * Mth.lerp(Math.min(go, 1.5f) / 1.5f, 13, 20);
        if (forced > 0) {                                                                                  // it has given in
            forced = forward ? Math.max(2, forced) : forced - 1;
            aim = want;
            if (forward && way != null && tick % 4 == 0 && (way = Pilot.look(m, want, 10, 0)).ahead() > 8) forced = 0;
            return;
        }
        if (pace == HALT && go < 0.05f) { aim = want; way = null; balked = 0; return; }
        if (tick % 2 == 0) {
            float stray = forward ? 0 : (float) Math.sin(tick * 0.021 + mind.steady * 40) * (1 - nerve) * (1 - mind.steady) * 7;   // it wanders a little
            float shy = !forward && mind.fear > 0.25f && mind.from != null ? shy(m, want) * mind.fear * (1 - nerve) : 0;   // held forward, it goes where it is sent: a charge has to land
            way = Pilot.look(m, want + stray + shy, go > 1.1f ? 15 : 10, forward ? 5 : 8);
            aim = way.yaw();
            if (way.road() && !forward) want = Mth.approachDegrees(want, aim, 6);                          // a bend in the road is where it was going
        }
        if (way == null) { aim = want; return; }
        // Against a wall, a rider at the reins is let run into it as in the game: there is nothing to fear and doorways are narrow.
        if (forward && way.clear() < 1.6f && !way.drop()) aim = want;
        // It will not go over a drop until its rider has made the point; a horse that trusts them takes less asking.
        boolean stuck = stopping() && way.clear() < 1.6f || stopping() && way.drop() && forward;
        if (!stuck) { balked = Math.max(0, balked - 1); return; }
        balked++;
        if (balked == 4) {
            if (nerve < 0.3f && forward && tick - mind.reared > 200) { mind.reared = tick; act(Act.REAR); }
            else snort();
            if (nerve < 0.5f && way.drop() && clearBehind(m)) backing = 5;
        }
        if (!forward && balked > 8) { pace = HALT; balked = 0; }
        else if (way.drop() && forward) {
            if (balked == 6) told();
            // Still holding the key from before is not insisting: it has to be pressed again.
            if (urged && pressed > Mth.lerp(nerve, 22, 6)) { forced = 30; balked = 0; }
        }
    }

    /** Once a session: how to make it go all the same. */
    private void told() {
        Minecraft mc = Minecraft.getInstance();
        if (toldOnce || mc.player == null) return;
        toldOnce = true;
        mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("elysium_mounts.balk", mc.options.keyUp.getTranslatedKeyMessage()));
    }

    /** Once a session: what the marks say when it can gallop no more. */
    private void winded() {
        Minecraft mc = Minecraft.getInstance();
        if (toldSpent || mc.player == null) return;
        toldSpent = true;
        mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("elysium_mounts.spent"));
    }

    private static boolean clearBehind(AbstractHorse m) {
        Vec3 back = Vec3.directionFromRotation(0, m.getYRot() + 180);
        return m.level().noCollision(m, m.getBoundingBox().move(back)) && !m.level().noCollision(m, m.getBoundingBox().move(back).move(0, -1.2, 0));
    }

    /** Degrees to turn so as to pass whatever it fears further off. */
    private float shy(AbstractHorse m, float heading) {
        double dx = mind.from.x - m.getX(), dz = mind.from.z - m.getZ();
        float to = Mth.wrapDegrees((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90 - heading);
        return Math.abs(to) > 110 ? 0 : to > 0 ? -45 : 45;
    }

    private void snort() {
        if (tick - mind.snorted < 60) return;
        mind.snorted = tick;
        act(Act.SNORT);
    }

    /** What it notices: a monster or a hunter makes any of them snort, often before the rider has seen it. The timid ones do more. */
    private void feel(AbstractHorse m, Player rider, float nerve) {
        mind.fear = Math.max(0, mind.fear - 0.05f - 0.08f * nerve);
        mind.seen.values().removeIf(at -> tick - at > 600);
        for (LivingEntity e : m.level().getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(16, 6, 16), e -> e != rider && e != m && e.isAlive()
                && !e.isInvisible() && (e instanceof net.minecraft.world.entity.monster.Enemy || e.is(ElysiumMounts.SCARES)))) {
            if (e instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame() || !m.hasLineOfSight(e)) continue;
            double far = e.distanceTo(m);
            boolean fresh = mind.seen.put(e.getId(), tick) == null;
            if (fresh) snort();
            float startle = Prayers.has(m, Prayers.WARHORSE) ? 0 : (float) (1 - far / 17) * (1 - nerve) * (calmed > 0 ? 0.3f : 1);
            if (startle > mind.fear || mind.from == null) { mind.fear = Math.max(mind.fear, startle); mind.from = e.position(); }
            if (!fresh || calmed > 0) continue;
            if (far < 7 && startle > 0 && nerve < 0.35f && go < 0.7f && tick - mind.reared > 200) { mind.reared = tick; act(Act.REAR); }
            else if (startle > 0.4f && pace >= TROT && !forward) mind.bolt = 40;
        }
    }

    /** At a canter or faster it takes a fence in its stride, as long as it can jump that high and has the nerve. */
    private void leap(AbstractHorse m, float nerve) {
        leapt--;
        if (leapt > 0 || aboard > 0 || go < 0.85f || !m.onGround() || m.maxUpStep() > 1.4f) return;
        double strength = m.getAttributeValue(Attributes.JUMP_STRENGTH), v = m.getDeltaMovement().horizontalDistance() / 0.546;
        if (strength < 0.52 || !(Minecraft.getInstance().player instanceof LocalPlayer p)) return;
        double at = Pilot.hurdle(m, 1 + v * 5);
        if (at < 0 || at - m.getBbWidth() / 2 > v * 4.4 + 0.15) return;
        if (nerve < 0.08f && !forward) { pace = HALT; snort(); return; }                                   // it pulls up in front of it
        int power = Mth.clamp((int) ((0.57 / strength - 0.4) / 0.4 * 90), 1, 90);
        m.onPlayerJump(power);
        p.connection.send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.START_RIDING_JUMP, power));
        leapt = 20;
        mind.leaps++;
    }

    @Override
    public Vec2 rotation(AbstractHorse m, Player rider, Vec2 usual) {
        if (m != mount) return usual;
        float now = m.getYRot(), quick = Math.min(1, go / 1.55f);
        // Round at once when standing, in a wider bend the faster it goes.
        float most = Mth.lerp(quick, 24, 10);
        float next = m.onGround() || m.isInWater() ? now + Mth.clamp(Mth.wrapDegrees(aim - now) * Mth.lerp(quick, 0.6f, 0.38f), -most, most) : now;
        if (forward) view = next;
        else {                                                                                             // the view goes round with it, but not with each step aside
            float follow = Mth.wrapDegrees(next - view) * 0.12f;
            view += follow;
            rider.setYRot(rider.getYRot() + follow);
        }
        return new Vec2(forward ? usual.x : 0, next);
    }

    @Override
    public float speed(AbstractHorse m, Player rider, float usual) { return backing > 0 || go < 0.02f ? usual : Math.min(Math.max(usual, FASTEST), usual * go); }

    private boolean urged, toldOnce, toldSpent;
    private int refused, askedAt;
    /** The mount last got off, and what wind it had then. */
    private java.util.UUID lastOf;
    private float lastWind;
    private long lastAt;
    private boolean lastSpent;

    private void leave() {
        if (mount == null) return;
        lastOf = mount.getUUID();
        lastWind = wind;
        lastAt = mount.level().getGameTime();
        lastSpent = spent;
        mount = null;
        pace = HALT;
        go = 0;
        lift = liftWas = 0;
    }

    private void take(AbstractHorse m) {
        leave();
        mount = m;
        mind = new Mind(m);
        pace = HALT;
        go = 0;
        forward = forwardWas = urged = false;
        // Getting off and straight back on gives it no more breath than standing would.
        wind = m.getUUID().equals(lastOf) ? Math.min(1, lastWind + Math.max(0, m.level().getGameTime() - lastAt) / 200f) : 1;
        spent = wind < RESTED && lastSpent;
        pressed = pulled = answer = asked = balked = forced = over = held = aboard = backing = still = leapt = calmed = patted = took = tick = 0;
        mind.snorted = mind.reared = refused = askedAt = -1000;
        way = null;
        lift = liftWas = 0;
        grounded = false;
        want = aim = view = m.getYRot();
        sprintWas = Minecraft.getInstance().options.keySprint.isDown();
    }

    /** After every tick. */
    void tick(Minecraft mc) {
        if (mount != null && (mc.player == null || mc.player.getVehicle() != mount || !mount.isSaddled())) leave();
        if (mount == null) return;
        if (calmed > 0) calmed--;
        if (patted > 0) patted--;
        liftWas = lift;
        double rose = mount.getY() - mount.yo;
        boolean ground = mount.onGround();
        if (ground && grounded && rose > 0.3 && rose < 2.3) lift = Math.max(-2.3, lift - rose);
        if (ground && rose < -0.3 && rose > -2.3 && go > 0.5f) lift = Math.min(2.3, lift - rose);
        lift *= 0.68;
        if (Math.abs(lift) < 0.005) lift = 0;
        grounded = ground;
    }

    /** How far below its place the mount and its rider are drawn just now. */
    public static double drop(net.minecraft.world.entity.Entity e, float partial) {
        Rider r = ME;
        if (r.mount == null || e != r.mount && e.getVehicle() != r.mount) return 0;
        return Mth.lerp(partial, r.liftWas, r.lift) + Gait.sway(partial);
    }

    /** The same for the view. Seen from outside it stays level, and so it does with the game's view bobbing off. */
    public static double view(net.minecraft.world.entity.Entity e, float partial) {
        if (ME.mount == null) return 0;
        var options = Minecraft.getInstance().options;
        return drop(e, partial) - (options.getCameraType().isFirstPerson() && options.bobView().get() ? 0 : Gait.sway(partial));
    }
}
