package dev.elysium.guide.client;

import dev.elysium.guide.ElysiumGuide;
import dev.elysium.guide.Guide;
import dev.elysium.guide.GuidebookItem;
import dev.elysium.guide.Net;
import dev.elysium.guide.Progress;
import dev.elysium.guide.Study;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.List;

public final class ElysiumGuideClient implements ClientModInitializer {
    /** Takes a picture through the spyglass. Not a mouse button: a trackpad cannot press both at once. */
    static final KeyMapping PHOTO = new KeyMapping("key.elysium_guide.photo", InputConstants.Type.KEYSYM, InputConstants.KEY_RETURN,
            KeyMapping.Category.register(ElysiumGuide.id("guide")));
    private static final int SHOW_DONE = 60, REGION_WAIT = 100;

    private static Net.Focus focus = Net.Focus.NONE;
    private static String doneName = "";
    private static List<String> earned = List.of();
    private static boolean newRecord, told;
    private static final double CROP = 0.56;          // share of screen height inside the spyglass ring
    private static final int SETTLE = 10, FRAMES = 3; // ticks for the zoom to finish, then frames to draw it
    private static int doneFor, shoot = -1;
    private static int shootEntity;
    private static Vec3 shootPoint;
    private static double shootHalf;          // tangent of half the angle the photograph takes in
    private static String shootKey;
    private static boolean ringed;           // the picture is what the ring shows, not framed for the player
    private static final float SCOPE = 0.1f;  // the spyglass's own narrowing of the view
    private static final int FLASH = 6;
    private static int flash;

    private static int here, waited;
    private static boolean hidden;
    private static long mark;

    static Progress progress() {
        var player = Minecraft.getInstance().player;
        return player == null ? null : ((AttachmentTarget) player).getAttached(ElysiumGuide.PROGRESS);
    }

    @Override
    public void onInitializeClient() {
        KeyMappingHelper.registerKeyMapping(PHOTO);
        GuidebookItem.open = () -> {
            if (ClientPlayNetworking.canSend(Net.Read.TYPE)) ClientPlayNetworking.send(new Net.Read());
            Minecraft.getInstance().setScreenAndShow(new GuideScreen());
        };
        ClientPlayNetworking.registerGlobalReceiver(Net.Pages.TYPE, (p, ctx) -> WorkshopSpread.pages = p.pages());
        ClientPlayNetworking.registerGlobalReceiver(Net.Focus.TYPE, (p, ctx) -> focus = p);
        ClientPlayNetworking.registerGlobalReceiver(Net.Captured.TYPE, (p, ctx) -> {
            newRecord = p.isNew();
            Progress progress = progress();
            boolean missing = progress != null && !java.nio.file.Files.exists(Photos.file(progress.id(), p.species()));
            if (p.entity() == -1 && (p.isNew() || missing) && shoot < 0) {      // plants hold still for it; an animal's picture is the player's to take
                ringed = false;
                shootKey = p.species();
                shootEntity = p.entity();
                shootPoint = p.point();
                frame(p.distance(), p.extent());
            }
            doneName = p.species();
            told = (p.earned() & Study.TRICK) != 0;
            earned = p.earned() == 0 ? List.of() : icons(p.species(), p.earned());
            doneFor = SHOW_DONE;
            ctx.player().playSound(SoundEvents.SPYGLASS_STOP_USING, 1, 1.6f);
        });
        ClientPlayNetworking.registerGlobalReceiver(Net.Here.TYPE, (p, ctx) -> { here = p.eco(); waited = 0; });
        ClientPlayNetworking.registerGlobalReceiver(Net.Welcome.TYPE, (p, ctx) -> Titles.arrived(p.place()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            release(); here = 0; Titles.forget(); WorkshopSpread.forget();
            if (hidden) { client.gui.hud.toggle(); hidden = false; } doneFor = 0;
            focus = Net.Focus.NONE;
        });
        ClientTickEvents.START_CLIENT_TICK.register(ElysiumGuideClient::snap);
        ClientTickEvents.END_CLIENT_TICK.register(ElysiumGuideClient::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Critters::tick);
        HudElementRegistry.addLast(ElysiumGuide.id("record"), (g, delta) -> hud(g, delta.getGameTimeDeltaPartialTick(false)));
    }

