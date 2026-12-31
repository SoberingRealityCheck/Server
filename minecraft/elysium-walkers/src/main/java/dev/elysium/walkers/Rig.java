package dev.elysium.walkers;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zurrtum.create.catnip.data.Pair;
import com.zurrtum.create.client.ponder.api.element.ElementLink;
import com.zurrtum.create.client.ponder.api.PonderPalette;
import com.zurrtum.create.client.ponder.api.element.ParrotElement;
import com.zurrtum.create.client.ponder.api.element.TextElementBuilder;
import com.zurrtum.create.client.ponder.api.level.PonderLevel;
import com.zurrtum.create.client.ponder.api.scene.SceneBuilder;
import com.zurrtum.create.client.ponder.api.scene.Selection;
import com.zurrtum.create.client.ponder.api.scene.SelectionUtil;
import com.zurrtum.create.client.ponder.foundation.PonderScene;
import com.zurrtum.create.client.ponder.foundation.element.WorldSectionElementImpl;
import com.zurrtum.create.client.ponder.foundation.instruction.PonderInstruction;
import com.zurrtum.create.client.ponder.foundation.instruction.TickingInstruction;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * A walker inside a Ponder scene (client only, and only with Create). It reads the same blocks and bends the same limbs as the real one, so what a scene shows is
 * what a build like that would do; only the push and pull of the ground is left out, and stood in for by springs.
 * Every method here writes a step into the storyboard; nothing moves until the scene gets there.
 */
public final class Rig extends PonderInstruction {
    private static final double DT = 0.05;
    private final SceneBuilder script;
    private final BlockPos core;
    private final Selection blocks;
    private final boolean pinned;

    // ---- the state of one showing
    private boolean up;
    private int settling;
    private final Set<BlockPos> members = new HashSet<>();
    private final List<Section> sections = new ArrayList<>();
    private final List<Leg> legs = new ArrayList<>();
    /** In the order of their keys, like the real one: arms first, then legs, each from the front left. */
    private final List<Leg> handy = new ArrayList<>();
    private Section hull;
    private final Vector3d fore = new Vector3d(), side = new Vector3d(), pos = new Vector3d(), last = new Vector3d(), rush = new Vector3d();
    private double yaw, ahead, across, turn, speed, slide, spin, height, reaching, hoist, air, rise, size, tall, step, pause, time;
    private int turns, group;
    private boolean stepping, watched;
    private final Spring lift = new Spring(), sway = new Spring(), pitch = new Spring(), roll = new Spring(), sink = new Spring();
    private ElementLink<ParrotElement> pilot;
    private BlockPos seat;

    /** {@code blocks} may hold land too, but nothing that touches the walker anywhere but under its feet. With {@code pinned} the body hangs still, as on a test stand. */
    public Rig(SceneBuilder script, BlockPos core, Selection blocks, boolean pinned) {
        this.script = script;
        this.core = core;
        this.blocks = blocks;
        this.pinned = pinned;
        script.addInstruction(this);
    }

    // ---- the storyboard

