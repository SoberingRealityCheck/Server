package dev.elysium.kitchen.client;

import dev.elysium.kitchen.ElysiumKitchen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.network.chat.Component;

/** Names the flavor of an ingredient whose own label doesn't: a raw carrot, or herbs, which show their species instead. */
public final class ElysiumKitchenClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            Component flavor = ElysiumKitchen.untold(stack);
            if (flavor == null) return;
            int at = Math.min(1, lines.size());
            if (at < lines.size() && lines.get(at).getString().matches("[\ue030\ue032]+.*")) at++;       // under the hearts
            lines.add(at, flavor);
        });
    }
}
