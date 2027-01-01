package dev.elysium.pottery.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** The colours on a Joy of Painting palette: its dyes, then what was mixed on it. Read by name, so the mod may be missing. */
final class Palette {
    private Palette() {}

    static List<Integer> colors(ItemStack palette) {
        List<Integer> out = new ArrayList<>();
        try {
            Class<?> color = Class.forName("xerca.xercapaint.PaletteUtil$Color");
            var rgb = color.getMethod("rgbVal");
            if (get(palette, "palette_basic_colors") instanceof byte[] has) {
                var f = Class.forName("xerca.xercapaint.client.BasePalette").getDeclaredField("BASIC_COLORS");
                f.setAccessible(true);
                Object[] basic = (Object[]) f.get(null);
                for (int i = 0; i < Math.min(has.length, basic.length); i++) if (has[i] > 0) out.add((int) rgb.invoke(basic[i]) & 0xFFFFFF);
            }
            Object mixed = get(palette, "palette_custom_colors");
            if (mixed != null) for (Object c : (Object[]) mixed.getClass().getField("colors").get(mixed))
                if (c != null && (int) c.getClass().getMethod("getNumberOfColors").invoke(c) > 0) out.add((int) rgb.invoke(c.getClass().getMethod("getColor").invoke(c)) & 0xFFFFFF);
        } catch (ReflectiveOperationException e) { org.slf4j.LoggerFactory.getLogger("elysium_pottery").warn("The painting mod's palette has changed", e); }
        return out;
    }

    private static Object get(ItemStack s, String name) {
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.fromNamespaceAndPath("xercapaint", name));
        return type == null ? null : s.get(type);
    }
}
