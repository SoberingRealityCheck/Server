package dev.elysium.armor;

import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class ElysiumArmor {
    static final Logger LOG = LoggerFactory.getLogger("elysium_armor");

    private ElysiumArmor() {}

    static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_armor", path); }
}
