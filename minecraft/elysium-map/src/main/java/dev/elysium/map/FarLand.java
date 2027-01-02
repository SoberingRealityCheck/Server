package dev.elysium.map;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * The distant land a client has been sent, as {@link SketchPainter} reads it: smooth between cells, and averaged over
 * wider ones as the map zooms out. Filled on the client's thread, read on the painter's.
 */
public final class FarLand implements SketchPainter.Far {
	/** Halvings of a square's 32 cells kept: the widest cell is 2048 blocks. */
	private static final int LEVELS = 5;

	/** Counted from the chunks themselves, as they come in. */
	private final Buildings buildings = new Buildings();

	@Override public Buildings buildings() {
		return buildings;
	}

	private static final class Square {
		final Vista vista;
		final String[] names;
		final SketchPainter.Growth[] growth;
		final float[][] height = new float[LEVELS][];
		volatile float[][] water;

		Square(Vista vista) {
			this.vista = vista;
			names = new String[vista.names.length];
			growth = new SketchPainter.Growth[vista.names.length];
			for (int i = 0; i < names.length; i++) {
				Identifier biome = vista.names[i].isEmpty() ? null : Identifier.tryParse(vista.names[i]);
				names[i] = biome == null ? "" : PlaceNames.nameOf(biome);
				Identifier look = biome == null ? null : BiomeLooks.lookOf(biome);
				growth[i] = MapArt.growth(look != null ? look : biome != null ? biome : Identifier.withDefaultNamespace("plains"), biome);
			}
			height[0] = new float[Vista.CELLS];
			for (int i = 0; i < Vista.CELLS; i++) height[0][i] = vista.height[i];
			for (int level = 1; level < LEVELS; level++) height[level] = half(height[level - 1], Vista.SIDE >> level);
			setWater(new float[Vista.CELLS]);
		}

		void setWater(float[] cells) {
			float[][] water = new float[LEVELS][];
			water[0] = cells;
			for (int level = 1; level < LEVELS; level++) {
				water[level] = half(water[level - 1], Vista.SIDE >> level);
				// A river fills less of a wider cell, and should still be drawn.
				for (int i = 0; i < water[level].length; i++) water[level][i] = Math.min(1, water[level][i] * 1.7f);
			}
			this.water = water;
		}

		private static float[] half(float[] fine, int side) {
			float[] out = new float[side * side];
			for (int i = 0; i < out.length; i++) {
				int at = i / side * 2 * side * 2 + i % side * 2;
				out[i] = (fine[at] + fine[at + 1] + fine[at + 2 * side] + fine[at + 2 * side + 1]) / 4;
			}
			return out;
		}
	}

	private final Map<Long, Square> squares = new ConcurrentHashMap<>();

	void put(Vista vista) {
		squares.put(vista.key(), new Square(vista));
		for (int x = vista.x - 1; x <= vista.x + 1; x++) for (int z = vista.z - 1; z <= vista.z + 1; z++) rivers(squares.get(Vista.key(x, z)));
	}

	/** Cells a river may be lost for, between two that show it. */
	private static final int GAP = 3;

	private int wet(long x, long z) {
		Square square = squares.get(Vista.key((int) Math.floorDiv(x, Vista.SIDE), (int) Math.floorDiv(z, Vista.SIDE)));
		return square == null ? 0 : square.vista.water[Math.floorMod(z, Vista.SIDE) * Vista.SIDE + Math.floorMod(x, Vista.SIDE)];
	}

	private int ground(long x, long z) {
		Square square = squares.get(Vista.key((int) Math.floorDiv(x, Vista.SIDE), (int) Math.floorDiv(z, Vista.SIDE)));
		return square == null ? Integer.MAX_VALUE : square.vista.height[Math.floorMod(z, Vista.SIDE) * Vista.SIDE + Math.floorMod(x, Vista.SIDE)];
	}

	/**
	 * The water of a square. Four samples to a cell miss a narrow river here and there, so wet cells a few apart are
	 * joined along the lowest ground between them. Lone ones are dropped: at this distance a pond is a speck.
	 */
	private void rivers(@Nullable Square square) {
		if (square == null) return;
		int side = Vista.SIDE;
		long x0 = (long) square.vista.x * side, z0 = (long) square.vista.z * side;
		float[] out = new float[Vista.CELLS];
		for (int z = -GAP; z < side + GAP; z++) {
			for (int x = -GAP; x < side + GAP; x++) {
				int wet = wet(x0 + x, z0 + z);
				if (wet == 0) continue;
				boolean lone = true;
				for (int dz = -GAP; dz <= GAP; dz++) {
					for (int dx = -GAP; dx <= GAP; dx++) {
						if (dx == 0 && dz == 0 || wet(x0 + x + dx, z0 + z + dz) == 0) continue;
						lone = false;
						if (dz > 0 || dz == 0 && dx > 0) join(out, x0, z0, x0 + x, z0 + z, x0 + x + dx, z0 + z + dz);
					}
				}
				if (x >= 0 && z >= 0 && x < side && z < side) out[z * side + x] = wet == Vista.FULL ? 1 : lone ? 0 : Math.max(0.6f, wet / (float) Vista.FULL);
			}
		}
		square.setWater(out);
	}

