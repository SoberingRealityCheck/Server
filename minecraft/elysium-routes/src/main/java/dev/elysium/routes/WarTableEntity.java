package dev.elysium.routes;

import dev.elysium.routes.Navigator.Mech;
import dev.ryanhcode.sable.Sable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/** Tables side by side are one table; the one furthest north and then west keeps what is on it. */
public final class WarTableEntity extends BlockEntity {
    /** How far a table on the ground hears of mechs, and how many blocks may join. */
    private static final int HEARS = 128, LARGEST = 64;

    /** Mechs it has given orders to: it goes on showing them however far they walk. */
    private final Set<UUID> sent = new LinkedHashSet<>();
    private List<Piece> pieces = List.of();
    /** For the renderer. */
    public Object drawn;

    public WarTableEntity(BlockPos pos, BlockState state) { super(ElysiumRoutes.TABLE_ENTITY, pos, state); }

    /** A table for airships, with the land standing up from it. */
    public boolean sky() { return getBlockState().is(ElysiumRoutes.SKY_TABLE); }

    public List<Piece> pieces() { return pieces; }

    /** Every block of the table {@code pos} is part of. */
    public static Set<BlockPos> whole(Level level, BlockPos pos) {
        Set<BlockPos> all = new HashSet<>();
        Block kind = level.getBlockState(pos).getBlock();
        if (!(kind instanceof WarTableBlock)) return all;
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(pos));
        while (!next.isEmpty() && all.size() < LARGEST) {
            BlockPos p = next.poll();
            if (!level.getBlockState(p).is(kind) || !all.add(p)) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) next.add(p.relative(d));
        }
        return all;
    }

    public static WarTableEntity head(Level level, BlockPos pos) {
        BlockPos best = pos;
        for (BlockPos p : whole(level, pos)) if (p.getZ() < best.getZ() || p.getZ() == best.getZ() && p.getX() < best.getX()) best = p;
        return level.getBlockEntity(best) instanceof WarTableEntity e ? e : null;
    }

    /** Where it stands in the world, also when it is aboard something. */
    public static Vec3 place(Level level, BlockPos pos) { return Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(pos)); }

    void tick() {
        if (level.getGameTime() % 20 != 7 || !(level instanceof ServerLevel server) || head(level, worldPosition) != this) return;
        gather(server);
    }

    public void gather(ServerLevel server) {
        Navigator nav = Navigator.of(server);
        Orders orders = Orders.of(server);
        Vec3 here = place(level, worldPosition);
        Object aboard = Sable.HELPER.getContaining(level, worldPosition);
        List<Piece> now = new ArrayList<>();
        if (sky()) for (var e : nav.ships().entrySet()) {
            Ship m = e.getValue();
            if (!m.there()) continue;
            Vector3d at = m.at();
            if (aboard == m.body) now.add(0, piece(e.getKey(), m, at, orders));
            else if (aboard == null && Math.hypot(here.x - at.x, here.z - at.z) < HEARS || sent.contains(e.getKey())) now.add(piece(e.getKey(), m, at, orders));
        } else for (var e : nav.mechs().entrySet()) {
            Mech m = e.getValue();
            if (!m.there()) continue;
            Vector3d at = m.at();
            if (aboard == m.body()) now.add(0, piece(e.getKey(), m, at, orders, nav));
            else if (aboard == null && here.distanceToSqr(at.x, at.y, at.z) < HEARS * HEARS || sent.contains(e.getKey())) now.add(piece(e.getKey(), m, at, orders, nav));
        }
        // Those nobody has loaded, where they were last seen.
        for (UUID id : sent) {
            March m = orders.all.get(id);
            if (m != null && now.stream().noneMatch(p -> p.id().equals(id))) now.add(new Piece(id, "", sky() ? Piece.SHIP : 0, m.x, m.y, m.z, 0, m.route, m.next, March.State.WAITING.ordinal(), List.of()));
        }
        if (now.equals(pieces)) return;
        pieces = now;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    private static Piece piece(UUID id, Mech m, Vector3d at, Orders orders, Navigator nav) {
        March march = orders.all.get(id);
        Vector3d f = m.fore();
        String name = m.body().getName();
        return new Piece(id, name == null ? "" : name, m.core().gait().legs(), (int) Math.floor(at.x), (int) Math.floor(at.y), (int) Math.floor(at.z), turned(f),
                march == null ? Route.NONE : march.route, march == null ? 0 : march.next, march == null ? 0 : march.state.ordinal(), march == null ? List.of() : nav.way(id));
    }

    private static Piece piece(UUID id, Ship m, Vector3d at, Orders orders) {
        March march = orders.all.get(id);
        String name = m.body.getName();
        return new Piece(id, name == null ? "" : name, Piece.SHIP, (int) Math.floor(at.x), (int) Math.floor(at.y), (int) Math.floor(at.z), turned(m.fore()),
                march == null ? Route.NONE : march.route, march == null ? 0 : march.next, march == null ? 0 : march.state.ordinal(), List.of());
    }
    private static int turned(Vector3d f) { return (int) Math.round(Math.toDegrees(Math.atan2(-f.x, f.z)) / 15) * 15; }

    /** Goes on showing a mech wherever it walks. */
    public void follow(UUID mech) { if (sent.add(mech)) setChanged(); }

    /** Somebody at the table drew, or said go or stop. */
    public void order(ServerLevel server, OrderPayload o) {
        Piece piece = pieces.stream().filter(p -> p.id().equals(o.mech())).findFirst().orElse(null);
        if (piece == null) return;
        Orders orders = Orders.of(server);
        March march = orders.all.computeIfAbsent(o.mech(), k -> new March(Route.NONE, 0, false, false, piece.x(), worldPosition.getY(), piece.z(), Double.NaN));
        march.redraw(o.route());
        if (o.go() && !march.route.stops().isEmpty()) {
            if (march.arrived) march.next = 0;
            march.arrived = false;
            march.going = true;
            Ship ship = Navigator.of(server).ships().get(o.mech());
            if (ship != null && Double.isNaN(march.high)) march.high = ship.at().y;
        }
        if (!o.go()) march.going = false;
        march.state = march.going ? March.State.SEARCHING : March.State.HALTED;
        orders.setDirty();
        follow(o.mech());
        gather(server);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.store("sent", UUIDUtil.CODEC.listOf(), List.copyOf(sent));
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        in.read("sent", UUIDUtil.CODEC.listOf()).ifPresent(s -> { sent.clear(); sent.addAll(s); });
        in.read("pieces", Piece.CODEC.listOf()).ifPresent(p -> pieces = p);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.store("pieces", Piece.CODEC.listOf(), pieces);
        return tag;
    }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
