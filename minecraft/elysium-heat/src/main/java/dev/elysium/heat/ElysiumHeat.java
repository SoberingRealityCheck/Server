package dev.elysium.heat;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * Powder snow in reverse: over the open lava of the Nether a player heats up, faster the farther the nearest ground or ice is,
 * and cools near either. At full heat it burns. Each piece of gold armor slows it, a full set or fire resistance stops it.
 */
public final class ElysiumHeat implements ModInitializer {
    /** Seconds over wide open lava until it burns, without gear, and to cool from there. */
    private static final double HEATS = 20, COOLS = 8;
    /** Half a heart every so many ticks while at full heat. */
    private static final int BURNS = 40;
    /** The heat is worked out every so many ticks. */
    private static final int STEP = 5;

    public static final TagKey<Item> KEEPS_HEAT_OUT = TagKey.create(Registries.ITEM, id("keeps_heat_out"));
    private static final ResourceKey<DamageType> LAVA_HEAT = ResourceKey.create(Registries.DAMAGE_TYPE, id("lava_heat"));
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** 0 to 1; not saved, so rejoining starts cool. */
    private static final AttachmentType<Float> HEAT = AttachmentRegistry.create(id("heat"),
            b -> b.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_heat", path); }

    public static float heat(Player player) {
        Float h = ((AttachmentTarget) player).getAttached(HEAT);
        return h == null ? 0 : h;
    }

    @Override
    public void onInitialize() {
        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            for (ServerPlayer p : level.players()) tick(level, p);
        });
    }

    private static void tick(ServerLevel level, ServerPlayer p) {
        float heat = heat(p);
        if ((p.tickCount + p.getId()) % STEP == 0) {
            float next = (float) Math.clamp(heat + change(level, p) * STEP / 20, 0, 1);
            if (next != heat) ((AttachmentTarget) p).setAttached(HEAT, heat = next);
        }
        if (heat >= 1 && p.tickCount % BURNS == 0)
            p.hurtServer(level, new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(LAVA_HEAT)), 1);
    }

    /** How the heat changes in a second. */
    private static double change(ServerLevel level, ServerPlayer p) {
        if (level.dimension() != Level.NETHER || !p.isAlive() || p.isCreative() || p.isSpectator() || p.hasEffect(MobEffects.FIRE_RESISTANCE)) return -1 / COOLS;
        int gold = 0;
        for (EquipmentSlot slot : ARMOR) if (p.getItemBySlot(slot).is(KEEPS_HEAT_OUT)) gold++;
        double exposed = gold == ARMOR.length ? 0 : OpenLava.exposure(level, p.blockPosition());
        return exposed <= 0 ? -1 / COOLS : exposed * (1 - (double) gold / ARMOR.length) / HEATS;
    }
}
