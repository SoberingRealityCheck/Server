package dev.elysium.netherlife;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

/** The Nether's own creatures. What lives where is in {@link Cast}. */
public final class Netherlife implements ModInitializer {
    public static final String ID = "elysium_netherlife";
    static final Map<String, SoundEvent> SOUNDS = new HashMap<>();
    public static EntityType<Toad> TOAD;
    public static EntityType<Moth> MOTH;
    public static EntityType<DropBear> DROPBEAR;
    public static EntityType<Mosquito> MOSQUITO;
    /** The rest, by name. */
    public static final Map<String, EntityType<? extends Mob>> KINDS = new java.util.LinkedHashMap<>();

    /** Bark lighting up where a pulse runs; its speed is the way the face looks. */
    public static final SimpleParticleType GLOW = FabricParticleTypes.simple();
    public static Reach REACH;
    public static BlockEntityType<Reach.Joint> JOINT;

    static boolean water(ItemStack s) { return s.is(Items.POTION) && s.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.WATER); }

    /** A bottle of water for the root at this block. */
    static boolean pour(ServerLevel level, BlockPos at, Player by, InteractionHand hand) {
        if (!Reach.drink(level, at, Reach.way(by.getYRot()), 16 + level.getRandom().nextInt(17), by)) {
            level.sendParticles(ParticleTypes.SMOKE, at.getX() + 0.5, at.getY() + 1.1, at.getZ() + 0.5, 6, 0.3, 0.05, 0.3, 0);
            return false;
        }
        by.setItemInHand(hand, ItemUtils.createFilledResult(by.getItemInHand(hand), by, new ItemStack(Items.GLASS_BOTTLE)));
        level.playSound(null, at, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1, 1);
        level.sendParticles(ParticleTypes.SPLASH, at.getX() + 0.5, at.getY() + 1.1, at.getZ() + 0.5, 12, 0.3, 0.1, 0.3, 0);
        return true;
    }

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    private static <T extends Mob> EntityType<T> add(String name, EntityType.EntityFactory<T> make, MobCategory kind, AttributeSupplier.Builder stats, UnaryOperator<EntityType.Builder<T>> size) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        EntityType<T> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, size.apply(EntityType.Builder.of(make, kind)).fireImmune().build(key));
        FabricDefaultAttributeRegistry.register(type, stats);
        return type;
    }

    @Override
    public void onInitialize() {
        for (String s : ("toad.idle toad.hurt dropbear.idle dropbear.hurt mosquito.loop mosquito.hurt mosquito.die moth.ambient moth.hurt moth.death vulture.idle vulture.hurt vessel.idle vessel.hurt vessel.die vessel.warn "
                + "voline.idle voline.hurt pyrno.idle pyrno.hurt giant.idle giant.hurt giant.die cerobeetle.idle cerobeetle.hurt cerobeetle.die warpbeetle.idle warpbeetle.hurt warpbeetle.die whisperer.idle whisperer.hurt whisperer.call vine.hurt vine.die vine.burst vine.down shroomloin.idle shroomloin.hurt shroomloin.die "
                + "glowsquito.idle glowsquito.hurt glowsquito.die blindsight.idle blindsight.hurt blindsight.die blindsight.leap froststalker.idle froststalker.hurt banshee.idle banshee.hurt banshee.die banshee.scream banshee.stun carcass.idle carcass.hurt carcass.die carcass.rise "
                + "embody.idle embody.hurt embody.die serpent.idle serpent.hurt stampede.idle stampede.hurt stampede.die stampede.hungry roller.idle roller.hurt roller.roll warphopper.idle warphopper.hurt warphopper.die spectre.idle spectre.hurt").split(" "))
            SOUNDS.put(s, Registry.register(BuiltInRegistries.SOUND_EVENT, id(s), SoundEvent.createVariableRangeEvent(id(s))));
        TOAD = add("toad", Toad::new, MobCategory.CREATURE, Toad.stats(), b -> b.sized(0.9f, 0.9f).eyeHeight(0.75f).clientTrackingRange(8));
        MOTH = add("moth", Moth::new, MobCategory.AMBIENT, Moth.stats(), b -> b.sized(0.9f, 1.1f).clientTrackingRange(6));
        DROPBEAR = add("dropbear", DropBear::new, MobCategory.MONSTER, DropBear.stats(), b -> b.sized(1.4f, 1.3f).eyeHeight(0.8f).clientTrackingRange(8).notInPeaceful());
        MOSQUITO = add("mosquito", Mosquito::new, MobCategory.MONSTER, Mosquito.stats(), b -> b.sized(0.9f, 0.9f).eyeHeight(0.5f).clientTrackingRange(8).notInPeaceful());
        foe("vulture", Soul.Vulture::new, Foe.stats(18, 0.3, 40), 0.9f, 1.1f);
        foe("vessel", Soul.Vessel::new, Foe.stats(44, 0.19, 24).add(Attributes.KNOCKBACK_RESISTANCE, 1), 1, 2.5f);
        foe("voline", Slag.Voline::new, Foe.stats(10, 0.3, 24), 0.5f, 0.55f);
        beast("pyrno", Slag.Pyrno::new, Beast.stats(50, 0.2).add(Attributes.KNOCKBACK_RESISTANCE, 0.7), 1.6f, 1.7f, 1.6f);
        foe("dwarf", Slag.Dwarf::new, Foe.stats(46, 0.21, 24).add(Attributes.KNOCKBACK_RESISTANCE, 0.8), 1.4f, 2.9f);
        foe("giant", Slag.Giant::new, Foe.stats(110, 0.2, 32).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.STEP_HEIGHT, 1.1), 1.6f, 4.9f);
        beast("cerobeetle", Forest.Cerobeetle::new, Beast.stats(40, 0.2), 1.7f, 1.4f, 1.3f);
        beast("warpbeetle", Forest.Warpbeetle::new, Beast.stats(16, 0.26), 0.8f, 0.6f, 0.5f);
        foe("whisperer", Forest.Whisperer::new, Foe.stats(28, 0.24, 28), 0.7f, 2.3f);
        foe("vine", Forest.Vine::new, Foe.stats(9, 0, 8).add(Attributes.KNOCKBACK_RESISTANCE, 1), 0.9f, 3.2f);
        beast("shroomloin", Forest.Shroomloin::new, Beast.stats(12, 0.25), 0.7f, 0.9f, 0.8f);
        foe("glowsquito", Hunters.Glowsquito::new, Foe.stats(10, 0.3, 24), 0.8f, 0.8f);
        foe("blindsight", Hunters.Blindsight::new, Foe.stats(26, 0.24, 20), 1, 0.9f);
        foe("froststalker", Hunters.Froststalker::new, Foe.stats(22, 0.33, 44), 0.9f, 1.2f);
        foe("banshee", City.Banshee::new, Foe.stats(26, 0.3, 30), 0.9f, 1.3f);
        foe("carcass", City.Carcass::new, Foe.stats(24, 0.27, 28), 0.6f, 1.9f);
        foe("embody", City.Embody::new, Foe.stats(16, 0.28, 24), 0.6f, 1);
        foe("serpent", Serpent::new, Foe.stats(60, 0.3, 40).add(Attributes.KNOCKBACK_RESISTANCE, 1), 1.1f, 1.1f);
        beast("stampede", Calm.Stampede::new, Beast.stats(40, 0.24).add(Attributes.STEP_HEIGHT, 1.1), 1.5f, 3.7f, 3.6f);
        beast("roller", Calm.Roller::new, Beast.stats(34, 0.2), 1.2f, 1.35f, 1.3f);
        beast("warphopper", Calm.Warphopper::new, Beast.stats(20, 0.24), 0.9f, 2.3f, 1.5f);
        beast("spectre", Calm.Spectre::new, Beast.stats(50, 0.3), 3, 0.8f, -2.2f);
        beast("rootling", Roots.Rootling::new, Beast.stats(14, 0.25), 1, 1.1f, 1);
        foe("guard", Roots.Guard::new, Foe.stats(60, 0.22, 32).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.ARMOR, 4).add(Attributes.STEP_HEIGHT, 1.1), 1.6f, 2);
        beast("feeler", Roots.Feeler::new, Beast.stats(8, 0).add(Attributes.KNOCKBACK_RESISTANCE, 1), 0.5f, 0.9f, 0.9f);
        var reach = ResourceKey.create(Registries.BLOCK, id("reaching_root"));
        REACH = Registry.register(BuiltInRegistries.BLOCK, reach, new Reach(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN).strength(1).sound(SoundType.ROOTS).noLootTable().noOcclusion().pushReaction(PushReaction.BLOCK).setId(reach)));
        JOINT = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("reaching_root"), FabricBlockEntityTypeBuilder.create(Reach.Joint::new, REACH).build());
        Registry.register(BuiltInRegistries.PARTICLE_TYPE, id("root_glow"), GLOW);
        PlayerBlockBreakEvents.AFTER.register((level, player, at, state, entity) -> { if (level instanceof ServerLevel l && Pulse.carries(state) && !(state.getBlock() instanceof Reach)) Pulse.cut(l, at, player); });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player.isSpectator() || !water(player.getItemInHand(hand)) || !Pulse.carries(level.getBlockState(hit.getBlockPos()))) return InteractionResult.PASS;
            return !(level instanceof ServerLevel l) || pour(l, hit.getBlockPos(), player, hand) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        });
        ServerTickEvents.END_LEVEL_TICK.register(Cast::tick);
        ServerTickEvents.END_LEVEL_TICK.register(Pulse::tick);
    }

    private static <T extends Foe> void foe(String name, EntityType.EntityFactory<T> make, AttributeSupplier.Builder stats, float wide, float high) {
        KINDS.put(name, add(name, make, MobCategory.MONSTER, stats, b -> b.sized(wide, high).eyeHeight(high * 0.85f).clientTrackingRange(10).notInPeaceful()));
    }

    /** seat: how high over its feet a rider sits, or hangs. */
    private static <T extends Beast> void beast(String name, EntityType.EntityFactory<T> make, AttributeSupplier.Builder stats, float wide, float high, float seat) {
        KINDS.put(name, add(name, make, MobCategory.CREATURE, stats, b -> b.sized(wide, high).eyeHeight(high * 0.85f).passengerAttachments(seat).clientTrackingRange(10)));
    }
}
