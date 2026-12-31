package dev.elysium.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** What a player's blow would land on now. The attack and the crosshair both ask here, so they can't disagree. */
public final class Strike {
    /** Soft growth a blade goes through, beside everything the game itself counts as vegetation. */
    private static final TagKey<Block> SOFT = TagKey.create(Registries.BLOCK, ElysiumCombat.id("soft_plants"));
    /** A blow goes through this many leaf blocks: a bush or a hanging branch, not a whole crown. */
    private static final int LEAVES = 2;

    private Strike() {}

    /** How far a sweep reaches on every side, from the eye to the nearest part of a mob, and how far above the head and below the feet. */
    private static final double ROUND = 3.5, HEIGHT = 0.5;

    /** Everything a spear would hit now, whether the blow is a jab or a halberd's sweep. */
    public static List<EntityHitResult> spear(Player p, AttackRange range) {
        return Sweep.next(p) ? sweep(p) : jab(p, range);
    }

    /** Everyone around the player, except those behind a wall. */
    public static List<EntityHitResult> sweep(Player p) {
        Vec3 eye = p.getEyePosition();
        List<EntityHitResult> hits = new ArrayList<>();
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(ROUND, HEIGHT, ROUND),
                e -> e != p && fair(p, e) && !p.isAlliedTo(e) && PiercingWeapon.canHitEntity(p, e))) {
            AABB box = e.getBoundingBox();
            Vec3 near = new Vec3(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y - 0.4, box.minY, box.maxY), Math.clamp(eye.z, box.minZ, box.maxZ));
            if (near.subtract(eye).horizontalDistance() > ROUND) continue;
            Vec3 middle = box.getCenter();
            if (stop(p, eye, near, false).distanceToSqr(near) < 1e-6 || stop(p, eye, middle, false).distanceToSqr(middle) < 1e-6) hits.add(new EntityHitResult(e, near));
        }
        return hits;
    }

    /** Everything a jab hits, along the whole reach of the spear. */
    private static List<EntityHitResult> jab(Player p, AttackRange range) {
        Vec3 look = p.getHeadLookAngle(), eye = p.getEyePosition();
        double reach = range.effectiveMaxRange(p) + Math.max(0, p.getKnownMovement().dot(look));
        Vec3 to = stop(p, eye, eye.add(look.scale(reach)), false);
        AABB area = new AABB(eye, to).inflate(1 + range.hitboxMargin());
        Level level = p.level();
        Vec3 bare = p.level().clip(new net.minecraft.world.level.ClipContext(eye, to, net.minecraft.world.level.ClipContext.Block.OUTLINE,
                net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getLocation();
        List<EntityHitResult> hits = new ArrayList<>(ProjectileUtil.getManyEntityHitResult(level, p, eye, to, area,
                e -> PiercingWeapon.canHitEntity(p, e), range.hitboxMargin(), net.minecraft.world.level.ClipContext.Block.COLLIDER, true));
        // what stands behind leaves is held to the same rule as for a sword; grass never stopped a spear
        double open = eye.distanceToSqr(bare);
        hits.removeIf(h -> eye.distanceToSqr(h.getLocation()) > open && !fair(p, h.getEntity()));
        return hits;
    }

    /** The mob behind the plant this player is looking at, if their weapon would reach it; null when there's no plant in the way. */
    public static EntityHitResult behindPlants(Player p, HitResult seen, float partial) {
        ItemStack weapon = p.getMainHandItem();
        if (!(seen instanceof BlockHitResult block) || seen.getType() != HitResult.Type.BLOCK
                || !weapon.is(Spears.REACHES_THROUGH_PLANTS) || Spears.is(weapon) || p.isSpectator()
                || !soft(p.level(), block.getBlockPos(), p.level().getBlockState(block.getBlockPos()))) return null;
        Vec3 eye = p.getEyePosition(partial), look = p.getViewVector(partial);
        AttackRange range = p.getAttackRangeWith(weapon);
        Vec3 to = stop(p, eye, eye.add(look.scale(range.effectiveMaxRange(p))), true);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, eye, to, new AABB(eye, to).inflate(1),
                EntitySelector.CAN_BE_PICKED, eye.distanceToSqr(to));
        return hit != null && range.isInRange(p, hit.getLocation()) && fair(p, hit.getEntity()) ? hit : null;
    }

    /** Not someone you'd be sorry to hit while cutting grass: your own animals, villagers, what you ride. */
    private static boolean fair(Player p, Entity e) {
        return e instanceof LivingEntity living && living.isAlive() && living.isAttackable() && !(e instanceof ArmorStand)
                && !(e instanceof AbstractVillager) && !(e instanceof OwnableEntity pet && pet.getOwner() == p)
                && !e.isPassengerOfSameVehicle(p) && !(e instanceof Player other && !p.canHarmPlayer(other));
    }

    /** Where a blow from here to there is stopped, going through plants and a couple of leaf blocks. */
    private static Vec3 stop(Player p, Vec3 from, Vec3 to, boolean outline) {
        Level level = p.level();
        CollisionContext context = CollisionContext.of(p);
        int[] leaves = {0};
        return BlockGetter.traverseBlocks(from, to, level, (l, pos) -> {
            BlockState state = l.getBlockState(pos);
            if (state.isAir()) return null;
            boolean leaf = state.getBlock() instanceof LeavesBlock;
            if (leaf ? leaves[0]++ < LEAVES : soft(l, pos, state)) return null;
            VoxelShape shape = leaf || outline ? state.getShape(l, pos, context) : state.getCollisionShape(l, pos, context);
            BlockHitResult hit = shape.clip(from, to, pos);
            return hit == null ? null : hit.getLocation();
        }, l -> to);
    }

    private static boolean soft(Level level, net.minecraft.core.BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof LeavesBlock) return true;
        return (state.getBlock() instanceof VegetationBlock || state.is(SOFT) || state.is(BlockTags.FLOWERS) || state.is(BlockTags.CROPS))
                && state.getCollisionShape(level, pos).isEmpty();
    }
}
