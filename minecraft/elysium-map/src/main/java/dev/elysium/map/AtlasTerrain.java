package dev.elysium.map;

import folk.sisby.surveyor.Surveyor;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import org.jetbrains.annotations.Nullable;

/**
 * Reads ground and water heights straight from elysium_atlas's baked data, which takes microseconds where asking the
 * world generator takes tens of milliseconds. Reached by name, so the map also works without that mod.
 */
final class AtlasTerrain {
	private static final MethodHandle ACTIVE, GET, COLUMN, HEIGHT, FLUID;

	static {
		MethodHandle active = null, get = null, column = null, height = null, fluid = null;
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> atlas = Class.forName("dev.elysium.atlas.Atlas");
			Class<?> water = Class.forName("dev.elysium.atlas.Water$Column");
			active = lookup.unreflect(atlas.getMethod("active"));
			get = lookup.unreflect(atlas.getMethod("get"));
			column = lookup.unreflect(atlas.getMethod("column", int.class, int.class));
			height = lookup.unreflect(water.getMethod("height"));
			fluid = lookup.unreflect(water.getMethod("fluid"));
		} catch (ClassNotFoundException e) {
			// Not our pack
		} catch (ReflectiveOperationException e) {
			Surveyor.LOGGER.warn("[Elysium Map] elysium_atlas has changed; the far survey will be slow", e);
		}
		ACTIVE = fluid == null ? null : active;
		GET = get;
		COLUMN = column;
		HEIGHT = height;
		FLUID = fluid;
	}

	private AtlasTerrain() {
	}

	/** Ground height and the top of any water over it, or null if this world isn't generated from the atlas. */
	static int @Nullable [] column(int x, int z, int seaLevel) {
		if (ACTIVE == null) return null;
		try {
			if (!(boolean) ACTIVE.invoke()) return null;
			Object column = COLUMN.invoke(GET.invoke(), x, z);
			int floor = (int) Math.floor((double) HEIGHT.invoke(column));
			// Water fills below the fluid level. A dry column has one far below the ground.
			int top = Math.max((int) FLUID.invoke(column), seaLevel) - 1;
			return new int[]{floor, Math.max(floor, top)};
		} catch (Throwable e) {
			throw new IllegalStateException("Reading the atlas failed", e);
		}
	}
}
