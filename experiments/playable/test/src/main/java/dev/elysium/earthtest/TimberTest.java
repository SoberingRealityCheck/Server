package dev.elysium.earthtest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Cuts generated trees with a dolabra: -Dtimbertest=true with the play and reload boots and the whole pack.
 * -Dtimber.at="x,z x,z" names woods; every tree with a trunk within 24 blocks is tried, up to 12 in each.
 * With -Dtimber.cabin=true, play builds log cabins against trees there, each with part of the trunk cut and put back as a
 * post, and reload cuts the trees beside them. Remove the world's placed_logs.dat in between, and they are from before the mod.
 */
public class TimberTest extends SurvivalTest {
    /** Above Y 2047, where BlockPos.asLong wraps. */
    private static final int HIGH = 5000;
    private static final String DOLABRA = "minecraft:stone_axe[max_damage=3000,tool={rules:[{blocks:\"#minecraft:mineable/axe\",speed:7,correct_for_drops:true}],damage_per_block:1}]";

    @Override boolean wanted() { return Boolean.getBoolean("timbertest"); }

    private List<BlockPos> logs(BlockPos c, int reach, int down, int up) {
        return on(() -> {
            List<BlockPos> out = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(c.offset(-reach, -down, -reach), c.offset(reach, up, reach))) if (level().isLoaded(p) && level().getBlockState(p).is(BlockTags.LOGS)) out.add(p.immutable());
            return out;
        });
    }

    /** Wood with nothing under any of it: what a badly cut tree leaves in the air. */
    private int floating(List<BlockPos> logs) {
        return on(() -> {
            Set<BlockPos> left = new HashSet<>(logs);
            int n = 0;
            while (!left.isEmpty()) {
                List<BlockPos> piece = new ArrayList<>(List.of(left.iterator().next()));
                left.remove(piece.get(0));
                boolean held = false;
                for (int i = 0; i < piece.size(); i++) {
                    BlockState below = level().getBlockState(piece.get(i).below());
                    held |= below.blocksMotion() && !below.is(BlockTags.LOGS) && !below.is(BlockTags.LEAVES);
                    for (BlockPos q : BlockPos.betweenClosed(piece.get(i).offset(-1, -1, -1), piece.get(i).offset(1, 1, 1))) if (left.remove(q)) piece.add(q.immutable());
                }
                if (!held) n += piece.size();
            }
            return n;
        });
    }

    private boolean placed(BlockPos p) { return on(() -> dev.elysium.timber.PlacedLogs.of(level()).has(p)); }

    /** Trunks that no player put there. */
    private List<BlockPos> trunks(BlockPos c) {
        return logs(c, 24, 25, 25).stream().filter(p -> on(() -> level().getBlockState(p.below()).isSolid() && !level().getBlockState(p.below()).is(BlockTags.LOGS)
                && level().getBlockState(p.above()).is(BlockTags.LOGS)) && !placed(p)).toList();
    }

    private BlockPos wood(String place) {
        int x = Integer.parseInt(place.split(",")[0]), z = Integer.parseInt(place.split(",")[1]);
        BlockPos c = new BlockPos(x, on(() -> cubes().generator().surfaceY(x, z)) + 1, z);
        goTo(c);
        until(600, () -> cubes().readyAround(c.offset(30, 0, 30)) && cubes().readyAround(c.offset(-30, 0, -30)));
        for (int had = -1, now; (now = logs(c, 40, 30, 60).size()) != had; had = now) ticks(100);
        return c;
    }

    /** Where the walls of a cabin stand whose corner is one block from a trunk. */
    private static List<BlockPos> cabin(BlockPos trunk) {
        List<BlockPos> out = new ArrayList<>();
        for (int y = 0; y < 4; y++) for (int x = 1; x <= 6; x++) for (int z = 0; z <= 5; z++) if (x == 1 || x == 6 || z == 0 || z == 5) out.add(trunk.offset(x, y, z));
        return out;
    }

    private static final java.nio.file.Path CABINS = java.nio.file.Path.of("cabins.txt");

    private void build(BlockPos c) {
        List<String> lines = new ArrayList<>();
        List<BlockPos> all = new ArrayList<>();
        for (BlockPos trunk : trunks(c)) {
            if (lines.size() == 6) break;
            if (all.stream().anyMatch(p -> p.closerThan(trunk, 12))) continue;
            // the upper trunk goes and comes back as a post of the build: the very block, where the tree had it
            List<BlockPos> again = new ArrayList<>();
            for (int y = 2; y < 5; y++) if (at(trunk.above(y)).is(BlockTags.LOGS)) again.add(trunk.above(y));
            for (BlockPos p : again) on(() -> { BlockState was = level().getBlockState(p); level().setBlock(p, Blocks.AIR.defaultBlockState(), 3); return level().setBlock(p, was, 3); });
            StringBuilder line = new StringBuilder(trunk.getX() + "," + trunk.getY() + "," + trunk.getZ());
            for (BlockPos p : cabin(trunk)) if (on(() -> !level().getBlockState(p).blocksMotion() && level().setBlock(p, (p.getY() % 2 == 0 ? Blocks.OAK_LOG : Blocks.SPRUCE_LOG).defaultBlockState(), 3))) {
                line.append(" ").append(p.getX()).append(",").append(p.getY()).append(",").append(p.getZ());
                all.add(p);
            }
            for (BlockPos p : again) { line.append(" ").append(p.getX()).append(",").append(p.getY()).append(",").append(p.getZ()); all.add(p); }
            on(() -> level().setBlock(trunk.offset(3, 0, 2), Blocks.TORCH.defaultBlockState(), 3));
            lines.add(line.toString());
        }
        try { java.nio.file.Files.write(CABINS, lines); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        check("cabins stand", lines.size() > 1 && all.stream().allMatch(this::placed), lines.size() + " cabins, " + all.size() + " logs, all remembered, though no player put them there");
    }

    private void cabins() throws java.io.IOException {
        List<List<BlockPos>> cabins = java.nio.file.Files.readAllLines(CABINS).stream().map(l -> java.util.Arrays.stream(l.split(" ")).map(w -> {
            String[] v = w.split(",");
            return new BlockPos(Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]));
        }).toList()).toList();
        int logs = 0, known = 0, stood = 0, single = 0, fell = 0;
        for (List<BlockPos> cabin : cabins) {
            BlockPos trunk = cabin.get(0);
            List<BlockPos> walls = cabin.subList(1, cabin.size());
            goTo(trunk);
            until(600, () -> cubes().readyAround(trunk));
            run("gamemode survival");
            logs += walls.size();
            known += (int) walls.stream().filter(this::placed).count();
            int had = logs(trunk, 16, 6, 50).size();
            cut(walls.get(walls.size() / 2));
            ticks(30);
            if (had - logs(trunk, 16, 6, 50).size() == 1) single++;
            cut(trunk);
            ticks(30);
            int gone = had - 1 - logs(trunk, 16, 6, 50).size();
            if (gone > 1) fell++;
            int left = (int) walls.stream().filter(p -> at(p).is(BlockTags.LOGS)).count();
            stood += left;
            log("   " + walls.size() + " wall logs, " + left + " left; the tree beside it lost " + gone);
        }
        check("cabins from before are known", known == logs, known + " of " + logs);
        check("cutting a wall takes one log", single == cabins.size(), single + " of " + cabins.size());
        check("no wall comes down with a tree", stood == logs - cabins.size(), stood + " of " + logs);
        log("   " + fell + " of " + cabins.size() + " trees beside a cabin fell");
    }

    private static boolean wood(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem item && item.getBlock().defaultBlockState().is(BlockTags.LOGS);
    }

    private void cut(BlockPos p) {
        run("item replace entity @s weapon.mainhand with " + DOLABRA);
        long t = System.nanoTime();
        on(() -> player.gameMode.destroyBlock(p));
        long ms = (System.nanoTime() - t) / 1_000_000;
        if (ms > 60) log("   that cut took " + ms + " ms");
    }

    @Override void play() {
        BlockPos spawn = on(() -> level().getRespawnData().pos());
        player = join("Tester");
        until(8000, () -> dev.elysium.timber.PlacedLogs.of(level()).olderFound());
        run("gamemode creative");
        ticks(40);
        for (String place : System.getProperty("timber.at", "").trim().split(" +")) {
            if (place.isEmpty()) continue;
            section("woods at " + place, () -> {
                BlockPos c = wood(place);
                if (Boolean.getBoolean("timber.cabin")) { build(c); return; }
                run("gamemode survival");
                run("effect give @s minecraft:resistance infinite 5 true");
                List<BlockPos> before = logs(c, 40, 30, 60);
                List<BlockPos> older = before.stream().filter(this::placed).toList();
                int air = floating(before), fell = 0, tried = 0;
                log("   " + before.size() + " logs about " + c.toShortString() + ", " + air + " already in the air");
                for (BlockPos p : trunks(c)) {
                    if (tried == 12) break;
                    if (!at(p).is(BlockTags.LOGS)) continue;
                    String wood = GearTest.id(at(p).getBlock());
                    int had = logs(c, 40, 30, 60).size();
                    cut(p);
                    ticks(30);
                    int gone = had - logs(c, 40, 30, 60).size();
                    tried++;
                    if (gone > 1) fell++;
                    log("   " + wood + " at " + p.toShortString() + ": " + gone + " logs, wear " + on(() -> player.getMainHandItem().getDamageValue()));
                }
                List<BlockPos> after = logs(c, 40, 30, 60);
                check("no placed log comes down", older.stream().allMatch(p -> at(p).is(BlockTags.LOGS)), older.size() + " here");
                check("trees come down", tried == 0 || fell >= tried * 0.8, fell + " of " + tried);
                int hanging = floating(after) - air;
                check("little wood left in the air", hanging <= (before.size() - after.size()) * 0.05, hanging + " of " + (before.size() - after.size()) + " cut");
            });
        }
        if (Boolean.getBoolean("timber.cabin") || Boolean.getBoolean("timber.save")) return;
        section("above Y 2047", () -> {
            run("gamemode creative");
            BlockPos p = new BlockPos(spawn.getX() + 40, HIGH, spawn.getZ());
            goTo(p.above(3));
            pad(p, 14, 45);
            on(() -> { for (BlockPos q : BlockPos.betweenClosed(p.offset(-14, -1, -14), p.offset(14, -1, 14))) level().setBlock(q, Blocks.DIRT.defaultBlockState(), 2);
                var key = ResourceKey.create(Registries.CONFIGURED_FEATURE, Identifier.parse("elysium_flora:european_beech_old"));
                return level().registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE).getOrThrow(key).value().place(level(), level().getChunkSource().getGenerator(), RandomSource.create(3), p); });
            int before = logs(p, 14, 3, 40).size();
            run("gamemode survival");
            cut(p);
            ticks(150);
            int left = logs(p, 14, 3, 40).size();
            // the player stands close enough to pick some up
            int drops = on(() -> about(ItemEntity.class, 24, e -> wood(e.getItem())).stream().mapToInt(e -> e.getItem().getCount()).sum()
                    + player.getInventory().getNonEquipmentItems().stream().filter(TimberTest::wood).mapToInt(i -> i.getCount()).sum());
            check("a tree comes down", before > 100 && left < before * 0.05, before + " to " + left);
            check("with all its wood", drops == before - left, drops);
            BlockPos post = post(spawn);
            on(() -> { player.teleportTo(level(), post.getX() + 2.5, post.getY() + 1, post.getZ() + 0.5, Set.of(), 0, 0, true); return null; });
            run("item replace entity @s weapon.mainhand with minecraft:oak_log 64");
            ticks(3);
            on(() -> { player.connection.handleUseItemOn(new net.minecraft.network.protocol.game.ServerboundUseItemOnPacket(net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(post.below()).add(0, 0.5, 0), net.minecraft.core.Direction.UP, post.below(), false), 1)); return null; });
            ticks(3);
            remembered(post);
        });
    }

    private static BlockPos post(BlockPos spawn) { return new BlockPos(spawn.getX() + 50, HIGH, spawn.getZ() + 8); }

    private void remembered(BlockPos post) {
        check("a placed log is remembered", at(post).is(Blocks.OAK_LOG) && on(() -> dev.elysium.timber.PlacedLogs.of(level()).has(post)), at(post));
        check("and one 4096 below it is not", !on(() -> dev.elysium.timber.PlacedLogs.of(level()).has(post.below(4096))), "");
    }

    @Override void reload() {
        BlockPos spawn = on(() -> level().getRespawnData().pos());
        player = join("Tester");
        until(8000, () -> dev.elysium.timber.PlacedLogs.of(level()).olderFound());
        run("gamemode creative");
        run("effect give @s minecraft:resistance infinite 5 true");
        if (Boolean.getBoolean("timber.cabin")) { section("cabins from before", () -> { try { cabins(); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); } }); return; }
        goTo(post(spawn).above(2));
        remembered(post(spawn));
    }
}
