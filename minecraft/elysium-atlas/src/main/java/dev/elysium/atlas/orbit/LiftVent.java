package dev.elysium.atlas.orbit;

import com.mojang.serialization.MapCodec;
import dev.elysium.atlas.nether.SlagBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The station's lift: a vent that throws whoever steps on it up to the next floor. It stays sealed until the
 * floor it stands on has been fought through: the first player to come in wakes the dead there, and the vent
 * blows once they are all down. Sneaking drops back down through it without harm.
 */
public final class LiftVent extends BaseEntityBlock {
    /** How high it throws, in fours of blocks. */
    public static final IntegerProperty RISE = IntegerProperty.create("rise", 1, 64);
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    public static final String FOE = "elysium_station_foe";
    private static final MapCodec<LiftVent> CODEC = simpleCodec(LiftVent::new);
    /** How far from the spire's axis a floor reaches. */
    private static final int REACH = 90;
    /** The vent's updraught fills its whole dais, this far each way from the vent block. */
    private static final double DAIS = 5;

    public LiftVent(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(RISE, 8).setValue(OPEN, true));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(RISE, OPEN); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Watch(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, Lifts.TYPE, LiftVent::tick);
    }

    private static void tick(Level level, BlockPos pos, BlockState state, Watch watch) {
        if (!state.getValue(OPEN)) {
            if (level instanceof ServerLevel server && level.getGameTime() % 20 == 0) watch.guard(server, pos, state);
            return;
        }
        int rise = state.getValue(RISE) * 4;
        double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        if (level.isClientSide()) {
            RandomSource r = level.getRandom();
            for (int i = 0; i < 9; i++)
                level.addParticle(ParticleTypes.CLOUD, x + (r.nextDouble() * 2 - 1) * (DAIS - 1), pos.getY() + 1 + r.nextDouble() * 3,
                        z + (r.nextDouble() * 2 - 1) * (DAIS - 1), 0, 0.5 + r.nextDouble() * 0.4, 0);
        } else if (level.getGameTime() % 160 == 0)
            level.playSound(null, pos, SlagBlocks.VENT_BLOW, SoundSource.BLOCKS, 0.6f, 0.8f);
        AABB column = new AABB(x - DAIS, pos.getY() + 1, z - DAIS, x + DAIS, pos.getY() + 1 + rise, z + DAIS);
        for (Entity e : level.getEntities((Entity) null, column, e -> !e.isSpectator() && !e.entityTags().contains(FOE))) {
            e.fallDistance = 0;                                   // the column always breaks a fall
            if (e.isSteppingCarefully()) continue;
            if (e instanceof Player != level.isClientSide()) continue;   // a player moves on its own client
            if (e instanceof Player p && p.getAbilities().flying) continue;
            Vec3 v = e.getDeltaMovement();
            // full lift on the way, easing to a hover a step above the floor it serves
            double up = Math.min(Math.min(1.0, v.y + 0.18), Math.max(-0.05, (pos.getY() + rise - 2 - e.getY()) * 0.09));
            e.setDeltaMovement(v.x, up, v.z);
        }
    }

    /** What a sealed vent remembers: the foes it woke and has not yet seen fall. */
    public static final class Watch extends BlockEntity {
        private final List<UUID> foes = new ArrayList<>();
        private boolean woken;
        private int quiet;

        public Watch(BlockPos pos, BlockState state) { super(Lifts.TYPE, pos, state); }

        private void guard(ServerLevel level, BlockPos pos, BlockState state) {
            int height = state.getValue(RISE) * 4 - 4;
            AABB floor = new AABB(-REACH, pos.getY(), -REACH, REACH + 1, pos.getY() + height, REACH + 1);
            List<Player> players = new ArrayList<>(level.getEntitiesOfClass(Player.class, floor,
                    p -> !p.isSpectator() && !p.isCreative() && p.isAlive()));
            if (players.isEmpty()) return;
            if (!woken) {
                wake(level, pos, height, players);
                return;
            }
            foes.removeIf(id -> {
                Entity e = level.getEntity(id);
                if (e == null) return false;
                if (e.isAlive() && floor.contains(e.position())) return false;
                if (e.isAlive()) e.discard();                     // fallen off its floor: out of the fight
                return true;
            });
            // ones that are gone altogether count after a few looks, since entities load a little late
            boolean none = foes.stream().allMatch(id -> level.getEntity(id) == null);
            quiet = none ? quiet + 1 : 0;
            if (none && (foes.isEmpty() || quiet >= 5)) {
                level.setBlock(pos, state.setValue(OPEN, true), 3);
                level.playSound(null, pos, SlagBlocks.VENT_BLOW, SoundSource.BLOCKS, 2f, 0.6f);
                level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.5f, 0.7f);
            }
            setChanged();
        }

        private void wake(ServerLevel level, BlockPos pos, int height, List<Player> players) {
            RandomSource r = level.getRandom();
            int hall = StationGen.hallAt(pos.getY() - Station.BASE);
            if (hall < 0) return;
            int within = StationGen.hallRadius(hall) - 2;          // past the wall a foe could never be reached
            List<EntityType<? extends Mob>> kind = List.of(
                    List.<EntityType<? extends Mob>>of(EntityTypes.ZOMBIE, EntityTypes.SKELETON),
                    List.<EntityType<? extends Mob>>of(EntityTypes.HUSK, EntityTypes.STRAY),
                    List.<EntityType<? extends Mob>>of(EntityTypes.SKELETON, EntityTypes.SPIDER),
                    List.<EntityType<? extends Mob>>of(EntityTypes.ZOMBIE, EntityTypes.HUSK))
                    .get(Math.floorMod((int) level.getSeed() + hall, 4));       // neighbouring halls never match
            int wanted = 7 + r.nextInt(5) + 2 * (players.size() - 1);
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int tries = 0; tries < 4000 && foes.size() < wanted; tries++) {
                p.set(r.nextInt(2 * within + 1) - within, pos.getY() + 1, r.nextInt(2 * within + 1) - within);
                if (p.getX() * p.getX() + p.getZ() * p.getZ() > within * within) continue;
                if (!level.getBlockState(p.below()).isSolidRender() || !level.getBlockState(p).isAir()
                        || !level.getBlockState(p.above()).isAir()) continue;
                // inside the hall: something overhead, and nobody standing right there
                if (players.stream().anyMatch(q -> q.distanceToSqr(Vec3.atBottomCenterOf(p)) < 100)) continue;
                boolean roofed = false;
                for (int up = 2; up <= height && !roofed; up++) roofed = !level.getBlockState(p.above(up)).isAir();
                if (!roofed) continue;
                Mob foe = kind.get(r.nextInt(kind.size())).spawn(level, p.immutable(), EntitySpawnReason.TRIGGERED);
                if (foe == null) continue;
                foe.addTag(FOE);
                foe.setPersistenceRequired();
                foes.add(foe.getUUID());
                level.sendParticles(ParticleTypes.SOUL, foe.getX(), foe.getY() + 1, foe.getZ(), 20, 0.4, 0.8, 0.4, 0.02);
            }
            woken = true;
            level.playSound(null, players.get(0).blockPosition(), SoundEvents.WITHER_AMBIENT, SoundSource.HOSTILE, 0.7f, 0.6f);
            setChanged();
        }

        @Override protected void saveAdditional(ValueOutput out) {
            super.saveAdditional(out);
            out.putBoolean("woken", woken);
            out.putString("foes", String.join(",", foes.stream().map(UUID::toString).toList()));
        }

        @Override protected void loadAdditional(ValueInput in) {
            super.loadAdditional(in);
            woken = in.getBooleanOr("woken", false);
            foes.clear();
            for (String id : in.getStringOr("foes", "").split(","))
                if (!id.isEmpty()) foes.add(UUID.fromString(id));
        }
    }
}
