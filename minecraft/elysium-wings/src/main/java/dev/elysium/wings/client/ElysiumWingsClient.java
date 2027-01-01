package dev.elysium.wings.client;

import dev.elysium.gear.client.Walls;
import dev.elysium.wings.Hover;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;

import java.util.Map;
import java.util.WeakHashMap;

public final class ElysiumWingsClient implements ClientModInitializer {
    private static final Map<net.minecraft.world.entity.player.Player, Hum> HUMS = new WeakHashMap<>();
    private static boolean was;

    @Override
    public void onInitializeClient() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> players) helper.register(new FourWingsLayer(players));
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            steer(mc.player);
            Flight.tick(mc);
            hum(mc);
        });
    }

    /** Double-tapping jump is the game's own switch for flying. Switched off in the air, the wings open to glide instead of letting go. */
    private static void steer(LocalPlayer p) {
        if (p == null || !Hover.lent(p)) {
            was = false;
            return;
        }
        boolean flying = p.getAbilities().flying;
        if (flying && (p.isUnderWater() || !was && Walls.kicked())) {    // one press kicks off a wall or hovers, not both
            p.getAbilities().flying = flying = false;
            p.onUpdateAbilities();
        } else if (was && !flying && Hover.worn(p) && !p.onGround() && !p.isShiftKeyDown() && p.tryToStartFallFlying()) {
            p.connection.send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
        }
        was = flying;
    }

    private static void hum(Minecraft mc) {
        if (mc.level == null || mc.isPaused()) return;
        for (var p : mc.level.players()) {
            if (!Flight.hovering(p) || p.distanceToSqr(mc.gameRenderer.mainCamera().position()) > Hum.HEARD * Hum.HEARD) continue;
            Hum now = HUMS.get(p);
            if (now != null && !now.isStopped() && mc.getSoundManager().isActive(now)) continue;
            HUMS.put(p, now = new Hum(p));
            mc.getSoundManager().play(now);
        }
    }
}
