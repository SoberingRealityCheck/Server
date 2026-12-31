package dev.elysium.combat;

import java.util.Collection;
import java.util.List;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** A spear in flight or stuck where it landed, until its owner takes it back. It never fades while it waits. */
public class ThrownSpear extends AbstractArrow {
    private static final EntityDataAccessor<ItemStack> SPEAR = SynchedEntityData.defineId(ThrownSpear.class, EntityDataSerializers.ITEM_STACK);
    private boolean spent;

    public ThrownSpear(EntityType<? extends ThrownSpear> type, Level level) { super(type, level); }

    public ThrownSpear(Level level, LivingEntity owner, ItemStack spear) {
        super(ElysiumCombat.THROWN_SPEAR, owner, level, spear, null);
        entityData.set(SPEAR, spear.copy());
    }

    public ItemStack spear() { return entityData.get(SPEAR); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(SPEAR, ItemStack.EMPTY);
    }

    @Override
    public void tick() {
        if (inGroundTime > 4) spent = true;
        super.tick();
    }

    @Override protected EntityHitResult findHitEntity(Vec3 from, Vec3 to) { return spent ? null : super.findHitEntity(from, to); }

    @Override
    protected Collection<EntityHitResult> findHitEntities(Vec3 from, Vec3 to) {
        EntityHitResult hit = findHitEntity(from, to);
        return hit == null ? List.of() : List.of(hit);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        Entity target = hit.getEntity(), owner = getOwner();
        DamageSource source = damageSources().trident(this, owner == null ? this : owner);
        float damage = (float) Jab.of(getWeaponItem()).damage() * Jab.THROW;
        if (level() instanceof ServerLevel server) damage = EnchantmentHelper.modifyDamage(server, getWeaponItem(), target, source, damage);
        spent = true;
        if (target.hurtOrSimulate(source, damage)) {
            if (target.is(EntityTypes.ENDERMAN)) return;
            if (level() instanceof ServerLevel server) {
                EnchantmentHelper.doPostAttackEffectsWithItemSourceOnBreak(server, target, source, getWeaponItem(), broken -> kill(server));
            }
            if (target instanceof LivingEntity mob) {
                doKnockback(mob, source);
                doPostHurtEffects(mob);
            }
        }
        deflect(ProjectileDeflection.REVERSE, target, this.owner, false);
        setDeltaMovement(getDeltaMovement().multiply(0.02, 0.2, 0.02));
        playSound(SoundEvents.SPEAR_HIT.value(), 1, 1);
    }

    @Override public ItemStack getWeaponItem() { return getPickupItemStackOrigin(); }
    @Override protected ItemStack getDefaultPickupItem() { return new ItemStack(Items.IRON_SPEAR); }
    @Override protected SoundEvent getDefaultHitGroundSoundEvent() { return SoundEvents.TRIDENT_HIT_GROUND; }
    @Override protected float getWaterInertia() { return 0.9F; }
    @Override public boolean shouldRender(double x, double y, double z) { return true; }

    @Override
    public void playerTouch(Player player) {
        if (ownedBy(player) || getOwner() == null) super.playerTouch(player);
    }

    @Override
    protected void tickDespawn() {
        if (pickup != Pickup.ALLOWED) super.tickDespawn();
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        spent = in.getBooleanOr("spent", false);
        entityData.set(SPEAR, getPickupItemStackOrigin().copy());
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putBoolean("spent", spent);
    }
}
