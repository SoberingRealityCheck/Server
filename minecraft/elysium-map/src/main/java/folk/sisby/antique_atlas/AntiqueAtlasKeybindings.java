package folk.sisby.antique_atlas;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;


public class AntiqueAtlasKeybindings {
	public static final KeyMapping ATLAS_KEYMAPPING = new KeyMapping("key.antique_atlas.open", InputConstants.Type.KEYSYM, 77, KeyMapping.Category.register(AntiqueAtlas.id("atlas")));

	public static void init() {
		KeyMappingHelper.registerKeyMapping(ATLAS_KEYMAPPING);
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
