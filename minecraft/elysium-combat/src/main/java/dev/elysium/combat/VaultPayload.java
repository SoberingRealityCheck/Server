package dev.elysium.combat;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** Client to server: I planted my spear here and am going over it. */
public record VaultPayload(Vec3 plant) implements CustomPacketPayload {
    public static final Type<VaultPayload> TYPE = new Type<>(ElysiumCombat.id("vault"));
    public static final StreamCodec<RegistryFriendlyByteBuf, VaultPayload> CODEC =
            StreamCodec.composite(Vec3.STREAM_CODEC, VaultPayload::plant, VaultPayload::new);

    @Override
    public Type<VaultPayload> type() { return TYPE; }
}
