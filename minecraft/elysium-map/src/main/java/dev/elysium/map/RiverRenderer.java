package dev.elysium.map;

import folk.sisby.antique_atlas.gui.AtlasRenderer;
import folk.sisby.antique_atlas.util.DrawBatcher;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/**
 * Draws rivers and streams that are too narrow for a water tile, from the water columns of each chunk.
 * One map pixel covers one block at the closest scale. Banks are ink, open water between them is bare paper.
 */
public final class RiverRenderer {
	/** Past this scale a chunk is a few pixels wide and streams would only be noise. */
	public static final int MAX_TILE_CHUNKS = 4;
	private static final Identifier WHITE = Identifier.fromNamespaceAndPath("elysium_map", "white.png");
	private static final int INK = 0x330000, PAPER = 0xEBD2A3;

	private RiverRenderer() {
	}

	public static void render(AtlasRenderer map, GuiGraphicsExtractor context, float alpha) {
		SurfaceTiling surface = map.worldAtlasData().surface();
		int left = map.bookX() + AtlasRenderer.MAP_BORDER_WIDTH, top = map.bookY() + AtlasRenderer.MAP_BORDER_HEIGHT;
		int startX = map.screenXToWorldX(left) >> 4, startZ = map.screenYToWorldZ(top) >> 4;
		int endX = map.screenXToWorldX(left + map.mapWidth()) >> 4, endZ = map.screenYToWorldZ(top + map.mapHeight()) >> 4;

		int chunkPixels = Math.max(1, map.tilePixels() / map.tileChunks());
		int cells = Math.min(16, chunkPixels); // water cells along a chunk's side
		int cellPixels = chunkPixels / cells;
		float scale = (float) (map.mapScale() / map.guiScale());

		context.pose().pushMatrix();
		context.pose().translate(Math.round(map.worldXToScreenX(startX << 4)), Math.round(map.worldZToScreenY(startZ << 4)));
		context.pose().scale(scale, scale);
		try (DrawBatcher batcher = new DrawBatcher(context, WHITE, 1, 1)) {
			for (int x = startX; x <= endX; x++) {
				for (int z = startZ; z <= endZ; z++) {
					long[] water = surface.channel(x, z);
					if (water != null) draw(batcher, water, cells, (x - startX) * chunkPixels, (z - startZ) * chunkPixels, cellPixels, alpha);
				}
			}
		}
		context.pose().popMatrix();
	}

	private static void draw(DrawBatcher batcher, long[] water, int cells, int drawX, int drawY, int cellPixels, float alpha) {
		boolean[][] wet = new boolean[cells][cells];
		int blocks = 16 / cells;
		for (int bit = 0; bit < 256; bit++) {
			if ((water[bit >> 6] >> (bit & 63) & 1) != 0) wet[(bit >> 4) / blocks][(bit & 15) / blocks] = true;
		}
		int ink = ARGB.color((int) (alpha * 191), INK), paper = ARGB.color((int) (alpha * 255), PAPER);
		for (int z = 0; z < cells; z++) {
			for (int x = 0; x < cells; ) {
				int color = color(wet, x, z, ink, paper), run = x + 1;
				while (run < cells && color(wet, run, z, ink, paper) == color) run++;
				if (color != 0) batcher.add(drawX + x * cellPixels, drawY + z * cellPixels, (run - x) * cellPixels, cellPixels, 0, 0, 1, 1, color);
				x = run;
			}
		}
	}

	private static int color(boolean[][] wet, int x, int z, int ink, int paper) {
		if (!wet[z][x]) return 0;
		int last = wet.length - 1;
		boolean bank = x > 0 && !wet[z][x - 1] || x < last && !wet[z][x + 1] || z > 0 && !wet[z - 1][x] || z < last && !wet[z + 1][x];
		return bank ? ink : paper;
	}
}
