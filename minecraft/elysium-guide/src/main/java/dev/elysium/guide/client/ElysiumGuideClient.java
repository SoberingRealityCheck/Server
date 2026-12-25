package dev.elysium.guide.client;

import dev.elysium.guide.ElysiumGuide;
import dev.elysium.guide.Guide;
import dev.elysium.guide.GuidebookItem;
import dev.elysium.guide.Net;
import dev.elysium.guide.Progress;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.HashSet;
import java.util.Set;

public final class ElysiumGuideClient implements ClientModInitializer {
    private static final int SHOW_DONE = 60, REGION_WAIT = 100;

    private static Net.Focus focus = new Net.Focus("", 0, 1);
    private static boolean newRecord;
    private static final double CROP = 0.56;          // share of screen height inside the spyglass ring
    private static final int SETTLE = 10, FRAMES = 3; // ticks for the zoom to finish, then frames to draw it
    private static int doneFor, shoot = -1;
    private static String shootKey;

    private static int here, waited;
    private static boolean hidden;
    private static long mark;
    private static final Set<Integer> announced = new HashSet<>();
    private static boolean primed;

    static Progress progress() {
        var player = Minecraft.getInstance().player;
        return player == null ? null : ((AttachmentTarget) player).getAttached(ElysiumGuide.PROGRESS);
    }

    @Override
    public void onInitializeClient() {
        GuidebookItem.open = () -> Minecraft.getInstance().setScreenAndShow(new GuideScreen());
        ClientPlayNetworking.registerGlobalReceiver(Net.Focus.TYPE, (p, ctx) -> focus = p);
        ClientPlayNetworking.registerGlobalReceiver(Net.Captured.TYPE, (p, ctx) -> {
            newRecord = p.isNew();
            Progress progress = progress();
            boolean missing = progress != null && !java.nio.file.Files.exists(Photos.file(progress.id(), p.species()));
            if ((p.isNew() || missing) && shoot < 0) { shootKey = p.species(); frame(p.distance(), p.extent()); }
            doneFor = SHOW_DONE;
            ctx.player().playSound(SoundEvents.SPYGLASS_STOP_USING, 1, 1.6f);
        });
        ClientPlayNetworking.registerGlobalReceiver(Net.Here.TYPE, (p, ctx) -> { here = p.eco(); waited = 0; });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            release(); here = 0;
            if (hidden) { client.gui.hud.toggle(); hidden = false; } doneFor = 0; primed = false; announced.clear();
            focus = new Net.Focus("", 0, 1);
        });
        ClientTickEvents.END_CLIENT_TICK.register(ElysiumGuideClient::tick);
        HudElementRegistry.addLast(ElysiumGuide.id("record"), (g, delta) -> hud(g));
    }

    /** A shutter moment: hide the HUD and zoom so the subject fills the middle of the screen. */
    private static void frame(float distance, float extent) {
        Minecraft mc = Minecraft.getInstance();
        double half = Math.atan(extent / 2 / Math.max(1, distance) / CROP);
        double fov = Math.toRadians(mc.options.fov().get());
        Shutter.zoom = (float) Math.max(0.1, Math.min(1, 2 * half / fov));
        if (!mc.gui.hud.isHidden()) { mc.gui.hud.toggle(); Shutter.hid = true; }
        shoot = SETTLE;
    }

    private static void release() {
        shoot = -1;
        Shutter.zoom = 0;
        if (Shutter.hid) { Minecraft.getInstance().gui.hud.toggle(); Shutter.hid = false; }
    }

    private static void tick(Minecraft mc) {
        if (doneFor > 0) doneFor--;
        Progress progress = progress();
        if (progress == null) return;

        if (shoot > 0) {
            if (--shoot == 0) mark = Shutter.frames;          // the view has settled; now wait for it to be drawn
        } else if (shoot == 0 && Shutter.frames >= mark + FRAMES) {
            Photos.take(progress.id(), shootKey, CROP, 0.5, 192, 192);
            release();
        }

        // announce regions as they are added, but not the ones already known on joining
        if (!primed) { announced.addAll(progress.regions()); primed = true; }
        for (int eco : progress.regions()) {
            Guide.Chapter c = Guide.CHAPTERS.get(eco);
            if (announced.add(eco) && c != null)
                mc.player.sendOverlayMessage(Component.translatable("elysium_guide.region", c.title()));
        }
        if (shoot < 0) regionPhoto(mc, progress);
    }

    /** Once in a new region, wait for a quiet moment in daylight under open sky, then photograph the view. */
    private static void regionPhoto(Minecraft mc, Progress progress) {
        if (hidden) {                                             // the HUD is off for this shot
            if (Shutter.frames >= mark + FRAMES) {
                Photos.take(progress.id(), "region_" + here, 0.9, 0.48, 288, 144);
                hidden = false;
                mc.gui.hud.toggle();
            }
            return;
        }
        if (here == 0 || !progress.regions().contains(here) || Photos.get(progress.id(), "region_" + here) != null) return;
        var player = mc.player;
        boolean good = mc.gui.screen() == null && !player.isScoping() && !player.isUnderWater()
                && player.level().getSkyDarken() < 4 && player.level().canSeeSky(player.blockPosition())
                && Math.abs(player.getXRot()) < 25 && !mc.gui.hud.isHidden();
        waited = good ? waited + 1 : 0;
        if (waited >= REGION_WAIT) {
            waited = 0;
            mc.gui.hud.toggle();
            hidden = true;
            mark = Shutter.frames;
        }
    }

    private static void hud(GuiGraphicsExtractor g) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || (shoot >= 0)) return;           // keep our own text out of the photograph
        int cx = g.guiWidth() / 2, y = g.guiHeight() - 34;
        boolean scoping = mc.player.isScoping();
        if (doneFor > 0 && focus.ticks() >= focus.need()) {
            String key = newRecord ? "elysium_guide.recorded" : "elysium_guide.known";
            g.centeredText(mc.font, Component.translatable(key, focus.label()), cx, y, newRecord ? 0xffffe29a : 0xffd8d8d8);
        } else if (scoping && focus.ticks() > 0 && focus.ticks() < focus.need()) {
            Component label = focus.label().isEmpty() ? Component.translatable("elysium_guide.observing") : Component.literal(focus.label());
            g.centeredText(mc.font, label, cx, y - 2, 0xffffffff);
            g.fill(cx - 31, y + 9, cx + 31, y + 13, 0xa0000000);
            g.fill(cx - 30, y + 10, cx - 30 + 60 * focus.ticks() / focus.need(), y + 12, 0xffffe29a);
        }
    }
}
