package dev.elysium.guide;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;

/** What the workshop pages rest on, saved with the player: everything held so far, and the machines met. */
public record Learned(List<String> held, List<String> seen) {
    static final Learned NOTHING = new Learned(List.of(), List.of());
    static final Codec<Learned> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().fieldOf("held").forGetter(Learned::held),
            Codec.STRING.listOf().fieldOf("seen").forGetter(Learned::seen)
    ).apply(i, Learned::new));
}
