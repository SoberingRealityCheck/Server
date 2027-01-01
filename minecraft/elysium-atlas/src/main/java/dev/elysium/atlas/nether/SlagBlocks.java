package dev.elysium.atlas.nether;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.function.Function;

/** The slag terraces' own blocks. All can be carried home; the crust and the metal seams need silk touch. */
public final class SlagBlocks {
    private SlagBlocks() {}

    public static Block SLAG, CLINKER, RUST, GLASSY, GLOWING, CRUST, SEAMED, PLATE, VENT, COPPER, SULPHUR, TEMPERED, EMBER;
    /** The works' own voice: furnace rumble, cooling metal, and the rush of a vent. */
    public static SoundEvent AMBIENT_LOOP, AMBIENT_COOLING, VENT_BLOW;
    public static BlockEntityType<VentEntity> VENT_TYPE;

    private static SoundEvent sound(String name) {
        Identifier id = Identifier.fromNamespaceAndPath("elysium_atlas", name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void register() {
        AMBIENT_LOOP = sound("ambient.slag.loop");
        AMBIENT_COOLING = sound("ambient.slag.cooling");
        VENT_BLOW = sound("block.slag_vent.blow");
        COPPER = block("copper_slag", Block::new, rock(MapColor.COLOR_CYAN).strength(1.6f, 5f).sound(SoundType.TUFF));
        SULPHUR = block("sulphur_slag", Block::new, rock(MapColor.COLOR_YELLOW).strength(1f, 3f).sound(SoundType.CALCITE));
        TEMPERED = block("tempered_slag", Block::new, rock(MapColor.COLOR_PURPLE).strength(2.5f, 6f).sound(SoundType.NETHERITE_BLOCK));
        EMBER = block("ember_slag", Glowing::new, rock(MapColor.NETHER).strength(1.6f, 5f).sound(SoundType.BASALT).lightLevel(s -> 6).emissiveRendering(s -> true));
        SLAG = block("slag", Block::new, rock(MapColor.STONE).strength(1.4f, 4f).sound(SoundType.TUFF));
        CLINKER = block("clinker_slag", Block::new, rock(MapColor.COLOR_BLACK).strength(1.6f, 5f).sound(SoundType.BASALT));
        RUST = block("rust_slag", Block::new, rock(MapColor.TERRACOTTA_ORANGE).strength(1.2f, 3f).sound(SoundType.TUFF));
        GLASSY = block("glassy_slag", Block::new, rock(MapColor.COLOR_BLACK).strength(2.5f, 8f).sound(SoundType.GLASS).friction(0.9f));
        GLOWING = block("glowing_slag", Glowing::new, rock(MapColor.FIRE).strength(1.6f, 5f).sound(SoundType.BASALT).lightLevel(s -> 11).emissiveRendering(s -> true));
        CRUST = block("slag_crust", Crust::new, rock(MapColor.TERRACOTTA_GRAY).strength(0.5f).sound(SoundType.TUFF));
        SEAMED = block("seamed_slag", Block::new, rock(MapColor.STONE).strength(2.5f, 5f).sound(SoundType.NETHER_ORE));
        PLATE = block("rusted_plate", Block::new, rock(MapColor.TERRACOTTA_BROWN).strength(3f, 6f).sound(SoundType.COPPER));
        VENT = block("slag_vent", Vent::new, rock(MapColor.COLOR_YELLOW).strength(2f, 6f).sound(SoundType.BASALT).lightLevel(s -> 7));
        VENT_TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, Identifier.fromNamespaceAndPath("elysium_atlas", "slag_vent"),
                new BlockEntityType<>(VentEntity::new, Set.of(VENT)));
    }

    private static BlockBehaviour.Properties rock(MapColor colour) {
        return BlockBehaviour.Properties.of().mapColor(colour).requiresCorrectToolForDrops();
    }

    private static Block block(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties props) {
        Identifier id = Identifier.fromNamespaceAndPath("elysium_atlas", name);
        Block b = Registry.register(BuiltInRegistries.BLOCK, id, make.apply(props.setId(ResourceKey.create(Registries.BLOCK, id))));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(b, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
        return b;
    }

    /** Still hot: burns a little underfoot, like magma, unless the walker sneaks. */
    public static final class Glowing extends Block {
        Glowing(Properties p) { super(p); }

        @Override
        public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
            if (level instanceof ServerLevel server && !entity.isSteppingCarefully() && entity instanceof LivingEntity)
                entity.hurtServer(server, level.damageSources().hotFloor(), 1.0f);
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (random.nextInt(14) == 0 && level.getBlockState(pos.above()).isAir())
                level.addParticle(random.nextInt(4) == 0 ? ParticleTypes.LAVA : ParticleTypes.SMOKE,
                        pos.getX() + random.nextDouble(), pos.getY() + 1.05, pos.getZ() + random.nextDouble(), 0, 0.02, 0);
        }
    }

    /**
     * A skin over a burnt-out hollow. Walk on it and it gives way a moment later; sneak and it holds. What fell in crusts
     * over again by itself, so a way across is never lost to those who come after.
     */
    public static final class Crust extends Block {
        /** Fallen in: nothing to see or stand on until it has closed again. */
        public static final BooleanProperty OPEN = BooleanProperty.create("open");
        private static final int CLOSES = 900;

        Crust(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(OPEN, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(OPEN); }
        @Override protected RenderShape getRenderShape(BlockState state) { return state.getValue(OPEN) ? RenderShape.INVISIBLE : RenderShape.MODEL; }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return state.getValue(OPEN) ? Shapes.empty() : Shapes.block(); }
        @Override protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) { return state.getValue(OPEN) || super.canBeReplaced(state, context); }

        @Override
        public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
            if (level instanceof ServerLevel && !state.getValue(OPEN) && !entity.isSteppingCarefully() && entity instanceof LivingEntity
                    && !level.getBlockTicks().hasScheduledTick(pos, this)) {
                level.scheduleTick(pos, this, 8);
                level.playSound(null, pos, SoundEvents.TUFF_BREAK, SoundSource.BLOCKS, 0.8f, 0.6f);
            }
        }

