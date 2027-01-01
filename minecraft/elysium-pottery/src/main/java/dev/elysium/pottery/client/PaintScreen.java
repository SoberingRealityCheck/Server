package dev.elysium.pottery.client;

import dev.elysium.pottery.PaintPayload;
import dev.elysium.pottery.PotCodec;
import dev.elysium.pottery.PotEntity;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.clay.Shape;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Painting on a pot with the palette's colours. Dragging on it paints, dragging beside it turns it, the wheel changes the brush. */
public final class PaintScreen extends CloseUp {
    private static final int SWATCH = 16;
    private final PotEntity entity;
    private final Shape shape;
    /** Where the middle of each texel that can be painted is, x, y, z, in pixels. */
    private final float[] places;
    private final List<Integer> colors;
    private final float facing;
    private final int[] before;
    private int[] paint;
    private int color, brush = 1;
    private boolean painting, turning, changed, dirty;
    private double lastX, lastY;
    /** How far the player has turned it, in degrees. */
    public float spin;

    public PaintScreen(PotEntity e, List<Integer> colors, Vec3 from) {
        super(Component.translatable("gui.elysium_pottery.paint"), Vec3.atBottomCenterOf(e.getBlockPos()).add(e.x() / 16, 0, e.z() / 16), from, .75f + e.pot().height() / 20f, .3f + e.pot().height() / 24f, e.pot().height() / 32f);
        entity = e;
        this.colors = colors;
        shape = new Shape(e.pot(), 2);
        places = shape.places();
        paint = e.pot().paint().length == shape.painted ? e.pot().paint().clone() : new int[shape.painted];
        before = paint.clone();
        facing = (float) Math.toRadians(180 - yaw() - e.turn());
    }

    boolean on(PotEntity e) { return e == entity; }
    private int columns() { return 2; }
    /** The swatch under the mouse: a colour, colors.size() for the one that wipes, or -1. */
    private int swatch(double x, double y) {
        int n = colors.size() + 1, rows = (n + 1) / columns(), top = height / 2 - rows * SWATCH / 2, c = (int) Math.floor((x - 12) / SWATCH), r = (int) Math.floor((y - top) / SWATCH), i = r * columns() + c;
        return c < 0 || c >= columns() || r < 0 || i >= n ? -1 : i;
    }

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
        int value = color >= colors.size() ? 0 : 0xF0000000 | colors.get(color);
        float reach = brush == 1 ? 0 : brush * .32f, least = Float.MAX_VALUE;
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
        int s = swatch(mouseX, mouseY);
        if (s >= 0) { color = s; return true; }
        painting = e.button() == 0 && touch(mouseX, mouseY) != null;
        turning = !painting;
        if (painting) stroke(mouseX, mouseY, mouseX, mouseY);
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        mouseX = e.x(); mouseY = e.y();
        if (painting) stroke(lastX, lastY, mouseX, mouseY);
        if (turning) spin += (float) (mouseX - lastX) * .9f;
        lastX = mouseX; lastY = mouseY;
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) { painting = turning = false; return true; }
    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) { brush = Math.clamp(brush + (int) Math.signum(sy), 1, 6); return true; }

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
        int n = colors.size() + 1, rows = (n + 1) / columns(), top = height / 2 - rows * SWATCH / 2;
        for (int i = 0; i < n; i++) {
            int x = 12 + i % columns() * SWATCH, y = top + i / columns() * SWATCH;
            if (i == color) g.fill(x, y, x + SWATCH, y + SWATCH, 0xFFFFFFFF);
            g.fill(x + 1, y + 1, x + SWATCH - 1, y + SWATCH - 1, 0xFF2A1F18);
            if (i < colors.size()) g.fill(x + 2, y + 2, x + SWATCH - 2, y + SWATCH - 2, 0xFF000000 | colors.get(i));
            else for (int k = 3; k < SWATCH - 3; k++) { g.fill(x + k, y + k, x + k + 1, y + k + 1, 0xFFE0D6C4); g.fill(x + SWATCH - 1 - k, y + k, x + SWATCH - k, y + k + 1, 0xFFE0D6C4); }
        }
        for (int i = 1; i <= 6; i++) g.fill(12 + i * 4, top + rows * SWATCH + 10 - i / 2, 15 + i * 4, top + rows * SWATCH + 10 + (i + 1) / 2, i <= brush ? 0xFFFFFFFF : 0x60FFFFFF);
        if (!changed) g.centeredText(font, Component.translatable(colors.isEmpty() ? "gui.elysium_pottery.no_paint" : "gui.elysium_pottery.paint_hint"), width / 2, height - 24, 0xFFFFFFFF);
    }

    @Override public void removed() {
        super.removed();
        if (changed && !entity.isRemoved() && entity.pot() != null) {                              // someone else may have painted on it meanwhile
            int[] now = entity.pot().paint();
            if (now.length == paint.length) for (int i = 0; i < paint.length; i++) if (paint[i] == before[i]) paint[i] = now[i];
            ClientPlayNetworking.send(new PaintPayload(entity.getBlockPos(), Arrays.stream(paint).allMatch(c -> c == 0) ? new byte[0] : PotCodec.pack(paint)));
        }
        if (entity.hands != null && entity.pot() != null) { Pot h = entity.hands; entity.hands = null; entity.expect(h); }
    }
}
