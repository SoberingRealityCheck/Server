package dev.elysium.map;

/**
 * Turns scroll events into zoom steps. A mouse wheel sends one event of 1 per notch, but a trackpad or a smooth mouse
 * sends dozens of small ones per swipe, and keeps sending them as it coasts.
 */
public final class ScrollSteps {
	/** Scroll distance for one step, and the shortest time between two steps. */
	private static final double DISTANCE = 1.0;
	private static final long PAUSE = 300, FORGET = 400;
	private double total;
	private long lastEvent, lastStep;

	/** 1 to zoom in, -1 to zoom out, 0 to wait. */
	public int step(double scroll, long now) {
		if (now - lastEvent > FORGET || scroll * total < 0) total = 0;
		lastEvent = now;
		if (now - lastStep < PAUSE) return 0;
		total += scroll;
		if (Math.abs(total) < DISTANCE) return 0;
		int direction = total > 0 ? 1 : -1;
		total = 0;
		lastStep = now;
		return direction;
	}
}
