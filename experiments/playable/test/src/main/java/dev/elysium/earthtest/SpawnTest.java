package dev.elysium.earthtest;

import dev.elysium.earth.Land;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * -Dearthtest.spawns="NAME,x,z;NAME,x,z": how often a player meets animals. Walks over new land at each place and prints a
 * "meet" line for every land animal that comes within sight, then stands still at night and counts every kind of mob.
 * tools/sightings.py turns the lines into herds. -Dearthtest.walk= sets the blocks walked at each place (default 900, 0 to stand
 * and look), -Dearthtest.pace= the blocks a second (default 5.6, a running player), -Dearthtest.nights=0 skips the night.
 */
public final class SpawnTest extends SurvivalTest {
    private static final String PLACES = System.getProperty("earthtest.spawns", "");
    private static final int LENGTH = Integer.getInteger("earthtest.walk", 900);
    private static final double STRIDE = Double.parseDouble(System.getProperty("earthtest.pace", "5.6")) / 20;
    private static final int NIGHTS = Integer.getInteger("earthtest.nights", 6);
    /** How near an animal has to be to count as met, sideways and up or down. */
    private static final int SIGHT = 64;

    private final Set<UUID> met = new HashSet<>();
    private volatile double walked;

    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || PLACES.isEmpty()) return;
        start(this::spawns);
    }
    @Override boolean wanted() { return false; }

    private void spawns() {
        player = join("Tester");
        run("gamemode creative");
        run("gamerule advance_time false");
        run("gamerule advance_weather false");
        for (String place : PLACES.split(";")) {
            String[] p = place.split(",");
            section(p[0], () -> walk(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2])));
        }
    }

    private void walk(String name, int x, int z) {
        noon();
        goTo(new BlockPos(x, ground(x, z), z));
        ticks(100);
        walked = 0;
        met.clear();
        int[] waited = new int[1];
        moves = () -> {
            double ahead = walked + STRIDE;
            int nx = (int) Math.floor(x + ahead), far = nx + 48;
            // Land not made yet would look like land without animals.
            if (walked < LENGTH && cubes().readyAround(new BlockPos(far, level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, far, z), z))) {
                walked = ahead;
                player.snapTo(x + ahead, level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nx, z), z + 0.5);
            } else waited[0]++;
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(player.position(), true, false));
            if (tick % 10 == 0) look(name);
        };
        ticks(20);
        boolean arrived = until(LENGTH * 20 + 20, () -> walked >= LENGTH);
        moves = null;
        check(name + ": walked", arrived, (int) walked + " blocks, " + waited[0] / 20 + " s waiting for land, " + met.size() + " land animals");
        if (NIGHTS > 0) midnight();
        for (int i = 0; i < NIGHTS; i++) { ticks(200); log("   night " + name + " " + on(this::about)); }
    }

    private int ground(int x, int z) { return Land.await(cubes().generator(), () -> cubes().generator().surfaceY(x, z)) + 1; }

    private void look(String place) {
        for (Mob mob : level().getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(SIGHT), m -> m.getType().getCategory() == MobCategory.CREATURE)) {
            if (!met.add(mob.getUUID())) continue;
            BlockPos at = mob.blockPosition();
            log("meet " + place + " " + (int) walked + " " + BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()) + " " + at.getX() + " " + at.getZ()
                    + " " + look(mob) + " " + level().getBiome(at).getRegisteredName());
        }
    }

    /** Which skin a Naturalist animal has: an elk is a deer here. */
    private static String look(Mob mob) {
        try { return String.valueOf(mob.getClass().getMethod("getVariantString").invoke(mob)); }
        catch (ReflectiveOperationException none) { return "-"; }
    }

    private Map<String, Integer> about() {
        Map<String, Integer> kinds = new TreeMap<>();
        List<Mob> mobs = level().getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(128));
        for (Mob mob : mobs) kinds.merge(mob.getType().getCategory().getName(), 1, Integer::sum);
        return kinds;
    }
}