    /** Puts it on its feet: from here on its parts move. */
    public void stand() { script.addInstruction(this::assemble); }
    /** Sets it back on the grid, where it was built, over half a second. */
    public void takeApart() { script.addInstruction(s -> { drive(0, 0, 0); settling = 14; }); }
    /** 1 is a calm walk. {@code turn} and {@code across} count to the left. */
    public void go(double ahead, double across, double turn) { script.addInstruction(s -> drive(ahead, across, turn)); }
    public void stop() { go(0, 0, 0); }
    /** Raises or lowers the hull to a part of the length of its legs. */
    public void hull(double height, int ticks) { script.addInstruction(s -> { reaching = height; hoist = Math.abs(height - this.height) / ticks; }); }
    /** Moves a limb by hand, to an offset from where it rests; null lets go. {@code path} gets the seconds since. */
    public void hand(int limb, DoubleFunction<Vec3> path) { script.addInstruction(s -> { Leg l = handy.get(limb); l.path = path; l.since = 0; }); }
    /** Bends one joint by so many degrees. An arm holds its pose from then on. */
    public void bend(int limb, int joint, double degrees) { script.addInstruction(s -> { Leg l = handy.get(limb); if (!l.limb.holds) { l.limb.settle(); l.limb.holds = true; } l.bends.add(new double[]{joint, Math.toRadians(degrees) / 6, 6}); }); }
    public void hold(int limb, boolean still) { script.addInstruction(s -> { Limb l = handy.get(limb).limb; if (still) l.settle(); l.holds = still; }); }
    /** Gives an arm a push, blocks a second. */
    public void push(int limb, double x, double y, double z) { script.addInstruction(s -> handy.get(limb).swing.add(x, y, z)); }
    /** Reads the joints' modes again after one was clicked. */
    public void refit() { script.addInstruction(s -> refit(s)); }
    public void carry(ElementLink<ParrotElement> parrot, BlockPos seat) { script.addInstruction(s -> { pilot = parrot; this.seat = seat; }); }

    /** A leg on the stand keeps this joint so many degrees from straight, and hangs from it. */
    public void bendLeg(int limb, int joint, double degrees) { script.addInstruction(s -> handy.get(limb).turned = new double[]{joint, Math.toRadians(degrees)}); }
    /** Turns one joint of a leg on the stand by itself; null ends that. */
    public void twist(int limb, int joint, DoubleUnaryOperator degrees) { script.addInstruction(s -> { Leg l = handy.get(limb); l.twist = degrees; l.twisted = joint; l.since = l.eased = 0; }); }
    /** Off the ground with so much speed, in steps of the length of its legs. */
    public void leap(double speed) { script.addInstruction(s -> { rise = speed * 2.6 * Math.sqrt(size); }); }
    /** Keeps the scene's point of interest on the walker, for whoever looks on. */
    public void watch() { script.addInstruction(s -> watched = true); }

    /** Text that points at a block of the walker, wherever it has got to by then. */
    public TextElementBuilder say(SceneBuilder scene, int ticks, BlockPos block, PonderPalette color, String text, Object... more) {
        TextElementBuilder t = scene.overlay().showText(ticks).text(text, more).placeNearTarget();
        if (color != null) t.colored(color);
        Vec3 top = Vec3.atCenterOf(block).add(0, 0.4, 0);
        scene.addInstruction(new TickingInstruction(false, ticks + 20) {
            @Override public void tick(PonderScene s) { super.tick(s); t.pointAt(seen(block, top, 1)); }
        });
        return t.pointAt(top);
    }

    /** Where a point on one of the walker's blocks, or beside it, is now. */
    public Vec3 seen(BlockPos block, Vec3 point, float partial) {
        for (Section s : sections) if (s.blocks.contains(block)) return s.out(point, partial);
        return point;
    }

    private void drive(double ahead, double across, double turn) { this.ahead = ahead; this.across = across; this.turn = turn; }

    // ---- instruction

    @Override public boolean isComplete() { return false; }

    @Override public void reset(PonderScene scene) {
        super.reset(scene);
        up = false;
        clear();
    }

    private void clear() {
        settling = 0;
        members.clear(); sections.clear(); legs.clear(); handy.clear();
        hull = null; pilot = null; seat = null; stepping = watched = false;
        yaw = ahead = across = turn = speed = slide = spin = height = reaching = air = rise = step = pause = time = 0;
        group = 0;
        for (Spring s : new Spring[]{lift, sway, pitch, roll, sink}) s.at = s.speed = 0;
        rush.zero();
    }

    private Blueprint read(PonderScene scene) {
        try { return new Blueprint(new Only(scene.getLevel(), blocks), core); }
        catch (Blueprint.Wrong e) { throw new IllegalStateException("not a walker: " + e.why.getString()); }
    }

