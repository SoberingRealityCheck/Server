package dev.elysium.wings.client;

import dev.elysium.wings.ElysiumWings;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** The beat of the wings: quiet when holding still, a little higher and louder when climbing. Fades in and out. */
final class Hum extends AbstractTickableSoundInstance {
    static final double HEARD = 24;
    private static final float QUIET = 0.22F, LOUD = 0.42F;
    private final Player player;
    private float in;

    Hum(Player player) {
        super(ElysiumWings.HUM, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.player = player;
        looping = true;
        volume = 0.001F;
        follow();
    }

    private void follow() {
        x = player.getX();
        y = player.getY() + 1.4;
        z = player.getZ();
    }

    @Override
    public boolean canStartSilent() { return true; }

    @Override
    public void tick() {
        in = Mth.approach(in, Flight.hovering(player) ? 1 : 0, 0.12F);
        if (player.isRemoved() || in <= 0) {
            stop();
            return;
        }
        follow();
        float dy = (float) (player.getY() - player.yo);
        float effort = Mth.clamp(0.4F + dy * 1.4F + (float) Math.hypot(player.getX() - player.xo, player.getZ() - player.zo) * 0.4F, 0, 1);
        volume += (in * Mth.lerp(effort, QUIET, LOUD) - volume) * 0.3F;
        pitch += (Mth.lerp(effort, 0.88F, 1.18F) - pitch) * 0.2F;
    }
}
