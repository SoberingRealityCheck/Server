package dev.elysium.grass;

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
    private static final float[] KEEP = {1.0F, 0.62F, 0.34F, 0.14F, 0F};
    private static volatile Vec3 anchor;
    private static ClientLevel world;

    /** Share of tufts to draw at a block: one value for its whole section. */
    static float keep(int x, int y, int z) {
        Vec3 a = anchor;
        return a == null ? 0F : KEEP[ring(a, x >> 4, y >> 4, z >> 4)];
    }

    private static int ring(Vec3 a, int sx, int sy, int sz) {
        double dx = (sx << 4) + 8 - a.x, dy = (sy << 4) + 8 - a.y, dz = (sz << 4) + 8 - a.z;
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz) / ElysiumGrass.settings.distance;
        return d < 0.34 ? 0 : d < 0.56 ? 1 : d < 0.78 ? 2 : d < 1.0 ? 3 : 4;
    }

    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null) {
            world = null;
            anchor = null;
            return;
        }
        if (Seasons.tick(level)) world = null; // the grass is drawn anew for each season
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
        int cx = SectionPos.blockToSectionCoord(centre.x), cz = SectionPos.blockToSectionCoord(centre.z);
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    int y = level.getSectionYFromSectionIndex(i);
                    if (ring(old, x, y, z) == ring(now, x, y, z) || sections[i].hasOnlyAir()
                            || !sections[i].maybeHas(s -> s.is(Blocks.GRASS_BLOCK))) continue;
                    level.setSectionRangeDirty(x, y, z, x, y, z);
                }
            }
        }
    }
}
