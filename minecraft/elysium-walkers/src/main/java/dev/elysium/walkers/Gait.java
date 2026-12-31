package dev.elysium.walkers;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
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
 * While any foot stands, the body is held up, level and moving by a push on the body itself, as strong as its whole weight needs;
 * the limbs are turned by motors to keep each foot on its spot. So a walker keeps its balance whatever is built on it, but
 * falls when nothing is under its feet, and is stopped by what it walks into.
 */
public final class Gait {
    private static final double[] GEARS = {0.4, 0.7, 1, 1.35, 1.75};

    private final ServerLevel level;
    private final BlockPos core;
    private final Vector3d fore, side;
    private final List<Limb> legs;
    /** How long the legs are: every speed, step and height follows from it. */
    private final double size;

    private double yaw, forward, sideways, turning, hull, charge, airborne, lowPitch, lowRoll, floor = Double.NaN, leanPitch, leanRoll, sway, lying, rising, alone;
    private int turnOf;
    private Drive drive = Drive.STILL, orders = Drive.STILL;
    private Drive drive0 = Drive.STILL;
    private int ordered;
    private double saved;

    /** What the pilot, or the redstone on the connector's sides, asks for. */
    public record Drive(double ahead, double left, boolean run, boolean jump, PilotPayload keys) {
        public static final Drive STILL = new Drive(0, 0, false, false, PilotPayload.NONE);
    }

    private final UUID name;
    /** Those that can be moved by hand, in the order of their keys: arms first, then legs, each from the front left. */
    private final List<Limb> handy;
    private ServerPlayer pilot;
    private Drive cruise;

    Gait(ServerLevel level, BlockPos core, Vector3d fore, List<Limb> limbs, UUID name, double hull) {
        this.name = name;
        this.hull = hull;
        this.level = level;
        this.core = core;
        this.fore = fore;
        this.side = new Vector3d(0, 1, 0).cross(fore, new Vector3d()); // the walker's left
        handy = limbs.stream().sorted(Comparator.<Limb>comparingInt(l -> l.foot == null ? 0 : 1).thenComparingDouble(l -> Math.round(-l.joint[0].dot(fore))).thenComparingDouble(l -> -l.joint[0].dot(side))).limit(PilotPayload.LIMBS).toList();
        legs = new ArrayList<>(limbs.stream().filter(l -> l.foot != null).toList());
        size = Math.max(1.5, legs.stream().mapToDouble(l -> l.length).average().orElse(3));
        // Neighbours along a side and across it take turns, which is a stride on two legs, a trot on four and a tripod on six.
        double middle = legs.stream().mapToDouble(l -> l.foot.dot(side)).average().orElse(0);
        for (int s = 0; s < 2; s++) {
            boolean left = s == 0;
            List<Limb> row = new ArrayList<>(legs.stream().filter(l -> l.foot.dot(side) - middle > 0 == left).toList());
            row.sort(Comparator.comparingDouble(l -> -l.foot.dot(fore)));
            for (int i = 0; i < row.size(); i++) row.get(i).group = (i + s) % 2;
        }
    }

    public double yaw() { return yaw; }
    public int legs() { return legs.size(); }
    public int planted() { return (int) legs.stream().filter(l -> l.planted).count(); }

    /** For the trials: where each foot is, from {@code near}. */
    public String say(Vector3dc near) {
        StringBuilder all = new StringBuilder();
        for (Limb l : legs) all.append(String.format(" [%s %.1f %.1f %.1f]", l.swinging ? "up" : l.planted ? "on" : "off", l.at.x - near.x(), l.at.y - near.y(), l.at.z - near.z()));
        return all + String.format(" low=%.2f,%.2f", lowPitch, lowRoll);
    }

