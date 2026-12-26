package dev.elysium.sentry;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code /sentry targets}: every mob any installed mod registers, sorted into what a drone shoots and what it
 * spares, so a new mod's oddities can be spotted. Each is made to ask it, and never added to the world.
 */
final class Targets {
    private Targets() {}

    static int report(CommandSourceStack src) {
        List<String> shot = new ArrayList<>(), spared = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            Entity e = type.create(src.getLevel(), EntitySpawnReason.COMMAND);
            if (!(e instanceof Mob)) continue;
            (Drone.isFairGame(e) ? shot : spared).add(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
        }
        for (var list : List.of(shot, spared)) list.sort(null);
        src.sendSuccess(() -> Component.literal("SHOT (" + shot.size() + "): " + String.join(" ", shot)), false);
        src.sendSuccess(() -> Component.literal("SPARED (" + spared.size() + "): " + String.join(" ", spared)), false);
        return shot.size();
    }
}
