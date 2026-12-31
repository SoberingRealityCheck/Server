package dev.elysium.map;

import folk.sisby.antique_atlas.gui.AtlasRenderer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Writes the names of places across the map once it is zoomed out. */
public final class PlaceLabels {
	/** Chunks per tile from which names are written on the map. Closer in they would cover the drawings. */
	private static final int FROM_CHUNKS = 4;
	private static final int INK = 0xFF2E1B0E, PAPER = 0xFFEBD4A4;

	private PlaceLabels() {
	}

	public static void render(AtlasRenderer map, GuiGraphicsExtractor context, Font font) {
		// The Nether's biomes run through each other, so a name in the middle of one's patches would lie on another.
		if (map.tileChunks() < FROM_CHUNKS || map.worldAtlasData().surface().isMirror()) return;
		double chunkPixels = map.getPixelsPerBlock() * 16;
		int left = map.bookX() + AtlasRenderer.MAP_BORDER_WIDTH, top = map.bookY() + AtlasRenderer.MAP_BORDER_HEIGHT;
		List<PlaceNames.Place> places = new ArrayList<>(map.worldAtlasData().places().all());
		places.sort(Comparator.comparingInt(PlaceNames.Place::count).reversed()); // the biggest claims its space first
		List<int[]> taken = new ArrayList<>();
		for (PlaceNames.Place place : places) {
			int width = font.width(place.name);
			// A place too small on screen for its name goes unnamed.
			if (place.count() == 0 || place.count() * chunkPixels * chunkPixels < width * 12) continue;
			int x = (int) map.worldXToScreenX(place.x()) - width / 2, y = (int) map.worldZToScreenY(place.z()) - 4;
			if (x < left + 2 || y < top + 2 || x + width > left + map.mapWidth() - 2 || y + 9 > top + map.mapHeight() - 2) continue;
			if (taken.stream().anyMatch(t -> x < t[2] && x + width > t[0] && y < t[3] && y + 9 > t[1])) continue;
			taken.add(new int[]{x - 4, y - 2, x + width + 4, y + 11});
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx != 0 || dz != 0) context.text(font, place.name, x + dx, y + dz, PAPER, false);
				}
			}
			context.text(font, place.name, x, y, INK, false);
		}
	}
}
