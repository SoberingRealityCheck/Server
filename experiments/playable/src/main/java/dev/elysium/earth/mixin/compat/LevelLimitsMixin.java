package dev.elysium.earth.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.earth.compat.Limits;
import io.github.pirut.chunks3.CubeWorld;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Blocks, creatures and gear that hold themselves to the level's height: give them the cubic one. */
@Pseudo
@Mixin(targets = {
        "net.blay09.mods.waystones.block.WaystoneBlockBase",
        "com.tiviacz.travelersbackpack.util.BackpackDeathHelper",
        "com.tiviacz.travelersbackpack.entity.BackpackItemEntity",
        "dev.birdsandflocks.variant.fabric.mc26_2.bird.BirdLandingSites",
        "dev.birdsandflocks.variant.fabric.mc26_2.bird.FlockFollowGoal",
        "dev.birdsandflocks.variant.fabric.mc26_2.bird.SkyFlightGoal",
        "com.crispytwig.naturalist.world.entity.TerrainLegSolver$Leg",
        "com.crispytwig.naturalist.world.entity.animal.dragonfly.Dragonfly",
        "com.crispytwig.naturalist.world.entity.animal.vulture.Vulture$HighAltitudeFlyingWanderGoal",
        "com.github.eterdelta.crittersandcompanions.entity.SeaBunnyEntity$RandomStrollGoal",
        "com.faboslav.friendsandfoes.common.entity.IllusionerEntity",
        "com.faboslav.friendsandfoes.common.entity.ai.brain.task.glare.GlareStrollTask",
        "com.faboslav.friendsandfoes.common.entity.ai.brain.task.rascal.RascalWaitForPlayerTask",
        "com.faboslav.friendsandfoes.common.util.PlayerIllusionUtil",
        "com.faboslav.friendsandfoes.common.util.TotemUtil",
        "com.cicada.chimes.block.BambooWindChimeBlock",
        "com.cicada.chimes.block.WindBellBlock",
        "com.cicada.chimes.block.WindChimeBlock",
        "com.cicada.chimes.block.WindChimeTyableBlock",
        "com.terraformersmc.terrestria.block.TallCattailBlock",
        "net.frozenblock.lib.block.api.WaterloggableTallFlowerBlock",
        "net.frozenblock.wilderwild.block.CoconutBlock",
        "net.frozenblock.wilderwild.entity.FallingLeafTicker",
        "noobanidus.mods.lootr.common.block.LootrBrushableBlock",
        "milkucha.trmt.block.ErodedSandBlock"}, remap = false)
abstract class LevelLimitsMixin {
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMinY()I"))
    private static int earth$bottom(Level level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.MIN_Y : original.call(level); }
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getMinY()I"))
    private static int earth$serverBottom(ServerLevel level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.MIN_Y : original.call(level); }
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMaxY()I"))
    private static int earth$top(Level level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.VANILLA_TOP : original.call(level); }
    /** These callers all compare a Y with it, as if levels started at 0. */
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getHeight()I"))
    private static int earth$height(Level level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.VANILLA_TOP + 1 : original.call(level); }
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getLogicalHeight()I"))
    private static int earth$logicalHeight(ServerLevel level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.VANILLA_TOP - CubeWorld.MIN_Y + 1 : original.call(level); }
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isOutsideBuildHeight(I)Z"))
    private static boolean earth$outside(Level level, int y, Operation<Boolean> original) { return Limits.cubic(level) ? !CubeWorld.inRange(y) : original.call(level, y); }
}
