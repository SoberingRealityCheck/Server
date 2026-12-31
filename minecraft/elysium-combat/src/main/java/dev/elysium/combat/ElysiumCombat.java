package dev.elysium.combat;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Spears worth fighting with (jab, halberd sweep, pole vault), and melee weapons that reach through grass and leaves. */
public final class ElysiumCombat implements ModInitializer {
    public static final String ID = "elysium_combat";

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    @Override
    public void onInitialize() {
        Jab.register();

        PayloadTypeRegistry.serverboundPlay().register(VaultPayload.TYPE, VaultPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VaultSeenPayload.TYPE, VaultSeenPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(VaultPayload.TYPE, (payload, context) -> vault(context.player(), payload));
    }

    /** The jump itself happens on the player's own client; the server guards the landing and lets others see the pole. */
    private static void vault(ServerPlayer p, VaultPayload payload) {
        if (!Spears.charging(p) || p.isPassenger() || p.isSpectator() || p.isInWater()
                || p.getEyePosition().distanceTo(payload.plant()) > Vault.REACH + 2 || p.isIgnoringFallDamageFromCurrentImpulse()) return;
        // like a wind charge: nothing above the take-off point counts as a fall
        p.setIgnoreFallDamageFromCurrentImpulse(true, p.position());
        p.getUseItem().hurtAndBreak(1, p, p.getUsedItemHand());
        p.level().playSound(p, p.getX(), p.getY(), p.getZ(), SoundEvents.SPEAR_WOOD_HIT, SoundSource.PLAYERS, 1, 0.7F);
        VaultSeenPayload seen = new VaultSeenPayload(p.getId(), payload.plant());
        for (ServerPlayer other : PlayerLookup.tracking(p)) {
            if (other != p && ServerPlayNetworking.canSend(other, VaultSeenPayload.TYPE)) ServerPlayNetworking.send(other, seen);
        }
    }
}
