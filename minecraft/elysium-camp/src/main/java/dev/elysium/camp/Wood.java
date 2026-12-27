package dev.elysium.camp;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The timber of the camp: that of whatever grows thickest about it, so that it belongs to its region. Judged by the
 * leaves first, since the region's trees often borrow another species' bark (a Teton pine stands on an acacia trunk).
 */
record Wood(Block log, Block stripped, Block fence) {
    static Wood about(ServerLevel level, BlockPos spawn) {
        Map<Block, Integer> logs = new HashMap<>(), leaves = new HashMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = -44; x <= 44; x++)
            for (int z = -44; z <= 44; z++) {
                // Only trunks three logs tall: shrubs are built of short, odd timber that is not what grows here.
                Block below = null, middle = null;
                int ground = -12;
                for (int y = -12; y <= 20; y++) {
                    BlockState state = level.getBlockState(pos.setWithOffset(spawn, x, y, z));
                    if (state.canOcclude() && !state.is(BlockTags.LOGS)) ground = y;
                    // Crowns only: leaves near the ground are brush, whichever tree lent it them.
                    if (state.is(BlockTags.LEAVES) && y - ground >= 3) leaves.merge(state.getBlock(), 1, Integer::sum);
                    Block block = state.is(BlockTags.LOGS) ? state.getBlock() : null;
                    if (block != null && block == middle && block == below) logs.merge(block, 1, Integer::sum);
                    below = middle;
                    middle = block;
                }
            }
        // A few stray leaves are no forest: then the trunks decide, and in bare country the climate.
        leaves.values().removeIf(count -> count < 40);
        Wood wood = commonest(leaves);
        if (wood == null) wood = commonest(logs);
        return wood != null ? wood : family(Identifier.withDefaultNamespace(fallback(level.getBiome(spawn).value().getBaseTemperature())));
    }

    /** The timber of the commonest block that has any; a kind with no fence (bushes, some mods' trees) gives way to the next. */
    private static Wood commonest(Map<Block, Integer> found) {
        return found.entrySet().stream()
                .sorted((a, b) -> a.getValue().equals(b.getValue()) ? name(a.getKey()).toString().compareTo(name(b.getKey()).toString()) : b.getValue() - a.getValue())
                .map(e -> family(name(e.getKey())))
                .filter(w -> w != null).findFirst().orElse(null);
    }

    /** For bare country: what a traveller would most likely have carried there. */
    private static String fallback(float temperature) {
        return (temperature < 0.4f ? "spruce" : temperature > 1.4f ? "acacia" : "oak") + "_log";
    }

    private static Identifier name(Block block) { return BuiltInRegistries.BLOCK.getKey(block); }

    private static Wood family(Identifier log) {
        String base = log.getPath().replaceFirst("^(stripped_|thin_|small_|dead_)+", "").replaceFirst("_(log|wood|stem|hyphae|trunk|branch|leaves)$", "");
        Block fence = find(log.getNamespace(), base + "_fence");
        if (fence == null) fence = find("minecraft", base + "_fence");
        if (fence == null) return null;
        String space = name(fence).getNamespace();
        Block trunk = find(space, base + "_log"), stripped = find(space, "stripped_" + base + "_log");
        if (trunk == null) trunk = find(space, base + "_stem");
        if (trunk == null) return null;
        return new Wood(trunk, stripped == null ? trunk : stripped, fence);
    }

    private static Block find(String namespace, String path) {
        Block block = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath(namespace, path));
        return block == Blocks.AIR ? null : block;
    }
}
