package dev.elysium.earthtest;

import dev.elysium.atlas.nether.Lethe;
import dev.elysium.atlas.nether.StarCaverns;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.squid.GlowSquid;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** -Dearthtest.lethe=x,z: stands beside the river Lethe nearest to a place in the Nether and counts the glow squids that come. */
public final class LetheTest extends SurvivalTest {
    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || System.getProperty("earthtest.lethe") == null) return;
        start(() -> section("lethe", this::squids));
    }
    @Override boolean wanted() { return false; }

    private void squids() {
        String[] at = System.getProperty("earthtest.lethe").split(",");
        BlockPos river = on(() -> river(Integer.parseInt(at[0]), Integer.parseInt(at[1])));
        check("a river near " + at[0] + " " + at[1], river != null, river);
        if (river == null) return;
        ServerLevel nether = on(() -> server.getLevel(Level.NETHER));
        player = join("Angler");
        run("gamemode creative");
        run("gamerule minecraft:spawn_mobs true");
        on(() -> {
            nether.getChunkAt(river);
            nether.setBlockAndUpdate(river.above(6), Blocks.GLASS.defaultBlockState());
            return player.teleportTo(nether, river.getX() + 0.5, river.getY() + 7, river.getZ() + 0.5, Set.of(), 0, 0, true);
        });
        int most = 0;
        for (int s = 0; s <= 90; s += 10) {
            List<GlowSquid> all = near(nether, river);
            most = Math.max(most, all.size());
            log(String.format("%2d s: %d glow squids", s, all.size()));
            if (s < 90) ticks(200);
        }
        List<GlowSquid> all = near(nether, river);
        check("glow squids came", most > 0, most + " at most");
        check("no crowd", most <= 12, most + " at most");
        check("all of them swim in the Lethe", on(() -> all.stream().allMatch(q -> nether.getFluidState(q.blockPosition()).getType() instanceof Lethe && q.isInWater())), all.size());
        check("and are well", on(() -> all.stream().allMatch(q -> q.isAlive() && q.getHealth() == q.getMaxHealth())), all.stream().map(q -> q.blockPosition().toShortString()).collect(Collectors.joining("; ")));
    }

    private List<GlowSquid> near(ServerLevel level, BlockPos at) {
        return on(() -> level.getEntitiesOfClass(GlowSquid.class, new AABB(at).inflate(140)));
    }

    /** The middle of the nearest river, well inside a star cavern, or null within 3,000 blocks. */
    static BlockPos river(int x0, int z0) {
        for (int r = 0; r <= 3000; r += 8) for (int k = 0; k < Math.max(1, r); k += 8) {
            for (int[] p : new int[][]{{-r + 2 * k, -r}, {-r + 2 * k, r}, {-r, -r + 2 * k}, {r, -r + 2 * k}}) {
                double inside = StarCaverns.inside(x0 + p[0], z0 + p[1]);
                if (inside > 80 && StarCaverns.bank(x0 + p[0], z0 + p[1], inside) < -5) return new BlockPos(x0 + p[0], StarCaverns.WATER, z0 + p[1]);
            }
        }
        return null;
    }
}
