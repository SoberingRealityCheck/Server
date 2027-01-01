package dev.elysium.pottery;

import com.mojang.serialization.MapCodec;
import dev.elysium.pottery.clay.Pot;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A pot set down. Breaking it only picks it up again. */
public final class PotBlock extends BaseEntityBlock {
    private static final Identifier PALETTE = Identifier.fromNamespaceAndPath("xercapaint", "item_palette");
    /** Set by the client: opens the close view for painting. */
    public static BiConsumer<ItemStack, PotEntity> paint = (s, e) -> { };
    private static final VoxelShape PLAIN = Block.box(4, 0, 4, 12, 8, 12);

    public PotBlock(Properties p) { super(p); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(PotBlock::new); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PotEntity(pos, state); }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
        if (!(level.getBlockEntity(pos) instanceof PotEntity e) || e.pot() == null) return PLAIN;
        Pot p = e.pot();
        float r = p.widest(), x = 8 + e.x(), z = 8 + e.z();
        return Block.box(Math.max(0, x - r), 0, Math.max(0, z - r), Math.min(16, x + r), p.height(), Math.min(16, z + r));
    }

    /** Food in the hand goes in. */
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof PotEntity e) || e.pot() == null || held.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (BuiltInRegistries.ITEM.getKey(held.getItem()).equals(PALETTE)) {
            if (level.isClientSide()) { if (e.paintable()) paint.accept(held, e); else player.sendOverlayMessage(Component.translatable("glaze.elysium_pottery.done")); }
            return InteractionResult.SUCCESS;
        }
        if ((held.is(Items.WATER_BUCKET) || held.is(Items.WET_SPONGE)) && e.pot().firing() == null && !(e.pot().coats().isEmpty() && e.pot().paint().length == 0)) {
            if (!level.isClientSide()) {                                              // washes off the last thing put on
                Pot p = e.pot();
                e.change(new Pot(p.radii(), p.handle(), p.clay(), p.seed(), p.coats().isEmpty() ? new int[0] : p.paint(), p.coats().isEmpty() ? List.of() : List.copyOf(p.coats().subList(0, p.coats().size() - 1)), null));
                level.playSound(null, pos, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, .3f, 1.4f);
            }
            return InteractionResult.SUCCESS;
        }
        ItemStack pot = e.asItem();
        if (!Vessel.fired(pot) || !Vessel.of(pot).takes(held) || Vessel.room(Vessel.in(pot), held) == 0) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!level.isClientSide()) {
            ItemStack from = player.hasInfiniteMaterials() ? held.copy() : held;
            e.with(p -> Vessel.fill(p, from));
            level.playSound(null, pos, SoundEvents.DECORATED_POT_INSERT, SoundSource.BLOCKS, .6f, 1.1f);
        }
        return InteractionResult.SUCCESS;
    }
    /** An empty hand has a sip or a bite, or picks the pot up when crouching. */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof PotEntity e) || e.pot() == null || !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (player.isSecondaryUseActive()) {
            if (!player.mayBuild()) return InteractionResult.PASS;
            if (!level.isClientSide()) {
                ItemStack pot = e.asItem();
                level.removeBlock(pos, false);
                player.setItemInHand(InteractionHand.MAIN_HAND, pot);
                level.playSound(null, pos, SoundEvents.DECORATED_POT_HIT, SoundSource.BLOCKS, .7f, 1.2f);
            }
            return InteractionResult.SUCCESS;
        }
        ItemStack in = e.contents();
        var eaten = in.get(DataComponents.CONSUMABLE);
        if (eaten == null || !eaten.canConsume(player, in)) return InteractionResult.PASS;
        if (!level.isClientSide()) e.with(p -> Vessel.finish(p, level, player));
        return InteractionResult.SUCCESS;
    }

    /** It stands where it was put, not in the middle, and faces whoever put it there: no two in a row alike. */
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level.getBlockEntity(pos) instanceof PotEntity e && e.pot() != null) {
            float room = Math.max(0, 8 - e.pot().widest() - .25f);
            var spot = PotItem.spot();
            float x = spot == null ? 0 : Math.clamp((float) (spot.x - pos.getX() - .5) * 16, -room, room), z = spot == null ? 0 : Math.clamp((float) (spot.z - pos.getZ() - .5) * 16, -room, room);
            e.stand(x, z, by == null ? 0 : 180 - by.getYRot());
        }
    }

    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder loot) {
        return loot.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof PotEntity e && e.pot() != null ? List.of(e.asItem()) : List.of();
    }
    @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean all) {
        return level.getBlockEntity(pos) instanceof PotEntity e && e.pot() != null ? e.asItem() : super.getCloneItemStack(level, pos, state, all);
    }
}
