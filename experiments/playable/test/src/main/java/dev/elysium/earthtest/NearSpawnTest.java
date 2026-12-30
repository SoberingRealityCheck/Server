package dev.elysium.earthtest;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Near the spawn, as someone who is not an operator: -Dearthtest.nearspawn=true. Block use goes through the packet the
 * client sends, so vanilla's spawn protection is in the way, first switched on and then off.
 */
public final class NearSpawnTest extends SurvivalTest {
    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || !Boolean.getBoolean("earthtest.nearspawn")) return;
        start(this::nearSpawn);
    }
    @Override boolean wanted() { return true; }

    private void click(BlockPos on) {
        on(() -> {
            player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(on).add(0, 0.5, 0), Direction.UP, on, false), 0));
            return null;
        });
        ticks(10);
    }

    private BlockPos find(BlockPos about, Block block) {
        return on(() -> BlockPos.betweenClosedStream(about.offset(-32, -16, -32), about.offset(32, 16, 32))
                .filter(p -> level().getBlockState(p).is(block)).findFirst().map(BlockPos::immutable).orElse(null));
    }

    private int held(Item item) {
        return on(() -> player.getInventory().countItem(item) + level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(10),
                e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum());
    }

    private void nearSpawn() {
        join("Captain");
        player = join("Friend");
        run("op Captain");
        run("gamemode survival Friend");
        Block barrel = on(() -> BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("lootr", "barrel")));
        Item bag = on(() -> BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("elysium_camp", "sleeping_bag")));
        Block bagBlock = on(() -> BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("elysium_camp", "sleeping_bag")));
        BlockPos spawn = on(() -> level().getRespawnData().pos());
        ticks(200);
        BlockPos at = find(spawn, barrel);
        check("the camp has its barrel", at != null, spawn);
        log("spawn " + spawn + ", barrel " + at);

        for (int radius : new int[] {16, 0}) section("spawn protection " + radius, () -> {
            on(() -> { ((DedicatedServer) server).setSpawnProtectionRadius(radius); return null; });
            goTo(at.above());
            on(() -> { player.closeContainer(); player.getInventory().clearContent(); return null; });
            click(at);
            check("the barrel opens", on(() -> player.containerMenu != player.inventoryMenu), on(() -> player.containerMenu));
            on(() -> { player.closeContainer(); return null; });

            BlockPos floor = spawn.offset(2, 6, 2);
            goTo(floor.offset(0, 1, -1));
            pad(floor.above(), 4, 4);
            on(() -> { player.setYRot(0); player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(bag)); return null; });
            goTo(floor.offset(0, 1, -1));
            click(floor);
            boolean laid = at(floor.above()).is(bagBlock);
            check("the sleeping bag is laid out", laid, at(floor.above()));
            check("and the server still has one bag, down or in hand", (laid ? 1 : 0) + held(bag) == 1, held(bag));
        });

        // Taking it up again from either end, with no protection in the way.
        BlockPos floor = spawn.offset(2, 6, 2);
        for (String end : new String[] {"foot", "head"}) section("taken up by the " + end, () -> {
            pad(floor.above(), 4, 4);
            goTo(floor.offset(0, 1, -1));
            ticks(10);          // clearing away the last bag may drop it
            on(() -> { level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(10)).forEach(ItemEntity::discard); return null; });
            on(() -> { player.getInventory().clearContent(); player.setYRot(0); player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(bag)); return null; });
            click(floor);
            BlockPos foot = floor.above(), part = end.equals("foot") ? foot : foot.relative(at(foot).getValue(net.minecraft.world.level.block.BedBlock.FACING));
            on(() -> player.gameMode.destroyBlock(part));
            ticks(40);
            check("one bag comes back", held(bag) == 1 && !at(foot).is(bagBlock), held(bag) + " " + at(foot));
        });
    }
}
