package dev.elysium.camp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Remembers a laid-out bag's dye, if it has any. */
public final class SleepingBagEntity extends BlockEntity {
    // Read by the threads that build the land's meshes.
    private volatile DyedItemColor dye;

    public SleepingBagEntity(BlockPos pos, BlockState state) { super(SleepingBag.ENTITY, pos, state); }

    public int color() {
        DyedItemColor now = dye;
        return 0xFF000000 | (now == null ? DyedItemColor.LEATHER_COLOR : now.rgb());
    }

    @Override protected void applyImplicitComponents(DataComponentGetter from) {
        super.applyImplicitComponents(from);
        dye = from.get(DataComponents.DYED_COLOR);
    }

    @Override protected void collectImplicitComponents(DataComponentMap.Builder into) {
        super.collectImplicitComponents(into);
        into.set(DataComponents.DYED_COLOR, dye);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.storeNullable("dye", DyedItemColor.CODEC, dye);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        dye = in.read("dye", DyedItemColor.CODEC).orElse(null);
        // The colour is part of the land's mesh, so a new one means building it again.
        if (level != null && level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveCustomOnly(registries); }

    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
