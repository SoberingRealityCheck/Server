package dev.elysium.guide;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Watches what each player holds and which machines they look at, and sends them their workshop pages. */
final class Apprentice {
    private static final int REACH = 12, SPYGLASS = 64;     // blocks at which a machine can be made out
    private static final int LOOK = 5, REST = 10;           // ticks between looks, and how long the eye must rest

    private static final class Bench {
        final Set<String> held, seen;
        /** Pages open so far, to announce new ones. */
        Set<String> pages = new HashSet<>();
        String eyed;
        int rested, sent = -1;

        Bench(Learned l) { held = new LinkedHashSet<>(l.held()); seen = new LinkedHashSet<>(l.seen()); }
    }

    private static final Map<UUID, Bench> BENCHES = new HashMap<>();

    static void forget(ServerPlayer player) { BENCHES.remove(player.getUUID()); }

    /** After a recipe reload every page may differ. */
    static void reload() {
        BENCHES.values().forEach(b -> { b.sent = -1; b.pages = ids(b); });
    }

    static void tick(MinecraftServer server) {
        if (server.getTickCount() % LOOK != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator()) continue;
            Bench b = bench(player);
            boolean changed = look(player, b);
            for (ItemStack stack : player.getInventory()) changed |= hold(b, stack);
            changed |= hold(b, player.containerMenu.getCarried());
            if (changed) learned(player, b);
        }
    }

    private static Bench bench(ServerPlayer player) {
        return BENCHES.computeIfAbsent(player.getUUID(), u -> {
            Bench b = new Bench(((AttachmentTarget) player).getAttachedOrElse(ElysiumGuide.LEARNED, Learned.NOTHING));
            b.pages = ids(b);
            return b;
        });
    }

    private static Set<String> ids(Bench b) {
        Set<String> out = new HashSet<>();
        for (WorkshopPage p : Workshop.open(b.held, b.seen)) out.add(p.id());
        return out;
    }

    private static boolean hold(Bench b, ItemStack stack) {
        return !stack.isEmpty() && b.held.addAll(Workshop.keys(stack));
    }

    private static boolean look(ServerPlayer player, Bench b) {
        Vec3 eye = player.getEyePosition();
        Vec3 to = eye.add(player.getViewVector(1).scale(player.isScoping() ? SPYGLASS : REACH));
        BlockHitResult hit = player.level().clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        String page = hit.getType() == HitResult.Type.MISS ? null : Workshop.page(player.level().getBlockState(hit.getBlockPos()).getBlock());
        if (page == null || !page.equals(b.eyed)) { b.eyed = page; b.rested = 0; return false; }
        return (b.rested += LOOK) >= REST && b.seen.add(page);
    }

    private static void learned(ServerPlayer player, Bench b) {
        ((AttachmentTarget) player).setAttached(ElysiumGuide.LEARNED, new Learned(List.copyOf(b.held), List.copyOf(b.seen)));
        b.sent = -1;
        for (WorkshopPage p : Workshop.open(b.held, b.seen)) {
            if (!b.pages.add(p.id())) continue;
            Component name = p.icon().isEmpty() ? Component.translatable("elysium_guide.workshop.page." + p.id()) : p.icon().getHoverName();
            player.sendOverlayMessage(Component.translatable("elysium_guide.workshop.opened", name));
        }
    }

    /** The player has opened the book: send the pages if anything changed since they last did. */
    static void read(ServerPlayer player) {
        Bench b = bench(player);
        if (b.sent == Workshop.edition || !ServerPlayNetworking.canSend(player, Net.Pages.TYPE)) return;
        b.sent = Workshop.edition;
        ServerPlayNetworking.send(player, new Net.Pages(Workshop.open(b.held, b.seen)));
    }

    private Apprentice() {}
}
