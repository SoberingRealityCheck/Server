package elysium.seasonalspawns;

import java.util.List;
import java.util.Properties;
import java.util.Map;
import java.util.Set;

/**
 * Plain checks, no test framework. build.sh runs this. Exit code 1 on failure.
 * Nothing here touches Minecraft or the disk.
 */
public final class SelfTest {

    private static int checks = 0;
    private static int failed = 0;

    private static final String GOOD = """
            [forest]
            biomes = #minecraft:is_forest minecraft:taiga

            [savanna]
            biomes = #minecraft:is_savanna

            [bear]
            animals    = test:bear
            confidence = sourced
            source     = https://example.org/bears
            why        = Bears sleep through winter.
                         Second line of the reason.
            forest  = 0.8 1.0 1.0 0.0    # spring summer autumn winter
            any     = 0.5 0.5 0.5 0.5
            savanna = 1.0 0.25

            [lion]
            animals    = test:lion
            confidence = guess
            why        = Plain test data.
            savanna = 1.0 0.25
            """;

    public static void main(String[] args) {
        RuleParser.Result good = RuleParser.parse(List.of(new RuleParser.Source("good.rules", GOOD)));
        check("good file has no errors", good.errors().isEmpty(), good.errors().toString());
        Rules rules = good.rules();

        Set<String> forest = Set.of("forest");
        Set<String> nothing = Set.of();
        Set<String> savanna = Set.of("savanna");

        near("forest winter", 0.0, rules.chance("test:bear", forest, false, 3));
        near("forest spring", 0.8, rules.chance("test:bear", forest, false, 0));
        near("first matching row wins over 'any'", 1.0, rules.chance("test:bear", forest, false, 1));
        near("falls through to 'any'", 0.5, rules.chance("test:bear", nothing, false, 3));
        near("tropical biome uses the 2-number row", 0.25, rules.chance("test:bear", savanna, true, 1));
        near("tropical biome skips 4-number rows, even 'any'", 1.0, rules.chance("test:bear", forest, true, 0));
        near("standard biome ignores 2-number rows", 1.0, rules.chance("test:lion", savanna, false, 1));
        near("animal with no section is untouched", 1.0, rules.chance("test:cow", forest, false, 3));
        check("why text joins continuation lines",
                rules.sectionOf("test:bear").why().equals("Bears sleep through winter. Second line of the reason."),
                rules.sectionOf("test:bear").why());
        check("inline # comment on a row is dropped", rules.sectionOf("test:bear").rows().get(0).chances().length == 4, "");

        // each of these must be rejected, and the message must say where
        fails("unknown group", "[a]\nanimals = t:a\nconfidence = guess\nwhy = x\nnope = 1 1 1 1\n", "unknown biome group 'nope'");
        fails("chance above 1", "[g]\nbiomes = a:b\n[a]\nanimals = t:a\nconfidence = guess\nwhy = x\ng = 1 1 1 2\n", "outside 0 to 1");
        fails("three numbers", "[g]\nbiomes = a:b\n[a]\nanimals = t:a\nconfidence = guess\nwhy = x\ng = 1 1 1\n", "needs 4 numbers");
        fails("missing why", "[g]\nbiomes = a:b\n[a]\nanimals = t:a\nconfidence = guess\ng = 1 1 1 1\n", "needs a 'why =' line");
        fails("sourced without source", "[g]\nbiomes = a:b\n[a]\nanimals = t:a\nconfidence = sourced\nwhy = x\ng = 1 1 1 1\n", "no 'source ='");
        fails("bad confidence", "[g]\nbiomes = a:b\n[a]\nanimals = t:a\nconfidence = sure\nwhy = x\ng = 1 1 1 1\n", "must be sourced, reasoned or guess");
        fails("same animal twice",
                "[g]\nbiomes = a:b\n[a]\nanimals = t:a\nconfidence = guess\nwhy = x\ng = 1 1 1 1\n"
                        + "[b]\nanimals = t:a\nconfidence = guess\nwhy = x\ng = 1 1 1 1\n", "already in [a]");
        fails("row after 'any' can never run",
                "[g]\nbiomes = a:b\n[a]\nanimals = t:a\nconfidence = guess\nwhy = x\nany = 1 1 1 1\ng = 1 1 1 1\n", "can never run");
        fails("bad entity id", "[g]\nbiomes = a:b\n[a]\nanimals = bear\nconfidence = guess\nwhy = x\ng = 1 1 1 1\n", "not an entity id");
        fails("line outside a section", "oops = 1\n", "outside any [section]");

        capacityChecks();
        weightChecks();
        densityChecks();
        herdChecks();

        System.out.println(checks + " checks, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static final String CAPACITY = """
            [forest]
            biomes = minecraft:forest

            [desert]
            biomes = minecraft:desert

            [capacity]
            reference  = minecraft:forest summer
            floor      = 3
            confidence = guess
            why        = Test data.
            desert  = 0.5 0.5 0.5 0.5
            desert  = 0.9 0.9
            """;

    private static void weightChecks() {
        String text = """
                [panda]
                animals    = test:panda
                confidence = guess
                why        = Weight only. No rows.
                weight     = 20

                [wolf]
                animals    = test:wolf
                confidence = guess
                why        = Rows and a weight.
                weight     = 50
                any = 1.0 1.0 1.0 0.5
                """;
        RuleParser.Result r = RuleParser.parse(List.of(new RuleParser.Source("w.rules", text)));
        check("weight-only section parses", r.errors().isEmpty(), r.errors().toString());
        Rules rules = r.rules();
        check("weight is kept", rules.sectionOf("test:panda").weight() == 20, "");
        check("weight cap lowers a big weight", rules.cappedWeight("test:panda", 80) == 20, "");
        check("weight cap never raises", rules.cappedWeight("test:panda", 10) == 10, "");
        check("no section means the listed weight", rules.cappedWeight("test:cow", 8) == 8, "");
        near("pick factor is capped over listed", 0.25, rules.weightFactor("test:panda", 80));
        near("pick factor is 1 when under the cap", 1.0, rules.weightFactor("test:panda", 10));
        near("pick factor is 1 with no cap", 1.0, rules.weightFactor("test:cow", 8));
        near("rows still work next to a weight", 0.5, rules.chance("test:wolf", Set.of(), false, 3));
        near("no rows means chance 1", 1.0, rules.chance("test:panda", Set.of(), false, 3));

        RuleParser.Result bad = RuleParser.parse(List.of(new RuleParser.Source("b.rules", """
                [a]
                animals = test:a
                confidence = guess
                why = x
                weight = lots
                [b]
                animals = test:b
                confidence = guess
                why = x
                weight = 0
                [c]
                animals = test:c
                confidence = guess
                why = x
                """)));
        check("bad weights and empty sections are errors", bad.errors().size() == 3, bad.errors().toString());
    }

    private static void densityChecks() {
        Properties file = new Properties();
        file.putAll(Map.of("patch.blocks", "160", "patch.minutes", "20-50", "group.max", "2-4",
                "default.scale", "0.35", "default.quiet", "0.6", "creature.scale", "0.5", "creature.quiet", "0.55"));
        Density.Result good = Density.parse(file);
        check("density settings parse", good.errors().isEmpty(), good.errors().toString());
        Density density = good.density();
        near("a category with its own lines", 0.5, density.category("creature").scale());
        near("a category without them uses default", 0.35, density.category("friendsandfoes:glares").scale());

        int quiet = 0;
        int total = 0;
        int smallest = Integer.MAX_VALUE;
        int largest = 0;
        int differBetweenSeeds = 0;
        int changedLater = 0;
        for (int x = -20000; x < 20000; x += 400) {
            for (int z = -20000; z < 20000; z += 400) {
                Density.Patch here = density.patch(1, "creature", x, z, 0);
                check("same inputs, same patch", here.equals(density.patch(1, "creature", x, z, 0)), x + " " + z);
                quiet += here.quiet() ? 1 : 0;
                total++;
                smallest = Math.min(smallest, here.groupLimit());
                largest = Math.max(largest, here.groupLimit());
                differBetweenSeeds += here.equals(density.patch(2, "creature", x, z, 0)) ? 0 : 1;
                changedLater += here.equals(density.patch(1, "creature", x, z, 20L * 60 * 60)) ? 0 : 1;
            }
        }
        double share = (double) quiet / total;
        check("quiet share is near the setting", Math.abs(share - 0.55) < 0.03, String.valueOf(share));
        check("groups cover the range", smallest == 2 && largest == 4, smallest + " to " + largest);
        check("another seed gives other patches", differBetweenSeeds > total / 3, differBetweenSeeds + "/" + total);
        check("patches change within an hour", changedLater > total / 3, changedLater + "/" + total);

        file.setProperty("group.max", "4-2");
        file.setProperty("creature.quiet", "2");
        file.setProperty("typo", "1");
        Density.Result bad = Density.parse(file);
        check("every mistake is reported", bad.errors().size() == 3 && bad.density() == null, bad.errors().toString());
    }

    private static void herdChecks() {
        Properties file = new Properties();
        file.putAll(Map.of("patch.blocks", "160", "patch.minutes", "20-50", "group.max", "2-4",
                "default.scale", "0.35", "default.quiet", "0.6", "herd.blocks", "256", "herd.share", "0.3-0.8",
                "herd.country", "1500", "herd.growth", "1.5-2.5", "herd.largest", "12"));
        file.put("herd.alone", "t:deer 0.6, t:boar 0.2");
        file.put("herd.free", "birds");
        Density.Result good = Density.parse(file);
        check("herd settings parse", good.errors().isEmpty(), good.errors().toString());
        Herds herds = good.density().herds();
        check("a mod can be left out", herds.covers("t:deer") && !herds.covers("birds:crow"), "");

        int side = 256 * 100;
        var all = herds.within(1, -side / 2, -side / 2, side / 2 - 1, side / 2 - 1, 0);
        double share = all.size() / 10_000.0;
        check("the share of cells is the middle of the range", Math.abs(share - 0.55) < 0.04, String.valueOf(share));
        for (Herds.Sighting s : all.subList(0, 200)) {
            check("asking for the spot alone finds the same sighting", s.equals(herds.in(1, s.x(), s.z(), s.x(), s.z(), 0)), s.toString());
        }
        var later = herds.within(1, -side / 2, -side / 2, side / 2 - 1, side / 2 - 1, 20L * 60 * 60);
        check("within an hour every sighting is another", all.stream().noneMatch(later::contains), "");
        check("another seed gives other sightings",
                herds.within(2, -side / 2, -side / 2, side / 2 - 1, side / 2 - 1, 0).stream().noneMatch(all::contains), "");

        // country: 20 x 20 squares of 1280 blocks, 25 cells each. An even spread would keep close to 14 in every one.
        int[] counts = new int[400];
        all.forEach(s -> counts[(s.x() + side / 2) / 1280 * 20 + (s.z() + side / 2) / 1280]++);
        java.util.Arrays.sort(counts);
        check("some country is rich and some is poor", counts[40] <= 10 && counts[360] >= 17, counts[40] + " and " + counts[360]);

        int solo = 0;
        int largest = 0;
        for (Herds.Sighting s : all) {
            int deer = herds.size(s, "t:deer", 2, 4);
            solo += deer == 1 ? 1 : 0;
            largest = Math.max(largest, herds.size(s, "t:cow", 4, 9));
            check("a deer herd is a herd", deer == 1 || deer >= 3 && deer <= 10, String.valueOf(deer));
            check("bears do not herd", herds.size(s, "t:bear", 1, 2) <= 2, "");
        }
        check("deer are alone as often as asked", Math.abs((double) solo / all.size() - 0.6) < 0.03, solo + "/" + all.size());
        check("no herd over the largest", largest == 12, String.valueOf(largest));

        file.setProperty("herd.alone", "deer 0.6, t:boar 7");
        file.setProperty("herd.share", "0.5-1.5");
        file.setProperty("herd.blokcs", "3");
        Density.Result bad = Density.parse(file);
        check("every herd mistake is reported", bad.errors().size() == 4, bad.errors().toString());
        file.keySet().removeIf(key -> key.toString().startsWith("herd."));
        check("herds are off without their settings", Density.parse(file).density().herds() == null, "");
    }

    private static void capacityChecks() {
        // pure math
        Capacity.Entry deer = new Capacity.Entry("t:deer", 10, 4.0);   // 10 x 4 = 40
        Capacity.Entry bear = new Capacity.Entry("t:bear", 10, 1.5);   // 10 x 1.5 = 15
        java.util.List<Capacity.Entry> forest = java.util.List.of(deer, bear);
        double summer = Capacity.weightedSum(forest, a -> 1.0);
        near("weighted sum counts weight x group size", 55.0, summer);
        double winter = Capacity.weightedSum(forest, a -> a.equals("t:bear") ? 0.0 : 1.0);
        near("a barred animal drops out of the sum", 40.0, winter);
        near("reference place is 1.0", 1.0, Capacity.fraction(summer, summer, 1.0));
        near("poorer place is a fraction", 40.0 / 55.0, Capacity.fraction(winter, summer, 1.0));
        near("richer place clamps to 1.0", 1.0, Capacity.fraction(110.0, summer, 1.0));
        near("multiplier scales the fraction", 0.5, Capacity.fraction(summer, summer, 0.5));
        near("no reference means no change", 1.0, Capacity.fraction(10.0, 0.0, 1.0));
        near("cap is base x fraction", 7.5, Capacity.cap(15, 0.5, 3));
        near("cap never drops under the floor", 3.0, Capacity.cap(15, 0.05, 3));
        near("cap never exceeds the base", 15.0, Capacity.cap(15, 1.0, 3));
        near("a base under the floor wins", 2.0, Capacity.cap(2, 0.1, 3));

        // parsing [capacity]
        RuleParser.Result ok = RuleParser.parse(java.util.List.of(new RuleParser.Source("cap.rules", CAPACITY)));
        check("capacity section parses", ok.errors().isEmpty(), ok.errors().toString());
        Rules.CapacitySettings cap = ok.rules().capacity();
        check("capacity settings are kept", cap != null && cap.referenceBiome().equals("minecraft:forest")
                && cap.referencePhase().equals("summer") && cap.floor() == 3.0, String.valueOf(cap));
        near("capacity multiplier, ordinary biome", 0.5, ok.rules().capacityMultiplier(Set.of("desert"), false, 2));
        near("capacity multiplier, tropical biome", 0.9, ok.rules().capacityMultiplier(Set.of("desert"), true, 1));
        near("capacity multiplier, no row", 1.0, ok.rules().capacityMultiplier(Set.of("forest"), false, 0));
        check("no [capacity] section means feature off",
                RuleParser.parse(java.util.List.of(new RuleParser.Source("g.rules", GOOD))).rules().capacity() == null, "");
        check("phaseIndex finds a season", Rules.phaseIndex("winter", false) == 3
                && Rules.phaseIndex("wet", true) == 1 && Rules.phaseIndex("wet", false) == -1, "");

        fails("capacity without reference",
                "[capacity]\nfloor = 3\nconfidence = guess\nwhy = x\n", "needs 'reference =");
        fails("capacity without floor",
                "[capacity]\nreference = a:b summer\nconfidence = guess\nwhy = x\n", "needs 'floor =");
        fails("capacity with bad season",
                "[capacity]\nreference = a:b monsoon\nfloor = 3\nconfidence = guess\nwhy = x\n", "reference season");
        fails("capacity multiplier too big",
                "[g]\nbiomes = a:b\n[capacity]\nreference = a:b summer\nfloor = 3\nconfidence = guess\nwhy = x\ng = 3 1 1 1\n",
                "outside 0 to 2");
        fails("capacity twice",
                "[capacity]\nreference = a:b summer\nfloor = 3\nconfidence = guess\nwhy = x\n"
                        + "[capacity]\nreference = a:b summer\nfloor = 3\nconfidence = guess\nwhy = x\n", "defined twice");
    }

    private static void fails(String label, String text, String expectedPart) {
        RuleParser.Result r = RuleParser.parse(List.of(new RuleParser.Source("bad.rules", text)));
        boolean hit = r.errors().stream().anyMatch(e -> e.startsWith("bad.rules:") && e.contains(expectedPart));
        check("rejects: " + label, hit, r.errors().toString());
    }

    private static void near(String label, double want, double got) {
        check(label, Math.abs(want - got) < 1e-9, "want " + want + " got " + got);
    }

    private static void check(String label, boolean ok, String detail) {
        checks++;
        if (!ok) {
            failed++;
            System.out.println("FAIL " + label + (detail.isEmpty() ? "" : "  -> " + detail));
        }
    }

    private SelfTest() {}
}
