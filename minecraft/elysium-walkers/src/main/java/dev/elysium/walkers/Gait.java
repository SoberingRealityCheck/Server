package dev.elysium.walkers;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * How a walker walks. Each foot stands on a real spot on the land and is lifted to a new one when the body has moved on.
 * The body is moved only by what the standing feet can give it. They push up, never pull down. Sideways they can only tip the weight over
 * the ground they cover: with the weight behind a foot the walker slows, past it the weight runs on, and before a leg lifts the weight
 * must first go over the others. It rides up over a standing leg and sinks between steps, because a leg keeps its length.
 * It is kept upright by a twist, so it keeps its balance whatever is built on it. The limbs are turned by motors to keep each foot on its spot.
 */
public final class Gait {
    /** How long a step takes, how long the weight goes over first, and how far past the standing feet it may be pushed from. */
    /** How much of its weight the feet really carry: 1 on its own, less under a balloon, and how long they have carried none. */
    private double borne = 1, weightless, leaning;
    /** How far the middle of the weight lies from the middle of the feet, as it stands; the feet go that far to be under it. */
    private final Vector3d shift = new Vector3d();
    private static final double BEAT = 0.28, SHIFT = 0.15, ROOM = 0.22;
    /** How far the body leans over the feet that carry it, how much of a stretched leg it comes down for, and how far it may leave its feet behind. */
    private static final double GRIP = 1, TIP = 0.3, SINK = 0.9, OVER = 0.45;
    /** How hard it is held to its speed and to its lean. */
    private static final double HOLD = 5, LEVEL = 4;
    /** How far ahead a foot lands: for a weight that strays, and in parts of a step. */
    private static final double CATCH = 0.7, HALF = 0.95;
    /** Top speed; the part of the push that needs no footing; how far ahead of the limbs the motors aim. */
    private static final double PACE = 1.7, HELP = 0.3, LAG = 0.035;
    /** How fast joints may turn, in radians a second for a walker one block high; big ones are slower. */
    private static final double NIMBLE = 12;
    /** The same while it stands: on flat feet, ankles hold what a stride can't. Less, and two bent knees walk it off forwards. */
    private static final double ANKLE = 0.8;
    /** How low it will go to reach further, as a part of its height; the time between two turns, and the quickest step, in parts of a step. */
    private static final double LOW = 0.87, CHANGE = 0.27, QUICK = 0.5;
    /** How far a foot may swing past its neighbour's, in parts of the way between them; and how far to the side feet of one row keep out of each other's way, in blocks. */
    private static final double PASS = 1.4, LANE = 0.6;
    /** How hard standing legs push off when it goes slower than it should. */
    private static final double PUSH = 4;
    private static final double[] GEARS = {0.4, 0.7, 1, 1.35, 1.75};

    private final ServerLevel level;
    private final BlockPos core;
    private final Vector3d fore, side;
    private final List<Limb> legs;
    /** How long the legs are: every speed, step and height follows from it. */
    private final double size;

    /** How much faster it should be going than it does; and a point of the line it walks along. */
    private final Vector3d hurry = new Vector3d(), line = new Vector3d();

    private double yaw, forward, sideways, turning, hull, charge, airborne, lowPitch, lowRoll, floor = Double.NaN, leanPitch, leanRoll, sway, lying, rising, alone, dip, sinking, shifting, settled, surge;
    private int turnOf;
    /** How many turns the legs take. */
    private int turns;
    /** How high the connector stands over the feet. */
    private final double tall;
    /** The one of three legs that has no partner, or null. */
    private final Limb odd;
    /** How far above a lowered hull's place it still is: legs that stand straight fold only if they reach for less. */
    private double above;
    /** How much higher a foot is lifted for each block that the land under its way goes up and down, or it would catch on ledges. */
    private static final double UNEVEN = 1.2;
    private double restless, stuck, hop, crawl, aloft, low0;
    private final Vector3d grip = new Vector3d();
    private Drive drive = Drive.STILL, orders = Drive.STILL;
    private Drive drive0 = Drive.STILL;
    private int ordered;
    private double saved;

    /** What the pilot, or the redstone on the connector's sides, asks for. */
    public record Drive(double ahead, double left, boolean run, boolean jump, PilotPayload keys) {
        public static final Drive STILL = new Drive(0, 0, false, false, PilotPayload.NONE);
    }

    private final UUID name;
    private final Temper temper;
    private final List<Limb> limbs;
    private double watched = Double.NaN;
    private boolean aboard;
    /** Those that can be moved by hand, in the order of their keys: arms first, then legs, each from the front left. */
    private final List<Limb> handy;
    private ServerPlayer pilot;
    private Drive cruise;

    Gait(ServerLevel level, BlockPos core, Vector3d fore, List<Limb> limbs, UUID name, double hull) {
        this.name = name;
        this.hull = hull;
        this.level = level;
        land = new Land(level);
        this.core = core;
        this.fore = fore;
        this.side = new Vector3d(0, 1, 0).cross(fore, new Vector3d()); // the walker's left
        this.limbs = limbs;
        handy = limbs.stream().sorted(Comparator.<Limb>comparingInt(l -> l.foot == null ? 0 : 1).thenComparingDouble(l -> Math.round(-l.joint[0].dot(fore))).thenComparingDouble(l -> -l.joint[0].dot(side))).limit(PilotPayload.LIMBS).toList();
        legs = new ArrayList<>(limbs.stream().filter(l -> l.foot != null).toList());
        // Long legs that sprawl step like shorter ones.
        size = Math.max(1.5, (legs.isEmpty() ? limbs : legs).stream().mapToDouble(l -> l.foot == null ? l.length : Math.sqrt(l.length * Math.min(l.length, l.joint[0].y - l.foot.y + 0.5))).average().orElse(3));
        // Neighbours, going round, take turns: a stride on two legs, a trot on four, a tripod on six. Three legs go one by one.
        Vector3d middle = new Vector3d();
        for (Limb l : legs) middle.add(l.foot);
        middle.div(Math.max(1, legs.size()));
        turns = legs.size() == 3 ? 3 : Math.min(2, Math.max(1, legs.size()));
        List<Limb> round = legs.stream().sorted(Comparator.comparingDouble(l -> Math.atan2(l.foot.dot(side) - middle.dot(side), l.foot.dot(fore) - middle.dot(fore)))).toList();
        for (int i = 0; i < round.size(); i++) round.get(i).group = i % turns;
        for (int way = -1; way <= 1; way += 2) {
            int w = way;
            List<Limb> row = legs.stream().filter(l -> w * (l.foot.dot(side) - middle.dot(side)) > 0.5).sorted(Comparator.comparingDouble(l -> l.foot.dot(fore))).toList();
            if (row.size() > 2) for (int i = 0; i < row.size(); i++) row.get(i).lane = way * LANE * (i % 2 == 1 ? 1 : -0.7);
        }
        // The leg nearest the middle line is the odd one of three.
        odd = legs.size() != 3 ? null : legs.stream().min(Comparator.comparingDouble(l -> Math.abs(l.foot.dot(side) - middle.dot(side)))).orElseThrow();
        double hips = legs.stream().mapToDouble(l -> l.foot.y).average().orElse(-3);
        tall = -hips;
        temper = new Temper(name, size, legs.size());
        way = new Way(land, core, fore, side, legs, size, tall);
    }

    /** The heading it was told to keep. While it goes round something its nose points elsewhere for a while: see {@link #nose}. */
    public double yaw() { return yaw - detour; }
    /** Where its nose points. */
    public double nose() { return yaw; }
    void measure(List<Vector3d> blocks, int own) { way.measure(blocks, own); }
    public int legs() { return legs.size(); }
    public int planted() { return (int) legs.stream().filter(l -> l.planted).count(); }

    /** For the trials: where each foot is, from {@code near}. */
    public String say(Vector3dc near) {
        StringBuilder all = new StringBuilder();
        for (Limb l : legs) all.append(String.format(" [%s %.1f %.1f %.1f]", l.swinging ? "up" : l.planted ? "on" : "off", l.at.x - near.x(), l.at.y - near.y(), l.at.z - near.z()));
        return all + String.format(" low=%.2f,%.2f f=%.1f sway=%.2f carries=%.2f", lowPitch, lowRoll, forward, sway, borne);
    }

    /** Whether it is finding its own way just now: going round something, backing out, or resting after it could not. */
    public boolean astray() { return rests > 0 || backing > 0 || Math.abs(aside) > 0.05 || Math.abs(detour) > 0.05; }

    /** For the trials: what it makes of the way ahead. */
    public String sense() { return String.format(" | detour %.0f to %.0f duck %.2f climb %.1f %s free %.1f backing %.1f rests %.1f", Math.toDegrees(detour), Math.toDegrees(aside), duck, climb, way.why, Math.min(99, free), backing, rests); }

