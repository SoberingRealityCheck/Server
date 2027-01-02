package dev.elysium.atlas.bonfire;

import dev.elysium.atlas.gate.Gates;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

/**
 * The bonfire: a lit campfire that has been offered a little Estus burns gold from then on, and its embers lean towards
 * the nearest gate nobody has woken. Nothing in the game says so. What counts as kindling is the item tag
 * elysium_atlas:kindling.
 */
public final class Bonfire {
    public static final SimpleParticleType EMBER = new SimpleParticleType(true) {};
    public static final TagKey<Item> KINDLING = TagKey.create(Registries.ITEM, id("kindling"));
    public static Block KINDLED;

    private Bonfire() {}

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("elysium_atlas", name); }

    public static void register() {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id("kindled_campfire"));
        KINDLED = Registry.register(BuiltInRegistries.BLOCK, key,
                new KindledCampfireBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.CAMPFIRE).setId(key)));
        // Fabric adds the method to the class at run time; a plain javac build has to be told.
        ((net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityType) (Object) net.minecraft.world.level.block.entity.BlockEntityTypes.CAMPFIRE).addValidBlock(KINDLED);
        Registry.register(BuiltInRegistries.PARTICLE_TYPE, id("ember"), EMBER);
        ReturnBone.register();
        Rest.register();
        Travel.register();
    }

    /** Whether this is a campfire that would take what is held out to it. */
    public static boolean takes(BlockState state, ItemStack stack) {
        return state.is(Blocks.CAMPFIRE) && state.getValue(CampfireBlock.LIT) && stack.is(KINDLING);
    }

    /** A fire on a moving ship cannot be a bonfire: a ship is a camp and never a hearth. */
    public static boolean aboard(Level level, BlockPos pos) { return Ships.aboard(level, pos); }

    /** Turns a lit campfire into a bonfire, keeping whatever was cooking on it. */
    public static void kindle(ServerLevel level, BlockPos pos, BlockState campfire) {
        swap(level, pos, burning(campfire));
        flare(level, Vec3.atCenterOf(pos), 1);
        point(level, pos);
        Gates.kindled(level, pos);
    }

    /** A bonfire built into a ship goes back to being a campfire, still burning if it was. */
    static void unkindle(ServerLevel level, BlockPos pos, BlockState kindled) {
        swap(level, pos, Blocks.CAMPFIRE.withPropertiesOf(kindled));
    }

    private static void swap(ServerLevel level, BlockPos pos, BlockState next) {
        BlockEntity before = level.getBlockEntity(pos);
        CompoundTag cooking = before == null ? null : before.saveWithoutMetadata(level.registryAccess());
        level.removeBlockEntity(pos);   // first, or changing the block would throw the food on the ground
        level.setBlock(pos, next, Block.UPDATE_ALL);
        BlockEntity after = level.getBlockEntity(pos);
        if (after != null && cooking != null) {
            after.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), cooking));
            after.setChanged();
            level.sendBlockUpdated(pos, next, next, Block.UPDATE_CLIENTS);
        }
    }

    /** The bonfire a campfire becomes, whether it was lit or cold. */
    public static BlockState burning(BlockState campfire) { return KINDLED.withPropertiesOf(campfire).setValue(CampfireBlock.LIT, true); }

    /**
     * The moment an offering of Estus takes: gold sparks climbing and the sound of it, about {@code at}. 1 is a campfire;
     * something larger, such as a gate, asks for more.
     */
    public static void flare(ServerLevel level, Vec3 at, float size) {
        level.sendParticles(EMBER, at.x, at.y + 0.6 * size, at.z, Math.round(160 * size * size), 0.25 * size, 0.7 * size, 0.25 * size, 0);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.7f * size, 0.6f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 0.8f * size, 0.6f);
    }

    /** The fire a player meant to go to is out or gone: a puff of smoke about them and a dull hiss. */
    static void out(ServerPlayer player) {
        player.level().sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 1, player.getZ(), 20, 0.3, 0.5, 0.3, 0.02);
        player.level().playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 0.7f);
    }

    /**
     * Sets a bonfire's embers towards the nearest sleeping gate, a moment from now: gates are looked for off the server
     * thread. Called again and again while the fire is loaded, so a gate that wakes is soon let go.
     */
    static void point(ServerLevel level, BlockPos pos) {
        if (level.dimension() != Level.OVERWORLD) return;
        BlockPos at = pos.immutable();
        Gates.nearestAsleep(level.getServer(), at.getX(), at.getZ()).thenAcceptAsync(gate -> lean(level, at, gate), level.getServer());
    }

    private static void lean(ServerLevel level, BlockPos pos, Gates.Gate gate) {
        if (!level.isLoaded(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (!state.is(KINDLED)) return;
        int lean = gate == null ? 0 : sector(pos, gate);
        if (state.getValue(KindledCampfireBlock.LEAN) != lean)
            level.setBlock(pos, state.setValue(KindledCampfireBlock.LEAN, lean), Block.UPDATE_CLIENTS);
    }

    /** Which of sixteen ways a gate lies, 1 to 16 from east through south. */
    private static int sector(BlockPos pos, Gates.Gate gate) {
        // The hall settles a few hundred blocks from the gate's place; aim at the tear itself once it is known.
        BlockPos tear = Gates.world().tear(gate);
        double dx = (tear != null ? tear.getX() : gate.x()) - pos.getX(), dz = (tear != null ? tear.getZ() : gate.z()) - pos.getZ();
        return Math.floorMod((int) Math.round(Math.atan2(dz, dx) / (Math.PI / 8)), 16) + 1;
    }

    /** The level direction a lean stands for. */
    public static Vec3 toward(int lean) {
        if (lean == 0) return Vec3.ZERO;
        double angle = (lean - 1) * Math.PI / 8;
        return new Vec3(Math.cos(angle), 0, Math.sin(angle));
    }
}
