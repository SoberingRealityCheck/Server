package dev.elysium.flora.test;

import java.util.List;
import java.util.stream.IntStream;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.FilteredText;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Our own woods: saplings grow into their tree, and signs keep what is written on them. -Down.phase=write, then read after a restart. */
public final class OwnWoodTest implements ModInitializer {
    private static final String[] WOODS = {"aspen", "larch", "elm", "beech"};
    private static final String[] FORMS = {"sign", "wall_sign", "hanging_sign", "wall_hanging_sign"};
    private static final int EACH = 12;
    private int passed, failed;

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(this::run);
    }

    private void run(MinecraftServer server) {
        try {
            boolean write = System.getProperty("own.phase", "write").equals("write");
            for (int w = 0; w < WOODS.length; w++) {
                if (write) grow(server.overworld(), WOODS[w], w);
                signs(server.overworld(), WOODS[w], w, write);
            }
        } catch (Throwable t) {
            failed++;
            t.printStackTrace(System.out);
        }
        System.out.println("own: " + passed + " passed, " + failed + " failed");
        server.saveEverything(true, true, true);
        server.halt(false);
    }

    private static Block block(String name) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("elysium_flora", name)).orElseThrow();
    }

    /** Bone meal, as a player gives it, until the sapling is a tree. */
    private void grow(ServerLevel level, String wood, int w) {
        Block sapling = block(wood + "_sapling"), leaves = block(wood + "_leaves"), log = block("thin_" + wood + "_log");
        RandomSource random = RandomSource.create(w);
        int trees = 0, most = 0, least = 999;
        for (int n = 0; n < EACH; n++) {
            BlockPos at = new BlockPos(100 + w * 20, 0, 100 + n * 20);
            while (level.getBlockState(at.below()).isAir()) at = at.below();
            while (!level.getBlockState(at).isAir()) at = at.above();
            level.setBlockAndUpdate(at.below(), Blocks.GRASS_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(at, sapling.defaultBlockState());
            for (int i = 0; i < 200 && level.getBlockState(at).getBlock() instanceof SaplingBlock s; i++)
                if (s.isValidBonemealTarget(level, at, level.getBlockState(at))) s.performBonemeal(level, random, at, level.getBlockState(at));
            int logs = 0, green = 0;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-6, 0, -6), at.offset(6, 24, 6))) {
                BlockState there = level.getBlockState(p);
                if (there.is(log)) logs++;
                if (there.is(leaves)) green++;
            }
            if (level.getBlockState(at).is(log) && logs > 3 && green > 8) trees++;
            most = Math.max(most, logs);
            least = Math.min(least, logs);
        }
        check(trees == EACH, wood + " saplings: " + trees + " of " + EACH + " grew, with " + least + " to " + most + " logs");
    }

    /** Placed from the item by a stand-in player, then written on both sides through the call the writing screen ends in. */
    private void signs(ServerLevel level, String wood, int w, boolean write) {
        FakePlayer player = FakePlayer.get(level);
        player.setGameMode(GameType.CREATIVE);
        for (int f = 0; f < FORMS.length; f++) {
            BlockPos at = new BlockPos(w * 6, 100, f * 6);
            boolean onWall = FORMS[f].startsWith("wall"), hangs = FORMS[f].equals("hanging_sign");
            Direction from = onWall ? Direction.NORTH : hangs ? Direction.UP : Direction.DOWN;
            if (write) {
                level.setBlockAndUpdate(at.relative(from), Blocks.STONE.defaultBlockState());
                player.setPos(at.getX() + .5, at.getY(), at.getZ() + 2.5);
                player.setYRot(180);
                ItemStack item = new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("elysium_flora", wood + "_" + FORMS[f].replace("wall_", ""))).orElseThrow());
                player.setItemInHand(InteractionHand.MAIN_HAND, item);
                Direction face = from.getOpposite();
                player.gameMode.useItemOn(player, level, item, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(at.relative(from)).relative(face, .5), face, at.relative(from), false));
                if (level.getBlockEntity(at) instanceof SignBlockEntity sign) for (boolean front : new boolean[] {true, false}) {
                    sign.setAllowedPlayerEditor(player.getUUID());
                    boolean side = front;
                    sign.updateSignText(player, front, IntStream.range(0, 4).mapToObj(i -> FilteredText.passThrough(line(wood, side, i))).toList());
                }
            }
            String want = "";
            String got = "";
            for (boolean front : new boolean[] {true, false}) for (int i = 0; i < 4; i++) {
                want += line(wood, front, i) + "|";
                if (level.getBlockEntity(at) instanceof SignBlockEntity sign) got += sign.getText(front).getMessage(i, false).getString() + "|";
            }
            check(level.getBlockState(at).is(block(wood + "_" + FORMS[f])) && want.equals(got),
                    wood + " " + FORMS[f] + (write ? " placed and written" : " after a restart") + ": " + level.getBlockState(at).getBlock() + " " + got);
        }
    }

    private static String line(String wood, boolean front, int i) {
        return wood + (front ? " front " : " back ") + i;
    }

    private void check(boolean ok, String what) {
        if (ok) passed++;
        else failed++;
        System.out.println("own: " + (ok ? "ok    " : "FAIL  ") + what);
    }
}
