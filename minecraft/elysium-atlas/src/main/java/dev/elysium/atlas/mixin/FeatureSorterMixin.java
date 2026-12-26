package dev.elysium.atlas.mixin;

import dev.elysium.atlas.FeatureOrder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Hands the feature sorter lists without ordering loops. See {@link FeatureOrder}. */
@Mixin(FeatureSorter.class)
public abstract class FeatureSorterMixin {
    @ModifyVariable(method = "buildFeaturesPerStep", at = @At("HEAD"), argsOnly = true)
    private static <T> Function<T, List<HolderSet<PlacedFeature>>> elysium_atlas$oneOrder(
            Function<T, List<HolderSet<PlacedFeature>>> features, List<T> sources) {
        List<List<List<PlacedFeature>>> listed = new ArrayList<>(sources.size());
        for (T source : sources) {
            listed.add(features.apply(source).stream()
                    .map(step -> step.stream().map(net.minecraft.core.Holder::value).toList())
                    .toList());
        }
        var ordered = FeatureOrder.resolve(listed);
        if (ordered == null) return features;

        Map<T, List<HolderSet<PlacedFeature>>> replaced = new IdentityHashMap<>();
        for (int i = 0; i < sources.size(); i++) {
            replaced.put(sources.get(i), ordered.get(i).stream()
                    .<HolderSet<PlacedFeature>>map(step -> HolderSet.direct(net.minecraft.core.Holder::direct, step))
                    .toList());
        }
        return source -> {
            var mine = replaced.get(source);
            return mine != null ? mine : features.apply(source);
        };
    }
}
