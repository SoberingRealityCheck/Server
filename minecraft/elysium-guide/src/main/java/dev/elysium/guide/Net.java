package dev.elysium.guide;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Server to client messages. Discoveries themselves travel with the synced Progress. */
public final class Net {
    /**
     * What the spyglass is resting on: ticks held of need. An empty species means nothing. known says the name may be
     * shown. entity (-1 for a plant), point and size place the marker on screen.
     */
    public record Focus(String species, boolean animal, boolean known, int ticks, int need, int entity, Vec3 point, float size)
            implements CustomPacketPayload {
        public static final Focus NONE = new Focus("", false, false, 0, 1, -1, Vec3.ZERO, 0);
        public static final Type<Focus> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_guide", "focus"));
        public static final StreamCodec<FriendlyByteBuf, Focus> CODEC = CustomPacketPayload.codec(
                (p, b) -> {
                    b.writeUtf(p.species); b.writeBoolean(p.animal); b.writeBoolean(p.known); b.writeVarInt(p.ticks);
                    b.writeVarInt(p.need); b.writeVarInt(p.entity); Vec3.STREAM_CODEC.encode(b, p.point); b.writeFloat(p.size);
                },
                b -> new Focus(b.readUtf(), b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                        Vec3.STREAM_CODEC.decode(b), b.readFloat()));
        public Type<Focus> type() { return TYPE; }
    }

    /**
     * The spyglass has held long enough on a species: take its photograph. isNew is false for a retake.
     * earned holds the parts of its study just learned.
     */
    public record Captured(String species, boolean isNew, int earned, float distance, float extent, int entity, Vec3 point)
            implements CustomPacketPayload {
        public static final Type<Captured> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_guide", "captured"));
        public static final StreamCodec<FriendlyByteBuf, Captured> CODEC = CustomPacketPayload.codec(
                (p, b) -> {
                    b.writeUtf(p.species); b.writeBoolean(p.isNew); b.writeVarInt(p.earned); b.writeFloat(p.distance); b.writeFloat(p.extent);
                    b.writeVarInt(p.entity); Vec3.STREAM_CODEC.encode(b, p.point);
                },
                b -> new Captured(b.readUtf(), b.readBoolean(), b.readVarInt(), b.readFloat(), b.readFloat(), b.readVarInt(), Vec3.STREAM_CODEC.decode(b)));
        public Type<Captured> type() { return TYPE; }
    }

    /** The ecoregion the player is standing in (0: none, such as at sea or underground dimensions). */
    public record Here(int eco) implements CustomPacketPayload {
        public static final Type<Here> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_guide", "here"));
        public static final StreamCodec<FriendlyByteBuf, Here> CODEC = CustomPacketPayload.codec(
                (p, b) -> b.writeVarInt(p.eco), b -> new Here(b.readVarInt()));
        public Type<Here> type() { return TYPE; }
    }

    /** The player has come to a place for the first time: show its name. See {@link Regions#name}. */
    public record Welcome(Identifier place) implements CustomPacketPayload {
        public static final Type<Welcome> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_guide", "welcome"));
        public static final StreamCodec<FriendlyByteBuf, Welcome> CODEC = CustomPacketPayload.codec(
                (p, b) -> b.writeIdentifier(p.place), b -> new Welcome(b.readIdentifier()));
        public Type<Welcome> type() { return TYPE; }
    }

    /**
     * A creature another mod only draws on this player's screen is near the middle of the glass: its page's id, where it is and
     * its rough size. Sent every few ticks while zoomed; the server checks that it could be there.
     */
    public record Glimpse(String species, Vec3 point, float size) implements CustomPacketPayload {
        public static final Type<Glimpse> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_guide", "glimpse"));
        public static final StreamCodec<FriendlyByteBuf, Glimpse> CODEC = CustomPacketPayload.codec(
                (p, b) -> { b.writeUtf(p.species, 64); Vec3.STREAM_CODEC.encode(b, p.point); b.writeFloat(p.size); },
                b -> new Glimpse(b.readUtf(64), Vec3.STREAM_CODEC.decode(b), b.readFloat()));
        public Type<Glimpse> type() { return TYPE; }
    }

    /** The book was opened: the client asks for its workshop pages. */
    public record Read() implements CustomPacketPayload {
        public static final Type<Read> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_guide", "read"));
        public static final StreamCodec<FriendlyByteBuf, Read> CODEC = StreamCodec.unit(new Read());
        public Type<Read> type() { return TYPE; }
    }

    /** Every workshop page open to this player. */
    public record Pages(List<WorkshopPage> pages) implements CustomPacketPayload {
        public static final Type<Pages> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_guide", "pages"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Pages> CODEC = CustomPacketPayload.codec(
                (p, b) -> WorkshopPage.list(b, p.pages, w -> w.write(b)), b -> new Pages(WorkshopPage.list(b, WorkshopPage::read)));
        public Type<Pages> type() { return TYPE; }
    }

    private Net() {}
}
