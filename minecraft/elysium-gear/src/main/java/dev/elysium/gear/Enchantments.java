package dev.elysium.gear;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import com.mojang.serialization.Codec;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import dev.elysium.gear.mixin.ArrowAccessor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Iterator;
import java.util.Map;

/** What the three books do. The books themselves are recipes; the enchantments are data. */
public final class Enchantments {
    private static final ResourceKey<Enchantment> FORCE_SHIELD = key("force_shield"),
            LONGSHOT = key("longshot"), EMP = key("emp");
    private static final TagKey<EntityType<?>> EMP_TARGETS = TagKey.create(Registries.ENTITY_TYPE, ElysiumGear.id("emp_targets"));

    /** Force shield: a minute to recharge; for a second after it breaks the rest of a burst is caught too. */
    private static final int RECHARGE = 1200, WINDOW = 20;
    /** Longshot: bolt speed multiplier. Base damage is divided by the same, so hits are no harder. */
    private static final double BOLT_SPEED = 1.5;
    private static final String SEEN = "elysium_bolt", EMP_BOLT = "elysium_emp";

    /** Game time at which a player's shield is whole again. */
    private static final AttachmentType<Long> READY = AttachmentRegistry.createPersistent(ElysiumGear.id("shield_ready"), Codec.LONG);
    /** Mobs knocked out by an EMP, and the game time they come round. Not saved: a reload wakes them. */
    private static final Map<Mob, Long> STUNNED = new HashMap<>();

    /** EMP bolts in flight, which crackle so you can see them go. */
    private static final Set<AbstractArrow> SPARKING = new HashSet<>();

    private static ResourceKey<Enchantment> key(String name) {
        return ResourceKey.create(Registries.ENCHANTMENT, ElysiumGear.id(name));
    }

    private static boolean has(Entity context, ItemStack stack, ResourceKey<Enchantment> key) {
        if (stack == null || stack.isEmpty()) return false;
        return context.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(key)
                .map(e -> EnchantmentHelper.getItemEnchantmentLevel(e, stack) > 0).orElse(false);
    }

    public static boolean isStunned(Mob mob) { return STUNNED.containsKey(mob); }

    static void register() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof Mob mob && source.getDirectEntity() instanceof AbstractArrow bolt
                    && bolt.entityTags().contains(EMP_BOLT) && mob.getType().builtInRegistryHolder().is(EMP_TARGETS)) stun(mob);
            return !(entity instanceof ServerPlayer player && shielded(player, source, amount));
        });
        ServerEntityEvents.ENTITY_LOAD.register(Enchantments::bolt);
        ServerTickEvents.END_LEVEL_TICK.register(Enchantments::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            STUNNED.clear();
            SPARKING.clear();
        });
    }

    private static boolean shielded(ServerPlayer p, DamageSource source, float amount) {
        // only hits: falls, fire, drowning and the like go through
        boolean hit = source.getEntity() != null || source.getDirectEntity() != null
                || source.is(DamageTypeTags.IS_EXPLOSION);
        if (!hit || amount <= 0 || p.isCreative() || p.isBlocking()) return false;
        if (!has(p, p.getItemBySlot(EquipmentSlot.CHEST), FORCE_SHIELD)) return false;
        ServerLevel level = p.level();
        long now = level.getGameTime(), ready = ((AttachmentTarget) p).getAttachedOrElse(READY, 0L);
        long since = now - (ready - RECHARGE);
        if (now < ready) return since >= 0 && since < WINDOW;
        ((AttachmentTarget) p).setAttached(READY, now + RECHARGE);
        p.sendOverlayMessage(Component.translatable("message.elysium_gear.shield_down"));
        float pitch = 0.9F + level.getRandom().nextFloat() * 0.2F;
        level.playSound(null, p.blockPosition(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, pitch * 1.4F);
        level.playSound(null, p.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.8F, pitch * 1.6F);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 1, p.getZ(),
                30 + level.getRandom().nextInt(15), 0.5, 0.7, 0.5, 0.4);
        return true;
    }

    private static void bolt(Entity entity, ServerLevel level) {
        if (!(entity instanceof AbstractArrow arrow) || arrow.tickCount > 0 || arrow.entityTags().contains(SEEN)) return;
        ItemStack weapon = arrow.getWeaponItem();
        if (weapon == null || !weapon.is(Items.CROSSBOW)) return;
        boolean longshot = has(arrow, weapon, LONGSHOT), emp = has(arrow, weapon, EMP);
        if (!longshot && !emp) return;
        arrow.addTag(SEEN);
        if (emp) {
            arrow.addTag(EMP_BOLT);
            SPARKING.add(arrow);
        }
        if (longshot) {
            arrow.setDeltaMovement(arrow.getDeltaMovement().scale(BOLT_SPEED));
            arrow.setBaseDamage(((ArrowAccessor) arrow).elysium$baseDamage() / BOLT_SPEED);
            arrow.hurtMarked = true;
        }
    }

    private static void stun(Mob mob) {
        long until = mob.level().getGameTime() + 20 + mob.getRandom().nextInt(21);
        STUNNED.put(mob, until);
        mob.getNavigation().stop();
        mob.setTarget(null);          // a gun drone loses its aim and the rest of its burst
        ServerLevel level = (ServerLevel) mob.level();
        level.playSound(null, mob.blockPosition(), SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS,
                0.4F, 1.7F + mob.getRandom().nextFloat() * 0.3F);
    }

    private static void tick(ServerLevel level) {
        long now = level.getGameTime();
        SPARKING.removeIf(a -> a.isRemoved() || a.tickCount > 40 || a.getDeltaMovement().lengthSqr() < 0.25);
        for (AbstractArrow a : SPARKING) {
            if (a.level() == level) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, a.getX(), a.getY(), a.getZ(),
                    2, 0.05, 0.05, 0.05, 0.02);
        }
        for (ServerPlayer p : level.players()) {
            Long ready = ((AttachmentTarget) p).getAttached(READY);
            if (ready != null && ready == now && has(p, p.getItemBySlot(EquipmentSlot.CHEST), FORCE_SHIELD)) {
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundEntityPacket(
                        net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.AMETHYST_BLOCK_CHIME),
                        SoundSource.PLAYERS, p, 1.0F, 1.3F, level.getRandom().nextLong()));
                p.sendOverlayMessage(Component.translatable("message.elysium_gear.shield_ready"));
            }
        }
        for (Iterator<Map.Entry<Mob, Long>> it = STUNNED.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            Mob mob = entry.getKey();
            if (mob.level() != level) continue;
            if (!mob.isAlive() || mob.isRemoved() || now >= entry.getValue()) {
                it.remove();
                continue;
            }
            Vec3 v = mob.getDeltaMovement();
            mob.setDeltaMovement(v.x * 0.8, -0.45, v.z * 0.8);
            mob.hurtMarked = true;
            if (now % 3 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, mob.getX(),
                    mob.getY() + mob.getBbHeight() / 2, mob.getZ(), 3, 0.3, 0.3, 0.3, 0.2);
        }
    }
}
