package dev.elysium.combat;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to those who can see it: this player's next swing is a sweep. */
public record SweepSeenPayload(int player) implements CustomPacketPayload {
    public static final Type<SweepSeenPayload> TYPE = new Type<>(ElysiumCombat.id("sweep_seen"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SweepSeenPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, SweepSeenPayload::player, SweepSeenPayload::new);

    @Override
    public Type<SweepSeenPayload> type() { return TYPE; }
}
