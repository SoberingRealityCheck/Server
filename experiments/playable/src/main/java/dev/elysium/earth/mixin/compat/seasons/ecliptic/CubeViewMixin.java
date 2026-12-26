package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import com.teamtea.eclipticseasons.api.misc.client.IExtraRendererContextOwner;
import com.teamtea.eclipticseasons.api.misc.client.IMapSlice;
import com.teamtea.eclipticseasons.client.core.context.ExtraRendererContext;
import com.teamtea.eclipticseasons.common.core.map.MapChecker;
import dev.elysium.earth.compat.SeasonView;
import java.util.Arrays;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes a cube's mesh view the kind Ecliptic Seasons adds its snow overlay and seasonal models for, as it does for
 * vanilla's and Sodium's own views. Each view belongs to one mesher thread.
 */
@Mixin(targets = "io.github.pirut.chunks3.client.CubeMesher$View")
abstract class CubeViewMixin implements IMapSlice, IExtraRendererContextOwner {
    @Unique private static final int SIZE = 48, UNKNOWN = Integer.MIN_VALUE;

    @Shadow @Final private int baseX, baseY, baseZ;
    @Shadow private Holder<Biome> biome(int x, int y, int z) { return null; }

    @Unique private int[][] elysium$tops;
    /** By block column, worked out when first asked for: where snow comes to rest, and the highest solid block. */
    @Unique private int[] elysium$rests, elysium$solids;
    @Unique private ExtraRendererContext elysium$context;
    @Unique private BlockPos.MutableBlockPos elysium$modelPos, elysium$scan;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void elysium$init(@Coerce Object snapshot, @Coerce Object field, CallbackInfo info) {
        elysium$tops = ((CubeSnapshotAccess) snapshot).elysium$tops();
        Arrays.fill(elysium$rests = new int[SIZE * SIZE], UNKNOWN);
        Arrays.fill(elysium$solids = new int[SIZE * SIZE], UNKNOWN);
        elysium$context = new ExtraRendererContext();
        elysium$modelPos = new BlockPos.MutableBlockPos();
        elysium$scan = new BlockPos.MutableBlockPos();
    }

    /** The highest such block; the column's sky top when that is above the view, and just below the view when there is none in it. */
    @Unique private int elysium$highest(int[] known, BlockPos pos, Predicate<BlockState> counts) {
        int x = pos.getX() - baseX, z = pos.getZ() - baseZ;
        if (x < 0 || z < 0 || x >= SIZE || z >= SIZE) return pos.getY();
        int cell = z * SIZE + x, y = known[cell];
        if (y != UNKNOWN) return y;
        int[] column = elysium$tops[(z >> 4) * 3 + (x >> 4)];
        int top = column == null ? UNKNOWN : column[(z & 15) << 4 | x & 15];
        if (top >= baseY + SIZE) y = top;
        else for (y = baseY + SIZE - 1; y >= baseY; y--) if (counts.test(getBlockState(elysium$scan.set(pos.getX(), y, pos.getZ())))) break;
        return known[cell] = y;
    }

    @Override public int getBlockHeight(BlockPos pos) { return elysium$highest(elysium$rests, pos, MapChecker::solidTest); }

    @Override public int getSolidBlockHeight(BlockPos pos) { return elysium$highest(elysium$solids, pos, Heightmap.Types.MOTION_BLOCKING.isOpaque()); }

    @Override public int getSurfaceFaceBiomeId(BlockPos pos) {
        Holder<Biome> biome = biome(pos.getX(), pos.getY(), pos.getZ());
        if (biome == null) biome = biome(baseX + SIZE / 2, baseY + SIZE / 2, baseZ + SIZE / 2);
        for (int reach = 4; biome != null && reach < SIZE / 2 && MapChecker.isSmallBiome(biome); reach += 4) for (int side = 0; side < 4; side++) {
            Holder<Biome> near = biome(pos.getX() + (side == 0 ? reach : side == 1 ? -reach : 0), pos.getY(), pos.getZ() + (side == 2 ? reach : side == 3 ? -reach : 0));
            if (near != null && !MapChecker.isSmallBiome(near)) { biome = near; break; }
        }
        if (biome == null) return 0;
        SeasonView.seen(biome);
        return MapChecker.biomeToId(Minecraft.getInstance().level, biome.value());
    }

    @Override public BlockPos.MutableBlockPos getModelCheckPos() { return elysium$modelPos; }
    @Override public ExtraRendererContext eclipticseasons$getContext() { return elysium$context; }
}
