package io.github.pirut.chunks3.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.opengl.GlBuffer;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL31C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.system.MemoryUtil;

/**
 * The opaque layers of near cubes in a few big vertex buffers, so that a pass is a handful of multi-draw calls instead of
 * one or more calls for each cube, each with a uniform of its own: on a Mac under a shader pack those took most of the
 * render thread's time in the driver. Vertices count from an anchor shared by all cubes for four kilometres around, which
 * single precision still has to a four-thousandth of a block. {@code -Dchunks3.cubes.pages=false} gives each layer its
 * own buffer and draws again. Everything here runs on the render thread.
 */
final class CubePages {
    static final boolean ON = !"false".equals(System.getProperty("chunks3.cubes.pages"));
    private static final int ANCHOR = 12;
    /** Quads in a page: 8 MB, or some 20 in a shader pack's wider format. */
    private static final int QUADS = 1 << 16;

    private static final class Page {
        final int stride;
        final GpuBuffer buffer;
        final FarArenaRanges ranges;
        /** Whether the game keeps it mapped for good, as it does where the driver lets it: not on a Mac. */
        private final boolean mapped;

        Page(int stride, int quads) {
            this.stride = stride;
            buffer = RenderSystem.getDevice().createBuffer(() -> "Chunks3 cubes", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_WRITE, (long) quads * 4 * stride);
            ranges = new FarArenaRanges(quads);
            GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, ((GlBuffer) buffer).handle());
            mapped = GL15C.glGetBufferParameteri(GL31C.GL_COPY_WRITE_BUFFER, GL15C.GL_BUFFER_MAPPED) != 0;
            GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, 0);
        }

        /** Writes where no frame still being drawn reads, so the driver need not wait for any (see {@link FarGpu}). */
        void write(int quad, ByteBuffer vertices) {
            long at = (long) quad * 4 * stride;
            if (mapped) {
                try (var view = buffer.map(at, vertices.remaining(), false, true)) { MemoryUtil.memCopy(vertices, view.data()); }
                return;
            }
            GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, ((GlBuffer) buffer).handle());
            ByteBuffer room = GL30C.glMapBufferRange(GL31C.GL_COPY_WRITE_BUFFER, at, vertices.remaining(),
                    GL30C.GL_MAP_WRITE_BIT | GL30C.GL_MAP_INVALIDATE_RANGE_BIT | GL30C.GL_MAP_UNSYNCHRONIZED_BIT);
            boolean written = false;
            if (room != null) {
                MemoryUtil.memCopy(vertices, room);
                // False when the driver lost what was written, which it then has to be given again.
                written = GL15C.glUnmapBuffer(GL31C.GL_COPY_WRITE_BUFFER);
            }
            if (!written) GL15C.glBufferSubData(GL31C.GL_COPY_WRITE_BUFFER, at, vertices);
            GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, 0);
        }
    }

    /** One layer's place: quads of a page, and the block its vertices count from. */
    static final class Room {
        private final Page page;
        private final FarArenaRanges.Allocation range;
        private final int x, y, z;
        private Room(Page page, FarArenaRanges.Allocation range, int x, int y, int z) { this.page = page; this.range = range; this.x = x; this.y = y; this.z = z; }
    }

    private final List<Page> pages = new ArrayList<>();
    /** Rooms let go since the last frame began, and those before by the fence the GPU passes once it is done with them. */
    private List<Room> freed = new ArrayList<>();
    private final ArrayDeque<Leaving> leaving = new ArrayDeque<>();
    private record Leaving(long fence, List<Room> rooms) {}

    /** Puts in the vertices, floats first, of a cube with its corner there. Changes them. */
    Room put(ByteBuffer vertices, int count, int x, int y, int z) {
        int stride = vertices.remaining() / count, quads = count / 4, ax = x >> ANCHOR << ANCHOR, ay = y >> ANCHOR << ANCHOR, az = z >> ANCHOR << ANCHOR;
        long at = MemoryUtil.memAddress(vertices);
        for (int i = 0; i < count; i++, at += stride) {
            MemoryUtil.memPutFloat(at, MemoryUtil.memGetFloat(at) + (x - ax));
            MemoryUtil.memPutFloat(at + 4, MemoryUtil.memGetFloat(at + 4) + (y - ay));
            MemoryUtil.memPutFloat(at + 8, MemoryUtil.memGetFloat(at + 8) + (z - az));
        }
        Page page = null;
        FarArenaRanges.Allocation range = null;
        for (Page candidate : pages) {
            if (candidate.stride != stride || (range = candidate.ranges.allocate(quads)) == null) continue;
            page = candidate;
            break;
        }
        if (page == null) {
            pages.add(page = new Page(stride, Math.max(QUADS, quads)));
            range = page.ranges.allocate(quads);
        }
        page.write(range.start(), vertices);
        return new Room(page, range, ax, ay, az);
    }

    void free(@Nullable Room room) { if (room != null) freed.add(room); }

    /** At the start of a frame: room is used again only once every frame that could draw from it is done. */
    void frame() {
        while (!leaving.isEmpty() && GL32C.glClientWaitSync(leaving.peek().fence, 0, 0) != GL32C.GL_TIMEOUT_EXPIRED) {
            Leaving done = leaving.poll();
            GL32C.glDeleteSync(done.fence);
            for (Room room : done.rooms) {
                room.page.ranges.release(room.range);
                if (room.page.ranges.allocationCount() == 0) { pages.remove(room.page); room.page.buffer.close(); }
            }
        }
        if (freed.isEmpty()) return;
        leaving.add(new Leaving(GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0), freed));
        freed = new ArrayList<>();
    }

    void close() {
        for (Leaving left : leaving) GL32C.glDeleteSync(left.fence);
        leaving.clear();
        for (Page page : pages) page.buffer.close();
        pages.clear();
    }

    /** What one call draws: runs of quads in one page from one anchor. */
    static final class Batch {
        private final Page page;
        final int x, y, z;
        private final IntArrayList counts = new IntArrayList(), bases = new IntArrayList();
        private Batch(Room room) { page = room.page; x = room.x; y = room.y; z = room.z; }

        void draw(RenderPass pass) {
            pass.setVertexBuffer(0, page.buffer.slice());
            int runs = counts.size();
            if (!RenderSystem.getDevice().getDeviceInfo().features().multiDrawDirectSeparate()) {
                for (int i = 0; i < runs; i++) pass.drawIndexed(counts.getInt(i), 1, 0, bases.getInt(i), 0);
                return;
            }
            PointerBuffer firsts = MemoryUtil.memCallocPointer(runs); // the quad indices are the same for every quad
            IntBuffer sizes = MemoryUtil.memAllocInt(runs), starts = MemoryUtil.memAllocInt(runs);
            try {
                sizes.put(counts.elements(), 0, runs).flip();
                starts.put(bases.elements(), 0, runs).flip();
                pass.multiDrawIndexed(firsts, sizes, starts, runs);
            } finally {
                MemoryUtil.memFree(firsts); MemoryUtil.memFree(sizes); MemoryUtil.memFree(starts);
            }
        }
    }

    /** Adds a run of a room's quads to the call it belongs to. */
    static void add(List<Batch> batches, Room room, int first, int quads) {
        Batch batch = null;
        for (int i = batches.size() - 1; i >= 0 && batch == null; i--) {
            Batch b = batches.get(i);
            if (b.page == room.page && b.x == room.x && b.y == room.y && b.z == room.z) batch = b;
        }
        if (batch == null) batches.add(batch = new Batch(room));
        batch.counts.add(quads * 6);
        batch.bases.add((room.range.start() + first) * 4);
    }
}
