package dev.elysium.mounts.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.elysium.mounts.ElysiumMounts;
import dev.elysium.mounts.Reins;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.animal.equine.HorseModel;
import net.minecraft.client.renderer.entity.HorseRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HorseRenderState;
import net.minecraft.network.chat.Component;

public final class ElysiumMountsClient implements ClientModInitializer {
    private static final KeyMapping.Category RIDING = KeyMapping.Category.register(ElysiumMounts.id("riding"));
    static final KeyMapping WHISTLE = new KeyMapping("key.elysium_mounts.whistle", InputConstants.Type.KEYSYM, InputConstants.KEY_Z, RIDING);
    private static boolean told, was;

    @SuppressWarnings({"unchecked", "rawtypes"})     // the horse's model is made for every equine's state, which the helper's type cannot say
    private static void pack(HorseRenderer horse, LivingEntityRenderLayerRegistrationCallback.RegistrationHelper helper) {
        helper.register((RenderLayer) new Tack<HorseRenderState, HorseModel>(horse, "horse_bags", Tack::bags));
    }

    @Override
    public void onInitializeClient() {
        KeyMappingHelper.registerKeyMapping(WHISTLE);
        Reins.HELD[0] = Rider.ME;
        Gauge.register();
        ClientPlayNetworking.registerGlobalReceiver(ElysiumMounts.Patted.TYPE, (p, ctx) -> { Gauge.patted(p.counted()); Nod.start(p.counted()); });
        EntityRendererRegistry.register(ElysiumMounts.ELK, ElkRenderer::new);
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof HorseRenderer horse) pack(horse, helper);
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean whistle = false;
            while (WHISTLE.consumeClick()) whistle = true;
            Rider.ME.tick(mc);
            Gait.tick(mc, Rider.ME);
            Gauge.tick(Rider.ME);
            Nod.tick();
            if (mc.player == null) return;
            if (whistle && Rider.ME.riding()) Rider.ME.pat();
            else if (whistle && !mc.player.isPassenger()) ClientPlayNetworking.send(new ElysiumMounts.Whistle());
            // Once a session, what the keys do; under the names the player has given them. The game's own line on getting off comes first.
            boolean riding = Rider.ME.riding();
            if (riding && !told && Rider.ME.mount().tickCount % 20 == 0 && mc.player.getVehicle() != null && was) {
                told = true;
                mc.player.sendOverlayMessage(Component.translatable("elysium_mounts.keys", mc.options.keySprint.getTranslatedKeyMessage(), mc.options.keyDown.getTranslatedKeyMessage(), WHISTLE.getTranslatedKeyMessage()));
            }
            was = riding && mc.player.getVehicle().hasPassenger(mc.player);
        });
    }
}
