package dev.elysium.atlas.nether;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/**
 * Remembers the overworld portal each player went in through. At 200:1 vanilla's "nearest portal to
 * position x 200" often misses it, or another nearby portal shares the same Nether station.
 * Leaving by the station you arrived at goes back to your own portal; any other station goes to its spot x 200.
 */
public final class PortalMemory {
    /** Vanilla reuses a Nether portal within 16 blocks of the target; 2 more for where the player stands. */
    private static final int SAME_STATION = 18;

    private static final AttachmentType<BlockPos> ORIGIN = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath("elysium_atlas", "portal_origin"),
            b -> b.persistent(BlockPos.CODEC).copyOnDeath());

    private PortalMemory() {}

    /** Forces the attachment type to register at mod start. */
    public static void register() {}

    public static void entered(ServerPlayer player, BlockPos overworldPortal) {
        ((AttachmentTarget) (Object) player).setAttached(ORIGIN, overworldPortal.immutable());
    }

    /** Where to aim in the overworld when leaving through the Nether portal at netherPortal, or null. */
    public static BlockPos origin(ServerPlayer player, BlockPos netherPortal) {
        BlockPos o = ((AttachmentTarget) (Object) player).getAttached(ORIGIN);
        if (o == null) return null;
        double dx = netherPortal.getX() - o.getX() / NetherMap.SCALE, dz = netherPortal.getZ() - o.getZ() / NetherMap.SCALE;
        return Math.max(Math.abs(dx), Math.abs(dz)) <= SAME_STATION ? o : null;
    }
}
