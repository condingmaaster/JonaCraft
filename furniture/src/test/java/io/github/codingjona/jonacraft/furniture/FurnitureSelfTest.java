package io.github.codingjona.jonacraft.furniture;

import io.github.codingjona.jonacraft.furniture.logic.Boxes;
import io.github.codingjona.jonacraft.furniture.logic.FurnitureConfig;
import io.github.codingjona.jonacraft.furniture.logic.FurnitureIds;
import io.github.codingjona.jonacraft.furniture.logic.HeldLamp;
import io.github.codingjona.jonacraft.furniture.logic.LampCharge;
import io.github.codingjona.jonacraft.furniture.logic.LampFuel;
import io.github.codingjona.jonacraft.furniture.logic.ShelfGroups;
import io.github.codingjona.jonacraft.furniture.logic.ShelfLayout;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

/** Dependency-free self-test: shape logic and consistency of every shipped resource. Does not start Minecraft. */
public final class FurnitureSelfTest {
    private static final String NS = FurnitureIds.MOD_ID;
    private static final Path RES = Path.of("src/main/resources");
    private static final Path ASSETS = RES.resolve("assets").resolve(NS);
    private static final Path DATA = RES.resolve("data").resolve(NS);
    /** Obvious furniture retailer names that must never appear in player-visible text or ids. */
    private static final List<String> DENY = List.of(
            "ikea", "jysk", "wayfair", "poco", "roller", "xxxlutz", "höffner", "hoeffner", "conforama", "billy", "kallax",
            "malm", "pax", "lack", "hemnes", "ashley", "segmüller", "moemax", "mömax", "bauhaus", "hornbach", "obi");
    private static int checks;

