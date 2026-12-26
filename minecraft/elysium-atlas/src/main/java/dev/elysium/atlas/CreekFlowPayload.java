package dev.elysium.atlas;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server to client: which way the creek water runs in one chunk. Sent only for chunks that have any. */
public record CreekFlowPayload(int chunkX, int chunkZ, byte[] headings) implements CustomPacketPayload {
    public static final Type<CreekFlowPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_atlas", "creek_flow"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CreekFlowPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeInt(p.chunkX);
                buf.writeInt(p.chunkZ);
                buf.writeByteArray(p.headings);
            },
            buf -> new CreekFlowPayload(buf.readInt(), buf.readInt(), buf.readByteArray(256)));

    @Override
    public Type<CreekFlowPayload> type() { return TYPE; }
}
