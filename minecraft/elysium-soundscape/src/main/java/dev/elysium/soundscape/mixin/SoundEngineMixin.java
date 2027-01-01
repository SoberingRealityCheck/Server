package dev.elysium.soundscape.mixin;

import com.google.common.collect.Multimap;
import dev.elysium.soundscape.SteadyMusic;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngineExecutor;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(SoundEngine.class)
abstract class SoundEngineMixin implements SteadyMusic.Reloadable {
    @Shadow @Final private static Logger LOGGER;
    @Shadow @Final private static Set<Identifier> ONLY_WARN_ONCE;
    @Shadow private boolean loaded;
    @Shadow @Final private SoundBufferLibrary soundBuffers;
    @Shadow @Final private SoundEngineExecutor executor;
    @Shadow @Final private ChannelAccess channelAccess;
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    @Shadow @Final private Multimap<SoundSource, SoundInstance> instanceBySource;
    @Shadow @Final private List<TickableSoundInstance> tickingSounds;
    @Shadow @Final private Map<SoundInstance, Integer> queuedSounds;
    @Shadow @Final private Map<SoundInstance, Integer> soundDeleteTime;
    @Shadow @Final private List<TickableSoundInstance> queuedTickableSounds;
    @Shadow @Final private List<Sound> preloadQueue;

    @Unique
    private static boolean elysium$music(SoundInstance sound) {
        // Streamed only: other sounds play from the buffers that a reload throws away.
        return (sound.getSource() == SoundSource.MUSIC || sound.getSource() == SoundSource.RECORDS)
            && sound.getSound() != null && sound.getSound().shouldStream();
    }

    @Override
    public boolean elysium$reloadAroundMusic() {
        if (!loaded) return false;
        Set<ChannelAccess.ChannelHandle> kept = Collections.newSetFromMap(new IdentityHashMap<>());
        instanceToChannel.forEach((sound, handle) -> { if (elysium$music(sound) && !handle.isStopped()) kept.add(handle); });
        if (kept.isEmpty()) return false;

        // What SoundEngine.stopAll does, for everything else. Sounds must be gone before their buffers are.
        ONLY_WARN_ONCE.clear();
        executor.submit(() -> ((SteadyMusic.Channels) channelAccess).elysium$releaseAllBut(kept)).join();
        instanceToChannel.values().removeIf(handle -> !kept.contains(handle));
        soundDeleteTime.keySet().retainAll(instanceToChannel.keySet());
        instanceBySource.values().retainAll(instanceToChannel.keySet());
        tickingSounds.removeIf(sound -> !instanceToChannel.containsKey(sound));
        queuedSounds.clear();
        queuedTickableSounds.clear();
        soundBuffers.clear();
        soundBuffers.preload(preloadQueue).thenRun(preloadQueue::clear);
        LOGGER.info("Sounds reloaded, music kept playing");
        return true;
    }
}
