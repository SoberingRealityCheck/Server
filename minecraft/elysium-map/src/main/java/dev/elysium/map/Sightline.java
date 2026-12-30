package dev.elysium.map;

import java.util.BitSet;
import java.util.function.IntBinaryOperator;

/**
 * What can be seen from a point over a grid of cells: climbing a hill puts the country beyond it on the map. Drawn
 * generously, because a map with every dip left blank is no use. No Minecraft types.
 */
final class Sightline {
	/** Height unknown. */
	static final int UNKNOWN = Integer.MIN_VALUE;
	/**
	 * Blocks added to the eye, as nobody sketches lying down and a cell's height is an average over 128 blocks, and to
	 * what is looked at, whose tops stand over its average.
	 */
	private static final int STAND = 18, TOPS = 30;

	private Sightline() {
	}

	/**
	 * @param height of the cell (x, z), or {@link #UNKNOWN}
	 * @param eyeX   the eye's cell, @param eyeY its height in blocks
	 * @param radius in cells; everything within {@code near} cells counts as seen
	 * @return cells seen, as (dz + radius) * (2 * radius + 1) + dx + radius
	 */
	static BitSet from(IntBinaryOperator height, int eyeX, int eyeZ, double eyeY, int radius, int near, int cell) {
		int side = 2 * radius + 1;
		BitSet seen = new BitSet(side * side);
		double eye = eyeY + STAND;
		int rays = Math.max(8, (int) Math.ceil(2 * Math.PI * radius * 1.3));
		for (int ray = 0; ray < rays; ray++) {
			double angle = 2 * Math.PI * ray / rays, dx = Math.cos(angle), dz = Math.sin(angle), horizon = Double.NEGATIVE_INFINITY;
			for (int step = 1; step <= radius; step++) {
				int x = (int) Math.round(dx * step), z = (int) Math.round(dz * step);
				int ground = height.applyAsInt(eyeX + x, eyeZ + z);
				if (ground == UNKNOWN) continue;
				double far = step * (double) cell;
				if ((ground + TOPS - eye) / far >= horizon) seen.set((z + radius) * side + x + radius);
				horizon = Math.max(horizon, (ground - eye) / far);
			}
		}
		for (int pass = 0; pass < 2; pass++) tidy(seen, side);
		for (int z = -near; z <= near; z++) {
			for (int x = -near; x <= near; x++) if (x * x + z * z <= near * near) seen.set((z + radius) * side + x + radius);
		}
		return seen;
	}

	/** Fills pinholes and drops specks, so the edge of the known is a coastline and not noise. */
	private static void tidy(BitSet seen, int side) {
		BitSet before = (BitSet) seen.clone();
		for (int z = 1; z < side - 1; z++) {
			for (int x = 1; x < side - 1; x++) {
				int at = z * side + x, around = 0;
				for (int n = 0; n < 9; n++) if (n != 4 && before.get(at + (n / 3 - 1) * side + n % 3 - 1)) around++;
				if (around >= 4) seen.set(at);
				else if (around < 2) seen.clear(at);
			}
		}
	}
}
