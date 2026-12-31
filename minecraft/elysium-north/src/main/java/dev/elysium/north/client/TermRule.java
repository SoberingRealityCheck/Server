package dev.elysium.north.client;

import dev.elysium.guide.Almanac;
import java.util.Properties;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import traben.entity_texture_features.ETFApi;
import traben.entity_texture_features.features.ETFManager;
import traben.entity_texture_features.features.property_reading.properties.RandomProperties.RandomPropertyFactory;
import traben.entity_texture_features.features.property_reading.properties.RandomProperty;
import traben.entity_texture_features.features.property_reading.properties.generic_properties.SimpleIntegerArrayProperty;
import traben.entity_texture_features.features.state.ETFEntityRenderState;

/** Lets Entity Texture Features' rules ask for the time of year: elysiumTerm.1=0-3 18-23, the solar term, 0 in early February. Hares turn white by it. */
final class TermRule extends SimpleIntegerArrayProperty {
    static final String ID = "elysiumTerm";

    private TermRule(Properties rules, int n) throws RandomPropertyException { super(getGenericIntegerSplitWithRanges(rules, n, ID)); }

    static void register() {
        ETFApi.registerCustomRandomPropertyFactory("elysium_north", RandomPropertyFactory.of(ID, "elysium_north.rule.term", TermRule::read, false));
        ClientTickEvents.END_LEVEL_TICK.register(TermRule::turn);
    }

    private static int last = -2;

    /** An animal keeps the look it was given when first seen, even with a rule that may update, so all are given one again when the term turns. */
    private static void turn(ClientLevel level) {
        if (level.getGameTime() % 40 != 0) return;
        int now = Almanac.term(level);
        if (last != -2 && now != last) ETFManager.resetInstance();
        last = now;
    }

    private static RandomProperty read(Properties rules, int n) {
        try { return new TermRule(rules, n); } catch (RandomPropertyException none) { return null; }
    }

    @Override public String[] getPropertyIds() { return new String[] {ID}; }

    /** Without a calendar the term is -1, which no rule asks for, so summer coats stay on. */
    @Override protected int getValueFromEntity(ETFEntityRenderState entity) {
        Level level = entity.world();
        return level == null ? -1 : Almanac.term(level);
    }
}
