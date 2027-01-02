package dev.elysium.robots;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Machines after the same target don't all swing at once, and spread out round it. Works for any mix of them. */
final class Squad {
    /** This many may be in the middle of an attack on one target; the rest get into place. */
    private static final int AT_ONCE = 2;

    private Squad() {}

    static List<Machine> beside(Machine me, LivingEntity target) {
        return me.level().getEntitiesOfClass(Machine.class, me.getBoundingBox().inflate(40), m -> m != me && m.isAlive() && m.getTarget() == target);
    }

    static boolean turn(List<Machine> others) { return others.stream().filter(m -> m.isAlive() && m.attacking()).count() < AT_ONCE; }

    /** Which way round the target to go, 1 or -1, to end up away from the others; 0 if there is nothing in it. */
    static int spread(Machine me, LivingEntity target, List<Machine> others) {
        Vec3 mine = me.position().subtract(target.position()).multiply(1, 0, 1).normalize();
        double push = 0;
        for (Machine m : others) {
            Vec3 his = m.position().subtract(target.position()).multiply(1, 0, 1).normalize();
            double dot = mine.dot(his);
            if (dot > -0.4) push += (dot + 0.4) * (mine.x * his.z - mine.z * his.x > 0 ? -1 : 1);
        }
        return Math.abs(push) < 0.15 ? 0 : push > 0 ? 1 : -1;
    }
}
