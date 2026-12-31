package dev.elysium.map;

import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.LayerSummary;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * A client's Nether, where it mirrors the overworld, as {@link SketchPainter} reads it: {@link NetherSurvey}'s records, and
 * their averages over wider and wider squares, so that coasts and rivers hold their shape however far the map is zoomed out.
 */
final class NetherPage implements SketchPainter.Far {
	/** Halvings kept: the widest square is 4096 blocks. */
	private static final int LEVELS = 9;
	private static final short[] FLAT = new short[16];

	/** Columns known in a square, and how many of them are ground, or under the frozen line. */
	private record Sum(int known, int ground, int line) {
		Sum plus(Sum other, int sign) {
			return new Sum(known + sign * other.known, ground + sign * other.ground, line + sign * other.line);
		}
	}

	private static final Sum NONE = new Sum(0, 0, 0);

	/** What a chunk's record comes to. */
	record Read(SketchPainter.Patch patch, @Nullable Identifier biome) {
	}

	@SuppressWarnings("unchecked")
	private final Map<Long, Sum>[] sums = new Map[LEVELS];

	NetherPage() {
		for (int i = 0; i < LEVELS; i++) sums[i] = new ConcurrentHashMap<>();
	}

	/** Takes in a chunk, or returns null if its record was not made by {@link NetherSurvey}. */
	@Nullable Read add(WorldSummary summary, ChunkPos pos) {
		ChunkSummary recorded = summary.terrain() == null ? null : summary.terrain().get(pos);
		LayerSummary.Raw floor = recorded == null ? null : recorded.toSingleLayer(null, null, 999);
		if (floor == null) return null;
		boolean guess = Integer.valueOf(ChunkSummary.SURVEYED).equals(recorded.getAirCount());
		var blocks = summary.terrain().getBlockPalette(pos);
		var biomes = summary.terrain().getBiomePalette(pos);
		Registry<Biome> registry = biomes.registry();
		long[] ground = new long[4], line = new long[4], risen = new long[4];
		int known = 0, grounds = 0, rises = 0, lines = 0, best = 0;
		Map<Identifier, Integer> counts = new HashMap<>();
		Identifier biome = null;
		boolean city = false;
		for (int i = 0; i < 256; i++) { // x * 16 + z
			if (!floor.exists().get(i)) continue;
			Block block = blocks.byId(floor.blocks()[i]);
			if (block != NetherSurvey.GROUND && block != NetherSurvey.LAVA && block != NetherSurvey.RISEN) return null;
			known++;
			int bit = (i & 15) * 16 + (i >> 4); // z * 16 + x
			if (block == NetherSurvey.GROUND) {
				ground[bit >> 6] |= 1L << (bit & 63);
				grounds++;
			} else if (block == NetherSurvey.RISEN) {
				risen[bit >> 6] |= 1L << (bit & 63);
				rises++;
			}
			Identifier here = registry.getKey(biomes.byId(floor.biomes()[i]));
			if (NetherSurvey.isLine(here)) {
				line[bit >> 6] |= 1L << (bit & 63);
				lines++;
			}
			if (NetherSurvey.isCity(here)) {
				city = true;
				if (guess) continue; // Nobody has been there, so nothing may name it
			}
			int count = counts.merge(here, 1, Integer::sum);
			if (count > best) {
				best = count;
				biome = here;
			}
		}
		count(pos.x(), pos.z(), known, grounds, lines);
		return new Read(new SketchPainter.Patch(FLAT, grounds == 0 ? null : ground, -1, MapArt.nether(biome), city && !guess, rises == 0 ? null : risen, 0, lines == 0 ? null : line), biome);
	}

	/** Enters a chunk into the averages, in place of what it had before. */
	void count(int x, int z, int known, int ground, int line) {
		Sum sum = new Sum(known, ground, line), old = sums[0].put(ChunkPos.pack(x, z), sum);
		for (int level = 1; level < LEVELS; level++) {
			sums[level].merge(ChunkPos.pack(x >> level, z >> level), old == null ? sum : sum.plus(old, -1), (a, b) -> a.plus(b, 1));
		}
	}

	@Override
	public boolean isEmpty() {
		return sums[0].isEmpty();
	}

	private static int level(double spacing) {
		int level = 0;
		while (level < LEVELS - 1 && 16 << level + 1 <= spacing * 1.01) level++;
		return level;
	}

	private interface Share {
		int of(Sum sum);
	}

	/** Between the middles of squares, of what is known. NaN if none of the four is. */
	private float smooth(Share what, double spacing, double x, double z) {
		int level = level(spacing);
		double cell = 16 << level, u = x / cell - 0.5, v = z / cell - 0.5;
		int i = (int) Math.floor(u), j = (int) Math.floor(v);
		u -= i;
		v -= j;
		double sum = 0, weight = 0;
		for (int n = 0; n < 4; n++) {
			Sum square = sums[level].getOrDefault(ChunkPos.pack(i + (n & 1), j + (n >> 1)), NONE);
			if (square.known == 0) continue;
			double share = ((n & 1) == 0 ? 1 - u : u) * ((n >> 1) == 0 ? 1 - v : v) + 1e-6;
			sum += share * what.of(square) / square.known;
			weight += share;
		}
		return weight == 0 ? Float.NaN : (float) (sum / weight);
	}

	@Override
	public float height(double x, double z, double spacing) {
		return 0;
	}

	/** The share of ground, which this painter's water stands for. Far out a river is a small part of a square, and is helped to last. */
	@Override
	public float water(double x, double z, double spacing) {
		float share = smooth(Sum::ground, spacing, x, z);
		return Float.isNaN(share) ? 0 : share * (float) Math.clamp(3.2 - Math.log(spacing / 16) / Math.log(2) * 0.55, 1, 2.5);
	}

	/** How surely the frozen line crosses a square, whatever the square's size: the line is about 12 blocks wide. */
	@Override
	public float line(double x, double z, double spacing) {
		float share = smooth(Sum::line, spacing, x, z);
		return Float.isNaN(share) ? 0 : (float) Math.min(1, share * spacing / 12);
	}

	@Override
	public float seen(double x, double z) {
		return sums[0].containsKey(ChunkPos.pack((int) Math.floor(x / 16), (int) Math.floor(z / 16))) ? 1 : 0;
	}

	@Override
	public SketchPainter.@Nullable Growth growth(double x, double z) {
		return null;
	}
}
