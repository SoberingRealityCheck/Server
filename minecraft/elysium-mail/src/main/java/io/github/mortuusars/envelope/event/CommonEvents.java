package io.github.mortuusars.envelope.event;

import io.github.mortuusars.envelope.world.mail.address.type.BlockAddress;
import io.github.mortuusars.envelope.world.block.mailbox.Mailboxes;
import io.github.mortuusars.envelope.world.block.mailbox.MailboxBlockEntity;
import net.minecraft.core.cauldron.CauldronInteractions;
import io.github.mortuusars.envelope.Config;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.block.dispenser.PlaceBlockDispenseItemBehavior;
import io.github.mortuusars.envelope.world.entity.Pigeon;
import io.github.mortuusars.envelope.world.entity.PigeonVariant;
import io.github.mortuusars.envelope.world.item.SealStampItem;
import io.github.mortuusars.envelope.world.item.mail.Mail;
import io.github.mortuusars.envelope.world.mail.MailService;
import net.minecraft.core.cauldron.CauldronInteraction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.function.Consumer;

public class CommonEvents {
    public static void commonSetup() {
        MailService.init();

        PlaceBlockDispenseItemBehavior placeBlockBehavior = new PlaceBlockDispenseItemBehavior();
        DispenserBlock.registerBehavior(Envelope.Items.PACKAGE.get(), placeBlockBehavior);
        DispenserBlock.registerBehavior(Envelope.Items.SEALED_PACKAGE.get(), placeBlockBehavior);

        CauldronInteraction clearColor = (blockState, level, blockPos, player, interactionHand, stack) -> {
            if (!(stack.getItem() instanceof SealStampItem)) {
                return InteractionResult.TRY_WITH_EMPTY_HAND;
            }

            if (!level.isClientSide()) {
                ItemStack result = stack.transmuteCopy(Envelope.Items.SEAL_STAMP.get());
                result.remove(Envelope.DataComponents.SEAL_STAMP_MATERIAL);
                player.setItemInHand(interactionHand, result);
                LayeredCauldronBlock.lowerFillLevel(blockState, level, blockPos);
            }

            level.playSound(player, player, SoundEvents.BOTTLE_EMPTY, SoundSource.PLAYERS, 1, 1);

            return InteractionResult.SUCCESS;
        };
        Envelope.Items.DYED_SEAL_STAMPS.values()
              .forEach(dyedStamp -> CauldronInteractions.WATER.put(dyedStamp.get(), clearColor));
    }

    public static void levelTick(Level level) {
    }

    /**
     * Fired before level data storage is saved.
     */
    /**
     * Mail lies in loaded mailboxes until they unload, which a crash never gets to, and a server that stops may only do after
     * its last save. So each save also writes down what they hold.
     */
    public static void saveLevelData(ServerLevel level) {
        if (level.dimension() == Level.OVERWORLD) {
            Mailboxes mailboxes = MailService.of(level).getMailboxes();
            for (BlockAddress address : mailboxes.getAllAddresses()) {
                mailboxes.getBlockEntityOf(address).ifPresent(MailboxBlockEntity::saveInbox);
            }
        }
    }

    public static void entityLeaveLevel(Level level, Entity entity) {
    }

    public static void livingDeath(LivingEntity entity, DamageSource source) {
        if (entity.getRandom().nextDouble() < Config.Server.PIGEON_ARCHIMEDES_CHANCE.get()
              && entity.level().dimension() == Level.OVERWORLD
              && source.getEntity() instanceof ServerPlayer player
              && entity.is(Envelope.Tags.EntityTypes.SPAWNS_ARCHIMEDES)
              && source.is(Envelope.Tags.DamageTypes.SPAWNS_ARCHIMEDES)
              && player.level().getEntitiesOfClass(
              Pigeon.class, new AABB(entity.blockPosition()).inflate(48, 32, 48)).size() < 8) {
            @Nullable Pigeon pigeon = Envelope.EntityTypes.PIGEON.get().spawn(player.level(), entity.blockPosition(), EntitySpawnReason.TRIGGERED);
            if (pigeon == null) {
                Envelope.LOGGER.warn("Cannot spawn Archimedes :(");
                return;
            }

            pigeon.setVariant(PigeonVariant.getOrThrow(entity.registryAccess(), PigeonVariant.ARCHIMEDES));
            pigeon.snapTo(entity.getBoundingBox().getCenter());
            pigeon.getWanderGoal().trigger();
            pigeon.onAppeared(player.level());
            Vec3 direction = entity.position().subtract(source.getSourcePosition());
            pigeon.setDeltaMovement(direction.normalize().scale(0.75));

            Envelope.CriteriaTriggers.SPAWN_ARCHIMEDES.get().trigger(player);
        }
    }

    public static Optional<TooltipComponent> modifyTooltipImage(Optional<TooltipComponent> original, ItemStack stack) {
        return Mail.modifyTooltipImage(stack, original);
    }

    public static void appendTooltipLines(ItemStack stack, Item.TooltipContext tooltipContext, @Nullable Player player,
                                          TooltipFlag tooltipFlag, Consumer<Component> consumer) {
        Mail.appendTooltipLines(stack, consumer, tooltipContext, player, tooltipFlag);
    }
}
