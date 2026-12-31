package dev.elysium.atlas.orbit;

import com.mojang.serialization.MapCodec;
import dev.elysium.atlas.nether.SlagBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.BossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.network.chat.Component;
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
            if (level instanceof ServerLevel server && level.getGameTime() % 10 == 0) watch.guard(server, pos, state);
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

    /**
     * What a sealed vent remembers: which wave the floor is on and the foes it has not yet seen fall. The vent opens
     * after the last wave; if everyone dies or leaves, the floor resets and the fight starts over.
     */
    public static final class Watch extends BlockEntity {
        /** In looks, two a second: the warning before a wave, and how long an empty floor waits before resetting. */
        private static final int WARNING = 8, ABANDONED = 20;
        private final List<UUID> foes = new ArrayList<>();
        /** The wave now fighting or about to, or -1 while nobody has come in. */
        private int wave = -1;
        private int warning, quiet, absent;
        private boolean sent;
        private ServerBossEvent bar;
        private float full;

        public Watch(BlockPos pos, BlockState state) { super(Lifts.TYPE, pos, state); }

        private void guard(ServerLevel level, BlockPos pos, BlockState state) {
            int hall = StationGen.hallAt(pos.getY() - Station.BASE);
            if (hall < 0 || hall >= StationGen.FIGHTS) return;
            int height = state.getValue(RISE) * 4 - 4;
            AABB floor = new AABB(-REACH, pos.getY(), -REACH, REACH + 1, pos.getY() + height, REACH + 1);
            List<Player> players = new ArrayList<>(level.getEntitiesOfClass(Player.class, floor,
                    p -> !p.isSpectator() && !p.isCreative() && p.isAlive()));
            if (players.isEmpty()) {
                if (wave >= 0 && ++absent >= ABANDONED) reset(level, floor);
                return;
            }
            absent = 0;
            if (wave < 0) {
                clear(level, floor);
                warn(level, players, 0);
                return;
            }
            if (!sent) {
                if (--warning > 0) return;
                for (Mob foe : Showdown.send(level, pos, hall, wave, players)) {
                    foes.add(foe.getUUID());
                    level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, foe.getX(), foe.getY() + 1, foe.getZ(), 30, 0.5, 1, 0.5, 0.03);
                }
                sent = true;
                quiet = 0;
                full = 0;
                setChanged();
                return;
            }
            foes.removeIf(id -> {
                Entity e = level.getEntity(id);
                if (e == null) return false;
                if (e.isAlive() && floor.contains(e.position())) return false;
                if (e.isAlive()) e.discard();                     // fallen off its floor: out of the fight
                return true;
            });
            hunt(level, players);
            showdown(level, hall, players);
            // ones that are gone altogether count after a few looks, since entities load a little late
            boolean none = foes.stream().allMatch(id -> level.getEntity(id) == null);
            quiet = none ? quiet + 1 : 0;
            if (none && (foes.isEmpty() || quiet >= 10)) {
                foes.clear();
                hideBar();
                if (wave + 1 < Showdown.waves(hall)) {
                    warn(level, players, wave + 1);
                    return;
                }
                level.setBlock(pos, state.setValue(OPEN, true), 3);
                level.playSound(null, pos, SlagBlocks.VENT_BLOW, SoundSource.BLOCKS, 2f, 0.6f);
                level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.5f, 0.7f);
            }
            setChanged();
        }

        private void warn(ServerLevel level, List<Player> players, int next) {
            wave = next;
            sent = false;
            warning = WARNING;
            for (Player p : players) level.playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.2f, 0.5f + 0.1f * next);
            setChanged();
        }

        /** The machines don't wait to be found: one with nobody to fight goes for the nearest player. */
        private void hunt(ServerLevel level, List<Player> players) {
            for (UUID id : foes) {
                if (!(level.getEntity(id) instanceof Mob foe) || foe.getTarget() != null && foe.getTarget().isAlive()) continue;
                players.stream().min(java.util.Comparator.comparingDouble(foe::distanceToSqr)).ifPresent(foe::setTarget);
            }
        }

        /** The last wave of the top fight hall has a bar of its own: all that is left of the garrison. */
        private void showdown(ServerLevel level, int hall, List<Player> players) {
            if (hall != StationGen.FIGHTS - 1 || wave != Showdown.waves(hall) - 1) return;
            float left = 0;
            for (UUID id : foes) if (level.getEntity(id) instanceof LivingEntity l) left += l.getHealth();
            full = Math.max(full, left);
            if (bar == null) {
                bar = new ServerBossEvent(UUID.randomUUID(), Component.literal("Relay Garrison"),
                        BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);
            }
            bar.setProgress(full == 0 ? 0 : left / full);
            for (Player p : players) if (p instanceof ServerPlayer s) bar.addPlayer(s);
            for (ServerPlayer s : List.copyOf(bar.getPlayers())) if (!players.contains(s)) bar.removePlayer(s);
        }

        private void hideBar() {
            if (bar != null) bar.removeAllPlayers();
            bar = null;
        }

        private void clear(ServerLevel level, AABB floor) {
            for (Entity e : level.getEntitiesOfClass(Mob.class, floor, m -> m.entityTags().contains(FOE))) e.discard();
        }

        private void reset(ServerLevel level, AABB floor) {
            clear(level, floor);
            foes.clear();
            hideBar();
            wave = -1;
            sent = false;
            absent = 0;
            setChanged();
        }

        @Override public void setRemoved() {
            hideBar();
            super.setRemoved();
        }

        @Override protected void saveAdditional(ValueOutput out) {
            super.saveAdditional(out);
            out.putInt("wave", wave);
            out.putBoolean("sent", sent);
            out.putString("foes", String.join(",", foes.stream().map(UUID::toString).toList()));
        }

        @Override protected void loadAdditional(ValueInput in) {
            super.loadAdditional(in);
            wave = in.getIntOr("wave", -1);
            sent = in.getBooleanOr("sent", false);
            warning = WARNING;
            foes.clear();
            for (String id : in.getStringOr("foes", "").split(","))
                if (!id.isEmpty()) foes.add(UUID.fromString(id));
        }
    }
}
