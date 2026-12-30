package dev.elysium.earth.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.elysium.earth.compat.JoinedShapes;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Wilder Wild gives walls, fences, stairs and the like nine depths of snow, and joins the snow's shape to the block's each
 * time it is asked. While the game starts it is asked 18 times for each of those states: most of a minute, at every start.
 */
@Mixin(Shapes.class)
abstract class ShapeJoinMixin {
    @WrapMethod(method = "or(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;)Lnet/minecraft/world/phys/shapes/VoxelShape;")
    private static VoxelShape earth$remember(VoxelShape first, VoxelShape second, Operation<VoxelShape> join) {
        JoinedShapes known = JoinedShapes.of(first, second);
        if (known != null) return known.joined();
        VoxelShape joined = join.call(first, second);
        JoinedShapes.keep(first, second, joined);
        return joined;
    }
}
