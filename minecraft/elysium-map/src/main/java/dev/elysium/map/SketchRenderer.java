package dev.elysium.map;

import com.mojang.blaze3d.platform.NativeImage;
import folk.sisby.antique_atlas.gui.AtlasRenderer;
import folk.sisby.surveyor.Surveyor;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps {@link SketchPainter}'s squares as textures. A square is painted on a background thread when first seen, and
 * again when the land under it changes; drawing the map is then a handful of textured quads.
 */
public final class SketchRenderer {
	private static final int SHEET = 256, KEPT = 256, REPAINT_MILLIS = 1500, SETTLE_MILLIS = 250, AT_ONCE = 4;

	private record Key(double scale, long x, long z) {
	}

	private static final class Sheet {
		Identifier id; // null until painted, and for unexplored paper
		long painted = -1, paintedAt, checked;
		SketchPainter.Relief relief; // what its wash is fitted to
		Painted waiting; // painted for a new fit, until the whole page is
		boolean painting;
	}

	private record Painted(int @Nullable [] pixels, long stamp, SketchPainter.@Nullable Relief relief) {
	}

	private static final ExecutorService WORKER = Executors.newFixedThreadPool(2, task -> {
		Thread thread = new Thread(task, "Elysium map sketch");
		thread.setDaemon(true);
		return thread;
	});
	private static final Map<Key, Sheet> SHEETS = new LinkedHashMap<>(16, 0.75f, true);
	private static SurfaceTiling owner;
	private static int painting, made;
	/** What the page's wash is fitted to, and where the page was when that was last looked at. Null in the Nether. */
	private static SketchPainter.@Nullable Relief relief;
	private static long seenX, seenZ, movedAt;
	private static double seenScale;

	private SketchRenderer() {
	}

	public static void render(AtlasRenderer map, GuiGraphicsExtractor context) {
		SurfaceTiling surface = map.worldAtlasData().surface();
		if (surface != owner) clear(surface);
		double guiScale = map.guiScale(), scale = map.getPixelsPerBlock() * guiScale;
		// Where the world's pixel (0, 0) falls on the screen, on a whole screen pixel so lines stay crisp
		long zeroX = Math.round(map.worldXToScreenX(0) * guiScale), zeroZ = Math.round(map.worldZToScreenY(0) * guiScale);
		double left = (map.bookX() + AtlasRenderer.MAP_BORDER_WIDTH) * guiScale, top = (map.bookY() + AtlasRenderer.MAP_BORDER_HEIGHT) * guiScale;
		long firstX = Math.floorDiv((long) (left - zeroX), SHEET), lastX = Math.floorDiv((long) (left + map.mapWidth() * guiScale - zeroX), SHEET);
		long firstZ = Math.floorDiv((long) (top - zeroZ), SHEET), lastZ = Math.floorDiv((long) (top + map.mapHeight() * guiScale - zeroZ), SHEET);

		long now = System.currentTimeMillis();
		fit(surface, scale, left - zeroX, top - zeroZ, map.mapWidth() * guiScale, map.mapHeight() * guiScale, now);
		boolean whole = true; // whether every square has its new shades
		// Blank paper is filled before anything already drawn is drawn again.
		for (long z = firstZ; z <= lastZ; z++) {
			for (long x = firstX; x <= lastX; x++) {
				Sheet sheet = SHEETS.computeIfAbsent(new Key(scale, x, z), k -> new Sheet());
				if (sheet.painted < 0 && !sheet.painting && painting < AT_ONCE) paint(surface, sheet, scale, x, z);
			}
		}
		for (long z = firstZ; z <= lastZ; z++) {
			for (long x = firstX; x <= lastX; x++) {
				Sheet sheet = SHEETS.computeIfAbsent(new Key(scale, x, z), k -> new Sheet());
				if (sheet.painted >= 0 && !sheet.painting && painting < AT_ONCE) {
					if (sheet.waiting != null && !Objects.equals(sheet.waiting.relief, relief)) sheet.waiting = null;
					boolean unfit = sheet.waiting == null && !Objects.equals(sheet.relief, relief);
					if (unfit || now - sheet.paintedAt > REPAINT_MILLIS && stale(surface, sheet, scale, x, z)) paint(surface, sheet, scale, x, z);
				}
				if (sheet.painted < 0 || sheet.waiting == null && !Objects.equals(sheet.relief, relief)) whole = false;
				if (sheet.painted < 0) {
					standIn(context, guiScale, scale, x, z, zeroX, zeroZ);
					continue;
				}
				if (sheet.id == null) continue;
				context.pose().pushMatrix();
				context.pose().translate((float) ((zeroX + x * SHEET) / guiScale), (float) ((zeroZ + z * SHEET) / guiScale));
				context.pose().scale((float) (1 / guiScale), (float) (1 / guiScale));
				context.blit(RenderPipelines.GUI_TEXTURED, sheet.id, 0, 0, 0, 0, SHEET, SHEET, SHEET, SHEET);
				context.pose().popMatrix();
			}
		}
		if (whole) {
			for (long z = firstZ; z <= lastZ; z++) {
				for (long x = firstX; x <= lastX; x++) {
					Sheet sheet = SHEETS.get(new Key(scale, x, z));
					if (sheet.waiting != null) show(sheet, sheet.waiting);
				}
			}
		}
		Iterator<Sheet> oldest = SHEETS.values().iterator();
		while (SHEETS.size() > KEPT) {
			release(oldest.next());
			oldest.remove();
		}
	}

