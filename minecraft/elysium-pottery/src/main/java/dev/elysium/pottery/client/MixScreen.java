package dev.elysium.pottery.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.elysium.pottery.ElysiumPottery;
import dev.elysium.pottery.Glazing;
import dev.elysium.pottery.MixPayload;
import dev.elysium.pottery.clay.Clay;
import dev.elysium.pottery.clay.Coat;
import dev.elysium.pottery.clay.Firing;
import dev.elysium.pottery.clay.Glaze;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.clay.Shape;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/**
 * The glazing bench. Jars show the materials the player carries; a click spoons one into the bowl, a right click takes it back.
 * Three test tiles show how the mix would come out of a clear, a hazy and a sealed kiln, by the same sums that colour pots.
 */
public final class MixScreen extends Screen {
    private static final Identifier ART = ElysiumPottery.id("textures/gui/glaze.png"), BENCH = ElysiumPottery.id("textures/gui/bench.png");
    private static final int ROW = 8, STEP = 30, TILE_W = 24, TILE_H = 30;
    private static final float[] SMOKE = {.05f, .5f, .92f};

    private final BlockPos bench;
    private final List<Item> materials = Glazing.materials();
    private final byte[] amounts = new byte[materials.size()];
    private final DynamicTexture[] tiles = new DynamicTexture[3];
    private int x, y, color;
    private double mouseX, mouseY;
    private boolean stale = true;
    private long stirred;

    public MixScreen(BlockPos bench) { super(Component.translatable("block.elysium_pottery.glazing_bench")); this.bench = bench; }

