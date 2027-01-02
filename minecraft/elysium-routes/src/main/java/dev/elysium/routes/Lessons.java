package dev.elysium.routes;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What was learned of each airship's controls. Only touched when Create Aeronautics is installed. */
final class Lessons extends SavedData {
    private static final Codec<Lessons> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Helm.Lesson.CODEC).xmap(Lessons::new, o -> o.all);
    private static final SavedDataType<Lessons> TYPE = new SavedDataType<>(ElysiumRoutes.id("airships"), () -> new Lessons(Map.of()), CODEC, DataFixTypes.LEVEL);

    final Map<UUID, Helm.Lesson> all;

    private Lessons(Map<UUID, Helm.Lesson> all) { this.all = new HashMap<>(all); }

    static Lessons of(ServerLevel level) { return level.getDataStorage().computeIfAbsent(TYPE); }
}