    /** Drives it from code, such as a mob's brain: holds for ten ticks unless repeated. A pilot aboard has the last word. */
    public void steer(Drive order) {
        orders = order;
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

    /** Once a tick: who is driving, and does the land still hold under each foot. True if something worth saving changed. */
    boolean look(ServerSubLevel body) {
        double ahead = 0, left = 0;
        Direction front = Direction.getNearest((int) fore.x, 0, (int) fore.z, Direction.NORTH);
        ahead += signal(front.getOpposite()) - signal(front);
        left += signal(front.getClockWise()) - signal(front.getCounterClockWise());
        drive = ordered-- > 0 ? orders : new Drive(ahead, left, false, false, PilotPayload.NONE);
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
            before.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.elysium_walkers.walks_on"));
        }
        if (pilot == null && cruise != null && drive.ahead == 0 && drive.left == 0) drive = cruise;
        if (pilot != null && parked() && (drive.ahead != 0 || drive.left != 0)) pilot.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.elysium_walkers.locked"));
        for (Limb l : legs) if (l.planted && Double.isNaN(ground(l, l.at.x, l.at.z, l.at.y, 0.3, 0.3, false))) l.planted = false;
        boolean moved = Math.abs(hull - saved) > 0.05 || handy.stream().anyMatch(l -> l.held);
        if (moved) saved = hull;
        return moved;
    }

    private double signal(Direction from) { return level.getSignal(core.relative(from), from) / 15.0; }

    void step(ServerSubLevel body, RigidBodyHandle handle, double mass, Vector3dc gravity, double dt, boolean whole) {
        Pose3d pose = body.logicalPose();
        Quaterniond stands = pose.orientation();
        Vector3d heart = pose.transformPosition(ConnectorEntity.middle(core), new Vector3d());
        Vector3d speed = handle.getLinearVelocity(new Vector3d()), spin = handle.getAngularVelocity(new Vector3d());
        if (!whole || legs.isEmpty()) return;

        // ---- what is wanted
        PilotPayload keys = drive.keys;
        double pace = 2.1 * Math.sqrt(size) * GEARS[keys.gear() - 1] * (drive.run ? 1.5 : 1);
        double ahead = Mth.clamp(drive.ahead, -1, 1) * (drive.ahead < 0 ? 0.6 : 1) * pace, across = 0, turn = 0;
        if (keys.crab()) across = Mth.clamp(drive.left, -1, 1) * 0.6 * pace; else turn = Mth.clamp(drive.left, -1, 1) * Math.min(1.6, 2.6 / Math.sqrt(size));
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
        forward = ease(forward, ahead, 2.2 * Math.sqrt(size) * 1.5, dt);
        sideways = ease(sideways, across, 2.2 * Math.sqrt(size) * 1.5, dt);
        turning = ease(turning, turn, 5, dt);
        hull = Mth.clamp(hull + ((keys.up() ? 1 : 0) - (keys.down() ? 1 : 0)) * 0.12 * size * dt * 2, -0.35 * size, 0.09 * size);
        leanPitch = ease(leanPitch, keys.leanPitch(), 1.2, dt);
        leanRoll = ease(leanRoll, keys.leanRoll(), 1.2, dt);

        Vector3d head = new Vector3d(fore).rotateY(yaw), flank = new Vector3d(side).rotateY(yaw);
        Vector3d go = new Vector3d(head).mul(forward).fma(sideways, flank);
        // The body may not outrun its feet: past a point they hold it back, and then pull it home.
        Vector3d ahead0 = new Vector3d();
        int free = 0;
        for (Limb l : legs) if (!l.held) { ahead0.add(heart).sub(l.at).add(new Vector3d(l.foot).rotateY(yaw)); free++; }
        ahead0.div(Math.max(1, free)).y = 0;
        double gone = ahead0.length(), over = gone - 0.35 * size;
        if (go.lengthSquared() < 1e-6 && free > 1) go.fma(-1.5, ahead0); // standing still, it settles over its feet
        if (over > 0) {
            ahead0.div(gone);
            double out = go.dot(ahead0);
            if (out > 0) go.fma(-out * Math.min(1, over / (0.15 * size)), ahead0);
            go.fma(-Math.min(1.5 * over, 0.5 * size), ahead0);
        }
        double fast = go.length();
        double beat = Math.min(0.2 * Math.sqrt(size) + 0.08, fast < 0.1 ? 9 : 0.75 * size / fast);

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
            bed = top(heart.x, heart.z, heart.y + 0.5 * size, heart.y - 3 * size);
            if (rising > 0.8) for (Limb l : legs) l.planted = false;
            if (Double.isNaN(bed)) rising = 0;
        }

