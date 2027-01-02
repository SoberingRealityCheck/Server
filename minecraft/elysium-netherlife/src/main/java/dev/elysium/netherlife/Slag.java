package dev.elysium.netherlife;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.Comparator;
import java.util.Map;

/** Slag terraces. */
public final class Slag {
    private Slag() {}

    /** Small, quick, and always hungry: throw gold or magma cream and it forgets you, eats, and sleeps it off. */
    public static final class Voline extends Foe {
        public static final int BITE = 1, EAT = 2, SLEEP = 3;
        private ItemEntity food;

        public Voline(EntityType<? extends Voline> type, Level level) {
            super(type, level);
            xpReward = 3;
            act().reach = 1.5; act().damage = 3; act().windup = 9; act().cool = 18; act().pace = 1.15;
        }
        @Override protected double[] sizes() { return new double[]{1, 1.9}; }
        @Override protected boolean hunts(LivingEntity e) { return mark() == 0 && food == null; }
        static boolean eats(ItemStack s) { return s.is(Items.MAGMA_CREAM) || s.is(Items.GOLD_NUGGET) || s.is(Items.GOLD_INGOT) || s.is(Items.RAW_GOLD); }

        @Override
        protected void live(ServerLevel level) {
            if (doing() == EAT) { if (act().age % 6 == 0) playSound(SoundEvents.GENERIC_EAT.value(), 0.6f, 1.4f); if (act().age > 40) { mark(1); go(SLEEP); } return; }
            if (doing() == SLEEP) { setTarget(null); if (act().age > 700) { mark(0); go(0); } return; }
            if (food == null && tickCount % 10 == 0) food = level.getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(12, 5, 12), i -> eats(i.getItem())).stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
            if (food != null) {
                if (!food.isAlive() || distanceTo(food) > 20) { food = null; return; }
                if (doing() != 0) go(0);
                setTarget(null);
                if (tickCount % 5 == 0) getNavigation().moveTo(food, 1.3);
                if (distanceTo(food) < 1.6) {
                    ItemStack s = food.getItem().copy();
                    s.shrink(1);
                    if (s.isEmpty()) food.discard(); else food.setItem(s);
                    food = null;
                    getNavigation().stop();
                    go(EAT);
                }
                return;
            }
            fight(level);
        }

        @Override
        public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
            if (doing() == SLEEP) { mark(0); go(0); }
            return super.hurtServer(level, source, amount);
        }
    }

    /** A furnace on legs. Give it raw metal and it hands back the ingot, now and then two. Leave its horn alone. */
    public static final class Pyrno extends Beast {
        public static final int TOSS = 1, SMELT = 2;
        private static final Map<Item, Item> MELTS = Map.of(Items.RAW_IRON, Items.IRON_INGOT, Items.RAW_GOLD, Items.GOLD_INGOT, Items.RAW_COPPER, Items.COPPER_INGOT, Items.ANCIENT_DEBRIS, Items.NETHERITE_SCRAP);
        private Item inside;

        public Pyrno(EntityType<? extends Pyrno> type, Level level) {
            super(type, level);
            act().reach = 3.2; act().damage = 8; act().push = 0.9; act().up = 0.55; act().windup = 15; act().cool = 40; act().pace = 1.5;
        }
        @Override protected void registerGoals() { super.registerGoals(); targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers()); }
        @Override protected boolean likes(ItemStack s) { return MELTS.containsKey(s.getItem()); }

        @Override
        protected boolean offered(ServerLevel level, Player by, InteractionHand hand, ItemStack held) {
            if (held.isEmpty() || doing() != 0 || getTarget() != null) return false;
            inside = MELTS.get(held.getItem());
            take(by, hand, held);
            getNavigation().stop();
            go(SMELT);
            return true;
        }

        @Override
        protected void live(ServerLevel level) {
            if (doing() != SMELT) { fight(level); return; }
            if (act().age % 8 == 0) { level.sendParticles(ParticleTypes.FLAME, getX(), getY(0.6), getZ(), 4, 0.5, 0.3, 0.5, 0.02); playSound(SoundEvents.FURNACE_FIRE_CRACKLE, 1, 1); }
            if (act().age < 60) return;
            if (inside != null) spawnAtLocation(level, new ItemStack(inside, inside != Items.NETHERITE_SCRAP && random.nextInt(4) == 0 ? 2 : 1));
            inside = null;
            playSound(SoundEvents.LAVA_EXTINGUISH, 0.5f, 1.2f);
            go(0);
        }
    }

    /** Two heavy fists and a slow swing. It can't turn once they are up, so the place to be is behind it. */
    public static final class Dwarf extends Foe {
        public Dwarf(EntityType<? extends Dwarf> type, Level level) {
            super(type, level);
            xpReward = 10;
            act().reach = 3.4; act().arc = 70; act().damage = 9; act().push = 0.9; act().up = 0.35; act().windup = 24; act().cool = 34;
        }
        @Override protected void live(ServerLevel level) { fight(level); }
        @Override public void warn(ServerLevel level) { playSound(SoundEvents.IRON_GOLEM_ATTACK, 1, 0.6f); }
        @Override public void blow(ServerLevel level) { thud(level, ahead(2.2), 45); sweep(level); }
    }

    /** Walks the terraces and minds nobody who leaves it be. Its kick sends you a long way up. */
    public static final class Giant extends Foe {
        public Giant(EntityType<? extends Giant> type, Level level) {
            super(type, level);
            xpReward = 20;
            act().reach = 4; act().arc = 80; act().damage = 9; act().push = 1.1; act().up = 1; act().windup = 18; act().cool = 40;
        }
        @Override protected double[] sizes() { return new double[]{1.1, 1.6}; }
        @Override protected boolean hunts(LivingEntity e) { return false; }
        @Override protected void live(ServerLevel level) { fight(level); }
        @Override public void blow(ServerLevel level) { if (sweep(level)) playSound(SoundEvents.IRON_GOLEM_ATTACK, 1, 0.5f); }
    }
}
