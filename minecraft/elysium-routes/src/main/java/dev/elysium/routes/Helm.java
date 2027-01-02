package dev.elysium.routes;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.eriksonn.aeronautics.content.blocks.hot_air.BlockEntityLiftingGasProvider;
import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.Balloon;
import dev.eriksonn.aeronautics.content.blocks.hot_air.balloon.ServerBalloon;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.steering_wheel.SteeringWheelBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlock;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Vector3d;

/**
 * The throttle levers and steering wheels of an airship, and what each of them does. Nobody tells it: it moves one after another and reads what
 * that changes in the propellers, burners and rudders. Then it can answer which settings push, turn and lift most nearly as wanted.
 * Only touched when Create Aeronautics is installed.
 */
final class Helm {
    /** What a setting does: push along x and z of the hull, turning force, lift, and the turning force of rudders at {@link #BREEZE}. */
    private static final int X = 0, Z = 1, TURN = 2, LIFT = 3, RUDDER = 4, KINDS = 5;
    private static final double BREEZE = 5;
    /** A clutch knows only none and some, so the first notch is tried too. */
    private static final int[] LEVER = {0, 1, 5, 10, 15};
    private static final double[] WHEEL = {-1, -0.5, 0, 0.5, 1};

    /** One control, by where it is from the middle of the plot, and what it was found to do at each setting tried. */
    record Known(int x, int y, int z, boolean wheel, List<List<Double>> does) {
        static final Codec<Known> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("x").forGetter(Known::x), Codec.INT.fieldOf("y").forGetter(Known::y), Codec.INT.fieldOf("z").forGetter(Known::z),
                Codec.BOOL.fieldOf("wheel").forGetter(Known::wheel), Codec.DOUBLE.listOf().listOf().fieldOf("does").forGetter(Known::does)).apply(i, Known::new));
    }
    /** What was learned of a whole ship. Saved, so that it needs no second lesson after a restart. */
    record Lesson(List<Known> controls, List<Double> rest, double foreX, double foreZ) {
        static final Codec<Lesson> CODEC = RecordCodecBuilder.create(i -> i.group(Known.CODEC.listOf().fieldOf("controls").forGetter(Lesson::controls), Codec.DOUBLE.listOf().fieldOf("rest").forGetter(Lesson::rest),
                Codec.DOUBLE.fieldOf("fore_x").forGetter(Lesson::foreX), Codec.DOUBLE.fieldOf("fore_z").forGetter(Lesson::foreZ)).apply(i, Lesson::new));
    }

    private static final class Control {
        final BlockEntity at;
        final boolean wheel;
        final double[][] does;
        /** Where it was last put, from 0 to 15 or from -1 to 1. */
        double set;
        boolean again, fire;
        double was;
        int tries;
        Control(BlockEntity at) {
            this.at = at;
            wheel = at instanceof SteeringWheelBlockEntity;
            does = new double[wheel ? WHEEL.length : LEVER.length][KINDS];
            set = now();
        }
        double now() {
            if (at instanceof SteeringWheelBlockEntity w) return Math.clamp(w.targetAngleToUpdate / w.angleInput.getValue(), -1, 1);
            return ((ThrottleLeverBlockEntity) at).getState();
        }
        void put(double to) {
            if (at instanceof SteeringWheelBlockEntity w) {
                w.targetAngleToUpdate = (float) (to * w.angleInput.getValue());
                w.notifyUpdate();
            } else if ((int) to != (int) now()) ((ThrottleLeverBlockEntity) at).setSignal(at.getBlockState().getValue(ThrottleLeverBlock.INVERTED) ? 15 - (int) to : (int) to);
            set = to;
        }
        /** A wheel on its way: it takes no new orders until it is there. */
        boolean turning() { return at instanceof SteeringWheelBlockEntity w && w.getGeneratedSpeed() != 0; }
        /** Somebody has a hand on it. */
        boolean touched() { return at instanceof SteeringWheelBlockEntity w && w.held || Math.abs(now() - set) > 0.01; }
        double does(int kind, double at) {
            double k = wheel ? (at + 1) * 2 : at < 1 ? at : at < 5 ? 1 + (at - 1) / 4 : 1 + at / 5;
            int i = Math.clamp((int) k, 0, does.length - 2);
            return does[i][kind] + (does[i + 1][kind] - does[i][kind]) * (k - i);
        }
        double span(int kind) { double lo = 0, hi = 0; for (double[] d : does) { lo = Math.min(lo, d[kind]); hi = Math.max(hi, d[kind]); } return hi - lo; }
        boolean nothing() { for (int k = 0; k < KINDS; k++) if (span(k) > 1) return false; return true; }
    }

    private final ServerLevel level;
    final ServerSubLevel body;
    /** The hull, and whatever turns on a swivel bearing of it. */
    private final List<ServerSubLevel> parts = new ArrayList<>();
    private final List<Control> controls = new ArrayList<>();
    private final List<BlockEntityPropeller> propellers = new ArrayList<>();
    private final List<BlockEntityLiftingGasProvider> burners = new ArrayList<>();
    private double[] rest = new double[KINDS];
    private double foreX, foreZ;
    boolean learned;
    /** The most it can push ahead, turn and lift in air of pressure 1. */
    double push, turn, lift;
    /** It can turn where it stands, by its screws alone. Otherwise it has to be under way for a rudder to bite. */
    boolean spins;

    private Helm(ServerLevel level, ServerSubLevel body) {
        this.level = level;
        this.body = body;
        parts.add(body);
        for (int k = 0; k < parts.size() && k < 16; k++) for (var holder : parts.get(k).getPlot().getLoadedChunks()) for (BlockEntity e : List.copyOf(holder.getChunk().getBlockEntities().values())) {
            if (e instanceof SteeringWheelBlockEntity || e instanceof ThrottleLeverBlockEntity) controls.add(new Control(e));
            if (e instanceof BlockEntityPropeller p) propellers.add(p);
            if (e instanceof BlockEntityLiftingGasProvider b) burners.add(b);
            if (e instanceof SwivelBearingBlockEntity s && s.getSubLevelID() != null && SubLevelContainer.getContainer(level).getSubLevel(s.getSubLevelID()) instanceof ServerSubLevel child && !parts.contains(child)) parts.add(child);
        }
        controls.sort(java.util.Comparator.<Control>comparingInt(c -> c.wheel ? 1 : 0).thenComparing(c -> c.at.getBlockPos()));
    }

    /** The helm of a ship, or null for something that isn't one. */
    static Helm of(ServerLevel level, ServerSubLevel body) {
        Helm h = new Helm(level, body);
        return h.controls.isEmpty() || h.propellers.isEmpty() && h.burners.isEmpty() ? null : h;
    }

    /** What is built on it changes: true while this is still all of it. */
    boolean same(Helm other) {
        if (controls.size() != other.controls.size() || propellers.size() != other.propellers.size() || burners.size() != other.burners.size() || parts.size() != other.parts.size()) return false;
        for (int k = 0; k < controls.size(); k++) if (controls.get(k).at != other.controls.get(k).at) return false;
        return propellers.equals(other.propellers) && burners.equals(other.burners);
    }

    boolean touched() { for (Control c : controls) if (c.touched()) return true; return false; }
    /** Takes the controls as they are, after somebody else had them. */
    void settle() { for (Control c : controls) c.set = c.now(); }

    // ---- reading

    /** How thick the air is: everything aboard pushes and lifts in proportion. */
    double air() { return Math.max(0.02, DimensionPhysicsData.getAirPressure(level, new Vector3d(body.logicalPose().position()))); }

    /** What everything aboard does at this moment, seen from the hull, in air of pressure 1. */
    private double[] read() {
        double[] all = new double[KINDS];
        Vector3d middle = new Vector3d(body.logicalPose().position()), force = new Vector3d(), arm = new Vector3d();
        for (BlockEntityPropeller p : propellers) {
            if (!p.isActive()) continue;
            ServerSubLevel on = on(p.getBlockPos());
            Direction d = p.getBlockDirection();
            force.set(d.getStepX(), d.getStepY(), d.getStepZ()).mul(-p.getThrust());
            add(all, on, p.getBlockPos(), middle, force, arm, TURN);
        }
        Map<Balloon, Double> gas = new IdentityHashMap<>();
        double weight = DimensionPhysicsData.getGravity(level, middle).length();
        for (BlockEntityLiftingGasProvider b : burners) {
            if (!b.canOutputGas()) continue;
            double out = b.getGasOutput() * b.getLiftingGasType().getLiftStrength() * weight;
            if (b.getBalloon() == null) all[LIFT] += out; else gas.merge(b.getBalloon(), out, Double::sum);
        }
        gas.forEach((b, out) -> all[LIFT] += Math.min(out, b.getCapacity() * 1.5 * weight));
        // Rudders, in a wind from ahead.
        if (foreX != 0 || foreZ != 0) for (int k = 1; k < parts.size(); k++) for (var sail : parts.get(k).getPlot().getLiftProviders()) {
            Vector3d n = new Vector3d(sail.dir().x, sail.dir().y, sail.dir().z);
            parts.get(k).logicalPose().orientation().transform(n);
            Vector3d ahead = body.logicalPose().orientation().transform(new Vector3d(foreX, 0, foreZ)).mul(BREEZE);
            force.set(n).mul(-0.75 * ahead.dot(n));
            double[] some = new double[KINDS];
            lay(some, parts.get(k), sail.pos(), middle, force, arm);
            all[RUDDER] += some[TURN];
        }
        return all;
    }

    private ServerSubLevel on(BlockPos at) {
        for (ServerSubLevel s : parts) if (s.getPlot().contains(at.getX() + 0.5, at.getZ() + 0.5)) return s;
        return body;
    }

    private void add(double[] all, ServerSubLevel on, BlockPos at, Vector3d middle, Vector3d force, Vector3d arm, int kind) {
        on.logicalPose().orientation().transform(force);
        lay(all, on, at, middle, force, arm);
    }

    /** Adds one force, given as the world sees it, as the hull feels it. */
    private void lay(double[] all, ServerSubLevel on, BlockPos at, Vector3d middle, Vector3d force, Vector3d arm) {
        on.logicalPose().transformPosition(arm.set(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5)).sub(middle);
        body.logicalPose().orientation().transformInverse(arm);
        Vector3d f = body.logicalPose().orientation().transformInverse(new Vector3d(force));
        all[X] += f.x;
        all[Z] += f.z;
        all[LIFT] += f.y;
        all[TURN] += arm.z * f.x - arm.x * f.z;
    }

    /** What the balloons really lift now: they fill and empty slowly. */
    double aloft() {
        // A burner that is out forgets its balloon, which goes on lifting for some time.
        for (BlockEntityLiftingGasProvider b : burners) if (b.getBalloon() instanceof ServerBalloon s) filled.add(s);
        filled.removeIf(b -> !b.isValid());
        Vector3d middle = new Vector3d(body.logicalPose().position());
        double sum = 0;
        for (ServerBalloon b : filled) sum += b.getTotalLift();
        return sum * DimensionPhysicsData.getAirPressure(level, middle) * DimensionPhysicsData.getGravity(level, middle).length();
    }
    private final java.util.Set<ServerBalloon> filled = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    boolean balloons() { return !burners.isEmpty(); }
    double weight() { return mass() * DimensionPhysicsData.getGravity(level, new Vector3d(body.logicalPose().position())).length(); }
    double mass() { double m = 0; for (ServerSubLevel s : parts) m += s.getMassTracker().getMass(); return m; }

    /** For tests: what pushes now, how the nose stands, and how much of the screws' push is left at this speed. */
    String feel() {
        double[] r = read();
        Vector3d up = body.logicalPose().orientation().transform(new Vector3d(0, 1, 0)), f = fore();
        StringBuilder s = new StringBuilder(String.format("real push %.0f turn %.0f lift %.0f rudder %.0f of %.0f parts %d lean %.2f", ahead(r), r[TURN], r[LIFT], r[RUDDER], total(controls.stream().mapToDouble(c -> c.set).toArray(), RUDDER, 1), parts.size(), up.dot(f)));
        for (BlockEntityPropeller p : propellers) s.append(String.format(" [%.0f flow %.1f left %.2f]", p.getThrust(), p.getAirflow(), p.getAirflowScaling()));
        return s.toString();
    }

    // ---- learning

    private ArrayDeque<Control> queue;
    private Control trying;
    private int step, waited, calm, shaken, settling;
    private double was;
    private double[] last;

    boolean learning() { return queue != null; }
    /** One tick of trying things out. True once it knows its ship. */
    boolean learn() {
        if (learned) return true;
        if (queue == null) queue = new ArrayDeque<>(controls);
        if (trying == null) {
            trying = queue.poll();
            // What was put back a moment ago has to come to rest before the rest is read.
            if (trying == null) { if (++settling < 40) return false; finish(); return true; }
            was = trying.set;
            step = waited = shaken = 0;
            // A wheel turns nothing while the propellers stand still, nor does a lever behind another lever.
            if (trying.wheel || trying.again) {
                ahead();
                for (Control c : controls) if (c != trying && !c.wheel && !lifts(c)) c.put(best(c));
            }
        }
        // Shafts just put together may stand still until something has been moved: a lever that did nothing goes up and down before it is tried again.
        if (trying.again && shaken < 48) {
            if (shaken % 12 == 0) trying.put(shaken % 24 == 0 ? 15 : 0);
            shaken++;
            return false;
        }
        if (waited++ == 0) {
            // The first setting once more at the end.
            trying.put(trying.wheel ? step == WHEEL.length ? WHEEL[0] : WHEEL[step] : step == LEVER.length ? 0 : LEVER[step]);
            last = null;
            calm = 0;
            return false;
        }
        double[] now = read();
        calm = last != null && near(now, last) ? calm + 1 : 0;
        last = now;
        // Burners answer at once, and must not burn long: the ship would be gone. Shafts and wheels take their time to come round.
        boolean fire = step == 0 ? trying.fire : step == trying.does.length || only(now, trying.does[0]);
        if (fire) trying.fire = true;
        if (waited < (trying.fire ? 8 : 26) || calm < (trying.fire ? 2 : 6) && waited < 100) return false;
        waited = 0;
        if (step < trying.does.length) { trying.does[step++] = now; return false; }
        // Something else changed meanwhile, a shaft that started or a balloon that was found: what was read says nothing of this control.
        if (!near(now, trying.does[0]) && trying.tries++ < 3) { step = 0; return false; }
        double[] from = trying.does[trying.wheel ? 2 : 0].clone();
        for (double[] d : trying.does) for (int k = 0; k < KINDS; k++) d[k] -= from[k];
        trying.put(trying.wheel ? 0 : lifts(trying) ? was : idle(trying));
        if (!trying.wheel && !trying.again && trying.nothing()) { trying.again = true; queue.add(trying); }
        trying = null;
        return false;
    }

    /** Whether lift is all that changed. */
    private static boolean only(double[] a, double[] b) { return Math.abs(a[LIFT] - b[LIFT]) > 50 && Math.abs(a[X] - b[X]) + Math.abs(a[Z] - b[Z]) < 10; }
    private static boolean near(double[] a, double[] b) { for (int k = 0; k < KINDS; k++) if (Math.abs(a[k] - b[k]) > 0.02 * Math.max(50, Math.abs(a[k]))) return false; return true; }
    private static boolean lifts(Control c) { return c.span(LIFT) > 2 * Math.hypot(c.span(X), c.span(Z)); }

    /** Which way is ahead: where the levers can push it hardest. */
    private void ahead() {
        double x = 0, z = 0;
        double[] most = null;
        for (Control c : controls) if (!c.wheel) for (double[] d : c.does) if (most == null || Math.hypot(d[X], d[Z]) > Math.hypot(most[X], most[Z])) most = d;
        if (most == null || Math.hypot(most[X], most[Z]) < 1) return;
        // What doesn't hang on any lever pushes too: then a lever that only takes away must not pass for the way ahead.
        double[] now = read();
        double bx = now[X], bz = now[Z];
        for (Control c : controls) if (!c.wheel) { bx -= c.does(X, c.set); bz -= c.does(Z, c.set); }
        double lowX = bx, lowZ = bz, hx = most[X], hz = most[Z], h = Math.hypot(hx, hz);
        hx /= h;
        hz /= h;
        double up = bx * hx + bz * hz, down = up;
        for (Control c : controls) if (!c.wheel) { double hi = 0, lo = 0; for (double[] d : c.does) { double f = d[X] * hx + d[Z] * hz; hi = Math.max(hi, f); lo = Math.min(lo, f); } up += hi; down += lo; }
        double sign = up >= -down ? 1 : -1;
        foreX = hx * sign;
        foreZ = hz * sign;
    }

    private double best(Control c) { return pick(c, 1); }
    private double idle(Control c) { ahead(); double least = 0, size = Double.MAX_VALUE; double[] now = read(); for (int s : LEVER) { double f = Math.hypot(now[X] - c.does(X, c.set) + c.does(X, s), now[Z] - c.does(Z, c.set) + c.does(Z, s)); if (f < size - 1) { size = f; least = s; } } return least; }
    private double pick(Control c, int sign) { double most = -Double.MAX_VALUE, at = 0; for (int s : LEVER) { double f = sign * (c.does(X, s) * foreX + c.does(Z, s) * foreZ); if (f > most + 0.1) { most = f; at = s; } } return at; }

    private void finish() {
        ahead();
        rest = read();
        for (Control c : controls) for (int k = 0; k < KINDS; k++) rest[k] -= c.does(k, c.set);
        sum();
        learned = true;
    }

    private void sum() {
        push = ahead(rest);
        turn = lift = 0;
        lift = rest[LIFT];
        double screws = 0;
        for (Control c : controls) {
            double f = 0, n = 0, l = 0;
            for (double[] d : c.does) { f = Math.max(f, ahead(d)); n = Math.max(n, Math.abs(d[TURN]) + Math.abs(d[RUDDER])); l = Math.max(l, d[LIFT]); }
            if (!c.wheel) { push += f; screws += n; }
            turn += n;
            lift += l;
        }
        spins = screws > 0.3 * turn;
    }
    private double ahead(double[] d) { return d[X] * foreX + d[Z] * foreZ; }

    Lesson lesson() {
        BlockPos o = body.getPlot().getCenterBlock();
        return new Lesson(controls.stream().map(c -> { BlockPos p = c.at.getBlockPos().subtract(o); return new Known(p.getX(), p.getY(), p.getZ(), c.wheel, java.util.Arrays.stream(c.does).map(Helm::list).toList()); }).toList(), list(rest), foreX, foreZ);
    }
    private static List<Double> list(double[] d) { return java.util.Arrays.stream(d).boxed().toList(); }

    /** Takes up what was learned before, if it is still the same helm. */
    void recall(Lesson l) {
        if (l == null || l.controls.size() != controls.size() || l.rest.size() != KINDS) return;
        BlockPos o = body.getPlot().getCenterBlock();
        for (int k = 0; k < controls.size(); k++) {
            Known was = l.controls.get(k);
            Control c = controls.get(k);
            if (!c.at.getBlockPos().subtract(o).equals(new BlockPos(was.x, was.y, was.z)) || c.wheel != was.wheel || was.does.size() != c.does.length) return;
            for (int s = 0; s < c.does.length; s++) for (int n = 0; n < KINDS; n++) c.does[s][n] = was.does.get(s).get(n);
        }
        for (int n = 0; n < KINDS; n++) rest[n] = l.rest.get(n);
        foreX = l.foreX;
        foreZ = l.foreZ;
        sum();
        learned = true;
    }

    // ---- steering

    /** Everything out, for a ship that stands. */
    void off() {
        for (Control c : controls) {
            if (c.wheel) { c.put(0); continue; }
            double at = 0, least = Double.MAX_VALUE;
            if (lifts(c)) { for (int s : LEVER) if (c.does(LIFT, s) < least - 1) { least = c.does(LIFT, s); at = s; } } else at = idle(c);
            c.put(at);
        }
        owed = carry = 0;
    }

    /** Ahead, as the world sees it. */
    Vector3d fore() {
        Vector3d f = body.logicalPose().orientation().transform(new Vector3d(foreX, 0, foreZ));
        f.y = 0;
        return f.lengthSquared() < 1e-6 ? new Vector3d(0, 0, 1) : f.normalize();
    }

    private int lost;
    /** Called every tick. True when a rudder has long stood otherwise than its wheel says, as after many quick turns by hand: its wheel must be learned again. */
    boolean lost() {
        if (!learned || controls.stream().noneMatch(c -> c.wheel && c.span(RUDDER) > 1) || controls.stream().anyMatch(Control::turning)) { lost = 0; return false; }
        if (++lost < 60 || lost % 20 != 0) return false;
        double most = 0;
        for (Control c : controls) most += c.span(RUDDER);
        if (Math.abs(read()[RUDDER] - total(controls.stream().mapToDouble(c -> c.set).toArray(), RUDDER, 1)) < 0.25 * most) return false;
        learned = false;
        lost = settling = 0;
        queue = new ArrayDeque<>();
        for (Control c : controls) if (c.wheel) { c.tries = 0; queue.add(c); }
        return true;
    }

    private double carry, owed;

    /** How far it leans back (below 0) or forward, from -1 to 1. */
    double lean() { return body.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).dot(fore()); }

    /**
     * Sets the controls to push, turn and lift as nearly as they can like this. Burners are left alone unless {@code burners} says so: they answer slowly,
     * and what a whole notch gives too much or too little is made up at the next turn.
     */
    void steer(double push, double turn, double lift, double speed, boolean burners) {
        double air = air();
        push /= air;
        turn /= air;
        lift /= air;
        // A clutch is on or off: half a push is a push every other time.
        double ask = push;
        if (Math.abs(push) > 1) push += owed; else owed = 0;
        // At a crawl a rudder hardly bites. Counted as if it did a little more, or it would swing from one side to the other all the way.
        double want = lift + carry, rush = Math.clamp(speed / BREEZE, 0.6, 2);
        double[] at = null;
        double least = Double.MAX_VALUE;
        // From how they stand, from all of them pushing ahead and from none: two screws that only together go straight are never found one by one.
        for (int from = 0; from < 3; from++) {
            double[] some = new double[controls.size()];
            for (int k = 0; k < some.length; k++) { Control c = controls.get(k); some[k] = from == 0 || c.wheel || lifts(c) ? c.set : pick(c, from == 1 ? 1 : -1); }
            double cost = better(some, push, turn, want, rush, burners);
            if (cost < least) { least = cost; at = some; }
        }
        for (int k = 0; k < at.length; k++) if (Math.abs(at[k] - controls.get(k).set) > 0.01 && !controls.get(k).turning()) controls.get(k).put(at[k]);
        if (Math.abs(ask) > 1) owed = Math.clamp(push - push(at), -0.6 * this.push, 0.6 * this.push);
        if (burners) carry = Math.clamp(want - total(at, LIFT, 1), -0.1 * this.lift, 0.1 * this.lift);
    }

    /** Betters one control after another, and says how far off it still is. */
    private double better(double[] at, double push, double turn, double lift, double rush, boolean burners) {
        double least = Double.MAX_VALUE;
        for (int round = 0; round < 3; round++) for (int k = 0; k < at.length; k++) {
            Control c = controls.get(k);
            if (!burners && lifts(c)) continue;
            double best = at[k];
            least = Double.MAX_VALUE;
            for (int n = c.wheel ? -10 : 0; n <= (c.wheel ? 10 : 15); n++) {
                at[k] = c.wheel ? n / 10.0 : n;
                double cost = miss(at, push, turn, lift, rush, burners);
                // Hands stay still when it makes no odds.
                for (int j = 0; j < at.length; j++) cost += 1e-3 * Math.abs(at[j] - controls.get(j).set) / (controls.get(j).wheel ? 1 : 15);
                if (cost < least) { least = cost; best = at[k]; }
            }
            at[k] = best;
        }
        return least;
    }

    private double total(double[] at, int kind, double wheels) {
        double sum = rest[kind];
        for (int k = 0; k < at.length; k++) sum += controls.get(k).does(kind, at[k]) * (controls.get(k).wheel ? wheels : 1);
        return sum;
    }
    /** The push ahead of the levers set like this. */
    private double push(double[] at) {
        double f = ahead(rest);
        for (int k = 0; k < at.length; k++) if (!controls.get(k).wheel) f += controls.get(k).does(X, at[k]) * foreX + controls.get(k).does(Z, at[k]) * foreZ;
        return f;
    }
    private double miss(double[] at, double push, double turn, double lift, double rush, boolean burners) {
        double f = push(at);
        double n = total(at, TURN, Math.clamp(f / Math.max(1, this.push), 0, 1)) + total(at, RUDDER, 1) * rush;
        double a = (f - push) / Math.max(1, this.push), b = (n - turn) / Math.max(1, this.turn), c = burners ? (total(at, LIFT, 1) - lift) / Math.max(1, this.lift) : 0;
        return a * a + 4 * b * b + 4 * c * c;
    }

    @Override public String toString() {
        StringBuilder s = new StringBuilder(String.format("ahead %.1f,%.1f push %.0f turn %.0f lift %.0f weight %.0f", foreX, foreZ, push, turn, lift, weight()));
        for (Control c : controls) s.append(c.wheel ? " | wheel" : " | lever").append(String.format(" %.1f", c.set)).append(": ").append(java.util.Arrays.stream(c.does).map(d -> String.format("%.0f/%.0f/%.0f/%.0f/%.0f", d[0], d[1], d[2], d[3], d[4])).toList());
        return s.toString();
    }
}
