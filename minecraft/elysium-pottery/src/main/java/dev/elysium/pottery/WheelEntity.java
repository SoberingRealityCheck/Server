package dev.elysium.pottery;

import dev.elysium.pottery.clay.Clay;
import dev.elysium.pottery.clay.Form;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.clay.Throwing;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** The clay on a wheel. */
public final class WheelEntity extends BlockEntity implements net.minecraft.world.Clearable {
    static final int MOST = 5;
    private int balls;
    private Pot pot;
    private Vessel vessel = Vessel.CUP;
    /** When it was last worked: it goes on turning for a while. */
    private long worked = -1000;
    /** On the client, what the player's own hands are doing, ahead of the server. */
    public Pot hands;
    /** On the client: how fast the player's foot wants it, in turns a second; how far round it is, and how fast it goes, in degrees. */
    public float foot;
    public float angle, speed;
    public long drawn;

    public WheelEntity(BlockPos pos, BlockState state) { super(ElysiumPottery.WHEEL_ENTITY, pos, state); }

    public int balls() { return balls; }
    public Pot pot() { return pot; }
    public Vessel vessel() { return vessel; }
    public boolean turning() { return level != null && level.getGameTime() - worked < 25; }

    /** What can be kneaded into plain clay, and the clay it makes. */
    private static final Map<Item, Clay> BODIES = Map.of(Items.RED_SAND, Clay.RED, Items.MUD, Clay.DARK, Items.BONE_MEAL, Clay.WHITE, Items.GRAVEL, Clay.SPECKLED);
    boolean wedge(ItemStack s, boolean look) {
        Clay c = BODIES.get(s.getItem());
        if (c == null || pot == null || pot.clay() == c) return false;
        if (!look) { pot = pot.with(c); changed(); }
        return true;
    }

    void add() {
        balls++;
        long seed = pot == null ? level.getRandom().nextLong() : pot.seed();
        pot = new Pot(Throwing.lump(balls, seed).form(List.of()), pot == null ? Clay.BUFF : pot.clay(), seed, new int[0], List.of(), null);
        changed();
    }

    void shape(ServerPlayer player, ThrowPayload p) {
        Form form = pot == null ? null : PotCodec.read(p.form());
        if (form == null) return;
        pot = pot.with(form);
        vessel = p.vessel();
        worked = level.getGameTime();
        if (p.lift()) {
            ItemStack made = new ItemStack(ElysiumPottery.POT_ITEM);
            made.set(ElysiumPottery.POT, pot);
            made.set(ElysiumPottery.VESSEL, form.hollow() ? vessel : Vessel.ORNAMENT);
            pot = null;
            balls = 0;
            level.playSound(null, worldPosition, SoundEvents.MUD_BREAK, SoundSource.BLOCKS, .8f, 1.2f);
            if (!player.getInventory().add(made)) player.drop(made, false);
        }
        changed();
    }

    private void changed() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Before its block goes elsewhere: the clay has gone along. */
    @Override public void clearContent() { balls = 0; pot = null; }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (balls > 0 && level != null) Block.popResource(level, pos, new ItemStack(Items.CLAY_BALL, balls));
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("balls", balls);
        out.putLong("worked", worked);
        out.store("vessel", Vessel.CODEC, vessel);
        out.storeNullable("pot", PotCodec.CODEC, pot);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        balls = in.getIntOr("balls", 0);
        worked = in.getLongOr("worked", -1000);
        pot = in.read("pot", PotCodec.CODEC).orElse(null);
        vessel = in.read("vessel", Vessel.CODEC).orElse(Vessel.CUP);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveCustomOnly(r); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
