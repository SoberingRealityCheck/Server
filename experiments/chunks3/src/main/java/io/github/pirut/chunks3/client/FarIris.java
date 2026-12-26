package io.github.pirut.chunks3.client;

import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.platform.Loader;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import kroppeb.stareval.function.Type;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.gl.program.ProgramUniforms;
import net.irisshaders.iris.gl.sampler.GlSampler;
import net.irisshaders.iris.gl.sampler.SamplerHolder;
import net.irisshaders.iris.gl.state.FogMode;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.gl.uniform.DynamicUniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.include.AbsolutePackPath;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.irisshaders.iris.uniforms.builtin.BuiltinReplacementUniforms;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;
import net.irisshaders.iris.uniforms.custom.cached.CachedUniform;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Everything far terrain needs from Iris, which is compiled against but not required: only touch
 * this class once Iris is known to be there (see {@link FarPack#IRIS}), or from a mixin into Iris.
 * Iris ignores a pack's Voxy files; mixins have it read them, define {@code VOXY}, and give the
 * pack's programs far terrain's depth and matrices under Voxy's names.
 */
public final class FarIris {
    /** The pack files Iris should read from each dimension folder along with its own. */
    public static final List<String> FILES = List.of("voxy.json", "voxy_opaque.glsl");

    private static final WeakHashMap<ProgramSet, FarPack.Patch> PATCHES = new WeakHashMap<>();
    private static volatile boolean defined;

    private FarIris() {}

    // Loading the pack ---------------------------------------------------------------------------

    /**
     * Whether the pack about to be compiled gets {@code VOXY}; Distant Horizons has its own path, and
     * packs refuse both. {@code -Dchunks3.far.packVoxy=false} turns it off, leaving far terrain out under a pack.
     */
    public static boolean define() {
        defined = !"false".equals(System.getProperty("chunks3.far.packVoxy"))
                && !Loader.INSTANCE.isModLoaded("distanthorizons") && !Loader.INSTANCE.isModLoaded("voxy");
        return defined;
    }

    /** Called as Iris builds a program set. */
    public static void capture(ProgramSet programs, AbsolutePackPath directory, Function<AbsolutePackPath, String> sources) {
        if (!defined) return;
        try {
            FarPack.Patch patch = FarPack.parse(sources.apply(directory.resolve("voxy_opaque.glsl")), sources.apply(directory.resolve("voxy.json")));
            if (patch == null) return;
            synchronized (PATCHES) { PATCHES.put(programs, patch); }
            Cubic.LOGGER.info("Shader pack folder {} has Voxy code for far terrain (targets {}, scale {})",
                    directory.getPathString(), patch.drawBuffers(), patch.scaleX());
        } catch (RuntimeException failure) {
            Cubic.LOGGER.warn("Could not read the shader pack's Voxy files in {}", directory.getPathString(), failure);
        }
    }

    public static void addSamplers(SamplerHolder samplers) {
        if (!defined) return;
        // Far water goes through the pack's own water shader, so the translucent layer's depth is the opaque one.
        samplers.addDynamicSampler(TextureType.TEXTURE_2D, FarLod::depthTexture, () -> GlSampler.NEAREST, "vxDepthTexOpaque", "vxDepthTexTrans");
    }

    public static void addUniforms(DynamicUniformHolder uniforms) {
        if (!defined) return;
        UniformUpdateFrequency frame = UniformUpdateFrequency.PER_FRAME;
        uniforms.uniform1i(frame, "vxRenderDistance", FarLod::renderDistance)
                .uniformMatrix(frame, "vxProj", () -> update().projection)
                .uniformMatrix(frame, "vxProjInv", () -> update().projectionInverse)
                .uniformMatrix(frame, "vxProjPrev", () -> update().previousProjection)
                .uniformMatrix(frame, "vxModelView", () -> update().modelView)
                .uniformMatrix(frame, "vxModelViewInv", () -> update().modelViewInverse)
                .uniformMatrix(frame, "vxModelViewPrev", () -> update().previousModelView)
                .uniformMatrix(frame, "vxViewProj", () -> update().viewProjection)
                .uniformMatrix(frame, "vxViewProjInv", () -> update().viewProjectionInverse)
                .uniformMatrix(frame, "vxViewProjPrev", () -> update().previousViewProjection);
    }

    /** This frame's matrices, from the game's projection and view as Iris captured them. */
    static FarLod.Matrices update() {
        if (once++ == 0) Cubic.LOGGER.info("pack projection {}", CapturedRenderingState.INSTANCE.getGbufferProjection());
        return FarLod.update(SystemTimeUniforms.COUNTER.getAsInt(), CapturedRenderingState.INSTANCE.getGbufferProjection(),
                CapturedRenderingState.INSTANCE.getGbufferModelView());
    }

    private static int once;

    // Each frame ---------------------------------------------------------------------------------

    static boolean shadowPass() { return ShadowRenderer.ACTIVE; }

    static int mode() {
        if (!Iris.isPackInUseQuick() || pipeline() == null) return FarPack.NONE;
        return current() == null ? FarPack.SKIP : FarPack.PACK;
    }

    @Nullable private static IrisRenderingPipeline pipeline() {
        return Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline pipeline ? pipeline : null;
    }

    /** What programs built for this frame's pack belong to; they are rebuilt when it changes. */
    @Nullable static Object pipelineKey() { return pipeline(); }

    @Nullable static FarPack.Patch current() {
        ShaderPack pack = Iris.getCurrentPack().orElse(null);
        ProgramSet programs = pack == null ? null : pack.getProgramSet(Iris.getCurrentDimension());
        if (programs == null) return null;
        synchronized (PATCHES) { return PATCHES.get(programs); }
    }

    /** A pack's code that doesn't build is dropped: far terrain is left out from the next frame. */
    static void failed(FarPack.Patch patch) {
        synchronized (PATCHES) { PATCHES.values().removeIf(held -> held == patch); }
    }

    @Nullable static Object2IntMap<BlockState> blockIds() { return WorldRenderingSettings.INSTANCE.getBlockStateIds(); }

    /** The GL textures of the pack's targets for opaque terrain, or null when they don't fit the screen. */
    @Nullable static int[] targets(List<Integer> buffers, int width, int height) {
        IrisRenderingPipeline pipeline = pipeline();
        if (pipeline == null) return null;
        var targets = ((io.github.pirut.chunks3.mixin.IrisRenderTargetsAccess) pipeline).chunks3$renderTargets();
        var flipped = pipeline.isBeforeTranslucent ? pipeline.getFlippedAfterPrepare() : pipeline.getFlippedAfterTranslucent();
        int[] textures = new int[buffers.size()];
        for (int output = 0; output < textures.length; output++) {
            int index = buffers.get(output);
            if (index >= targets.getRenderTargetCount()) return null;
            var target = targets.get(index);
            if (target == null || target.getWidth() != width || target.getHeight() != height) return null;
            textures[output] = flipped.contains(index) ? target.getAltTexture() : target.getMainTexture();
        }
        return textures;
    }

    // The pack's jitter ----------------------------------------------------------------------------

    private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /**
     * GLSL for {@code earth_taaOffset()}: declarations of the pack's custom uniforms its
     * {@code taaOffset} body reads, then the function, so far terrain jitters with the rest of the
     * picture and the pack's TAA resolves it.
     */
    static String jitter(@Nullable String body) {
        IrisRenderingPipeline pipeline = pipeline();
        if (body == null || pipeline == null) return "";
        CustomUniforms custom = pipeline.getCustomUniforms();
        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = NAME.matcher(body);
        while (matcher.find()) names.add(matcher.group());
        StringBuilder out = new StringBuilder("#define EARTH_JITTER\n");
        for (String name : names) {
            if (custom.hasVariable(name) && custom.getVariable(name) instanceof CachedUniform uniform) {
                out.append("uniform ").append(glsl(uniform.getType())).append(' ').append(name).append(";\n");
            }
        }
        return out.append("vec2 earth_taaOffset() ").append(body).append('\n').toString();
    }

    private static String glsl(Type type) {
        String name = Type.convert(type).name().toLowerCase(Locale.ROOT);
        return name.endsWith("i") && name.startsWith("vec") ? "i" + name.substring(0, name.length() - 1) : name;
    }

    /** The pack's uniforms on one of far terrain's programs, set the way Iris sets them on its own. */
    record Uniforms(ProgramUniforms uniforms, CustomUniforms custom, Object pass) {
        @Nullable static Uniforms create(int program) {
            IrisRenderingPipeline pipeline = pipeline();
            ShaderPack pack = Iris.getCurrentPack().orElse(null);
            ProgramSet programs = pack == null ? null : pack.getProgramSet(Iris.getCurrentDimension());
            if (pipeline == null || programs == null) return null;
            ProgramUniforms.Builder builder = ProgramUniforms.builder("chunks3 far terrain", program);
            CommonUniforms.addCommonUniforms(builder, pack.getIdMap(), programs.getPackDirectives(),
                    pipeline.getFrameUpdateNotifier(), FogMode.PER_VERTEX);
            CustomUniforms custom = pipeline.getCustomUniforms();
            custom.assignTo(builder);
            BuiltinReplacementUniforms.addBuiltinReplacementUniforms(builder);
            Object pass = new Object();
            custom.mapholderToPass(builder, pass);
            return new Uniforms(builder.buildUniforms(), custom, pass);
        }

        /** The program must be in use. */
        void apply() {
            uniforms.update();
            custom.push(pass);
        }

        void done() { ProgramUniforms.clearActiveUniforms(); }

        void close() { uniforms.removeListeners(); }
    }
}
