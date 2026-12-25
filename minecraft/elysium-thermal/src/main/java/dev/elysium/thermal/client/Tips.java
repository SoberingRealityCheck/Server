package dev.elysium.thermal.client;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

/** Two grey lines under the core and the glider: the only place most players will look for how they work. */
final class Tips {
    static void register() {
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            String key = switch (id) {
                case "elysium_thermal:unstable_core" -> "tooltip.elysium_thermal.core";
                case "reliable_gliders:glider" -> Glide.enabled() ? "tooltip.elysium_thermal.glider" : null;
                default -> null;
            };
            if (key == null) return;
            // under the name, above whatever other mods add
            for (int i = 1; i <= 2; i++) {
                lines.add(Math.min(i, lines.size()), Component.translatable(key + "." + i).withStyle(ChatFormatting.GRAY));
            }
        });
    }
}
