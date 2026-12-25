package folk.sisby.antique_atlas.gui;

import folk.sisby.surveyor.PlayerSummary;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Map;
import java.util.UUID;

/**
 * Lets other code draw on the map, above the tiles and below the markers.
 */
public interface AtlasOverlay {
	default void onScreenInit(AtlasScreen screen) {
	}

	default void onScreenRender(RenderContext context) {
	}

	record RenderContext(AtlasScreen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float markerScale, Map<UUID, PlayerSummary> friends) {
	}
}
