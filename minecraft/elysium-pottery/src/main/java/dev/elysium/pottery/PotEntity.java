package dev.elysium.pottery;

import dev.elysium.pottery.clay.Firing;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.clay.Shape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** A pot standing somewhere: what it is, what is in it, and just where and how it was set down. */
public final class PotEntity extends BlockEntity {
    private Pot pot;
    private Vessel vessel = Vessel.ORNAMENT;
    private ItemContainerContents contents = ItemContainerContents.EMPTY;
    /** Off the middle of the block, in pixels, and turned this many degrees. */
    private float x, z, turn;

    /** How red hot it is, 0 to 1, while a kiln burns. Not kept. */
    private float glow;
    /** On the client: what the player's own brush has done, ahead of the server; and the glow as last drawn. */
    public Pot hands;
    public float shown;

    public PotEntity(BlockPos pos, BlockState state) { super(ElysiumPottery.POT_ENTITY, pos, state); }

    public Pot pot() { return pot; }
    public float glow() { return glow; }
    void glow(float g) { if (Math.abs(g - glow) > .04f || g == 0 && glow != 0) { glow = g; changed(); } }
    void change(Pot p) { pot = p; changed(); }
    void fired(Firing f) { glow = 0; change(pot.with(f)); }
    /** Paint goes on before the glaze is fired over it. */
    public boolean paintable() { return pot != null && (pot.firing() == null || pot.coats().isEmpty()); }
    /** On the client: what the server is about to say, so that the old look doesn't flash by. */
    public void expect(Pot p) { pot = p; }
    void paint(int[] paint) {
        if (!paintable() || paint.length != 0 && paint.length != new Shape(pot, 2).painted) return;
        change(pot.painted(paint));
    }
    public ItemStack contents() { return Vessel.in(contents); }
    public float x() { return x; }
    public float z() { return z; }
    public float turn() { return turn; }

    public void stand(float x, float z, float turn) { this.x = x; this.z = z; this.turn = turn; changed(); }

    private void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Does something to it as if it were in the hand, and keeps what came of it. */
    void with(java.util.function.Consumer<ItemStack> change) {
        ItemStack s = asItem();
        change.accept(s);
        contents = s.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        changed();
    }

    public ItemStack asItem() {
        ItemStack out = new ItemStack(ElysiumPottery.POT_ITEM);
        out.applyComponents(collectComponents());
        return out;
    }

    @Override protected void applyImplicitComponents(DataComponentGetter in) {
        super.applyImplicitComponents(in);
        pot = in.get(ElysiumPottery.POT);
        vessel = in.getOrDefault(ElysiumPottery.VESSEL, Vessel.ORNAMENT);
        contents = in.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
    }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder out) {
        super.collectImplicitComponents(out);
        if (pot != null) out.set(ElysiumPottery.POT, pot);
        out.set(ElysiumPottery.VESSEL, vessel);
        out.set(DataComponents.CONTAINER, contents);
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.storeNullable("pot", PotCodec.CODEC, pot);
        out.store("contents", ItemContainerContents.CODEC, contents);
        out.store("vessel", Vessel.CODEC, vessel);
        out.putFloat("off_x", x);                                        // not x and z: the game writes the block's own place under those
        out.putFloat("off_z", z);
        out.putFloat("turn", turn);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        pot = in.read("pot", PotCodec.CODEC).orElse(null);
        contents = in.read("contents", ItemContainerContents.CODEC).orElse(ItemContainerContents.EMPTY);
        vessel = in.read("vessel", Vessel.CODEC).orElse(Vessel.ORNAMENT);
        x = Math.clamp(in.getFloatOr("off_x", 0), -8, 8);
        z = Math.clamp(in.getFloatOr("off_z", 0), -8, 8);
        turn = in.getFloatOr("turn", 0);
        glow = in.getFloatOr("glow", 0);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = saveCustomOnly(r); t.putFloat("glow", glow); return t; }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
