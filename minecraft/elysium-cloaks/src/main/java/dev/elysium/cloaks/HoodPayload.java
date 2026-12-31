package dev.elysium.cloaks;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** A player asks for the hood of the cloak on their back to be up or down. */
public record HoodPayload(boolean up) implements CustomPacketPayload {
    public static final Type<HoodPayload> TYPE = new Type<>(ElysiumCloaks.id("hood"));
    private static final StreamCodec<RegistryFriendlyByteBuf, HoodPayload> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, HoodPayload::up, HoodPayload::new);

    @Override
    public Type<HoodPayload> type() { return TYPE; }

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(TYPE, CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TYPE, (want, context) -> {
            if (!context.player().isSpectator()) CloakItem.hood(context.player(), want.up);
        });
    }
}
