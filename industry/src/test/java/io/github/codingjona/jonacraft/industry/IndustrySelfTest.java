package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.BeltCurve;
import io.github.codingjona.jonacraft.industry.logic.WindRule;
import io.github.codingjona.jonacraft.industry.logic.HarvestRule;
import io.github.codingjona.jonacraft.industry.logic.ElectricNet;
import io.github.codingjona.jonacraft.industry.logic.BeltShape;
import io.github.codingjona.jonacraft.industry.logic.BeltTrack;
import io.github.codingjona.jonacraft.industry.logic.ClientDetail;
import io.github.codingjona.jonacraft.industry.logic.CreativeMotorRule;
import io.github.codingjona.jonacraft.core.PerformanceProfile;
import io.github.codingjona.jonacraft.industry.logic.DebrisRule;
import io.github.codingjona.jonacraft.industry.logic.FeatureSwitches;
import io.github.codingjona.jonacraft.industry.logic.GearPose;
import io.github.codingjona.jonacraft.industry.logic.GearStage;
import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.MachinePower;
import io.github.codingjona.jonacraft.industry.logic.MachineStatus;
import io.github.codingjona.jonacraft.industry.logic.MillMotion;
import io.github.codingjona.jonacraft.industry.logic.MillRecipes;
import io.github.codingjona.jonacraft.industry.logic.MillSlots;
import io.github.codingjona.jonacraft.industry.logic.MillState;
import io.github.codingjona.jonacraft.industry.logic.PowerGauge;
import io.github.codingjona.jonacraft.industry.logic.PressCakeUses;
import io.github.codingjona.jonacraft.industry.logic.RotationIntake;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import io.github.codingjona.jonacraft.industry.logic.SpinMotion;
import io.github.codingjona.jonacraft.industry.logic.StatusFacts;
import io.github.codingjona.jonacraft.industry.logic.TransportRules;
import io.github.codingjona.jonacraft.industry.logic.TurntableRule;
import io.github.codingjona.jonacraft.industry.logic.WaterWheelRule;
import io.github.codingjona.jonacraft.industry.logic.WheelGeometry;
import io.github.codingjona.jonacraft.industry.logic.WheelHint;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/** Dependency-free self-test: mill logic invariants and resource consistency. Never starts Minecraft. */
public final class IndustrySelfTest {
    private static int checks;
    private static final MillRecipes RECIPES = MillRecipes.defaults();
    private static final String RAW_IRON = "minecraft:raw_iron";
    private static final String CONCENTRATE = IndustryIds.id(IndustryIds.IRON_CONCENTRATE);
    private static final Predicate<String> ANY = id -> true;

    public static void main(String[] args) throws Exception {
        try {
            run();
        } finally {
            RotationNetwork.setBeltsPerPower(RotationNetwork.DEFAULT_BELTS_PER_POWER);
        }
    }

    private static void run() throws Exception {
        recipeTable();
        insertion();
        noProgressWithoutRotation();
        boundedRotationAndDecay();
        processingConservesItems();
        fullOutputPauses();
        extraction();
        determinismAndRandomizedConservation();
        saveLoadRoundTrip();
        sanitization();
        partialTakes();
        slotViewsAndCapacity();
        slotInsertAndTake();
        slotSwapAttempts();
        slotOutputIsTakeOnly();
        slotWritesAcrossProcessing();
        slotMenuData();
        slotRandomizedConservation();
        motionSpinUpAndSteadyTurning();
        motionSpinDownAndRest();
        motionSyncIsContinuous();
        motionPausesWhenOutputIsFull();
        motionClockAndBounds();
        rotationNetwork();
        gearboxNetwork();
        gearStageRules();
        gearNetwork();
        gearIntake();
        gearPress();
        rotationIntake();
        millAcceptsShaftRotation();
        spinMotion();
        resources();
        splitModels();
        rotorModels();
        gearResources();
        turntableRules();
        waterWheelRule();
        powerClarity();
        pressFeeding();
        wheelHints();
        creativeMotor();
        momentumTexts();
        wheelGeometry();
        wheelPartResources();
        machines();
        sawing();
        stackLimits();
        schemaMigration();
        byProducts();
        giveBackAndFaces();
        shaftSpeed();
        automationConservation();
        millingRecipeFiles();
        sounds();
        flourRecipes();
        debrisRule();
        sawdustPileResources();
        pressRecipes();
        pressRecipeFiles();
        windRule();
        electricNet();
        harvestRule();
        pressVesselConservation();
        pressThresholdsAndStatus();
        machineStatusTexts();
        gaugeMapping();
        gaugeNeedle();
        gaugeReading();
        featureSwitches();
        beltTrackRules();
        beltTrackRandomizedConservation();
        transportSlotRules();
        transportRandomizedConservation();
        chuteRules();
        beltNetwork();
        transportFiles();
        beltSlopes();
        beltShaping();
        beltCurves();
        beltReshaping();
        beltSlopeCurves();
        clientDetail();
        rendererDistances();
        System.out.println("IndustrySelfTest passed: " + checks + " checks");
    }

    // ---------------------------------------------------------------- screw press, status, power gauge

    private static final String WHEAT_SEEDS = "minecraft:wheat_seeds";
    private static final String BOTTLE = "minecraft:glass_bottle";
    private static final String SEED_OIL = IndustryIds.id(IndustryIds.SEED_OIL);
    private static final String PRESS_CAKE = IndustryIds.id(IndustryIds.PRESS_CAKE);
    private static final String ANIMAL_FEED = IndustryIds.id(IndustryIds.ANIMAL_FEED);
    /** The press's table with real stack sizes: seed oil stacks to 16 like honey, bottles to 64. */
    private static final MillRecipes PRESS = new MillRecipes(MillRecipes.pressingDefaults().all().stream().toList(),
            id -> id.equals(SEED_OIL) ? 16 : 64);

    /** The built-in pressing table: four seeds and a bottle make one bottle of oil and one press cake. */
    private static void pressRecipes() {
        MillRecipes.Recipe wheat = PRESS.find(WHEAT_SEEDS).orElseThrow();
        equal(SEED_OIL, wheat.output());
        equal(1, wheat.outputCount());
        equal(4, wheat.inputCount());
        equal(BOTTLE, wheat.vessel());
        check(wheat.needsVessel());
        equal(PRESS_CAKE, wheat.extra());
        equal(MillRecipes.ALWAYS, wheat.extraPermille());
        check(PRESS.usesVessels());
        check(PRESS.isVessel(BOTTLE));
        check(!PRESS.isVessel(WHEAT_SEEDS));
        check(!PRESS.isVessel(null));
        check(!RECIPES.usesVessels());
        check(!RECIPES.isVessel(BOTTLE));
        // Old recipes keep one input and no vessel.
        MillRecipes.Recipe iron = RECIPES.find(RAW_IRON).orElseThrow();
        equal(1, iron.inputCount());
        equal("", iron.vessel());
        check(!iron.needsVessel());
        // Invalid tables are refused: a vessel that is also an input, bad counts, a vessel equal to its input.
        expectFailure(() -> new MillRecipes(List.of(
                new MillRecipes.Recipe(WHEAT_SEEDS, SEED_OIL, 1, 10, "", 0, 0, 4, BOTTLE),
                new MillRecipes.Recipe(BOTTLE, "minecraft:glass", 1, 10))));
        expectFailure(() -> new MillRecipes.Recipe(WHEAT_SEEDS, SEED_OIL, 1, 10, "", 0, 0, 0, BOTTLE));
        expectFailure(() -> new MillRecipes.Recipe(WHEAT_SEEDS, SEED_OIL, 1, 10, "", 0, 0, 65, BOTTLE));
        expectFailure(() -> new MillRecipes.Recipe(WHEAT_SEEDS, SEED_OIL, 1, 10, "", 0, 0, 1, WHEAT_SEEDS));
        expectFailure(() -> new MillRecipes.Recipe(WHEAT_SEEDS, SEED_OIL, 1, 10, "", 0, 0, 1, "not an id"));
        // An input that needs more items at once than it stacks to could never run.
        check(MillRecipes.oversized(new MillRecipes.Recipe("minecraft:egg", SEED_OIL, 1, 10, "", 0, 0, 20, BOTTLE),
                id -> id.equals("minecraft:egg") ? 16 : 64) != null);
        check(MillRecipes.oversized(wheat, id -> 64) == null);
        // A full bottle of oil is a batch that fits its 16-stack.
        check(MillRecipes.oversized(wheat, id -> id.equals(SEED_OIL) ? 16 : 64) == null);
    }

    private static void expectFailure(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException");
    }

    private static void harvestRule() {
        equal(0, HarvestRule.period(0));
        equal(0, HarvestRule.period(HarvestRule.MIN_POWER - 1));
        equal(HarvestRule.SLOW_PERIOD, HarvestRule.period(4));
        equal(HarvestRule.SLOW_PERIOD, HarvestRule.period(7));
        equal(40, HarvestRule.period(8));
        equal(HarvestRule.MIN_PERIOD, HarvestRule.period(16));
        equal(HarvestRule.MIN_PERIOD, HarvestRule.period(64));
        int last = Integer.MAX_VALUE;
        for (int power = HarvestRule.MIN_POWER; power <= 64; power++) {
            int period = HarvestRule.period(power);
            check(period <= last && period >= HarvestRule.MIN_PERIOD && period <= HarvestRule.SLOW_PERIOD);
            last = period;
        }
        int[][] cells = HarvestRule.cells();
        equal(25, cells.length);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int[] cell : cells) {
            check(Math.abs(cell[0]) <= HarvestRule.RADIUS && cell[1] >= HarvestRule.REACH - HarvestRule.RADIUS
                    && cell[1] <= HarvestRule.REACH + HarvestRule.RADIUS);
            check(seen.add(cell[0] + "," + cell[1]));
        }
        check(IndustryIds.BLOCKS.contains(IndustryIds.HARVESTER) && IndustryIds.AXE_BLOCKS.contains(IndustryIds.HARVESTER)
                && !IndustryIds.ROTOR_BLOCKS.contains(IndustryIds.HARVESTER));
    }

    /** Most the batteries could give in one second. */
    private static int drawnLimit(int[] stored) {
        int sum = 0;
        for (int charge : stored) sum += Math.min(ElectricNet.BATTERY_RATE, charge);
        return sum;
    }

    private static void electricNet() throws IOException {
        // Water-filling split: never more than asked, never more than the supply, all asked when the supply covers it.
        java.util.Random random = new java.util.Random(4711);
        for (int round = 0; round < 20_000; round++) {
            int n = 1 + random.nextInt(6);
            int[] demands = new int[n];
            int total = 0;
            for (int i = 0; i < n; i++) {
                demands[i] = random.nextInt(12);
                total += demands[i];
            }
            int supply = random.nextInt(60) - 5;
            int turn = random.nextInt(1000) - 100;
            int[] grants = ElectricNet.share(supply, demands, turn);
            int sum = 0;
            for (int i = 0; i < n; i++) {
                check(grants[i] >= 0 && grants[i] <= demands[i]);
                sum += grants[i];
            }
            check(sum <= Math.max(0, supply));
            if (supply >= total) check(sum == total);
            else check(sum == Math.max(0, supply));   // short supply is handed out completely
            // Fair: someone left short never has two units fewer than another consumer that is also short.
            for (int a = 0; a < n; a++) {
                for (int b = 0; b < n; b++) {
                    if (grants[a] < demands[a] && grants[b] < demands[b]) check(Math.abs(grants[a] - grants[b]) <= 1);
                }
            }
        }
        equal(6, ElectricNet.motorPower(8));
        equal(0, ElectricNet.motorPower(-3));
        check(ElectricNet.motorPower(7) <= 7 && ElectricNet.motorPower(1) == 0);
        // The remainder rotates: 3 units for 2 equal motors favour the first on even turns and the second on odd ones.
        int[] a = ElectricNet.share(3, new int[]{8, 8}, 0);
        int[] b = ElectricNet.share(3, new int[]{8, 8}, 1);
        check(a[0] == 2 && a[1] == 1 && b[0] == 1 && b[1] == 2);
        // With storage: conservation, rates and capacity, over random networks.
        for (int round = 0; round < 20_000; round++) {
            int n = random.nextInt(5);
            int[] demands = new int[n];
            int total = 0;
            for (int i = 0; i < n; i++) {
                demands[i] = random.nextInt(12);
                total += demands[i];
            }
            int m = random.nextInt(4);
            int[] stored = new int[m];
            for (int i = 0; i < m; i++) stored[i] = random.nextInt(ElectricNet.BATTERY_CAPACITY + 1);
            int supply = random.nextInt(50);
            ElectricNet.Balance balance = ElectricNet.balance(supply, demands, stored, random.nextInt(500));
            int granted = 0, charged = 0, drawn = 0;
            for (int i = 0; i < n; i++) {
                check(balance.grants()[i] >= 0 && balance.grants()[i] <= demands[i]);
                granted += balance.grants()[i];
            }
            for (int i = 0; i < m; i++) {
                int delta = balance.batteryDelta()[i];
                check(Math.abs(delta) <= ElectricNet.BATTERY_RATE);
                check(stored[i] + delta >= 0 && stored[i] + delta <= ElectricNet.BATTERY_CAPACITY);
                if (delta > 0) charged += delta; else drawn -= delta;
            }
            check(charged == 0 || drawn == 0);
            check(supply + drawn == granted + charged + balance.surplusLost());
            if (supply >= total) check(granted == total);
            else check(granted == supply + drawn);                                    // all of it is handed out
            if (supply < total) check(drawn <= Math.min(total - supply, drawnLimit(stored)));
        }
        // Resources of the electric blocks.
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        Map<String, Object> pickaxe = object(json("data/minecraft/tags/block/mineable/pickaxe.json"));
        for (String block : IndustryIds.ELECTRIC_BLOCKS) {
            if (block.equals(IndustryIds.BATTERY)) check(IndustryIds.ELECTRIC_BLOCKS.size() == 4);
            check(en.containsKey("block." + IndustryIds.MOD_ID + "." + block) && de.containsKey("block." + IndustryIds.MOD_ID + "." + block));
            check(en.containsKey("tooltip." + IndustryIds.MOD_ID + "." + block) && en.containsKey("tooltip." + IndustryIds.MOD_ID + "." + block + ".2"));
            check(list(pickaxe.get("values")).contains(IndustryIds.id(block)));
            check(exists(ASSETS + "blockstates/" + block + ".json"));
            model(ASSETS + "models/item/" + block + ".json");
            check(json(DATA + "loot_table/blocks/" + block + ".json").toString().contains(IndustryIds.id(block)));
            Map<String, Object> recipe = object(json(DATA + "recipe/" + block + ".json"));
            equal(IndustryIds.id(block), object(recipe.get("result")).get("id"));
            shapedRecipe(recipe);
            featureCondition(recipe, IndustryIds.FEATURE_PRESS);
        }
        for (String texture : new String[]{"generator_side", "generator_end", "electric_motor_side", "electric_motor_end", "copper_cable", "battery_side", "battery_top"}) {
            png16(ASSETS + "textures/block/" + texture + ".png");
        }
        for (String part : new String[]{"core", "down", "up", "north", "south", "east", "west"}) {
            model(ASSETS + "models/block/copper_cable_" + part + ".json");
        }
        // Every cable arm has a multipart rule, the core always applies.
        List<Object> multipart = list(object(json(ASSETS + "blockstates/copper_cable.json")).get("multipart"));
        equal(7, multipart.size());
    }

    private static void windRule() {
        // No sky or too low: calm, whatever else holds.
        for (int y = -64; y < 400; y += 7) {
            equal(0, WindRule.wind(y, false, true, true, 12345L, 9L));
            if (y < 48) equal(0, WindRule.wind(y, true, true, true, 12345L, 9L));
        }
        // More height never gives less wind (same weather and gust), and the cap holds.
        for (int salt = 0; salt < 50; salt++) {
            for (long time = 0; time < 40_000; time += 997) {
                int last = 0;
                for (int y = 48; y < 400; y++) {
                    int wind = WindRule.wind(y, true, salt % 3 == 0, salt % 7 == 0, time, salt);
                    check(wind >= last && wind <= WindRule.MAX_POWER);
                    last = wind;
                }
            }
        }
        // Gust: -1, 0 or +1, constant within a stretch, and all three values occur.
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (long time = 0; time < 400_000; time += 2000) {
            int gust = WindRule.gust(time, 5L);
            check(gust >= -1 && gust <= 1);
            equal(gust, WindRule.gust(time + 1999, 5L));
            seen.add(gust);
        }
        equal(3, seen.size());
        // Weather adds, the press threshold (6) needs a high ridge on a calm day.
        equal(WindRule.wind(200, true, false, false, 0, 1) + 1, WindRule.wind(200, true, true, false, 0, 1));
        equal(WindRule.wind(200, true, false, false, 0, 1) + 2, WindRule.wind(200, true, true, true, 0, 1));
        // Blade plane: free cells scale the wind; hemmed in means off; never more than the wind.
        equal(0, WindRule.power(0, WindRule.CELLS));
        equal(0, WindRule.power(8, WindRule.MIN_FREE - 1));
        equal(8, WindRule.power(8, WindRule.CELLS));
        for (int wind = 1; wind <= WindRule.MAX_POWER; wind++) {
            int last = 0;
            for (int free = 0; free <= WindRule.CELLS + 5; free++) {
                int power = WindRule.power(wind, free);
                check(power >= last && power <= wind);
                if (free >= WindRule.MIN_FREE) check(power >= 1);
                last = power;
            }
        }
        // The new block's resources: model files, blockstate, recipe with an own plate.
        check(IndustryIds.BLOCKS.contains(IndustryIds.WIND_ROTOR) && IndustryIds.ROTOR_BLOCKS.contains(IndustryIds.WIND_ROTOR));
    }

    /**
     * The shipped pressing recipes, the oil's crafting use and the press cake's feed tags. The recipe folder is
     * also walked on disk (when the test runs from a directory), with Windows separators normalised to "/",
     * so a file added there without being listed here fails the test.
     */
    private static void pressRecipeFiles() throws IOException {
        String[][] expected = {
                {"wheat_seeds", "4", "1"}, {"beetroot_seeds", "4", "1"}, {"melon_seeds", "3", "1"},
                {"pumpkin_seeds", "2", "1"}, {"sunflower", "1", "2"}};
        List<MillRecipes.Recipe> table = new ArrayList<>();
        Set<String> listed = new java.util.HashSet<>();
        for (String[] row : expected) {
            String path = DATA + "recipe/pressing/" + row[0] + ".json";
            listed.add(path);
            Map<String, Object> recipe = object(json(path));
            equal(IndustryIds.id(IndustryIds.PRESSING), recipe.get("type"));
            equal("minecraft:" + row[0], object(recipe.get("ingredient")).get("item"));
            equal(Double.parseDouble(row[1]), recipe.get("ingredient_count"));
            equal(BOTTLE, recipe.get("vessel"));
            equal(SEED_OIL, object(recipe.get("result")).get("id"));
            equal(1.0, object(recipe.get("result")).get("count"));
            equal(PRESS_CAKE, object(recipe.get("secondary")).get("id"));
            equal(Double.parseDouble(row[2]), object(recipe.get("secondary")).get("count"));
            equal(1.0, recipe.get("secondary_chance"));
            int work = ((Number) recipe.get("work")).intValue();
            equal(120, work);
            featureCondition(recipe, IndustryIds.FEATURE_PRESS);   // press.enabled=false unloads them too
            table.add(new MillRecipes.Recipe("minecraft:" + row[0], SEED_OIL, 1, work, PRESS_CAKE,
                    Integer.parseInt(row[2]), MillRecipes.ALWAYS, Integer.parseInt(row[1]), BOTTLE));
        }
        // Metal plates: 2 ingots give 3 plates, no vessel and no by-product.
        for (String metal : new String[]{"iron", "copper", "gold"}) {
            String path = DATA + "recipe/pressing/" + metal + "_plate.json";
            listed.add(path);
            Map<String, Object> recipe = object(json(path));
            equal(IndustryIds.id(IndustryIds.PRESSING), recipe.get("type"));
            equal("minecraft:" + metal + "_ingot", object(recipe.get("ingredient")).get("item"));
            equal(2.0, recipe.get("ingredient_count"));
            equal(IndustryIds.id(metal + "_plate"), object(recipe.get("result")).get("id"));
            equal(3.0, object(recipe.get("result")).get("count"));
            check(!recipe.containsKey("vessel") && !recipe.containsKey("secondary"));
            check(((Number) recipe.get("work")).intValue() > 0);
            featureCondition(recipe, IndustryIds.FEATURE_PRESS);
            check(IndustryIds.ITEMS.contains(metal + "_plate"));
        }
        // Plate crafting recipes: only own plates, gated by the press switch, each result is a vanilla item.
        for (String name : new String[]{"bucket", "hopper", "cauldron", "rail", "shears", "lightning_rod", "spyglass",
                "powered_rail", "clock"}) {
            Map<String, Object> recipe = object(json(DATA + "recipe/" + name + "_from_plates.json"));
            equal("minecraft:crafting_shaped", recipe.get("type"));
            featureCondition(recipe, IndustryIds.FEATURE_PRESS);
            check(object(recipe.get("result")).get("id").toString().startsWith("minecraft:"));
            boolean plate = false;
            for (Object ingredient : object(recipe.get("key")).values()) {
                String item = (String) object(ingredient).get("item");
                if (item.startsWith(IndustryIds.MOD_ID + ":")) {
                    check(IndustryIds.ITEMS.contains(item.substring(IndustryIds.MOD_ID.length() + 1)));
                    plate = true;
                }
            }
            check(plate);
        }
        MillRecipes shipped = new MillRecipes(table, id -> id.equals(SEED_OIL) ? 16 : 64);
        equal(PRESS.find(WHEAT_SEEDS).orElseThrow(), shipped.find(WHEAT_SEEDS).orElseThrow());
        check(shipped.isVessel(BOTTLE));
        // Walk the folder: every file there must be one of the listed recipes.
        URL folder = IndustrySelfTest.class.getClassLoader().getResource(DATA + "recipe/pressing");
        check(folder != null);
        if ("file".equals(folder.getProtocol())) {
            try {
                Path root = Path.of(folder.toURI());
                try (var files = Files.walk(root)) {
                    for (Path file : files.filter(Files::isRegularFile).toList()) {
                        String relative = normalisePath(root.relativize(file).toString());
                        check(listed.contains(DATA + "recipe/pressing/" + relative));
                    }
                }
            } catch (URISyntaxException exception) {
                throw new AssertionError(exception);
            }
        }
        equal("a/b/c.json", normalisePath("a\\b\\c.json"));
        equal("a/b.json", normalisePath("a/b.json"));

        // The oil's use: four torches from a bottle of oil on a stick; the bottle comes back (craft remainder).
        Map<String, Object> torch = object(json(DATA + "recipe/torch_from_seed_oil.json"));
        equal("minecraft:crafting_shaped", torch.get("type"));
        equal(SEED_OIL, object(object(torch.get("key")).get("O")).get("item"));
        equal("minecraft:torch", object(torch.get("result")).get("id"));
        equal(4.0, object(torch.get("result")).get("count"));
        featureCondition(torch, IndustryIds.FEATURE_PRESS);
        featureCondition(object(json(DATA + "recipe/screw_press.json")), IndustryIds.FEATURE_PRESS);
        featureCondition(object(json(DATA + "recipe/power_gauge.json")), IndustryIds.FEATURE_GAUGE);
        // Press cake feeds the farm animals (cow, sheep, goat, pig, chicken), composts and burns; the animal feed
        // from cake and flour is in the same tags. Tags never replace the vanilla entries.
        equal(5, PressCakeUses.CAKE_FOOD_TAGS.size());
        for (String tag : PressCakeUses.CAKE_FOOD_TAGS) {
            Map<String, Object> file = object(json("data/minecraft/tags/item/" + tag + ".json"));
            equal(false, file.get("replace"));
            check(list(file.get("values")).contains(PRESS_CAKE));
            if (PressCakeUses.FEED_FOOD_TAGS.contains(tag)) check(list(file.get("values")).contains(ANIMAL_FEED));
        }
        // The deer's food is fixed in code in the wildlife module; the entry waits in the tag they will read,
        // optional so that neither module needs the other.
        String[] deerTag = PressCakeUses.DEER_FOOD_TAG.split(":");
        Map<String, Object> deerFile = object(json("data/" + deerTag[0] + "/tags/item/" + deerTag[1] + ".json"));
        equal(false, deerFile.get("replace"));
        equal(2, list(deerFile.get("values")).size());
        for (int i = 0; i < 2; i++) {
            Map<String, Object> deerEntry = object(list(deerFile.get("values")).get(i));
            equal(i == 0 ? PRESS_CAKE : ANIMAL_FEED, deerEntry.get("id"));
            equal(false, deerEntry.get("required"));
        }
        // Fuel: a stick burns 100 ticks, press cake 150; composting stays at 65 percent.
        equal(100, PressCakeUses.STICK_FUEL_TICKS);
        equal(150, PressCakeUses.CAKE_FUEL_TICKS);
        check(PressCakeUses.CAKE_FUEL_TICKS > PressCakeUses.STICK_FUEL_TICKS && PressCakeUses.CAKE_FUEL_TICKS < 2 * PressCakeUses.STICK_FUEL_TICKS);
        equal(0.65f, PressCakeUses.CAKE_COMPOST_CHANCE, 0.0f);
        // Animal feed: one press cake and one flour make two, only with the press switched on; not food for people.
        Map<String, Object> feed = object(json(DATA + "recipe/animal_feed.json"));
        equal("minecraft:crafting_shapeless", feed.get("type"));
        featureCondition(feed, IndustryIds.FEATURE_PRESS);
        List<Object> feedIngredients = list(feed.get("ingredients"));
        equal(2, feedIngredients.size());
        check(feedIngredients.contains(Map.of("item", PRESS_CAKE)));
        check(feedIngredients.contains(Map.of("item", IndustryIds.id(IndustryIds.FLOUR))));
        equal(ANIMAL_FEED, object(feed.get("result")).get("id"));
        equal((double) PressCakeUses.FEED_PER_CRAFT, object(feed.get("result")).get("count"));
        for (String lang : new String[]{"en_us", "de_de"}) {
            Map<String, Object> texts = object(json(ASSETS + "lang/" + lang + ".json"));
            for (String key : new String[]{"item.%s.animal_feed", "tooltip.%s.press_cake", "tooltip.%s.press_cake.2",
                    "tooltip.%s.animal_feed", "tooltip.%s.animal_feed.2"}) {
                check(texts.containsKey(String.format(key, IndustryIds.MOD_ID)));
            }
        }
        // The press cake tooltip names its uses (animals, compost, fuel), the German one too.
        String cakeTip = (String) object(json(ASSETS + "lang/en_us.json")).get("tooltip." + IndustryIds.MOD_ID + ".press_cake");
        check(cakeTip.contains("chickens") && cakeTip.contains("compost") && cakeTip.contains("furnace") && cakeTip.contains("7.5"));
        String cakeTipDe = (String) object(json(ASSETS + "lang/de_de.json")).get("tooltip." + IndustryIds.MOD_ID + ".press_cake");
        check(cakeTipDe.contains("Hühner") && cakeTipDe.contains("Kompost") && cakeTipDe.contains("Ofen") && cakeTipDe.contains("7,5"));
        check(IndustryIds.ITEMS.contains(IndustryIds.SEED_OIL) && IndustryIds.ITEMS.contains(IndustryIds.PRESS_CAKE));
        for (String item : new String[]{IndustryIds.SEED_OIL, IndustryIds.PRESS_CAKE, IndustryIds.ANIMAL_FEED}) {
            png(ASSETS + "textures/item/" + item + ".png", 16, 16);
            equal(IndustryIds.id("item/" + item), object(object(json(ASSETS + "models/item/" + item + ".json")).get("textures")).get("layer0"));
        }
    }

    private static String normalisePath(String path) { return path.replace('\\', '/'); }

    private static void featureCondition(Map<String, Object> recipe, String feature) {
        List<Object> conditions = list(recipe.get("fabric:load_conditions"));
        equal(1, conditions.size());
        equal(IndustryIds.id(IndustryIds.CONDITION_FEATURE), object(conditions.get(0)).get("condition"));
        equal(feature, object(conditions.get(0)).get("feature"));
        check(IndustryIds.FEATURES.contains(feature));
    }

    /**
     * Seeds, bottles and products are conserved through pressing: every completion uses exactly
     * {@code inputCount} seeds and one bottle and adds one oil and one cake; nothing else changes.
     */
    private static void pressVesselConservation() {
        MillState press = new MillState();
        equal(0, press.insertVessel(WHEAT_SEEDS, 5, PRESS));          // seeds are no vessel
        equal(0, press.insertVessel(BOTTLE, 3, RECIPES));             // the mill has no vessels
        equal(0, press.insert(BOTTLE, 3, PRESS));                     // a bottle is no input
        equal(0, press.insertVessel(BOTTLE, 0, PRESS));
        equal(3, press.insertVessel(BOTTLE, 3, PRESS));
        equal(61, press.insertVessel(BOTTLE, 99, PRESS));             // up to one stack
        equal(64, press.vesselCount());
        equal(stack(BOTTLE, 64), MillSlots.view(press, MillSlots.VESSEL));
        equal(stack(BOTTLE, 60), MillSlots.remove(press, MillSlots.VESSEL, 60));
        equal(4, press.vesselCount());
        equal(10, press.insert(WHEAT_SEEDS, 10, PRESS));
        int ticks = 0;
        while (press.canWork(PRESS) && ticks < 10_000) {
            press.addRotation(2);
            press.advance(PRESS, MillState.speedFor(MachinePower.SCREW_PRESS_NORMAL));
            ticks++;
        }
        // Ten seeds make two bottles of oil (four seeds each); two seeds wait for more.
        equal(2, press.outputCount());
        equal(SEED_OIL, press.outputId());
        equal(2, press.extraCount());
        equal(PRESS_CAKE, press.extraId());
        equal(2, press.inputCount());
        equal(2, press.vesselCount());
        equal(2 * 60, ticks);                                         // 120 work at 2 per tick for each bottle
        equal(MachineStatus.MORE_INPUT, press.status(PRESS, 8, MachinePower.SCREW_PRESS_MIN));
        // Survives a save/load round trip, also through NBT doubles, and an old save without vessel keys.
        Map<String, Object> saved = press.save();
        equal(BOTTLE, saved.get("vesselId"));
        equal(2, saved.get("vesselCount"));
        equal(saved, MillState.load(saved, PRESS, ANY).save());
        Map<String, Object> doubles = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : saved.entrySet()) {
            doubles.put(entry.getKey(), entry.getValue() instanceof Integer i ? (Object) i.doubleValue() : entry.getValue());
        }
        equal(saved, MillState.load(doubles, PRESS, ANY).save());
        Map<String, Object> unknown = new LinkedHashMap<>(saved);
        unknown.put("vesselId", "minecraft:not_registered");
        equal(0, MillState.load(unknown, PRESS, id -> !id.equals("minecraft:not_registered")).vesselCount());
        // Taking and giving back through the slot view conserves bottles.
        MillSlots.Result back = MillSlots.replace(press, MillSlots.VESSEL, stack(BOTTLE, 2), stack(BOTTLE, 7), true, PRESS);
        check(back.clean());
        equal(7, press.vesselCount());
        MillSlots.Result wrong = MillSlots.replace(press, MillSlots.VESSEL, stack(BOTTLE, 7), stack(WHEAT_SEEDS, 3), true, PRESS);
        equal(3, wrong.rejected().count());                         // seeds never land in the vessel slot
        equal(0, press.vesselCount());                              // the seven bottles went to the caller
        // Randomised: whatever order of inserts, takes and ticks, seeds, bottles and products add up.
        for (long seed = 1; seed <= 8; seed++) {
            Random random = new Random(seed * 104729);
            MillState mill = new MillState();
            int seedsIn = 0, bottlesIn = 0, seedsOut = 0, bottlesOut = 0, oilOut = 0, cakeOut = 0;
            for (int step = 0; step < 4_000; step++) {
                int action = random.nextInt(100);
                if (action < 8) seedsIn += mill.insert(WHEAT_SEEDS, random.nextInt(9), PRESS);
                else if (action < 12) bottlesIn += mill.insertVessel(BOTTLE, random.nextInt(4), PRESS);
                else if (action < 14) seedsOut += mill.takeInput(random.nextInt(6)).count();
                else if (action < 16) bottlesOut += mill.takeVessel(random.nextInt(3)).count();
                else if (action < 20) oilOut += mill.takeOutput(random.nextInt(5)).count();
                else if (action < 24) cakeOut += mill.takeExtra(random.nextInt(5)).count();
                else {
                    mill.addRotation(random.nextInt(5));
                    mill.advance(PRESS, 1 + random.nextInt(MillState.MAX_SPEED));
                }
                int oil = oilOut + mill.outputCount();
                int cake = cakeOut + mill.extraCount();
                equal(oil, cake);
                equal(seedsIn, seedsOut + mill.inputCount() + 4 * oil);
                equal(bottlesIn, bottlesOut + mill.vesselCount() + oil);
                check(mill.outputCount() <= 16 && mill.vesselCount() <= 64 && mill.inputCount() <= 64);
            }
        }
    }

    /** Thresholds: the press needs 8 power and cannot be cranked; the reasons follow the fixed order. */
    private static void pressThresholdsAndStatus() {
        equal(0, MachinePower.HAND_MILL_MIN);
        equal(0, MachinePower.SAW_BENCH_MIN);
        equal(6, MachinePower.SCREW_PRESS_MIN);
        equal(2 * RotationIntake.POWER_PER_ROTATION, MachinePower.SCREW_PRESS_NORMAL);
        check(MachinePower.SCREW_PRESS_MIN > MachinePower.HAND_MILL_MIN);
        int min = MachinePower.SCREW_PRESS_MIN;
        equal(0, MillState.acceptedPower(0, min));
        equal(0, MillState.acceptedPower(-3, min));
        equal(0, MillState.acceptedPower(min - 1, min));
        equal(min, MillState.acceptedPower(min, min));
        equal(40, MillState.acceptedPower(40, min));
        equal(1, MillState.acceptedPower(1, 0));                      // the mill takes any power
        equal(0, MillState.acceptedPower(0, 0));
        // Water wheels give 4, 6, 8 or 10. One wheel with three or four flowing positions runs a press alone;
        // shared through a gearbox with a second machine (half each) it is too slow.
        int[] wheel = {4, 6, 8, 10};
        boolean[] alone = {false, true, true, true};
        for (int i = 0; i < wheel.length; i++) {
            equal(alone[i], MillState.acceptedPower(wheel[i], min) > 0);
            check(MillState.acceptedPower(wheel[i] / 2, min) == 0);
            check(MillState.acceptedPower(wheel[i], MachinePower.HAND_MILL_MIN) > 0);
        }
        // Speeds: 6 power presses slowly (1 step per tick), 8 at 2 steps per tick (60 ticks per bottle), 16 and more at the maximum 4.
        equal(1, MillState.speedFor(MillState.acceptedPower(6, min)));
        equal(2, MillState.speedFor(MillState.acceptedPower(8, min)));
        equal(MillState.MAX_SPEED, MillState.speedFor(MillState.acceptedPower(16, min)));

        MillState press = new MillState();
        equal(MachineStatus.NO_INPUT, press.status(PRESS, 0, min));
        press.insert(WHEAT_SEEDS, 3, PRESS);
        equal(MachineStatus.MORE_INPUT, press.status(PRESS, 20, min));
        press.insert(WHEAT_SEEDS, 1, PRESS);
        equal(MachineStatus.NO_VESSEL, press.status(PRESS, 20, min));
        press.insertVessel(BOTTLE, 5, PRESS);
        equal(MachineStatus.NO_ROTATION, press.status(PRESS, 0, min));
        equal(MachineStatus.TOO_SLOW, press.status(PRESS, min - 1, min));
        equal(MachineStatus.TOO_SLOW, press.status(PRESS, 4, min));
        equal(MachineStatus.RUNNING, press.status(PRESS, min, min));
        // Stored rotation counts as running until it is used up.
        press.addRotation(3);
        equal(MachineStatus.RUNNING, press.status(PRESS, 4, min));
        // Output full: 16 bottles of oil wait in the output slot.
        equal(16, MillSlots.giveBack(press, MillSlots.OUTPUT, SEED_OIL, 16, 16));
        check(!press.canWork(PRESS));
        equal(MachineStatus.OUTPUT_FULL, press.status(PRESS, 40, min));
        // The input has no recipe any more (datapack changed): NO_RECIPE before anything else.
        MillState stale = MillState.load(Map.of("inputId", WHEAT_SEEDS, "inputCount", 4), null, ANY);
        equal(MachineStatus.NO_RECIPE, stale.status(RECIPES, 8, 0));
        // The mill: any power runs it, and a crank alone too.
        MillState mill = new MillState();
        mill.insert(RAW_IRON, 1, RECIPES);
        equal(MachineStatus.NO_ROTATION, mill.status(RECIPES, 0, 0));
        equal(MachineStatus.RUNNING, mill.status(RECIPES, 1, 0));
        mill.crank();
        equal(MachineStatus.RUNNING, mill.status(RECIPES, 0, 0));
        // A machine that cannot work never reports RUNNING, whatever the power.
        for (int power = 0; power <= 64; power += 3) {
            MachineStatus status = press.status(PRESS, power, min);
            check(status != MachineStatus.RUNNING);
        }
    }

    /** Every status has an index that round-trips, a lower-case key and a text in both languages. */
    private static void machineStatusTexts() throws IOException {
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        for (MachineStatus status : MachineStatus.values()) {
            equal(status, MachineStatus.byIndex(status.ordinal()));
            equal(status.name().toLowerCase(java.util.Locale.ROOT), status.key());
            String key = "status." + IndustryIds.MOD_ID + "." + status.key();
            check(en.containsKey(key) && de.containsKey(key));
            int expected = status == MachineStatus.TOO_SLOW ? 5 : status == MachineStatus.MORE_INPUT ? 3
                    : status == MachineStatus.LINE_TOO_LONG ? 1 : 0;
            equal(expected, placeholders((String) en.get(key)));
            equal(expected, placeholders((String) de.get(key)));
            equal(status == MachineStatus.NO_ROTATION || status == MachineStatus.TOO_SLOW
                    || status == MachineStatus.LINE_TOO_LONG || status == MachineStatus.GEAR_CONFLICT, status.isRotation());
        }
        equal(MachineStatus.NO_INPUT, MachineStatus.byIndex(-1));
        equal(MachineStatus.NO_INPUT, MachineStatus.byIndex(MachineStatus.values().length));
        equal(MachineStatus.NO_INPUT, MachineStatus.byIndex(Integer.MAX_VALUE));
        // Order is append-only: the screen receives ordinals.
        equal(0, MachineStatus.RUNNING.ordinal());
        equal(8, MachineStatus.DISABLED.ordinal());
        equal(9, MachineStatus.LINE_TOO_LONG.ordinal());
        equal(10, MachineStatus.GEAR_CONFLICT.ordinal());
        equal(2, placeholders((String) en.get("status." + IndustryIds.MOD_ID + ".belt_too_slow")));
        equal(2, placeholders((String) de.get("status." + IndustryIds.MOD_ID + ".belt_too_slow")));
        for (String gaugeKey : new String[]{"message.%s.power_gauge.reading", "message.%s.power_gauge.disabled",
                "tooltip.%s.power_gauge.read"}) {
            String key = String.format(gaugeKey, IndustryIds.MOD_ID);
            check(en.containsKey(key) && de.containsKey(key));
        }
        equal(8, placeholders((String) en.get("message." + IndustryIds.MOD_ID + ".power_gauge.reading")));
        equal(8, placeholders((String) de.get("message." + IndustryIds.MOD_ID + ".power_gauge.reading")));
        check(en.containsKey("subtitles." + IndustryIds.MOD_ID + ".block.screw_press.press"));
    }

    /** The dial: linear from -60 degrees at no power to +60 at full scale, clamped outside. */
    private static void gaugeMapping() throws IOException {
        equal(-60.0f, PowerGauge.needleAngle(0), 0.0001f);
        equal(60.0f, PowerGauge.needleAngle(PowerGauge.FULL_SCALE), 0.0001f);
        equal(0.0f, PowerGauge.needleAngle(PowerGauge.FULL_SCALE / 2), 0.0001f);
        equal(-30.0f, PowerGauge.needleAngle(MachinePower.SCREW_PRESS_NORMAL), 0.0001f);   // end of the red dial zone
        equal(-60.0f, PowerGauge.needleAngle(-7), 0.0001f);
        equal(60.0f, PowerGauge.needleAngle(Integer.MAX_VALUE), 0.0001f);
        equal(60.0f, PowerGauge.needleAngle(RotationNetwork.MAX_POWER), 0.0001f);
        float last = PowerGauge.needleAngle(0);
        for (int power = 1; power <= 40; power++) {
            float angle = PowerGauge.needleAngle(power);
            check(angle >= last);
            check(angle >= PowerGauge.MIN_ANGLE && angle <= PowerGauge.MAX_ANGLE);
            if (power <= PowerGauge.FULL_SCALE) equal(PowerGauge.SWEEP / PowerGauge.FULL_SCALE, angle - last, 0.0001f);
            last = angle;
        }
        // The dial texture marks every 4 units: 9 ticks over the sweep, the third one (8) red.
        equal(15.0f, PowerGauge.SWEEP / (PowerGauge.FULL_SCALE / 4), 0.0001f);
        // Numbers: rotation units and turns per minute of the shaft.
        equal(0, PowerGauge.rotationUnits(0));
        equal(0, PowerGauge.rotationUnits(-4));
        equal(0, PowerGauge.rotationUnits(3));
        equal(2, PowerGauge.rotationUnits(8));
        equal(2, PowerGauge.rotationUnits(10));
        equal(0, PowerGauge.rpm(0));
        for (int power = 1; power <= RotationNetwork.MAX_POWER; power++) {
            equal(Math.round(SpinMotion.speedFor(power) * 20.0f * 60.0f / 360.0f), PowerGauge.rpm(power));
            check(PowerGauge.rpm(power) >= PowerGauge.rpm(power - 1));
        }
        check(PowerGauge.rpm(8) > 0);
        // Model and resources: the needle pivot of the renderer is inside the dial plate and the needle stays on it.
        Map<String, Object> rotor = object(json(ASSETS + "models/block/power_gauge_rotor.json"));
        for (Object raw : list(rotor.get("elements"))) {
            double[] from = numbers(object(raw).get("from"), 3);
            double[] to = numbers(object(raw).get("to"), 3);
            // Turned through the full sweep around (8, 7) the needle stays inside the dial square 4..12.
            double reach = 0;
            for (double x : new double[]{from[0], to[0]}) {
                for (double y : new double[]{from[1], to[1]}) reach = Math.max(reach, Math.hypot(x - 8, y - 7));
            }
            check(reach <= 4.6);
            check(from[2] >= 2 && to[2] <= 3);                       // in front of the dial (z 3) only
        }
        png(ASSETS + "textures/block/power_gauge_dial.png", 16, 16);
        png(ASSETS + "textures/block/power_gauge_needle.png", 16, 16);
    }

    /** Client needle: eases to its target, never overshoots, bounded catch-up, NaN-safe interpolation. */
    private static void gaugeNeedle() {
        PowerGauge.Needle needle = new PowerGauge.Needle();
        equal(PowerGauge.MIN_ANGLE, needle.angle(), 0.0f);
        needle.setPower(PowerGauge.FULL_SCALE);
        equal(PowerGauge.MAX_ANGLE, needle.target(), 0.0f);
        float previous = needle.angle();
        int steps = 0;
        while (needle.angle() != needle.target() && steps < 1_000) {
            needle.step();
            check(needle.angle() > previous && needle.angle() <= PowerGauge.MAX_ANGLE);
            check(needle.angle() - previous >= Math.min(PowerGauge.MIN_STEP, needle.target() - previous) - 0.0001f);
            previous = needle.angle();
            steps++;
        }
        check(steps > 3 && steps < PowerGauge.MAX_CATCH_UP);
        float settled = needle.angle();
        needle.step();
        equal(settled, needle.angle(), 0.0f);
        equal(settled, needle.angle(0.3f), 0.0f);
        // Back down, interpolated between ticks.
        needle.setPower(0);
        needle.step();
        float now = needle.angle();
        check(now < settled);
        float half = needle.angle(0.5f);
        check(half < settled && half > now);
        equal(now, needle.angle(1.0f), 0.0f);
        equal(now, needle.angle(Float.NaN), 0.0f);
        equal(now, needle.angle(7.0f), 0.0f);
        // Game time: the first call records the time, a jump integrates at most MAX_CATCH_UP ticks.
        PowerGauge.Needle timed = new PowerGauge.Needle();
        timed.setPower(16);
        timed.advance(1_000);
        equal(PowerGauge.MIN_ANGLE, timed.angle(), 0.0f);
        timed.advance(1_000_000_000L);
        equal(0.0f, timed.angle(), 0.0001f);
        timed.advance(5);                                             // time going backwards changes nothing
        equal(0.0f, timed.angle(), 0.0001f);
        // Any target in range is reached within the catch-up bound.
        for (int power = -5; power <= 70; power += 5) {
            PowerGauge.Needle n = new PowerGauge.Needle();
            n.setPower(power);
            n.advance(0);
            n.advance(PowerGauge.MAX_CATCH_UP);
            equal(PowerGauge.needleAngle(power), n.angle(), 0.0f);
        }
    }

    /** The reading comes from the leases the gauge holds, like a shaft: power, live sources, machines reached. */
    private static void gaugeReading() {
        RotationIntake intake = new RotationIntake();
        equal(new PowerGauge.Reading(0, 0, 0), PowerGauge.Reading.of(intake, 0));
        check(intake.offer(1L, 10, 100, 30, 2));
        check(intake.offer(2L, 6, 100, 30, 3));
        PowerGauge.Reading reading = PowerGauge.Reading.of(intake, 110);
        equal(16, reading.power());
        equal(2, reading.sources());
        equal(3, reading.machines());
        equal(5, reading.share());
        equal(4, reading.rotationUnits());
        equal(PowerGauge.rpm(16), reading.rpm());
        equal(PowerGauge.needleAngle(16), reading.needleAngle(), 0.0f);
        // A renewal replaces the old lease of that source, it does not add to it.
        check(intake.offer(1L, 4, 115, 30, 1));
        equal(new PowerGauge.Reading(10, 2, 3), PowerGauge.Reading.of(intake, 120));
        // Leases run out: source 2 at 130, source 1 at 145.
        equal(new PowerGauge.Reading(4, 1, 1), PowerGauge.Reading.of(intake, 135));
        equal(new PowerGauge.Reading(0, 0, 0), PowerGauge.Reading.of(intake, 150));
        // The old offer without information still works and reports no machines.
        check(intake.offer(9L, 8, 200, 30));
        equal(new PowerGauge.Reading(8, 1, 0), PowerGauge.Reading.of(intake, 201));
        equal(0, PowerGauge.Reading.of(intake, 201).share());
        // Nonsense is clamped.
        PowerGauge.Reading wild = new PowerGauge.Reading(-5, 99, -1);
        equal(0, wild.power());
        equal(RotationIntake.SLOTS, wild.sources());
        equal(0, wild.machines());
        PowerGauge.Reading huge = new PowerGauge.Reading(10_000, 1, 10_000);
        equal(RotationNetwork.MAX_POWER, huge.power());
        equal(RotationNetwork.MAX_NODES, huge.machines());
        // Belts on the line: the doc's case, power 8 for one mill and three belts: the line costs 1 in total, the mill 7.
        RotationIntake withBelts = new RotationIntake();
        check(withBelts.offer(5L, 8, 300, 30, 1, 3));
        PowerGauge.Reading mixed = PowerGauge.Reading.of(withBelts, 301);
        equal(1, mixed.machines());
        equal(3, mixed.belts());
        equal(1, mixed.beltShare());
        equal(1, mixed.beltCharge());
        equal(7, mixed.share());
        // Too little for the belts: they stand still and the machine gets everything (one unit per belt: 3 needed, 2 given).
        RotationNetwork.setBeltsPerPower(1);
        equal(2, new PowerGauge.Reading(2, 1, 1, 3).share());
        equal(0, new PowerGauge.Reading(2, 1, 1, 3).beltShare());
        equal(0, new PowerGauge.Reading(2, 1, 1, 3).beltCharge());
        RotationNetwork.setBeltsPerPower(RotationNetwork.DEFAULT_BELTS_PER_POWER);
        equal(1, new PowerGauge.Reading(2, 1, 1, 3).share());
        // Belts only: two each when the power allows, no machine share.
        equal(2, new PowerGauge.Reading(8, 1, 0, 3).beltShare());
        equal(0, new PowerGauge.Reading(8, 1, 0, 3).share());
        equal(RotationNetwork.MAX_BELTS, new PowerGauge.Reading(8, 1, 0, 9999).belts());
        // The same numbers come out of a real network evaluation passed on through a lease.
        Map<String, RotationNetwork.Part> docLine = new HashMap<>();
        docLine.put("0,0,0", RotationNetwork.Part.source(RotationNetwork.AXIS_X));
        docLine.put("1,0,0", RotationNetwork.Part.shaft(RotationNetwork.AXIS_X));
        line(docLine, 2, 4, RotationNetwork.Part.BELT);
        docLine.put("5,0,0", RotationNetwork.Part.consumer(RotationNetwork.ANY_AXIS));
        RotationNetwork.Result docResult = RotationNetwork.evaluate(grid(docLine), 0, 0, 0, 8, 0);
        RotationIntake gaugeIntake = new RotationIntake();
        gaugeIntake.offer(0L, docResult.power(docResult.find(1, 0, 0)), 0, 30, docResult.machines(), docResult.belts());
        PowerGauge.Reading docReading = PowerGauge.Reading.of(gaugeIntake, 1);
        equal(docResult.power(docResult.find(5, 0, 0)), docReading.share());
        equal(docResult.power(docResult.find(2, 0, 0)), docReading.beltShare());
        // Bounded info even from a forged offer.
        RotationIntake forged = new RotationIntake();
        forged.offer(3L, 8, 0, 30, 1_000_000);
        check(forged.info(1) <= RotationNetwork.MAX_NODES);
        forged.offer(4L, 8, 0, 30, -7);
        check(forged.info(1) >= 0);
        // In a real network: a source of 10 over a gauge (a shaft) to two machines: the gauge sees 10 and 2.
        RotationNetwork.Part[] line = {
                RotationNetwork.Part.shaft(RotationNetwork.AXIS_X),   // x=1 gauge
                RotationNetwork.Part.GEARBOX,                         // x=2
        };
        RotationNetwork.Result result = RotationNetwork.evaluate((x, y, z) -> {
            if (y != 0 || z != 0 && x != 2) return RotationNetwork.Part.NONE;
            if (x == 0 && z == 0) return RotationNetwork.Part.source(RotationNetwork.AXIS_X);
            if (z == 0 && x >= 1 && x <= 2) return line[x - 1];
            if (x == 3 && z == 0) return RotationNetwork.Part.consumer(RotationNetwork.AXIS_X);
            if (x == 2 && (z == 1 || z == -1)) return z == 1 ? RotationNetwork.Part.consumer(RotationNetwork.AXIS_Z)
                    : RotationNetwork.Part.NONE;
            return RotationNetwork.Part.NONE;
        }, 0, 0, 0, 10, 0);
        equal(2, result.consumers());
        int gaugeNode = -1;
        for (int node = 0; node < result.count(); node++) {
            if (result.x(node) == 1 && result.y(node) == 0 && result.z(node) == 0) gaugeNode = node;
        }
        check(gaugeNode > 0);
        RotationIntake gauge = new RotationIntake();
        gauge.offer(0L, result.power(gaugeNode), 0, 30, result.consumers());
        PowerGauge.Reading live = PowerGauge.Reading.of(gauge, 1);
        equal(10, live.power());
        equal(2, live.machines());
        equal(5, live.share());
        // ... and each machine gets 5: below the press minimum, enough for a mill.
        for (int node = 0; node < result.count(); node++) {
            if (result.kind(node) == RotationNetwork.Kind.CONSUMER) equal(5, result.power(node));
        }
    }

    /** Config switches: defaults on, only true/false change them, unknown feature names are off. */
    private static void featureSwitches() {
        equal(FeatureSwitches.DEFAULTS, FeatureSwitches.from(Map.of()));
        check(FeatureSwitches.DEFAULTS.press() && FeatureSwitches.DEFAULTS.gauge());
        FeatureSwitches off = FeatureSwitches.from(Map.of("press.enabled", "false", "gauge.enabled", " FALSE "));
        check(!off.press() && !off.gauge());
        FeatureSwitches odd = FeatureSwitches.from(Map.of("press.enabled", "no", "gauge.enabled", ""));
        equal(FeatureSwitches.DEFAULTS, odd);
        FeatureSwitches pressOnly = FeatureSwitches.from(Map.of("gauge.enabled", "false"));
        check(pressOnly.enabled(IndustryIds.FEATURE_PRESS));
        check(!pressOnly.enabled(IndustryIds.FEATURE_GAUGE));
        check(!pressOnly.enabled("pres"));
        check(!pressOnly.enabled(""));
        check(!pressOnly.enabled(null));
        equal(List.of(IndustryIds.FEATURE_PRESS, IndustryIds.FEATURE_GAUGE, IndustryIds.FEATURE_CHUTE, IndustryIds.FEATURE_BELT,
                IndustryIds.FEATURE_GEAR), IndustryIds.FEATURES);
        check(IndustryIds.BLOCKS.contains(IndustryIds.SCREW_PRESS) && IndustryIds.BLOCKS.contains(IndustryIds.POWER_GAUGE));
        check(IndustryIds.ROTOR_BLOCKS.contains(IndustryIds.SCREW_PRESS) && IndustryIds.ROTOR_BLOCKS.contains(IndustryIds.POWER_GAUGE));
        check(IndustryIds.SOUND_EVENTS.contains(IndustryIds.SOUND_PRESS));
        // Chute and belt: own switches, on by default, independent of each other and of the press.
        check(FeatureSwitches.DEFAULTS.chute() && FeatureSwitches.DEFAULTS.belt());
        FeatureSwitches noBelt = FeatureSwitches.from(Map.of("belt.enabled", "false"));
        check(noBelt.enabled(IndustryIds.FEATURE_CHUTE) && !noBelt.enabled(IndustryIds.FEATURE_BELT));
        check(noBelt.enabled(IndustryIds.FEATURE_PRESS) && noBelt.enabled(IndustryIds.FEATURE_GAUGE));
        FeatureSwitches noChute = FeatureSwitches.from(Map.of("chute.enabled", "false"));
        check(!noChute.enabled(IndustryIds.FEATURE_CHUTE) && noChute.enabled(IndustryIds.FEATURE_BELT));
        equal(FeatureSwitches.DEFAULTS, FeatureSwitches.from(Map.of("chute.enabled", "maybe", "belt.enabled", "1")));
        equal(new FeatureSwitches(true, false), new FeatureSwitches(true, false, true, true));
        equal(new FeatureSwitches(true, false), new FeatureSwitches(true, false, true, true, true));
        check(FeatureSwitches.DEFAULTS.beltCarry());
        FeatureSwitches noCarry = FeatureSwitches.from(Map.of("belt_carry.enabled", "false"));
        check(!noCarry.beltCarry() && noCarry.belt() && !noCarry.enabled(IndustryIds.SWITCH_BELT_CARRY));
        check(!IndustryIds.FEATURES.contains(IndustryIds.SWITCH_BELT_CARRY));
        // Carrying: the push settles at the items' speed under ground drag, and stays far below walking.
        for (int speed : new int[]{BeltTrack.SLOW, BeltTrack.FAST}) {
            double v = 0;
            for (int tick = 0; tick < 200; tick++) v = (v + TransportRules.carryPush(speed)) * TransportRules.GROUND_KEEP;
            check(Math.abs(v - TransportRules.carrySpeed(speed)) < 1e-9);
            check(TransportRules.carrySpeed(speed) < 0.1);           // a walking player moves about 0.22 blocks per tick
        }
        equal(0.0, TransportRules.carryPush(0));
        check(IndustryIds.BLOCKS.contains(IndustryIds.CHUTE) && IndustryIds.BLOCKS.contains(IndustryIds.BELT));
        check(IndustryIds.AXE_BLOCKS.contains(IndustryIds.CHUTE) && IndustryIds.AXE_BLOCKS.contains(IndustryIds.BELT));
        check(!IndustryIds.ROTOR_BLOCKS.contains(IndustryIds.CHUTE) && !IndustryIds.ROTOR_BLOCKS.contains(IndustryIds.BELT));
    }

    // ---------------------------------------------------------------- item transport: chute and belt

    /** Speed mapping, gap and capacity of one belt segment, front-edge hand-off. */
    private static void beltTrackRules() {
        equal(0, BeltTrack.speedFor(0));
        equal(0, BeltTrack.speedFor(-3));
        equal(BeltTrack.SLOW, BeltTrack.speedFor(1));
        equal(BeltTrack.FAST, BeltTrack.speedFor(2));
        equal(BeltTrack.FAST, BeltTrack.speedFor(64));
        check(BeltTrack.SLOW > 0 && BeltTrack.SLOW < BeltTrack.FAST);
        equal(50, BeltTrack.LENGTH / BeltTrack.SLOW);              // 2.5 s per block at power 1
        equal(25, BeltTrack.LENGTH / BeltTrack.FAST);              // 1.25 s per block at power 2 or more
        equal(4, BeltTrack.MAX_ITEMS);
        equal(0, BeltTrack.clampPosition(-5));
        equal(BeltTrack.LENGTH, BeltTrack.clampPosition(BeltTrack.LENGTH + 5));

        BeltTrack<String> track = new BeltTrack<>();
        check(track.isEmpty());
        check(track.insert("a", BeltTrack.BACK));
        check(!track.canInsert(BeltTrack.GAP - 1));                // closer than one gap to "a"
        check(!track.insert("b", BeltTrack.GAP - 1));
        check(track.insert("b", BeltTrack.GAP));
        check(!track.insert(null, BeltTrack.LENGTH));
        check(!track.canInsert(-1) && !track.canInsert(BeltTrack.LENGTH + 1));
        check(track.insert("c", BeltTrack.MIDDLE));
        check(track.insert("d", BeltTrack.LENGTH));
        check(track.isFull());
        check(!track.canInsert(750));                              // the gap would allow it, the cap does not
        equal(4, track.size());
        equal("d", track.front());
        equal(List.of("d", "c", "b", "a"), track.entries().stream().map(BeltTrack.Entry::item).toList());
        // A blocked front item: the others close up to one gap behind and stop; nothing passes the edge.
        for (int tick = 0; tick < 100; tick++) track.step(BeltTrack.FAST);
        check(!track.step(BeltTrack.FAST));
        List<Integer> positions = track.entries().stream().map(BeltTrack.Entry::position).toList();
        equal(List.of(1000, 750, 500, 250), positions);
        equal("d", track.removeFront());
        equal(3, track.size());
        check(track.front() == null);                              // "c" has not reached the edge yet
        check(track.removeFront() == null);
        check(!track.step(0));
        for (int tick = 0; tick < 12; tick++) track.step(BeltTrack.SLOW);
        equal(990, track.entries().get(0).position());
        equal(List.of("c", "b", "a"), track.clear());
        check(track.isEmpty() && track.front() == null);
        // Loading: an entry that would break the order or gap is refused, so the caller keeps it elsewhere.
        check(track.restore("x", 400));
        check(!track.restore("y", 500));
        check(track.restore("z", 9999));
        equal(BeltTrack.LENGTH, track.entries().get(0).position());
    }

    /** Random inserts, steps and (sometimes refused) hand-offs: every item is on the belt or delivered, once. */
    private static void beltTrackRandomizedConservation() {
        Random random = new Random(20261219);
        for (int run = 0; run < 200; run++) {
            BeltTrack<Integer> track = new BeltTrack<>();
            int made = 0;
            List<Integer> delivered = new ArrayList<>();
            for (int tick = 0; tick < 400; tick++) {
                int roll = random.nextInt(10);
                if (roll < 3) {
                    int position = random.nextBoolean() ? BeltTrack.BACK : BeltTrack.MIDDLE;
                    boolean could = track.canInsert(position);
                    boolean did = track.insert(made, position);
                    equal(could, did);
                    if (did) made++;
                }
                track.step(BeltTrack.speedFor(random.nextInt(3)));
                if (random.nextInt(3) == 0) {                      // the target takes it two times in three
                    Integer item = track.removeFront();
                    if (item != null) delivered.add(item);
                }
                check(track.size() <= BeltTrack.MAX_ITEMS);
                int last = Integer.MAX_VALUE;
                for (BeltTrack.Entry<Integer> entry : track.entries()) {
                    check(entry.position() >= 0 && entry.position() <= BeltTrack.LENGTH);
                    check(last == Integer.MAX_VALUE || last - entry.position() >= BeltTrack.GAP);
                    last = entry.position();
                }
            }
            Set<Integer> all = new HashSet<>(delivered);
            for (BeltTrack.Entry<Integer> entry : track.entries()) check(all.add(entry.item()));
            equal(delivered.size(), new HashSet<>(delivered).size());   // nothing delivered twice
            equal(made, all.size());                                    // nothing lost
            for (int id = 0; id < made; id++) check(all.contains(id));
        }
    }

    /** A plain container for the slot rules: item ids and counts, one stack limit, optional locked slots. */
    private static final class ModelContainer {
        final String[] items;
        final int[] counts;
        final boolean[] locked;
        final int limit;

        ModelContainer(int size, int limit) {
            this.items = new String[size];
            this.counts = new int[size];
            this.locked = new boolean[size];
            this.limit = limit;
        }

        TransportRules.SlotView view(String moving) {
            return new TransportRules.SlotView() {
                @Override public int size() { return items.length; }
                @Override public boolean allowed(int slot) { return !locked[slot]; }
                @Override public boolean empty(int slot) { return counts[slot] == 0; }
                @Override public boolean same(int slot) { return moving != null && moving.equals(items[slot]); }
                @Override public int count(int slot) { return counts[slot]; }
                @Override public int limit(int slot) { return limit; }
            };
        }

        /** Simulate, then commit: true when one item moved in. */
        boolean insert(String item) {
            int slot = TransportRules.insertSlot(view(item));
            if (slot < 0) return false;
            if (counts[slot] == 0) items[slot] = item;
            check(item.equals(items[slot]) && counts[slot] < limit);
            counts[slot]++;
            return true;
        }

        /** Simulate, then commit: the item that moved out, or null. */
        String extract() {
            int slot = TransportRules.extractSlot(view(null));
            if (slot < 0) return null;
            String item = items[slot];
            if (--counts[slot] == 0) items[slot] = null;
            return item;
        }

        int total(String item) {
            int sum = 0;
            for (int slot = 0; slot < items.length; slot++) if (item.equals(items[slot])) sum += counts[slot];
            return sum;
        }
    }

    private static void transportSlotRules() {
        ModelContainer chest = new ModelContainer(3, 4);
        equal(-1, TransportRules.extractSlot(chest.view(null)));
        equal(0, TransportRules.insertSlot(chest.view("wheat")));
        chest.items[1] = "wheat";
        chest.counts[1] = 2;
        equal(1, TransportRules.insertSlot(chest.view("wheat")));    // fills the partial stack first
        equal(0, TransportRules.insertSlot(chest.view("flour")));    // a different item takes an empty slot
        chest.counts[1] = 4;
        equal(0, TransportRules.insertSlot(chest.view("wheat")));    // a full stack is skipped
        chest.locked[0] = true;
        equal(2, TransportRules.insertSlot(chest.view("wheat")));    // a slot closed to this face is skipped
        chest.items[2] = "flour";
        chest.counts[2] = 4;
        equal(-1, TransportRules.insertSlot(chest.view("wheat")));   // full: the caller keeps its item
        equal(-1, TransportRules.insertSlot(chest.view("flour")));
        equal(1, TransportRules.extractSlot(chest.view(null)));      // the locked slot is never taken from
        ModelContainer zero = new ModelContainer(2, 0);
        equal(-1, TransportRules.insertSlot(zero.view("wheat")));    // a slot that takes nothing is not "empty room"
        ModelContainer empty = new ModelContainer(0, 64);
        equal(-1, TransportRules.insertSlot(empty.view("wheat")));
        equal(-1, TransportRules.extractSlot(empty.view(null)));
    }

    /**
     * A random line of containers, chutes (one item at most) and belts: random one-item moves between
     * neighbours, small targets that fill up, and a segment emptied into a drop list as if broken. The total
     * of every item is the same after every move.
     */
    private static void transportRandomizedConservation() {
        Random random = new Random(4711);
        String[] kinds = {"wheat", "flour", "seeds"};
        for (int run = 0; run < 100; run++) {
            int stages = 3 + random.nextInt(5);
            ModelContainer[] line = new ModelContainer[stages];
            for (int stage = 0; stage < stages; stage++) {
                boolean chute = random.nextInt(3) == 0;
                line[stage] = chute ? new ModelContainer(1, 1) : new ModelContainer(1 + random.nextInt(4), 1 + random.nextInt(16));
            }
            Map<String, Integer> expected = new HashMap<>();
            for (int i = 0; i < 30; i++) {
                String item = kinds[random.nextInt(kinds.length)];
                if (line[0].insert(item)) expected.merge(item, 1, Integer::sum);
            }
            Map<String, Integer> dropped = new HashMap<>();
            for (int move = 0; move < 500; move++) {
                int from = random.nextInt(stages - 1);
                ModelContainer source = line[from];
                ModelContainer target = line[from + 1];
                int slot = TransportRules.extractSlot(source.view(null));
                if (slot >= 0) {
                    String item = source.items[slot];
                    // Simulate on the target first; only when it would take the item does the source give it up.
                    if (TransportRules.insertSlot(target.view(item)) >= 0) {
                        equal(item, source.extract());
                        check(target.insert(item));
                    }
                }
                if (move == 250) {                                 // a segment in the middle is broken
                    ModelContainer broken = line[stages / 2];
                    String item;
                    while ((item = broken.extract()) != null) dropped.merge(item, 1, Integer::sum);
                }
                for (String kind : kinds) {
                    int sum = dropped.getOrDefault(kind, 0);
                    for (ModelContainer stage : line) sum += stage.total(kind);
                    equal(expected.getOrDefault(kind, 0), sum);
                }
            }
        }
    }

    /** Chutes only go down: straight, or one down and one sideways; never up, never two sideways. */
    private static void chuteRules() {
        check(Arrays.equals(new int[]{0, -1, 0}, TransportRules.chuteTarget(0, 0)));
        check(Arrays.equals(new int[]{1, -1, 0}, TransportRules.chuteTarget(1, 0)));
        check(Arrays.equals(new int[]{0, -1, -1}, TransportRules.chuteTarget(0, -1)));
        check(Arrays.equals(new int[]{0, -1, 0}, TransportRules.chuteTarget(1, 1)));
        check(Arrays.equals(new int[]{0, -1, 0}, TransportRules.chuteTarget(2, 0)));
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) equal(-1, TransportRules.chuteTarget(dx, dz)[1]);
        }
        check(TransportRules.CHUTE_INTERVAL > 8);                 // slower than a vanilla hopper (8 ticks)
        check(TransportRules.CHUTE_RETRY > 0 && TransportRules.CHUTE_IDLE >= TransportRules.CHUTE_INTERVAL);
        check(TransportRules.BELT_RETRY > 0);
    }

    /** Belts in the rotation network: small consumers that also pass rotation on along X and Z, never Y. */
    private static void beltNetwork() {
        RotationNetwork.Part belt = RotationNetwork.Part.BELT;
        RotationNetwork.Part machine = RotationNetwork.Part.consumer(RotationNetwork.ANY_AXIS);
        equal(RotationNetwork.Kind.BELT, belt.kind());
        throwsIae(() -> new RotationNetwork.Part(RotationNetwork.Kind.BELT, RotationNetwork.AXIS_X));

        // Source, shaft, three belts, a mill at the end of the belts: the line costs 1 in total, the mill gets the rest.
        Map<String, RotationNetwork.Part> cells = new HashMap<>();
        cells.put("0,0,0", RotationNetwork.Part.source(RotationNetwork.AXIS_X));
        cells.put("1,0,0", RotationNetwork.Part.shaft(RotationNetwork.AXIS_X));
        line(cells, 2, 4, belt);
        cells.put("5,0,0", machine);
        RotationNetwork.Result result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 8, 0);
        equal(4, result.consumers());
        equal(3, result.belts());
        for (int x = 2; x <= 4; x++) equal(1, result.power(result.find(x, 0, 0)));
        equal(7, result.power(result.find(5, 0, 0)));
        equal(8, result.delivered());
        equal(1, result.lineCharge());

        // Belts only: the line runs at the fast level (BELT_DEMAND) for twice its cost, the rest of the supply stays unused.
        cells.remove("5,0,0");
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0);
        for (int x = 2; x <= 4; x++) equal(RotationNetwork.BELT_DEMAND, result.power(result.find(x, 0, 0)));
        equal(RotationNetwork.BELT_DEMAND, result.delivered());

        equal(RotationNetwork.BeltLine.RUNNING, result.beltLine());
        // Between one and two times the line cost: all run at 1, the same on every turn (no belt flips). One unit per
        // belt (config value 1) is the old rule: its numbers are checked here, the flat rule follows below.
        RotationNetwork.setBeltsPerPower(1);
        for (int turn = 0; turn < 3; turn++) {
            result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 5, turn);
            for (int x = 2; x <= 4; x++) equal(1, result.power(result.find(x, 0, 0)));
            equal(RotationNetwork.BeltLine.RUNNING, result.beltLine());
        }
        // Too little power for one unit per belt: the whole belt line stands still, on every turn, and says
        // how much it needs; nothing is delivered.
        for (int turn = 0; turn < 5; turn++) {
            result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 2, turn);
            equal(0, result.delivered());
            for (int x = 2; x <= 4; x++) equal(0, result.power(result.find(x, 0, 0)));
            equal(RotationNetwork.BeltLine.TOO_SLOW, result.beltLine());
            equal(3, result.beltNeed());
            equal(2, result.supply());
        }
        // With a machine on a starved line, the machine gets the whole supply.
        cells.put("5,0,0", machine);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 2, 0);
        equal(2, result.power(result.find(5, 0, 0)));
        equal(0, result.power(result.find(2, 0, 0)));
        equal(RotationNetwork.BeltLine.TOO_SLOW, result.beltLine());
        cells.remove("5,0,0");
        equal(0, RotationNetwork.beltPower(10, 0, 3));
        equal(2, RotationNetwork.beltPower(6, 3, 0));
        equal(1, RotationNetwork.beltPower(5, 3, 0));
        equal(1, RotationNetwork.beltPower(64, 3, 1));
        equal(0, RotationNetwork.beltPower(2, 3, 1));
        equal(3, RotationNetwork.lineCost(3));
        RotationNetwork.setBeltsPerPower(RotationNetwork.DEFAULT_BELTS_PER_POWER);
        // The flat rule (default 64 belts per power): any line of up to 64 belts costs 1.
        equal(64, RotationNetwork.beltsPerPower());
        equal(0, RotationNetwork.lineCost(0));
        equal(1, RotationNetwork.lineCost(1));
        equal(1, RotationNetwork.lineCost(64));
        equal(2, RotationNetwork.beltPower(2, 3, 0));          // fast level: twice the cost
        equal(1, RotationNetwork.beltPower(1, 3, 0));
        equal(0, RotationNetwork.beltPower(0, 3, 0));
        equal(1, RotationNetwork.beltPower(1, 40, 1));          // with a machine: run level 1 for a cost of 1
        equal(1, RotationNetwork.lineCharge(8, 40, 1));
        equal(2, RotationNetwork.lineCharge(8, 40, 0));
        equal(0, RotationNetwork.lineCharge(0, 40, 0));
        // Cost steps: with 16 belts per power, 1..16 cost 1, 17..32 cost 2, 33..48 cost 3, 49..64 cost 4.
        RotationNetwork.setBeltsPerPower(16);
        equal(1, RotationNetwork.lineCost(16));
        equal(2, RotationNetwork.lineCost(17));
        equal(2, RotationNetwork.lineCost(32));
        equal(3, RotationNetwork.lineCost(33));
        equal(4, RotationNetwork.lineCost(64));
        RotationNetwork.setBeltsPerPower(1000);
        equal(RotationNetwork.MAX_BELTS, RotationNetwork.beltsPerPower());   // clamped
        RotationNetwork.setBeltsPerPower(-5);
        equal(1, RotationNetwork.beltsPerPower());
        RotationNetwork.setBeltsPerPower(RotationNetwork.DEFAULT_BELTS_PER_POWER);
        // The owner's examples: wheel 8, 20 belts, press: press gets 7; wheel 10, 60 belts, press: 9; wheel 4,
        // 40 belts, mill: 3.
        int[][] examples = {{8, 20, 7}, {10, 60, 9}, {4, 40, 3}};
        for (int[] example : examples) {
            Map<String, RotationNetwork.Part> owner = new HashMap<>();
            owner.put("0,0,0", RotationNetwork.Part.source(RotationNetwork.AXIS_X));
            line(owner, 1, example[1], belt);
            owner.put((example[1] + 1) + ",0,0", machine);
            RotationNetwork.Result got = RotationNetwork.evaluate(grid(owner), 0, 0, 0, example[0], 0);
            equal(example[2], got.power(got.find(example[1] + 1, 0, 0)));
            equal(example[0], got.delivered());
        }

        // Long lines: belts have a budget of their own on top of the other parts' budget.
        Map<String, RotationNetwork.Part> longLine = new HashMap<>();
        longLine.put("0,0,0", RotationNetwork.Part.source(RotationNetwork.AXIS_X));
        for (int x = 1; x <= RotationNetwork.MAX_NODES; x++) longLine.put(x + ",0,1", belt);   // beside, along Z
        line(longLine, 2, 11, RotationNetwork.Part.shaft(RotationNetwork.AXIS_X));            // 10 shafts as well
        longLine.put("1,0,0", RotationNetwork.Part.GEARBOX);                                   // turns onto the belts
        result = RotationNetwork.evaluate(grid(longLine), 0, 0, 0, RotationNetwork.MAX_POWER, 0);
        equal(RotationNetwork.MAX_BELTS, result.belts());
        check(!result.truncated());
        equal(RotationNetwork.BeltLine.RUNNING, result.beltLine());
        for (int x = 1; x <= RotationNetwork.MAX_NODES; x++) equal(1, result.power(result.find(x, 0, 1)) > 0 ? 1 : 0);
        equal(RotationNetwork.BELT_DEMAND, result.delivered());   // the whole line costs 1, run at the fast level
        // One belt more than the budget: the walk stops there and the whole belt line stands still.
        longLine.put((RotationNetwork.MAX_BELTS + 1) + ",0,1", belt);
        result = RotationNetwork.evaluate(grid(longLine), 0, 0, 0, RotationNetwork.MAX_POWER, 0);
        check(result.truncated());
        equal(RotationNetwork.MAX_BELTS, result.belts());
        equal(RotationNetwork.BeltLine.TOO_LONG, result.beltLine());
        equal(0, result.delivered());
        equal(-1, result.find(RotationNetwork.MAX_BELTS + 1, 0, 1));
        check(result.count() <= RotationNetwork.MAX_CELLS);
        // Belts never use up the other parts' budget: 63 shafts and 64 belts are all reached.
        Map<String, RotationNetwork.Part> both = new HashMap<>();
        both.put("0,0,0", RotationNetwork.Part.source(RotationNetwork.AXIS_X));
        line(both, 1, RotationNetwork.MAX_NODES - 2, RotationNetwork.Part.shaft(RotationNetwork.AXIS_X));
        both.put((RotationNetwork.MAX_NODES - 1) + ",0,0", RotationNetwork.Part.GEARBOX);
        for (int z = 1; z <= RotationNetwork.MAX_BELTS; z++) both.put((RotationNetwork.MAX_NODES - 1) + ",0," + z, belt);
        result = RotationNetwork.evaluate(grid(both), 0, 0, 0, RotationNetwork.MAX_POWER, 0);
        check(!result.truncated());
        equal(RotationNetwork.MAX_NODES + RotationNetwork.MAX_BELTS, result.count());
        equal(RotationNetwork.BeltLine.RUNNING, result.beltLine());

        // A corner of belts (X then Z) still carries rotation; a belt above or below does not join.
        cells.put("4,0,1", belt);
        cells.put("4,0,2", belt);
        cells.put("4,1,0", belt);
        cells.put("4,-1,0", belt);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0);
        check(result.find(4, 0, 2) >= 0);
        equal(-1, result.find(4, 1, 0));
        equal(-1, result.find(4, -1, 0));
        equal(5, result.belts());

        // Never more delivered than supplied, for random mixes of belts and machines.
        Random random = new Random(99);
        for (int run = 0; run < 300; run++) {
            Map<String, RotationNetwork.Part> mix = new HashMap<>();
            mix.put("0,0,0", RotationNetwork.Part.source(RotationNetwork.AXIS_X));
            int length = 1 + random.nextInt(12);
            for (int x = 1; x <= length; x++) mix.put(x + ",0,0", random.nextInt(3) == 0 ? machine : belt);
            int supply = random.nextInt(20);
            result = RotationNetwork.evaluate(grid(mix), 0, 0, 0, supply, random.nextInt(5));
            check(result.delivered() <= supply);
            int belts = result.belts();
            int machines = result.machines();
            equal(result.consumers() - belts, machines);
            int expected = RotationNetwork.beltPower(supply, belts, machines);
            for (int node = 0; node < result.count(); node++) {
                if (result.kind(node) == RotationNetwork.Kind.BELT) equal(expected, result.power(node));
            }
            if (machines > 0) equal(supply, result.delivered());
            equal(belts > 0 && expected == 0 ? RotationNetwork.BeltLine.TOO_SLOW : RotationNetwork.BeltLine.RUNNING,
                    result.beltLine());
        }
    }

    /** Recipes of chute and belt follow their switches; the belt needs a shaft, the chute none. */
    /**
     * Sloped belts in the rotation network: a slope joins what lies at its low end (same level) and at its
     * high end (one up), slopes climbing the same way chain, nothing joins sideways or diagonally otherwise,
     * and the joining rule is symmetric. A valley-to-platform line runs as one with the same power rule.
     */
    private static void beltSlopes() throws IOException {
        RotationNetwork.Part flat = RotationNetwork.Part.BELT;
        RotationNetwork.Part east = RotationNetwork.Part.slope(1, 0);     // climbs towards +x
        RotationNetwork.Part west = RotationNetwork.Part.slope(-1, 0);
        RotationNetwork.Part north = RotationNetwork.Part.slope(0, -1);
        equal(RotationNetwork.Kind.SLOPE_POS, east.kind());
        equal(RotationNetwork.Kind.SLOPE_NEG, west.kind());
        equal(RotationNetwork.AXIS_Z, north.axis());
        check(east.belt() && flat.belt() && !RotationNetwork.Part.GEARBOX.belt());
        throwsIae(() -> RotationNetwork.Part.slope(1, 1));
        throwsIae(() -> RotationNetwork.Part.slope(0, 0));
        throwsIae(() -> new RotationNetwork.Part(RotationNetwork.Kind.SLOPE_POS, RotationNetwork.AXIS_Y));
        // Flat to slope: the low end (flat one step behind the climb, same level) and the high end (one step
        // ahead, one up) join; everything else does not.
        check(RotationNetwork.beltsJoin(flat, east, 1, 0, 0));         // flat at x-1 feeds the low end
        check(RotationNetwork.beltsJoin(east, flat, 1, 1, 0));         // flat at the high end
        check(!RotationNetwork.beltsJoin(east, flat, 1, 0, 0));        // under the high end: no
        check(!RotationNetwork.beltsJoin(east, flat, 0, 0, 1));        // beside: no
        check(!RotationNetwork.beltsJoin(east, flat, -1, 1, 0));
        check(!RotationNetwork.beltsJoin(flat, flat, 1, 1, 0));        // flat belts on different levels: no
        check(RotationNetwork.beltsJoin(east, east, 1, 1, 0));         // a climbing chain
        check(RotationNetwork.beltsJoin(east, east, -1, -1, 0));
        check(!RotationNetwork.beltsJoin(east, east, 1, 0, 0));
        check(!RotationNetwork.beltsJoin(east, west, 1, 1, 0));
        check(!RotationNetwork.beltsJoin(east, flat, 2, 1, 0));
        RotationNetwork.Part[] all = {flat, east, west, north, RotationNetwork.Part.slope(0, 1)};
        for (RotationNetwork.Part a : all) {
            for (RotationNetwork.Part b : all) {
                for (int[] step : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    for (int dy = -1; dy <= 1; dy++) {
                        equal(RotationNetwork.beltsJoin(a, b, step[0], dy, step[1]),
                                RotationNetwork.beltsJoin(b, a, -step[0], -dy, -step[1]));
                    }
                }
            }
        }

        // Valley to platform: source, shaft, gearbox, 2 flat belts, 3 slopes climbing east, 2 flat belts on top,
        // then a mill at the top; one more slope standing beside the line does not join.
        Map<String, RotationNetwork.Part> cells = new HashMap<>();
        cells.put("0,0,0", RotationNetwork.Part.source(RotationNetwork.AXIS_X));
        cells.put("1,0,0", RotationNetwork.Part.shaft(RotationNetwork.AXIS_X));
        cells.put("2,0,0", flat);
        cells.put("3,0,0", flat);
        cells.put("4,0,0", east);
        cells.put("5,1,0", east);
        cells.put("6,2,0", east);
        cells.put("7,3,0", flat);
        cells.put("8,3,0", flat);
        cells.put("9,3,0", RotationNetwork.Part.consumer(RotationNetwork.ANY_AXIS));
        cells.put("5,1,1", east);                                       // beside the ramp
        RotationNetwork.Result result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0);
        equal(7, result.belts());
        equal(1, result.machines());
        equal(-1, result.find(5, 1, 1));
        for (String cell : new String[]{"2,0,0", "4,0,0", "5,1,0", "6,2,0", "8,3,0"}) {
            String[] c = cell.split(",");
            equal(1, result.power(result.find(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]))));
        }
        equal(9, result.power(result.find(9, 3, 0)));
        equal(RotationNetwork.BeltLine.RUNNING, result.beltLine());
        // The same line from the top: identical belt set (rotation passes down the ramp too).
        cells.remove("0,0,0");
        cells.remove("1,0,0");
        cells.put("8,3,1", RotationNetwork.Part.GEARBOX);
        cells.put("8,3,2", RotationNetwork.Part.source(RotationNetwork.AXIS_Z));
        result = RotationNetwork.evaluate(grid(cells), 8, 3, 2, 10, 0);
        equal(7, result.belts());
        // Too little for the ramp (one unit per belt, the old rule: 7 needed, 5 given): the whole line stands
        // still, slopes included.
        RotationNetwork.setBeltsPerPower(1);
        result = RotationNetwork.evaluate(grid(cells), 8, 3, 2, 5, 0);
        RotationNetwork.setBeltsPerPower(RotationNetwork.DEFAULT_BELTS_PER_POWER);
        equal(RotationNetwork.BeltLine.TOO_SLOW, result.beltLine());
        equal(0, result.power(result.find(5, 1, 0)));
        // A gap in the ramp splits the line.
        cells.remove("5,1,0");
        result = RotationNetwork.evaluate(grid(cells), 8, 3, 2, 10, 0);
        equal(3, result.belts());                                       // 6,2,0 and the two flat ones on top

        // Blockstate: twelve variants; slopes use the tilted model, a descending belt is the climbing model
        // turned round.
        Map<String, Object> variants = object(object(json(ASSETS + "blockstates/belt.json")).get("variants"));
        equal(20, variants.size());
        equal(IndustryIds.id("block/belt_slope"), object(variants.get("facing=north,slope=up")).get("model"));
        equal(180.0, object(variants.get("facing=north,slope=down")).get("y"));
        equal(IndustryIds.id("block/belt"), object(variants.get("facing=east,slope=flat")).get("model"));
        Map<String, Object> slopeModel = object(json(ASSETS + "models/block/belt_slope.json"));
        check(object(slopeModel.get("textures")).containsKey("particle"));
    }

    /** Length of an Ogg Vorbis file in seconds: the last page's granule position over the sample rate. */
    private static double oggSeconds(byte[] data) {
        int last = -1;
        for (int i = 0; i + 4 <= data.length; i++) {
            if (data[i] == 'O' && data[i + 1] == 'g' && data[i + 2] == 'g' && data[i + 3] == 'S') last = i;
        }
        check(last >= 0);
        long granule = 0;
        for (int b = 7; b >= 0; b--) granule = (granule << 8) | (data[last + 6 + b] & 0xFF);
        // The sample rate sits in the identification header: "\u0001vorbis", version (4 bytes), channels (1).
        int id = -1;
        for (int i = 0; i + 7 <= data.length && id < 0; i++) {
            if (data[i] == 1 && data[i + 1] == 'v' && data[i + 2] == 'o' && data[i + 3] == 'r') id = i;
        }
        check(id >= 0);
        int at = id + 12;
        long rate = (data[at] & 0xFF) | (data[at + 1] & 0xFF) << 8 | (data[at + 2] & 0xFF) << 16 | (long) (data[at + 3] & 0xFF) << 24;
        check(rate > 0);
        return granule / (double) rate;
    }

    /** A map of belts and item takers for the shaping logic; keys "x,y,z". */
    private static final class ShapeGrid implements BeltShape.Grid {
        final Map<String, BeltShape.Belt> belts = new HashMap<>();
        final Set<String> takers = new HashSet<>();

        static String key(int x, int y, int z) { return x + "," + y + "," + z; }

        @Override public BeltShape.Belt belt(int x, int y, int z) { return belts.get(key(x, y, z)); }
        @Override public boolean takes(int x, int y, int z) { return takers.contains(key(x, y, z)); }
        @Override public void shape(int x, int y, int z, BeltShape.Shape shape) {
            BeltShape.Belt old = belts.get(key(x, y, z));
            belts.put(key(x, y, z), new BeltShape.Belt(old.fx(), old.fz(), shape));
        }

        /** A player places an east-facing belt (not sneaking): its own shape, then its neighbours. */
        void place(int x, int y, int z) {
            BeltShape.Shape shape = BeltShape.placed(this, x, y, z, 1, 0);
            belts.put(key(x, y, z), new BeltShape.Belt(1, 0, shape));
            BeltShape.afterPlaced(this, x, y, z, 1, 0);
        }

        void remove(int x, int y, int z) {
            belts.remove(key(x, y, z));
            BeltShape.afterRemoved(this, x, y, z, 1, 0);
        }

        BeltShape.Shape at(int x, int y, int z) { return belts.get(key(x, y, z)).shape(); }
    }

    /**
     * Slope shaping only where a line really ends: ramps built bottom-up and top-down, two lines stacked one
     * block apart in every building order and offset (never shaped), flattening when a slope loses its reason,
     * and front targets that follow the rotation joins.
     */
    private static void beltShaping() {
        BeltShape.Shape flat = BeltShape.Shape.FLAT, up = BeltShape.Shape.UP, down = BeltShape.Shape.DOWN;
        // Ramp bottom-up: each next belt one up and ahead.
        ShapeGrid g = new ShapeGrid();
        g.place(0, 0, 0);
        g.place(1, 1, 0);
        equal(up, g.at(0, 0, 0));
        equal(flat, g.at(1, 1, 0));
        g.place(2, 2, 0);
        g.place(3, 2, 0);
        equal(up, g.at(0, 0, 0));
        equal(up, g.at(1, 1, 0));
        equal(flat, g.at(2, 2, 0));
        equal(flat, g.at(3, 2, 0));
        // ...and its items go exactly up the ramp.
        check(java.util.Arrays.equals(new int[]{1, 1, 0}, BeltShape.frontTarget(g, 0, 0, 0, g.belt(0, 0, 0))));
        check(java.util.Arrays.equals(new int[]{2, 2, 0}, BeltShape.frontTarget(g, 1, 1, 0, g.belt(1, 1, 0))));
        check(java.util.Arrays.equals(new int[]{3, 2, 0}, BeltShape.frontTarget(g, 2, 2, 0, g.belt(2, 2, 0))));
        // Removing the upper slope: the lower one lost its high end and goes flat; the top run stays.
        g.remove(1, 1, 0);
        equal(flat, g.at(0, 0, 0));
        equal(flat, g.at(2, 2, 0));
        // Ramp top-down: the top run first, then each belt one down and behind.
        g = new ShapeGrid();
        g.place(2, 2, 0);
        g.place(3, 2, 0);
        g.place(1, 1, 0);
        g.place(0, 0, 0);
        equal(up, g.at(1, 1, 0));
        equal(up, g.at(0, 0, 0));
        equal(flat, g.at(2, 2, 0));
        // Descent: top run, then belts one down and ahead; the bottom run continues flat.
        g = new ShapeGrid();
        g.place(0, 2, 0);
        g.place(1, 1, 0);
        g.place(2, 0, 0);
        g.place(3, 0, 0);
        equal(flat, g.at(0, 2, 0));
        equal(down, g.at(1, 1, 0));
        equal(down, g.at(2, 0, 0));
        equal(flat, g.at(3, 0, 0));
        check(java.util.Arrays.equals(new int[]{1, 1, 0}, BeltShape.frontTarget(g, 0, 2, 0, g.belt(0, 2, 0))));
        check(java.util.Arrays.equals(new int[]{2, 0, 0}, BeltShape.frontTarget(g, 1, 1, 0, g.belt(1, 1, 0))));
        check(java.util.Arrays.equals(new int[]{3, 0, 0}, BeltShape.frontTarget(g, 2, 0, 0, g.belt(2, 0, 0))));

        // Two east lines one block apart: whichever is built first, in either direction, with the upper line
        // shifted -1, 0 or +1 along the lower one: every belt stays flat.
        for (int offset = -1; offset <= 1; offset++) {
            for (int order = 0; order < 8; order++) {
                boolean upperFirst = (order & 1) != 0, lowerBackwards = (order & 2) != 0, upperBackwards = (order & 4) != 0;
                g = new ShapeGrid();
                for (int line = 0; line < 2; line++) {
                    boolean upper = (line == 0) == upperFirst;
                    boolean backwards = upper ? upperBackwards : lowerBackwards;
                    for (int i = 0; i < 5; i++) {
                        int x = backwards ? 4 - i : i;
                        if (upper) g.place(x + offset, 1, 0);
                        else g.place(x, 0, 0);
                    }
                }
                for (BeltShape.Belt belt : g.belts.values()) equal(flat, belt.shape());
                // Items stay on their own line: the upper end does not drop onto the lower line.
                check(BeltShape.frontTarget(g, 4 + offset, 1, 0, g.belt(4 + offset, 1, 0)) == null
                        || BeltShape.frontTarget(g, 4 + offset, 1, 0, g.belt(4 + offset, 1, 0))[1] == 1);
                check(java.util.Arrays.equals(new int[]{1, 0, 0}, BeltShape.frontTarget(g, 0, 0, 0, g.belt(0, 0, 0))));
            }
        }
        // Something to hand to in front on the level (a chest): no climb.
        g = new ShapeGrid();
        g.takers.add(ShapeGrid.key(1, 0, 0));
        g.place(1, 1, 0);
        g.place(0, 0, 0);
        equal(flat, g.at(0, 0, 0));
        // A belt placed in front of a climbing slope on its level flattens it (one pass only).
        g = new ShapeGrid();
        g.place(1, 1, 0);
        g.place(0, 0, 0);
        equal(up, g.at(0, 0, 0));
        g.place(1, 0, 0);
        equal(flat, g.at(0, 0, 0));

        // Front targets agree with the rotation joins: a slope going straight into an opposite slope, or a flat
        // belt into the high end of a descending one on its level, hands nothing on.
        g = new ShapeGrid();
        g.belts.put("0,0,0", new BeltShape.Belt(1, 0, up));
        g.belts.put("1,0,0", new BeltShape.Belt(1, 0, down));
        check(BeltShape.frontTarget(g, 0, 0, 0, g.belt(0, 0, 0)) == null);
        g = new ShapeGrid();
        g.belts.put("0,0,0", new BeltShape.Belt(1, 0, flat));
        g.belts.put("1,0,0", new BeltShape.Belt(1, 0, down));
        check(BeltShape.frontTarget(g, 0, 0, 0, g.belt(0, 0, 0)) == null);
        g = new ShapeGrid();
        g.belts.put("0,0,0", new BeltShape.Belt(1, 0, flat));
        g.belts.put("1,0,0", new BeltShape.Belt(0, 1, flat));                 // a corner onto a south belt
        check(java.util.Arrays.equals(new int[]{1, 0, 0}, BeltShape.frontTarget(g, 0, 0, 0, g.belt(0, 0, 0))));
        // Exhaustive: whenever a belt target is chosen, rotation joins the two belts.
        BeltShape.Shape[] shapes = BeltShape.Shape.values();
        int[][] facings = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (BeltShape.Shape mine : shapes) {
            for (int[] f : facings) {
                for (BeltShape.Shape theirs : shapes) {
                    for (int dy = -1; dy <= 1; dy++) {
                        g = new ShapeGrid();
                        BeltShape.Belt self = new BeltShape.Belt(1, 0, mine);
                        g.belts.put("0,0,0", self);
                        BeltShape.Belt other = new BeltShape.Belt(f[0], f[1], theirs);
                        g.belts.put(ShapeGrid.key(1, dy, 0), other);
                        int[] target = BeltShape.frontTarget(g, 0, 0, 0, self);
                        if (target != null) {
                            equal(1, target[0]);
                            check(RotationNetwork.beltsJoin(BeltShape.part(mine, 1, 0), BeltShape.part(theirs, f[0], f[1]),
                                    1, target[1], 0));
                        }
                    }
                }
            }
        }
    }

    private static void transportFiles() throws IOException {
        Map<String, Object> chute = object(json(DATA + "recipe/chute.json"));
        featureCondition(chute, IndustryIds.FEATURE_CHUTE);
        equal(IndustryIds.id(IndustryIds.CHUTE), object(chute.get("result")).get("id"));
        check(!chute.toString().contains(IndustryIds.id(IndustryIds.SHAFT)));
        Map<String, Object> belt = object(json(DATA + "recipe/belt.json"));
        featureCondition(belt, IndustryIds.FEATURE_BELT);
        equal(IndustryIds.id(IndustryIds.BELT), object(belt.get("result")).get("id"));
        equal(IndustryIds.id(IndustryIds.SHAFT), object(object(belt.get("key")).get("H")).get("item"));
    }

    // ---------------------------------------------------------------- logic

    private static final String GRAVEL = "minecraft:gravel";
    private static final String SAND = "minecraft:sand";
    private static final String FLINT = "minecraft:flint";
    /** Like the shipped gravel recipe: sand always, flint in a quarter of the completions. */
    private static final MillRecipes EXTRA_RECIPES = new MillRecipes(List.of(
            new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 2, 40),
            new MillRecipes.Recipe(GRAVEL, SAND, 1, 5, FLINT, 1, 250),
            new MillRecipes.Recipe("minecraft:stone", SAND, 1, 5, FLINT, 2, MillRecipes.ALWAYS)));

    /** Mills saved before the by-product slot existed (schema 1) keep everything they held. */
    private static void schemaMigration() {
        equal(3, MillState.SCHEMA_VERSION);
        Map<String, Object> old = new LinkedHashMap<>();
        old.put("schema", 1);
        old.put("inputId", RAW_IRON);
        old.put("inputCount", 17);
        old.put("outputId", CONCENTRATE);
        old.put("outputCount", 12);
        old.put("rotation", 33);
        old.put("progress", 21);
        MillState mill = MillState.load(old, RECIPES, ANY);
        equal(RAW_IRON, mill.inputId());
        equal(17, mill.inputCount());
        equal(CONCENTRATE, mill.outputId());
        equal(12, mill.outputCount());
        equal(33, mill.rotation());
        equal(21, mill.progress());
        equal("", mill.extraId());
        equal(0, mill.extraCount());
        equal(0, mill.seed());
        equal(0, mill.rolls());
        // Saved again it is the current schema (3: with the vessel slot) and loads to the same state.
        Map<String, Object> saved = mill.save();
        equal(3, saved.get("schema"));
        equal("", mill.vesselId());
        equal(0, mill.vesselCount());
        check(saved.keySet().containsAll(old.keySet()));
        MillState again = MillState.load(saved, RECIPES, ANY);
        equal(saved, again.save());
        // NBT numbers arrive as doubles; the result is the same.
        Map<String, Object> doubles = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : old.entrySet()) {
            doubles.put(entry.getKey(), entry.getValue() instanceof Integer i ? (Object) i.doubleValue() : entry.getValue());
        }
        equal(saved, MillState.load(doubles, RECIPES, ANY).save());

        // Loading before the recipes are known keeps a bounded progress; settle() applies the real bound.
        MillState early = MillState.load(old, null, ANY);
        equal(17, early.inputCount());
        equal(21, early.progress());
        early.settle(RECIPES);
        equal(21, early.progress());
        old.put("progress", 5_000_000);
        early = MillState.load(old, null, ANY);
        check(early.progress() < MillState.MAX_WORK);
        early.settle(RECIPES);
        equal(RECIPES.find(RAW_IRON).orElseThrow().workRequired() - 1, early.progress());
        early.settle(new MillRecipes(List.of()));          // recipe removed by a datapack: items stay, progress goes
        equal(0, early.progress());
        equal(17, early.inputCount());

        // Schema 2 fields are sanitized like the others.
        Map<String, Object> junk = new LinkedHashMap<>(saved);
        junk.put("extraId", "Not An Id");
        junk.put("extraCount", 9);
        junk.put("seed", Double.NaN);
        junk.put("rolls", -7);
        MillState cleaned = MillState.load(junk, RECIPES, ANY);
        equal(0, cleaned.extraCount());
        equal("", cleaned.extraId());
        equal(0, cleaned.seed());
        check(cleaned.rolls() >= 0);
        junk.put("extraId", FLINT);
        junk.put("extraCount", 1_000);
        equal(MillState.MAX_STACK, MillState.load(junk, RECIPES, ANY).extraCount());
        junk.put("extraCount", -4);
        equal(0, MillState.load(junk, RECIPES, ANY).extraCount());
        equal(0, MillState.load(junk, RECIPES, id -> !id.equals(FLINT)).extraCount());
    }

    private static void byProducts() {
        // The recipe record normalises "no by-product" and rejects nonsense.
        MillRecipes.Recipe plain = new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 2, 40, "minecraft:flint", 0, 500);
        check(!plain.hasExtra());
        equal("", plain.extra());
        equal(new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 2, 40), plain);
        for (int[] bad : new int[][]{{1, 1001}, {65, 500}}) {
            try {
                new MillRecipes.Recipe(GRAVEL, SAND, 1, 5, FLINT, bad[0], bad[1]);
                throw new AssertionError("invalid by-product accepted");
            } catch (IllegalArgumentException expected) {
                checks++;
            }
        }
        // Rolls are a pure function, in range and roughly uniform.
        int below = 0;
        for (int index = 0; index < 20_000; index++) {
            int roll = MillState.roll(1234, index);
            check(roll >= 0 && roll < 1000);
            equal(roll, MillState.roll(1234, index));
            if (roll < 250) below++;
        }
        check(below > 4_600 && below < 5_400);
        check(MillState.roll(1, 0) != MillState.roll(2, 0) || MillState.roll(1, 1) != MillState.roll(2, 1));

        // Same seed, same history: identical by-products. Counts obey the conservation rule.
        int[] flints = new int[2];
        for (int run = 0; run < 2; run++) {
            MillState mill = new MillState();
            mill.setSeed(99);
            int milled = 0;
            int flint = 0;
            for (int batch = 0; batch < 20; batch++) {
                equal(64, mill.insert(GRAVEL, 64, EXTRA_RECIPES));
                int guard = 0;
                while (mill.inputCount() > 0 && guard++ < 10_000) {
                    mill.crank();
                    mill.tick(EXTRA_RECIPES);
                    if (mill.outputCount() >= 32) milled += mill.takeOutput().count();
                    if (mill.extraCount() >= 32) flint += mill.takeExtra(64).count();
                }
            }
            milled += mill.takeOutput().count();
            flint += mill.takeExtra(64).count();
            equal(20 * 64, milled);                  // one sand per gravel, exactly
            equal(20 * 64, mill.rolls());            // one roll per completion
            check(flint > 240 && flint < 400);       // about a quarter, never more than one each
            flints[run] = flint;
        }
        equal(flints[0], flints[1]);
        MillState other = new MillState();
        other.setSeed(100);
        other.insert(GRAVEL, 64, EXTRA_RECIPES);
        MillState same = new MillState();
        same.setSeed(99);
        same.insert(GRAVEL, 64, EXTRA_RECIPES);
        for (int i = 0; i < 2_000; i++) {
            other.crank(); other.tick(EXTRA_RECIPES);
            same.crank(); same.tick(EXTRA_RECIPES);
        }
        equal(64, other.outputCount());
        equal(64, same.outputCount());
        check(other.extraCount() <= 64 && same.extraCount() <= 64);

        // Work pauses while a possible by-product would not fit, and loses nothing.
        MillState blocked = new MillState();
        blocked.insert("minecraft:stone", 10, EXTRA_RECIPES);
        equal(63, blocked.giveBack(true, FLINT, 63));
        check(!blocked.canWork(EXTRA_RECIPES));            // 63 + 2 > 64
        for (int i = 0; i < 100; i++) { blocked.crank(); blocked.tick(EXTRA_RECIPES); }
        equal(10, blocked.inputCount());
        equal(0, blocked.outputCount());
        equal(stack(FLINT, 1), blocked.takeExtra(1));
        check(blocked.canWork(EXTRA_RECIPES));
        for (int i = 0; i < 5; i++) { blocked.crank(); blocked.tick(EXTRA_RECIPES); }
        equal(9, blocked.inputCount());
        equal(1, blocked.outputCount());
        equal(64, blocked.extraCount());
        check(!blocked.canWork(EXTRA_RECIPES));
        // A foreign item in the by-product slot blocks recipes with by-products only.
        MillState foreign = new MillState();
        foreign.giveBack(true, BONE, 1);
        foreign.insert("minecraft:stone", 1, EXTRA_RECIPES);
        check(!foreign.canWork(EXTRA_RECIPES));
        equal(stack("minecraft:stone", 1), foreign.takeInput());
        foreign.insert(RAW_IRON, 1, EXTRA_RECIPES);
        check(foreign.canWork(EXTRA_RECIPES));

        // Slot view of the by-product slot: visible, take-only, refuses insertion.
        MillState mill = new MillState();
        mill.giveBack(true, FLINT, 5);
        equal(stack(FLINT, 5), MillSlots.view(mill, MillSlots.EXTRA));
        equal(0, MillSlots.capacity(mill, MillSlots.EXTRA, FLINT, true, EXTRA_RECIPES));
        MillSlots.Result refused = MillSlots.replace(mill, MillSlots.EXTRA, stack(FLINT, 5), stack(FLINT, 9), true, EXTRA_RECIPES);
        equal(stack(FLINT, 4), refused.rejected());
        equal(5, mill.extraCount());
        equal(stack(FLINT, 2), MillSlots.remove(mill, MillSlots.EXTRA, 2));
        equal(3, mill.extraCount());
        check(MillSlots.replace(mill, MillSlots.EXTRA, stack(FLINT, 3), MillState.Stack.EMPTY, true, EXTRA_RECIPES).clean());
        equal(0, mill.extraCount());
        equal("", mill.extraId());
    }

    private static void giveBackAndFaces() {
        MillState mill = new MillState();
        // Only take-only slots take things back, only onto the same item and up to the limit.
        equal(0, MillSlots.giveBack(mill, MillSlots.INPUT, RAW_IRON, 3));
        equal(0, MillSlots.giveBack(mill, 7, RAW_IRON, 3));
        equal(0, MillSlots.giveBack(mill, MillSlots.OUTPUT, "Bad Id", 3));
        equal(0, MillSlots.giveBack(mill, MillSlots.OUTPUT, CONCENTRATE, 0));
        equal(0, MillSlots.giveBack(mill, MillSlots.OUTPUT, CONCENTRATE, -2));
        equal(3, MillSlots.giveBack(mill, MillSlots.OUTPUT, CONCENTRATE, 3));
        equal(stack(CONCENTRATE, 3), MillSlots.view(mill, MillSlots.OUTPUT));
        equal(0, MillSlots.giveBack(mill, MillSlots.OUTPUT, BONE_MEAL, 1));
        equal(61, MillSlots.giveBack(mill, MillSlots.OUTPUT, CONCENTRATE, 100));
        equal(64, mill.outputCount());
        equal(0, mill.extraCount());
        equal(2, MillSlots.giveBack(mill, MillSlots.EXTRA, FLINT, 2));
        equal(64, mill.outputCount());

        // Faces: the bottom only extracts (output and by-product), every other face only inserts (input, vessel).
        for (int slot = -1; slot <= MillSlots.SIZE; slot++) {
            equal(slot == MillSlots.INPUT || slot == MillSlots.VESSEL, MillSlots.canInsert(slot, false));
            check(!MillSlots.canInsert(slot, true));
            equal(slot == MillSlots.OUTPUT || slot == MillSlots.EXTRA, MillSlots.canExtract(slot, true));
            check(!MillSlots.canExtract(slot, false));
        }
    }

    private static void shaftSpeed() {
        equal(1, MillState.speedFor(0));
        equal(1, MillState.speedFor(RotationIntake.POWER_PER_ROTATION));
        equal(2, MillState.speedFor(2 * RotationIntake.POWER_PER_ROTATION));
        equal(2, MillState.speedFor(3 * RotationIntake.POWER_PER_ROTATION - 1));
        equal(MillState.MAX_SPEED, MillState.speedFor(1_000_000));
        equal(1, MillState.speedFor(-5));

        // advance(1) is tick(); more power grinds proportionally faster, up to the cap, with the same items.
        MillRecipes.Recipe recipe = RECIPES.find(RAW_IRON).orElseThrow();
        int[] ticksAt = new int[7];
        for (int unitsPerTick = 1; unitsPerTick <= 6; unitsPerTick++) {
            int power = unitsPerTick * RotationIntake.POWER_PER_ROTATION;
            MillState mill = new MillState();
            mill.insert(RAW_IRON, 16, RECIPES);
            RotationIntake intake = new RotationIntake();
            int ticks = 0;
            while (mill.inputCount() > 0 && ticks < 10_000) {
                if (ticks % 20 == 0) intake.offer(1L, power, ticks, 30);
                mill.addRotation(intake.draw(ticks));
                mill.advance(RECIPES, MillState.speedFor(intake.lastRate()));
                check(mill.rotation() >= 0 && mill.rotation() <= MillState.MAX_ROTATION);
                ticks++;
            }
            equal(16 * recipe.outputCount(), mill.outputCount());
            ticksAt[unitsPerTick] = ticks;
        }
        equal(16 * recipe.workRequired(), ticksAt[1]);
        equal(ticksAt[1] / 2, ticksAt[2]);
        equal(ticksAt[1] / 4, ticksAt[4]);
        equal(ticksAt[4], ticksAt[6]);                     // capped
        // Extra steps never burn rotation while idle: an empty mill decays exactly like before.
        MillState idle = new MillState();
        idle.addRotation(40);
        idle.advance(RECIPES, MillState.MAX_SPEED);
        equal(40 - MillState.IDLE_DECAY, idle.rotation());
        // A single step stays a plain tick.
        MillState a = new MillState();
        MillState b = new MillState();
        a.insert(RAW_IRON, 3, RECIPES);
        b.insert(RAW_IRON, 3, RECIPES);
        for (int i = 0; i < 300; i++) {
            if (i % 15 == 0) { a.crank(); b.crank(); }
            equal(a.tick(RECIPES), b.advance(RECIPES, 1));
            equal(a.save(), b.save());
        }
    }

    /**
     * Hoppers and pipes working on a running mill: random inserts into the input, random takes from the
     * output and by-product slots, failed takes that are put back, all interleaved with work steps at random
     * speed. The ledger must balance at every step.
     */
    private static void automationConservation() {
        Random random = new Random(2024);
        for (int round = 0; round < 40; round++) {
            MillState mill = new MillState();
            mill.setSeed(random.nextInt());
            long fed = 0;          // gravel handed to the mill and accepted
            long sandOut = 0;      // sand taken out for good
            long flintOut = 0;
            for (int step = 0; step < 4_000; step++) {
                int action = random.nextInt(10);
                if (action < 3) {
                    // Hopper above: one item at a time through the slot view.
                    MillState.Stack seen = MillSlots.view(mill, MillSlots.INPUT);
                    if (MillSlots.capacity(mill, MillSlots.INPUT, GRAVEL, true, EXTRA_RECIPES) > 0) {
                        MillState.Stack wanted = stack(GRAVEL, seen.count() + 1);
                        MillSlots.Result result = MillSlots.replace(mill, MillSlots.INPUT, seen, wanted, true, EXTRA_RECIPES);
                        check(result.clean());
                        fed++;
                    }
                } else if (action < 6) {
                    // Hopper below: takes one item from a take-only slot; sometimes its target is full and
                    // the item comes back.
                    int slot = random.nextBoolean() ? MillSlots.OUTPUT : MillSlots.EXTRA;
                    MillState.Stack taken = MillSlots.remove(mill, slot, 1);
                    if (!taken.isEmpty()) {
                        if (random.nextInt(4) == 0) {
                            equal(1, MillSlots.giveBack(mill, slot, taken.id(), 1));
                        } else if (slot == MillSlots.OUTPUT) {
                            equal(SAND, taken.id());
                            sandOut++;
                        } else {
                            equal(FLINT, taken.id());
                            flintOut++;
                        }
                    }
                } else {
                    if (random.nextInt(3) == 0) mill.addRotation(random.nextInt(6));
                    mill.advance(EXTRA_RECIPES, 1 + random.nextInt(MillState.MAX_SPEED));
                }
                // Ledger: every accepted gravel is still input or became exactly one sand; flint only from rolls.
                equal(fed, mill.inputCount() + sandOut + mill.outputCount());
                check(flintOut + mill.extraCount() <= mill.rolls());
                equal((long) mill.rolls(), sandOut + mill.outputCount());
                check(mill.inputCount() >= 0 && mill.inputCount() <= MillState.MAX_STACK);
                check(mill.outputCount() >= 0 && mill.outputCount() <= MillState.MAX_STACK);
                check(mill.extraCount() >= 0 && mill.extraCount() <= MillState.MAX_STACK);
                check(mill.rotation() >= 0 && mill.rotation() <= MillState.MAX_ROTATION);
            }
            // Saving and loading in the middle of it changes nothing.
            equal(mill.save(), MillState.load(mill.save(), EXTRA_RECIPES, ANY).save());
        }
    }

    /** The shipped milling recipes: valid schema, sane numbers, no input claimed twice, own items exist. */
    private static void millingRecipeFiles() throws IOException {
        String[] names = {"raw_iron", "raw_copper", "raw_gold", "wheat", "bone", "bone_block", "cobblestone", "gravel",
                "sandstone", "red_sandstone", "sugar_cane", "blaze_rod", "glowstone", "quartz_block", "clay", "snow_block",
                "bricks", "amethyst_block", "prismarine", "wool", "beetroot",
                "dye/dandelion", "dye/poppy", "dye/blue_orchid", "dye/allium", "dye/azure_bluet", "dye/red_tulip",
                "dye/orange_tulip", "dye/white_tulip", "dye/pink_tulip", "dye/oxeye_daisy", "dye/cornflower",
                "dye/lily_of_the_valley", "dye/wither_rose", "dye/torchflower", "dye/sunflower", "dye/lilac",
                "dye/rose_bush", "dye/peony", "dye/pitcher_plant", "optional/terra_fallen_maple_leaves"};
        Set<String> inputs = new java.util.HashSet<>();
        int withExtra = 0;
        int conditional = 0;
        for (String name : names) {
            Map<String, Object> recipe = object(json(DATA + "recipe/milling/" + name + ".json"));
            equal(IndustryIds.id(IndustryIds.MILLING), recipe.get("type"));
            Map<String, Object> ingredient = object(recipe.get("ingredient"));
            check(ingredient.containsKey("item") ^ ingredient.containsKey("tag"));
            String input = (String) (ingredient.containsKey("item") ? ingredient.get("item") : "#" + ingredient.get("tag"));
            check(inputs.add(input));
            Map<String, Object> result = object(recipe.get("result"));
            String output = (String) result.get("id");
            check(MillState.isValidId(output));
            int count = ((Number) result.get("count")).intValue();
            int work = ((Number) recipe.get("work")).intValue();
            String extra = "";
            int permille = 0;
            if (recipe.containsKey("secondary")) {
                extra = (String) object(recipe.get("secondary")).get("id");
                double chance = ((Number) recipe.get("secondary_chance")).doubleValue();
                check(chance > 0 && chance <= 1);
                permille = (int) Math.round(chance * 1000);
                withExtra++;
            }
            // The pure table accepts exactly these numbers.
            new MillRecipes.Recipe(input.startsWith("#") ? "minecraft:placeholder" : input, output, count, work,
                    extra, extra.isEmpty() ? 0 : 1, permille);
            checks++;
            for (String id : new String[]{input, output, extra}) {
                if (id.startsWith(IndustryIds.MOD_ID + ":")) {
                    check(IndustryIds.ITEMS.contains(id.substring(IndustryIds.MOD_ID.length() + 1)));
                }
            }
            // Anything from another mod must be guarded, so the file is skipped when that mod is absent.
            boolean foreign = !input.replace("#", "").startsWith("minecraft:") && !input.startsWith(IndustryIds.MOD_ID + ":");
            if (recipe.containsKey("fabric:load_conditions")) {
                conditional++;
                Map<String, Object> condition = object(list(recipe.get("fabric:load_conditions")).get(0));
                equal("fabric:registry_contains", condition.get("condition"));
                check(list(condition.get("values")).contains(input));
            } else {
                check(!foreign);
            }
        }
        check(withExtra >= 1);
        equal(1, conditional);
        // Metals: every raw ore has a concentrate that smelts and blasts back to its ingot.
        for (String metal : new String[]{"iron", "copper", "gold"}) {
            Map<String, Object> mill = object(json(DATA + "recipe/milling/raw_" + metal + ".json"));
            equal(IndustryIds.id(metal + "_concentrate"), object(mill.get("result")).get("id"));
            equal(2.0, object(mill.get("result")).get("count"));
            for (String kind : new String[]{"smelting", "blasting"}) {
                Map<String, Object> recipe = object(json(DATA + "recipe/" + metal + "_ingot_from_" + kind + "_" + metal + "_concentrate.json"));
                equal("minecraft:" + kind, recipe.get("type"));
                equal(IndustryIds.id(metal + "_concentrate"), object(recipe.get("ingredient")).get("item"));
                equal("minecraft:" + metal + "_ingot", object(recipe.get("result")).get("id"));
            }
        }
        Map<String, Object> bread = object(json(DATA + "recipe/bread_from_flour.json"));
        equal("minecraft:crafting_shapeless", bread.get("type"));
        equal("minecraft:bread", object(bread.get("result")).get("id"));
        for (Object ingredient : list(bread.get("ingredients"))) equal(IndustryIds.id(IndustryIds.FLOUR), object(ingredient).get("item"));
        // The built-in fallback table agrees with the shipped files where they overlap.
        for (MillRecipes.Recipe recipe : RECIPES.all()) {
            Map<String, Object> file = object(json(DATA + "recipe/milling/" + recipe.input().substring("minecraft:".length()) + ".json"));
            equal(recipe.output(), object(file.get("result")).get("id"));
            equal((double) recipe.outputCount(), object(file.get("result")).get("count"));
            equal((double) recipe.workRequired(), file.get("work"));
        }
        for (String key : new String[]{"tooltip.%s.hand_mill.shaft", "tooltip.%s.hand_mill.sides", "gui.%s.hand_mill.power"}) {
            check(object(json(ASSETS + "lang/en_us.json")).containsKey(String.format(key, IndustryIds.MOD_ID)));
        }
    }

    /** Checks one optional recipe file: guarded by registry_contains for everything foreign it names. */
    private static Map<String, Object> guardedRecipe(String path, String type, String input, String output) throws IOException {
        Map<String, Object> recipe = object(json(path));
        equal(IndustryIds.id(type), recipe.get("type"));
        equal(input, object(recipe.get("ingredient")).get("item"));
        equal(output, object(recipe.get("result")).get("id"));
        Map<String, Object> condition = object(list(recipe.get("fabric:load_conditions")).get(0));
        equal("fabric:registry_contains", condition.get("condition"));
        equal("minecraft:item", condition.get("registry"));
        for (String id : new String[]{input, output}) {
            if (!id.startsWith("minecraft:") && !id.startsWith(IndustryIds.MOD_ID + ":")) {
                check(list(condition.get("values")).contains(id));
            }
        }
        return recipe;
    }

    /** Shared machine package: every processing machine has all texts, its screen texture and a rotor. */
    private static void machines() throws IOException {
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        equal(List.of(IndustryIds.HAND_MILL, IndustryIds.SAW_BENCH, IndustryIds.SCREW_PRESS), IndustryIds.MACHINES);
        String[] keys = {"container.%s.%s", "message.%s.%s.status", "message.%s.%s.input_blocked", "message.%s.%s.open_hint",
                "tooltip.%s.%s.crank", "tooltip.%s.%s.open", "tooltip.%s.%s.shaft", "tooltip.%s.%s.sides",
                "gui.%s.%s.progress", "gui.%s.%s.rotation", "gui.%s.%s.rotation_hint", "gui.%s.%s.crank",
                "gui.%s.%s.crank_hint", "gui.%s.%s.power"};
        for (String machine : IndustryIds.MACHINES) {
            check(IndustryIds.BLOCKS.contains(machine) && IndustryIds.ROTOR_BLOCKS.contains(machine));
            for (String key : keys) check(en.containsKey(String.format(key, IndustryIds.MOD_ID, machine)));
            equal(4, placeholders((String) en.get("message." + IndustryIds.MOD_ID + "." + machine + ".status")));
            equal(2, placeholders((String) en.get("gui." + IndustryIds.MOD_ID + "." + machine + ".rotation")));
            equal(2, placeholders((String) en.get("gui." + IndustryIds.MOD_ID + "." + machine + ".power")));
            equal(1, placeholders((String) en.get("gui." + IndustryIds.MOD_ID + "." + machine + ".progress")));
            png(ASSETS + "textures/gui/container/" + machine + ".png", 256, 256);
            equal(4, object(object(json(ASSETS + "blockstates/" + machine + ".json")).get("variants")).size());
        }
        // The saw's turning parts are the blade and its arbor; they stay inside the block and clear the table slot.
        for (Object raw : list(object(json(ASSETS + "models/block/saw_bench_rotor.json")).get("elements"))) {
            Map<String, Object> element = object(raw);
            check(((String) element.get("name")).startsWith("blade_"));
            double[] from = numbers(element.get("from"), 3);
            double[] to = numbers(element.get("to"), 3);
            double reach = Math.hypot(Math.max(Math.abs(from[1] - 7), Math.abs(to[1] - 7)),
                    Math.max(Math.abs(from[2] - 8), Math.abs(to[2] - 8)));
            check(reach <= 7.0);                       // above the floor (y 0) and inside the slot (z 1..15)
            check(from[0] >= 3 && to[0] <= 13);        // between the side rails
        }
        for (Object raw : list(object(json(ASSETS + "models/block/saw_bench.json")).get("elements"))) {
            check(!((String) object(raw).get("name")).startsWith("blade_"));
        }
    }

    private static void sawing() throws IOException {
        String dust = IndustryIds.id(IndustryIds.SAWDUST);
        List<MillRecipes.Recipe> table = new ArrayList<>();
        int files = 0;
        String[][] families = {
                {"oak", "log", "wood"}, {"spruce", "log", "wood"}, {"birch", "log", "wood"}, {"jungle", "log", "wood"},
                {"acacia", "log", "wood"}, {"dark_oak", "log", "wood"}, {"mangrove", "log", "wood"}, {"cherry", "log", "wood"},
                {"crimson", "stem", "hyphae"}, {"warped", "stem", "hyphae"}};
        for (String[] family : families) {
            for (String form : new String[]{family[0] + "_" + family[1], family[0] + "_" + family[2],
                    "stripped_" + family[0] + "_" + family[1], "stripped_" + family[0] + "_" + family[2]}) {
                Map<String, Object> recipe = object(json(DATA + "recipe/sawing/" + form + ".json"));
                equal(IndustryIds.id(IndustryIds.SAWING), recipe.get("type"));
                equal("minecraft:" + form, object(recipe.get("ingredient")).get("item"));
                equal("minecraft:" + family[0] + "_planks", object(recipe.get("result")).get("id"));
                equal(6.0, object(recipe.get("result")).get("count"));          // crafting gives 4
                equal(dust, object(recipe.get("secondary")).get("id"));
                check(!recipe.containsKey("fabric:load_conditions"));
                table.add(new MillRecipes.Recipe("minecraft:" + form, "minecraft:" + family[0] + "_planks", 6,
                        ((Number) recipe.get("work")).intValue(), dust, 1,
                        (int) Math.round(((Number) recipe.get("secondary_chance")).doubleValue() * 1000)));
                files++;
            }
        }
        for (String form : new String[]{"bamboo_block", "stripped_bamboo_block"}) {
            Map<String, Object> recipe = object(json(DATA + "recipe/sawing/" + form + ".json"));
            equal("minecraft:bamboo_planks", object(recipe.get("result")).get("id"));
            equal(3.0, object(recipe.get("result")).get("count"));              // crafting gives 2
            files++;
        }
        Map<String, Object> sticks = object(json(DATA + "recipe/sawing/planks.json"));
        equal("minecraft:planks", object(sticks.get("ingredient")).get("tag"));
        equal("minecraft:stick", object(sticks.get("result")).get("id"));
        equal(3.0, object(sticks.get("result")).get("count"));                  // crafting gives 2 per plank
        files++;
        for (String wood : new String[]{"maple", "redwood", "larch", "alder"}) {
            for (String form : new String[]{wood + "_log", wood + "_wood", "stripped_" + wood + "_log", "stripped_" + wood + "_wood"}) {
                Map<String, Object> recipe = guardedRecipe(DATA + "recipe/sawing/optional/terra_" + form + ".json",
                        IndustryIds.SAWING, "jonacraft_terra:" + form, "jonacraft_terra:" + wood + "_planks");
                equal(6.0, object(recipe.get("result")).get("count"));
                files++;
            }
        }
        equal(59, files);
        String[][] flowers = {{"gentian", "blue"}, {"edelweiss", "white"}, {"alpine_aster", "purple"}, {"mountain_heather", "pink"}};
        for (String[] flower : flowers) {
            Map<String, Object> recipe = guardedRecipe(DATA + "recipe/milling/optional/terra_" + flower[0] + ".json",
                    IndustryIds.MILLING, "jonacraft_terra:" + flower[0], "minecraft:" + flower[1] + "_dye");
            equal(object(object(json(DATA + "recipe/milling/dye/poppy.json")).get("result")).get("count"),
                    object(recipe.get("result")).get("count"));
        }
        // Sawdust has a use.
        Map<String, Object> paper = object(json(DATA + "recipe/paper_from_sawdust.json"));
        equal("minecraft:paper", object(paper.get("result")).get("id"));
        equal(4, list(paper.get("ingredients")).size());
        for (Object ingredient : list(paper.get("ingredients"))) equal(dust, object(ingredient).get("item"));

        // The shared state on the sawing table: a stack of logs gives exactly six planks each, sawdust only
        // from rolls, with a hopper taking planks out while the saw runs.
        MillRecipes recipes = new MillRecipes(table);
        MillState bench = new MillState();
        bench.setSeed(4711);
        equal(64, bench.insert("minecraft:oak_log", 64, recipes));
        equal(0, bench.insert("minecraft:birch_log", 1, recipes));
        int planks = 0;
        int sawdust = 0;
        int guard = 0;
        while (bench.inputCount() > 0 && guard++ < 100_000) {
            bench.addRotation(2);
            bench.advance(recipes, 2);
            planks += MillSlots.remove(bench, MillSlots.OUTPUT, 1).count();
            if (guard % 7 == 0) sawdust += MillSlots.remove(bench, MillSlots.EXTRA, 64).count();
            equal(64 * 6, bench.inputCount() * 6 + bench.outputCount() + planks);
        }
        planks += bench.takeOutput().count();
        sawdust += bench.takeExtra(64).count();
        equal(64 * 6, planks);
        equal(64, bench.rolls());
        check(sawdust > 16 && sawdust < 48);
        equal("minecraft:oak_planks", new MillRecipes(table).find("minecraft:stripped_oak_wood").orElseThrow().output());
    }

    /**
     * Items that stack to 16 or not at all: no slot may ever hold more than a legal stack, the machine pauses
     * instead, and nothing is lost on the way, also with a hopper taking items out and putting some back.
     */
    private static void stackLimits() {
        final String snowBlock = "minecraft:snow_block";
        final String snowball = "minecraft:snowball";
        final String pearl = "minecraft:ender_pearl";       // stands for any 16-stack input
        final String bucket = "minecraft:water_bucket";     // unstackable
        final String sword = "minecraft:iron_sword";        // unstackable by-product
        java.util.function.ToIntFunction<String> limits = id ->
                id.equals(snowball) || id.equals(pearl) ? 16 : id.equals(bucket) || id.equals(sword) ? 1 : 64;
        List<MillRecipes.Recipe> list = List.of(
                new MillRecipes.Recipe(snowBlock, snowball, 4, 3),
                new MillRecipes.Recipe(pearl, SAND, 1, 3),
                new MillRecipes.Recipe(GRAVEL, bucket, 1, 3, sword, 1, MillRecipes.ALWAYS),
                new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 2, 3));
        MillRecipes recipes = new MillRecipes(list, limits);
        equal(16, recipes.maxStack(snowball));
        equal(1, recipes.maxStack(bucket));
        equal(64, recipes.maxStack(SAND));
        // Lookups that answer nonsense are forced into 1..64.
        equal(1, MillState.stackLimit(id -> 0, SAND));
        equal(1, MillState.stackLimit(id -> -9, SAND));
        equal(64, MillState.stackLimit(id -> 1_000, SAND));
        equal(64, new MillRecipes(list).maxStack(bucket));           // the plain table knows no limits

        // A batch that could never be stored is refused when the table is built, with a reason.
        MillRecipes.Recipe tooMany = new MillRecipes.Recipe(GRAVEL, bucket, 2, 3);
        check(MillRecipes.oversized(tooMany, limits).contains(bucket));
        check(MillRecipes.oversized(new MillRecipes.Recipe(GRAVEL, SAND, 1, 3, sword, 2, 500), limits).contains(sword));
        check(MillRecipes.oversized(new MillRecipes.Recipe(snowBlock, snowball, 17, 3), limits) != null);
        check(MillRecipes.oversized(new MillRecipes.Recipe(snowBlock, snowball, 16, 3), limits) == null);
        for (MillRecipes.Recipe recipe : list) check(MillRecipes.oversized(recipe, limits) == null);
        try {
            new MillRecipes(List.of(tooMany), limits);
            throw new AssertionError("oversized batch accepted");
        } catch (IllegalArgumentException expected) {
            checks++;
        }

        // Input slot: a 16-stack item fills to 16, also through the slot view.
        MillState mill = new MillState();
        equal(16, MillSlots.capacity(mill, MillSlots.INPUT, pearl, true, recipes));
        equal(16, mill.insert(pearl, 40, recipes));
        equal(0, mill.insert(pearl, 1, recipes));
        equal(0, MillSlots.capacity(mill, MillSlots.INPUT, pearl, true, recipes));
        MillSlots.Result over = MillSlots.replace(mill, MillSlots.INPUT, stack(pearl, 16), stack(pearl, 20), true, recipes);
        equal(stack(pearl, 4), over.rejected());
        equal(16, mill.inputCount());

        // 16-stack output: four batches fill the slot, then the machine pauses with everything intact.
        mill = new MillState();
        equal(10, mill.insert(snowBlock, 10, recipes));
        for (int tick = 0; tick < 500; tick++) {
            mill.addRotation(4);
            mill.advance(recipes, MillState.MAX_SPEED);
            check(mill.outputCount() <= 16);
        }
        equal(16, mill.outputCount());
        equal(6, mill.inputCount());
        check(!mill.canWork(recipes));
        equal(0, mill.progress());
        // Taking fewer than a batch out is not enough; a whole batch of room is.
        equal(stack(snowball, 3), MillSlots.remove(mill, MillSlots.OUTPUT, 3));
        check(!mill.canWork(recipes));
        equal(stack(snowball, 1), MillSlots.remove(mill, MillSlots.OUTPUT, 1));
        check(mill.canWork(recipes));
        // A hopper below (one item per step, some put back): exactly 4 snowballs per block arrive.
        int out = 4;
        for (int tick = 0; tick < 2_000; tick++) {
            mill.addRotation(4);
            mill.advance(recipes, MillState.MAX_SPEED);
            MillState.Stack taken = MillSlots.remove(mill, MillSlots.OUTPUT, 1);
            if (!taken.isEmpty()) {
                if (tick % 5 == 0) equal(1, MillSlots.giveBack(mill, MillSlots.OUTPUT, snowball, 1, recipes.maxStack(snowball)));
                else out++;
            }
            check(mill.outputCount() <= 16);
            equal(10 * 4, mill.inputCount() * 4 + mill.outputCount() + out);
        }
        equal(40, out);
        equal(0, mill.inputCount());
        // Giving back respects the item's limit too.
        MillState full = new MillState();
        equal(16, MillSlots.giveBack(full, MillSlots.OUTPUT, snowball, 30, 16));
        equal(0, MillSlots.giveBack(full, MillSlots.OUTPUT, snowball, 1, 16));
        equal(16, full.outputCount());

        // Unstackable output and by-product: one at a time, pausing until both slots are emptied.
        mill = new MillState();
        mill.setSeed(5);
        equal(8, mill.insert(GRAVEL, 8, recipes));
        for (int tick = 0; tick < 200; tick++) {
            mill.addRotation(4);
            mill.advance(recipes, MillState.MAX_SPEED);
        }
        equal(1, mill.outputCount());
        equal(1, mill.extraCount());
        equal(7, mill.inputCount());
        check(!mill.canWork(recipes));
        equal(stack(bucket, 1), MillSlots.remove(mill, MillSlots.OUTPUT, 64));
        check(!mill.canWork(recipes));                                // the by-product slot is still full
        equal(0, MillSlots.giveBack(mill, MillSlots.EXTRA, sword, 1, 1));
        equal(1, MillSlots.giveBack(mill, MillSlots.OUTPUT, bucket, 5, 1));
        equal(stack(bucket, 1), MillSlots.remove(mill, MillSlots.OUTPUT, 1));
        equal(stack(sword, 1), MillSlots.remove(mill, MillSlots.EXTRA, 1));
        check(mill.canWork(recipes));
        int buckets = 1;
        int swords = 1;
        Random random = new Random(11);
        for (int tick = 0; tick < 3_000; tick++) {
            mill.addRotation(4);
            mill.advance(recipes, MillState.MAX_SPEED);
            if (random.nextInt(3) == 0) {
                int slot = random.nextBoolean() ? MillSlots.OUTPUT : MillSlots.EXTRA;
                MillState.Stack taken = MillSlots.remove(mill, slot, 1 + random.nextInt(3));
                if (!taken.isEmpty()) {
                    equal(1, taken.count());
                    if (random.nextInt(4) == 0) equal(1, MillSlots.giveBack(mill, slot, taken.id(), 1, recipes.maxStack(taken.id())));
                    else if (slot == MillSlots.OUTPUT) buckets++;
                    else swords++;
                }
            }
            check(mill.outputCount() <= 1 && mill.extraCount() <= 1);
            equal(8, mill.inputCount() + mill.outputCount() + buckets);
            equal(mill.rolls(), mill.extraCount() + swords);
        }
        equal(8, buckets);
        equal(8, swords);

        // Loading: slots are clamped to the item's stack and the excess of older data is reported, not lost.
        Map<String, Object> old = new LinkedHashMap<>();
        old.put("schema", 2);
        old.put("inputId", snowBlock);
        old.put("inputCount", 9);
        old.put("outputId", snowball);
        old.put("outputCount", 64);
        old.put("extraId", sword);
        old.put("extraCount", 3);
        MillState loaded = MillState.load(old, recipes, ANY, limits);
        equal(9, loaded.inputCount());
        equal(16, loaded.outputCount());
        equal(1, loaded.extraCount());
        List<MillState.Stack> spill = MillState.overflow(old, ANY, limits);
        equal(List.of(stack(snowball, 48), stack(sword, 2)), spill);
        // The same data without limits loads as before, and well-formed data has no overflow.
        equal(64, MillState.load(old, recipes, ANY).outputCount());
        check(MillState.overflow(loaded.save(), ANY, limits).isEmpty());
        check(MillState.overflow(null, ANY, limits).isEmpty());
        // Overflow is bounded and ignores what load ignores.
        old.put("outputCount", 1.0e12);
        equal(stack(snowball, 48), MillState.overflow(old, ANY, limits).get(0));
        check(MillState.overflow(old, id -> false, limits).isEmpty());
        old.put("outputId", "Not An Id");
        equal(List.of(stack(sword, 2)), MillState.overflow(old, ANY, limits));
    }

    /** Body footprint, the ring that is watched for water, the slices of the disc and the drag on entities. */
    private static void wheelGeometry() {
        // Eight body positions around the hub, twelve ring positions straight out from them, no overlap.
        int[][] spots = WheelGeometry.spots();
        int[][] ring = WheelGeometry.ring();
        equal(8, spots.length);
        equal(12, ring.length);
        equal(WaterWheelRule.POSITIONS, ring.length);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int[] at : spots) {
            check(WheelGeometry.isSpot(at[0], at[1]));
            check(seen.add(at[0] + "," + at[1]));
        }
        check(!WheelGeometry.isSpot(0, 0) && !WheelGeometry.isSpot(2, 0) && !WheelGeometry.isSpot(0, -2));
        for (int[] at : ring) {
            check(!WheelGeometry.isSpot(at[0], at[1]));
            check(seen.add(at[0] + "," + at[1]));
            // Exactly two out along one direction and within the wheel's width along the other: no corners.
            check(Math.max(Math.abs(at[0]), Math.abs(at[1])) == 2 && Math.min(Math.abs(at[0]), Math.abs(at[1])) <= 1);
        }
        check(WheelGeometry.ring() != WheelGeometry.ring());
        // A channel one below the body gives three flowing positions; so do a fall beside it and a flume above.
        for (int[] line : new int[][]{{0, -2}, {0, 2}, {-2, 0}, {2, 0}}) {
            int found = 0;
            for (int[] at : ring) {
                if ((line[0] != 0 && at[0] == line[0]) || (line[1] != 0 && at[1] == line[1])) found++;
            }
            equal(3, found);
        }
        equal(WaterWheelRule.BASE_POWER + 2 * WaterWheelRule.POWER_PER_SIDE, WaterWheelRule.power(3, false));

        // Slices: inside their block, inside the drawn wheel (a little slack for the box corners), touching the
        // hub's side of the block, mirror images of each other, and nothing for the hub or beyond.
        equal(0, WheelGeometry.slice(0, 0).length);
        equal(0, WheelGeometry.slice(2, 1).length);
        for (int[] at : spots) {
            int[][] boxes = WheelGeometry.slice(at[0], at[1]);
            check(boxes.length >= 2 && boxes.length <= 6);
            boolean reachesHub = false;
            int farthest = 0;
            for (int[] box : boxes) {
                check(box[0] >= 0 && box[1] >= 0 && box[2] <= 16 && box[3] <= 16 && box[0] < box[2] && box[1] < box[3]);
                for (int corner = 0; corner < 4; corner++) {
                    double side = at[0] * 16 + box[corner % 2 == 0 ? 0 : 2] - 8;
                    double up = at[1] * 16 + box[corner < 2 ? 1 : 3] - 8;
                    check(Math.hypot(side, up) <= 23.5);
                    farthest = Math.max(farthest, (int) Math.hypot(side, up));
                }
                int nearSide = at[0] < 0 ? box[2] : box[0];
                int nearUp = at[1] < 0 ? box[3] : box[1];
                if ((at[0] == 0 || nearSide == (at[0] < 0 ? 16 : 0)) && (at[1] == 0 || nearUp == (at[1] < 0 ? 16 : 0))) reachesHub = true;
            }
            check(reachesHub);
            check(farthest >= 21);
            int[][] mirroredSide = WheelGeometry.slice(-at[0], at[1]);
            int[][] mirroredUp = WheelGeometry.slice(at[0], -at[1]);
            equal(boxes.length, mirroredSide.length);
            for (int i = 0; i < boxes.length; i++) {
                if (at[0] != 0) {
                    equal(16 - boxes[i][2], mirroredSide[i][0]);
                    equal(16 - boxes[i][0], mirroredSide[i][2]);
                }
                if (at[1] != 0) {
                    equal(16 - boxes[i][3], mirroredUp[i][1]);
                    equal(16 - boxes[i][1], mirroredUp[i][3]);
                }
            }
        }
        // Above the hub the wheel stands 14 pixels high and is flat enough to stand on.
        int top = 0;
        for (int[] box : WheelGeometry.slice(0, 1)) top = Math.max(top, box[3]);
        equal(14, top);

        // Drag: tangential on all four sides, for both axle directions and both turning directions.
        double[] v = new double[3];
        double r = WheelGeometry.RADIUS;
        for (boolean alongX : new boolean[]{false, true}) {
            int sideAxis = alongX ? 2 : 0;
            int axleAxis = alongX ? 0 : 2;
            for (double degrees : new double[]{4.0, -4.0}) {
                double sign = Math.signum(degrees);
                double speed = Math.toRadians(4.0) * r * WheelGeometry.CARRY;
                check(speed > 0.03 && speed <= WheelGeometry.MAX_CARRY_SPEED);
                // Top: towards negative side for a positive turn. Bottom: the other way.
                WheelGeometry.velocity(alongX, 0, r, 0, degrees, v);
                equal((float) (-sign * speed), (float) v[sideAxis], 1.0e-6f);
                equal(0.0f, (float) v[1], 1.0e-6f);
                equal(0.0f, (float) v[axleAxis], 0.0f);
                WheelGeometry.velocity(alongX, 0, -r, 0, degrees, v);
                equal((float) (sign * speed), (float) v[sideAxis], 1.0e-6f);
                equal(0.0f, (float) v[1], 1.0e-6f);
                // Positive side: upwards for a positive turn. Negative side: downwards.
                WheelGeometry.velocity(alongX, alongX ? 0 : r, 0, alongX ? r : 0, degrees, v);
                equal((float) (sign * speed), (float) v[1], 1.0e-6f);
                equal(0.0f, (float) v[sideAxis], 1.0e-6f);
                WheelGeometry.velocity(alongX, alongX ? 0 : -r, 0, alongX ? -r : 0, degrees, v);
                equal((float) (-sign * speed), (float) v[1], 1.0e-6f);
                // The place along the axle does not matter; further out than the rim counts as the rim.
                WheelGeometry.velocity(alongX, alongX ? 5 : 0, 3 * r, alongX ? 0 : -5, degrees, v);
                equal((float) (-sign * speed), (float) v[sideAxis], 1.0e-6f);
                // Nearer the axle it is slower, and always at right angles to the radius.
                WheelGeometry.velocity(alongX, alongX ? 0 : 0.3, 0.4, alongX ? 0.3 : 0, degrees, v);
                equal((float) (Math.toRadians(4.0) * 0.5 * WheelGeometry.CARRY), (float) Math.hypot(v[sideAxis], v[1]), 1.0e-6f);
                equal(0.0f, (float) (v[sideAxis] * 0.3 + v[1] * 0.4), 1.0e-6f);
            }
            // Nothing at rest, on the axle, or for values that are not finite.
            WheelGeometry.velocity(alongX, 0.5, 1.0, 0.5, 0.0, v);
            check(v[0] == 0.0 && v[1] == 0.0 && v[2] == 0.0);
            WheelGeometry.velocity(alongX, alongX ? 3 : 0, 0, alongX ? 0 : 3, 4.0, v);
            check(v[0] == 0.0 && v[1] == 0.0 && v[2] == 0.0);
            for (double bad : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
                WheelGeometry.velocity(alongX, bad, bad, bad, 4.0, v);
                check(v[0] == 0.0 && v[1] == 0.0 && v[2] == 0.0);
                WheelGeometry.velocity(alongX, 0, 1, 0, bad, v);
                check(v[0] == 0.0 && v[1] == 0.0 && v[2] == 0.0);
                check(!WheelGeometry.carry(alongX, 0, 1, 0, 4.0, bad, 0, 0, v));
                check(v[0] == 0.0 && v[1] == 0.0 && v[2] == 0.0);
            }
            // Capped, however fast the wheel is said to turn.
            for (double degrees : new double[]{18.0, 90.0, 360.0, -360.0}) {
                WheelGeometry.velocity(alongX, 0, r, 0, degrees, v);
                check(Math.abs(Math.hypot(v[sideAxis], v[1]) - WheelGeometry.MAX_CARRY_SPEED) < 1.0e-9
                        || Math.hypot(v[sideAxis], v[1]) < WheelGeometry.MAX_CARRY_SPEED);
            }
            // The fastest real wheel stays below the cap and well below walking speed (0.216 blocks per tick).
            double fastest = Math.toRadians(SpinMotion.speedFor(WaterWheelRule.MAX_POWER) * 0.4) * r * WheelGeometry.CARRY;
            check(fastest < WheelGeometry.MAX_CARRY_SPEED && fastest < 0.216 / 2);

            // Carrying: pushes from rest, never by more than MAX_PUSH, stops once the thing moves along.
            check(!WheelGeometry.carry(alongX, 0, r, 0, 0.0, 0, 0, 0, v));
            check(v[0] == 0.0 && v[1] == 0.0 && v[2] == 0.0);
            check(WheelGeometry.carry(alongX, 0, r, 0, 4.0, 0, 0, 0, v));
            check(v[sideAxis] < 0 && Math.abs(v[sideAxis]) <= WheelGeometry.MAX_PUSH + 1.0e-12);
            double target = Math.toRadians(4.0) * r * WheelGeometry.CARRY;
            double[] moving = new double[3];
            moving[sideAxis] = -target;
            check(!WheelGeometry.carry(alongX, 0, r, 0, 4.0, moving[0], moving[1], moving[2], v));
            moving[sideAxis] = -2 * target;
            check(!WheelGeometry.carry(alongX, 0, r, 0, 4.0, moving[0], moving[1], moving[2], v));
            // Something moving against the turn is slowed, by the bounded push only.
            moving[sideAxis] = 1.0;
            check(WheelGeometry.carry(alongX, 0, r, 0, 4.0, moving[0], moving[1], moving[2], v));
            equal((float) -WheelGeometry.MAX_PUSH, (float) v[sideAxis], 1.0e-6f);
            // On the rising side the push is upwards and weaker than gravity (0.08 per tick).
            check(WheelGeometry.carry(alongX, alongX ? 0 : r, 0, alongX ? r : 0, 4.0, 0, -0.5, 0, v));
            check(v[1] > 0 && v[1] <= WheelGeometry.MAX_PUSH + 1.0e-12 && WheelGeometry.MAX_PUSH < 0.08);
            // Repeated pushes with ground friction settle at the drag speed instead of growing: no catapult.
            double along = 0.0;
            double moved = 0.0;
            for (int tick = 0; tick < 200; tick++) {
                moving[0] = moving[1] = moving[2] = 0.0;
                moving[sideAxis] = along;
                if (WheelGeometry.carry(alongX, 0, r, 0, 4.0, moving[0], moving[1], moving[2], v)) along += v[sideAxis];
                check(Math.abs(along) <= target + 1.0e-9);
                moved = along;
                along *= 0.546;
            }
            equal((float) -target, (float) moved, 1.0e-4f);
        }
    }

    /** The invisible body part: a blockstate for every state, wood particles, axe-mineable, and nothing else. */
    private static void wheelPartResources() throws IOException {
        String part = IndustryIds.WATER_WHEEL_PART;
        check(!IndustryIds.BLOCKS.contains(part) && !IndustryIds.ITEMS.contains(part) && !IndustryIds.ROTOR_BLOCKS.contains(part));
        Map<String, Object> variants = object(object(json(ASSETS + "blockstates/" + part + ".json")).get("variants"));
        // One variant with an empty key covers every axis, side and up value.
        equal(java.util.Set.of(""), variants.keySet());
        String modelId = (String) object(variants.get("")).get("model");
        equal(IndustryIds.id("block/" + IndustryIds.WATER_WHEEL), modelId);
        Map<String, Object> model = object(json(modelPath(modelId)));
        // The model draws nothing (the hub's renderer draws the wheel) but names the particle texture.
        check(!model.containsKey("elements"));
        check(object(model.get("textures")).containsKey("particle"));
        check(!exists(ASSETS + "models/item/" + part + ".json"));
        check(!exists(DATA + "loot_table/blocks/" + part + ".json"));
        check(!exists(DATA + "recipe/" + part + ".json"));
        check(list(object(json("data/minecraft/tags/block/mineable/axe.json")).get("values")).contains(IndustryIds.id(part)));
        check(!list(object(json("data/minecraft/tags/block/mineable/pickaxe.json")).get("values")).contains(IndustryIds.id(part)));
        for (String lang : new String[]{"en_us", "de_de"}) {
            Map<String, Object> names = object(json(ASSETS + "lang/" + lang + ".json"));
            equal(names.get("block." + IndustryIds.MOD_ID + "." + IndustryIds.WATER_WHEEL), names.get("block." + IndustryIds.MOD_ID + "." + part));
            check(names.containsKey("message." + IndustryIds.MOD_ID + ".water_wheel.blocked"));
        }
    }

    private static void waterWheelRule() {
        // Still water, no water and a jammed wheel give nothing.
        equal(0, WaterWheelRule.power(0, false));
        equal(0, WaterWheelRule.power(-3, false));
        for (int sides = 0; sides <= WaterWheelRule.POSITIONS; sides++) equal(0, WaterWheelRule.power(sides, true));
        // One flowing side runs one machine at normal speed; more sides give more, up to a cap.
        equal(RotationIntake.POWER_PER_ROTATION, WaterWheelRule.power(1, false));
        equal(1, MillState.speedFor(WaterWheelRule.power(1, false)));
        int last = 0;
        for (int sides = 1; sides <= WaterWheelRule.POSITIONS; sides++) {
            int power = WaterWheelRule.power(sides, false);
            check(power >= last && power <= WaterWheelRule.MAX_POWER && power <= RotationNetwork.MAX_POWER);
            if (sides <= WaterWheelRule.MAX_SIDES) check(power > last);
            last = power;
        }
        equal(WaterWheelRule.MAX_POWER, WaterWheelRule.power(WaterWheelRule.MAX_SIDES, false));
        equal(WaterWheelRule.MAX_POWER, WaterWheelRule.power(1_000, false));
        equal(2, MillState.speedFor(WaterWheelRule.MAX_POWER));
        // A geared-down motion (the wheel) turns slower than a shaft at the same power, and bad gears fall back.
        SpinMotion wheel = new SpinMotion(0.4f);
        SpinMotion shaft = new SpinMotion();
        wheel.setPower(8);
        shaft.setPower(8);
        check(wheel.target() > 0.0f && wheel.target() < shaft.target());
        for (float bad : new float[]{0.0f, -1.0f, 5.0f, Float.NaN}) {
            SpinMotion fallback = new SpinMotion(bad);
            fallback.setPower(8);
            check(fallback.target() == shaft.target());
        }
    }

    // ---------------------------------------------------------------- power clarity: thresholds, texts, hints, motor

    /** Fills a template of a language file the way Component.translatable does for plain %s arguments. */
    private static String fill(Map<String, Object> lang, String key, Object... args) {
        String template = (String) lang.get(key);
        check(template != null);
        equal(args.length, placeholders(template));
        return String.format(template, args);
    }

    /** The status text as the block entity builds it (same keys, same plural rule), in one language. */
    private static String statusText(Map<String, Object> lang, MachineStatus status, StatusFacts facts, String inputName,
                                     boolean compact) {
        String base = "status." + IndustryIds.MOD_ID + ".";
        if (status == MachineStatus.TOO_SLOW) {
            if (compact) return fill(lang, base + "too_slow.short", facts.got(), facts.needs());
            return fill(lang, base + "too_slow", facts.got(), facts.needs(), facts.supply(),
                    facts.belts() <= 0 ? fill(lang, base + "belts.none") : fill(lang, base + "belts." + StatusFacts.plural(facts.belts()), facts.belts(), facts.beltCost()),
                    fill(lang, base + "machines." + StatusFacts.plural(facts.machines()), facts.machines()));
        }
        if (status == MachineStatus.MORE_INPUT && facts.needInput() > 0) {
            if (compact) return fill(lang, base + "more_input.short", facts.needInput(), facts.have());
            return fill(lang, base + "more_input", facts.needInput(), inputName, facts.have());
        }
        if (status == MachineStatus.GEAR_CONFLICT && !compact) return fill(lang, base + "gear_conflict.hint");
        return fill(lang, base + status.key());
    }

    /**
     * The owner's case: a wheel with one flowing position (power 4), a shaft, three belts and a press. The
     * numbers the lease carries and the status texts built from them, plus the thresholds 6 / 8 / 16.
     */
    private static void powerClarity() throws IOException {
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        // Thresholds: slow from 6, normal from 8, fast from 16; never below 6.
        int min = MachinePower.SCREW_PRESS_MIN;
        equal(0, MillState.acceptedPower(5, min));
        equal(6, MillState.acceptedPower(6, min));
        equal(1, MillState.speedFor(MillState.acceptedPower(6, min)));
        equal(2, MillState.speedFor(MillState.acceptedPower(8, min)));
        equal(3, MillState.speedFor(MillState.acceptedPower(12, min)));
        equal(MillState.MAX_SPEED, MillState.speedFor(MillState.acceptedPower(16, min)));
        equal(MillState.MAX_SPEED, MillState.speedFor(MillState.acceptedPower(40, min)));
        check(min > 0);   // a machine with a minimum has no crank
        // A press at power 6 really works through a recipe (slow, one step per tick), at 5 it never does.
        MillState slow = new MillState();
        slow.insert(WHEAT_SEEDS, 4, PRESS);
        slow.insertVessel(BOTTLE, 1, PRESS);
        int work = PRESS.find(WHEAT_SEEDS).orElseThrow().workRequired();
        RotationIntake six = new RotationIntake();
        six.offer(1L, 6, 0, RotationIntake.MAX_LEASE);
        int ticks = 0;
        for (long now = 1; slow.outputCount() == 0 && ticks < 10 * work; now++, ticks++) {
            int accepted = MillState.acceptedPower(six.rate(now), min);
            if (accepted > 0) slow.addRotation(six.draw(now));
            slow.advance(PRESS, accepted > 0 ? MillState.speedFor(accepted) : 1);
            six.offer(1L, 6, now, RotationIntake.MAX_LEASE);
        }
        equal(1, slow.outputCount());
        check(ticks >= work && ticks < 2 * work);
        RotationIntake five = new RotationIntake();
        five.offer(1L, 5, 0, RotationIntake.MAX_LEASE);
        equal(0, MillState.acceptedPower(five.rate(1), min));

        // The line: wheel supply 4, shaft, 40 belts (cost 1), the press. The press gets 1 of the 4.
        Map<String, RotationNetwork.Part> cells = new HashMap<>();
        cells.put("0,0,0", RotationNetwork.Part.source(RotationNetwork.AXIS_X));
        cells.put("1,0,0", RotationNetwork.Part.shaft(RotationNetwork.AXIS_X));
        line(cells, 2, 41, RotationNetwork.Part.BELT);
        cells.put("42,0,0", RotationNetwork.Part.consumer(RotationNetwork.AXIS_X));
        RotationNetwork.Result result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 4, 0);
        equal(1, result.beltNeed());
        int pressGets = result.power(result.find(42, 0, 0));
        equal(3, pressGets);
        // What RotationGrid builds from the evaluation: the unmet need of the machines below their minimum.
        int unmetNeed = pressGets < min ? min : 0;
        RotationIntake.Line leaseLine = new RotationIntake.Line(result.supply(), result.machines(), result.belts(),
                unmetNeed, unmetNeed > 0 ? pressGets : 0);
        RotationIntake pressIntake = new RotationIntake();
        check(pressIntake.offer(0L, pressGets, 100, 30, leaseLine));
        equal(3, pressIntake.rate(101));
        equal(4, pressIntake.supply(101));
        equal(1, pressIntake.info(101));
        equal(40, pressIntake.belts(101));
        equal(1, pressIntake.beltCost(101));
        MillState press = new MillState();
        press.insert(WHEAT_SEEDS, 4, PRESS);
        press.insertVessel(BOTTLE, 3, PRESS);
        equal(MachineStatus.TOO_SLOW, press.status(PRESS, pressIntake.lastRate(), min));
        StatusFacts facts = StatusFacts.of(pressIntake, 101, press, PRESS, min);
        equal(new StatusFacts(3, 6, 4, 1, 40, 4, 0, 1), facts);
        check(facts.lineKnown());
        String english = statusText(en, MachineStatus.TOO_SLOW, facts, "", false);
        String german = statusText(de, MachineStatus.TOO_SLOW, facts, "", false);
        equal("Too slow: gets 3, needs 6 (line: 4 power, 40 belts using 1 power, 1 machine)", english);
        equal("Zu langsam: bekommt 3, braucht 6 (Strecke: 4 Leistung, 40 Bänder brauchen 1 Leistung, 1 Maschine)", german);
        equal("Gets 3, needs 6", statusText(en, MachineStatus.TOO_SLOW, facts, "", true));
        equal("Hat 3, braucht 6", statusText(de, MachineStatus.TOO_SLOW, facts, "", true));
        System.out.println("status text (en): " + english);
        System.out.println("status text (de): " + german);
        // Plural rule: one machine, two machines; no belts.
        equal("Too slow: gets 2, needs 6 (line: 5 power, no belts, 2 machines)",
                statusText(en, MachineStatus.TOO_SLOW, new StatusFacts(2, 6, 5, 2, 0, 0, 0), "", false));
        equal("one", StatusFacts.plural(1));
        equal("other", StatusFacts.plural(0));
        equal("other", StatusFacts.plural(2));
        // Nonsense never goes negative.
        equal(StatusFacts.NONE, new StatusFacts(-1, -2, -3, -4, -5, -6, -7));
        check(!StatusFacts.NONE.lineKnown());

        // The gauge gets one more line when a machine on the line is below its minimum.
        PowerGauge.Reading short_ = PowerGauge.Reading.of(pressIntake, 101);
        check(short_.unmet());
        equal(6, short_.unmetNeed());
        equal(3, short_.unmetGets());
        RotationIntake fine = new RotationIntake();
        fine.offer(0L, 8, 100, 30, new RotationIntake.Line(8, 1, 0, 0, 0));
        check(!PowerGauge.Reading.of(fine, 101).unmet());
        equal(new PowerGauge.Reading(8, 1, 1, 0), PowerGauge.Reading.of(fine, 101));
        check(en.containsKey("message." + IndustryIds.MOD_ID + ".power_gauge.unmet"));
        equal("Not enough: a machine on this line needs 6 but gets 1",
                fill(en, "message." + IndustryIds.MOD_ID + ".power_gauge.unmet", 6, 1));
        equal("Zu wenig: eine Maschine an dieser Strecke braucht 6, bekommt aber 1",
                fill(de, "message." + IndustryIds.MOD_ID + ".power_gauge.unmet", 6, 1));
        // Two sources into one line: supplies add up; the larger unmet need wins; expired leases vanish.
        RotationIntake two = new RotationIntake();
        two.offer(1L, 2, 0, 30, new RotationIntake.Line(4, 2, 0, 6, 2));
        two.offer(2L, 2, 0, 30, new RotationIntake.Line(4, 2, 0, 8, 1));
        equal(8, two.supply(1));
        equal(8, two.unmet(1)[0]);
        equal(1, two.unmet(1)[1]);
        equal(0, two.supply(100));
        equal(0, two.unmet(100)[0]);
        // Bounds of a forged line.
        RotationIntake.Line wild = new RotationIntake.Line(1_000, -1, 1_000, 1_000, -5);
        equal(RotationNetwork.MAX_POWER, wild.supply());
        equal(0, wild.machines());
        equal(RotationNetwork.MAX_BELTS, wild.belts());
        equal(0, wild.unmetGets());
        // Old offers carry no line information.
        RotationIntake old = new RotationIntake();
        old.offer(1L, 8, 0, 30, 2, 1);
        equal(0, old.supply(1));
        equal(0, old.unmet(1)[0]);

        // The rest of the line numbers also reach a mill sharing the same lease: it is no machine with a minimum.
        MillState mill = new MillState();
        mill.insert(RAW_IRON, 1, RECIPES);
        equal(MachineStatus.RUNNING, mill.status(RECIPES, 1, 0));
    }

    /** Texts and decision of the water wheel's explanation. */
    private static void wheelHints() throws IOException {
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        equal(WheelHint.JAMMED, WheelHint.decide(2, 0, true));
        equal(WheelHint.JAMMED, WheelHint.decide(0, 3, true));          // jammed beats everything
        equal(WheelHint.STILL_WATER, WheelHint.decide(0, 2, false));
        equal(WheelHint.STILL_WATER, WheelHint.decide(3, 1, false));    // still water seen, not yet four flowing
        equal(WheelHint.ADD_WATER, WheelHint.decide(0, 0, false));
        equal(WheelHint.ADD_WATER, WheelHint.decide(3, 0, false));
        equal(WheelHint.FULL, WheelHint.decide(4, 0, false));
        equal(WheelHint.FULL, WheelHint.decide(4, 5, false));           // four flowing: nothing to add, even beside still water
        equal(WheelHint.FULL, WheelHint.decide(12, 0, false));
        for (int flowing = 0; flowing <= WaterWheelRule.POSITIONS; flowing++) {
            for (int still = 0; still <= WaterWheelRule.POSITIONS; still++) {
                WheelHint hint = WheelHint.decide(flowing, still, false);
                check((hint == WheelHint.FULL) == (flowing >= WaterWheelRule.MAX_SIDES));
                check(hint != WheelHint.JAMMED);
                check((hint == WheelHint.STILL_WATER) == (flowing < WaterWheelRule.MAX_SIDES && still > 0));
            }
        }
        equal(0, WheelHint.counted(-2));
        equal(3, WheelHint.counted(3));
        equal(WaterWheelRule.MAX_SIDES, WheelHint.counted(9));
        for (WheelHint hint : WheelHint.values()) {
            String key = "message." + IndustryIds.MOD_ID + ".water_wheel.hint." + hint.key();
            check(en.containsKey(key) && de.containsKey(key));
            equal(0, placeholders((String) en.get(key)));
            equal(0, placeholders((String) de.get(key)));
        }
        String reading = "message." + IndustryIds.MOD_ID + ".water_wheel.reading";
        equal("Water wheel: power 4, flowing water counted at 1 of at most 4 positions", fill(en, reading, 4, 1, 4));
        equal("Wasserrad: Leistung 4, fließendes Wasser an 1 von höchstens 4 gezählten Stellen", fill(de, reading, 4, 1, 4));
        equal("Still water does not count: let it flow", en.get("message." + IndustryIds.MOD_ID + ".water_wheel.hint.still_water"));
        equal("Add flowing water under or beside the wheel for more power",
                en.get("message." + IndustryIds.MOD_ID + ".water_wheel.hint.add_water"));
        // The pure inputs match the power rule: n counted positions give 4 + 2 (n - 1), the same number the text names.
        for (int n = 1; n <= WaterWheelRule.MAX_SIDES; n++) equal(4 + 2 * (n - 1), WaterWheelRule.power(WheelHint.counted(n), false));
    }

    /** The creative motor: its settings cycle, nothing in survival gives it, and its files exist. */
    private static void creativeMotor() throws IOException {
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        equal(5, CreativeMotorRule.SETTINGS);
        int[] expected = {4, 8, 16, 32, 0};
        for (int setting = 0; setting < expected.length; setting++) equal(expected[setting], CreativeMotorRule.power(setting));
        equal(8, CreativeMotorRule.power(CreativeMotorRule.DEFAULT));
        equal(0, CreativeMotorRule.power(-1));
        equal(0, CreativeMotorRule.power(99));
        // Forward 4 -> 8 -> 16 -> 32 -> off -> 4; backwards the other way round.
        int setting = 0;
        int[] forward = {8, 16, 32, 0, 4};
        for (int power : forward) {
            setting = CreativeMotorRule.cycle(setting, false);
            equal(power, CreativeMotorRule.power(setting));
        }
        int[] backward = {0, 32, 16, 8, 4};
        for (int power : backward) {
            setting = CreativeMotorRule.cycle(setting, true);
            equal(power, CreativeMotorRule.power(setting));
        }
        for (int bad : new int[]{-5, 7, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            int next = CreativeMotorRule.cycle(bad, false);
            check(next >= 0 && next < CreativeMotorRule.SETTINGS);
            next = CreativeMotorRule.cycle(bad, true);
            check(next >= 0 && next < CreativeMotorRule.SETTINGS);
        }
        // Every setting is a valid source power for the network.
        for (int power : expected) check(power <= RotationNetwork.MAX_POWER);
        // Not obtainable in survival: no recipe, no loot table (listed nowhere that drops blocks), not an ordinary block.
        String id = IndustryIds.CREATIVE_MOTOR;
        check(!IndustryIds.BLOCKS.contains(id));
        check(!exists(DATA + "loot_table/blocks/" + id + ".json"));
        check(!exists(DATA + "recipe/" + id + ".json"));
        URL folder = IndustrySelfTest.class.getClassLoader().getResource(DATA + "recipe");
        check(folder != null);
        if ("file".equals(folder.getProtocol())) {
            try {
                Path root = Path.of(folder.toURI());
                try (var files = Files.walk(root)) {
                    for (Path file : files.filter(Files::isRegularFile).toList()) {
                        check(!Files.readString(file, StandardCharsets.UTF_8).contains(id));
                    }
                }
            } catch (URISyntaxException exception) {
                throw new AssertionError(exception);
            }
        }
        Map<String, Object> variants = object(object(json(ASSETS + "blockstates/" + id + ".json")).get("variants"));
        equal(15, variants.size());
        for (String axis : new String[]{"x", "y", "z"}) {
            for (int s = 0; s < CreativeMotorRule.SETTINGS; s++) check(variants.containsKey("axis=" + axis + ",setting=" + s));
        }
        equal("jonacraft_industry:block/creative_motor", object(variants.get("axis=y,setting=1")).get("model"));
        check(exists(ASSETS + "models/block/" + id + ".json") && exists(ASSETS + "models/item/" + id + ".json"));
        png(ASSETS + "textures/block/creative_motor_side.png", 16, 16);
        png(ASSETS + "textures/block/creative_motor_end.png", 16, 16);
        for (Map<String, Object> lang : List.of(en, de)) {
            check(lang.containsKey("block." + IndustryIds.MOD_ID + "." + id));
            equal(1, placeholders((String) lang.get("message." + IndustryIds.MOD_ID + ".creative_motor.power")));
            equal(0, placeholders((String) lang.get("message." + IndustryIds.MOD_ID + ".creative_motor.off")));
            check(lang.containsKey("tooltip." + IndustryIds.MOD_ID + ".creative_motor"));
            check(lang.containsKey("tooltip." + IndustryIds.MOD_ID + ".creative_motor.use"));
        }
        check(((String) en.get("block." + IndustryIds.MOD_ID + "." + id)).contains("test device"));
        // As a source on a line it behaves like any other: power 8 drives a press alone, 4 does not.
        Map<String, RotationNetwork.Part> cells = new HashMap<>();
        cells.put("0,0,0", RotationNetwork.Part.source(RotationNetwork.AXIS_Y));
        cells.put("0,1,0", RotationNetwork.Part.consumer(RotationNetwork.AXIS_Y));
        equal(8, RotationNetwork.evaluate(grid(cells), 0, 0, 0, CreativeMotorRule.power(1), 0).power(1));
        equal(4, RotationNetwork.evaluate(grid(cells), 0, 0, 0, CreativeMotorRule.power(0), 0).power(1));
        equal(0, RotationNetwork.evaluate(grid(cells), 0, 0, 0, CreativeMotorRule.power(4), 0).power(1));
        check(MillState.acceptedPower(CreativeMotorRule.power(1), MachinePower.SCREW_PRESS_MIN) > 0);
        equal(0, MillState.acceptedPower(CreativeMotorRule.power(0), MachinePower.SCREW_PRESS_MIN));
    }

    /**
     * The stored rotation is called momentum, shown without a "/ 60" goal in the status sentence, and the
     * reason the machine is not producing comes first: a missing bottle even while the momentum is full.
     */
    private static void momentumTexts() throws IOException {
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        for (String machine : IndustryIds.MACHINES) {
            String status = "message." + IndustryIds.MOD_ID + "." + machine + ".status";
            String gui = "gui." + IndustryIds.MOD_ID + "." + machine + ".rotation";
            check(!((String) en.get(status)).contains("rotation") && !((String) de.get(status)).contains("Drehung"));
            check(((String) en.get(status)).contains("momentum") && ((String) de.get(status)).contains("Schwung"));
            equal(4, placeholders((String) en.get(status)));
            equal(4, placeholders((String) de.get(status)));
            check(((String) en.get(gui)).startsWith("Momentum") && ((String) de.get(gui)).startsWith("Schwung"));
            check(((String) en.get(gui + "_hint")).contains("not a goal") && ((String) de.get(gui + "_hint")).contains("kein Ziel"));
            check(!((String) en.get(gui)).contains("Rotation") && !((String) de.get(gui)).contains("Drehung"));
        }
        equal("12 in, 3 out, 40% pressed, momentum 58",
                fill(en, "message." + IndustryIds.MOD_ID + ".screw_press.status", 12, 3, 40, 58));
        equal("12 Eingang, 3 Ausgang, 40% gepresst, Schwung 58",
                fill(de, "message." + IndustryIds.MOD_ID + ".screw_press.status", 12, 3, 40, 58));
        // Press with a full momentum store but no bottle: the status says so, not "running".
        MillState press = new MillState();
        press.insert(WHEAT_SEEDS, 8, PRESS);
        press.addRotation(MillState.MAX_ROTATION);
        equal(MillState.MAX_ROTATION, press.rotation());
        equal(MachineStatus.NO_VESSEL, press.status(PRESS, 8, MachinePower.SCREW_PRESS_MIN));
        equal(MachineStatus.NO_VESSEL, press.status(PRESS, 0, MachinePower.SCREW_PRESS_MIN));
        equal("Needs a bottle in the bottle slot", statusText(en, MachineStatus.NO_VESSEL, StatusFacts.NONE, "", false));
        equal("Braucht eine Flasche im Flaschenfach", statusText(de, MachineStatus.NO_VESSEL, StatusFacts.NONE, "", false));
        // Too few seeds, full momentum: needs 4, has 2.
        MillState few = new MillState();
        few.insert(WHEAT_SEEDS, 2, PRESS);
        few.insertVessel(BOTTLE, 2, PRESS);
        few.addRotation(MillState.MAX_ROTATION);
        equal(MachineStatus.MORE_INPUT, few.status(PRESS, 8, MachinePower.SCREW_PRESS_MIN));
        equal(4, few.inputNeeded(PRESS));
        StatusFacts facts = StatusFacts.of(new RotationIntake(), 0, few, PRESS, MachinePower.SCREW_PRESS_MIN);
        equal(4, facts.needInput());
        equal(2, facts.have());
        equal("Needs 4 Wheat Seeds, has 2", statusText(en, MachineStatus.MORE_INPUT, facts, "Wheat Seeds", false));
        equal("Braucht 4 Weizenkörner, hat 2", statusText(de, MachineStatus.MORE_INPUT, facts, "Weizenkörner", false));
        equal("Needs 4, has 2", statusText(en, MachineStatus.MORE_INPUT, facts, "Wheat Seeds", true));
        equal("Braucht 4, hat 2", statusText(de, MachineStatus.MORE_INPUT, facts, "Weizenkörner", true));
        System.out.println("status text (en): " + statusText(en, MachineStatus.MORE_INPUT, facts, "Wheat Seeds", false));
        System.out.println("status text (de): " + statusText(de, MachineStatus.MORE_INPUT, facts, "Weizenkörner", false));
        // No shortfall: zero, whatever the slot holds.
        equal(0, new MillState().inputNeeded(PRESS));
        MillState enough = new MillState();
        enough.insert(WHEAT_SEEDS, 4, PRESS);
        equal(0, enough.inputNeeded(PRESS));
        // Data fields for the screen sit within the menu's data count.
        for (int index : new int[]{MillSlots.DATA_SUPPLY, MillSlots.DATA_MACHINES, MillSlots.DATA_BELTS, MillSlots.DATA_HAVE,
                MillSlots.DATA_NEED_INPUT}) {
            check(index >= MillSlots.DATA_MIN_POWER + 1 && index < MillSlots.DATA_COUNT);
        }
    }

    // ---------------------------------------------------------------- feeding the press from belts, chutes, hoppers

    /** A press, a feeding rule and counters: items go in only as the press's slots take them. */
    private static final class PressRig {
        final MillState press = new MillState();
        int batches;
        int seedsIn;
        int bottlesIn;
        int refused;

        /** What the block entity's receive() does: seeds to the input slot, bottles to the vessel slot, by kind. */
        boolean accepts(String id) {
            if (PRESS.isVessel(id)) return MillSlots.capacity(press, MillSlots.VESSEL, id, true, PRESS) > 0;
            return MillSlots.capacity(press, MillSlots.INPUT, id, true, PRESS) > 0;
        }

        boolean give(String id) {
            if (!accepts(id)) return false;
            if (PRESS.isVessel(id)) {
                press.insertVessel(id, 1, PRESS);
                bottlesIn++;
            } else {
                press.insert(id, 1, PRESS);
                seedsIn++;
            }
            return true;
        }

        /** One tick of a press on power 8: two steps, momentum topped up by the shaft. */
        void tick() {
            int before = press.outputCount();
            press.addRotation(2);
            press.advance(PRESS, 2);
            if (press.outputCount() > before) batches++;
            // The oil is collected below (a hopper or chute); the cake likewise.
            press.takeOutput();
            press.takeExtra(MillState.MAX_STACK);
        }
    }

    private static void beltFeed(PressRig rig, List<String> queue, int ticks, boolean bypass) {
        beltFeed(rig, queue, ticks, bypass ? TransportRules.BYPASS_DEFAULT : 1);
    }

    /** Items on the head segment of a belt (at most four), refilled from the queue behind it; {@code reach} as belt.bypass_items. */
    private static void beltFeed(PressRig rig, List<String> queue, int ticks, int reach) {
        boolean bypass = reach > 1;
        List<String> segment = new ArrayList<>();
        for (int tick = 0; tick < ticks; tick++) {
            while (segment.size() < BeltTrack.MAX_ITEMS && !queue.isEmpty()) segment.add(queue.remove(0));
            int index = bypass ? TransportRules.handOnIndex(segment, rig::accepts, reach) : (segment.isEmpty() || !rig.accepts(segment.get(0)) ? -1 : 0);
            if (index >= 0) {
                check(rig.give(segment.remove(index)));
            }
            rig.tick();
        }
        // what is left on the belt stays in front of the queue
        queue.addAll(0, segment);
    }

    /** A chute under a container: it only takes an item its target would take; one item per 16 ticks. */
    private static void chuteFeed(PressRig rig, List<String> chest, int ticks, boolean choosy) {
        String held = null;
        for (int tick = 0; tick < ticks; tick++) {
            if (tick % 16 == 0) {
                if (held != null && rig.give(held)) held = null;
                if (held == null && !chest.isEmpty()) {
                    int slot = choosy ? TransportRules.handOnIndex(chest, rig::accepts, chest.size()) : 0;
                    if (slot >= 0) held = chest.remove(slot);
                }
            }
            rig.tick();
        }
        if (held != null) chest.add(0, held);
    }

    private static List<String> items(Object... runs) {
        List<String> list = new ArrayList<>();
        for (int i = 0; i < runs.length; i += 2) for (int n = 0; n < (Integer) runs[i + 1]; n++) list.add((String) runs[i]);
        return list;
    }

    private static void pressFeeding() throws IOException {
        // The hand-on rule: the front item when taken, else the first one behind it that is; nothing: -1.
        List<String> mixed = List.of("a", "b", "c", "b");
        equal(0, TransportRules.handOnIndex(mixed, x -> true));
        equal(1, TransportRules.handOnIndex(mixed, x -> x.equals("b")));
        equal(2, TransportRules.handOnIndex(mixed, x -> x.equals("c")));
        equal(-1, TransportRules.handOnIndex(mixed, x -> x.equals("z")));
        equal(-1, TransportRules.handOnIndex(List.<String>of(), x -> true));
        // The reach (belt.bypass_items): the first `reach` items may be handed on, the front-most accepted goes first.
        equal(1, TransportRules.handOnIndex(mixed, x -> x.equals("b"), 2));
        equal(-1, TransportRules.handOnIndex(mixed, x -> x.equals("c"), 2));
        equal(2, TransportRules.handOnIndex(mixed, x -> x.equals("c"), 4));
        equal(1, TransportRules.handOnIndex(mixed, x -> !x.equals("a"), 4));      // front-most of several accepted
        equal(-1, TransportRules.handOnIndex(mixed, x -> x.equals("b"), 1));      // reach 1: strict order
        equal(0, TransportRules.handOnIndex(mixed, x -> true, 1));
        equal(-1, TransportRules.handOnIndex(mixed, x -> true, 0));
        equal(2, TransportRules.handOnIndex(mixed, x -> x.equals("c")));          // default: every item of a segment
        equal(4, TransportRules.BYPASS_DEFAULT);
        equal(4, TransportRules.bypassReach(null));
        equal(4, TransportRules.bypassReach("x"));
        equal(1, TransportRules.bypassReach("0"));
        equal(1, TransportRules.bypassReach("-7"));
        equal(3, TransportRules.bypassReach(" 3 "));
        equal(4, TransportRules.bypassReach("99"));
        // BeltTrack: taking one from the middle keeps the order of the others and loses nothing.
        BeltTrack<String> track = new BeltTrack<>();
        for (int i = 0; i < 4; i++) check(track.insert("item" + i, 900 - i * BeltTrack.GAP));
        equal(List.of("item0", "item1", "item2", "item3"), track.itemsFrontFirst());
        equal("item2", track.removeAt(2));
        equal(List.of("item0", "item1", "item3"), track.itemsFrontFirst());
        equal(null, track.removeAt(9));
        equal(null, track.removeAt(-1));
        equal("item1", track.itemAt(1));
        // Slot choice for a chute: the first slot whose item the target takes, not simply the first with items.
        TransportRules.SlotView view = new TransportRules.SlotView() {
            final String[] slots = {"seed", "seed", "bottle"};
            @Override public int size() { return slots.length; }
            @Override public boolean allowed(int slot) { return true; }
            @Override public boolean empty(int slot) { return slots[slot] == null; }
            @Override public boolean same(int slot) { return false; }
            @Override public int count(int slot) { return 1; }
            @Override public int limit(int slot) { return 64; }
        };
        equal(0, TransportRules.extractSlot(view));
        equal(2, TransportRules.extractSlot(view, slot -> slot == 2));
        equal(-1, TransportRules.extractSlot(view, slot -> false));

        // Routing by kind: seeds into the input slot and bottles into the vessel slot, whatever the order.
        PressRig rig = new PressRig();
        check(rig.give(BOTTLE));
        check(rig.give(WHEAT_SEEDS));
        equal(1, rig.press.vesselCount());
        equal(1, rig.press.inputCount());
        check(!rig.give("minecraft:stone"));
        // A full slot of one kind refuses only that kind.
        rig = new PressRig();
        for (int i = 0; i < 64; i++) check(rig.give(WHEAT_SEEDS));
        check(!rig.accepts(WHEAT_SEEDS));
        check(rig.accepts(BOTTLE));
        rig = new PressRig();
        for (int i = 0; i < 64; i++) check(rig.give(BOTTLE));
        check(!rig.accepts(BOTTLE));
        check(rig.accepts(WHEAT_SEEDS));

        // Two belts at two faces (seeds from one, bottles from the other), 24 seeds and 6 bottles: 6 batches.
        rig = new PressRig();
        List<String> seedBelt = items(WHEAT_SEEDS, 24), bottleBelt = items(BOTTLE, 6);
        for (int tick = 0; tick < 3000; tick++) {
            if (!seedBelt.isEmpty() && rig.give(seedBelt.get(0))) seedBelt.remove(0);
            if (!bottleBelt.isEmpty() && rig.give(bottleBelt.get(0))) bottleBelt.remove(0);
            rig.tick();
        }
        equal(6, rig.batches);
        equal(0, rig.press.inputCount());
        equal(0, rig.press.vesselCount());
        // Two feeders, either side first, a full slot in turn: with the seeds belt first and 70 seeds the extra
        // seeds wait on their own belt while the bottles come from the other: nothing is lost, nothing blocks.
        rig = new PressRig();
        seedBelt = items(WHEAT_SEEDS, 70);
        bottleBelt = items(BOTTLE, 3);
        for (int tick = 0; tick < 20000; tick++) {
            if (!seedBelt.isEmpty() && rig.give(seedBelt.get(0))) seedBelt.remove(0);
            if (tick > 500 && !bottleBelt.isEmpty() && rig.give(bottleBelt.get(0))) bottleBelt.remove(0);
            rig.tick();
        }
        equal(3, rig.batches);
        equal(70, rig.seedsIn + seedBelt.size());
        equal(rig.press.inputCount() + 4 * rig.batches, rig.seedsIn);

        // One mixed belt, 24 seeds then 6 bottles, with and without the bypass: both finish.
        for (boolean bypass : new boolean[]{false, true}) {
            rig = new PressRig();
            List<String> queue = items(WHEAT_SEEDS, 24, BOTTLE, 6);
            beltFeed(rig, queue, 3000, bypass);
            equal(6, rig.batches);
            check(queue.isEmpty());
        }
        // One mixed belt, 80 seeds then 20 bottles: the first 64 seeds fill the slot, the next four sit on the
        // belt's head segment and the bottles are further back. The bypass cannot help (the honest limit):
        // both rules stop with the numbers below, and everything is still accounted for.
        for (boolean bypass : new boolean[]{false, true}) {
            rig = new PressRig();
            List<String> queue = items(WHEAT_SEEDS, 80, BOTTLE, 20);
            beltFeed(rig, queue, 4000, bypass);
            equal(0, rig.batches);
            equal(64, rig.press.inputCount());
            equal(36, queue.size());                 // 16 seeds and 20 bottles still on the belt
            equal(100, rig.seedsIn + rig.bottlesIn + queue.size());
        }
        // The bypass does help when the other kind is within its reach: 65 seeds, then 2 bottles (reach 2 is enough).
        rig = new PressRig();
        List<String> close = items(WHEAT_SEEDS, 65, BOTTLE, 2);
        beltFeed(rig, close, 4000, 1);
        equal(0, rig.batches);                        // strict order: stuck behind the 65th seed
        for (int reach : new int[]{2, 4}) {
            rig = new PressRig();
            close = items(WHEAT_SEEDS, 65, BOTTLE, 2);
            beltFeed(rig, close, 4000, reach);
            equal(2, rig.batches);
            equal(0, close.size() + rig.press.vesselCount());
        }
        // 66 seeds, then 2 bottles: the bottles sit third and fourth on the segment: reach 4 gets them, reach 2 not.
        rig = new PressRig();
        close = items(WHEAT_SEEDS, 66, BOTTLE, 2);
        beltFeed(rig, close, 4000, 2);
        equal(0, rig.batches);
        equal(68, rig.seedsIn + rig.bottlesIn + close.size());      // nothing lost, nothing overtook
        rig = new PressRig();
        close = items(WHEAT_SEEDS, 66, BOTTLE, 2);
        beltFeed(rig, close, 4000, 4);
        equal(2, rig.batches);
        // 68 seeds, then bottles: four seeds fill the segment, nothing reaches the bottles even with reach 4.
        rig = new PressRig();
        close = items(WHEAT_SEEDS, 68, BOTTLE, 2);
        beltFeed(rig, close, 4000, 4);
        equal(0, rig.batches);
        equal(70, rig.seedsIn + rig.bottlesIn + close.size());
        // An interleaved belt (four seeds, then a bottle, repeated) never blocks, with the bypass.
        rig = new PressRig();
        List<String> pattern = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            for (int s = 0; s < 4; s++) pattern.add(WHEAT_SEEDS);
            pattern.add(BOTTLE);
        }
        beltFeed(rig, pattern, 30 * 140, true);
        equal(30, rig.batches);
        check(pattern.isEmpty());

        // A chute under a container: without choosing it stops holding the 65th seed forever; choosing, it
        // takes the bottles and the press goes on.
        rig = new PressRig();
        List<String> chest = items(WHEAT_SEEDS, 72, BOTTLE, 4);
        chuteFeed(rig, chest, 20000, false);
        equal(0, rig.batches);
        rig = new PressRig();
        chest = items(WHEAT_SEEDS, 72, BOTTLE, 4);
        chuteFeed(rig, chest, 20000, true);
        equal(4, rig.batches);
        equal(72 - 16, rig.press.inputCount() + chest.stream().filter(WHEAT_SEEDS::equals).mapToInt(x -> 1).sum());
        // 80 bottles first, then 12 seeds: with choosing, the seeds still get in.
        rig = new PressRig();
        chest = items(BOTTLE, 80, WHEAT_SEEDS, 12);
        chuteFeed(rig, chest, 40000, true);
        equal(3, rig.batches);
        equal(0, rig.press.inputCount());

        // Randomised: any mix of seeds, bottles and something the press never takes; every item is accounted for
        // (in the press, used, still queued) and the press never exceeds its slots.
        Random random = new Random(7);
        for (int run = 0; run < 60; run++) {
            rig = new PressRig();
            List<String> queue = new ArrayList<>();
            int total = 20 + random.nextInt(120);
            for (int i = 0; i < total; i++) {
                int pick = random.nextInt(10);
                queue.add(pick < 6 ? WHEAT_SEEDS : pick < 9 ? BOTTLE : "minecraft:stone");
            }
            int stones = (int) queue.stream().filter("minecraft:stone"::equals).count();
            boolean chute = random.nextBoolean();
            if (chute) chuteFeed(rig, queue, 6000, true);
            else beltFeed(rig, queue, 6000, true);
            check(rig.press.inputCount() <= 64 && rig.press.vesselCount() <= 64);
            equal(rig.press.inputCount() + 4 * rig.batches, rig.seedsIn);
            equal(rig.press.vesselCount() + rig.batches, rig.bottlesIn);
            long seedsLeft = queue.stream().filter(WHEAT_SEEDS::equals).count();
            long bottlesLeft = queue.stream().filter(BOTTLE::equals).count();
            long stonesLeft = queue.stream().filter("minecraft:stone"::equals).count();
            equal(total, rig.seedsIn + rig.bottlesIn + (int) seedsLeft + (int) bottlesLeft + (int) stonesLeft);
            equal(stones, (int) stonesLeft);
        }

        // Texts: the bottle rule is said in the tooltip and on the screen, in both languages.
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        for (Map<String, Object> lang : List.of(en, de)) {
            for (String key : new String[]{"tooltip.%s.screw_press.bottle", "gui.%s.screw_press.bottle",
                    "gui.%s.screw_press.bottle_hint"}) {
                check(lang.containsKey(String.format(key, IndustryIds.MOD_ID)));
            }
        }
        check(((String) en.get("tooltip." + IndustryIds.MOD_ID + ".screw_press.bottle")).contains("1 glass bottle per seed oil"));
        check(((String) de.get("tooltip." + IndustryIds.MOD_ID + ".screw_press.bottle")).contains("1 Glasflasche pro Saatöl"));
    }

    // ---------------------------------------------------------------- belt curves

    /** Places belts with any facing; sneaking places a straight belt and changes nothing around it. */
    private static void placeAt(ShapeGrid g, int x, int z, int fx, int fz) {
        BeltShape.Shape shape = BeltShape.placed(g, x, 0, z, fx, fz);
        g.belts.put(ShapeGrid.key(x, 0, z), new BeltShape.Belt(fx, fz, shape));
        BeltShape.afterPlaced(g, x, 0, z, fx, fz);
    }

    private static void placeStraight(ShapeGrid g, int x, int z, int fx, int fz) {
        g.belts.put(ShapeGrid.key(x, 0, z), new BeltShape.Belt(fx, fz, BeltShape.Shape.FLAT));
    }

    private static void removeAt(ShapeGrid g, int x, int z) {
        BeltShape.Belt old = g.belts.remove(ShapeGrid.key(x, 0, z));
        BeltShape.afterRemoved(g, x, 0, z, old.fx(), old.fz());
    }

    /** Every order of building the given belts {x, z, fx, fz} gives the same shapes. */
    private static void everyOrder(int[][] belts, Map<String, BeltShape.Shape> expected) {
        int n = belts.length;
        int[] order = new int[n];
        for (int i = 0; i < n; i++) order[i] = i;
        permute(order, 0, belts, expected);
    }

    private static void permute(int[] order, int k, int[][] belts, Map<String, BeltShape.Shape> expected) {
        if (k == order.length) {
            ShapeGrid g = new ShapeGrid();
            for (int i : order) placeAt(g, belts[i][0], belts[i][1], belts[i][2], belts[i][3]);
            equal(expected.size(), g.belts.size());
            for (Map.Entry<String, BeltShape.Shape> entry : expected.entrySet()) {
                BeltShape.Belt belt = g.belts.get(entry.getKey());
                check(belt != null);
                equal(entry.getValue(), belt.shape());
            }
            curveConsistency(g);
            return;
        }
        for (int i = k; i < order.length; i++) {
            int t = order[k]; order[k] = order[i]; order[i] = t;
            permute(order, k + 1, belts, expected);
            t = order[k]; order[k] = order[i]; order[i] = t;
        }
    }

    /** In any finished layout the hand-over target of a belt is always a belt that rotation joins with it. */
    private static void curveConsistency(ShapeGrid g) {
        for (Map.Entry<String, BeltShape.Belt> entry : g.belts.entrySet()) {
            String[] c = entry.getKey().split(",");
            int x = Integer.parseInt(c[0]), y = Integer.parseInt(c[1]), z = Integer.parseInt(c[2]);
            BeltShape.Belt self = entry.getValue();
            int[] target = BeltShape.frontTarget(g, x, y, z, self);
            if (target == null) continue;
            BeltShape.Belt next = g.belt(target[0], target[1], target[2]);
            if (next == null) continue;
            check(RotationNetwork.beltsJoin(BeltShape.part(self.shape(), self.fx(), self.fz()),
                    BeltShape.part(next.shape(), next.fx(), next.fz()), target[0] - x, target[1] - y, target[2] - z));
        }
    }

    private static Map<String, BeltShape.Shape> shapes(Object... pairs) {
        Map<String, BeltShape.Shape> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], (BeltShape.Shape) pairs[i + 1]);
        return map;
    }

    /** What every level belt of a flat layout must be: the stateless rule {@link BeltShape#curveFor}. */
    private static void reshapedAsRule(ShapeGrid g) {
        for (Map.Entry<String, BeltShape.Belt> entry : g.belts.entrySet()) {
            String[] c = entry.getKey().split(",");
            BeltShape.Belt belt = entry.getValue();
            equal(BeltShape.curveFor(g, Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]), belt.fx(), belt.fz()),
                    belt.shape());
        }
        curveConsistency(g);
    }

    private static ShapeGrid copyOf(ShapeGrid g) {
        ShapeGrid copy = new ShapeGrid();
        copy.belts.putAll(g.belts);
        return copy;
    }

    private static int curvesSeen;
    private static int removalsChecked;

    /** Builds the layout in every order, checking the shapes after each placement; then removes it in every order. */
    private static void everyBuildAndTearDown(int[][] layout) {
        int n = layout.length;
        int[] order = new int[n];
        for (int i = 0; i < n; i++) order[i] = i;
        buildOrders(order, 0, layout);
    }

    private static void buildOrders(int[] order, int k, int[][] layout) {
        if (k == order.length) {
            ShapeGrid g = new ShapeGrid();
            for (int i : order) {
                placeAt(g, layout[i][0], layout[i][1], layout[i][2], layout[i][3]);
                reshapedAsRule(g);
            }
            for (BeltShape.Belt belt : g.belts.values()) if (belt.shape() != BeltShape.Shape.FLAT) curvesSeen++;
            tearDown(g);
            return;
        }
        for (int i = k; i < order.length; i++) {
            int t = order[k]; order[k] = order[i]; order[i] = t;
            buildOrders(order, k + 1, layout);
            t = order[k]; order[k] = order[i]; order[i] = t;
        }
    }

    /** Removes the belts of a built layout in every order; after each removal every shape follows the rule. */
    private static void tearDown(ShapeGrid g) {
        if (g.belts.isEmpty()) return;
        for (String key : new ArrayList<>(g.belts.keySet())) {
            ShapeGrid next = copyOf(g);
            String[] c = key.split(",");
            removeAt(next, Integer.parseInt(c[0]), Integer.parseInt(c[2]));
            reshapedAsRule(next);
            removalsChecked++;
            tearDown(next);
        }
    }

    /**
     * Placing and removing belts reshapes the curves around them in every order: layouts of belts (an L, an S, a T,
     * a loop of four, a straight line through a former corner, two corners in a row) are built in every order and
     * then taken apart in every order; after every single step each belt has exactly the shape the stateless rule
     * gives for the belts that point into it. Then a climbing slope ending at a belt, which only the cell in front
     * of the slope sees.
     */
    private static void beltReshaping() {
        BeltShape.Shape flat = BeltShape.Shape.FLAT, right = BeltShape.Shape.CURVE_RIGHT;
        int[][][] layouts = {
                {{0, 0, 1, 0}, {1, 0, 1, 0}, {2, 0, 0, 1}, {2, 1, 0, 1}, {2, 2, 0, 1}},                 // L
                {{0, 0, 1, 0}, {1, 0, 0, 1}, {1, 1, 1, 0}, {2, 1, 1, 0}},                               // S
                {{0, 0, 1, 0}, {2, 0, -1, 0}, {1, 0, 0, 1}, {1, 1, 0, 1}},                              // T
                {{0, 0, 1, 0}, {1, 0, 0, 1}, {1, 1, -1, 0}, {0, 1, 0, -1}},                             // loop of four
                {{0, 0, 1, 0}, {1, 0, 1, 0}, {2, 0, 1, 0}, {3, 0, 1, 0}, {2, -1, 0, 1}},                // line through a former corner
                {{0, 0, 1, 0}, {1, 0, 0, 1}, {1, 1, 0, 1}, {1, 2, 1, 0}, {2, 2, 0, -1}},                // two corners in a row
                {{1, 0, 0, 1}, {1, 1, 0, 1}, {0, 1, 1, 0}, {2, 1, -1, 0}, {1, 2, 0, 1}},                // a plus: feeders on both sides and behind
        };
        for (int[][] layout : layouts) everyBuildAndTearDown(layout);
        System.out.println("belt reshaping: " + curvesSeen + " curves in finished layouts, " + removalsChecked + " removals checked");
        check(curvesSeen > 100);
        check(removalsChecked > 1000);

        // The L, step by step: placing a belt behind the corner straightens it, removing that belt or the feeder
        // changes it back, and placing the feeder again after removing the one behind brings the curve back.
        ShapeGrid g = new ShapeGrid();
        placeAt(g, 0, 0, 1, 0);
        placeAt(g, 1, 0, 1, 0);
        placeAt(g, 2, 0, 0, 1);
        equal(right, g.at(2, 0, 0));
        placeAt(g, 2, -1, 0, 1);                                // behind the corner, travelling south into it
        equal(flat, g.at(2, 0, 0));
        placeAt(g, 3, 0, 1, 0);                                 // the line goes on through the former corner
        equal(flat, g.at(2, 0, 0));
        removeAt(g, 2, -1);
        equal(right, g.at(2, 0, 0));
        removeAt(g, 1, 0);                                       // the feeder goes: straight again
        equal(flat, g.at(2, 0, 0));
        placeAt(g, 1, 0, 1, 0);                                  // and back
        equal(right, g.at(2, 0, 0));

        // A climbing slope that ends at a belt feeds it from behind: while it does, a side feeder makes no curve;
        // when the slope is removed the belt turns into the curve its side feeder gives it.
        g = new ShapeGrid();
        g.belts.put(ShapeGrid.key(1, 1, 0), new BeltShape.Belt(1, 0, flat));
        g.belts.put(ShapeGrid.key(0, 0, 0), new BeltShape.Belt(1, 0, BeltShape.Shape.UP));
        g.belts.put(ShapeGrid.key(1, 1, 1), new BeltShape.Belt(0, -1, flat));
        equal(flat, BeltShape.curveFor(g, 1, 1, 0, 1, 0));
        g.belts.remove(ShapeGrid.key(0, 0, 0));
        BeltShape.afterRemoved(g, 0, 0, 0, 1, 0);
        equal(right, g.at(1, 1, 0));
        // The same from the other side: a level belt is placed under the climbing slope's end and the slope's end
        // belt (a curve now) is seen by a placed belt in front of the slope: the curve straightens.
        g.belts.put(ShapeGrid.key(0, 0, 0), new BeltShape.Belt(1, 0, BeltShape.Shape.UP));
        BeltShape.afterPlaced(g, 0, 0, 0, 1, 0);
        equal(flat, g.at(1, 1, 0));
    }

    private static final BeltShape.Shape FL = BeltShape.Shape.FLAT, UPS = BeltShape.Shape.UP, DNS = BeltShape.Shape.DOWN,
            CL = BeltShape.Shape.CURVE_LEFT, CR = BeltShape.Shape.CURVE_RIGHT;

    /** Every belt of a grid has the shape the stateless rule gives for the belts around it, and joins agree. */
    private static void slopeRule(ShapeGrid g) {
        for (Map.Entry<String, BeltShape.Belt> entry : g.belts.entrySet()) {
            String[] c = entry.getKey().split(",");
            BeltShape.Belt belt = entry.getValue();
            equal(BeltShape.placed(g, Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]), belt.fx(), belt.fz()),
                    belt.shape());
        }
        curveConsistency(g);
    }

    /**
     * Lines with slopes and curves meeting at the foot and the top of a slope, built in every order, in all four
     * directions and mirrored: each belt {x, y, z, fx, fz, shape}. After every placement and removal each belt has the
     * shape of the stateless rule; the finished layout has the listed shapes; every belt hands its items to the
     * next one of its chain (the list order) and rotation joins every such pair both ways.
     */
    private static void beltSlopeCurves() {
        Object[][][] chains = {
                {{0, 1, 0, 1, 0, FL}, {1, 0, 0, 1, 0, DNS}, {2, 0, 0, 1, 0, FL}},                              // flat, down, flat
                {{0, 1, 0, 1, 0, FL}, {1, 0, 0, 1, 0, DNS}, {2, 0, 0, 0, 1, CR}, {2, 0, 1, 0, 1, FL}},         // down, right turn at the foot
                {{0, 1, 0, 1, 0, FL}, {1, 0, 0, 1, 0, DNS}, {2, 0, 0, 0, -1, CL}, {2, 0, -1, 0, -1, FL}},      // down, left turn at the foot
                {{0, 0, 0, 1, 0, UPS}, {1, 1, 0, 1, 0, FL}, {2, 1, 0, 1, 0, FL}},                              // up, flat
                {{0, 0, 0, 1, 0, UPS}, {1, 1, 0, 0, -1, CL}, {1, 1, -1, 0, -1, FL}},                           // up, left turn at the top
                {{0, 0, 0, 1, 0, UPS}, {1, 1, 0, 0, 1, CR}, {1, 1, 1, 0, 1, FL}},                              // up, right turn at the top
                {{-1, 0, 0, 1, 0, FL}, {0, 0, 0, 1, 0, UPS}, {1, 1, 0, 0, -1, CL}, {1, 1, -1, 0, -1, FL}},     // flat, up, left turn
                {{0, 1, -1, 0, 1, FL}, {0, 1, 0, 1, 0, CL}, {1, 0, 0, 1, 0, DNS}, {2, 0, 0, 1, 0, FL}},        // curve, then down
                {{0, 0, -1, 0, 1, FL}, {0, 0, 0, 1, 0, CL}, {1, 0, 0, 1, 0, UPS}, {2, 1, 0, 1, 0, FL}},        // curve, then up
        };
        // A side belt feeding the foot or the top of a slope: the belt there is fed from behind and stays straight.
        Object[][][] merges = {
                {{0, 1, 0, 1, 0, FL}, {1, 0, 0, 1, 0, DNS}, {2, 0, 0, 1, 0, FL}, {2, 0, -1, 0, 1, FL}},
                {{0, 0, 0, 1, 0, UPS}, {1, 1, 0, 1, 0, FL}, {1, 1, -1, 0, 1, FL}},
        };
        int built = 0;
        for (boolean merge : new boolean[]{false, true}) {
            for (Object[][] chain : merge ? merges : chains) {
                for (int rot = 0; rot < 4; rot++) {
                    for (boolean mirror : new boolean[]{false, true}) {
                        int[][] cells = new int[chain.length][];
                        BeltShape.Shape[] shapes = new BeltShape.Shape[chain.length];
                        for (int i = 0; i < chain.length; i++) {
                            int[] v = new int[5];
                            for (int k = 0; k < 5; k++) v[k] = (Integer) chain[i][k];
                            for (int r = 0; r < rot; r++) {                     // quarter turn: (x, z) -> (-z, x)
                                int t = v[0]; v[0] = -v[2]; v[2] = t;
                                t = v[3]; v[3] = -v[4]; v[4] = t;
                            }
                            if (mirror) { v[2] = -v[2]; v[4] = -v[4]; }
                            cells[i] = v;
                            BeltShape.Shape sh = (BeltShape.Shape) chain[i][5];
                            if (mirror) sh = sh == CL ? CR : sh == CR ? CL : sh;
                            shapes[i] = sh;
                        }
                        int[] order = new int[cells.length];
                        for (int i = 0; i < order.length; i++) order[i] = i;
                        built += slopeOrders(order, 0, cells, shapes, merge);
                    }
                }
            }
        }
        System.out.println("belt slope curves: " + built + " build orders checked");
        check(built > 1000);
    }

    private static int slopeOrders(int[] order, int k, int[][] cells, BeltShape.Shape[] shapes, boolean merge) {
        if (k == order.length) {
            ShapeGrid g = new ShapeGrid();
            for (int i : order) {
                int[] v = cells[i];
                BeltShape.Shape shape = BeltShape.placed(g, v[0], v[1], v[2], v[3], v[4]);
                g.belts.put(ShapeGrid.key(v[0], v[1], v[2]), new BeltShape.Belt(v[3], v[4], shape));
                BeltShape.afterPlaced(g, v[0], v[1], v[2], v[3], v[4]);
                slopeRule(g);
            }
            for (int i = 0; i < cells.length; i++) {
                equal(shapes[i], g.at(cells[i][0], cells[i][1], cells[i][2]));
            }
            // Hand-over along the chain: every belt passes its items to the next one, and rotation joins both ways.
            int chainLength = merge ? cells.length - 1 : cells.length;
            for (int i = 0; i + 1 < chainLength; i++) {
                int[] a = cells[i], b = cells[i + 1];
                BeltShape.Belt self = g.belt(a[0], a[1], a[2]), next = g.belt(b[0], b[1], b[2]);
                int[] target = BeltShape.frontTarget(g, a[0], a[1], a[2], self);
                check(target != null && target[0] == b[0] && target[1] == b[1] && target[2] == b[2]);
                RotationNetwork.Part pa = BeltShape.part(self.shape(), self.fx(), self.fz());
                RotationNetwork.Part pb = BeltShape.part(next.shape(), next.fx(), next.fz());
                check(RotationNetwork.beltsJoin(pa, pb, b[0] - a[0], b[1] - a[1], b[2] - a[2]));
                check(RotationNetwork.beltsJoin(pb, pa, a[0] - b[0], a[1] - b[1], a[2] - b[2]));
            }
            // Taking it apart: in build order, in reverse, and every single belt from the finished layout.
            for (int mode = 0; mode < 2; mode++) {
                ShapeGrid h = copyOf(g);
                for (int n = 0; n < order.length; n++) {
                    int[] v = cells[order[mode == 0 ? n : order.length - 1 - n]];
                    h.belts.remove(ShapeGrid.key(v[0], v[1], v[2]));
                    BeltShape.afterRemoved(h, v[0], v[1], v[2], v[3], v[4]);
                    slopeRule(h);
                }
            }
            for (int[] v : cells) {
                ShapeGrid h = copyOf(g);
                h.belts.remove(ShapeGrid.key(v[0], v[1], v[2]));
                BeltShape.afterRemoved(h, v[0], v[1], v[2], v[3], v[4]);
                slopeRule(h);
            }
            return 1;
        }
        int total = 0;
        for (int i = k; i < order.length; i++) {
            int t = order[k]; order[k] = order[i]; order[i] = t;
            total += slopeOrders(order, k + 1, cells, shapes, merge);
            t = order[k]; order[k] = order[i]; order[i] = t;
        }
        return total;
    }

    private static void beltCurves() throws IOException {
        BeltShape.Shape flat = BeltShape.Shape.FLAT, left = BeltShape.Shape.CURVE_LEFT, right = BeltShape.Shape.CURVE_RIGHT;
        // An L: east, east, then south. The corner belt is fed from its west, travels south: right-hand turn.
        everyOrder(new int[][]{{0, 0, 1, 0}, {1, 0, 1, 0}, {2, 0, 0, 1}, {2, 1, 0, 1}, {2, 2, 0, 1}},
                shapes("0,0,0", flat, "1,0,0", flat, "2,0,0", right, "2,0,1", flat, "2,0,2", flat));
        // The same corner turning the other way (east, east, then north): left-hand turn.
        everyOrder(new int[][]{{0, 0, 1, 0}, {1, 0, 1, 0}, {2, 0, 0, -1}, {2, -1, 0, -1}},
                shapes("0,0,0", flat, "1,0,0", flat, "2,0,0", left, "2,0,-1", flat));
        // An S-bend: east, south for one belt, east again: a right turn, then a left turn.
        everyOrder(new int[][]{{0, 0, 1, 0}, {1, 0, 0, 1}, {1, 1, 1, 0}, {2, 1, 1, 0}},
                shapes("0,0,0", flat, "1,0,0", right, "1,0,1", left, "2,0,1", flat));
        // A T: two belts feed one from both sides, it stays straight (and merges, as before).
        everyOrder(new int[][]{{0, 0, 1, 0}, {2, 0, -1, 0}, {1, 0, 0, 1}, {1, 1, 0, 1}},
                shapes("0,0,0", flat, "2,0,0", flat, "1,0,0", flat, "1,0,1", flat));
        // A belt with a feeder behind and one beside stays straight too.
        everyOrder(new int[][]{{0, 0, 1, 0}, {1, 0, 1, 0}, {1, -1, 0, 1}},
                shapes("0,0,0", flat, "1,0,0", flat, "1,0,-1", flat));
        // A loop of four: every belt is a curve, whatever the order.
        everyOrder(new int[][]{{0, 0, 1, 0}, {1, 0, 0, 1}, {1, 1, -1, 0}, {0, 1, 0, -1}},
                shapes("0,0,0", right, "1,0,0", right, "1,0,1", right, "0,0,1", right));

        // Removing the feeder straightens the curve; its items stay (the shape changes, the cell does not).
        ShapeGrid g = new ShapeGrid();
        placeAt(g, 0, 0, 1, 0);
        placeAt(g, 1, 0, 0, 1);
        equal(right, g.at(1, 0, 0));
        removeAt(g, 0, 0);
        equal(flat, g.at(1, 0, 0));
        // A belt placed behind a curve straightens it; the curve comes back when that belt goes.
        placeAt(g, 0, 0, 1, 0);
        equal(right, g.at(1, 0, 0));
        placeAt(g, 1, -1, 0, 1);
        equal(flat, g.at(1, 0, 0));
        removeAt(g, 1, -1);
        equal(right, g.at(1, 0, 0));
        // Sneaking places a straight belt and changes nothing around: the corner stays flat until something
        // near it is placed or removed.
        g = new ShapeGrid();
        placeAt(g, 0, 0, 1, 0);
        placeStraight(g, 1, 0, 0, 1);
        equal(flat, g.at(1, 0, 0));
        // Slopes have priority: a belt that climbs never curves, whatever feeds it from the side.
        g = new ShapeGrid();
        placeAt(g, 1, 0, 1, 0);                                  // a flat belt on level 0 ...
        g.belts.put(ShapeGrid.key(2, 1, 0), new BeltShape.Belt(1, 0, flat));
        g.belts.put(ShapeGrid.key(1, 0, 1), new BeltShape.Belt(0, -1, flat));   // ... fed from the south side
        BeltShape.Shape climbing = BeltShape.placed(g, 1, 0, 0, 1, 0);
        equal(BeltShape.Shape.UP, climbing);
        // Items go exactly where rotation joins, for every pair of level shapes, facings and offsets.
        BeltShape.Shape[] all = BeltShape.Shape.values();
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (BeltShape.Shape mine : all) {
            for (int[] f : dirs) {
                for (BeltShape.Shape theirs : all) {
                    for (int[] g2 : dirs) {
                        for (int[] step : dirs) {
                            for (int dy = -1; dy <= 1; dy++) {
                                ShapeGrid grid = new ShapeGrid();
                                BeltShape.Belt self = new BeltShape.Belt(f[0], f[1], mine);
                                grid.belts.put("0,0,0", self);
                                grid.belts.put(ShapeGrid.key(step[0], dy, step[1]), new BeltShape.Belt(g2[0], g2[1], theirs));
                                int[] target = BeltShape.frontTarget(grid, 0, 0, 0, self);
                                if (target != null && grid.belt(target[0], target[1], target[2]) != null) {
                                    BeltShape.Belt other = grid.belt(target[0], target[1], target[2]);
                                    check(RotationNetwork.beltsJoin(BeltShape.part(mine, f[0], f[1]),
                                            BeltShape.part(theirs, other.fx(), other.fz()), target[0], target[1], target[2]));
                                }
                                // The rule is symmetric.
                                RotationNetwork.Part a = BeltShape.part(mine, f[0], f[1]);
                                RotationNetwork.Part b = BeltShape.part(theirs, g2[0], g2[1]);
                                equal(RotationNetwork.beltsJoin(a, b, step[0], dy, step[1]),
                                        RotationNetwork.beltsJoin(b, a, -step[0], -dy, -step[1]));
                            }
                        }
                    }
                }
            }
        }
        // A curve joins exactly its front and its feeding side, level, and nothing else.
        for (int[] f : dirs) {
            for (boolean leftTurn : new boolean[]{true, false}) {
                RotationNetwork.Part curve = RotationNetwork.Part.curve(f[0], f[1], leftTurn);
                int[] feeder = leftTurn ? new int[]{f[1], -f[0]} : new int[]{-f[1], f[0]};
                for (int[] step : dirs) {
                    boolean connects = (step[0] == f[0] && step[1] == f[1]) || (step[0] == feeder[0] && step[1] == feeder[1]);
                    equal(connects, RotationNetwork.beltsJoin(curve, RotationNetwork.Part.BELT, step[0], 0, step[1]));
                    equal(false, RotationNetwork.beltsJoin(curve, RotationNetwork.Part.BELT, step[0], 1, step[1]));
                }
                check(curve.belt());
                check(!RotationNetwork.beltsJoin(curve, RotationNetwork.Part.slope(1, 0), 1, 1, 0));
            }
        }
        throwsIae(() -> RotationNetwork.Part.curve(1, 1, true));

        // The rotation line follows the bend: source, shaft, east belts, a curve, south belts, a mill.
        Map<String, RotationNetwork.Part> cells = new HashMap<>();
        cells.put("0,0,0", RotationNetwork.Part.source(RotationNetwork.AXIS_X));
        cells.put("1,0,0", RotationNetwork.Part.shaft(RotationNetwork.AXIS_X));
        cells.put("2,0,0", RotationNetwork.Part.BELT);
        cells.put("3,0,0", RotationNetwork.Part.curve(0, 1, false));
        cells.put("3,0,1", RotationNetwork.Part.BELT);
        cells.put("3,0,2", RotationNetwork.Part.consumer(RotationNetwork.ANY_AXIS));
        RotationNetwork.Result result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 8, 0);
        equal(3, result.belts());
        equal(1, result.machines());
        equal(7, result.power(result.find(3, 0, 2)));
        // The same line with a belt sitting against the outside of the curve: not joined, not counted.
        cells.put("4,0,0", RotationNetwork.Part.BELT);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 8, 0);
        equal(3, result.belts());

        // Geometry: the arc starts at the feeding edge heading into the block, ends at the front edge heading
        // along the belt, and its tangent is continuous with the neighbours.
        for (int[] f : dirs) {
            for (int sign = -1; sign <= 1; sign += 2) {
                int sx = sign * f[1], sz = -sign * f[0];       // a side perpendicular to the facing
                double[] start = BeltCurve.point(0, f[0], f[1], sx, sz);
                double[] end = BeltCurve.point(1, f[0], f[1], sx, sz);
                equal((float) (0.5 * sx), (float) start[0], 1e-6f);
                equal((float) (0.5 * sz), (float) start[1], 1e-6f);
                equal((float) (0.5 * f[0]), (float) end[0], 1e-6f);
                equal((float) (0.5 * f[1]), (float) end[1], 1e-6f);
                double[] in = BeltCurve.heading(0, f[0], f[1], sx, sz);
                double[] out = BeltCurve.heading(1, f[0], f[1], sx, sz);
                equal((float) -sx, (float) in[0], 1e-6f);        // the feeder's direction: away from its side
                equal((float) -sz, (float) in[1], 1e-6f);
                equal((float) f[0], (float) out[0], 1e-6f);      // the belt's own direction
                equal((float) f[1], (float) out[1], 1e-6f);
                double last = -1;
                for (int i = 0; i <= 20; i++) {
                    double t = i / 20.0;
                    double[] p = BeltCurve.point(t, f[0], f[1], sx, sz);
                    double[] h = BeltCurve.heading(t, f[0], f[1], sx, sz);
                    equal(1.0f, (float) Math.hypot(h[0], h[1]), 1e-6f);
                    // Radius half a block round the corner, inside the block, moving the way it heads.
                    double cx = 0.5 * (sx + f[0]), cz = 0.5 * (sz + f[1]);
                    equal(0.5f, (float) Math.hypot(p[0] - cx, p[1] - cz), 1e-6f);
                    check(Math.abs(p[0]) <= 0.5 + 1e-9 && Math.abs(p[1]) <= 0.5 + 1e-9);
                    double[] ahead = BeltCurve.point(Math.min(1.0, t + 1e-4), f[0], f[1], sx, sz);
                    if (t < 1.0) check((ahead[0] - p[0]) * h[0] + (ahead[1] - p[1]) * h[1] > 0);
                    // The progress along the arc grows with t (distance from the start).
                    double travelled = Math.hypot(p[0] - start[0], p[1] - start[1]);
                    check(travelled >= last - 1e-9);
                    last = travelled;
                    double[] push = BeltCurve.pushDirection(p[0], p[1], f[0], f[1], sx, sz);
                    equal((float) h[0], (float) push[0], 1e-4f);
                    equal((float) h[1], (float) push[1], 1e-4f);
                }
            }
        }
        equal(0.0f, (float) BeltCurve.t(-5), 0.0f);
        equal(1.0f, (float) BeltCurve.t(5000), 0.0f);
        equal(0.5f, (float) BeltCurve.t(BeltTrack.MIDDLE), 0.0f);

        // Conservation along a curved line: 30 items in at the back of an L (east x3, curve, south x3) come out
        // at the far end exactly once each, in order, using the track rules and the hand-over positions of the
        // game (back of the belt behind, the feeder's edge on a curve, the middle on a plain side entry).
        ShapeGrid line = new ShapeGrid();
        int[][] cellsL = {{0, 0, 1, 0}, {1, 0, 1, 0}, {2, 0, 1, 0}, {3, 0, 0, 1}, {3, 1, 0, 1}, {3, 2, 0, 1}};
        for (int[] c : cellsL) placeAt(line, c[0], c[1], c[2], c[3]);
        equal(right, line.at(3, 0, 0));
        Map<String, BeltTrack<Integer>> tracks = new LinkedHashMap<>();
        for (int[] c : cellsL) tracks.put(ShapeGrid.key(c[0], 0, c[1]), new BeltTrack<>());
        int next = 0, out = 0, expectedOut = 0;
        for (int tick = 0; tick < 6000 && out < 30; tick++) {
            // From the front backwards, so a belt that hands on frees its place for the one behind it in one tick.
            List<int[]> reversed = new ArrayList<>(List.of(cellsL));
            java.util.Collections.reverse(reversed);
            for (int[] c : reversed) {
                BeltTrack<Integer> track = tracks.get(ShapeGrid.key(c[0], 0, c[1]));
                track.step(BeltTrack.SLOW);
                Integer front = track.front();
                if (front == null) continue;
                BeltShape.Belt self = line.belt(c[0], 0, c[1]);
                int[] target = BeltShape.frontTarget(line, c[0], 0, c[1], self);
                if (target == null) {
                    // the end of the line: a chest
                    track.removeFront();
                    equal(expectedOut++, front);
                    out++;
                    continue;
                }
                BeltTrack<Integer> into = tracks.get(ShapeGrid.key(target[0], target[1], target[2]));
                BeltShape.Belt there = line.belt(target[0], target[1], target[2]);
                boolean behind = there.fx() == self.fx() && there.fz() == self.fz();
                boolean feederEdge = there.shape() != BeltShape.Shape.FLAT && !behind;
                int position = behind || feederEdge ? BeltTrack.BACK : BeltTrack.MIDDLE;
                if (into.insert(front, position)) track.removeFront();
            }
            if (next < 30 && tracks.get("0,0,0").insert(next, BeltTrack.BACK)) next++;
        }
        equal(30, out);
        equal(30, next);
        for (BeltTrack<Integer> track : tracks.values()) check(track.isEmpty());

        // Blockstate: four facings times flat, up, down and the two curves.
        Map<String, Object> variants = object(object(json(ASSETS + "blockstates/belt.json")).get("variants"));
        equal(20, variants.size());
        String[] facings = {"north", "east", "south", "west"};
        double[] yaw = {0, 90, 180, 270};
        for (int i = 0; i < 4; i++) {
            Map<String, Object> l = object(variants.get("facing=" + facings[i] + ",slope=curve_left"));
            Map<String, Object> r = object(variants.get("facing=" + facings[i] + ",slope=curve_right"));
            equal(IndustryIds.id("block/belt_curve_left"), l.get("model"));
            equal(IndustryIds.id("block/belt_curve_right"), r.get("model"));
            equal(yaw[i] == 0 ? null : (Object) yaw[i], l.get("y"));
            equal(yaw[i] == 0 ? null : (Object) yaw[i], r.get("y"));
        }
        for (String side : new String[]{"left", "right"}) {
            Map<String, Object> model = object(json(ASSETS + "models/block/belt_curve_" + side + ".json"));
            check(object(model.get("textures")).containsKey("particle"));
            List<Object> elements = list(model.get("elements"));
            check(elements.size() > 20 && elements.size() < 200);
            for (Object raw : elements) {
                Map<String, Object> element = object(raw);
                List<Object> from = list(element.get("from")), to = list(element.get("to"));
                for (int axis = 0; axis < 3; axis++) {
                    double a = ((Number) from.get(axis)).doubleValue(), b = ((Number) to.get(axis)).doubleValue();
                    check(a >= 0 && b <= 16 && a < b);
                }
                check(((Number) to.get(1)).doubleValue() <= 7);              // as high as the flat belt's rails
            }
        }
    }

    // ---------------------------------------------------------------- reduction gear

    /** Stage arithmetic: force, speed cap, spin scale; the machine side of a gear. */
    private static void gearStageRules() {
        equal(0, GearStage.force(0, 1));
        equal(0, GearStage.force(-4, 1));
        equal(4, GearStage.force(4, 0));
        equal(8, GearStage.force(4, 1));
        equal(16, GearStage.force(4, 2));
        equal(2, GearStage.force(4, -1));
        equal(1, GearStage.force(4, -2));
        equal(1, GearStage.force(1, -2));                  // a power above zero never rounds down to nothing
        equal(256, GearStage.force(RotationNetwork.MAX_POWER, 99));   // the stage is clamped
        equal(2, GearStage.MAX_STAGE);
        equal(-2, GearStage.clamp(-9));
        equal(2, GearStage.clamp(9));
        equal(MillState.MAX_SPEED, GearStage.speedCap(0));
        equal(MillState.MAX_SPEED, GearStage.speedCap(-2));
        equal(2, GearStage.speedCap(1));
        equal(1, GearStage.speedCap(2));
        // The work rate is what the real power gives, within the cap: a reduction never makes anything faster.
        for (int power = 0; power <= RotationNetwork.MAX_POWER; power++) {
            for (int stage = -3; stage <= 3; stage++) {
                int speed = GearStage.speedFor(power, stage);
                check(speed >= 1 && speed <= MillState.speedFor(power));
                check(speed <= GearStage.speedCap(stage));
                if (stage <= 0) equal(MillState.speedFor(power), speed);
                // Force never decreases with the stage and equals the power at stage 0.
                check(GearStage.force(power, stage) >= GearStage.force(power, stage - 1));
                if (stage == 0) equal(power, GearStage.force(power, 0));
            }
        }
        equal(1, GearStage.speedFor(4, 1));
        equal(2, GearStage.speedFor(8, 1));
        equal(2, GearStage.speedFor(16, 1));
        equal(1, GearStage.speedFor(16, 2));
        equal(MillState.MAX_SPEED, GearStage.speedFor(16, 0));
        equal(1.0f, GearStage.spinScale(0), 0.0f);
        equal(0.5f, GearStage.spinScale(1), 0.0f);
        equal(0.25f, GearStage.spinScale(2), 0.0f);
        equal(2.0f, GearStage.spinScale(-1), 0.0f);
        equal(4.0f, GearStage.spinScale(-2), 0.0f);
        // Behind a gear a shaft turns at the changed speed, never above today's maximum.
        equal(SpinMotion.speedFor(8), SpinMotion.speedFor(8, 0), 0.0f);
        equal(SpinMotion.speedFor(8) * 0.5f, SpinMotion.speedFor(8, 1), 1.0e-6f);
        equal(SpinMotion.MAX_SPEED, SpinMotion.speedFor(32, -2), 0.0f);
        equal(0.0f, SpinMotion.speedFor(0, 1), 0.0f);
        equal(15, PowerGauge.rpm(8, 1));
        equal(30, PowerGauge.rpm(8, 0));
        equal(PowerGauge.rpm(8), PowerGauge.rpm(8, 0));
        // The press thresholds are checked against the force: 4 starts nothing alone, 4 behind a reduction does.
        int min = MachinePower.SCREW_PRESS_MIN;
        equal(0, MillState.acceptedPower(GearStage.force(4, 0), min));
        equal(8, MillState.acceptedPower(GearStage.force(4, 1), min));
        equal(0, MillState.acceptedPower(GearStage.force(8, -1), min));
        equal(16, MillState.acceptedPower(GearStage.force(4, 2), min));
        equal(1, MillState.acceptedPower(GearStage.force(1, -2), 0));      // a mill still takes any power
        // The model poses: a table the blockstate file must agree with (checked in gearResources).
        equal(0, GearPose.stateX("up"));
        equal(180, GearPose.stateX("down"));
        for (String facing : new String[]{"north", "east", "south", "west"}) equal(90, GearPose.stateX(facing));
        equal(0, GearPose.stateY("north"));
        equal(90, GearPose.stateY("east"));
        equal(180, GearPose.stateY("south"));
        equal(270, GearPose.stateY("west"));
        equal(0, GearPose.stateY("up"));
    }

    private static int outStage(RotationNetwork.Part part, int stage, int sign) {
        return part.kind() == RotationNetwork.Kind.GEAR && sign == part.big() ? stage + 1 : stage;
    }

    private static int inStage(RotationNetwork.Part part, int stage, int sign) {
        return part.kind() == RotationNetwork.Kind.GEAR && -sign == part.big() ? stage - 1 : stage;
    }

    /** Gears in a network: stages, the limit, conflicts, loops, conservation and independence of the walk order. */
    private static void gearNetwork() {
        final int X = RotationNetwork.AXIS_X;
        final int Y = RotationNetwork.AXIS_Y;
        final int Z = RotationNetwork.AXIS_Z;
        RotationNetwork.Part shaftX = RotationNetwork.Part.shaft(X);
        RotationNetwork.Part any = RotationNetwork.Part.consumer(RotationNetwork.ANY_AXIS);
        RotationNetwork.Part up = RotationNetwork.Part.gear(X, 1);       // big wheel on the +X side
        RotationNetwork.Part down = RotationNetwork.Part.gear(X, -1);    // big wheel on the -X side
        equal(RotationNetwork.Kind.GEAR, up.kind());
        equal(1, up.big());
        equal(-1, down.big());
        equal(0, shaftX.big());
        throwsIae(() -> RotationNetwork.Part.gear(RotationNetwork.ANY_AXIS, 1));
        throwsIae(() -> RotationNetwork.Part.gear(X, 0));
        throwsIae(() -> RotationNetwork.Part.gear(X, 2));
        throwsIae(() -> new RotationNetwork.Part(RotationNetwork.Kind.GEAR, X));
        throwsIae(() -> new RotationNetwork.Part(RotationNetwork.Kind.SHAFT, X, 1));
        check(!up.equals(down));

        // Source, shaft, gear (big wheel ahead), shaft, machine: the machine is one stage up, the power unchanged.
        Map<String, RotationNetwork.Part> cells = new HashMap<>();
        cells.put("0,0,0", RotationNetwork.Part.source(X));
        cells.put("1,0,0", shaftX);
        cells.put("2,0,0", up);
        cells.put("3,0,0", shaftX);
        cells.put("4,0,0", RotationNetwork.Part.consumer(X));
        RotationNetwork.Result result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 4, 0);
        equal(0, result.gear(0));
        equal(0, result.gear(result.find(1, 0, 0)));
        equal(0, result.gear(result.find(2, 0, 0)));     // a gear carries the stage of its small side
        equal(1, result.gear(result.find(3, 0, 0)));
        equal(1, result.gear(result.find(4, 0, 0)));
        equal(4, result.power(result.find(4, 0, 0)));    // power passes through unchanged
        equal(4, result.delivered());
        check(!result.conflict() && !result.limited());
        equal(8, GearStage.force(result.power(result.find(4, 0, 0)), result.gear(result.find(4, 0, 0))));
        // The gear the other way round: the same line, force halved.
        cells.put("2,0,0", down);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 4, 0);
        equal(-1, result.gear(result.find(4, 0, 0)));
        equal(4, result.delivered());
        equal(2, GearStage.force(4, -1));
        // Down then up: net zero.
        cells.put("2,0,0", up);
        cells.put("3,0,0", down);
        cells.put("4,0,0", shaftX);
        cells.put("5,0,0", RotationNetwork.Part.consumer(X));
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 4, 0);
        equal(0, result.gear(result.find(5, 0, 0)));
        equal(0, result.gear(result.find(3, 0, 0)));      // entered at its big wheel: one down again
        equal(0, result.gear(result.find(4, 0, 0)));
        equal(4, result.delivered());
        // The limit: two gears in a row are the most; a third passes nothing on and the line says so.
        cells.clear();
        cells.put("0,0,0", RotationNetwork.Part.source(X));
        cells.put("1,0,0", up);
        cells.put("2,0,0", up);
        cells.put("3,0,0", shaftX);
        cells.put("4,0,0", RotationNetwork.Part.consumer(X));
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 4, 0);
        equal(2, result.gear(result.find(4, 0, 0)));
        equal(4, result.delivered());
        check(!result.limited());
        cells.put("3,0,0", up);
        cells.put("4,0,0", shaftX);
        cells.put("5,0,0", RotationNetwork.Part.consumer(X));
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 4, 0);
        check(result.limited() && !result.conflict());
        check(result.overLimit(result.find(3, 0, 0)));
        equal(-1, result.find(4, 0, 0));                  // nothing behind the third gear is reached
        equal(0, result.delivered());
        check(!result.overLimit(result.find(2, 0, 0)));
        // The same on the minus side: three gears the other way round.
        cells.put("1,0,0", down);
        cells.put("2,0,0", down);
        cells.put("3,0,0", down);
        check(RotationNetwork.evaluate(grid(cells), 0, 0, 0, 4, 0).limited());
        // A source in the middle with a reduction either side: entering a gear at its big wheel steps down.
        cells.clear();
        cells.put("0,0,0", RotationNetwork.Part.source(X));
        cells.put("1,0,0", RotationNetwork.Part.gear(X, -1));     // big wheel faces the source: entered at the big side
        cells.put("2,0,0", RotationNetwork.Part.consumer(X));
        cells.put("-1,0,0", RotationNetwork.Part.gear(X, -1));    // big wheel leads away: a reduction
        cells.put("-2,0,0", RotationNetwork.Part.consumer(X));
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 8, 0);
        equal(-1, result.gear(result.find(2, 0, 0)));
        equal(1, result.gear(result.find(-2, 0, 0)));
        equal(8, result.delivered());
        equal(4, result.power(result.find(2, 0, 0)) );
        // A gear is a shaft along its own axis only: it does not join across.
        cells.clear();
        cells.put("0,0,0", RotationNetwork.Part.source(X));
        cells.put("1,0,0", RotationNetwork.Part.gear(Z, 1));
        cells.put("2,0,0", RotationNetwork.Part.consumer(X));
        equal(0, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 4, 0).delivered());
        // Gearboxes and belts carry the stage on; belts do not change what they run at.
        cells.clear();
        cells.put("0,0,0", RotationNetwork.Part.source(X));
        cells.put("1,0,0", up);
        cells.put("2,0,0", RotationNetwork.Part.GEARBOX);
        cells.put("2,0,1", RotationNetwork.Part.shaft(Z));
        cells.put("2,0,2", RotationNetwork.Part.consumer(Z));
        cells.put("3,0,0", RotationNetwork.Part.BELT);
        cells.put("4,0,0", any);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 8, 0);
        equal(1, result.gear(result.find(2, 0, 2)));
        equal(1, result.gear(result.find(3, 0, 0)));
        equal(1, result.gear(result.find(4, 0, 0)));
        check(result.delivered() <= 8 && result.lineCharge() >= 1);
        RotationNetwork.Result plain = RotationNetwork.evaluate(grid(withoutGear(cells, "1,0,0")), 0, 0, 0, 8, 0);
        equal(plain.power(plain.find(3, 0, 0)), result.power(result.find(3, 0, 0)));   // the belt's run level ignores the stage
        equal(plain.delivered(), result.delivered());

        // Conflicts. A ring of gearboxes and shafts: without a gear it is fine ...
        cells.clear();
        String[] ring = {"1,0,0", "2,0,1", "1,0,2", "0,0,1"};
        cells.put("0,0,0", RotationNetwork.Part.GEARBOX);
        cells.put("2,0,0", RotationNetwork.Part.GEARBOX);
        cells.put("2,0,2", RotationNetwork.Part.GEARBOX);
        cells.put("0,0,2", RotationNetwork.Part.GEARBOX);
        cells.put(ring[0], shaftX);
        cells.put(ring[1], RotationNetwork.Part.shaft(Z));
        cells.put(ring[2], shaftX);
        cells.put(ring[3], RotationNetwork.Part.shaft(Z));
        cells.put("0,1,2", any);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 6, 0);
        check(!result.conflict());
        equal(6, result.delivered());
        // ... one gear in the ring contradicts itself: that evaluation delivers nothing at all.
        cells.put(ring[0], up);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 6, 0);
        check(result.conflict());
        equal(0, result.delivered());
        for (int node = 0; node < result.count(); node++) equal(0, result.power(node));
        // The conflict does not depend on where the walk starts or on the order it runs in.
        for (String start : new String[]{"0,0,0", "2,0,0", "2,0,2", "0,0,2"}) {
            String[] p = start.split(",");
            check(RotationNetwork.evaluate(grid(cells), Integer.parseInt(p[0]), 0, Integer.parseInt(p[2]), 6, 3).conflict());
        }
        // A second gear that undoes the first, on the opposite side of the ring, is consistent again.
        cells.put(ring[2], up);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 6, 0);
        check(!result.conflict());
        equal(6, result.delivered());
        equal(0, result.gear(result.find(0, 1, 2)));
        // Two gears the same way round in the ring: a conflict again.
        cells.put(ring[2], down);
        check(RotationNetwork.evaluate(grid(cells), 0, 0, 0, 6, 0).conflict());
        // A machine reached on two paths at different stages is a conflict as well ...
        cells.clear();
        cells.put("0,0,0", RotationNetwork.Part.GEARBOX);
        cells.put("1,0,0", up);
        cells.put("2,0,0", any);
        cells.put("0,0,1", RotationNetwork.Part.shaft(Z));
        cells.put("0,0,2", RotationNetwork.Part.GEARBOX);
        cells.put("1,0,2", shaftX);
        cells.put("2,0,2", RotationNetwork.Part.GEARBOX);
        cells.put("2,0,1", RotationNetwork.Part.shaft(Z));
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 6, 0);
        check(result.conflict());
        equal(0, result.delivered());
        // ... and fine when the other path has a gear of its own that agrees.
        cells.put("1,0,2", up);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 6, 0);
        check(!result.conflict());
        equal(6, result.delivered());
        equal(1, result.gear(result.find(2, 0, 0)));

        gearFuzz();
    }

    private static Map<String, RotationNetwork.Part> withoutGear(Map<String, RotationNetwork.Part> cells, String key) {
        Map<String, RotationNetwork.Part> copy = new HashMap<>(cells);
        copy.put(key, RotationNetwork.Part.shaft(RotationNetwork.AXIS_X));
        return copy;
    }

    /**
     * Random networks with gears: delivered power never exceeds the supply, stages stay within the limit, every
     * joined pair of cells agrees on the stage (or the evaluation is a conflict and delivers nothing), the result
     * is deterministic, a mirrored world gives the same conflict, limit and stages, and the conflict does not
     * depend on which cell the walk starts from.
     */
    private static void gearFuzz() {
        Random random = new Random(20261220L);
        int conflicts = 0;
        int limited = 0;
        int withGears = 0;
        for (int round = 0; round < 6000; round++) {
            Map<String, RotationNetwork.Part> cells = new HashMap<>();
            int sx = 4, sy = 2, sz = 4;
            for (int x = 0; x < sx; x++) {
                for (int y = 0; y < sy; y++) {
                    for (int z = 0; z < sz; z++) {
                        if (x == 0 && y == 0 && z == 0) continue;
                        // Every other world is dense: no empty cells, mostly gears and gearboxes (loops, limits, conflicts).
                        int pick = round % 2 == 0 ? random.nextInt(12) : 9 + random.nextInt(8);
                        RotationNetwork.Part part = switch (pick) {
                            case 0, 1, 2 -> RotationNetwork.Part.shaft(random.nextInt(3));
                            case 3, 4 -> RotationNetwork.Part.GEARBOX;
                            case 5, 6, 7 -> RotationNetwork.Part.gear(random.nextInt(3), random.nextBoolean() ? 1 : -1);
                            case 8, 16 -> RotationNetwork.Part.consumer(random.nextBoolean() ? RotationNetwork.ANY_AXIS : random.nextInt(3));
                            case 9 -> null;
                            case 10, 11 -> RotationNetwork.Part.GEARBOX;
                            case 12, 13, 14, 15 -> RotationNetwork.Part.gear(random.nextInt(3), random.nextBoolean() ? 1 : -1);
                            default -> null;
                        };
                        if (part != null) cells.put(x + "," + y + "," + z, part);
                    }
                }
            }
            cells.put("0,0,0", random.nextBoolean() ? RotationNetwork.Part.GEARBOX : RotationNetwork.Part.source(random.nextInt(3)));
            int supply = random.nextInt(RotationNetwork.MAX_POWER + 1);
            int turn = random.nextInt(50);
            RotationNetwork.Result result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, supply, turn);
            int gears = 0;
            for (int node = 0; node < result.count(); node++) {
                if (result.kind(node) == RotationNetwork.Kind.GEAR) gears++;
                check(result.power(node) >= 0 && result.power(node) <= supply);
            }
            if (gears > 0) withGears++;
            check(result.delivered() <= supply);
            equal(0, result.gear(0));
            if (result.conflict()) {
                conflicts++;
                equal(0, result.delivered());
                for (int node = 0; node < result.count(); node++) equal(0, result.power(node));
            } else if (result.machines() > 0 && result.belts() == 0) {
                equal(supply, result.delivered());
            } else if (result.machines() == 0) {
                equal(0, result.delivered());
            }
            if (result.limited()) limited++;
            for (int node = 0; node < result.count(); node++) {
                RotationNetwork.Part part = cells.get(result.x(node) + "," + result.y(node) + "," + result.z(node));
                if (result.overLimit(node)) {
                    check(part.kind() == RotationNetwork.Kind.GEAR && result.limited());
                } else {
                    check(Math.abs(result.gear(node)) <= GearStage.MAX_STAGE);
                    if (part.kind() == RotationNetwork.Kind.GEAR) {
                        check(result.gear(node) + 1 <= GearStage.MAX_STAGE && result.gear(node) >= -GearStage.MAX_STAGE);
                    }
                }
            }
            if (!result.conflict() && !result.truncated()) {
                // Every cell the walk expanded agrees with all its visited neighbours.
                for (int node = 0; node < result.count(); node++) {
                    if (result.overLimit(node)) continue;
                    RotationNetwork.Part part = cells.get(result.x(node) + "," + result.y(node) + "," + result.z(node));
                    if (part.kind() == RotationNetwork.Kind.CONSUMER) continue;
                    for (int axis = 0; axis < 3; axis++) {
                        if (!(part.kind() == RotationNetwork.Kind.GEARBOX || part.axis() == axis)) continue;
                        for (int sign = -1; sign <= 1; sign += 2) {
                            int nx = result.x(node) + (axis == 0 ? sign : 0);
                            int ny = result.y(node) + (axis == 1 ? sign : 0);
                            int nz = result.z(node) + (axis == 2 ? sign : 0);
                            int other = result.find(nx, ny, nz);
                            if (other < 0) continue;
                            RotationNetwork.Part neighbour = cells.get(nx + "," + ny + "," + nz);
                            boolean joins = neighbour.kind() == RotationNetwork.Kind.CONSUMER
                                    ? neighbour.axis() == RotationNetwork.ANY_AXIS || neighbour.axis() == axis
                                    : neighbour.kind() == RotationNetwork.Kind.GEARBOX || neighbour.axis() == axis;
                            if (!joins) continue;
                            equal(inStage(neighbour, outStage(part, result.gear(node), sign), sign), result.gear(other));
                        }
                    }
                }
            }
            // Deterministic: the same world and turn give the same numbers.
            RotationNetwork.Result again = RotationNetwork.evaluate(grid(cells), 0, 0, 0, supply, turn);
            equal(result.count(), again.count());
            equal(result.conflict(), again.conflict());
            equal(result.limited(), again.limited());
            for (int node = 0; node < result.count(); node++) {
                equal(result.x(node), again.x(node));
                equal(result.power(node), again.power(node));
                equal(result.gear(node), again.gear(node));
            }
            // Mirrored along X: the walk meets its neighbours in the opposite order and finds the same things.
            Map<String, RotationNetwork.Part> mirror = new HashMap<>();
            for (Map.Entry<String, RotationNetwork.Part> entry : cells.entrySet()) {
                String[] p = entry.getKey().split(",");
                RotationNetwork.Part part = entry.getValue();
                if (part.kind() == RotationNetwork.Kind.GEAR && part.axis() == RotationNetwork.AXIS_X) {
                    part = RotationNetwork.Part.gear(RotationNetwork.AXIS_X, -part.big());
                }
                mirror.put((-Integer.parseInt(p[0])) + "," + p[1] + "," + p[2], part);
            }
            RotationNetwork.Result mirrored = RotationNetwork.evaluate(grid(mirror), 0, 0, 0, supply, turn);
            equal(result.conflict(), mirrored.conflict());
            equal(result.limited(), mirrored.limited());
            equal(result.count(), mirrored.count());
            if (!result.conflict() && !result.truncated()) {
                for (int node = 0; node < result.count(); node++) {
                    int twin = mirrored.find(-result.x(node), result.y(node), result.z(node));
                    check(twin >= 0);
                    equal(result.gear(node), mirrored.gear(twin));
                }
            }
            // The conflict belongs to the network, not to the cell the walk starts from.
            if (!result.limited() && !result.truncated() && result.count() > 1) {
                int pick = 1 + random.nextInt(result.count() - 1);
                if (result.kind(pick) != RotationNetwork.Kind.CONSUMER) {
                    RotationNetwork.Result other = RotationNetwork.evaluate(grid(cells), result.x(pick), result.y(pick),
                            result.z(pick), supply, turn);
                    if (!other.limited() && !other.truncated()) equal(result.conflict(), other.conflict());
                }
            }
        }
        System.out.println("gear fuzz: conflicts=" + conflicts + " limited=" + limited + " withGears=" + withGears);
        check(conflicts > 100 && limited > 20 && withGears > 1000);
    }

    /** What leases say about gears: stages, conflicts, mismatches, the limit; and the numbers a machine and the gauge read. */
    private static void gearIntake() {
        RotationIntake intake = new RotationIntake();
        // No gear: stage 0, force is the power.
        intake.offer(1L, 4, 0, 30, new RotationIntake.Line(4, 1, 0, 0, 0));
        equal(4, intake.rate(1));
        equal(0, intake.lastStage());
        equal(4, intake.lastForce());
        // One reduction: the same power, double the force.
        intake.offer(1L, 4, 0, 30, new RotationIntake.Line(4, 1, 0, 0, 0).at(1));
        equal(4, intake.rate(1));
        equal(1, intake.lastStage());
        equal(8, intake.lastForce());
        check(!intake.jammed(1));
        // Two leases at the same stage add up; at different stages they cancel and the part is jammed.
        intake.offer(2L, 6, 0, 30, new RotationIntake.Line(6, 1, 0, 0, 0).at(1));
        equal(10, intake.rate(1));
        equal(20, intake.lastForce());
        intake.offer(2L, 6, 0, 30, new RotationIntake.Line(6, 1, 0, 0, 0).at(0));
        equal(0, intake.rate(1));
        equal(0, intake.lastForce());
        check(intake.jammed(1));
        // Once one expires the other works alone again.
        intake.clear();
        intake.offer(1L, 4, 0, 30, new RotationIntake.Line(4, 1, 0, 0, 0).at(1));
        intake.offer(2L, 6, 20, 30, new RotationIntake.Line(6, 1, 0, 0, 0));
        equal(0, intake.rate(25));
        check(intake.jammed(25));
        equal(6, intake.rate(35));
        equal(0, intake.lastStage());
        check(!intake.jammed(35));
        intake.clear();
        // A lease that reports a conflict counts for nothing, but says why.
        intake.offer(1L, 1, 0, 30, new RotationIntake.Line(8, 1, 0, 0, 0, 1, 0, 0, true, false));
        equal(0, intake.rate(1));
        check(intake.jammed(1));
        check(intake.sources(1) == 1);
        // Another source that is fine keeps the part turning; the conflict is still reported.
        intake.offer(2L, 4, 0, 30, new RotationIntake.Line(4, 1, 0, 0, 0));
        equal(4, intake.rate(1));
        check(intake.jammed(1));
        intake.clear();
        // The limit flag.
        check(!intake.gearLimit(1));
        intake.offer(1L, 4, 0, 30, new RotationIntake.Line(4, 1, 0, 0, 0, 1, 0, 0, false, true));
        check(intake.gearLimit(1));
        check(!intake.gearLimit(31));                                    // expired with its lease
        // Clamping: a forged stage is brought into range.
        RotationIntake.Line wild = new RotationIntake.Line(4, 1, 0, 9999, 9999, 1, 99, -99, false, false);
        equal(2, wild.gear());
        equal(-2, wild.unmetGear());
        check(wild.unmetNeed() <= RotationNetwork.MAX_POWER * 4);
        equal(-1, wild.at(-1).gear());
        equal(2, wild.at(7).gear());

        // The gauge: the needle and the red mark read the force; the text knows power, force and stage.
        intake.clear();
        intake.offer(1L, 4, 0, 30, new RotationIntake.Line(4, 1, 0, 0, 0).at(1));
        PowerGauge.Reading reading = PowerGauge.Reading.of(intake, 1);
        equal(4, reading.power());
        equal(1, reading.gear());
        equal(8, reading.force());
        equal(PowerGauge.needleAngle(8), reading.needleAngle(), 0.0f);
        equal(PowerGauge.needleAngle(MachinePower.SCREW_PRESS_NORMAL), reading.needleAngle(), 0.0f);   // the end of the red zone
        equal(PowerGauge.rpm(4, 1), reading.rpm());
        check(reading.rpm() < PowerGauge.rpm(4));
        equal(1, reading.rotationUnits());                                // work rate: what the power gives
        PowerGauge.Reading plain = new PowerGauge.Reading(4, 1, 1);
        equal(4, plain.force());
        equal(PowerGauge.needleAngle(4), plain.needleAngle(), 0.0f);
        equal(-2, new PowerGauge.Reading(4, 1, 1, 0, 0, 0, -9, 0, false, false).gear());
        equal(1, new PowerGauge.Reading(4, 1, 1, 0, 0, 0, -9, 0, false, false).force());
        check(new PowerGauge.Reading(4, 1, 1, 0, 6, 4, 1, 1, false, false).unmet());
        // A needle follows the force.
        PowerGauge.Needle needle = new PowerGauge.Needle();
        needle.setPower(reading.force());
        equal(PowerGauge.needleAngle(8), needle.target(), 0.0f);
        // A machine below its minimum behind a gear: force and gear are the words.
        StatusFacts facts = new StatusFacts(4, 6, 4, 1, 0, 4, 0, 0, -1, 8);
        equal(-1, facts.gear());
        equal(8, facts.power());
        equal(4, facts.got());
        equal(0, new StatusFacts(1, 2, 3, 4, 5, 6, 7).gear());
        equal(1, new StatusFacts(1, 2, 3, 4, 5, 6, 7).power());
    }

    /** A press at a gear stage, as the block entity runs it: oil made in a number of ticks. */
    private static int pressOil(int power, int stage, int ticks) {
        MillState press = new MillState();
        RotationIntake intake = new RotationIntake();
        int oil = 0;
        int min = MachinePower.SCREW_PRESS_MIN;
        for (int tick = 0; tick < ticks; tick++) {
            if (tick % 20 == 0) intake.offer(1L, power, tick, 30, new RotationIntake.Line(power, 1, 0, 0, 0).at(stage));
            if (press.inputCount() < 8) press.insert(WHEAT_SEEDS, 8, PRESS);
            if (press.vesselCount() < 8) press.insertVessel(BOTTLE, 8, PRESS);
            int delivered = intake.draw(tick);
            int accepted = MillState.acceptedPower(intake.lastForce(), min);
            if (accepted == 0) delivered = 0;
            press.addRotation(delivered);
            press.advance(PRESS, accepted > 0 ? GearStage.speedFor(intake.lastRate(), intake.lastStage()) : 1);
            oil += press.takeOutput().count();
            press.takeExtra(MillState.MAX_STACK);          // the press cake, so it never blocks the by-product slot
        }
        return oil;
    }

    /** The owner's numbers: what a press does at 4, 8 and 16 power at each stage, and that nothing is created. */
    private static void gearPress() {
        int work = PRESS.find(WHEAT_SEEDS).orElseThrow().workRequired();
        int ticks = work * 40;
        equal(0, pressOil(4, 0, ticks));                          // motor 4: too slow
        int slow = pressOil(4, 1, ticks);                         // motor 4 behind a reduction: runs slow
        check(slow >= 38 && slow <= 40);                          // one work step per tick
        equal(0, pressOil(4, -1, ticks));                         // the gear flipped: too slow again
        equal(0, pressOil(8, -1, ticks));                         // force 4
        equal(0, pressOil(4, -2, ticks));
        int normal = pressOil(8, 0, ticks);                       // two steps per tick
        check(normal >= 78 && normal <= 80);
        equal(normal, pressOil(8, 1, ticks));                     // behind a reduction the cap is 2: the same
        check(pressOil(16, 0, ticks) >= 4 * 40 - 2);              // fast: four steps
        int capped = pressOil(16, 1, ticks);
        check(capped >= 78 && capped <= 80);                      // cap 4 >> 1 = 2
        int slowest = pressOil(16, 2, ticks);
        check(slowest >= 38 && slowest <= 40);                    // cap 4 >> 2 = 1
        // A reduction never makes a machine faster than its power does at stage 0.
        for (int power = 1; power <= 32; power++) {
            for (int stage = 0; stage <= 2; stage++) check(pressOil(power, stage, 200) <= pressOil(power, 0, 200) + 1
                    || pressOil(power, 0, 200) == 0);
        }
        // Statuses: the press says too slow with force, running behind a gear.
        int min = MachinePower.SCREW_PRESS_MIN;
        MillState press = new MillState();
        press.insert(WHEAT_SEEDS, 4, PRESS);
        press.insertVessel(BOTTLE, 2, PRESS);
        equal(MachineStatus.TOO_SLOW, press.status(PRESS, GearStage.force(4, 0), min));
        equal(MachineStatus.RUNNING, press.status(PRESS, GearStage.force(4, 1), min));
        equal(MachineStatus.TOO_SLOW, press.status(PRESS, GearStage.force(4, -1), min));
        equal(MachineStatus.NO_ROTATION, press.status(PRESS, GearStage.force(0, 1), min));
    }

    /** Files and texts of the reduction gear. */
    private static void gearResources() throws IOException {
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        String p = IndustryIds.MOD_ID;
        int[][] counts = {{10, 0}, {3, 0}, {7, 0}, {2, 0}, {0, 0}, {0, 0}};
        String[] keys = {"message." + p + ".power_gauge.reading.gear", "message." + p + ".power_gauge.unmet.gear",
                "status." + p + ".too_slow.gear", "status." + p + ".too_slow.gear.short", "status." + p + ".gear_conflict",
                "status." + p + ".gear_limit"};
        for (int i = 0; i < keys.length; i++) {
            check(en.containsKey(keys[i]) && de.containsKey(keys[i]));
            equal(counts[i][0], placeholders((String) en.get(keys[i])));
            equal(counts[i][0], placeholders((String) de.get(keys[i])));
        }
        equal("Gear conflict", en.get("status." + p + ".gear_conflict"));
        for (Map<String, Object> lang : List.of(en, de)) {
            String hint = (String) lang.get("status." + p + ".gear_conflict.hint");
            check(hint != null && placeholders(hint) == 0);
        }
        check(((String) en.get("status." + p + ".gear_conflict.hint")).contains("different gear stages")
                && ((String) en.get("status." + p + ".gear_conflict.hint")).contains("separate the lines"));
        check(((String) de.get("status." + p + ".gear_conflict.hint")).contains("Getriebestufen")
                && ((String) de.get("status." + p + ".gear_conflict.hint")).contains("Linien trennen"));
        equal("Gear limit", en.get("status." + p + ".gear_limit"));
        for (String key : new String[]{"block." + p + ".reduction_gear", "tooltip." + p + ".reduction_gear",
                "tooltip." + p + ".reduction_gear.flip", "message." + p + ".reduction_gear.flipped",
                "message." + p + ".reduction_gear.info"}) {
            check(en.containsKey(key) && de.containsKey(key));
            equal(0, placeholders((String) en.get(key)));
        }
        // The blockstate lays the model the way the pose table says, for all six facings.
        Map<String, Object> variants = object(object(json(ASSETS + "blockstates/" + IndustryIds.REDUCTION_GEAR + ".json")).get("variants"));
        equal(6, variants.size());
        for (String facing : GearPose.FACINGS) {
            Map<String, Object> variant = object(variants.get("facing=" + facing));
            equal(GearPose.stateX(facing), variant.containsKey("x") ? ((Number) variant.get("x")).intValue() : 0);
            equal(GearPose.stateY(facing), variant.containsKey("y") ? ((Number) variant.get("y")).intValue() : 0);
        }
        // Recipe: planks, shafts, an iron ingot, behind its own config switch.
        Map<String, Object> recipe = object(json(DATA + "recipe/reduction_gear.json"));
        check(recipe.toString().contains("jonacraft_industry:shaft") && recipe.toString().contains("minecraft:iron_ingot")
                && recipe.toString().contains("minecraft:planks"));
        featureCondition(recipe, IndustryIds.FEATURE_GEAR);
        // The art generators are committed and the texture they paint exists.
        check(exists(ASSETS + "textures/block/reduction_gear_wheel.png"));
        // The switch: on by default, off by name, and a recipe cannot name a feature that does not exist.
        check(FeatureSwitches.DEFAULTS.gear());
        FeatureSwitches off = FeatureSwitches.from(Map.of("reduction_gear.enabled", "false"));
        check(!off.gear() && !off.enabled(IndustryIds.FEATURE_GEAR) && off.press() && off.gauge() && off.belt());
        check(FeatureSwitches.from(Map.of("reduction_gear.enabled", "maybe")).gear());
        equal(new FeatureSwitches(true, true, true, true, true), FeatureSwitches.DEFAULTS);
        check(IndustryIds.BLOCKS.contains(IndustryIds.REDUCTION_GEAR) && IndustryIds.AXE_BLOCKS.contains(IndustryIds.REDUCTION_GEAR)
                && IndustryIds.ROTOR_BLOCKS.contains(IndustryIds.REDUCTION_GEAR));
    }

    // ---------------------------------------------------------------- turntable

    /** The carry step of a running hand mill: rates, direction, radius, band, eligibility, determinism. */
    private static void turntableRules() throws IOException {
        // Rates: one turn in 4 seconds at step 1, 2 seconds at step 2, no faster above that.
        equal(0.0f, (float) TurntableRule.degreesPerTick(0), 0.0f);
        equal(0.0f, (float) TurntableRule.degreesPerTick(-3), 0.0f);
        equal(4.5f, (float) TurntableRule.degreesPerTick(1), 1.0e-6f);
        equal(9.0f, (float) TurntableRule.degreesPerTick(2), 1.0e-6f);
        for (int step = 3; step <= MillState.MAX_SPEED + 5; step++) {
            equal(TurntableRule.degreesPerTick(2), TurntableRule.degreesPerTick(step));
        }
        equal(0, TurntableRule.ticksPerTurn(0));
        equal(80, TurntableRule.ticksPerTurn(1));
        equal(40, TurntableRule.ticksPerTurn(2));
        equal(40, TurntableRule.ticksPerTurn(4));
        for (int step = 1; step <= MillState.MAX_SPEED; step++) {
            equal(360.0, TurntableRule.degreesPerTick(step) * TurntableRule.ticksPerTurn(step));
        }
        // The turn rate follows the machine's speed step (power / 4, between 1 and 4, behind gears capped).
        equal(80, TurntableRule.ticksPerTurn(MillState.speedFor(4)));
        equal(40, TurntableRule.ticksPerTurn(MillState.speedFor(8)));
        equal(40, TurntableRule.ticksPerTurn(GearStage.speedFor(32, 0)));
        equal(80, TurntableRule.ticksPerTurn(GearStage.speedFor(16, 2)));

        // Direction and a full turn: east goes to south (clockwise seen from above), yaw grows by the angle.
        double ax = 10.5, az = -3.5;
        TurntableRule.Carry quarter = null;
        double x = ax + 0.25;
        double z = az;
        float yaw = 30.0f;
        for (int tick = 0; tick < 20; tick++) {
            quarter = TurntableRule.carry(ax, az, x, z, yaw, TurntableRule.degreesPerTick(1));
            check(quarter != null);
            x = quarter.x();
            z = quarter.z();
            yaw = quarter.yaw();
        }
        equal((float) ax, (float) x, 1.0e-5f);
        equal((float) (az + 0.25), (float) z, 1.0e-5f);                 // east -> south after a quarter turn
        equal(120.0f, yaw, 1.0e-3f);
        for (int tick = 20; tick < 80; tick++) {
            quarter = TurntableRule.carry(ax, az, x, z, yaw, TurntableRule.degreesPerTick(1));
            x = quarter.x();
            z = quarter.z();
            yaw = quarter.yaw();
        }
        equal((float) (ax + 0.25), (float) x, 1.0e-5f);                  // back at the start after 80 ticks
        equal((float) az, (float) z, 1.0e-5f);
        equal(390.0f, yaw, 1.0e-2f);                                     // one full turn of body yaw
        x = ax - 0.2;
        z = az + 0.1;
        for (int tick = 0; tick < 40; tick++) {
            TurntableRule.Carry step = TurntableRule.carry(ax, az, x, z, 0.0f, TurntableRule.degreesPerTick(2));
            x = step.x();
            z = step.z();
        }
        equal((float) (ax - 0.2), (float) x, 1.0e-5f);                   // twice as fast: 40 ticks
        equal((float) (az + 0.1), (float) z, 1.0e-5f);

        // The axis itself stays; outside the stone's radius nothing is carried; the radius is the stone's half width.
        TurntableRule.Carry middle = TurntableRule.carry(ax, az, ax, az, 0.0f, 4.5);
        equal((float) ax, (float) middle.x(), 0.0f);
        equal((float) az, (float) middle.z(), 0.0f);
        // Sync: the shown step is capped at the fastest turning speed; a change between speeds is sent at most
// once per interval, starting and stopping at once, nothing when unchanged.
equal(0, TurntableRule.shownStep(-1));
equal(1, TurntableRule.shownStep(1));
equal(2, TurntableRule.shownStep(4));
check(!TurntableRule.syncNow(2, 2, 1000));
check(TurntableRule.syncNow(1, 0, 0));
check(TurntableRule.syncNow(0, 2, 0));
check(!TurntableRule.syncNow(2, 1, TurntableRule.SYNC_INTERVAL - 1));
check(TurntableRule.syncNow(2, 1, TurntableRule.SYNC_INTERVAL));
for (int[] pattern : new int[][]{{1, 2}, {1, 2, 3, 4}, {4, 8 > MillState.MAX_SPEED ? MillState.MAX_SPEED : 8}, {3, 4}}) {
    int sent = 0;
    long last = Long.MIN_VALUE / 2;
    int syncs = 0;
    for (long tick = 0; tick < 200; tick++) {
        int shown = TurntableRule.shownStep(pattern[(int) (tick % pattern.length)]);
        if (TurntableRule.syncNow(shown, sent, tick - last)) {
            sent = shown;
            last = tick;
            syncs++;
        }
    }
    // The first start, then at most one change per interval; a power that wobbles only above the cap sends only the start.
    check(syncs <= 1 + 200 / TurntableRule.SYNC_INTERVAL);
    if (pattern[0] >= 2 && pattern[1] >= 2) equal(1, syncs);
}
equal(0.375, TurntableRule.RADIUS);
        check(TurntableRule.carry(ax, az, ax + TurntableRule.RADIUS, az, 0.0f, 4.5) != null);
        check(TurntableRule.carry(ax, az, ax + TurntableRule.RADIUS + 1.0e-6, az, 0.0f, 4.5) == null);
        check(TurntableRule.carry(ax, az, ax, az - 0.5, 0.0f, 4.5) == null);
        check(TurntableRule.carry(ax, az, ax + 0.3, az + 0.3, 0.0f, 4.5) == null);      // the corner of the block is outside
        check(TurntableRule.carry(ax, az, ax + 0.2, az + 0.2, 0.0f, 4.5) != null);
        // No rate, no carry; nonsense in, nothing out.
        check(TurntableRule.carry(ax, az, ax + 0.1, az, 0.0f, 0.0) == null);
        check(TurntableRule.carry(ax, az, ax + 0.1, az, 0.0f, -4.5) == null);
        check(TurntableRule.carry(ax, az, ax + 0.1, az, 0.0f, Double.NaN) == null);
        check(TurntableRule.carry(ax, az, ax + 0.1, az, 0.0f, Double.POSITIVE_INFINITY) == null);
        check(TurntableRule.carry(ax, az, Double.NaN, az, 0.0f, 4.5) == null);
        check(TurntableRule.carry(ax, az, ax + 0.1, az, Float.NaN, 4.5) == null);
        check(TurntableRule.carry(Double.POSITIVE_INFINITY, az, ax, az, 0.0f, 4.5) == null);

        // Randomised: the distance to the axis never changes, whatever the rate; two steps are one step of the sum.
        Random random = new Random(7788L);
        for (int round = 0; round < 20_000; round++) {
            double dx = (random.nextDouble() * 2 - 1) * TurntableRule.RADIUS;
            double dz = (random.nextDouble() * 2 - 1) * TurntableRule.RADIUS;
            if (dx * dx + dz * dz > TurntableRule.RADIUS * TurntableRule.RADIUS) continue;
            double a = random.nextDouble() * 18.0 + 1.0e-3;
            double b = random.nextDouble() * 18.0 + 1.0e-3;
            TurntableRule.Carry one = TurntableRule.carry(0.0, 0.0, dx, dz, 5.0f, a);
            check(one != null);
            equal((float) Math.hypot(dx, dz), (float) Math.hypot(one.x(), one.z()), 1.0e-6f);
            TurntableRule.Carry two = TurntableRule.carry(0.0, 0.0, one.x(), one.z(), one.yaw(), b);
            TurntableRule.Carry sum = TurntableRule.carry(0.0, 0.0, dx, dz, 5.0f, a + b);
            equal((float) sum.x(), (float) two.x(), 1.0e-6f);
            equal((float) sum.z(), (float) two.z(), 1.0e-6f);
            equal(sum.yaw(), two.yaw(), 1.0e-3f);
            // Deterministic: the same input gives the same output.
            equal(one, TurntableRule.carry(0.0, 0.0, dx, dz, 5.0f, a));
        }

        // The band: on the stone's top and on the hopper's, not on the plinth and not in the air.
        check(!TurntableRule.onTop(5.0 / 16.0));                                    // the plinth
        check(!TurntableRule.onTop(0.0));
        check(TurntableRule.onTop(TurntableRule.STONE_TOP));
        check(TurntableRule.onTop(TurntableRule.HOPPER_TOP));
        check(TurntableRule.onTop(TurntableRule.STONE_TOP - TurntableRule.BAND_TOLERANCE));
        check(TurntableRule.onTop(TurntableRule.HOPPER_TOP + TurntableRule.BAND_TOLERANCE));
        check(!TurntableRule.onTop(TurntableRule.STONE_TOP - TurntableRule.BAND_TOLERANCE - 1.0e-6));
        check(!TurntableRule.onTop(TurntableRule.HOPPER_TOP + TurntableRule.BAND_TOLERANCE + 1.0e-6));
        check(!TurntableRule.onTop(2.0));
        check(!TurntableRule.onTop(Double.NaN));
        // Who is carried: only something standing on the ground that is not riding, sneaking, flying or spectating.
        for (int bits = 0; bits < 32; bits++) {
            boolean ground = (bits & 1) != 0, riding = (bits & 2) != 0, sneaking = (bits & 4) != 0, flying = (bits & 8) != 0,
                    spectator = (bits & 16) != 0;
            equal(ground && !riding && !sneaking && !flying && !spectator,
                    TurntableRule.eligible(ground, riding, sneaking, flying, spectator));
        }
        check(TurntableRule.MAX_CARRIED >= 4 && TurntableRule.MAX_CARRIED <= 64);

        // The switches: the effect is on by default, the camera is left alone by default.
        check(FeatureSwitches.DEFAULTS.turntable() && !FeatureSwitches.DEFAULTS.turntableView());
        FeatureSwitches off = FeatureSwitches.from(Map.of("turntable.enabled", "false"));
        check(!off.turntable() && !off.turntableView() && off.gear() && off.beltCarry());
        FeatureSwitches view = FeatureSwitches.from(Map.of("turntable.rotate_player_view", "true"));
        check(view.turntable() && view.turntableView());
        equal(FeatureSwitches.DEFAULTS, FeatureSwitches.from(Map.of("turntable.enabled", "yes", "turntable.rotate_player_view", "")));
        equal("turntable", IndustryIds.SWITCH_TURNTABLE);
        equal("turntable.rotate_player_view", IndustryIds.KEY_TURNTABLE_VIEW);
        check(!IndustryIds.FEATURES.contains(IndustryIds.SWITCH_TURNTABLE));
        equal(new FeatureSwitches(true, true, true, true, true, true), new FeatureSwitches(true, true, true, true, true));
        equal(new FeatureSwitches(true, true, true, true, true, true, true, false), FeatureSwitches.DEFAULTS);
        // Texts in both languages, no placeholders.
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        String key = "tooltip." + IndustryIds.MOD_ID + ".hand_mill.turntable";
        check(en.containsKey(key) && de.containsKey(key));
        equal(0, placeholders((String) en.get(key)));
        equal(0, placeholders((String) de.get(key)));
    }

    /** A test world: cells keyed by "x,y,z"; everything else is empty. */
    private static RotationNetwork.Grid grid(Map<String, RotationNetwork.Part> cells) {
        return (x, y, z) -> cells.get(x + "," + y + "," + z);
    }

    private static void line(Map<String, RotationNetwork.Part> cells, int fromX, int toX, RotationNetwork.Part part) {
        for (int x = fromX; x <= toX; x++) cells.put(x + ",0,0", part);
    }

    /** Gearboxes: corners, branches, loops and several sources, always conserving the supply. */
    private static void gearboxNetwork() {
        final int X = RotationNetwork.AXIS_X;
        final int Y = RotationNetwork.AXIS_Y;
        final int Z = RotationNetwork.AXIS_Z;
        RotationNetwork.Part box = RotationNetwork.Part.GEARBOX;
        RotationNetwork.Part any = RotationNetwork.Part.consumer(RotationNetwork.ANY_AXIS);
        equal(RotationNetwork.Kind.GEARBOX, box.kind());
        throwsIae(() -> new RotationNetwork.Part(RotationNetwork.Kind.GEARBOX, X));

        // Corner: source along X, gearbox, shaft along Z, a consumer that only accepts Z.
        Map<String, RotationNetwork.Part> cells = new HashMap<>();
        cells.put("0,0,0", RotationNetwork.Part.source(X));
        cells.put("1,0,0", RotationNetwork.Part.shaft(X));
        cells.put("2,0,0", box);
        cells.put("2,0,1", RotationNetwork.Part.shaft(Z));
        cells.put("2,0,2", RotationNetwork.Part.consumer(Z));
        RotationNetwork.Result result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0);
        equal(5, result.count());
        equal(10, result.delivered());
        equal(10, result.power(result.find(2, 0, 2)));
        equal(10, result.power(result.find(2, 0, 0)));   // the gearbox turns with the supply
        equal(RotationNetwork.Kind.GEARBOX, result.kind(result.find(2, 0, 0)));
        // Without the gearbox the corner does not connect.
        cells.put("2,0,0", RotationNetwork.Part.shaft(X));
        equal(0, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0).delivered());
        cells.put("2,0,0", box);
        // A shaft lying across a gearbox face does not join; a consumer bound to another axis refuses.
        cells.put("2,0,1", RotationNetwork.Part.shaft(X));
        equal(0, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0).delivered());
        cells.put("2,0,1", RotationNetwork.Part.shaft(Z));
        cells.put("2,0,2", RotationNetwork.Part.consumer(X));
        equal(0, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0).delivered());
        cells.put("2,0,2", RotationNetwork.Part.consumer(Z));

        // Branching: machines straight on, up, down and to both sides share the supply fairly.
        cells.put("3,0,0", any);
        cells.put("2,1,0", RotationNetwork.Part.shaft(Y));
        cells.put("2,2,0", any);
        cells.put("2,-1,0", any);
        cells.put("2,0,-1", RotationNetwork.Part.consumer(Z));
        int[] totals = new int[5];
        int[][] at = {{3, 0, 0}, {2, 2, 0}, {2, -1, 0}, {2, 0, -1}, {2, 0, 2}};
        for (int turn = 0; turn < 5; turn++) {
            result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 12, turn);
            equal(5, result.consumers());
            equal(12, result.delivered());
            for (int i = 0; i < at.length; i++) {
                int share = result.power(result.find(at[i][0], at[i][1], at[i][2]));
                check(share == 2 || share == 3);
                totals[i] += share;
            }
        }
        for (int total : totals) equal(12, total);
        // A gearbox directly on a source, and gearbox to gearbox.
        cells.clear();
        cells.put("0,0,0", RotationNetwork.Part.source(Z));
        cells.put("0,0,1", box);
        cells.put("0,1,1", box);
        cells.put("1,1,1", any);
        cells.put("0,0,2", any);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 9, 0);
        equal(2, result.consumers());
        equal(9, result.delivered());
        // A gearbox beside the source's axle, not on it, is not driven.
        cells.clear();
        cells.put("0,0,0", RotationNetwork.Part.source(Z));
        cells.put("1,0,0", box);
        cells.put("2,0,0", any);
        equal(0, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 9, 0).delivered());
        // Starting on a gearbox is allowed (it transmits) and gives a network, not an error.
        equal(2, RotationNetwork.evaluate(grid(cells), 1, 0, 0, 9, 0).count());

        // Loop: four gearboxes in a square joined by shafts, one machine on it. One network, walked once,
        // and the machine gets the supply exactly once.
        cells.clear();
        cells.put("0,0,-1", RotationNetwork.Part.source(Z));
        cells.put("0,0,0", box);
        cells.put("1,0,0", RotationNetwork.Part.shaft(X));
        cells.put("2,0,0", box);
        cells.put("2,0,1", RotationNetwork.Part.shaft(Z));
        cells.put("2,0,2", box);
        cells.put("1,0,2", RotationNetwork.Part.shaft(X));
        cells.put("0,0,2", box);
        cells.put("0,0,1", RotationNetwork.Part.shaft(Z));
        cells.put("3,0,2", any);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, -1, 10, 0);
        equal(10, result.count());
        equal(1, result.consumers());
        equal(10, result.delivered());
        check(!result.truncated());
        for (int node = 0; node < result.count(); node++) equal(node, result.find(result.x(node), result.y(node), result.z(node)));
        // A solid block of gearboxes (loops everywhere) stays within the node bound and creates nothing.
        RotationNetwork.Grid solid = (x, y, z) -> x == 0 && y == 0 && z == -1 ? RotationNetwork.Part.source(Z)
                : x == 100 ? any : box;
        result = RotationNetwork.evaluate(solid, 0, 0, -1, 10, 0);
        equal(RotationNetwork.MAX_NODES, result.count());
        check(result.truncated());
        equal(0, result.delivered());
        RotationNetwork.Grid cube = (x, y, z) -> x == 0 && y == 0 && z == -1 ? RotationNetwork.Part.source(Z)
                : x >= 0 && x < 3 && y >= 0 && y < 3 && z >= 0 && z < 3 ? box
                : x == 3 && y == 1 && z == 1 ? any : null;
        result = RotationNetwork.evaluate(cube, 0, 0, -1, 10, 0);
        equal(29, result.count());
        equal(10, result.delivered());

        // Two sources into one gearbox: each is evaluated by itself and delivers its own supply, the
        // other source passing rotation through; together the machines receive exactly the sum.
        cells.clear();
        cells.put("-1,0,0", RotationNetwork.Part.source(X));
        cells.put("0,0,-1", RotationNetwork.Part.source(Z));
        cells.put("0,0,0", box);
        cells.put("1,0,0", any);
        cells.put("0,1,0", any);
        RotationNetwork.Result first = RotationNetwork.evaluate(grid(cells), -1, 0, 0, 7, 0);
        RotationNetwork.Result second = RotationNetwork.evaluate(grid(cells), 0, 0, -1, 4, 0);
        equal(7, first.delivered());
        equal(4, second.delivered());
        equal(2, first.consumers());
        equal(2, second.consumers());
        equal(11, first.power(first.find(1, 0, 0)) + first.power(first.find(0, 1, 0))
                + second.power(second.find(1, 0, 0)) + second.power(second.find(0, 1, 0)));
        // A source is never fed, whichever way it is reached.
        equal(RotationNetwork.Kind.SOURCE, first.kind(first.find(0, 0, -1)));

        // Randomized conservation with gearboxes in small worlds.
        Random random = new Random(11);
        for (int round = 0; round < 300; round++) {
            Map<String, RotationNetwork.Part> world = new HashMap<>();
            for (int i = 0; i < 50; i++) {
                String key = random.nextInt(5) + "," + random.nextInt(3) + "," + random.nextInt(5);
                int roll = random.nextInt(10);
                world.put(key, roll < 3 ? box
                        : roll < 6 ? RotationNetwork.Part.shaft(random.nextInt(3))
                        : roll < 8 ? RotationNetwork.Part.consumer(random.nextInt(4) - 1)
                        : RotationNetwork.Part.source(random.nextInt(3)));
            }
            world.put("2,1,2", random.nextBoolean() ? box : RotationNetwork.Part.source(random.nextInt(3)));
            int supply = random.nextInt(80) - 5;
            int turn = random.nextInt();
            RotationNetwork.Result r = RotationNetwork.evaluate(grid(world), 2, 1, 2, supply, turn);
            int clamped = Math.max(0, Math.min(RotationNetwork.MAX_POWER, supply));
            equal(r.consumers() == 0 ? 0 : clamped, r.delivered());
            check(r.count() <= RotationNetwork.MAX_NODES);
            int consumers = 0;
            int least = Integer.MAX_VALUE;
            int most = 0;
            for (int node = 0; node < r.count(); node++) {
                check(r.power(node) >= 0 && r.power(node) <= clamped);
                equal(node, r.find(r.x(node), r.y(node), r.z(node)));
                if (r.kind(node) == RotationNetwork.Kind.CONSUMER) {
                    consumers++;
                    least = Math.min(least, r.power(node));
                    most = Math.max(most, r.power(node));
                }
            }
            equal(consumers, r.consumers());
            if (consumers > 0) check(most - least <= 1);
            // Deterministic.
            RotationNetwork.Result again = RotationNetwork.evaluate(grid(world), 2, 1, 2, supply, turn);
            equal(r.count(), again.count());
            for (int node = 0; node < r.count(); node++) {
                equal(r.x(node) + "," + r.y(node) + "," + r.z(node) + "=" + r.power(node),
                        again.x(node) + "," + again.y(node) + "," + again.z(node) + "=" + again.power(node));
            }
        }
    }

    private static void rotationNetwork() {
        final int X = RotationNetwork.AXIS_X;
        RotationNetwork.Part shaftX = RotationNetwork.Part.shaft(X);
        RotationNetwork.Part any = RotationNetwork.Part.consumer(RotationNetwork.ANY_AXIS);

        // Source, three shafts, one consumer: everything arrives, nothing is created.
        Map<String, RotationNetwork.Part> cells = new HashMap<>();
        cells.put("0,0,0", RotationNetwork.Part.source(X));
        line(cells, 1, 3, shaftX);
        cells.put("4,0,0", any);
        RotationNetwork.Result result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0);
        equal(5, result.count());
        equal(1, result.consumers());
        equal(10, result.delivered());
        equal(10, result.power(result.find(4, 0, 0)));
        equal(10, result.power(result.find(2, 0, 0)));   // shafts turn with the supply
        check(!result.truncated());

        // No consumer: shafts turn, nothing is delivered.
        cells.remove("4,0,0");
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0);
        equal(0, result.delivered());
        equal(4, result.count());

        // A break isolates what lies behind it.
        cells.put("4,0,0", any);
        cells.remove("2,0,0");
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0);
        equal(2, result.count());
        equal(-1, result.find(3, 0, 0));
        equal(-1, result.find(4, 0, 0));
        equal(0, result.delivered());
        cells.put("2,0,0", shaftX);

        // A shaft lying across the line does not connect; a consumer bound to another axis refuses.
        cells.put("2,0,0", RotationNetwork.Part.shaft(RotationNetwork.AXIS_Z));
        equal(0, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0).delivered());
        cells.put("2,0,0", shaftX);
        cells.put("4,0,0", RotationNetwork.Part.consumer(RotationNetwork.AXIS_Z));
        equal(0, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0).delivered());
        cells.put("4,0,0", RotationNetwork.Part.consumer(X));
        equal(10, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0).delivered());
        // Shafts never feed sideways: a consumer beside the line gets nothing.
        cells.put("2,0,1", any);
        cells.put("2,1,0", any);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 10, 0);
        equal(1, result.consumers());

        // Two consumers, one at each end: a fair split whose remainder alternates with the turn counter.
        cells.clear();
        cells.put("0,0,0", RotationNetwork.Part.source(X));
        line(cells, 1, 2, shaftX);
        line(cells, -2, -1, shaftX);
        cells.put("3,0,0", any);
        cells.put("-3,0,0", any);
        int[] totals = new int[2];
        for (int turn = 0; turn < 10; turn++) {
            result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 7, turn);
            int left = result.power(result.find(-3, 0, 0));
            int right = result.power(result.find(3, 0, 0));
            equal(7, left + right);
            equal(7, result.delivered());
            check(Math.abs(left - right) == 1);
            totals[0] += left;
            totals[1] += right;
        }
        equal(totals[0], totals[1]);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 8, 3);
        equal(4, result.power(result.find(-3, 0, 0)));
        equal(4, result.power(result.find(3, 0, 0)));
        // Negative turn counters are valid too.
        equal(7, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 7, -5).delivered());

        // A second source on the line passes rotation through and is not fed.
        cells.put("1,0,0", RotationNetwork.Part.source(X));
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 6, 0);
        equal(6, result.delivered());
        equal(RotationNetwork.Kind.SOURCE, result.kind(result.find(1, 0, 0)));
        // Evaluated from the other source, the same consumers are reached.
        equal(2, RotationNetwork.evaluate(grid(cells), 1, 0, 0, 6, 0).consumers());

        // Supply is clamped: never negative, never above the bound.
        equal(0, RotationNetwork.evaluate(grid(cells), 0, 0, 0, -5, 0).delivered());
        equal(RotationNetwork.MAX_POWER, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 1_000_000, 0).delivered());

        // Starting anywhere but on a transmitting part gives nothing.
        equal(0, RotationNetwork.evaluate(grid(cells), 3, 0, 0, 5, 0).count());
        equal(0, RotationNetwork.evaluate(grid(cells), 50, 0, 0, 5, 0).count());
        equal(0, RotationNetwork.evaluate((x, y, z) -> null, 0, 0, 0, 5, 0).count());

        // Bounded: an endless line stops at the node limit and what lies beyond is not reached.
        RotationNetwork.Grid endless = (x, y, z) -> y == 0 && z == 0 ? shaftX : null;
        result = RotationNetwork.evaluate(endless, 0, 0, 0, 5, 0);
        equal(RotationNetwork.MAX_NODES, result.count());
        check(result.truncated());
        equal(0, result.delivered());
        cells.clear();
        cells.put("0,0,0", RotationNetwork.Part.source(X));
        line(cells, 1, 200, shaftX);
        cells.put("201,0,0", any);
        result = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 5, 0);
        equal(0, result.delivered());
        check(result.count() <= RotationNetwork.MAX_NODES);
        cells.put("40,0,0", any);
        equal(5, RotationNetwork.evaluate(grid(cells), 0, 0, 0, 5, 0).delivered());

        // Cycle-safe: a ring of shafts (coordinates wrap) is walked once.
        RotationNetwork.Grid ring = (x, y, z) -> y == 0 && z == 0 ? shaftX : null;
        RotationNetwork.Grid wrapped = (x, y, z) -> ring.at(Math.floorMod(x, 8), y, z);
        check(RotationNetwork.evaluate(wrapped, 0, 0, 0, 5, 0).count() <= RotationNetwork.MAX_NODES);

        // Deterministic: the same world gives the same answer, node by node.
        RotationNetwork.Result first = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 9, 4);
        RotationNetwork.Result second = RotationNetwork.evaluate(grid(cells), 0, 0, 0, 9, 4);
        equal(first.count(), second.count());
        for (int node = 0; node < first.count(); node++) {
            equal(first.x(node), second.x(node));
            equal(first.power(node), second.power(node));
        }

        // Randomized conservation over small three-dimensional worlds.
        Random random = new Random(7);
        for (int round = 0; round < 300; round++) {
            Map<String, RotationNetwork.Part> world = new HashMap<>();
            for (int i = 0; i < 40; i++) {
                String key = random.nextInt(5) + "," + random.nextInt(3) + "," + random.nextInt(5);
                int roll = random.nextInt(10);
                world.put(key, roll < 6 ? RotationNetwork.Part.shaft(random.nextInt(3))
                        : roll < 8 ? RotationNetwork.Part.consumer(random.nextInt(4) - 1)
                        : RotationNetwork.Part.source(random.nextInt(3)));
            }
            world.put("2,1,2", RotationNetwork.Part.source(random.nextInt(3)));
            int supply = random.nextInt(80) - 5;
            RotationNetwork.Result r = RotationNetwork.evaluate(grid(world), 2, 1, 2, supply, random.nextInt());
            int clamped = Math.max(0, Math.min(RotationNetwork.MAX_POWER, supply));
            equal(clamped, r.supply());
            equal(r.consumers() == 0 ? 0 : clamped, r.delivered());
            check(r.count() <= RotationNetwork.MAX_NODES);
            int consumers = 0;
            for (int node = 0; node < r.count(); node++) {
                check(r.power(node) >= 0 && r.power(node) <= clamped);
                equal(node, r.find(r.x(node), r.y(node), r.z(node)));   // every cell appears once
                if (r.kind(node) == RotationNetwork.Kind.CONSUMER) consumers++;
            }
            equal(consumers, r.consumers());
        }
        // Invalid parts cannot be built.
        try {
            RotationNetwork.Part.shaft(RotationNetwork.ANY_AXIS);
            throw new AssertionError("shaft without axis accepted");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static void rotationIntake() {
        RotationIntake intake = new RotationIntake();
        equal(0, intake.rate(100));
        equal(0, intake.draw(100));
        check(intake.offer(1L, 4, 100, 30));
        equal(4, intake.rate(100));
        equal(4, intake.rate(129));
        equal(0, intake.rate(130));          // the lease ran out
        equal(0, intake.rate(100));          // and stays dropped even if the clock goes back

        // Renewal replaces, it does not add; a second source adds.
        intake.offer(1L, 4, 200, 30);
        intake.offer(1L, 4, 210, 30);
        equal(4, intake.rate(220));
        intake.offer(2L, 6, 220, 30);
        equal(10, intake.rate(220));
        equal(6, intake.rate(245));          // source 1 expired at 240
        intake.offer(2L, 0, 245, 30);        // withdrawn
        equal(0, intake.rate(245));

        // Whole units only, the fraction is carried: 6 power per tick is 1.5 rotation units.
        intake.clear();
        intake.offer(1L, 6, 0, 30);
        int units = 0;
        for (int tick = 0; tick < 20; tick++) units += intake.draw(tick);
        equal(20 * 6 / RotationIntake.POWER_PER_ROTATION, units);
        equal(6, intake.lastRate());
        // One power unit per tick gives one rotation unit every fourth tick.
        intake.clear();
        intake.offer(1L, 1, 0, 30);
        units = 0;
        for (int tick = 0; tick < 12; tick++) units += intake.draw(tick);
        equal(3, units);

        // Bounds: lease length, rate and number of sources.
        intake.clear();
        intake.offer(1L, 5, 0, 10_000);
        equal(5, intake.rate(RotationIntake.MAX_LEASE - 1));
        equal(0, intake.rate(RotationIntake.MAX_LEASE));
        intake.offer(1L, 1_000_000, 0, 30);
        equal(RotationNetwork.MAX_POWER, intake.rate(1));
        intake.clear();
        for (int source = 0; source < RotationIntake.SLOTS; source++) check(intake.offer(source + 10, 20, 0, 30));
        check(!intake.offer(99L, 20, 0, 30));
        equal(RotationNetwork.MAX_POWER, intake.rate(1));   // combined rate is capped as well
        check(intake.offer(99L, 20, 40, 30));               // expired slots are reused
        equal(20, intake.rate(41));
        // A lease from "the future" (clock jumped back) is not trusted.
        intake.clear();
        intake.offer(1L, 5, 1_000, 30);
        equal(0, intake.rate(10));
    }

    private static void millAcceptsShaftRotation() {
        MillState mill = new MillState();
        equal(0, mill.addRotation(0));
        equal(0, mill.addRotation(-3));
        equal(5, mill.addRotation(5));
        equal(5, mill.rotation());
        equal(MillState.MAX_ROTATION - 5, mill.addRotation(1_000));   // same bound as cranking
        equal(MillState.MAX_ROTATION, mill.rotation());
        equal(0, mill.addRotation(1));
        check(!mill.crank());

        // A steady intake of one unit per tick grinds a whole stack without a single crank and conserves items.
        mill = new MillState();
        equal(8, mill.insert(RAW_IRON, 8, RECIPES));
        MillRecipes.Recipe recipe = RECIPES.find(RAW_IRON).orElseThrow();
        RotationIntake intake = new RotationIntake();
        int ticks = 0;
        while (mill.inputCount() > 0 && ticks < 10_000) {
            if (ticks % 20 == 0) intake.offer(1L, RotationIntake.POWER_PER_ROTATION, ticks, 30);
            mill.addRotation(intake.draw(ticks));
            mill.tick(RECIPES);
            check(mill.rotation() >= 0 && mill.rotation() <= MillState.MAX_ROTATION);
            ticks++;
        }
        equal(0, mill.inputCount());
        equal(8 * recipe.outputCount(), mill.outputCount());
        equal(8 * recipe.workRequired(), ticks);
        // Once the source stops renewing, the idle mill runs down and stays still.
        for (int tick = ticks; tick < ticks + 200; tick++) {
            mill.addRotation(intake.draw(tick));
            mill.tick(RECIPES);
        }
        equal(0, mill.rotation());
        check(!mill.tick(RECIPES));

        // The client prediction holds the rotation while driven and plays it out afterwards.
        MillMotion motion = new MillMotion();
        motion.sync(1, true);
        motion.setDriven(true);
        for (int i = 0; i < 100; i++) motion.step();
        equal(1, motion.rotation());
        check(motion.speed() > MillMotion.TURN_SPEED - 0.01f && motion.speed() <= MillMotion.TURN_SPEED);
        check(!motion.atRest());
        sane(motion);
        motion.setDriven(false);
        for (int i = 0; i < 200; i++) motion.step();
        check(motion.atRest());
        sane(motion);
    }

    private static void spinMotion() {
        check(SpinMotion.speedFor(0) == 0.0f && SpinMotion.speedFor(-4) == 0.0f);
        check(SpinMotion.speedFor(1) > 0.0f);
        check(SpinMotion.speedFor(8) > SpinMotion.speedFor(4));
        check(SpinMotion.speedFor(1_000_000) == SpinMotion.MAX_SPEED);

        SpinMotion motion = new SpinMotion();
        check(motion.atRest());
        motion.step();
        check(motion.angle() == 0.0f && motion.speed() == 0.0f);
        motion.setPower(8);
        float last = 0.0f;
        for (int i = 0; i < 200; i++) {
            motion.step();
            check(motion.speed() >= last && motion.speed() <= SpinMotion.MAX_SPEED);
            check(motion.angle() >= 0.0f && motion.angle() < 360.0f);
            last = motion.speed();
        }
        check(motion.speed() == SpinMotion.speedFor(8));
        // Interpolation stays between the two tick angles and handles bad partial ticks.
        float end = motion.angle();
        check(motion.angle(1.0f) == end);
        check(motion.angle(Float.NaN) == end);
        float mid = motion.angle(0.5f);
        check(mid >= 0.0f && mid < 360.0f && mid != end);
        // Losing power eases down to an exact standstill.
        motion.setPower(0);
        last = motion.speed();
        for (int i = 0; i < 400; i++) {
            motion.step();
            check(motion.speed() <= last && motion.speed() >= 0.0f);
            last = motion.speed();
        }
        check(motion.atRest());
        float resting = motion.angle();
        motion.step();
        check(motion.angle() == resting && motion.angle(0.3f) == resting);

        // advance(): first call records the time, a standing or backwards clock integrates nothing,
        // a huge gap is bounded.
        SpinMotion clocked = new SpinMotion();
        clocked.setPower(4);
        clocked.advance(1_000);
        check(clocked.angle() == 0.0f);
        clocked.advance(1_000);
        clocked.advance(990);
        check(clocked.angle() == 0.0f);
        clocked.advance(991);
        check(clocked.speed() > 0.0f);
        clocked.advance(Long.MAX_VALUE / 2);
        check(clocked.speed() == SpinMotion.speedFor(4));
        check(Float.isFinite(clocked.angle()) && clocked.angle() >= 0.0f && clocked.angle() < 360.0f);
        // Two motions given the same inputs agree exactly.
        SpinMotion a = new SpinMotion();
        SpinMotion b = new SpinMotion();
        a.setPower(6);
        b.setPower(6);
        for (int i = 0; i < 50; i++) { a.step(); b.step(); }
        check(a.angle() == b.angle() && a.speed() == b.speed());
    }

    /**
     * Every block with a turning part: the blockstate model holds what stands still (possibly nothing but
     * the particle texture), the "_rotor" model what the renderer turns, the item model both.
     */
    private static void rotorModels() throws IOException {
        for (String block : IndustryIds.ROTOR_BLOCKS) {
            check(IndustryIds.BLOCKS.contains(block));
            Map<String, Object> base = object(json(ASSETS + "models/block/" + block + ".json"));
            Map<String, Object> rotor = object(json(ASSETS + "models/block/" + block + "_rotor.json"));
            Map<String, Object> item = object(json(ASSETS + "models/item/" + block + ".json"));
            model(ASSETS + "models/block/" + block + ".json");
            model(ASSETS + "models/block/" + block + "_rotor.json");
            check(object(base.get("textures")).containsKey("particle"));
            Map<String, Object> variants = object(object(json(ASSETS + "blockstates/" + block + ".json")).get("variants"));
            for (Object variant : variants.values()) {
                equal(IndustryIds.id("block/" + block), object(variant).get("model"));
            }
            List<Object> staticElements = base.containsKey("elements") ? list(base.get("elements")) : List.of();
            List<Object> rotorElements = list(rotor.get("elements"));
            List<Object> itemElements = list(item.get("elements"));
            check(!rotorElements.isEmpty());
            if (block.equals(IndustryIds.REDUCTION_GEAR)) {
                // The reduction gear turns two halves at different speeds: its second rotor model joins the first.
                model(ASSETS + "models/block/" + block + "_rotor_big.json");
                Map<String, Object> big = object(json(ASSETS + "models/block/" + block + "_rotor_big.json"));
                for (Object raw : list(big.get("elements"))) {
                    for (Object face : object(object(raw).get("faces")).values()) check(!object(face).containsKey("cullface"));
                }
                rotorElements = new ArrayList<>(rotorElements);
                rotorElements.addAll(list(big.get("elements")));
            }
            // The gearbox draws its one rotor along all three axes; its item holds the two re-laid copies too.
            int copies = block.equals(IndustryIds.GEARBOX) ? 3 : 1;
            equal(itemElements.size(), staticElements.size() + copies * rotorElements.size());
            List<Object> joined = new ArrayList<>(staticElements);
            joined.addAll(rotorElements);
            int extra = 0;
            for (Object element : itemElements) if (!joined.remove(element)) extra++;
            check(joined.isEmpty());
            equal((copies - 1) * rotorElements.size(), extra);
            check(object(item.get("display")).containsKey("gui"));
            for (Object raw : rotorElements) {
                // A turning face can never be hidden by a neighbouring block.
                for (Object face : object(object(raw).get("faces")).values()) check(!object(face).containsKey("cullface"));
            }
        }
    }


    private static void recipeTable() {
        MillRecipes.Recipe iron = RECIPES.find(RAW_IRON).orElseThrow();
        equal(CONCENTRATE, iron.output());
        equal(2, iron.outputCount());
        check(iron.workRequired() > 0);
        check(RECIPES.find("minecraft:dirt").isEmpty());
        check(RECIPES.find(null).isEmpty());
        throwsIae(() -> new MillRecipes.Recipe("bad id", CONCENTRATE, 1, 1));
        throwsIae(() -> new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 0, 1));
        throwsIae(() -> new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 65, 1));
        throwsIae(() -> new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 1, 0));
        throwsIae(() -> new MillRecipes(List.of(new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 1, 1),
                new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 2, 2))));
        check(MillState.isValidId("minecraft:raw_iron"));
        check(MillState.isValidId("a:b/c.d-e_1"));
        for (String bad : new String[]{null, "", "raw_iron", ":x", "x:", "a:b:c", "Minecraft:x", "a b:c", "a/b:c",
                "a:" + "x".repeat(200)}) {
            check(!MillState.isValidId(bad));
        }
    }

    private static void insertion() {
        MillState mill = new MillState();
        equal(0, mill.insert("minecraft:dirt", 5, RECIPES));
        equal(0, mill.insert(RAW_IRON, 0, RECIPES));
        equal(0, mill.insert(RAW_IRON, -3, RECIPES));
        equal(0, mill.inputCount());
        equal(10, mill.insert(RAW_IRON, 10, RECIPES));
        equal(0, mill.insert("minecraft:bone", 1, RECIPES)); // different material is refused
        equal(54, mill.insert(RAW_IRON, 64, RECIPES));       // only up to one stack
        equal(0, mill.insert(RAW_IRON, 1, RECIPES));
        equal(64, mill.inputCount());
        equal(RAW_IRON, mill.inputId());
    }

    private static void noProgressWithoutRotation() {
        MillState mill = new MillState();
        mill.insert(RAW_IRON, 3, RECIPES);
        Map<String, Object> before = mill.save();
        for (int i = 0; i < 1000; i++) check(!mill.tick(RECIPES));
        equal(before, mill.save());
        equal(0, mill.progress());
        equal(0, mill.outputCount());
    }

    private static void boundedRotationAndDecay() {
        MillState mill = new MillState();
        for (int i = 0; i < 100; i++) mill.crank();
        equal(MillState.MAX_ROTATION, mill.rotation());
        check(!mill.crank()); // already at the bound
        // Idle (no input): rotation decays to exactly zero, never negative, in bounded time.
        int ticks = 0;
        int previous = mill.rotation();
        while (mill.tick(RECIPES)) {
            check(mill.rotation() < previous && mill.rotation() >= 0);
            previous = mill.rotation();
            ticks++;
            if (ticks > 10_000) throw new AssertionError("rotation never decayed");
        }
        equal(0, mill.rotation());
        equal((MillState.MAX_ROTATION + MillState.IDLE_DECAY - 1) / MillState.IDLE_DECAY, ticks);
        equal(0, mill.progress());
        // Odd remainder also clamps to zero.
        MillState odd = MillState.load(Map.of("rotation", 3), RECIPES, ANY);
        odd.tick(RECIPES);
        odd.tick(RECIPES);
        equal(0, odd.rotation());
    }

    private static void processingConservesItems() {
        MillRecipes.Recipe iron = RECIPES.find(RAW_IRON).orElseThrow();
        MillState mill = new MillState();
        mill.insert(RAW_IRON, 5, RECIPES);
        int produced = 0;
        int workTicks = 0;
        for (int tick = 0; tick < 5_000 && mill.inputCount() > 0; tick++) {
            if (mill.rotation() == 0) mill.crank();
            int inBefore = mill.inputCount();
            int outBefore = mill.outputCount();
            int rotBefore = mill.rotation();
            int progressBefore = mill.progress();
            check(mill.tick(RECIPES));
            workTicks++;
            equal(rotBefore - 1, mill.rotation()); // work costs exactly one unit, never creates rotation
            if (mill.inputCount() != inBefore) {
                // Exactly one input becomes exactly one output batch in the same step.
                equal(inBefore - 1, mill.inputCount());
                equal(outBefore + iron.outputCount(), mill.outputCount());
                equal(0, mill.progress());
                equal(iron.workRequired() - 1, progressBefore);
                produced++;
            } else {
                equal(outBefore, mill.outputCount());
                equal(progressBefore + 1, mill.progress());
            }
        }
        equal(5, produced);
        equal(5 * iron.workRequired(), workTicks);
        equal(0, mill.inputCount());
        equal("", mill.inputId());
        equal(10, mill.outputCount());
        equal(CONCENTRATE, mill.outputId());
    }

    private static void fullOutputPauses() {
        MillRecipes.Recipe iron = RECIPES.find(RAW_IRON).orElseThrow();
        // 63 in the output: a batch of 2 does not fit, so nothing may be consumed.
        Map<String, Object> data = new HashMap<>();
        data.put("inputId", RAW_IRON);
        data.put("inputCount", 4);
        data.put("outputId", CONCENTRATE);
        data.put("outputCount", 63);
        data.put("progress", iron.workRequired() - 1);
        data.put("rotation", MillState.MAX_ROTATION);
        MillState mill = MillState.load(data, RECIPES, ANY);
        check(!mill.canWork(RECIPES));
        for (int i = 0; i < 500; i++) {
            mill.crank();
            mill.tick(RECIPES);
            equal(4, mill.inputCount());
            equal(63, mill.outputCount());
            equal(iron.workRequired() - 1, mill.progress()); // reached progress is kept while paused
        }
        // Foreign material in the output also blocks instead of being overwritten.
        MillState foreign = new MillState();
        foreign.insert("minecraft:bone", 2, RECIPES);
        runUntilIdle(foreign, 200);
        equal("minecraft:bone_meal", foreign.outputId());
        equal(8, foreign.outputCount());
        foreign.insert(RAW_IRON, 3, RECIPES);
        runUntilIdle(foreign, 200);
        equal(3, foreign.inputCount());
        equal(8, foreign.outputCount());
        equal("minecraft:bone_meal", foreign.outputId());
        // Emptying the output resumes work from the kept progress: one tick finishes the item.
        MillState.Stack taken = mill.takeOutput();
        equal(new MillState.Stack(CONCENTRATE, 63), taken);
        mill.crank();
        check(mill.tick(RECIPES));
        equal(3, mill.inputCount());
        equal(2, mill.outputCount());
        // Exactly full output (64) after production then blocks again.
        MillState exact = MillState.load(Map.of("inputId", RAW_IRON, "inputCount", 2,
                "outputId", CONCENTRATE, "outputCount", 62), RECIPES, ANY);
        runUntilIdle(exact, 500);
        equal(64, exact.outputCount());
        equal(1, exact.inputCount());
    }

    private static void extraction() {
        MillState mill = new MillState();
        equal(MillState.Stack.EMPTY, mill.takeOutput());
        equal(MillState.Stack.EMPTY, mill.takeInput());
        mill.insert(RAW_IRON, 7, RECIPES);
        mill.crank();
        for (int i = 0; i < 5; i++) mill.tick(RECIPES);
        equal(5, mill.progress());
        equal(new MillState.Stack(RAW_IRON, 7), mill.takeInput()); // nothing was consumed by partial progress
        equal(0, mill.progress());
        equal(0, mill.inputCount());
        equal(MillState.Stack.EMPTY, mill.takeInput()); // cannot be taken twice
        equal(0, mill.progressPercent(RECIPES));
    }

    /** Random operation sequences: identical seeds give identical states and the item ledger always balances. */
    private static void determinismAndRandomizedConservation() {
        for (long seed = 1; seed <= 20; seed++) {
            Map<String, Object> first = randomRun(seed);
            Map<String, Object> second = randomRun(seed);
            equal(first, second);
        }
        check(!randomRun(1).equals(randomRun(2)));
    }

    private static Map<String, Object> randomRun(long seed) {
        Random random = new Random(seed);
        MillState mill = new MillState();
        String[] inputs = {RAW_IRON, "minecraft:bone", "minecraft:dirt"};
        Map<String, Integer> inserted = new HashMap<>();
        Map<String, Integer> removed = new HashMap<>();
        for (int step = 0; step < 4_000; step++) {
            int action = random.nextInt(100);
            if (action < 6) {
                String id = inputs[random.nextInt(inputs.length)];
                inserted.merge(id, mill.insert(id, random.nextInt(40) - 2, RECIPES), Integer::sum);
            } else if (action < 16) {
                mill.crank();
            } else if (action < 18) {
                MillState.Stack stack = mill.takeOutput();
                if (!stack.isEmpty()) removed.merge(stack.id(), stack.count(), Integer::sum);
            } else if (action < 19) {
                MillState.Stack stack = mill.takeInput();
                if (!stack.isEmpty()) removed.merge(stack.id(), stack.count(), Integer::sum);
            } else if (action < 21) {
                mill = MillState.load(mill.save(), RECIPES, ANY); // reload in the middle of a job
            } else {
                mill.tick(RECIPES);
            }
            if (mill.inputCount() < 0 || mill.inputCount() > MillState.MAX_STACK || mill.outputCount() < 0
                    || mill.outputCount() > MillState.MAX_STACK || mill.rotation() < 0
                    || mill.rotation() > MillState.MAX_ROTATION || mill.progress() < 0) {
                throw new AssertionError("bounds violated at step " + step + ": " + mill.save());
            }
        }
        // Ledger: every inserted input is either still inside, was taken back, or became exactly one batch.
        Map<String, Integer> outputs = new HashMap<>(removed);
        if (mill.outputCount() > 0) outputs.merge(mill.outputId(), mill.outputCount(), Integer::sum);
        for (MillRecipes.Recipe recipe : RECIPES.all()) {
            int in = inserted.getOrDefault(recipe.input(), 0);
            int still = (mill.inputId().equals(recipe.input()) ? mill.inputCount() : 0)
                    + outputs.getOrDefault(recipe.input(), 0);
            int consumed = in - still;
            check(consumed >= 0);
            equal(consumed * recipe.outputCount(), outputs.getOrDefault(recipe.output(), 0));
        }
        equal(0, inserted.getOrDefault("minecraft:dirt", 0));
        Map<String, Object> result = new LinkedHashMap<>(mill.save());
        result.put("inserted", inserted.toString());
        result.put("removed", removed.toString());
        return result;
    }

    private static void saveLoadRoundTrip() {
        MillState mill = new MillState();
        equal(new MillState().save(), MillState.load(mill.save(), RECIPES, ANY).save());
        mill.insert(RAW_IRON, 9, RECIPES);
        mill.crank();
        mill.crank();
        mill.crank();
        for (int i = 0; i < 47; i++) mill.tick(RECIPES);
        Map<String, Object> saved = mill.save();
        equal(MillState.SCHEMA_VERSION, saved.get("schema"));
        equal(8, saved.get("inputCount"));
        equal(2, saved.get("outputCount"));
        equal(7, saved.get("progress"));
        MillState loaded = MillState.load(saved, RECIPES, ANY);
        equal(saved, loaded.save());
        // The block entity hands numbers back as doubles: must give the same state.
        Map<String, Object> asDoubles = new HashMap<>();
        saved.forEach((key, value) -> asDoubles.put(key, value instanceof Integer i ? (Object) i.doubleValue() : value));
        equal(saved, MillState.load(asDoubles, RECIPES, ANY).save());
        // Both copies continue identically.
        for (int i = 0; i < 100; i++) {
            equal(mill.tick(RECIPES), loaded.tick(RECIPES));
            equal(mill.save(), loaded.save());
        }
    }

    private static void sanitization() {
        Map<String, Object> empty = new MillState().save();
        equal(empty, MillState.load(null, RECIPES, ANY).save());
        equal(empty, MillState.load(Map.of(), RECIPES, ANY).save());
        Map<String, Object> junk = new HashMap<>();
        junk.put("inputId", RAW_IRON);
        junk.put("inputCount", -5);
        junk.put("outputId", CONCENTRATE);
        junk.put("outputCount", Double.NaN);
        junk.put("rotation", Double.NaN);
        junk.put("progress", -1);
        equal(empty, MillState.load(junk, RECIPES, ANY).save());

        junk.put("inputCount", 1_000_000);
        junk.put("outputCount", Double.POSITIVE_INFINITY);
        junk.put("rotation", Long.MAX_VALUE);
        junk.put("progress", Integer.MAX_VALUE);
        MillState clamped = MillState.load(junk, RECIPES, ANY);
        equal(MillState.MAX_STACK, clamped.inputCount());
        equal(MillState.MAX_STACK, clamped.outputCount());
        equal(MillState.MAX_ROTATION, clamped.rotation());
        equal(RECIPES.find(RAW_IRON).orElseThrow().workRequired() - 1, clamped.progress());
        // A clamped state stays within bounds and cannot overfill the output.
        runUntilIdle(clamped, 500);
        equal(MillState.MAX_STACK, clamped.outputCount());
        equal(MillState.MAX_STACK, clamped.inputCount());

        // Unknown or malformed ids empty the slot (count cannot survive without an item).
        Predicate<String> known = Set.of(RAW_IRON, CONCENTRATE, "minecraft:dirt")::contains;
        Map<String, Object> unknown = new HashMap<>();
        unknown.put("inputId", "removedmod:ore");
        unknown.put("inputCount", 12);
        unknown.put("outputId", "Not An Id");
        unknown.put("outputCount", 12);
        unknown.put("progress", 5);
        MillState cleaned = MillState.load(unknown, RECIPES, known);
        equal("", cleaned.inputId());
        equal(0, cleaned.inputCount());
        equal("", cleaned.outputId());
        equal(0, cleaned.outputCount());
        equal(0, cleaned.progress());
        // Known item without a recipe is kept (retrievable) but never processed and has no progress.
        Map<String, Object> noRecipe = new HashMap<>();
        noRecipe.put("inputId", "minecraft:dirt");
        noRecipe.put("inputCount", 3);
        noRecipe.put("progress", 9);
        noRecipe.put("rotation", 10);
        MillState inert = MillState.load(noRecipe, RECIPES, known);
        equal(3, inert.inputCount());
        equal(0, inert.progress());
        runUntilIdle(inert, 100);
        equal(new MillState.Stack("minecraft:dirt", 3), inert.takeInput());
        // Wrong types and id without count / count without id.
        Map<String, Object> types = new HashMap<>();
        types.put("inputId", 42);
        types.put("inputCount", "many");
        types.put("outputId", CONCENTRATE);
        types.put("outputCount", 0);
        types.put("rotation", "fast");
        equal(empty, MillState.load(types, RECIPES, ANY).save());
        Map<String, Object> countOnly = new HashMap<>();
        countOnly.put("inputCount", 5);
        countOnly.put("outputCount", 5);
        equal(empty, MillState.load(countOnly, RECIPES, ANY).save());
        // Fractions truncate downwards, never up.
        equal(2, MillState.load(Map.of("rotation", 2.9), RECIPES, ANY).rotation());
    }

    // ------------------------------------------------- container view logic

    private static final String BONE = "minecraft:bone";
    private static final String BONE_MEAL = "minecraft:bone_meal";

    private static MillState.Stack stack(String id, int count) { return new MillState.Stack(id, count); }

    private static MillState mill(String in, int inCount, String out, int outCount) {
        Map<String, Object> data = new HashMap<>();
        data.put("inputId", in);
        data.put("inputCount", inCount);
        data.put("outputId", out);
        data.put("outputCount", outCount);
        return MillState.load(data, RECIPES, ANY);
    }

    private static void partialTakes() {
        MillState mill = mill(RAW_IRON, 10, CONCENTRATE, 6);
        equal(MillState.Stack.EMPTY, mill.takeOutput(0));
        equal(MillState.Stack.EMPTY, mill.takeOutput(-3));
        equal(stack(CONCENTRATE, 4), mill.takeOutput(4));
        equal(2, mill.outputCount());
        equal(CONCENTRATE, mill.outputId());
        equal(stack(CONCENTRATE, 2), mill.takeOutput(50)); // never more than stored
        equal("", mill.outputId());
        equal(MillState.Stack.EMPTY, mill.takeOutput(1));
        // Partial input take keeps progress while an item remains, and discards it with the last item.
        mill.crank();
        for (int i = 0; i < 5; i++) mill.tick(RECIPES);
        equal(5, mill.progress());
        equal(stack(RAW_IRON, 9), mill.takeInput(9));
        equal(1, mill.inputCount());
        equal(5, mill.progress());
        equal(MillState.Stack.EMPTY, mill.takeInput(0));
        equal(stack(RAW_IRON, 1), mill.takeInput(1));
        equal(0, mill.progress());
        equal("", mill.inputId());
    }

    private static void slotViewsAndCapacity() {
        MillState mill = new MillState();
        equal(MillState.Stack.EMPTY, MillSlots.view(mill, MillSlots.INPUT));
        equal(MillState.Stack.EMPTY, MillSlots.view(mill, MillSlots.OUTPUT));
        equal(MillState.Stack.EMPTY, MillSlots.view(mill, 2));
        equal(MillState.Stack.EMPTY, MillSlots.view(mill, -1));
        equal(MillState.MAX_STACK, MillSlots.capacity(mill, MillSlots.INPUT, RAW_IRON, true, RECIPES));
        equal(0, MillSlots.capacity(mill, MillSlots.INPUT, RAW_IRON, false, RECIPES)); // custom components
        equal(0, MillSlots.capacity(mill, MillSlots.INPUT, "minecraft:dirt", true, RECIPES));
        equal(0, MillSlots.capacity(mill, MillSlots.INPUT, null, true, RECIPES));
        equal(0, MillSlots.capacity(mill, MillSlots.OUTPUT, RAW_IRON, true, RECIPES));
        equal(0, MillSlots.capacity(mill, MillSlots.OUTPUT, CONCENTRATE, true, RECIPES));
        equal(0, MillSlots.capacity(mill, 7, RAW_IRON, true, RECIPES));
        mill = mill(RAW_IRON, 60, CONCENTRATE, 3);
        equal(stack(RAW_IRON, 60), MillSlots.view(mill, MillSlots.INPUT));
        equal(stack(CONCENTRATE, 3), MillSlots.view(mill, MillSlots.OUTPUT));
        equal(4, MillSlots.capacity(mill, MillSlots.INPUT, RAW_IRON, true, RECIPES));
        equal(0, MillSlots.capacity(mill, MillSlots.INPUT, BONE, true, RECIPES));
        equal(MillState.Stack.EMPTY, MillSlots.remove(mill, 5, 10));
        equal(MillState.Stack.EMPTY, MillSlots.remove(mill, MillSlots.INPUT, 0));
        equal(60, mill.inputCount());
    }

    /** Places partial stacks like a player clicking with a held stack, then takes parts back. */
    private static void slotInsertAndTake() {
        MillState mill = new MillState();
        MillState.Stack none = MillState.Stack.EMPTY;
        equal(MillSlots.Result.CLEAN, MillSlots.replace(mill, MillSlots.INPUT, none, stack(RAW_IRON, 10), true, RECIPES));
        equal(10, mill.inputCount());
        // Grow 10 -> 30: only the difference is inserted.
        check(MillSlots.replace(mill, MillSlots.INPUT, stack(RAW_IRON, 10), stack(RAW_IRON, 30), true, RECIPES).clean());
        equal(30, mill.inputCount());
        // Grow beyond the stack limit: the surplus is handed back, nothing vanishes.
        MillSlots.Result over = MillSlots.replace(mill, MillSlots.INPUT, stack(RAW_IRON, 30), stack(RAW_IRON, 100), true, RECIPES);
        equal(stack(RAW_IRON, 36), over.rejected());
        equal(0, over.missing());
        check(!over.clean());
        equal(MillState.MAX_STACK, mill.inputCount());
        // Shrink 64 -> 50 (caller kept 14).
        check(MillSlots.replace(mill, MillSlots.INPUT, stack(RAW_IRON, 64), stack(RAW_IRON, 50), true, RECIPES).clean());
        equal(50, mill.inputCount());
        // Unchanged write is a no-op.
        Map<String, Object> before = mill.save();
        check(MillSlots.replace(mill, MillSlots.INPUT, stack(RAW_IRON, 50), stack(RAW_IRON, 50), true, RECIPES).clean());
        check(MillSlots.replace(mill, MillSlots.INPUT, none, none, true, RECIPES).clean());
        check(MillSlots.replace(mill, MillSlots.INPUT, null, null, true, RECIPES).clean());
        equal(before, mill.save());
        // Explicit removals return exactly what left the state.
        equal(stack(RAW_IRON, 20), MillSlots.remove(mill, MillSlots.INPUT, 20));
        equal(stack(RAW_IRON, 30), MillSlots.remove(mill, MillSlots.INPUT, 999));
        equal(MillState.Stack.EMPTY, MillSlots.remove(mill, MillSlots.INPUT, 1));
        equal(new MillState().save(), mill.save());
        // Items that may not enter: unknown recipe, custom components, invalid id, zero or negative counts.
        equal(stack("minecraft:dirt", 5),
                MillSlots.replace(mill, MillSlots.INPUT, none, stack("minecraft:dirt", 5), true, RECIPES).rejected());
        equal(stack(RAW_IRON, 5),
                MillSlots.replace(mill, MillSlots.INPUT, none, stack(RAW_IRON, 5), false, RECIPES).rejected());
        equal(stack("Not An Id", 2),
                MillSlots.replace(mill, MillSlots.INPUT, none, stack("Not An Id", 2), true, RECIPES).rejected());
        check(MillSlots.replace(mill, MillSlots.INPUT, none, stack(RAW_IRON, 0), true, RECIPES).clean());
        check(MillSlots.replace(mill, MillSlots.INPUT, none, stack(RAW_IRON, -4), true, RECIPES).clean());
        equal(new MillState().save(), mill.save());
        // Unknown slot index: everything offered comes back, everything claimed is reported.
        MillSlots.Result nowhere = MillSlots.replace(mill, 9, stack(RAW_IRON, 3), stack(BONE, 2), true, RECIPES);
        equal(stack(BONE, 2), nowhere.rejected());
        equal(3, nowhere.missing());
    }

    private static void slotSwapAttempts() {
        // Swap raw iron for bones: the old stack leaves completely, the new one enters, progress restarts.
        MillState mill = mill(RAW_IRON, 10, "", 0);
        mill.crank();
        for (int i = 0; i < 5; i++) mill.tick(RECIPES);
        equal(5, mill.progress());
        check(MillSlots.replace(mill, MillSlots.INPUT, stack(RAW_IRON, 10), stack(BONE, 5), true, RECIPES).clean());
        equal(BONE, mill.inputId());
        equal(5, mill.inputCount());
        equal(0, mill.progress());
        // Swap for an item without recipe: old stack leaves (the caller holds it), the new one is refused.
        MillSlots.Result dirt = MillSlots.replace(mill, MillSlots.INPUT, stack(BONE, 5), stack("minecraft:dirt", 7), true, RECIPES);
        equal(stack("minecraft:dirt", 7), dirt.rejected());
        equal(0, dirt.missing());
        equal(0, mill.inputCount());
        equal("", mill.inputId());
        // Swap for a stack with custom components: refused in full.
        mill = mill(RAW_IRON, 10, "", 0);
        MillSlots.Result tagged = MillSlots.replace(mill, MillSlots.INPUT, stack(RAW_IRON, 10), stack(BONE, 3), false, RECIPES);
        equal(stack(BONE, 3), tagged.rejected());
        equal(0, mill.inputCount());
        // A write without a preceding look (seen = empty) never overwrites what is inside.
        mill = mill(RAW_IRON, 10, "", 0);
        MillSlots.Result blind = MillSlots.replace(mill, MillSlots.INPUT, MillState.Stack.EMPTY, stack(BONE, 3), true, RECIPES);
        equal(stack(BONE, 3), blind.rejected());
        equal(stack(RAW_IRON, 10), MillSlots.view(mill, MillSlots.INPUT));
        check(MillSlots.replace(mill, MillSlots.INPUT, MillState.Stack.EMPTY, stack(RAW_IRON, 3), true, RECIPES).clean());
        equal(13, mill.inputCount());
        // A claim about an item that is not inside removes nothing.
        MillSlots.Result wrong = MillSlots.replace(mill, MillSlots.INPUT, stack(BONE, 4), MillState.Stack.EMPTY, true, RECIPES);
        equal(4, wrong.missing());
        equal(13, mill.inputCount());
    }

    private static void slotOutputIsTakeOnly() {
        MillState mill = mill(RAW_IRON, 3, CONCENTRATE, 64);
        MillState.Stack none = MillState.Stack.EMPTY;
        // Nothing can be put into the output: empty slot, matching item, growth of the seen stack, swap.
        MillState empty = new MillState();
        equal(stack(CONCENTRATE, 5), MillSlots.replace(empty, MillSlots.OUTPUT, none, stack(CONCENTRATE, 5), true, RECIPES).rejected());
        equal(stack(RAW_IRON, 5), MillSlots.replace(empty, MillSlots.OUTPUT, none, stack(RAW_IRON, 5), true, RECIPES).rejected());
        equal(new MillState().save(), empty.save());
        MillState some = mill("", 0, CONCENTRATE, 10);
        equal(stack(CONCENTRATE, 6),
                MillSlots.replace(some, MillSlots.OUTPUT, stack(CONCENTRATE, 10), stack(CONCENTRATE, 16), true, RECIPES).rejected());
        equal(10, some.outputCount());
        MillSlots.Result swap = MillSlots.replace(some, MillSlots.OUTPUT, stack(CONCENTRATE, 10), stack(BONE, 4), true, RECIPES);
        equal(stack(BONE, 4), swap.rejected()); // the caller took the 10 concentrate and keeps its bones
        equal(0, swap.missing());
        equal(0, some.outputCount());
        // Full output pauses the mill; taking a part resumes it and the totals balance.
        mill.crank();
        runUntilIdle(mill, 5);
        equal(3, mill.inputCount());
        equal(64, mill.outputCount());
        equal(stack(CONCENTRATE, 10), MillSlots.remove(mill, MillSlots.OUTPUT, 10));
        equal(54, mill.outputCount());
        runUntilIdle(mill, 500);
        equal(0, mill.inputCount());
        equal(60, mill.outputCount());
        // Shrinking write on the output (caller took 20 of the 60 it saw).
        check(MillSlots.replace(mill, MillSlots.OUTPUT, stack(CONCENTRATE, 60), stack(CONCENTRATE, 40), true, RECIPES).clean());
        equal(40, mill.outputCount());
        check(MillSlots.replace(mill, MillSlots.OUTPUT, stack(CONCENTRATE, 40), none, true, RECIPES).clean());
        equal("", mill.outputId());
    }

    /** The mill keeps grinding between a caller's look at a slot and its write. */
    private static void slotWritesAcrossProcessing() {
        int work = RECIPES.find(RAW_IRON).orElseThrow().workRequired();
        // Input: seen 10, one item is consumed meanwhile, caller adds 2 on top of what it saw -> 11, not 12.
        MillState mill = mill(RAW_IRON, 10, "", 0);
        MillState.Stack seen = MillSlots.view(mill, MillSlots.INPUT);
        for (int i = 0; i < 3; i++) mill.crank();
        for (int i = 0; i < work; i++) mill.tick(RECIPES);
        equal(9, mill.inputCount());
        equal(2, mill.outputCount());
        check(MillSlots.replace(mill, MillSlots.INPUT, seen, stack(RAW_IRON, 12), true, RECIPES).clean());
        equal(11, mill.inputCount());
        equal(2, mill.outputCount());
        // Output: seen 2, another batch lands meanwhile, caller takes the 2 it saw -> 2 stay inside.
        MillState.Stack seenOut = MillSlots.view(mill, MillSlots.OUTPUT);
        for (int i = 0; i < 3; i++) mill.crank();
        for (int i = 0; i < work; i++) mill.tick(RECIPES);
        equal(4, mill.outputCount());
        check(MillSlots.replace(mill, MillSlots.OUTPUT, seenOut, MillState.Stack.EMPTY, true, RECIPES).clean());
        equal(2, mill.outputCount());
        equal(10, mill.inputCount());
        // Input taken on a stale look: only what is still inside can leave, the shortfall is reported.
        MillState low = mill(RAW_IRON, 3, "", 0);
        MillState.Stack stale = MillSlots.view(low, MillSlots.INPUT);
        for (int i = 0; i < 3; i++) low.crank();
        for (int i = 0; i < work; i++) low.tick(RECIPES);
        equal(2, low.inputCount());
        MillSlots.Result result = MillSlots.replace(low, MillSlots.INPUT, stale, MillState.Stack.EMPTY, true, RECIPES);
        equal(1, result.missing());
        check(result.rejected().isEmpty());
        equal(0, low.inputCount());
        equal(2, low.outputCount());
        // Input fully consumed and replaced by another item meanwhile: the stale claim touches nothing.
        MillState gone = mill(BONE, 1, "", 0);
        MillState.Stack staleBone = MillSlots.view(gone, MillSlots.INPUT);
        runUntilIdle(gone, 5);
        equal(0, gone.inputCount());
        equal(RECIPES.find(BONE).orElseThrow().outputCount(), gone.outputCount());
        equal(1, MillSlots.replace(gone, MillSlots.INPUT, staleBone, MillState.Stack.EMPTY, true, RECIPES).missing());
        equal(BONE_MEAL, gone.outputId());
    }

    private static void slotMenuData() {
        MillState mill = new MillState();
        equal(16, MillSlots.DATA_COUNT);
        check(MillSlots.DATA_GEAR < MillSlots.DATA_COUNT && MillSlots.DATA_FORCE < MillSlots.DATA_COUNT);
        equal(0, MillSlots.data(mill, MillSlots.DATA_GEAR, RECIPES));    // supplied by the block entity
        check(MillSlots.DATA_STATUS < MillSlots.DATA_COUNT && MillSlots.DATA_MIN_POWER < MillSlots.DATA_COUNT);
        // Status and minimum come from the block entity like power and speed; the pure data says 0.
        equal(0, MillSlots.data(mill, MillSlots.DATA_STATUS, RECIPES));
        equal(0, MillSlots.data(mill, MillSlots.DATA_MIN_POWER, RECIPES));
        equal(0, MillSlots.data(mill, MillSlots.DATA_POWER, RECIPES));   // supplied by the block entity
        equal(0, MillSlots.data(mill, MillSlots.DATA_SPEED, RECIPES));
        equal(0, MillSlots.data(mill, MillSlots.DATA_PROGRESS, RECIPES));
        equal(0, MillSlots.data(mill, MillSlots.DATA_WORK, RECIPES));
        equal(0, MillSlots.data(mill, MillSlots.DATA_ROTATION, RECIPES));
        equal(MillState.MAX_ROTATION, MillSlots.data(mill, MillSlots.DATA_MAX_ROTATION, RECIPES));
        equal(0, MillSlots.data(mill, 99, RECIPES));
        equal(0, MillSlots.data(mill, -1, RECIPES));
        mill.insert(RAW_IRON, 2, RECIPES);
        mill.crank();
        for (int i = 0; i < 7; i++) mill.tick(RECIPES);
        equal(7, MillSlots.data(mill, MillSlots.DATA_PROGRESS, RECIPES));
        equal(40, MillSlots.data(mill, MillSlots.DATA_WORK, RECIPES));
        equal(13, MillSlots.data(mill, MillSlots.DATA_ROTATION, RECIPES));
        // Long recipes are scaled into the 16-bit transport with the ratio kept.
        MillRecipes slow = new MillRecipes(List.of(new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 1, 100_000)));
        MillState half = MillState.load(Map.of("inputId", RAW_IRON, "inputCount", 1, "progress", 50_000), slow, ANY);
        int work = MillSlots.data(half, MillSlots.DATA_WORK, slow);
        int progress = MillSlots.data(half, MillSlots.DATA_PROGRESS, slow);
        check(work > 0 && work <= MillSlots.DATA_LIMIT);
        check(progress >= 0 && progress <= work);
        equal(50, MillSlots.scaled(progress, work, 100));
        // Bar arithmetic.
        equal(0, MillSlots.scaled(0, 40, 24));
        equal(0, MillSlots.scaled(5, 0, 24));
        equal(0, MillSlots.scaled(-5, 40, 24));
        equal(12, MillSlots.scaled(20, 40, 24));
        equal(24, MillSlots.scaled(40, 40, 24));
        equal(24, MillSlots.scaled(900, 40, 24));
        equal(60, MillSlots.scaled(MillState.MAX_ROTATION, MillState.MAX_ROTATION, 60));
        for (int value = 0; value <= 40; value++) {
            int pixels = MillSlots.scaled(value, 40, 24);
            check(pixels >= 0 && pixels <= 24);
            check(pixels >= MillSlots.scaled(Math.max(0, value - 1), 40, 24));
        }
    }

    /**
     * Random mix of slot writes (fresh and stale looks), removals, cranks, ticks and reloads against a
     * simulated holder. Whatever happens, items handed in equal items inside plus items handed out,
     * converted through the recipe table.
     */
    private static void slotRandomizedConservation() {
        String[] ids = {RAW_IRON, BONE, "minecraft:dirt", CONCENTRATE, BONE_MEAL};
        for (long seed = 1; seed <= 12; seed++) {
            Random random = new Random(seed * 7919);
            MillState mill = new MillState();
            Map<String, Integer> given = new HashMap<>();   // net items the holder put into the mill
            MillState.Stack[] look = new MillState.Stack[MillSlots.SIZE];
            java.util.Arrays.fill(look, MillState.Stack.EMPTY);
            for (int step = 0; step < 3_000; step++) {
                int action = random.nextInt(100);
                int slot = random.nextInt(MillSlots.SIZE);
                if (action < 10) {
                    look[slot] = MillSlots.view(mill, slot);
                } else if (action < 30) {
                    boolean fresh = random.nextInt(4) != 0;
                    MillState.Stack seen = fresh ? MillSlots.view(mill, slot) : look[slot];
                    MillState.Stack wanted = random.nextInt(5) == 0 ? MillState.Stack.EMPTY
                            : stack(random.nextInt(3) == 0 || seen.isEmpty() ? ids[random.nextInt(ids.length)] : seen.id(),
                                    random.nextInt(80));
                    if (wanted.isEmpty()) wanted = MillState.Stack.EMPTY;
                    boolean plain = random.nextInt(10) != 0;
                    boolean same = !seen.isEmpty() && !wanted.isEmpty() && seen.id().equals(wanted.id());
                    int claimed = seen.isEmpty() ? 0 : same ? Math.max(0, seen.count() - wanted.count()) : seen.count();
                    int offered = wanted.isEmpty() ? 0 : same ? Math.max(0, wanted.count() - seen.count()) : wanted.count();
                    MillSlots.Result result = MillSlots.replace(mill, slot, seen, wanted, plain, RECIPES);
                    check(result.missing() >= 0 && result.missing() <= claimed);
                    check(result.rejected().count() >= 0 && result.rejected().count() <= offered);
                    if (fresh) equal(0, result.missing());
                    if (slot == MillSlots.OUTPUT || !plain) equal(offered, result.rejected().count());
                    if (offered > 0) given.merge(wanted.id(), offered - result.rejected().count(), Integer::sum);
                    if (claimed > 0) given.merge(seen.id(), -(claimed - result.missing()), Integer::sum);
                    look[slot] = MillState.Stack.EMPTY;
                } else if (action < 36) {
                    MillState.Stack removed = MillSlots.remove(mill, slot, random.nextInt(70) - 2);
                    if (!removed.isEmpty()) given.merge(removed.id(), -removed.count(), Integer::sum);
                } else if (action < 48) {
                    mill.crank();
                } else if (action < 50) {
                    mill = MillState.load(mill.save(), RECIPES, ANY);
                } else {
                    mill.tick(RECIPES);
                }
                if (mill.inputCount() < 0 || mill.inputCount() > MillState.MAX_STACK || mill.outputCount() < 0
                        || mill.outputCount() > MillState.MAX_STACK || (mill.inputCount() == 0) != mill.inputId().isEmpty()
                        || (mill.outputCount() == 0) != mill.outputId().isEmpty()) {
                    throw new AssertionError("slot bounds violated at seed " + seed + " step " + step + ": " + mill.save());
                }
                if (mill.inputCount() > 0) check(RECIPES.find(mill.inputId()).isPresent());
            }
            // Ledger per recipe: consumed inputs times batch size equals produced outputs.
            Map<String, Integer> balance = new HashMap<>(given);
            if (mill.inputCount() > 0) balance.merge(mill.inputId(), -mill.inputCount(), Integer::sum);
            if (mill.outputCount() > 0) balance.merge(mill.outputId(), -mill.outputCount(), Integer::sum);
            for (MillRecipes.Recipe recipe : RECIPES.all()) {
                int consumed = balance.getOrDefault(recipe.input(), 0);
                check(consumed >= 0);
                equal(-consumed * recipe.outputCount(), balance.getOrDefault(recipe.output(), 0));
            }
            equal(0, balance.getOrDefault("minecraft:dirt", 0));
        }
    }

    private static void runUntilIdle(MillState mill, int cranks) {
        for (int i = 0; i < cranks; i++) {
            mill.crank();
            int guard = 0;
            while (mill.tick(RECIPES)) {
                if (++guard > 10_000) throw new AssertionError("mill never became idle");
            }
        }
    }

    // --------------------------------------------------------------- motion

    private static MillState mill(String in, int inCount, String out, int outCount, int rotation, int progress) {
        Map<String, Object> data = new HashMap<>();
        data.put("inputId", in);
        data.put("inputCount", inCount);
        data.put("outputId", out);
        data.put("outputCount", outCount);
        data.put("rotation", rotation);
        data.put("progress", progress);
        return MillState.load(data, RECIPES, ANY);
    }

    /** Smallest turn between two angles, in degrees (0..180). */
    private static float turn(float from, float to) {
        float difference = Math.abs(to - from) % 360.0f;
        return difference > 180.0f ? 360.0f - difference : difference;
    }

    private static void sane(MillMotion motion) {
        check(motion.angle() >= 0.0f && motion.angle() < 360.0f);
        check(motion.speed() >= 0.0f && motion.speed() <= MillMotion.TURN_SPEED);
        check(motion.rotation() >= 0 && motion.rotation() <= MillState.MAX_ROTATION);
        check(Float.isFinite(motion.sin()) && Float.isFinite(motion.cos()));
    }

    /** Drives a motion the way the game does: the server state decides what is synced and when. */
    private static final class Rig {
        final MillState mill;
        final MillMotion motion = new MillMotion();
        boolean turning;
        boolean working;
        int syncs;
        long time;

        Rig(MillState mill) {
            this.mill = mill;
            motion.advance(time);
        }

        void crank() {
            if (mill.crank()) sync(true);
        }

        private void sync(boolean force) {
            boolean nowTurning = mill.rotation() > 0;
            boolean nowWorking = nowTurning && mill.canWork(RECIPES);
            if (!force && nowTurning == turning && nowWorking == working) return;
            turning = nowTurning;
            working = nowWorking;
            syncs++;
            motion.syncAt(time, mill.rotation(), working);
        }

        void tick() {
            time++;
            if (mill.tick(RECIPES) || turning || working) sync(false);
            motion.advance(time);
            sane(motion);
        }
    }

    private static void motionSpinUpAndSteadyTurning() {
        MillMotion still = new MillMotion();
        check(still.atRest());
        for (int i = 0; i < 100; i++) still.step();
        equal(0.0f, still.angle());
        equal(0.0f, still.speed());

        Rig rig = new Rig(mill(RAW_IRON, 8, "", 0, 0, 0));
        rig.crank();
        rig.crank();
        rig.crank();
        equal(MillState.MAX_ROTATION, rig.motion.rotation());
        check(rig.motion.working());
        equal(0.0f, rig.motion.angle());
        float previousSpeed = 0.0f;
        float previousAngle = 0.0f;
        float travelled = 0.0f;
        for (int tick = 1; tick <= MillState.MAX_ROTATION; tick++) {
            rig.tick();
            // The prediction follows the server without any further packet.
            equal(rig.mill.rotation(), rig.motion.rotation());
            check(rig.motion.speed() >= previousSpeed);
            check(rig.motion.speed() > 0.0f);
            equal(rig.motion.speed(), turn(previousAngle, rig.motion.angle()), 1.0e-3f);
            travelled += rig.motion.speed();
            previousSpeed = rig.motion.speed();
            previousAngle = rig.motion.angle();
            if (tick == 1) check(rig.motion.speed() < MillMotion.TURN_SPEED / 2);   // eased, not instant
            if (tick >= 20) equal(MillMotion.TURN_SPEED, rig.motion.speed(), 0.01f); // steady while working
        }
        check(travelled > 360.0f);          // more than one full revolution: the angle wrapped
        // Three cranks, then the rotation running out: four updates in sixty ticks, not one per tick.
        equal(4, rig.syncs);
        equal(0, rig.motion.rotation());
        check(!rig.motion.atRest());
    }

    private static void motionSpinDownAndRest() {
        Rig rig = new Rig(mill(RAW_IRON, 8, "", 0, 0, 0));
        rig.crank();
        for (int i = 0; i < MillState.CRANK_ROTATION; i++) rig.tick();
        equal(0, rig.mill.rotation());
        float previousSpeed = rig.motion.speed();
        check(previousSpeed > MillMotion.TURN_SPEED * 0.9f);
        int ticks = 0;
        while (!rig.motion.atRest()) {
            rig.tick();
            check(rig.motion.speed() < previousSpeed);                       // strictly slower every tick
            check(previousSpeed - rig.motion.speed() <= MillMotion.TURN_SPEED * 0.15f); // and never abruptly
            previousSpeed = rig.motion.speed();
            if (++ticks > 200) throw new AssertionError("rotor never came to rest");
        }
        check(ticks >= 10 && ticks <= 60);
        float restAngle = rig.motion.angle();
        for (int i = 0; i < 500; i++) rig.tick();
        equal(restAngle, rig.motion.angle());
        equal(restAngle, rig.motion.angle(0.0f));
        equal(restAngle, rig.motion.angle(0.5f));
        equal(2, rig.syncs);
        // A crank on an empty mill still swings the rotor visibly before it settles.
        Rig empty = new Rig(new MillState());
        empty.crank();
        check(!empty.motion.working());
        float swept = 0.0f;
        for (int i = 0; i < 200; i++) {
            empty.tick();
            swept += empty.motion.speed();
        }
        check(empty.motion.atRest());
        check(swept > 90.0f && swept < 360.0f);
        equal(2, empty.syncs);
    }

    private static void motionSyncIsContinuous() {
        Rig rig = new Rig(mill(RAW_IRON, 8, "", 0, 0, 0));
        rig.crank();
        for (int i = 0; i < 7; i++) rig.tick();
        // An update changes neither the angle nor the speed, at any point of the frame interpolation.
        for (float partial : new float[]{0.0f, 0.25f, 0.5f, 1.0f}) {
            float angleBefore = rig.motion.angle(partial);
            float speedBefore = rig.motion.speed();
            rig.crank();
            equal(angleBefore, rig.motion.angle(partial));
            equal(speedBefore, rig.motion.speed());
            rig.motion.sync(0, false);
            equal(angleBefore, rig.motion.angle(partial));
            rig.motion.sync(rig.mill.rotation(), true);
            equal(angleBefore, rig.motion.angle(partial));
        }
        // Frames between two ticks move monotonically from the previous angle to the current one.
        float before = rig.motion.angle();
        rig.tick();
        equal(before, rig.motion.angle(0.0f), 1.0e-3f);
        equal(rig.motion.angle(), rig.motion.angle(1.0f));
        float last = 0.0f;
        for (int frame = 0; frame <= 20; frame++) {
            float travelled = turn(before, rig.motion.angle(frame / 20.0f));
            check(travelled >= last - 1.0e-3f && travelled <= rig.motion.speed() + 1.0e-3f);
            last = travelled;
        }
        // Across many ticks and random updates no frame-to-frame turn exceeds the top speed.
        Random random = new Random(99);
        float shown = rig.motion.angle(1.0f);
        for (int tick = 0; tick < 2_000; tick++) {
            if (random.nextInt(15) == 0) rig.crank();
            if (random.nextInt(40) == 0) rig.motion.sync(random.nextInt(200) - 50, random.nextBoolean());
            rig.tick();
            for (float partial : new float[]{0.0f, 0.3f, 0.7f, 1.0f}) {
                float next = rig.motion.angle(partial);
                check(next >= 0.0f && next < 360.0f);
                check(turn(shown, next) <= MillMotion.TURN_SPEED + 1.0e-2f);
                shown = next;
            }
        }
        // Out-of-range interpolation factors fall back to the tick's end.
        equal(rig.motion.angle(), rig.motion.angle(Float.NaN));
        equal(rig.motion.angle(), rig.motion.angle(7.0f));
        equal(rig.motion.angle(), rig.motion.angle(-1.0f));
        // Trigonometry matches the shown angle and is reused while it does not change.
        rig.motion.aim(0.5f);
        equal((float) Math.sin(Math.toRadians(rig.motion.angle(0.5f))), rig.motion.sin());
        equal((float) Math.cos(Math.toRadians(rig.motion.angle(0.5f))), rig.motion.cos());
        MillMotion fresh = new MillMotion();
        equal(0.0f, fresh.sin());
        equal(1.0f, fresh.cos());
    }

    private static void motionPausesWhenOutputIsFull() {
        // Output full of another product: the mill cannot work, the rotation decays twice as fast.
        Rig blocked = new Rig(mill(RAW_IRON, 8, BONE_MEAL, 64, 0, 0));
        Rig free = new Rig(mill(RAW_IRON, 8, "", 0, 0, 0));
        blocked.crank();
        free.crank();
        check(!blocked.motion.working());
        check(free.motion.working());
        int blockedTicks = 0;
        int freeTicks = 0;
        float blockedSweep = 0.0f;
        float freeSweep = 0.0f;
        for (int i = 0; i < 300; i++) {
            blocked.tick();
            free.tick();
            equal(blocked.mill.rotation(), blocked.motion.rotation());
            equal(free.mill.rotation(), free.motion.rotation());
            if (!blocked.motion.atRest()) blockedTicks++;
            if (!free.motion.atRest()) freeTicks++;
            blockedSweep += blocked.motion.speed();
            freeSweep += free.motion.speed();
        }
        check(blocked.motion.atRest() && free.motion.atRest());
        check(blockedTicks < freeTicks);
        check(blockedSweep < freeSweep);
        equal(8, blocked.mill.inputCount());
        equal(0, blocked.mill.progress());
        // The paused rotor stays exactly where it stopped until the next crank.
        float paused = blocked.motion.angle();
        for (int i = 0; i < 200; i++) blocked.tick();
        equal(paused, blocked.motion.angle());
        // Work stopping mid-turn (the output fills up) is synced once and the rotor runs out early.
        Rig filling = new Rig(mill(RAW_IRON, 8, CONCENTRATE, 62, 0, 39));
        equal(39, filling.mill.progress());
        filling.crank();
        filling.crank();
        check(filling.motion.working());
        filling.tick();                      // finishes one item: 64 concentrate, no room for more
        equal(64, filling.mill.outputCount());
        check(!filling.motion.working());
        equal(3, filling.syncs);
        int left = 0;
        while (filling.mill.rotation() > 0) {
            filling.tick();
            equal(filling.mill.rotation(), filling.motion.rotation());
            left++;
        }
        equal(MillState.CRANK_ROTATION, left);   // 39 units at 2 per idle tick
        equal(4, filling.syncs);
    }

    private static void motionClockAndBounds() {
        // The first advance only records the clock; a standing or reversed clock integrates nothing.
        MillMotion motion = new MillMotion();
        motion.sync(MillState.MAX_ROTATION, true);
        motion.advance(1_000);
        equal(0.0f, motion.angle());
        motion.advance(1_000);
        motion.advance(990);
        equal(0.0f, motion.angle());
        equal(MillState.MAX_ROTATION, motion.rotation());
        motion.advance(991);
        check(motion.angle() > 0.0f);
        equal(MillState.MAX_ROTATION - 1, motion.rotation());
        // A huge gap is bounded and equals stepping the full run-out one tick at a time.
        MillMotion stepped = new MillMotion();
        stepped.sync(MillState.MAX_ROTATION, true);
        stepped.step();
        for (int i = 0; i < MillMotion.MAX_CATCH_UP; i++) stepped.step();
        motion.advance(Long.MAX_VALUE);
        check(motion.atRest() && stepped.atRest());
        equal(stepped.angle(), motion.angle());
        motion.advance(Long.MIN_VALUE + 5);
        motion.advance(0);
        check(motion.atRest());
        // Hostile values are clamped.
        motion.sync(Integer.MAX_VALUE, true);
        equal(MillState.MAX_ROTATION, motion.rotation());
        motion.sync(Integer.MIN_VALUE, true);
        equal(0, motion.rotation());
        check(!motion.working());
        // Determinism and long-run stability under arbitrary input.
        float[] first = motionRun(4242);
        float[] second = motionRun(4242);
        equal(first.length, second.length);
        for (int i = 0; i < first.length; i++) equal(first[i], second[i]);
        // Constant cranking for a long time: the angle keeps wrapping and nothing drifts out of range.
        MillMotion endless = new MillMotion();
        endless.advance(0);
        for (long tick = 1; tick <= 200_000; tick++) {
            if (tick % 10 == 0) endless.sync(MillState.MAX_ROTATION, true);
            endless.advance(tick);
            if (tick % 997 == 0) sane(endless);
        }
        equal(MillMotion.TURN_SPEED, endless.speed(), 0.01f);
    }

    private static float[] motionRun(long seed) {
        Random random = new Random(seed);
        MillMotion motion = new MillMotion();
        float[] trace = new float[3_000];
        long time = random.nextInt(1_000);
        for (int i = 0; i < trace.length; i++) {
            int action = random.nextInt(20);
            if (action == 0) motion.sync(random.nextInt(MillState.MAX_ROTATION + 1), random.nextBoolean());
            else if (action == 1) motion.syncAt(time, random.nextInt(300) - 100, random.nextBoolean());
            time += action == 2 ? random.nextInt(400) : action == 3 ? -random.nextInt(5) : 1;
            motion.advance(time);
            float partial = random.nextFloat();
            motion.aim(partial);
            sane(motion);
            float angle = motion.angle(partial);
            check(angle >= 0.0f && angle < 360.0f);
            trace[i] = angle;
        }
        return trace;
    }

    // ------------------------------------------------------------ resources

    private static final String ASSETS = "assets/" + IndustryIds.MOD_ID + "/";
    private static final String DATA = "data/" + IndustryIds.MOD_ID + "/";

    private static void resources() throws IOException {
        Map<String, Object> mod = object(json("fabric.mod.json"));
        equal(IndustryIds.MOD_ID, mod.get("id"));
        equal("MIT", mod.get("license"));
        check(object(mod.get("depends")).containsKey("jonacraft_core"));
        String entrypoint = (String) list(object(mod.get("entrypoints")).get("main")).get(0);
        check(exists(entrypoint.replace('.', '/') + ".class"));
        // The client entrypoint is declared separately, exists, and lives with the screen in the client package.
        List<Object> clientEntrypoints = list(object(mod.get("entrypoints")).get("client"));
        equal(1, clientEntrypoints.size());
        String clientEntrypoint = (String) clientEntrypoints.get(0);
        check(clientEntrypoint.contains(".client."));
        check(!entrypoint.contains(".client."));
        check(exists(clientEntrypoint.replace('.', '/') + ".class"));
        String clientPackage = clientEntrypoint.substring(0, clientEntrypoint.lastIndexOf('.')).replace('.', '/');
        check(exists(clientPackage + "/ProcessingScreen.class"));
        check(exists(clientPackage + "/RotatingPartRenderer.class"));
        check(exists(entrypoint.substring(0, entrypoint.lastIndexOf('.')).replace('.', '/') + "/ProcessingMenu.class"));
        equal("*", mod.get("environment"));

        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        equal(en.keySet(), de.keySet());
        for (Object value : en.values()) check(value instanceof String s && !s.isBlank());
        for (Object value : de.values()) check(value instanceof String s && !s.isBlank());

        for (String block : IndustryIds.BLOCKS) {
            check(en.containsKey("block." + IndustryIds.MOD_ID + "." + block));
            Map<String, Object> variants = object(object(json(ASSETS + "blockstates/" + block + ".json")).get("variants"));
            check(!variants.isEmpty());
            for (Object variant : variants.values()) {
                model(modelPath((String) object(variant).get("model")));
            }
            model(ASSETS + "models/item/" + block + ".json");
            Map<String, Object> loot = object(json(DATA + "loot_table/blocks/" + block + ".json"));
            equal("minecraft:block", loot.get("type"));
            check(loot.toString().contains(IndustryIds.id(block)));
            Map<String, Object> recipe = object(json(DATA + "recipe/" + block + ".json"));
            equal(IndustryIds.id(block), object(recipe.get("result")).get("id"));
            shapedRecipe(recipe);
            boolean wooden = IndustryIds.AXE_BLOCKS.contains(block);
            Map<String, Object> tag = object(json("data/minecraft/tags/block/mineable/" + (wooden ? "axe" : "pickaxe") + ".json"));
            Map<String, Object> otherTag = object(json("data/minecraft/tags/block/mineable/" + (wooden ? "pickaxe" : "axe") + ".json"));
            check(!list(otherTag.get("values")).contains(IndustryIds.id(block)));
            check(en.containsKey("tooltip." + IndustryIds.MOD_ID + "." + block) || IndustryIds.MACHINES.contains(block));
            check(list(tag.get("values")).contains(IndustryIds.id(block)));
            equal(Boolean.FALSE, tag.get("replace"));
        }
        for (String item : IndustryIds.ITEMS) {
            check(en.containsKey("item." + IndustryIds.MOD_ID + "." + item));
            model(ASSETS + "models/item/" + item + ".json");
        }
        for (String kind : new String[]{"smelting", "blasting"}) {
            Map<String, Object> recipe = object(json(DATA + "recipe/iron_ingot_from_" + kind + "_iron_concentrate.json"));
            equal("minecraft:" + kind, recipe.get("type"));
            equal(IndustryIds.id(IndustryIds.IRON_CONCENTRATE), object(recipe.get("ingredient")).get("item"));
            equal("minecraft:iron_ingot", object(recipe.get("result")).get("id"));
            check(((Number) recipe.get("cookingtime")).intValue() > 0);
        }
        // Every mill output owned by this mod is a registered item id; own inputs likewise.
        for (MillRecipes.Recipe recipe : RECIPES.all()) {
            for (String id : new String[]{recipe.input(), recipe.output()}) {
                if (id.startsWith(IndustryIds.MOD_ID + ":")) {
                    String path = id.substring(IndustryIds.MOD_ID.length() + 1);
                    check(IndustryIds.ITEMS.contains(path) || IndustryIds.BLOCKS.contains(path));
                }
            }
        }
        // Every translatable string used by the hand mill code, in both languages (key sets are equal).
        String[] keys = {
                "container.%s.hand_mill",
                "message.%s.hand_mill.status", "message.%s.hand_mill.input_blocked", "message.%s.hand_mill.open_hint",
                "tooltip.%s.hand_mill.crank", "tooltip.%s.hand_mill.open",
                "gui.%s.hand_mill.progress", "gui.%s.hand_mill.rotation", "gui.%s.hand_mill.rotation_hint",
                "gui.%s.hand_mill.crank", "gui.%s.hand_mill.crank_hint"};
        for (String key : keys) {
            String full = String.format(key, IndustryIds.MOD_ID);
            check(en.containsKey(full));
            check(de.containsKey(full));
        }
        // Format arguments must survive translation.
        for (String key : en.keySet()) {
            equal(placeholders((String) en.get(key)), placeholders((String) de.get(key)));
        }
        equal(4, placeholders((String) en.get("message." + IndustryIds.MOD_ID + ".hand_mill.status")));
        equal(2, placeholders((String) en.get("gui." + IndustryIds.MOD_ID + ".hand_mill.rotation")));
        equal(1, placeholders((String) en.get("gui." + IndustryIds.MOD_ID + ".hand_mill.progress")));
        // Classic blit layout: 256x256 canvas holding the 176x166 panel and its overlays.
        png(ASSETS + "textures/gui/container/" + IndustryIds.HAND_MILL + ".png", 256, 256);
    }

    /**
     * The block model is split for the animation: the blockstate model holds what stands still, the rotor
     * model what the renderer turns, and the item model everything. Nothing may be lost, doubled or changed
     * by the split, and the rotor must clear the static parts at every angle.
     */
    private static void splitModels() throws IOException {
        String block = IndustryIds.HAND_MILL;
        Map<String, Object> base = object(json(ASSETS + "models/block/" + block + ".json"));
        Map<String, Object> rotor = object(json(ASSETS + "models/block/" + block + "_rotor.json"));
        Map<String, Object> item = object(json(ASSETS + "models/item/" + block + ".json"));
        model(ASSETS + "models/block/" + block + "_rotor.json");
        // Every blockstate variant uses the static model.
        Map<String, Object> variants = object(object(json(ASSETS + "blockstates/" + block + ".json")).get("variants"));
        equal(4, variants.size());
        for (Object variant : variants.values()) {
            equal(IndustryIds.id("block/" + block), object(variant).get("model"));
        }
        // The item model is self-contained and complete, with its display transforms.
        equal("minecraft:block/block", item.get("parent"));
        check(object(item.get("display")).containsKey("gui"));
        List<Object> staticElements = list(base.get("elements"));
        List<Object> rotorElements = list(rotor.get("elements"));
        List<Object> itemElements = list(item.get("elements"));
        equal(itemElements.size(), staticElements.size() + rotorElements.size());
        List<Object> joined = new ArrayList<>(staticElements);
        joined.addAll(rotorElements);
        for (Object element : itemElements) check(joined.remove(element));
        check(joined.isEmpty());
        Map<String, Object> itemTextures = object(item.get("textures"));
        for (Map<String, Object> part : List.of(base, rotor)) {
            for (Map.Entry<String, Object> texture : object(part.get("textures")).entrySet()) {
                if (!texture.getKey().equals("particle")) equal(itemTextures.get(texture.getKey()), texture.getValue());
            }
        }
        // Moving parts are exactly the runner stone and the crank; none of them is left in the static model.
        boolean runner = false;
        boolean crank = false;
        for (Object raw : rotorElements) {
            Map<String, Object> element = object(raw);
            String name = (String) element.get("name");
            check(name.startsWith("runner_") || name.startsWith("crank_"));
            runner |= name.startsWith("runner_");
            crank |= name.startsWith("crank_");
            check(!element.containsKey("rotation"));
            // A turning face can never be hidden by a neighbouring block.
            for (Object face : object(element.get("faces")).values()) check(!object(face).containsKey("cullface"));
        }
        check(runner && crank);
        for (Object raw : staticElements) {
            String name = (String) object(raw).get("name");
            check(!name.startsWith("runner_") && !name.startsWith("crank_"));
        }
        // Clearance: where a rotor box and a static box share a height range, one lies entirely inside the
        // circle the other one stays outside of (axis through the block centre). Touching is allowed.
        for (Object rawMoving : rotorElements) {
            double[] movingFrom = numbers(object(rawMoving).get("from"), 3);
            double[] movingTo = numbers(object(rawMoving).get("to"), 3);
            check(outerRadius(movingFrom, movingTo) <= 8.1);   // stays within the block column while turning
            for (Object rawStatic : staticElements) {
                double[] from = numbers(object(rawStatic).get("from"), 3);
                double[] to = numbers(object(rawStatic).get("to"), 3);
                if (movingFrom[1] >= to[1] || movingTo[1] <= from[1]) continue;
                check(innerRadius(movingFrom, movingTo) >= outerRadius(from, to)
                        || innerRadius(from, to) >= outerRadius(movingFrom, movingTo));
            }
        }
    }

    /** Largest horizontal distance of a box from the vertical axis through (8, 8). */
    private static double outerRadius(double[] from, double[] to) {
        double x = Math.max(Math.abs(from[0] - 8), Math.abs(to[0] - 8));
        double z = Math.max(Math.abs(from[2] - 8), Math.abs(to[2] - 8));
        return Math.hypot(x, z);
    }

    /** Smallest horizontal distance of a box from the vertical axis through (8, 8); 0 when it contains the axis. */
    private static double innerRadius(double[] from, double[] to) {
        double x = from[0] > 8 ? from[0] - 8 : to[0] < 8 ? 8 - to[0] : 0;
        double z = from[2] > 8 ? from[2] - 8 : to[2] < 8 ? 8 - to[2] : 0;
        return Math.hypot(x, z);
    }

    /** Counts %s arguments; a literal percent sign is written as %%. */
    private static int placeholders(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) != '%') continue;
            check(i + 1 < text.length());
            char next = text.charAt(++i);
            check(next == 's' || next == '%');
            if (next == 's') count++;
        }
        return count;
    }

    /** sounds.json parses, matches the registered events both ways, every file is Ogg, subtitles in both languages. */
    private static void sounds() throws IOException {
        // Belt sound rule: one emitter in every BELT_SOUND_SPACING belts of a straight line, either axis.
        int alongX = 0, alongZ = 0;
        for (int i = -8; i < 8; i++) {
            if (TransportRules.beltEmits(i, 5)) alongX++;
            if (TransportRules.beltEmits(-3, i)) alongZ++;
        }
        equal(16 / TransportRules.BELT_SOUND_SPACING, alongX);
        equal(16 / TransportRules.BELT_SOUND_SPACING, alongZ);
        equal(1.0f, TransportRules.beltPitch(BeltTrack.SLOW));
        check(Math.abs(TransportRules.beltPitch(BeltTrack.FAST) - 1.25f) < 1e-6);
        // The loop file, the restart period and the pitch fit together: the core played at the pitch lasts exactly
        // one period, and the file (core plus overlap) is at least that long, so there is never a gap.
        double fileSeconds;
        try (InputStream in = open(ASSETS + "sounds/belt/run.ogg")) {
            fileSeconds = oggSeconds(in.readAllBytes());
        }
        check(Math.abs(fileSeconds - (TransportRules.BELT_SOUND_CORE + TransportRules.BELT_SOUND_OVERLAP)) < 0.01);
        equal(TransportRules.BELT_SOUND_LOOP, (int) Math.round(TransportRules.BELT_SOUND_CORE * 20));
        for (int speed : new int[]{BeltTrack.SLOW, BeltTrack.FAST}) {
            float pitch = TransportRules.beltPitch(speed);
            int period = TransportRules.beltSoundPeriod(speed);
            check(Math.abs(TransportRules.BELT_SOUND_CORE * 20 / pitch - period) < 1e-6);
            check(fileSeconds * 20 / pitch >= period);
        }
        equal(40, TransportRules.beltSoundPeriod(BeltTrack.SLOW));
        equal(32, TransportRules.beltSoundPeriod(BeltTrack.FAST));
        check(TransportRules.BELT_SOUND_VOICES > 0 && TransportRules.BELT_SOUND_VOICES <= 8);
        Map<String, Object> sounds = object(json(ASSETS + "sounds.json"));
        equal(Set.copyOf(IndustryIds.SOUND_EVENTS), sounds.keySet());
        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        for (String event : IndustryIds.SOUND_EVENTS) {
            Map<String, Object> entry = object(sounds.get(event));
            String subtitle = (String) entry.get("subtitle");
            equal("subtitles." + IndustryIds.MOD_ID + "." + event, subtitle);
            check(en.get(subtitle) instanceof String s && !s.isBlank());
            check(de.get(subtitle) instanceof String s && !s.isBlank());
            List<Object> files = list(entry.get("sounds"));
            if (IndustryIds.LOOP_SOUNDS.contains(event)) equal(1, files.size());
            else check(files.size() >= 3);
            for (Object file : files) {
                String name;
                if (file instanceof String plain) {
                    name = plain;
                } else {
                    Map<String, Object> described = object(file);
                    name = (String) described.get("name");
                    Object distance = described.get("attenuation_distance");
                    check(distance == null || ((Number) distance).intValue() > 0 && ((Number) distance).intValue() <= 16);
                }
                check(name.startsWith(IndustryIds.MOD_ID + ":"));
                try (InputStream in = open(ASSETS + "sounds/" + name.substring(IndustryIds.MOD_ID.length() + 1) + ".ogg")) {
                    byte[] head = in.readNBytes(4);
                    equal("OggS", new String(head, StandardCharsets.US_ASCII));
                    check(in.readAllBytes().length > 1000);
                }
            }
        }
    }

    /** Every item id a flour recipe uses exists (ours registered, vanilla from a known list); yields are sane. */
    private static void flourRecipes() throws IOException {
        Set<String> vanilla = Set.of("minecraft:water_bucket", "minecraft:milk_bucket", "minecraft:sugar", "minecraft:egg",
                "minecraft:cocoa_beans", "minecraft:pumpkin", "minecraft:bread", "minecraft:cake", "minecraft:cookie",
                "minecraft:pumpkin_pie");
        Map<String, Integer> resultCounts = new HashMap<>();
        for (String name : IndustryIds.FLOUR_RECIPES) {
            String path = DATA + "recipe/" + name + ".json";
            Map<String, Object> recipe = object(json(path));
            String type = (String) recipe.get("type");
            List<String> ids = new ArrayList<>();
            switch (type) {
                case "minecraft:crafting_shapeless" -> {
                    List<Object> ingredients = list(recipe.get("ingredients"));
                    check(!ingredients.isEmpty() && ingredients.size() <= 9);
                    for (Object ingredient : ingredients) ids.add((String) object(ingredient).get("item"));
                }
                case "minecraft:crafting_shaped" -> {
                    shapedRecipe(recipe);
                    for (Object ingredient : object(recipe.get("key")).values()) ids.add((String) object(ingredient).get("item"));
                }
                case "minecraft:smelting", "minecraft:smoking", "minecraft:campfire_cooking" -> {
                    ids.add((String) object(recipe.get("ingredient")).get("item"));
                    int time = ((Number) recipe.get("cookingtime")).intValue();
                    check(time >= 100 && time <= 600);
                    equal("food", recipe.get("category"));
                }
                default -> throw new AssertionError("Unexpected recipe type " + type + " in " + path);
            }
            Map<String, Object> result = object(recipe.get("result"));
            ids.add((String) result.get("id"));
            int count = result.containsKey("count") ? ((Number) result.get("count")).intValue() : 1;
            check(count >= 1 && count <= 64);
            resultCounts.put(name, count);
            check(ids.contains(IndustryIds.id(IndustryIds.FLOUR)) || ids.contains(IndustryIds.id(IndustryIds.DOUGH)));
            for (String id : ids) {
                check(id != null);
                if (id.startsWith(IndustryIds.MOD_ID + ":")) check(IndustryIds.ITEMS.contains(id.substring(IndustryIds.MOD_ID.length() + 1)));
                else check(vanilla.contains(id));
            }
        }
        // Balance: one wheat mills to one flour; dough beats vanilla's 3 wheat per bread but never reaches 1:1.
        Map<String, Object> wheat = object(json(DATA + "recipe/milling/wheat.json"));
        equal(1, ((Number) object(wheat.get("result")).get("count")).intValue());
        int flourPerBatch = 0;
        for (Object ingredient : list(object(json(DATA + "recipe/dough.json")).get("ingredients"))) {
            if (IndustryIds.id(IndustryIds.FLOUR).equals(object(ingredient).get("item"))) flourPerBatch++;
        }
        double wheatPerBread = (double) flourPerBatch / resultCounts.get("dough") / resultCounts.get("bread_from_smelting_dough");
        check(wheatPerBread < 3.0 && wheatPerBread > 1.0);
        check(resultCounts.get("cookie_from_flour") > 8);
        check(resultCounts.get("pumpkin_pie_from_flour") > 1);
        png16(ASSETS + "textures/item/dough.png");
    }

    /** Pile growth: round-robin, cap, blocked neighbours never chosen, settings clamped. */
    private static void debrisRule() {
        int B = DebrisRule.BLOCKED;
        int[] ring = {0, 0, 0, 0, 0, 0, 0, 0};
        // Round-robin from the cursor until every neighbour reaches the cap, then nothing more.
        int cursor = 0;
        int placed = 0;
        for (int step = 0; step < 100; step++) {
            int chosen = DebrisRule.choose(ring, cursor, 3);
            if (chosen < 0) break;
            equal(cursor % 8, chosen);
            ring[chosen] = DebrisRule.grown(ring[chosen]);
            cursor = chosen + 1;
            placed++;
        }
        equal(24, placed);
        for (int value : ring) equal(3, value);
        // Blocked neighbours are skipped and never change; an all-blocked ring gives nothing.
        int[] mixed = {B, 2, B, 0, B, B, 1, B};
        equal(1, DebrisRule.choose(mixed, 0, 3));
        equal(3, DebrisRule.choose(mixed, 2, 3));
        equal(6, DebrisRule.choose(mixed, 4, 3));
        equal(3, DebrisRule.choose(mixed, 0, 2));
        equal(-1, DebrisRule.choose(new int[]{B, B, B, B, B, B, B, B}, 5, 3));
        equal(-1, DebrisRule.choose(new int[]{3, B, 3, 3, B, 3, 3, 3}, 0, 3));
        equal(-1, DebrisRule.choose(new int[3], 0, 3));
        equal(-1, DebrisRule.choose(null, 0, 3));
        // Cap never above the limit, even if asked; negative cursors wrap.
        equal(0, DebrisRule.choose(new int[]{4, 4, 4, 4, 4, 4, 4, 0}, -1, 8) == 7 ? 0 : 1);
        equal(-1, DebrisRule.choose(new int[]{4, 4, 4, 4, 4, 4, 4, 4}, 0, 99));
        equal(7, DebrisRule.choose(new int[]{1, 1, 1, 1, 1, 1, 1, 1}, -1, 3));
        // Settings: defaults, clamping, garbage.
        DebrisRule.Settings defaults = DebrisRule.Settings.from(Map.of());
        equal(DebrisRule.Settings.DEFAULTS, defaults);
        check(defaults.accumulation());
        DebrisRule.Settings off = DebrisRule.Settings.from(Map.of("debris.accumulation", " FALSE ", "debris.max_layers", "99",
                "debris.logs_per_layer", "0"));
        check(!off.accumulation());
        equal(DebrisRule.MAX_LAYERS_LIMIT, off.maxLayers());
        equal(1, off.logsPerLayer());
        DebrisRule.Settings junk = DebrisRule.Settings.from(Map.of("debris.accumulation", "maybe", "debris.max_layers", "x",
                "debris.logs_per_layer", "-5"));
        equal(DebrisRule.DEFAULT_ACCUMULATION, junk.accumulation());
        equal(DebrisRule.DEFAULT_MAX_LAYERS, junk.maxLayers());
        equal(1, junk.logsPerLayer());
        equal(8, DebrisRule.OFFSETS.length);
        Set<String> offsets = new java.util.HashSet<>();
        for (int[] offset : DebrisRule.OFFSETS) {
            check(Math.abs(offset[0]) <= 1 && Math.abs(offset[1]) <= 1 && (offset[0] != 0 || offset[1] != 0));
            offsets.add(offset[0] + "," + offset[1]);
        }
        equal(8, offsets.size());
    }

    /** The sawdust pile block: eight layer variants, models, texture, loot per layer, shovel tag, names. */
    private static void sawdustPileResources() throws IOException {
        String pile = IndustryIds.SAWDUST_PILE;
        check(!IndustryIds.BLOCKS.contains(pile));
        Map<String, Object> variants = object(object(json(ASSETS + "blockstates/" + pile + ".json")).get("variants"));
        equal(8, variants.size());
        for (int layers = 1; layers <= 8; layers++) {
            String model = (String) object(variants.get("layers=" + layers)).get("model");
            Map<String, Object> textures = object(object(json(modelPath(model))).get("textures"));
            for (Object texture : textures.values()) equal(IndustryIds.id("block/" + pile), texture);
        }
        png16(ASSETS + "textures/block/" + pile + ".png");
        Map<String, Object> loot = object(json(DATA + "loot_table/blocks/" + pile + ".json"));
        equal("minecraft:block", loot.get("type"));
        Map<String, Object> entry = object(list(object(list(loot.get("pools")).get(0)).get("entries")).get(0));
        equal(IndustryIds.id(IndustryIds.SAWDUST), entry.get("name"));
        int counted = 0;
        for (Object function : list(entry.get("functions"))) {
            Map<String, Object> f = object(function);
            if (!"minecraft:set_count".equals(f.get("function"))) continue;
            Map<String, Object> condition = object(list(f.get("conditions")).get(0));
            int layers = Integer.parseInt((String) object(condition.get("properties")).get("layers"));
            equal(layers * DebrisRule.SAWDUST_PER_LAYER, ((Number) f.get("count")).intValue());
            counted++;
        }
        equal(8, counted);
        check(list(object(json("data/minecraft/tags/block/mineable/shovel.json")).get("values")).contains(IndustryIds.id(pile)));
        check(object(json(ASSETS + "lang/en_us.json")).containsKey("block." + IndustryIds.MOD_ID + "." + pile));
        check(object(json(ASSETS + "lang/de_de.json")).containsKey("block." + IndustryIds.MOD_ID + "." + pile));
    }

    private static void shapedRecipe(Map<String, Object> recipe) {
        equal("minecraft:crafting_shaped", recipe.get("type"));
        List<Object> pattern = list(recipe.get("pattern"));
        Map<String, Object> key = object(recipe.get("key"));
        check(!pattern.isEmpty() && pattern.size() <= 3);
        int width = ((String) pattern.get(0)).length();
        for (Object row : pattern) {
            String text = (String) row;
            equal(width, text.length());
            check(width >= 1 && width <= 3);
            for (char c : text.toCharArray()) check(c == ' ' || key.containsKey(String.valueOf(c)));
        }
        for (Map.Entry<String, Object> entry : key.entrySet()) {
            check(String.join("", pattern.toArray(String[]::new)).contains(entry.getKey()));
            Map<String, Object> ingredient = object(entry.getValue());
            check(ingredient.containsKey("item") ^ ingredient.containsKey("tag"));
        }
    }

    private static String modelPath(String id) {
        int colon = id.indexOf(':');
        check(colon > 0);
        return "assets/" + id.substring(0, colon) + "/models/" + id.substring(colon + 1) + ".json";
    }

    /** Validates one of our models, following parents inside our namespace. Returns its texture variables. */
    private static Map<String, Object> model(String path) throws IOException {
        Map<String, Object> model = object(json(path));
        Map<String, Object> textures = new HashMap<>();
        Object parent = model.get("parent");
        if (parent instanceof String parentId && parentId.startsWith(IndustryIds.MOD_ID + ":")) {
            textures.putAll(model(modelPath(parentId)));
        } else {
            check(parent instanceof String p && p.startsWith("minecraft:"));
        }
        if (model.containsKey("textures")) textures.putAll(object(model.get("textures")));
        for (Object value : textures.values()) {
            String texture = (String) value;
            check(texture.startsWith(IndustryIds.MOD_ID + ":"));
            png16(ASSETS + "textures/" + texture.substring(IndustryIds.MOD_ID.length() + 1) + ".png");
        }
        if (model.containsKey("elements")) {
            check(textures.containsKey("particle"));
            List<Object> elements = list(model.get("elements"));
            check(!elements.isEmpty());
            for (Object raw : elements) {
                Map<String, Object> element = object(raw);
                double[] from = numbers(element.get("from"), 3);
                double[] to = numbers(element.get("to"), 3);
                for (int axis = 0; axis < 3; axis++) {
                    check(from[axis] >= -16 && to[axis] <= 32 && from[axis] < to[axis]);
                }
                Map<String, Object> faces = object(element.get("faces"));
                check(!faces.isEmpty());
                for (Map.Entry<String, Object> entry : faces.entrySet()) {
                    check(Set.of("down", "up", "north", "south", "west", "east").contains(entry.getKey()));
                    Map<String, Object> face = object(entry.getValue());
                    String reference = (String) face.get("texture");
                    check(reference.startsWith("#") && textures.containsKey(reference.substring(1)));
                    double[] uv = numbers(face.get("uv"), 4);
                    for (double v : uv) check(v >= 0 && v <= 16);
                    check(uv[0] != uv[2] && uv[1] != uv[3]);
                    if (face.containsKey("cullface")) equal(entry.getKey(), face.get("cullface"));
                }
            }
        }
        return textures;
    }

    private static double[] numbers(Object value, int size) {
        List<Object> list = list(value);
        equal(size, list.size());
        double[] result = new double[size];
        for (int i = 0; i < size; i++) result[i] = ((Number) list.get(i)).doubleValue();
        return result;
    }

    private static void png16(String path) throws IOException { png(path, 16, 16); }

    private static void png(String path, int width, int height) throws IOException {
        try (InputStream raw = open(path); DataInputStream in = new DataInputStream(raw)) {
            equal(0x89504E470D0A1A0AL, in.readLong());
            in.readInt();
            equal(0x49484452, in.readInt()); // IHDR
            equal(width, in.readInt());
            equal(height, in.readInt());
        }
    }

    private static boolean exists(String path) {
        return IndustrySelfTest.class.getClassLoader().getResource(path) != null;
    }

    private static InputStream open(String path) {
        InputStream stream = IndustrySelfTest.class.getClassLoader().getResourceAsStream(path);
        if (stream == null) throw new AssertionError("Missing resource: " + path);
        checks++;
        return stream;
    }

    private static Object json(String path) throws IOException {
        try (InputStream stream = open(path)) {
            try {
                return new Json(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).document();
            } catch (RuntimeException exception) {
                throw new AssertionError("Invalid JSON in " + path + ": " + exception.getMessage(), exception);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        if (!(value instanceof Map)) throw new AssertionError("Expected JSON object but got " + value);
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        if (!(value instanceof List)) throw new AssertionError("Expected JSON array but got " + value);
        return (List<Object>) value;
    }

    /** Minimal strict JSON reader for test resources (objects, arrays, strings, numbers, literals). */
    private static final class Json {
        private final String text;
        private int at;

        Json(String text) { this.text = text; }

        Object document() {
            Object value = value();
            space();
            if (at != text.length()) throw error("trailing content");
            return value;
        }

        private Object value() {
            space();
            if (at >= text.length()) throw error("unexpected end");
            char c = text.charAt(at);
            if (c == '{') {
                at++;
                Map<String, Object> map = new LinkedHashMap<>();
                space();
                if (peek('}')) return map;
                do {
                    space();
                    String key = string();
                    space();
                    expect(':');
                    if (map.put(key, value()) != null) throw error("duplicate key " + key);
                    space();
                } while (peek(','));
                expect('}');
                return map;
            }
            if (c == '[') {
                at++;
                List<Object> values = new ArrayList<>();
                space();
                if (peek(']')) return values;
                do {
                    values.add(value());
                    space();
                } while (peek(','));
                expect(']');
                return values;
            }
            if (c == '"') return string();
            if (text.startsWith("true", at)) { at += 4; return Boolean.TRUE; }
            if (text.startsWith("false", at)) { at += 5; return Boolean.FALSE; }
            int start = at;
            while (at < text.length() && "+-0123456789.eE".indexOf(text.charAt(at)) >= 0) at++;
            if (start == at) throw error("unexpected character '" + c + "'");
            return Double.valueOf(text.substring(start, at));
        }

        private String string() {
            expect('"');
            StringBuilder builder = new StringBuilder();
            while (true) {
                if (at >= text.length()) throw error("unterminated string");
                char c = text.charAt(at++);
                if (c == '"') return builder.toString();
                if (c == '\\') {
                    char escaped = text.charAt(at++);
                    switch (escaped) {
                        case '"', '\\', '/' -> builder.append(escaped);
                        case 'n' -> builder.append('\n');
                        case 't' -> builder.append('\t');
                        case 'u' -> { builder.append((char) Integer.parseInt(text.substring(at, at + 4), 16)); at += 4; }
                        default -> throw error("unsupported escape");
                    }
                } else {
                    builder.append(c);
                }
            }
        }

        private void space() { while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++; }
        private boolean peek(char c) {
            if (at < text.length() && text.charAt(at) == c) { at++; return true; }
            return false;
        }
        private void expect(char c) { if (!peek(c)) throw error("expected '" + c + "'"); }
        private RuntimeException error(String message) { return new IllegalStateException(message + " at offset " + at); }
    }

    // -------------------------------------------------------------- helpers

    /** Client draw caps: profile mapping (docs/design/PERFORMANCE.md) and "an explicit value always wins". */
    /**
     * Every block entity renderer in the client package must answer getViewDistance (so the profile's distances
     * apply), and none may be registered as a bare lambda (that silently keeps Minecraft's fixed 64 blocks).
     */
    private static void rendererDistances() throws IOException {
        Path client = Path.of("src", "main", "java", "io", "github", "codingjona", "jonacraft", "industry", "client");
        if (!Files.isDirectory(client)) client = Path.of("industry").resolve(client);
        check(Files.isDirectory(client));
        int renderers = 0;
        try (var files = Files.list(client)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                if (source.contains("implements BlockEntityRenderer")) {
                    renderers++;
                    check(source.contains("public int getViewDistance()"));
                }
            }
        }
        check(renderers >= 3);   // rotating part, belt, composite
        String registration = Files.readString(client.resolve("JonaCraftIndustryClient.java"));
        // A renderer lambda takes six arguments: (entity, partialTick, poseStack, buffers, light, overlay) -> ...
        check(!java.util.regex.Pattern.compile("\\(\\s*\\w+(\\s*,\\s*\\w+){5}\\s*\\)\\s*->")
                .matcher(registration).find());
        check(registration.contains("BlockEntityRenderers.register"));
    }

    private static void clientDetail() {
        check(ClientDetail.defaults(PerformanceProfile.BALANCED).equals(new ClientDetail(64, 64, 1)));
        check(ClientDetail.defaults(PerformanceProfile.BALANCED).wheelDistance() == 128);
        check(ClientDetail.defaults(PerformanceProfile.PERFORMANCE).equals(new ClientDetail(24, 32, 2)));
        check(ClientDetail.defaults(PerformanceProfile.ULTRA).equals(new ClientDetail(64, 96, 1)));
        check(ClientDetail.defaults(null).equals(ClientDetail.defaults(PerformanceProfile.BALANCED)));
        for (PerformanceProfile p : PerformanceProfile.values()) {
            check(ClientDetail.resolve(Map.of(), p).equals(ClientDetail.defaults(p)));
            check(ClientDetail.resolve(null, p).equals(ClientDetail.defaults(p)));
            ClientDetail fixed = ClientDetail.resolve(Map.of(ClientDetail.ITEM_DISTANCE, " 40 ",
                    ClientDetail.PART_DISTANCE, "48", ClientDetail.PARTICLE_EVERY, "3"), p);
            check(fixed.equals(new ClientDetail(40, 48, 3)));
            // Only the set key is fixed; the others still follow the profile.
            ClientDetail one = ClientDetail.resolve(Map.of(ClientDetail.ITEM_DISTANCE, "16"), p);
            check(one.itemDistance() == 16 && one.partDistance() == ClientDetail.defaults(p).partDistance()
                    && one.particleEvery() == ClientDetail.defaults(p).particleEvery());
            check(ClientDetail.resolve(Map.of(ClientDetail.ITEM_DISTANCE, "far"), p).equals(ClientDetail.defaults(p)));
            // The rule shared with wildlife and furniture: blank, "auto" and "profile" follow the profile too.
            for (String unset : List.of("", " ", "auto", "Profile")) {
                check(ClientDetail.resolve(Map.of(ClientDetail.ITEM_DISTANCE, unset, ClientDetail.PART_DISTANCE, unset,
                        ClientDetail.PARTICLE_EVERY, unset), p).equals(ClientDetail.defaults(p)));
            }
        }
        ClientDetail wild = ClientDetail.resolve(Map.of(ClientDetail.ITEM_DISTANCE, "-5",
                ClientDetail.PART_DISTANCE, "100000", ClientDetail.PARTICLE_EVERY, "0"), PerformanceProfile.BALANCED);
        check(wild.itemDistance() == ClientDetail.MIN_DISTANCE && wild.partDistance() == ClientDetail.MAX_DISTANCE
                && wild.particleEvery() == 1);
    }

    private static void check(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("check " + checks + " failed");
    }

    private static void equal(Object expected, Object actual) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("check " + checks + ": expected " + expected + " but got " + actual);
        }
    }

    private static void equal(float expected, float actual, float tolerance) {
        checks++;
        if (!(Math.abs(expected - actual) <= tolerance)) {
            throw new AssertionError("check " + checks + ": expected " + expected + " but got " + actual);
        }
    }

    private static void throwsIae(Runnable action) {
        checks++;
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("check " + checks + ": expected IllegalArgumentException");
    }
}
