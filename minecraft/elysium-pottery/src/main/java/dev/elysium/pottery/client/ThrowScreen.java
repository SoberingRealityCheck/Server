package dev.elysium.pottery.client;

import dev.elysium.pottery.ElysiumPottery;
import dev.elysium.pottery.ThrowPayload;
import dev.elysium.pottery.Vessel;
import dev.elysium.pottery.WheelEntity;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.clay.Throwing;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Sitting at the wheel. The world stays in view and the mouse is a hand on the clay: sideways moves the wall in or out where it
 * is held, and the rim also goes up and down. Everything else is a tool on the bench: see {@link #tool}.
 */
public final class ThrowScreen extends CloseUp {
    private static final float BACK = 1.85f, OVER = 1.15f;

    private final WheelEntity wheel;
    private final Throwing clay;
    private int handle;
    private Vessel vessel;
    private boolean held, rim, touched;
    /** From the hand to the wall when it took hold, so nothing jumps. */
    private float gapOut, gapUp;
    private long drawn;
    private int since;
    private byte[] sent;

    public ThrowScreen(WheelEntity wheel, Vec3 from) {
        super(Component.translatable("gui.elysium_pottery.throw"), Vec3.atBottomCenterOf(wheel.getBlockPos()).add(0, WheelRenderer.HEAD / 16, 0), from, BACK, OVER, .26f);
        this.wheel = wheel;
        clay = Throwing.resume(wheel.balls(), wheel.pot().radii());
        handle = wheel.pot().handle();
        vessel = wheel.vessel();
        sent = clay.radii();
    }

    private static final Identifier TOOLS = ElysiumPottery.id("textures/gui/wheel.png");
    private static final int SLATE_X = 10, LUMP_X = 104, HANDLE_X = 18, WIRE_X = 82;
    private int right, top;

    @Override protected void init() {
        right = Math.max(width - 174, width / 2 + 40);
        top = height - 43;
        pointer(false);
        show();
    }

    /**
     * What on the bench the mouse is on: 0 to 2 a drawing on the slate (cup, bowl, ornament), 3 a fresh lump to start over,
     * 4 and 5 the two handles, 6 the wire that cuts the pot off the wheel; or -1.
     */
    private int tool(double x, double y) {
        if (x >= SLATE_X + 4 && x < SLATE_X + 68 && y >= top - 20 && y < top + 12) return (int) Math.clamp((x - SLATE_X - 4) / 21.4, 0, 2);
        if (x >= LUMP_X && x < LUMP_X + 30 && y >= top - 2 && y < top + 24) return 3;
        if (x >= right + HANDLE_X && x < right + HANDLE_X + 44 && y >= top - 4 && y < top + 26) return x < right + HANDLE_X + 22 ? 4 : 5;
        if (x >= right + WIRE_X && x < right + WIRE_X + 66 && y >= top && y < top + 26) return 6;
        return -1;
    }
    private static final Vessel[] DRAWN = {Vessel.CUP, Vessel.BOWL, Vessel.ORNAMENT};

    private void use(int tool) {
        var sounds = minecraft.getSoundManager();
        switch (tool) {
            case 0, 1, 2 -> { vessel = DRAWN[tool]; sounds.play(SimpleSoundInstance.forUI(SoundEvents.UI_LOOM_SELECT_PATTERN, 1.3f)); }
            case 3 -> { clay.again(); touched = true; show(); sounds.play(SimpleSoundInstance.forUI(SoundEvents.MUD_PLACE, .8f)); }
            case 4, 5 -> { handle = tool - 4 < handle ? handle - 1 : handle + 1; touched = true; show(); sounds.play(SimpleSoundInstance.forUI(SoundEvents.MUD_PLACE, 1.4f)); }
            case 6 -> { send(true); sent = null; onClose(); }
            default -> { }
        }
    }

    private static void art(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h, int color) { g.blit(RenderPipelines.GUI_TEXTURED, TOOLS, x, y, u, v, w, h, 128, 128, color); }
    private void board(GuiGraphicsExtractor g, String name, int x) { g.blit(RenderPipelines.GUI_TEXTURED, ElysiumPottery.id("textures/gui/" + name + ".png"), x, top - 1, 0, 0, 180, 48, 192, 48, -1); }

    private void bench(GuiGraphicsExtractor g) {
        int over = held ? -1 : tool(mouseX, mouseY), raw = 0xFF000000 | wheel.pot().clay().raw;
        board(g, "wheel_board", -4);
        board(g, "wheel_board_2", right);
        art(g, SLATE_X, top - 20, 0, 0, 72, 32, -1);
        for (int i = 0; i < 3; i++) if (vessel == DRAWN[i]) art(g, SLATE_X + 4 + i * 21, top - 14, 72, 0, 22, 20, -1);
        art(g, LUMP_X, top + 1 - (over == 3 ? 2 : 0), 0, 32, 30, 22, raw);
        for (int i = 0; i < 2; i++) art(g, right + HANDLE_X + 22 * i, top - (over == 4 + i ? 2 : 0), 32, 32, 16, 24, i < handle ? raw & 0x40FFFFFF : raw);       // one that is on the pot leaves its shadow
        art(g, right + WIRE_X, top + 4 - (over == 6 ? 2 : 0), 48, 32, 64, 20, -1);
        if (over >= 0) {
            Component name = Component.translatable("gui.elysium_pottery.tool." + (over == 5 ? 4 : over) + (over == 4 || over == 5 ? over - 4 < handle ? ".off" : ".on" : ""));
            int at = over < 3 ? SLATE_X + 36 : over == 3 ? LUMP_X + 15 : over < 6 ? right + HANDLE_X + 20 : right + WIRE_X + 32;
            g.centeredText(font, name, Math.clamp(at, font.width(name) / 2 + 3, width - font.width(name) / 2 - 3), top - 32, 0xFFFFFFFF);
        }
        art(g, (int) mouseX - 7, (int) mouseY - 6, held ? 24 : 0, 64, 20, 20, raw);
    }

    private void show() {
        byte[] r = clay.radii();
        Pot now = wheel.hands != null ? wheel.hands : wheel.pot();
        if (now != null && (wheel.hands == null || handle != now.handle() || !Arrays.equals(r, now.radii())))
        {
            Pot old = wheel.hands;
            wheel.hands = new Pot(r, handle, now.clay(), now.seed(), now.paint(), List.copyOf(now.coats()), null);
            if (old != null) PotSkin.done(old);
        }
    }

    /** Where the mouse is on a sheet of glass standing in the middle of the clay: pixels out from the middle, and up from the wheel head. */
    private float[] hand() {
        Vector3f ray = ray(mouseX, mouseY);
        float t = BACK / -ray.z;
        return new float[]{ray.x * t * 16, (OVER + ray.y * t) * 16};
    }

    /** The other way round: where on the screen that place is. */
    public double[] onScreen(float out, float above) {
        return onScreen(new Vector3f(out / 16, above / 16 - OVER, -BACK));
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        mouseX = e.x(); mouseY = e.y();
        int tool = tool(mouseX, mouseY);
        if (tool >= 0) { use(tool); return true; }
        if (mouseY > top && (mouseX < 176 || mouseX > right)) return true;
        float[] at = hand();
        float h = clay.height(), share = Math.clamp(at[1] / h, 0, 1);
        if (at[1] > h + 6 || at[1] < -2 || Math.abs(at[0]) > clay.radius(share) + 4) return false;
        held = true;
        rim = at[1] > h - Math.max(1.5f, h * .18f);
        gapOut = clay.radius(rim ? 1 : share) - Math.abs(at[0]);
        gapUp = h - at[1];
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) { held = false; return super.mouseReleased(e); }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        long now = Util.getNanos();
        float steps = drawn == 0 ? 0 : Math.min(3, (now - drawn) / 1e9f * 20);
        drawn = now;
        if (held && steps > 0) {
            float[] at = hand();
            float push = 1 - (float) Math.pow(.72, steps);
            if (rim) { clay.pull(at[1] + gapUp, push); clay.press(1, Math.abs(at[0]) + gapOut, push * .8f); }
            else clay.press(Math.clamp(at[1] / clay.height(), 0, 1), Math.abs(at[0]) + gapOut, push);
            touched = true;
            show();
        }
        super.extractRenderState(g, mx, my, partial);
        if (!touched) g.centeredText(font, Component.translatable("gui.elysium_pottery.hint"), width / 2, 12, 0xFFFFFFFF);
        if (wheel.pot() != null) bench(g);
    }

    @Override public void tick() {
        if (wheel.isRemoved() || wheel.pot() == null || minecraft.player == null || minecraft.player.isDeadOrDying()) { sent = null; onClose(); return; }
        if (++since % 4 == 0) send(false);
        if (held && since % 7 == 0) minecraft.player.playSound(SoundEvents.MUD_STEP, .25f, .7f + .2f * minecraft.player.getRandom().nextFloat());
    }
    private void send(boolean lift) {
        byte[] r = clay.radii();
        if (!lift && sent != null && Arrays.equals(r, sent) && wheel.pot().handle() == handle && wheel.vessel() == vessel) return;
        sent = r;
        ClientPlayNetworking.send(new ThrowPayload(wheel.getBlockPos(), r, handle, vessel, lift));
    }

    @Override public void removed() {
        super.removed();
        pointer(true);
        if (sent != null && wheel.pot() != null && !wheel.isRemoved()) send(false);
        wheel.hands = null;
    }
}
