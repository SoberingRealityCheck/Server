package io.github.pirut.chunks3.fabric;

import io.github.pirut.chunks3.platform.Loader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/** {@link Loader} on Fabric. */
public final class FabricModLoader implements Loader {
    @Override public String name() { return "fabric"; }

    @Override public boolean isModLoaded(String modId) { return FabricLoader.getInstance().isModLoaded(modId); }

    @Override public boolean hasClass(String className) {
        String path = className.replace('.', '/') + ".class";
        for (ModContainer mod : FabricLoader.getInstance().getAllMods())
            if (mod.findPath(path).isPresent()) return true;
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        return loader != null && loader.getResource(path) != null;
    }

    @Override public Path gameDir() { return FabricLoader.getInstance().getGameDir(); }

    /** Our own mods are rebuilt without a new version number, so what is in a jar that makes land counts too. */
    @Override public List<String> mods() {
        List<String> found = new ArrayList<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId(), line = id + " " + mod.getMetadata().getVersion().getFriendlyString();
            boolean ours = id.equals("chunks3") || id.startsWith("elysium");
            if (!ours && !id.equals("minecraft") && mod.findPath("data").map(FabricModLoader::makesLand).orElse(false) == false) continue;
            if (ours && mod.getOrigin().getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH)
                for (Path path : mod.getOrigin().getPaths()) line += " " + io.github.pirut.chunks3.util.Sums.of(path);
            found.add(line);
        }
        found.sort(null);
        return found;
    }

    private static boolean makesLand(Path data) {
        try (var spaces = java.nio.file.Files.list(data)) {
            return spaces.anyMatch(space -> java.nio.file.Files.isDirectory(space.resolve("worldgen")));
        } catch (java.io.IOException unreadable) { return true; }
    }

    @Override public boolean isClient() { return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT; }

    /** Mods declaring a {@code frex_flawless_frames} entrypoint, which takes the switch. */
    @Override @SuppressWarnings({"unchecked", "rawtypes"})
    public List<FlawlessRequester> flawlessFrameRequesters() {
        List<FlawlessRequester> found = new ArrayList<>();
        for (var entry : FabricLoader.getInstance().getEntrypointContainers("frex_flawless_frames", Consumer.class)) {
            Consumer<Function<String, Consumer<Boolean>>> accept = entry.getEntrypoint();
            found.add(new FlawlessRequester(entry.getProvider().getMetadata().getId(), accept));
        }
        return found;
    }
}
