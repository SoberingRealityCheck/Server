package dev.elysium.pottery.client;

import dev.elysium.pottery.ThrowPayload;
import dev.elysium.pottery.WheelEntity;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.clay.Throwing;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Sitting at the wheel. The world stays in view and the mouse is a hand on the clay: sideways moves the wall in or out where it
 * is held, and the rim also goes up and down.
 */
public final class ThrowScreen extends CloseUp {
    private static final float BACK = 1.85f, OVER = 1.15f;

    private final WheelEntity wheel;
    private final Throwing clay;
    private int handle;
    private dev.elysium.pottery.Vessel vessel;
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

    @Override protected void init() {
        int y = height - 28, w = 84, x = width / 2 - (4 * w + 12) / 2;
        addRenderableWidget(Button.builder(Component.translatable("gui.elysium_pottery.again"), b -> { clay.again(); touched = true; show(); }).bounds(x, y, w, 20).build());
        addRenderableWidget(Button.builder(handleText(), b -> { handle = (handle + 1) % 3; b.setMessage(handleText()); touched = true; show(); }).bounds(x + w + 4, y, w, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.elysium_pottery.lift"), b -> { send(true); sent = null; onClose(); }).bounds(x + 3 * w + 12, y, w, 20).build());
        addRenderableWidget(Button.builder(vesselText(), b -> { vessel = dev.elysium.pottery.Vessel.of(vessel.ordinal() + 1); b.setMessage(vesselText()); }).bounds(x + 2 * w + 8, y, w, 20).build());
        show();
    }
    private Component vesselText() { return Component.translatable("vessel.elysium_pottery." + vessel.getSerializedName()); }
    private Component handleText() { return Component.translatable("gui.elysium_pottery.handles." + handle); }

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
        if (super.mouseClicked(e, twice)) return true;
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
        if (!touched) g.centeredText(font, Component.translatable("gui.elysium_pottery.hint"), width / 2, height - 42, 0xFFFFFFFF);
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
        if (sent != null && wheel.pot() != null && !wheel.isRemoved()) send(false);
        wheel.hands = null;
    }
}
