package dev.elysium.pottery.client;

import dev.elysium.pottery.ElysiumPottery;
import dev.elysium.pottery.GlazeBenchBlock;
import dev.elysium.pottery.PotBlock;
import dev.elysium.pottery.WheelBlock;
import dev.elysium.pottery.WheelEntity;
import dev.elysium.pottery.mixin.SpecialModels;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;

public final class ElysiumPotteryClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        BlockEntityRendererRegistry.register(ElysiumPottery.POT_ENTITY, PotRenderer::new);
        BlockEntityRendererRegistry.register(ElysiumPottery.WHEEL_ENTITY, WheelRenderer::new);
        BlockEntityRendererRegistry.register(ElysiumPottery.FIREBOX_ENTITY, FireboxRenderer::new);
        BlockEntityRendererRegistry.register(ElysiumPottery.SPY_ENTITY, SpyRenderer::new);
        SpecialModels.elysium$types().put(ElysiumPottery.id("pot"), PotItemRenderer.Unbaked.CODEC);
        PotBlock.paint = (palette, e) -> { Minecraft mc = Minecraft.getInstance(); if (mc.player == null) return; HeldPalette held = HeldPalette.of(palette); if (held != null) mc.gui.setScreen(new PaintScreen(e, held, mc.player.position())); };
        GlazeBenchBlock.open = pos -> Minecraft.getInstance().gui.setScreen(new MixScreen(pos));
        WheelBlock.sit = (level, pos) -> {
            Minecraft mc = Minecraft.getInstance();
            if (level.getBlockEntity(pos) instanceof WheelEntity w && w.pot() != null && mc.player != null) mc.gui.setScreen(new ThrowScreen(w, mc.player.position()));
        };
    }
}
