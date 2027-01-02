package dev.elysium.walkers;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** What walkers say to people: small pictures, smoke and sounds, and no sentences. The pictures are letters of a font of their own (tools/gen_assets.py draws them). */
public final class Signs {
    public static final char CRAB = 'c', TURN = 't', HEIGHT = 'h', LEAN = 'l', LEG = 'g', WHEEL = 'w', LOST = 'x', BUILD = 'b';
    private static final Style FONT = Style.EMPTY.withFont(new FontDescription.Resource(ElysiumWalkers.id("signs")));

    private Signs() { }

    public static MutableComponent of(char sign) { return Component.literal(String.valueOf(sign)).withStyle(FONT); }
    /** A dial with its needle on this gear. */
    public static MutableComponent gear(int gear) { return of((char) ('0' + gear)); }

    /** That won't work, and this is the block it is about. */
    static void wrong(Level level, BlockPos at) {
        if (!(level instanceof ServerLevel server)) return;
        Vec3 p = Vec3.atCenterOf(at);
        server.sendParticles(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 14, 0.4, 0.4, 0.4, 0.01);
        level.playSound(null, at, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.8F, 0.7F);
    }
}