    private void assemble(PonderScene scene) {
        clear();
        Blueprint plan = read(scene);
        Direction front = scene.getLevel().getBlockState(core).getValue(ConnectorBlock.FACING);
        fore.set(front.getStepX(), 0, front.getStepZ());
        new Vector3d(0, 1, 0).cross(fore, side);
        hull = section(scene, plan.body, core);
        for (List<Blueprint.Part> limb : plan.limbs) {
            Leg l = new Leg();
            l.limb = new Limb(plan.measure(limb, core, () -> limb.stream().map(p -> UUID.randomUUID()).toList()), fore);
            for (Blueprint.Part p : limb) l.parts.add(section(scene, p.blocks(), p.joint()));
            handy.add(l);
        }
        handy.sort(Comparator.<Leg>comparingInt(l -> l.limb.foot == null ? 0 : 1).thenComparingDouble(l -> Math.round(-l.limb.joint[0].dot(fore))).thenComparingDouble(l -> -l.limb.joint[0].dot(side)));
        for (Leg l : handy) if (l.limb.foot != null) legs.add(l);
        pos.set(core.getX() + 0.5, core.getY() + 0.5, core.getZ() + 0.5);
        last.set(pos);
        size = Math.max(1.5, legs.stream().mapToDouble(l -> Math.sqrt(l.limb.length * Math.min(l.limb.length, l.limb.joint[0].y - l.limb.foot.y + 0.5))).average().orElse(3));
        tall = -legs.stream().mapToDouble(l -> l.limb.foot.y).average().orElse(-3);
        turns = legs.size() == 3 ? 3 : 2;
        Vector3d middle = new Vector3d();
        for (Leg l : legs) { l.at.set(l.limb.foot).add(pos); middle.add(l.limb.foot); }
        middle.div(Math.max(1, legs.size()));
        List<Leg> round = legs.stream().sorted(Comparator.comparingDouble(l -> Math.atan2(l.limb.foot.dot(side) - middle.dot(side), l.limb.foot.dot(fore) - middle.dot(fore)))).toList();
        for (int i = 0; i < round.size(); i++) round.get(i).group = i % turns;
        for (Leg l : handy) l.hand.set(rest(l));
        up = true;
        if (!pinned) lift.speed = 1.1;
        pose();
        for (Section s : sections) s.still();
    }

    private void refit(PonderScene scene) {
        Blueprint plan = read(scene);
        for (Leg l : handy) for (List<Blueprint.Part> limb : plan.limbs) {
            Limb.Built b = plan.measure(limb, core, l.limb.built::parts);
            if (!b.joints().getFirst().equals(l.limb.built.joints().getFirst())) continue;
            boolean holds = l.limb.holds;
            l.limb = new Limb(b, fore);
            l.limb.holds = holds;
        }
    }

    private Section section(PonderScene scene, Collection<BlockPos> set, BlockPos pivot) {
        SelectionUtil select = scene.getSceneBuildingUtil().select();
        Selection all = null;
        for (BlockPos p : set) all = all == null ? select.position(p) : all.add(select.position(p));
        members.addAll(set);
        scene.getBaseWorldSection().erase(all);
        Section s = new Section(all, Set.copyOf(set), pivot);
        scene.addElement(s);
        s.queueRedraw();
        s.setVisible(true);
        s.forceApplyFade(1);
        sections.add(s);
        return s;
    }

