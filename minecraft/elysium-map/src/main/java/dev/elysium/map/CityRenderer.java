package dev.elysium.map;

import folk.sisby.antique_atlas.gui.AtlasRenderer;
import folk.sisby.antique_atlas.util.DrawBatcher;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.ChunkPos;

/**
 * City streets. Each building's footprint is inked, so the real street grid shows. Past {@link #MAX_GRID_CHUNKS} the
 * city is an ordinary tile drawing instead ({@link SurfaceTiling#isCity}).
 */
public final class CityRenderer {
	/** The widest scale, in chunks per tile, that still draws footprints. */
	public static final int MAX_GRID_CHUNKS = SurfaceTiling.CITY_TILE_CHUNKS / 2;
	private static final Identifier WHITE = Identifier.fromNamespaceAndPath("elysium_map", "white.png");
	private static final int TILE_INK = 0x330000, TILE_FILL = 0x8A5A3C;
	/** On the charcoal map the streets are drawn with the same stick as everything else. */
	private static final int CHARCOAL_INK = 0x2E2420, CHARCOAL_FILL = 0x6E625A;

	private CityRenderer() {
	}

	public static void render(AtlasRenderer map, GuiGraphicsExtractor context, float alpha) {
		SurfaceTiling surface = map.worldAtlasData().surface();
		if (surface.city().isEmpty() || map.tileChunks() > MAX_GRID_CHUNKS) return;
		int left = map.bookX() + AtlasRenderer.MAP_BORDER_WIDTH, top = map.bookY() + AtlasRenderer.MAP_BORDER_HEIGHT;
		double chunkPixels = (double) map.tilePixels() / map.tileChunks();
		float scale = (float) (map.mapScale() / map.guiScale());

		context.enableScissor(left, top, left + map.mapWidth(), top + map.mapHeight());
		int startX = map.screenXToWorldX(left) >> 4, startZ = map.screenYToWorldZ(top) >> 4;
		int endX = map.screenXToWorldX(left + map.mapWidth()) >> 4, endZ = map.screenYToWorldZ(top + map.mapHeight()) >> 4;
		context.pose().pushMatrix();
		context.pose().translate(Math.round(map.worldXToScreenX(startX << 4)), Math.round(map.worldZToScreenY(startZ << 4)));
		context.pose().scale(scale, scale);
		try (DrawBatcher batcher = new DrawBatcher(context, WHITE, 1, 1)) {
			for (LongIterator it = surface.city().iterator(); it.hasNext(); ) {
				long key = it.nextLong();
				int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
				if (x < startX || x > endX || z < startZ || z > endZ) continue;
				int drawX = (int) Math.floor((x - startX) * chunkPixels), drawY = (int) Math.floor((z - startZ) * chunkPixels);
				int size = Math.max(1, (int) chunkPixels);
				draw(batcher, surface.footprint(x, z), Math.min(16, size), drawX, drawY, size, alpha);
			}
		}
		context.pose().popMatrix();
		context.disableScissor();
	}

	/** Inks the built cells of one chunk: dark outlines, lighter roofs, bare streets. A cell is built if half its columns are. */
	private static void draw(DrawBatcher batcher, long[] mask, int cells, int drawX, int drawY, int chunkPixels, float alpha) {
		int[][] count = new int[cells][cells];
		for (int bit = 0; bit < 256; bit++) {
			if ((mask[bit >> 6] >> (bit & 63) & 1) != 0) count[(bit >> 4) * cells / 16][(bit & 15) * cells / 16]++;
		}
		boolean[][] built = new boolean[cells][cells];
		for (int z = 0; z < cells; z++) {
			for (int x = 0; x < cells; x++) built[z][x] = count[z][x] * cells * cells >= 128;
		}
		boolean charcoal = folk.sisby.antique_atlas.AntiqueAtlas.CONFIG.sketchMap;
		int ink = ARGB.color((int) (alpha * 220), charcoal ? CHARCOAL_INK : TILE_INK), fill = ARGB.color((int) (alpha * 150), charcoal ? CHARCOAL_FILL : TILE_FILL);
		for (int z = 0; z < cells; z++) {
			int y0 = z * chunkPixels / cells, y1 = (z + 1) * chunkPixels / cells;
			for (int x = 0; x < cells; ) {
				int color = color(built, x, z, ink, fill), run = x + 1;
				while (run < cells && color(built, run, z, ink, fill) == color) run++;
				int x0 = x * chunkPixels / cells, x1 = run * chunkPixels / cells;
				if (color != 0) batcher.add(drawX + x0, drawY + y0, x1 - x0, y1 - y0, 0, 0, 1, 1, color);
				x = run;
			}
		}
	}

	/** A chunk's edge is not an outline, because the building may carry on next door. */
	private static int color(boolean[][] built, int x, int z, int ink, int fill) {
		if (!built[z][x]) return 0;
		int last = built.length - 1;
		boolean edge = x > 0 && !built[z][x - 1] || x < last && !built[z][x + 1] || z > 0 && !built[z - 1][x] || z < last && !built[z + 1][x];
		return edge ? ink : fill;
	}
}
