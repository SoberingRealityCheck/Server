package dev.elysium.cloaks.client.mixin;

import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Slot.class)
public interface SlotPlace {
    @Mutable @Final @Accessor("x") void elysium$x(int x);

    @Mutable @Final @Accessor("y") void elysium$y(int y);
}
