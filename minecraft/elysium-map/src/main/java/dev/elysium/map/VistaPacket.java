package dev.elysium.map;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One {@link Vista} of the overworld, packed. It replaces what the client had of that square. */
public record VistaPacket(int x, int z, byte[] packed) implements CustomPacketPayload {
	public static final Type<VistaPacket> ID = new Type<>(Identifier.fromNamespaceAndPath("elysium_map", "vista"));
	public static final StreamCodec<RegistryFriendlyByteBuf, VistaPacket> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, VistaPacket::x, ByteBufCodecs.VAR_INT, VistaPacket::z, ByteBufCodecs.byteArray(1 << 16), VistaPacket::packed, VistaPacket::new);

	@Override
	public Type<VistaPacket> type() {
		return ID;
	}
}
