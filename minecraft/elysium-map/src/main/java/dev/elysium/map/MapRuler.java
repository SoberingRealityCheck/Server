package dev.elysium.map;

import folk.sisby.antique_atlas.gui.AtlasRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

/** A line pulled across the map from one place to another, with the distance between them and a tick at every round part of it. */
public final class MapRuler {
	private static final int INK = 0xFF6B1A10, PAPER = 0xF2EBD4A4, EDGE = 0xFF7A4E26;
	/** Least space between ticks, in screen pixels at a GUI scale of 1. */
	private static final double TICK_SPACE = 5;

	private double fromX, fromZ, toX, toZ;
	private boolean drawn, pulling;

	public void start(double x, double z) {
		fromX = toX = x;
		fromZ = toZ = z;
		drawn = pulling = true;
	}

	public void pull(double x, double z) {
		toX = x;
		toZ = z;
	}

	public void release() {
		pulling = false;
		if (fromX == toX && fromZ == toZ) drawn = false;
	}

	public void clear() {
		drawn = pulling = false;
	}

	public boolean isPulling() {
		return pulling;
	}

	public double distance() {
		return Math.hypot(toX - fromX, toZ - fromZ);
	}

	/** Metres where a block is one, in the overworld at its true size; blocks elsewhere. */
	public static Component label(double blocks, boolean metres) {
		if (!metres) return Component.translatable("gui.elysium_map.blocks", "%,d".formatted(Math.round(blocks)));
		if (blocks < 999.5) return Component.translatable("gui.elysium_map.metres", Math.round(blocks));
		double km = blocks / 1000;
		return Component.translatable("gui.elysium_map.kilometres", (km < 9.995 ? "%.2f" : km < 99.95 ? "%.1f" : "%,.0f").formatted(km));
	}

	/** Blocks between ticks: 1, 2 or 5 times a power of ten, with room for each on the screen. */
	static double tickStep(double pixelsPerBlock) {
		double least = TICK_SPACE / pixelsPerBlock, ten = Math.pow(10, Math.floor(Math.log10(least)));
		for (int times : new int[]{1, 2, 5}) if (ten * times >= least) return ten * times;
		return ten * 10;
	}

	public void render(AtlasRenderer map, GuiGraphicsExtractor context, Font font) {
		if (!drawn) return;
		double x0 = map.worldXToScreenX(fromX), y0 = map.worldZToScreenY(fromZ), x1 = map.worldXToScreenX(toX), y1 = map.worldZToScreenY(toZ);
		double length = Math.hypot(x1 - x0, y1 - y0);
		if (length < 0.5) return;
		double ux = (x1 - x0) / length, uy = (y1 - y0) / length;
		// The part of the line that is on the page
		double left = map.bookX() + AtlasRenderer.MAP_BORDER_WIDTH, top = map.bookY() + AtlasRenderer.MAP_BORDER_HEIGHT;
		double[] on = {0, length};
		if (!clip(on, x0, ux, left, left + map.mapWidth()) | !clip(on, y0, uy, top, top + map.mapHeight())) return;

		int scale = Minecraft.getInstance().getWindow().getGuiScale();
		context.pose().pushMatrix();
		context.pose().translate((float) (x0 + ux * on[0]), (float) (y0 + uy * on[0]));
		context.pose().rotate((float) Math.atan2(uy, ux));
		context.pose().scale(1f / scale, 1f / scale); // in screen pixels from here on
		int thick = Math.max(1, Math.round(scale * 0.8f)), half = thick / 2, end = (int) Math.round((on[1] - on[0]) * scale);
		context.fill(0, -half, end, thick - half, INK);
		double step = tickStep(map.getPixelsPerBlock()) * map.getPixelsPerBlock();
		for (long n = Math.max(1, (long) Math.ceil(on[0] / step)); n * step < Math.min(on[1], length - 1); n++) {
			int at = (int) Math.round((n * step - on[0]) * scale), tall = scale * (n % 10 == 0 ? 3 : n % 5 == 0 ? 2 : 1);
			context.fill(at, -half - tall, at + thick, -half, INK);
		}
		for (int n = 0; n < 2; n++) {
			if (n == 0 ? on[0] > 0 : on[1] < length) continue;
			int at = n == 0 ? 0 : end - thick;
			context.fill(at, -4 * scale, at + thick, 4 * scale, INK);
		}
		context.pose().popMatrix();

		boolean metres = CubicWorld.is(Level.OVERWORLD) && map.dim() == Level.OVERWORLD;
		Component text = label(distance(), metres);
		// Beside the middle of what shows, on the side away from the ticks
		double middle = (on[0] + on[1]) / 2, off = 9 + Math.abs(uy) * font.width(text) / 2;
		int width = font.width(text), x = (int) Math.round(x0 + ux * middle - uy * off - width / 2.0), y = (int) Math.round(y0 + uy * middle + ux * off - 4);
		x = (int) Math.max(left + 4, Math.min(left + map.mapWidth() - width - 4, x));
		y = (int) Math.max(top + 4, Math.min(top + map.mapHeight() - 12, y));
		context.fill(x - 3, y - 2, x + width + 2, y + 10, EDGE);
		context.fill(x - 2, y - 1, x + width + 1, y + 9, PAPER);
		context.text(font, text, x, y, INK, false);
	}

	/** Shortens the stretch of a line, as distances along it, to where one of its coordinates lies between two bounds. False if nothing is left. */
	private static boolean clip(double[] on, double start, double slope, double low, double high) {
		if (Math.abs(slope) < 1e-9) return start >= low && start <= high;
		double a = (low - start) / slope, b = (high - start) / slope;
		on[0] = Math.max(on[0], Math.min(a, b));
		on[1] = Math.min(on[1], Math.max(a, b));
		return on[0] < on[1];
	}
}
