package dev.elysium.map;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** The crafted atlas. The map opens by using it, or by its key while it is in the inventory. */
public final class AtlasItem extends Item {
	private static final ResourceKey<Item> KEY = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("elysium_map", "atlas"));
	/** Opens the screen. Set by the client, so this class loads on a server. */
	public static Runnable open = () -> {
	};
	private static Item atlas;

	private AtlasItem(Properties properties) {
		super(properties);
	}

	public static void register() {
		atlas = Registry.register(BuiltInRegistries.ITEM, KEY, new AtlasItem(new Item.Properties().setId(KEY).stacksTo(1)));
	}

	public static boolean carriedBy(Player player) {
		return player.getInventory().contains(stack -> stack.is(atlas));
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide()) open.run();
		return InteractionResult.SUCCESS;
	}
}
