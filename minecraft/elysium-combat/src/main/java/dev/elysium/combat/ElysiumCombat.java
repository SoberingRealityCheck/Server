package dev.elysium.combat;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/** Spears worth fighting with (jab, throw, pole vault), and melee weapons that reach through grass and leaves. */
public final class ElysiumCombat implements ModInitializer {
    public static final String ID = "elysium_combat";
    public static EntityType<ThrownSpear> THROWN_SPEAR;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    @Override
    public void onInitialize() {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id("thrown_spear"));
        THROWN_SPEAR = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                EntityType.Builder.<ThrownSpear>of(ThrownSpear::new, MobCategory.MISC).sized(0.5F, 0.5F).eyeHeight(0.13F)
                        .clientTrackingRange(6).updateInterval(20).noSummon().build(key));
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
