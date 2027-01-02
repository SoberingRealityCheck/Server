package dev.elysium.walkers.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.elysium.walkers.ElysiumWalkers;
import dev.elysium.walkers.PilotPayload;
import dev.elysium.walkers.PilotSeat;
import dev.elysium.walkers.RemoteItem;
import dev.elysium.walkers.Signs;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

/** The pilot's own keys. Everything vanilla already sends (walking, sprinting, jumping) is read on the server. */
public final class WalkersClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(ElysiumWalkers.id("walkers"));
    private static final KeyMapping GEAR_UP = key("gear_up", InputConstants.KEY_RBRACKET), GEAR_DOWN = key("gear_down", InputConstants.KEY_LBRACKET),
            CRAB = key("crab", InputConstants.KEY_C), RAISE = key("raise", InputConstants.KEY_PAGEUP), LOWER = key("lower", InputConstants.KEY_PAGEDOWN),
            LEAN = key("lean", InputConstants.KEY_LALT);
    private static final KeyMapping[] LIMB = {key("limb_1", InputConstants.KEY_1), key("limb_2", InputConstants.KEY_2), key("limb_3", InputConstants.KEY_3), key("limb_4", InputConstants.KEY_4)};
    private int gear = 3;
    private boolean remote, crab, leaning, seated;
    private float yaw, pitch;
    private PilotPayload sent;

    private static KeyMapping key(String name, int key) { return new KeyMapping("key.elysium_walkers." + name, InputConstants.Type.KEYSYM, key, CATEGORY); }

    @Override public void onInitializeClient() {
        for (KeyMapping k : new KeyMapping[]{GEAR_UP, GEAR_DOWN, CRAB, RAISE, LOWER, LEAN}) KeyMappingHelper.registerKeyMapping(k);
        for (KeyMapping k : LIMB) KeyMappingHelper.registerKeyMapping(k);
        ClientTickEvents.START_CLIENT_TICK.register(this::before);
        UseItemCallback.EVENT.register(this::use);
        EntityRendererRegistry.register(ElysiumWalkers.SEAT, NoopRenderer::new);
        LevelRenderEvents.COLLECT_SUBMITS.register(Cords::draw);
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("create")) dev.elysium.walkers.client.ponder.WalkersPonder.register();
    }

    private boolean riding(Minecraft mc) { return mc.player != null && mc.player.getVehicle() instanceof PilotSeat; }

    /** The number keys move limbs while driving, so they don't also change what is in hand. */
    private void before(Minecraft mc) {
        if (!riding(mc) && !remote) return;
        for (int i = 0; i < LIMB.length; i++) for (KeyMapping slot : mc.options.keyHotbarSlots) if (slot.same(LIMB[i])) while (slot.consumeClick()) { }
    }

    /** Right click in the air with a paired remote switches it on and off. */
    private InteractionResult use(Player player, Level level, InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        if (!level.isClientSide() || player != mc.player || hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).is(ElysiumWalkers.REMOTE) || riding(mc)) return InteractionResult.PASS;
        if (remote) remoteOff(mc, true);
        else if (RemoteItem.paired(player.getItemInHand(hand)) == null) player.sendOverlayMessage(Signs.of(Signs.WHEEL));
        else {
            remote = true;
            sent = null;
            // The player stands still while the keys go to the walker.
            mc.player.input = new ClientInput();
            greet(mc);
            mc.player.playSound(net.minecraft.sounds.SoundEvents.COPPER_BULB_TURN_ON, 0.6F, 1.2F);
        }
        return InteractionResult.SUCCESS;
    }

    private void remoteOff(Minecraft mc, boolean say) {
        remote = false;
        if (mc.player == null || mc.getConnection() == null) return;
        mc.player.input = new KeyboardInput(mc.options);
        ClientPlayNetworking.send(PilotPayload.NONE);
        if (say) mc.player.playSound(net.minecraft.sounds.SoundEvents.COPPER_BULB_TURN_OFF, 0.6F, 1);
    }

    /** Which keys do what, each with its picture. */
    private void greet(Minecraft mc) {
        mc.player.sendOverlayMessage(Component.empty()
                .append(GEAR_DOWN.getTranslatedKeyMessage()).append(" ").append(Signs.gear(gear)).append(" ").append(GEAR_UP.getTranslatedKeyMessage()).append("   ")
                .append(LOWER.getTranslatedKeyMessage()).append(" ").append(Signs.of(Signs.HEIGHT)).append(" ").append(RAISE.getTranslatedKeyMessage()).append("   ")
                .append(LEAN.getTranslatedKeyMessage()).append(" ").append(Signs.of(Signs.LEAN)).append("   ")
                .append(CRAB.getTranslatedKeyMessage()).append(" ").append(Signs.of(Signs.CRAB)).append("   ")
                .append(LIMB[0].getTranslatedKeyMessage()).append("-").append(LIMB[3].getTranslatedKeyMessage()).append(" ").append(Signs.of(Signs.LEG)));
    }

    private void tick(Minecraft mc) {
        int up = 0, crabbed = 0;
        while (GEAR_UP.consumeClick()) up++;
        while (GEAR_DOWN.consumeClick()) up--;
        while (CRAB.consumeClick()) crabbed++;
        for (KeyMapping k : LIMB) while (k.consumeClick()) { }
        if (remote && (mc.player == null || !mc.player.isAlive() || riding(mc) || RemoteItem.paired(mc.player.getMainHandItem()) == null)) remoteOff(mc, true);
        if (!riding(mc) && !remote) { seated = false; return; }
        if (!seated) {
            seated = true;
            crab = false;
            sent = null;
            if (!remote) greet(mc);
        }
        if (up != 0) {
            gear = Math.clamp(gear + up, 1, 5);
            mc.player.sendOverlayMessage(Signs.gear(gear));
        }
        if ((crabbed & 1) == 1) {
            crab = !crab;
            mc.player.sendOverlayMessage(Signs.of(crab ? Signs.CRAB : Signs.TURN));
        }
        if (LEAN.isDown() != leaning) {
            leaning = !leaning;
            yaw = mc.player.getYRot();
            pitch = mc.player.getXRot();
        }
        float ahead = leaning ? (float) Math.toRadians(mc.player.getXRot() - pitch) * 0.7F : 0, over = leaning ? (float) Math.toRadians(mc.player.getYRot() - yaw) * 0.7F : 0;
        int limb = 0, moves = 0;
        for (int i = 0; i < LIMB.length; i++) if (LIMB[i].isDown()) limb = i + 1;
        if (remote) {
            moves = PilotPayload.REMOTE;
            // With a menu open the keys belong to the menu.
            if (mc.gui.screen() == null) {
                KeyMapping[] keys = {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight, mc.options.keySprint, mc.options.keyJump};
                for (int i = 0; i < keys.length; i++) if (keys[i].isDown()) moves |= 1 << i;
            }
        }
        // Where the camera looks, in the world: the limb's end follows it.
        Vector3f aim = limb == 0 ? new Vector3f() : new Vector3f(mc.gameRenderer.mainCamera().forwardVector());
        PilotPayload now = new PilotPayload(gear, crab, RAISE.isDown(), LOWER.isDown(), ahead, over, limb, aim, moves);
        if (!now.equals(sent)) ClientPlayNetworking.send(sent = now);
    }
}
