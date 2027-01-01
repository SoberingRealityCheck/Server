package dev.elysium.routes;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What a player at a table wants of a mech: this route, and whether to walk it. */
public record OrderPayload(BlockPos table, UUID mech, Route route, boolean go) implements CustomPacketPayload {
    public static final Type<OrderPayload> TYPE = new Type<>(ElysiumRoutes.id("order"));
    public static final StreamCodec<ByteBuf, OrderPayload> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, OrderPayload::table, UUIDUtil.STREAM_CODEC, OrderPayload::mech,
            Route.STREAM, OrderPayload::route, ByteBufCodecs.BOOL, OrderPayload::go, OrderPayload::new);
    @Override public Type<OrderPayload> type() { return TYPE; }
}
