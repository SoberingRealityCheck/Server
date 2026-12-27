package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.earth.compat.SeasonView;
import io.github.pirut.chunks3.client.FarSeasons;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Seasons for the far terrain without meshing it again: its faces only carry the number of a look, so the looks are
 * rewritten in place. For that a look that changes belongs to one biome, and the look of a top also to a band of heights and lie of the land.
 */
@Mixin(targets = "io.github.pirut.chunks3.client.FarLooks")
abstract class FarLooksMixin implements SeasonView.Looks, FarSeasons.SnowyLooks {
    @Unique private static final int INTS = 8, NO_BAND = Integer.MIN_VALUE;

    @Shadow private int[] data;
    @Shadow private int count, rebinds;

    @Unique private record Look(BlockState state, int side, Holder<Biome> biome, int band) {}
    @Unique private record Top(BlockState state, Holder<Biome> biome, boolean textured, int band) {}

    @Unique private List<Look> elysium$looks;
    @Unique private Map<Top, Integer> elysium$snowy;
    @Unique private Map<Holder<Biome>, Integer> elysium$biomes;
    @Unique private Object elysium$faces;
    @Unique private int elysium$band;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void elysium$init(CallbackInfo info) {
        elysium$looks = new ArrayList<>();
        elysium$snowy = new java.util.HashMap<>();
        elysium$biomes = new IdentityHashMap<>();
        elysium$band = NO_BAND;
        SeasonView.looks(this);
    }

    /** Biome and band go into the key with the side. */
    @ModifyArg(method = "id", index = 1, at = @At(value = "INVOKE",
            target = "Lio/github/pirut/chunks3/client/FarLooks$Key;<init>(Lnet/minecraft/world/level/block/state/BlockState;IIZ)V"))
    private int elysium$key(int side, @Local(argsOnly = true) BlockState state, @Local(argsOnly = true) Holder<Biome> biome) {
        if (elysium$band == NO_BAND && !FarSeasons.changes(elysium$faces, state, side)) return side;
        int number = elysium$biomes.computeIfAbsent(biome, unused -> elysium$biomes.size() + 1);
        return side | (elysium$band == NO_BAND ? 0 : elysium$band + 4096 & 8191) << 3 | number << 16;
    }

    /** The tint changes with the season, so it is no part of the key. */
    @ModifyArg(method = "id", index = 2, at = @At(value = "INVOKE",
            target = "Lio/github/pirut/chunks3/client/FarLooks$Key;<init>(Lnet/minecraft/world/level/block/state/BlockState;IIZ)V"))
    private int elysium$noTint(int tint) { return 0; }

    @Inject(method = "id", at = @At("HEAD"))
    private void elysium$faces(@Coerce Object faces, BlockState state, Direction side, Holder<Biome> biome, boolean textured, CallbackInfoReturnable<Integer> info) {
        elysium$faces = faces;
    }

    @Inject(method = "id", at = @At("RETURN"))
    private void elysium$note(@Coerce Object faces, BlockState state, Direction side, Holder<Biome> biome, boolean textured, CallbackInfoReturnable<Integer> info) {
        int id = info.getReturnValue();
        if (id != elysium$looks.size()) return;
        elysium$looks.add(new Look(state, side.get3DDataValue(), biome, elysium$band));
        if (elysium$band != NO_BAND) elysium$write(id);
    }

    @Unique private void elysium$write(int id) {
        Look look = elysium$looks.get(id);
        FarSeasons.write(data, id * INTS, elysium$faces, look.state, look.side, look.biome, look.band);
    }

    @Override public synchronized int elysium$snowy(Object faces, BlockState state, Holder<Biome> biome, boolean textured, int band) {
        Top top = new Top(state, biome, textured, band);
        Integer known = elysium$snowy.get(top);
        if (known != null) return known;
        elysium$band = band;
        try {
            int id = FarSeasons.look(this, faces, state, biome, textured);
            elysium$snowy.put(top, id);
            return id;
        } finally {
            elysium$band = NO_BAND;
        }
    }

    @Override public synchronized void elysium$season() {
        if (elysium$faces == null) return;
        FarSeasons.forgetTints(elysium$faces);
        for (int id = 0; id < count; id++) elysium$write(id);
        rebinds++;
    }
}
