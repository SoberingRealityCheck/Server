package io.github.mortuusars.mortaar.network;

import io.github.mortuusars.mortaar.Platform;
import io.github.mortuusars.mortaar.network.packet.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Predicate;

public class Packets {
    public static void sendToServer(Packet packet) {
        io.github.mortuusars.mortaar.network.fabric.PacketsImpl.sendToServer(packet);
    }
    public static void sendToClient(Packet packet, ServerPlayer player) {
        io.github.mortuusars.mortaar.network.fabric.PacketsImpl.sendToClient(packet, player);
    }

    public static void sendToAllClients(Packet packet) {
        MinecraftServer server = Objects.requireNonNull(Platform.getCurrentServer(),
              "Cannot send clientbound payloads on the client");

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendToClient(packet, player);
        }
    }

    public static void sendToOtherClients(Packet packet, @NotNull ServerPlayer except) {
        except.level().getServer().getPlayerList().getPlayers().forEach(player -> {
            if (!player.equals(except)) {
                sendToClient(packet, player);
            }
        });
    }

    public static void sendToClients(Packet packet, Predicate<ServerPlayer> filter) {
        MinecraftServer server = Objects.requireNonNull(Platform.getCurrentServer(),
              "Cannot send clientbound payloads on the client");

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (filter.test(player)) {
                sendToClient(packet, player);
            }
        }
    }

    public static void sendToPlayersNear(Packet packet, ServerLevel level, @Nullable ServerPlayer excluded,
                                   Entity entity, double radius) {
        sendToPlayersNear(packet, level, excluded, entity.getX(), entity.getY(), entity.getZ(), radius);
    }

    public static void sendToPlayersNear(Packet packet, @NotNull ServerLevel level, @Nullable ServerPlayer excludedPlayer,
                                   double x, double y, double z, double radius) {
        sendToClients(packet, player -> {
            if (player != excludedPlayer && player.level().dimension() == level.dimension()) {
                double d0 = x - player.getX();
                double d1 = y - player.getY();
                double d2 = z - player.getZ();
                return d0 * d0 + d1 * d1 + d2 * d2 < radius * radius;
            }

            return false;
        });
    }
}
