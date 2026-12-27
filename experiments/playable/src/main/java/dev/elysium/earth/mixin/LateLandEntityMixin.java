package dev.elysium.earth.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.elysium.earth.LateLand;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

/** One creature that asks about late land skips its own tick, not everyone's. */
@Mixin(Level.class)
abstract class LateLandEntityMixin {
    @WrapMethod(method = "guardEntityTick")
    private <T extends Entity> void elysium$tickEntity(Consumer<T> tick, T entity, Operation<Void> guarded) {
        if (((Level) (Object) this).isClientSide()) guarded.call(tick, entity);
        else LateLand.tick(() -> guarded.call(tick, entity));
    }
}