    public static void main(String[] args) throws IOException {
        boxes();
        shelfLogic();
        lampLogic();
        heldLampLogic();
        resources();
        heldLampResources();
        lampFixSources();
        shelfModels();
        System.out.println("FurnitureSelfTest passed: " + checks + " checks");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    // ------------------------------------------------------------------ logic
    private static void boxes() {
        double[][] all = Boxes.concat(Boxes.SHELF_UNIT, Boxes.DRAWER_CHEST, Boxes.SIDE_TABLE, Boxes.CHAIR,
                Boxes.WALL_SHELF, Boxes.TABLE_TOP, Boxes.TABLE_RAIL, Boxes.TABLE_RAIL_END_A, Boxes.TABLE_RAIL_END_B,
                Boxes.TABLE_LEG, Boxes.OIL_LAMP, Boxes.WALL_OIL_LAMP);
        for (double[] b : all) {
            check(b.length == 6 && b[0] < b[3] && b[1] < b[4] && b[2] < b[5], "box is empty: " + Arrays.toString(b));
            check(b[0] >= 0 && b[3] <= 16 && b[2] >= 0 && b[5] <= 16 && b[1] >= 0 && b[4] <= 24,
                    "box leaves the cell: " + Arrays.toString(b));
        }
        for (int turns = -4; turns <= 8; turns++) {
            double[][] once = Boxes.rotate(all, turns);
            check(Arrays.deepEquals(Boxes.rotate(once, 4 - Math.floorMod(turns, 4)), all), "rotation is not cyclic");
            for (double[] b : once) {
                check(b[0] < b[3] && b[2] < b[5], "rotation inverted a box");
            }
        }
        // The wall shelf hangs on the south side of its cell when its front faces north ...
        check(bounds(Boxes.WALL_SHELF)[5] == 16 && bounds(Boxes.WALL_SHELF)[2] == 9, "wall shelf is not at the back");
        // ... and a quarter turn (front to the east) moves that back to the west side.
        double[] east = bounds(Boxes.rotate(Boxes.WALL_SHELF, Boxes.turns("east")));
        check(east[0] == 0 && east[3] == 7, "east-facing wall shelf must sit at the west side");
        double[] south = bounds(Boxes.rotate(Boxes.WALL_SHELF, Boxes.turns("south")));
        check(south[2] == 0 && south[5] == 7, "south-facing wall shelf must sit at the north side");
        double[] west = bounds(Boxes.rotate(Boxes.WALL_SHELF, Boxes.turns("west")));
        check(west[0] == 9 && west[3] == 16, "west-facing wall shelf must sit at the east side");
        // Tables: legs only in corners where both sides are open; any length and any 2D surface.
        check(Boxes.table(new boolean[4]).length == 1 + 4 + 4, "free-standing table: top, 4 rails, 4 legs");
        boolean[] middle = {false, true, false, true};
        check(count(Boxes.table(middle), Boxes.TABLE_LEG) == 0, "the middle of a row has no legs");
        check(count(Boxes.table(new boolean[] {false, true, false, false}), Boxes.TABLE_LEG) == 2, "end of a row");
        check(count(Boxes.table(new boolean[] {true, true, true, true}), Boxes.TABLE_LEG) == 0
                && Boxes.table(new boolean[] {true, true, true, true}).length == 1, "inside of a surface");
        check(count(Boxes.table(new boolean[] {false, true, true, false}), Boxes.TABLE_LEG) == 1, "outer corner");
        // A 12-long row along x: legs only at the two ends, and rails without gaps along both sides.
        int legs = 0;
        for (int i = 0; i < 12; i++) {
            boolean[] joined = {false, i < 11, false, i > 0};
            double[][] t = Boxes.table(joined);
            legs += count(t, Boxes.TABLE_LEG);
            double northRail = 0;
            for (double[] b : t) {
                if (b[1] == 12 && b[2] == 2 && b[5] == 3) {
                    northRail += b[3] - b[0];
                }
            }
            check(northRail == 16 - (i == 0 ? 3 : 0) - (i == 11 ? 3 : 0), "rail along a long table, block " + i);
        }
        check(legs == 4, "12-long table has exactly 4 legs");
        // 3 x 3 surface: four legs, all at outer corners.
        legs = 0;
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                legs += count(Boxes.table(new boolean[] {z > 0, x < 2, z < 2, x > 0}), Boxes.TABLE_LEG);
            }
        }
        check(legs == 4, "3x3 table has 4 legs");
        check(Arrays.deepEquals(Boxes.mirrorX(Boxes.mirrorX(all)), all), "mirror twice");
        check(Boxes.CHAIR_SEAT_HEIGHT == bounds(new double[][] {Boxes.CHAIR[0]})[4], "seat height is the seat top");
        check(FurnitureIds.allBlocks().size() == 1 + 3 * 4 + 3 * 6 + 2, "block count");
        check(FurnitureIds.allItems().size() == FurnitureIds.allBlocks().size() - 1
                && !FurnitureIds.allItems().contains(FurnitureIds.WALL_OIL_LAMP), "the wall lamp has no item");
        // The standing lamp's footprint is centred (Building's low-support rule samples it), the wall lamp hangs at
        // the back of its cell like the wall shelf.
        double[] lamp = bounds(Boxes.OIL_LAMP);
        check(lamp[0] + lamp[3] == 16 && lamp[2] + lamp[5] == 16 && lamp[1] == 0, "standing lamp is centred on the floor");
        check(bounds(Boxes.WALL_OIL_LAMP)[5] == 16 && bounds(Boxes.WALL_OIL_LAMP)[1] > 0, "wall lamp is on the wall");
        check(new HashSet<>(FurnitureIds.allBlocks()).size() == FurnitureIds.allBlocks().size(), "duplicate ids");
    }

    // ------------------------------------------------------------------ lamp in the hand
    private static void heldLampLogic() {
        int bottle = LampFuel.TICKS_PER_BOTTLE;
        // Full rule table of right-click into the air: other hand x (fuel, lit, water) -> action.
        for (HeldLamp.Other other : HeldLamp.Other.values()) {
            for (int fuel : new int[] {0, 1, bottle, LampFuel.CAPACITY - bottle, LampFuel.CAPACITY - bottle + 1,
                    LampFuel.CAPACITY}) {
                for (boolean lit : new boolean[] {false, true}) {
                    for (boolean wet : new boolean[] {false, true}) {
                        String at = other + " fuel=" + fuel + " lit=" + lit + " wet=" + wet;
                        check(HeldLamp.decide(other, fuel, lit, wet, false) == HeldLamp.Action.DISABLED, "off " + at);
                        HeldLamp.Action a = HeldLamp.decide(other, fuel, lit, wet, true);
                        HeldLamp.Action expect;
                        if (other == HeldLamp.Other.OIL) {
                            expect = LampFuel.canFill(fuel) ? HeldLamp.Action.FILL : HeldLamp.Action.FULL;
                        } else if (other == HeldLamp.Other.FIRE) {
                            expect = lit ? HeldLamp.Action.ALREADY_LIT : wet ? HeldLamp.Action.WET
                                    : fuel > 0 ? HeldLamp.Action.LIGHT : HeldLamp.Action.EMPTY;
                        } else {
                            expect = lit ? HeldLamp.Action.PUT_OUT : HeldLamp.Action.HINT;
                        }
                        check(a == expect, "decide " + at + " gave " + a + ", expected " + expect);
                    }
                }
            }
        }
        // A few rows spelled out, so the table above cannot drift together with the code.
        check(HeldLamp.decide(HeldLamp.Other.OIL, 0, false, false, true) == HeldLamp.Action.FILL, "oil fills an empty lamp");
        check(HeldLamp.decide(HeldLamp.Other.OIL, LampFuel.CAPACITY, true, false, true) == HeldLamp.Action.FULL, "full");
        check(HeldLamp.decide(HeldLamp.Other.OIL, bottle, true, true, true) == HeldLamp.Action.FILL,
                "oil beats everything else, also lit and under water");
        check(HeldLamp.decide(HeldLamp.Other.FIRE, 100, false, false, true) == HeldLamp.Action.LIGHT, "fire lights");
        check(HeldLamp.decide(HeldLamp.Other.FIRE, 0, false, false, true) == HeldLamp.Action.EMPTY, "no oil, no light");
        check(HeldLamp.decide(HeldLamp.Other.FIRE, 100, true, false, true) == HeldLamp.Action.ALREADY_LIT,
                "fire on a lit lamp does not put it out");
        check(HeldLamp.decide(HeldLamp.Other.NOTHING, 100, true, false, true) == HeldLamp.Action.PUT_OUT, "empty hand");
        check(HeldLamp.decide(HeldLamp.Other.SOMETHING_ELSE, 100, true, false, true) == HeldLamp.Action.PUT_OUT,
                "any other item in the other hand also puts a lit lamp out");
        check(HeldLamp.decide(HeldLamp.Other.NOTHING, 100, false, false, true) == HeldLamp.Action.HINT, "hint");
        check(HeldLamp.acts(HeldLamp.Action.FILL) && HeldLamp.acts(HeldLamp.Action.LIGHT)
                && HeldLamp.acts(HeldLamp.Action.PUT_OUT) && !HeldLamp.acts(HeldLamp.Action.HINT)
                && !HeldLamp.acts(HeldLamp.Action.FULL), "which actions swing the arm");

        // Charge record: normalised, blank detection.
        check(new LampCharge(-5, false, 77).fuel() == 0 && new LampCharge(Integer.MAX_VALUE, true, 1).fuel() == LampFuel.CAPACITY,
                "charge clamps fuel");
        check(new LampCharge(10, false, 99).since() == 0, "an unlit charge has no clock");
        check(LampCharge.EMPTY.isBlank() && !new LampCharge(1, false, 0).isBlank() && !new LampCharge(0, true, 5).isBlank(),
                "blank = no oil and not lit");
        check(LampCharge.EMPTY.lit(10).equals(LampCharge.EMPTY), "an empty lamp cannot be lit");
        check(new LampCharge(5, false, 0).lit(40).equals(new LampCharge(5, true, 40)), "lighting starts the clock");

        // Fill: a whole bottle or nothing; lit lamps keep burning and keep their clock.
        LampCharge c = LampCharge.EMPTY;
        for (int i = 1; i <= LampFuel.BOTTLES; i++) {
            c = HeldLamp.fill(c);
            check(c.fuel() == i * bottle, "bottle " + i);
        }
        check(HeldLamp.fill(c).equals(c), "a fifth bottle changes nothing");
        LampCharge burning = new LampCharge(1000, true, 300);
        check(HeldLamp.fill(burning).equals(new LampCharge(1000 + bottle, true, 300)), "filling a lit lamp");

        // Stepping: nothing before the interval, exactly one interval after it, no negative fuel, out at zero.
        LampCharge lit = new LampCharge(1000, true, 1000);
        check(HeldLamp.step(lit, 1000, true, false, true) == lit, "no change at the same tick");
        check(HeldLamp.step(lit, 1000 + LampFuel.CHECK_INTERVAL - 1, true, false, true) == lit, "no change before 200");
        check(HeldLamp.step(lit, 1200, true, false, true).equals(new LampCharge(800, true, 1200)), "one step of 200");
        check(HeldLamp.step(lit, 900, true, false, true).equals(new LampCharge(1000, true, 900)),
                "a clock that went backwards is reset, nothing charged");
        check(HeldLamp.step(lit, 1_000_000, true, false, true).equals(new LampCharge(1000, false, 0)),
                "a long gap (not ticked, e.g. in a chest or on the ground): out, oil kept, nothing charged");
        check(HeldLamp.step(lit, 1000 + 2 * LampFuel.CHECK_INTERVAL, true, false, true).equals(new LampCharge(800, true, 1400)),
                "a gap of two intervals is still a normal step");
        check(HeldLamp.step(lit, 1000 + 2 * LampFuel.CHECK_INTERVAL + 1, true, false, true).equals(new LampCharge(1000, false, 0)),
                "one tick more than two intervals is stale");
        check(HeldLamp.stop(lit, 1_000_000).equals(new LampCharge(1000, false, 0)), "putting out a stale lamp charges nothing");
        check(HeldLamp.step(new LampCharge(150, true, 0), 200, true, false, true).equals(new LampCharge(0, false, 0)),
                "goes out at zero");
        check(HeldLamp.step(new LampCharge(200, true, 0), 200, true, false, true).equals(new LampCharge(0, false, 0)),
                "goes out when the last tick is used");
        check(HeldLamp.step(new LampCharge(201, true, 0), 200, true, false, true).equals(new LampCharge(1, true, 200)),
                "one tick left stays lit");
        // Not in a hand, eyes under water or switched off: out, oil kept (minus the partial interval).
        check(HeldLamp.step(lit, 1050, false, false, true).equals(new LampCharge(950, false, 0)), "other slot: out, 50 charged");
        check(HeldLamp.step(lit, 1050, true, true, true).equals(new LampCharge(950, false, 0)), "water: out");
        check(HeldLamp.step(lit, 1050, true, false, false).equals(new LampCharge(950, false, 0)), "switched off: out");
        check(HeldLamp.step(lit, 1300, false, false, true).equals(new LampCharge(800, false, 0)), "other slot: a gap of one interval charged");
        check(HeldLamp.step(lit, 5000, false, false, true).equals(new LampCharge(1000, false, 0)), "other slot, stale: nothing charged");
        // A hand-edited clock: a lit lamp never carries a negative clock; the overflow cases burn or go out, never freeze.
        check(new LampCharge(500, true, Long.MIN_VALUE).since() == 0L && new LampCharge(500, true, -1).since() == 0L,
                "a negative clock is clamped to 0");
        check(new LampCharge(500, false, 77).since() == 0L, "an unlit lamp has no clock");
        for (long edited : new long[] {Long.MIN_VALUE, Long.MIN_VALUE + 1, -1L, 0L, Long.MAX_VALUE, Long.MAX_VALUE - 1}) {
            for (long clock : new long[] {0L, 199L, 200L, 5000L, 1L << 40}) {
                LampCharge hand = HeldLamp.step(new LampCharge(5000, true, edited), clock, true, false, true);
                check(hand.fuel() >= 4800 && hand.fuel() <= 5000, "edited clock " + edited + " at " + clock + ": at most one interval");
                check(!hand.lit() || hand.since() <= clock, "edited clock " + edited + " at " + clock + ": clock repaired or out");
                check(LampFuel.charge(clock, edited) >= 0 && LampFuel.charge(clock, edited) <= LampFuel.CHECK_INTERVAL,
                        "charge in range for " + edited + " at " + clock);
            }
        }
        check(LampFuel.charge(5, Long.MIN_VALUE) == LampFuel.CHECK_INTERVAL && LampFuel.charge(Long.MIN_VALUE, 5) == 0,
                "an overflowing difference reads as a long gap, never a negative charge");
        check(LampFuel.burn(5000, 1000, Long.MIN_VALUE) == 4800, "the placed lamp with an edited LastBurn burns one interval");
        LampCharge off = new LampCharge(10, false, 0);
        check(HeldLamp.step(off, 9999, true, false, true) == off && HeldLamp.step(off, 9999, false, true, true) == off,
                "an unlit lamp never changes");
        check(HeldLamp.stop(off, 50) == off, "stopping an unlit lamp changes nothing");
        // A full tank burns exactly 4 x 24000 ticks through the 200-tick steps of one continuous hold.
        LampCharge run = new LampCharge(LampFuel.CAPACITY, true, 0);
        long now = 0;
        long burnt = 0;
        while (run.lit()) {
            now += 1;
            LampCharge next = HeldLamp.step(run, now, true, false, true);
            check(next.fuel() >= 0 && next.fuel() <= run.fuel(), "fuel never negative or rising");
            run = next;
            check(now < 1_000_000, "terminates");
        }
        check(run.fuel() == 0 && now == LampFuel.CAPACITY, "a full tank lasts exactly " + LampFuel.CAPACITY + " ticks, took " + now);
        // Conservation over random holds: fuel only ever goes down by what was charged.
        Random rnd = new Random(4711);
        for (int round = 0; round < 300; round++) {
            LampCharge s = new LampCharge(rnd.nextInt(LampFuel.CAPACITY + 1), false, 0);
            long t = rnd.nextInt(100000);
            for (int i = 0; i < 200; i++) {
                int before = s.fuel();
                switch (rnd.nextInt(5)) {
                    case 0 -> s = s.lit(t);
                    case 1 -> s = HeldLamp.stop(s, t);
                    case 2 -> s = HeldLamp.fill(s);
                    default -> s = HeldLamp.step(s, t, rnd.nextInt(8) != 0, rnd.nextInt(20) == 0, true);
                }
                check(s.fuel() >= 0 && s.fuel() <= LampFuel.CAPACITY, "fuel in range");
                check(!s.lit() || s.fuel() > 0, "lit implies oil");
                if (before > s.fuel()) {
                    check(before - s.fuel() <= LampFuel.CHECK_INTERVAL, "a step never charges more than one interval");
                }
                t += rnd.nextInt(400);
            }
        }
        // Bar and tooltip numbers.
        check(HeldLamp.barWidth(0) == 0 && HeldLamp.barWidth(1) == 1 && HeldLamp.barWidth(LampFuel.CAPACITY) == 13
                && HeldLamp.barWidth(LampFuel.CAPACITY / 2) >= 6 && HeldLamp.barWidth(LampFuel.CAPACITY / 2) <= 7
                && HeldLamp.barWidth(Integer.MAX_VALUE) == 13, "bar width 0..13");
        check(HeldLamp.minutesLeft(0) == 0 && HeldLamp.minutesLeft(1) == 1 && HeldLamp.minutesLeft(bottle) == 20
                && HeldLamp.minutesLeft(bottle + 1) == 21, "minutes left");
    }

    /**
     * Item models of the lamp in the hand: a base model with overrides on the client-registered predicates
     * {@code oil} (thirds) and {@code lit}, six variants whose elements contain the body, the oil level and for lit
     * ones the flame, and the animated flame texture (a strip of 16 x 16 frames).
     */
    private static void heldLampItemModels() throws IOException {
        Map<String, Object> base = object(parseFile(ASSETS.resolve("models/item/oil_lamp.json")));
        List<?> overrides = (List<?>) base.get("overrides");
        check(overrides != null && overrides.size() == 6, "six overrides on the lamp item model");
        Set<String> seen = new HashSet<>();
        int previousOil = 0;
        for (Object o : overrides) {
            Map<String, Object> override = object(o);
            Map<String, Object> predicate = object(override.get("predicate"));
            String model = (String) override.get("model");
            check(model.startsWith(NS + ":item/oil_lamp_") && seen.add(model), "override model " + model);
            check(Files.isRegularFile(ASSETS.resolve("models/item/" + model.substring(model.indexOf('/') + 1) + ".json")),
                    "override target exists: " + model);
            check(predicate.containsKey(NS + ":oil") && Set.of(NS + ":oil", NS + ":lit").containsAll(predicate.keySet()),
                    "only the registered predicates are used");
            boolean lit = predicate.containsKey(NS + ":lit");
            check(model.contains("_lit_") == lit, "lit variants use the lit predicate: " + model);
            double oil = ((Number) predicate.get(NS + ":oil")).doubleValue();
            check(oil > 0 && oil <= 1, "oil threshold " + oil);
            // Levels 1..3 as thirds (0.33, 0.67, 1.0) must pick levels 1, 2, 3: thresholds between the steps.
            int expected = model.charAt(model.length() - 1) - '0';
            check(oil > (expected - 1) / 3.0 && oil <= expected / 3.0, "threshold " + oil + " selects level " + expected);
        }
        for (String name : List.of("oil_1", "oil_2", "oil_3", "lit_1", "lit_2", "lit_3")) {
            Map<String, Object> json = object(parseFile(ASSETS.resolve("models/item/oil_lamp_" + name + ".json")));
            check("minecraft:block/block".equals(json.get("parent")), name + " has the vanilla block root");
            boolean lit = name.startsWith("lit");
            Map<String, Object> textures = object(json.get("textures"));
            check(textures.containsKey("held") == lit, name + (lit ? " has" : " has no") + " the held flame texture");
            int planes = 0;
            for (Object element : (List<?>) json.get("elements")) {
                Map<String, Object> e = object(element);
                double[] from = vector(e.get("from"));
                double[] to = vector(e.get("to"));
                for (int i = 0; i < 3; i++) {
                    check(from[i] >= 0 && to[i] <= 16 && from[i] <= to[i], "element bounds in " + name);
                }
                for (Object face : object(e.get("faces")).values()) {
                    String ref = (String) object(face).get("texture");
                    check(ref.startsWith("#") && textures.containsKey(ref.substring(1)), name + " defines " + ref);
                    if (ref.equals("#held")) {
                        planes++;
                    }
                }
            }
            check(planes == (lit ? 4 : 0), name + " flame faces: " + planes);
            for (Object file : textures.values()) {
                String ref = (String) file;
                check(Files.isRegularFile(ASSETS.resolve("textures/block/" + ref.substring(ref.indexOf('/') + 1) + ".png")),
                        name + " texture exists: " + ref);
            }
        }
        // The animated flame: width 16, whole 16 px frames, a mcmeta whose frame indices exist, some transparency.
        byte[] png = Files.readAllBytes(ASSETS.resolve("textures/block/oil_lamp_flame_held.png"));
        int width = intAt(png, 16);
        int height = intAt(png, 20);
        check(width == 16 && height % 16 == 0 && height >= 32 && png[24] == 8 && png[25] == 6, "flame strip is RGBA, 16 wide, whole frames");
        String meta = Files.readString(ASSETS.resolve("textures/block/oil_lamp_flame_held.png.mcmeta"));
        Map<String, Object> animation = object(object(parseFile(ASSETS.resolve("textures/block/oil_lamp_flame_held.png.mcmeta")))
                .get("animation"));
        check(animation != null && !meta.contains("\"width\""), "animation block with square frames");
        for (Object frame : (List<?>) animation.get("frames")) {
            int index = ((Number) frame).intValue();
            check(index >= 0 && index < height / 16, "frame index " + index);
        }
        check(((Number) animation.get("frametime")).intValue() >= 1, "frame time");
        int maxFrame = 0;
        for (Object frame : (List<?>) animation.get("frames")) {
            maxFrame = Math.max(maxFrame, ((Number) frame).intValue());
        }
        check(width == 16 && height == 64 && maxFrame == height / 16 - 1,
                "flame strip " + width + "x" + height + " = 4 frames of 16, the mcmeta uses frames 0.." + maxFrame);
    }

    /**
     * The lamp fixes that need a running game are checked by the headless debug commands; here the source and the
     * design document are checked for the rules so they cannot be dropped silently.
     */
    private static void lampFixSources() throws IOException {
        Path java = Path.of("src/main/java/io/github/codingjona/jonacraft/furniture");
        String item = Files.readString(java.resolve("OilLampItem.java"));
        String blockEntity = Files.readString(java.resolve("OilLampBlockEntity.java"));
        String lamps = Files.readString(java.resolve("OilLamps.java"));
        String init = Files.readString(java.resolve("JonaCraftFurniture.java"));
        String client = Files.readString(java.resolve("client/JonaCraftFurnitureClient.java"));
        check(item.contains("ServerEntityEvents.ENTITY_LOAD") && init.contains("OilLampItem.register()"),
                "a lamp entering the world as an item entity is put out (event registered)");
        check(item.contains("getPlayerPOVHitResult") && item.contains("HitResult.Type.BLOCK"),
                "the hand rules run only when no block is targeted");
        check(item.contains("hasInfiniteMaterials") && lamps.contains("hasInfiniteMaterials"),
                "creative filling uses no oil and gives no bottle, in the hand and at the block");
        check(blockEntity.contains("getUpdateTag") && blockEntity.contains("getUpdatePacket")
                && blockEntity.contains("sendBlockUpdated"), "the lamp's oil is synced to clients");
        check(client.contains("getMainHandItem() == stack") && client.contains("getOffhandItem() == stack"),
                "the lit predicate needs the stack in a hand of the entity");
        String doc = Files.readString(Path.of("../docs/design/FURNITURE.md"));
        check(doc.contains("always unlit") && doc.contains("no block is targeted") && doc.contains("synced"),
                "the design document states the three rules");
        check(!doc.contains("Fabric's item extension"), "allowComponentsUpdateAnimation is not credited to Fabric");
    }

    /** Data and language files of the lamp in the hand. */
    private static void heldLampResources() throws IOException {
        // Breaking either lamp block keeps the oil: its loot table copies the block entity's components.
        for (String id : FurnitureIds.LAMPS) {
            String loot = Files.readString(DATA.resolve("loot_table/blocks/" + id + ".json"));
            check(loot.contains("\"minecraft:copy_components\"") && loot.contains("\"block_entity\""),
                    id + " loot table copies the block entity components");
            check(loot.contains("\"jonacraft_furniture:oil_lamp\"") && loot.contains("survives_explosion"),
                    id + " still drops the oil lamp");
        }
        for (String lang : List.of("en_us", "de_de")) {
            String text = Files.readString(ASSETS.resolve("lang/" + lang + ".json"));
            for (String key : List.of("item.jonacraft_furniture.oil_lamp.oil", "item.jonacraft_furniture.oil_lamp.no_oil",
                    "item.jonacraft_furniture.oil_lamp.lit", "item.jonacraft_furniture.oil_lamp.hint",
                    "message.jonacraft_furniture.oil_lamp.held_hint")) {
                check(text.contains("\"" + key + "\""), lang + " has " + key);
            }
        }
        // The carried light block: registered by id, not among the furniture blocks, no item, no loot table, not a
        // recipe result; a blockstate with an empty model (it is never drawn) and names in both languages.
        check(FurnitureIds.HELD_LIGHT.equals("held_lamp_light") && !FurnitureIds.allBlocks().contains(FurnitureIds.HELD_LIGHT)
                && !FurnitureIds.allItems().contains(FurnitureIds.HELD_LIGHT), "light block id is separate");
        check(!Files.exists(DATA.resolve("loot_table/blocks/held_lamp_light.json")), "the light block drops nothing");
        check(!Files.exists(ASSETS.resolve("models/item/held_lamp_light.json")), "the light block has no item");
        String lightState = Files.readString(ASSETS.resolve("blockstates/held_lamp_light.json"));
        check(lightState.contains("jonacraft_furniture:block/held_lamp_light"), "light blockstate");
        String lightModel = Files.readString(ASSETS.resolve("models/block/held_lamp_light.json"));
        check(!lightModel.contains("\"elements\"") && lightModel.contains("particle"), "light model draws nothing");
        for (String lang : List.of("en_us", "de_de")) {
            check(Files.readString(ASSETS.resolve("lang/" + lang + ".json")).contains("\"block.jonacraft_furniture.held_lamp_light\""),
                    lang + " names the light block");
        }
        heldLampItemModels();
        // Config: defaults, parsing, fallbacks, the auto switch and the profile interval.
        FurnitureConfig d = FurnitureConfig.DEFAULTS;
        check(d.handheld() && d.serverLight() == FurnitureConfig.ServerLight.AUTO && d.lightLevel() == 13, "handheld defaults");
        check(d.serverLightActive(false) && !d.serverLightActive(true), "auto: on, but off next to the dynamic-light mod");
        Properties p = new Properties();
        p.setProperty("handheld.server_light", " ON ");
        check(FurnitureConfig.parse(p).serverLightActive(true) && FurnitureConfig.parse(p).serverLightActive(false), "on");
        p.setProperty("handheld.server_light", "off");
        check(!FurnitureConfig.parse(p).serverLightActive(false), "off");
        p.setProperty("handheld.server_light", "banana");
        check(FurnitureConfig.parse(p).serverLight() == FurnitureConfig.ServerLight.AUTO, "bad value falls back to auto");
        p.setProperty("handheld.server_light", "on");
        p.setProperty("handheld.enabled", "false");
        check(!FurnitureConfig.parse(p).serverLightActive(false) && !FurnitureConfig.parse(p).handheld(), "feature off = no server light");
        p.setProperty("handheld.enabled", "true");
        p.setProperty("oil_lamp.enabled", "false");
        check(!FurnitureConfig.parse(p).serverLightActive(false), "oil lamp off = no server light");
        for (String level : new String[] {"0", "-3", "99", "x", ""}) {
            Properties q = new Properties();
            q.setProperty("handheld.light_level", level);
            int v = FurnitureConfig.parse(q).lightLevel();
            check(v >= 1 && v <= 15, "level in range for '" + level + "': " + v);
        }
        Properties q = new Properties();
        q.setProperty("handheld.light_level", "9");
        check(FurnitureConfig.parse(q).lightLevel() == 9, "explicit level");
        check(FurnitureConfig.lightInterval(null) == 10 && FurnitureConfig.lightInterval("balanced") == 10
                && FurnitureConfig.lightInterval(" Performance ") == 20 && FurnitureConfig.lightInterval("ultra") == 10,
                "interval follows the profile");
        FurnitureConfig custom = new FurnitureConfig(true, 32, false, FurnitureConfig.ServerLight.OFF, 7);
        Properties back = new Properties();
        back.load(new java.io.StringReader(custom.toFileText()));
        check(FurnitureConfig.parse(back).equals(custom), "handheld config round trip");
        Properties defaults = new Properties();
        defaults.load(new java.io.StringReader(d.toFileText()));
        check(FurnitureConfig.parse(defaults).equals(d), "default config file round trip");
    }

    // ------------------------------------------------------------------ oil lamp
    private static void lampLogic() {
        check(LampFuel.TICKS_PER_BOTTLE == 24000 && LampFuel.CAPACITY == 4 * 24000, "20 minutes per bottle, 4 bottles");
        check(LampFuel.CHECK_INTERVAL == 200, "one check every 200 ticks (10 s), as documented");
        check(LampFuel.CHECK_INTERVAL >= 20 && LampFuel.CHECK_INTERVAL <= 1200, "coarse but not sluggish check");
        // Level mapping: 0 only when empty, thirds rounded up, never decreasing with more oil.
        check(LampFuel.level(0) == 0 && LampFuel.level(-5) == 0, "empty is level 0");
        check(LampFuel.level(1) == 1 && LampFuel.level(LampFuel.CAPACITY / 3) == 1, "first third");
        check(LampFuel.level(LampFuel.CAPACITY / 3 + 1) == 2 && LampFuel.level(2 * LampFuel.CAPACITY / 3) == 2, "second");
        check(LampFuel.level(2 * LampFuel.CAPACITY / 3 + 1) == 3 && LampFuel.level(LampFuel.CAPACITY) == 3, "full");
        check(LampFuel.level(Integer.MAX_VALUE) == 3, "overfull clamps to 3");
        int previous = 0;
        for (int f = 0; f <= LampFuel.CAPACITY; f += 97) {
            int level = LampFuel.level(f);
            check(level >= previous && level >= 0 && level <= LampFuel.LEVELS, "level mapping at " + f);
            previous = level;
        }
        check(LampFuel.clamp(-1) == 0 && LampFuel.clamp(Long.MAX_VALUE) == LampFuel.CAPACITY, "clamp");
        // Filling: whole bottles only, four fit into an empty lamp, a fifth is refused and loses nothing.
        int fuel = 0;
        for (int bottle = 1; bottle <= LampFuel.BOTTLES; bottle++) {
            check(LampFuel.canFill(fuel), "bottle " + bottle + " fits");
            fuel = LampFuel.fill(fuel);
            check(fuel == bottle * LampFuel.TICKS_PER_BOTTLE, "fill adds one bottle");
        }
        check(!LampFuel.canFill(fuel) && LampFuel.fill(fuel) == fuel, "a full lamp refuses a bottle");
        check(!LampFuel.canFill(LampFuel.CAPACITY - LampFuel.TICKS_PER_BOTTLE + 1), "a bottle that does not fit");
        check(LampFuel.canFill(LampFuel.CAPACITY - LampFuel.TICKS_PER_BOTTLE), "a bottle that just fits");
        check(LampFuel.level(LampFuel.TICKS_PER_BOTTLE) == 1 && LampFuel.level(2 * LampFuel.TICKS_PER_BOTTLE) == 2
                && LampFuel.level(3 * LampFuel.TICKS_PER_BOTTLE) == 3, "1, 2 and 3 bottles show levels 1, 2, 3");
        // Charging: never negative, never more than one interval, also across game-time gaps (unloaded chunks).
        check(LampFuel.charge(100, 100) == 0 && LampFuel.charge(50, 100) == 0, "no charge backwards");
        check(LampFuel.charge(1_000_000, 0) == LampFuel.CHECK_INTERVAL, "gap charged at most one interval");
        check(LampFuel.burn(10, 1_000_000, 0) == 0, "burning stops at 0");
        check(LampFuel.nextCheck(0) == 1 && LampFuel.nextCheck(5) == 5
                && LampFuel.nextCheck(LampFuel.CAPACITY) == LampFuel.CHECK_INTERVAL, "next check");
        // A full tank lit without interruption burns exactly 4 x 20 minutes through the scheduled checks.
        long now = 0;
        long last = 0;
        fuel = LampFuel.CAPACITY;
        int checksRun = 0;
        while (LampFuel.canBurn(fuel, false)) {
            now += LampFuel.nextCheck(fuel);
            fuel = LampFuel.burn(fuel, now, last);
            last = now;
            checksRun++;
        }
        check(now == LampFuel.CAPACITY, "a full tank burns " + now + " ticks, expected " + LampFuel.CAPACITY);
        check(checksRun == LampFuel.CAPACITY / LampFuel.CHECK_INTERVAL, "one check per interval");
        check(!LampFuel.canBurn(1, true) && !LampFuel.canBurn(0, false) && LampFuel.canBurn(1, false), "can burn");
        // Conservation over random play: poured in = left + charged; never negative, never over capacity.
        Random random = new Random(42);
        long poured = 0;
        long charged = 0;
        fuel = 0;
        now = 0;
        last = 0;
        boolean burning = false;
        for (int step = 0; step < 20_000; step++) {
            int action = random.nextInt(10);
            if (action == 0) {
                int before = fuel;
                fuel = LampFuel.fill(fuel);
                poured += fuel - before;
                check(fuel - before == 0 || fuel - before == LampFuel.TICKS_PER_BOTTLE, "whole bottles");
            } else if (action == 1) {
                if (!burning && fuel > 0) {
                    burning = true;
                    last = now;
                } else if (burning) {
                    int before = fuel;
                    fuel = LampFuel.burn(fuel, now, last);
                    charged += before - fuel;
                    burning = false;
                }
            } else {
                // Time passes, sometimes a long unloaded gap; a lit lamp is charged at its check.
                now += action == 9 ? random.nextInt(100_000) : random.nextInt(LampFuel.CHECK_INTERVAL + 1);
                if (burning) {
                    int before = fuel;
                    fuel = LampFuel.burn(fuel, now, last);
                    check(before - fuel <= LampFuel.CHECK_INTERVAL, "one check charges at most an interval");
                    charged += before - fuel;
                    last = now;
                    burning = fuel > 0;
                }
            }
            check(fuel >= 0 && fuel <= LampFuel.CAPACITY, "fuel in range");
        }
        check(poured == fuel + charged, "oil is conserved: poured " + poured + ", left " + fuel + ", burnt " + charged);
        check(poured > 0 && charged > 0, "the random run filled and burnt");
        // Config: defaults, explicit off, nonsense falls back, the written file reads back.
        check(FurnitureConfig.parse(new Properties()).equals(FurnitureConfig.DEFAULTS) && FurnitureConfig.DEFAULTS.oilLamp(),
                "config defaults");
        Properties off = new Properties();
        off.setProperty("oil_lamp.enabled", " FALSE ");
        check(!FurnitureConfig.parse(off).oilLamp() && !FurnitureConfig.parse(off).enabled("oil_lamp"), "config off");
        off.setProperty("oil_lamp.enabled", "maybe");
        check(FurnitureConfig.parse(off).oilLamp(), "nonsense value falls back");
        check(!FurnitureConfig.DEFAULTS.enabled("unknown"), "unknown feature is off");
        // Performance profile: unset distance follows the profile, an explicit value wins over every profile.
        for (String profile : new String[]{null, "balanced", "ultra", "bogus"}) {
            check(FurnitureConfig.DEFAULTS.shelfItemDistance(profile) == FurnitureConfig.DEFAULT_SHELF_DISTANCE,
                    "shelf distance follows profile " + profile);
        }
        check(FurnitureConfig.DEFAULTS.shelfItemDistance(" Performance ") == FurnitureConfig.PERFORMANCE_SHELF_DISTANCE,
                "performance profile shortens shelf distance");
        Properties dist = new Properties();
        dist.setProperty(FurnitureConfig.SHELF_ITEM_DISTANCE, "40");
        for (String profile : new String[]{null, "performance", "balanced", "ultra"}) {
            check(FurnitureConfig.parse(dist).shelfItemDistance(profile) == 40, "explicit shelf distance wins " + profile);
        }
        dist.setProperty(FurnitureConfig.SHELF_ITEM_DISTANCE, "9999");
        check(FurnitureConfig.parse(dist).shelfItemDistance("performance") == FurnitureConfig.MAX_DISTANCE, "clamped high");
        dist.setProperty(FurnitureConfig.SHELF_ITEM_DISTANCE, "far");
        check(FurnitureConfig.parse(dist).shelfItemDistance("performance") == FurnitureConfig.PERFORMANCE_SHELF_DISTANCE,
                "nonsense distance follows profile");
        // Same rule as wildlife and industry: whole numbers clamp (0 and negatives too), blank/auto follow the profile.
        for (String low : List.of("0", "-5", "3")) {
            dist.setProperty(FurnitureConfig.SHELF_ITEM_DISTANCE, low);
            check(FurnitureConfig.parse(dist).shelfItemDistance("balanced") == FurnitureConfig.MIN_DISTANCE,
                    "clamped low " + low);
        }
        for (String unset : List.of("", "  ", "auto", "AUTO", "profile")) {
            dist.setProperty(FurnitureConfig.SHELF_ITEM_DISTANCE, unset);
            check(FurnitureConfig.parse(dist).shelfItemDistance("performance")
                    == FurnitureConfig.PERFORMANCE_SHELF_DISTANCE, "unset follows profile '" + unset + "'");
        }
        for (FurnitureConfig c : List.of(new FurnitureConfig(true), new FurnitureConfig(false),
                new FurnitureConfig(true, 32), new FurnitureConfig(true, 8))) {
            Properties back = new Properties();
            try {
                back.load(new java.io.StringReader(c.toFileText()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            check(FurnitureConfig.parse(back).equals(c), "config round trip " + c);
        }
    }

    // ------------------------------------------------------------------ shelf groups
    private static void shelfLogic() {
        // Layout: every slot stands inside its compartment, clear of walls and boards.
        for (int slot = 0; slot < ShelfLayout.SLOTS; slot++) {
            for (boolean block : new boolean[] {true, false}) {
                float half = (block ? ShelfLayout.BLOCK_SIZE : 3f) / 2f;
                check(ShelfLayout.x(slot) - half >= 1f && ShelfLayout.x(slot) + half <= 15f, "slot x " + slot);
                check(ShelfLayout.z(slot, block) - half >= 0f && ShelfLayout.z(slot, block) + (block ? half : 0f) <= 15f,
                        "slot z " + slot);
                float yaw = ShelfLayout.yawDegrees(12345L, slot, block);
                check(Math.abs(yaw) <= 15f && yaw == ShelfLayout.yawDegrees(12345L, slot, block), "slot yaw " + slot);
            }
            float top = slot < 4 ? 15f : 8f;
            check(ShelfLayout.y(slot, false) + ShelfLayout.FLAT_SIZE * Math.cos(Math.toRadians(ShelfLayout.LEAN_DEGREES))
                    <= top + 0.01f, "flat item fits under the board above, slot " + slot);
            check(ShelfLayout.y(slot, true) <= ShelfLayout.y(slot, false), "connected below lowers the bottom row");
        }
        // Wall shelf: five slots on the board (x 0..16, z 9..16, top at y 10), clear of the wall at z = 16 and of
        // each other, left to right as seen from the front; the shared accessors pick the right layout.
        double[] board = bounds(new double[][] {Boxes.WALL_SHELF[0]});
        check(ShelfLayout.WALL_BOARD_TOP == board[4], "wall slots stand on the board top");
        check(ShelfLayout.slots(true) == ShelfLayout.WALL_SLOTS && ShelfLayout.slots(false) == ShelfLayout.SLOTS,
                "slot counts");
        float leanBack = (float) (ShelfLayout.FLAT_SIZE * Math.sin(Math.toRadians(ShelfLayout.LEAN_DEGREES)));
        for (int slot = 0; slot < ShelfLayout.WALL_SLOTS; slot++) {
            for (boolean block : new boolean[] {true, false}) {
                float half = (block ? ShelfLayout.BLOCK_SIZE : 3f) / 2f;
                float x = ShelfLayout.x(true, slot);
                float z = ShelfLayout.z(true, slot, block);
                check(x == ShelfLayout.wallX(slot) && z == ShelfLayout.wallZ(slot, block)
                        && ShelfLayout.y(true, slot, true) == ShelfLayout.WALL_BOARD_TOP, "wall accessors " + slot);
                check(x - half >= board[0] && x + half <= board[3], "wall slot x " + slot);
                check(z - half >= board[2], "wall slot reaches past the board front, slot " + slot);
                check(z + (block ? half : leanBack + 0.5f) <= board[5], "wall slot goes into the wall, slot " + slot);
                check(ShelfLayout.x(false, slot) == ShelfLayout.x(slot)
                        && ShelfLayout.z(false, slot, block) == ShelfLayout.z(slot, block), "shelf accessors " + slot);
            }
            // Left to right; neighbouring cubes stand in different depth rows (at most corners touch), cubes in the
            // same row stay apart even when both are turned by the largest yaw.
            double turned = ShelfLayout.BLOCK_SIZE * (Math.cos(Math.toRadians(14)) + Math.sin(Math.toRadians(14)));
            if (slot > 0) {
                check(ShelfLayout.wallX(slot - 1) > ShelfLayout.wallX(slot), "wall slots left to right, slot " + slot);
                check(Math.abs(ShelfLayout.wallZ(slot - 1, true) - ShelfLayout.wallZ(slot, true))
                        >= ShelfLayout.BLOCK_SIZE - 0.5f, "neighbouring wall cubes in different rows, slot " + slot);
            }
            if (slot > 1) {
                check(ShelfLayout.wallX(slot - 2) - ShelfLayout.wallX(slot) >= turned,
                        "wall cubes in one row overlap, slot " + slot);
            }
        }
        // The wall shelf is a storage block entity holder (so it is saved, synced, rendered and drops its contents).
        try {
            String init = Files.readString(Path.of("src/main/java/io/github/codingjona/jonacraft/furniture/JonaCraftFurniture.java"));
            check(init.contains("storage.add(block(finish + \"_wall_shelf\", new WallShelfBlock("),
                    "wall shelf must be registered as a storage block");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // Discovery: a 2 x 3 wall, a gap, a stray far shelf; bounded; no recursion needed for a long line.
        Set<String> wall = new HashSet<>();
        for (int c = 0; c < 2; c++) {
            for (int r = 0; r < 3; r++) {
                wall.add(c + "," + r);
            }
        }
        wall.add("5,0");
        List<int[]> group = ShelfGroups.discover((c, r) -> wall.contains(c + "," + r), ShelfGroups.MAX_GROUP);
        check(group.size() == 6 && group.get(0)[0] == 0 && group.get(0)[1] == 0, "2x3 group");
        List<int[]> line = ShelfGroups.discover((c, r) -> r == 0 && c >= 0, ShelfGroups.MAX_GROUP);
        check(line.size() == ShelfGroups.MAX_GROUP, "discovery is bounded");
        List<int[]> lone = ShelfGroups.discover((c, r) -> false, ShelfGroups.MAX_GROUP);
        check(lone.size() == 1, "lone shelf");
        // Window: the 2 x 3 wall (2 wide, 3 high) fits one screen, top row first, left to right.
        for (int[] clicked : group) {
            List<int[]> w = ShelfGroups.window(group, clicked[0], clicked[1]);
            check(w.size() == 6, "2x3 opens as one screen");
            check(w.get(0)[0] == 0 && w.get(0)[1] == 2 && w.get(1)[0] == 1 && w.get(5)[0] == 1 && w.get(5)[1] == 0,
                    "screen order");
        }
        // Window: a row of 10 opens as 6 + 4, the same tile for every member of it.
        List<int[]> row10 = new ArrayList<>();
        for (int c = 0; c < 10; c++) {
            row10.add(new int[] {c, 0});
        }
        for (int[] clicked : row10) {
            List<int[]> w = ShelfGroups.window(row10, clicked[0], clicked[1]);
            check(w.size() == (clicked[0] < 6 ? 6 : 4) && w.get(0)[0] == (clicked[0] < 6 ? 0 : 6), "row window");
            check(w.stream().anyMatch(cell -> cell[0] == clicked[0]), "window holds the clicked shelf");
        }
        // Window: every member of a 4 x 4 block lands in exactly one tile of at most six, tiles never overlap.
        List<int[]> square = new ArrayList<>();
        for (int c = -2; c < 2; c++) {
            for (int r = -1; r < 3; r++) {
                square.add(new int[] {c, r});
            }
        }
        int covered = 0;
        Set<String> seenTiles = new HashSet<>();
        for (int[] clicked : square) {
            List<int[]> w = ShelfGroups.window(square, clicked[0], clicked[1]);
            check(w.size() <= ShelfGroups.MAX_WINDOW && !w.isEmpty(), "window size");
            StringBuilder key = new StringBuilder();
            for (int[] cell : w) {
                key.append(cell[0]).append(',').append(cell[1]).append(';');
            }
            if (seenTiles.add(key.toString())) {
                covered += w.size();
            }
        }
        check(covered == square.size(), "tiles partition the group");
        // Slot mapping is a bijection onto (member, local).
        Set<Integer> pairs = new HashSet<>();
        for (int slot = 0; slot < ShelfGroups.MAX_WINDOW * 9; slot++) {
            check(ShelfGroups.local(slot) >= 0 && ShelfGroups.local(slot) < 9, "local slot");
            check(pairs.add(ShelfGroups.member(slot) * 100 + ShelfGroups.local(slot)), "slot mapping collides");
        }
        // Conservation: random moves through the compound slot mapping never create or lose items, and removing a
        // member takes away exactly its own nine slots.
        Random random = new Random(42);
        int[][] members = new int[6][9];
        int total = 0;
        for (int[] m : members) {
            for (int i = 0; i < 9; i++) {
                m[i] = random.nextInt(65);
                total += m[i];
            }
        }
        for (int step = 0; step < 20000; step++) {
            int from = random.nextInt(54);
            int to = random.nextInt(54);
            int[] a = members[ShelfGroups.member(from)];
            int[] b = members[ShelfGroups.member(to)];
            int move = Math.min(a[ShelfGroups.local(from)], Math.min(random.nextInt(65), 64 - b[ShelfGroups.local(to)]));
            if (from != to && move > 0) {
                a[ShelfGroups.local(from)] -= move;
                b[ShelfGroups.local(to)] += move;
            }
        }
        int after = 0;
        for (int[] m : members) {
            for (int v : m) {
                check(v >= 0 && v <= 64, "stack size");
                after += v;
            }
        }
        check(after == total, "compound view conserves items");
        int own = Arrays.stream(members[2]).sum();
        int rest = 0;
        for (int slot = 0; slot < 54; slot++) {
            if (ShelfGroups.member(slot) != 2) {
                rest += members[ShelfGroups.member(slot)][ShelfGroups.local(slot)];
            }
        }
        check(own + rest == total, "removing a member drops exactly its own slots");
    }

    /** A free-standing shelf (no connection) is made of exactly the elements of the old single model. */
    private static void shelfModels() {
        List<String> parts = List.of("core", "side", "base", "base_open", "joint", "joint_base", "joint_base_open");
        Set<String> standalone = new HashSet<>();
        for (String part : List.of("core", "side", "base")) {
            standalone.addAll(elementBoxes("template_shelf_unit_" + part));
        }
        check(standalone.equals(new HashSet<>(elementBoxes("template_shelf_unit"))), "standalone shelf parts");
        for (String finish : FurnitureIds.FINISHES) {
            for (String part : parts) {
                check(MODELS.containsKey(NS + ":block/" + finish + "_shelf_unit_" + part), "shelf part " + part);
            }
        }
    }

    private static List<String> elementBoxes(String model) {
        List<String> out = new ArrayList<>();
        for (Object element : (List<?>) MODELS.get(NS + ":block/" + model).get("elements")) {
            out.add(Arrays.toString(vector(object(element).get("from"))) + Arrays.toString(vector(object(element).get("to"))));
        }
        return out;
    }

    /** How many boxes of {@code boxes} are some quarter turn of the single box in {@code part}. */
    private static int count(double[][] boxes, double[][] part) {
        int n = 0;
        for (double[] b : boxes) {
            for (int turns = 0; turns < 4; turns++) {
                if (Arrays.equals(b, Boxes.rotate(part, turns)[0])) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    private static double[] bounds(double[][] boxes) {
        double[] r = {99, 99, 99, -99, -99, -99};
        for (double[] b : boxes) {
            for (int i = 0; i < 3; i++) {
                r[i] = Math.min(r[i], b[i]);
                r[i + 3] = Math.max(r[i + 3], b[i + 3]);
            }
        }
        return r;
    }

    // ------------------------------------------------------------------ resources
    private static final Map<String, Map<String, Object>> MODELS = new HashMap<>();
    private static final Set<String> USED_TEXTURES = new HashSet<>();

    private static void resources() throws IOException {
        check(Files.isDirectory(ASSETS) && Files.isDirectory(DATA), "run from the module directory");
        Map<String, Object> en = object(parseFile(ASSETS.resolve("lang/en_us.json")));
        Map<String, Object> de = object(parseFile(ASSETS.resolve("lang/de_de.json")));
        check(en.keySet().equals(de.keySet()), "en_us and de_de must have the same keys");
        for (Map<String, Object> lang : List.of(en, de)) {
            for (Map.Entry<String, Object> e : lang.entrySet()) {
                String text = ((String) e.getValue()).toLowerCase(Locale.ROOT);
                check(!text.isBlank(), "empty translation " + e.getKey());
                for (String word : text.split("[^\\p{L}]+")) {
                    check(!DENY.contains(word), "brand-like word '" + word + "' in " + e.getKey());
                }
            }
        }
        check(en.containsKey("entity." + NS + ".seat"), "seat entity name");

        try (Stream<Path> files = Files.list(ASSETS.resolve("models/block"))) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                check(name.endsWith(".json"), "unexpected file " + file);
                MODELS.put(NS + ":block/" + name.substring(0, name.length() - 5), object(parseFile(file)));
            }
        }
        for (String model : MODELS.keySet()) {
            model(model);
        }

        // Every recipe, and what it makes.
        Set<String> crafted = new HashSet<>();
        Set<String> all = new HashSet<>();
        for (String id : FurnitureIds.allBlocks()) {
            all.add(NS + ":" + id);
        }
        int guarded = 0;
        try (Stream<Path> files = Files.walk(DATA.resolve("recipe"))) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                Map<String, Object> recipe = object(parseFile(file));
                String type = (String) recipe.get("type");
                check(type != null, "recipe without type " + file);
                if ("minecraft:crafting_shaped".equals(type) || "minecraft:crafting_shapeless".equals(type)) {
                    // Crafting categories of 1.21.1; anything else quietly falls back to "misc".
                    check(List.of("building", "redstone", "equipment", "misc").contains(recipe.get("category")),
                            file + " has no valid crafting category: " + recipe.get("category"));
                }
                Object conditions = recipe.get("fabric:load_conditions");
                Set<String> foreign = new HashSet<>();
                for (Map.Entry<String, Object> e : recipe.entrySet()) {
                    if (!e.getKey().equals("fabric:load_conditions")) {
                        collectIds(e.getValue(), foreign);
                    }
                }
                Set<String> own = new HashSet<>();
                for (String id : foreign) {
                    if (id.startsWith(NS + ":")) {
                        own.add(id);
                    }
                }
                foreign.removeIf(id -> id.startsWith("minecraft:") || id.startsWith(NS + ":"));
                for (String id : own) {
                    check(all.contains(id), file + " names unknown item " + id);
                }
                if (!foreign.isEmpty()) {
                    guarded++;
                    check(conditions instanceof List<?> list && !list.isEmpty(),
                            file + " references " + foreign + " without fabric:load_conditions");
                    String text = Files.readString(file);
                    check(text.contains("\"fabric:all_mods_loaded\"") || text.contains("\"fabric:registry_contains\""),
                            file + " needs a mod-loaded or registry-contains condition");
                    for (String id : foreign) {
                        check(id.startsWith("jonacraft_industry:"), file + ": unexpected foreign id " + id);
                    }
                }
                Map<String, Object> result = object(recipe.get("result"));
                String made = (String) result.get("id");
                long count = (Long) result.get("count");
                check(all.contains(made), file + " makes unknown " + made);
                check(count >= 1 && count <= 64, file + " count");
                if (file.getFileName().toString().equals("oil_lamp.json")) {
                    // The lamp recipe follows the switch oil_lamp.enabled and names vanilla items only.
                    String text = Files.readString(file);
                    check(foreign.isEmpty() && text.contains("\"" + NS + ":feature_enabled\"")
                            && text.contains("\"feature\": \"oil_lamp\""), file + ": feature switch");
                }
                if (type.startsWith("minecraft:crafting_")) {
                    crafted.add(made);
                    if (type.equals("minecraft:crafting_shaped")) {
                        Map<String, Object> key = object(recipe.get("key"));
                        Set<Character> usedKeys = new HashSet<>();
                        int width = -1;
                        for (Object row : (List<?>) recipe.get("pattern")) {
                            String s = (String) row;
                            check(width < 0 || width == s.length(), file + " ragged pattern");
                            width = s.length();
                            for (char c : s.toCharArray()) {
                                if (c != ' ') {
                                    usedKeys.add(c);
                                    check(key.containsKey(String.valueOf(c)), file + " pattern key " + c);
                                }
                            }
                        }
                        check(usedKeys.size() == key.size(), file + " unused key");
                    }
                } else {
                    check(type.equals("jonacraft_industry:sawing"), file + " unexpected type " + type);
                    check(file.getParent().getFileName().toString().equals("sawing"), file + " belongs in sawing/");
                    check(object(recipe.get("ingredient")).get("item") instanceof String, file + " ingredient");
                    check((Long) recipe.get("work") > 0, file + " work");
                }
            }
        }
        // One sawdust recipe and three sawing recipes per finish name Industry's items or recipe type.
        check(guarded == 1 + 3 * 3, "expected 10 recipes that reference Industry, found " + guarded);
        check(Files.readString(DATA.resolve("recipe/pressboard_from_sticks.json")).contains("\"fabric:not\""),
                "the stick fallback must only exist without Industry");

        for (String id : FurnitureIds.allBlocks()) {
            String full = NS + ":" + id;
            check(en.containsKey("block." + NS + "." + id), "lang for " + id);
            check(!DENY.contains(id), "id on deny list");
            // The wall lamp is placed with the oil lamp item: no recipe or item model of its own, drops the oil lamp.
            boolean hasItem = FurnitureIds.allItems().contains(id);
            String drop = hasItem ? full : NS + ":" + FurnitureIds.OIL_LAMP;
            if (hasItem) {
                check(crafted.contains(full), "no crafting recipe makes " + id);
                Map<String, Object> item = object(parseFile(ASSETS.resolve("models/item/" + id + ".json")));
                check(MODELS.containsKey((String) item.get("parent")), "item model parent of " + id);
            } else {
                check(!crafted.contains(full), "the wall lamp has no recipe");
                check(!Files.exists(ASSETS.resolve("models/item/" + id + ".json")), "the wall lamp has no item model");
            }
            Map<String, Object> loot = object(parseFile(DATA.resolve("loot_table/blocks/" + id + ".json")));
            check("minecraft:block".equals(loot.get("type")), "loot type of " + id);
            check(Files.readString(DATA.resolve("loot_table/blocks/" + id + ".json")).contains("\"" + drop + "\""),
                    "loot of " + id + " must drop " + drop);
            Map<String, Object> state = object(parseFile(ASSETS.resolve("blockstates/" + id + ".json")));
            Set<String> refs = new HashSet<>();
            collectIds(state, refs);
            check(!refs.isEmpty(), "blockstate of " + id + " has no model");
            for (String ref : refs) {
                check(MODELS.containsKey(ref), "blockstate of " + id + " names missing model " + ref);
            }
            if (state.containsKey("variants")) {
                Set<String> variants = object(state.get("variants")).keySet();
                String kind = id.substring(id.indexOf('_') + 1);
                if (FurnitureIds.FURNITURE.contains(kind)) {
                    check(variants.equals(Set.of("facing=north", "facing=east", "facing=south", "facing=west")),
                            "facing variants of " + id);
                } else if (id.endsWith("_panel")) {
                    check(variants.size() == 6, "panel variants");
                } else if (id.endsWith("_slab")) {
                    check(variants.equals(Set.of("type=bottom", "type=top", "type=double")), "slab variants");
                } else if (id.endsWith("_stairs")) {
                    check(variants.size() == 40, "stairs variants");
                }
            } else if (id.endsWith("_shelf_unit")) {
                check(((List<?>) state.get("multipart")).size() == 4 * 7, "multipart " + id);
            } else if (FurnitureIds.LAMPS.contains(id)) {
                lampStates(id, (List<?>) state.get("multipart"));
            } else {
                check(id.endsWith("_dining_table") && ((List<?>) state.get("multipart")).size() == 1 + 2 * 4 * 4,
                        "multipart " + id);
            }
        }
        try (Stream<Path> files = Files.list(ASSETS.resolve("blockstates"))) {
            check(files.count() == FurnitureIds.allBlocks().size() + 1, "stray blockstate file (all blocks and the light block)");
        }
        try (Stream<Path> files = Files.list(DATA.resolve("loot_table/blocks"))) {
            check(files.count() == FurnitureIds.allBlocks().size(), "stray loot table");
        }
        try (Stream<Path> files = Files.list(ASSETS.resolve("models/item"))) {
            check(files.count() == FurnitureIds.allItems().size() + 6, "stray item model (items and the six lamp variants)");
        }

        // Models of the furniture fill the same bounds as the collision boxes.
        for (String finish : FurnitureIds.FINISHES) {
            modelBounds(finish + "_shelf_unit", Boxes.SHELF_UNIT);
            modelBounds(finish + "_drawer_chest", Boxes.DRAWER_CHEST);
            modelBounds(finish + "_side_table", Boxes.SIDE_TABLE);
            modelBounds(finish + "_chair", Boxes.CHAIR);
            modelBounds(finish + "_wall_shelf", Boxes.WALL_SHELF);
            modelBounds(finish + "_dining_table", Boxes.table(new boolean[4]));
            modelBounds(finish + "_dining_table_top", Boxes.TABLE_TOP);
            modelBounds(finish + "_dining_table_rail", Boxes.TABLE_RAIL);
            modelBounds(finish + "_dining_table_rail_end_a", Boxes.TABLE_RAIL_END_A);
            modelBounds(finish + "_dining_table_rail_end_b", Boxes.TABLE_RAIL_END_B);
            modelBounds(finish + "_dining_table_leg", Boxes.TABLE_LEG);
        }
        lampModels();

        // Textures: 16x16 RGBA PNGs, each one used.
        try (Stream<Path> files = Files.list(ASSETS.resolve("textures/block"))) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (name.equals("oil_lamp_flame_held.png.mcmeta")) {
                    continue; // checked with the lamp item models
                }
                check(name.endsWith(".png"), "unexpected file " + file);
                byte[] b = Files.readAllBytes(file);
                if (name.equals("oil_lamp_flame_held.png")) {
                    continue; // animated strip of 16 x 16 frames, checked with the lamp item models
                }
                check(b.length > 33 && (b[0] & 255) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G', "png " + name);
                check(new String(b, 12, 4, StandardCharsets.US_ASCII).equals("IHDR"), "IHDR " + name);
                check(intAt(b, 16) == 16 && intAt(b, 20) == 16, name + " must be 16x16");
                check(b[24] == 8 && b[25] == 6, name + " must be 8-bit RGBA");
                check(USED_TEXTURES.contains(NS + ":block/" + name.substring(0, name.length() - 4)), "unused " + name);
            }
        }

        // Tags name existing ids only; the fuel tag's foreign entry is optional.
        for (String tag : List.of("data/minecraft/tags/block/mineable/axe.json", "data/minecraft/tags/block/stairs.json",
                "data/minecraft/tags/block/slabs.json", "data/minecraft/tags/item/stairs.json",
                "data/minecraft/tags/item/slabs.json", "data/" + NS + "/tags/item/laminate_panels.json",
                "data/minecraft/tags/block/mineable/pickaxe.json")) {
            Map<String, Object> json = object(parseFile(RES.resolve(tag)));
            check(Boolean.FALSE.equals(json.get("replace")), tag + " must not replace");
            List<?> values = (List<?>) json.get("values");
            check(!values.isEmpty(), tag + " is empty");
            for (Object value : values) {
                check(all.contains(value), tag + " names unknown " + value);
            }
            // Wood pieces with an axe, the metal lamps with a pickaxe (like a lantern); never both.
            if (tag.endsWith("/axe.json")) {
                check(values.size() == all.size() - FurnitureIds.LAMPS.size(), "every wooden block is mineable with an axe");
                for (String lamp : FurnitureIds.LAMPS) {
                    check(!values.contains(NS + ":" + lamp), "lamps are not axe blocks");
                }
            }
            if (tag.endsWith("/pickaxe.json")) {
                check(values.size() == FurnitureIds.LAMPS.size(), "only the lamps need a pickaxe");
                for (String lamp : FurnitureIds.LAMPS) {
                    check(values.contains(NS + ":" + lamp), lamp + " must be mineable with a pickaxe");
                }
            }
        }
        Map<String, Object> fuel = object(parseFile(DATA.resolve("tags/item/sawdust_fuel.json")));
        Map<String, Object> entry = object(((List<?>) fuel.get("values")).get(0));
        check("jonacraft_industry:sawdust".equals(entry.get("id")) && Boolean.FALSE.equals(entry.get("required")),
                "sawdust must be an optional tag entry");
        // Lamp oil: Industry's seed oil, optional, so Furniture loads alone (the tag is then empty).
        Map<String, Object> lampOil = object(parseFile(DATA.resolve("tags/item/lamp_oil.json")));
        check(Boolean.FALSE.equals(lampOil.get("replace")), "lamp_oil must not replace");
        List<?> oils = (List<?>) lampOil.get("values");
        check(oils.size() == 1, "lamp_oil holds only seed oil (no vanilla fallback)");
        Map<String, Object> seedOil = object(oils.get(0));
        check("jonacraft_industry:seed_oil".equals(seedOil.get("id")) && Boolean.FALSE.equals(seedOil.get("required")),
                "seed oil must be an optional lamp_oil entry");
        check(en.containsKey("tag.item." + NS + ".lamp_oil"), "lamp_oil tag name");
        // Every message the lamp sends exists (both languages have the same keys, checked above).
        String lampCode = Files.readString(Path.of("src/main/java/io/github/codingjona/jonacraft/furniture/OilLamps.java"));
        java.util.regex.Matcher refusal = java.util.regex.Pattern.compile("refuse\\(player, \"([a-z_]+)\"\\)")
                .matcher(lampCode);
        int messages = 0;
        while (refusal.find()) {
            messages++;
            check(en.containsKey("message." + NS + ".oil_lamp." + refusal.group(1)), "message " + refusal.group(1));
        }
        check(messages == 4 && en.containsKey("message." + NS + ".oil_lamp.how_to_light")
                && lampCode.contains("\"message.jonacraft_furniture.oil_lamp.how_to_light\""), "lamp messages");
        // Building seats the standing lamp like a lantern; the entry is optional so Building loads without Furniture.
        Path building = Path.of("../building/src/main/resources/data/jonacraft_building/tags/block/low_support_objects.json");
        if (Files.isRegularFile(building)) {
            check(building.toString().replace('\\', '/').endsWith("jonacraft_building/tags/block/low_support_objects.json"),
                    "building tag path");
            boolean listed = false;
            for (Object value : (List<?>) object(parseFile(building)).get("values")) {
                if (value instanceof Map<?, ?> m && (NS + ":" + FurnitureIds.OIL_LAMP).equals(m.get("id"))) {
                    listed = Boolean.FALSE.equals(m.get("required"));
                }
                check(!(NS + ":" + FurnitureIds.WALL_OIL_LAMP).equals(value), "the wall lamp is not a floor object");
            }
            check(listed, "the oil lamp must be an optional entry of jonacraft_building:low_support_objects");
        }

        Map<String, Object> mod = object(parseFile(RES.resolve("fabric.mod.json")));
        check(NS.equals(mod.get("id")) && "MIT".equals(mod.get("license")), "mod metadata");
        check(!object(mod.get("depends")).containsKey("jonacraft_industry")
                && object(mod.get("suggests")).containsKey("jonacraft_industry"), "industry is suggested, not required");
    }

    /** Multipart of a lamp: body always, one oil part per visible level, the flame only when lit; per facing for the wall. */
    private static void lampStates(String id, List<?> parts) {
        boolean wall = id.equals(FurnitureIds.WALL_OIL_LAMP);
        List<String> facings = wall ? List.of("north", "east", "south", "west") : List.of("");
        check(parts.size() == facings.size() * (2 + LampFuel.LEVELS), "multipart size of " + id);
        Set<String> seen = new HashSet<>();
        for (Object part : parts) {
            Map<String, Object> p = object(part);
            Map<String, Object> apply = object(p.get("apply"));
            String model = (String) apply.get("model");
            Map<String, Object> when = p.containsKey("when") ? object(p.get("when")) : Map.of();
            String facing = wall ? (String) when.get("facing") : "";
            check(facings.contains(facing), id + ": facing " + facing);
            if (wall) {
                long y = apply.containsKey("y") ? (Long) apply.get("y") : 0L;
                check(y == 90L * Boxes.turns(facing), id + ": rotation of " + facing);
            }
            String base = NS + ":block/" + id;
            String key;
            if (when.containsKey("oil")) {
                String level = (String) when.get("oil");
                check(model.equals(base + "_oil_" + level), id + ": oil part " + model);
                check(Integer.parseInt(level) >= 1 && Integer.parseInt(level) <= LampFuel.LEVELS, id + ": level " + level);
                key = "oil" + level;
            } else if (when.containsKey("lit")) {
                check("true".equals(when.get("lit")) && model.equals(base + "_flame"), id + ": flame part");
                key = "flame";
            } else {
                check(model.equals(base) && when.size() == (wall ? 1 : 0), id + ": body part");
                key = "body";
            }
            check(seen.add(facing + key), id + ": duplicate part " + facing + key);
        }
    }

    /** The lamp body models fill the outline boxes; oil sits inside the glass font; textures are this module's. */
    private static void lampModels() {
        for (String id : FurnitureIds.LAMPS) {
            double[][] shape = id.equals(FurnitureIds.OIL_LAMP) ? Boxes.OIL_LAMP : Boxes.WALL_OIL_LAMP;
            double[] model = bounds(elements(id));
            double[] expected = bounds(shape);
            for (int i = 0; i < 6; i++) {
                check(Math.abs(model[i] - expected[i]) <= 0.5, id + ": model bounds " + Arrays.toString(model)
                        + " differ from shape bounds " + Arrays.toString(expected));
            }
            double[] glass = null;
            for (Object element : (List<?>) MODELS.get(NS + ":block/" + id).get("elements")) {
                Map<String, Object> e = object(element);
                if ("#glass".equals(object(object(e.get("faces")).get("north")).get("texture")) && glass == null) {
                    double[] from = vector(e.get("from"));
                    double[] to = vector(e.get("to"));
                    glass = new double[] {from[0], from[1], from[2], to[0], to[1], to[2]};
                }
            }
            check(glass != null, id + ": glass font");
            double previousTop = 0;
            for (int level = 1; level <= LampFuel.LEVELS; level++) {
                double[] oil = bounds(elements(id + "_oil_" + level));
                for (int i = 0; i < 3; i++) {
                    check(oil[i] > glass[i] && oil[i + 3] < glass[i + 3], id + ": oil " + level + " inside the font");
                }
                check(oil[4] > previousTop, id + ": oil level " + level + " is higher than the one below");
                previousTop = oil[4];
            }
            double[] flame = bounds(elements(id + "_flame"));
            check(flame[1] >= glass[4], id + ": flame above the font");
        }
    }

    private static double[][] elements(String model) {
        List<double[]> boxes = new ArrayList<>();
        for (Object element : (List<?>) MODELS.get(NS + ":block/" + model).get("elements")) {
            double[] from = vector(object(element).get("from"));
            double[] to = vector(object(element).get("to"));
            boxes.add(new double[] {from[0], from[1], from[2], to[0], to[1], to[2]});
        }
        return boxes.toArray(double[][]::new);
    }

    private static int intAt(byte[] b, int at) {
        return ((b[at] & 255) << 24) | ((b[at + 1] & 255) << 16) | ((b[at + 2] & 255) << 8) | (b[at + 3] & 255);
    }

    /** Validates one model: parent chain, element bounds, and that every texture variable resolves to a file. */
    private static void model(String id) throws IOException {
        Map<String, String> textures = new LinkedHashMap<>();
        List<Map<String, Object>> elements = null;
        String current = id;
        int depth = 0;
        while (current != null && current.startsWith(NS + ":")) {
            check(depth++ < 8, "parent loop at " + id);
            Map<String, Object> json = MODELS.get(current);
            check(json != null, "missing parent model " + current + " of " + id);
            if (json.get("textures") != null) {
                for (Map.Entry<String, Object> e : object(json.get("textures")).entrySet()) {
                    textures.putIfAbsent(e.getKey(), (String) e.getValue());
                }
            }
            if (elements == null && json.get("elements") != null) {
                elements = new ArrayList<>();
                for (Object element : (List<?>) json.get("elements")) {
                    elements.add(object(element));
                }
            }
            current = (String) json.get("parent");
        }
        check(current != null && current.startsWith("minecraft:block/"), "model " + id + " needs a vanilla root parent");
        boolean template = id.contains("/template_");
        if (elements != null) {
            for (Map<String, Object> element : elements) {
                double[] from = vector(element.get("from"));
                double[] to = vector(element.get("to"));
                for (int i = 0; i < 3; i++) {
                    check(from[i] >= -16 && to[i] <= 32 && from[i] < to[i], "element bounds in " + id);
                }
                Map<String, Object> faces = object(element.get("faces"));
                check(faces.keySet().equals(Set.of("down", "up", "north", "south", "west", "east")), "faces of " + id);
                for (Object face : faces.values()) {
                    String ref = (String) object(face).get("texture");
                    check(ref.startsWith("#"), "face texture must be a variable in " + id);
                    if (!template) {
                        check(resolve(textures, ref) != null, id + " leaves " + ref + " undefined");
                    }
                }
            }
        }
        if (!template) {
            check(!textures.isEmpty(), id + " defines no texture");
            for (String key : textures.keySet()) {
                String file = resolve(textures, "#" + key);
                check(file != null, id + " texture variable " + key + " does not resolve");
                check(file.startsWith(NS + ":block/"), id + " must use this module's textures, not " + file);
                check(Files.isRegularFile(ASSETS.resolve("textures/block/" + file.substring(file.indexOf('/') + 1) + ".png")),
                        "missing texture " + file);
                USED_TEXTURES.add(file);
            }
        }
    }

    private static String resolve(Map<String, String> textures, String ref) {
        for (int i = 0; i < 8 && ref != null && ref.startsWith("#"); i++) {
            ref = textures.get(ref.substring(1));
        }
        return ref == null || ref.startsWith("#") ? null : ref;
    }

    private static void modelBounds(String name, double[][] shape) {
        Map<String, Object> json = MODELS.get(NS + ":block/" + name);
        check(json != null, "model " + name);
        Map<String, Object> template = MODELS.get((String) json.get("parent"));
        List<double[]> boxes = new ArrayList<>();
        for (Object element : (List<?>) template.get("elements")) {
            double[] from = vector(object(element).get("from"));
            double[] to = vector(object(element).get("to"));
            boxes.add(new double[] {from[0], from[1], from[2], to[0], to[1], to[2]});
        }
        double[] model = bounds(boxes.toArray(double[][]::new));
        double[] expected = bounds(shape);
        for (int i = 0; i < 6; i++) {
            check(Math.abs(model[i] - expected[i]) <= 0.5, name + ": model bounds " + Arrays.toString(model)
                    + " differ from shape bounds " + Arrays.toString(expected));
        }
    }

    private static double[] vector(Object value) {
        List<?> list = (List<?>) value;
        check(list.size() == 3, "vector length");
        double[] r = new double[3];
        for (int i = 0; i < 3; i++) {
            r[i] = ((Number) list.get(i)).doubleValue();
        }
        return r;
    }

    /** Collects every string that looks like a namespaced id, from values only. */
    private static void collectIds(Object value, Set<String> out) {
        if (value instanceof String s) {
            if (s.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
                out.add(s);
            }
        } else if (value instanceof List<?> list) {
            list.forEach(v -> collectIds(v, out));
        } else if (value instanceof Map<?, ?> map) {
            map.values().forEach(v -> collectIds(v, out));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        check(value instanceof Map, "expected a JSON object but found " + value);
        return (Map<String, Object>) value;
    }

    // ------------------------------------------------------------------ strict JSON
    private static Object parseFile(Path file) throws IOException {
        check(Files.isRegularFile(file), "missing file " + file);
        try {
            return new Json(Files.readString(file, StandardCharsets.UTF_8)).document();
        } catch (IllegalArgumentException e) {
            throw new AssertionError(file + ": " + e.getMessage());
        }
    }

    /** Strict parser: no comments, no trailing commas, no duplicate keys, nothing after the document. */
    private static final class Json {
        private final String s;
        private int i;

        Json(String s) {
            this.s = s;
        }

        Object document() {
            Object value = value();
            ws();
            if (i != s.length()) {
                throw fail("trailing content");
            }
            return value;
        }

        private IllegalArgumentException fail(String message) {
            return new IllegalArgumentException(message + " at offset " + i);
        }

        private void ws() {
            while (i < s.length() && " \t\r\n".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
        }

        private Object value() {
            ws();
            if (i >= s.length()) {
                throw fail("unexpected end");
            }
            char c = s.charAt(i);
            if (c == '{') {
                i++;
                Map<String, Object> map = new LinkedHashMap<>();
                ws();
                if (s.charAt(i) == '}') {
                    i++;
                    return map;
                }
                while (true) {
                    ws();
                    if (s.charAt(i) != '"') {
                        throw fail("expected key");
                    }
                    String key = string();
                    ws();
                    if (s.charAt(i++) != ':') {
                        throw fail("expected ':'");
                    }
                    if (map.put(key, value()) != null) {
                        throw fail("duplicate key " + key);
                    }
                    ws();
                    char d = s.charAt(i++);
                    if (d == '}') {
                        return map;
                    }
                    if (d != ',') {
                        throw fail("expected ',' or '}'");
                    }
                }
            }
            if (c == '[') {
                i++;
                List<Object> list = new ArrayList<>();
                ws();
                if (s.charAt(i) == ']') {
                    i++;
                    return list;
                }
                while (true) {
                    list.add(value());
                    ws();
                    char d = s.charAt(i++);
                    if (d == ']') {
                        return list;
                    }
                    if (d != ',') {
                        throw fail("expected ',' or ']'");
                    }
                }
            }
            if (c == '"') {
                return string();
            }
            for (String word : List.of("true", "false", "null")) {
                if (s.startsWith(word, i)) {
                    i += word.length();
                    return word.equals("null") ? null : Boolean.valueOf(word);
                }
            }
            int start = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
            String number = s.substring(start, i);
            if (!number.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) {
                throw fail("bad token");
            }
            return number.matches("-?[0-9]+") ? (Object) Long.valueOf(number) : (Object) Double.valueOf(number);
        }

        private String string() {
            StringBuilder out = new StringBuilder();
            i++;
            while (true) {
                if (i >= s.length()) {
                    throw fail("unterminated string");
                }
                char c = s.charAt(i++);
                if (c == '"') {
                    return out.toString();
                }
                if (c < 0x20) {
                    throw fail("control character in string");
                }
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                char e = s.charAt(i++);
                switch (e) {
                    case '"', '\\', '/' -> out.append(e);
                    case 'n' -> out.append('\n');
                    case 't' -> out.append('\t');
                    case 'r' -> out.append('\r');
                    case 'b' -> out.append('\b');
                    case 'f' -> out.append('\f');
                    case 'u' -> {
                        out.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                    }
                    default -> throw fail("bad escape");
                }
            }
        }
    }
}
