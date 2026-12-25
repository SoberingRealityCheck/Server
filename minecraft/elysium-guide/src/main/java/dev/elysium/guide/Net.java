package dev.elysium.guide;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server to client messages. Discoveries themselves travel with the synced Progress. */
public final class Net {
    /** What the spyglass is resting on: ticks held of need. ticks 0 means nothing. */
    public record Focus(String label, int ticks, int need) implements CustomPacketPayload {
        public static final Type<Focus> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_guide", "focus"));
        public static final StreamCodec<FriendlyByteBuf, Focus> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeUtf(p.label); b.writeVarInt(p.ticks); b.writeVarInt(p.need); },
                b -> new Focus(b.readUtf(), b.readVarInt(), b.readVarInt()));
        public Type<Focus> type() { return TYPE; }
    }

    /** The spyglass has held long enough on a species: take its photograph. isNew is false for a retake. */
    public record Captured(String species, boolean isNew, float distance, float extent) implements CustomPacketPayload {
        public static final Type<Captured> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_guide", "captured"));
        public static final StreamCodec<FriendlyByteBuf, Captured> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeUtf(p.species); b.writeBoolean(p.isNew); b.writeFloat(p.distance); b.writeFloat(p.extent); },
                b -> new Captured(b.readUtf(), b.readBoolean(), b.readFloat(), b.readFloat()));
        public Type<Captured> type() { return TYPE; }
    }

    /** The ecoregion the player is standing in (0: none, such as at sea or underground dimensions). */
    public record Here(int eco) implements CustomPacketPayload {
        public static final Type<Here> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_guide", "here"));
        public static final StreamCodec<FriendlyByteBuf, Here> CODEC = CustomPacketPayload.codec(
                (p, b) -> b.writeVarInt(p.eco), b -> new Here(b.readVarInt()));
        public Type<Here> type() { return TYPE; }
    }

    private Net() {}
}
