package io.github.pirut.chunks3.client;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.far.Far;
import java.nio.ByteBuffer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.system.MemoryStack;

/**
 * Far terrain's own depth buffer under a shader pack, offered to the pack the way Voxy offers its
 * far terrain: the pack reads it as {@code vxDepthTexOpaque} with the projection {@code vxProj}.
 * The pack is told of plain OpenGL depth ({@code vxProj}), but both textures here are reversed like
 * the game's own, cleared to 0 with nearer greater, so far terrain is drawn with
 * {@link #drawProjection} rather than the pack's matrix. Render thread only.
 */
final class FarLod {
    /** Far terrain's near plane under a pack, in blocks. */
    private static final float NEAR = 8.0F;
    /** The texture unit the far shader reads the game's depth on. */
    static final int GAME_DEPTH_UNIT = 6;

    /** GLSL the pack's far shader starts with: the reversed depth {@link #depthTexture} holds, at a distance along the view. */
    static String depthGlsl() {
        return "float earth_storedDepth(float d) { const float near = " + NEAR + ", far = " + FarRenderer.DEPTH_FAR
                + "; return clamp(near * (far - d) / (d * (far - near)), 1e-9, 1.0); }\n";
    }


    /** This frame's matrices for the pack's programs, and last frame's. */
    static final class Matrices {
        final Matrix4f projection = new Matrix4f(), projectionInverse = new Matrix4f(), previousProjection = new Matrix4f();
        final Matrix4f modelView = new Matrix4f(), modelViewInverse = new Matrix4f(), previousModelView = new Matrix4f();
        final Matrix4f viewProjection = new Matrix4f(), viewProjectionInverse = new Matrix4f(), previousViewProjection = new Matrix4f();
        private final Matrix4f game = new Matrix4f();
        private int frame = Integer.MIN_VALUE;
        private boolean seen;
    }

    private static final Matrices MATRICES = new Matrices();

    /** The depth far terrain tests against, and the copy of it the pack reads (see {@link #depthTexture}). */
    private static int zbuffer, depth, width, height, framebuffer;
    private static int gameDepthSampler;
    private static int drawnFrom, attachments;
    private static final int[] viewport = new int[4];
    private static boolean blend;
    private static int cover, coverArray;
    /** The part of the targets the pack draws in, from the corner. */
    private static int drawnWidth, drawnHeight;
    /** Water's scratch: a colour texture with the game's depth after the water. */
    private static int after, afterBuffer;
    private static int afterWidth, afterHeight, waterBuffer, vao, merge, copy, restore;
    private static boolean waterFailed;

    private FarLod() {}

    static Matrices update(int frame, Matrix4fc game, @Nullable Matrix4fc view) {
        Matrices m = MATRICES;
        if (frame == m.frame) return m;
        m.frame = frame;
        if (m.seen) {
            m.previousProjection.set(m.projection);
            m.previousModelView.set(m.modelView);
            m.previousViewProjection.set(m.viewProjection);
        }
        float far = FarRenderer.DEPTH_FAR;
        m.game.set(game);
        m.projection.set(game).m22((far + NEAR) / (NEAR - far)).m32(2.0F * far * NEAR / (NEAR - far));
        m.projection.invert(m.projectionInverse);
        if (view != null) m.modelView.set(view);
        m.modelView.invert(m.modelViewInverse);
        m.projection.mul(m.modelView, m.viewProjection);
        m.viewProjection.invert(m.viewProjectionInverse);
        if (!m.seen) {
            // A zero "previous" matrix would reproject the pack's history to NaN, which never clears.
            m.seen = true;
            m.previousProjection.set(m.projection);
            m.previousModelView.set(m.modelView);
            m.previousViewProjection.set(m.viewProjection);
        }
        return m;
    }