        // ---- feet
        boolean stepping = false;
        for (Limb l : legs) stepping |= l.swinging;
        // Legs of one turn leave together; nobody else may until they are down.
        boolean busy = stepping;
        int standing = 0, reachable = 0;
        double under = 0;
        for (Limb l : legs) {
            if (l.held) { continue; }
            Vector3d home = new Vector3d(l.foot).rotateY(yaw).add(heart);
            double level0 = heart.y + l.foot.y + 0.1 * size - hull;
            Vector3d hip = pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d());
            if (l.swinging) {
                l.time += dt / beat;
                double t = Math.min(1, l.time), s = t * t * (3 - 2 * t);
                // The landing spot follows the body until the foot is on its way down.
                if (t < 0.7) aim(l, home, go, turning, heart, beat * (1 - t) + beat * 0.5, level0);
                l.at.set(l.from).lerp(l.to, s);
                l.at.y = rise(l, t) + Math.sin(Math.PI * t) * l.lift;
                if (t >= 1) land(l);
            } else if (!l.planted) {
                // Off the land: hang below the body and take the first ground that comes within reach.
                double y = ground(l, home.x, home.z, level0, 0.45 * size, 0.55 * size);
                // Over a hole: feel around for an edge.
                for (int k = 0; Double.isNaN(y) && k < 12; k++) {
                    double way = yaw + k * Math.PI / 3, out = (k < 6 ? 0.2 : 0.4) * size, x = home.x + Math.sin(way) * out, z = home.z + Math.cos(way) * out;
                    y = ground(l, x, z, level0, 0.45 * size, 0.55 * size);
                    if (!Double.isNaN(y)) { home.x = x; home.z = z; }
                }
                if (!Double.isNaN(y) && airborne <= 0 && rising <= 0.8) { l.to.set(home.x, y, home.z); if (l.at.y - y < 0.35 * size) { l.at.set(l.to); land(l); } }
                Vector3d drop = new Vector3d(home.x, Double.isNaN(y) ? home.y : Math.max(home.y, y), home.z);
                l.at.lerp(drop, Math.min(1, 10 * dt));
            } else {
                double off = Math.hypot(l.at.x - home.x, l.at.z - home.z), far = l.at.distance(hip);
                boolean due = fast > 0.15 || Math.abs(turning) > 0.05 ? off > 0.12 * fast * beat + 0.03 : off > 0.13 * size;
                boolean strained = far > 1.02 * l.length + Math.abs(l.foot.y - l.end().y()) && off > 0.25 * size;
                if (l.locked) { under += l.at.y - l.foot.y; standing++; continue; }
                boolean mine = due && l.group == turnOf;
                // Never the last foot on the ground, unless the others have found nothing for a second.
                alone = planted() < 2 && legs.size() > 1 ? alone + dt / legs.size() : 0;
                if (mine && !busy && (planted() > 1 || alone > 1 && handy.stream().noneMatch(h -> h.held)) || strained && !stepping && planted() > 1) { lift(l, home, go, heart, beat, level0); stepping |= l.swinging; busy |= l.swinging && !mine; }
            }
            if (l.planted) { standing++; }
            under += (l.swinging ? l.to.y : l.at.y) - l.foot.y;
        }
        boolean up = false;
        for (Limb l : legs) if (l.swinging) up = true;
        if (!up) turnOf ^= 1; // nobody of this turn is up any more, or needed to go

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
            double land = rising > 0.8 ? bed - legs.getFirst().foot.y : under / Math.max(1, legs.stream().filter(l -> !l.held).count());
            floor = Double.isNaN(floor) ? land : floor + (land - floor) * Math.min(1, 7 * dt);
            yaw += turning * dt;
            slope(dt);
            double lead = 0;
            for (Limb l : legs) if (l.swinging) lead -= Math.signum(l.foot.dot(side)) * Math.sin(Math.PI * Math.min(1, l.time)) / legs.size();
            sway += (lead - sway) * Math.min(1, 9 * dt);
            double crouch = 0.1 * size - hull + 0.22 * size * charge + 0.04 * size * Math.abs(sway);
            // The middle of the weight, put where it is when the connector is where it should be and level.
            Quaterniond want = new Quaterniond().rotateAxis(lowPitch + leanPitch + 0.02 * forward / Math.sqrt(size), new Vector3d(side).rotateY(yaw))
                    .rotateAxis(lowRoll + leanRoll - 0.05 * sway, head).rotateY(yaw);
            Vector3d weight = new Vector3d(pose.rotationPoint()).sub(ConnectorEntity.middle(core)), held = want.transform(weight, new Vector3d());
            double goal = floor - crouch + held.y;
            Vector3d push = new Vector3d((go.x + turning * held.z - speed.x) * 8, (goal - pose.position().y) * 70 - speed.y * 15, (go.z - turning * held.x - speed.z) * 8);
            double flat = Math.hypot(push.x, push.z);
            if (flat > 25) { push.x *= 25 / flat; push.z *= 25 / flat; }
            push.y = Mth.clamp(push.y, -30, 60);
            push.sub(gravity).mul(mass * dt);

            Quaterniond error = want.mul(new Quaterniond(stands).conjugate(), new Quaterniond());
            if (error.w < 0) error.set(-error.x, -error.y, -error.z, -error.w);
            Vector3d twist = new Vector3d(error.x, error.y, error.z).mul(2 * 250).sub(new Vector3d(spin).sub(0, turning, 0).mul(34));
            if (twist.length() > 150) twist.normalize(150); // enough to catch itself when a foot is caught
            Matrix3d inertia = new Matrix3d(body.getMassTracker().getInertiaTensor());
            Vector3d torque = inertia.transform(stands.transformInverse(twist)).mul(dt * Math.pow(mass / body.getMassTracker().getMass(), 0.6));
            handle.applyLinearAndAngularImpulse(stands.transformInverse(push), torque);
        } else floor = Double.NaN;

        for (Limb l : legs) reach(pose, l);
        for (Limb l : handy) if (l.foot == null && l.held) l.reach(pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d()), stands, l.at, stands);
    }

    private void reach(Pose3d pose, Limb l) {
        Vector3d hip = pose.transformPosition(ConnectorEntity.middle(core).add(l.joint[0]), new Vector3d());
        Vector3d goal = new Vector3d(l.at).add(0, 0.03, 0);
        if (l.ankle()) goal.add(l.end().sub(l.foot, new Vector3d()).rotateY(yaw));
        l.reach(hip, pose.orientation(), goal, new Quaterniond().rotateY(yaw));
    }

    private void face(Pose3d pose) {
        Vector3d f = pose.orientation().transform(new Vector3d(fore));
        yaw = Math.atan2(f.x, f.z) - Math.atan2(fore.x, fore.z);
    }

    /** Starts a leg off with its sole at {@code sole}, standing if there is land under it. */
    void begin(Pose3d pose, Limb l, Vector3d sole) {
        face(pose);
        l.at.set(sole);
        double y = ground(l, sole.x, sole.z, sole.y, 0.3, 0.3, false);
        l.planted = !Double.isNaN(y);
        if (l.planted) l.at.y = y;
        for (int i = 0; i < 5; i++) reach(pose, l);
    }

    private void lift(Limb l, Vector3d home, Vector3d go, Vector3d heart, double beat, double level0) {
        l.from.set(l.at);
        l.lift = 0.1 * size + 0.15;
        if (!aim(l, home, go, turning, heart, beat * 1.5, level0)) return;
        l.planted = false;
        l.swinging = true;
        l.time = 0;
    }

    /** Height of a step's path without its lift: up early, down late. */
    private static double rise(Limb l, double t) {
        double s = t * t * (3 - 2 * t), climb = Math.min(1, t * 1.7);
        return Mth.lerp(l.to.y > l.from.y ? climb * climb * (3 - 2 * climb) : s * s, l.from.y, l.to.y);
    }

    /** Picks the next spot: ahead of home by as far as the body will go. Shortens the step where there is no footing. */
    private boolean aim(Limb l, Vector3d home, Vector3d go, double turning, Vector3d heart, double ahead, double level0) {
        for (double part = 1; part >= 0; part -= 0.5) {
            Vector3d spot = new Vector3d(home).sub(heart).rotateY(turning * ahead * part).add(heart).fma(ahead * part, go);
            double y = ground(l, spot.x, spot.z, level0, 0.45 * size, 0.5 * size);
            if (Double.isNaN(y)) continue;
            l.to.set(spot.x, y, spot.z);
            // High enough to clear whatever lies between.
            for (double t = 0.2; t < 0.9; t += 0.15) {
                double s = t * t * (3 - 2 * t), between = ground(l, Mth.lerp(s, l.from.x, spot.x), Mth.lerp(s, l.from.z, spot.z), Math.max(level0, l.from.y), 0.45 * size, 0.5 * size);
                if (!Double.isNaN(between)) l.lift = Math.min(0.5 * size, Math.max(l.lift, (between + 0.2 - rise(l, t)) / Math.sin(Math.PI * t)));
            }
            return true;
        }
        // Nothing to stand on: the body waits for this foot instead of walking off the edge.
        forward *= 0.6;
        sideways *= 0.6;
        return false;
    }

    private void land(Limb l) {
        l.swinging = false;
        l.planted = true;
        l.at.set(l.to);
        BlockPos under = BlockPos.containing(l.at.x, l.at.y - 0.1, l.at.z);
        BlockState state = level.getBlockState(under);
        if (state.isAir()) return;
        float deep = (float) Mth.clamp(1.1 - 0.06 * size, 0.45, 1);
        level.playSound(null, l.at.x, l.at.y, l.at.z, state.getSoundType().getStepSound(), SoundSource.BLOCKS, (float) Math.min(2, 0.4 + 0.12 * size), deep * 0.8F);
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
        double pitch = ff > 1 ? Mth.clamp(-0.75 * Math.atan(fh / ff), -0.35, 0.35) : 0, roll = ss > 0.5 ? Mth.clamp((n > 2 ? 0.75 : 0.2) * Math.atan(sh / ss), -0.35, 0.35) : 0;
        lowPitch += (pitch - lowPitch) * Math.min(1, 4 * dt);
        lowRoll += (roll - lowRoll) * Math.min(1, 4 * dt);
    }

    /** Height of the land a sole would rest on around {@code near}, or NaN if there is none within reach. */
    private double ground(Limb l, double x, double z, double near, double up, double down) { return ground(l, x, z, near, up, down, true); }

    /** {@code firm}: there must be land under the middle too. A foot that already stands may rest on an edge. */
    private double ground(Limb l, double x, double z, double near, double up, double down, boolean firm) {
        double best = Double.NaN, r = l.built.sole();
        for (int i = 0; i < 5; i++) {
            double y = top(x + (i == 1 ? r : i == 2 ? -r : 0), z + (i == 3 ? r : i == 4 ? -r : 0), near + up, near - down);
            if (firm && i == 0 && Double.isNaN(y) && r < 0.6) return Double.NaN;
            if (!Double.isNaN(y) && !(y <= best)) best = y;
        }
        return best;
    }

    private double top(double x, double z, double high, double low) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(high), Mth.floor(z));
        if (!level.isLoaded(p)) return Double.NaN;
        double dx = x - p.getX(), dz = z - p.getZ();
        for (int y = Mth.floor(high); y >= Mth.floor(low) - 1; y--) {
            p.setY(y);
            BlockState state = level.getBlockState(p);
            if (state.isAir()) continue;
            VoxelShape shape = state.getCollisionShape(level, p);
            if (shape.isEmpty()) continue;
            double t = shape.max(Direction.Axis.Y, dx, dz);
            if (t == Double.NEGATIVE_INFINITY || y + t > high) continue;
            return y + t < low ? Double.NaN : y + t;
        }
        return Double.NaN;
    }

    private static double ease(double now, double goal, double rate, double dt) { return now + Mth.clamp(goal - now, -rate * dt, rate * dt); }
}
