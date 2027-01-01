package dev.elysium.pottery;

import dev.elysium.pottery.clay.Pot;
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
    private ItemContainerContents contents = ItemContainerContents.EMPTY;
    /** Off the middle of the block, in pixels, and turned this many degrees. */
    private float x, z, turn;

    public PotEntity(BlockPos pos, BlockState state) { super(ElysiumPottery.POT_ENTITY, pos, state); }

    public Pot pot() { return pot; }
    public ItemStack contents() { return contents.copyOne(); }
    public float x() { return x; }
    public float z() { return z; }
    public float turn() { return turn; }

    public void stand(float x, float z, float turn) { this.x = x; this.z = z; this.turn = turn; changed(); }

    private void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public ItemStack asItem() {
        ItemStack out = new ItemStack(ElysiumPottery.POT_ITEM);
        out.applyComponents(collectComponents());
        return out;
    }

    @Override protected void applyImplicitComponents(DataComponentGetter in) {
        super.applyImplicitComponents(in);
        pot = in.get(ElysiumPottery.POT);
        contents = in.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
    }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder out) {
        super.collectImplicitComponents(out);
        if (pot != null) out.set(ElysiumPottery.POT, pot);
        out.set(DataComponents.CONTAINER, contents);
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.storeNullable("pot", PotCodec.CODEC, pot);
        out.store("contents", ItemContainerContents.CODEC, contents);
        out.putFloat("x", x);
        out.putFloat("z", z);
        out.putFloat("turn", turn);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        pot = in.read("pot", PotCodec.CODEC).orElse(null);
        contents = in.read("contents", ItemContainerContents.CODEC).orElse(ItemContainerContents.EMPTY);
        x = in.getFloatOr("x", 0);
        z = in.getFloatOr("z", 0);
        turn = in.getFloatOr("turn", 0);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveCustomOnly(r); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
