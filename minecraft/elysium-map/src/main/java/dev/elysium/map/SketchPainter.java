package dev.elysium.map;

import java.util.function.BiFunction;
import org.jetbrains.annotations.Nullable;

/**
 * Draws a square of the overworld map as a charcoal sketch: thick wobbly height contours, smudged, with shaded slopes
 * and inked water. Everything is a function of world position, so neighbouring squares join and a redraw doesn't move
 * a line. Distances called pixels are screen pixels of the finished map; {@code scale} is pixels per block.
 *
 * <p>No Minecraft types, so it can run on any thread.
 */
public final class SketchPainter {
	/** One chunk: the ground height of each 4 x 4 cell (x * 4 + z) and a bit per water column (z * 16 + x). */
	public static final short NO_GROUND = Short.MIN_VALUE;

	public record Patch(short[] height, long @Nullable [] water) {
	}

	/** Water share above which a pixel is inked as water. Under half, so a thin stream holds together. */
	private static final float WET = 0.3f;
	private static final int LINE = 0x2E2420, SHADE = 0x3C322E, WATER = 0x463E3E;
	/** Paper left around the square for warps, smudges and the blur of the explored edge. */
	private static final int MARGIN = 48, MASK_CELL = 8, PAD = 8;

	private final BiFunction<Integer, Integer, Patch> land; // by chunk position, null where unexplored
	private final double scale;
	private final long originX, originZ;
	private final int size;

	private final Grid heights, broad, water;
	private final float[] maskNodes;
	private final long maskX, maskZ;
	private final int maskSide;

	private SketchPainter(BiFunction<Integer, Integer, Patch> land, double scale, long originX, long originZ, int size) {
		this.land = land;
		this.scale = scale;
		this.originX = originX;
		this.originZ = originZ;
		this.size = size;
		heights = heightGrid(Math.max(4, (int) Math.round(1 / scale)));
		broad = new Grid(heights.values.clone(), heights.first, heights.firstX, heights.firstZ, heights.spacing, heights.width, heights.depth);
		for (int pass = 0; pass < 12; pass++) blur(broad.values, broad.width); // the lie of a whole hillside
		water = waterGrid(Math.max(1, (int) Math.round(1 / scale)));
		maskX = Math.floorDiv(originX - MARGIN, MASK_CELL);
		maskZ = Math.floorDiv(originZ - MARGIN, MASK_CELL);
		maskSide = (size + 2 * MARGIN) / MASK_CELL + 2;
		maskNodes = maskNodes();
	}

	/**
	 * Paints the square whose top left is at pixel (originX, originZ) of the world, as straight-alpha ARGB rows.
	 * Returns null if nothing there has been explored.
	 */
	public static int @Nullable [] paint(BiFunction<Integer, Integer, Patch> land, double scale, long originX, long originZ, int size) {
		SketchPainter painter = new SketchPainter(land, scale, originX, originZ, size);
		for (float node : painter.maskNodes) {
			if (node > 0) return painter.paint();
		}
		return null;
	}

	// ---- data

	private record Grid(float[] values, double first, long firstX, long firstZ, int spacing, int width, int depth) {
		/** Bilinear value at a block position. */
		float at(double x, double z) {
			double gx = (x - first) / spacing - firstX, gz = (z - first) / spacing - firstZ;
			gx = Math.max(0, Math.min(width - 1.001, gx));
			gz = Math.max(0, Math.min(depth - 1.001, gz));
			int ix = (int) gx, iz = (int) gz;
			float fx = (float) (gx - ix), fz = (float) (gz - iz);
			int i = iz * width + ix;
			float a = values[i] + (values[i + 1] - values[i]) * fx;
			float b = values[i + width] + (values[i + width + 1] - values[i + width]) * fx;
			return a + (b - a) * fz;
		}
	}

	private Grid grid(int spacing, double first) {
		long x0 = (long) Math.floor(((originX - MARGIN) / scale - first) / spacing) - 3;
		long z0 = (long) Math.floor(((originZ - MARGIN) / scale - first) / spacing) - 3;
		int width = (int) Math.ceil((size + 2 * MARGIN) / scale / spacing) + 7;
		return new Grid(new float[width * width], first, x0, z0, spacing, width, width);
	}

