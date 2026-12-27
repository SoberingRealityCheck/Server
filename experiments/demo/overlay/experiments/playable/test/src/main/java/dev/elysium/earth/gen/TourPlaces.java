package dev.elysium.earth.gen;

import java.util.List;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** What the tour needs of a buried computer, which only this package can see. */
public final class TourPlaces {
    /** A computer's middle, its chamber floor in the world, and its plan. */
    public record Computer(int x, int floor, int z, Mind mind) {
        public int radius() { return mind.radius; }
        public int core() { return mind.core; }
        public int mid() { return mind.mid; }
        /** Whether one can stand with one's feet in a block, in the plan's own coordinates. */
        public boolean stands(int x, int y, int z) { return blocks(x, y - 1, z) && !blocks(x, y, z) && !blocks(x, y + 1, z); }
        private boolean blocks(int x, int y, int z) {
            BlockState state = mind.at(x, y, z);
            if (state == null) return true;
            var shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            return !shape.isEmpty() && shape.bounds().maxY > 0.2;
        }
        public List<Mind.Projector> projectors() { return mind.projectors(); }
        public List<String> rooms() { return mind.rooms(); }
    }

    private TourPlaces() {}

    /** The first computer of the list, which -Delysium.earth.deep names. Throws while its land is not at hand. */
    public static Computer computer(EarthGenerator generator, long seed) {
        DeepMinds.Placed p = new DeepMinds(generator.deepCities(), new Noise(seed), generator::surfaceY).under(generator.deepCities().all().getFirst());
        return new Computer(p.x(), p.floor(), p.z(), p.mind());
    }

    /** A computer with its chamber floor at a height, for checks without a world. */
    public static Computer computer(int x, int floor, int z, long seed) {
        long own = Double.doubleToLongBits(new Noise(seed).hash(x, z, 174)) * 0x9E3779B97F4A7C15L;
        return new Computer(x, floor, z, new Mind(own, new Mind(own, 0).height() + DeepMinds.COVER - DeepMinds.SHORT));
    }
}
