package dev.elysium.pottery.client;

import dev.elysium.pottery.PaintPayload;
import dev.elysium.pottery.PotCodec;
import dev.elysium.pottery.PotEntity;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.clay.Shape;
import java.util.Arrays;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * Painting on a pot at a potter's bench, with Joy of Painting's palette on one side and brushes on the other. Dragging on the
 * pot paints, dragging beside it turns it, the mouse wheel takes the next brush.
 */
public final class PaintScreen extends CloseUp {
    private final PotEntity entity;
    private final Shape shape;
    /** Where the middle of each texel that can be painted is, x, y, z, in pixels. */
    private final float[] places;
    private final HeldPalette palette;
    private final Workbench bench;
    private SoundInstance stroke;
    private final float facing;
    private final int[] before;
    private int[] paint;
    /** Kept from pot to pot; -1 is the sponge. */
    private static int brush = 1;
    private boolean painting, turning, mixing, changed, dirty;
    private double lastX, lastY;
    /** How far the player has turned it, in degrees. */
    public float spin;

    public PaintScreen(PotEntity e, HeldPalette palette, Vec3 from) {
        super(Component.translatable("gui.elysium_pottery.paint"), Vec3.atBottomCenterOf(e.getBlockPos()).add(e.x() / 16, 0, e.z() / 16), from, .75f + e.pot().height() / 20f, .3f + e.pot().height() / 24f, e.pot().height() / 32f);
        entity = e;
        this.palette = palette;
        bench = new Workbench(e.pot().seed());
        shape = new Shape(e.pot(), 2);
        places = shape.places();
        paint = e.pot().paint().length == shape.painted ? e.pot().paint().clone() : new int[shape.painted];
        before = paint.clone();
        facing = (float) Math.toRadians(180 - yaw() - e.turn());
    }

    boolean on(PotEntity e) { return e == entity; }
    @Override protected void init() {
        palette.lay(width, height, 4, Math.max(2, height - HeldPalette.HEIGHT - 6));
        bench.place(width, height);
        cursor(false);
    }
    /** The brush takes the place of the mouse pointer. */
    private void cursor(boolean shown) { GLFW.glfwSetInputMode(minecraft.getWindow().handle(), GLFW.GLFW_CURSOR, shown ? GLFW.GLFW_CURSOR_NORMAL : GLFW.GLFW_CURSOR_HIDDEN); }
    private void sound(String name, float volume) { BuiltInRegistries.SOUND_EVENT.get(Identifier.fromNamespaceAndPath("xercapaint", name)).ifPresent(e -> minecraft.getSoundManager().play(SimpleSoundInstance.forUI(e.value(), .9f + .2f * minecraft.level.getRandom().nextFloat(), volume))); }
    private void take(int next) { if (next != brush) { brush = next; minecraft.getSoundManager().play(SimpleSoundInstance.forUI(next < 0 ? SoundEvents.SLIME_BLOCK_HIT : SoundEvents.BAMBOO_WOOD_HIT, 1.5f, .25f)); } }

    /** The direction in the pot's own turn: the screen looks along yaw, the pot stands turned. */
    private Vector3f local(Vector3f v) { return new Vector3f(v).rotateY(facing - (float) Math.toRadians(spin)); }

    /** Where the mouse touches the outside, or null. */
    private float[] touch(double mx, double my) {
        Vector3f o = local(new Vector3f(0, over * 16, back * 16)), d = local(ray(mx, my));
        float best = Float.MAX_VALUE;
        float[] at = null;
        for (Shape.Panel p : shape.panels) {
            float[] n = p.normal;
            float dn = d.x * n[0] + d.y * n[1] + d.z * n[2];
            if (dn >= 0) continue;
            float[][] q = p.at;
            float t = ((q[0][0] - o.x) * n[0] + (q[0][1] - o.y) * n[1] + (q[0][2] - o.z) * n[2]) / dn;
            if (t <= 0 || t >= best) continue;
            float x = o.x + d.x * t, y = o.y + d.y * t, z = o.z + d.z * t;
            boolean in = true;
            for (int i = 0; i < 4 && in; i++) {
                float[] a = q[i], b = q[(i + 1) % 4];
                float ex = b[0] - a[0], ey = b[1] - a[1], ez = b[2] - a[2], wx = x - a[0], wy = y - a[1], wz = z - a[2];
                in = n[0] * (ey * wz - ez * wy) + n[1] * (ez * wx - ex * wz) + n[2] * (ex * wy - ey * wx) >= -1e-3f;
            }
            if (in) { best = t; at = p.part == Shape.Part.OUT ? new float[]{x, y, z} : null; }
        }
        return at;
    }

    private void dab(float[] at) {
        int value = brush < 0 ? 0 : 0xF0000000 | palette.rgb();
        float reach = brush < 0 ? 1.6f : brush * .36f, least = Float.MAX_VALUE;
        int nearest = -1;
        for (int i = 0; i < paint.length; i++) {
            float dx = places[i * 3] - at[0], dy = places[i * 3 + 1] - at[1], dz = places[i * 3 + 2] - at[2], d = dx * dx + dy * dy + dz * dz;
            if (d < least) { least = d; nearest = i; }
            if (d < reach * reach && paint[i] != value) { paint[i] = value; dirty = true; }
        }
        if (nearest >= 0 && paint[nearest] != value) { paint[nearest] = value; dirty = true; }
    }

