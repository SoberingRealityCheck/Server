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

    /** The end of a tick; none passes while the test runs. */
    private void tick() { net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_LEVEL_TICK.invoker().onEndTick(level); }

    /** Whether four oak fences going up from (x, 0) to (x + 3, 3) are joined corner to corner and nowhere else. */
    private boolean stairs(int x) {
        boolean ok = true;
        for (int i = 0; i < 4; i++) ok &= diagonal(at(x + i, i), Blocks.OAK_FENCE) && joins(at(x + i, i), "south_east") == (i < 3) && joins(at(x + i, i), "north_west") == (i > 0)
            && !joins(at(x + i, i), "north_east") && !joins(at(x + i, i), "south_west");
        return ok;
    }

    private static BlockState dry(BlockState s) {
        for (var p : s.getProperties()) if (p.getName().equals("snow_layers")) return with(s, p, 0);
        return s;
    }

    /** How many of a namespace's fence states (every so many-th) were given a shape at start that they don't have by themselves now. */
    private int shapes(String space, int step) {
        int seen = 0, collision = 0, sturdy = 0;
        String first = "";
        BlockPos high = new BlockPos(0, Y + 20, 0);
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof FenceBlock) || !BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(space)) continue;
            var states = block.getStateDefinition().getPossibleStates();
            for (int i = seen % step; i < states.size(); i += step, seen++) {
                BlockState s = states.get(i);
                var kept = s.getCollisionShape(level, high);
                // Wilder Wild leaves the snow out of the collision shape kept from the start, for ordinary fences too.
                var now = dry(s).getCollisionShape(level, high, net.minecraft.world.phys.shapes.CollisionContext.empty());
                boolean off = net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(kept, now, net.minecraft.world.phys.shapes.BooleanOp.NOT_SAME), side = false;
                for (Direction d : Direction.values())
                    for (var type : net.minecraft.world.level.block.SupportType.values()) side |= s.isFaceSturdy(level, high, d, type) != type.isSupporting(s, level, high, d);
                if (off) collision++;
                if (side) sturdy++;
                if ((off || side) && first.isEmpty()) first = s + " kept " + kept.bounds() + " now " + now.bounds();
            }
        }
        System.out.println("fences: info " + space + ": " + seen + " states looked at, " + collision + " with another collision shape, " + sturdy + " with another support; " + first);
        return collision + sturdy;
    }

    private static boolean plain(BlockState s, Block block) { return s.is(block); }

    private static boolean diagonal(BlockState s, Block block) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(block);
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().equals("diagonalfences:" + id.getNamespace() + "/" + id.getPath());
    }

    private void run(MinecraftServer server, String phase) {
        level = server.overworld();
        for (int cx = -1; cx <= 3; cx++) for (int cz = -1; cz <= 1; cz++) level.getChunk(cx, cz);
        tick();
        Block oak = Blocks.OAK_FENCE;
        if (phase.equals("old")) {
            for (int x = 0; x < 60; x++) for (int z = 0; z < 12; z++) level.setBlock(new BlockPos(x, Y - 1, z), Blocks.STONE.defaultBlockState(), 3);
            for (int i = 0; i < 4; i++) place(oak, i, i);              // a staircase of posts
            for (int i = 0; i < 4; i++) place(oak, 8 + i, 0);           // a straight run
            place(oak, 16, 0); place(oak, 15, 1);                       // two corners in two chunks
            place(oak, 52, 6); place(oak, 53, 7); snow(52, 6, 3);       // two corners in snow
            place(oak, 20, 6); snow(20, 6, 3);                          // a post with snow round it
            check(name(0, 0).equals(oak.defaultBlockState().toString()), "a staircase starts unjoined");
        } else if (phase.equals("new")) {
            check(stairs(0), "standing posts join as their land loads: " + name(1, 1));
            for (int i = 0; i < 4; i++) check(plain(at(8 + i, 0), oak), "standing run stays as it was: " + name(8 + i, 0));
            check(joins(at(15, 1), "north_east") && joins(at(16, 0), "south_west"), "standing posts join across the edge of two chunks: " + name(16, 0));
            check(at(20, 6).toString().contains("snow_layers=3"), "a standing post alone keeps its snow: " + name(20, 6));
            check(joins(at(52, 6), "south_east") && at(52, 6).toString().contains("snow_layers=3"), "a snowy standing post with a diagonal neighbour joins and keeps its snow: " + name(52, 6));

            level.setBlock(new BlockPos(1, Y, 0), Blocks.STONE.defaultBlockState(), 3); tick();
            check(!joins(at(0, 0), "south_east") && !joins(at(1, 1), "north_west"), "a block between two posts parts them: " + name(0, 0) + " " + name(1, 1));
            level.setBlock(new BlockPos(1, Y, 0), Blocks.AIR.defaultBlockState(), 3); tick();
            check(stairs(0), "and they join again when it is gone: " + name(0, 0));

            place(oak, 21, 7); tick();
            check(joins(at(20, 6), "south_east") && joins(at(21, 7), "north_west") && at(20, 6).toString().contains("snow_layers=3"), "a new fence joins a standing one, which keeps its snow: " + name(20, 6));
            use(21, 7); tick();
            check(joins(at(21, 7), "north_west"), "sneaking and using it with an empty hand changes nothing: " + name(21, 7));
            place(oak, 12, 0); tick();
            check(at(11, 0).toString().contains("east=true") && at(12, 0).toString().contains("west=true"), "a new fence joins a standing one in a straight line: " + name(11, 0));

            for (int i = 0; i < 4; i++) place(oak, 24 + i, i);
            check(stairs(24), "a new staircase joins at once, without waiting for the end of the tick: " + name(25, 1));
            tick();
            check(stairs(24), "and stays joined");
            for (int i = 0; i < 4; i++) level.setBlock(new BlockPos(44 + i, Y, i), oak.defaultBlockState(), 2);
            tick();
            check(stairs(44), "fences set by a command or a machine join: " + name(45, 1));
            for (int i = 0; i < 3; i++) place(oak, 32 + i, 0);
            tick();
            for (int i = 0; i < 3; i++) check(plain(at(32 + i, 0), oak) && at(32 + i, 0).toString().contains("east=" + (i < 2)), "a new straight run is made of ordinary fences: " + name(32 + i, 0));
            snow(33, 0, 2); tick();
            check(at(33, 0).toString().contains("snow_layers=2"), "which snow can lie round: " + name(33, 0));
            place(oak, 40, 0); place(oak, 41, 1);
            level.destroyBlock(new BlockPos(41, Y, 1), false); tick();
            check(at(40, 0) == oak.defaultBlockState(), "the rail goes when the diagonal neighbour is broken: " + name(40, 0));
            int drops = Block.getDrops(at(25, 1), level, new BlockPos(25, Y, 1), null).stream().filter(s -> s.is(oak.asItem())).mapToInt(ItemStack::getCount).sum();
            check(drops == 1 && at(25, 1).getBlock().asItem() == oak.asItem(), "a diagonal fence drops one ordinary fence");
            check(at(25, 1).is(net.minecraft.tags.BlockTags.WOODEN_FENCES) && at(25, 1).is(net.minecraft.tags.BlockTags.FENCES), "a diagonal fence is tagged as a fence");

            snow(25, 1, 4);
            level.destroyBlock(new BlockPos(24, Y, 0), false); level.destroyBlock(new BlockPos(26, Y, 2), false); tick();
            check(plain(at(25, 1), oak) && at(25, 1).toString().contains("snow_layers=4"), "a diagonal post that loses its rails keeps its snow: " + name(25, 1));
            place(oak, 24, 0); place(oak, 26, 2); tick();
            // Shapes are shared between kinds of fence as the game starts; each must be what the state works out by itself.
            // Ordinary fences, which share nothing, show what the game itself makes of the same question.
            check(shapes("diagonalfences", 97) == 0, "shared shapes are right");
            check(shapes("minecraft", 7) == 0, "as those of ordinary fences are");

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
                BlockPos a = new BlockPos(56, Y, 0), b = new BlockPos(57, Y, 1);
                place(block, 56, 0); place(block, 57, 1);
                if (!diagonal(at(56, 0), block) || !diagonal(at(57, 1), block)) check(false, id + " does not join: " + name(56, 0));
                level.setBlock(a, Blocks.AIR.defaultBlockState(), 3); level.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
            }
            System.out.println("fences: info with a diagonal form " + per + ", without " + missing + "; added states " + states + " of " + Block.BLOCK_STATE_REGISTRY.size());
        } else {
            for (int i = 0; i < 4; i++) check(plain(at(24 + i, i), oak), "diagonal fence came back as an ordinary one: " + name(24 + i, i));
            check(at(25, 1).toString().contains("snow_layers=4") && at(20, 6).toString().contains("snow_layers=3"), "with their snow: " + name(25, 1));
            check(plain(at(16, 0), oak) && plain(at(21, 7), oak) && plain(at(0, 0), oak) && plain(at(8, 0), oak) && plain(at(32, 0), oak), "all others still there");
        }
    }
}
