package dev.elysium.fauna.mixin;

import dev.elysium.fauna.ElysiumFauna;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game asks here both to draw an animal and to check that it may stand where it ended up. */
@Mixin(NaturalSpawner.class)
abstract class NaturalSpawnerMixin {
    @Inject(method = "mobsAt", at = @At("RETURN"), cancellable = true)
    private static void elysium$regional(ServerLevel level, StructureManager structures, ChunkGenerator generator, MobCategory category,
                                         BlockPos pos, Holder<Biome> biome, CallbackInfoReturnable<WeightedList<SpawnerData>> cir) {
        WeightedList<SpawnerData> all = cir.getReturnValue(), here = ElysiumFauna.here(level, category, pos, biome == null ? level.getBiome(pos) : biome, all);
        if (here != all) cir.setReturnValue(here);
    }
}
