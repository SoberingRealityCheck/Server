package dev.elysium.sentry.client;

import dev.elysium.sentry.ElysiumSentry;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class ElysiumSentryClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ElysiumSentry.DRONE, DroneRenderer::new);
        EntityRendererRegistry.register(ElysiumSentry.SLUG, SlugRenderer::new);
        EntityRendererRegistry.register(ElysiumSentry.PET, PetDroneRenderer::new);

        // "Elysium" under the pet drone's name, whatever state it is in. The creative inventory writes it itself, but only on an untouched one
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            if (!stack.is(ElysiumSentry.PET_ITEM) || Minecraft.getInstance().gui.screen() instanceof CreativeModeInventoryScreen
                    && ItemStack.isSameItemSameComponents(stack, new ItemStack(ElysiumSentry.PET_ITEM))) return;
            lines.add(1, Component.translatableWithFallback("itemGroup.elysium_tab.elysium", "Elysium").withStyle(ChatFormatting.BLUE));
        });
    }
}
