package dev.elysium.forage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.elysium.guide.Study;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * A raven trades. It takes one Obol (Matcha's emerald) that a player threw down in the open or holds out to it, flies off,
 * and after a while comes back and drops something it has found at the player's feet. Then it is content for about a day.
 */
final class RavenGoal extends Goal {
    private static final Identifier RAVEN = Identifier.parse("birdsandflocks:sable_raven");
    /** A raven circles 50 to 70 blocks up, so it has to notice an Obol from there. */
    private static final int SIGHT = 48, DEPTH = 96, FOLLOW = 96;
    /** Matcha's day is an hour long. */
    private static final int DAY = 72000;

    /** Whom the raven owes a gift, and the game time it means to be back. */
    private record Debt(UUID player, long due) {
        static final Codec<Debt> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(Debt::player), Codec.LONG.fieldOf("due").forGetter(Debt::due)).apply(i, Debt::new));
    }

    private static final AttachmentType<Debt> OWES = AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath(ElysiumForage.ID, "raven_owes"), Debt.CODEC);
    private static final AttachmentType<Long> CONTENT = AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath(ElysiumForage.ID, "raven_content"), Codec.LONG);

    private static final Map<Entity, RavenGoal> RAVENS = new WeakHashMap<>();
    /** Obols some raven is already on its way to. Server thread only, like the rest. */
    private static final Set<ItemEntity> SPOTTED = Collections.newSetFromMap(new WeakHashMap<>());

    static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
            if (!raven(e) || !(e instanceof PathfinderMob mob)) return;
            RavenGoal goal = new RavenGoal(mob);
            RAVENS.put(mob, goal);
            mob.getGoalSelector().addGoal(0, goal);
            mob.getGoalSelector().addGoal(7, new Fidget(mob));
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server ->
                BuiltInRegistries.ENTITY_TYPE.getOptional(RAVEN).ifPresent(t -> Study.witness(t, e -> Fidget.BUSY.contains(e) || trading(e))));
        UseEntityCallback.EVENT.register((player, level, hand, e, hit) -> {
            ItemStack held = player.getItemInHand(hand);
            if (!raven(e) || !held.is(Items.EMERALD) || player.isSpectator()) return InteractionResult.PASS;
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            RavenGoal goal = RAVENS.get(e);
            if (goal == null || !goal.willing()) return InteractionResult.PASS;
            held.consume(1, player);
            goal.accept(player.getUUID());
            goal.state = State.AWAY;
            return InteractionResult.SUCCESS;
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((e, source) -> {
            if (raven(e) && notes(e).hasAttached(OWES) && e.level() instanceof ServerLevel level) e.spawnAtLocation(level, e.getMainHandItem().copy());
        });
    }

    /** What this mod keeps on an animal; saved with it. */
    private static AttachmentTarget notes(Entity e) { return (AttachmentTarget) e; }

    static boolean raven(Entity e) { return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).equals(RAVEN); }

    private static boolean trading(Entity e) {
        RavenGoal goal = RAVENS.get(e);
        return goal != null && goal.state != State.NONE;
    }

    private enum State { NONE, COMING, AWAY, RETURNING }

    private final PathfinderMob mob;
    private State state = State.NONE;
    private ItemEntity obol;
    private ServerPlayer friend;
    private Vec3 off;
    private int left, perched, detour;

    private RavenGoal(PathfinderMob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private long now() { return mob.level().getGameTime(); }

    private boolean willing() { return mob.isAlive() && !notes(mob).hasAttached(OWES) && notes(mob).getAttachedOrElse(CONTENT, 0L) <= now(); }

    @Override
    public boolean canUse() {
        if (mob.isLeashed() || mob.isPassenger()) return false;
        if (state == State.AWAY) return true;                      // it has just taken an Obol from a hand
        Debt debt = notes(mob).getAttached(OWES);
        if (debt != null) {
            if (debt.due > now() || !(mob.level().getPlayerByUUID(debt.player) instanceof ServerPlayer p) || p.isSpectator()
                    || p.position().subtract(mob.position()).horizontalDistance() > FOLLOW) return false;
            friend = p;
            if (mob.getMainHandItem().isEmpty() || mob.getMainHandItem().is(Items.EMERALD)) carry(Gifts.pick((ServerLevel) mob.level(), mob));
            state = State.RETURNING;
            return true;
        }
        if (mob.getRandom().nextInt(10) != 0 || !willing()) return false;
        obol = null;
        double best = Double.MAX_VALUE;
        for (ItemEntity i : mob.level().getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(SIGHT, DEPTH, SIGHT), this::shines)) {
            double d = i.distanceToSqr(mob);
            if (d < best) { best = d; obol = i; }
        }
        if (obol == null) return false;
        SPOTTED.add(obol);
        state = State.COMING;
        return true;
    }

    /** An Obol a player threw down, lying where a bird can see it. */
    private boolean shines(ItemEntity i) {
        return i.isAlive() && i.getItem().is(Items.EMERALD) && i.getAge() > 30 && i.onGround() && i.getOwner() instanceof Player && !SPOTTED.contains(i)
                && (mob.level().canSeeSky(i.blockPosition().above()) || i.distanceToSqr(mob) < 256 && mob.hasLineOfSight(i));
    }

    @Override
    public void start() {
        left = state == State.AWAY ? 160 : 900;
        perched = detour = 0;
        if (state == State.AWAY) leave();
    }

    @Override
    public boolean canContinueToUse() { return state != State.NONE; }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        if (--left <= 0) {
            if (state == State.RETURNING) notes(mob).setAttached(OWES, new Debt(friend.getUUID(), now() + 200 + mob.getRandom().nextInt(400)));   // it tries again later
            state = State.NONE;
            return;
        }
        switch (state) {
            case COMING -> {
                if (!obol.isAlive() || !obol.getItem().is(Items.EMERALD)) { state = State.NONE; return; }
                mob.getLookControl().setLookAt(obol);
                if (obol.distanceToSqr(mob) > 1.4) { fly(obol.position().add(0, 0.1, 0), 1.6); return; }
                mob.getNavigation().stop();
                if (++perched < 25) return;                        // it has a good look first
                Entity from = obol.getOwner();
                if (!(from instanceof Player)) { state = State.NONE; return; }
                mob.take(obol, 1);
                ItemStack rest = obol.getItem().copy();
                rest.shrink(1);
                if (rest.isEmpty()) obol.discard(); else obol.setItem(rest);
                accept(from.getUUID());
                state = State.AWAY;
                left = 160;
                leave();
            }
            case AWAY -> {
                if (off.distanceToSqr(mob.position()) < 9) state = State.NONE; else fly(off, 1.6);
            }
            case RETURNING -> {
                if (!friend.isAlive() || friend.level() != mob.level()) { state = State.NONE; return; }
                mob.getLookControl().setLookAt(friend);
                Vec3 side = mob.position().subtract(friend.position()).multiply(1, 0, 1);
                side = side.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : side.normalize();
                Vec3 by = friend.position().add(side.scale(1.8)).add(0, 1.4, 0);
                if (by.distanceToSqr(mob.position()) > 2.2) { fly(by, 1.8); return; }
                give();
                state = State.AWAY;
                left = 120;
                leave();
            }
            case NONE -> {}
        }
    }

    /** In its bill, where everyone can see it. */
    private void carry(ItemStack item) {
        mob.setItemSlot(EquipmentSlot.MAINHAND, item);
        mob.setDropChance(EquipmentSlot.MAINHAND, 0);
    }

    private void accept(UUID player) {
        RandomSource random = mob.getRandom();
        carry(new ItemStack(Items.EMERALD));
        notes(mob).setAttached(OWES, new Debt(player, now() + 300 + random.nextInt(600)));
        notes(mob).setAttached(CONTENT, now() + (long) (DAY * (0.7 + 0.5 * random.nextDouble())));
        mob.level().playSound(null, mob, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, 0.5f, 1.7f + random.nextFloat() * 0.3f);
    }

    private void give() {
        ServerLevel level = (ServerLevel) mob.level();
        notes(mob).removeAttached(OWES);
        ItemEntity gift = new ItemEntity(level, mob.getX(), mob.getY(), mob.getZ(), mob.getMainHandItem().copy());
        carry(ItemStack.EMPTY);
        gift.setDeltaMovement(friend.position().subtract(mob.position()).multiply(1, 0, 1).scale(0.06));
        gift.setDefaultPickUpDelay();
        level.addFreshEntity(gift);
        level.playSound(null, mob, SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.4f, 0.7f + mob.getRandom().nextFloat() * 0.3f);
    }

    private void leave() {
        double a = mob.getRandom().nextDouble() * Math.PI * 2, far = 22 + mob.getRandom().nextInt(16);
        off = mob.position().add(Math.cos(a) * far, 12 + mob.getRandom().nextInt(8), Math.sin(a) * far);
    }

    /** Straight there when nothing is in the way, and around it otherwise. */
    private void fly(Vec3 to, double speed) {
        if (--detour > 0 && !mob.getNavigation().isDone()) return;
        if (mob.level().clip(new ClipContext(mob.getEyePosition(), to.add(0, 0.3, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.MISS) {
            mob.getNavigation().stop();
            Vec3 way = to.subtract(mob.position());
            // Left to itself it turns too slowly to land on a spot, and circles it.
            if (way.horizontalDistanceSqr() < 36 && way.horizontalDistanceSqr() > 0.01)
                mob.setYRot(Mth.approachDegrees(mob.getYRot(), (float) Math.toDegrees(Math.atan2(way.z, way.x)) - 90, 24));
            mob.getMoveControl().setWantedPosition(to.x, to.y, to.z, speed);
            return;
        }
        Vec3 way = to.subtract(mob.position());
        double part = Math.min(1, 10 / Math.max(1, way.length()));
        Vec3 next = mob.position().add(way.scale(part));
        Path path = mob.getNavigation().createPath(next.x, next.y, next.z, 1);
        if (path != null && path.getNodeCount() > 1 && mob.getNavigation().moveTo(path, speed)) detour = 30;
        else mob.getMoveControl().setWantedPosition(mob.getX() + way.x * 0.1, mob.getY() + 3, mob.getZ() + way.z * 0.1, speed);
    }

    @Override
    public void stop() {
        if (obol != null) SPOTTED.remove(obol);
        state = State.NONE;
        obol = null;
        friend = null;
        mob.getNavigation().stop();
    }

    /** On the ground, a raven now and then turns over a coin it has found. Whoever watches learns what it cares for. */
    private static final class Fidget extends Goal {
        static final Set<Entity> BUSY = Collections.newSetFromMap(new WeakHashMap<>());
        private final PathfinderMob mob;
        private int left;

        Fidget(PathfinderMob mob) { this.mob = mob; }

        @Override
        public boolean canUse() { return mob.onGround() && (BrowseGoal.hungry || mob.getRandom().nextInt(150) == 0); }

        @Override
        public void start() {
            left = 80 + mob.getRandom().nextInt(100);
            BUSY.add(mob);
        }

        @Override
        public boolean canContinueToUse() { return left > 0 && mob.onGround(); }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            if (left-- % 9 != 0) return;
            Vec3 beak = mob.position().add(mob.getLookAngle().multiply(1, 0, 1).normalize().scale(0.45));
            ((ServerLevel) mob.level()).sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.EMERALD), beak.x, mob.getY() + 0.12, beak.z, 2, 0.05, 0.03, 0.05, 0.03);
            if (left % 4 == 0) mob.level().playSound(null, mob, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, 0.25f, 1.7f + mob.getRandom().nextFloat() * 0.3f);
        }

        @Override
        public void stop() { BUSY.remove(mob); }
    }
}
