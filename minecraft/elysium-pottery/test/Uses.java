import dev.elysium.pottery.*;
import dev.elysium.pottery.clay.*;
import dev.elysium.pottery.client.PaintScreen;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;

/** What a player does with pots, and whether the counts still add up afterwards. */
class Uses {
    static final BlockPos O = Bench.O;
    final Bench b;
    Uses(Bench b) { this.b = b; }

    static void check(String what, boolean ok) { Bench.say((ok ? "ok    " : "WRONG ") + what); }
    static ItemStack pot(int form, Vessel v, boolean fired) {
        Pot p = Bench.show().get(form);
        ItemStack s = Bench.item(fired ? p : new Pot(p.form(), p.clay(), p.seed(), new int[0], List.of(), null), ItemStack.EMPTY);
        s.set(ElysiumPottery.VESSEL, v);
        return s;
    }
    PotEntity stand(ServerLevel l, BlockPos at, ItemStack pot) {
        l.setBlockAndUpdate(at, ElysiumPottery.POT_BLOCK.defaultBlockState());
        PotEntity e = (PotEntity) l.getBlockEntity(at); e.applyComponentsFromItemStack(pot); e.stand(0, 0, 20); return e;
    }
    /** Right click on the server, at this height on the block's near side. */
    void use(ServerLevel l, BlockPos at, ItemStack held, double up, boolean crouch) {
        var p = b.me();
        p.setItemInHand(InteractionHand.MAIN_HAND, held); p.setShiftKeyDown(crouch);
        p.gameMode.useItemOn(p, l, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(at.getX() + .5, at.getY() + up, at.getZ() + .8), Direction.SOUTH, at, false));
        p.setShiftKeyDown(false);
    }
    int have(Item i) { return b.me().getInventory().countItem(i); }
    static int in(PotEntity e, Item i) { ItemStack s = e.contents(); return s.is(i) ? s.getCount() : 0; }
    void clear() { b.me().getInventory().clearContent(); }

    void fill() {
        b.then(5, () -> b.command("gamemode survival @a"));
        b.then(5, () -> b.command("attribute @p minecraft:gravity base set 0"));
        b.server(5, l -> {
            var inv = b.me().getInventory();
            clear(); PotEntity raw = stand(l, O, pot(4, Vessel.CUP, false));
            use(l, O, new ItemStack(Items.HONEY_BOTTLE, 16), .2, false);
            check("a raw cup takes nothing", raw.contents().isEmpty() && have(Items.HONEY_BOTTLE) == 16);

            clear(); PotEntity cup = stand(l, O, pot(4, Vessel.CUP, true));
            use(l, O, new ItemStack(Items.MUSHROOM_STEW), .2, false);
            check("a cup refuses stew", cup.contents().isEmpty() && have(Items.MUSHROOM_STEW) == 1);
            clear(); use(l, O, new ItemStack(Items.HONEY_BOTTLE, 10), .2, false); use(l, O, new ItemStack(Items.HONEY_BOTTLE, 10), .2, false);
            check("a cup takes 16 of 20, the rest stays", in(cup, Items.HONEY_BOTTLE) == 16 && have(Items.HONEY_BOTTLE) == 4);
            clear(); for (int i = 0; i < 3; i++) use(l, O, ItemStack.EMPTY, .2, false);
            check("three sips: " + in(cup, Items.HONEY_BOTTLE) + " left, " + have(Items.GLASS_BOTTLE) + " bottles back", in(cup, Items.HONEY_BOTTLE) + have(Items.GLASS_BOTTLE) == 16 && have(Items.GLASS_BOTTLE) >= 1);

            BlockEntity again = BlockEntity.loadStatic(O, l.getBlockState(O), cup.saveWithFullMetadata(l.registryAccess()), l.registryAccess());
            check("saved and loaded the same", again instanceof PotEntity p && ItemStack.matches(p.asItem(), cup.asItem()));
            BlockPos far = new BlockPos(-548020, 70, 434672); cup.stand(.2f, -.1f, 40);
            BlockEntity there = BlockEntity.loadStatic(far, l.getBlockState(O), cup.saveWithFullMetadata(l.registryAccess()), l.registryAccess());
            there = BlockEntity.loadStatic(far, l.getBlockState(O), there.saveWithFullMetadata(l.registryAccess()), l.registryAccess());
            check("far from the middle of the world it stands where it stood", there instanceof PotEntity p && p.x() == cup.x() && p.z() == cup.z() && p.x() != 0);
            BlockPos wheel = O.offset(3, 0, 0); l.setBlockAndUpdate(wheel, ElysiumPottery.WHEEL.defaultBlockState()); use(l, wheel, new ItemStack(Items.CLAY_BALL, 1), .9, false);
            check("the wheel has clay", ((WheelEntity) l.getBlockEntity(wheel)).balls() == 1);
            ((net.minecraft.world.Clearable) l.getBlockEntity(wheel)).clearContent(); l.removeBlock(wheel, false);
            check("taken aboard a ship, the wheel leaves no clay behind", l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(wheel).inflate(2)).isEmpty());
            int left = in(cup, Items.HONEY_BOTTLE);
            clear(); use(l, O, ItemStack.EMPTY, .2, true);
            check("picked up with its drink", l.getBlockState(O).isAir() && Vessel.in(b.me().getMainHandItem()).getCount() == left);
            ItemStack held = b.me().getMainHandItem(); held.finishUsingItem(l, b.me());
            check("drunk from the hand", Vessel.in(held).getCount() == left - 1 && have(Items.GLASS_BOTTLE) == 1);

            clear(); PotEntity bowl = stand(l, O, pot(1, Vessel.BOWL, true));
            for (int i = 0; i < 3; i++) use(l, O, new ItemStack(Items.MUSHROOM_STEW), .2, false);
            use(l, O, new ItemStack(Items.RABBIT_STEW), .2, false);
            BlockEntity stew = BlockEntity.loadStatic(O, l.getBlockState(O), bowl.saveWithFullMetadata(l.registryAccess()), l.registryAccess());
            check("3 stews saved and loaded", stew instanceof PotEntity p && in(p, Items.MUSHROOM_STEW) == 3);
            check("a bowl holds 3 stews and no second kind", in(bowl, Items.MUSHROOM_STEW) == 3 && have(Items.RABBIT_STEW) == 1);
            clear(); b.me().getFoodData().setFoodLevel(6); use(l, O, ItemStack.EMPTY, .2, false);
            check("a bite gives the bowl back: " + bowl.contents() + ", " + have(Items.BOWL), in(bowl, Items.MUSHROOM_STEW) == 2 && have(Items.BOWL) == 1);

            // in the inventory: slot 9 holds the cup, and the cursor does the rest
            clear(); inv.setItem(9, pot(4, Vessel.CUP, true)); var menu = b.me().inventoryMenu;
            menu.setCarried(new ItemStack(Items.HONEY_BOTTLE, 12)); menu.clicked(9, 1, ContainerInput.PICKUP, b.me());
            check("filled in its slot", menu.getCarried().isEmpty() && Vessel.in(inv.getItem(9)).getCount() == 12);
            menu.clicked(9, 1, ContainerInput.PICKUP, b.me());
            check("emptied in its slot", menu.getCarried().getCount() == 12 && Vessel.in(inv.getItem(9)).isEmpty());
            menu.setCarried(inv.getItem(9).copy()); inv.setItem(9, ItemStack.EMPTY); inv.setItem(10, new ItemStack(Items.HONEY_BOTTLE, 7));
            menu.clicked(10, 1, ContainerInput.PICKUP, b.me());
            check("filled from the cursor", inv.getItem(10).isEmpty() && Vessel.in(menu.getCarried()).getCount() == 7);
            menu.clicked(11, 1, ContainerInput.PICKUP, b.me());
            check("poured into an empty slot", inv.getItem(11).getCount() == 7 && Vessel.in(menu.getCarried()).isEmpty());
            menu.setCarried(ItemStack.EMPTY);
            clear(); ItemStack stews = pot(1, Vessel.BOWL, true); inv.setItem(9, stews);
            for (int i = 0; i < 18; i++) { menu.setCarried(new ItemStack(Items.MUSHROOM_STEW)); menu.clicked(9, 1, ContainerInput.PICKUP, b.me()); if (!menu.getCarried().isEmpty()) inv.add(menu.getCarried()); }
            int inside = Vessel.in(inv.getItem(9)).getCount(); menu.setCarried(ItemStack.EMPTY);
            check("18 stews: " + inside + " in the bowl, " + have(Items.MUSHROOM_STEW) + " beside it", inside == 16 && have(Items.MUSHROOM_STEW) == 2);
            menu.clicked(9, 1, ContainerInput.PICKUP, b.me());
            check("one comes out at a time", menu.getCarried().getCount() == 1 && Vessel.in(inv.getItem(9)).getCount() == 15); menu.setCarried(ItemStack.EMPTY);

            clear(); use(l, O, new ItemStack(Items.STICK), .2, false); l.destroyBlock(O, true, b.me());
            int dropped = l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(O).inflate(3)).stream().filter(i -> i.getItem().is(ElysiumPottery.POT_ITEM)).mapToInt(i -> Vessel.in(i.getItem()).getCount()).sum();
            check("broken, it drops once with its 2 stews", dropped == 2);
            l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(O).inflate(6)).forEach(net.minecraft.world.entity.Entity::discard);
            clear();
        });
        b.then(5, () -> b.command("gamemode creative @a"));
    }

    /** What the pack's own food and drink count as, and one of each kind in a pot. */
    void menu() {
        b.server(5, l -> {
            Map<String, List<String>> kinds = new TreeMap<>();
            var all = new ArrayList<ItemStack>(); for (Item i : BuiltInRegistries.ITEM) all.add(new ItemStack(i));
            for (ItemStack s : all) { String k = null; for (Vessel v : Vessel.values()) { ItemStack p = pot(1, v, true); b.me().setItemInHand(InteractionHand.MAIN_HAND, p); if (s.has(DataComponents.CONSUMABLE)) { b.me().inventoryMenu.setCarried(s.copy()); b.me().getInventory().setItem(9, p); b.me().inventoryMenu.clicked(9, 1, ContainerInput.PICKUP, b.me()); if (!Vessel.in(p).isEmpty()) k = v.name(); } } b.me().inventoryMenu.setCarried(ItemStack.EMPTY);
                if (s.has(DataComponents.CONSUMABLE)) kinds.computeIfAbsent(k == null ? "NEITHER" : k, q -> new ArrayList<>()).add(BuiltInRegistries.ITEM.getKey(s.getItem()).toString().replace("minecraft:", "")); }
            kinds.forEach((k, v) -> Bench.say(k + " " + v.size() + ": " + v));
            clear();
            // Whatever is eaten from a pot must leave the same things behind as when it is eaten without one.
            b.command("gamemode survival @a");
            java.util.function.Supplier<Map<String, Integer>> bag = () -> { Map<String, Integer> m = new TreeMap<>(); for (ItemStack i : b.me().getInventory()) if (!i.isEmpty() && !i.is(ElysiumPottery.POT_ITEM)) m.merge(i.getItem().toString(), i.getCount(), Integer::sum); return m; };
            var g = new ArrayList<ItemStack>(); for (String i : new String[]{"minecraft:potion", "elysium_forage:tea_leaves", "elysium_forage:wild_petals"}) { Item it = BuiltInRegistries.ITEM.getValue(Identifier.parse(i)); if (it != Items.AIR) g.add(it == Items.POTION ? net.minecraft.world.item.alchemy.PotionContents.createItemStack(it, net.minecraft.world.item.alchemy.Potions.WATER) : new ItemStack(it)); }
            while (g.size() < 9) g.add(ItemStack.EMPTY);
            var grid = CraftingInput.of(3, 3, g);
            ItemStack tea = l.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, l).map(r -> r.value().assemble(grid)).orElse(ItemStack.EMPTY);
            Bench.say("brewed " + tea);
            if (!tea.isEmpty()) { ItemStack mug = pot(4, Vessel.CUP, true); b.me().getInventory().setItem(9, mug); b.me().inventoryMenu.setCarried(tea.copyWithCount(5)); b.me().inventoryMenu.clicked(9, 1, ContainerInput.PICKUP, b.me()); b.me().inventoryMenu.setCarried(ItemStack.EMPTY);
                check("a mug holds 5 of our own brew: " + Vessel.in(b.me().getInventory().getItem(9)), Vessel.in(b.me().getInventory().getItem(9)).getCount() == 5); all.add(tea); }
            int same = 0, n = 0;
            for (ItemStack s : all) if (s.has(DataComponents.CONSUMABLE) && !s.is(Items.CHORUS_FRUIT)) {
                n++;
                clear(); ItemStack rest = s.copy().finishUsingItem(l, b.me()); b.me().setItemInHand(InteractionHand.MAIN_HAND, rest); var plain = bag.get();
                clear(); ItemStack p = pot(1, s.get(DataComponents.CONSUMABLE).animation() == ItemUseAnimation.DRINK ? Vessel.CUP : Vessel.BOWL, true); p.set(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(s)));
                p.finishUsingItem(l, b.me()); var potted = bag.get();
                if (plain.equals(potted) && Vessel.in(p).isEmpty()) same++; else Bench.say("DIFFERS " + s + " " + plain + " " + potted);
            }
            check(same + " of " + n + " foods leave the same behind", same == n);
            clear(); b.me().removeAllEffects(); b.me().setHealth(20); b.command("gamemode creative @a");
        });
    }

    void glaze() {
        b.server(5, l -> {
            var rm = l.getServer().getRecipeManager();
            java.util.function.Function<List<ItemStack>, ItemStack> craft = in -> { var g = new ArrayList<>(in); while (g.size() < 9) g.add(ItemStack.EMPTY); var c = CraftingInput.of(3, 3, g); return rm.getRecipeFor(RecipeType.CRAFTING, c, l).map(r -> r.value().assemble(c)).orElse(ItemStack.EMPTY); };
            ItemStack b1 = new ItemStack(Items.BOWL), S = new ItemStack(Items.SPRUCE_SLAB), T = new ItemStack(Items.STICK), A = new ItemStack(Items.SMOOTH_STONE_SLAB), B = new ItemStack(Items.BRICK), E = ItemStack.EMPTY;
            check("wheel recipe", craft.apply(List.of(S, S, S, T, A, T, T, A, T)).is(ElysiumPottery.WHEEL.asItem()));
            check("firebox recipe", craft.apply(List.of(B, B, B, B, new ItemStack(Items.CHARCOAL), B, B, B, B)).is(ElysiumPottery.FIREBOX.asItem()));
            Item[][] mixes = {{ElysiumPottery.WOOD_ASH, ElysiumPottery.WOOD_ASH, Items.QUARTZ}, {Items.RAW_IRON, Items.QUARTZ, ElysiumPottery.WOOD_ASH}, {Items.QUARTZ, Items.QUARTZ, Items.RAW_COPPER}, {Items.QUARTZ, Items.LAPIS_LAZULI, Items.LAPIS_LAZULI}, {Items.BONE_MEAL, Items.BONE_MEAL, Items.DIORITE}, {Items.QUARTZ, Items.AMETHYST_SHARD}};
            for (int i = 0; i < mixes.length; i++) {
                var in = new ArrayList<>(List.of(b1)); for (Item m : mixes[i]) in.add(new ItemStack(m));
                ItemStack out = craft.apply(in);
                check("glaze of " + Arrays.toString(mixes[i]) + String.format(" #%06x", out.has(DataComponents.DYED_COLOR) ? out.get(DataComponents.DYED_COLOR).rgb() : 0), out.is(ElysiumPottery.GLAZE_ITEM));
                b.me().getInventory().setItem(i, out);
                ItemStack dip = out.copy(), other = i % 2 == 0 ? ItemStack.EMPTY : b.me().getInventory().getItem(i - 1).copy();
                PotEntity e = stand(l, O.offset(i - 3, 0, 0), pot(new int[]{1, 4, 6, 8, 2, 5}[i], Vessel.CUP, false));
                use(l, O.offset(i - 3, 0, 0), dip, .12, false);
                if (!other.isEmpty()) use(l, O.offset(i - 3, 0, 0), other, e.pot().height() / 32., true);
                check("coats " + e.pot().coats().size(), e.pot().coats().size() == (other.isEmpty() ? 1 : 2));
                b.me().getInventory().setItem(i, out);
            }
            use(l, O, new ItemStack(Items.WATER_BUCKET), .2, false);
            check("water washes one coat off", ((PotEntity) l.getBlockEntity(O)).pot().coats().size() == 1);
            for (int i = 0; i < mixes.length; i++) b.me().getInventory().setItem(i, craft.apply(java.util.stream.Stream.concat(java.util.stream.Stream.of(b1), Arrays.stream(mixes[i]).map(ItemStack::new)).toList()));
            b.me().getInventory().setItem(6, new ItemStack(ElysiumPottery.WOOD_ASH)); b.me().getInventory().setItem(7, new ItemStack(ElysiumPottery.FIREBOX));
        });
        b.hud(true); b.eye(0, 66.6, 4.4, 0, 64.3, .3); b.shot("raw-glaze"); b.hud(false);
        b.server(20, l -> { for (int i = 0; i < 6; i++) { PotEntity e = (PotEntity) l.getBlockEntity(O.offset(i - 3, 0, 0)); Pot p = e.pot(); ItemStack s = e.asItem(); s.set(ElysiumPottery.POT, new Pot(p.form(), p.clay(), p.seed(), p.paint(), p.coats(), new Firing(.8f, .1f, .15f, .2f))); stand(l, O.offset(i - 3, 0, 0), s); } clear(); });
        b.eye(0, 66.6, 4.4, 0, 64.3, .3); b.shot("fired-glaze");
    }

    void box(ServerLevel l) {
        for (int x = -2; x <= 2; x++) for (int z = -3; z <= 1; z++) for (int y = 0; y <= 3; y++) {
            boolean in = Math.abs(x) < 2 && z > -2 && z < 1 && y > 0 && y < 3;
            l.setBlockAndUpdate(O.offset(x, y, z), (in ? Blocks.AIR : z == 1 && y > 0 && y < 3 && Math.abs(x) < 2 ? Blocks.GLASS : z == -3 ? Blocks.PACKED_MUD : Blocks.BRICKS).defaultBlockState());
        }
        l.setBlockAndUpdate(O, ElysiumPottery.FIREBOX.defaultBlockState().setValue(FireboxBlock.FACING, Direction.SOUTH));
        l.setBlockAndUpdate(O.south(), Blocks.AIR.defaultBlockState());
    }
    static final int[][] PLACES = {{-1, 1, 0}, {0, 1, 0}, {1, 1, 0}, {-1, 1, -1}, {1, 1, -1}};

    /** One firing: how many trapdoors stand open, what burns. */
    void firing(String name, int open, Item fuel, int n) {
        b.server(10, l -> {
            box(l); clear();
            l.setBlockAndUpdate(O.offset(0, 3, -1), ElysiumPottery.DAMPER.defaultBlockState().setValue(FireboxBlock.FACING, Direction.SOUTH).setValue(DamperBlock.OPEN, open));
            l.setBlockAndUpdate(O.offset(0, 1, -1), ElysiumPottery.CONES.defaultBlockState().setValue(FireboxBlock.FACING, Direction.SOUTH));
            l.setBlockAndUpdate(O.offset(1, 1, 1), ElysiumPottery.SPY_HOLE.defaultBlockState().setValue(FireboxBlock.FACING, Direction.SOUTH).setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN, true));
            l.setBlockAndUpdate(O.offset(-1, 1, 1), ElysiumPottery.SPY_HOLE.defaultBlockState().setValue(FireboxBlock.FACING, Direction.SOUTH));
            var g = dev.elysium.pottery.GlazeRecipe.bowl(Glazing.mix(List.of(new ItemStack(Items.QUARTZ), new ItemStack(Items.QUARTZ), new ItemStack(Items.RAW_COPPER)))).get(ElysiumPottery.GLAZE);
            for (int i = 0; i < PLACES.length; i++) { ItemStack s = pot(1 + i, Vessel.CUP, false); Pot p = s.get(ElysiumPottery.POT); if (i < 3) s.set(ElysiumPottery.POT, new Pot(p.form(), p.clay(), p.seed(), new int[0], List.of(new Coat(g, .8f, .05f, .2f, 1, true, 1)), null)); stand(l, O.offset(PLACES[i][0], PLACES[i][1], PLACES[i][2]), s); }
            b.command("gamemode survival @a");
            use(l, O, new ItemStack(Items.FLINT_AND_STEEL), .3, false);
            check("no fuel, no fire", !l.getBlockState(O).getValue(FireboxBlock.LIT));
            b.me().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(fuel, n + 4));
            for (int i = 0; i < n + 4; i++) use(l, O, b.me().getMainHandItem(), .3, false);
            check(name + " fuel used: " + (n + 4 - have(fuel)), n + 4 - have(fuel) == 16);
            clear(); use(l, O, new ItemStack(Items.FLINT_AND_STEEL), .3, false);
            check("lit", l.getBlockState(O).getValue(FireboxBlock.LIT));
            clear(); b.command("gamemode creative @a");
        });
        b.then(20, () -> {}); b.shot("kiln-" + name + "-start"); b.then(75, () -> {}); b.shot("kiln-" + name);
        b.server(1, l -> check("cones bent " + l.getBlockState(O.offset(0, 1, -1)).getValue(ConeBlock.BENT) + ", seen through the hole " + ((SpyEntity) l.getBlockEntity(O.offset(1, 1, 1))).heat, l.getBlockState(O.offset(0, 1, -1)).getValue(ConeBlock.BENT) > 0 && ((SpyEntity) l.getBlockEntity(O.offset(1, 1, 1))).heat > .4f));
        b.then(150, () -> {});
        b.server(5, l -> {
            StringBuilder s = new StringBuilder();
            boolean all = true;
            for (int[] p : PLACES) { Firing f = ((PotEntity) l.getBlockEntity(O.offset(p[0], p[1], p[2]))).pot().firing(); all &= f != null; if (f != null) s.append(String.format(" [heat %.2f smoke %.2f ash %.2f]", f.heat(), f.smoke(), f.ash())); }
            check(name + " all fired" + s, all && !l.getBlockState(O).getValue(FireboxBlock.LIT));
            clear(); use(l, O, ItemStack.EMPTY, .3, false);
            check("wood ash raked out: " + have(ElysiumPottery.WOOD_ASH), (have(ElysiumPottery.WOOD_ASH) > 0) == (fuel != Items.COAL)); clear();
            Map<Integer, Pot> before = new HashMap<>(); for (int i = 0; i < 5; i++) before.put(i, ((PotEntity) l.getBlockEntity(O.offset(PLACES[i][0], PLACES[i][1], PLACES[i][2]))).pot());
            was = before;
        });
        b.then(30, () -> {}); b.shot("kiln-" + name + "-done");
    }
    Map<Integer, Pot> was;

    void kiln() {
        b.hud(true); b.eye(.5, 65.2, 3.6, .5, 64.5, 0);
        firing("airy", 3, Items.COAL, 14);
        b.server(5, l -> { use(l, O, new ItemStack(Items.SPRUCE_LOG, 4), .3, false); use(l, O, new ItemStack(Items.FLINT_AND_STEEL), .3, false); });
        b.then(260, () -> {});
        b.server(5, l -> { boolean same = true; for (int i = 0; i < 5; i++) same &= was.get(i).equals(((PotEntity) l.getBlockEntity(O.offset(PLACES[i][0], PLACES[i][1], PLACES[i][2]))).pot()); check("finished pots left in the kiln stay as they were", same && !l.getBlockState(O).getValue(FireboxBlock.LIT)); });
        firing("sealed", 0, Items.SPRUCE_LOG, 14);
        b.hud(false);
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) void paint() {
        b.server(20, l -> {
            stand(l, O, pot(6, Vessel.ORNAMENT, false));
            ItemStack pal = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("xercapaint:item_palette")));
            byte[] all = new byte[16]; Arrays.fill(all, (byte) 1);
            pal.set((DataComponentType) BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.parse("xercapaint:palette_basic_colors")), all);
            b.me().setItemInHand(InteractionHand.MAIN_HAND, pal);
        });
        b.eye(.5, 65.8, 2.6, .5, 64.4, .5);
        b.then(10, () -> { var m = Minecraft.getInstance(); m.gameMode.useItemOn(m.player, InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(.5, 64.3, .8), Direction.SOUTH, O, false)); check("painting opens: " + m.gui.screen(), m.gui.screen() instanceof PaintScreen); });
        // mixes blue and white in a small well, then paints a few bands with four wells and as many brushes
        b.then(4, () -> { var s = screen(); drag(s, pal(s, 19, 146), pal(s, 144, 61), 6); drag(s, pal(s, 49, 75), pal(s, 144, 61), 6); drag(s, pal(s, 115, 16), pal(s, 126, 65), 6); });
        double[][] wells = {{144, 61}, {126, 65}, {24, 173}, {45, 155}};
        for (int k = 0; k < 4; k++) { int c = k; b.then(3, () -> {
            var s = screen(); click(s, pal(s, wells[c][0], wells[c][1]));
            s.mouseScrolled(0, 0, 0, c == 1 || c == 3 ? 1 : -1);
            double x0 = s.width / 2. - 45, y = s.height / 2. - 40 + c * 22;
            for (int i = 0; i <= 30; i++) { var e = new MouseButtonEvent(x0 + i * 3, y + 6 * Math.sin(i * .5), new MouseButtonInfo(0, 0)); if (i == 0) s.mouseClicked(e, false); else if (i == 30) s.mouseReleased(e); else s.mouseDragged(e, 0, 0); }
        }); }
        b.then(12, () -> { var s = screen(); s.mouseMoved(s.width / 2. + 46, s.height / 2. + 22); });
        b.shot("paint");
        b.then(6, () -> { var s = screen(); var e = new MouseButtonEvent(s.width - 20, 40, new MouseButtonInfo(0, 0)); s.mouseClicked(e, false); var f = new MouseButtonEvent(s.width - 90, 40, new MouseButtonInfo(0, 0)); s.mouseDragged(f, 0, 0); s.mouseReleased(f); });
        b.shot("paint-turned");
        b.then(15, () -> Minecraft.getInstance().gui.screen().onClose());
        b.server(5, l -> { Pot p = ((PotEntity) l.getBlockEntity(O)).pot(); check("painted texels kept: " + Arrays.stream(p.paint()).filter(i -> i != 0).count(), Arrays.stream(p.paint()).anyMatch(i -> i != 0)); });
        b.eye(.5, 65.4, 2.2, .5, 64.4, .5); b.shot("painted");
    }
    /** At the glazing bench: what is taken is what was carried, and nothing comes of what isn't there. */
    void mix() {
        b.server(10, l -> { l.setBlockAndUpdate(O, ElysiumPottery.GLAZING_BENCH.defaultBlockState().setValue(GlazeBenchBlock.FACING, Direction.SOUTH)); b.command("gamemode survival @a"); clear(); var i = b.me().getInventory();
            i.add(new ItemStack(Items.BOWL, 2)); i.add(new ItemStack(Items.QUARTZ, 5)); i.add(new ItemStack(Items.RAW_COPPER, 3)); i.add(new ItemStack(ElysiumPottery.WOOD_ASH, 9)); i.add(new ItemStack(Items.LAPIS_LAZULI, 1)); i.add(new ItemStack(Items.BONE_MEAL, 12)); i.setSelectedSlot(8); });
        b.then(5, () -> b.command("attribute @p minecraft:gravity base set 0"));
        b.eye(1.6, 65.9, 2.4, .5, 64.6, .5); b.shot("glazing-bench");
        b.then(8, () -> { var m = Minecraft.getInstance(); m.player.getInventory().setSelectedSlot(8); m.gameMode.useItemOn(m.player, InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(.5, 64.6, .9), Direction.SOUTH, O, false)); Bench.say("screen " + m.gui.screen()); });
        b.then(5, () -> { jar(Items.QUARTZ, 2); jar(Items.RAW_COPPER, 2); jar(Items.LAPIS_LAZULI, 3); jar(ElysiumPottery.WOOD_ASH, 1); });
        b.then(9, () -> hover(Items.RAW_COPPER)); b.shot("mix");
        b.then(10, () -> { var s = Minecraft.getInstance().gui.screen(); clickAt(s.width / 2. - 150 + 100, Math.max(2, s.height / 2 - 108) + 165); });
        b.server(5, l -> { ItemStack g = b.me().getInventory().getNonEquipmentItems().stream().filter(i -> i.is(ElysiumPottery.GLAZE_ITEM)).findFirst().orElse(ItemStack.EMPTY);
            check("one glaze, and its 6 parts and a bowl are gone: " + have(Items.BOWL) + " " + have(Items.QUARTZ) + " " + have(Items.RAW_COPPER) + " " + have(Items.LAPIS_LAZULI) + " " + have(ElysiumPottery.WOOD_ASH), !g.isEmpty() && have(Items.BOWL) == 1 && have(Items.QUARTZ) == 3 && have(Items.RAW_COPPER) == 1 && have(Items.LAPIS_LAZULI) == 0 && have(ElysiumPottery.WOOD_ASH) == 8);
            check("the same glaze as by hand", g.get(ElysiumPottery.GLAZE).equals(Glazing.mix(List.of(new ItemStack(ElysiumPottery.WOOD_ASH), new ItemStack(Items.QUARTZ), new ItemStack(Items.QUARTZ), new ItemStack(Items.RAW_COPPER), new ItemStack(Items.RAW_COPPER), new ItemStack(Items.LAPIS_LAZULI))))); });
        b.then(10, () -> { byte[] lie = new byte[Glazing.materials().size()]; lie[Glazing.materials().indexOf(Items.LAPIS_LAZULI)] = 4; net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new MixPayload(O, lie)); });
        b.server(5, l -> { check("nothing for what isn't there", have(ElysiumPottery.GLAZE_ITEM) == 1 && have(Items.BOWL) == 1); clear(); });
        b.then(5, () -> Minecraft.getInstance().gui.screen().onClose()); b.then(5, () -> b.command("gamemode creative @a"));
    }
    static double[] jarAt(Item i) { var s = Minecraft.getInstance().gui.screen(); int n = Glazing.materials().indexOf(i), in = Math.min(8, Glazing.materials().size() - n / 8 * 8); return new double[]{s.width / 2 - in * 15 + n % 8 * 30 + 15, Math.max(2, s.height / 2 - 108) + 22 + n / 8 * 42}; }
    static void clickAt(double x, double y) { var e = new MouseButtonEvent(x, y, new MouseButtonInfo(0, 0)); var s = Minecraft.getInstance().gui.screen(); s.mouseClicked(e, false); s.mouseReleased(e); }
    static void jar(Item i, int n) { double[] a = jarAt(i); for (int k = 0; k < n; k++) clickAt(a[0], a[1]); }
    static void hover(Item i) { double[] a = jarAt(i); Minecraft.getInstance().gui.screen().mouseMoved(a[0], a[1]); }

    /** A canyon on a mug, painted with the mouse, then glazed clear and fired. */
    void canyon() {
        b.server(20, l -> { ItemStack mug = pot(5, Vessel.CUP, false); l.setBlockAndUpdate(O, ElysiumPottery.POT_BLOCK.defaultBlockState()); PotEntity e = (PotEntity) l.getBlockEntity(O); e.applyComponentsFromItemStack(mug); e.stand(0, 0, 0);
            ItemStack pal = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("xercapaint:item_palette"))); byte[] all = new byte[16]; Arrays.fill(all, (byte) 1);
            @SuppressWarnings({"unchecked", "rawtypes"}) var x = pal.set((DataComponentType) BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.parse("xercapaint:palette_basic_colors")), all); b.me().setItemInHand(InteractionHand.MAIN_HAND, pal); });
        b.eye(.5, 65.5, 2.4, .5, 64.2, .5);
        b.then(20, () -> { var m = Minecraft.getInstance(); m.gameMode.useItemOn(m.player, InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(.5, 64.2, .8), Direction.SOUTH, O, false)); });
        // the wells: clay red from orange and brown, pale orange, sky
        b.then(5, () -> { var s = screen(); double[] W = pal(s, 115, 21), O2 = pal(s, 90, 43), Br = pal(s, 16, 91), Y = pal(s, 41, 101), LB = pal(s, 47, 75);
            drag(s, O2, pal(s, 126, 65), 5); drag(s, Br, pal(s, 126, 65), 5); drag(s, O2, pal(s, 142, 82), 5); drag(s, W, pal(s, 142, 82), 5); drag(s, LB, pal(s, 124, 83), 5); drag(s, W, pal(s, 124, 83), 5); });
        b.then(5, () -> { var s = screen(); double cx = s.width / 2., cy = s.height / 2.; brush(s, 2);
            click(s, pal(s, 126, 65)); for (int y = 44; y >= -14; y -= 5) { line(s, cx - 58 - (y + 14) * .22, cx - 22 + (y + 14) * .22, cy + y); line(s, cx + 22 - (y + 14) * .2, cx + 44 + (y + 14) * .3, cy + y + 14); }
            brush(s, 1); click(s, pal(s, 142, 82)); line(s, cx - 60, cx - 20, cy + 2); line(s, cx - 64, cx - 15, cy + 24); line(s, cx + 18, cx + 50, cy + 22); });
        b.then(5, () -> { var s = screen(); double cx = s.width / 2., cy = s.height / 2.; brush(s, 2); click(s, pal(s, 41, 101)); for (int y = -12; y <= 12; y += 5) { double w = Math.sqrt(160 - y * y); line(s, cx + 6 - w, cx + 6 + w, cy - 34 + y); }
            brush(s, 3); click(s, pal(s, 16, 91)); line(s, cx - 78, cx + 74, cy + 56); brush(s, 1); click(s, pal(s, 124, 83)); line(s, cx - 82, cx + 78, cy - 62); });
        b.then(14, () -> { var s = screen(); click(s, pal(s, 142, 82)); brush(s, 2); s.mouseMoved(s.width / 2. + 50, s.height / 2. + 20); });
        b.shot("canyon");
        b.then(15, () -> screen().onClose());
        b.server(20, l -> { PotEntity e = (PotEntity) l.getBlockEntity(O); ItemStack s = e.asItem(); Pot p = e.pot(); s.set(ElysiumPottery.POT, new Pot(p.form(), p.clay(), p.seed(), p.paint(), List.of(Sheet.dip("clear", .9, 0, 0, true)), new Firing(.8f, .1f, .05f, .3f))); s.set(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.HONEY_BOTTLE, 16)))); l.setBlockAndUpdate(O, Blocks.AIR.defaultBlockState()); l.setBlockAndUpdate(O, ElysiumPottery.POT_BLOCK.defaultBlockState()); e = (PotEntity) l.getBlockEntity(O); e.applyComponentsFromItemStack(s); e.stand(0, 0, 0); clear(); });
        b.eye(.35, 65.15, 1.5, .55, 64.2, .5); b.shot("canyon-fired");
    }
    static void brush(PaintScreen s, int i) { for (int k = 0; k < 7; k++) s.mouseScrolled(0, 0, 0, -1); for (int k = 0; k < i; k++) s.mouseScrolled(0, 0, 0, 1); }
    static void line(PaintScreen s, double x0, double x1, double y) { drag(s, new double[]{x0, y}, new double[]{x1, y}, 12); }
    static PaintScreen screen() { return (PaintScreen) Minecraft.getInstance().gui.screen(); }
    /** A place on the palette, which lies in the lower left corner. */
    static double[] pal(PaintScreen s, double x, double y) { return new double[]{4 + x, Math.max(2, s.height - 199) + y}; }
    static void drag(PaintScreen s, double[] a, double[] b, int n) { for (int i = 0; i <= n; i++) { var e = new MouseButtonEvent(a[0] + (b[0] - a[0]) * i / n, a[1] + (b[1] - a[1]) * i / n, new MouseButtonInfo(0, 0)); if (i == 0) s.mouseClicked(e, false); else if (i == n) s.mouseReleased(e); else s.mouseDragged(e, 0, 0); } }
    static void click(PaintScreen s, double[] at) { drag(s, at, at, 1); }

    void click(BlockPos at, double y, double z) { b.then(0, () -> { var m = Minecraft.getInstance(); m.gameMode.useItemOn(m.player, InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(at.getX() + .5, at.getY() + y, at.getZ() + z), Direction.SOUTH, at, false)); }); }
    void look(double x, double y, double z, double tx, double ty, double tz, int fov) { b.eye(x, y, z, tx, ty, tz); b.then(1, () -> Minecraft.getInstance().options.fov().set(fov)); }
    /** A firing from stoking to opening, for a clip. */
    void film() {
        BlockPos spy = O.offset(0, 1, 1), damper = O.offset(0, 4, 0);
        b.hud(false);
        b.server(20, l -> { b.command("time set 14500"); box(l); clear();
            for (int x = -1; x <= 1; x++) for (int y = 1; y < 3; y++) l.setBlockAndUpdate(O.offset(x, y, 1), Blocks.BRICKS.defaultBlockState());
            l.setBlockAndUpdate(O.offset(0, 3, 0), Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(damper, ElysiumPottery.DAMPER.defaultBlockState().setValue(FireboxBlock.FACING, Direction.SOUTH).setValue(DamperBlock.OPEN, 3).setValue(DamperBlock.OUT, false));
            l.setBlockAndUpdate(spy, ElysiumPottery.SPY_HOLE.defaultBlockState().setValue(FireboxBlock.FACING, Direction.SOUTH));
            l.setBlockAndUpdate(O.offset(0, 1, 0), ElysiumPottery.CONES.defaultBlockState().setValue(FireboxBlock.FACING, Direction.SOUTH));
            Item[][] g = {{Items.QUARTZ, Items.QUARTZ, Items.RAW_COPPER}, {Items.RAW_IRON, Items.QUARTZ, ElysiumPottery.WOOD_ASH}, {Items.QUARTZ, Items.LAPIS_LAZULI}, {Items.BONE_MEAL, Items.BONE_MEAL, Items.DIORITE}, {ElysiumPottery.WOOD_ASH, ElysiumPottery.WOOD_ASH, Items.QUARTZ}};
            int[][] at = {{-1, 1, 0}, {1, 1, 0}, {-1, 1, -1}, {0, 1, -1}, {1, 1, -1}}; int[] kind = {5, 2, 8, 6, 4};
            for (int i = 0; i < 5; i++) { ItemStack s = pot(kind[i], Vessel.CUP, false); Pot p = s.get(ElysiumPottery.POT); s.set(ElysiumPottery.POT, p.glazed(List.of(new Coat(dev.elysium.pottery.GlazeRecipe.bowl(Glazing.mix(Arrays.stream(g[i]).map(ItemStack::new).toList())).get(ElysiumPottery.GLAZE), .82f, .05f, .2f, 1, true, 1)))); stand(l, O.offset(at[i][0], at[i][1], at[i][2]), s); }
            b.me().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SPRUCE_LOG, 64)); });
        look(1.1, 65.1, 4, .5, 64.75, .5, 45);
        b.rest(6);
        for (int i = 0; i < 9; i++) { click(O, .4, 1); b.rest(3); }
        b.server(1, l -> { for (int i = 0; i < 4; i++) use(l, O, new ItemStack(Items.COAL), .4, false); });
        b.server(1, l -> b.me().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FLINT_AND_STEEL)));
        look(.75, 64.85, 2.9, .5, 64.45, .5, 40); b.server(1, l -> { use(l, O, new ItemStack(Items.FLINT_AND_STEEL), .4, false); b.me().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); }); b.rest(28);
        look(.9, 65.75, 2.9, .5, 65.5, 1, 32); b.rest(8); b.server(5, l -> use(l, spy, ItemStack.EMPTY, .5, false)); b.rest(4);
        look(.52, 65.62, 2.45, .5, 65.33, .5, 27); b.rest(70);
        look(2.5, 68.9, 4.9, .5, 68.1, .5, 48); b.rest(24);
        for (int i = 0; i < 3; i++) { b.server(0, l -> use(l, damper, ItemStack.EMPTY, .5, false)); b.rest(14); } b.rest(20);
        for (int i = 0; i < 30; i++) b.then(20, () -> {});
        b.server(20, l -> { check("fired, cones " + l.getBlockState(O.offset(0, 1, 0)).getValue(ConeBlock.BENT), !l.getBlockState(O).getValue(FireboxBlock.LIT)); b.command("time set 1000"); for (int x = -1; x <= 1; x++) for (int y = 1; y < 3; y++) l.setBlockAndUpdate(O.offset(x, y, 1), Blocks.AIR.defaultBlockState()); });
        look(1, 66.5, 3.7, .5, 65.1, 0, 45); b.rest(20);
        b.server(1, l -> b.command("time set 5000"));
    }
}
