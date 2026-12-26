package dev.elysium.atlas.gate;

import com.mojang.serialization.MapCodec;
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
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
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

/** A piece of the tear in a gate. Asleep it only glimmers; any old world part held to it wakes the whole gate. */
public final class TearBlock extends Block implements Portal {
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    private static final MapCodec<TearBlock> CODEC = simpleCodec(TearBlock::new);
    private static final VoxelShape ALONG_X = Block.box(0, 0, 6, 16, 16, 10), ALONG_Z = Block.box(6, 0, 0, 10, 16, 16);
    private static final TagKey<Item> COMMON = part("old_world_common"), RARE = part("old_world_rare");
    public static Block TEAR;

    private TearBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(OPEN, false).setValue(AXIS, Direction.Axis.X));
    }

    private static TagKey<Item> part(String name) { return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("elysium_atlas", name)); }

    public static void register() {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("elysium_atlas", "tear"));
        TEAR = Registry.register(BuiltInRegistries.BLOCK, key, new TearBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_CYAN).noCollision().noOcclusion().strength(-1, 3_600_000).noLootTable().sound(SoundType.GLASS)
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
        if (state.getValue(OPEN) || !stack.is(COMMON) && !stack.is(RARE)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        Gates.Gate gate = Gates.of(level, pos);
        if (gate == null) return InteractionResult.PASS;
        Gates.wake(server, pos, gate);
        stack.consume(1, player);
        level.playSound(null, pos, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 1.0f, 0.7f);
        player.sendOverlayMessage(Component.translatable("block.elysium_atlas.tear.wakes"));
        return InteractionResult.SUCCESS_SERVER;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(OPEN)) return InteractionResult.PASS;
        if (!level.isClientSide()) player.sendOverlayMessage(Component.translatable("block.elysium_atlas.tear.asleep"));
        return InteractionResult.SUCCESS;
    }

    // Travel -------------------------------------------------------------------------------------

    @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean intersects) {
        if (state.getValue(OPEN) && entity.canUsePortal(false)) entity.setAsInsidePortal(this, pos);
    }

    @Override public int getPortalTransitionTime(ServerLevel level, Entity entity) {
        return entity instanceof Player player ? player.getAbilities().invulnerable ? 1 : 60 : 0;
    }

    @Override public Transition getLocalTransition() { return Transition.CONFUSION; }

    @Override public TeleportTransition getPortalDestination(ServerLevel level, Entity entity, BlockPos pos) {
        Gates.World world = Gates.world();
        Gates.Gate gate = Gates.of(level, pos);
        if (gate == null) return null;
        boolean down = level.dimension() != Level.NETHER;
        ServerLevel to = level.getServer().getLevel(down ? Level.NETHER : Level.OVERWORLD);
        if (to == null) return null;
        Vec3 at = down ? Gates.haltArrival(to, gate) : world.arrival(to, gate);
        if (at == null) {
            if (entity instanceof ServerPlayer player) player.sendOverlayMessage(Component.translatable("block.elysium_atlas.tear.far"));
            return null;
        }
        return new TeleportTransition(to, at, Vec3.ZERO, entity.getYRot(), entity.getXRot(),
                TeleportTransition.PLAY_PORTAL_SOUND.then(TeleportTransition.PLACE_PORTAL_TICKET));
    }

    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        boolean open = state.getValue(OPEN);
        if (open && random.nextInt(120) == 0)
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.6f, 0.5f + 0.2f * random.nextFloat(), false);
        if (random.nextInt(open ? 3 : 14) != 0) return;
        level.addParticle(ParticleTypes.REVERSE_PORTAL, pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(),
                (random.nextDouble() - 0.5) * 0.1, (random.nextDouble() - 0.5) * 0.1, (random.nextDouble() - 0.5) * 0.1);
    }
}
