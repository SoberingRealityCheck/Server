package dev.elysium.routes;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/** One mech or airship as a table shows it: {@code legs} is {@link #SHIP} for an airship. {@code name} is empty for one nobody has named; {@code turned} is where it faces, in degrees as a player's. */
public record Piece(UUID id, String name, int legs, int x, int y, int z, int turned, Route route, int next, int state, List<Integer> way) {
    public static final Codec<Piece> CODEC = RecordCodecBuilder.create(i -> i.group(UUIDUtil.CODEC.fieldOf("id").forGetter(Piece::id), Codec.STRING.fieldOf("name").forGetter(Piece::name),
            Codec.INT.fieldOf("legs").forGetter(Piece::legs), Codec.INT.fieldOf("x").forGetter(Piece::x), Codec.INT.fieldOf("y").forGetter(Piece::y), Codec.INT.fieldOf("z").forGetter(Piece::z), Codec.INT.fieldOf("turned").forGetter(Piece::turned),
            Route.CODEC.fieldOf("route").forGetter(Piece::route), Codec.INT.fieldOf("next").forGetter(Piece::next), Codec.INT.fieldOf("state").forGetter(Piece::state),
            Codec.INT.listOf().fieldOf("way").forGetter(Piece::way)).apply(i, Piece::new));

    public static final int SHIP = -1;

    /** Whether it has come to the end of its route, in the air or on the ground. */
    public boolean done() { return doing() == March.State.ARRIVED || doing() == March.State.LANDING || doing() == March.State.LANDED || doing() == March.State.NO_GROUND; }
    public March.State doing() { return March.State.values()[Math.floorMod(state, March.State.values().length)]; }
}
