package dev.elysium.earthtest;

import dev.elysium.earth.Land;
import io.github.pirut.chunks3.gen.CubeGenerator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.scores.ScoreHolder;

/**
 * -Dearthtest.surface=true: which monsters Matcha lets live before and after the dragon falls, at the start, on a low hill,
 * on the coast and at sea; in the open, under a roof, high in a tower and in caves. Needs Matcha.
 * -Dearthtest.sea=true: the sea alone.
 */
public final class SurfaceTest extends SurvivalTest {
    private static final int COAST_X = 2_132_866, COAST_Z = -396_977;
    private static final List<EntityType<? extends Mob>> MONSTERS = List.of(EntityTypes.ZOMBIE, EntityTypes.CREEPER, EntityTypes.SPIDER);

    @Override boolean wanted() { return Boolean.getBoolean("earthtest.surface"); }

    @Override void play() {
        section("spawn", () -> {
            player = join("Tester");
            run("gamemode spectator");
            run("difficulty hard");
            run("gamerule spawn_mobs false");
            midnight();
            BlockPos start = on(() -> level().getRespawnData().pos());
            CubeGenerator land = cubes().generator();
            int sea = land.seaLevel();
            if (!Boolean.getBoolean("earthtest.sea")) land(land, start);
            int[] water = find(700, 700, (x, z) -> land.waterY(x, z) == sea && land.surfaceY(x, z) < sea - 8 ? 1 : 0);
            atSea(water[0], water[1], sea);
            slay();
        });
    }

    private void land(CubeGenerator land, BlockPos start) {
        place("start", start.getX(), start.getZ());
        int[] hill = find(-2000, 0, (x, z) -> land.surfaceY(x, z) >= 150 && land.surfaceY(x, z) <= 330 && land.waterY(x, z) < land.surfaceY(x, z) ? 1 : 0);
        place("low hill", hill[0], hill[1]);
        int[] coast = find(100, 0, (x, z) -> land.surfaceY(x, z) > land.seaLevel() + 1 && land.surfaceY(x, z) < 40 && land.waterY(x, z) < land.surfaceY(x, z) ? 1 : 0);
        place("coast", coast[0], coast[1]);
    }

    /** The first place that fits, walking from New York. */
    private int[] find(int stepX, int stepZ, IntBinaryOperator fits) {
        for (int i = 0; i < 400; i++) {
            int x = COAST_X + i * stepX, z = COAST_Z + i * stepZ;
            if (Land.await(cubes().generator(), () -> fits.applyAsInt(x, z)) == 1) return new int[]{x, z};
        }
        throw new IllegalStateException("no such place");
    }

    private void place(String name, int x, int z) {
        int ground = Land.await(cubes().generator(), () -> cubes().generator().surfaceY(x, z));
        log("   " + name + ": ground " + ground + " at " + x + "," + z);
        spot(name + ", open ground", x, ground + 1, z, false, false);
        spot(name + ", under a roof", x + 16, ground + 1, z, true, false);
        spot(name + ", tower room 60 up", x + 32, ground + 60, z, true, false);
        spot(name + ", cave 40 down", x, ground - 40, z, true, true);
        spot(name + ", cave 150 down", x, ground - 150, z, true, true);
    }

    /** The switch comes from a dragon the player killed, not only from the score. */
    private void slay() {
        dragon(false);
        run("gamemode survival");
        run("effect give @s minecraft:resistance infinite 4 true");
        run("execute in minecraft:the_end run tp @s 0 90 0");
        check("the player is in the End", until(200, () -> player.level().dimension() == Level.END), on(() -> player.level().dimension()));
        run("effect give @s minecraft:slow_falling infinite 0 true");
        until(1800, () -> !((ServerLevel) player.level()).getDragons().isEmpty());
        List<? extends EnderDragon> dragons = on(() -> ((ServerLevel) player.level()).getDragons());
        check("the End has its dragon", dragons.size() == 1, dragons.size() + ", player at " + on(player::position) + ", fight " + on(() -> ((ServerLevel) player.level()).getDragonFight()));
        if (dragons.isEmpty()) return;
        on(() -> { dragons.getFirst().hurt((ServerLevel) player.level(), dragons.getFirst().head, player.damageSources().playerAttack(player), 10_000); return null; });
        check("killing the dragon makes the surface safe", until(600, () -> server.getScoreboard().getPlayerScoreInfo(ScoreHolder.forNameOnly("gamerule"),
                server.getScoreboard().getObjective("gamerule_safe_surface")).value() == 1), "gamerule_safe_surface");
    }

    private void atSea(int x, int z, int sea) {
        BlockPos deep = new BlockPos(x, sea - 6, z);
        goTo(deep);
        until(400, () -> cubes().lightReady(deep));
        for (boolean won : new boolean[]{false, true}) {
            dragon(won);
            check("at sea, 6 down, drowned " + when(won), lives(EntityTypes.DROWNED, deep), at(deep));
        }
    }

    /** A small room (or open floor) and what lives in it. */
    private void spot(String name, int x, int y, int z, boolean roof, boolean cave) {
        BlockPos floor = new BlockPos(x, y, z);
        goTo(floor);
        on(() -> {
            for (BlockPos p : BlockPos.betweenClosed(floor.offset(-4, -1, -4), floor.offset(4, roof ? 4 : 30, 4))) {
                boolean wall = p.getY() < y || roof && (p.getY() == y + 4 || Math.abs(p.getX() - x) == 4 || Math.abs(p.getZ() - z) == 4);
                level().setBlock(p, (wall ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            return null;
        });
        boolean lit = until(400, () -> cubes().lightReady(floor) && level().getBrightness(LightLayer.SKY, floor) == (roof ? 0 : 15));
        check(name + ": sky light", lit, on(() -> level().getBrightness(LightLayer.SKY, floor) + ", sees the sky " + level().canSeeSky(floor)));
        for (boolean won : new boolean[]{false, true}) {
            dragon(won);
            Map<String, Boolean> seen = new LinkedHashMap<>();
            for (EntityType<? extends Mob> type : MONSTERS) seen.put(type.toShortString(), lives(type, floor));
            // Before the dragon: undead anywhere, creepers only below ground, other monsters out of the open.
            boolean right = won ? seen.values().stream().allMatch(alive -> alive == cave)
                    : seen.get("zombie") && seen.get("creeper") == cave && seen.get("spider") == roof;
            check(name + " (Y " + y + ") " + when(won), right, seen);
        }
    }

    private static String when(boolean won) { return won ? "after the dragon" : "before the dragon"; }

    private void dragon(boolean won) {
        run("scoreboard players set gamerule gamerule_safe_surface " + (won ? 1 : 0));
        ticks(2);
    }

    private boolean lives(EntityType<? extends Mob> type, BlockPos at) {
        Mob mob = on(() -> type.spawn(level(), at, EntitySpawnReason.NATURAL));
        if (mob == null) throw new IllegalStateException("no " + type.toShortString() + " at " + at);
        ticks(8);
        boolean alive = on(() -> mob.isAlive() && !mob.isRemoved());
        on(() -> { mob.discard(); return null; });
        return alive;
    }
}
