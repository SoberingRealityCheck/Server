package dev.elysium.walkers;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Holds a walker together: builds it, keeps its parts jointed, and takes it apart again. {@link Gait} does the walking. */
public final class ConnectorEntity extends BlockEntity implements BlockEntitySubLevelActor {
    private static final Quaterniond NONE = new Quaterniond();
    /** How far above its place a walker may be set down when the land is in the way. */
    private static final int HIGHEST = 12;
    /** Rapier's motors work on accelerations, so these fit a limb of any weight. */
    private static final double STIFF = 1800, DAMP = 85;

    private List<Limb.Built> built = List.of();
    private List<Limb> limbs;
    private GenericConstraintHandle[][] held;
    private Gait gait;
    /** Whether each limb was carried by its motors in the last step. */
    private boolean[] firm;

    public ConnectorEntity(BlockPos pos, BlockState state) { super(ElysiumWalkers.CONNECTOR_ENTITY, pos, state); }

    private static final Map<Level, Set<ConnectorEntity>> ALL = new java.util.WeakHashMap<>();
    /** What a remote knows this walker by; it stays the same however often it is put together. */
    private List<GenericConstraintHandle> passing;
    private UUID name = UUID.randomUUID();
    private double hull;

    public UUID name() { return name; }

    /** The standing walker that the block at {@code pos} is part of, or null. */
    static ConnectorEntity holding(Level level, BlockPos pos) {
        SubLevel at = Sable.HELPER.getContaining(level, pos);
        if (at != null) for (ConnectorEntity e : ALL.getOrDefault(level, Set.of()))
            if (e.walking() && !e.isRemoved() && (at == Sable.HELPER.getContaining(level, e.worldPosition) || e.built.stream().anyMatch(b -> b.parts().contains(at.getUniqueId())))) return e;
        return null;
    }

    /** The limb positioner's work. Returns what to tell the player. */
    public String position(BlockPos pos, double by) {
        SubLevel at = Sable.HELPER.getContaining(level, pos);
        if (limbs != null) for (Limb l : limbs) {
            int part = l.built.parts().indexOf(at.getUniqueId());
            if (part < 0) continue;
            setChanged();
            if (level.getBlockState(pos).getBlock() instanceof LegJointBlock) return l.nudge(part, by) ? "bent" : "bent_out";
            if (l.foot != null) return "legs_stand";
            l.holds = !l.holds;
            if (l.holds) l.settle();
            return l.holds ? "arm_holds" : "arm_swings";
        }
        return "no_limb";
    }

