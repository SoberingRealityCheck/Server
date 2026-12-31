package dev.elysium.earthtest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;

/**
 * Whether the villages of vanilla and the mods are gone from land nobody visited, and whole where players had been.
 * -Dearthtest.villages=x,z,WHEN with a place that has one in a build from before: "before" visits it from one side in that
 * build, "after" boots the same world with this one (and another -Dchunks3.edition), "fresh" asks a new world.
 */
public final class VillageTest extends DomainTest {
    private static final String PLACE = System.getProperty("earthtest.villages");

    @Override boolean wanted() { return PLACE != null; }
    @Override void reload() { play(); }

    private BlockPos village(int x, int z, int chunks) {
        // Off the server's own thread, which never waits for map data.
        var known = level().registryAccess().lookupOrThrow(Registries.STRUCTURE);
        var gen = cubes().generator();
        return dev.elysium.earth.Land.await(gen, () -> gen.locate(s -> { String id = known.wrapAsHolder(s).getRegisteredName(); return id.startsWith("minecraft:village_") || id.startsWith("terralith:fortified") || id.startsWith("joshie:village"); }, x, z, chunks));
    }

    @Override void play() {
        String[] p = PLACE.split(",");
        int x = Integer.parseInt(p[0]), z = Integer.parseInt(p[1]);
        player = join("Tester");
        run("gamemode spectator");
        BlockPos there = village(x, z, 12);
        if (p[2].equals("fresh")) { check("no village where nobody had been", there == null, there); return; }
        // One seen from one side only is in the save whole, and no longer placed (VanillaStructures.cut), so there may be none to locate.
        if (p[2].equals("before")) check("the village stands", there != null, there); else log("   placed again: " + there);
        int level = ground(x, z).getY();
        // First from one side only, so that a village cut in half would show.
        arrive(ground(x + (p[2].equals("before") ? -60 : 40), z).above(10));
        ticks(200);
        int[] sides = on(() -> {
            int[] n = new int[2];
            for (BlockPos q : BlockPos.betweenClosed(x - 90, level - 25, z - 90, x + 90, level + 30, z + 90)) {
                var state = level().getBlockState(q);
                if (state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS) || state.is(net.minecraft.tags.BlockTags.BEDS)) n[q.getX() < x ? 0 : 1]++;
            }
            return n;
        });
        check("with doors and beds on both sides", sides[0] > 0 && sides[1] > 0, sides[0] + " and " + sides[1]);
    }
}