    /**
     * The projection far terrain itself is drawn with: the pack's, but with reversed depth, which its depth test
     * keeps the greatest of. Drawn with the pack's own matrix the farthest face won, and hills covered the trees
     * in front of them. The game sets clip space to 0..1 where the driver can and leaves it at -1..1 where it can't.
     */
    static Matrix4f drawProjection(Matrices m) {
        float far = FarRenderer.DEPTH_FAR;
        Matrix4f drawn = new Matrix4f(m.projection);
        return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()
                ? drawn.m22(NEAR / (far - NEAR)).m32(far * NEAR / (far - NEAR))
                : drawn.m22(-m.projection.m22()).m32(-m.projection.m32());
    }

    /** Far terrain's reach in chunks, which packs fog and fade it by. */
    static int renderDistance() {
        if (ClientCubeWorld.current() == null) return Minecraft.getInstance().options.getEffectiveRenderDistance();
        return (int) Math.ceil(Far.reach() / 16.0F);
    }

    /**
     * The texture the pack reads far terrain's depth from, or 0 before the first {@link #prepare}. It is
     * a colour texture the far shader writes its depth to, not the depth buffer it tests against. It
     * holds reversed depth, 1 near and 0 far, like the game's own from 26.2: Iris rewrites every read a
     * pack makes of it (its DepthTransformer knows Voxy's names) to one minus what is stored. Iris asks while it binds a pass's samplers, where making a texture upsets the pass, so this only
     * hands it out.
     */
    static int depthTexture() {
        return depth;
    }

    /** Makes the textures the size of the game's targets and empties them, ahead of far terrain's draw. */
    static void prepare() {
        RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (depth == 0 || target.width != width || target.height != height) resize(target.width, target.height);
        else clear();
    }

    private static void resize(int w, int h) {
        if (depth != 0) {
            GL11C.glDeleteTextures(depth);
            GL11C.glDeleteTextures(zbuffer);
        }
        if (framebuffer == 0) framebuffer = GL30C.glGenFramebuffers();
        width = w;
        height = h;
        zbuffer = texture(GL30C.GL_DEPTH_COMPONENT32F, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT, w, h);
        depth = texture(GL30C.GL_R32F, GL11C.GL_RED, GL11C.GL_FLOAT, w, h);
        clear();
    }

