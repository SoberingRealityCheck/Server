package dev.elysium.thermal;

import dev.elysium.thermal.mixin.FloatCounterAccessor;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class ElysiumThermal implements ModInitializer {
    public static Item CORE;
    /** Shared with elysium-sentry, which adds its drone. New robot enemies go in this tag. */
    private static final TagKey<EntityType<?>> ROBOTS = TagKey.create(Registries.ENTITY_TYPE,
            Identifier.fromNamespaceAndPath("elysium", "robot_enemies"));

    @Override
    public void onInitialize() {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath("elysium_thermal", "unstable_core"));
        CORE = Registry.register(BuiltInRegistries.ITEM, key,
                new CoreItem(new Item.Properties().setId(key).stacksTo(64).useCooldown(1.5F)));
        PayloadTypeRegistry.clientboundPlay().register(Column.TYPE, Column.CODEC);
        ServerTickEvents.END_LEVEL_TICK.register(ElysiumThermal::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> Columns.clear());
        Drops.register(LootTableEvents.MODIFY, ROBOTS);
    }

    /** Open a column where a core landed, on any face. */
    static void vent(ServerLevel level, Vec3 hit, Direction face, RandomSource random) {
        float radius = 2.5F + random.nextFloat() * 1.0F;
        float height = 42.0F + random.nextFloat() * 14.0F;
        // long enough to ride all the way up: a full-height climb takes about 4 seconds
        int life = 100 + random.nextInt(21);
        float strength = 0.9F + random.nextFloat() * 0.2F;
        float twist = (random.nextBoolean() ? 1 : -1) * (0.25F + random.nextFloat() * 0.2F);

        Vec3 base = hit;
        if (face.getAxis().isHorizontal()) {
            // a wall: stand the column just off it, so it carries you up the face
            base = hit.add(face.getStepX() * radius * 0.75, 0, face.getStepZ() * radius * 0.75);
            base = ground(level, base, 8, 2);
        } else if (face == Direction.DOWN) {
            // a ceiling: the air starts on the floor under it
            base = ground(level, hit.add(0, -0.2, 0), 12, 0);
        }
        Column c = new Column(base, radius, height, life, strength, twist);
        Columns.add(level, c);
        for (ServerPlayer p : PlayerLookup.around(level, base, 128)) {
            if (ServerPlayNetworking.canSend(p, Column.TYPE)) ServerPlayNetworking.send(p, c);
        }
    }

    /** The floor below a point, or `fallback` blocks under it when there is none within reach. */
    private static Vec3 ground(ServerLevel level, Vec3 from, int reach, int fallback) {
        BlockPos.MutableBlockPos p = BlockPos.containing(from).mutable();
        for (int i = 0; i <= reach; i++) {
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) return new Vec3(from.x, p.getY() + 1, from.z);
            p.move(Direction.DOWN);
        }
        return from.add(0, -fallback, 0);
    }

    private static void tick(ServerLevel level) {
        if (Columns.in(level).isEmpty()) return;
        for (ServerPlayer player : level.players()) {
            Column c = Columns.at(player);
            if (c == null) continue;
            // the same fall protection a vanilla wind charge gives: nothing above the launch point hurts
            player.setIgnoreFallDamageFromCurrentImpulse(true, c.base);
            player.fallDistance = 0;
            ((FloatCounterAccessor) player.connection).elysium$setFloatingTicks(0);
            readyGlider(player);
        }
        Columns.tick(level);
    }

    /** A glider only opens from a hand. Move a carried one into an empty off hand, so there is no fumbling. */
    private static void readyGlider(ServerPlayer player) {
        if (isGlider(player.getMainHandItem()) || !player.getOffhandItem().isEmpty()) return;
        var inventory = player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inventory.getItem(i);
            if (isGlider(stack)) {
                inventory.setItem(i, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, stack);
                return;
            }
        }
    }

    private static boolean isGlider(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("reliable_gliders:glider");
    }
}
