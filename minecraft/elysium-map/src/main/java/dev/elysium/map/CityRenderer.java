package dev.elysium.map;

import folk.sisby.antique_atlas.gui.AtlasRenderer;
import folk.sisby.antique_atlas.util.DrawBatcher;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.ChunkPos;

/**
 * Cities. Close up, each building's footprint is inked, so the real street grid shows. Zoomed out, where the streets
 * would be noise, each city is one drawing.
 */
public final class CityRenderer {
	/** The widest scale, in chunks per tile, that still draws footprints. */
	public static final int MAX_GRID_CHUNKS = 2;
	/** A city smaller than this many chunks gets no drawing. */
	private static final int MIN_CHUNKS = 12;
	private static final Identifier WHITE = Identifier.fromNamespaceAndPath("elysium_map", "white.png");
	private static final Identifier SPRITE = Identifier.fromNamespaceAndPath("elysium_map", "textures/city.png");
	private static final int SPRITE_SIZE = 48;
	private static final int INK = 0x330000, FILL = 0x8A5A3C;

	private static List<int[]> cities = List.of(); // centre chunk x, z
	private static SurfaceTiling citiesOf;
	private static int citiesVersion;

	private CityRenderer() {
	}

	public static void render(AtlasRenderer map, GuiGraphicsExtractor context, float alpha) {
		SurfaceTiling surface = map.worldAtlasData().surface();
		if (surface.city().isEmpty()) return;
		int left = map.bookX() + AtlasRenderer.MAP_BORDER_WIDTH, top = map.bookY() + AtlasRenderer.MAP_BORDER_HEIGHT;
		int right = left + map.mapWidth(), bottom = top + map.mapHeight();
		boolean grid = map.tileChunks() <= MAX_GRID_CHUNKS;
		double chunkPixels = (double) map.tilePixels() / map.tileChunks();
		float scale = (float) (map.mapScale() / map.guiScale());

		context.enableScissor(left, top, right, bottom);
		if (grid) {
			int startX = map.screenXToWorldX(left) >> 4, startZ = map.screenYToWorldZ(top) >> 4;
			int endX = map.screenXToWorldX(right) >> 4, endZ = map.screenYToWorldZ(bottom) >> 4;
			context.pose().pushMatrix();
			context.pose().translate(Math.round(map.worldXToScreenX(startX << 4)), Math.round(map.worldZToScreenY(startZ << 4)));
			context.pose().scale(scale, scale);
			try (DrawBatcher batcher = new DrawBatcher(context, WHITE, 1, 1)) {
				for (LongIterator it = surface.city().iterator(); it.hasNext(); ) {
					long key = it.nextLong();
					int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
					if (x < startX || x > endX || z < startZ || z > endZ) continue;
					int drawX = (int) Math.floor((x - startX) * chunkPixels), drawY = (int) Math.floor((z - startZ) * chunkPixels);
					draw(batcher, surface.footprint(x, z), Math.min(16, (int) chunkPixels), drawX, drawY, (int) chunkPixels, alpha);
				}
			}
			context.pose().popMatrix();
		}

		if (!grid) {
			for (int[] centre : cities(surface)) {
				int x = (int) Math.round(map.worldXToScreenX((centre[0] << 4) + 8)), y = (int) Math.round(map.worldZToScreenY((centre[1] << 4) + 8));
				context.pose().pushMatrix();
				context.pose().translate(x, y);
				context.pose().scale(scale, scale);
				try (DrawBatcher batcher = new DrawBatcher(context, SPRITE, SPRITE_SIZE, SPRITE_SIZE)) {
					batcher.add(-SPRITE_SIZE / 2, -SPRITE_SIZE / 2, SPRITE_SIZE, SPRITE_SIZE, 0, 0, SPRITE_SIZE, SPRITE_SIZE, ARGB.color((int) (alpha * 255), 0xFFFFFF));
				}
				context.pose().popMatrix();
			}
		}
		context.disableScissor();
	}

	/** Inks the built cells of one chunk: dark outlines, lighter roofs, bare streets. */
	private static void draw(DrawBatcher batcher, long[] mask, int cells, int drawX, int drawY, int chunkPixels, float alpha) {
		if (cells <= 0) return;
		boolean[][] built = new boolean[cells][cells];
		for (int z = 0; z < cells; z++) {
			for (int x = 0; x < cells; x++) {
				int bit = (z * 16 / cells) * 16 + x * 16 / cells;
				built[z][x] = (mask[bit >> 6] >> (bit & 63) & 1) != 0;
			}
		}
		int ink = ARGB.color((int) (alpha * 220), INK), fill = ARGB.color((int) (alpha * 150), FILL);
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

	/** Centres of the connected groups of city chunks. */
	private static List<int[]> cities(SurfaceTiling surface) {
		if (surface == citiesOf && surface.cityVersion() == citiesVersion) return cities;
		citiesOf = surface;
		citiesVersion = surface.cityVersion();
		List<int[]> found = new ArrayList<>();
		LongOpenHashSet left = new LongOpenHashSet(surface.city());
		LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
		while (!left.isEmpty()) {
			long first = left.iterator().nextLong();
			left.remove(first);
			queue.enqueue(first);
			long sumX = 0, sumZ = 0;
			int count = 0;
			while (!queue.isEmpty()) {
				long key = queue.dequeueLong();
				int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
				sumX += x;
				sumZ += z;
				count++;
				// Parks and flooded blocks leave gaps, so chunks up to 3 apart are the same city.
				for (int dx = -3; dx <= 3; dx++) {
					for (int dz = -3; dz <= 3; dz++) {
						long next = ChunkPos.pack(x + dx, z + dz);
						if (left.remove(next)) queue.enqueue(next);
					}
				}
			}
			if (count >= MIN_CHUNKS) found.add(new int[]{(int) (sumX / count), (int) (sumZ / count)});
		}
		cities = found;
		return cities;
	}
}