    private static int texture(int internal, int format, int type, int w, int h) {
        int bound = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        int made = GL11C.glGenTextures();
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, made);
        GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, internal, w, h, 0, format, type, (ByteBuffer) null);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
        // Complete without mipmaps, whatever sampler object is left on its unit.
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL12C.GL_TEXTURE_MAX_LEVEL, 0);
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, bound);
        return made;
    }

    /** Empties far terrain's depth: all far. */
    static void clear() {
        if (depth == 0) return;
        int bound = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, framebuffer);
        GL30C.glFramebufferTexture2D(GL30C.GL_DRAW_FRAMEBUFFER, GL30C.GL_DEPTH_ATTACHMENT, GL11C.GL_TEXTURE_2D, zbuffer, 0);
        GL30C.glFramebufferTexture2D(GL30C.GL_DRAW_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL11C.GL_TEXTURE_2D, depth, 0);
        GL20C.glDrawBuffers(GL30C.GL_COLOR_ATTACHMENT0);
        boolean scissor = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
        GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
        GlStateManager._depthMask(true);
        GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
        GL30C.glClearBufferfv(GL11C.GL_DEPTH, 0, new float[] {0.0F});
        GL30C.glClearBufferfv(GL11C.GL_COLOR, 0, new float[] {0.0F, 0.0F, 0.0F, 0.0F});
        if (scissor) GL11C.glEnable(GL11C.GL_SCISSOR_TEST);
        GL30C.glFramebufferTexture2D(GL30C.GL_DRAW_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL11C.GL_TEXTURE_2D, 0, 0);
        GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, bound);
    }

    private static int gameDepth() {
        return ((GlTexture) Minecraft.getInstance().gameRenderer.mainRenderTarget().getDepthTexture()).glId();
    }

    /**
     * Points far terrain's draw at the pack's targets and far terrain's own depth, at the size the
     * pack renders at, with its depth filled in wherever the game drew, so far terrain stays behind that.
     * False when the pack's targets can't be used; nothing is then changed.
     */
    static boolean beginDraw(FarPack.Patch patch) {
        int[] targets = FarIris.targets(patch.drawBuffers(), width, height);
        if (targets == null) return false;
        drawnFrom = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);
        GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, framebuffer);
        GL30C.glFramebufferTexture2D(GL30C.GL_DRAW_FRAMEBUFFER, GL30C.GL_DEPTH_ATTACHMENT, GL11C.GL_TEXTURE_2D, zbuffer, 0);
        // The pack's outputs, then far terrain's own copy of its depth (see FarShaders#packFragment).
        attachments = targets.length + 1;
        int[] buffers = new int[attachments];
        for (int i = 0; i < attachments; i++) {
            buffers[i] = GL30C.GL_COLOR_ATTACHMENT0 + i;
            GL30C.glFramebufferTexture2D(GL30C.GL_DRAW_FRAMEBUFFER, buffers[i], GL11C.GL_TEXTURE_2D, i < targets.length ? targets[i] : depth, 0);
        }
        GL20C.glDrawBuffers(GL11C.GL_NONE);
        GL11C.glViewport(0, 0, Math.round(width * patch.scaleX()), Math.round(height * patch.scaleY()));
        // A pixel more, for a pack that rounds up.
        drawnWidth = Math.min(width, (int) Math.ceil(width * patch.scaleX()) + 1);
        drawnHeight = Math.min(height, (int) Math.ceil(height * patch.scaleY()) + 1);
        // A pack's targets hold encoded data, which blending would mangle.
        blend = GL11C.glIsEnabled(GL11C.GL_BLEND);
        GL11C.glDisable(GL11C.GL_BLEND);
        bind(GAME_DEPTH_UNIT, gameDepth());
        int program = GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM), array = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
        if (cover == 0) {
            cover = GlShaders.link(FULL_SCREEN, COVER, "far terrain cover");
            coverArray = GL30C.glGenVertexArrays();
        }
        GlStateManager._glUseProgram(cover);
        GL20C.glUniform1i(GL20C.glGetUniformLocation(cover, "earth_Game"), GAME_DEPTH_UNIT);
        GL30C.glBindVertexArray(coverArray);
        GlStateManager._disableCull();
        GlStateManager._depthFunc(GL11C.GL_ALWAYS);
        GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, 3);
        GlStateManager._enableCull();
        GL30C.glBindVertexArray(array);
        GlStateManager._glUseProgram(program);
        unbind(GAME_DEPTH_UNIT);
        GlStateManager._depthFunc(GL11C.GL_GEQUAL);
        GL20C.glDrawBuffers(buffers);
        return true;
    }

    static void endDraw() {
        for (int i = 0; i < attachments; i++) {
            GL30C.glFramebufferTexture2D(GL30C.GL_DRAW_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0 + i, GL11C.GL_TEXTURE_2D, 0, 0);
        }
        GL20C.glDrawBuffers(GL11C.GL_NONE);
        if (blend) GL11C.glEnable(GL11C.GL_BLEND);
        GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, drawnFrom);
        GL11C.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
    }

    private static void bind(int unit, int texture) {
        if (gameDepthSampler == 0) {
            gameDepthSampler = GL33C.glGenSamplers();
            GL33C.glSamplerParameteri(gameDepthSampler, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
            GL33C.glSamplerParameteri(gameDepthSampler, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
        }
        int active = Gl.activeTexture();
        GlStateManager._activeTexture(GL13C.GL_TEXTURE0 + unit);
        previous[unit] = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        previousSampler[unit] = GL11C.glGetInteger(GL33C.GL_SAMPLER_BINDING);
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, texture);
        GL33C.glBindSampler(unit, gameDepthSampler);
        GlStateManager._activeTexture(active);
    }

    private static final int[] previous = new int[16], previousSampler = new int[16];

    private static void unbind(int unit) {
        int active = Gl.activeTexture();
        GlStateManager._activeTexture(GL13C.GL_TEXTURE0 + unit);
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, previous[unit]);
        GL33C.glBindSampler(unit, previousSampler[unit]);
        GlStateManager._activeTexture(active);
    }

    // Far water ------------------------------------------------------------------------------------

    private static final String FULL_SCREEN = """
            #version 330 core
            void main() { gl_Position = vec4(vec2((gl_VertexID << 1) & 2, gl_VertexID & 2) * 2.0 - 1.0, 0.0, 1.0); }
            """;
    /** The nearest depth there is wherever the game drew, so far terrain never covers it (reversed: the game clears to 0). */
    private static final String COVER = """
            #version 330 core
            uniform sampler2D earth_Game;
            void main() {
                if (texelFetch(earth_Game, ivec2(gl_FragCoord.xy), 0).r <= 0.0) discard;
                gl_FragDepth = 1.0;
            }
            """;
    /** Far terrain's stored depth in the game's projection. Both are reversed. */
    private static final String GAME_DEPTH = """
            #version 330 core
            uniform sampler2D earth_Far;
            // Near and far planes: far terrain's own near, the game's near, and the far they share.
            uniform vec3 earth_Planes;
            float gameDepth(float stored) {
                float far = earth_Planes.z;
                float distance = earth_Planes.x * far / (stored * (far - earth_Planes.x) + earth_Planes.x);
                return earth_Planes.y * (far - distance) / (distance * (far - earth_Planes.y));
            }
            """;
    /** Lays far terrain's depth in the game's, which a depth test keeps wherever the game drew something nearer. */
    private static final String MERGE = GAME_DEPTH + """
            void main() {
                float stored = texelFetch(earth_Far, ivec2(gl_FragCoord.xy), 0).r;
                if (stored <= 0.0) discard;
                gl_FragDepth = gameDepth(stored);
            }
            """;
    /** Copies the game's depth to a colour texture, as {@link #RESTORE} can't read the depth it writes. */
    private static final String COPY = """
            #version 330 core
            uniform sampler2D earth_Game;
            out float earth_copy;
            void main() { earth_copy = texelFetch(earth_Game, ivec2(gl_FragCoord.xy), 0).r; }
            """;
    /**
     * Takes far terrain's depth out again, leaving what the water wrote. Water on a pixel is nearer than its bed by at
     * least {@link FarRenderer}'s lift, 1.5e-5 of the distance; the same depth worked out twice, or stored in 24 bits,
     * differs by less than the margin here.
     */
    private static final String RESTORE = GAME_DEPTH + """
            uniform sampler2D earth_After;
            void main() {
                ivec2 at = ivec2(gl_FragCoord.xy);
                float stored = texelFetch(earth_Far, at, 0).r;
                if (stored <= 0.0) discard;
                float laid = gameDepth(stored);
                if (abs(texelFetch(earth_After, at, 0).r - laid) > laid * 4e-6 + EARTH_STEP) discard;
                gl_FragDepth = 0.0;
            }
            """;

    /**
     * Lays far terrain's depth into the game's while far water draws, so hills hide the water behind
     * them; {@link #endWater} takes it out again. False when it can't, and far water is then left out.
     */
    static boolean beginWater() {
        if (waterFailed || depth == 0) return false;
        try {
            if (merge == 0) {
                merge = GlShaders.link(FULL_SCREEN, MERGE, "far water depth merge");
                copy = GlShaders.link(FULL_SCREEN, COPY, "far water depth copy");
                restore = GlShaders.link(FULL_SCREEN, RESTORE.replace("EARTH_STEP", depthStep()), "far water depth restore");
                vao = GL30C.glGenVertexArrays();
                waterBuffer = GL30C.glGenFramebuffers();
            }
        } catch (IllegalStateException failure) {
            waterFailed = true;
            Cubic.LOGGER.warn("Far water is left out under shader packs: its depth pass failed to build", failure);
            return false;
        }
        fullScreen(merge, gameDepth(), FarIris.update());
        return true;
    }

    static void endWater() {
        if (after == 0 || afterWidth != width || afterHeight != height) {
            if (after != 0) GL11C.glDeleteTextures(after);
            if (afterBuffer == 0) afterBuffer = GL30C.glGenFramebuffers();
            afterWidth = width;
            afterHeight = height;
            after = texture(GL30C.GL_R32F, GL11C.GL_RED, GL11C.GL_FLOAT, width, height);
        }
        int game = gameDepth();
        fullScreen(copy, game, MATRICES);
        fullScreen(restore, game, MATRICES);
    }

    /** Two steps of the game's depth buffer when it holds whole numbers; a float one needs no such margin. */
    private static String depthStep() {
        int bound = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, gameDepth());
        int format = GL11C.glGetTexLevelParameteri(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_TEXTURE_INTERNAL_FORMAT);
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, bound);
        return format == GL30C.GL_DEPTH_COMPONENT32F || format == GL30C.GL_DEPTH32F_STENCIL8 ? "0.0" : "1.2e-7";
    }

    /** One pass over what the pack draws: into the game's depth, or out of it for {@link #copy}. */
    private static void fullScreen(int program, int game, Matrices m) {
        int draw = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING), used = GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM);
        int array = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING), func = GL11C.glGetInteger(GL11C.GL_DEPTH_FUNC);
        boolean test = GL11C.glIsEnabled(GL11C.GL_DEPTH_TEST), cull = GL11C.glIsEnabled(GL11C.GL_CULL_FACE);
        boolean scissor = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
        int[] port = new int[4];
        GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, port);
        boolean copying = program == copy;
        GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, copying ? afterBuffer : waterBuffer);
        if (copying) GL30C.glFramebufferTexture2D(GL30C.GL_DRAW_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL11C.GL_TEXTURE_2D, after, 0);
        else GL30C.glFramebufferTexture2D(GL30C.GL_DRAW_FRAMEBUFFER, GL30C.GL_DEPTH_ATTACHMENT, GL11C.GL_TEXTURE_2D, game, 0);
        GL20C.glDrawBuffers(copying ? GL30C.GL_COLOR_ATTACHMENT0 : GL11C.GL_NONE);
        GlStateManager._glUseProgram(program);
        GL30C.glBindVertexArray(vao);
        GL11C.glViewport(0, 0, drawnWidth, drawnHeight);
        GL11C.glDisable(GL11C.GL_CULL_FACE);
        GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
        GlStateManager._enableDepthTest();
        GlStateManager._depthFunc(program == merge ? GL11C.GL_GREATER : GL11C.GL_ALWAYS);
        GlStateManager._depthMask(true);
        boolean blending = GL11C.glIsEnabled(GL11C.GL_BLEND);
        GL11C.glDisable(GL11C.GL_BLEND);
        if (copying) GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
        bind(0, copying ? game : depth);
        if (copying) GL20C.glUniform1i(GL20C.glGetUniformLocation(program, "earth_Game"), 0);
        else {
            GL20C.glUniform1i(GL20C.glGetUniformLocation(program, "earth_Far"), 0);
            // The game's near plane, from its projection's third column.
            float near = m.game.m32() / (m.game.m22() - 1.0F);
            GL20C.glUniform3f(GL20C.glGetUniformLocation(program, "earth_Planes"), NEAR, near, FarRenderer.DEPTH_FAR);
        }
        if (program == restore) {
            bind(1, after);
            GL20C.glUniform1i(GL20C.glGetUniformLocation(program, "earth_After"), 1);
        }
        GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, 3);
        if (program == restore) unbind(1);
        unbind(0);
        if (blending) GL11C.glEnable(GL11C.GL_BLEND);
        GlStateManager._depthFunc(func);
        if (!test) GlStateManager._disableDepthTest();
        if (cull) GL11C.glEnable(GL11C.GL_CULL_FACE);
        if (scissor) GL11C.glEnable(GL11C.GL_SCISSOR_TEST);
        GL30C.glBindVertexArray(array);
        GlStateManager._glUseProgram(used);
        GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, draw);
        GL11C.glViewport(port[0], port[1], port[2], port[3]);
        Gl.invalidate();
    }
}
