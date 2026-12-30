package dev.elysium.pigeons;

import dev.birdsandflocks.variant.fabric.mc26_2.bird.SmallBird;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.entity.Pigeon;
import io.github.mortuusars.envelope.world.entity.PigeonVariant;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * A wild pigeon that takes seeds from the hand may stay for good, as a parrot does: it leaves the flock and becomes the mail
 * mod's pigeon, in its own color. That one can live in a pigeonhole, breed and carry mail. The flock flies off from anyone
 * who walks up, but not from someone who sneaks.
 */
final class Befriending {
    private static final int ONE_IN = 4;

    private Befriending() {}

    static InteractionResult use(Player player, Level level, InteractionHand hand, Entity target) {
        ItemStack held = player.getItemInHand(hand);
        if (player.isSpectator() || target.getType() != ElysiumPigeons.PIGEON || !target.isAlive() || !held.is(ElysiumPigeons.FOOD)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        held.consume(1, player);
        PigeonSounds.play(server, (SmallBird) target, PigeonSounds.EAT, 0.6f);
        boolean stays = server.getRandom().nextInt(ONE_IN) == 0 && stay(server, (SmallBird) target);
        ParticleOptions sign = stays ? ParticleTypes.HEART : ParticleTypes.SMOKE;
        server.sendParticles(sign, target.getX(), target.getY() + 0.4, target.getZ(), stays ? 5 : 3, 0.25, 0.2, 0.25, 0.01);
        return InteractionResult.SUCCESS_SERVER;
    }

    private static boolean stay(ServerLevel level, SmallBird wild) {
        Pigeon pigeon = Envelope.EntityTypes.PIGEON.get().create(level, EntitySpawnReason.CONVERSION);
        if (pigeon == null) return false;
        pigeon.snapTo(wild.getX(), wild.getY(), wild.getZ(), wild.getYRot(), 0);
        pigeon.yBodyRot = pigeon.yHeadRot = wild.yBodyRot;
        PigeonVariant.get(level.registryAccess(), variant(PigeonColor.of(wild.getUUID()))).ifPresent(pigeon::setVariant);
        pigeon.setCustomName(wild.getCustomName());
        pigeon.setHealth(pigeon.getMaxHealth() * wild.getHealth() / wild.getMaxHealth());
        if (!level.addFreshEntity(pigeon)) return false;
        wild.discard();
        return true;
    }

    private static ResourceKey<PigeonVariant> variant(PigeonColor color) {
        return switch (color) {
            case GRAY -> PigeonVariant.GRAY;
            case BROWN -> PigeonVariant.BROWN;
            case WHITE -> PigeonVariant.WHITE;
            case PASSENGER -> PigeonVariant.PASSENGER;
        };
    }
}
