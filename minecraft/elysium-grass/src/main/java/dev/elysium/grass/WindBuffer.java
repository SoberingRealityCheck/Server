package dev.elysium.grass;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.lwjgl.system.MemoryStack;

/** Wind for Sodium's terrain shader: a small uniform block, and the lines added to its vertex shader. */
public final class WindBuffer {
    public static final String NAME = "u_ElysiumWind";
    private static final int SIZE = 48 + 64 * Tread.MATRICES;
    private static GpuBuffer buffer;

    private WindBuffer() {}

    public static void upload() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var wind = Std140Builder.onStack(stack, SIZE).putVec4(Wind.lie).putVec4(Wind.gust).putVec4(Wind.place);
            for (var prints : Tread.prints) wind.putMat4f(prints);
            var bytes = wind.get();
            if (buffer == null) buffer = RenderSystem.getDevice().createBuffer(() -> "Elysium wind", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, SIZE);
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(), bytes);
        }
    }

    public static GpuBuffer get() {
        if (buffer == null) upload();
        return buffer;
    }

    /**
     * Plants carry each vertex's height in their colour's alpha (see Sway), which
     * is otherwise always 255, so plain blocks skip
     * the wind after one test. If Sodium's shader has changed, it is left alone.
     */
    public static String patch(String source) {
        String at = "vec3 position = _vert_position + translation;", main = "void main() {";
        if (!source.contains(at) || !source.contains(main)) {
            ElysiumGrass.LOG.warn("Sodium's terrain shader has changed; grass stands still while shaders are off");
            return source;
        }
        String wind;
        try (InputStream in = WindBuffer.class.getResourceAsStream("/assets/elysium_grass/shaders/wind.glsl")) {
            wind = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        String block = "\nlayout(std140) uniform " + NAME + " { vec4 elysium_lie; vec4 elysium_gust; vec4 elysium_place; mat4 elysium_prints[" + Tread.MATRICES + "]; };\n" + wind + "\n";
        String move = at + """

                float elysium_height = 25.5 - 25.5 * _vert_color.a;
                if (elysium_height > 0.05 && elysium_height < 2.05) {
                    vec4 sway = elysium_sway(position, elysium_height, elysium_lie, elysium_gust, elysium_place);
                    vec4 tread = vec4(0.0);
                    if (elysium_place.z > 0.5) {
                        vec3 root = position - vec3(0.0, elysium_height, 0.0);
                        for (int i = 0; i < int(elysium_place.z + 3.5) / 4; i++) elysium_tread(tread, root, elysium_prints[i]);
                    }
                    position += elysium_parted(sway.xyz, elysium_height, tread);
                    _vert_color = vec4(_vert_color.rgb * (1.0 + 0.16 * sway.w * min(elysium_height, 1.0)), 1.0);
                }
                """;
        return source.replace(main, block + main).replace(at, move);
    }
}
