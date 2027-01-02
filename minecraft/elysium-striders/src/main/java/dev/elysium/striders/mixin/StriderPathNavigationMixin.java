package dev.elysium.striders.mixin;

import dev.elysium.striders.Giant;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Left to itself it goes only where it can stand up. Led by a rope or by food, or already under something low, it will fold its legs. */
@Mixin(targets = "net.minecraft.world.entity.monster.Strider$StriderPathNavigation")
abstract class StriderPathNavigationMixin {
    @Redirect(method = "createPathFinder", at = @At(value = "NEW", target = "()Lnet/minecraft/world/level/pathfinder/WalkNodeEvaluator;"))
    private WalkNodeEvaluator elysium$headroom() {
        return new WalkNodeEvaluator() {
            @Override
            public void prepare(PathNavigationRegion region, Mob mob) {
                super.prepare(region, mob);
                boolean led = mob.isLeashed() || mob.getGoalSelector().getAvailableGoals().stream().anyMatch(g -> g.isRunning() && g.getGoal() instanceof TemptGoal);
                if (led && mob instanceof Giant) entityHeight = Mth.floor(Giant.LOW * Giant.build(mob, mob.isBaby()) + 1);
            }
        };
    }
}
