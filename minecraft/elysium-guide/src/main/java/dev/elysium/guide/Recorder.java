package dev.elysium.guide;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Each tick on the server: time the spyglass on a species, and note the region each player is in. */
final class Recorder {
    static final int HOLD = 40;            // two seconds through the spyglass
    private static final int LOSE = 8;     // ticks a moving animal may slip out of view without starting over
    private static final int SETTLE = 100; // ticks in a region before it counts, so borders do not flicker

    private static final class Watch {
        String species;
        int held, lost, eco, stayed, sent = -1;
        boolean done;
    }

    private static final Map<UUID, Watch> WATCHES = new HashMap<>();

    static void forget(ServerPlayer player) { WATCHES.remove(player.getUUID()); }

    static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Watch w = WATCHES.computeIfAbsent(player.getUUID(), u -> new Watch());
            if (server.getTickCount() % 10 == 0) region(player, w);
            spyglass(player, w);
        }
    }

    private static void region(ServerPlayer player, Watch w) {
        if (player.isSpectator()) return;
        int eco = Regions.at(player.level(), player.getX(), player.getZ());
        if (eco != w.eco) { w.eco = eco; w.stayed = 0; }
        w.stayed += 10;
        Progress progress = ((AttachmentTarget) player).getAttachedOrCreate(ElysiumGuide.PROGRESS);
        if (w.stayed >= SETTLE && Guide.CHAPTERS.containsKey(eco) && !progress.regions().contains(eco)) {
            ((AttachmentTarget) player).setAttached(ElysiumGuide.PROGRESS, progress.withRegion(eco));
        }
        if (eco != w.sent && (w.stayed >= SETTLE || eco == 0)) {
            w.sent = eco;
            send(player, new Net.Here(eco));
        }
    }

    private static void spyglass(ServerPlayer player, Watch w) {
        if (!player.isScoping()) {
            if (w.species != null) { w.species = null; w.held = 0; send(player, new Net.Focus("", 0, HOLD)); }
            return;
        }
        Progress progress = ((AttachmentTarget) player).getAttachedOrCreate(ElysiumGuide.PROGRESS);
        Spyglass.Sighting seen = Spyglass.look(player, progress);
        if (seen == null || (w.species != null && !seen.species().id().equals(w.species))) {
            if (w.species != null && ++w.lost <= LOSE) return;
            if (w.species != null) send(player, new Net.Focus("", 0, HOLD));
            w.species = null;
            w.held = 0;
            if (seen == null) return;
        }
        Guide.Species s = seen.species();
        if (w.species == null) { w.species = s.id(); w.done = false; w.held = 0; }
        w.lost = 0;
        if (w.done) return;
        boolean known = progress.species().containsKey(s.id());
        // the name stays hidden until the record is complete
        if (++w.held < HOLD) {
            if (w.held % 2 == 0) send(player, new Net.Focus(known ? s.name() : "", w.held, HOLD));
            return;
        }
        w.done = true;
        if (!known) ((AttachmentTarget) player).setAttached(ElysiumGuide.PROGRESS, progress.withSpecies(s.id(), seen.eco()));
        send(player, new Net.Focus(s.name(), HOLD, HOLD));
        send(player, new Net.Captured(s.id(), !known, seen.distance(), seen.extent()));
    }

    private static void send(ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload p) {
        if (ServerPlayNetworking.canSend(player, p.type())) ServerPlayNetworking.send(player, p);
    }

    private Recorder() {}
}
