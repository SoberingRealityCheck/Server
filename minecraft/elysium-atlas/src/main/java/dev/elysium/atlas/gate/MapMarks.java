package dev.elysium.atlas.gate;

import dev.elysium.atlas.ElysiumAtlas;
import dev.elysium.atlas.site.Sites;
import folk.sisby.surveyor.landmark.Landmark;
import folk.sisby.surveyor.landmark.WorldLandmarks;
import folk.sisby.surveyor.landmark.component.LandmarkComponentTypes;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * Marks on the map everyone shares (elysium_map, if it is there): a gate once it is woken, in both worlds, and a warp
 * tower once somebody has come near it. The drawings are textures/atlas/marker/gate and warp_tower, found by the marks' ids.
 */
public final class MapMarks {
    private static final boolean MAP = FabricLoader.getInstance().isModLoaded("elysium_map");
    /** Blocks from which a warp tower is marked. */
    private static final int NEAR = 1000;

    private MapMarks() {}

    /**
     * Marks a woken gate, or corrects its mark.
     *
     * @param tear where its tear is in the overworld, or null while only the neighbourhood is known
     */
    static void gate(MinecraftServer server, Gates.Gate gate, BlockPos tear, BlockPos halt) {
        if (!MAP) return;
        String id = "gate/" + gate.haltX() + "/" + gate.haltZ();
        Component name = Component.translatable("map.elysium_atlas.gate");
        if (tear != null) Marks.put(server.overworld(), id, tear, name, true);
        else Marks.put(server.overworld(), id, new BlockPos(gate.x(), 0, gate.z()), name, false);
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether != null) Marks.put(nether, id, halt, name, true);
    }

    public static void towers(MinecraftServer server) {
        if (!MAP) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.level().dimension() != Level.OVERWORLD) continue;
            for (Sites.Spot s : Sites.spots()) {
                if (Math.hypot(s.x() - player.getX(), s.z() - player.getZ()) > NEAR) continue;
                Marks.put(server.overworld(), "warp_tower/" + s.x() + "/" + s.z(), new BlockPos(s.x(), 0, s.z()), Component.translatable("map.elysium_atlas.warp_tower"), false);
            }
        }
    }

    /** Everything that touches the map's classes, so that they are only looked for when it is there. */
    private static final class Marks {
        /** @param exact whether the position may replace one marked before */
        static void put(ServerLevel level, String path, BlockPos pos, Component name, boolean exact) {
            WorldLandmarks marks = WorldLandmarks.of(level);
            if (marks == null) return;
            Identifier id = Identifier.fromNamespaceAndPath(ElysiumAtlas.MOD_ID, path);
            Landmark old = marks.get(WorldLandmarks.GLOBAL, id);
            if (old != null && (!exact || pos.equals(old.get(LandmarkComponentTypes.POS)))) return;
            marks.put(Landmark.global(id, b -> b.add(LandmarkComponentTypes.POS, pos).add(LandmarkComponentTypes.NAME, name)));
        }
    }
}
