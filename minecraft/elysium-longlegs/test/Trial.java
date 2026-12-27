import dev.elysium.longlegs.ElysiumLonglegs;
import dev.elysium.longlegs.Longlegs;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;

/** Pens of longlegs and pigs on a dedicated server with no player: what it hears, catches, lets go and climbs. */
public class Trial implements ModInitializer {
    private record Pen(String name, int z, boolean noisy, int gap, int wall) {}

    private final Pen[] pens = {new Pen("noisy", 0, true, 6, 0), new Pen("silent", 40, false, 6, 0), new Pen("far", 80, true, 20, 0),
            new Pen("over a wall", 120, true, 14, 5)};
    private final Longlegs[] hunters = new Longlegs[4];
    private final Mob[] pigs = new Mob[4];
    private final int[] caught = {-1, -1, -1, -1};
    private int t;
    private boolean passed = true;

    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerLevel level = server.overworld();
            t++;
            if (t == 5) {
                server.setDifficulty(Difficulty.EASY, true);
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "forceload add -32 -32 48 160");
            }
            if (t == 60) {
                for (int i = 0; i < pens.length; i++) {
                    Pen p = pens[i];
                    for (int x = -6; x <= p.gap + 6; x++) for (int dz = -5; dz <= 5; dz++) {
                        level.setBlockAndUpdate(new BlockPos(x, 99, p.z + dz), Blocks.STONE.defaultBlockState());
                        for (int y = 100; y < 112; y++) level.setBlockAndUpdate(new BlockPos(x, y, p.z + dz), Blocks.AIR.defaultBlockState());
                        if (x == p.gap / 2 && y(p) > 0) for (int y = 100; y < 100 + p.wall; y++) level.setBlockAndUpdate(new BlockPos(x, y, p.z + dz), Blocks.STONE.defaultBlockState());
                    }
                    hunters[i] = (Longlegs) put(level, ElysiumLonglegs.LONGLEGS.create(level, EntitySpawnReason.COMMAND), 0.5, p.z + 0.5);
                    pigs[i] = put(level, EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND), p.gap + 0.5, p.z + 0.5);
                    pigs[i].setNoAi(true);
                    pigs[i].getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
                    pigs[i].setHealth(1000);
                }
            }
            if (t <= 60) return;
            for (int i = 0; i < pens.length; i++) {
                if (pens[i].noisy && t % 30 == 0) level.gameEvent(pigs[i], GameEvent.STEP, pigs[i].position());
                if (caught[i] < 0 && hunters[i].heldId() == pigs[i].getId()) caught[i] = t - 60;
            }
            if (t == 700) {
                for (int i = 0; i < pens.length; i++) {
                    boolean bitten = pigs[i].getHealth() < 1000;
                    boolean good = pens[i].noisy ? caught[i] >= 0 && bitten : caught[i] < 0 && !bitten;
                    passed &= good;
                    System.out.println("[trial] " + pens[i].name + ": caught at tick " + caught[i] + ", pig health " + pigs[i].getHealth()
                            + ", hunter " + hunters[i].position() + (good ? " ok" : " WRONG"));
                }
                // Hurt the one that holds: it should let go.
                boolean held = hunters[0].heldId() != -1;
                hunters[0].hurtServer(level, level.damageSources().generic(), 14);
                boolean good = held && hunters[0].heldId() == -1;
                passed &= good;
                System.out.println("[trial] hurt while holding: held " + held + ", now " + hunters[0].heldId() + (good ? " ok" : " WRONG"));
                System.out.println("[trial] RESULT " + (passed ? "PASS" : "FAIL"));
                server.halt(false);
            }
        });
    }

    private static int y(Pen p) { return p.wall; }

    private static Mob put(ServerLevel level, Mob m, double x, double z) {
        m.snapTo(x, 100, z, 0, 0);
        m.setPersistenceRequired();
        level.addFreshEntity(m);
        return m;
    }
}
