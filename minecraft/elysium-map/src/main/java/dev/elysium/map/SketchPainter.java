package dev.elysium.map;

import java.util.function.BiFunction;
import org.jetbrains.annotations.Nullable;

/**
 * Draws a square of the overworld map as a charcoal sketch: thick wobbly height contours, smudged, with shaded slopes
 * and inked water. Land is washed in sepia, darker the higher it stands on the page, and heights are written on
 * the contours. Everything is a function of world position, so neighbouring squares join and a redraw doesn't move
 * a line. Distances called pixels are screen pixels of the finished map; {@code scale} is pixels per block.
 *
 * <p>No Minecraft types, so it can run on any thread.
 */
public final class SketchPainter {
	/** One chunk: the ground height of each 4 x 4 cell (x * 4 + z) and a bit per water column (z * 16 + x). */
	public static final short NO_GROUND = Short.MIN_VALUE;

	/** A drawing that can be scribbled for a plant. */
	public enum Glyph { BROADLEAF, CONIFER, SPREAD, PALM, CACTUS, YUCCA, SNAG, SHRUB, FUNGUS, MUSHROOM, ROOT, STAR, FOLD, STRATA, COLUMNS, BONES, CRYSTAL }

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
	public enum Sign { RUIN, HOUSES, TENT, SHIP, TEMPLE, BATTLEFIELD, VILLAGE, HALL, CASTLE, FORTRESS, BASTION, STATION, GATE, TOWER }

	/** A marked place, at a block position. */
	public record Mark(int x, int z, Sign sign) {
	}

	/**
	 * One chunk. trees is the share of it seen to be under trees, or -1 where nobody has looked. built has a bit per column
	 * inside a building, as water does, and roof is the height of the tallest; city is for worlds that draw buildings elsewhere.
	 * In the Nether water has the columns of ground, built those of footing that rises out of the lava, and line those of the
	 * frozen line.
	 */
	public record Patch(short[] height, long @Nullable [] water, float trees, Growth growth, boolean city, long @Nullable [] built, int roof, long @Nullable [] line) {
		public Patch(short[] height, long @Nullable [] water, float trees, Growth growth, boolean city, long @Nullable [] built, int roof) {
			this(height, water, trees, growth, city, built, roof, null);
		}
	}

	/** Which land a page shows. TALL is for land at its true height, thousands of blocks high. */
	public enum Page { LAND, TALL, NETHER }

	/** Land seen from far away, in coarse cells. Distances in blocks; spacing is how far apart the asker's samples are. */
	public interface Far {
		Far NONE = new Far() {
			@Override public boolean isEmpty() { return true; }
			@Override public float height(double x, double z, double spacing) { return Float.NaN; }
			@Override public float water(double x, double z, double spacing) { return 0; }
			@Override public float seen(double x, double z) { return 0; }
			@Override public @Nullable Growth growth(double x, double z) { return null; }
		};

		boolean isEmpty();

		/** NaN where nothing is known. */
		float height(double x, double z, double spacing);

		float water(double x, double z, double spacing);

		/** The frozen line of the Nether, 0 to 1. */
		default float line(double x, double z, double spacing) { return 0; }

		float seen(double x, double z);

		@Nullable Growth growth(double x, double z);

		/** How much of the ground is built on. */
		default Buildings buildings() { return Buildings.NONE; }
	}

	/** Samples this far apart are read from the distant land even where someone has walked: it is averaged, a chunk is not. */
	private static final int FAR_SPACING = 64, NETHER_FAR_SPACING = 17;
	/** Below this scale single trees are gone. */
	private static final double SMALL = 0.125;

	/** Below these, the marks of small structures go, and then those of what stood about a castle. */
	private static final double SMALL_SIGNS = 1 / 40.0, TINY = 1 / 140.0;

	/** Water share above which a pixel is inked as water. Under half, so a thin stream holds together. */
	private static final float WET = 0.3f;
	private static final int EMBER = 0xC07A1C, BEAM = 0x2F6690, LAVA = 0xA63F1B, ICE = 0x3E6C8E, RUBBER = -1, LINE = 0x2E2420, SHADE = 0x3C322E, WATER = 0x463E3E;
	/** Paper left around the square for warps, smudges and the blur of the explored edge. */
	private static final int MARGIN = 48, MASK_CELL = 8, PAD = 8;

	/** Paper whose heights are read around the square: enough to place the numbers of a whole cell that one of them reaches in from. */
	private static final int HEIGHT_MARGIN = 184;
	/** Spacing of the written heights, and how near the square one must be to reach into it. */
	private static final int FIGURE_CELL = 120, FIGURE_REACH = 24;
	private static final int WASH = 0x6E4526, FIGURES = 0x4A1F14;

	/** Spacing of trees and tufts, and of the marks of structures. */
	private static final int SCRIBBLE = 24, MARK_CELL = 48;
	/** Structure marks are drawn larger than trees. */
	private static final double SIGN = 1.8;
	private static final float BOLD = 1.5f;
	private static final int BODY = 5;
	/** How dark the banks of a thread of a river are, beside a coast. */
	private static final float THREAD = 0.3f;

	private final BiFunction<Integer, Integer, Patch> land; // by chunk position, null where unexplored
	private final Far far;
	private final double scale;
	private final long originX, originZ;
	private final int size;
	private final boolean tall, nether;
	private final int farSpacing;

	private final Grid heights, broad, water;
	private final @Nullable Grid line, body; // the Nether only
	private final @Nullable Grid built; // null without buildings, and where they are too small to draw one by one
	private final Buildings buildings;
	private final @Nullable Grid town; // the built share of the ground, where single buildings are too small; else null
	private final float[] maskNodes;
	private final long maskX, maskZ;
	private final int maskSide;
	/** Whether strokes are being rubbed out rather than drawn, and how thick the pen is. */
	private boolean rubbing;
	private float pen = 1;

	private SketchPainter(BiFunction<Integer, Integer, Patch> land, Far far, double scale, long originX, long originZ, int size, Page page) {
		this.land = land;
		buildings = far.buildings();
		this.far = far;
		tall = page == Page.TALL;
		nether = page == Page.NETHER;
		farSpacing = nether ? NETHER_FAR_SPACING : FAR_SPACING;
		this.scale = scale;
		this.originX = originX;
		this.originZ = originZ;
		this.size = size;
		heights = heightGrid(Math.max(4, (int) Math.round(1 / scale)));
		broad = heights.inner(nether ? 0 : (int) ((HEIGHT_MARGIN - MARGIN) / scale / heights.spacing));
		for (int pass = 0; pass < 12; pass++) blur(broad.values, broad.width); // the lie of a whole hillside
		water = waterGrid(Math.max(1, (int) Math.round(1 / scale)));
		line = nether ? lineGrid(Math.max(1, (int) Math.round(1 / scale))) : null;
		body = nether ? bodyGrid() : null;
		built = scale < SMALL ? null : builtGrid(Math.max(1, (int) Math.round(1 / scale)));
		town = scale < SMALL && !nether && !buildings.isEmpty() ? townGrid() : null;
		maskX = Math.floorDiv(originX - MARGIN, MASK_CELL);
		maskZ = Math.floorDiv(originZ - MARGIN, MASK_CELL);
		maskSide = (size + 2 * MARGIN) / MASK_CELL + 2;
		maskNodes = maskNodes();
	}

	/**
	 * Paints the square whose top left is at pixel (originX, originZ) of the world, as straight-alpha ARGB rows.
	 * Returns null if nothing there has been explored.
	 */
	public static @Nullable Sketch paint(BiFunction<Integer, Integer, Patch> land, Far far, Iterable<Mark> marks, double scale, long originX, long originZ, int size, Page page) {
		SketchPainter painter = new SketchPainter(land, far, scale, originX, originZ, size, page);
		for (float node : painter.maskNodes) {
			if (node > 0) return painter.paint(marks);
		}
		for (Mark mark : marks) {
			if (known(mark.sign) && painter.near(mark)) return painter.paint(marks);
		}
		return null;
	}

	/** One mark alone on nothing, for maps that are not sketched. Each keeps the wobble it had before the Nether's two were listed. */
	public static int[] drawing(Sign sign, int size, double scale) {
		SketchPainter painter = new SketchPainter((x, z) -> null, Far.NONE, 1, 0, 0, size, Page.TALL);
		float[] page = painter.blank();
		painter.pen = (float) Math.sqrt(scale);
		painter.sign(page, sign, size / 2.0, size * 0.58, SIGN * scale, random(sign.compareTo(Sign.STATION) < 0 ? sign.ordinal() : sign.ordinal() - 2, 7));
		return painter.argb(page);
	}

	// ---- data

	private record Grid(float[] values, double first, long firstX, long firstZ, int spacing, int width, int depth) {
		/** A copy without the outermost cells. */
		Grid inner(int cut) {
			int w = width - 2 * cut, d = depth - 2 * cut;
			float[] kept = new float[w * d];
			for (int j = 0; j < d; j++) System.arraycopy(values, (j + cut) * width + cut, kept, j * w, w);
			return new Grid(kept, first, firstX + cut, firstZ + cut, spacing, w, d);
		}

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
		return grid(spacing, first, MARGIN);
	}

	private Grid grid(int spacing, double first, int margin) {
		long x0 = (long) Math.floor(((originX - margin) / scale - first) / spacing) - 3;
		long z0 = (long) Math.floor(((originZ - margin) / scale - first) / spacing) - 3;
		int width = (int) Math.ceil((size + 2 * margin) / scale / spacing) + 7;
		return new Grid(new float[width * width], first, x0, z0, spacing, width, width);
	}

	private Grid heightGrid(int spacing) {
		Grid grid = grid(spacing, 2, nether ? MARGIN : HEIGHT_MARGIN); // the middle of a chunk's 4 x 4 cells
		float[] values = grid.values;
		int width = grid.width;
		for (int j = 0; j < grid.depth; j++) {
			for (int i = 0; i < width; i++) {
				int x = (int) (2 + (grid.firstX + i) * spacing), z = (int) (2 + (grid.firstZ + j) * spacing);
				Patch patch = land.apply(x >> 4, z >> 4);
				short y = patch == null ? NO_GROUND : patch.height[((x & 15) >> 2) * 4 + ((z & 15) >> 2)];
				float seen = y == NO_GROUND || spacing >= farSpacing ? far.height(x, z, spacing) : Float.NaN;
				values[j * width + i] = !Float.isNaN(seen) ? seen : y == NO_GROUND ? Float.NaN : y;
			}
		}
		spread(values, width, tall ? width : 6);
		for (int i = 0; i < values.length; i++) {
			if (Float.isNaN(values[i])) values[i] = 63;
		}
		median(values, width);
		for (int pass = 0; pass < 4; pass++) blur(values, width); // smooths hummocks a few blocks across
		return grid;
	}

