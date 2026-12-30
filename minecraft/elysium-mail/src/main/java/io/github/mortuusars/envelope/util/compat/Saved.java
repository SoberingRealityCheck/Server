package io.github.mortuusars.envelope.util.compat;

import com.mojang.serialization.Codec;
import io.github.mortuusars.envelope.Envelope;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.function.Supplier;

public final class Saved {
    private Saved() {
    }

    public static <T extends SavedData> SavedDataType<T> type(String name, Supplier<T> constructor, Codec<T> codec) {
        String path = name.startsWith("envelope_") ? name.substring("envelope_".length()) : name;
        return new SavedDataType<>(Envelope.resource(path), constructor, codec, DataFixTypes.LEVEL);
    }
}
