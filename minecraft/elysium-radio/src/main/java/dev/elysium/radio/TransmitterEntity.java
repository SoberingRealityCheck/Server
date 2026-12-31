package dev.elysium.radio;

import com.zurrtum.create.content.kinetics.base.KineticBlockEntity;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Watches its shaft and its mast, and puts the tower on the air or takes it off. */
public final class TransmitterEntity extends KineticBlockEntity {
    private static final int EVERY = 20;
    /** Seconds until the land around is asked for again, when it was not at hand. */
    private static final int AGAIN = 10;
    private static final boolean CUBES = FabricLoader.getInstance().isModLoaded("chunks3");

    /** Segments of mast over it, as last seen whole. */
    private int mast;
    /** The height of the land around, once known: the mast then counts from there. */
    private double around = Double.NaN;
    private CompletableFuture<OptionalDouble> asked;
    private int wait;

    public TransmitterEntity(BlockPos pos, BlockState state) { super(ElysiumRadio.TRANSMITTER_ENTITY, pos, state); }

    @Override public void tick() {
        super.tick();
        if (level instanceof ServerLevel here && (here.getGameTime() + worldPosition.hashCode()) % EVERY == 0) watch(here);
    }

    private void watch(ServerLevel here) {
        measure();
        listen(here);
        BlockState state = getBlockState();
        int reach = state.getValue(Transmitter.TUBES) && getSpeed() != 0 ? Signal.reach(mast, over()) : 0;
        Towers.of(here).set(worldPosition, reach);
        if (state.getValue(Transmitter.LIT) != reach > 0) here.setBlock(worldPosition, state.setValue(Transmitter.LIT, reach > 0), Block.UPDATE_CLIENTS);
    }

    private void measure() {
        BlockPos top = Mast.above(level, worldPosition.above());
        // The land high above may not be loaded, and reads as air.
        int seen = top.getY() - worldPosition.getY() - 1;
        if (seen != mast && (seen > mast || level.isLoaded(top))) { mast = seen; setChanged(); }
    }

    private void listen(ServerLevel here) {
        if (!CUBES || !Double.isNaN(around)) return;
        if (asked == null) {
            if (wait-- <= 0) asked = LandAround.ask(here, worldPosition);
        } else if (asked.isDone()) {
            OptionalDouble found = asked.isCompletedExceptionally() ? OptionalDouble.empty() : asked.join();
            asked = null;
            wait = AGAIN;
            if (found.isPresent()) { around = found.getAsDouble(); setChanged(); }
        }
    }

    /** Blocks the tip stands above the land around. */
    private double over() { return Double.isNaN(around) ? mast : worldPosition.getY() + mast - around; }

    Component report() {
        BlockState state = getBlockState();
        String lacks = !state.getValue(Transmitter.TUBES) ? "tubes" : mast == 0 ? "mast" : mast < Signal.SHORTEST ? "short" : isOverStressed() ? "stressed" : getSpeed() == 0 ? "still" : null;
        if (lacks != null) return Component.translatable("block.elysium_radio.transmitter." + lacks);
        int reach = Signal.reach(mast, over());
        return Component.translatable("block.elysium_radio.transmitter.on", reach < 10_000 ? String.format(java.util.Locale.ROOT, "%.1f", reach / 1000.0) : reach / 1000, (int) Math.max(mast, over()));
    }

    @Override protected void write(ValueOutput view, boolean client) {
        super.write(view, client);
        view.putInt("Mast", mast);
        if (!Double.isNaN(around)) view.putDouble("Around", around);
    }
    @Override protected void read(ValueInput view, boolean client) {
        super.read(view, client);
        mast = view.getIntOr("Mast", 0);
        around = view.getDoubleOr("Around", Double.NaN);
    }
}
