package io.github.mortuusars.envelope.world.mail.dropoff;

import io.github.mortuusars.envelope.util.compat.Saved;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import io.github.mortuusars.envelope.Envelope;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

public class MailDropOffHandlerSavedData extends SavedData {
    public static final Codec<MailDropOffHandlerSavedData> CODEC = CompoundTag.CODEC.xmap(MailDropOffHandlerSavedData::new, d -> d.getData().copy());

    protected final CompoundTag data;

    public MailDropOffHandlerSavedData(CompoundTag data) {
        this.data = data;
    }

    public MailDropOffHandlerSavedData() {
        this.data = new CompoundTag();
    }

    public CompoundTag getData() {
        return data;
    }

    public CompoundTag get(Identifier location) {
        return getData().getCompoundOrEmpty(location.toString());
    }

    public void set(Identifier location, CompoundTag data) {
        getData().put(location.toString(), data);
        setDirty();
    }

    // -- Save / Load

    public static MailDropOffHandlerSavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(Saved.type("envelope_mail_dropoff_handlers", MailDropOffHandlerSavedData::new, CODEC));
    }

}