    /** For the trials: how far the worst standing foot is beyond the reach of its leg, as a part of the leg, and how close the nearest two feet of different legs are. */
    public double[] strain(Pose3d pose) {
        double far = 0, near = 99;
        for (Limb l : legs) {
            if (l.planted) far = Math.max(far, l.at.distance(pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d())) / (l.length + Math.abs(l.foot.y - l.end().y())));
            for (Limb o : legs) if (o != l) near = Math.min(near, Math.hypot(o.at.x - l.at.x, o.at.z - l.at.z));
        }
        return new double[]{far, near};
    }

    /** For the trials: what it is like, and what it is doing with itself. */
    public String mood() { return temper.toString(); }

    /** How long its legs are, in blocks; steps, speed and the height it can climb all go by this. */
    public double size() { return size; }

    /** Drives it from code, such as a mob's brain: holds for ten ticks unless repeated. A pilot aboard has the last word. */
    public void steer(Drive order) {
        orders = order;
        cruise = null; // whoever steers it now also decides when it stops
        ordered = 10;
    }

    /** Takes its feet from under it for a while. */
    public void trip(double seconds) {
        airborne = seconds;
        for (Limb l : legs) { l.planted = false; l.swinging = false; }
    }

    /** Fully lowered, a walker locks its legs until it is raised. */
    public boolean parked() { return hull <= -0.349 * size; }
    double hull() { return hull; }

    private final Land land;
    private final Way way;
    /** Where the way ahead is free: how far its nose is turned aside, how far it should be, how fast that changes; the same for the height of the hull; and how far it can go. */
    private double climb, detour, aside, swerving, steered, duck, ducking, free = Double.MAX_VALUE;
    /** How long it has been held up, how long it still backs out, how often it has done so, and how long it has given up for. */
    private double balked, backing, rests, bold, waited;
    private int backed;
    private final Vector3d start = new Vector3d();

    /** Four times a second: where it can go from here. */
    private void scout(ServerSubLevel body) {
        double to = Mth.clamp(drive.ahead, -1, 1);
        Vector3d heart = body.logicalPose().transformPosition(ConnectorEntity.middle(core), new Vector3d());
        if (legs.isEmpty() || to == 0 || parked() || lying > 0 || rising > 0 || drive.keys.crab() && drive.left != 0) { free = Double.MAX_VALUE; aside = ducking = climb = 0; balked = backing = rests = bold = waited = backed = 0; start.set(heart); if (Math.abs(forward) < 0.1) detour = 0; return; }
        if (Math.hypot(heart.x - start.x, heart.z - start.z) > size + 3) { start.set(heart); backed = 0; waited = 0; }
        double look = 1.5 * size + 4 + 0.8 * way.reach() + 0.8 * Math.abs(forward);
        Way.Pick pick = way.pick(heart, yaw, yaw - detour, aside, hull, to < 0 || backing > 0 ? -1 : 1, look, bold > 0);
        aside = backing > 0 ? detour : pick.turn();
        ducking = pick.rise();
        free = pick.free();
        climb = pick.climb();
    }
    /** How what it stands on moves. */
    private final Vector3d carry = new Vector3d();

    private void findDecks(ServerSubLevel body) {
        Vector3dc at = body.logicalPose().position();
        double r = 2 * size + 2;
        List<ServerSubLevel> near = new ArrayList<>();
        for (dev.ryanhcode.sable.sublevel.SubLevel s : Sable.HELPER.getAllIntersecting(level, new dev.ryanhcode.sable.companion.math.BoundingBox3d(at.x() - r, at.y() - r, at.z() - r, at.x() + r, at.y() + r, at.z() + r)))
            if (s instanceof ServerSubLevel o && o != body && !o.isRemoved() && limbs.stream().noneMatch(l -> l.built.parts().contains(o.getUniqueId()))) near.add(o);
        land.decks = near;
    }

    /** Feet on a deck go where the deck goes. Returns how fast it turns. */
    private double ride(Vector3dc heart, double dt) {
        Vector3d was = new Vector3d(carry);
        carry.zero();
        double turns = 0;
        int on = 0, standing = 0;
        for (Limb l : legs) {
            if (l.deck == null) { if (l.planted) standing++; continue; }
            if (l.deck.isRemoved()) { l.deck = null; l.planted = false; continue; }
            if (l.planted) l.at.set(l.deck.logicalPose().transformPosition(l.spot, new Vector3d()));
            RigidBodyHandle its = RigidBodyHandle.of(l.deck);
            Vector3d spin = its.getAngularVelocity(new Vector3d()), speed = spin.cross(new Vector3d(heart).sub(l.deck.logicalPose().position()), new Vector3d()).add(its.getLinearVelocity(new Vector3d()));
            if (l.swinging) { l.from.fma(dt, speed); l.to.fma(dt, speed); }
            if (!l.planted) continue;
            carry.add(speed);
            turns += spin.y;
            standing++;
            on++;
        }
        if (standing == 0) carry.set(was); // a leap takes the deck's speed along
        if (on == 0) return 0;
        carry.div(standing);
        return turns / standing;
    }

    /** Once a tick: who is driving, and does the land still hold under each foot. True if something worth saving changed. */
    boolean look(ServerSubLevel body) {
        findDecks(body);
        double ahead = 0, left = 0;
        boolean scouts = (level.getServer().getTickCount() + core.getX() + core.getZ() / 16) % 5 == 0;
        Direction front = Direction.getNearest((int) fore.x, 0, (int) fore.z, Direction.NORTH);
        ahead += signal(front.getOpposite()) - signal(front);
        left += signal(front.getClockWise()) - signal(front.getCounterClockWise());
        drive = ordered-- > 0 ? orders : new Drive(ahead, left, false, false, PilotPayload.NONE);
        // Who is near, for walkers that like to look.
        Vec3 eye = Vec3.ZERO.add(body.logicalPose().position().x(), body.logicalPose().position().y(), body.logicalPose().position().z());
        ServerPlayer near = null;
        aboard = false;
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && Sable.HELPER.getTrackingOrVehicleSubLevel(p) == body) aboard = true;
        else if (!p.isSpectator() && !p.isPassenger() && p.distanceToSqr(eye) < 24 * 24 && (near == null || p.distanceToSqr(eye) < near.distanceToSqr(eye))) near = p;
        if (near == null) watched = Double.NaN;
        else { Vector3d to = new Vector3d(near.getX() - eye.x, 0, near.getZ() - eye.z).rotateY(-yaw); watched = Math.atan2(to.dot(side), to.dot(fore)); }
        ServerPlayer before = pilot;
        Drive last = drive0;
        pilot = null;
        for (ServerPlayer p : level.players()) {
            PilotPayload far = RemoteItem.from(p, name);
            if (far != null && p.distanceToSqr(Sable.HELPER.projectOutOfSubLevel(level, net.minecraft.world.phys.Vec3.atCenterOf(core))) < RemoteItem.RANGE * RemoteItem.RANGE) {
                drive = new Drive((far.has(PilotPayload.AHEAD) ? 1 : 0) - (far.has(PilotPayload.BACK) ? 1 : 0), (far.has(PilotPayload.LEFT) ? 1 : 0) - (far.has(PilotPayload.RIGHT) ? 1 : 0), far.has(PilotPayload.RUN), far.has(PilotPayload.JUMP), far);
                pilot = p;
            }
            if (p.getVehicle() instanceof PilotSeat seat && Sable.HELPER.getVehicleSubLevel(p) == body) {
                Input in = p.getLastClientInput();
                drive = new Drive((in.forward() ? 1 : 0) - (in.backward() ? 1 : 0), (in.left() ? 1 : 0) - (in.right() ? 1 : 0), in.sprint(), in.jump(), seat.keys);
                pilot = p;
                break;
            }
        }
        // Whoever leaves the seat with a walk key down leaves the walker walking, until someone takes over.
        if (pilot != null) { cruise = null; drive0 = drive; }
        else if (before != null && before.isAlive() && !before.isRemoved() && RemoteItem.PRESSED.get(before) == null && last.ahead != 0 && !last.keys.remote()) {
            cruise = new Drive(last.ahead, 0, last.run, false, new PilotPayload(last.keys.gear(), false, false, false, 0, 0, 0, new org.joml.Vector3f(), 0));
        }
        if (pilot == null && cruise != null && drive.ahead == 0 && drive.left == 0) drive = cruise;
        if (pilot != null && parked() && (drive.ahead != 0 || drive.left != 0)) pilot.sendOverlayMessage(net.minecraft.network.chat.Component.keybind("key.elysium_walkers.raise").append(" ").append(Signs.of(Signs.HEIGHT)));
        for (Limb l : legs) if (l.planted && Double.isNaN(ground(l, l.at.x, l.at.z, l.at.y, 0.3, 0.3, false))) l.planted = false;
        if (scouts) scout(body);
        boolean moved = Math.abs(hull - saved) > 0.05 || handy.stream().anyMatch(l -> l.held);
        if (moved) saved = hull;
        return moved;
    }

    /** How far to the side of its hip a leg reaches the ground, with the hull let down to this part of its height. */
    private double stretch(Limb l, double low) {
        double high = (l.joint[0].y - l.foot.y - Math.abs(l.foot.y - l.end().y()) + hull + duck) * low, long0 = 0.98 * l.length;
        return Math.sqrt(Math.max(0.06 * long0 * long0, long0 * long0 - high * high));
    }

    /** How far to the side of its hip a foot must stay, with the hip this high above it, for the leg to fold that far. */
    private static double clear(Limb l, double high) {
        double near = 1.1 * l.near;
        return l.near < 0.5 ? 0 : Math.sqrt(Math.max(0, near * near - high * high));
    }

    /** Where a foot belongs, from the middle of the body. On the move, every other leg of a row goes a little wider and the rest a little closer, so that feet pass each other. */
    private Vector3d home(Limb l) {
        return new Vector3d(l.foot).fma(l.lane * Math.min(1, Math.abs(forward) / Math.sqrt(size)), side).rotateY(yaw);
    }

    private double steepest() { return climb < 0.3 ? 99 : 3 * Math.sqrt(size) / (1 + 3 * (climb - 0.3)); }

    /** Goes no faster than the free way ahead allows. Held up, it backs out and looks further round; after a few tries it stands and waits. */
    private double heed(double ahead, double pace, double dt) {
        bold = Math.max(0, bold - dt);
        if (ahead == 0 || free == Double.MAX_VALUE) return ahead;
        if (rests > 0) { rests -= dt; return 0; }
        // Twelve seconds of trying without getting anywhere are enough for a while.
        waited += dt;
        if (waited > 12) { waited = 0; backed = 0; backing = 0; balked = 0; rests = 6; }
        if (backing > 0) { backing -= dt; return -Math.copySign(Math.min(0.5 * pace, Math.sqrt(1.2 * Math.sqrt(size) * Math.max(0, free - 0.5))), ahead); }
        double most = Math.sqrt(2 * Math.sqrt(size) * Math.max(0, free - 0.3));
        balked = most < 0.25 * Math.sqrt(size) ? balked + dt : Math.max(0, balked - dt);
        if (balked > 1) {
            balked = 0;
            if (++backed > 3) { backed = 0; rests = 6; } else { backing = 0.8 * Math.sqrt(size); bold = backing + 4; }
        }
        return Math.copySign(Math.min(Math.abs(ahead), most), ahead);
    }

    private boolean standing0() { return legs.stream().allMatch(l -> l.planted); }

    private double signal(Direction from) { return level.getSignal(core.relative(from), from) / 15.0; }

    void step(ServerSubLevel body, RigidBodyHandle handle, double mass, double lift, Vector3dc gravity, double dt, boolean whole) {
        Pose3d pose = body.logicalPose();
        Quaterniond stands = pose.orientation();
        Vector3d heart = pose.transformPosition(ConnectorEntity.middle(core), new Vector3d());
        Vector3d speed = handle.getLinearVelocity(new Vector3d()), spin = handle.getAngularVelocity(new Vector3d());
        // Aboard something that moves, it walks as on land.
        double swept = ride(heart, dt);
        speed.sub(carry);
        spin.y -= swept;
        yaw += swept * dt;
        line.fma(dt, carry);
        // Balloons, propellers and the like take their share of the weight; the feet carry the rest.
        double share = 1 - lift / (mass * gravity.length() * dt);
        borne += (Mth.clamp(share, -1, 1.5) - borne) * Math.min(1, 4 * dt);
        if (!whole) return;

        // ---- what is wanted
        PilotPayload keys = drive.keys;
        double pace = PACE * Math.sqrt(size) * GEARS[keys.gear() - 1] * (drive.run ? 1.5 : 1);
        double ahead = Mth.clamp(drive.ahead, -1, 1) * (drive.ahead < 0 ? 0.6 : 1) * pace, across = 0, turn = 0;
        if (keys.crab()) across = Mth.clamp(drive.left, -1, 1) * 0.6 * pace; else turn = Mth.clamp(drive.left, -1, 1) * Math.min(1.5, 2.2 / Math.sqrt(size));
        if (parked()) ahead = across = turn = 0;
        for (int i = 0; i < handy.size(); i++) {
            Limb l = handy.get(i);
            boolean now = keys.limb() == i + 1 && rising <= 0;
            // A leg only lets go of the ground while another stands.
            if (now && !l.held && l.foot != null && l.planted && planted() < 2) now = false;
            if (now && l.foot != null) { l.planted = false; l.swinging = false; }
            if (l.held && !now && l.foot == null) l.settle();
            l.held = now;
            if (!now) continue;
            Vector3d root = pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d());
            Vector3d to = root.fma(0.95 * l.length, new Vector3d(keys.aim()).normalize());
            if (l.foot != null) l.at.lerp(to, Math.min(1, 8 * dt)); else l.at.set(to);
        }
        if (parked()) for (Limb l : legs) l.locked = l.planted; else for (Limb l : legs) l.locked = false;
        if (legs.isEmpty()) { crawl(body, pose, stands, speed, spin, handle, mass, gravity, ahead, turn, dt); return; }
        ahead = heed(ahead, pace, dt);
        // Nobody runs up or down a steep slope.
        ahead = Mth.clamp(ahead, -steepest(), steepest());
        forward = ease(forward, ahead, 1.3 * Math.sqrt(size), dt);
        sideways = ease(sideways, across, 1.3 * Math.sqrt(size), dt);
        steered = ease(steered, turn, 3.5 / Math.sqrt(size), dt);
        swerving = ease(swerving, Mth.clamp(2.5 * (aside - detour), -1.3 / Math.sqrt(size), 1.3 / Math.sqrt(size)) * Math.min(1, Math.abs(forward)), 3.5 / Math.sqrt(size), dt);
        detour += swerving * dt;
        turning = steered + swerving;
        duck += Mth.clamp(ducking - duck, -0.3 * size * dt, 0.3 * size * dt);
        hull = Mth.clamp(hull + ((keys.up() ? 1 : 0) - (keys.down() ? 1 : 0)) * 0.12 * size * dt * 2, -0.35 * size, 0.09 * size);
        leanPitch = ease(leanPitch, keys.leanPitch(), 1.2, dt);
        leanRoll = ease(leanRoll, keys.leanRoll(), 1.2, dt);

        Vector3d head = new Vector3d(fore).rotateY(yaw), flank = new Vector3d(side).rotateY(yaw);
        // Told to go straight on, it keeps to the line it set out on, and steps back to it when the ground or a shove has put it beside it.
        double beside = 0;
        if (Math.abs(forward) < 0.15 || Math.abs(turning) > 0.02 || Math.abs(sideways) > 0.02) line.set(heart);
        else {
            beside = new Vector3d(heart).sub(line).dot(flank);
            double most = 1.5 * size;
            if (Math.abs(beside) > most) line.fma(beside - Math.copySign(most, beside), flank); // pushed too far: that is the new line
            beside = Mth.clamp(0.5 * beside, -0.2 * Math.abs(forward), 0.2 * Math.abs(forward));
        }
        Vector3d go = new Vector3d(head).mul(forward).fma(sideways - beside, flank);
        // The body may not outrun its feet: past a point they hold it back, and then pull it home.
        Vector3d ahead0 = new Vector3d();
        int free = 0;
        for (Limb l : legs) if (!l.held) { ahead0.add(heart).sub(l.at).add(new Vector3d(l.foot).rotateY(yaw)); free++; }
        ahead0.div(Math.max(1, free)).y = 0;
        // The feet stand under the middle of the weight, wherever cargo or a broken wall has moved it.
        Vector3d lop = new Vector3d(pose.rotationPoint()).sub(ConnectorEntity.middle(core)), mean = new Vector3d();
        for (Limb l : legs) mean.add(l.foot);
        lop.sub(mean.div(legs.size())).y = 0;
        // Well between the feet is good enough; how far that is goes by how widely they stand, each way.
        double long0 = 0, wide0 = 0;
        for (Limb l : legs) { Vector3d off = new Vector3d(l.foot).sub(mean); long0 += Math.pow(off.dot(fore), 2) / legs.size(); wide0 += Math.pow(off.dot(side), 2) / legs.size(); }
        double a = lop.dot(fore), b = lop.dot(side);
        a -= Mth.clamp(a, -Math.sqrt(long0), Math.sqrt(long0));
        b -= Mth.clamp(b, -Math.sqrt(wide0), Math.sqrt(wide0));
        lop.set(fore).mul(a).fma(b, side);
        if (lop.length() > 0.35 * size) lop.normalize(0.35 * size);
        shift.lerp(lop, Math.min(1, 1.5 * dt));
        Vector3d under0 = new Vector3d(shift).rotateY(yaw);
        ahead0.add(under0);
        double gone;
        // Leaning over the feet that carry it is no drift.
        double drift = ahead0.dot(flank);
        ahead0.fma(-sway, flank);
        gone = ahead0.length();
        double over = gone - OVER * size;
        if (go.lengthSquared() < 1e-6 && (free > 1 || legs.size() == 1 && planted() == 1)) go.fma(-1.5, ahead0); // standing still, it settles over its feet
        if (over > 0) {
            ahead0.div(gone);
            double out = go.dot(ahead0);
            if (out > 0) go.fma(-out * Math.min(1, over / (0.15 * size)), ahead0);
            go.fma(-Math.min(1.5 * over, 0.5 * size), ahead0);
        }
        // Nor may it leave a standing foot where that leg can't reach.
        if (legs.size() > 1) for (Limb l : legs) {
            if (!l.planted || l.held) continue;
            Vector3d out = pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d()).sub(l.at);
            double high = LOW * (out.y - Math.abs(l.foot.y - l.end().y())), most = 0.98 * l.length;
            out.y = 0;
            double far = out.length(), tight = clear(l, high / LOW) - far;
            // Nor come in over a foot closer than the leg folds: it would be shoved off again.
            if (tight > 0 && far > 1e-3) {
                out.div(far);
                double in = Math.min(0, go.dot(out));
                go.fma(Math.min(1.5 * tight, 0.5 * size) - in * Math.min(1, tight / (0.1 * size)), out);
                continue;
            }
            double past = far - Math.sqrt(Math.max(0.06 * most * most, most * most - high * high));
            if (past <= 0 || far < 1e-3) continue;
            out.div(far);
            double on = go.dot(out);
            if (on > 0) go.fma(-on * Math.min(1, past / (0.1 * size)), out);
        }
        // Caught on something: it steps higher and puts more behind it until it is free.
        double told = Math.hypot(forward, sideways), made = told < 0.1 ? 0 : (speed.x * (head.x * forward + flank.x * sideways) + speed.z * (head.z * forward + flank.z * sideways)) / told;
        stuck = Mth.clamp(stuck + (told > 0.5 && made < 0.35 * told ? dt : -0.7 * dt), 0, 1.5);
        double fast = go.length();
        // With less weight on them everything falls slower: a light walker takes long, slow steps.
        double light = Mth.clamp(borne, 0.2, 1), g = gravity.length();
        // Three legs one by one is a crawl: two of every three steps each foot stays behind, and no leg is long enough to do that fast.
        // From a walk on they go like somebody on crutches: over the odd leg while the pair swings, over the pair while the odd one does.
        if (odd != null && legs.stream().noneMatch(l -> l.swinging)) {
            int now = Math.max(told, Math.hypot(ahead, across)) < 0.35 * Math.sqrt(size) ? 3 : 2; // by what is asked, so that it sets off in step
            if (now != turns) {
                turns = now;
                turnOf = 0;
                for (int i = 0; i < 3; i++) legs.get(i).group = now == 3 ? i : legs.get(i) == odd ? 0 : 1;
            }
        }
        double beat = (BEAT * Math.sqrt(size) + 0.05) / Math.sqrt(light) * temper.rhythm, fall = Math.sqrt(tall / (g * light)); // how long a weight this high takes to tip
        if (legs.size() == 1) beat = Math.min(beat, fast < 0.1 ? 9 : 0.8 * size / fast / Math.sqrt(light));
        else if (fast > 0.1) {
            // While the others take their turns the body rolls on over a foot, from where it came down to where the leg is stretched. Steps are as
            // quick as that takes; and where legs can't swing that quickly, the body waits for them.
            Vector3d way = new Vector3d(go).div(fast).rotateY(-yaw);
            double reach = 9 * size;
            for (Limb l : legs) {
                double side0 = stretch(l, LOW), x = l.foot.x - l.joint[0].x, z = l.foot.z - l.joint[0].z, on = x * way.x + z * way.z, off = x * way.z - z * way.x, half = Math.sqrt(Math.max(0.04 * size * size, side0 * side0 - off * off));
                reach = Math.min(reach, half + on + Math.min(half - on, fall * fast));
            }
            // A foot swings past its neighbour's, but not far past: legs that cross trip each other.
            for (Limb l : legs) for (Limb o : legs) if (l.group != o.group) {
                double x = o.foot.x - l.foot.x, z = o.foot.z - l.foot.z, on = Math.abs(x * way.x + z * way.z), off = Math.abs(x * way.z - z * way.x);
                if (off < 1.5 && on > 0.5) reach = Math.min(reach, Math.max(PASS * on, 0.5 * size));
            }
            double stands0 = (turns - 1) * (1 + CHANGE) + CHANGE, quickest = QUICK * beat;
            beat = Mth.clamp(reach / (stands0 * fast), quickest, beat);
            double most = reach / (stands0 * beat);
            // Nobody walks over a leg faster than the weight would fall off its arc.
            if (legs.size() == 2) most = Math.min(most, 0.9 * Math.sqrt(g * light * tall));
            if (fast > most) { go.mul(most / fast); fast = most; }
        }

        // ---- getting up: after a second on its side, a walker lets go of its footing and is raised over the spot it lies on
        lying = stands.transform(new Vector3d(0, 1, 0)).y < 0.5 ? lying + dt : 0;
        if (lying > 1 && rising <= 0) {
            rising = 2.5;
            for (Limb l : legs) { l.planted = false; l.swinging = false; }
            level.playSound(null, heart.x, heart.y, heart.z, net.minecraft.sounds.SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1, 0.5F);
        }
        double bed = Double.NaN;
        if (rising > 0) {
            rising -= dt;
            go.zero();
            bed = land.top(heart.x, heart.z, heart.y + 0.5 * size, heart.y - 3 * size);
            if (rising > 0.8) for (Limb l : legs) l.planted = false;
            if (Double.isNaN(bed)) rising = 0;
        }

        // ---- feet
        // Where the weight is really going, not only where it is told to.
        Vector3d will = new Vector3d(go), stray = new Vector3d(speed.x - go.x, 0, speed.z - go.z);
        // Leaning over on purpose is no fall to catch.
        if (told < 0.1) stray.fma(-leaning, flank);
        // Each step in a row on the spot trusts its place more, or two legs would rock from one to the other for ever, each step catching the sway of the last.
        if (told < 0.1 && Math.abs(turning) < 0.05) stray.div(1 + 0.5 * restless);
        // Held back is no reason to step short.
        double behind = fast < 0.5 ? 0 : Math.min(0, stray.dot(go) / fast);
        if (behind < 0) stray.fma(-0.8 * behind / fast, go);
        if (stray.length() > 0.5 * size / fall) stray.normalize(0.5 * size / fall);
        // A body rolls over its foot like a pole over its end: a foot further ahead than its real speed carries it over is a brake.
        double real = fast < 0.1 ? 0 : Math.max(0.3 * fast, (speed.x * go.x + speed.z * go.z) / fast);
        double roll = fast < 0.1 ? 1 : Math.min(1, fall * real / (beat * HALF * fast));
        boolean idle = told < 0.05 && Math.hypot(speed.x, speed.z) < 0.6 && Math.abs(turning) < 0.02 && standing0() && !parked() && rising <= 0 && charge == 0 && keys.leanPitch() == 0 && keys.leanRoll() == 0 && !keys.up() && !keys.down() && handy.stream().noneMatch(l -> l.held);
        temper.live(dt, idle, size, mass, Math.hypot(lowPitch, lowRoll), watched, aboard);
        int paw = temper.paws();
        if (paw >= 0 && idle) {
            // One of the front feet, lifted and put down again.
            Limb l = legs.stream().filter(f -> f.planted && !f.swinging).sorted(Comparator.comparingDouble(f -> -f.foot.dot(fore))).skip(paw).findFirst().orElse(null);
            if (l != null && borne > 0.8) { l.from.set(l.at); l.to.set(l.at); l.brief = true; l.bow = 0; l.lift = 0.22 * size; l.planted = false; l.swinging = true; l.time = 0; }
        }
        boolean stepping = false;
        for (Limb l : legs) stepping |= l.swinging;
        // Legs of one turn leave together; nobody else may until they are down and have taken the weight.
        settled = stepping ? 0 : settled + dt;
        boolean busy = stepping || settled < 0.12 * beat;
        Vector3d base = new Vector3d(heart).fma(-sway, flank), stand = new Vector3d(base).add(under0);
        int standing = 0, reachable = 0;
        double under = 0;
        // One leg that has fallen behind takes its whole turn along, and goes before its turn if it is stretched to its end.
        if (!busy) {
            // Behind is against the way it is told to go: what it is pulled to can turn round from one moment to the next.
            Vector3d onward = told > 0.15 ? new Vector3d(head).mul(forward).fma(sideways, flank) : go;
            double most = 0;
            int next = turnOf;
            for (Limb l : legs) if (l.planted && !l.held) {
                double far = l.at.distance(pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d())) / (l.length + Math.abs(l.foot.y - l.end().y()));
                Vector3d from = home(l).add(stand).sub(l.at);
                if (far <= 1.04 || from.dot(onward) < 0) continue;
                // With several stretched, the one that is already shifting its weight goes first, or none ever would.
                if (l.group == turnOf) { next = turnOf; break; }
                if (far > most) { most = far; next = l.group; }
            }
            if (next != turnOf) { turnOf = next; shifting = 0; }
        }
        // Finding its footing on rough ground: each try in a row makes it content with a little less, or it would tread on the spot for ever.
        restless = told > 0.15 || Math.abs(turning) > 0.05 ? 0 : Math.max(0, restless - 0.3 * dt);
        boolean due = false;
        int staying = 0;
        double shed = 0;
        for (Limb l : legs) {
            if (!l.planted || l.held) continue;
            if (l.group != turnOf) { staying++; continue; }
            Vector3d at0 = home(l).add(stand);
            double off = Math.hypot(l.at.x - at0.x, l.at.z - at0.z);
            due |= told > 0.15 || Math.abs(turning) > 0.05 ? off > 0.12 * fast * beat + 0.03 : off > ((temper.busy() ? 0.2 : 0.13) + Math.min(0.2, 0.05 * restless)) * size; // bending down is no reason to step
            shed += l.foot.dot(side) / legs.size();
        }
        // Never the last feet on the ground, unless the others have found nothing for a second.
        alone = staying == 0 && legs.size() > 1 ? alone + dt : 0;
        boolean leave = due && !busy && (staying > 0 || alone > 1 && handy.stream().noneMatch(h -> h.held));
        // First the weight goes over the legs that stay.
        boolean ready = leave && (shifting > SHIFT * beat * (fast > 0.5 ? 1 : 2) || shifting > 0.06 && (sway - drift) * Math.signum(shed) > -0.04 * size);
        for (Limb l : legs) {
            if (l.held) { continue; }
            Vector3d home = home(l).add(stand);
            double level0 = heart.y + l.foot.y + 0.1 * size - hull - duck;
            if (l.swinging) {
                l.time += dt / beat;
                double t = Math.min(1, l.time);
                // The landing spot follows the body until the foot is on its way down.
                if (t < 0.7) aim(l, new Vector3d(home).fma(CATCH * fall + beat * (1 - t), stray), will, turning, base, beat * (1 - t) + beat * HALF * roll, level0);
                l.at.set(swing(l, t));
                if (t >= 1) land(l);
            } else if (!l.planted) {
                // Off the land: hang below the body and take the first ground that comes within reach.
                if (legs.size() == 1) home.fma(0.22 * Math.sqrt(size), will).fma(0.5 * fall, stray);
                double y = ground(l, home.x, home.z, level0, 0.45 * size, 0.55 * size);
                // Over a hole: feel around for an edge.
                for (int k = 0; Double.isNaN(y) && k < 12; k++) {
                    double way = yaw + k * Math.PI / 3, out = (k < 6 ? 0.2 : 0.4) * size, x = home.x + Math.sin(way) * out, z = home.z + Math.cos(way) * out;
                    y = ground(l, x, z, level0, 0.45 * size, 0.55 * size);
                    if (!Double.isNaN(y)) { home.x = x; home.z = z; }
                }
                if (!Double.isNaN(y) && airborne <= 0 && rising <= 0.8) { l.to.set(home.x, y, home.z); if (l.at.y - y < 0.35 * size) { l.at.set(l.to); land(l); } }
                Vector3d drop = new Vector3d(home.x, Double.isNaN(y) ? home.y : Math.max(home.y, y), home.z);
                if (!l.planted) l.at.lerp(drop, Math.min(1, 10 * dt)); // once it stands it stays where it stands
            } else if (weightless > 0.1 && speed.y > 0 && l.at.distance(pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d())) > l.length + Math.abs(l.foot.y - l.end().y())) {
                l.planted = false; // carried off by something lighter than air
            } else {
                if (l.locked) { under += l.at.y - l.foot.y; standing++; continue; }
                l.leaving = leave && l.group == turnOf;
                if (l.leaving && ready) lift(l, new Vector3d(home).fma(CATCH * fall + beat, stray), will, base, beat * (0.5 + roll), level0);
            }
            if (l.planted) { standing++; }
            under += (l.swinging ? l.to.y : l.at.y) - l.foot.y;
        }
        // Half carried by a balloon, each step is a bound.
        if (light < 0.8 && !parked() && fast > 0.5 && legs.stream().anyMatch(l -> l.swinging && l.time == 0))
            handle.addLinearAndAngularVelocity(new Vector3d(0, Math.max(0, Math.sqrt(2 * g * light * 0.3 * (1 - light) * size) - Math.max(0, speed.y)), 0), new Vector3d());
        if (ready) restless++;
        shifting = leave && !ready ? shifting + dt : 0;
        double carried = 0;
        for (Limb l : legs) {
            l.load = !l.planted ? 0 : Mth.clamp(l.load + (l.leaving ? -1 : 1) * dt / (0.22 * beat), l.leaving ? 0.05 : 0, 1);
            carried += l.load;
        }
        boolean up = false;
        for (Limb l : legs) if (l.swinging) up = true;
        if (stepping && !up || !stepping && !up && !busy && !due) turnOf = (turnOf + 1) % turns; // this turn has come down, or has no need to go

        // ---- hopping: one leg has no other to stand on, so it crouches, springs and lands on itself
        if (legs.size() == 1) {
            Limb l = legs.getFirst();
            boolean go0 = fast > 0.3 || Math.abs(turning) > 0.1;
            if (l.planted && !l.held && !drive.jump && charge == 0) {
                Vector3d home = home(l).add(stand);
                // It looks before it leaps: no further than to where there is land again.
                if (go0) for (int k = 0; k < 4 && Double.isNaN(leap(l, go, g)); k++) { go.mul(k == 3 ? 0 : 0.6); fast = go.length(); }
                if (go0 || Math.hypot(l.at.x - home.x, l.at.z - home.z) > 0.2 * size) hop += dt; else hop = 0;
                if (hop > 0.16 * Math.sqrt(size)) {
                    hop = 0;
                    double high = (0.1 + 0.05 * Math.min(2, fast / Math.sqrt(size))) * size;
                    Vector3d kick = go0 ? new Vector3d(go.x, 0, go.z) : new Vector3d(l.at.x - home.x, 0, l.at.z - home.z).mul(1.2);
                    handle.addLinearAndAngularVelocity(new Vector3d(kick.x - speed.x, 0, kick.z - speed.z).mul(0.8).add(0, Math.sqrt(2 * gravity.length() * high) - speed.y, 0), new Vector3d());
                    airborne = 0.2;
                    l.planted = false;
                    standing = 0;
                    level.playSound(null, l.at.x, l.at.y, l.at.z, net.minecraft.sounds.SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.4F, 0.6F);
                }
            }
        }

        // ---- jumping
        if (airborne > 0) airborne -= dt;
        if (standing > 0 && airborne <= 0) {
            if (drive.jump && !parked()) charge = Math.min(1, charge + dt * 1.2);
            else if (charge > 0.08) {
                double high = (0.35 + 0.9 * charge) * size;
                handle.addLinearAndAngularVelocity(new Vector3d(0, Math.sqrt(2 * gravity.length() * high) - speed.y, 0), new Vector3d());
                airborne = 0.35;
                charge = 0;
                for (Limb l : legs) { l.planted = false; l.swinging = false; }
                level.playSound(null, heart.x, heart.y, heart.z, net.minecraft.sounds.SoundEvents.IRON_GOLEM_REPAIR, SoundSource.BLOCKS, 1, 0.5F);
                standing = 0;
            } else charge = 0;
        }

        // ---- body
        if (standing > 0 || rising > 0) {
            // Height and sideways place of the feet, by the weight on each.
            double land = 0, lean = 0, sink = 0;
            for (Limb l : legs) {
                if (l.load <= 0) continue;
                double part = l.load / carried, reach = 0.98 * l.length;
                // How far the hip must come down for a leg this long to reach where its foot stands.
                Vector3d out = new Vector3d(l.joint[0]).rotateY(yaw).add(base).sub(l.at);
                double high = l.joint[0].y - l.foot.y - Math.abs(l.foot.y - l.end().y()), wide = out.x * out.x + out.z * out.z;
                land += part * (l.at.y - l.foot.y);
                lean += part * l.foot.dot(side);
                sink += part * Math.max(0, high - Math.sqrt(Math.max(0.3 * reach * reach, reach * reach - wide)));
            }
            double middle = 0;
            for (Limb l : legs) middle += l.foot.dot(side) / legs.size();
            if (carried <= 0) { land = rising > 0.8 ? bed - legs.getFirst().foot.y : Double.isNaN(floor) ? under / Math.max(1, legs.stream().filter(l -> !l.held).count()) : floor; lean = middle; }
            floor = Double.isNaN(floor) ? land : floor + (land - floor) * Math.min(1, 9 * dt);
            yaw += turning * dt;
            slope(dt);
            double tip = rising > 0 ? 0 : Mth.clamp(TIP * Math.min(1, 2.5 / legs.size()) * (lean - middle), -0.12 * size, 0.12 * size), before = sway;
            sway += (tip - sway) * Math.min(1, 3 / beat * dt);
            leaning = (sway - before) / dt;
            // A landing foot gives a little, then takes the weight.
            sinking += (-dip * 60 / size - sinking * 9 / Math.sqrt(size)) * dt;
            dip += sinking * dt;
            double crouch = (0.05 - temper.carriage) * size - temper.up - 0.05 * size * Math.max(0, stuck - 0.4) - hull - duck + 0.22 * size * charge + SINK * sink + dip + 0.7 * size * hop / Math.sqrt(size);
            // The middle of the weight, put where it is when the connector is where it should be and level.
            Quaterniond want = new Quaterniond().rotateAxis(lowPitch + leanPitch + temper.nose * (legs.size() > 2 ? 1 : Math.min(1, Math.abs(forward))) + temper.pitch + 0.012 * forward / Math.sqrt(size) + 0.02 * surge, new Vector3d(side).rotateY(yaw))
                    .rotateAxis(lowRoll + leanRoll - 0.09 * temper.roll * sway / Math.sqrt(size) + temper.tilt, head).rotateY(yaw + temper.look);
            Vector3d weight = new Vector3d(pose.rotationPoint()).sub(ConnectorEntity.middle(core)), held = want.transform(weight, new Vector3d());
            double goal = floor - crouch + held.y;
            above = Mth.clamp(pose.position().y - goal, 0, 0.35 * size);
            double off = (sway - drift) * LEVEL + (sway - before) / dt;
            Vector3d push = new Vector3d((go.x + flank.x * off + turning * held.z - speed.x) * HOLD, 0, (go.z + flank.z * off - turning * held.x - speed.z) * HOLD);
            Vector3d whole0 = new Vector3d(push);
            hurry.set(go.x - speed.x, 0, go.z - speed.z);
            if (hurry.length() > 4) hurry.normalize(4);
            if (rising <= 0) tips(push, pose.position(), Math.max(0.5 * size, tall), g * light, Math.max(0, over));
            if (rising <= 0) push.lerp(whole0, Math.min(1, (told < 0.1 ? ANKLE : HELP) + 0.7 * Math.max(0, stuck - 0.4))); // the feet of a real one would be cleverer
            surge += (Mth.clamp(push.dot(head), -8, 8) - surge) * Math.min(1, 5 * dt);
            double spring = 17 / Math.sqrt(size);
            push.y = Mth.clamp((goal - pose.position().y) * spring * spring - speed.y * 1.3 * spring, -2.5 * g, 2.5 * g);
            push.sub(gravity);
            // Feet stand, they don't cling: they never pull the body down, and hold on sideways only by the weight on them.
            double most = Math.max(0, borne) * g, slide = Math.hypot(push.x, push.z);
            push.y = Math.max(push.y, -1.5 * most);
            if (slide > GRIP * most) { push.x *= GRIP * most / slide; push.z *= GRIP * most / slide; }
            weightless = borne > 0 ? 0 : weightless + dt;
            push.mul(mass * dt);
            // A deck feels every push, and the weight.
            for (Limb l : legs) if (l.planted && l.deck != null && !l.deck.isRemoved())
                RigidBodyHandle.of(l.deck).applyImpulseAtPoint(l.spot, l.deck.logicalPose().orientation().transformInverse(new Vector3d(push).mul(-1.0 / standing)));

            // The more legs, the more level they hold it; two let it rock.
            double stiff = Math.min(24, 48 / Math.sqrt(size)) * Mth.clamp(0.5 + 0.25 * legs.size(), 1, 1.5);
            handle.applyLinearAndAngularImpulse(stands.transformInverse(push), new Vector3d());
            level(body, handle, want, stands, spin, stiff * Math.sqrt(light), mass, dt);
        } else {
            floor = Double.NaN;
            if (legs.size() == 1) {
                // In the air a hopper swings itself level again.
                aloft += dt;
                yaw += turning * dt;
                if (aloft < 1.5) level(body, handle, new Quaterniond().rotateY(yaw), stands, spin, 10, mass, dt);
            }
        }
        if (standing > 0) aloft = 0;

        for (Limb l : legs) { Vector3d moved = new Vector3d(l.at).sub(l.was).div(dt).sub(carry); if (moved.length() > 40) moved.zero(); reach(pose, l, speed, spin, moved, LAG, dt); l.was.set(l.at); }
        for (Limb l : handy) if (l.foot == null && l.held) l.reach(pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d()), stands, l.at, stands);
    }

    /** Twists the body towards {@code want}. */
    private void level(ServerSubLevel body, RigidBodyHandle handle, Quaterniond want, Quaterniond stands, Vector3d spin, double stiff, double mass, double dt) {
        Quaterniond error = want.mul(new Quaterniond(stands).conjugate(), new Quaterniond());
        if (error.w < 0) error.set(-error.x, -error.y, -error.z, -error.w);
        Vector3d twist = new Vector3d(error.x, error.y, error.z).mul(2 * stiff * stiff).sub(new Vector3d(spin).sub(0, turning, 0).mul(2 * stiff));
        double most = legs.size() > 2 ? 1600 : 600;
        if (twist.length() > most) twist.normalize(most); // enough to catch itself when a foot is caught
        Matrix3d inertia = new Matrix3d(body.getMassTracker().getInertiaTensor());
        handle.applyLinearAndAngularImpulse(new Vector3d(), inertia.transform(stands.transformInverse(twist)).mul(dt * Math.pow(mass / body.getMassTracker().getMass(), 0.6)));
    }

    /** No legs: the first arm with an elbow reaches out, takes hold of the land and drags the body after it. */
    private void crawl(ServerSubLevel body, Pose3d pose, Quaterniond stands, Vector3d speed, Vector3d spin, RigidBodyHandle handle, double mass, Vector3dc gravity, double ahead, double turn, double dt) {
        Limb arm = handy.stream().filter(l -> l.joint.length > 1).findFirst().orElse(null);
        if (arm == null) return;
        Vector3d root = pose.transformPosition(ConnectorEntity.middle(core).add(arm.joint[0]), new Vector3d());
        boolean byHand = arm.held;
        if (!byHand && ahead == 0 && turn == 0 && crawl == 0) { for (Limb l : handy) if (l.held) l.reach(root, stands, l.at, stands); return; }
        if (!byHand) {
            if (crawl == 0) { face(pose); double bed = land.top(root.x, root.z, root.y, root.y - size); low0 = Double.isNaN(bed) ? 2 : root.y - bed; arm.at.set(pose.transformPosition(ConnectorEntity.middle(core).add(arm.built.tip().x, arm.built.tip().y, arm.built.tip().z), new Vector3d())); arm.from.set(arm.at); }
            arm.held = arm.holds = true;
            double beat = 0.3 * Math.sqrt(size), was = crawl;
            crawl += dt / beat;
            Vector3d head = new Vector3d(fore).rotateY(yaw + turn * 0.5).mul(ahead < 0 ? -1 : 1);
            if (crawl < 1) {                                    // out and down
                double x = root.x + head.x * 0.8 * size, z = root.z + head.z * 0.8 * size, y = land.top(x, z, root.y + 0.5 * size, root.y - 1.2 * size);
                arm.to.set(x, Double.isNaN(y) ? root.y - 0.3 * size : y + 0.55, z);
                double t = along(crawl);
                arm.at.set(arm.from).lerp(arm.to, t).add(0, arc(crawl) * 0.35 * size, 0);
            } else if (crawl < 3.2) {                           // hold and pull
                if (was < 1) {
                    grip.set(arm.to);
                    BlockState state = level.getBlockState(BlockPos.containing(grip.x, grip.y - 0.65, grip.z));
                    if (state.isAir()) crawl = 3.2; else level.playSound(null, grip.x, grip.y, grip.z, state.getSoundType().getStepSound(), SoundSource.BLOCKS, 1, 0.6F);
                }
                arm.at.set(grip);
                Vector3d pull = new Vector3d(grip).sub(root);
                pull.y = 0;
                arm.at.y = Math.min(grip.y, root.y + 0.2 * size);
                double far = pull.length();
                if (far < 0.35 * size || far > 1.3 * size) crawl = 3.2;
                else {
                    // No more than one hand's hold on the land can give, and it takes some weight off the belly.
                    double g = gravity.length(), want = Mth.clamp((1.1 * Math.sqrt(size) - speed.dot(pull) / far) * 6, 0, 0.8 * g);
                    pull.mul(want / far);
                    pull.y = 0.5 * g;
                    handle.applyLinearAndAngularImpulse(stands.transformInverse(pull.mul(mass * dt)), new Vector3d());
                    Vector3d f = stands.transform(new Vector3d(fore)), to = new Vector3d(grip).sub(root).mul(ahead < 0 ? -1 : 1);
                    double off = Math.atan2(to.x, to.z) - Math.atan2(f.x, f.z);
                    off = Math.atan2(Math.sin(off), Math.cos(off));
                    handle.addLinearAndAngularVelocity(new Vector3d(), new Vector3d(0, (Mth.clamp(off * 2, -1, 1) - spin.y) * Math.min(1, 4 * dt), 0));
                }
            } else { crawl = ahead == 0 && turn == 0 ? 0 : 1e-6; arm.from.set(arm.at); face(pose); }
            // It braces itself with the arm, so it doesn't roll over.
            Vector3d f0 = stands.transform(new Vector3d(fore));
            double turned = Math.atan2(f0.x, f0.z) - Math.atan2(fore.x, fore.z);
            level(body, handle, new Quaterniond().rotateY(turned), stands, new Vector3d(spin).sub(0, spin.y, 0), 7, mass, dt);
            if (crawl == 0) { arm.held = false; arm.settle(); arm.holds = true; }
        }
        for (Limb l : handy) if (l.held) {
            Vector3d hip = pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d());
            // Bent as if the belly lay on the land, so that the arm pulls and doesn't prop the body up.
            double bed = byHand ? Double.NaN : land.top(hip.x, hip.z, hip.y, hip.y - 2 * size);
            if (!Double.isNaN(bed)) hip.y = Math.min(hip.y, bed + low0);
            l.reach(hip, stands, l.at, stands);
        }
        if (!byHand) arm.held = false;
    }

    /**
     * Cuts a sideways push down to what standing feet can give: the weight, high up, tips away from the point it is carried on, and that
     * point can only lie on the ground between the feet that carry, give or take the feet's own size and some help.
     */
    private void tips(Vector3d push, Vector3dc heart, double tall, double g, double help) {
        List<Limb> on = legs.stream().filter(l -> l.load > 0.02).toList();
        if (on.isEmpty()) { push.x = push.z = 0; return; }
        double pull = g / tall, x = heart.x() - push.x / pull, z = heart.z() - push.z / pull;
        double best = Double.MAX_VALUE, bx = x, bz = z;
        for (Limb a : on) for (Limb b : on) {
            double dx = b.at.x - a.at.x, dz = b.at.z - a.at.z, long2 = dx * dx + dz * dz, t = long2 < 1e-6 ? 0 : Mth.clamp(((x - a.at.x) * dx + (z - a.at.z) * dz) / long2, 0, 1);
            double px = a.at.x + t * dx, pz = a.at.z + t * dz, d = Math.hypot(x - px, z - pz);
            if (d < best) { best = d; bx = px; bz = pz; }
            for (Limb c : on) if (inside(x, z, a.at, b.at, c.at)) return;
        }
        double room = ROOM * size + on.getFirst().built.sole() + 2 * help;
        if (best <= room) return;
        push.x = (heart.x() - bx - (x - bx) * room / best) * pull;
        push.z = (heart.z() - bz - (z - bz) * room / best) * pull;
        double most = 0.9 * g, much = Math.hypot(push.x, push.z);
        if (much > most) { push.x *= most / much; push.z *= most / much; }
    }

    private static boolean inside(double x, double z, Vector3dc a, Vector3dc b, Vector3dc c) {
        double u = turn(a, b, x, z), v = turn(b, c, x, z), w = turn(c, a, x, z);
        return u > 0 && v > 0 && w > 0 || u < 0 && v < 0 && w < 0;
    }
    private static double turn(Vector3dc a, Vector3dc b, double x, double z) { return (b.x() - a.x()) * (z - a.z()) - (b.z() - a.z()) * (x - a.x()); }

    /** How far along a step is: it peels off slowly, swings through, and is over its spot before it comes down. */
    private static double along(double t) { double u = Mth.clamp((t - 0.06) / 0.84, 0, 1); return u * u * (3 - 2 * u); }
    /** How high: up in an easy curve, and down faster and faster. */
    private static double arc(double t) { double u = t < 0.55 ? t / 0.55 : 0, d = (t - 0.55) / 0.45; return t < 0.55 ? u * u * (3 - 2 * u) : 1 - d * d; }

    private void reach(Pose3d pose, Limb l) { reach(pose, l, new Vector3d(), new Vector3d(), new Vector3d(), 0, 9); }

    /** The motors trail what they are told by {@code soon} seconds, so they are told where everything will be by then. */
    private void reach(Pose3d pose, Limb l, Vector3d speed, Vector3d spin, Vector3d moved, double soon, double dt) {
        Vector3d hip = pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d());
        Vector3d arm = hip.sub(pose.position(), new Vector3d());
        hip.fma(soon, speed).fma(soon, spin.cross(arm, arm));
        if (l.planted) { hip.y -= above; if (soon > 0) hip.fma(soon * PUSH, hurry); }
        Vector3d goal = new Vector3d(l.at).add(0, 0.03, 0).fma(soon, moved);
        if (l.ankle()) goal.add(l.end().sub(l.foot, new Vector3d()).rotateY(yaw));
        l.reach(hip, new Quaterniond(pose.orientation()).premul(new Quaterniond().rotationXYZ(spin.x * soon, spin.y * soon, spin.z * soon)), goal, new Quaterniond().rotateY(yaw), NIMBLE / Math.sqrt(size) * dt);
    }

    private void face(Pose3d pose) {
        Vector3d f = pose.orientation().transform(new Vector3d(fore));
        yaw = Math.atan2(f.x, f.z) - Math.atan2(fore.x, fore.z);
    }

    /** Starts a leg off with its sole at {@code sole}, standing if there is land under it. */
    void begin(Pose3d pose, Limb l, Vector3d sole) {
        face(pose);
        l.at.set(sole);
        double y = ground(l, sole.x, sole.z, sole.y, 0.3 * size, 0.3 * size, false); // a world may have been saved in mid-stride
        l.planted = !Double.isNaN(y);
        if (l.planted) l.at.y = y;
        for (int i = 0; i < 5; i++) reach(pose, l);
    }

    private void lift(Limb l, Vector3d home, Vector3d go, Vector3d heart, double ahead, double level0) {
        l.from.set(l.at);
        l.brief = false;
        l.lift = (0.15 * size + 0.15) * temper.step + 0.2 * size * Math.max(0, stuck - 0.4);
        if (go.lengthSquared() > 0.25) home.add(temper.stray(size), 0, temper.stray(size));
        if (!aim(l, home, go, turning, heart, ahead, level0)) return;
        if (size > 3) level.playSound(null, l.at.x, l.at.y + 0.5 * size, l.at.z, net.minecraft.sounds.SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.25F, 0.5F);
        l.planted = false;
        l.swinging = true;
        l.time = 0;
    }

    /** Height of a step's path without its lift: up early, down late. */
    private static double rise(Limb l, double t) {
        double s = along(t), climb = Math.min(1, t * 1.7);
        return Mth.lerp(l.to.y > l.from.y ? climb * climb * (3 - 2 * climb) : s * s, l.from.y, l.to.y);
    }

    /** How high above and how far below its level a foot looks for ground, in parts of the leg. */
    private static final double UP = 0.7, DOWN = 0.6;
    /** Half the thickness of a shin, give or take a little. */
    private static final double SHIN = 0.42;
    /** How long a foot goes by what it has seen, in parts of a step. */
    private static final double LOOK = 0.25;

    /** Picks the next spot: ahead of home by as far as the body will go, or as near to that as there is a foothold the leg can reach and swing to. Shortens the step where there is none. */
    private boolean aim(Limb l, Vector3d home, Vector3d go, double turning, Vector3d heart, double ahead, double level0) {
        boolean look = !l.swinging || l.time - l.looked > LOOK;
        if (look) l.looked = l.swinging ? l.time : 0;
        for (double part = 1; part >= 0; part -= 0.5) {
            Vector3d spot = new Vector3d(home).sub(heart).rotateY(turning * ahead * part).add(heart).fma(ahead * part, go);
            // Not under its own hip, where a low hull leaves the leg no room.
            Vector3d flank = new Vector3d(side).rotateY(yaw);
            double out = l.foot.dot(side) - l.joint[0].dot(side), way = Math.signum(out), room = Math.min(Math.abs(out), clear(l, l.joint[0].y - l.foot.y - Math.abs(l.foot.y - l.end().y()) + hull + duck))
                    - way * new Vector3d(spot).sub(heart).sub(new Vector3d(l.joint[0]).rotateY(yaw)).dot(flank);
            if (room > 0) spot.fma(way * room, flank);
            if (look ? !foothold(l, spot, go, heart, ahead * part, level0) : !tread(l, spot.add(l.aside), level0)) continue;
            return true;
        }
        if (l.swinging && l.brief) return true;
        // Too deep there, as on a steep way down after the feet have fallen behind: as far towards it as there is footing.
        double deep = l.swinging ? Double.NaN : land.top(home.x, home.z, l.at.y, l.at.y - 1.5 * size);
        for (double part = 0.8; deep < l.at.y - 0.3 * size && part > 0.2; part -= 0.2) {
            Vector3d spot = new Vector3d(l.at).lerp(home, part);
            double y = ground(l, spot.x, spot.z, l.at.y, 0.45 * size, 0.8 * size);
            if (Double.isNaN(y) || Math.hypot(spot.x - l.at.x, spot.z - l.at.z) < 0.1 * size) continue;
            l.to.set(spot.x, y, spot.z);
            l.bow = 0;
            return l.brief = true;
        }
        // Nothing to stand on: the body waits for this foot instead of walking off the edge.
        forward *= 0.6;
        sideways *= 0.6;
        return false;
    }

    /** Puts the landing spot on the ground at {@code spot}, if there is any, and lifts the step over whatever lies between. */
    private boolean tread(Limb l, Vector3d spot, double level0) {
        double y = ground(l, spot.x, spot.z, level0, UP * size, DOWN * size);
        if (Double.isNaN(y)) return false;
        l.to.set(spot.x, y, spot.z);
        // High enough to clear whatever lies between.
        double high = Math.max(l.from.y, y), low = Math.min(l.from.y, y), most = Math.max(0.5 * size, l.lift);
        for (double t = 0.2; t < 0.9; t += 0.15) {
            double s = along(t), between = ground(l, Mth.lerp(s, l.from.x, spot.x), Mth.lerp(s, l.from.z, spot.z), Math.max(level0, l.from.y), 0.45 * size, 0.5 * size);
            if (!Double.isNaN(between)) { l.lift = Math.min(most, Math.max(l.lift, (between + 0.2 - rise(l, t)) / arc(t))); high = Math.max(high, between); low = Math.min(low, between); }
        }
        l.lift = Math.min(most, Math.max(l.lift, (0.15 * size + 0.15) * temper.step + UNEVEN * (high - low)));
        return true;
    }

    /** Looks for ground to stand on at {@code spot} and, if need be, all round it, nearest first, until the leg fits there and a way for the foot to get there is free. */
    private boolean foothold(Limb l, Vector3d spot, Vector3d go, Vector3d heart, double ahead, double level0) {
        double step = Math.max(0.5, 0.11 * size), lift0 = l.lift;
        int tries = 0;
        Vector3d second = null, hip = new Vector3d(l.joint[0]).rotateY(yaw).add(heart);
        // Where the hip will be once the foot is down, and until the foot leaves again.
        Vector3d then = new Vector3d(hip).fma(ahead * 0.5, go);
        for (int ring = 0; ring <= 4; ring++) for (int k = 0; k < (ring == 0 ? 1 : 8); k++) {
            double way = yaw + (k + 0.5 * (ring % 2)) * Math.PI / 4, out = ring * step;
            Vector3d at = new Vector3d(spot).add(out * Math.sin(way), 0, out * Math.cos(way));
            double y = ground(l, at.x, at.z, level0, UP * size, DOWN * size);
            if (Double.isNaN(y)) continue;
            at.y = y;
            if (ring > 0 && !reaches(l, at, then)) continue;
            if (!stands(l, at, hip, then)) continue;
            l.aside.set(at).sub(spot).y = 0;
            l.lift = lift0;
            l.bow = 0;
            tread(l, at, level0);
            if (swings(l, hip, go, ahead)) return true;
            if (second == null) second = at;
            // A few tries are enough: what blocks the way to one blocks it to most.
            if (++tries > 6) { ring = 9; break; }
        }
        if (second == null) return false;
        l.aside.set(second).sub(spot).y = 0;
        l.lift = Math.max(lift0, 0.4 * size);
        l.bow = 0;
        return tread(l, second, level0);
    }

    /** Whether the leg is long enough to stand there, with the hip at {@code hip} lowered a little. */
    private boolean reaches(Limb l, Vector3d at, Vector3d hip) {
        double high = (hip.y - at.y - Math.abs(l.foot.y - l.end().y())) * LOW, most = 0.98 * l.length, far = Math.hypot(at.x - hip.x, at.z - hip.z);
        return high > 0 && far * far + high * high < most * most;
    }

    /** Whether a foot fits at {@code at}, clear of the others, with its leg up to where the hip comes from and goes to. */
    private boolean stands(Limb l, Vector3d at, Vector3d from, Vector3d to) {
        double r = Math.max(0.5, l.built.sole()) * 0.9;
        if (!land.free(at.x - r, at.y + 0.1, at.z - r, at.x + r, at.y + 0.95, at.z + r)) return false;
        for (Limb o : legs) if (o != l && (o.planted || o.swinging)) { Vector3d there = o.swinging ? o.to : o.at; if (Math.hypot(there.x - at.x, there.z - at.z) < 1 && Math.abs(there.y - at.y) < 1.5) return false; }
        return leg(l, at, to, 1);
    }

    /** Whether a leg bent as it was built fits between a sole and a hip: its lowest part only, or all of it with {@code part} 1. */
    private boolean leg(Limb l, Vector3d sole, Vector3d hip, double part) {
        Vector3d last = new Vector3d(sole).add(0, 0.95, 0), whole = new Vector3d(l.joint[0]).sub(l.foot);
        for (int j = l.joint.length - 1; j >= 0; j--) {
            Vector3d bend = new Vector3d(l.joint[j]).sub(l.foot);
            double up = Mth.clamp(bend.y / whole.y, 0, 1);
            bend.sub(new Vector3d(whole).mul(up)).rotateY(yaw).add(new Vector3d(sole).lerp(hip, up));
            if (bend.y > last.y + 0.3 || bend.distance(last) > 1) { if (!land.free(last, bend, SHIN)) return false; last = bend; if (part < 1) return true; }
        }
        return true;
    }

    /** Finds a way for the foot to its next spot: straight over, higher, or around one side. */
    private boolean swings(Limb l, Vector3d hip, Vector3d go, double ahead) {
        double lift = l.lift, top = Math.max(lift, 0.55 * size);
        for (int k = 0; k < 8; k++) {
            double bow = new double[]{0, 0, 0.18, -0.18, 0.35, -0.35, 0.35, -0.35}[k] * size;
            l.lift = k == 1 || k > 5 ? top : lift;
            l.bow = bow;
            boolean free = true;
            for (double t = 0.14; t < 0.95 && free; t += 0.16) {
                Vector3d at = swing(l, t);
                free = land.free(at.x - SHIN, at.y + 0.1, at.z - SHIN, at.x + SHIN, at.y + 0.9, at.z + SHIN) && leg(l, at, new Vector3d(hip).fma(ahead * 0.5 * t, go), 0);
            }
            if (free) return true;
        }
        l.lift = lift;
        l.bow = 0;
        return false;
    }

    /** Where a foot is at {@code t}, from 0 to 1, of its swing. */
    private Vector3d swing(Limb l, double t) {
        double s = along(t);
        Vector3d at = new Vector3d(l.from).lerp(l.to, s);
        at.y = rise(l, t) + arc(t) * l.lift;
        return at.fma(l.bow * Math.sin(Math.PI * s), new Vector3d(side).rotateY(yaw));
    }

    /** Where a hopper would come down if it leapt now. */
    private double leap(Limb l, Vector3dc go, double g) {
        double high = (0.1 + 0.05 * Math.min(2, go.length() / Math.sqrt(size))) * size, air = 2 * Math.sqrt(2 * high / g) + 0.1;
        return ground(l, l.at.x + go.x() * air, l.at.z + go.z() * air, l.at.y, 0.6 * size, 0.6 * size);
    }

    private void land(Limb l) {
        l.swinging = false;
        l.planted = true;
        l.at.set(l.to);
        l.load = 0;
        l.deck = null;
        for (ServerSubLevel d : land.decks) if (Math.abs(land.top(d, l.at.x, l.at.z, l.at.y + 0.5, l.at.y - 0.5) - l.at.y) < 0.3) { l.deck = d; d.logicalPose().transformPositionInverse(l.at, l.spot); }
        sinking += temper.drop * 0.16 * Math.sqrt(size) * 2 / Math.max(2, legs.size());
        BlockPos under = BlockPos.containing(l.at.x, l.at.y - 0.1, l.at.z);
        BlockState state = level.getBlockState(under);
        if (state.isAir()) return;
        float deep = (float) Mth.clamp(1.1 - 0.06 * size, 0.45, 1);
        level.playSound(null, l.at.x, l.at.y, l.at.z, state.getSoundType().getStepSound(), SoundSource.BLOCKS, (float) Math.min(2, 0.4 + 0.12 * size), deep * 0.8F);
        if (size > 3) level.playSound(null, l.at.x, l.at.y, l.at.z, net.minecraft.sounds.SoundEvents.IRON_GOLEM_STEP, SoundSource.BLOCKS, (float) Math.min(1.6, 0.25 * size), deep * 0.55F);
        if (size > 2.5) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), l.at.x, l.at.y + 0.1, l.at.z, (int) (4 * size), l.built.sole(), 0.05, l.built.sole(), 0.05);
    }

    /** Leans the body along with the slope its feet stand on. */
    private void slope(double dt) {
        List<Limb> legs = this.legs.stream().filter(l -> !l.held).toList();
        if (legs.isEmpty()) return;
        double n = legs.size(), f0 = 0, s0 = 0, h0 = 0;
        for (Limb l : legs) { f0 += l.foot.dot(fore) / n; s0 += l.foot.dot(side) / n; h0 += (l.swinging ? l.to.y : l.at.y) / n; }
        double fh = 0, ff = 0, sh = 0, ss = 0;
        for (Limb l : legs) {
            double f = l.foot.dot(fore) - f0, s = l.foot.dot(side) - s0, h = (l.swinging ? l.to.y : l.at.y) - h0;
            fh += f * h; ff += f * f; sh += s * h; ss += s * s;
        }
        // Legs take up the slope as far as they are long enough; only the rest is left to the hull. So a house on long legs stays level.
        double along = ff > 1 ? fh / ff : 0, over = ss > 0.5 ? sh / ss : 0;
        double pitch = -way.lean(along, Math.sqrt(ff / n), false, n == 2), roll = way.lean(over, Math.sqrt(ss / n), true, n == 2);
        lowPitch += (pitch - lowPitch) * Math.min(1, 4 * dt);
        lowRoll += (roll - lowRoll) * Math.min(1, 4 * dt);
    }

    private double ground(Limb l, double x, double z, double near, double up, double down) { return land.ground(l.built.sole(), x, z, near, up, down, true); }
    private double ground(Limb l, double x, double z, double near, double up, double down, boolean firm) { return land.ground(l.built.sole(), x, z, near, up, down, firm); }

    private static double ease(double now, double goal, double rate, double dt) { return now + Mth.clamp(goal - now, -rate * dt, rate * dt); }
}