	/** Unexplored ground continues what is next to it, so the edge of the map is not a cliff. Works outwards a ring at a time. */
	private static void spread(float[] values, int width, int rings) {
		int[] steps = {-1, 1, -width, width};
		java.util.BitSet ring = new java.util.BitSet(values.length);
		for (int i = 0; i < values.length; i++) if (Float.isNaN(values[i])) for (int step : steps) if (i + step >= 0 && i + step < values.length && !Float.isNaN(values[i + step])) ring.set(i);
		for (int n = 0; n < rings && !ring.isEmpty(); n++) {
			int[] cells = ring.stream().toArray();
			float[] means = new float[cells.length];
			for (int k = 0; k < cells.length; k++) {
				float sum = 0;
				int count = 0;
				for (int step : steps) {
					int at = cells[k] + step;
					if (at < 0 || at >= values.length || Float.isNaN(values[at])) continue;
					sum += values[at];
					count++;
				}
				means[k] = sum / count;
			}
			ring = new java.util.BitSet(values.length);
			for (int k = 0; k < cells.length; k++) values[cells[k]] = means[k];
			for (int cell : cells) for (int step : steps) if (cell + step >= 0 && cell + step < values.length && Float.isNaN(values[cell + step])) ring.set(cell + step);
		}
	}

