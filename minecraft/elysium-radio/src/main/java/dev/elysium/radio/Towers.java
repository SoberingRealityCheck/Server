package dev.elysium.radio;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * The towers of a dimension that are on the air, saved with it. A tower goes on working while nobody is near: it is only
 * taken off when its transmitter is seen to have stopped.
 */
public final class Towers extends SavedData {
    private record Entry(BlockPos at, int reach) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("at").forGetter(Entry::at), Codec.INT.fieldOf("reach").forGetter(Entry::reach)).apply(i, Entry::new));
    }
    private static final Codec<Towers> CODEC = Entry.CODEC.listOf().xmap(Towers::new,
            t -> t.reach.entrySet().stream().map(e -> new Entry(e.getKey(), e.getValue())).toList());
    private static final SavedDataType<Towers> TYPE = new SavedDataType<>(ElysiumRadio.id("towers"), Towers::new, CODEC, DataFixTypes.LEVEL);

    private final Map<BlockPos, Integer> reach = new HashMap<>();
    private List<Signal.Tower> list;
    private int[] chains;

    private Towers() {}
    private Towers(List<Entry> of) { for (Entry e : of) reach.put(e.at.immutable(), e.reach); }

    public static Towers of(ServerLevel level) { return level.getDataStorage().computeIfAbsent(TYPE); }

    /** @param far how far it reaches; 0 takes it off the air */
    void set(BlockPos at, int far) {
        Integer before = far <= 0 ? reach.remove(at) : reach.put(at.immutable(), far);
        if (far <= 0 ? before == null : before != null && before == far) return;
        list = null;
        setDirty();
    }

    public int reach(BlockPos at) { return reach.getOrDefault(at, 0); }

    List<Signal.Tower> list() {
        if (list == null) {
            list = new ArrayList<>();
            reach.forEach((p, r) -> list.add(new Signal.Tower(p.getX() + 0.5, p.getZ() + 0.5, r)));
            chains = Signal.chains(list);
        }
        return list;
    }
    int[] chains() { list(); return chains; }
}
