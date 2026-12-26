package io.github.pirut.chunks3test.cubic;

import io.github.pirut.chunks3.gen.CubeGenerator;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;

/** Opens the Teton generator, whose class is private to this package while it lives in the Chunks3 test mod. */
public final class TetonDoor {
    private TetonDoor() {}

    public static CubeGenerator open(ServerLevel level) {
        return new TetonGenerator(level.getSeed(), level.registryAccess().lookupOrThrow(Registries.BIOME));
    }
}
