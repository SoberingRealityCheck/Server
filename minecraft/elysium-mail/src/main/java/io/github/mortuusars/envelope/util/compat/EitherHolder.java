package io.github.mortuusars.envelope.util.compat;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;

import java.util.Optional;

/**
 * A registry entry that may be known only by its key, so item default components can name data-driven entries.
 * Stands in for the vanilla class of the same name, which 26.2 no longer has.
 */
public record EitherHolder<T>(Optional<Holder<T>> holder, ResourceKey<T> key) {
    public EitherHolder(Holder<T> holder) {
        this(Optional.of(holder), holder.unwrapKey().orElseThrow());
    }

    public EitherHolder(ResourceKey<T> key) {
        this(Optional.empty(), key);
    }

    public static <T> Codec<EitherHolder<T>> codec(ResourceKey<Registry<T>> registry, Codec<Holder<T>> holderCodec) {
        return Codec.either(holderCodec, ResourceKey.codec(registry))
              .xmap(EitherHolder::fromEither, EitherHolder::asEither);
    }

    public static <T> StreamCodec<RegistryFriendlyByteBuf, EitherHolder<T>> streamCodec(
          ResourceKey<Registry<T>> registry, StreamCodec<RegistryFriendlyByteBuf, Holder<T>> holderCodec) {
        return StreamCodec.composite(ByteBufCodecs.either(holderCodec, ResourceKey.streamCodec(registry)),
              EitherHolder::asEither, EitherHolder::fromEither);
    }

    private static <T> EitherHolder<T> fromEither(Either<Holder<T>, ResourceKey<T>> either) {
        return either.map(EitherHolder::new, EitherHolder::new);
    }

    private Either<Holder<T>, ResourceKey<T>> asEither() {
        return holder.<Either<Holder<T>, ResourceKey<T>>>map(Either::left).orElseGet(() -> Either.right(key));
    }

    public Optional<Holder<T>> unwrap(HolderLookup.Provider registries) {
        return holder.or(() -> registries.lookup(key.registryKey()).flatMap(r -> r.get(key)));
    }
}
