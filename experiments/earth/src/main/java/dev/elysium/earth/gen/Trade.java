package dev.elysium.earth.gen;

/** What people of the after age did for a living where a house stands, and which of the game's own village chests holds it. */
enum Trade {
    HOME("plains_house"), SMITH("toolsmith"), BAKER("plains_house"), INN("plains_house"), WEAVER("shepherd"), COOPER("plains_house"), BREWER("temple"),
    APOTHECARY("temple"), CHANDLER("temple"), FLETCHER("fletcher"), MASON("mason"), SCRIBE("cartographer"),
    // These need room, water or an open fire, or smell: they live outside the walls.
    FARM("plains_house"), SHEPHERD("shepherd"), BEEKEEPER("plains_house"), WOODCUTTER("taiga_house"), POTTER("mason"), TANNER("tannery"), MILLER("plains_house");

    private final String chest;
    Trade(String chest) { this.chest = chest; }
    /** Which rubbish its yard is full of. */
    String heap() {
        return switch (this) {
            case SMITH -> "forge"; case WEAVER, SHEPHERD, TANNER -> "cloth"; case SCRIBE -> "paper"; case COOPER, FLETCHER, WOODCUTTER -> "wood";
            case MASON, POTTER -> "clay"; case APOTHECARY, CHANDLER, BEEKEEPER -> "wax"; default -> "kitchen";
        };
    }
    String chest() { return "minecraft:chests/village/village_" + chest; }
}
