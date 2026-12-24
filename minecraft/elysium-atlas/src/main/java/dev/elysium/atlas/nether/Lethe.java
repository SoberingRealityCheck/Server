package dev.elysium.atlas.nether;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.WaterFluid;

/**
 * The river of forgetting: a dark fluid with its own textures. It is in the water tag, so it swims, drowns and
 * floats boats like water; on top of that, whatever wades in forgets its harmful effects and its quarry.
 */
public abstract class Lethe extends WaterFluid {
    public static Source SOURCE;
    public static Flowing FLOWING;
    public static Block BLOCK;
    public static Item BUCKET;

    public static void register() {
        SOURCE = Registry.register(BuiltInRegistries.FLUID, id("lethe"), new Source());
        FLOWING = Registry.register(BuiltInRegistries.FLUID, id("flowing_lethe"), new Flowing());
        BLOCK = Registry.register(BuiltInRegistries.BLOCK, id("lethe"), new LiquidBlock(SOURCE,
                BlockBehaviour.Properties.ofFullCopy(Blocks.WATER).setId(ResourceKey.create(Registries.BLOCK, id("lethe")))) {});
        BUCKET = Registry.register(BuiltInRegistries.ITEM, id("lethe_bucket"), new BucketItem(SOURCE,
                new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET).setId(ResourceKey.create(Registries.ITEM, id("lethe_bucket")))));
    }

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("elysium_atlas", name); }

    @Override public Fluid getSource() { return SOURCE; }
    @Override public Fluid getFlowing() { return FLOWING; }
    @Override public Item getBucket() { return BUCKET; }
    @Override public boolean isSame(Fluid other) { return other == SOURCE || other == FLOWING; }
    @Override protected boolean canConvertToSource(ServerLevel level) { return false; }

    @Override
    public BlockState createLegacyBlock(FluidState state) {
        return BLOCK.defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
    }

    @Override
    protected void entityInside(Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects) {
        super.entityInside(level, pos, entity, effects);
        if (level.isClientSide() || !(entity instanceof LivingEntity living)) return;
        for (var effect : living.getActiveEffects().stream().map(e -> e.getEffect())
                .filter(e -> e.value().getCategory() == MobEffectCategory.HARMFUL).toList())
            living.removeEffect(effect);
        if (living instanceof Mob mob && mob.getTarget() != null) mob.setTarget(null);
    }

    /** A rare soul rising off the surface, in place of water's bubbles and splashes. */
    @Override
    public void animateTick(Level level, BlockPos pos, FluidState state, RandomSource random) {
        if (random.nextInt(500) == 0 && level.getBlockState(pos.above()).isAir())
            level.addParticle(ParticleTypes.SOUL, pos.getX() + random.nextDouble(), pos.getY() + 1, pos.getZ() + random.nextDouble(), 0, 0.015, 0);
    }

    public static final class Source extends Lethe {
        @Override public boolean isSource(FluidState state) { return true; }
        @Override public int getAmount(FluidState state) { return 8; }
    }

    public static final class Flowing extends Lethe {
        @Override
        protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder) {
            super.createFluidStateDefinition(builder);
            builder.add(LEVEL);
        }

        @Override public boolean isSource(FluidState state) { return false; }
        @Override public int getAmount(FluidState state) { return state.getValue(LEVEL); }
    }
}
