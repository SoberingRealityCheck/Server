package dev.elysium.routes;

import dev.elysium.walkers.Gait;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** What newer versions of the walk can tell. Asked by name, so that this mod also runs with a walk that doesn't know it yet. */
final class Walk {
    private static final MethodHandle ASTRAY = find();

    private Walk() { }

    private static MethodHandle find() {
        try { return MethodHandles.lookup().findVirtual(Gait.class, "astray", MethodType.methodType(boolean.class)); }
        catch (ReflectiveOperationException older) { return null; }
    }

    /** Whether it is finding its own way just now: going round something, backing out, or resting after it could not. */
    static boolean astray(Gait gait) {
        if (ASTRAY == null) return false;
        try { return (boolean) ASTRAY.invokeExact(gait); }
        catch (Throwable failure) { throw new IllegalStateException(failure); }
    }
}
