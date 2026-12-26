package dev.elysium.grass;

import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/**
 * Fewer tufts further out. A chunk section's picture is built once and kept, so
 * the distance is measured to an anchor that follows the camera in steps, and
 * only sections that change ring, and that hold grass, are built again.
 */
final class Rings {
    private static final int STEP = 16;
    /** How the grass fades out: how tall it stands, how dark the ground under it is. */
    private static final float[] FADE = {1.0F, 1.0F, 0.62F, 0.34F, 0.14F, 0F};
    /**
     * Share of tufts drawn. Looking across a field, the sight line passes through
     * more grass the further off it is, so fewer tufts close it just as well:
     * about one over the distance. Without taper, as many as FADE, to compare.
     */
    private static final float[] KEEP = {1.0F, 0.75F, 0.36F, 0.20F, 0.10F, 0F};
    /** Where each ring ends, from the section's nearest point, as a share of the distance. */
    private static final float[] REACH = {0.085F, 0.25F, 0.44F, 0.66F, 0.90F};
    private static volatile Vec3 anchor;
    private static ClientLevel world;

    /** The ring a block is in: one for its whole section. 0 is nearest, the last has no tufts. */
    static int ring(int x, int y, int z) {
        Vec3 a = anchor;
        return a == null ? REACH.length : ring(a, x >> 4, y >> 4, z >> 4);
    }

    static float fade(int ring) {
        return FADE[ring];
    }

    static float keep(int ring) {
        return (ElysiumGrass.settings.taper ? KEEP : FADE)[ring];
    }

    private static int ring(Vec3 a, int sx, int sy, int sz) {
        double dx = beyond((sx << 4) + 8 - a.x), dy = beyond((sy << 4) + 8 - a.y), dz = beyond((sz << 4) + 8 - a.z);
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz) / ElysiumGrass.settings.distance;
        int ring = 0;
        while (ring < REACH.length && d >= REACH[ring]) ring++;
        return ring;
    }

    /** From the middle of a section to its nearest side. */
    private static double beyond(double toMiddle) {
        return Math.max(0, Math.abs(toMiddle) - 8);
    }

    /** Draws all grass in reach anew at the next tick. */
    static void redraw() {
        world = null;
    }

    /** Builds every grassy cube near the camera again, whatever its ring. For the speed test, which changes settings as it goes. */
    static void rebuild(Minecraft mc) {
        redraw();
        Function<SectionPos, LevelChunkSection> cubes = share("chunks3:section");
        if (cubes == null) return;
        SectionPos at = SectionPos.of(mc.gameRenderer.mainCamera().blockPosition());
        for (int x = -9; x <= 9; x++) for (int y = -9; y <= 9; y++) for (int z = -9; z <= 9; z++) {
            SectionPos one = at.offset(x, y, z);
            LevelChunkSection cube = cubes.apply(one);
            if (cube != null && grassy(cube)) Rings.<Consumer<SectionPos>>share("chunks3:refresh").accept(one);
        }
    }

    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null) {
            world = null;
            anchor = null;
            return;
        }
        if (Seasons.changed()) world = null; // the grass is drawn anew as the year goes on
        Vec3 now = mc.gameRenderer.mainCamera().position();
        Vec3 old = level == world ? anchor : null;
        if (old != null && old.distanceToSqr(now) < STEP * STEP) return;
        world = level;
        anchor = now;
        if (old == null) {
            // compared with nowhere, every section in reach has changed
            change(level, new Vec3(now.x, 1.0E6, now.z), now, now);
            return;
        }
        change(level, old, now, now);
        // after a long jump, the grass left behind is out of that reach
        if (old.distanceToSqr(now) > 4.0 * STEP * STEP) change(level, old, now, old);
    }

    private static void change(ClientLevel level, Vec3 old, Vec3 now, Vec3 centre) {
        int reach = (ElysiumGrass.settings.distance >> 4) + 3;
        int cx = SectionPos.blockToSectionCoord(centre.x), cy = SectionPos.blockToSectionCoord(centre.y), cz = SectionPos.blockToSectionCoord(centre.z);
        Function<SectionPos, LevelChunkSection> cubes = share("chunks3:section");
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk != null) {
                    LevelChunkSection[] sections = chunk.getSections();
                    for (int i = 0; i < sections.length; i++) {
                        int y = level.getSectionYFromSectionIndex(i);
                        if (ring(old, x, y, z) != ring(now, x, y, z) && grassy(sections[i])) level.setSectionRangeDirty(x, y, z, x, y, z);
                    }
                }
                if (cubes == null) continue;
                // the 1:1 world keeps its blocks in cubes of its own, at any height
                for (int y = cy - reach; y <= cy + reach; y++) {
                    if (ring(old, x, y, z) == ring(now, x, y, z)) continue;
                    SectionPos at = SectionPos.of(x, y, z);
                    LevelChunkSection cube = cubes.apply(at);
                    if (cube != null && grassy(cube)) Rings.<Consumer<SectionPos>>share("chunks3:refresh").accept(at);
                }
            }
        }
    }

    private static boolean grassy(LevelChunkSection section) {
        return !section.hasOnlyAir() && section.maybeHas(s -> s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS));
    }

    /** What Chunks3 offers other mods, or null without it. */
    @SuppressWarnings("unchecked")
    private static <T> T share(String key) {
        return (T) FabricLoader.getInstance().getObjectShare().get(key);
    }
}
