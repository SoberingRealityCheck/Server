package dev.elysium.kitchen.client;

import dev.elysium.kitchen.Palate;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Marks an ingredient that the player has tasted with the icon of its flavor: behind its hearts, or under its name. */
public final class ElysiumKitchenClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            Component mark = Palate.mark(Minecraft.getInstance().player, stack);
            if (mark == null) return;
            if (lines.size() > 1 && lines.get(1).getString().matches("[\ue030\ue032]+")) lines.set(1, Component.empty().append(lines.get(1)).append(" ").append(mark));
            else lines.add(Math.min(1, lines.size()), mark);
        });
    }
}
