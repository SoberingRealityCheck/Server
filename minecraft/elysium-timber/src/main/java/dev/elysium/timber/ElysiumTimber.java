package dev.elysium.timber;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;

/**
 * Cutting one log of a tree with an axe brings the whole tree down. Sneaking cuts the one log. Works on any tree already
 * standing, since nothing is stored about trees: TreeShape reads them from their wood and leaves. Logs that did
 * not grow are remembered (PlacedLogs) and never fall.
 */
public final class ElysiumTimber implements ModInitializer {
    private static List<TreeShape.Bare> bare;

    /** Found just before the cut log goes, while the tree is still whole. All on the server thread. */
    private record Cut(ServerLevel level, BlockPos pos, TreeShape.Found tree) {}
    private static Cut cut;

    @Override
    public void onInitialize() {
        bare = readBare();
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
            cut = null;
            if (level instanceof ServerLevel server && player instanceof ServerPlayer && !player.isShiftKeyDown()
                    && player.getMainHandItem().is(ItemTags.AXES) && state.is(BlockTags.LOGS) && !PlacedLogs.of(server).has(pos) && !PlacedLogs.of(server).looking()) {
                BlockPos at = pos.immutable();
                cut = new Cut(server, at, TreeShape.find(new WorldCells(server, at), bare));
            }
            return true;
        });
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
            Cut now = cut;
            cut = null;
            if (!(level instanceof ServerLevel server)) return;
            if (now != null && now.level() == server && now.pos().equals(pos) && now.tree().logs().length > 1) {
                Felling.start(server, (ServerPlayer) player, now.pos(), now.tree().logs());
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Felling.tick();
            if (server.getTickCount() % 100 == 0) server.getAllLevels().forEach(PlacedLogs::keep);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> Felling.finish());
    }

    /** Null when the log at pos may fall with its tree, or why not. For tests. */
    public static String refusal(ServerLevel level, BlockPos pos) {
        if (PlacedLogs.of(level).has(pos)) return "placed by a player";
        if (PlacedLogs.of(level).looking()) return "still looking for older logs";
        TreeShape.Found f = TreeShape.find(new WorldCells(level, pos), bare);
        return f.tree() ? null : f.why();
    }

    static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_timber", path); }

    private static List<TreeShape.Bare> readBare() {
        try (InputStream in = ElysiumTimber.class.getResourceAsStream("/elysium_timber/bare_trees.txt")) {
            return BareTrees.read(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