    @Override public void tick(PonderScene scene) {
        if (!up) return;
        for (Section s : sections) s.still();
        time += DT;
        if (settling > 0) { settle(scene); return; }
        height = near(height, reaching, hoist);
        double top = 0.95 * Math.sqrt(size), faster = 1.4 * Math.sqrt(size) * DT;
        double before = speed;
        speed = near(speed, ahead * top, faster);
        slide = near(slide, across * top * 0.6, faster);
        spin = near(spin, turn * 1.5 / Math.sqrt(size), 2 / Math.sqrt(size) * DT);
        yaw += spin * DT;
        Vector3d f = fore.rotateY(yaw, new Vector3d()), s = side.rotateY(yaw, new Vector3d());
        Vector3d way = f.mul(speed, new Vector3d()).fma(slide, s);
        if (!pinned) pos.fma(DT, way);
        for (Leg l : legs) by(l);
        fly();
        if (!pinned && !legs.isEmpty() && air == 0) walk(scene, way);
        body((speed - before) / DT);
        for (Leg l : handy) {
            for (double[] b : l.bends) if (b[2]-- > 0) l.limb.nudge((int) b[0], b[1]);
            l.bends.removeIf(b -> b[2] <= 0);
            if (l.limb.foot == null) arm(l);
            l.since += DT;
        }
        pose();
        if (watched) scene.setPointOfInterest(new Vec3(pos.x, pos.y, pos.z));
        if (pilot != null) scene.runWith(pilot, p -> {
            Vec3 sits = new Vec3(seat.getX() + 0.5, seat.getY() + 0.45, seat.getZ() + 0.5);
            p.setPositionOffset(hull.out(sits, 1).subtract(sits), false);
            p.setRotation(new Vec3(0, Math.toDegrees(Math.atan2(-f.x, f.z)), 0), false);
        });
    }

    /** Where a foot would stand under a body at rest here, {@code later} seconds on. */
    private Vector3d home(Leg l, Vector3d way, double later) {
        return l.limb.foot.rotateY(yaw + spin * later, new Vector3d()).add(pos).fma(later, way);
    }

    private void by(Leg l) {
        if (l.path != null) {
            Vec3 to = l.path.apply(l.since);
            Vector3d goal = home(l, new Vector3d(), 0).add(new Vector3d(to.x, to.y, to.z).rotateY(yaw));
            l.at.lerp(goal, Math.min(1, 0.12 + l.since * 0.3));
            l.raised = true;
        } else if (l.raised) {
            Vector3d goal = home(l, new Vector3d(), 0);
            l.at.lerp(goal, 0.25);
            if (l.at.distance(goal) < 0.03) { l.at.set(goal); l.raised = false; }
        }
    }

    private void fly() {
        if (rise == 0 && air == 0) return;
        air += rise * DT;
        rise -= 16 * DT;
        for (Leg l : legs) { l.at.set(home(l, new Vector3d(), 0)); l.at.y = pos.y - tall + 0.3 * Math.min(1, air); }
        stepping = false;
        if (air > 0) return;
        air = rise = 0;
        for (Leg l : legs) l.at.y = pos.y - tall;
        sink.speed = -1.2 * Math.sqrt(size);
    }