    @Override protected void init() {
        x = width / 2 - 150; y = Math.max(2, height / 2 - 108);
        for (int i = 0; i < 3; i++) if (tiles[i] == null) {
            int n = i;
            tiles[i] = new DynamicTexture(() -> "pottery test tile " + n, new NativeImage(TILE_W, TILE_H, true));
            minecraft.getTextureManager().register(tile(i), tiles[i]);
        }
        GLFW.glfwSetInputMode(minecraft.getWindow().handle(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
    }
    private static Identifier tile(int i) { return ElysiumPottery.id("test_tile/" + i); }

    private int total() { int n = 0; for (byte b : amounts) n += b; return n; }
    private boolean free() { return minecraft.player.hasInfiniteMaterials(); }
    private int left(int i) { return free() ? 64 : MixPayload.count(minecraft.player.getInventory(), materials.get(i)) - amounts[i]; }
    private boolean ready() { return total() > 0 && (free() || MixPayload.count(minecraft.player.getInventory(), Items.BOWL) > 0); }

    private int jarX(int i) { int in = Math.min(ROW, materials.size() - i / ROW * ROW); return width / 2 - in * STEP / 2 + i % ROW * STEP + 2; }
    private int jarY(int i) { return y + 4 + i / ROW * 42; }
    private int jar(double mx, double my) { for (int i = 0; i < amounts.length; i++) if (mx >= jarX(i) && mx < jarX(i) + 26 && my >= jarY(i) && my < jarY(i) + 32) return i; return -1; }
    private boolean bowl(double mx, double my) { return mx >= x + 62 && mx < x + 146 && my >= y + 138 && my < y + 190; }
    private boolean sponge(double mx, double my) { return mx >= x + 8 && mx < x + 44 && my >= y + 166 && my < y + 192; }
    private int tileAt(double mx, double my) { for (int i = 0; i < 3; i++) if (mx >= x + 184 + i * 38 && mx < x + 216 + i * 38 && my >= y + 146 && my < y + 186) return i; return -1; }

    private void sound(SoundEvent s, float pitch) { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, .6f)); }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        mouseX = e.x(); mouseY = e.y();
        int jar = jar(mouseX, mouseY);
        if (jar >= 0) {
            boolean back = e.button() == 1;
            if (back ? amounts[jar] > 0 : left(jar) > 0 && total() < MixPayload.MOST) {
                amounts[jar] += back ? -1 : 1;
                stale = true; stirred = Util.getMillis();
                sound(back ? SoundEvents.SAND_BREAK : SoundEvents.SAND_PLACE, 1.2f + .05f * total());
            }
        } else if (sponge(mouseX, mouseY) && total() > 0) {
            Arrays.fill(amounts, (byte) 0); stale = true;
            sound(SoundEvents.SLIME_BLOCK_HIT, 1.4f);
        } else if (bowl(mouseX, mouseY) && ready()) {
            ClientPlayNetworking.send(new MixPayload(bench, amounts.clone()));
            Arrays.fill(amounts, (byte) 0); stale = true;
        }
        return true;
    }
    @Override public void mouseMoved(double mx, double my) { mouseX = mx; mouseY = my; }
    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) { mouseX = e.x(); mouseY = e.y(); return true; }

    /** Two sides of a small straight pot, glazed most of the way down, make a tile. */
    private void fire() {
        stale = false;
        boolean any = total() > 0;
        Glaze glaze = any ? Glazing.mix(MixPayload.stacks(amounts)) : null;
        color = any ? Glazing.color(glaze) : 0x8E7F70;
        byte[] radii = new byte[TILE_H / 2 + 1];
        Arrays.fill(radii, (byte) 15);
        for (int i = 0; i < 3; i++) {
            Shape s = new Shape(new Pot(radii, 0, Clay.BUFF, 1207 + 31 * Arrays.hashCode(amounts), new int[0], any ? List.of(new Coat(glaze, .62f, .04f, .3f, 1, true, 1.1f)) : List.of(), new Firing(.78f, SMOKE[i], 0, .6f)), 2);
            NativeImage image = tiles[i].getPixels();
            int side = 0;
            for (Shape.Panel p : s.panels) {
                if (p.part != Shape.Part.OUT) continue;
                int level = side / Shape.SIDES, at = side++ % Shape.SIDES;
                if (at > 1) continue;
                int u = Math.round(p.uv[0][0]), v = Math.round(p.uv[0][1]);
                for (int b = 0; b < 2; b++) for (int a = 0; a < TILE_W / 2; a++) image.setPixel(at * TILE_W / 2 + a, TILE_H - 2 - 2 * level + b, s.color[(v + b) * s.size + u + a]);
            }
            tiles[i].upload();
        }
    }

    private static void art(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h, int color) { g.blit(RenderPipelines.GUI_TEXTURED, ART, x, y, u, v, w, h, 256, 128, color); }

    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partial) { g.fill(0, 0, width, height, 0xB4100A06); }
    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        if (stale) fire();
        super.extractRenderState(g, mx, my, partial);
        int over = jar(mouseX, mouseY);
        for (int r = 0; r * ROW < amounts.length; r++) art(g, width / 2 - 128, y + 35 + r * 42, 0, 0, 256, 10, -1);
        for (int i = 0; i < amounts.length; i++) {
            int jx = jarX(i), jy = jarY(i) - (i == over ? 2 : 0), left = left(i);
            art(g, jx, jy, 0, 16, 26, 32, -1);
            g.item(new ItemStack(materials.get(i)), jx + 5, jy + 11);
            art(g, jx, jy, left > 0 ? 28 : 56, 16, 26, 32, -1);                                     // the glass over it, clouded when there is none
            for (int k = 0; k < amounts[i]; k++) g.fill(jx + 2 + k * 3, jy + 33, jx + 4 + k * 3, jy + 35, 0xFFF0CE78);
        }
        g.blit(RenderPipelines.GUI_TEXTURED, ElysiumPottery.id("textures/gui/wheel_board.png"), width / 2 - 178, y + 165, 0, 0, 180, 48, 192, 48, -1);
        g.blit(RenderPipelines.GUI_TEXTURED, ElysiumPottery.id("textures/gui/bench_board.png"), width / 2 - 3, y + 165, 2, 0, 178, 48, 192, 48, -1);
        g.blit(RenderPipelines.GUI_TEXTURED, BENCH, x + 8, y + 168 - (sponge(mouseX, mouseY) ? 2 : 0), 0, 192, 36, 24, 256, 256, -1);
        int lift = bowl(mouseX, mouseY) && ready() ? 2 : 0, frame = Util.getMillis() - stirred < 1400 ? (int) ((Util.getMillis() - stirred) / 90 % 4) : 0;
        art(g, x + 62, y + 142 - lift, 88, 16, 84, 48, -1);
        if (total() > 0) { art(g, x + 62, y + 142 - lift, 172, 16, 84, 24, 0xFF000000 | color); art(g, x + 62, y + 142 - lift, 84 * (frame % 2), 72 + 24 * (frame / 2), 84, 24, 0x70FFFFFF); }
        for (int k = 0; k < MixPayload.MOST; k++) g.fill(x + 89 + k * 4, y + 178 - lift, x + 91 + k * 4, y + 180 - lift, k < total() ? 0xFFF0CE78 : 0x60201008);
        for (int i = 0; i < 3; i++) {
            int tx = x + 184 + i * 38, ty = y + 146;
            g.blit(RenderPipelines.GUI_TEXTURED, BENCH, tx, ty, 40, 192, 32, 40, 256, 256, 0xFFC9A37C);
            g.blit(RenderPipelines.GUI_TEXTURED, tile(i), tx + 4, ty + 8, 0, 0, TILE_W, TILE_H - 2, TILE_W, TILE_H, -1);
            for (int k = 0; k < (i == 2 ? 3 : i); k++) art(g, tx + 16 - (i == 2 ? 14 : 5) + k * 9, ty - 9 - k % 2 * 3, 220, 48, 10, 8, -1);
        }
        label(g, over);
        art(g, (int) mouseX - 2, (int) mouseY - 22, 176, 48, 20, 24, -1);
        if (total() > 0) art(g, (int) mouseX - 2, (int) mouseY - 22, 198, 48, 20, 24, 0xFF000000 | color);
    }

    private void label(GuiGraphicsExtractor g, int jar) {
        Component text = null;
        int tile = tileAt(mouseX, mouseY);
        if (jar >= 0) text = Component.translatable("gui.elysium_pottery.jar", new ItemStack(materials.get(jar)).getHoverName(), does(materials.get(jar)));
        else if (tile >= 0) text = Component.translatable("gui.elysium_pottery.tile." + tile);
        else if (sponge(mouseX, mouseY)) text = Component.translatable("gui.elysium_pottery.rinse");
        else if (bowl(mouseX, mouseY) && total() > 0) text = Component.translatable(ready() ? "gui.elysium_pottery.take" : "gui.elysium_pottery.no_bowl");
        else if (total() == 0) text = Component.translatable("gui.elysium_pottery.mix_hint");
        if (text != null) g.centeredText(font, text, width / 2, y + 96, 0xFFFFFFFF);
    }
    /** The one or two things a material does most. */
    private static Component does(Item item) {
        List<String> parts = Glazing.does(item);
        Component first = Component.translatable("gui.elysium_pottery.does." + parts.getFirst());
        return parts.size() == 1 ? first : Component.translatable("gui.elysium_pottery.does", first, Component.translatable("gui.elysium_pottery.does." + parts.get(1)));
    }

    @Override public void removed() {
        GLFW.glfwSetInputMode(minecraft.getWindow().handle(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
        for (int i = 0; i < 3; i++) { minecraft.getTextureManager().release(tile(i)); tiles[i] = null; }
    }
    @Override public void tick() { if (minecraft.player == null || !minecraft.player.isWithinBlockInteractionRange(bench, 2)) onClose(); }
    @Override public boolean isPauseScreen() { return false; }
}