	private Grid heightGrid(int spacing) {
		Grid grid = grid(spacing, 2); // the middle of a chunk's 4 x 4 cells
		float[] values = grid.values;
		int width = grid.width;
		for (int j = 0; j < grid.depth; j++) {
			for (int i = 0; i < width; i++) {
				int x = (int) (2 + (grid.firstX + i) * spacing), z = (int) (2 + (grid.firstZ + j) * spacing);
				Patch patch = land.apply(x >> 4, z >> 4);
				short y = patch == null ? NO_GROUND : patch.height[((x & 15) >> 2) * 4 + ((z & 15) >> 2)];
				values[j * width + i] = y == NO_GROUND ? Float.NaN : y;
			}
		}
		// Unexplored ground continues what is next to it, so the edge of the map is not a cliff.
		for (int pass = 0; pass < 6; pass++) {
			float[] before = values.clone();
			for (int i = 0; i < values.length; i++) {
				if (!Float.isNaN(before[i])) continue;
				float sum = 0;
				int count = 0;
				for (int step : new int[]{-1, 1, -width, width}) {
					int n = i + step;
					if (n >= 0 && n < values.length && !Float.isNaN(before[n])) {
						sum += before[n];
						count++;
					}
				}
				if (count > 0) values[i] = sum / count;
			}
		}
		for (int i = 0; i < values.length; i++) {
			if (Float.isNaN(values[i])) values[i] = 63;
		}
		median(values, width);
		for (int pass = 0; pass < 4; pass++) blur(values, width); // smooths hummocks a few blocks across
		return grid;
	}

	private Grid waterGrid(int spacing) {
		Grid grid = grid(spacing, spacing / 2.0);
		for (int j = 0; j < grid.depth; j++) {
			for (int i = 0; i < grid.width; i++) {
				int x = (int) ((grid.firstX + i) * spacing), z = (int) ((grid.firstZ + j) * spacing);
				Patch patch = land.apply((x + spacing / 2) >> 4, (z + spacing / 2) >> 4);
				if (patch == null || patch.water == null) continue;
				float wet;
				if (spacing >= 16) {
					int count = 0;
					for (long bits : patch.water) count += Long.bitCount(bits);
					wet = count / 256f;
				} else {
					int count = 0;
					for (int dx = 0; dx < spacing; dx++) {
						for (int dz = 0; dz < spacing; dz++) {
							int bit = ((z + dz) & 15) * 16 + ((x + dx) & 15);
							count += (int) (patch.water[bit >> 6] >> (bit & 63) & 1);
						}
					}
					wet = count / (float) (spacing * spacing);
				}
				// Far out, a river is a fraction of a sample, and should still be drawn.
				grid.values[j * grid.width + i] = spacing > 2 ? Math.min(1, wet * 2.5f) : wet;
			}
		}
		if (spacing <= 2) blur(grid.values, grid.width); // joins water columns that only touch at corners
		return grid;
	}

	/** Takes out lone bumps and pits (a boulder, a tree without leaf tags) that would each get a ring of their own. */
	private static void median(float[] values, int width) {
		float[] before = values.clone(), near = new float[9];
		int depth = values.length / width;
		for (int j = 1; j < depth - 1; j++) {
			for (int i = 1; i < width - 1; i++) {
				for (int k = 0; k < 9; k++) near[k] = before[(j + k / 3 - 1) * width + i + k % 3 - 1];
				java.util.Arrays.sort(near);
				values[j * width + i] = near[4];
			}
		}
	}

	private static void blur(float[] values, int width) {
		float[] before = values.clone();
		int depth = values.length / width;
		for (int j = 1; j < depth - 1; j++) {
			for (int i = 1; i < width - 1; i++) {
				int n = j * width + i;
				values[n] = (4 * before[n] + 2 * (before[n - 1] + before[n + 1] + before[n - width] + before[n + width])
					+ before[n - width - 1] + before[n - width + 1] + before[n + width - 1] + before[n + width + 1]) / 16;
			}
		}
	}

	/** The explored share of a 40 pixel square around each mask node. */
	private float[] maskNodes() {
		float[] nodes = new float[maskSide * maskSide];
		for (int j = 0; j < maskSide; j++) {
			for (int i = 0; i < maskSide; i++) {
				int known = 0;
				for (int dx = -2; dx <= 2; dx++) {
					for (int dz = -2; dz <= 2; dz++) {
						int x = (int) Math.floor((maskX + i + dx) * MASK_CELL / scale), z = (int) Math.floor((maskZ + j + dz) * MASK_CELL / scale);
						if (land.apply(x >> 4, z >> 4) != null) known++;
					}
				}
				nodes[j * maskSide + i] = known / 25f;
			}
		}
		return nodes;
	}

