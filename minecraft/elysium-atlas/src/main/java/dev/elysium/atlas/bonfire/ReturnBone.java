package dev.elysium.atlas.bonfire;

import dev.elysium.atlas.travel.Passage;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * The way home: a bone charred in a bonfire. Held for ten seconds without being hit, it takes its holder back to that
 * fire from anywhere and burns out; resting at any bonfire lights it again. A player carries one.
 */
public final class ReturnBone extends Item {
    private static final int HOLD = 200;
    public static Item CHARRED, BURNT;

    private final boolean spent;

    private ReturnBone(Properties properties, boolean spent) {
        super(properties);
        this.spent = spent;
    }

    static void register() {
        CHARRED = add("charred_bone", false);
        BURNT = add("burnt_bone", true);
    }

    private static Item add(String name, boolean spent) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("elysium_atlas", name));
        return Registry.register(BuiltInRegistries.ITEM, key, new ReturnBone(new Properties().setId(key).stacksTo(1), spent));
    }

    /** Chars a plain bone at a bonfire for one kindling, if the player has no such bone already. */
    public static boolean chars(ItemStack held, Player player) {
        Inventory bag = player.getInventory();
        return held.is(Items.BONE) && !bag.hasAnyMatching(s -> s.getItem() instanceof ReturnBone)
                && bag.hasAnyMatching(s -> s.is(Bonfire.KINDLING));
    }

    /** Says why a fire would not char a bone: nothing else in the game does. */
    public static void refused(ServerPlayer player, BlockState fire) {
        String why = !Rest.burning(fire) ? "Only a kindled, golden fire will char a bone"
                : player.getInventory().hasAnyMatching(s -> s.getItem() instanceof ReturnBone) ? "You already carry a bone"
                : "Charring a bone takes one more Estus Ash";
        player.sendOverlayMessage(Component.literal(why));
    }

    public static void chr(ServerLevel level, BlockPos fire, ItemStack bone, ServerPlayer player) {
        if (!payKindling(player)) return;
        ItemStack charred = new ItemStack(CHARRED);
        tie(charred, fire);
        bone.consume(1, player);
        if (!player.getInventory().add(charred)) player.drop(charred, false);
        Bonfire.flare(level, Vec3.atCenterOf(fire), 0.6f);
    }

    private static boolean payKindling(Player player) {
        Inventory bag = player.getInventory();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(Bonfire.KINDLING)) {
                stack.consume(1, player);
                return true;
            }
        }
        return false;
    }

    private static void tie(ItemStack bone, BlockPos fire) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", fire.getX());
        tag.putInt("y", fire.getY());          // not packed into a long: the 1:1 world is taller than that holds
        tag.putInt("z", fire.getZ());
        bone.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    /** The fire a bone is tied to. */
    public static Optional<BlockPos> fire(ItemStack bone) {
        CustomData data = bone.get(DataComponents.CUSTOM_DATA);
        if (data == null) return Optional.empty();
        CompoundTag tag = data.copyTag();
        return tag.contains("y") ? Optional.of(new BlockPos(tag.getIntOr("x", 0), tag.getIntOr("y", 0), tag.getIntOr("z", 0))) : Optional.empty();
    }

    static void relight(ServerPlayer player) {
        Inventory bag = player.getInventory();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).is(BURNT)) bag.setItem(i, bag.getItem(i).transmuteCopy(CHARRED));
        }
    }

    /** Crouched at another bonfire, the bone is tied to that one instead, for one kindling. */
    @Override public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isSecondaryUseActive() || !Rest.burning(context.getLevel().getBlockState(context.getClickedPos())))
            return InteractionResult.PASS;
        if (player instanceof ServerPlayer server && context.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD
                && payKindling(server)) {
            ItemStack tied = context.getItemInHand().transmuteCopy(CHARRED);
            tie(tied, context.getClickedPos());
            server.setItemInHand(context.getHand(), tied);
            Bonfire.flare(level, Vec3.atCenterOf(context.getClickedPos()), 0.6f);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (spent || fire(player.getItemInHand(hand)).isEmpty()) return InteractionResult.PASS;
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return spent ? 0 : HOLD; }
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return spent ? ItemUseAnimation.NONE : ItemUseAnimation.BOW; }

    @Override public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (level instanceof ServerLevel server && left % 4 == 0) {
            float done = 1 - (float) left / HOLD;          // motes gather thicker as it takes hold
            server.sendParticles(Bonfire.EMBER, user.getX(), user.getY() + 0.3, user.getZ(), 3 + (int) (14 * done), 0.5, 0.3, 0.5, 0);
        }
    }

    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!(user instanceof ServerPlayer player) || spent) return stack;
        ServerLevel home = player.level().getServer().overworld();
        Optional<BlockPos> fire = fire(stack);
        if (fire.isEmpty()) return stack;
        Passage.go(player, home, () -> {
            if (!Passage.ready(home, fire.get())) return Passage.Look.LATER;
            Optional<Vec3> stand = Rest.home(home, fire.get());
            if (stand.isEmpty()) {          // that fire is out or gone: nothing happens but a dull sound
                player.level().playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 0.7f);
                return Passage.Look.shut(Component.literal("That fire is out"));
            }
            return Passage.Look.open(new TeleportTransition(home, stand.get(), Vec3.ZERO, player.getYRot(), 0, arrived -> {
                Bonfire.flare(home, stand.get(), 0.6f);
                burnOut(player, stack);
            }));
        });
        return stack;
    }

    /** The bone burns out only once its holder has come home. */
    private static void burnOut(ServerPlayer player, ItemStack bone) {
        Inventory bag = player.getInventory();
        for (int i = 0; i < bag.getContainerSize(); i++) if (bag.getItem(i) == bone) bag.setItem(i, bone.transmuteCopy(BURNT));
    }
}
