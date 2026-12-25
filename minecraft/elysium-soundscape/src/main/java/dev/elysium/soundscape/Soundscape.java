package dev.elysium.soundscape;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The small sounds between the big ones. Where the player stands decides which voices are awake (ruins, dry open
 * ground); each voice keeps its own random clock, so no two visits sound alike and nothing comes round on a beat.
 *
 * <p>{@code -Delysium.soundscape.force=ruins|arid} pretends to be there and {@code -Delysium.soundscape.log=true}
 * writes every event to the log, for testing outside the atlas world.
 */
public final class Soundscape implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("elysium_soundscape");
    static final boolean TRACE = Boolean.getBoolean("elysium.soundscape.log");
    private static final String FORCE = System.getProperty("elysium.soundscape.force", "");

    private final Ruins ruins = new Ruins();
    private final Grit grit = new Grit();
    private ClientLevel level;
    private boolean inRuins, inDry;
    private int ticks;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (mc.level == null || player == null) { level = null; return; }
        if (mc.isPaused()) return;
        if (mc.level != level) {                 // new world or dimension: nothing queued carries over
            level = mc.level;
            ruins.reset();
            grit.reset();
        }
        if (ticks++ % 20 == 0) look(level, player.blockPosition());
        ruins.tick(mc, level, player, inRuins);
        grit.tick(mc, level, player, inDry);
    }

    private void look(ClientLevel level, BlockPos at) {
        String biome = level.getBiome(at).unwrapKey().map(k -> k.identifier().toString()).orElse("");
        inRuins = FORCE.equals("ruins") || biome.equals("elysium_atlas:ruined_city") || biome.equals("elysium_atlas:drowned_city");
        inDry = FORCE.equals("arid") || Grit.dry(biome);
    }

    /** Ticks until a voice next speaks: random gaps around a mean (often short, now and then long), never under min. */
    static int wait(RandomSource r, int min, int mean) {
        double gap = -Math.log(1 - r.nextDouble()) * (mean - min);
        return min + (int) Math.min(gap, 3.0 * mean);
    }
}
