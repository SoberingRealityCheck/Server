package dev.elysium.guide;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What one player has discovered, saved with the player on the server and copied to their own client.
 * species maps a species id to the ecoregion it was first recorded in, parts to what else has been learned of it (bits of
 * {@link Study}). id names this save's photo folder.
 */
public record Progress(String id, Map<String, Integer> species, List<Integer> regions, Map<String, Integer> parts) {
    public static final Codec<Progress> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("id").forGetter(Progress::id),
            Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("species").forGetter(Progress::species),
            Codec.INT.listOf().fieldOf("regions").forGetter(Progress::regions),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("parts", Map.of()).forGetter(Progress::parts)
    ).apply(i, Progress::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, Progress> STREAM = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public static Progress fresh() { return new Progress(UUID.randomUUID().toString(), Map.of(), List.of(), Map.of()); }

    public Progress withSpecies(String sid, int eco) {
        Map<String, Integer> m = new LinkedHashMap<>(species);
        m.put(sid, eco);
        return new Progress(id, m, regions, parts);
    }

    public Progress withRegion(int eco) {
        List<Integer> l = new ArrayList<>(regions);
        l.add(eco);
        return new Progress(id, species, l, parts);
    }

    public int parts(String sid) { return parts.getOrDefault(sid, 0); }

    public Progress withParts(String sid, int bits) {
        Map<String, Integer> m = new LinkedHashMap<>(parts);
        m.merge(sid, bits, (a, b) -> a | b);
        return new Progress(id, species, regions, m);
    }
}
