import dev.elysium.pottery.*;
import dev.elysium.pottery.clay.*;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;

/** The server's half: sets the table for both players, then says what they made of it. */
public class Server implements net.fabricmc.api.ModInitializer {
    int t = -1;
    static void say(String s) { System.out.println("[duo] server: " + s); }
    @SuppressWarnings({"unchecked", "rawtypes"}) public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            var all = s.getPlayerList().getPlayers();
            if (all.size() < 2 && t < 0) return;
            t++;
            var l = s.overworld(); BlockPos wheel = new BlockPos(0, -60, 0), pot = new BlockPos(3, -60, 0);
            if (t == 40) {
                for (int x = -8; x < 9; x++) for (int z = -8; z < 9; z++) for (int y = -60; y < -55; y++) l.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                l.setBlockAndUpdate(wheel, ElysiumPottery.WHEEL.defaultBlockState());
                l.setBlockAndUpdate(pot, ElysiumPottery.POT_BLOCK.defaultBlockState());
                var raw = new ItemStack(ElysiumPottery.POT_ITEM); raw.set(ElysiumPottery.POT, new Pot(Forms.JAR.throwOne(0, new Random(4)), Clay.BUFF, 99, new int[0], List.of(), null));
                ((PotEntity) l.getBlockEntity(pot)).applyComponentsFromItemStack(raw); ((PotEntity) l.getBlockEntity(pot)).stand(0, 0, 0);
                for (var p : all) { p.getInventory().clearContent(); p.teleportTo(l, 1.5, -60, 2.3, Set.of(), 180, 30, true);
                    if (p.getGameProfile().name().endsWith("a")) p.getInventory().setItem(0, new ItemStack(Items.CLAY_BALL, 3));
                    ItemStack pal = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("xercapaint:item_palette"))); byte[] c = new byte[16]; Arrays.fill(c, (byte) 1);
                    pal.set((DataComponentType) BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.parse("xercapaint:palette_basic_colors")), c); p.getInventory().setItem(1, pal); }
            }
            if (t == 420) {
                for (var p : all) say(p.getGameProfile().name() + " has " + p.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).map(i -> i + (i.has(ElysiumPottery.POT) ? " " + i.get(ElysiumPottery.POT).height() + " high " + i.get(ElysiumPottery.POT).form().widest() + " wide" : "")).toList());
                say("painted " + Arrays.stream(((PotEntity) l.getBlockEntity(pot)).pot().paint()).filter(i -> i != 0).distinct().count() + " colours, " + Arrays.stream(((PotEntity) l.getBlockEntity(pot)).pot().paint()).filter(i -> i != 0).count() + " texels; clay left on the wheel " + ((WheelEntity) l.getBlockEntity(wheel)).balls());
            }
            if (t == 460) { say("DONE"); s.halt(false); }
        });
    }
}
