package dev.elysium.atlas.gate;

import com.mojang.serialization.MapCodec;
import dev.elysium.atlas.bonfire.Bonfire;
import dev.elysium.atlas.travel.Passage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A piece of the tear in a gate. Asleep it only glimmers. Estus offered to it kindles the hearths about it, and with the last of them the gate wakes. */
public final class TearBlock extends Block implements Portal {
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    private static final MapCodec<TearBlock> CODEC = simpleCodec(TearBlock::new);
    private static final VoxelShape ALONG_X = Block.box(0, 0, 6, 16, 16, 10), ALONG_Z = Block.box(6, 0, 0, 10, 16, 16);
    public static Block TEAR;

    private TearBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(OPEN, false).setValue(AXIS, Direction.Axis.X));
    }

    public static void register() {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("elysium_atlas", "tear"));
        TEAR = Registry.register(BuiltInRegistries.BLOCK, key, new TearBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_RED).noCollision().noOcclusion().strength(-1, 3_600_000).noLootTable().sound(SoundType.GLASS)
                .pushReaction(PushReaction.BLOCK).lightLevel(s -> s.getValue(OPEN) ? 13 : 4).setId(key)));
    }

    public static BlockState state(boolean open, Direction.Axis axis) { return TEAR.defaultBlockState().setValue(OPEN, open).setValue(AXIS, axis); }

    @Override protected MapCodec<TearBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(OPEN, AXIS); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(AXIS) == Direction.Axis.X ? ALONG_X : ALONG_Z;
    }

    // Waking -------------------------------------------------------------------------------------

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (state.getValue(OPEN) || !stack.is(Bonfire.KINDLING)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!Gates.offer(server, pos)) return InteractionResult.PASS;
        stack.consume(1, player);
        return InteractionResult.SUCCESS_SERVER;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(OPEN)) return InteractionResult.PASS;
        if (!level.isClientSide()) player.sendOverlayMessage(Component.translatable("block.elysium_atlas.tear.asleep"));
        return InteractionResult.SUCCESS;
    }

    // Travel -------------------------------------------------------------------------------------

    @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean intersects) {
        if (!state.getValue(OPEN) || !entity.canUsePortal(false)) return;
        entity.setAsInsidePortal(this, pos);
        // The far side is got ready while the traveller is still on the way through.
        if (level instanceof ServerLevel server && entity instanceof ServerPlayer && !entity.isOnPortalCooldown() && entity.tickCount % 5 == 0) arrival(server, pos);
    }

    @Override public int getPortalTransitionTime(ServerLevel level, Entity entity) {
        return entity instanceof Player player ? player.getAbilities().invulnerable ? 1 : 60 : 0;
    }

    @Override public Transition getLocalTransition() { return Transition.CONFUSION; }

    private static ServerLevel farSide(ServerLevel level) {
        return level.getServer().getLevel(level.dimension() != Level.NETHER ? Level.NETHER : Level.OVERWORLD);
    }

    /** Where this tear leads, or null while the land there isn't ready, which this asks for. */
    private static Vec3 arrival(ServerLevel level, BlockPos pos) {
        Gates.Gate gate = Gates.of(level, pos);
        ServerLevel to = farSide(level);
        if (gate == null || to == null) return null;
        return to.dimension() == Level.NETHER ? Gates.haltArrival(to, gate) : Gates.world().arrival(to, gate);
    }

    @Override public TeleportTransition getPortalDestination(ServerLevel level, Entity entity, BlockPos pos) {
        ServerLevel to = farSide(level);
        Vec3 at = arrival(level, pos);
        if (at == null) {
            // A player goes through all the same, and is kept safe until the far side is there.
            if (Passage.hold(entity, to, () -> {
                Vec3 found = arrival(level, pos);
                return found == null ? Passage.Look.LATER : Passage.Look.open(through(to, found, entity, TeleportTransition.PLACE_PORTAL_TICKET));
            })) {
                entity.getSelfAndPassengers().forEach(TeleportTransition.PLAY_PORTAL_SOUND::onTransition);
                return null;
            }
            // Asked again on the next tick: the game starts a cooldown before it asks, which would keep a waiting traveller out.
            entity.setPortalCooldown(0);
            if (entity instanceof ServerPlayer player && player.tickCount % 20 == 0) player.sendOverlayMessage(Component.translatable("block.elysium_atlas.tear.far"));
            return null;
        }
        return through(to, at, entity, TeleportTransition.PLAY_PORTAL_SOUND.then(TeleportTransition.PLACE_PORTAL_TICKET));
    }

    private static TeleportTransition through(ServerLevel to, Vec3 at, Entity entity, TeleportTransition.PostTeleportTransition then) {
        return new TeleportTransition(to, at, Vec3.ZERO, entity.getYRot(), entity.getXRot(), then);
    }

    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        boolean open = state.getValue(OPEN);
        if (open && random.nextInt(120) == 0)
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.6f, 0.5f + 0.2f * random.nextFloat(), false);
        // Estus rises from an open tear.
        if (open && random.nextInt(10) == 0)
            level.addParticle(Bonfire.EMBER, pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(), 0, 0, 0);
        if (random.nextInt(open ? 3 : 14) != 0) return;
        level.addParticle(ParticleTypes.REVERSE_PORTAL, pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(),
                (random.nextDouble() - 0.5) * 0.1, (random.nextDouble() - 0.5) * 0.1, (random.nextDouble() - 0.5) * 0.1);
    }
}
