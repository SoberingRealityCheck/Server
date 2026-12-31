package dev.elysium.walkers;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** What a wire mount or amethyst link knows. Ends find each other by name, not by place: a place changes when a walker is put together. */
public final class LinkEntity extends BlockEntity {
    private static final Map<Level, Map<UUID, LinkEntity>> ALL = new WeakHashMap<>();
    /** How far a cord hangs, in blocks, for each setting. */
    private static final double[] SAG = {0.05, 0.3, 0.7, 1.3};

    private UUID name = UUID.randomUUID(), source;
    private DyeColor color = DyeColor.BLACK;
    private int power, slack = 1;

    public LinkEntity(BlockPos pos, BlockState state) { super(ElysiumWalkers.LINK_ENTITY, pos, state); }

    public static Collection<LinkEntity> all(Level level) { synchronized (ALL) { return List.copyOf(ALL.getOrDefault(level, Map.of()).values()); } }
    public static LinkEntity find(Level level, UUID name) { synchronized (ALL) { return name == null ? null : ALL.getOrDefault(level, Map.of()).get(name); } }

    public UUID name() { return name; }
    public boolean joined() { return source != null; }
    public LinkEntity source() { return find(level, source); }
    public DyeColor color() { return color; }
    public double sag() { return SAG[slack]; }
    /** Strength given out: only the far end of a line gives, so a line can't feed itself. */
    public int gives() { return source == null ? 0 : power; }
    /** Where a cord is tied on. */
    public Vec3 knot() { return Vec3.atCenterOf(worldPosition).relative(getBlockState().getValue(LinkBlock.FACING), -0.1); }

    public void join(LinkEntity from) {
        source = from == null ? null : from.name;
        if (from != null && name.equals(from.source)) { from.source = null; from.tell(); }
        tell();
    }
    public boolean paint(DyeColor dye) {
        if (color == dye) return false;
        color = dye;
        tell();
        return true;
    }
    int loosen() {
        slack = (slack + 1) % SAG.length;
        tell();
        return slack + 1;
    }

    private void tell() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    void tick() {
        LinkEntity from = source();
        int now = source == null ? level.getBestNeighborSignal(worldPosition) : from == null ? 0 : from.power;
        if (now == power) return;
        power = now;
        setChanged();
        BlockState state = getBlockState();
        if (state.getValue(LinkBlock.POWERED) != now > 0) level.setBlock(worldPosition, state = state.setValue(LinkBlock.POWERED, now > 0), Block.UPDATE_CLIENTS);
        level.updateNeighborsAt(worldPosition, state.getBlock());
        level.updateNeighborsAt(worldPosition.relative(state.getValue(LinkBlock.FACING).getOpposite()), state.getBlock());
    }

    private void enlist() { if (level != null) synchronized (ALL) { ALL.computeIfAbsent(level, l -> new HashMap<>()).put(name, this); } }
    private void leave() { if (level != null) synchronized (ALL) { ALL.getOrDefault(level, new HashMap<>()).remove(name, this); } }

    @Override public void setLevel(Level level) { super.setLevel(level); enlist(); }
    @Override public void setRemoved() { super.setRemoved(); leave(); }
    @Override public void clearRemoved() { super.clearRemoved(); enlist(); }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.store("name", UUIDUtil.CODEC, name);
        out.storeNullable("source", UUIDUtil.CODEC, source);
        out.store("color", DyeColor.CODEC, color);
        out.putInt("power", power);
        out.putInt("slack", slack);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        leave();
        Optional<UUID> known = in.read("name", UUIDUtil.CODEC);
        if (known.isPresent()) name = known.get();
        source = in.read("source", UUIDUtil.CODEC).orElse(null);
        color = in.read("color", DyeColor.CODEC).orElse(DyeColor.BLACK);
        power = in.getIntOr("power", 0);
        slack = Math.floorMod(in.getIntOr("slack", 1), SAG.length);
        if (!isRemoved()) enlist();
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveCustomOnly(r); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
