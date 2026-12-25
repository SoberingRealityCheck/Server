package dev.elysium.teton;

/** A fine raster around the play area, set inside a coarse one that reaches the horizon. */
public final class NestedElevation implements Elevation {
    private static final double BLEND = 300;

    private final TileElevation near, far;
    private final double dx, dz; // near block coordinates + (dx, dz) = far block coordinates

    public NestedElevation(TileElevation near, TileElevation far) {
        this.near = near;
        this.far = far;
        dx = near.e0() - far.e0();
        dz = far.n0() - near.n0();
    }

    public TileElevation near() {
        return near;
    }

    /** 1 well inside the near raster, 0 at its edge and beyond. */
    private double weight(double x, double z) {
        double inside = Math.min(Math.min(x, near.widthBlocks() - x), Math.min(z, near.depthBlocks() - z));
        return Math.max(0, Math.min(1, inside / BLEND));
    }

    @Override
    public double height(double x, double z) {
        double w = weight(x, z);
        if (w >= 1) return near.height(x, z);
        double coarse = far.height(x + dx, z + dz);
        return w <= 0 ? coarse : coarse + (near.height(x, z) - coarse) * w;
    }

    @Override
    public boolean water(double x, double z) {
        return weight(x, z) > 0 ? near.water(x, z) : far.water(x + dx, z + dz);
    }
}