	private Grid waterGrid(int spacing) {
		Grid grid = grid(spacing, spacing / 2.0);
		for (int j = 0; j < grid.depth; j++) {
			for (int i = 0; i < grid.width; i++) {
				int x = (int) ((grid.firstX + i) * spacing), z = (int) ((grid.firstZ + j) * spacing);
				Patch patch = land.apply((x + spacing / 2) >> 4, (z + spacing / 2) >> 4);
				double midX = x + spacing / 2.0, midZ = z + spacing / 2.0;
				if (patch == null || spacing >= farSpacing && far.seen(midX, midZ) > 0) {
					// The Nether's unknown stays unknown: taken for lava, it would draw a coast where the exploring stopped.
					float water = nether && far.seen(midX, midZ) <= 0 ? Float.NaN : far.water(midX, midZ, spacing);
					grid.values[j * grid.width + i] = Math.min(1, water);
					continue;
				}
				if (patch.water == null) continue;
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
		if (nether) {
			spread(grid.values, grid.width, grid.width);
			for (int i = 0; i < grid.values.length; i++) if (Float.isNaN(grid.values[i])) grid.values[i] = 0;
		}
		if (spacing <= 2) blur(grid.values, grid.width); // joins water columns that only touch at corners
		return grid;
	}

	/**
	 * How much ground lies about each place of the water grid: about a half on a real coast, little beside a thread of a river.
	 * Null close in, where every bank is a coast.
	 */
	private @Nullable Grid bodyGrid() {
		if (water.spacing < 4) return null;
		float[] values = new float[water.values.length];
		for (int i = 0; i < values.length; i++) values[i] = water.values[i] > WET ? 1 : 0;
		for (int pass = 0; pass < 3; pass++) {
			box(values, water.width, water.depth, 1, water.width);
			box(values, water.depth, water.width, water.width, 1);
		}
		return new Grid(values, water.first, water.firstX, water.firstZ, water.spacing, water.width, water.depth);
	}

	/** Averages each value with the BODY on either side of it in its row. The ends of a row count as going on. */
	private static void box(float[] values, int length, int rows, int step, int next) {
		float[] row = new float[length];
		for (int j = 0; j < rows; j++) {
			for (int i = 0; i < length; i++) row[i] = values[j * next + i * step];
			for (int i = 0; i < length; i++) {
				float sum = 0;
				for (int k = -BODY; k <= BODY; k++) sum += row[Math.max(0, Math.min(length - 1, i + k))];
				values[j * next + i * step] = sum / (2 * BODY + 1);
			}
		}
	}

	/** Where the frozen line runs. */
	private Grid lineGrid(int spacing) {
		Grid grid = grid(spacing, spacing / 2.0);
		for (int j = 0; j < grid.depth; j++) {
			for (int i = 0; i < grid.width; i++) {
				int x = (int) ((grid.firstX + i) * spacing), z = (int) ((grid.firstZ + j) * spacing);
				if (spacing >= 8) {
					grid.values[j * grid.width + i] = far.line(x + spacing / 2.0, z + spacing / 2.0, spacing);
					continue;
				}
				Patch patch = land.apply(x >> 4, z >> 4);
				if (patch == null || patch.line == null) continue;
				int bit = ((z + spacing / 2) & 15) * 16 + ((x + spacing / 2) & 15);
				grid.values[j * grid.width + i] = patch.line[bit >> 6] >> (bit & 63) & 1;
			}
		}
		if (spacing <= 4) for (int pass = 0; pass < 3; pass++) blur(grid.values, grid.width);
		return grid;
	}

	/** The share of each square of ground that lies inside buildings. */
	private @Nullable Grid builtGrid(int spacing) {
		Grid grid = grid(spacing, spacing / 2.0);
		boolean any = false;
		for (int j = 0; j < grid.depth; j++) {
			for (int i = 0; i < grid.width; i++) {
				int x = (int) ((grid.firstX + i) * spacing), z = (int) ((grid.firstZ + j) * spacing);
				Patch patch = land.apply(x >> 4, z >> 4);
				if (patch == null || patch.built == null) continue;
				int count = 0;
				for (int dx = 0; dx < spacing; dx++) {
					for (int dz = 0; dz < spacing; dz++) {
						int bit = ((z + dz) & 15) * 16 + ((x + dx) & 15);
						count += (int) (patch.built[bit >> 6] >> (bit & 63) & 1);
					}
				}
				grid.values[j * grid.width + i] = count / (float) (spacing * spacing);
				any |= count > 0;
			}
		}
		return any ? grid : null;
	}

	/** The built share of the ground in squares of about half a pixel. Null where nothing stands. */
	private @Nullable Grid townGrid() {
		int spacing = Math.min(Buildings.WIDEST, Integer.highestOneBit((int) (1 / scale / 1.5)));
		Grid grid = grid(spacing, spacing / 2.0);
		// Most squares of the map have no town at all, which a few wide looks tell
		boolean any = false;
		for (long z = grid.firstZ * spacing; z < (grid.firstZ + grid.depth) * spacing + Buildings.WIDEST && !any; z += Buildings.WIDEST) {
			for (long x = grid.firstX * spacing; x < (grid.firstX + grid.width) * spacing + Buildings.WIDEST && !any; x += Buildings.WIDEST) any = buildings.at(x, z, Buildings.WIDEST).columns() > 0;
		}
		if (!any) return null;
		for (int j = 0; j < grid.depth; j++) {
			for (int i = 0; i < grid.width; i++) {
				long x = (grid.firstX + i) * spacing, z = (grid.firstZ + j) * spacing;
				if (spacing >= 16) {
					grid.values[j * grid.width + i] = buildings.at(x, z, spacing).columns() / ((float) spacing * spacing);
					continue;
				}
				Patch patch = land.apply((int) (x >> 4), (int) (z >> 4));
				if (patch == null || patch.built == null) continue;
				int count = 0;
				for (int dz = 0; dz < spacing; dz++) {
					int row = ((int) z + dz & 15) * 16 + ((int) x & 15);
					count += Long.bitCount(patch.built[row >> 6] >>> (row & 63) & (1L << spacing) - 1);
				}
				grid.values[j * grid.width + i] = count / (float) (spacing * spacing);
			}
		}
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
				float known = 0;
				for (int dx = -2; dx <= 2; dx++) {
					for (int dz = -2; dz <= 2; dz++) {
						int x = (int) Math.floor((maskX + i + dx) * MASK_CELL / scale), z = (int) Math.floor((maskZ + j + dz) * MASK_CELL / scale);
						known += land.apply(x >> 4, z >> 4) != null ? 1 : clamp(far.seen(x, z) * 2 - 0.5);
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

	/** For each pixel of a page: premultiplied red, green, blue and alpha, and how much of a wash under it all would show. */
	private static final int LAYERS = 5;

	private float[] blank() {
		float[] page = new float[size * size * LAYERS];
		for (int i = LAYERS - 1; i < page.length; i += LAYERS) page[i] = 1;
		return page;
	}

	/** Paint of one colour over what is there. */
	private static void ink(float[] page, int i, int color, float alpha) {
		if (alpha <= 0.004f) return;
		float a = Math.min(1, alpha), keep = 1 - a;
		page[i * LAYERS] = page[i * LAYERS] * keep + (color >> 16 & 255) * a;
		page[i * LAYERS + 1] = page[i * LAYERS + 1] * keep + (color >> 8 & 255) * a;
		page[i * LAYERS + 2] = page[i * LAYERS + 2] * keep + (color & 255) * a;
		page[i * LAYERS + 3] = page[i * LAYERS + 3] * keep + a;
		page[i * LAYERS + 4] *= keep;
	}

	/** Blocks of height between contour lines: more when zoomed out. */
	private int interval() {
		return interval(scale, tall);
	}

	/** Steps a number can be written on. */
	private static final int[] ROUND = {5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000};

	private static int interval(double scale, boolean tall) {
		double even = evenInterval(scale, tall);
		int best = ROUND[0];
		for (int step : ROUND) if (Math.abs(Math.log(step / even)) < Math.abs(Math.log(best / even))) best = step;
		return best;
	}

	private static double evenInterval(double scale, boolean tall) {
		if (scale >= 1) return 6;
		// Zooming out must not pack a real mountain's lines into black, but may pack them a little: far out, slopes are averaged.
		if (tall) return 6 / Math.pow(scale, 0.84);
		return scale >= 0.5 ? 8 : scale >= 0.25 ? 12 : scale >= 0.125 ? 16 : scale >= 0.0625 ? 24 : 32;
	}

	/** The alpha of a stroke of the given width where the ground crosses a multiple of the step, and 0 elsewhere. */
	private static float contour(float height, float step, float slope, float width) {
		return clamp(width / 2 + 0.6 - Math.abs(height - Math.round(height / step) * step) / slope);
	}

	private Sketch paint(Iterable<Mark> marks) {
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

		if (nether) return netherPage(mask, wet, shore, side, marks);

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

		float[] band = new float[side * side];
		for (int n = 0; n < band.length; n++) band[n] = (float) Math.floor(h[n] / interval);
		float[] pool = band.clone();
		for (int pass = 0; pass < 4; pass++) blur(pool, side);

		float[] page = blank(), lie = new float[size * size], wash = new float[size * size], rim = new float[size * size];
		for (int j = 0; j < size; j++) {
			for (int i = 0; i < size; i++) {
				int n = (j + PAD) * side + i + PAD, p = j * size + i;
				// Half in steps that end on the contours, half even, so that wide flats between two lines still show their lie
				lie[p] = ((band[n] + 0.5f) * interval + h[n]) / 2;
				float m = mask[n];
				if (m <= 0) continue;
				double u = originX + i + 0.5, v = originZ + j + 0.5;
				double grain = noise(u, v, 1.6, 7) * 0.5 + noise(u, v, 4, 8) * 0.5;
				if (wet[n] <= WET) {
					wash[p] = (float) (1 + 0.12 * noise(u, v, 55, 201) + 0.07 * grain) * m;
					// Where a wash dries it leaves a darker rim
					rim[p] = clamp(Math.abs(pool[n] - band[n]) * 2) * m;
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
		if (built != null) buildings(page, mask, side);
		if (town != null) town(page, mask);
		scribbles(page);
		if (town != null) townMarks(page, marks);
		figures(page, interval, marks);
		marks(page, marks);
		return new Sketch(flat(page), Wash.of(page, lie, wash, rim));
	}

	// ---- height

	/** The heights between which the wash goes from bare paper to its darkest. One for a whole page, so that one height is one shade on it. */
	public record Relief(float low, float high) {
		/** 0 for the lowest land on the page, 1 for the highest. */
		float up(float y) {
			return clamp((y - low) / (high - low));
		}

		/** Whether a page that wants the other still reads well in this one. Moving about a little must not change every shade. */
		public boolean suits(Relief other) {
			float slack = 0.12f * (other.high - other.low);
			return Math.abs(low - other.low) <= slack && Math.abs(high - other.high) <= slack;
		}
	}

	/** A painted square. Its wash is kept apart from the drawing, so that the shades can follow the page without drawing anything again. */
	public record Sketch(int[] drawing, @Nullable Wash wash) {
		/** The finished pixels, shaded for a page. {@code relief} may be null only where there is no wash. */
		public int[] shaded(@Nullable Relief relief) {
			int[] out = new int[drawing.length];
			float[] depths = wash == null ? null : DEPTHS;
			for (int i = 0; i < out.length; i++) {
				int pixel = drawing[i];
				float a = pixel >>> 24, r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
				if (depths != null && (wash.amount[i] != 0 || wash.rim[i] != 0)) {
					float up = relief.up(wash.low + (wash.lie[i] & 0xFFFF) * wash.step);
					float under = (wash.amount[i] & 255) / 255f * Wash.MOST * depths[(int) (up * (DEPTHS.length - 1) + 0.5f)] + (wash.rim[i] & 255) / 255f * 0.14f * Math.min(1, up * 2);
					a += 255 * under;
					r += (WASH >> 16) * under;
					g += (WASH >> 8 & 255) * under;
					b += (WASH & 255) * under;
				}
				if (a < 0.5f) continue;
				float whole = 255 / a;
				out[i] = Math.min(255, (int) (a + 0.5f)) << 24 | Math.min(255, (int) (r * whole + 0.5f)) << 16 | Math.min(255, (int) (g * whole + 0.5f)) << 8 | Math.min(255, (int) (b * whole + 0.5f));
			}
			return out;
		}
	}

	/** How dark the wash is from the lowest land of a page to the highest. */
	private static final float[] DEPTHS = new float[1024];

	static {
		for (int i = 0; i < DEPTHS.length; i++) DEPTHS[i] = (float) (0.02 + 0.66 * Math.pow(i / (DEPTHS.length - 1.0), 0.9));
	}

	/** What a square's wash needs to be shaded for any page: the height of each pixel in steps above the lowest, and how much of the wash and its rims shows through the drawing. */
	public record Wash(float low, float step, short[] lie, byte[] amount, byte[] rim) {
		private static final float MOST = 1.19f;

		private static Wash of(float[] page, float[] lie, float[] amount, float[] rim) {
			float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
			for (float y : lie) {
				low = Math.min(low, y);
				high = Math.max(high, y);
			}
			float step = Math.max(high - low, 1) / 65535;
			Wash wash = new Wash(low, step, new short[lie.length], new byte[lie.length], new byte[lie.length]);
			for (int i = 0; i < lie.length; i++) {
				float shows = page[i * LAYERS + LAYERS - 1];
				wash.lie[i] = (short) Math.min(65535, Math.round((lie[i] - low) / step));
				wash.amount[i] = (byte) Math.round(clamp(amount[i] * shows / MOST) * 255);
				wash.rim[i] = (byte) Math.round(clamp(rim[i] * shows) * 255);
			}
			return wash;
		}
	}

	private static final int ACROSS = 32, DOWN = 20;

	/** What to fit the wash of a page to, given its rectangle of the world's pixels. Null where nothing has been seen. Reads only some hundred heights. */
	public static @Nullable Relief relief(BiFunction<Integer, Integer, Patch> land, Far far, double scale, double left, double top, double width, double height, Page page) {
		float[] seen = new float[ACROSS * DOWN];
		int count = 0;
		for (int k = 0; k < seen.length; k++) {
			double u = left + (k % ACROSS + 0.5) / ACROSS * width, v = top + (k / ACROSS + 0.5) / DOWN * height;
			float y = groundAt(land, far, u / scale, v / scale, 1 / scale);
			if (!Float.isNaN(y)) seen[count++] = y;
		}
		if (count == 0) return null;
		java.util.Arrays.sort(seen, 0, count);
		// A lone gorge or summit does not set the scale, and country without hills is not stretched to look like mountains.
		float low = seen[count / 40], high = seen[count - 1 - count / 40];
		return new Relief(low, Math.max(high, low + 1.5f * interval(scale, page == Page.TALL)));
	}

	/** The height of the ground or water at a block, or NaN where nobody has looked. */
	static float groundAt(BiFunction<Integer, Integer, Patch> land, Far far, double x, double z, double spacing) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		Patch patch = land.apply(bx >> 4, bz >> 4);
		short y = patch == null ? NO_GROUND : patch.height[((bx & 15) >> 2) * 4 + ((bz & 15) >> 2)];
		return y != NO_GROUND ? y : far.seen(x, z) > 0.5f ? far.height(x, z, spacing) : Float.NaN;
	}

	/** The ground as drawn, the hand's wobble included, at a pixel of the world. */
	private float drawn(double u, double v) {
		double bu = u + noise(u, v, 23, 1) * 4.5 + noise(u, v, 6, 2) * 1.6, bv = v + noise(u, v, 23, 3) * 4.5 + noise(u, v, 6, 4) * 1.6;
		return heights.at(bu / scale, bv / scale);
	}

	/**
	 * Steps from a pixel to the nearest contour: its place, the direction uphill, how steep it is and its height. Null if the
	 * contour is too far off, or the ground has no clear slope.
	 */
	private double @Nullable [] onContour(double u, double v, double step) {
		double u0 = u, v0 = v, target = Math.round(drawn(u, v) / step) * step, gx = 0, gz = 0;
		for (int k = 0; k < 6; k++) {
			gx = (drawn(u + 2, v) - drawn(u - 2, v)) / 4;
			gz = (drawn(u, v + 2) - drawn(u, v - 2)) / 4;
			double g = gx * gx + gz * gz + 1e-9, off = (target - drawn(u, v)) / g;
			double move = Math.min(1, 6 / (Math.abs(off) * Math.sqrt(g) + 1e-9));
			u += gx * off * move;
			v += gz * off * move;
			if (Math.hypot(u - u0, v - v0) > 14) return null;
		}
		double g = Math.hypot(gx, gz);
		return g < 1e-4 || Math.abs(drawn(u, v) - target) > g * 1.5 ? null : new double[]{u, v, gx / g, gz / g, g, target};
	}

	/** Whether a number can be written here: seen land all about, without water or buildings. */
	private boolean clear(double u, double v) {
		for (int k = 0; k < 9; k++) {
			double x = (u + (k % 3 - 1) * 20) / scale, z = (v + (k / 3 - 1) * 20) / scale;
			Patch patch = land.apply((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
			if (patch == null ? far.seen(x, z) < 0.9f || far.water(x, z, 1 / scale) > 0.1f : patch.water != null || patch.built != null || patch.city) return false;
		}
		return true;
	}

	/** Heights written here and there on the contours, one to a cell of the paper where there is room. */
	private void figures(float[] page, int interval, Iterable<Mark> marks) {
		for (long cz = Math.floorDiv(originZ - FIGURE_REACH, FIGURE_CELL); cz <= Math.floorDiv(originZ + size + FIGURE_REACH, FIGURE_CELL); cz++) {
			for (long cx = Math.floorDiv(originX - FIGURE_REACH, FIGURE_CELL); cx <= Math.floorDiv(originX + size + FIGURE_REACH, FIGURE_CELL); cx++) {
				java.util.Random random = random(cx, cz + 104729);
				if (random.nextFloat() < 0.35f) continue; // an even spread would look printed
				double[] best = null;
				double least = 16;
				for (int k = 0; k < 24; k++) {
					double[] at = onContour((cx + 0.18 + 0.64 * random.nextDouble()) * FIGURE_CELL, (cz + 0.18 + 0.64 * random.nextDouble()) * FIGURE_CELL, interval);
					// Not where the lines crowd, nor where there is hardly a line
					if (at == null || at[4] > interval / 7.0 || at[4] < interval * 0.002) continue;
					double bend = (Math.abs(drawn(at[0] - at[3] * 14, at[1] + at[2] * 14) - at[5]) + Math.abs(drawn(at[0] + at[3] * 14, at[1] - at[2] * 14) - at[5])) / at[4];
					if (bend >= least || !clear(at[0], at[1])) continue;
					least = bend;
					best = at;
				}
				if (best == null || crowded(best[0], best[1], marks)) continue;
				// Along the line, but never upside down or steeper than one reads with ease
				double ax = Math.abs(best[3]), az = best[3] > 0 ? -best[2] : best[2];
				if (ax < 0.5) {
					ax = 0.5;
					az = Math.signum(az) * 0.866;
				}
				number(page, (int) best[5], best[0], best[1], ax, az, random);
			}
		}
	}

	private boolean crowded(double u, double v, Iterable<Mark> marks) {
		for (Mark mark : marks) if (shown(mark.sign) && Math.abs(mark.x * scale - u) < 36 && Math.abs(mark.z * scale - v) < 30) return true;
		return false;
	}

	/** The strokes of each digit, in a box 4 wide and 7 high. */
	private static final double[][][] DIGITS = {
		{{2, 0, 0.4, 1.5, 0, 4, 0.6, 6.4, 2.2, 7, 3.8, 6, 4.2, 3.4, 3.6, 0.8, 2, 0}},
		{{0.8, 1.6, 2.4, 0, 2.2, 7}},
		{{0.2, 1.4, 1.6, 0, 3.6, 0.4, 3.8, 2.2, 2, 4.4, 0, 7, 4.2, 6.8}},
		{{0.2, 0.6, 2.4, 0, 3.8, 1.2, 3.2, 2.8, 1.6, 3.3, 3.6, 4, 4, 5.6, 2.4, 7, 0, 6.4}},
		{{2.6, 0, 0, 4.6, 4.2, 4.5}, {3, 2.6, 2.8, 7}},
		{{4, 0, 0.8, 0.1, 0.4, 3, 2.6, 2.7, 4, 4.2, 3.4, 6.4, 1.6, 7, 0, 6.2}},
		{{3.4, 0, 1, 2, 0, 4.6, 0.8, 6.7, 2.6, 7, 4, 5.6, 3.2, 3.8, 1.4, 3.8, 0.2, 5}},
		{{0, 0.2, 4.2, 0, 2.6, 3.4, 1.6, 7}},
		{{2.2, 3.2, 0.6, 2, 1, 0.4, 2.6, 0, 3.8, 1, 3.2, 2.5, 2.2, 3.2, 0.4, 4.6, 0.6, 6.5, 2.4, 7, 4, 6, 3.6, 4.4, 2.2, 3.2}},
		{{4, 2.2, 2.6, 3.4, 0.8, 3, 0.4, 1.2, 1.8, 0, 3.6, 0.5, 4, 2.2, 3.4, 5, 2, 7}}};
	private static final double DIGIT = 1.5, DIGIT_STEP = 5.7;

	/** A number in the map's own hand, centred on a pixel, along the direction (ax, az). What lies under it is rubbed out first. */
	private void number(float[] page, int value, double u, double v, double ax, double az, java.util.Random random) {
		String text = Integer.toString(Math.abs(value));
		double wide = (text.length() + (value < 0 ? 1 : 0)) * DIGIT_STEP - 1.5, half = (wide / 2 + 1) * DIGIT, left = -wide / 2;
		stroke(page, u - ax * half, v - az * half, u + ax * half, v + az * half, (float) (4.6 * DIGIT), RUBBER, 0.6f);
		if (value < 0) {
			figure(page, u, v, ax, az, left, 0, 0.4, 3.6, 3.4, 3.4);
			left += DIGIT_STEP;
		}
		for (int c = 0; c < text.length(); c++, left += DIGIT_STEP) {
			double drop = jit(random) * 0.4;
			for (double[] line : DIGITS[text.charAt(c) - '0']) figure(page, u, v, ax, az, left, drop, line);
		}
	}

	private void figure(float[] page, double u, double v, double ax, double az, double left, double drop, double... line) {
		for (int k = 0; k + 3 < line.length; k += 2) {
			double x0 = (left + line[k]) * DIGIT, z0 = (line[k + 1] - 3.5 + drop) * DIGIT, x1 = (left + line[k + 2]) * DIGIT, z1 = (line[k + 3] - 3.5 + drop) * DIGIT;
			stroke(page, u + x0 * ax - z0 * az, v + x0 * az + z0 * ax, u + x1 * ax - z1 * az, v + x1 * az + z1 * ax, 0.55f, FIGURES, 0.95f);
		}
	}

	/**
	 * The Nether: red chalk for the lava, a little pencil dust for the ground, and between them the coast in the ink and hand of the
	 * overworld's own shores. The shapes are the overworld's, and nothing on the page is louder than they are.
	 */
	private Sketch netherPage(float[] mask, float[] wet, float[] shore, int side, Iterable<Mark> marks) {
		float[] near = new float[side * side], ice = new float[side * side];
		for (int j = 0; j < side; j++) {
			for (int i = 0; i < side; i++) {
				int n = j * side + i;
				near[n] = shore[n];
				double u = originX + i - PAD + 0.5, v = originZ + j - PAD + 0.5;
				ice[n] = line.at((u + noise(u, v, 23, 1) * 4.5 + noise(u, v, 6, 2) * 1.6) / scale, (v + noise(u, v, 23, 3) * 4.5 + noise(u, v, 6, 4) * 1.6) / scale);
			}
		}
		for (int pass = 0; pass < 6; pass++) blur(near, side); // reaches a few pixels out over the lava
		float[] page = blank();
		for (int j = 0; j < size; j++) {
			for (int i = 0; i < size; i++) {
				int n = (j + PAD) * side + i + PAD, p = j * size + i;
				float m = mask[n];
				if (m <= 0) continue;
				double u = originX + i + 0.5, v = originZ + j + 0.5;
				double grain = noise(u, v, 1.6, 7) * 0.5 + noise(u, v, 4, 8) * 0.5;
				float risen = 0;
				if (wet[n] <= WET) {
					// An island in the lava that is no part of the coast: the chalk is left thin, and its edge is a light pencil line
					if (built != null) {
						float at = built.at(u / scale, v / scale);
						risen = clamp((at - 0.35) * 5);
						ink(page, p, LINE, risen * (1 - risen) * 4 * 0.34f * clamp(0.8 + 0.7 * grain) * m);
					}
					// Chalk rubbed in flat, long strokes over it, and pressed harder along the shore
					float stroke = clamp((Math.sin((v + u * 0.22 + noise(u, v, 38, 111) * 9) * Math.PI / 3.8) - 0.1) * 1.5) * clamp(0.7 + 0.9 * noise(u, v, 26, 112));
					float edge = clamp(near[n] * 2.4);
					ink(page, p, LAVA, (float) ((0.27 + 0.2 * stroke + 0.34 * edge) * (0.85 + 0.5 * grain) + 0.05 * noise(u, v, 60, 113)) * (1 - 0.6f * risen) * m);
				} else {
					// A little pencil dust, so that ground someone has seen is told from paper nobody has drawn on
					ink(page, p, SHADE, (float) (0.10 + 0.05 * grain + 0.04 * noise(u, v, 60, 114)) * m);
				}
				float sx = (shore[n + 1] - shore[n - 1]) / 2, sz = (shore[n + side] - shore[n - side]) / 2;
				float coast = body == null ? 1 : clamp((body.at(u / scale, v / scale) - 0.2) * 6);
				ink(page, p, LINE, clamp(Math.sqrt(sx * sx + sz * sz) * 6) * clamp(0.9 + 0.4 * grain) * (THREAD + (1 - THREAD) * coast) * m);
				if (ice[n] > 0.02f) {
					// The one fast road: cold blue, pale in the middle, with a firm edge
					float in = clamp((ice[n] - 0.3f) * 4), rim = in * (1 - in) * 4;
					ink(page, p, ICE, (float) ((0.62 * in + 0.35 * rim) * clamp(0.85 + 0.5 * grain)) * m);
				}
			}
		}
		scribbles(page);
		marks(page, marks);
		return new Sketch(flat(page), null);
	}

	/** Buildings from above: a shaky outline, the inside hatched one way, a little unevenly from one to the next. */
	private void buildings(float[] page, float[] mask, int side) {
		float[] in = new float[side * side];
		double shake = Math.min(1, scale); // small ones would shake to pieces
		for (int j = 0; j < side; j++) {
			for (int i = 0; i < side; i++) {
				double u = originX + i - PAD + 0.5, v = originZ + j - PAD + 0.5;
				double bu = u + (noise(u, v, 17, 101) * 1.8 + noise(u, v, 5, 102) * 0.9) * shake;
				double bv = v + (noise(u, v, 17, 103) * 1.8 + noise(u, v, 5, 104) * 0.9) * shake;
				in[j * side + i] = built.at(bu / scale, bv / scale);
			}
		}
		float[] edge = in.clone();
		blur(edge, side);
		for (int j = 0; j < size; j++) {
			for (int i = 0; i < size; i++) {
				int n = (j + PAD) * side + i + PAD, p = j * size + i;
				float inside = clamp((edge[n] - 0.35f) * 5), m = mask[n];
				if (m <= 0 || edge[n] <= 0.02f) continue;
				double u = originX + i + 0.5, v = originZ + j + 0.5;
				double grain = noise(u, v, 1.6, 7) * 0.5 + noise(u, v, 4, 8) * 0.5;
				for (int channel = 0; channel < LAYERS; channel++) page[p * LAYERS + channel] *= 1 - 0.75f * inside; // the ground's lines stop at the walls
				float gx = (edge[n + 1] - edge[n - 1]) / 2, gz = (edge[n + side] - edge[n - side]) / 2;
				// Strokes a few pixels apart, pressed harder here and there and lifted now and then
				float hatch = clamp((Math.sin((u * 1.15 + v + noise(u, v, 34, 105) * 5) * Math.PI / 3.6) - 0.05) * 1.6) * clamp(0.75 + 1.1 * noise(u, v, 13, 107));
				ink(page, p, SHADE, inside * (float) (0.16 + 0.4 * hatch * (0.8 + 0.5 * noise(u, v, 40, 106))) * m);
				ink(page, p, LINE, clamp(Math.sqrt(gx * gx + gz * gz) * 4.2 - 0.25) * clamp(0.92 + 0.5 * grain) * m);
			}
		}
	}

	/** Spare pixels about a square for the towns on it. Their surroundings are averaged over about this far. */
	private static final int TOWN_PAD = 24;
	/** Built share of the ground about a place from which it is town rather than open country. */
	private static final float TOWN = 0.07f;

	/**
	 * Towns too far off for single buildings: the blocks as dark shapes with the streets left bare between them. What is narrower
	 * than a pixel or two evens out, so small streets go first, then the main ones, until the town is one hatched shape with
	 * an outline. Out in the country a building stays as a dot while it is large enough for the view.
	 */
	private void town(float[] page, float[] mask) {
		int side = size + 2 * TOWN_PAD, maskSide = size + 2 * PAD;
		float[] share = new float[side * side];
		boolean any = false;
		for (int j = 0; j < side; j++) {
			for (int i = 0; i < side; i++) {
				double u = originX + i - TOWN_PAD + 0.5, v = originZ + j - TOWN_PAD + 0.5;
				double bu = u + noise(u, v, 17, 101) * 0.9, bv = v + noise(u, v, 17, 103) * 0.9;
				// Two looks a pixel each way, for squares finer than the paper
				float sum = 0;
				for (int k = 0; k < 4; k++) sum += town.at((bu + (k & 1) * 0.5 - 0.25) / scale, (bv + (k >> 1) * 0.5 - 0.25) / scale);
				any |= (share[j * side + i] = sum / 4) > 0;
			}
		}
		if (!any) return;
		blur(share, side); // streets under two pixels wide would be a speckle
		float[] about = share.clone();
		for (int pass = 0; pass < 2; pass++) {
			box(about, side, side, 1, side);
			box(about, side, side, side, 1);
		}
		float[] block = new float[side * side];
		for (int n = 0; n < block.length; n++) block[n] = clamp((share[n] / (about[n] + 0.04f) - 0.74f) * 5);
		float near = clamp((scale - 1 / 50.0) * 20); // how much single blocks still say
		for (int j = 0; j < size; j++) {
			for (int i = 0; i < size; i++) {
				int n = (j + TOWN_PAD) * side + i + TOWN_PAD, p = j * size + i;
				float m = mask[(j + PAD) * maskSide + i + PAD];
				if (m <= 0 || about[n] <= 0.002f) continue;
				double u = originX + i + 0.5, v = originZ + j + 0.5;
				double grain = noise(u, v, 1.6, 7) * 0.5 + noise(u, v, 4, 8) * 0.5;
				float dry = 1 - clamp(water.at(u / scale, v / scale) * 3 - 0.3); // no outline out over a harbor
				float inside = clamp((about[n] - TOWN) * 14) * dry, b = block[n];
				for (int channel = 0; channel < LAYERS; channel++) page[p * LAYERS + channel] *= 1 - 0.6f * inside * b;
				float hatch = clamp((Math.sin((u * 1.15 + v + noise(u, v, 34, 105) * 5) * Math.PI / 3.6) - 0.05) * 1.6) * clamp(0.75 + 1.1 * noise(u, v, 13, 107));
				ink(page, p, SHADE, inside * b * (float) (0.16 + 0.12 * near + 0.34 * hatch) * clamp(0.9 + 0.4 * grain) * m);
				float gx = (block[n + 1] - block[n - 1]) / 2, gz = (block[n + side] - block[n - side]) / 2;
				ink(page, p, LINE, inside * clamp(Math.sqrt(gx * gx + gz * gz) * 2.2 - 0.2) * (0.16f + 0.5f * near) * clamp(0.9 + 0.5 * grain) * m);
				float ax = (about[n + 1] - about[n - 1]) / 2, az = (about[n + side] - about[n - side]) / 2, slope = (float) Math.sqrt(ax * ax + az * az) + 1e-6f;
				if (slope > 0.003f) ink(page, p, LINE, clamp(1.3 - Math.abs(about[n] - 1.3f * TOWN) / slope) * (0.85f - 0.3f * near) * dry * clamp(0.85 + 0.6 * grain) * m);
				ink(page, p, LINE, clamp((share[n] - 0.035) * 11) * (1 - inside) * dry * 0.8f * clamp(0.9 + 0.5 * grain) * m);
			}
		}
	}

	/** Paper over which there is one drawing of a town, and over which one of something a player has built. */
	private static final int TOWN_CELL = 96, MADE_CELL = 32;

	/** Pixels of roofs under which a town's shape is too small to know it by. */
	private static final int TOO_SMALL = 110;

	/** Towers or gables over the towns whose own shape has become too small, and a mark for what players have built. */
	private void townMarks(float[] page, Iterable<Mark> marks) {
		int spacing = Math.max(16, town.spacing);
		if (scale < 1 / 50.0) {
			int reach = (int) Math.min(Buildings.WIDEST, Integer.highestOneBit((int) (48 / scale)));
			for (long[] at : densest(TOWN_CELL, 4 * spacing, false)) {
				double u = at[0] * scale, v = at[1] * scale;
				if (mask(u, v) < 0.3f || crowded(u, v, marks)) continue;
				double roofs = 0;
				for (int k = 0; k < 4; k++) roofs += buildings.at(at[0] + ((k & 1) * 2 - 1) * reach / 2, at[1] + ((k >> 1) * 2 - 1) * reach / 2, reach).columns() * scale * scale;
				if (roofs > TOO_SMALL) continue;
				for (int pass = 0; pass < 2; pass++) {
					rubbing = pass == 0;
					skyline(page, u, v, 9, at[3], random(at[0], at[1]));
				}
			}
		}
		// What somebody has built stays on the map as a small house with a flag, however small it gets
		for (long[] at : densest(MADE_CELL, spacing, true)) {
			double u = at[0] * scale, v = at[1] * scale;
			if (mask(u, v) < 0.3f || crowded(u, v, marks)) continue;
			java.util.Random random = random(at[0], at[1]);
			double size = 1.15 * shrink();
			for (int pass = 0; pass < 2; pass++) {
				rubbing = pass == 0;
				path(page, u, v, size, 0.6f * BOLD, 1, random, -6, 5, -6, -1, 0, -6.4, 6, -1, 6, 5, -6, 5);
				path(page, u, v, size, 0.5f * BOLD, 0.95f, random, 2.6, -3.4, 2.6, -11, 7.4, -9.4, 2.6, -7.8);
			}
		}
		rubbing = false;
	}

	/**
	 * The most built-up square of each cell of the paper that has nothing more built-up within half a cell of it: its middle in
	 * blocks, its built columns and its height. The same ones whichever square of the map is being painted.
	 */
	private java.util.List<long[]> densest(int cellSize, int width, boolean made) {
		width = Math.min(Buildings.WIDEST, width);
		double blocks = cellSize / scale; // across a cell
		java.util.Map<Long, long[]> best = new java.util.HashMap<>();
		long cx0 = Math.floorDiv(originX - 24, cellSize) - 1, cx1 = Math.floorDiv(originX + size + 24, cellSize) + 1, cz0 = Math.floorDiv(originZ - 24, cellSize) - 1, cz1 = Math.floorDiv(originZ + size + 24, cellSize) + 1;
		for (long cz = cz0; cz <= cz1; cz++) {
			for (long cx = cx0; cx <= cx1; cx++) {
				long[] top = null;
				for (long z = Math.floorDiv((long) (cz * blocks), width) + 1; z * width < (cz + 1) * blocks; z++) {
					for (long x = Math.floorDiv((long) (cx * blocks), width) + 1; x * width < (cx + 1) * blocks; x++) {
						Buildings.Share share = buildings.at(x * width, z * width, width);
						int count = made ? share.made() : share.columns();
						if (count >= (made ? 12 : width * width / 50) && (top == null || count > top[2])) top = new long[]{x * width + width / 2, z * width + width / 2, count, share.tall()};
					}
				}
				if (top != null) best.put(cz * 1_000_003L + cx, top);
			}
		}
		java.util.List<long[]> out = new java.util.ArrayList<>();
		for (long cz = cz0 + 1; cz < cz1; cz++) {
			for (long cx = cx0 + 1; cx < cx1; cx++) {
				long[] one = best.get(cz * 1_000_003L + cx);
				if (one == null) continue;
				boolean first = true;
				for (int k = 0; k < 9 && first; k++) {
					long[] other = best.get((cz + k / 3 - 1) * 1_000_003L + cx + k % 3 - 1);
					if (k == 4 || other == null || Math.abs(other[0] - one[0]) > blocks / 2 || Math.abs(other[1] - one[1]) > blocks / 2) continue;
					first = other[2] != one[2] ? other[2] < one[2] : other[0] != one[0] ? other[0] > one[0] : other[1] > one[1];
				}
				if (first) out.add(one);
			}
		}
		return out;
	}

	/** The page in whole numbers, its colours still multiplied by its alpha. */
	private int[] flat(float[] page) {
		int[] out = new int[size * size];
		for (int i = 0; i < out.length; i++) {
			int pixel = Math.round(Math.min(1, page[i * LAYERS + 3]) * 255);
			for (int channel = 0; channel < 3; channel++) pixel = pixel << 8 | Math.min(255, Math.round(page[i * LAYERS + channel]));
			out[i] = pixel;
		}
		return out;
	}

	private int[] argb(float[] page) {
		int[] out = new int[size * size];
		for (int i = 0; i < out.length; i++) {
			float a = page[i * LAYERS + 3];
			if (a <= 0) continue;
			int r = Math.min(255, Math.round(page[i * LAYERS] / a)), g = Math.min(255, Math.round(page[i * LAYERS + 1] / a)), b = Math.min(255, Math.round(page[i * LAYERS + 2] / a));
			out[i] = Math.round(Math.min(1, a) * 255) << 24 | r << 16 | g << 8 | b;
		}
		return out;
	}

	// ---- trees, plants and places

	/** How much of the small art survives at this scale: all close in, none far out. */
	private double detail() {
		return scale >= 1 ? 1 : scale >= 0.5 ? 0.8 : scale >= 0.25 ? 0.55 : scale >= SMALL ? 0.3 : tall ? 0.3 : 0;
	}

	/** One chance of a drawing per cell of the paper. Cells just outside are drawn too, so none is cut at a join. */
	private void scribbles(float[] page) {
		double detail = detail();
		for (long cz = Math.floorDiv(originZ, SCRIBBLE) - 1; cz <= Math.floorDiv(originZ + size, SCRIBBLE) + 1; cz++) {
			for (long cx = Math.floorDiv(originX, SCRIBBLE) - 1; cx <= Math.floorDiv(originX + size, SCRIBBLE) + 1; cx++) {
				if (tall && scale < 0.5 && peak(page, cx, cz)) continue;
				if (detail > 0) scribble(page, cx, cz, detail);
				if (scale < SMALL && !tall || nether) skyline(page, cx, cz);
			}
		}
	}

	private static java.util.Random random(long cx, long cz) {
		java.util.Random random = new java.util.Random(cx * 73856093L ^ cz * 19349663L);
		random.nextInt(); // the first draws of near seeds are alike
		return random;
	}

	private @Nullable Patch patchAt(double u, double v) {
		int x = (int) Math.floor(u / scale), z = (int) Math.floor(v / scale);
		return land.apply(x >> 4, z >> 4);
	}

	/** Whether a tree drawn here would stand on a roof. */
	private boolean builtNear(double u, double v) {
		for (int k = 0; k < 9; k++) if (built.at((u + (k % 3 - 1) * 5) / scale, (v + (k / 3 - 1) * 5) / scale) > 0.3f) return true;
		return false;
	}

	/** Whether one can stand here, clear of the coast: on the Nether's ground, or on something that rises out of its lava. */
	private boolean footing(double x, double z) {
		float ground = water.at(x, z);
		return ground >= 0.9f || ground < 0.1f && built != null && built.at(x, z) > 0.7f;
	}

	private void scribble(float[] page, long cx, long cz, double detail) {
		java.util.Random random = random(cx, cz);
		double u = (cx + 0.15 + 0.7 * random.nextDouble()) * SCRIBBLE, v = (cz + 0.15 + 0.7 * random.nextDouble()) * SCRIBBLE;
		Patch patch = patchAt(u, v);
		Growth growth = patch != null ? patch.growth : far.growth(u / scale, v / scale);
		if (growth == null || patch != null && (patch.city || !nether && (built != null && builtNear(u, v) || town != null && town.at(u / scale, v / scale) > 0.02f)) || (nether ? !footing(u / scale, v / scale) || line.at(u / scale, v / scale) > 0.05f : water.at(u / scale, v / scale) > 0.15f)) return;
		float m = mask(u, v);
		if (m < 0.6f) return;
		m *= nether ? 0.55f : 0.88f; // the Nether's biomes are a tangle, and stay behind its coasts
		// Seen trees where someone has been, the region's usual cover where not. Woods clump, with glades between.
		float cover = patch != null && patch.trees >= 0 ? Math.min(1, patch.trees * 1.4f) : growth.cover;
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

	/** A summit that stands well clear of the land around it: an open wedge with its shaded side hatched. */
	private boolean peak(float[] page, long cx, long cz) {
		double u = 0, v = 0;
		float top = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < 9; i++) {
			double tu = (cx + (i % 3 + 0.5) / 3) * SCRIBBLE, tv = (cz + (i / 3 + 0.5) / 3) * SCRIBBLE;
			float y = broad.at(tu / scale, tv / scale);
			if (y > top) {
				top = y;
				u = tu;
				v = tv;
			}
		}
		float rise = 0;
		for (int i = 0; i < 8; i++) {
			double angle = i * Math.PI / 4;
			float y = broad.at((u + Math.cos(angle) * SCRIBBLE * 0.9) / scale, (v + Math.sin(angle) * SCRIBBLE * 0.9) / scale);
			if (y > top) return false;
			rise += (top - y) / 8;
		}
		// Wider views need more of a mountain, though not in proportion: a range should not vanish with distance.
		if (rise < Math.max(60, 0.055 * SCRIBBLE / Math.pow(scale, 0.75))) return false;
		float m = mask(u, v);
		if (m < 0.6f) return false;
		java.util.Random random = random(cx, cz);
		double s = 0.8 + 0.45 * random.nextDouble(), lean = (random.nextDouble() - 0.5) * 3, foot = 7.5 + 2 * random.nextDouble();
		path(page, u, v, s, 0.75f, 0.9f * m, random, -foot, 6, -foot * 0.45, 0.5, lean, -8);
		path(page, u, v, s, 1.15f, 0.95f * m, random, lean, -8, 2.5 + lean, -3.5, foot * 0.55, -0.5, foot, 6);
		int hatches = 3 + random.nextInt(2);
		for (int i = 0; i < hatches; i++) {
			double t = (i + 0.8) / (hatches + 0.6), hu = lean + (foot - lean) * t, hv = -8 + 14 * t;
			path(page, u, v, s, 0.5f, 0.7f * m, random, hu - 0.6, hv, hu - 2.6 - t * 1.5, hv + 3.6);
		}
		return true;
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
		path(page, LINE, u, v, s, radius, alpha, random, points);
	}

	private void path(float[] page, int color, double u, double v, double s, float radius, float alpha, java.util.Random random, double... points) {
		float thick = radius * pen + (rubbing ? 2.6f : 0), strength = rubbing ? 0.85f : alpha;
		int ink = rubbing ? RUBBER : color;
		for (int i = 0; i + 3 < points.length; i += 2) {
			double au = u + points[i] * s + jit(random) * 0.5, av = v + points[i + 1] * s + jit(random) * 0.5;
			double bu = u + points[i + 2] * s + jit(random) * 0.5, bv = v + points[i + 3] * s + jit(random) * 0.5;
			double length = Math.hypot(bu - au, bv - av);
			if (length < 9) {
				stroke(page, au, av, bu, bv, thick, ink, strength);
				continue;
			}
			// Nobody draws a long line straight, or stops it quite where the next one starts.
			double bow = jit(random) * Math.min(2, length * 0.09), over = 1 + random.nextDouble() * 1.4 / length;
			double mu = (au + bu) / 2 - (bv - av) / length * bow, mv = (av + bv) / 2 + (bu - au) / length * bow;
			stroke(page, au, av, mu, mv, thick, ink, strength);
			stroke(page, mu, mv, mu + (bu - mu) * over, mv + (bv - mv) * over, thick, ink, strength);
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
			case FUNGUS -> {
				path(page, u, v, s, 0.8f, 0.9f * m, random, 0, 7, 0, -2);
				path(page, u, v, s, 0.65f, 0.9f * m, random, -5, 0, -5, -3, -2.5, -3, -2.5, -7, 2.5, -7, 2.5, -4, 5, -4, 5, 0, -5, 0);
			}
			case MUSHROOM -> {
				path(page, u, v, s, 0.7f, 0.9f * m, random, -1, 7, -0.6, -1);
				path(page, u, v, s, 0.7f, 0.9f * m, random, 1.4, 7, 1, -1);
				path(page, u, v, s, 0.65f, 0.9f * m, random, -8, -1, -6, -5, -2, -7, 2, -7, 6, -5, 8, -1, -8, -1);
			}
			case ROOT -> {
				path(page, u, v, s, 0.9f, 0.9f * m, random, -9, 6, -6, 0, -2, -4, 3, -4, 7, 0, 9, 6);
				path(page, u, v, s, 0.6f, 0.85f * m, random, -6.5, 6, -4, 1, -1, -1.4, 2.4, -1.4, 5, 1.4, 6.4, 6);
				path(page, u, v, s, 0.5f, 0.8f * m, random, -2, -4, -4, -7, -7, -8);
			}
			case STAR -> {
				path(page, u, v, s, 0.55f, 0.95f * m, random, 0, -5, 0, 5);
				path(page, u, v, s, 0.55f, 0.95f * m, random, -4, 0, 4, 0);
				path(page, u, v, s, 0.45f, 0.7f * m, random, 7, 5, 7.6, 5.4);
				path(page, u, v, s, 0.45f, 0.7f * m, random, -7, -5, -6.4, -5);
			}
			case FOLD -> {
				path(page, u, v, s, 0.75f, 0.9f * m, random, -8, 5, -3, -5, 1, -6, 3, -3, 1, 2);
				for (int i = 0; i < 3; i++) path(page, u, v, s, 0.5f, 0.75f * m, random, -6 + i * 2, 0.5 - i * 2.8, -8 + i * 2, -1.5 - i * 2.8);
				path(page, u, v, s, 0.5f, 0.7f * m, random, 3, 5, 8, 4);
			}
			case STRATA -> {
				path(page, u, v, s, 0.75f, 0.9f * m, random, -4, -5, 3, -5, 4, -1.6, 6, -1.6, 7, 1.8, 9, 1.8);
				path(page, u, v, s, 0.5f, 0.75f * m, random, -6, -1.4, 3, -1.8);
				path(page, u, v, s, 0.5f, 0.75f * m, random, -8, 2, 6, 1.8);
				path(page, u, v, s, 0.5f, 0.75f * m, random, -9, 5, 8, 5);
			}
			case COLUMNS -> {
				for (int i = 0; i < 3; i++) {
					double left = -6 + i * 4, top = -3 - 5 * random.nextDouble();
					path(page, u, v, s, 0.6f, 0.9f * m, random, left, 6, left, top, left + 3, top + 0.6, left + 3, 6);
				}
			}
			case BONES -> {
				for (int i = 0; i < 3; i++) path(page, u, v, s, 0.65f, 0.9f * m, random, -5 + i * 4, 6, -6 + i * 4, 0, -4 + i * 4, -4, -1 + i * 4, -5);
			}
			case CRYSTAL -> {
				path(page, u, v, s, 0.65f, 0.9f * m, random, -3, 6, -4, -2, -1.6, -8, 1, -2, 0.4, 6);
				path(page, u, v, s, 0.55f, 0.85f * m, random, 1, 2, 5, -3, 5.4, 1, 1.6, 6);
			}
			case SHRUB -> {
				path(page, u, v, s, 0.55f, 0.8f * m, random, -6, 4, -5, 0, -2, 1, -1, -3, 2, 0, 5, -1, 6, 4);
				path(page, u, v, s, 0.5f, 0.6f * m, random, -4, 4, 4, 4);
			}
		}
	}

	/** Whether a cell of the paper gets a city's drawing: some of its middle is city, and explored. */
	private boolean cityIn(long cx, long cz) {
		java.util.Random random = random(cx, cz);
		double u = (cx + 0.3 + 0.4 * random.nextDouble()) * SCRIBBLE, v = (cz + 0.3 + 0.4 * random.nextDouble()) * SCRIBBLE;
		for (int n = 0; n < 9; n++) {
			Patch patch = patchAt(u + (n % 3 - 1) * 7, v + (n / 3 - 1) * 7);
			if (patch != null && patch.city) return mask(u, v) >= 0.3f;
		}
		return false;
	}

	/** Far out, a city is a knot of broken towers, and a town of low roofs a few gables. */
	private void skyline(float[] page, long cx, long cz) {
		java.util.Random random = random(cx, cz);
		double u = (cx + 0.3 + 0.4 * random.nextDouble()) * SCRIBBLE, v = (cz + 0.3 + 0.4 * random.nextDouble()) * SCRIBBLE;
		int found = 0;
		double height = 0;
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				double tu = u + i * 7, tv = v + j * 7;
				Patch patch = patchAt(tu, tv);
				if (patch == null || !patch.city && (nether || patch.built == null)) continue;
				found++;
				height = Math.max(height, patch.city ? 60 : patch.roof - broad.at(tu / scale, tv / scale));
			}
		}
		if (found == 0 || mask(u, v) < 0.3f) return;
		if (nether) {
			// One in three, or a great city would hide the coast it hangs over; but a small one keeps the one it has
			long third = Math.floorMod(cx + cz, 3);
			if (third != 0 && cityIn(cx + (third == 1 ? -1 : 1), cz)) return;
			// Hung from the roof: a broken beam with towers under it
			double hang = 0.8 + 0.3 * random.nextDouble();
			path(page, u, v, hang, 0.75f, 0.95f, random, -9, -6, -3, -6.6, 4, -5.8, 9, -6.4);
			for (int tower = -1; tower <= 1; tower++) {
				double left = tower * 6 - 2.2, low = 1 + random.nextDouble() * 8;
				path(page, u, v, hang, 0.6f, 0.95f, random, left, -6, left, low, left + 2, low - 2, left + 4.4, low + 1.4, left + 4.4, -6);
			}
			return;
		}
		skyline(page, u, v, found, height, random);
	}

	/** Broken towers, or for low roofs a few gables. */
	private void skyline(float[] page, double u, double v, int found, double height, java.util.Random random) {
		if (height < 14) {
			for (int house = 0; house < Math.min(3, 1 + found / 3); house++) {
				double left = (house - 1) * 7 + random.nextDouble() * 2, foot = 5 - (house & 1) * 5 + jit(random), wide = 5 + random.nextDouble() * 1.5, eaves = foot - 3.5;
				path(page, u, v, 1, 0.55f, 0.92f, random, left, foot, left, eaves, left + wide / 2, eaves - 3.2 - random.nextDouble(), left + wide, eaves, left + wide, foot, left, foot);
			}
			return;
		}
		double tall = Math.min(1.5, 0.45 + height / 110);
		for (int tower = -1; tower <= 1; tower++) {
			double left = tower * 6 - 2.5, high = (-4 - random.nextDouble() * 9) * tall;
			path(page, u, v, 1, 0.6f, 0.95f, random, left, 6, left, high, left + 2, high + 2.5, left + 5, high - 1, left + 5, 6);
		}
	}

	/** Marks a player has earned, which show wherever they are. */
	private static boolean known(Sign sign) {
		return sign == Sign.GATE || sign == Sign.TOWER || sign == Sign.CASTLE;
	}

	/** Marks shrink as the map zooms out, to half their size at 128 blocks a pixel. */
	private double shrink() {
		return Math.max(0.5, Math.min(1, 1 + Math.log(scale) / Math.log(2) / 14));
	}

	/** Far out only the landmarks that matter to a traveller stay. */
	private boolean shown(Sign sign) {
		return scale >= SMALL_SIGNS || sign.compareTo(Sign.BATTLEFIELD) >= 0 && scale >= TINY || sign == Sign.STATION || known(sign);
	}

	private boolean near(Mark mark) {
		double u = mark.x * scale - originX, v = mark.z * scale - originZ;
		return u > -2 * MARK_CELL && u < size + 2 * MARK_CELL && v > -2 * MARK_CELL && v < size + 2 * MARK_CELL;
	}

	/** Structures, one to a cell of the paper, the same one whichever square is being painted. */
	private void marks(float[] page, Iterable<Mark> marks) {
		java.util.Map<Long, Mark> chosen = new java.util.HashMap<>();
		double shrink = shrink(), cellSize = MARK_CELL * shrink;
		for (Mark mark : marks) {
			if (!near(mark) || !shown(mark.sign)) continue;
			if (!known(mark.sign) && mask(mark.x * scale, mark.z * scale) < 0.3f) continue;
			long cell = (long) Math.floor(mark.x * scale / cellSize) * 1_000_003L + (long) Math.floor(mark.z * scale / cellSize);
			chosen.merge(cell, mark, (a, b) -> a.sign != b.sign ? (a.sign.compareTo(b.sign) > 0 ? a : b) : (a.x != b.x ? (a.x < b.x ? a : b) : (a.z < b.z ? a : b)));
		}
		java.util.List<Mark> order = new java.util.ArrayList<>(chosen.values());
		order.sort(java.util.Comparator.comparingInt(Mark::z).thenComparingInt(Mark::x)); // squares agree on overlaps
		pen = (float) Math.sqrt(shrink);
		for (Mark mark : order) {
			// Contours and trees are rubbed out along the lines of the mark only, so it reads without a box around it.
			for (int pass = 0; pass < 2; pass++) {
				rubbing = pass == 0;
				sign(page, mark.sign, mark.x * scale, mark.z * scale, SIGN * shrink, random(mark.x, mark.z));
			}
		}
		pen = 1;
	}

	private void sign(float[] page, Sign sign, double u, double v, double size, java.util.Random random) {
		switch (sign) {
			case RUIN -> {
				path(page, u, v, size, 0.95f * BOLD, 1, random, -7, 8, -7, -6, -4, -4, -2, -9, 1, -3, 3, -5, 4, 0, 4, 8, -7, 8);
				path(page, u, v, size, 0.9f * BOLD, 1, random, -3, 8, -3, 3, 0, 3, 0, 8);
				path(page, u, v, size, 0.8f * BOLD, 1, random, 6, 8, 9, 7, 11, 8);
			}
			case HOUSES -> {
				path(page, u, v, size, 0.9f * BOLD, 1, random, -11, 7, -11, 0, -6, -5, -1, 0, -1, 7, -11, 7);
				path(page, u, v, size, 0.9f * BOLD, 1, random, 1, 9, 1, 3, 6, -2, 11, 3, 11, 9, 1, 9);
				path(page, u, v, size, 0.7f * BOLD, 1, random, -7, 7, -7, 3, -5, 3, -5, 7);
			}
			case TENT -> {
				path(page, u, v, size, 0.95f * BOLD, 1, random, -10, 7, 0, -8, 10, 7, -10, 7);
				path(page, u, v, size, 0.7f * BOLD, 1, random, -3, 7, 0, -2, 3, 7);
				path(page, u, v, size, 0.7f * BOLD, 1, random, -2, -11, 0, -8, 2, -11);
			}
			case SHIP -> {
				path(page, u, v, size, 0.95f * BOLD, 1, random, -11, 2, -6, 8, 6, 8, 11, 0, -11, 2);
				path(page, u, v, size, 0.8f * BOLD, 1, random, -1, 2, 1, -11);
				path(page, u, v, size, 0.7f * BOLD, 1, random, 1, -10, 8, -4, 0, -3);
			}
			case TEMPLE -> {
				path(page, u, v, size, 0.95f * BOLD, 1, random, -11, 8, -7, 8, -7, 3, -4, 3, -4, -2, -1, -2, -1, -7, 2, -7, 2, -2, 5, -2, 5, 3, 8, 3, 8, 8, -11, 8);
			}
			case CASTLE -> {
				// A keep on its hill, one corner fallen, between two broken towers of its wall
				path(page, u, v, size, 1.3f * BOLD, 1, random, -4.6, 5, -4.6, -9, -3, -9, -3, -7, -1.2, -7, -1.2, -9.4, 0.6, -9.4, 1, -5.6, 3, -4, 3.4, -0.6, 4.8, 0.6, 4.8, 5);
				path(page, u, v, size, 0.7f * BOLD, 0.9f, random, -1.2, 5, -1.2, 1.4, 0.2, 0, 1.6, 1.4, 1.6, 5);
				path(page, u, v, size, 1.05f * BOLD, 1, random, -12, 6.4, -12, -3.6, -10.4, -2.4, -9.4, -4.6, -8, -4, -8, 6);
				path(page, u, v, size, 1.05f * BOLD, 1, random, 8.4, 6, 8.4, -1, 10, 0.4, 11, -2.4, 12.2, -1.6, 12.2, 6.4);
				path(page, u, v, size, 0.8f * BOLD, 0.95f, random, -8, 1.4, -6.6, 1.2, -6.4, 2.4, -4.8, 2.2);
				path(page, u, v, size, 0.8f * BOLD, 0.95f, random, 4.8, 3.6, 6.4, 2.6, 8.4, 3);
				for (int k = 0; k < 4; k++) path(page, u, v, size, 0.5f * BOLD, 0.65f, random, 2.4 + k * 0.6, -2.4 + k * 1.8, 4 + k * 0.2, -0.2 + k * 1.4);
				for (int k = 0; k < 5; k++) path(page, u, v, size, 0.5f * BOLD, 0.7f, random, -13 + k * 6 + jit(random), 8.4 + jit(random) * 0.4, -14 + k * 6.4, 11.4);
				path(page, u, v, size, 0.8f * BOLD, 0.95f, random, -14.5, 8.2, -7, 6.4, 0, 5.6, 7, 6.4, 14.5, 8.4);
			}
			case FORTRESS -> {
				// Two piers and the covered bridge they carry, broken off at one end
				path(page, u, v, size, 1.1f * BOLD, 1, random, -12, -3, -12, -9, -8, -9, -8, -6, 9, -6, 9, -4, 12, -3.4);
				path(page, u, v, size, 1.0f * BOLD, 1, random, -12, -3, 10.4, -2.4);
				path(page, u, v, size, 1.1f * BOLD, 1, random, -8, -2.8, -7.6, 9);
				path(page, u, v, size, 1.1f * BOLD, 1, random, -4.4, -2.8, -4.8, 9);
				path(page, u, v, size, 1.1f * BOLD, 1, random, 3, -2.6, 3.4, 9);
				path(page, u, v, size, 1.1f * BOLD, 1, random, 6.6, -2.6, 6.2, 9);
			}
			case BASTION -> {
				// A squat stepped block with a gap in its wall
				path(page, u, v, size, 1.2f * BOLD, 1, random, -11, 8, -11, -2, -7, -2, -7, -8, -1, -8, -1, -5, 3, -5);
				path(page, u, v, size, 1.2f * BOLD, 1, random, 6, -1, 11, -1, 11, 8, 4, 8);
				path(page, u, v, size, 1.0f * BOLD, 1, random, -11, 8, -1, 8, -1, 3, 2, 3);
				path(page, u, v, size, 0.6f * BOLD, 0.8f, random, -8, 2, -5, 2);
			}
			case VILLAGE -> {
				// Two roofs, one down to its rafters, inside a ring wall with a gap
				path(page, u, v, size, 0.85f * BOLD, 1, random, -7.6, 4, -7.6, -1.6, -4, -5.4, -0.4, -1.6, -0.4, 4, -7.6, 4);
				path(page, u, v, size, 0.85f * BOLD, 1, random, 1.4, 4.6, 1.4, 0, 3.4, -2.4);
				path(page, u, v, size, 0.85f * BOLD, 1, random, 8, 4.6, 8, 0.6, 4.6, -4);
				path(page, u, v, size, 0.55f * BOLD, 0.85f, random, 3.4, 0.4, 5.4, -3);
				path(page, u, v, size, 0.55f * BOLD, 0.85f, random, 5.4, 1, 6.6, -1.6);
				path(page, u, v, size, 0.75f * BOLD, 0.9f, random, -11, 0, -8.8, -5, -4.6, -8, 0.6, -8.8);
				path(page, u, v, size, 0.75f * BOLD, 0.9f, random, 4, -8.2, 8.4, -6, 11.4, -1.6, 11.8, 3);
				path(page, u, v, size, 1.05f * BOLD, 1, random, -11.4, 3, -9.8, 7.4, -5.8, 9.8, -2, 10.4, -2, 7.4);
				path(page, u, v, size, 1.05f * BOLD, 1, random, 2.4, 7.4, 2.4, 10.4, 7, 9.4, 11, 6);
			}
			case HALL -> {
				// A long hall with its roof gone: gable at one end, pillars down the side
				path(page, u, v, size, 1.1f * BOLD, 1, random, -11, 7, -11, -2.6, -7, -9.4, -3, -2.6, -3, 7);
				path(page, u, v, size, 0.6f * BOLD, 0.9f, random, -8.6, 7, -8.6, 2.4, -7, 0.4, -5.4, 2.4, -5.4, 7);
				for (int k = 0; k < 4; k++) {
					double left = 0.4 + k * 3.6, top = -1.6 - random.nextDouble() * 3.4 + (k == 2 ? 4 : 0);
					path(page, u, v, size, 1.15f * BOLD, 1, random, left, 6.4 - k * 0.5, left, top);
				}
				path(page, u, v, size, 0.7f * BOLD, 0.9f, random, -7, -9.4, -2.6, -9.8, -0.6, -8.8);
				path(page, u, v, size, 0.75f * BOLD, 0.95f, random, -12.4, 7.2, -3, 7.2, 13, 4.6);
			}
			case BATTLEFIELD -> {
				// A blade and a broken spear left standing, a torn banner, graves
				path(page, u, v, size, 1.05f * BOLD, 1, random, -1.6, 7.4, -5.6, -4.4);
				path(page, u, v, size, 1.35f * BOLD, 1, random, -5.8, -5.2, -6.9, -8.4);
				path(page, u, v, size, 0.95f * BOLD, 1, random, -8.2, -3.2, -3, -5.2);
				path(page, u, v, size, 0.85f * BOLD, 1, random, 2, 7, 4.2, -10.4);
				path(page, u, v, size, 0.75f * BOLD, 0.95f, random, 4.2, -10.4, 10.4, -8.6, 8.4, -6.8, 10, -4.4, 6.4, -5, 3.6, -4);
				path(page, u, v, size, 0.85f * BOLD, 1, random, 8.4, 7, 9.6, 1.6, 8.8, 0.4);
				path(page, u, v, size, 0.7f * BOLD, 0.9f, random, -12.4, 7.6, -10.6, 5.2, -8.4, 7.4);
				path(page, u, v, size, 0.7f * BOLD, 0.9f, random, -12.6, 8, -4, 7.2, 4, 7.8, 12.6, 7);
			}
			case GATE -> {
				// The sanctuary as it stands (GateHall): the ring wall, hearths inside, and round them the vault's ribs, each snapped at its own height.
				if (rubbing) { // and the land seen between the ribs, which would read as one more of them
					stroke(page, u - 6 * size, v + 4 * size, u - 2 * size, v - 10 * size, (float) (4.6 * size), RUBBER, 0.8f);
					stroke(page, u + 6 * size, v + 5 * size, u + 3 * size, v - 6 * size, (float) (4.6 * size), RUBBER, 0.8f);
				}
				// the ring wall: far side, near side with worn top
				path(page, u, v, size, 0.5f * BOLD, 0.7f, random, -10, 5.6, -5, 4.2, 0, 3.8, 5, 4.2, 10, 5.6);
				path(page, u, v, size, 0.7f * BOLD, 0.95f, random, -11.6, 6.4, -9.4, 6, -9, 7.4, -6.6, 7.8, -6.2, 6.8, -4, 7.2, -3.6, 8.4);
				path(page, u, v, size, 0.7f * BOLD, 0.95f, random, 4, 8.2, 5, 7, 7, 7.6, 8.4, 6.2, 11.6, 6.4);
				path(page, u, v, size, 0.75f * BOLD, 0.95f, random, -12, 9.4, -7, 11, -2, 11.6, 3, 11.5, 8, 10.8, 12, 9.4);
				for (int k = 0; k < 5; k++) path(page, u, v, size, 0.45f * BOLD, 0.6f, random, 5.2 + k * 1.2, 10.6 - k * 0.2, 6 + k * 1.2, 8.4 - k * 0.2);
				path(page, u, v, size, 1.4f * BOLD, 1, random, -12, 9.4, -12.4, 1, -11, -7, -7.4, -13.6);
				path(page, u, v, size, 0.8f * BOLD, 0.85f, random, -5.4, 4, -5.8, -1, -5.2, -4.6);
				path(page, u, v, size, 1.5f * BOLD, 1, random, -1.8, 11.6, -1.8, 5.4);
				path(page, u, v, size, 0.8f * BOLD, 0.85f, random, 4.6, 4, 5, -4, 4, -9.6, 2.2, -12.4);
				path(page, u, v, size, 1.4f * BOLD, 1, random, 12, 9.4, 12.6, 2, 11.8, -4, 10, -8.4);
				path(page, u, v, size, 0.5f * BOLD, 0.8f, random, 5, -2, 12, -2.6);
				for (int k = 0; k < 3; k++) {
					double fu = -4.5 + k * 3.6 + random.nextDouble() * 1.4, fv = 8.6 + jit(random);
					path(page, EMBER, u, v, size, 0.85f * BOLD, 1, random, fu, fv, fu + 0.3, fv - 1.6);
				}
			}
			case TOWER -> {
				path(page, BEAM, u, v, size, 0.75f * BOLD, 0.95f, random, 0, -9, 0.2, -13);
				path(page, BEAM, u, v, size, 0.7f * BOLD, 0.8f, random, 0, -14.8, 0.1, -18);
				path(page, BEAM, u, v, size, 0.6f * BOLD, 0.6f, random, 0, -19.6, 0, -21.5);
				path(page, u, v, size, 0.95f * BOLD, 1, random, -5.6, 10, -3.4, 1, -2.2, -7);
				path(page, u, v, size, 1.05f * BOLD, 1, random, 5.6, 10, 3.4, 1, 2.2, -7);
				path(page, u, v, size, 0.6f * BOLD, 0.85f, random, -5, 8, 4, 4, -3.4, 0.5, 2.8, -2.6, -2.4, -5.4);
				path(page, u, v, size, 0.9f * BOLD, 1, random, -2.2, -7, -5.6, -9.4, -6.2, -13, -4.8, -15.5);
				path(page, u, v, size, 0.9f * BOLD, 1, random, 2.2, -7, 5.6, -9.4, 6.2, -13, 4.8, -15.5);
				path(page, u, v, size, 0.8f * BOLD, 1, random, -3.4, -7, 3.4, -7.2);
				for (int i = 0; i < 4; i++) path(page, u, v, size, 0.5f * BOLD, 0.6f, random, 2.2 + i * 0.5, -3 + i * 3.2, 4.2 + i * 0.6, 0.4 + i * 3);
				path(page, u, v, size, 0.85f * BOLD, 0.95f, random, -10.5, 10.3, 11, 10);
			}
			case STATION -> {
				double lastU = 8, lastV = 0;
				for (int i = 1; i <= 16; i++) {
					double nu = Math.cos(i * Math.PI / 8) * 8, nv = Math.sin(i * Math.PI / 8) * 8;
					path(page, u, v, size, 1.0f * BOLD, 1, random, lastU, lastV, nu, nv);
					lastU = nu;
					lastV = nv;
				}
				path(page, u, v, size, 0.9f * BOLD, 1, random, 0, -13, 0, 13);
				path(page, u, v, size, 0.9f * BOLD, 1, random, -13, 0, 13, 0);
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
				if (a > 0 && color == RUBBER) {
					int p = (y * size + x) * LAYERS;
					for (int channel = 0; channel < LAYERS; channel++) page[p + channel] *= 1 - a;
					continue;
				}
				if (a > 0) a *= (float) (0.85 + 0.3 * noise(originX + x, originZ + y, 1.6, 7));
				ink(page, y * size + x, color, a);
			}
		}
	}
}