	/** How firmly the map is drawn at a pixel of the world: 0 unexplored, 1 well inside, ragged between. */
	private float mask(double u, double v) {
		double gx = (u + noise(u, v, 46, 91) * 14 + noise(u, v, 11, 92) * 6) / MASK_CELL - maskX;
		double gz = (v + noise(u, v, 46, 93) * 14 + noise(u, v, 11, 94) * 6) / MASK_CELL - maskZ;
		gx = Math.max(0, Math.min(maskSide - 1.001, gx));
		gz = Math.max(0, Math.min(maskSide - 1.001, gz));
		int ix = (int) gx, iz = (int) gz;
		float fx = (float) (gx - ix), fz = (float) (gz - iz);
		int i = iz * maskSide + ix;
		float a = maskNodes[i] + (maskNodes[i + 1] - maskNodes[i]) * fx;
		float b = maskNodes[i + maskSide] + (maskNodes[i + maskSide + 1] - maskNodes[i + maskSide]) * fx;
		return clamp((a + (b - a) * fz - 0.3f) / 0.55f);
	}

	// ---- drawing

	private static float clamp(double value) {
		return (float) Math.max(0, Math.min(1, value));
	}

	private static float hash(long a, long b, int seed) {
		int v = (int) (a * 374761393L + b * 668265263L + seed * 2246822519L);
		v = (v ^ (v >>> 13)) * 1274126177;
		return ((v ^ (v >>> 16)) & 0xFFFF) / 32767.5f - 1;
	}

	/** Value noise fixed to world position, -1 to 1. */
	private static double noise(double u, double v, double cell, int seed) {
		double gx = u / cell, gz = v / cell;
		long ix = (long) Math.floor(gx), iz = (long) Math.floor(gz);
		double fx = gx - ix, fz = gz - iz;
		fx = fx * fx * (3 - 2 * fx);
		fz = fz * fz * (3 - 2 * fz);
		double a = hash(ix, iz, seed) * (1 - fx) + hash(ix + 1, iz, seed) * fx;
		double b = hash(ix, iz + 1, seed) * (1 - fx) + hash(ix + 1, iz + 1, seed) * fx;
		return a * (1 - fz) + b * fz;
	}

	/** Paint of one colour over what is there, in premultiplied layers. */
	private static void ink(float[] page, int i, int color, float alpha) {
		if (alpha <= 0.004f) return;
		float a = Math.min(1, alpha), keep = 1 - a;
		page[i * 4] = page[i * 4] * keep + (color >> 16 & 255) * a;
		page[i * 4 + 1] = page[i * 4 + 1] * keep + (color >> 8 & 255) * a;
		page[i * 4 + 2] = page[i * 4 + 2] * keep + (color & 255) * a;
		page[i * 4 + 3] = page[i * 4 + 3] * keep + a;
	}

	/** Blocks of height between contour lines: more when zoomed out. */
	private int interval() {
		if (scale >= 1) return 6;
		return scale >= 0.5 ? 8 : scale >= 0.25 ? 12 : scale >= 0.125 ? 16 : scale >= 0.0625 ? 24 : 32;
	}

	/** The alpha of a stroke of the given width where the ground crosses a multiple of the step, and 0 elsewhere. */
	private static float contour(float height, float step, float slope, float width) {
		return clamp(width / 2 + 0.6 - Math.abs(height - Math.round(height / step) * step) / slope);
	}