    /**
     * The photo key while looking through the spyglass takes the picture of what is being observed, in place of the last one:
     * an animal as it stands in the ring, or whole where it is too near to fit, and a plant whole. A player may give it the same
     * button as attack; that is then let go as well, so that lowering the glass with it still held breaks nothing.
     */
    private static void snap(Minecraft mc) {
        boolean pressed = false;
        while (PHOTO.consumeClick()) pressed = true;              // emptied at all times, or an old press would go off when the glass is raised
        if (mc.player == null || mc.gui.screen() != null || !mc.player.isScoping()) return;
        if (PHOTO.same(mc.options.keyAttack)) mc.options.keyAttack.setDown(false);
        if (!pressed || shoot >= 0 || hidden || focus.species().isEmpty() || progress() == null) return;
        shootKey = focus.species();
        shootEntity = focus.entity();
        shootPoint = focus.point();
        float distance = (float) mc.player.getEyePosition().distanceTo(where(shootKey, shootEntity, shootPoint, 1)), extent = focus.size() * 3.6f + 0.5f;
        double ring = Math.tan(Math.toRadians(mc.options.fov().get()) * SCOPE / 2) * CROP;
        ringed = focus.entity() != -1 && extent / 2 / Math.max(1, distance) < ring;     // too near to fit: widen the view instead
        if (ringed) {
            Shutter.zoom = SCOPE;                                 // the spyglass's own, held should the player lower it now
            if (!mc.gui.hud.isHidden()) { mc.gui.hud.toggle(); Shutter.hid = true; }
            shoot = 1;
        } else {
            frame(distance, shootEntity != -1 ? extent : Math.max(2.5f, focus.size() * 5));
        }
        mc.player.playSound(SoundEvents.SPYGLASS_STOP_USING, 1, 1.9f);
        flash = FLASH;
    }

    /** A shutter moment: hide the HUD and zoom so the subject, which may be off the crosshair, is in the picture. */
    private static void frame(float distance, float extent) {
        Minecraft mc = Minecraft.getInstance();
        shootHalf = extent / 2 / Math.max(1, distance);
        Vec3 to = shootPoint.subtract(mc.player.getEyePosition()).normalize();
        double off = Math.acos(Math.max(-1, Math.min(1, to.dot(mc.player.getViewVector(1)))));
        double half = Math.max(Math.atan(shootHalf / CROP), (off + Math.atan(shootHalf)) * 1.3);
        double fov = Math.toRadians(mc.options.fov().get());
        Shutter.zoom = (float) Math.max(0.1, Math.min(1, 2 * half / fov));
        if (!mc.gui.hud.isHidden()) { mc.gui.hud.toggle(); Shutter.hid = true; }
        shoot = SETTLE;
    }

