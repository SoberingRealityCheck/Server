package dev.elysium.mounts.mixin;

import dev.elysium.mounts.Deck;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets an animal the player rides walk on a ship (Deck.free). Any animal: camels and striders under the game's own controls stood still too. */
@Mixin(value = Entity.class, priority = 2000)
abstract class DeckMixin {
    @Unique private Object elysium$ship;

    @Unique
    private boolean elysium$ridden() {
        Entity e = (Entity) (Object) this;
        return e instanceof LivingEntity && e.level().isClientSide() && Minecraft.getInstance().player != null && Minecraft.getInstance().player.getVehicle() == e && e.isLocalInstanceAuthoritative();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void elysium$free(CallbackInfo ci) { elysium$ship = elysium$ridden() ? Deck.free((Entity) (Object) this) : null; }

    @Inject(method = "tick", at = @At("RETURN"))
    private void elysium$keep(CallbackInfo ci) {
        if (elysium$ship != null && elysium$ridden()) Deck.keep((Entity) (Object) this, elysium$ship);
        elysium$ship = null;
    }
}
