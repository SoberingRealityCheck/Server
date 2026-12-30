import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.block.mailbox.InboxStorage;
import io.github.mortuusars.envelope.world.block.mailbox.MailboxBlock;
import io.github.mortuusars.envelope.world.block.mailbox.MailboxBlockEntity;
import io.github.mortuusars.envelope.world.entity.Pigeon;
import io.github.mortuusars.envelope.world.mail.MailService;
import io.github.mortuusars.envelope.world.mail.address.type.BlockAddress;
import io.github.mortuusars.envelope.world.mail.delivery.TravelDuration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.TreeMap;

/** Mail in the running game, for `call MailTest ...` in ../../elysium-moments/test/Stage.java (run.py --with this file). */
public class MailTest {
    private static final Map<String, BlockPos> BOXES = new TreeMap<>();

    public static String run(ServerPlayer player, String line) {
        ServerLevel level = player.level();
        String[] a = line.split(" ");
        MailService mail = MailService.of(level);
        switch (a[0]) {
            case "times" -> {                                          // times: one leg, in minutes
                StringBuilder out = new StringBuilder();
                for (int d : new int[]{100, 1000, 10_000, 100_000, 1_000_000, 4_000_000, 8_000_000, 20_000_000})
                    out.append(String.format("%d m %.1f min | ", d, TravelDuration.basedOnDistance(d, 25).ticks() / 1200.0));
                return out.toString();
            }
            case "box" -> {                                            // box NAME DX DY DZ: an open mailbox beside the player
                BlockPos pos = player.blockPosition().offset(Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]));
                level.setBlockAndUpdate(pos, Envelope.Blocks.MAILBOX.get().defaultBlockState().setValue(MailboxBlock.OPEN, true));
                MailboxBlockEntity box = (MailboxBlockEntity) level.getBlockEntity(pos);
                box.setAddress(new BlockAddress(a[1]));
                BOXES.put(a[1], pos);
                return a[1] + " at " + pos.toShortString() + " is " + box.getAddress();
            }
            case "far" -> {                                            // far NAME X Y Z: a mailbox somewhere that isn't loaded
                BlockPos pos = new BlockPos(Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]));
                return a[1] + " is " + mail.getMailboxes().correctOrRegisterIfNeeded(new BlockAddress(a[1]), pos);
            }
            case "load" -> {                                           // load FROM TO: a letter and seeds, for whichever pigeon comes by
                MailboxBlockEntity from = (MailboxBlockEntity) level.getBlockEntity(BOXES.get(a[1]));
                from.setItem(MailboxBlockEntity.SLOT_MAIL, letter(a[2]));
                from.setItem(MailboxBlockEntity.SLOT_PIGEON_FOOD, new ItemStack(Items.WHEAT_SEEDS, 8));
                return "loaded";
            }
            case "send" -> {                                           // send FROM TO COUNT: with a pigeon of its own
                MailboxBlockEntity from = (MailboxBlockEntity) level.getBlockEntity(BOXES.get(a[1]));
                from.setItem(MailboxBlockEntity.SLOT_MAIL, letter(a[2]));
                from.setItem(MailboxBlockEntity.SLOT_PIGEON_FOOD, new ItemStack(Items.WHEAT_SEEDS, 8));
                Pigeon pigeon = Envelope.EntityTypes.PIGEON.get().spawn(level, BOXES.get(a[1]).above(), EntitySpawnReason.EVENT);
                boolean gone = from.tryStartDelivery(pigeon);
                var route = pigeon.getCurrentDelivery().orElseThrow().getRoute();
                return "sent " + gone + ", " + route.getDistance(level) + " blocks, there after " + String.format("%.1f min", route.getFullTravelDuration().ticks() / 1200.0);
            }
            case "open" -> {                                           // open NAME: the mailbox's own screen
                ((MailboxBlockEntity) level.getBlockEntity(BOXES.get(a[1]))).openMenu(player);
                return "open";
            }
            case "tag" -> {                                            // tag NAME: the address tag's screen, as from a click on the mailbox
                BlockPos pos = BOXES.get(a[1]);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Envelope.Items.ADDRESS_TAG.get()));
                return "tag " + level.getBlockState(pos).useItemOn(player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
            }
            case "state" -> {                                          // state: couriers on their way, and what each mailbox holds
                StringBuilder out = new StringBuilder("time " + level.getGameTime());
                level.getAllEntities().forEach(e -> { if (e instanceof Pigeon p) out.append(" | pigeon ").append(p.blockPosition().toShortString()).append(p.getCurrentDelivery().isEmpty() ? "" : " " + p.getCurrentDelivery().get().getPhase() + " " + p.getCurrentDelivery().get().getPhaseProgress()).append(p.canStartDelivery() ? " ready " : " busy ").append(p.getMailboxHandler()); });
                out.append(" | bright ").append(level.isBrightOutside()).append(", mailboxes known around ").append(level.getPoiManager().getInRange(h -> h.is(Envelope.PoiTypes.MAILBOX), player.blockPosition(), 48, net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY).count());
                mail.getBackgroundDelivery().getActiveCouriers().forEach(c -> out.append(" | away ").append(c.getDelivery().getPhase()).append(" ").append(c.getDelivery().getPhaseProgress()));
                BOXES.forEach((n, p) -> { if (level.getBlockEntity(p) instanceof MailboxBlockEntity b) out.append(" | ").append(n).append(" ").append(b.getAllMail()).append(b.isAvailableForPickup() ? " open" : " shut"); });
                return out.toString();
            }
            case "inbox" -> {                                          // inbox NAME: what waits at a mailbox that isn't loaded
                return a[1] + " " + InboxStorage.get(level).getForDelivery(new BlockAddress(a[1])).map(i -> i.getAllMail());
            }
        }
        throw new IllegalArgumentException(line);
    }

    private static ItemStack letter(String to) {
        ItemStack letter = new ItemStack(Envelope.Items.LETTER.get());
        letter.set(DataComponents.CUSTOM_NAME, Component.literal("to " + to));
        letter.set(Envelope.DataComponents.MAIL_ADDRESS_TAG, new BlockAddress(to));
        return letter;
    }
}
