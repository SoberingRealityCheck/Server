package dev.elysium.camp;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Saved with the world: the spawn points that have their camp, and every player's satchel. */
final class Record extends SavedData {
    private static final Codec<Record> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.listOf().fieldOf("camps").forGetter(r -> r.camps),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, ItemStack.OPTIONAL_CODEC.listOf()).fieldOf("satchels").forGetter(r -> r.satchels)
    ).apply(i, Record::new));
    private static final SavedDataType<Record> TYPE = new SavedDataType<>(ElysiumCamp.id("camps"), Record::new, CODEC, DataFixTypes.LEVEL);

    private final List<BlockPos> camps = new ArrayList<>();
    private final Map<UUID, List<ItemStack>> satchels = new HashMap<>();

    private Record() {}

    private Record(List<BlockPos> camps, Map<UUID, List<ItemStack>> satchels) {
        this.camps.addAll(camps);
        this.satchels.putAll(satchels);
    }

    static Record of(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(TYPE); }

    /** Whether a spawn point already has a camp nearby. */
    boolean covered(BlockPos spawn, int within) {
        return camps.stream().anyMatch(c -> Math.hypot((double) c.getX() - spawn.getX(), (double) c.getZ() - spawn.getZ()) <= within);
    }

    void built(BlockPos spawn) {
        camps.add(spawn.immutable());
        setDirty();
    }

    List<ItemStack> held(UUID player) { return satchels.get(player); }

    void keep(UUID player, List<ItemStack> items) {
        satchels.put(player, items);
        setDirty();
    }
}