    private void walk(PonderScene scene, Vector3d way) {
        double beat = 0.26 * Math.sqrt(size) + 0.05, shift = 0.22 * beat, stance = (turns - 1) * beat + turns * shift;
        boolean going = Math.abs(speed) + Math.abs(slide) + Math.abs(spin) > 0.05;
        if (!stepping) {
            pause -= DT;
            if (pause > 0) return;
            for (int k = 0; k < turns; k++) {
                int g = (group + k) % turns;
                if (!going && legs.stream().noneMatch(l -> l.group == g && !l.raised && flat(l.at, home(l, way, 0)) > 0.1)) continue;
                group = g;
                stepping = true;
                step = 0;
                for (Leg l : legs) if (l.group == g) { l.from.set(l.at); l.was = l.yaw; }
                break;
            }
            if (!stepping) return;
        }
        step = Math.min(1, step + DT / beat);
        double glide = Mth.smoothstep(step);
        for (Leg l : legs) {
            if (l.group != group || l.raised) continue;
            double later = (1 - step) * beat + (going ? stance * 0.5 : 0);
            l.to.set(home(l, way, later));
            l.to.y = ground(scene, l.to.x, l.to.z, l.from.y);
            double climb = Math.max(0, l.to.y - l.from.y), arc = Math.sin(Math.PI * step);
            l.at.set(l.from).lerp(l.to, glide);
            // Up first and then over, so that a toe clears the edge of a step.
            l.at.y = Mth.lerp(climb > 0 ? Math.min(1, glide * 1.8) : Math.max(0, glide * 1.8 - 0.8), l.from.y, l.to.y) + arc * (0.13 * size + 0.12 * climb);
            l.yaw = Mth.lerp(glide, l.was, yaw + spin * later);
            if (step < 1) continue;
            l.at.set(l.to);
            BlockState under = scene.getLevel().getBlockState(BlockPos.containing(l.to.x, l.to.y - 0.1, l.to.z));
            if (!under.isAir()) for (int i = 0; i < 5; i++) {
                double a = i * 1.257 + time;
                scene.getLevel().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, under), l.to.x + Math.sin(a) * 0.45, l.to.y + 0.05, l.to.z + Math.cos(a) * 0.45, Math.sin(a) * 0.06, 0.04, Math.cos(a) * 0.06);
            }
        }
        if (step >= 1) {
            stepping = false;
            pause = shift;
            group = (group + 1) % turns;
            sink.speed -= 0.35 * Math.sqrt(size) * Math.min(1, way.length() + Math.abs(spin));
        }
    }

    private void body(double push) {
        if (pinned || legs.isEmpty()) return;
        double base = 0, low = 0, high = 0, middle = legs.stream().mapToDouble(l -> l.limb.foot.dot(fore)).average().orElse(0);
        Vector3d s = side.rotateY(yaw, new Vector3d());
        for (Leg l : legs) {
            boolean flying = l.raised || stepping && l.group == group;
            double under = l.raised ? pos.y - tall : flying ? Mth.lerp(step, l.from.y, l.to.y) : l.at.y;
            base += under / legs.size();
            double out = l.limb.foot.dot(fore) - middle;
            low += under * out;
            high += out * out;
        }
        double few = legs.size() == 2 ? 0.32 : 0.15;
        boolean busy = stepping || pause > -0.1 || legs.stream().anyMatch(l -> l.raised);
        // The weight goes over the feet that carry it, before the next leg lifts and while it is in the air.
        double to = 0;
        if (busy) {
            int next = stepping ? group : (group + legs.size()) % turns;
            double at = 0, m = 0;
            for (Leg l : legs) if (!l.raised && (l.group != next || !stepping && !(Math.abs(speed) + Math.abs(slide) + Math.abs(spin) > 0.05))) { at += l.at.sub(pos, new Vector3d()).dot(s); m++; }
            if (m > 0) to = at / m * few;
        }
        sway.to(to, 7, 0.75);
        lift.to(base + tall + height * size - pos.y, 7, 0.7);
        sink.to(stepping && legs.size() == 2 ? 0.05 * size * Math.sin(Math.PI * step) : 0, 9, 0.6);
        pitch.to(Mth.clamp(push * 0.05, -0.12, 0.12) + 0.025 * speed + (high > 0.5 && legs.size() > 2 ? -low / high * 0.6 : 0), 6, 0.6);
        roll.to(sway.at * 0.08 + (legs.size() == 2 && stepping ? 0.03 * Math.signum(to) : 0), 6, 0.6);
        double y = pos.y + lift.at;
        // A leg keeps its length: far from its foot, the hip comes down.
        for (Leg l : legs) if (!l.raised && !(stepping && l.group == group)) {
            Vector3d hip = l.limb.joint[0].rotateY(yaw, new Vector3d()), end = goal(l);
            double wide = Math.hypot(pos.x + sway.at * s.x + hip.x - end.x, pos.z + sway.at * s.z + hip.z - end.z), long0 = 0.985 * l.limb.length;
            y = Math.min(y, end.y - hip.y + Math.sqrt(Math.max(0.1, long0 * long0 - wide * wide)));
        }
        lift.at = 0;
        pos.y = y;
    }

    /** Where the leg's bending end goes so that its sole is at {@code l.at}. */
    private static Vector3d goal(Leg l) {
        Limb b = l.limb;
        return b.ankle() ? b.end().sub(b.foot, new Vector3d()).rotateY(l.yaw).add(l.at) : new Vector3d(l.at);
    }

    /** How a hand hangs from its shoulder when nobody holds it. */
    private Vector3d rest(Leg l) { return pos.add(l.limb.joint[0].rotateY(yaw, new Vector3d()), new Vector3d()).add(0, -0.998 * l.limb.length, 0); }

    private void arm(Leg l) {
        if (l.limb.holds && l.path == null) return;
        Vector3d shoulder = stands().transform(l.limb.joint[0], new Vector3d()).add(heart());
        if (l.path != null) {
            Vec3 to = l.path.apply(l.since);
            Vector3d goal = new Vector3d(to.x, to.y, to.z).rotateY(yaw).add(shoulder);
            l.swing.set(goal).sub(l.hand).mul(5);
            l.hand.fma(DT, l.swing);
            return;
        }
        // A pendulum as long as the arm.
        double k = 18 / l.limb.length;
        Vector3d down = shoulder.add(0, -0.998 * l.limb.length, 0, new Vector3d());
        l.swing.fma(DT * k, down.sub(l.hand, new Vector3d())).mul(0.965);
        l.hand.fma(DT, l.swing);
        l.hand.sub(shoulder);
        if (l.hand.length() > 0.998 * l.limb.length) l.hand.normalize(0.998 * l.limb.length);
        l.hand.add(shoulder);
    }

    private Quaterniond stands() {
        return new Quaterniond().rotateY(yaw).rotateAxis(-pitch.at, side.x, side.y, side.z).rotateAxis(roll.at, fore.x, fore.y, fore.z);
    }
    private Vector3d heart() {
        Vector3d s = side.rotateY(yaw, new Vector3d());
        return new Vector3d(pos).fma(sway.at, s).add(0, sink.at + air, 0);
    }

    private void pose() {
        Quaterniond body = stands();
        Vector3d heart = heart();
        hull.set(heart, body);
        for (Leg l : handy) {
            Limb b = l.limb;
            Vector3d hip = body.transform(b.joint[0], new Vector3d()).add(heart);
            if (l.twist != null) {
                l.eased = Math.min(1, l.eased + 0.08);
                if (l.turned != null) b.set((int) l.turned[0], 2, l.turned[1] * Mth.smoothstep(l.eased));
                b.set(l.twisted, 0, Math.toRadians(l.twist.applyAsDouble(l.since)) * Mth.smoothstep(l.eased));
            }
            else if (b.foot != null) b.reach(hip, body, goal(l).add(0, air, 0), new Quaterniond().rotateY(l.yaw));
            else if (!b.holds || l.path != null) b.reach(hip, body, l.hand, body);
            Quaterniond q = new Quaterniond(body);
            Vector3d p = hip;
            for (int i = 0; i < l.parts.size(); i++) {
                q.mul(b.turn[i]);
                l.parts.get(i).set(p, q);
                if (i + 1 < l.parts.size()) p = q.transform(b.joint[i + 1].sub(b.joint[i], new Vector3d())).add(p);
            }
        }
    }

    private void settle(PonderScene scene) {
        for (Section s : sections) {
            double t = 1.0 / settling;
            s.at.lerp(s.pivot, t);
            s.turn.slerp(new Quaterniond(), t);
        }
        if (--settling > 0) return;
        up = false;
        for (Section s : sections) { s.setVisible(false); scene.getBaseWorldSection().add(s.area); }
        scene.getBaseWorldSection().queueRedraw();
    }

    /** The top of the land around a sole. */
    private double ground(PonderScene scene, double x, double z, double from) {
        double best = 1;
        for (int i = 0; i < 5; i++) {
            double px = x + (i == 1 ? 0.3 : i == 2 ? -0.3 : 0), pz = z + (i == 3 ? 0.3 : i == 4 ? -0.3 : 0);
            for (int y = Mth.floor(from + 0.5 * size); y >= 1; y--) {
                BlockPos p = BlockPos.containing(px, y, pz);
                if (members.contains(p)) continue;
                BlockState state = scene.getLevel().getBlockState(p);
                if (state.isAir() || state.getCollisionShape(scene.getLevel(), p).isEmpty()) continue;
                best = Math.max(best, y + state.getCollisionShape(scene.getLevel(), p).max(Direction.Axis.Y));
                break;
            }
        }
        return best;
    }

    private static double flat(Vector3d a, Vector3d b) { return Math.hypot(a.x - b.x, a.z - b.z); }
    private static double near(double from, double to, double by) { return from + Math.clamp(to - from, -by, by); }

    private static final class Leg {
        Limb limb;
        final List<Section> parts = new ArrayList<>();
        final Vector3d at = new Vector3d(), from = new Vector3d(), to = new Vector3d(), hand = new Vector3d(), swing = new Vector3d();
        final List<double[]> bends = new ArrayList<>();
        DoubleFunction<Vec3> path;
        double[] turned;
        DoubleUnaryOperator twist;
        double yaw, was, since, eased;
        int twisted;
        int group;
        boolean raised;
    }

    private static final class Spring {
        double at, speed;
        void to(double goal, double stiff, double damp) {
            speed += (stiff * stiff * (goal - at) - 2 * damp * stiff * speed) * DT;
            at += speed * DT;
        }
    }

    /** One stiff part of the walker. Turned by quaternion, because Ponder's own three angles lock up in a quarter turn. */
    private static final class Section extends WorldSectionElementImpl {
        final Selection area;
        final Set<BlockPos> blocks;
        final Vector3d pivot, at, was;
        final Quaterniond turn = new Quaterniond(), before = new Quaterniond();

        Section(Selection area, Set<BlockPos> blocks, BlockPos pivot) {
            super(area);
            this.area = area;
            this.blocks = blocks;
            this.pivot = new Vector3d(pivot.getX() + 0.5, pivot.getY() + 0.5, pivot.getZ() + 0.5);
            at = new Vector3d(this.pivot);
            was = new Vector3d(at);
        }

        void still() { was.set(at); before.set(turn); }
        void set(Vector3d p, Quaterniond q) { at.set(p); turn.set(q); }

        Vec3 out(Vec3 p, float partial) {
            Vector3d v = before.slerp(turn, partial, new Quaterniond()).transform(new Vector3d(p.x, p.y, p.z).sub(pivot)).add(was.lerp(at, partial, new Vector3d()));
            return new Vec3(v.x, v.y, v.z);
        }
        private Vec3 in(Vec3 p) {
            Vector3d v = turn.conjugate(new Quaterniond()).transform(new Vector3d(p.x, p.y, p.z).sub(at)).add(pivot);
            return new Vec3(v.x, v.y, v.z);
        }

        @Override public void transformMS(PoseStack ms, float partial) {
            Vector3d p = was.lerp(at, partial, new Vector3d());
            ms.translate(p.x, p.y, p.z);
            ms.mulPose(new Quaternionf(before.slerp(turn, partial, new Quaterniond())));
            ms.translate(-pivot.x, -pivot.y, -pivot.z);
        }

        /** So that a block can still be pointed at, to see what it is, while it moves. */
        @Override public Pair<Vec3, BlockHitResult> rayTrace(PonderLevel world, Vec3 source, Vec3 target) {
            Pair<Vec3, BlockHitResult> hit = super.rayTrace(world, in(source), in(target));
            return hit == null ? null : Pair.of(out(hit.getFirst(), 1), hit.getSecond());
        }
    }

    /** The scene with everything but {@code blocks} taken away: the blueprint must not run on into the stage. */
    private record Only(PonderLevel level, Selection blocks) implements BlockGetter {
        @Override public BlockEntity getBlockEntity(BlockPos p) { return level.getBlockEntity(p); }
        @Override public BlockState getBlockState(BlockPos p) { return blocks.test(p) ? level.getBlockState(p) : Blocks.AIR.defaultBlockState(); }
        @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinY() { return level.getMinY(); }
    }
}
