package dev.elysium.camp;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Saved with the world: the spawn points that have their camp, and where each camp's barrel stands. */
final class Record extends SavedData {
    private static final Codec<Record> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.listOf().fieldOf("camps").forGetter(r -> r.camps),
            BlockPos.CODEC.listOf().fieldOf("barrels").forGetter(r -> r.barrels)
    ).apply(i, Record::new));
    private static final SavedDataType<Record> TYPE = new SavedDataType<>(ElysiumCamp.id("camps"), Record::new, CODEC, DataFixTypes.LEVEL);

    private final List<BlockPos> camps = new ArrayList<>(), barrels = new ArrayList<>();

    private Record() {}

    private Record(List<BlockPos> camps, List<BlockPos> barrels) {
        this.camps.addAll(camps);
        this.barrels.addAll(barrels);
    }

    static Record of(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(TYPE); }

    /** Whether a spawn point already has a camp nearby. */
    boolean covered(BlockPos spawn, int within) {
        return camps.stream().anyMatch(c -> Math.hypot((double) c.getX() - spawn.getX(), (double) c.getZ() - spawn.getZ()) <= within);
    }

    void built(BlockPos spawn, BlockPos barrel) {
        camps.add(spawn.immutable());
        if (barrel != null) barrels.add(barrel);
        setDirty();
    }

    boolean holds(BlockPos pos) { return barrels.contains(pos); }
}
