package dev.elysium.combat;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** Server to those who can see it: this player is vaulting over a spear planted here. */
public record VaultSeenPayload(int player, Vec3 plant) implements CustomPacketPayload {
    public static final Type<VaultSeenPayload> TYPE = new Type<>(ElysiumCombat.id("vault_seen"));
    public static final StreamCodec<RegistryFriendlyByteBuf, VaultSeenPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, VaultSeenPayload::player, Vec3.STREAM_CODEC, VaultSeenPayload::plant, VaultSeenPayload::new);

    @Override
    public Type<VaultSeenPayload> type() { return TYPE; }
}
