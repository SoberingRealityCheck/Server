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

/** Every walker's orders in a dimension, by the name its connector block keeps. */
public final class Orders extends SavedData {
    private static final Codec<Orders> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, March.CODEC).xmap(Orders::new, o -> o.all);
    private static final SavedDataType<Orders> TYPE = new SavedDataType<>(ElysiumRoutes.id("orders"), () -> new Orders(Map.of()), CODEC, DataFixTypes.LEVEL);

    final Map<UUID, March> all;

    private Orders(Map<UUID, March> all) { this.all = new HashMap<>(all); }

    public static Orders of(ServerLevel level) { return level.getDataStorage().computeIfAbsent(TYPE); }
}
