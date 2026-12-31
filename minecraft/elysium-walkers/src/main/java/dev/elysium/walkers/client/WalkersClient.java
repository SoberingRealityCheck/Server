package dev.elysium.walkers.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.elysium.walkers.ElysiumWalkers;
import dev.elysium.walkers.PilotPayload;
import dev.elysium.walkers.PilotSeat;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.chat.Component;

/** The pilot's own keys. Everything vanilla already sends (walking, sprinting, jumping) is read on the server. */
public final class WalkersClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(ElysiumWalkers.id("walkers"));
    private static final KeyMapping GEAR_UP = key("gear_up", InputConstants.KEY_RBRACKET), GEAR_DOWN = key("gear_down", InputConstants.KEY_LBRACKET),
            CRAB = key("crab", InputConstants.KEY_C), RAISE = key("raise", InputConstants.KEY_PAGEUP), LOWER = key("lower", InputConstants.KEY_PAGEDOWN),
            LEAN = key("lean", InputConstants.KEY_LALT);
    private int gear = 3;
    private boolean crab, leaning, seated;
    private float yaw, pitch;
    private PilotPayload sent;

    private static KeyMapping key(String name, int key) { return new KeyMapping("key.elysium_walkers." + name, InputConstants.Type.KEYSYM, key, CATEGORY); }

    @Override public void onInitializeClient() {
        for (KeyMapping k : new KeyMapping[]{GEAR_UP, GEAR_DOWN, CRAB, RAISE, LOWER, LEAN}) KeyMappingHelper.registerKeyMapping(k);
        EntityRendererRegistry.register(ElysiumWalkers.SEAT, NoopRenderer::new);
        LevelRenderEvents.COLLECT_SUBMITS.register(Cords::draw);
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft mc) {
        int up = 0, crabbed = 0;
        while (GEAR_UP.consumeClick()) up++;
        while (GEAR_DOWN.consumeClick()) up--;
        while (CRAB.consumeClick()) crabbed++;
        if (mc.player == null || !(mc.player.getVehicle() instanceof PilotSeat)) { seated = false; return; }
        if (!seated) {
            seated = true;
            crab = false;
            sent = null;
            mc.player.sendOverlayMessage(Component.translatable("message.elysium_walkers.keys", GEAR_DOWN.getTranslatedKeyMessage(), GEAR_UP.getTranslatedKeyMessage(),
                    LOWER.getTranslatedKeyMessage(), RAISE.getTranslatedKeyMessage(), LEAN.getTranslatedKeyMessage(), CRAB.getTranslatedKeyMessage()));
        }
        if (up != 0) {
            gear = Math.clamp(gear + up, 1, 5);
            mc.player.sendOverlayMessage(Component.translatable("message.elysium_walkers.gear", gear));
        }
        if ((crabbed & 1) == 1) {
            crab = !crab;
            mc.player.sendOverlayMessage(Component.translatable("message.elysium_walkers.crab_" + (crab ? "on" : "off")));
        }
        if (LEAN.isDown() != leaning) {
            leaning = !leaning;
            yaw = mc.player.getYRot();
            pitch = mc.player.getXRot();
        }
        float ahead = leaning ? (float) Math.toRadians(mc.player.getXRot() - pitch) * 0.7F : 0, over = leaning ? (float) Math.toRadians(mc.player.getYRot() - yaw) * 0.7F : 0;
        PilotPayload now = new PilotPayload(gear, crab, RAISE.isDown(), LOWER.isDown(), ahead, over);
        if (!now.equals(sent)) ClientPlayNetworking.send(sent = now);
    }
}
