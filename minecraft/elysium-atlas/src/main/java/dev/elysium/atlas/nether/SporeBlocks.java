package dev.elysium.atlas.nether;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Function;

/** The spore fields' own blocks. All of them drop themselves, so what the biome does can be carried home. */
public final class SporeBlocks {
    public static Block SPRING_CAP, PUFF, GLOW_GILL, THREAD;
    /** The fields' own voice: a low breathing drone, stray glassy chimes and the burst of a puff. */
    public static SoundEvent AMBIENT_LOOP, AMBIENT_CHIME, PUFF_BURST;

    private static SoundEvent sound(String name) {
        Identifier id = Identifier.fromNamespaceAndPath("elysium_atlas", name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void register() {
        AMBIENT_LOOP = sound("ambient.spore_field.loop");
        AMBIENT_CHIME = sound("ambient.spore_field.chime");
        PUFF_BURST = sound("block.launch_puff.burst");
        SPRING_CAP = block("spring_cap", SpringCap::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_MAGENTA)
                .strength(0.4f).sound(SoundType.SLIME_BLOCK).bounceRestitution(0.9f).jumpFactor(2.1f));
        PUFF = block("launch_puff", Puff::new, BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                .strength(0.3f).sound(SoundType.WOOL).noOcclusion().lightLevel(s -> s.getValue(Puff.SPENT) ? 0 : 7));
        GLOW_GILL = block("glow_gill", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PINK)
                .strength(0.3f).sound(SoundType.FUNGUS).lightLevel(s -> 12));
        THREAD = block("mycelial_thread", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
                .strength(0.6f).sound(SoundType.ROOTED_DIRT).lightLevel(s -> 7));
    }

    private static Block block(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties props) {
        Identifier id = Identifier.fromNamespaceAndPath("elysium_atlas", name);
        Block b = Registry.register(BuiltInRegistries.BLOCK, id, make.apply(props.setId(ResourceKey.create(Registries.BLOCK, id))));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(b, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
        return b;
    }

    /** Bounces like slime, triples a jump, and takes the sting out of any fall. */
    public static final class SpringCap extends Block {
        SpringCap(Properties p) { super(p); }

        @Override
        public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double distance) {
            entity.causeFallDamage(distance, 0.0f, level.damageSources().fall());
        }
    }

    /** Step on it and it bursts, throwing you up in a cloud of spores to drift down. Sneak to pass. */
    public static final class Puff extends Block {
        public static final BooleanProperty SPENT = BooleanProperty.create("spent");
        private static final VoxelShape FULL = Block.box(0, 0, 0, 16, 15, 16), FLAT = Block.box(1, 0, 1, 15, 4, 15);
        private static final double LIFT = 1.75;
        private static final int REFILL = 80;

        Puff(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(SPENT, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(SPENT); }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return state.getValue(SPENT) ? FLAT : FULL;
        }

        @Override
        public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
            if (state.getValue(SPENT) || entity.isSteppingCarefully() || !(entity instanceof LivingEntity living)) return;
            if (!(level instanceof ServerLevel server)) return;
            Vec3 v = entity.getDeltaMovement();
            entity.setDeltaMovement(v.x, LIFT, v.z);
            entity.hurtMarked = true;
            living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 140, 0, false, false, true));
            level.setBlock(pos, state.setValue(SPENT, true), 3);
            level.scheduleTick(pos, this, REFILL);
            server.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 30, 0.4, 0.8, 0.4, 0.08);
            server.sendParticles(ParticleTypes.MYCELIUM, pos.getX() + 0.5, pos.getY() + 3, pos.getZ() + 0.5, 60, 1.0, 2.5, 1.0, 0);
            level.playSound(null, pos, PUFF_BURST, SoundSource.BLOCKS, 1.0f, 0.9f + level.getRandom().nextFloat() * 0.2f);
        }

        @Override
        protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            level.setBlock(pos, state.setValue(SPENT, false), 3);
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (!state.getValue(SPENT) && random.nextInt(6) == 0)
                level.addParticle(ParticleTypes.END_ROD, pos.getX() + random.nextDouble(), pos.getY() + 0.9, pos.getZ() + random.nextDouble(), 0, 0.04, 0);
        }
    }
}
