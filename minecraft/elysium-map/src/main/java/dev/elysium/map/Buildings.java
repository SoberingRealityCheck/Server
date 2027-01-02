package dev.elysium.map;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How much of the ground is built on, for the map zoomed out: counted per chunk, and summed over squares twice as wide and so
 * on up to {@link #WIDEST}. Only chunks with buildings take up room. Written by one thread, read by any.
 */
public final class Buildings {
	/** Blocks across the widest squares, and how many widths there are, each twice the last, from 16. */
	public static final int WIDEST = 32768;
	private static final int LEVELS = 12;
	/** Columns inside buildings, those of them that somebody raised here, and how high the tallest stands over the ground. */
	public record Share(int columns, int made, int tall) {
	}

	private static final Share NOTHING = new Share(0, 0, 0);
	private final List<Map<Long, Share>> levels = new ArrayList<>();
	/** For land nobody builds on. */
	static final Buildings NONE = new Buildings();

	public Buildings() {
		for (int i = 0; i < LEVELS; i++) levels.add(new ConcurrentHashMap<>());
	}

	private static long key(int x, int z) {
		return (long) x << 32 | z & 0xFFFFFFFFL;
	}

	public boolean isEmpty() {
		return levels.getLast().isEmpty();
	}

	/** What a chunk holds now. */
	public void put(int chunkX, int chunkZ, int columns, int made, int tall) {
		Map<Long, Share> chunks = levels.getFirst();
		Share now = new Share(columns, made, Math.max(0, tall));
		Share old = columns == 0 ? chunks.remove(key(chunkX, chunkZ)) : chunks.put(key(chunkX, chunkZ), now);
		if (columns == 0 ? old == null : now.equals(old)) return;
		for (int level = 1; level < LEVELS; level++) {
			int x = chunkX >> level, z = chunkZ >> level, sum = 0, raised = 0, high = 0;
			for (int n = 0; n < 4; n++) {
				Share part = levels.get(level - 1).get(key(2 * x + (n & 1), 2 * z + (n >> 1)));
				if (part == null) continue;
				sum += part.columns;
				raised += part.made;
				high = Math.max(high, part.tall);
			}
			if (sum == 0) levels.get(level).remove(key(x, z));
			else levels.get(level).put(key(x, z), new Share(sum, raised, high));
		}
	}

	/** The square of this many blocks, a power of two from 16 to {@link #WIDEST}, that holds a block. */
	public Share at(long x, long z, int width) {
		int shift = Integer.numberOfTrailingZeros(width);
		Share share = levels.get(shift - 4).get(key((int) (x >> shift), (int) (z >> shift)));
		return share == null ? NOTHING : share;
	}
}
