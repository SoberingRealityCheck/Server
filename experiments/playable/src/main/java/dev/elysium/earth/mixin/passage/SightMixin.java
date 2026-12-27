package dev.elysium.earth.mixin.passage;

import dev.elysium.earth.passage.Sight;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
abstract class SightMixin implements Sight {
    @Shadow public abstract void updatePlayers(List<ServerPlayer> players);

    @Override public void elysium$look(List<ServerPlayer> players) { updatePlayers(players); }
}