    @Override public void setLevel(Level level) {
        super.setLevel(level);
        if (!level.isClientSide()) ALL.computeIfAbsent(level, l -> java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>())).add(this);
    }

    public boolean walking() { return !built.isEmpty(); }
    public Gait gait() { return gait; }

    // ---- building and taking apart

    public Component putTogether(ServerLevel level) {
        if (Sable.HELPER.getContaining(level, worldPosition) != null) return Component.translatable("message.elysium_walkers.on_board");
        Blueprint plan;
        try { plan = new Blueprint(level, worldPosition); }
        catch (Blueprint.Wrong e) { return e.why; }

        List<Limb.Built> made = new ArrayList<>();
        for (List<Blueprint.Part> limb : plan.limbs)
            made.add(plan.measure(limb, worldPosition, () -> limb.stream().map(p -> assemble(level, p.joint(), p.blocks()).getUniqueId()).toList()));
        BlockPos was = worldPosition;
        ServerSubLevel body = assemble(level, was, plan.body);
        if (level.getBlockEntity(body.getPlot().getCenterBlock()) instanceof ConnectorEntity core) {
            core.built = List.copyOf(made);
            core.name = name;
            core.setChanged();
        }
        level.playSound(null, was, net.minecraft.sounds.SoundEvents.PISTON_EXTEND, net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 0.6F);
        return Component.translatable("message.elysium_walkers.standing", made.stream().filter(b -> !b.foot().isEmpty()).count());
    }

    private static ServerSubLevel assemble(ServerLevel level, BlockPos anchor, Set<BlockPos> blocks) {
        BoundingBox3i box = new BoundingBox3i(anchor, anchor);
        for (BlockPos p : blocks) box = new BoundingBox3i(Math.min(box.minX(), p.getX()), Math.min(box.minY(), p.getY()), Math.min(box.minZ(), p.getZ()),
                Math.max(box.maxX(), p.getX()), Math.max(box.maxY(), p.getY()), Math.max(box.maxZ(), p.getZ()));
        return SubLevelAssemblyHelper.assembleBlocks(level, anchor, blocks, box);
    }

    /** Sets every block back in the world, squared up with the grid, if there is room for all of them. */
    public Component takeApart(ServerLevel level) {
        if (!(Sable.HELPER.getContaining(level, worldPosition) instanceof ServerSubLevel body)) return Component.empty();
        Pose3d pose = body.logicalPose();
        Vector3d fore = pose.orientation().transform(new Vector3d(0, 0, 1));
        int quarter = Math.floorMod((int) Math.round(-Math.atan2(fore.x, fore.z) / (Math.PI / 2)), 4);
        Rotation rotation = Rotation.values()[quarter];
        Vector3d centre = pose.transformPosition(middle(worldPosition), new Vector3d());
        if (limbs != null) {
            double ground = 0;
            int feet = 0;
            for (Limb l : limbs) if (l.foot != null) { ground += l.at.y - l.foot.y; feet++; }
            if (feet > 0) centre.y = ground / feet;
        }
        BlockPos goal = BlockPos.containing(centre.x, centre.y + 0.01, centre.z);

        Map<ServerSubLevel, BlockPos> places = new LinkedHashMap<>();
        places.put(body, goal);
        for (Limb.Built limb : built) for (int i = 0; i < limb.parts().size(); i++) {
            if (!(part(level, limb.parts().get(i)) instanceof ServerSubLevel part)) continue;
            places.put(part, goal.offset(BlockPos.containing(limb.joints().get(i).add(0.5, 0.5, 0.5)).rotate(rotation)));
        }
        Map<ServerSubLevel, List<BlockPos>> blocks = new LinkedHashMap<>();
        places.keySet().forEach(s -> blocks.put(s, blocks(level, s)));
        for (int up = 0; up <= HIGHEST; up++) {
            int rise = up;
            BlockPos blocked = null;
            for (var e : places.entrySet()) {
                var move = move(level, e.getKey(), e.getValue().above(rise), rotation);
                for (BlockPos p : blocks.get(e.getKey())) {
                    BlockState there = level.getBlockState(move.apply(p));
                    // Asked this way because the 1:1 world has no build limit, whatever its level says.
                    if (there.is(Blocks.VOID_AIR) || !there.canBeReplaced()) blocked = move.apply(p);
                }
            }
            if (blocked != null) {
                if (up == HIGHEST) return Component.translatable("message.elysium_walkers.no_room", Blueprint.at(blocked));
                continue;
            }
            letGo();
            built = List.of();
            limbs = null;
            level.playSound(null, goal, net.minecraft.sounds.SoundEvents.PISTON_CONTRACT, net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 0.6F);
            places.forEach((s, to) -> {
                ((ServerLevelPlot) s.getPlot()).kickAllEntities();
                SubLevelAssemblyHelper.moveBlocks(level, move(level, s, to.above(rise), rotation), blocks.get(s));
            });
            return Component.translatable("message.elysium_walkers.parked");
        }
        return Component.empty();
    }

    private static SubLevelAssemblyHelper.AssemblyTransform move(ServerLevel level, ServerSubLevel part, BlockPos to, Rotation r) {
        return new SubLevelAssemblyHelper.AssemblyTransform(part.getPlot().getCenterBlock(), to, r == Rotation.NONE ? 0 : 4 - r.ordinal(), r, level);
    }

    private static List<BlockPos> blocks(ServerLevel level, ServerSubLevel part) {
        List<BlockPos> all = new ArrayList<>();
        for (PlotChunkHolder chunk : part.getPlot().getLoadedChunks()) {
            BoundingBox3ic box = chunk.getBoundingBox();
            if (box == null || box == BoundingBox3i.EMPTY) continue;
            int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
            for (BlockPos p : BlockPos.betweenClosed(box.minX() + x0, box.minY(), box.minZ() + z0, box.maxX() + x0, box.maxY(), box.maxZ() + z0))
                if (!level.getBlockState(p).isAir()) all.add(p.immutable());
        }
        return all;
    }

    // ---- keeping it together

    static Vector3d middle(BlockPos p) { return new Vector3d(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5); }
    private static SubLevel part(ServerLevel level, UUID id) { return SubLevelContainer.getContainer(level).getSubLevel(id); }

    @Override public Iterable<SubLevel> sable$getConnectionDependencies() {
        if (built.isEmpty() || !(level instanceof ServerLevel server)) return null;
        List<SubLevel> all = new ArrayList<>();
        for (Limb.Built b : built) for (UUID id : b.parts()) if (part(server, id) instanceof SubLevel s) all.add(s);
        return all;
    }

    @Override public void sable$physicsTick(ServerSubLevel body, RigidBodyHandle handle, double dt) {
        if (built.isEmpty() || !(level instanceof ServerLevel server)) return;
        if (limbs == null) {
            Direction front = getBlockState().getValue(ConnectorBlock.FACING);
            Vector3d fore = new Vector3d(front.getStepX(), 0, front.getStepZ());
            limbs = built.stream().map(b -> new Limb(b, fore)).toList();
            held = new GenericConstraintHandle[limbs.size()][];
            for (int i = 0; i < held.length; i++) held[i] = new GenericConstraintHandle[limbs.get(i).joint.length];
            gait = new Gait(server, worldPosition, fore, limbs, name, hull);
            firm = new boolean[limbs.size()];
            // After a restart the walker may be in mid-stride: begin with every foot where it is.
            for (Limb limb : limbs) {
                int last = limb.joint.length - 1;
                if (limb.foot != null && part(server, limb.built.parts().get(last)) instanceof ServerSubLevel end)
                    gait.begin(body.logicalPose(), limb, end.logicalPose().transformPosition(middle(end.getPlot().getCenterBlock()).add(limb.foot).sub(limb.joint[last]), new Vector3d()));
            }
        }
        double mass = body.getMassTracker().getMass(), lift = ((Felt) body).elysium_walkers$lift();
        boolean whole = true;
        for (int i = 0; i < held.length; i++) {
            ServerSubLevel before = body;
            Vector3d origin = new Vector3d();
            for (int j = 0; j < held[i].length; j++) {
                Limb limb = limbs.get(i);
                if (!(part(server, limb.built.parts().get(j)) instanceof ServerSubLevel part) || part.isRemoved() || part.getMassTracker().isInvalid()) { whole &= limb.foot == null; break; }
                mass += part.getMassTracker().getMass();
                lift += ((Felt) part).elysium_walkers$lift();
                // The same point, as each of the two parts has it.
                Vector3d here = middle(before.getPlot().getCenterBlock()).add(limb.joint[j]).sub(origin);
                if (held[i][j] == null || !held[i][j].isValid()) {
                    held[i][j] = SubLevelContainer.getContainer(server).physicsSystem().getPipeline().addConstraint(before, part,
                            new GenericConstraintConfiguration(here, middle(part.getPlot().getCenterBlock()), NONE, NONE, EnumSet.of(ConstraintJointAxis.LINEAR_X, ConstraintJointAxis.LINEAR_Y, ConstraintJointAxis.LINEAR_Z)));
                    if (held[i][j] == null) return;
                    held[i][j].setContactsEnabled(false);
                    motors(held[i][j], limb.firm());
                } else if (limb.firm() != firm[i]) motors(held[i][j], limb.firm());
                if (limb.firm()) held[i][j].setFrame1(here, limb.turn[j]);
                before = part;
                origin.set(limb.joint[j]);
            }
        }
        for (int i = 0; i < firm.length; i++) firm[i] = limbs.get(i).firm();
        if (whole) pass(server, body);
        gait.step(body, handle, mass, lift, DimensionPhysicsData.getGravity(server), dt, whole);
    }

    /** Legs side by side swing past each other: one that caught on its neighbour would throw the walker off its feet. Joints that hold nothing, only there to say so. */
    private void pass(ServerLevel server, ServerSubLevel hull) {
        if (passing != null && passing.stream().allMatch(GenericConstraintHandle::isValid)) return;
        if (passing != null) passing.forEach(h -> { if (h.isValid()) h.remove(); });
        passing = new ArrayList<>();
        List<Limb> legs = limbs.stream().filter(l -> l.foot != null).toList();
        // Nor may a knee wedge itself under the hull.
        for (Limb a : legs) for (int j = 1; j < a.built.parts().size(); j++) if (part(server, a.built.parts().get(j)) instanceof ServerSubLevel shin) apart(server, hull, shin);
        for (Limb a : legs) for (Limb b : legs) {
            if (legs.indexOf(a) >= legs.indexOf(b) || a.foot.distance(b.foot) > 0.9 * (a.length + b.length)) continue;
            for (UUID x : a.built.parts()) for (UUID y : b.built.parts()) if (part(server, x) instanceof ServerSubLevel one && part(server, y) instanceof ServerSubLevel two) {
                apart(server, one, two);
            }
        }
    }

    private void apart(ServerLevel server, ServerSubLevel one, ServerSubLevel two) {
        GenericConstraintHandle h = SubLevelContainer.getContainer(server).physicsSystem().getPipeline().addConstraint(one, two,
                new GenericConstraintConfiguration(middle(one.getPlot().getCenterBlock()), middle(two.getPlot().getCenterBlock()), NONE, NONE));
        if (h != null) { h.setContactsEnabled(false); passing.add(h); }
    }

    /** A limb that works is carried by its motors; an arm that hangs only has some friction. */
    private static void motors(GenericConstraintHandle joint, boolean firm) {
        for (ConstraintJointAxis axis : ConstraintJointAxis.ANGULAR) joint.setMotor(axis, 0, firm ? STIFF : 4, firm ? DAMP : 3, false, 0);
    }

    @Override public void sable$tick(ServerSubLevel body) {
        if (gait != null && gait.look(body)) setChanged();
    }

    private void letGo() {
        if (held != null) for (GenericConstraintHandle[] limb : held) for (GenericConstraintHandle h : limb) if (h != null && h.isValid()) h.remove();
        held = null;
        if (passing != null) passing.forEach(h -> { if (h.isValid()) h.remove(); });
        passing = null;
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel) letGo();
        limbs = null;
        super.setRemoved();
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.store("name", net.minecraft.core.UUIDUtil.CODEC, name);
        if (built.isEmpty()) return;
        out.store("limbs", Limb.Built.CODEC.listOf(), limbs == null ? built : limbs.stream().map(Limb::saved).toList());
        out.putDouble("hull", gait == null ? hull : gait.hull());
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        in.read("name", net.minecraft.core.UUIDUtil.CODEC).ifPresent(n -> name = n);
        hull = in.getDoubleOr("hull", 0);
        built = in.read("limbs", Limb.Built.CODEC.listOf()).orElse(List.of());
        limbs = null;
    }
}
