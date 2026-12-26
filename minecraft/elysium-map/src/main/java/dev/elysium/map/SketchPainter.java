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

	/** A drawing that can be scribbled for a plant. */
	public enum Glyph { BROADLEAF, CONIFER, SPREAD, PALM, CACTUS, YUCCA, SNAG, SHRUB }

	/** The dressing of open ground. */
	public enum Ground { TUFTS, DOTS, REEDS }

	/** Drawings and their weights, as running totals. */
	public record Mix(Glyph[] glyphs, float[] upTo) {
		Glyph pick(float roll) {
			float at = roll * upTo[upTo.length - 1];
			int i = 0;
			while (i < upTo.length - 1 && at > upTo[i]) i++;
			return glyphs[i];
		}
	}

	/** What grows somewhere: how much of it is under trees, which trees, what stands in the open. */
	public record Growth(float cover, @Nullable Mix trees, @Nullable Mix open, Ground ground) {
	}

	/** Structures the map marks. */
	public enum Sign { RUIN, HOUSES, TENT, SHIP, TEMPLE, STATION, STONE }

	/** A marked place, at a block position. */
	public record Mark(int x, int z, Sign sign) {
	}

	/** One chunk. trees is the share of it seen to be under trees, or -1 where nobody has looked. */
	public record Patch(short[] height, long @Nullable [] water, float trees, Growth growth, boolean city) {
	}

	/** Water share above which a pixel is inked as water. Under half, so a thin stream holds together. */
	private static final float WET = 0.3f;
	private static final int PAPER = 0xEBD4A4, LINE = 0x2E2420, SHADE = 0x3C322E, WATER = 0x463E3E;
	/** Paper left around the square for warps, smudges and the blur of the explored edge. */
	private static final int MARGIN = 48, MASK_CELL = 8, PAD = 8;

	/** Spacing of trees and tufts, and of the marks of structures. */
	private static final int SCRIBBLE = 24, MARK_CELL = 48;
	/** Structure marks are drawn larger than trees. */
	private static final double SIGN = 1.8;
	private static final float BOLD = 1.5f;

	private final BiFunction<Integer, Integer, Patch> land; // by chunk position, null where unexplored
	private final double scale;
	private final long originX, originZ;
	private final int size;
	private final boolean tall;

	private final Grid heights, broad, water;
	private final float[] maskNodes;
	private final long maskX, maskZ;
	private final int maskSide;

	private SketchPainter(BiFunction<Integer, Integer, Patch> land, double scale, long originX, long originZ, int size, boolean tall) {
		this.land = land;
		this.tall = tall;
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
	 * {@code tall} is for land at its true height, thousands of blocks high. Returns null if nothing there has been explored.
	 */
	public static int @Nullable [] paint(BiFunction<Integer, Integer, Patch> land, Iterable<Mark> marks, double scale, long originX, long originZ, int size, boolean tall) {
		SketchPainter painter = new SketchPainter(land, scale, originX, originZ, size, tall);
		for (float node : painter.maskNodes) {
			if (node > 0) return painter.paint(marks);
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
		for (int pass = 0; pass < (tall ? width : 6) && (pass < 6 || anyNaN(values)); pass++) {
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

	private static boolean anyNaN(float[] values) {
		for (float value : values) if (Float.isNaN(value)) return true;
		return false;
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
		// Zooming out must not pack a real mountain's lines into black: the same slope keeps the same gaps.
		if (tall) return (int) Math.round(6 / scale);
		return scale >= 0.5 ? 8 : scale >= 0.25 ? 12 : scale >= 0.125 ? 16 : scale >= 0.0625 ? 24 : 32;
	}

	/** The alpha of a stroke of the given width where the ground crosses a multiple of the step, and 0 elsewhere. */
	private static float contour(float height, float step, float slope, float width) {
		return clamp(width / 2 + 0.6 - Math.abs(height - Math.round(height / step) * step) / slope);
	}

	private int[] paint(Iterable<Mark> marks) {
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
		scribbles(page);
		marks(page, marks);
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

	// ---- trees, plants and places

	/** How much of the small art survives at this scale: all close in, none far out. */
	private double detail() {
		return scale >= 1 ? 1 : scale >= 0.5 ? 0.8 : scale >= 0.25 ? 0.55 : scale >= 0.125 ? 0.3 : 0;
	}

	/** One chance of a drawing per cell of the paper. Cells just outside are drawn too, so none is cut at a join. */
	private void scribbles(float[] page) {
		double detail = detail();
		for (long cz = Math.floorDiv(originZ, SCRIBBLE) - 1; cz <= Math.floorDiv(originZ + size, SCRIBBLE) + 1; cz++) {
			for (long cx = Math.floorDiv(originX, SCRIBBLE) - 1; cx <= Math.floorDiv(originX + size, SCRIBBLE) + 1; cx++) {
				if (detail > 0) scribble(page, cx, cz, detail);
				else skyline(page, cx, cz);
			}
		}
	}

	private static java.util.Random random(long cx, long cz) {
		java.util.Random random = new java.util.Random(cx * 73856093L ^ cz * 19349663L);
		random.nextInt(); // the first draws of near seeds are alike
		return random;
	}

	private Patch patchAt(double u, double v) {
		int x = (int) Math.floor(u / scale), z = (int) Math.floor(v / scale);
		return land.apply(x >> 4, z >> 4);
	}

	private void scribble(float[] page, long cx, long cz, double detail) {
		java.util.Random random = random(cx, cz);
		double u = (cx + 0.15 + 0.7 * random.nextDouble()) * SCRIBBLE, v = (cz + 0.15 + 0.7 * random.nextDouble()) * SCRIBBLE;
		Patch patch = patchAt(u, v);
		if (patch == null || patch.city || water.at(u / scale, v / scale) > 0.15f) return;
		float m = mask(u, v);
		if (m < 0.6f) return;
		m *= 0.88f;
		Growth growth = patch.growth;
		// Seen trees where someone has been, the region's usual cover where not. Woods clump, with glades between.
		float cover = patch.trees >= 0 ? Math.min(1, patch.trees * 1.4f) : growth.cover;
		double chance = cover < 0.03 ? 0 : cover + noise(u, v, 90, 71) * 0.4;
		double roll = random.nextDouble(), size = (0.65 + 0.5 * random.nextDouble()) * (0.75 + 0.25 * detail);
		if (growth.trees != null && roll < chance * detail) {
			glyph(page, growth.trees.pick(random.nextFloat()), u, v, size, m, random);
			return;
		}
		if (random.nextDouble() > 0.16 * detail) return;
		if (growth.open != null && random.nextBoolean()) glyph(page, growth.open.pick(random.nextFloat()), u, v, size * 0.8, m * 0.85f, random);
		else dressing(page, growth.ground, u, v, m, random);
	}

	private static double jit(java.util.Random random) {
		return (random.nextDouble() - 0.5) * 1.2;
	}

	private void dressing(float[] page, Ground ground, double u, double v, float m, java.util.Random random) {
		if (ground == Ground.DOTS) {
			for (int i = 0; i < 4; i++) {
				double du = (random.nextDouble() - 0.5) * 18, dv = (random.nextDouble() - 0.5) * 12;
				stroke(page, u + du, v + dv, u + du + 0.5, v + dv, 0.8f, LINE, 0.55f * m);
			}
			return;
		}
		for (int blade = -1; blade <= 1; blade++) {
			stroke(page, u + blade * 2.5, v + 3, u + blade * 5 + random.nextDouble(), v - 2 - 2 * random.nextDouble(), 0.5f, LINE, 0.55f * m);
		}
		if (ground == Ground.REEDS) stroke(page, u - 8, v + 5, u + 8, v + 5, 0.6f, LINE, 0.5f * m);
	}

	/** A line through the given points (pairs of offsets from u, v, in units of s), with a shaky hand. */
	private void path(float[] page, double u, double v, double s, float radius, float alpha, java.util.Random random, double... points) {
		for (int i = 0; i + 3 < points.length; i += 2) {
			stroke(page, u + points[i] * s + jit(random) * 0.5, v + points[i + 1] * s + jit(random) * 0.5,
				u + points[i + 2] * s + jit(random) * 0.5, v + points[i + 3] * s + jit(random) * 0.5, radius, LINE, alpha);
		}
	}

	private void glyph(float[] page, Glyph glyph, double u, double v, double s, float m, java.util.Random random) {
		switch (glyph) {
			case CONIFER -> {
				for (int i = 0; i < 3; i++) {
					double top = -8 + i * 4, wide = 3 + 1.5 * i;
					path(page, u, v, s, 0.6f, 0.82f * m, random, 0, top, -wide, top + 5);
					path(page, u, v, s, 0.95f, 0.94f * m, random, 0, top, wide * 0.9, top + 5);
				}
				path(page, u, v, s, 0.8f, 0.9f * m, random, 0, 5, 0, 8);
			}
			case BROADLEAF -> {
				double lastU = 0, lastV = 0;
				for (int i = 0; i <= 18; i++) {
					double t = 0.6 + i * 6.1 / 18, bump = Math.abs(Math.sin(t * 2.5));
					double nu = Math.cos(t) * (6 + 1.6 * bump), nv = -3 + Math.sin(t) * (4.6 + 1.4 * bump);
					if (i > 0) path(page, u, v, s, 0.6f, 0.86f * m, random, lastU, lastV, nu, nv);
					lastU = nu;
					lastV = nv;
				}
				path(page, u, v, s, 0.85f, 0.92f * m, random, 0, 1.5, 0, 7);
				for (int i = 0; i < 3; i++) path(page, u, v, s, 0.55f, 0.5f * m, random, 2 + i * 1.8, -5 + i * 1.5, i * 1.6, -1 + i * 1.2);
			}
			case SPREAD -> {
				path(page, u, v, s, 0.7f, 0.88f * m, random, -9, -3, -5, -7, 1, -8, 7, -6, 9, -3, 3, -2, -3, -3, -9, -3);
				path(page, u, v, s, 0.85f, 0.9f * m, random, -3, -2.5, 0, 2, 0, 7);
				path(page, u, v, s, 0.6f, 0.85f * m, random, 4, -2.5, 0, 2);
			}
			case PALM -> {
				path(page, u, v, s, 0.9f, 0.9f * m, random, -1, 8, 0, 2, 1.5, -4);
				double[][] fronds = {{-8, -3}, {-6, -9}, {2, -11}, {9, -7}, {8, 0}};
				for (double[] f : fronds) path(page, u, v, s, 0.6f, 0.88f * m, random, 1.5, -4, (1.5 + f[0]) / 2, (-4 + f[1]) / 2 - 2, f[0], f[1]);
			}
			case CACTUS -> {
				path(page, u, v, s, 1.5f, 0.85f * m, random, 0, 8, 0, -8);
				path(page, u, v, s, 1.1f, 0.85f * m, random, 0, 1, -4.5, 1, -4.5, -4);
				if (random.nextBoolean()) path(page, u, v, s, 1.1f, 0.85f * m, random, 0, -2, 4.5, -2, 4.5, -6);
			}
			case YUCCA -> {
				for (int i = -3; i <= 3; i++) path(page, u, v, s, 0.55f, 0.85f * m, random, 0, 3, i * 2.4, -6 + Math.abs(i) * 1.6);
				path(page, u, v, s, 0.8f, 0.85f * m, random, 0, 3, 0, 7);
			}
			case SNAG -> {
				path(page, u, v, s, 0.95f, 0.9f * m, random, 0, 8, -0.5, -1, 0.5, -9);
				path(page, u, v, s, 0.55f, 0.85f * m, random, -0.4, 1, -5, -3, -5, -6);
				path(page, u, v, s, 0.55f, 0.85f * m, random, 0, -3, 4.5, -7);
			}
			case SHRUB -> {
				path(page, u, v, s, 0.55f, 0.8f * m, random, -6, 4, -5, 0, -2, 1, -1, -3, 2, 0, 5, -1, 6, 4);
				path(page, u, v, s, 0.5f, 0.6f * m, random, -4, 4, 4, 4);
			}
		}
	}

	/** Far out, a city is a knot of broken towers. */
	private void skyline(float[] page, long cx, long cz) {
		java.util.Random random = random(cx, cz);
		double u = (cx + 0.3 + 0.4 * random.nextDouble()) * SCRIBBLE, v = (cz + 0.3 + 0.4 * random.nextDouble()) * SCRIBBLE;
		boolean built = false;
		for (int i = -1; i <= 1 && !built; i++) {
			for (int j = -1; j <= 1 && !built; j++) {
				Patch patch = patchAt(u + i * 7, v + j * 7);
				built = patch != null && patch.city;
			}
		}
		if (!built || mask(u, v) < 0.3f) return;
		for (int tower = -1; tower <= 1; tower++) {
			double left = tower * 6 - 2.5, high = -4 - random.nextDouble() * 9;
			path(page, u, v, 1, 0.6f, 0.95f, random, left, 6, left, high, left + 2, high + 2.5, left + 5, high - 1, left + 5, 6);
		}
	}

	/** Structures, one to a cell of the paper, the same one whichever square is being painted. */
	private void marks(float[] page, Iterable<Mark> marks) {
		java.util.Map<Long, Mark> chosen = new java.util.HashMap<>();
		for (Mark mark : marks) {
			double u = mark.x * scale, v = mark.z * scale;
			if (u < originX - 2 * MARK_CELL || u > originX + size + 2 * MARK_CELL || v < originZ - 2 * MARK_CELL || v > originZ + size + 2 * MARK_CELL) continue;
			long cell = (long) Math.floor(u / MARK_CELL) * 1_000_003L + (long) Math.floor(v / MARK_CELL);
			chosen.merge(cell, mark, (a, b) -> a.sign != b.sign ? (a.sign.compareTo(b.sign) > 0 ? a : b) : (a.x != b.x ? (a.x < b.x ? a : b) : (a.z < b.z ? a : b)));
		}
		// Far out only the landmarks that matter to a traveller stay.
		for (Mark mark : chosen.values()) {
			if (detail() == 0 && mark.sign != Sign.STATION && mark.sign != Sign.STONE) continue;
			double u = mark.x * scale, v = mark.z * scale;
			if (mask(u, v) < 0.3f) continue;
			// A patch of bare paper first, so the mark reads over contours and trees.
			for (int dy = -11; dy <= 11; dy += 3) stroke(page, u - 12, v + dy, u + 12, v + dy, 7f, PAPER, 0.92f);
			sign(page, mark.sign, u, v, random(mark.x, mark.z));
		}
	}

	private void sign(float[] page, Sign sign, double u, double v, java.util.Random random) {
		switch (sign) {
			case RUIN -> {
				path(page, u, v, SIGN, 0.95f * BOLD, 1, random, -7, 8, -7, -6, -4, -4, -2, -9, 1, -3, 3, -5, 4, 0, 4, 8, -7, 8);
				path(page, u, v, SIGN, 0.9f * BOLD, 1, random, -3, 8, -3, 3, 0, 3, 0, 8);
				path(page, u, v, SIGN, 0.8f * BOLD, 1, random, 6, 8, 9, 7, 11, 8);
			}
			case HOUSES -> {
				path(page, u, v, SIGN, 0.9f * BOLD, 1, random, -11, 7, -11, 0, -6, -5, -1, 0, -1, 7, -11, 7);
				path(page, u, v, SIGN, 0.9f * BOLD, 1, random, 1, 9, 1, 3, 6, -2, 11, 3, 11, 9, 1, 9);
				path(page, u, v, SIGN, 0.7f * BOLD, 1, random, -7, 7, -7, 3, -5, 3, -5, 7);
			}
			case TENT -> {
				path(page, u, v, SIGN, 0.95f * BOLD, 1, random, -10, 7, 0, -8, 10, 7, -10, 7);
				path(page, u, v, SIGN, 0.7f * BOLD, 1, random, -3, 7, 0, -2, 3, 7);
				path(page, u, v, SIGN, 0.7f * BOLD, 1, random, -2, -11, 0, -8, 2, -11);
			}
			case SHIP -> {
				path(page, u, v, SIGN, 0.95f * BOLD, 1, random, -11, 2, -6, 8, 6, 8, 11, 0, -11, 2);
				path(page, u, v, SIGN, 0.8f * BOLD, 1, random, -1, 2, 1, -11);
				path(page, u, v, SIGN, 0.7f * BOLD, 1, random, 1, -10, 8, -4, 0, -3);
			}
			case TEMPLE -> {
				path(page, u, v, SIGN, 0.95f * BOLD, 1, random, -11, 8, -7, 8, -7, 3, -4, 3, -4, -2, -1, -2, -1, -7, 2, -7, 2, -2, 5, -2, 5, 3, 8, 3, 8, 8, -11, 8);
			}
			case STATION -> {
				double lastU = 8, lastV = 0;
				for (int i = 1; i <= 16; i++) {
					double nu = Math.cos(i * Math.PI / 8) * 8, nv = Math.sin(i * Math.PI / 8) * 8;
					path(page, u, v, SIGN, 1.0f * BOLD, 1, random, lastU, lastV, nu, nv);
					lastU = nu;
					lastV = nv;
				}
				path(page, u, v, SIGN, 0.9f * BOLD, 1, random, 0, -13, 0, 13);
				path(page, u, v, SIGN, 0.9f * BOLD, 1, random, -13, 0, 13, 0);
			}
			case STONE -> {
				path(page, u, v, SIGN, 1.0f * BOLD, 1, random, -5, 8, -4, -5, 0, -9, 4, -5, 5, 8, -5, 8);
				path(page, u, v, SIGN, 0.8f * BOLD, 1, random, 0, -5, 2.5, -1, 0, 3, -2.5, -1, 0, -5);
				path(page, u, v, SIGN, 0.7f * BOLD, 1, random, -9, 9, 9, 9);
			}
		}
	}

	/** A soft-edged, slightly grainy line between two pixels of the world. */
	private void stroke(float[] page, double au, double av, double bu, double bv, float radius, int color, float alpha) {
		au -= originX;
		bu -= originX;
		av -= originZ;
		bv -= originZ;
		int x0 = Math.max(0, (int) (Math.min(au, bu) - radius - 1)), x1 = Math.min(size - 1, (int) (Math.max(au, bu) + radius + 1));
		int y0 = Math.max(0, (int) (Math.min(av, bv) - radius - 1)), y1 = Math.min(size - 1, (int) (Math.max(av, bv) + radius + 1));
		double du = bu - au, dv = bv - av, length = du * du + dv * dv;
		for (int y = y0; y <= y1; y++) {
			for (int x = x0; x <= x1; x++) {
				double t = length == 0 ? 0 : clamp(((x + 0.5 - au) * du + (y + 0.5 - av) * dv) / length);
				double ex = x + 0.5 - au - t * du, ey = y + 0.5 - av - t * dv;
				float a = clamp(radius + 0.5 - Math.sqrt(ex * ex + ey * ey)) * alpha;
				if (a > 0 && color != PAPER) a *= (float) (0.85 + 0.3 * noise(originX + x, originZ + y, 1.6, 7));
				ink(page, y * size + x, color, a);
			}
		}
	}
}
