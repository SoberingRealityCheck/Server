package dev.elysium.teton.fabric;

import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.CubicEvents;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** Registers teton:teton as a cubic dimension, sends new players there, and adds /teton. */
public final class TetonMod implements ModInitializer {
    public static final String MOD_ID = "teton";
    public static final ResourceKey<Level> TETON =
            ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(MOD_ID, "teton"));
    private static final String ARRIVED = "teton.arrived";
    /** Ticks after joining before a new player is sent, so the join has finished. */
    private static final int JOIN_DELAY = 20;

    private final Map<UUID, Integer> joining = new HashMap<>();

    @Override
    public void onInitialize() {
        Cubic.register(TETON, (level, folder) ->
                new TetonGenerator(level.getSeed(), level.registryAccess().registryOrThrow(Registries.BIOME)));
        Cubic.onArrival(player -> {
            if (player.level().dimension() == TETON) player.addTag(ARRIVED);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) ->
                dispatcher.register(Commands.literal(MOD_ID).executes(command -> {
                    send(command.getSource(), command.getSource().getPlayerOrException());
                    return 1;
                })));
        // The screenshot run places the player itself.
        if (System.getProperty("teton.shots") != null) return;
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (!handler.getPlayer().getTags().contains(ARRIVED)) joining.put(handler.getPlayer().getUUID(), JOIN_DELAY);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (var it = joining.entrySet().iterator(); it.hasNext(); ) {
                var entry = it.next();
                if (entry.getValue() > 0) {
                    entry.setValue(entry.getValue() - 1);
                    continue;
                }
                it.remove();
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null) send(player.createCommandSourceStack(), player);
            }
        });
    }

    private static void send(CommandSourceStack source, ServerPlayer player) {
        ServerLevel level = source.getServer().getLevel(TETON);
        if (level == null) {
            source.sendFailure(Component.literal("The teton:teton dimension is missing from this world."));
            return;
        }
        int[] at = TetonGenerator.arrivalPoint();
        source.sendSuccess(() -> Component.literal("Loading the Tetons..."), false);
        // The player stays put until the cubes at the landing are in (see CubicEvents).
        CubicEvents.arriveWhenReady(source, player, level, at[0], at[1], TetonGenerator.viewPoint());
    }
}
