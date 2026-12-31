package dev.elysium.fences.mixin;

import java.util.Collection;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Diagonal Fences only takes fences with exactly vanilla's five properties. Wilder Wild adds a sixth, the snow lying round
 * the post, to every fence in the game, so without this no fence qualifies and the mod silently does nothing.
 */
@Pseudo
@Mixin(targets = "fuzs.diagonalblocks.common.api.v2.block.type.DiagonalBlockTypeImpl", remap = false)
abstract class DiagonalBlockTypeMixin {
    @Redirect(method = "isTarget", at = @At(value = "INVOKE", target = "Ljava/util/Collection;size()I"))
    private int elysium$countWithoutSnow(Collection<Property<?>> properties) {
        return (int) properties.stream().filter(p -> !p.getName().equals("snow_layers")).count();
    }

    @Shadow @Final private Class<? extends Block> targetType;

    /**
     * Has fences work as the mod's walls do: a fence with no diagonal rail is the ordinary block (which keeps its snow), new
     * fences reach out to ordinary ones, and there is no switching between the two by sneaking.
     */
    public boolean supportsOriginalBlockState() {
        return targetType == FenceBlock.class;
    }
}