    private void stroke(double x0, double y0, double x1, double y1) {
        int n = Math.max(1, (int) Math.ceil(Math.hypot(x1 - x0, y1 - y0) / 1.5));
        for (int i = 1; i <= n; i++) { float[] at = touch(x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n); if (at != null) dab(at); }
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        mouseX = lastX = e.x(); mouseY = lastY = e.y();
        painting = turning = mixing = false;
        int b = bench.brushAt(mouseX, mouseY);
        if (b >= 0) { take(b); return true; }
        if (bench.jar(mouseX, mouseY)) { take((brush + 1) % Workbench.BRUSHES); return true; }
        if (bench.sponge(mouseX, mouseY)) { take(brush < 0 ? 1 : -1); return true; }
        if (bench.on(mouseX, mouseY)) return true;
        if (palette.under(mouseX, mouseY)) {
            mixing = true;
            palette.press(e, twice);
            if (brush < 0 && palette.carrying()) brush = 1;
            return true;
        }
        float[] at = touch(mouseX, mouseY);
        if (at != null && palette.picking()) { palette.picked(seen(at)); sound("color_picker_suck", .7f); return true; }
        painting = e.button() == 0 && at != null;
        turning = !painting;
        if (painting) {
            stroke(mouseX, mouseY, mouseX, mouseY);
            BuiltInRegistries.SOUND_EVENT.get(Identifier.fromNamespaceAndPath("xercapaint", "stroke_loop")).ifPresent(s -> minecraft.getSoundManager().play(stroke = new SimpleSoundInstance(s.value().location(), SoundSource.PLAYERS, .35f, 1,
                    minecraft.level.getRandom(), true, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true)));
        }
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        mouseX = e.x(); mouseY = e.y();
        if (mixing) palette.drag(e, dx, dy);
        if (painting) stroke(lastX, lastY, mouseX, mouseY);
        if (turning) spin += (float) (mouseX - lastX) * .9f;
        lastX = mouseX; lastY = mouseY;
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) {
        if (mixing) palette.release(e);
        painting = turning = mixing = false;
        quiet();
        return true;
    }
    private void quiet() { if (stroke != null) minecraft.getSoundManager().stop(stroke); stroke = null; }
    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) { take(Math.clamp(brush + (int) Math.signum(sy), 0, Workbench.BRUSHES - 1)); return true; }

    /** The colour of the pot itself at a point, paint or clay. */
    private int seen(float[] at) {
        int i = nearest(at);
        return i >= 0 && paint[i] != 0 ? paint[i] & 0xFFFFFF : clay();
    }
    private int clay() { Pot p = entity.pot(); return p.firing() != null && p.firing().smoke() > .5f ? p.clay().smoke : p.clay().air; }
    private int nearest(float[] at) {
        int best = -1;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < paint.length; i++) {
            float dx = places[i * 3] - at[0], dy = places[i * 3 + 1] - at[1], dz = places[i * 3 + 2] - at[2], d = dx * dx + dy * dy + dz * dz;
            if (d < least) { least = d; best = i; }
        }
        return best;
    }

    @Override public void tick() {
        if (entity.isRemoved() || entity.pot() == null || minecraft.player == null || minecraft.player.isDeadOrDying()) { changed = false; onClose(); }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        if (dirty) {
            dirty = false; changed = true;
            Pot p = entity.pot(), old = entity.hands;
            entity.hands = new Pot(p.radii(), p.handle(), p.clay(), p.seed(), paint.clone(), p.coats(), p.firing());
            if (old != null) PotSkin.done(old);
        }
        super.extractRenderState(g, mx, my, partial);
        if (!changed) g.centeredText(font, Component.translatable("gui.elysium_pottery.paint_hint"), width / 2, 12, 0xFFFFFFFF);
        int rgb = palette.rgb();
        bench.draw(g, brush, rgb, clay(), mouseX, mouseY);
        palette.draw(g, mx, my, partial);
        if (palette.picking()) Workbench.dropper(g, mouseX, mouseY);
        else if (!palette.carrying()) Workbench.hand(g, brush, rgb, mouseX, mouseY);
    }

    @Override public void removed() {
        super.removed();
        cursor(true);
        quiet();
        palette.putAway();
        if (changed && !entity.isRemoved() && entity.pot() != null) {                              // someone else may have painted on it meanwhile
            int[] now = entity.pot().paint();
            if (now.length == paint.length) for (int i = 0; i < paint.length; i++) if (paint[i] == before[i]) paint[i] = now[i];
            ClientPlayNetworking.send(new PaintPayload(entity.getBlockPos(), Arrays.stream(paint).allMatch(c -> c == 0) ? new byte[0] : PotCodec.pack(paint)));
        }
        if (entity.hands != null && entity.pot() != null) { Pot h = entity.hands; entity.hands = null; entity.expect(h); }
    }
}
