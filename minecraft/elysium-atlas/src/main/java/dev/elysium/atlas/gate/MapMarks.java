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

/**
 * Marks on the map everyone shares (elysium_map, if it is there): woken gates, their halts in the Nether, and warp towers,
 * each only once somebody has been so close that it was loaded. The charcoal map draws them itself; elsewhere the drawings
 * are textures/atlas/marker/gate and warp_tower, found by the marks' ids.
 */
public final class MapMarks {
    private static final boolean MAP = FabricLoader.getInstance().isModLoaded("elysium_map");

    private MapMarks() {}

    /** Marks one end of a woken gate, by its tear, if that is loaded. */
    static void gate(ServerLevel level, Gates.Gate gate, BlockPos tear) {
        if (MAP && level.isLoaded(tear)) Marks.put(level, "gate/" + gate.haltX() + "/" + gate.haltZ(), tear, Component.translatable("map.elysium_atlas.gate"));
    }

    /** Marks the warp towers whose feet are loaded. */
    public static void towers(MinecraftServer server) {
        if (!MAP || server.getPlayerList().getPlayers().isEmpty()) return;
        for (Sites.Site s : Sites.stations()) {
            BlockPos foot = new BlockPos(s.centreX(), s.baseY(), s.centreZ());
            if (server.overworld().isLoaded(foot)) Marks.put(server.overworld(), "warp_tower/" + s.centreX() + "/" + s.centreZ(), foot, Component.translatable("map.elysium_atlas.warp_tower"));
        }
    }

    /** Everything that touches the map's classes, so that they are only looked for when it is there. */
    private static final class Marks {
        static void put(ServerLevel level, String path, BlockPos pos, Component name) {
            WorldLandmarks marks = WorldLandmarks.of(level);
            if (marks == null) return;
            Identifier id = Identifier.fromNamespaceAndPath(ElysiumAtlas.MOD_ID, path);
            Landmark old = marks.get(WorldLandmarks.GLOBAL, id);
            if (old != null && pos.equals(old.get(LandmarkComponentTypes.POS))) return;
            marks.put(Landmark.global(id, b -> b.add(LandmarkComponentTypes.POS, pos).add(LandmarkComponentTypes.NAME, name)));
        }
    }
}
