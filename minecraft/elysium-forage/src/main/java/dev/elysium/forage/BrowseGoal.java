package dev.elysium.forage;

import dev.elysium.guide.Almanac;
import dev.elysium.guide.Study;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Now and then an animal walks over to one of the plants its page is about and feeds there for a while. The plant is not used up. */
final class BrowseGoal extends Goal {
    /** The animals feeding right now, and on which plant. Server thread only. */
    private static final Map<Entity, String> FEEDING = new WeakHashMap<>();
    /** Average seconds between meals in the plant's own season, and at other times of year. */
    private static final int OFTEN = 45, SELDOM = 240;
    private static final int FAR = 12, TALL = 4;

    private final PathfinderMob mob;
    private Plant plant;
    private String name;
    private BlockPos food;
    private Path path;
    private int walking, left, at;

    BrowseGoal(PathfinderMob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** The plant this animal is feeding on, or null. */
    static String meal(Entity e) { return FEEDING.get(e); }

    /** Has the animal look for its food at the next chance, for tests. */
    static boolean hungry;

    @Override
    public boolean canUse() {
        int rate = OFTEN * 10;                                     // goals are asked every other tick
        if (!hungry && mob.getRandom().nextInt(rate) != 0 || mob.isBaby()) return false;
        List<String> menu = new ArrayList<>(Study.of(mob).plants());
        // Whichever of its plants it thinks of first; the others if that one doesn't grow here.
        while (!menu.isEmpty()) {
            name = menu.remove(mob.getRandom().nextInt(menu.size()));
            plant = Plant.ALL.get(name);
            if (plant == null || !hungry && !plant.season().equals(Almanac.season(mob.level())) && mob.getRandom().nextInt(SELDOM / OFTEN) != 0) continue;
            if (find()) return true;
        }
        return false;
    }

    private boolean find() {
        List<BlockPos> near = new ArrayList<>();
        BlockPos me = mob.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(me.offset(-FAR, -2, -FAR), me.offset(FAR, TALL, FAR)))
            if (mob.level().isLoaded(p) && plant.blocks().contains(mob.level().getBlockState(p).getBlock())) near.add(p.immutable());
        for (int i = 0; i < 6 && !near.isEmpty(); i++) {
            BlockPos p = near.remove(mob.getRandom().nextInt(near.size()));
            if (!plant.is(mob.level(), p, mob.level().getBlockState(p))) continue;
            Path way = mob.getNavigation().createPath(p, 1 + Math.max(0, p.getY() - me.getY()));
            if (way == null || way.getEndNode() == null) continue;
            BlockPos end = way.getEndNode().asBlockPos();
            if (Math.max(Math.abs(end.getX() - p.getX()), Math.abs(end.getZ() - p.getZ())) > 2 || Math.abs(end.getY() - p.getY()) > TALL) continue;
            food = p;
            path = way;
            return true;
        }
        return false;
    }

    @Override
    public void start() {
        walking = 300;
        left = 80 + mob.getRandom().nextInt(140);
        at = 0;
        mob.getNavigation().moveTo(path, 1);
    }

    @Override
    public boolean canContinueToUse() {
        return left > 0 && walking > 0 && mob.level().isLoaded(food) && plant.blocks().contains(mob.level().getBlockState(food).getBlock());
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        Vec3 centre = Vec3.atCenterOf(food);
        // Fruit fallen under a tall tree is eaten off the ground.
        double low = Math.min(centre.y, mob.getEyeY());
        mob.getLookControl().setLookAt(centre.x, food.getY() > mob.getEyeY() + 1 ? mob.getY() : low, centre.z, 30, mob.getMaxHeadXRot());
        if (!FEEDING.containsKey(mob)) {
            walking--;
            if (!mob.getNavigation().isDone()) return;
            FEEDING.put(mob, name);
        }
        left--;
        ServerLevel level = (ServerLevel) mob.level();
        BlockState state = level.getBlockState(food);
        if (at % 40 == 0) level.broadcastEntityEvent(mob, (byte) 10);                      // a deer's head goes down to graze
        if (at % 26 == 0 && ElysiumForage.pecks(mob)) mob.swing(InteractionHand.MAIN_HAND);
        if (at++ % 7 == 3) {
            Vec3 mouth = mob.getEyePosition().add(centre.subtract(mob.getEyePosition()).multiply(1, 0, 1).normalize().scale(mob.getBbWidth() * 0.7));
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), mouth.x, Math.min(mouth.y, Math.max(low, mob.getY() + 0.3)), mouth.z, 4, 0.1, 0.1, 0.1, 0.02);
            level.playSound(null, mob, SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.35f, 0.8f + mob.getRandom().nextFloat() * 0.4f);
        }
    }

    @Override
    public void stop() {
        FEEDING.remove(mob);
        mob.getNavigation().stop();
        path = null;
    }
}
