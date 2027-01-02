package io.github.pirut.chunks3;

import io.github.pirut.chunks3.gen.CubeGenerator;
import io.github.pirut.chunks3.platform.Loader;
import io.github.pirut.chunks3.util.Sums;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * A name for everything that decides how land comes out: the mods, the datapacks and the generator's map. Land made under
 * another name may differ; see {@link io.github.pirut.chunks3.gen.Explored}. Taking two alike for different costs a little
 * time and changes nothing, so anything in doubt counts. {@code -Dchunks3.edition=NAME} sets it, for tests.
 */
public final class Edition {
    private Edition() {}

    public static String of(MinecraftServer server, CubeGenerator generator) {
        String set = System.getProperty("chunks3.edition");
        if (set != null) return set;
        List<String> parts = new ArrayList<>(Loader.INSTANCE.mods());
        parts.addAll(server.getPackRepository().getSelectedIds());
        Path packs = server.getWorldPath(LevelResource.DATAPACK_DIR);
        if (Files.isDirectory(packs)) parts.add(Sums.of(packs));
        parts.add(generator.edition());
        CRC32 sum = new CRC32();
        sum.update(String.join("\n", parts).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return Long.toHexString(sum.getValue()) + (generator.edition().isEmpty() ? "" : " " + generator.edition());
    }
}