        @Override
        protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (state.getValue(OPEN)) {
                // not while anyone is in the gap
                if (level.getEntities((Entity) null, new AABB(pos).inflate(0.3, 1, 0.3), e -> e instanceof LivingEntity).isEmpty()) level.setBlock(pos, defaultBlockState(), 3);
                else level.scheduleTick(pos, this, 60);
                return;
            }
            level.levelEvent(2001, pos, Block.getId(state));      // the sound and dust of a block breaking
            level.setBlock(pos, state.setValue(OPEN, true), 3);
            level.scheduleTick(pos, this, CLOSES + random.nextInt(400));
            for (Direction d : Direction.Plane.HORIZONTAL) {     // the break spreads, unevenly
                BlockPos next = pos.relative(d);
                BlockState there = level.getBlockState(next);
                if (there.is(this) && !there.getValue(OPEN) && random.nextFloat() < 0.4f && !level.getBlockTicks().hasScheduledTick(next, this))
                    level.scheduleTick(next, this, 3 + random.nextInt(6));
            }
        }
    }

    /** A blowing crack. Its updraft carries whoever steps into it; sneaking drops out of it. */
    public static final class Vent extends BaseEntityBlock {
        /** How high it throws: 1 to 3 on the treads (10 to 24 blocks), up to 6 inside a stack (48). */
        public static final IntegerProperty POWER = IntegerProperty.create("power", 1, 6);
        /** Blows without a break. Placed vents do, so a base lift never drops its rider; the terraces' own breathe. */
        public static final BooleanProperty STEADY = BooleanProperty.create("steady");
        private static final MapCodec<Vent> CODEC = simpleCodec(Vent::new);
        private static final int[] REACH = {10, 16, 24, 30, 38, 48};
        private static final int CYCLE = 160, BLOWING = 100;

        public Vent(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(POWER, 1).setValue(STEADY, true));
        }

        @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(POWER, STEADY); }
        @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new VentEntity(pos, state); }

        /** An empty hand on the side of a vent turns its throw: 10, 16, 24, 30, 38, 48 blocks and round again. */
        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (!player.mayBuild()) return InteractionResult.PASS;
            if (!level.isClientSide()) {
                int power = state.getValue(POWER) % REACH.length + 1;
                level.setBlock(pos, state.setValue(POWER, power), 3);
                level.playSound(null, pos, VENT_BLOW, SoundSource.BLOCKS, 0.5f, 0.8f + power * 0.1f);
                // a column of smoke as tall as it throws, with a cloud where the throw ends
                ServerLevel server = (ServerLevel) level;
                double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
                for (int up = 1; up <= REACH[power - 1]; up++)
                    for (ServerPlayer near : server.players()) server.sendParticles(near, ParticleTypes.CAMPFIRE_COSY_SMOKE, true, false, x, pos.getY() + up, z, 1, 0.1, 0.2, 0.1, 0.002);
                for (ServerPlayer near : server.players()) server.sendParticles(near, ParticleTypes.CLOUD, true, false, x, pos.getY() + 1 + REACH[power - 1], z, 40, 0.9, 0.1, 0.9, 0.03);
            }
            return InteractionResult.SUCCESS;
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return createTickerHelper(type, VENT_TYPE, Vent::blow);
        }

        private static void blow(Level level, BlockPos pos, BlockState state, VentEntity vent) {
            int power = state.getValue(POWER);
            // the terraces' tread vents breathe, each on its own beat
            long beat = Math.floorMod(level.getGameTime() + pos.getX() * 31L + pos.getZ() * 17L, CYCLE);   // west of 0 this goes negative
            boolean on = state.getValue(STEADY) || beat < BLOWING;
            double reach = REACH[power - 1], x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
            if (level.isClientSide()) {
                RandomSource r = level.getRandom();
                level.addParticle(ParticleTypes.SMOKE, x + r.nextGaussian() * 0.3, pos.getY() + 1.1, z + r.nextGaussian() * 0.3, 0, 0.1, 0);
                if (on)
                    for (int i = 0; i < 2; i++)
                        level.addParticle(i == 0 || r.nextInt(3) > 0 ? ParticleTypes.CLOUD : ParticleTypes.LAVA,
                                x + r.nextGaussian() * 0.35, pos.getY() + 1 + r.nextDouble() * 2, z + r.nextGaussian() * 0.35, 0, 0.5 + r.nextDouble() * 0.4, 0);
            }
            if (on && !level.isClientSide() && beat == 0) level.playSound(null, pos, VENT_BLOW, SoundSource.BLOCKS, 0.9f, 0.9f + level.getRandom().nextFloat() * 0.2f);
            AABB column = new AABB(pos.getX() - 0.5, pos.getY() + 1, pos.getZ() - 0.5, pos.getX() + 1.5, pos.getY() + 1 + reach, pos.getZ() + 1.5);
            for (Entity e : level.getEntities((Entity) null, column, e -> !e.isSpectator())) {
                // the column always breaks a fall, so sneaking down it, or a breath running out, never hurts
                e.fallDistance = 0;
                if (!on || e.isSteppingCarefully()) continue;
                // a player moves on its own client, everything else on the server
                if (e instanceof Player != level.isClientSide()) continue;
                if (e instanceof Player p && p.getAbilities().flying) continue;
                Vec3 v = e.getDeltaMovement();
                // full lift on the way, easing to a hover just under the top of the draught
                double up = Math.min(Math.min(0.75, v.y + 0.16), Math.max(-0.05, (pos.getY() + reach - 2 - e.getY()) * 0.09));
                e.setDeltaMovement(v.x, up, v.z);
            }
        }
    }

    /** Only there to tick the vent. */
    public static final class VentEntity extends BlockEntity {
        public VentEntity(BlockPos pos, BlockState state) { super(VENT_TYPE, pos, state); }
    }
}
