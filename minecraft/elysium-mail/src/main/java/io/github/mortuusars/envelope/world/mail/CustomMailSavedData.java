package io.github.mortuusars.envelope.world.mail;

import io.github.mortuusars.envelope.util.compat.Saved;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.util.PersistentData;
import io.github.mortuusars.mortaar.Platform;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;

public class CustomMailSavedData extends SavedData {
    public static final Codec<CustomMailSavedData> CODEC = CompoundTag.CODEC.xmap(CustomMailSavedData::new, CustomMailSavedData::flush);
    public static final Logger LOGGER = LogUtils.getLogger();

    protected final Map<PersistentData.Type<?>, PersistentData> typedData = new HashMap<>();
    protected final CompoundTag data;

    public CustomMailSavedData(CompoundTag data) {
        this.data = data;
    }

    public CustomMailSavedData() {
        this.data = new CompoundTag();
    }

    public CompoundTag getData() {
        return data;
    }

    /**
     * Gets the tag by ID.<br>
     * Don't forget to call {@link #setDirty()} or {@link #set(Identifier, CompoundTag)} to ensure that changes will be saved.
     * @param location ID of the data.
     */
    public CompoundTag get(Identifier location) {
        return getData().getCompoundOrEmpty(location.toString());
    }

    public void set(Identifier location, CompoundTag data) {
        getData().put(location.toString(), data);
        setDirty();
    }

    @SuppressWarnings("unchecked")
    public <T extends PersistentData> T getOrCreateTyped(PersistentData.Type<T> type) {
        return (T) typedData.computeIfAbsent(type, t -> {
            String key = t.id().toString();
            if (data.contains(key)) {
                RegistryAccess registryAccess = Platform.getCurrentServerOrThrow().registryAccess();
                return t.codec().decode(registryAccess.createSerializationContext(NbtOps.INSTANCE), data.getCompoundOrEmpty(key))
                      .ifError(e -> LOGGER.error("Cannot decode typed data '{}': {}", t, e))
                      .result()
                      .map(p -> (PersistentData) p.getFirst())
                      .orElse(t.constructor().get());
            }

            return t.constructor().get();
        });
    }

    // -- Save / Load

    /** Writes changed typed data back into the tag that gets saved. */
    private CompoundTag flush() {
        RegistryOps<Tag> ops = Platform.getCurrentServerOrThrow().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for (Map.Entry<PersistentData.Type<?>, PersistentData> entry : typedData.entrySet()) {
            if (entry.getValue().isDirty()) {
                try {
                    data.put(entry.getKey().id().toString(), encodeTypedData(entry.getKey(), entry.getValue(), ops));
                    entry.getValue().setDirty(false);
                } catch (Exception e) {
                    LOGGER.error("Cannot encode typed data '{}':", entry.getKey(), e);
                }
            }
        }
        return data.copy();
    }


    public static CustomMailSavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(Saved.type("envelope_mail_data", CustomMailSavedData::new, CODEC));
    }

    @Override
    public boolean isDirty() {
        return super.isDirty() || typedData.values().stream().anyMatch(PersistentData::isDirty);
    }


    @SuppressWarnings("unchecked")
    private <T extends PersistentData> Tag encodeTypedData(PersistentData.Type<T> type, PersistentData data, RegistryOps<Tag> ops) {
        return type.codec().encodeStart(ops, (T)data).getOrThrow();
    }

}
