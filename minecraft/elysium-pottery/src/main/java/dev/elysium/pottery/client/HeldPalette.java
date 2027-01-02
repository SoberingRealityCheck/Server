package dev.elysium.pottery.client;

import java.lang.reflect.Field;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Joy of Painting's own palette screen, laid beside the pot: its picture, its wells, its water and its mixing, which it keeps
 * on the palette by itself when it is put away. Everything goes by name, so that pottery also runs without the painting mod.
 */
final class HeldPalette {
    static final int WIDTH = 157, HEIGHT = 193;
    private static final String MOD = "xerca.xercapaint.";
    private final Screen palette;
    private final Field x, y, current, picking, color, water;

    private HeldPalette(ItemStack held) throws ReflectiveOperationException {
        Class<?> base = Class.forName(MOD + "client.BasePalette");
        var make = Class.forName(MOD + "client.GuiPalette").getDeclaredConstructor(ItemStack.class, Component.class);
        make.setAccessible(true);
        palette = (Screen) make.newInstance(held.copy(), Component.empty());
        x = field(base, "paletteX"); y = field(base, "paletteY"); current = field(base, "currentColor");
        picking = field(base, "isPickingColor"); color = field(base, "isCarryingColor"); water = field(base, "isCarryingWater");
    }
    private static Field field(Class<?> in, String name) throws ReflectiveOperationException { Field f = in.getDeclaredField(name); f.setAccessible(true); return f; }

    /** Null, and a line in the log, if the painting mod has changed too much. */
    static HeldPalette of(ItemStack held) {
        try { return new HeldPalette(held); } catch (ReflectiveOperationException | LinkageError e) { org.slf4j.LoggerFactory.getLogger("elysium_pottery").warn("The painting mod's palette has changed", e); return null; }
    }

    private <T> T get(Field f, Class<T> type) { try { return type.cast(f.get(palette)); } catch (IllegalAccessException e) { throw new IllegalStateException(e); } }
    private void set(Field f, Object to) { try { f.set(palette, to); } catch (IllegalAccessException e) { throw new IllegalStateException(e); } }

    void lay(int width, int height, double px, double py) { palette.init(width, height); set(x, px); set(y, py); }
    boolean under(double mx, double my) { double a = mx - get(x, Double.class), b = my - get(y, Double.class); return a >= 0 && a <= WIDTH && b >= 0 && b <= HEIGHT; }
    /** A drop on its way from one well to another: the palette draws that itself. */
    boolean carrying() { return get(color, Boolean.class) || get(water, Boolean.class); }
    boolean picking() { return get(picking, Boolean.class); }

    int rgb() {
        Object c = get(current, Object.class);
        try { return c == null ? 0 : (int) c.getClass().getMethod("rgbVal").invoke(c) & 0xFFFFFF; } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    /** What the eyedropper took up becomes the brush's colour. */
    void picked(int rgb) {
        try { set(current, Class.forName(MOD + "PaletteUtil$Color").getConstructor(int.class).newInstance(rgb)); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        set(picking, false);
    }

    void draw(GuiGraphicsExtractor g, int mx, int my, float partial) { palette.extractRenderState(g, mx, my, partial); }
    void press(MouseButtonEvent e, boolean twice) { palette.mouseClicked(e, twice); }
    void drag(MouseButtonEvent e, double dx, double dy) { palette.mouseDragged(e, dx, dy); }
    void release(MouseButtonEvent e) { palette.mouseReleased(e); }
    void putAway() { palette.removed(); }
}
