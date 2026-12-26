package io.github.pirut.chunks3test;

import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;

/**
 * Lets frames pass without drawing, while a view loads. In software rendering a frame of far land takes seconds, and
 * loading needs hundreds of frames to pass but none of them to be seen. The draws are made conditional on a query that
 * counted no pixels, so the driver drops them, whichever mod or shader sends them. Call on the render thread.
 */
final class Undrawn {
    private int query;
    private boolean active;

    void begin() {
        if (active) return;
        if (query == 0) {
            query = GL15C.glGenQueries();
            GL15C.glBeginQuery(GL15C.GL_SAMPLES_PASSED, query);
            GL15C.glEndQuery(GL15C.GL_SAMPLES_PASSED);
        }
        GL30C.glBeginConditionalRender(query, GL30C.GL_QUERY_WAIT);
        active = true;
    }

    void end() {
        if (!active) return;
        GL30C.glEndConditionalRender();
        active = false;
    }
}
