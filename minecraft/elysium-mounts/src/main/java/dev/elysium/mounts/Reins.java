package dev.elysium.mounts;

import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/** How the player at this computer steers a mount: client/Rider fills it in. On a server it stays empty and nothing changes. */
public interface Reins {
    Reins[] HELD = new Reins[1];

    boolean holds(AbstractHorse mount, Player rider);
    Vec3 input(AbstractHorse mount, Player rider, Vec3 usual);
    Vec2 rotation(AbstractHorse mount, Player rider, Vec2 usual);
    float speed(AbstractHorse mount, Player rider, float usual);
}
