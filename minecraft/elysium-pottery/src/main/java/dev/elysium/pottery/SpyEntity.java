package dev.elysium.pottery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;

/** How hot and how smoky it is behind the hole. The fire tells it, and it is not kept. */
public final class SpyEntity extends BlockEntity {
    public float heat, smoke;
    /** On the client, as last drawn. */
    public float shown;
    public SpyEntity(BlockPos pos, BlockState state) { super(ElysiumPottery.SPY_ENTITY, pos, state); }

    void see(float heat, float smoke) {
        if (Math.abs(heat - this.heat) < .02f && Math.abs(smoke - this.smoke) < .05f && (heat > 0 || this.heat == 0)) return;
        this.heat = heat; this.smoke = smoke;
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }
    @Override protected void loadAdditional(ValueInput in) { super.loadAdditional(in); heat = in.getFloatOr("heat", 0); smoke = in.getFloatOr("smoke", 0); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = saveCustomOnly(r); t.putFloat("heat", heat); t.putFloat("smoke", smoke); return t; }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
