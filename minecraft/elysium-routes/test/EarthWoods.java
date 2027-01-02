package dev.elysium.earthtest;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/** Long routes past the real woods of the Jemez, planned but not walked. BOOTS=play. */
public final class EarthWoods extends SurvivalTest implements PreLaunchEntrypoint {
    @Override public void onPreLaunch() { System.setProperty("routes.boot", System.getProperty("earthtest")); System.clearProperty("earthtest"); }
    @Override public void onInitialize() {
        start(() -> section("woods", () -> {
            player = join("Pilot");
            check("it goes round thick woods", dev.elysium.routes.Woods.look(level(), Integer.getInteger("routes.x", -590000), Integer.getInteger("routes.z", 440000), s -> log("     " + s)), "see above");
        }));
    }
}
