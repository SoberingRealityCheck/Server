package dev.elysium.earth.passage;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What server and client tell each other about a traveller who is kept. */
public final class PassagePayloads {
    private PassagePayloads() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String path) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("elysium_earth", path));
    }

    /** What the loading screen shows. */
    public enum Scene { NETHER, END, OTHER }

    /** The far side isn't ready: wait behind the loading screen. */
    public record Held(Scene scene) implements CustomPacketPayload {
        public static final Type<Held> TYPE = PassagePayloads.type("held");
        static final StreamCodec<ByteBuf, Held> CODEC = ByteBufCodecs.VAR_INT.map(i -> new Held(Scene.values()[Math.floorMod(i, 3)]), p -> p.scene.ordinal());
        @Override public Type<Held> type() { return TYPE; }
    }

    /** Moved within the same world, so load the land there; or let go where they stood. Another world says so itself. */
    public record Freed(boolean there) implements CustomPacketPayload {
        public static final Freed THERE = new Freed(true), BACK = new Freed(false);
        public static final Type<Freed> TYPE = PassagePayloads.type("freed");
        static final StreamCodec<ByteBuf, Freed> CODEC = ByteBufCodecs.BOOL.map(Freed::new, Freed::there);
        @Override public Type<Freed> type() { return TYPE; }
    }

    /** The player would rather not wait. */
    public record TurnBack() implements CustomPacketPayload {
        public static final Type<TurnBack> TYPE = PassagePayloads.type("turn_back");
        static final StreamCodec<ByteBuf, TurnBack> CODEC = StreamCodec.unit(new TurnBack());
        @Override public Type<TurnBack> type() { return TYPE; }
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Held.TYPE, Held.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Freed.TYPE, Freed.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TurnBack.TYPE, TurnBack.CODEC);
    }
}