	private int[] paint() {
		int side = size + 2 * PAD; // spare pixels all round, for slopes and smudges
		float[] mask = new float[side * side], h = new float[side * side], soft = new float[side * side], wet = new float[side * side];
		for (int j = 0; j < side; j++) {
			for (int i = 0; i < side; i++) {
				double u = originX + i - PAD + 0.5, v = originZ + j - PAD + 0.5;
				int n = j * side + i;
				mask[n] = mask(u, v);
				// The hand's wobble: bend the ground that is read, not the paper.
				double bu = u + noise(u, v, 23, 1) * 4.5 + noise(u, v, 6, 2) * 1.6;
				double bv = v + noise(u, v, 23, 3) * 4.5 + noise(u, v, 6, 4) * 1.6;
				h[n] = heights.at(bu / scale, bv / scale);
				wet[n] = water.at(bu / scale, bv / scale);
				soft[n] = broad.at(u / scale, v / scale);
			}
		}
		float[] shore = new float[side * side];
		for (int n = 0; n < shore.length; n++) shore[n] = wet[n] > WET ? 1 : 0;
		blur(shore, side);
		blur(shore, side);

		int interval = interval();
		float steep = interval / 6f;
		float[] lines = new float[side * side];
		for (int j = 1; j < side - 1; j++) {
			for (int i = 1; i < side - 1; i++) {
				int n = j * side + i;
				if (mask[n] <= 0 || wet[n] > WET) continue;
				double u = originX + i - PAD + 0.5, v = originZ + j - PAD + 0.5;
				float gx = (h[n + 1] - h[n - 1]) / 2, gz = (h[n + side] - h[n - side]) / 2;
				float g = (float) Math.sqrt(gx * gx + gz * gz) + 1e-6f;
				float line = 0;
				if (g >= 0.004f * steep) {
					// Every fifth line is heavier.
					boolean index = Math.floorMod(Math.round(h[n] / interval), 5) == 0;
					line = index ? contour(h[n], interval, g, 3.6f) : contour(h[n], interval, g, 2.1f) * 0.85f;
				}
				// Half-way lines where the ground is too flat for full ones
				float half = interval / 2f;
				if (g < 0.07f * steep && g >= 0.002f * steep && Math.round(h[n] / half) % 2 != 0) line = Math.max(line, contour(h[n], half, g, 1.3f) * 0.45f);
				double grain = noise(u, v, 1.6, 7) * 0.5 + noise(u, v, 4, 8) * 0.5;
				lines[n] = line * clamp(0.8 + 0.75 * grain + 0.25 * noise(u, v, 70, 9));
			}
		}
		float[] dust = lines.clone();
		blur(dust, side);
		blur(dust, side);
		blur(dust, side);
		blur(dust, side);
		blur(dust, side);
		blur(dust, side);

		float[] page = new float[size * size * 4];
		for (int j = 0; j < size; j++) {
			for (int i = 0; i < size; i++) {
				int n = (j + PAD) * side + i + PAD, p = j * size + i;
				float m = mask[n];
				if (m <= 0) continue;
				double u = originX + i + 0.5, v = originZ + j + 0.5;
				double grain = noise(u, v, 1.6, 7) * 0.5 + noise(u, v, 4, 8) * 0.5;
				if (wet[n] <= WET) {
					// Slopes facing south-east are hatched in, as if lit from the north-west.
					float shade = clamp((soft[n + 1] - soft[n - 1] + soft[n + side] - soft[n - side]) / 2 * 2.2 / steep);
					if (shade > 0) {
						float hatch = clamp((Math.sin((u - v + noise(u, v, 9, 41) * 4) * Math.PI / 3.6) + 0.2) * 1.5);
						ink(page, p, SHADE, (float) (shade * (0.22 + 0.3 * hatch) * (0.75 + 0.5 * grain)) * m);
					}
				}
				ink(page, p, LINE, (float) (dust[n] * 0.55 * clamp(0.6 + noise(u, v, 3, 55))) * m);
				ink(page, p, LINE, lines[n] * m * 0.92f);
				float sx = (shore[n + 1] - shore[n - 1]) / 2, sz = (shore[n + side] - shore[n - side]) / 2;
				ink(page, p, LINE, clamp(Math.sqrt(sx * sx + sz * sz) * 6) * clamp(0.9 + 0.4 * grain) * m);
				if (wet[n] > WET) ink(page, p, WATER, (float) (0.16 + 0.1 * noise(u, v, 5, 61)) * m);
			}
		}
		return argb(page);
	}

	private int[] argb(float[] page) {
		int[] out = new int[size * size];
		for (int i = 0; i < out.length; i++) {
			float a = page[i * 4 + 3];
			if (a <= 0) continue;
			int r = Math.min(255, Math.round(page[i * 4] / a)), g = Math.min(255, Math.round(page[i * 4 + 1] / a)), b = Math.min(255, Math.round(page[i * 4 + 2] / a));
			out[i] = Math.round(Math.min(1, a) * 255) << 24 | r << 16 | g << 8 | b;
		}
		return out;
	}
}