	/** Until a square is painted, what the next closer and wider zooms have of it is stretched over its place. */
	private static void standIn(GuiGraphicsExtractor context, double guiScale, double scale, long x, long z, long zeroX, long zeroZ) {
		float left = (float) ((zeroX + x * SHEET) / guiScale), top = (float) ((zeroZ + z * SHEET) / guiScale), pixel = (float) (1 / guiScale);
		Sheet wide = SHEETS.get(new Key(scale / 2, Math.floorDiv(x, 2L), Math.floorDiv(z, 2L)));
		if (wide != null && wide.id != null) {
			context.pose().pushMatrix();
			context.pose().translate(left, top);
			context.pose().scale(2 * pixel, 2 * pixel);
			int half = SHEET / 2;
			context.blit(RenderPipelines.GUI_TEXTURED, wide.id, 0, 0, Math.floorMod(x, 2L) * half, Math.floorMod(z, 2L) * half, half, half, SHEET, SHEET);
			context.pose().popMatrix();
			return;
		}
		for (int n = 0; n < 4; n++) {
			Sheet close = SHEETS.get(new Key(scale * 2, 2 * x + (n & 1), 2 * z + (n >> 1)));
			if (close == null || close.id == null) continue;
			context.pose().pushMatrix();
			context.pose().translate(left + (n & 1) * SHEET / 2 * pixel, top + (n >> 1) * SHEET / 2 * pixel);
			context.pose().scale(pixel / 2, pixel / 2);
			context.blit(RenderPipelines.GUI_TEXTURED, close.id, 0, 0, 0, 0, SHEET, SHEET, SHEET, SHEET);
			context.pose().popMatrix();
		}
	}

	private static boolean stale(SurfaceTiling surface, Sheet sheet, double scale, long x, long z) {
		if (sheet.painted < 0) return true;
		if (surface.stamp() == sheet.checked) return false;
		int margin = 184; // as far as a written height depends on the land
		boolean changed = surface.changedSince(sheet.painted,
			(int) Math.floor((x * SHEET - margin) / scale) >> 4, (int) Math.floor((z * SHEET - margin) / scale) >> 4,
			(int) Math.floor(((x + 1) * SHEET + margin) / scale) >> 4, (int) Math.floor(((z + 1) * SHEET + margin) / scale) >> 4);
		if (!changed) sheet.checked = surface.stamp();
		return changed;
	}

	/** Fits the wash to the page once it lies still, if the old fit no longer suits it, or at once on a page that is new anyway. */
	private static void fit(SurfaceTiling surface, double scale, double left, double top, double width, double height, long now) {
		if (surface.page() == SketchPainter.Page.NETHER) {
			relief = null;
			return;
		}
		long x = Math.round(left), z = Math.round(top);
		boolean fresh = relief == null || scale != seenScale || Math.abs(x - seenX) > width || Math.abs(z - seenZ) > height;
		if (fresh || x != seenX || z != seenZ) movedAt = now;
		seenX = x;
		seenZ = z;
		seenScale = scale;
		// Looked at again now and then, because exploring changes it too
		if (!fresh && (now - movedAt < SETTLE_MILLIS || painting > 0)) return;
		movedAt = now;
		SketchPainter.Relief wanted = SketchPainter.relief(surface::patch, surface.far(), scale, left, top, width, height, surface.page());
		if (wanted != null && (relief == null || !relief.suits(wanted))) relief = wanted;
		if (relief == null) relief = new SketchPainter.Relief(0, 1000); // nothing to draw yet
	}

	private static void paint(SurfaceTiling surface, Sheet sheet, double scale, long x, long z) {
		sheet.painting = true;
		painting++;
		long stamp = surface.stamp();
		SketchPainter.Page page = surface.page();
		SketchPainter.Relief fitted = relief;
		WORKER.execute(() -> {
			int[] pixels = null;
			try {
				pixels = SketchPainter.paint(surface::patch, surface.far(), surface.marks(), scale, x * SHEET, z * SHEET, SHEET, page, fitted);
			} catch (Throwable e) {
				Surveyor.LOGGER.error("[Elysium Map] Sketching the map failed", e);
			}
			int[] done = pixels;
			Minecraft.getInstance().execute(() -> upload(surface, sheet, new Painted(done, stamp, fitted)));
		});
	}

	private static void upload(SurfaceTiling surface, Sheet sheet, Painted painted) {
		painting--;
		sheet.painting = false;
		if (surface != owner || !SHEETS.containsValue(sheet)) return;
		// A page changes its shades all at once, not square by square.
		if (sheet.id != null && !Objects.equals(sheet.relief, painted.relief)) sheet.waiting = painted;
		else show(sheet, painted);
	}

	private static void show(Sheet sheet, Painted painted) {
		sheet.waiting = null;
		sheet.painted = sheet.checked = painted.stamp;
		sheet.paintedAt = System.currentTimeMillis();
		sheet.relief = painted.relief;
		int[] pixels = painted.pixels;
		if (pixels == null) return;
		Identifier id = sheet.id != null ? sheet.id : Identifier.fromNamespaceAndPath("elysium_map", "sketch/" + made++);
		DynamicTexture texture = new DynamicTexture(id::toString, SHEET, SHEET, false);
		NativeImage image = texture.getPixels();
		for (int i = 0; i < pixels.length; i++) image.setPixel(i % SHEET, i / SHEET, pixels[i]);
		texture.upload();
		Minecraft.getInstance().getTextureManager().register(id, texture); // closes the one it replaces
		sheet.id = id;
	}

	private static void release(Sheet sheet) {
		if (sheet.id != null) Minecraft.getInstance().getTextureManager().release(sheet.id);
		sheet.id = null;
	}

	private static void clear(SurfaceTiling surface) {
		SHEETS.values().forEach(SketchRenderer::release);
		SHEETS.clear();
		relief = null;
		owner = surface;
	}
}
