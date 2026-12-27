package io.github.mortuusars.envelope.fabric.mixin.ghost;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.mortuusars.envelope.world.entity.Pigeon;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Zombie.class)
public class ZombieMixin {
    @WrapOperation(method = "lambda$convertVillagerToZombieVillager$0", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/monster/zombie/ZombieVillager;finalizeSpawn(Lnet/minecraft/world/level/ServerLevelAccessor;Lnet/minecraft/world/DifficultyInstance;Lnet/minecraft/world/entity/EntitySpawnReason;Lnet/minecraft/world/entity/SpawnGroupData;)Lnet/minecraft/world/entity/SpawnGroupData;"))
    private SpawnGroupData onZombieVillagerSpawn(ZombieVillager instance, ServerLevelAccessor level, DifficultyInstance difficulty,
                                                 EntitySpawnReason spawnType, SpawnGroupData spawnGroupData, Operation<SpawnGroupData> original) {
        Pigeon.trySpawnGhost(level.getLevel(), instance);
        return original.call(instance, level, difficulty, spawnType, spawnGroupData);
    }
}
