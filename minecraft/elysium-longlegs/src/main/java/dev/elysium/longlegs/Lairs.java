package dev.elysium.longlegs;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Where they turn up. A buried computer is known by what it is made of, plates of blackstone and tuff with sculk grown over
 * it, out of the sky's sight: so this mod needs nothing from the world generator, and the odd stone hall a player builds in a
 * cave under a sculk patch counts too.
 */
final class Lairs {
    /** One longlegs to this far around a player, and how often a place for one is looked for. */
    private static final int ALONE = 80, EVERY = 200;

    static void tick(ServerLevel level) {
        if (level.getGameTime() % EVERY != 0 || level.getDifficulty() == Difficulty.PEACEFUL) return;
        for (ServerPlayer player : level.players()) {
            // Out of sight of the sky: a computer under a high plateau is far above sea level.
            if (player.isSpectator() || level.canSeeSky(player.blockPosition())) continue;
            if (!level.getEntitiesOfClass(Longlegs.class, new AABB(player.blockPosition()).inflate(ALONE)).isEmpty()) continue;
            RandomSource r = level.getRandom();
            for (int tries = 0; tries < 40; tries++) {
                double turn = r.nextDouble() * Math.PI * 2, far = 24 + r.nextInt(24);
                BlockPos p = player.blockPosition().offset((int) (Math.cos(turn) * far), r.nextInt(25) - 8, (int) (Math.sin(turn) * far));
                if (!level.isLoaded(p) || !Longlegs.open(level, p) || Longlegs.open(level, p.below()) || !machine(level, p, r)) continue;
                Longlegs made = ElysiumLonglegs.LONGLEGS.spawn(level, p, EntitySpawnReason.NATURAL);
                if (made != null) break;
            }
        }
    }

    private static boolean machine(ServerLevel level, BlockPos at, RandomSource r) {
        int plate = 0, sculk = 0;
        for (int i = 0; i < 160 && (plate < 3 || sculk < 3); i++) {
            BlockPos p = at.offset(r.nextInt(17) - 8, r.nextInt(9) - 4, r.nextInt(17) - 8);
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            if (s.is(Blocks.SCULK)) sculk++;
            else if (s.is(Blocks.POLISHED_BLACKSTONE) || s.is(Blocks.POLISHED_BLACKSTONE_BRICKS) || s.is(Blocks.TUFF_BRICKS) || s.is(Blocks.POLISHED_TUFF) || s.is(Blocks.DEEPSLATE_TILES)) plate++;
        }
        return plate >= 3 && sculk >= 3;
    }
}
