package dev.elysium.guide;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Each tick on the server: time the spyglass on a species, and note the region each player is in. */
public final class Recorder {
    static final int HOLD = 30;            // a second and a half through the spyglass
    private static final int STEP = 2;     // ticks between looks
    private static final int LOSE = 30;    // ticks a target may be out of view without starting over
    private static final int SWITCH = 10;  // ticks on something else before it takes over
    private static final int KEEP = 100;   // ticks the glass may be lowered without starting over
    private static final int SETTLE = 100; // ticks in a region before it counts, so borders do not flicker

    private static final int WATCH = 40;   // ticks of further watching for each other part of a study
    private static final int PATIENCE = 200; // ticks of watching at one go before an animal gives away its trick
    private static final int GLIMPSE = 6;  // ticks a report of a drawn bird stays good

    private static final class Watch {
        Spyglass.Sighting target;
        int studied, held, lost, eco, stayed, sent = -1;
        String place = "";
        int placed;
        boolean done, shown;
        Net.Glimpse glimpse;
        int glimpsed;
    }

    private static final Map<UUID, Watch> WATCHES = new HashMap<>();

    static void forget(ServerPlayer player) { WATCHES.remove(player.getUUID()); }

    /** The player's own game says a bird or insect that only it draws is in the glass. */
    static void glimpse(ServerPlayer player, Net.Glimpse p) {
        Watch w = WATCHES.computeIfAbsent(player.getUUID(), u -> new Watch());
        w.glimpse = p;
        w.glimpsed = player.tickCount;
    }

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
        welcome(player, w, Regions.place(player.level(), player.blockPosition(), eco));
    }

    /** Announces a place the first time this player ever settles in it. */
    private static void welcome(ServerPlayer player, Watch w, String place) {
        if (!place.equals(w.place)) { w.place = place; w.placed = 0; }
        w.placed += 10;
        if (place.isEmpty() || w.placed < SETTLE || !ServerPlayNetworking.canSend(player, Net.Welcome.TYPE)) return;
        AttachmentTarget keeper = (AttachmentTarget) player;
        List<String> known = keeper.getAttachedOrElse(ElysiumGuide.WELCOMED, List.of());
        if (known.contains(place)) return;
        List<String> now = new ArrayList<>(known);
        now.add(place);
        keeper.setAttached(ElysiumGuide.WELCOMED, List.copyOf(now));
        send(player, new Net.Welcome(Identifier.parse(place)));
    }

    /** The animal this player has just finished observing and still has in view, for advancements. */
    public static Entity observed(ServerPlayer player) {
        Watch w = WATCHES.get(player.getUUID());
        if (w == null || !w.done || w.lost > 0 || w.target == null || w.target.entity() < 0 || !player.isScoping()) return null;
        return player.level().getEntity(w.target.entity());
    }

    private static void spyglass(ServerPlayer player, Watch w) {
        if (!player.isScoping()) {
            if (w.target == null) return;
            if (w.shown) { w.shown = false; send(player, Net.Focus.NONE); }
            // Lowering the glass for a moment keeps the progress so far.
            if (w.done || ++w.lost > KEEP) w.target = null;
            return;
        }
        if (player.tickCount % STEP != 0) return;
        Progress progress = ((AttachmentTarget) player).getAttachedOrCreate(ElysiumGuide.PROGRESS);
        Spyglass.Sighting seen = Spyglass.look(player, progress, w.target, player.tickCount - w.glimpsed <= GLIMPSE ? w.glimpse : null);
        if (seen != null && w.target != null && seen.species().id().equals(w.target.species().id())) {
            w.target = seen;
            w.lost = 0;
        } else {
            // A slip off the target, or something else crossing it, does not start over at once.
            if (w.target != null && (w.lost += STEP) <= (seen == null ? LOSE : SWITCH)) return;
            if (w.shown) { w.shown = false; send(player, Net.Focus.NONE); }
            w.target = seen;
            w.held = 0;
            w.studied = 0;
            w.lost = 0;
            w.done = false;
            if (seen == null) return;
        }
        Guide.Species s = seen.species();
        boolean known = progress.species().containsKey(s.id());
        if (!w.done && (w.held += STEP) >= HOLD) {
            w.done = true;
            if (!known) ((AttachmentTarget) player).setAttached(ElysiumGuide.PROGRESS, progress.withSpecies(s.id(), seen.eco()));
            send(player, new Net.Captured(s.id(), !known, 0, seen.distance(), seen.extent(), seen.entity(), seen.point()));
        } else if (w.done && known) {
            study(player, w, seen, progress);
        }
        w.shown = true;
        send(player, new Net.Focus(s.id(), s.animal(), known || w.done, Math.min(w.held, HOLD), HOLD, seen.entity(), seen.point(), seen.size()));
    }

    /** Staying on an animal teaches more of it, a part at a time. */
    private static void study(ServerPlayer player, Watch w, Spyglass.Sighting seen, Progress progress) {
        if (seen.entity() < 0) return;
        Study study = Study.of(seen.species());
        int missing = study.parts() & ~progress.parts(seen.species().id());
        w.studied += STEP;
        Entity e = missing == 0 ? null : player.level().getEntity(seen.entity());
        if (e == null) return;
        int earned = 0;
        if (w.studied % WATCH == 0)
            for (int part : new int[]{Study.DOING, Study.WHERE, Study.WHEN})
                if (earned == 0 && (missing & part) != 0 && study.shows(part, e)) earned = part;
        int known = progress.parts(seen.species().id());
        if (earned == 0 && (missing & Study.TRICK) != 0 && w.studied >= PATIENCE
                && (known != 0 || study.parts() == Study.TRICK || w.studied >= 2 * PATIENCE)) earned = Study.TRICK;
        if (earned == 0) return;
        ((AttachmentTarget) player).setAttached(ElysiumGuide.PROGRESS, progress.withParts(seen.species().id(), earned));
        Study.learned(player, study, earned);
        send(player, new Net.Captured(seen.species().id(), false, earned, seen.distance(), seen.extent(), seen.entity(), seen.point()));
    }

    private static void send(ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload p) {
        if (ServerPlayNetworking.canSend(player, p.type())) ServerPlayNetworking.send(player, p);
    }

    private Recorder() {}
}