	private void join(float[] out, long x0, long z0, long x, long z, long toX, long toZ) {
		int apart = (int) Math.max(Math.abs(toX - x), Math.abs(toZ - z));
		if (apart < 2 || Math.abs(ground(x, z) - ground(toX, toZ)) > 25 * apart) return;
		long[] path = new long[2 * (apart - 1)];
		for (int left = apart, n = 0; left > 1; left--, n++) {
			long bestX = 0, bestZ = 0;
			int lowest = Integer.MAX_VALUE;
			for (int dz = -1; dz <= 1; dz++) {
				for (int dx = -1; dx <= 1; dx++) {
					if (Math.max(Math.abs(toX - x - dx), Math.abs(toZ - z - dz)) >= left) continue;
					if (wet(x + dx, z + dz) > 0) return; // joined already, by way of this one
					int y = ground(x + dx, z + dz);
					if (y >= lowest) continue;
					lowest = y;
					bestX = x + dx;
					bestZ = z + dz;
				}
			}
			if (lowest == Integer.MAX_VALUE) return;
			path[2 * n] = x = bestX;
			path[2 * n + 1] = z = bestZ;
		}
		for (int n = 0; n < path.length; n += 2) {
			long cx = path[n] - x0, cz = path[n + 1] - z0;
			if (cx >= 0 && cz >= 0 && cx < Vista.SIDE && cz < Vista.SIDE) out[(int) (cz * Vista.SIDE + cx)] = Math.max(out[(int) (cz * Vista.SIDE + cx)], 0.6f);
		}
	}

	Map<String, long[]> places(long key) {
		Square square = squares.get(key);
		return square.vista.places(square.names);
	}

	private @Nullable Square square(double x, double z) {
		return squares.get(Vista.key((int) Math.floor(x / Vista.WIDTH), (int) Math.floor(z / Vista.WIDTH)));
	}

	private static int cell(double x, double z) {
		return Math.floorMod((int) Math.floor(z / Vista.CELL), Vista.SIDE) * Vista.SIDE + Math.floorMod((int) Math.floor(x / Vista.CELL), Vista.SIDE);
	}

	/** What the land at a block is called, or "" where it has not been seen. */
	String nameAt(double x, double z) {
		Square square = square(x, z);
		int cell = cell(x, z);
		return square == null || !square.vista.seen.get(cell) ? "" : square.names[square.vista.biome[cell] & 255];
	}

	@Override
	public boolean isEmpty() {
		return squares.isEmpty();
	}

	@Override
	public SketchPainter.@Nullable Growth growth(double x, double z) {
		Square square = square(x, z);
		int cell = cell(x, z);
		return square == null || !square.vista.seen.get(cell) ? null : square.growth[square.vista.biome[cell] & 255];
	}

	private static final int HEIGHT = 0, WATER = 1, SEEN = 2;

	@Override
	public float height(double x, double z, double spacing) {
		return smooth(HEIGHT, level(spacing), x, z);
	}

	@Override
	public float water(double x, double z, double spacing) {
		float share = smooth(WATER, level(spacing), x, z);
		return Float.isNaN(share) ? 0 : share;
	}

	@Override
	public float seen(double x, double z) {
		float share = smooth(SEEN, 0, x, z);
		return Float.isNaN(share) ? 0 : share;
	}

	private static int level(double spacing) {
		int level = 0;
		while (level < LEVELS - 1 && Vista.CELL << level + 1 <= spacing * 1.01) level++;
		return level;
	}

	/** Between the middles of cells. NaN if none of the four is known. */
	private float smooth(int what, int level, double x, double z) {
		double cell = Vista.CELL << level, u = x / cell - 0.5, v = z / cell - 0.5;
		long i = (long) Math.floor(u), j = (long) Math.floor(v);
		u -= i;
		v -= j;
		float sum = 0, weight = 0;
		int side = Vista.SIDE >> level;
		Square square = null;
		long lastX = Long.MIN_VALUE, lastZ = 0;
		for (int n = 0; n < 4; n++) {
			long cx = i + (n & 1), cz = j + (n >> 1), sx = Math.floorDiv(cx, side), sz = Math.floorDiv(cz, side);
			if (sx != lastX || sz != lastZ) square = squares.get(Vista.key((int) sx, (int) sz));
			lastX = sx;
			lastZ = sz;
			float share = (float) (((n & 1) == 0 ? 1 - u : u) * ((n >> 1) == 0 ? 1 - v : v)) + 1e-6f;
			if (square == null) {
				if (what == SEEN) weight += share;
				continue;
			}
			int at = Math.floorMod(cz, side) * side + Math.floorMod(cx, side);
			sum += share * (what == HEIGHT ? square.height[level][at] : what == WATER ? square.water[level][at] : square.vista.seen.get(at) ? 1 : 0);
			weight += share;
		}
		return weight == 0 ? Float.NaN : sum / weight;
	}
}
