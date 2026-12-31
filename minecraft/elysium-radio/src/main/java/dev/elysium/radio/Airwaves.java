package dev.elysium.radio;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * Who is tuned to what and how well they hear each other, worked out twice a second on the server's thread and read by
 * voice chat's.
 */
public final class Airwaves {
    private static final int EVERY = 10;
    /** Players this near each other hear the voice itself. */
    private static final double BESIDE = 24;

    /** For each player with a walkie-talkie switched on: everyone who hears them, and how clearly (0 to 1). */
    private static volatile Map<UUID, Map<UUID, Double>> heard = Map.of();
    private static final Set<UUID> TALKING = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Meter> SHOWN = new HashMap<>();
    /** When each player last heard somebody, in milliseconds. */
    private static final Map<UUID, Long> HEARING = new ConcurrentHashMap<>();
    /** Told when a player lets go of the button. */
    public static volatile java.util.function.Consumer<UUID> released = id -> {};

    private Airwaves() {}

    /** Who hears a player now, by name; empty unless they hold the button. Any thread. */
    public static Map<UUID, Double> listeners(UUID speaker) { return TALKING.contains(speaker) ? heard.getOrDefault(speaker, Map.of()) : Map.of(); }
    public static boolean talking(UUID speaker) { return TALKING.contains(speaker); }
    public static void hearing(UUID listener) { HEARING.put(listener, System.currentTimeMillis()); }

    private record Radio(ServerPlayer player, int channel, double[] served) {}

    static void forget(UUID player) {
        TALKING.remove(player);
        SHOWN.remove(player);
        HEARING.remove(player);
        released.accept(player);
    }

    static void clear() { TALKING.clear(); SHOWN.clear(); HEARING.clear(); heard = Map.of(); }

    static void pressed(ServerPlayer speaker, int channel) {
        TALKING.add(speaker.getUUID());
        survey(speaker.level().getServer());
        int others = heard.getOrDefault(speaker.getUUID(), Map.of()).size();
        speaker.level().playSound(null, speaker.getX(), speaker.getY(), speaker.getZ(), SoundEvents.COPPER_BULB_TURN_ON, SoundSource.PLAYERS, 0.4f, 1.5f);
        speaker.sendOverlayMessage(WalkieTalkie.dial(channel).copy().append(": ").append(
                others == 0 ? Component.translatable("item.elysium_radio.walkie_talkie.nobody") : others == 1 ? Component.translatable("item.elysium_radio.walkie_talkie.one")
                        : Component.translatable("item.elysium_radio.walkie_talkie.many", others)));
    }

    static void tick(MinecraftServer server) {
        for (UUID id : TALKING) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && player.isUsingItem() && player.getUseItem().is(ElysiumRadio.WALKIE_TALKIE)) continue;
            TALKING.remove(id);
            released.accept(id);
            if (player != null) player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.PLAYERS, 0.4f, 1.5f);
        }
        if (server.getTickCount() % EVERY == 0) survey(server);
    }

    /** The first walkie-talkie that is switched on: the one in hand, then as the pockets are ordered. 0 if none is. */
    private static int tuned(ServerPlayer player) {
        for (ItemStack held : new ItemStack[]{player.getUseItem(), player.getMainHandItem(), player.getOffhandItem()})
            if (held.is(ElysiumRadio.WALKIE_TALKIE) && WalkieTalkie.channel(held) != WalkieTalkie.OFF) return WalkieTalkie.channel(held);
        var pockets = player.getInventory();
        for (int n = 0; n < pockets.getContainerSize(); n++) {
            ItemStack stack = pockets.getItem(n);
            if (stack.is(ElysiumRadio.WALKIE_TALKIE) && WalkieTalkie.channel(stack) != WalkieTalkie.OFF) return WalkieTalkie.channel(stack);
        }
        return WalkieTalkie.OFF;
    }

    private static void survey(MinecraftServer server) {
        Map<UUID, Map<UUID, Double>> now = new HashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            if (level.players().isEmpty()) continue;
            Towers towers = Towers.of(level);
            List<Radio> on = new ArrayList<>();
            for (ServerPlayer player : level.players()) {
                int channel = tuned(player);
                double[] served = Signal.served(towers.list(), towers.chains(), player.getX(), player.getZ());
                if (channel != WalkieTalkie.OFF) on.add(new Radio(player, channel, served));
                meter(player, channel, served);
            }
            for (Radio a : on) {
                Map<UUID, Double> by = new HashMap<>();
                for (Radio b : on) {
                    if (a == b || a.channel != b.channel || a.player.distanceToSqr(b.player) < BESIDE * BESIDE) continue;
                    double clear = Signal.between(a.player.getX(), a.player.getZ(), a.served, b.player.getX(), b.player.getZ(), b.served);
                    if (clear > 0) by.put(b.player.getUUID(), clear);
                }
                now.put(a.player.getUUID(), Map.copyOf(by));
            }
        }
        heard = Map.copyOf(now);
    }

    /** The needle shows the best tower in reach, so that a player can walk towards or away from it. */
    private static void meter(ServerPlayer player, int channel, double[] served) {
        double best = 0;
        for (double s : served) best = Math.max(best, s);
        boolean hearing = System.currentTimeMillis() - HEARING.getOrDefault(player.getUUID(), 0L) < 700;
        Meter meter = channel == WalkieTalkie.OFF ? Meter.DEAD : new Meter((byte) Signal.bars(best), hearing);
        if (meter.equals(SHOWN.getOrDefault(player.getUUID(), Meter.DEAD))) return;
        SHOWN.put(player.getUUID(), meter);
        if (ServerPlayNetworking.canSend(player, Meter.TYPE)) ServerPlayNetworking.send(player, meter);
    }
}
