package dev.elysium.fences.test;

import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Three servers on one world: "old" without the mod, "new" with it, "gone" without it again. Prints "fences: ..." and stops. */
public final class FencesTest implements ModInitializer {
    private static final int Y = 100;
    private int bad;
    private ServerLevel level;

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try { run(server, System.getProperty("fences.phase")); } catch (Throwable t) { t.printStackTrace(); bad++; }
            System.out.println("fences: " + (bad == 0 ? "ALL PASSED" : bad + " FAILED"));
            server.halt(false);
        });
    }

    private void check(boolean ok, String what) {
        if (!ok) bad++;
        System.out.println("fences: " + (ok ? "ok   " : "FAIL ") + what);
    }

    private BlockState at(int x, int z) { return level.getBlockState(new BlockPos(x, Y, z)); }

    private String name(int x, int z) { return at(x, z).toString(); }

    private void place(Block block, int x, int z) {
        BlockPos pos = new BlockPos(x, Y, z);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var result = ((BlockItem) block.asItem()).place(new BlockPlaceContext(level, null, InteractionHand.MAIN_HAND, new ItemStack(block), hit) {});
        if (!result.consumesAction()) check(false, "could not place " + block);
    }

    private void snow(int x, int z, int layers) {
        BlockState s = at(x, z);
        for (var p : s.getProperties())
            if (p.getName().equals("snow_layers")) level.setBlock(new BlockPos(x, Y, z), with(s, p, layers), 2);
    }

    private static <T extends Comparable<T>> BlockState with(BlockState s, net.minecraft.world.level.block.state.properties.Property<T> p, int value) {
        return s.setValue(p, p.getValue(Integer.toString(value)).orElseThrow());
    }

    /** A player sneaking with empty hands uses the block. */
    private void use(int x, int z) {
        BlockPos pos = new BlockPos(x, Y, z);
        var player = net.fabricmc.fabric.api.entity.FakePlayer.get(level);
        player.setPos(x + 0.5, Y, z + 2.5);
        player.setShiftKeyDown(true);
        player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false));
    }

    private static boolean joins(BlockState s, String side) { return s.toString().contains(side + "=true"); }

    private static boolean plain(BlockState s, Block block) { return s.is(block); }

    private static boolean diagonal(BlockState s, Block block) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(block);
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().equals("diagonalfences:" + id.getNamespace() + "/" + id.getPath());
    }

    private void run(MinecraftServer server, String phase) {
        level = server.overworld();
        for (int cx = -1; cx <= 3; cx++) for (int cz = -1; cz <= 1; cz++) level.getChunk(cx, cz);
        Block oak = Blocks.OAK_FENCE;
        if (phase.equals("old")) {
            for (int x = 0; x < 60; x++) for (int z = 0; z < 12; z++) level.setBlock(new BlockPos(x, Y - 1, z), Blocks.STONE.defaultBlockState(), 3);
            for (int i = 0; i < 4; i++) place(oak, i, i);              // a staircase of posts
            for (int i = 0; i < 4; i++) place(oak, 8 + i, 0);           // a straight run
            place(oak, 16, 0); place(oak, 17, 1);                       // two corners, one gets a new neighbour later
            place(oak, 20, 6); snow(20, 6, 3);                          // a post with snow round it
            check(name(0, 0).equals(oak.defaultBlockState().toString()), "a staircase starts unjoined");
        } else if (phase.equals("new")) {
            for (int i = 0; i < 4; i++) check(at(i, i) == oak.defaultBlockState(), "standing post " + i + " unchanged: " + name(i, i));
            for (int i = 0; i < 4; i++) check(plain(at(8 + i, 0), oak), "standing run unchanged: " + name(8 + i, 0));
            level.setBlock(new BlockPos(1, Y, 0), Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(new BlockPos(1, Y, 0), Blocks.AIR.defaultBlockState(), 3);
            check(plain(at(0, 0), oak) && plain(at(1, 1), oak), "still unchanged after a block beside them comes and goes: " + name(0, 0) + " " + name(1, 1));
            place(oak, 18, 2);
            check(at(17, 1) == oak.defaultBlockState() && diagonal(at(18, 2), oak), "building at a standing post's corner leaves that post alone: " + name(17, 1));
            place(oak, 12, 0);
            check(at(11, 0).toString().contains("east=true") && at(12, 0).toString().contains("west=true"), "a new fence joins a standing one in a straight line: " + name(11, 0));
            use(17, 1);
            check(joins(at(17, 1), "south_east") && joins(at(18, 2), "north_west"), "sneak and use with an empty hand joins a standing post: " + name(17, 1));
            use(17, 1);
            check(at(17, 1) == oak.defaultBlockState() && !joins(at(18, 2), "north_west"), "and again parts it: " + name(17, 1));
            check(at(20, 6).toString().contains("snow_layers=3"), "standing snowy post unchanged: " + name(20, 6));
            use(20, 6);
            check(diagonal(at(20, 6), oak), "a snowy post can be switched, and loses its snow: " + name(20, 6));
            use(20, 6);
            check(at(20, 6) == oak.defaultBlockState(), "and back, without snow: " + name(20, 6));
            for (int i = 0; i < 4; i++) place(oak, 24 + i, i);
            for (int i = 0; i < 4; i++) check(diagonal(at(24 + i, i), oak) && (i == 3 || joins(at(24 + i, i), "south_east")) && (i == 0 || joins(at(24 + i, i), "north_west")), "new staircase joined: " + name(24 + i, i));
            for (int i = 0; i < 3; i++) place(oak, 32 + i, 0);
            for (int i = 0; i < 3; i++) check(at(32 + i, 0).toString().contains("east=" + (i < 2)), "new straight run: " + name(32 + i, 0));
            place(oak, 40, 0); place(oak, 41, 1);
            level.destroyBlock(new BlockPos(41, Y, 1), false);
            check(!joins(at(40, 0), "south_east"), "the rail goes when the diagonal neighbour is broken: " + name(40, 0));
            int drops = Block.getDrops(at(25, 1), level, new BlockPos(25, Y, 1), null).stream().filter(s -> s.is(oak.asItem())).mapToInt(ItemStack::getCount).sum();
            check(drops == 1 && at(25, 1).getBlock().asItem() == oak.asItem(), "a diagonal fence drops one ordinary fence");
            check(at(25, 1).is(net.minecraft.tags.BlockTags.WOODEN_FENCES) && at(25, 1).is(net.minecraft.tags.BlockTags.FENCES), "a diagonal fence is tagged as a fence");

            Map<String, Integer> per = new TreeMap<>();
            int states = 0, missing = 0;
            for (Block block : BuiltInRegistries.BLOCK) {
                Identifier id = BuiltInRegistries.BLOCK.getKey(block);
                if (id.getNamespace().equals("diagonalfences")) { states += block.getStateDefinition().getPossibleStates().size(); continue; }
                if (!(block instanceof FenceBlock)) continue;
                if (BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("diagonalfences", id.getNamespace() + "/" + id.getPath())).isEmpty()) {
                    missing++;
                    System.out.println("fences: info no diagonal form: " + id);
                    continue;
                }
                per.merge(id.getNamespace(), 1, Integer::sum);
                BlockPos a = new BlockPos(50, Y, 0), b = new BlockPos(51, Y, 1);
                place(block, 50, 0); place(block, 51, 1);
                if (!diagonal(at(50, 0), block) || !diagonal(at(51, 1), block)) check(false, id + " does not join: " + name(50, 0));
                level.setBlock(a, Blocks.AIR.defaultBlockState(), 3); level.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
            }
            System.out.println("fences: info with a diagonal form " + per + ", without " + missing + "; added states " + states + " of " + Block.BLOCK_STATE_REGISTRY.size());
        } else {
            for (int i = 0; i < 4; i++) check(plain(at(24 + i, i), oak), "diagonal fence came back as an ordinary one: " + name(24 + i, i));
            check(plain(at(17, 1), oak) && plain(at(18, 2), oak) && plain(at(0, 0), oak) && plain(at(8, 0), oak) && plain(at(32, 0), oak), "all others still there");
        }
    }
}
