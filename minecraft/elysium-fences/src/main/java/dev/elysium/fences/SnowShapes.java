package dev.elysium.fences;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Shapes of diagonal fences standing in snow, shared by all kinds of fence while the game starts. Every state asks for its
 * shapes up to twenty times then, and Wilder Wild joins fence and snow anew each time. For 41 kinds that took over five
 * minutes, though all fences have the same shape. Two woods with the same rails and snow now get the same answer.
 */
public final class SnowShapes {
    private static final Map<String, VoxelShape> KNOWN = new HashMap<>();
    /** The diagonal fence state whose shapes are being worked out, and its key. Anything else, the snow it asks about too, goes its own way. */
    private static String filling;
    private static BlockState state;

    private SnowShapes() {}

    public static void begin(BlockState fence) {
        StringBuilder key = new StringBuilder();
        fence.getValues().forEach(v -> {
            Property<?> property = v.property();
            if (!property.getName().equals("waterlogged")) key.append(property.getName()).append('=').append(v.value()).append(',');
        });
        filling = key.toString();
        state = fence;
    }

    public static void end() { state = null; }

    public static VoxelShape known(BlockState asked, String which) {
        return asked != state ? null : KNOWN.get(which + filling);
    }

    public static void learn(BlockState asked, String which, VoxelShape shape) {
        if (asked == state) KNOWN.putIfAbsent(which + filling, shape);
    }
}
