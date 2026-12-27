package dev.elysium.camp;

import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BedItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A bed to carry: laid out, slept in and picked up again like any bed, but it never becomes the place a player wakes
 * after dying. One item, dyed any colour as leather armour is; the block keeps the colour in {@link SleepingBagEntity}.
 */
public final class SleepingBag extends BedBlock implements EntityBlock {
    /** How far above the ground a sleeper lies. A bed's is 0.6875. */
    public static final double LIES_AT = 5 / 16.0;
    private static final VoxelShape SHAPE = Block.box(1, 0, 0, 15, 3, 16), TURNED = Block.box(0, 0, 1, 16, 3, 15);
    private static final Identifier ID = ElysiumCamp.id("sleeping_bag");

    public static final SleepingBag BLOCK = Registry.register(BuiltInRegistries.BLOCK, ID, new SleepingBag(BlockBehaviour.Properties.of()
            .setId(ResourceKey.create(Registries.BLOCK, ID)).mapColor(DyeColor.BROWN).sound(SoundType.WOOL).strength(0.2f)
            .noOcclusion().ignitedByLava().pushReaction(PushReaction.DESTROY)));
    public static final Item ITEM = Registry.register(BuiltInRegistries.ITEM, ID, new BedItem(BLOCK, new Item.Properties()
            .setId(ResourceKey.create(Registries.ITEM, ID)).useBlockDescriptionPrefix().stacksTo(1)));
    public static final BlockEntityType<SleepingBagEntity> ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ID,
            FabricBlockEntityTypeBuilder.create(SleepingBagEntity::new, BLOCK).build());

    private SleepingBag(Properties properties) { super(DyeColor.BROWN, properties); }

    static void register() {
        EntitySleepEvents.ALLOW_SETTING_SPAWN.register((player, pos) -> !player.level().getBlockState(pos).is(BLOCK));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new SleepingBagEntity(pos, state); }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? SHAPE : TURNED;
    }

    /** Where a bed would blow up, a bag is only no use. */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.environmentAttributes().getValue(EnvironmentAttributes.BED_RULE, pos).explodes()) {
            player.sendOverlayMessage(Component.translatable("block.elysium_camp.sleeping_bag.no_sleep"));
            return InteractionResult.SUCCESS_SERVER;
        }
        return super.useWithoutItem(state, level, pos, player, hit);
    }

    /** Too thin to break a fall, as a bed does. */
    @Override public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double distance) {
        entity.causeFallDamage(distance, 1, level.damageSources().fall());
    }

    /** The item's colour is given to the half under the cursor; the head end needs it too. */
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        BlockPos head = pos.relative(state.getValue(FACING));
        if (level.isClientSide() || !(level.getBlockEntity(head) instanceof SleepingBagEntity bag)) return;
        bag.applyComponentsFromItemStack(stack);
        bag.setChanged();
        BlockState there = level.getBlockState(head);
        level.sendBlockUpdated(head, there, there, Block.UPDATE_ALL);
    }

    @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean data) {
        ItemStack stack = super.getCloneItemStack(level, pos, state, data);
        if (level.getBlockEntity(pos) instanceof SleepingBagEntity bag) stack.applyComponents(bag.collectComponents());
        return stack;
    }

    /** The bag's head end, for a sleeper at {@code pos}. */
    public static boolean at(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(BLOCK) && state.getValue(PART) == BedPart.HEAD;
    }
}
