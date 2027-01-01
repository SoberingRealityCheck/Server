package dev.elysium.earthtest;

import folk.sisby.surveyor.structure.WorldStructures;
import java.util.TreeSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * -Dearthtest.restart=name,x,z;... a player joins and stands at each place for -Dearthtest.seconds (40), in a new world and after a
 * restart. Logs the longest the server stood still there, then which structures reach the land in view and which are on the map:
 * the lists must be the same in both runs, and from one version to the next.
 */
public final class RestartTest extends SurvivalTest {
    private static final String PLACES = System.getProperty("earthtest.restart");

    @Override boolean wanted() { return PLACES != null; }
    @Override void play() { stand(); }
    @Override void reload() { stand(); }

    private void stand() {
        int seconds = Integer.getInteger("earthtest.seconds", 40), view = server.getPlayerList().getViewDistance();
        ticks(Integer.getInteger("earthtest.wait", 0));
        worst = 0;
        player = join("Tester");
        run("gamemode spectator");
        ticks(20);
        log("joining: stood still for " + worst + " ms at most");
        for (String place : PLACES.split(";")) {
            String[] at = place.split(",");
            int x = Integer.parseInt(at[1]), z = Integer.parseInt(at[2]), y = cubes().generator().surfaceY(x, z) + 20;
            on(() -> player.teleportTo(level(), x + 0.5, y, z + 0.5, java.util.Set.of(), 0, 0, true));
            worst = 0;
            ticks(seconds * 20);
            log(at[0] + ": stood still for " + worst + " ms at most");
            TreeSet<String> there = new TreeSet<>();
            for (int cx = (x >> 4) - view; cx <= (x >> 4) + view; cx++) for (int cz = (z >> 4) - view; cz <= (z >> 4) + view; cz++) {
                // Not on the server's thread, so this waits for the answer.
                for (StructureStart start : cubes().generator().structureStarts(cx, cz))
                    there.add(level().registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure()) + "@" + start.getChunkPos() + start.getBoundingBox());
            }
            there.forEach(one -> log(at[0] + " has " + one));
            TreeSet<String> mapped = new TreeSet<>();
            on(() -> { WorldStructures.of(level()).keySet(null).forEach((key, chunk) -> mapped.add(key.identifier() + "@" + chunk)); return null; });
            mapped.forEach(one -> log(at[0] + " maps " + one));
        }
        check("still running", true, PLACES);
    }
}
