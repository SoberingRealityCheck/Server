package folk.sisby.antique_atlas;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;


public class AntiqueAtlasKeybindings {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(AntiqueAtlas.id("atlas"));
	public static final KeyMapping ATLAS_KEYMAPPING = key("open", InputConstants.KEY_M);
	/** These work only while the atlas is open (AtlasScreen), so they may share a key with something in the world. */
	public static final KeyMapping NORTH = key("north", InputConstants.KEY_UP), SOUTH = key("south", InputConstants.KEY_DOWN),
		WEST = key("west", InputConstants.KEY_LEFT), EAST = key("east", InputConstants.KEY_RIGHT),
		ZOOM_IN = key("zoom_in", InputConstants.KEY_EQUALS), ZOOM_OUT = key("zoom_out", InputConstants.KEY_MINUS),
		NEXT_DIMENSION = key("next_dimension", InputConstants.KEY_TAB),
		ADD_MARKER = key("add_marker", InputConstants.KEY_A), DELETE_MARKER = key("delete_marker", InputConstants.KEY_D),
		EDIT_MARKER = key("edit_marker", InputConstants.KEY_E), MEASURE = key("measure", InputConstants.KEY_S),
		HIDE_MARKERS = key("hide_markers", InputConstants.KEY_H), FOLLOW_PLAYER = key("follow_player", InputConstants.KEY_C),
		RESET_ZOOM = key("reset_zoom", InputConstants.KEY_R);
	private static final KeyMapping[] ALL = {ATLAS_KEYMAPPING, NORTH, SOUTH, WEST, EAST, ZOOM_IN, ZOOM_OUT, NEXT_DIMENSION, ADD_MARKER, DELETE_MARKER,
		EDIT_MARKER, MEASURE, HIDE_MARKERS, FOLLOW_PLAYER, RESET_ZOOM};

	private static KeyMapping key(String name, int key) {
		return new KeyMapping("key.antique_atlas." + name, InputConstants.Type.KEYSYM, key, CATEGORY);
	}

	/** What a button does, and the key that does the same. */
	public static Component hint(Component what, KeyMapping key) {
		return key.isUnbound() ? what : Component.translatable("gui.antique_atlas.withKey", what, key.getTranslatedKeyMessage());
	}

	public static void init() {
		for (KeyMapping k : ALL) KeyMappingHelper.registerKeyMapping(k);
		ClientTickEvents.END_CLIENT_TICK.register(AntiqueAtlasKeybindings::onClientTick);
	}

	public static void onClientTick(Minecraft client) {
		dev.elysium.map.AtlasItem.open = AntiqueAtlas::openAtlasScreen;
		while (ATLAS_KEYMAPPING.consumeClick()) {
			var player = net.minecraft.client.Minecraft.getInstance().player;
			if (player == null) continue;
			if (dev.elysium.map.AtlasItem.carriedBy(player)) AntiqueAtlas.openAtlasScreen();
			else player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.elysium_map.no_atlas"));
		}
	}
}
