package dev.elysium.timber.test;

import dev.elysium.timber.ElysiumTimber;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;

/**
 * Cuts real trees with a stand-in player on a running server.
 * -Dtimber.at=x,y,z   where the plots stand (they are laid out along x, 64 apart, on dirt this test puts down)
 * -Dtimber.again=true second start on the same world: logs placed in the first must still be remembered
 */
public final class TimberTest implements ModInitializer {
    private static final boolean AGAIN = Boolean.getBoolean("timber.again");
    private static final int GAP = 64, R = 26, TALL = 60;
    private static BlockPos base;
    private ServerLevel level;
    private FakePlayer player;
    private int ticks, passed, failed, plots;
    private final List<Runnable> later = new ArrayList<>();
    private int[] load = {0, 0};

    @Override public void onInitialize() {
        int[] v = Arrays.stream(System.getProperty("timber.at", "1000,-60,1000").split(",")).mapToInt(Integer::parseInt).toArray();
        base = new BlockPos(v[0], v[1], v[2]);
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private void tick(MinecraftServer server) {
        ticks++;
        try {
            if (ticks == 20) {
                level = server.overworld(); player = FakePlayer.get(level);
                for (int cx = (base.getX() - 40) >> 4; cx <= (base.getX() + 19 * GAP + 40) >> 4; cx++) for (int cz = (base.getZ() - 40) >> 4; cz <= (base.getZ() + 40) >> 4; cz++) level.setChunkForced(cx, cz, true);
                player.setPos(base.getX() + 0.5, base.getY() + 3, base.getZ() + 0.5);
            }
            if (ticks > 20 && load[0] == 0) {
                boolean ready = true;
                for (int i = 0; i < 19 && ready; i++) for (int x : new int[]{-R, R}) for (int z : new int[]{-R, R}) for (int y : new int[]{-1, TALL}) ready &= level.isLoaded(plot(i).offset(x, y, z));
                if (ready) { load[0] = ticks; if (AGAIN) again(); else setUp(); }
                else if (ticks > 2400) { check("land loaded", false, ""); end(server); }
            }
            if (load[0] > 0 && ticks == load[0] + 260) { later.forEach(Runnable::run); end(server); }
        } catch (Throwable t) { t.printStackTrace(System.out); server.halt(false); load[0] = -1; ticks = Integer.MIN_VALUE; }
    }

    private void end(MinecraftServer server) {
        System.out.println("timber: " + passed + " passed, " + failed + " failed" + (failed == 0 ? "\ntimber: ALL PASSED" : ""));
        server.halt(false); ticks = Integer.MIN_VALUE;
    }

    private void check(String what, boolean ok, Object got) { System.out.println("timber: " + (ok ? "ok    " : "FAIL  ") + what + "  " + got); if (ok) passed++; else failed++; }

    private static BlockPos plot(int i) { return base.offset(i * GAP, 0, 0); }

    private BlockPos next() {
        BlockPos p = plot(plots++);
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-R, -3, -R), p.offset(R, TALL, R))) {
            BlockState want = q.getY() < p.getY() ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState();
            if (level.getBlockState(q) != want) level.setBlock(q, want, 2 | 16);
        }
        return p;
    }

    private void grow(String id, BlockPos p, long seed) {
        var key = net.minecraft.resources.ResourceKey.create(Registries.CONFIGURED_FEATURE, Identifier.parse(id));
        var feature = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE).getOrThrow(key).value();
        for (int i = 0; i < 40; i++) if (feature.place(level, level.getChunkSource().getGenerator(), RandomSource.create(seed + i), p)) return;
        throw new IllegalStateException(id + " did not grow");
    }

    private List<BlockPos> all(BlockPos p, net.minecraft.tags.TagKey<Block> tag) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-R, -3, -R), p.offset(R, TALL, R))) if (level.getBlockState(q).is(tag)) out.add(q.immutable());
        return out;
    }
    private List<BlockPos> logs(BlockPos p) { return all(p, BlockTags.LOGS); }

    private ItemStack hold(Item item) { ItemStack s = new ItemStack(item); player.setItemInHand(InteractionHand.MAIN_HAND, s); return s; }
    private void cut(BlockPos p) { player.setPos(p.getX() + 1.5, p.getY(), p.getZ() + 0.5); player.gameMode.destroyBlock(p); }
    private int dropped(BlockPos p) { int n = 0; for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(p).inflate(R))) if (e.getItem().getItem() instanceof BlockItem b && b.getBlock().defaultBlockState().is(BlockTags.LOGS)) n += e.getItem().getCount(); return n; }

    /** Through the item, as a player does it. */
    private void put(BlockPos p, Block block) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(block, 64));
        player.setPos(p.getX() + 3, p.getY() + 1, p.getZ() + 3);
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(p), Direction.UP, p.below(), false));
        if (!level.getBlockState(p).is(block)) throw new IllegalStateException("could not place " + block + " at " + p + ", found " + level.getBlockState(p));
    }

    private void setUp() {
        player.setGameMode(GameType.SURVIVAL);
        for (String id : List.of("elysium_flora:european_beech_old", "elysium_flora:giant_sequoia_old", "elysium_flora:honey_mesquite", "minecraft:fancy_oak", "minecraft:mega_jungle_tree", "minecraft:dark_oak", "elysium_flora:ghost_cypress_mature")) {
            BlockPos p = next(); grow(id, p, 5); int before = logs(p).size(), leaves = all(p, BlockTags.LEAVES).size();
            ItemStack axe = hold(Items.DIAMOND_AXE); long t = System.nanoTime(); cut(p); double ms = (System.nanoTime() - t) / 1e6;
            int wear = axe.getDamageValue();
            later.add(() -> {
                int left = logs(p).size(), drops = dropped(p), green = all(p, BlockTags.LEAVES).size();
                check(id + " comes down whole", left <= before * .05, before + " logs, " + left + " left, " + String.format("%.1f ms", ms));
                check(id + " drops all its wood", drops == before - left, drops);
                check(id + " wears the axe by a quarter", wear == 1 + (before - 1 - left) / 4, wear);
                check(id + " leaves wither", green <= leaves * .05, leaves + " leaves, " + green + " left");
            });
        }
        { BlockPos p = next(); grow("elysium_flora:european_beech_old", p, 9); int n = logs(p).size(); hold(Items.STONE_AXE); player.setShiftKeyDown(true); cut(p); player.setShiftKeyDown(false);
          hold(Items.DIAMOND_PICKAXE); cut(p.above()); later.add(() -> check("sneaking, or a pickaxe, cuts one log", logs(p).size() == n - 2, n + " to " + logs(p).size())); }
        { BlockPos p = next(), q = p.offset(6, 0, 2); grow("elysium_flora:european_beech_old", p, 11); Set<BlockPos> first = new HashSet<>(logs(p)); grow("elysium_flora:european_beech_old", q, 21);
          Set<BlockPos> second = new HashSet<>(logs(p)); second.removeAll(first); hold(Items.STONE_AXE); cut(p);
          later.add(() -> { Set<BlockPos> now = new HashSet<>(logs(p)); long a = first.stream().filter(now::contains).count(), b = second.stream().filter(now::contains).count();
              check("one of two trees with touching crowns", a <= first.size() * .05 && b >= second.size() * .8, "cut " + a + "/" + first.size() + " left, neighbour " + b + "/" + second.size()); }); }
        { BlockPos p = next(); grow("elysium_flora:european_beech_old", p, 31); int n = logs(p).size(); BlockPos q = p.offset(4, 0, 0); while (!level.getBlockState(q.west()).is(BlockTags.LOGS)) q = q.west(); BlockPos post = q; put(post, Blocks.OAK_LOG); put(post.above(), Blocks.OAK_LOG);
          ItemStack axe = hold(Items.IRON_AXE); axe.setDamageValue(axe.getMaxDamage() - 5); cut(p);
          boolean kept = !player.getMainHandItem().isEmpty();
          later.add(() -> { check("logs a player put against the trunk stay", level.getBlockState(post).is(Blocks.OAK_LOG) && level.getBlockState(post.above()).is(Blocks.OAK_LOG) && logs(p).size() <= 2 + n * .05, logs(p).size()); check("a worn axe survives the tree", kept, ""); }); }
        { BlockPos p = next(); cabin(p, true); int n = logs(p).size(); hold(Items.DIAMOND_AXE); cut(p.offset(0, 1, 2)); later.add(() -> check("a cabin built by a player keeps its other logs", logs(p).size() == n - 1, n + " to " + logs(p).size())); }
        { BlockPos p = next(); cabin(p, false); grow("elysium_flora:european_beech_old", p.offset(-3, 0, 3), 41); int n = logs(p).size(); hold(Items.DIAMOND_AXE); cut(p.offset(0, 1, 2)); later.add(() -> check("a ruin's log wall beside a tree stays", logs(p).size() == n - 1, n + " to " + logs(p).size())); }
        { BlockPos p = next(); for (int y = 0; y < 5; y++) put(p.above(y), Blocks.SPRUCE_LOG); put(p.offset(8, 0, 0), Blocks.SPRUCE_LOG); check("placed logs are remembered", "placed by a player".equals(ElysiumTimber.refusal(level, p)), ""); }
        { BlockPos p = next(); grow("elysium_flora:european_beech_old", p, 51); int n = logs(p).size(); player.setGameMode(GameType.CREATIVE); hold(Items.DIAMOND_AXE); cut(p);
          later.add(() -> check("creative: down, no drops", logs(p).size() <= n * .05 && dropped(p) == 0, logs(p).size() + " left, " + dropped(p) + " dropped")); }
        // Clay's case: part of the tree goes, the same blocks come back in the same spots as part of a build, then the rest is felled
        { BlockPos p = next(); grow("elysium_flora:european_beech_old", p, 61); int n = logs(p).size(); List<BlockPos> back = new ArrayList<>();
          for (int y = 1; y < 5; y++) if (level.getBlockState(p.above(y)).is(BlockTags.LOGS)) back.add(p.above(y));
          List<Block> was = back.stream().map(q -> level.getBlockState(q).getBlock()).toList();
          hold(Items.STONE_AXE); player.setShiftKeyDown(true); back.forEach(this::cut); player.setShiftKeyDown(false);
          for (int i = 0; i < back.size(); i++) put(back.get(i), was.get(i));
          BlockPos high = logs(p).stream().filter(q -> q.getY() > back.getLast().getY() && !back.contains(q)).min(Comparator.comparingInt(BlockPos::getY)).get();
          hold(Items.STONE_AXE); cut(high); cut(p);
          later.add(() -> check("logs put back where the tree had them stay", back.size() > 2 && back.stream().allMatch(q -> level.getBlockState(q).is(BlockTags.LOGS)), back.size() + " put back; " + n + " logs to " + logs(p).size())); }
        { BlockPos p = next(); grow("minecraft:fancy_oak", p, 5); level.setBlock(p.west(), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST), 3); level.setBlock(p.west(2), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
          BlockPos strip = p.above(2); level.setBlock(strip, Blocks.STRIPPED_OAK_LOG.defaultBlockState(), 3); BlockPos set = p.offset(10, 0, 0); level.setBlock(set, Blocks.OAK_LOG.defaultBlockState(), 3);
          later.add(() -> { check("a log a piston moved is remembered", level.getBlockState(p.east()).is(BlockTags.LOGS) && "placed by a player".equals(ElysiumTimber.refusal(level, p.east())), level.getBlockState(p.east()));
              check("so is a stripped one, and one set by a command", "placed by a player".equals(ElysiumTimber.refusal(level, strip)) && "placed by a player".equals(ElysiumTimber.refusal(level, set)), ""); }); }
        { BlockPos p = next(); for (int i = 0; i < 40 && logs(p).size() < 4; i++) { level.setBlock(p, Blocks.OAK_SAPLING.defaultBlockState().setValue(SaplingBlock.STAGE, 1), 3); ((SaplingBlock) Blocks.OAK_SAPLING).advanceTree(level, p, level.getBlockState(p), RandomSource.create(i)); }
          int n = logs(p).size(); hold(Items.STONE_AXE); cut(p); later.add(() -> check("a tree grown from a sapling falls", n > 3 && logs(p).isEmpty(), n + " to " + logs(p).size())); }
        { BlockPos p = next(), q = p.above(2); grow("elysium_flora:european_beech_old", p, 71); int n = logs(p).size(); Block was = level.getBlockState(q).getBlock();
          hold(Items.STONE_AXE); player.setShiftKeyDown(true); cut(q); player.setShiftKeyDown(false); put(q, was); hold(Items.STONE_AXE); cut(p.above(8)); cut(p);
          later.add(() -> check("one log put back stays while the rest falls round it", level.getBlockState(q).is(was) && logs(p).size() < n * .2, n + " to " + logs(p).size())); }
    }

    private void cabin(BlockPos p, boolean byHand) {
        if (byHand) player.setGameMode(GameType.CREATIVE);
        for (int y = 0; y < 4; y++) for (int x = 0; x < 6; x++) for (int z = 0; z < 6; z++) {
            if (y < 3 && x > 0 && z > 0 && x < 5 && z < 5) continue;
            BlockPos q = p.offset(x, y, z); Block b = y == 3 ? Blocks.OAK_PLANKS : Blocks.OAK_LOG;
            if (byHand && y < 3) put(q, b); else level.setBlock(q, b.defaultBlockState(), 3);
        }
        player.setGameMode(GameType.SURVIVAL);
    }

    private void again() {
        BlockPos p = plot(12);
        List<BlockPos> back = new ArrayList<>(); BlockPos tree = plot(14); for (int y = 1; y < 5; y++) if (level.getBlockState(tree.above(y)).is(BlockTags.LOGS)) back.add(tree.above(y));
        check("so are logs put back into a tree, and one a piston moved", back.size() > 2 && back.stream().allMatch(q -> "placed by a player".equals(ElysiumTimber.refusal(level, q))) && "placed by a player".equals(ElysiumTimber.refusal(level, plot(15).east())), back.size());
        check("placed logs are remembered after a restart", "placed by a player".equals(ElysiumTimber.refusal(level, p)) && "placed by a player".equals(ElysiumTimber.refusal(level, p.offset(8, 0, 0))), ElysiumTimber.refusal(level, p));
    }
}