    /**
     * Where a point falls on screen, as fractions of the screen's height from its middle (right and down), followed by
     * its distance along the view. Null behind the player.
     */
    private static double[] project(Vec3 point, float partial) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 ahead = mc.player.getViewVector(partial), up = mc.player.getUpVector(partial), right = ahead.cross(up);
        Vec3 to = point.subtract(mc.player.getEyePosition(partial));
        double depth = to.dot(ahead);
        if (depth < 0.1) return null;
        double half = Math.tan(Math.toRadians(mc.gameRenderer.mainCamera().getFov()) / 2);
        return new double[]{to.dot(right) / depth / half / 2, -to.dot(up) / depth / half / 2, depth, half};
    }

    /** The middle of an entity as drawn this frame, else the point the server sent. */
    private static Vec3 where(String species, int entity, Vec3 point, float partial) {
        if (entity < -1) {                                        // only drawn here, not an entity
            Vec3 now = Critters.at(species);
            return now == null ? point : now;
        }
        Entity e = entity < 0 ? null : Minecraft.getInstance().level.getEntity(entity);
        return e == null ? point : e.getPosition(partial).add(0, e.getBbHeight() / 2, 0);
    }

    /** Takes the photograph around the subject, as large a share of the screen as it now fills. */
    private static void photograph(Progress progress) {
        if (ringed) { Photos.take(progress.id(), shootKey, CROP, 0, 0.5, 192, 192); return; }
        double[] at = project(where(shootKey, shootEntity, shootPoint, 1), 1);
        double crop = at == null ? CROP : Math.max(0.15, Math.min(0.95, shootHalf / at[3]));
        double x = at == null ? 0 : at[0], y = at == null ? 0 : at[1];
        Photos.take(progress.id(), shootKey, crop, x, 0.5 + y, 192, 192);
    }

    private static void release() {
        shoot = -1;
        Shutter.zoom = 0;
        if (Shutter.hid) { Minecraft.getInstance().gui.hud.toggle(); Shutter.hid = false; }
    }

    private static void tick(Minecraft mc) {
        if (doneFor > 0) doneFor--;
        if (flash > 0 && shoot < 0) flash--;
        Progress progress = progress();
        if (progress == null) return;

        if (shoot > 0) {
            if (--shoot == 0) mark = Shutter.frames;          // the view has settled; now wait for it to be drawn
        } else if (shoot == 0 && Shutter.frames >= mark + FRAMES) {
            photograph(progress);
            release();
        }

        if (shoot < 0) regionPhoto(mc, progress);
    }

    /** Once in a new region, wait for a quiet moment in daylight under open sky, then photograph the view. */
    private static void regionPhoto(Minecraft mc, Progress progress) {
        if (hidden) {                                             // the HUD is off for this shot
            if (Shutter.frames >= mark + FRAMES) {
                Photos.take(progress.id(), "region_" + here, 0.9, 0, 0.48, 288, 144);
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

    private static void hud(GuiGraphicsExtractor g, float partial) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || (shoot >= 0)) return;           // keep our own text out of the photograph
        if (flash > 0) g.fill(0, 0, g.guiWidth(), g.guiHeight(), flash * 20 << 24 | 0xffffff);
        int cx = g.guiWidth() / 2, y = g.guiHeight() - 34;
        boolean scoping = mc.player.isScoping(), done = focus.ticks() >= focus.need();
        if (scoping && !focus.species().isEmpty()) marker(g, partial, done ? 0xffffe29a : 0xd0ffffff);
        if (doneFor > 0 && !doneName.isEmpty()) {
            String key = newRecord ? "elysium_guide.recorded" : "elysium_guide.known";
            g.centeredText(mc.font, Component.translatable(key, name(doneName)), cx, y, newRecord ? 0xffffe29a : 0xffd8d8d8);
            if (told) g.centeredText(mc.font, Component.translatable("elysium_guide.told"), cx, y + 11, 0xffffe29a);
            for (int i = 0; i < earned.size(); i++) GuideScreen.hint(g, earned.get(i), cx - earned.size() * 9 + i * 18 + 1, y - 19, 16, 0xffffe29a);
        } else if (scoping && !focus.species().isEmpty()) {
            Component label = focus.known() ? name(focus.species())
                    : Component.translatable(focus.animal() ? "elysium_guide.observing.animal" : "elysium_guide.observing.plant");
            g.centeredText(mc.font, label, cx, y - 2, 0xffffffff);
            if (focus.animal() && done && Photos.get(progress().id(), focus.species()) == null)
                g.centeredText(mc.font, Component.translatable("elysium_guide.snap", PHOTO.getTranslatedKeyMessage()), cx, y + 9, 0xffb8b8b8);
            if (done) return;
            g.fill(cx - 31, y + 9, cx + 31, y + 13, 0xa0000000);
            g.fill(cx - 30, y + 10, cx - 30 + 60 * focus.ticks() / focus.need(), y + 12, 0xffffe29a);
        }
    }

    /** The margin drawings of the parts just learned. */
    private static List<String> icons(String species, int parts) {
        Guide.Species s = Guide.page(species, 0);
        return s == null ? List.of() : java.util.stream.IntStream.of(Study.WHERE, Study.WHEN, Study.DOING).filter(b -> (parts & b) != 0).boxed()
                .flatMap(b -> Study.of(s).icons(b).stream()).toList();
    }

    /** Corner brackets around whatever is being observed. */
    private static void marker(GuiGraphicsExtractor g, float partial, int colour) {
        double[] at = project(where(focus.species(), focus.entity(), focus.point(), partial), partial);
        if (at == null) return;
        int h = g.guiHeight();
        int x = (int) (g.guiWidth() / 2.0 + at[0] * h), y = (int) (h / 2.0 + at[1] * h);
        int r = (int) Math.max(6, Math.min(h / 7.0, focus.size() / at[2] / at[3] / 2 * h + 2));
        int arm = Math.max(3, r / 3);
        for (int sx : new int[]{-1, 1}) {
            for (int sy : new int[]{-1, 1}) {
                int px = x + sx * r, py = y + sy * r;
                g.fill(Math.min(px, px - sx * arm), py, Math.max(px, px - sx * arm) + 1, py + 1, colour);
                g.fill(px, Math.min(py, py - sy * arm), px + 1, Math.max(py, py - sy * arm) + 1, colour);
            }
        }
    }

    /** A species' name: its page's, or without one, the game's name for the animal or plant block. */
    static Component name(String id) {
        Guide.Species s = Guide.page(id, 0);
        if (s != null && !s.name().isEmpty()) return Component.literal(s.name());
        Identifier key = Identifier.parse(id);
        var block = BuiltInRegistries.BLOCK.getOptional(key);
        if (block.isPresent()) return block.get().getName();
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(key);
        return type.map(t -> t.getDescription()).orElse(Component.literal(id));
    }
}
