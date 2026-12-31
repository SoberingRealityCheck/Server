package dev.elysium.earthtest;

import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.BlockLightEngine;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import net.minecraft.world.level.material.FluidState;

/**
 * -Dearthtest.latelight=true: a glowing block in a section the light engine counts as empty must light up and not stop the server;
 * then quick jumps through fresh Nether, where that happened by itself once.
 */
public final class LateLightTest extends SurvivalTest {
    @Override boolean wanted() { return Boolean.getBoolean("earthtest.latelight"); }

    @Override void play() {
        section("late glowstone", () -> {
            BlockPos lamp = new BlockPos(8, 40, 8);
            BlockLightEngine engine = new BlockLightEngine(new Lamp(lamp));
            engine.propagateLightSources(new ChunkPos(0, 0));
            String broke = null;
            try { engine.runLightUpdates(); } catch (NullPointerException failure) { broke = failure.getMessage(); }
            check("light spreads from a section counted as empty", broke == null, broke);
            if (broke != null) return;
            check("the lamp is at full light", engine.getLightValue(lamp) == 15, engine.getLightValue(lamp));
            check("and lights the next section", engine.getLightValue(lamp.above(10)) == 5, engine.getLightValue(lamp.above(10)));
            engine.updateSectionStatus(SectionPos.of(lamp), true);
            engine.runLightUpdates();
            check("unloading takes its light away again", engine.getDataLayerData(SectionPos.of(lamp)) == null, engine.getLightValue(lamp));
        });
        section("jumps through the Nether", () -> {
            player = join("Tester");
            run("gamemode spectator");
            int jumps = Integer.getInteger("earthtest.jumps.count", 40);
            for (int i = 0; i < jumps; i++) {
                run("execute in minecraft:the_nether run tp @s " + (8636 + i * 170) + " 100 6100");
                ticks(60);
            }
            check("still running after " + jumps + " jumps", true, on(() -> player.blockPosition().toShortString()));
        });
    }

    /** One chunk of air with a single glowstone. */
    private record Lamp(BlockPos at) implements LightChunkGetter, LightChunk {
        @Override public LightChunk getChunkForLighting(int x, int z) { return x == 0 && z == 0 ? this : null; }
        @Override public BlockGetter getLevel() { return this; }
        @Override public void findBlockLightSources(BiConsumer<BlockPos, BlockState> found) { found.accept(at, Blocks.GLOWSTONE.defaultBlockState()); }
        @Override public ChunkSkyLightSources getSkyLightSources() { return null; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) { return (pos.equals(at) ? Blocks.GLOWSTONE : Blocks.AIR).defaultBlockState(); }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public int getHeight() { return 256; }
        @Override public int getMinY() { return 0; }
    }
}
