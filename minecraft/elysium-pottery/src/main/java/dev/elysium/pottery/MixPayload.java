package dev.elysium.pottery;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A glaze mixed at the bench: how many of each material went in, in the order of {@link Glazing#materials}. */
public record MixPayload(BlockPos bench, byte[] amounts) implements CustomPacketPayload {
    public static final int MOST = 8;
    public static final Type<MixPayload> TYPE = new Type<>(ElysiumPottery.id("mix"));
    public static final StreamCodec<ByteBuf, MixPayload> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, MixPayload::bench, ByteBufCodecs.byteArray(64), MixPayload::amounts, MixPayload::new);
    @Override public Type<MixPayload> type() { return TYPE; }

    public static List<ItemStack> stacks(byte[] amounts) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < amounts.length; i++) for (int n = amounts[i]; n > 0; n--) out.add(new ItemStack(Glazing.materials().get(i)));
        return out;
    }

    /** Takes what went in and a bowl, and gives the glaze; or does nothing if any of it isn't there. */
    void mix(ServerPlayer player) {
        List<Item> all = Glazing.materials();
        int sum = 0;
        if (amounts.length != all.size()) return;
        for (byte n : amounts) { if (n < 0 || n > MOST) return; sum += n; }
        if (sum < 1 || sum > MOST) return;
        var bag = player.getInventory();
        if (!player.hasInfiniteMaterials()) {
            if (count(bag, Items.BOWL) < 1) return;
            for (int i = 0; i < amounts.length; i++) if (count(bag, all.get(i)) < amounts[i]) return;
            take(bag, Items.BOWL, 1);
            for (int i = 0; i < amounts.length; i++) take(bag, all.get(i), amounts[i]);
        }
        ItemStack made = GlazeRecipe.bowl(Glazing.mix(stacks(amounts)));
        player.level().playSound(null, bench, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, .7f, .8f);
        if (!bag.add(made)) player.drop(made, false);
    }

    /** Only from the slots one can see: not what is inside a bundle or a box. */
    public static int count(net.minecraft.world.entity.player.Inventory bag, Item item) {
        int n = 0;
        for (ItemStack s : bag.getNonEquipmentItems()) if (s.is(item)) n += s.getCount();
        return n;
    }
    private static void take(net.minecraft.world.entity.player.Inventory bag, Item item, int n) {
        for (ItemStack s : bag.getNonEquipmentItems()) if (n > 0 && s.is(item)) { int k = Math.min(n, s.getCount()); s.shrink(k); n -= k; }
        bag.setChanged();
    }
}
