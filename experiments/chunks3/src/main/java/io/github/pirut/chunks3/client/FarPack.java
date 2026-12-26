package io.github.pirut.chunks3.client;

import io.github.pirut.chunks3.platform.Loader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * How far terrain goes with shader packs: not at all when the pack has no Voxy code or the Voxy
 * path is off, its default ({@link FarIris#define}; drawn anyway, far terrain corrupted the picture), else through the pack's {@code voxy_opaque.glsl}, the way
 * Voxy draws its own. This class is safe without Iris; {@link FarIris} holds everything that needs it.
 */
public final class FarPack {
    static final boolean IRIS = Loader.INSTANCE.hasClass("net.irisshaders.iris.Iris");

    /** No shader pack: draw as usual. */
    static final int NONE = 0;
    /** A pack far terrain can't be drawn with: leave it out. */
    static final int SKIP = 1;
    /** A pack with Voxy code: draw through it into {@link FarLod}'s depth. */
    static final int PACK = 2;

    /**
     * A pack's Voxy code for one dimension: the fragment code, the body of the GLSL function giving
     * its TAA jitter (or null), the share of the screen it renders at, and the colortex numbers its
     * outputs go to.
     */
    record Patch(String fragment, @Nullable String taaOffset, float scaleX, float scaleY, List<Integer> drawBuffers) {}

    private static final Pattern COMMENTS = Pattern.compile("/\\*.*?\\*/|//[^\n]*", Pattern.DOTALL);
    private static final Pattern TAA_OFFSET = Pattern.compile("\"taaOffset\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern DRAW_BUFFERS = Pattern.compile("\"opaqueDrawBuffers\"\\s*:\\s*\\[([\\d\\s,]*)\\]");
    private static final Pattern SCALE = Pattern.compile("\"renderScale\"\\s*:\\s*\\[\\s*([\\d.]+)f?\\s*,\\s*([\\d.]+)f?\\s*\\]");

    private FarPack() {}

    /** True while Iris draws the pack's shadow map, which far terrain takes no part in. */
    static boolean shadowPass() { return IRIS && FarIris.shadowPass(); }

    static int mode() { return IRIS ? FarIris.mode() : NONE; }

    /** A patch from the pack's two files, both preprocessed with the pack's settings, or null when unusable. */
    @Nullable static Patch parse(@Nullable String fragment, @Nullable String settings) {
        if (fragment == null || fragment.isBlank() || settings == null) return null;
        String json = COMMENTS.matcher(settings).replaceAll(" ");
        Matcher buffers = DRAW_BUFFERS.matcher(json);
        if (!buffers.find()) return null;
        List<Integer> targets = new ArrayList<>();
        for (String entry : buffers.group(1).split(",")) {
            if (!entry.isBlank()) targets.add(Integer.parseInt(entry.trim()));
        }
        if (targets.isEmpty()) return null;
        Matcher jitter = TAA_OFFSET.matcher(settings);
        Matcher scale = SCALE.matcher(json);
        boolean scaled = scale.find();
        return new Patch(fragment, jitter.find() ? jitter.group(1).trim() : null,
                scaled ? Float.parseFloat(scale.group(1)) : 1.0F, scaled ? Float.parseFloat(scale.group(2)) : 1.0F, List.copyOf(targets));
    }
}
