package io.github.mortuusars.envelope.world.item.component;

import com.google.common.collect.Lists;
import com.mojang.serialization.Codec;
import io.github.mortuusars.envelope.Envelope;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.RecipeInput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public final class PackageContents implements RecipeInput, TooltipComponent {
    public static final int SLOTS = 6;

    public static final Codec<PackageContents> CODEC = ExtraCodecs.optionalEmptyMap(ItemStackTemplate.CODEC).listOf(0, SLOTS)
            .xmap(PackageContents::written, PackageContents::write);
    public static final StreamCodec<RegistryFriendlyByteBuf, PackageContents> STREAM_CODEC = ItemStack.OPTIONAL_STREAM_CODEC
            .apply(ByteBufCodecs.list(SLOTS))
            .map(PackageContents::new, PackageContents::getItemsTrimmed);

    public static final PackageContents EMPTY = new PackageContents(Collections.emptyList());

    /** Null until first asked for: loot tables and recipes are read before items have their components, when no stack can be made yet. */
    private @Nullable List<ItemStack> items;
    private List<Optional<ItemStackTemplate>> written = List.of();

    private PackageContents() {
    }

    private static PackageContents written(List<Optional<ItemStackTemplate>> items) {
        PackageContents contents = new PackageContents();
        contents.written = items;
        return contents;
    }

    private static List<Optional<ItemStackTemplate>> write(PackageContents contents) {
        if (contents.items == null) return contents.written;
        return contents.getItemsTrimmed().stream()
              .map(item -> item.isEmpty() ? Optional.<ItemStackTemplate>empty() : Optional.of(ItemStackTemplate.fromNonEmptyStack(item)))
              .toList();
    }

    public PackageContents(List<ItemStack> items) {
        this.items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < Math.min(items.size(), SLOTS); i++) {
            this.items.set(i, items.get(i));
        }
    }

    public PackageContents(Container container) {
        this.items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < Math.min(container.getContainerSize(), SLOTS); i++) {
            this.items.set(i, container.getItem(i));
        }
    }

    public static PackageContents of(ItemStack stack) {
        return stack.getOrDefault(Envelope.DataComponents.PACKAGE_CONTENTS, EMPTY);
    }

    // --

    public boolean isEmpty() {
        return this == EMPTY || getItems().isEmpty() || getItems().stream().allMatch(ItemStack::isEmpty);
    }

    public int size() {
        return SLOTS;
    }

    /**
     * Items should not be modified. Use {@link PackageContents#copyItems()} if modification is needed.
     */
    public List<ItemStack> getItems() {
        if (items == null) {
            List<ItemStack> made = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
            for (int i = 0; i < written.size(); i++) {
                made.set(i, written.get(i).map(ItemStackTemplate::create).orElse(ItemStack.EMPTY));
            }
            items = made;
        }
        return items;
    }

    /**
     * Items without trailing empty stacks.
     * <br>
     * Items should not be modified. Use {@link PackageContents#copyItems()} if modification is needed.
     */
    public List<ItemStack> getItemsTrimmed() {
        List<ItemStack> list = new ArrayList<>(getItems());
        for (int i = list.size() - 1; i >= 0; i--) {
            if (!list.get(i).isEmpty()) {
                break;
            }
            list.remove(i);
        }
        return list;
    }

    /**
     * Item should not be modified. Copy the stack if modification is needed.
     */
    public @NotNull ItemStack getItem(int index) {
        return index < size() ? getItems().get(index) : ItemStack.EMPTY;
    }

    /**
     * Returned item can be modified safely.
     */
    public @NotNull ItemStack copyItem(int index) {
        return getItem(index).copy();
    }

    /**
     * Returned items can be modified safely.
     */
    public List<ItemStack> copyItems() {
        return Lists.transform(getItems(), ItemStack::copy);
    }

    // --

    @SuppressWarnings("deprecation")
    public boolean equals(Object another) {
        return this == another ||
              (another instanceof PackageContents packageContents
                    && ItemStack.listMatches(getItems(), packageContents.getItems()));
    }

    @SuppressWarnings("deprecation")
    public int hashCode() {
        return ItemStack.hashStackList(getItems());
    }

    public String toString() {
        return "PackageContents" + getItems();
    }

    // --

    public static boolean canHold(ItemStack stack) {
        return stack.getItem().canFitInsideContainerItems() && !stack.is(Envelope.Tags.Items.CANNOT_BE_PACKAGED);
    }
}
