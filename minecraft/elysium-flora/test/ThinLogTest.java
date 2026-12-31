package dev.elysium.flora.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * -Dthin.phase=grow   place trees and write every thin log in them to -Dthin.dir/grown, then change the blocks round
 *                     them without a player and write poked. Uses nothing new, so it also runs with an older jar.
 * -Dthin.phase=check  on a copy of the grown world: the trees load unchanged, change in the same way, and then the
 *                     placing tests run with a stand-in player.
 * -Dthin.phase=place  only the placing tests, for a server with other mods.
 * -Dthin.phase=scene  a porch built by the stand-in player at 0, 0, to photograph. Also runs with an older jar.
 */
public final class ThinLogTest implements ModInitializer {
    private static final Path DIR = Path.of(System.getProperty("thin.dir", "."));
    private static final String PHASE = System.getProperty("thin.phase", "place");
    private static final String[] TREES = {"honey_mesquite", "quaking_aspen", "alder_clump", "oak_with_branches",
            "european_beech", "silver_fir", "sessile_oak", "jack_pine", "red_pine"};
    private static final int EACH = 6;

    private ServerLevel level;
    private FakePlayer player;
    private int passed, failed;
    private int slot;

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(this::run);
    }

    private void run(MinecraftServer server) {
        level = server.overworld();
        try {
            player = FakePlayer.get(level);
            player.setGameMode(GameType.CREATIVE);
            if (PHASE.equals("scene")) {
                scene();
            } else if (PHASE.equals("grow")) {
                grow();
                Files.writeString(DIR.resolve("grown"), dump());
                server.saveEverything(true, true, true);
                // The poked world is not kept: the caller copies the save before this line is reached again.
                Files.writeString(DIR.resolve("saved"), "");
                while (!Files.exists(DIR.resolve("copied"))) Thread.sleep(100);
                poke();
                Files.writeString(DIR.resolve("poked"), dump());
            } else {
                if (PHASE.equals("check")) trees();
                placing();
                System.out.println("thin: " + passed + " passed, " + failed + " failed");
                if (failed == 0) System.out.println("thin: ALL PASSED");
            }
        } catch (Throwable t) {
            t.printStackTrace(System.out);
        }
        server.halt(false);
    }

    private void trees() throws Exception {
        same("trees load unchanged", Files.readString(DIR.resolve("grown")), dump());
        poke();
        same("trees react to generated neighbours as before", Files.readString(DIR.resolve("poked")), dump());
        Map<BlockPos, BlockState> before = new HashMap<>();
        for (BlockPos p : thinLogs()) before.put(p, level.getBlockState(p));
        poke(Blocks.OAK_FENCE, Blocks.MOSSY_COBBLESTONE_WALL, Blocks.IRON_BARS);
        int grew = 0;
        for (BlockPos p : before.keySet()) for (Direction d : Direction.values()) {
            BlockState beside = level.getBlockState(p.relative(d));
            if (thin(beside) || beside.is(net.minecraft.tags.BlockTags.LOGS)) continue; // stems that touch have always joined on an update
            if (arm(p, d) && !before.get(p).getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d))
                    && !(d == Direction.DOWN && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP))) grew++;
        }
        check("trees grow no arm to fences, walls or bars that no player put there: " + grew, grew == 0);
    }

    // --- trees -----------------------------------------------------------------------------------------------
    private static BlockPos spot(int kind, int n) {
        return new BlockPos(64 + kind * 40, 0, 64 + n * 40);
    }

    private void grow() {
        var features = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE);
        for (int k = 0; k < TREES.length; k++) {
            var tree = features.getOptional(Identifier.fromNamespaceAndPath("elysium_flora", TREES[k])).orElseThrow();
            for (int n = 0; n < EACH; n++) {
                BlockPos at = spot(k, n);
                for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
                at = new BlockPos(at.getX(), level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ()), at.getZ());
                boolean ok = tree.place(level, level.getChunkSource().getGenerator(), RandomSource.create(k * 100L + n), at);
                if (!ok) System.out.println("thin: " + TREES[k] + " " + n + " did not place");
            }
        }
    }

    private static boolean thin(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().startsWith("thin_");
    }

    private List<BlockPos> thinLogs() {
        List<BlockPos> out = new ArrayList<>();
        for (int k = 0; k < TREES.length; k++) for (int n = 0; n < EACH; n++) {
            BlockPos c = spot(k, n);
            for (BlockPos p : BlockPos.betweenClosed(c.getX() - 18, -62, c.getZ() - 18, c.getX() + 18, -15, c.getZ() + 18)) {
                if (thin(level.getBlockState(p))) out.add(p.immutable());
            }
        }
        return out;
    }

    private String dump() {
        StringBuilder b = new StringBuilder();
        for (BlockPos p : thinLogs()) b.append(p.toShortString()).append(' ').append(level.getBlockState(p)).append('\n');
        return b.toString();
    }

    /** Change blocks round every tree as world generation, leaf decay or a falling tree would: no player involved. */
    private void poke() {
        poke(Blocks.STONE, Blocks.OAK_PLANKS, Blocks.OAK_LEAVES, Blocks.GRASS_BLOCK, Blocks.AIR, Blocks.SHORT_GRASS);
    }

    private void poke(Block... put) {
        for (BlockPos p : thinLogs()) {
            Random r = new Random(p.asLong());
            for (Direction d : Direction.values()) {
                BlockPos at = p.relative(d);
                BlockState there = level.getBlockState(at);
                if (thin(there) || there.is(net.minecraft.tags.BlockTags.LOGS)) continue;
                level.setBlock(at, put[r.nextInt(put.length)].defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    private void same(String what, String want, String got) {
        int logs = (int) want.lines().count();
        check(what + " (" + logs + " thin logs)", logs > 100 && want.equals(got));
        if (!want.equals(got)) {
            List<String> a = want.lines().toList(), b = got.lines().toList();
            System.out.println("thin:   " + a.size() + " and " + b.size() + " logs");
            for (int i = 0, shown = 0; i < Math.min(a.size(), b.size()) && shown < 5; i++) {
                if (!a.get(i).equals(b.get(i))) { shown++; System.out.println("thin:   " + a.get(i) + "\nthin:   " + b.get(i)); }
            }
        }
    }

    // --- placing ---------------------------------------------------------------------------------------------
    private void check(String what, boolean ok) {
        if (ok) passed++; else failed++;
        System.out.println("thin: " + (ok ? "ok    " : "WRONG ") + what);
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElseThrow(() -> new IllegalStateException(id));
    }

    /** A thin log in the open: "x" a lying beam three long, "y" a pole three high. Returns the middle. */
    private BlockPos log(char axis) {
        BlockPos mid = new BlockPos(-40 - 8 * (slot % 20), 0, 8 * (slot++ / 20));
        level.getChunk(mid);
        Direction along = axis == 'x' ? Direction.EAST : Direction.UP;
        BlockState s = block("elysium_flora:thin_oak_log").defaultBlockState();
        for (int i = -1; i <= 1; i++) level.setBlock(mid.relative(along, i), s, Block.UPDATE_ALL);
        return mid;
    }

    /** The player clicks the given face of the block at pos with an item. */
    private void use(String item, BlockPos pos, Direction face) {
        player.setPos(pos.getX() + 0.5, pos.getY() - 4, pos.getZ() + 4.5);
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(item)).orElseThrow());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        Vec3 at = Vec3.atCenterOf(pos).add(face.getStepX() * .19, face.getStepY() * .19, face.getStepZ() * .19);
        player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, new BlockHitResult(at, face, pos, false));
    }

    private boolean arm(BlockPos pos, Direction d) {
        BlockState s = level.getBlockState(pos);
        return thin(s) && s.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d));
    }

    /** Click a face: the block lands there and the log reaches out to it; taking it away lets go again. */
    private void hold(String item, char axis, Direction face) {
        BlockPos p = log(axis), at = p.relative(face);
        use(item, p, face);
        boolean put = !level.getBlockState(at).isAir(), reached = arm(p, face);
        BlockState got = level.getBlockState(at);
        level.setBlock(p.relative(face.getAxis() == Direction.Axis.Z ? Direction.NORTH : Direction.SOUTH, 1), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        boolean stays = arm(p, face) && level.getBlockState(at).is(got.getBlock());
        level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        boolean let = !arm(p, face);
        check(item + " on the " + face + " face of a " + (axis == 'x' ? "beam" : "pole")
                + (put && reached && stays && let ? "" : ": placed " + put + ", reached " + reached + ", stays " + stays + ", let go " + let + " " + got),
                put && reached && stays && let);
    }

    private void placing() {
        for (String s : new String[]{"lantern", "soul_lantern", "copper_lantern", "iron_chain", "oak_hanging_sign", "bell", "stone_button", "lever"}) {
            hold("minecraft:" + s, 'x', Direction.DOWN);
        }
        for (String s : new String[]{"lantern", "torch", "soul_torch", "redstone_torch", "candle", "flower_pot", "oak_sign", "white_banner", "iron_chain",
                "white_carpet", "oak_pressure_plate", "oak_planks", "bell", "lever", "end_rod"}) {
            hold("minecraft:" + s, 'x', Direction.UP);
        }
        for (String s : new String[]{"torch", "redstone_torch", "oak_sign", "oak_hanging_sign", "white_banner", "ladder", "lever", "oak_button", "tripwire_hook",
                "bell", "oak_planks", "stone", "oak_fence", "cobblestone_wall", "glass_pane", "iron_bars", "iron_chain"}) {
            hold("minecraft:" + s, 'y', Direction.EAST);
            hold("minecraft:" + s, 'x', Direction.SOUTH);
        }

        for (String s : new String[]{"oak_fence", "cobblestone_wall", "glass_pane"}) {
            BlockPos p = log('y');
            use("minecraft:" + s, p, Direction.EAST);
            String fence = level.getBlockState(p.east()).toString();
            check(s + " meets the thin log: " + fence, fence.contains("west=true") || fence.contains("west=low") || fence.contains("west=tall"));
        }

        BlockPos p = log('x');
        use("minecraft:iron_chain", p, Direction.DOWN);
        use("minecraft:lantern", p.below(), Direction.DOWN);
        check("lantern on a chain under a beam", level.getBlockState(p.below(2)).is(Blocks.LANTERN) && arm(p, Direction.DOWN));

        p = log('x');
        use("minecraft:lantern", p, Direction.DOWN);
        player.gameMode.destroyBlock(p);
        check("lantern falls when its beam is broken", level.getBlockState(p.below()).isAir());

        p = log('y');
        use("minecraft:dirt", p, Direction.EAST);
        use("minecraft:grass_block", p, Direction.WEST);
        use("minecraft:oak_leaves", p, Direction.SOUTH);
        check("no arm into dirt, grass or leaves put beside a pole",
                level.getBlockState(p.east()).is(Blocks.DIRT) && level.getBlockState(p.west()).is(Blocks.GRASS_BLOCK)
                        && !arm(p, Direction.EAST) && !arm(p, Direction.WEST) && !arm(p, Direction.SOUTH));

        p = log('x').below(20);
        for (int side : new int[]{-1, 1}) level.setBlock(p.east(side), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(p.north(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
        use("elysium_flora:thin_oak_log", p.west(), Direction.EAST);
        check("a thin log put between two plank walls joins both, not the dirt beside it",
                arm(p, Direction.WEST) && arm(p, Direction.EAST) && !arm(p, Direction.NORTH));

        p = log('x').below(20);
        level.setBlock(p, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
        use("elysium_flora:thin_oak_log", p, Direction.EAST);
        check("a thin log put on the side of dirt joins it", arm(p.east(), Direction.WEST));

        p = log('x').below(20);
        level.setBlock(p, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
        use("elysium_flora:thin_oak_log", p, Direction.EAST);
        check("a thin log put on a fence joins it, and the fence joins back", arm(p.east(), Direction.WEST)
                && level.getBlockState(p).toString().contains("east=true"));

        p = log('y');
        level.setBlock(p.east(), Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(p.west(), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
        check("a fence and planks that no player put there leave the log alone", !arm(p, Direction.EAST) && !arm(p, Direction.WEST)
                && level.getBlockState(p.east()).toString().contains("west=false"));
    }

    // --- a porch to look at ----------------------------------------------------------------------------------
    private void scene() {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.getChunk(x, z);
        String log = "elysium_flora:thin_spruce_log";
        BlockPos o = new BlockPos(0, -60, 0);
        for (int x = 0; x <= 8; x += 4) for (int y = 0; y < 4; y++) use(log, o.offset(x, y - 1, 0), Direction.UP);
        for (int x = 1; x < 8; x++) if (x != 4) use(log, o.offset(x - 1, 3, 0), Direction.EAST);
        use("minecraft:spruce_planks", o.offset(8, 0, 0), Direction.EAST);
        for (int y = 1; y < 4; y++) use("minecraft:spruce_planks", o.offset(9, y - 1, 0), Direction.UP);
        use("minecraft:lantern", o.offset(2, 3, 0), Direction.DOWN);
        use("minecraft:iron_chain", o.offset(6, 3, 0), Direction.DOWN);
        use("minecraft:lantern", o.offset(6, 2, 0), Direction.DOWN);
        use("minecraft:oak_hanging_sign", o.offset(5, 3, 0), Direction.DOWN);
        use("minecraft:torch", o.offset(0, 2, 0), Direction.SOUTH);
        use("minecraft:torch", o.offset(8, 2, 0), Direction.SOUTH);
        use("minecraft:oak_sign", o.offset(4, 2, 0), Direction.SOUTH);
        use("minecraft:lantern", o.offset(1, 3, 0), Direction.UP);
        use("minecraft:candle", o.offset(3, 3, 0), Direction.UP);
        use("minecraft:flower_pot", o.offset(7, 3, 0), Direction.UP);
        for (int x = 1; x < 4; x++) use("minecraft:spruce_fence", o.offset(x - 1, 0, 0), Direction.EAST);
        for (int x = 5; x < 8; x++) use("minecraft:glass_pane", o.offset(x - 1, 0, 0), Direction.EAST);
    }
}
