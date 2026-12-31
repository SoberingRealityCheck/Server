package dev.elysium.cloaks.client;

import dev.elysium.cloaks.BackSlot;
import dev.elysium.cloaks.CloakItem;
import dev.elysium.cloaks.Cut;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Keeps the cloth of everyone who has been drawn lately moving, one step a tick. Nobody unseen costs anything. */
public final class Wardrobe {
    private static final int FORGET = 40;
    /** Further away than this (blocks) cloth hangs still. */
    private static final double FAR = 64;
    private static final boolean GLIDERS = FabricLoader.getInstance().isModLoaded("reliable_gliders");
    private static final Map<Avatar, Entry> SEEN = new HashMap<>();

    private Wardrobe() {}

    private static final class Entry {
        final Body body = new Body();
        Cloth cloth;
        int unseen;
    }

    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null) {
            SEEN.clear();
            return;
        }
        if (mc.isPaused()) return;
        for (Iterator<Map.Entry<Avatar, Entry>> it = SEEN.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Avatar, Entry> e = it.next();
            Avatar who = e.getKey();
            Entry entry = e.getValue();
            if (who.isRemoved() || who.level() != level || ++entry.unseen > FORGET) {
                it.remove();
                continue;
            }
            step(level, who, entry);
        }
    }

    private static void step(ClientLevel level, Avatar who, Entry entry) {
        ItemStack back = BackSlot.get(who);
        Cut cut = CloakItem.cut(back);
        boolean armored = !who.getItemBySlot(EquipmentSlot.CHEST).isEmpty() || !who.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
        boolean helmet = !who.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        entry.body.tick(level, who, armored);
        if (cut == null) {
            entry.cloth = null;
            return;
        }
        int weave = CloakItem.weave(back);
        if (entry.cloth == null || entry.cloth.cut != cut || entry.cloth.weave != weave || entry.cloth.armored != armored || entry.cloth.helmet != helmet
                || entry.cloth.hoodUp != CloakItem.hoodUp(back)) {
            entry.cloth = new Cloth(cut, weave, armored, CloakItem.hoodUp(back), helmet);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer.mainCamera().position().distanceToSqr(who.position()) < FAR * FAR) entry.cloth.tick(entry.body);
    }

    /** Fills in what a frame needs. */
    public static void read(Avatar who, Worn.Back out, float partial, ItemModelResolver models) {
        ItemStack back = BackSlot.get(who);
        out.stack = back;
        out.cloth = null;
        out.folded.clear();
        if (!(who.level() instanceof ClientLevel level)) return;
        Entry entry = SEEN.get(who);
        if (entry == null) {
            SEEN.put(who, entry = new Entry());
            step(level, who, entry);
        }
        entry.unseen = 0;
        entry.body.back.transformDirection(entry.body.air, out.breeze);
        if (back.isEmpty()) return;
        if (back.getItem() instanceof CloakItem item) {
            if (entry.cloth == null || entry.cloth.cut != item.cut || entry.cloth.hoodUp != CloakItem.hoodUp(back)) step(level, who, entry);
            out.cloth = entry.cloth.at(partial);
            out.color = item.color(back);
        } else if (GLIDERS && BuiltInRegistries.ITEM.getKey(back.getItem()).getNamespace().equals("reliable_gliders")
                && !(who instanceof Player p && Gliding.now(p))) {
            models.updateForLiving(out.folded, back, ItemDisplayContext.FIXED, who);
        }
    }

    /** Apart, so that it is only loaded with Reliable Gliders. */
    private static final class Gliding {
        static boolean now(Player p) { return com.evandev.reliable_gliders.api.GlidingState.isGliding(p); }
    }
}
