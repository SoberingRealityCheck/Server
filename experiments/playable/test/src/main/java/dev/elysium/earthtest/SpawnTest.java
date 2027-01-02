package dev.elysium.earthtest;

import com.teamtea.eclipticseasons.common.core.solar.SolarDataManager;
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
 * -Dearthtest.spawns="NAME,x,z;NAME,x,z,TERM": how often a player meets animals. Walks over new land at each place and prints a
 * "meet" line for every land animal that comes within sight, then stands still at night and counts every kind of mob.
 * tools/sightings.py turns the lines into herds. -Dearthtest.walk= sets the blocks walked at each place (default 900, 0 to stand
 * and look), TERM the solar term (10 is July, 22 January; default the world's own), -Dearthtest.rate= the game's ticks a second
 * (more is the same walk in less time, if the machine keeps up), -Dearthtest.pace= the blocks a second (default 5.6, a running player), -Dearthtest.nights=0 skips the night.
 */
public final class SpawnTest extends SurvivalTest {
    private static final String PLACES = System.getProperty("earthtest.spawns", "");
    private static final int LENGTH = Integer.getInteger("earthtest.walk", 900);
    private static final double STRIDE = Double.parseDouble(System.getProperty("earthtest.pace", "5.6")) / 20;
    private static final int NIGHTS = Integer.getInteger("earthtest.nights", 6);
    /** -Dearthtest.wild=true: fish, insects and bats too, each with its page. */
    private static final boolean WILD = Boolean.getBoolean("earthtest.wild");
    /** -Dearthtest.bank=true: follow the water from a place at it instead of walking east. */
    private static final boolean BANK = Boolean.getBoolean("earthtest.bank");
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
        if (System.getProperty("earthtest.rate") != null) run("tick rate " + System.getProperty("earthtest.rate"));
        for (String place : PLACES.split(";")) {
            String[] p = place.split(",");
            section(p[0], () -> {
                if (p.length > 3) { term(Integer.parseInt(p[3])); ticks(100); }
                walk(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            });
        }
    }

    private void term(int term) {
        on(() -> { SolarDataManager year = SolarDataManager.get(level()); year.setSolarTermsDay(term * year.getSolarTermLastingDays() + year.getSolarTermLastingDays() / 2); return null; });
    }

    private void walk(String name, int fromX, int fromZ) {
        noon();
        int[] bank = BANK ? bank(fromX, fromZ) : null;
        int x = bank == null ? fromX : bank[0], z = bank == null ? fromZ : bank[1];
        goTo(new BlockPos(x, ground(x, z), z));
        ticks(100);
        walked = 0;
        met.clear();
        int[] waited = new int[1];
        double[] course = {x + 0.5, z + 0.5, 0};
        moves = () -> {
            if (BANK && tick % 20 == 0) course[2] = alongWater(course);
            double ax = course[0] + Math.cos(course[2]) * STRIDE, az = course[1] + Math.sin(course[2]) * STRIDE;
            int nx = (int) Math.floor(ax), nz = (int) Math.floor(az);
            int farX = (int) Math.floor(ax + Math.cos(course[2]) * 48), farZ = (int) Math.floor(az + Math.sin(course[2]) * 48);
            // Land not made yet would look like land without animals.
            if (walked < LENGTH && cubes().readyAround(new BlockPos(farX, level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, farX, farZ), farZ))) {
                walked += STRIDE;
                course[0] = ax;
                course[1] = az;
                player.snapTo(ax, level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nx, nz), az);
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

    /** The nearest bank of a river or lake, or null if there is none within 4 km. */
    private int[] bank(int x, int z) {
        var ground = dev.elysium.atlas.flora.Ground.of((net.minecraft.world.level.Level) level());
        for (int far = 0; far < 4000; far += 24) for (double turn = 0; turn < 2 * Math.PI; turn += 24.0 / (far + 24)) {
            int bx = x + (int) (Math.cos(turn) * far), bz = z + (int) (Math.sin(turn) * far);
            double calm = Land.await(cubes().generator(), () -> (int) (100 * ground.calm(bx, bz)));
            if (calm > 10 && calm < 60) { log("   bank at " + bx + " " + bz); return new int[]{bx, bz}; }
        }
        return null;
    }

    /** The heading, not far from the one held, that keeps to the bank of a river or lake. */
    private double alongWater(double[] course) {
        var ground = dev.elysium.atlas.flora.Ground.of((net.minecraft.world.level.Level) level());
        double best = course[2], least = Double.MAX_VALUE;
        for (int i = -6; i <= 6; i++) {
            double to = course[2] + i * Math.PI / 12, score = Math.abs(i) * 0.02;
            try { for (int far = 8; far <= 32; far += 8) score += Math.abs(ground.calm((int) (course[0] + Math.cos(to) * far), (int) (course[1] + Math.sin(to) * far)) - 0.35); }
            catch (RuntimeException late) { continue; }
            if (score < least) { least = score; best = to; }
        }
        return best;
    }

    private int ground(int x, int z) { return Land.await(cubes().generator(), () -> cubes().generator().surfaceY(x, z)) + 1; }

    private void look(String place) {
        for (Mob mob : level().getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(SIGHT), m -> WILD ? m.getType().getCategory() != MobCategory.MONSTER && m.getType().getCategory() != MobCategory.MISC || form(m) != null : m.getType().getCategory() == MobCategory.CREATURE)) {
            if (met.contains(mob.getUUID()) || WILD && !player.hasLineOfSight(mob)) continue;
            met.add(mob.getUUID());
            BlockPos at = mob.blockPosition();
            log("meet " + place + " " + (int) walked + " " + BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()) + " " + at.getX() + " " + at.getZ()
                    + " " + look(mob) + " " + level().getBiome(at).getRegisteredName() + " " + form(mob));
        }
    }

    /** Its page in the Field Guide. By name: the test also runs without that mod. */
    private static String form(Mob mob) {
        try { return (String) Class.forName("dev.elysium.fauna.ElysiumFauna").getMethod("form", net.minecraft.world.entity.Entity.class).invoke(null, mob); }
        catch (ReflectiveOperationException none) { return null; }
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
