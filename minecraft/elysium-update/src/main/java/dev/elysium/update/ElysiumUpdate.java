package dev.elysium.update;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.networking.v1.FabricServerConfigurationPacketListenerImpl;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.ConfigurationTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tells a player whose pack is older than the server's so, in words, before the registries are compared: that would only list
 * missing blocks. The server's side is on when config/elysium-update/server.json is there, which release.py writes.
 */
public final class ElysiumUpdate implements ModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("elysium_update");
    private static final Identifier EARLY = id("version");
    private static final ConfigurationTask.Type TASK = new ConfigurationTask.Type("elysium_update:version");

    static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_update", path); }

    /** The number of a pack: the server's as a question, the player's as the answer. 0: a pack without a number. */
    record Version(long serial) implements CustomPacketPayload {
        static final Type<Version> TYPE = new Type<>(id("version"));
        static final StreamCodec<FriendlyByteBuf, Version> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Version::serial, Version::new);
        @Override public Type<Version> type() { return TYPE; }
    }

    private record Ask(long serial) implements ConfigurationTask {
        @Override public void start(Consumer<Packet<?>> send) { send.accept(ServerConfigurationNetworking.createClientboundPacket(new Version(serial))); }
        @Override public Type type() { return TASK; }
    }

    /** serial and version: of the pack that belongs to this server. page: where a pack too old to update itself is replaced. */
    private record Server(long serial, String version, String page) {}

    @Override public void onInitialize() {
        PayloadTypeRegistry.clientboundConfiguration().register(Version.TYPE, Version.CODEC);
        PayloadTypeRegistry.serverboundConfiguration().register(Version.TYPE, Version.CODEC);
        Path file = FabricLoader.getInstance().getConfigDir().resolve("elysium-update/server.json");
        if (!Files.exists(file)) return;
        Server server;
        try { server = new Gson().fromJson(Files.readString(file), Server.class); }
        catch (IOException | RuntimeException wrong) { LOG.error("No check of the players' packs: {} can't be read", file, wrong); return; }
        LOG.info("Players need pack {} or a later one", server.version);

        ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.addPhaseOrdering(EARLY, Event.DEFAULT_PHASE);
        ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.register(EARLY, (listener, game) -> {
            if (game.isSingleplayer()) return;
            if (ServerConfigurationNetworking.canSend(listener, Version.TYPE)) ((FabricServerConfigurationPacketListenerImpl) listener).addTask(new Ask(server.serial));
            else listener.disconnect(Component.translatableWithFallback("elysium_update.kick.old",
                    "Your Elysium pack is out of date.\n\nGet the new one from %s", server.page));
        });
        ServerConfigurationNetworking.registerGlobalReceiver(Version.TYPE, (answer, context) -> {
            var listener = context.packetListener();
            if (answer.serial == 0) LOG.warn("A player has a pack without a number; let in unchecked");
            if (answer.serial != 0 && answer.serial < server.serial) listener.disconnect(Component.translatable("elysium_update.kick.update", server.version));
            else ((FabricServerConfigurationPacketListenerImpl) listener).completeTask(TASK);
        });
    }
}
