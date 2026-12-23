package folk.sisby.surveyor.packet;

import com.google.common.base.Predicates;
import folk.sisby.surveyor.ServerSummary;
import folk.sisby.surveyor.Surveyor;
import folk.sisby.surveyor.config.NetworkMode;
import folk.sisby.surveyor.mixin.AccessServerPlayerEntity;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public interface S2CPacket extends SurveyorPacket {
	default void send(Collection<ServerPlayer> players) {
		if (!players.isEmpty()) {
			List<SurveyorPacket> split = this.toPayloads(players.stream().findFirst().orElseThrow().registryAccess());
			if (!split.isEmpty()) {
				for (ServerPlayer player : players) {
					if (ServerPlayNetworking.canSend(player, this.type()) && !((AccessServerPlayerEntity)player).getServer().isSingleplayerOwner(player.nameAndId())) {
						split.forEach(p -> ServerPlayNetworking.send(player, p));
					}
				}
			}
		}
	}

	default void send(ServerPlayer player) {
		this.send(List.of(player));
	}

	default void send(UUID sender, MinecraftServer server) {
		List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
		players.removeIf(p -> Surveyor.getUuid(p).equals(sender));
		this.send(players);
	}

	default void send(UUID sender, MinecraftServer server, Predicate<ServerPlayer> filter, NetworkMode mode, boolean withSelf) {
		if (!mode.atMost(NetworkMode.NONE) && (sender == null || !mode.atMost(NetworkMode.SOLO))) {
			List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
			if (sender != null) {
				Set<ServerPlayer> group = ServerSummary.of(server).getSharingPlayers(sender, mode, withSelf);
				players.removeIf(p -> !group.contains(p));
			}

			players.removeIf(filter.negate());
			if (this instanceof ShareFlagged<?> sfp) {
				players.stream().filter(p -> Surveyor.getUuid(p).equals(sender)).findFirst().ifPresent(p -> {
					sfp.withShared(false).send(p);
					players.remove(p);
				});
				sfp.withShared(true).send(players);
			} else {
				this.send(players);
			}
		}
	}

	default void send(UUID sender, MinecraftServer server, NetworkMode mode, boolean withSelf) {
		this.send(sender, server, Predicates.alwaysTrue(), mode, withSelf);
	}

	default void send(MinecraftServer server) {
		this.send(server.getPlayerList().getPlayers());
	}
}
