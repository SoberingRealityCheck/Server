package dev.elysium.guide;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** A machine's or smithing template's page as one player may see it: only recipes made of things they have held. */
public record WorkshopPage(String id, ItemStack icon, List<Card> cards) {
    /** Droplets in a bucket, the game's fluid unit. */
    public static final int BUCKET = 81000;

    /** Something put in: any one of options. kept: it is not used up. fluid: droplets, with a container for a picture. */
    public record Slot(List<ItemStack> options, int count, boolean kept, int fluid) {}

    /** Something that comes out, with its chance. */
    public record Out(ItemStack stack, float chance, int fluid) {}

    /** One step of an assembly line: the page of the machine that does it and what it adds (-1: nothing). */
    public record Step(String page, int slot) {}

    /** grid holds a slot number or -1 for each cell of a shaped recipe, width cells to a row; empty for others. */
    public record Card(String id, String type, String heat, List<Slot> in, List<Out> out, int width, List<Integer> grid,
                       List<Step> steps, int loops) {}

    void write(RegistryFriendlyByteBuf b) {
        b.writeUtf(id);
        stack(b, icon);
        list(b, cards, c -> {
            b.writeUtf(c.id); b.writeUtf(c.type); b.writeUtf(c.heat);
            list(b, c.in, s -> {
                list(b, s.options, o -> stack(b, o));
                b.writeVarInt(s.count); b.writeBoolean(s.kept); b.writeVarInt(s.fluid);
            });
            list(b, c.out, o -> { stack(b, o.stack); b.writeFloat(o.chance); b.writeVarInt(o.fluid); });
            b.writeVarInt(c.width);
            list(b, c.grid, i -> b.writeVarInt(i + 1));
            list(b, c.steps, s -> { b.writeUtf(s.page); b.writeVarInt(s.slot + 1); });
            b.writeVarInt(c.loops);
        });
    }

    static WorkshopPage read(RegistryFriendlyByteBuf b) {
        return new WorkshopPage(b.readUtf(), stack(b), list(b, x -> new Card(b.readUtf(), b.readUtf(), b.readUtf(),
                list(b, y -> new Slot(list(b, WorkshopPage::stack), b.readVarInt(), b.readBoolean(), b.readVarInt())),
                list(b, y -> new Out(stack(b), b.readFloat(), b.readVarInt())),
                b.readVarInt(), list(b, y -> b.readVarInt() - 1),
                list(b, y -> new Step(b.readUtf(), b.readVarInt() - 1)), b.readVarInt())));
    }

    private static void stack(RegistryFriendlyByteBuf b, ItemStack s) { ItemStack.OPTIONAL_STREAM_CODEC.encode(b, s); }

    private static ItemStack stack(RegistryFriendlyByteBuf b) { return ItemStack.OPTIONAL_STREAM_CODEC.decode(b); }

    static <T> void list(RegistryFriendlyByteBuf b, List<T> l, java.util.function.Consumer<T> each) {
        b.writeVarInt(l.size());
        l.forEach(each);
    }

    static <T> List<T> list(RegistryFriendlyByteBuf b, Function<RegistryFriendlyByteBuf, T> each) {
        int n = b.readVarInt();
        List<T> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(each.apply(b));
        return out;
    }
}
