package dev.elysium.atlas.bonfire;

import dev.elysium.atlas.travel.Passage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * Once the dragon has been slain, a player can go from one bonfire to any other they kindled: sneak and use an empty
 * hand on one. The choice is an ordinary chest screen, each fire named by how far off it is and which way. A trip costs
 * one Stabilized Estus (the item tag elysium_atlas:travel_fare), taken only on arriving.
 */
public final class Travel {
    private static final AttachmentType<List<BlockPos>> KINDLED = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath("elysium_atlas", "kindled_fires"),
            b -> b.persistent(BlockPos.CODEC.listOf()).copyOnDeath());
    private static final String[] WAYS = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};

    /** What a trip costs: Matcha's Stabilized Estus, which is a blaze rod underneath. */
    public static final TagKey<Item> FARE = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("elysium_atlas", "travel_fare"));

    private Travel() {}

    static void register() {}

    public static List<BlockPos> fires(ServerPlayer player) {
        return ((AttachmentTarget) (Object) player).getAttachedOrElse(KINDLED, List.of());
    }

    private static void keep(ServerPlayer player, List<BlockPos> fires) {
        ((AttachmentTarget) (Object) player).setAttached(KINDLED, List.copyOf(fires));
    }

    /** Remembers a bonfire as this player's. */
    public static void add(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (level.dimension() != Level.OVERWORLD || fires(player).contains(pos)) return;
        List<BlockPos> fires = new ArrayList<>(fires(player));
        fires.add(pos.immutable());
        keep(player, fires);
    }

    public static boolean open(ServerPlayer player, ServerLevel level, BlockPos here) {
        ServerLevel end = level.getServer().getLevel(Level.END);
        if (level.dimension() != Level.OVERWORLD || end == null || end.getDragonFight() == null
                || !end.getDragonFight().hasPreviouslyKilledDragon()) return false;
        List<BlockPos> there = fires(player).stream().filter(at -> !at.equals(here))
                .sorted(Comparator.comparingDouble(at -> flat(here, at))).limit(54).toList();
        if (there.isEmpty()) return false;
        int rows = (there.size() + 8) / 9;
        SimpleContainer shown = new SimpleContainer(rows * 9);
        for (int i = 0; i < there.size(); i++) shown.setItem(i, label(here, there.get(i)));
        MenuType<?> type = switch (rows) {
            case 1 -> MenuType.GENERIC_9x1; case 2 -> MenuType.GENERIC_9x2; case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4; case 5 -> MenuType.GENERIC_9x5; default -> MenuType.GENERIC_9x6;
        };
        player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new Choice(type, id, inventory, shown, rows, here, there),
                Component.literal("Bonfires")));
        return true;
    }

    private static double flat(BlockPos a, BlockPos b) {
        return Math.hypot(b.getX() - a.getX(), b.getZ() - a.getZ());
    }

    private static ItemStack label(BlockPos here, BlockPos there) {
        double far = flat(here, there);
        double angle = Math.atan2(there.getZ() - here.getZ(), there.getX() - here.getX());
        String distance = far < 1000 ? Math.round(far) + " m" : String.format("%.1f km", far / 1000);
        ItemStack stack = new ItemStack(Items.CAMPFIRE);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(distance + " " + WAYS[Math.floorMod(Math.round((float) (angle / (Math.PI / 4))), 8)]));
        return stack;
    }

    /**
     * Goes to the fire at {@code there}, once the land about it is there; a fire that has been broken is forgotten. False
     * if it is known at once that the trip can't be made.
     */
    public static boolean go(ServerPlayer player, BlockPos there) {
        ServerLevel level = player.level().getServer().overworld();
        if (!player.hasInfiniteMaterials() && !player.getInventory().hasAnyMatching(s -> s.is(FARE))) {
            player.sendOverlayMessage(Component.literal("Needs a Stabilized Estus"));
            return false;
        }
        return Passage.go(player, level, () -> {
            if (!Passage.ready(level, there)) return Passage.Look.LATER;
            Optional<Vec3> stand = Rest.home(level, there);
            if (stand.isEmpty()) {
                if (!level.getBlockState(there).is(Bonfire.KINDLED)) {
                    List<BlockPos> fires = new ArrayList<>(fires(player));
                    fires.remove(there);
                    keep(player, fires);
                }
                player.level().playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 0.7f);
                return Passage.Look.shut(Component.literal("That fire is out"));
            }
            return Passage.Look.open(new TeleportTransition(level, stand.get(), Vec3.ZERO, player.getYRot(), 0, arrived -> {
                Bonfire.flare(level, stand.get(), 0.6f);
                if (!player.hasInfiniteMaterials()) pay(player);
            }));
        });
    }

    private static void pay(ServerPlayer player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(FARE)) {
                stack.shrink(1);
                return;
            }
        }
    }

    /** A chest nothing can be taken from: clicking a fire goes to it. */
    private static final class Choice extends ChestMenu {
        private final BlockPos here;
        private final List<BlockPos> there;

        Choice(MenuType<?> type, int id, Inventory inventory, SimpleContainer shown, int rows, BlockPos here, List<BlockPos> there) {
            super(type, id, inventory, shown, rows);
            this.here = here;
            this.there = there;
        }

        @Override public void clicked(int slot, int button, ContainerInput input, Player player) {
            if (!(player instanceof ServerPlayer server) || slot < 0 || slot >= there.size()) return;
            server.closeContainer();
            go(server, there.get(slot));
        }

        @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

        /** Only while the player is still at a burning fire: the screen is no way home from a fight elsewhere. */
        @Override public boolean stillValid(Player player) {
            return player.distanceToSqr(Vec3.atCenterOf(here)) < 64 && Rest.burning(player.level().getBlockState(here));
        }
    }
}
