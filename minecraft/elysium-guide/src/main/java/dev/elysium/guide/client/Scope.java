package dev.elysium.guide.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.elysium.guide.ElysiumGuide;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpyglassItem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * The spyglass in the hand: one press of the use button raises it and the next lowers it, and the wheel or two keys zoom.
 * All of it is the player's own game's doing. The server sees the spyglass used and put down as ever.
 */
public final class Scope {
    /** The game's own narrowing of the view, where the zoom starts, and the tightest and widest it goes. */
    private static final float USUAL = 0.1f, CLOSE = 0.05f, WIDE = 0.33f;
    private static final double NOTCH = 0.16, KEY = 0.07, STEP = 0.2, WAITING = 0.5;    // in powers of e: a wheel's notch, a key held a tick, the most done in a tick, the most kept for later
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("elysium_guide.properties");

    private static float zoom = USUAL, saved = USUAL;
    private static double waiting;
    /** Whether the press that raised it is over; whether the one that lowered it is not; and the ticks of use last seen to be left. */
    private static boolean up, lowering;
    private static int left;
    /** Whether it was last raised here, because the minute had run out; and how many ticks a server may be out of step with us. */
    private static boolean again;
    private static final int LAG = 40;

    private static KeyMapping in, out;
    private static OptionInstance<Boolean> toggle;

    static void init() {
        Properties kept = new Properties();
        if (Files.exists(FILE)) try (var r = Files.newBufferedReader(FILE)) {
            kept.load(r);
            zoom = saved = clamp(Float.parseFloat(kept.getProperty("zoom", "" + USUAL)));
        } catch (IOException | IllegalArgumentException e) {
            ElysiumGuide.LOG.warn("could not read {}", FILE, e);
        }
        toggle = OptionInstance.createBoolean("elysium_guide.options.spyglass", OptionInstance.noTooltip(),
                (caption, on) -> Component.translatable(on ? "options.key.toggle" : "options.key.hold"),
                !"false".equals(kept.getProperty("toggle")), on -> save());
        in = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.elysium_guide.zoom_in", InputConstants.Type.KEYSYM, InputConstants.KEY_EQUALS, ElysiumGuideClient.PHOTO.getCategory()));
        out = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.elysium_guide.zoom_out", InputConstants.Type.KEYSYM, InputConstants.KEY_MINUS, ElysiumGuideClient.PHOTO.getCategory()));
    }

    private static void save() {
        Properties kept = new Properties();
        kept.setProperty("zoom", "" + (saved = zoom));
        kept.setProperty("toggle", "" + toggle.get());
        try (var w = Files.newBufferedWriter(FILE)) {
            kept.store(w, null);
        } catch (IOException e) {
            ElysiumGuide.LOG.warn("could not write {}", FILE, e);
        }
    }

    /** For the Controls screen, beside the game's own choices between holding and toggling. */
    public static OptionInstance<Boolean> option() { return toggle; }

    private static float clamp(float z) { return Math.max(CLOSE, Math.min(WIDE, z)); }

    /** What the view is narrowed by while looking through. */
    public static float zoom() { return zoom; }

    /** How much faster or slower than the game's own spyglass the view turns, so that it feels the same at every zoom. */
    public static double turning() { return looking() ? zoom / USUAL : 1; }

    private static boolean looking() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.isScoping() && mc.options.getCameraType().isFirstPerson();
    }

    /** The wheel, or two fingers on a trackpad, which sends many small steps. True if the spyglass takes it, and the hotbar should not. */
    public static boolean scrolled(double by) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || !looking()) return false;
        more(by * mc.options.mouseWheelSensitivity().get() * NOTCH);
        return true;
    }

    /** Anything past WAITING is dropped, or a trackpad would glide on long after the fingers have left it. */
    private static void more(double by) { waiting = Math.max(-WAITING, Math.min(WAITING, waiting + by)); }

    static void tick(Minecraft mc) {
        if (!looking()) {
            waiting = 0;
            if (zoom != saved) save();
            return;
        }
        if (mc.gui.screen() != null) {
            if (toggle.get()) mc.gameMode.releaseUsingItem(mc.player);      // with nothing held down, it would stay raised behind the screen
            return;
        }
        if (in.isDown()) more(KEY);
        if (out.isDown()) more(-KEY);
        double now = Math.abs(waiting) < 0.002 ? waiting : Math.max(-STEP, Math.min(STEP, waiting * 0.6));
        waiting -= now;
        zoom = clamp((float) (zoom * Math.exp(-now)));
    }

    /**
     * Whether the game should take the use button as held. With a raised spyglass that is so until it is pressed again, and
     * after that it is not until it is let go, or the same press would raise it once more.
     */
    public static boolean held(KeyMapping use, boolean down) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!toggle.get() || player == null) return down;
        if (player.isScoping()) {
            boolean pressed = false;
            while (use.consumeClick()) pressed = true;
            left = player.getUseItemRemainingTicks();
            up |= !down;
            if (!up || !pressed) return true;
            lowering = down;
            left = 0;
            return false;
        }
        up = false;
        lowering &= down;
        // The game ends any use after a minute. A server counts that minute by itself, so it may end it a little early, or end the next one just begun.
        boolean ranOut = (left > 0 && left <= LAG || again && left >= SpyglassItem.USE_DURATION - LAG)
                && (player.getMainHandItem().is(Items.SPYGLASS) || player.getOffhandItem().is(Items.SPYGLASS));
        again = ranOut;
        left = 0;
        return ranOut || down && !lowering;
    }

    private Scope() {}
}
