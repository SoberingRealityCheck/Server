package dev.elysium.atlas.mixin;

import dev.elysium.atlas.nether.HangingRoof;
import dev.elysium.atlas.nether.NetherMap;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.heightproviders.HeightProvider;
import net.minecraft.world.level.levelgen.placement.HeightRangePlacement;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.stream.Stream;

/**
 * Ores, glowstone and vines are scattered over the Nether's whole height, so in a taller one there would be fewer everywhere.
 * Here each is placed as in vanilla's 128 blocks, and as often again in what lies above, where its range reaches that far.
 */
@Mixin(HeightRangePlacement.class)
public class NetherHeightRangeMixin {
    @Shadow @Final private HeightProvider height;

    @Inject(method = "getPositions", at = @At("HEAD"), cancellable = true)
    private void elysium$tallNether(PlacementContext context, RandomSource random, BlockPos at, CallbackInfoReturnable<Stream<BlockPos>> cir) {
        int tall = HangingRoof.HEIGHT;
        if (tall <= 128 || !NetherMap.active() || context.getLevel().getLevel().dimension() != Level.NETHER) return;
        Stream.Builder<BlockPos> out = Stream.builder();
        out.add(at.atY(height.sample(random, new WorldGenerationContext(context.getLevel().getLevel().getChunkSource().getGenerator(), LevelHeightAccessor.create(0, 128)))));
        double tries = tall / 128.0;
        for (int n = (int) tries + (random.nextDouble() < tries % 1 ? 1 : 0); n > 0; n--) {
            int y = height.sample(random, context);
            if (y >= 128) out.add(at.atY(y));
        }
        cir.setReturnValue(out.build());
    }
}
