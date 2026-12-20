package io.github.codingjona.jonacraft.building;

import io.github.codingjona.jonacraft.building.logic.BuildingConfig;
import io.github.codingjona.jonacraft.building.logic.FlushRules;
import io.github.codingjona.jonacraft.building.logic.FlushRules.Family;
import io.github.codingjona.jonacraft.building.logic.FlushRules.Verdict;
import io.github.codingjona.jonacraft.building.logic.SeatCache;
import io.github.codingjona.jonacraft.building.logic.SupportMath;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

/** Dependency-free self-test: support-shape analysis, config parsing and shipped resources. Does not start Minecraft. */
public final class BuildingSelfTest {
    private static final Path RES = Path.of("src/main/resources");
    private static final Path MIXIN_SRC = Path.of("src/main/java/io/github/codingjona/jonacraft/building/mixin");
    private static int checks;

    // Supporting outline shapes in pixels, as vanilla 1.21.1 / JonaCraft furniture define them.
    static final double[][] FULL = {{0, 0, 0, 16, 16, 16}};
    static final double[][] BOTTOM_SLAB = {{0, 0, 0, 16, 8, 16}};
    static final double[][] TOP_SLAB = {{0, 8, 0, 16, 16, 16}};
    static final double[][] STAIRS_BOTTOM_NORTH = {{0, 0, 0, 16, 8, 16}, {0, 8, 0, 16, 16, 8}};
    static final double[][] STAIRS_TOP_NORTH = {{0, 8, 0, 16, 16, 16}, {0, 0, 0, 16, 8, 8}};
    static final double[][] FENCE_POST = {{6, 0, 6, 10, 16, 10}};
    static final double[][] WALL_POST = {{4, 0, 4, 12, 16, 12}};
    static final double[][] TRAPDOOR_CLOSED_BOTTOM = {{0, 0, 0, 16, 3, 16}};
    static final double[][] TRAPDOOR_OPEN_NORTH = {{0, 0, 13, 16, 16, 16}};
    static final double[][] CARPET = {{0, 0, 0, 16, 1, 16}};
    static final double[][] BREWING_STAND = {{1, 0, 1, 15, 2, 15}, {7, 0, 7, 9, 14, 9}};
    /** jonacraft_furniture side table (Boxes.SIDE_TABLE). */
    static final double[][] SIDE_TABLE = {{1, 12, 1, 15, 14, 15}, {3, 4, 3, 13, 5, 13},
            {2, 0, 2, 4, 12, 4}, {12, 0, 2, 14, 12, 4}, {2, 0, 12, 4, 12, 14}, {12, 0, 12, 14, 12, 14}};
    /** jonacraft_furniture wall shelf facing north (Boxes.WALL_SHELF). */
    static final double[][] WALL_SHELF = {{0, 8, 9, 16, 10, 16}, {3, 3, 15, 4, 8, 16}, {12, 3, 15, 13, 8, 16},
            {3, 7, 10, 4, 8, 15}, {12, 7, 10, 13, 8, 15}};

    // Object footprints {minX, minZ, maxX, maxZ} in pixels.
    static final double[] LANTERN = {5, 5, 11, 11};
    static final double[] TORCH = {6, 6, 10, 10};
    static final double[] CANDLE = {7, 7, 9, 9};
    static final double[] FLOWER_POT = {5, 5, 11, 11};
    /** Floor heads: {@code SkullBlock.SHAPE} box(4, 0, 4, 12, 8, 12) and {@code PIGLIN_SHAPE} box(3, 0, 3, 13, 8, 13). */
    static final double[] HEAD = {4, 4, 12, 12};
    static final double[] PIGLIN_HEAD = {3, 3, 13, 13};
    /** Every vanilla 1.21.1 floor head/skull block ({@code SkullBlock}; the wall variants are {@code WallSkullBlock}). */
    static final List<String> FLOOR_HEADS = List.of("minecraft:skeleton_skull", "minecraft:wither_skeleton_skull",
            "minecraft:zombie_head", "minecraft:player_head", "minecraft:creeper_head", "minecraft:dragon_head",
            "minecraft:piglin_head");

    public static void main(String[] args) throws IOException {
        shapes();
        config();
        lightCorrection();
        flush();
        resources();
        System.out.println("BuildingSelfTest passed: " + checks + " checks");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static SupportMath.Result run(double[][] pixels, double[] footprintPx) {
        double[] f = new double[4];
        for (int i = 0; i < 4; i++) {
            f[i] = footprintPx[i] / 16.0;
        }
        return SupportMath.analyse(SupportMath.px(pixels), f);
    }

    private static void expect(String name, double[][] shape, double[] footprint, boolean supported, double height,
            double offset) {
        SupportMath.Result r = run(shape, footprint);
        check(r.supported(0.5) == supported, name + ": supported expected " + supported + " but " + r);
        if (supported) {
            check(Math.abs(r.height() - height) < 1e-9, name + ": height " + r);
            check(Math.abs(r.seatOffset() - offset) < 1e-9, name + ": offset " + r.seatOffset());
        }
    }

    private static void shapes() {
        for (double[] obj : List.of(LANTERN, TORCH, CANDLE, FLOWER_POT, HEAD, PIGLIN_HEAD)) {
            String o = java.util.Arrays.toString(obj);
            expect("full block " + o, FULL, obj, true, 1, 0);
            expect("bottom slab " + o, BOTTOM_SLAB, obj, true, 0.5, -0.5);
            expect("top slab " + o, TOP_SLAB, obj, true, 1, 0);
            expect("stairs bottom " + o, STAIRS_BOTTOM_NORTH, obj, true, 1, 0);
            expect("stairs top " + o, STAIRS_TOP_NORTH, obj, true, 1, 0);
            expect("trapdoor closed " + o, TRAPDOOR_CLOSED_BOTTOM, obj, true, 3 / 16.0, 3 / 16.0 - 1);
            expect("trapdoor open " + o, TRAPDOOR_OPEN_NORTH, obj, false, 0, 0);
            expect("carpet " + o, CARPET, obj, true, 1 / 16.0, 1 / 16.0 - 1);
            expect("side table " + o, SIDE_TABLE, obj, true, 14 / 16.0, 14 / 16.0 - 1);
            expect("wall shelf " + o, WALL_SHELF, obj, false, 0, 0);
            expect("wall post " + o, WALL_POST, obj, true, 1, 0);
        }
        // Stairs: exactly half of a centred footprint touches the upper step.
        check(Math.abs(run(STAIRS_BOTTOM_NORTH, LANTERN).coverage() - 0.5) < 1e-9, "stairs coverage");
        check(!run(STAIRS_BOTTOM_NORTH, LANTERN).supported(0.6), "stairs need min coverage <= 0.5");
        // Fence post: full for torch and candle, too small for a lantern by this rule (vanilla CENTER allows it).
        expect("fence torch", FENCE_POST, TORCH, true, 1, 0);
        expect("fence candle", FENCE_POST, CANDLE, true, 1, 0);
        expect("fence lantern", FENCE_POST, LANTERN, false, 0, 0);
        check(Math.abs(run(FENCE_POST, LANTERN).coverage() - 16 / 36.0) < 1e-9, "fence lantern coverage");
        // Brewing stand: the rod is the highest point and too small; never seat onto the base plate.
        expect("brewing stand lantern", BREWING_STAND, LANTERN, false, 0, 0);
        expect("brewing stand candle", BREWING_STAND, CANDLE, true, 14 / 16.0, 14 / 16.0 - 1);
        // Nothing below / empty footprint.
        check(!SupportMath.analyse(new double[0][], new double[] {0, 0, 1, 1}).supported(0.1), "no boxes");
        check(SupportMath.analyse(SupportMath.px(FULL), new double[] {0.5, 0.5, 0.5, 0.5}).coverage() == 0,
                "empty footprint");
        // Shapes taller than a block (fence collision) are never handled by the rule.
        check(!SupportMath.analyse(SupportMath.px(new double[][] {{0, 0, 0, 16, 24, 16}}),
                new double[] {0.25, 0.25, 0.75, 0.75}).supported(0.5), "taller than a block");
        check(run(FULL, LANTERN).seatOffset() == 0, "no offset at the boundary");
    }

    private static void lightCorrection() {
        check(FlushRules.correctedLight(0, 15) == 15, "glowstone saved with light 0 is corrected to 15");
        check(FlushRules.correctedLight(15, 15) == -1, "a correct light is left alone (no loop)");
        check(FlushRules.correctedLight(0, 0) == -1, "a dark original needs no change");
        check(FlushRules.correctedLight(0, 40) == 15 && FlushRules.correctedLight(3, -2) == 0, "emission is clamped");
        check(FlushRules.correctedLight(7, 0) == 0, "a stale glow is switched off");
    }

    private static void config() throws IOException {
        BuildingConfig d = BuildingConfig.parse(new Properties());
        check(d.equals(BuildingConfig.DEFAULTS), "empty file gives defaults");
        check(d.enabled() && d.seating() && d.minTopCoverage() == 0.5, "safe defaults");
        Properties p = new Properties();
        p.load(new StringReader(d.toFileText()));
        check(BuildingConfig.parse(p).equals(d), "defaults round-trip through the written file");
        p = new Properties();
        p.setProperty("low_support.enabled", "nope");
        p.setProperty("low_support.min_top_coverage", "7");
        p.setProperty("low_support.torch", "FALSE");
        BuildingConfig c = BuildingConfig.parse(p);
        check(c.enabled(), "garbage boolean falls back");
        check(c.minTopCoverage() == 1.0, "coverage clamped high");
        check(!c.allows("torch") && c.allows("lantern") && c.allows("whatever"), "per-kind switch");
        check(c.allows("head") && d.head(), "heads on by default");
        p.setProperty("low_support.head", "false");
        check(!BuildingConfig.parse(p).allows("head"), "head switch");
        p.remove("low_support.head");
        p.setProperty("low_support.min_top_coverage", "abc");
        check(BuildingConfig.parse(p).minTopCoverage() == 0.5, "bad number falls back");
        p.setProperty("low_support.min_top_coverage", "-3");
        check(BuildingConfig.parse(p).minTopCoverage() == 0.1, "coverage clamped low");
        p.setProperty("low_support.enabled", "false");
        BuildingConfig off = BuildingConfig.parse(p);
        for (String kind : BuildingConfig.KINDS) {
            check(!off.allows(kind), "master switch disables " + kind);
        }
    }

    // ------------------------------------------------------------------ flush floor
    private static void flush() throws IOException {
        // Eligibility: decide(air, covered, blockEntity, fullCollision, occludes, neverTag, falling, randomTicks)
        check(FlushRules.decide(false, false, false, true, true, false, false, false) == Verdict.OK, "stone ok");
        check(FlushRules.decide(true, false, false, false, false, false, false, false) == Verdict.AIR, "air");
        check(FlushRules.decide(false, true, true, true, true, false, false, false) == Verdict.ALREADY_COVERED,
                "covered twice");
        check(FlushRules.decide(false, false, true, true, true, false, false, false) == Verdict.HAS_BLOCK_ENTITY,
                "chest refused");
        check(FlushRules.decide(false, false, false, false, false, false, false, false)
                == Verdict.NOT_FULL_COLLISION, "slab refused");
        check(FlushRules.decide(false, false, false, true, false, false, false, false) == Verdict.NOT_OCCLUDING,
                "glass refused");
        check(FlushRules.decide(false, false, false, true, true, true, false, false) == Verdict.NEVER_COVER_TAG,
                "tag refused");
        check(FlushRules.decide(false, false, false, true, true, false, true, false) == Verdict.FALLING,
                "sand refused");
        check(FlushRules.decide(false, false, false, true, true, false, false, true) == Verdict.RANDOM_TICKS,
                "grass refused");
        // Families.
        check(FlushRules.family("minecraft", "red_carpet", true) == Family.CARPET, "wool carpet");
        check(FlushRules.family("minecraft", "moss_carpet", false) == Family.MOSS, "moss carpet");
        check(FlushRules.family("jonacraft_furniture", "oak_laminated_pressboard_panel", false) == Family.PANEL,
                "laminate panel");
        check(FlushRules.family("jonacraft_furniture", "oak_laminated_pressboard_slab", false) == null, "slab no");
        check(FlushRules.family("minecraft", "stone", false) == null, "stone no");
        check(FlushRules.family("other", "x_laminated_pressboard_panel", false) == null, "foreign namespace no");
        // Thickness from shapes.
        check(Math.abs(FlushRules.thickness(SupportMath.px(CARPET)) - 1 / 16.0) < 1e-9, "carpet 1 px");
        check(Math.abs(FlushRules.thickness(SupportMath.px(new double[][] {{0, 0, 0, 16, 2, 16}})) - 2 / 16.0) < 1e-9,
                "panel 2 px");
        check(Math.abs(FlushRules.thickness(SupportMath.px(new double[][] {{0, 0, 0, 8, 1, 16}, {8, 0, 0, 16, 1, 16}}))
                - 1 / 16.0) < 1e-9, "split layer");
        check(Double.isNaN(FlushRules.thickness(SupportMath.px(BOTTOM_SLAB))), "slab is no covering");
        check(Double.isNaN(FlushRules.thickness(SupportMath.px(TRAPDOOR_OPEN_NORTH))), "standing panel no");
        check(Double.isNaN(FlushRules.thickness(SupportMath.px(new double[][] {{0, 0, 0, 8, 1, 16}}))), "half no");
        check(Double.isNaN(FlushRules.thickness(SupportMath.px(new double[][] {{0, 1, 0, 16, 2, 16}}))), "float no");
        check(Double.isNaN(FlushRules.thickness(new double[0][])), "empty no");
        // UV re-interpolation of a clipped side quad: north face, v from 0 (top) to 1 (bottom), u along x.
        float[] s = {0, 0, 1, 1};
        float[] y = {1, 0, 0, 1};
        float[] u = {0, 0, 1, 1};
        float[] v = {0, 1, 1, 0};
        float[] cu = FlushRules.affineFit(s, y, u);
        float[] cv = FlushRules.affineFit(s, y, v);
        float h = 15 / 16f;
        check(Math.abs(cu[0] * 0 + cu[1] * h + cu[2]) < 1e-6, "u unchanged by clipping");
        check(Math.abs(cv[0] * 1 + cv[1] * h + cv[2] - 1 / 16f) < 1e-6, "v cut at 1/16, not squashed");
        // Rotated UVs (u along y).
        float[] cr = FlushRules.affineFit(s, y, new float[] {1, 0, 0, 1});
        check(Math.abs(cr[0] * 0.3f + cr[1] * h + cr[2] - h) < 1e-6, "rotated uv follows height");
        check(FlushRules.affineFit(new float[] {0, 0, 0, 0}, new float[] {0, 1, 0, 1}, u) == null, "degenerate");
        // Config.
        FlushRules.Config d = FlushRules.Config.parse(new Properties());
        check(d.equals(FlushRules.Config.DEFAULTS) && d.enabled(), "flush defaults on");
        Properties p = new Properties();
        p.load(new StringReader(d.toFileText()));
        check(FlushRules.Config.parse(p).equals(d), "flush config round trip");
        for (Family f : Family.values()) {
            check(d.allows(f), "family on by default " + f);
        }
        check(!d.allows(null), "null family refused");
        p.setProperty("flush_floor.laminate_panel", "false");
        check(!FlushRules.Config.parse(p).allows(Family.PANEL) && FlushRules.Config.parse(p).allows(Family.CARPET),
                "per family switch");
        p.setProperty("flush_floor.enabled", "false");
        for (Family f : Family.values()) {
            check(!FlushRules.Config.parse(p).allows(f), "master switch off " + f);
        }
        p.setProperty("flush_floor.enabled", "maybe");
        check(FlushRules.Config.parse(p).enabled(), "garbage falls back to default");
        // Tag and assets.
        Path tag = RES.resolve("data/jonacraft_building/tags/block/never_cover.json");
        Map<String, Object> json = object(parse(tag));
        check(Boolean.FALSE.equals(json.get("replace")), "never_cover must not replace");
        List<Object> values = list(json.get("values"));
        for (Object o : values) {
            check(((String) o).matches("#?minecraft:[a-z0-9_]+"), "never_cover id " + o);
        }
        for (String must : List.of("minecraft:bedrock", "minecraft:crafting_table", "minecraft:tnt",
                "minecraft:note_block", "#minecraft:ice", "minecraft:piston", "minecraft:slime_block")) {
            check(values.contains(must), "never_cover contains " + must);
        }
        Map<String, Object> lang = object(parse(RES.resolve("assets/jonacraft_building/lang/en_us.json")));
        check(lang.containsKey("block.jonacraft_building.covered_block"), "covered block name");
        Map<String, Object> langDe = object(parse(RES.resolve("assets/jonacraft_building/lang/de_de.json")));
        check(langDe.keySet().equals(lang.keySet()), "de_de and en_us have the same keys");
        for (Map.Entry<String, Object> e : langDe.entrySet()) {
            check(!((String) e.getValue()).isBlank() && !e.getValue().equals(lang.get(e.getKey())),
                    "German text is translated: " + e.getKey());
        }
        // Blast / boss protection and unbreakable originals.
        check(FlushRules.decide(false, false, false, true, true, false, false, false, false, false, 6.0)
                == Verdict.OK, "stone resistance 6 ok");
        check(FlushRules.decide(false, false, false, true, true, false, false, false, false, false, 0.5)
                == Verdict.OK, "dirt-like ok");
        check(FlushRules.decide(false, false, false, true, true, false, false, false, false, false, 1200)
                == Verdict.TOO_BLAST_RESISTANT, "obsidian refused");
        check(FlushRules.decide(false, false, false, true, true, false, false, false, false, false, 9)
                == Verdict.TOO_BLAST_RESISTANT, "end stone refused");
        check(FlushRules.decide(false, false, false, true, true, false, false, false, false, false, Double.NaN)
                == Verdict.TOO_BLAST_RESISTANT, "NaN resistance refused");
        check(FlushRules.decide(false, false, false, true, true, false, false, false, false, true, 1)
                == Verdict.BOSS_IMMUNE, "dragon/wither immune refused");
        check(FlushRules.decide(false, false, false, true, true, false, false, false, true, false, 3_600_000)
                == Verdict.UNBREAKABLE, "unbreakable refused");
        decisionTable();
        // Seat cache: key logic, hits, bound, clear.
        check(SeatCache.cacheable(false, false), "plain support cacheable");
        check(!SeatCache.cacheable(true, false), "block-entity support not cacheable");
        check(!SeatCache.cacheable(false, true), "offset-function support not cacheable");
        SeatCache<Object> cache = new SeatCache<>(4);
        Object lantern = new Object();
        Object slab = new Object();
        Object carpet = new Object();
        int[] calls = {0};
        java.util.function.ToDoubleBiFunction<Object, Object> analyse = (o, s2) -> {
            calls[0]++;
            return s2 == slab ? -0.5 : -15 / 16.0;
        };
        check(cache.get(lantern, slab, analyse) == -0.5 && calls[0] == 1, "first lookup analyses");
        for (int i = 0; i < 1000; i++) {
            check(cache.get(lantern, slab, analyse) == -0.5, "cached value");
        }
        check(calls[0] == 1 && cache.computations() == 1, "1000 repeated lookups do not analyse again");
        check(Double.isNaN(cache.lookup(lantern, carpet)), "miss is NaN");
        check(cache.get(lantern, carpet, analyse) == -15 / 16.0 && calls[0] == 2, "other support analysed once");
        check(Double.isNaN(cache.lookup(carpet, slab)), "pair order matters");
        for (int i = 0; i < 10; i++) {
            cache.get(new Object(), slab, analyse);
        }
        check(cache.size() <= 4, "cache stays bounded: " + cache.size());
        cache.clear();
        check(cache.size() == 0 && Double.isNaN(cache.lookup(lantern, slab)), "clear empties the cache");
        check(cache.get(lantern, slab, analyse) == -0.5, "recomputed after clear");
        Map<String, Object> entry = object(object(parse(RES.resolve("fabric.mod.json"))).get("entrypoints"));
        check(list(entry.get("client")).equals(
                List.of("io.github.codingjona.jonacraft.building.client.JonaCraftBuildingClient")), "client entry");
        check(Files.exists(Path.of("src/main/java/io/github/codingjona/jonacraft/building/client/CoveredModel.java")),
                "client model lives in the client package");
    }

    /** Facts of a vanilla block as FlushFloor.eligibility reads them. */
    private record Facts(String id, boolean be, boolean full, boolean occludes, boolean falling, boolean ticks,
            double blast, boolean unbreakable, boolean boss) {
        static Facts cube(String id, double blast) {
            return new Facts(id, false, true, true, false, false, blast, false, false);
        }
    }

    private static Verdict decide(Facts f, Set<String> never, Set<String> always) {
        return FlushRules.decide(false, false, f.be, f.full, f.occludes, never.contains(f.id), always.contains(f.id),
                f.falling, f.ticks, f.unbreakable, f.boss, f.blast);
    }

    /** Decision table for representative blocks of every class, with the tags as shipped. */
    private static void decisionTable() throws IOException {
        Set<String> never = new java.util.LinkedHashSet<>(tagIds("never_cover"));
        if (never.contains("#minecraft:ice")) { // tag reference: its members
            never.addAll(List.of("minecraft:ice", "minecraft:packed_ice", "minecraft:blue_ice", "minecraft:frosted_ice"));
        }
        Set<String> always = tagIds("always_cover");
        Facts grass = new Facts("minecraft:grass_block", false, true, true, false, true, 0.6, false, false);
        Facts mycelium = new Facts("minecraft:mycelium", false, true, true, false, true, 0.6, false, false);
        Facts podzol = new Facts("minecraft:podzol", false, true, true, false, true, 0.5, false, false);
        Facts nylium = new Facts("minecraft:crimson_nylium", false, true, true, false, true, 0.4, false, false);
        Facts copper = new Facts("minecraft:copper_block", false, true, true, false, true, 6, false, false);
        Facts oxidized = new Facts("minecraft:oxidized_cut_copper", false, true, true, false, true, 6, false, false);
        Facts sand = new Facts("minecraft:sand", false, true, true, true, false, 0.5, false, false);
        Facts gravel = new Facts("minecraft:gravel", false, true, true, true, false, 0.6, false, false);
        Facts powder = new Facts("minecraft:red_concrete_powder", false, true, true, true, false, 0.5, false, false);
        Facts glass = new Facts("minecraft:glass", false, true, false, false, false, 0.3, false, false);
        Facts stained = new Facts("minecraft:lime_stained_glass", false, true, false, false, false, 0.3, false, false);
        Facts tinted = new Facts("minecraft:tinted_glass", false, true, false, false, false, 0.3, false, false);
        Facts ice = new Facts("minecraft:ice", false, true, false, false, true, 0.5, false, false);
        Facts packedIce = Facts.cube("minecraft:packed_ice", 0.5);
        Facts leaves = new Facts("minecraft:oak_leaves", false, true, false, false, true, 0.2, false, false);
        Facts budding = new Facts("minecraft:budding_amethyst", false, true, true, false, true, 1.5, false, false);
        Facts chest = new Facts("minecraft:chest", true, false, false, false, false, 2.5, false, false);
        Facts suspicious = new Facts("minecraft:suspicious_sand", true, true, true, true, false, 0.25, false, false);
        Facts obsidian = new Facts("minecraft:obsidian", false, true, true, false, false, 1200, false, true);
        Facts bedrock = new Facts("minecraft:bedrock", false, true, true, false, false, 3_600_000, true, true);
        Facts slab = new Facts("minecraft:smooth_stone_slab", false, false, false, false, false, 6, false, false);
        Facts mud = new Facts("minecraft:mud", false, false, false, false, false, 0.1, false, false);
        Facts farmland = new Facts("minecraft:farmland", false, false, false, false, true, 0.6, false, false);
        Facts slime = new Facts("minecraft:slime_block", false, true, false, false, false, 0, false, false);
        Facts soulSand = new Facts("minecraft:soul_sand", false, false, false, false, false, 0.5, false, false);
        Facts tnt = Facts.cube("minecraft:tnt", 0);
        Facts piston = Facts.cube("minecraft:piston", 0.5);
        Facts infested = Facts.cube("minecraft:infested_stone", 0.75);
        Facts glow = Facts.cube("minecraft:glowstone", 0.3);
        Facts stone = Facts.cube("minecraft:stone", 6);
        Facts coarse = Facts.cube("minecraft:coarse_dirt", 0.5);
        Facts rooted = Facts.cube("minecraft:rooted_dirt", 0.5);
        Facts netherite = Facts.cube("minecraft:netherite_block", 1200);
        Facts crafting = Facts.cube("minecraft:crafting_table", 2.5);
        Object[][] table = {
                {stone, Verdict.OK}, {coarse, Verdict.OK}, {rooted, Verdict.OK}, {glow, Verdict.OK},
                {grass, Verdict.OK}, {mycelium, Verdict.OK}, {podzol, Verdict.OK}, {nylium, Verdict.OK},
                {copper, Verdict.OK}, {oxidized, Verdict.OK},
                {sand, Verdict.OK}, {gravel, Verdict.OK}, {powder, Verdict.OK},
                {glass, Verdict.OK}, {stained, Verdict.OK},
                {tinted, Verdict.NOT_OCCLUDING}, {leaves, Verdict.NOT_OCCLUDING},
                {ice, Verdict.NEVER_COVER_TAG}, {packedIce, Verdict.NEVER_COVER_TAG},
                {budding, Verdict.NEVER_COVER_TAG}, {chest, Verdict.HAS_BLOCK_ENTITY},
                {suspicious, Verdict.HAS_BLOCK_ENTITY}, {obsidian, Verdict.BOSS_IMMUNE},
                {bedrock, Verdict.NEVER_COVER_TAG}, {slab, Verdict.NOT_FULL_COLLISION},
                {mud, Verdict.NOT_FULL_COLLISION}, {farmland, Verdict.NOT_FULL_COLLISION},
                {soulSand, Verdict.NOT_FULL_COLLISION}, {slime, Verdict.NEVER_COVER_TAG},
                {tnt, Verdict.NEVER_COVER_TAG}, {piston, Verdict.NEVER_COVER_TAG},
                {infested, Verdict.NEVER_COVER_TAG}, {netherite, Verdict.TOO_BLAST_RESISTANT},
                {crafting, Verdict.NEVER_COVER_TAG}};
        for (Object[] row : table) {
            Facts f = (Facts) row[0];
            check(decide(f, never, always) == row[1], f.id() + ": expected " + row[1] + " but "
                    + decide(f, never, always));
        }
        // Without the allow tag the soft rules refuse again (the tag is what waives them).
        check(decide(grass, never, Set.of()) == Verdict.RANDOM_TICKS, "grass needs the allow tag");
        check(decide(sand, never, Set.of()) == Verdict.FALLING, "sand needs the allow tag");
        check(decide(glass, never, Set.of()) == Verdict.NOT_OCCLUDING, "glass needs the allow tag");
        // Deny beats allow, also when a datapack lists a block in both.
        Set<String> both = new java.util.HashSet<>(never);
        both.add("minecraft:sand");
        check(decide(sand, both, always) == Verdict.NEVER_COVER_TAG, "deny wins over allow");
        // The allow tag never waives a hard rule.
        Set<String> evil = new java.util.HashSet<>(always);
        for (Facts f : List.of(chest, suspicious, obsidian, bedrock, slab, mud, netherite)) {
            evil.add(f.id());
        }
        check(decide(chest, Set.of(), evil) == Verdict.HAS_BLOCK_ENTITY, "allow tag: block entity stays refused");
        check(decide(suspicious, Set.of(), evil) == Verdict.HAS_BLOCK_ENTITY, "allow tag: suspicious sand refused");
        check(decide(obsidian, Set.of(), evil) == Verdict.BOSS_IMMUNE, "allow tag: obsidian stays refused");
        check(decide(bedrock, Set.of(), evil) == Verdict.UNBREAKABLE, "allow tag: bedrock stays refused");
        check(decide(slab, Set.of(), evil) == Verdict.NOT_FULL_COLLISION, "allow tag: slab stays refused");
        check(decide(mud, Set.of(), evil) == Verdict.NOT_FULL_COLLISION, "allow tag: mud stays refused");
        check(decide(netherite, Set.of(), evil) == Verdict.TOO_BLAST_RESISTANT, "allow tag: netherite refused");
        // Tag files: valid, no duplicates, disjoint, the intended content and nothing dangerous.
        List<Object> alwaysValues = list(object(parse(RES.resolve("data/jonacraft_building/tags/block/always_cover.json")))
                .get("values"));
        check(Boolean.FALSE.equals(object(parse(RES.resolve("data/jonacraft_building/tags/block/always_cover.json")))
                .get("replace")), "always_cover must not replace");
        check(alwaysValues.size() == always.size(), "always_cover has no duplicates");
        for (Object o : alwaysValues) {
            check(((String) o).matches("minecraft:[a-z0-9_]+"), "always_cover id " + o);
            check(!never.contains(o), "always_cover and never_cover are disjoint: " + o);
        }
        for (String must : List.of("minecraft:grass_block", "minecraft:mycelium", "minecraft:podzol",
                "minecraft:crimson_nylium", "minecraft:warped_nylium", "minecraft:copper_block",
                "minecraft:oxidized_cut_copper", "minecraft:sand", "minecraft:red_sand", "minecraft:gravel",
                "minecraft:white_concrete_powder", "minecraft:black_concrete_powder", "minecraft:glass",
                "minecraft:blue_stained_glass")) {
            check(always.contains(must), "always_cover contains " + must);
        }
        for (String mustNot : List.of("minecraft:tinted_glass", "minecraft:ice", "minecraft:oak_leaves",
                "minecraft:chest", "minecraft:obsidian", "minecraft:bedrock", "minecraft:suspicious_sand",
                "minecraft:budding_amethyst", "minecraft:copper_bulb", "minecraft:farmland", "minecraft:mud")) {
            check(!always.contains(mustNot), "always_cover must not contain " + mustNot);
        }
        // Code facts the evidence relies on (client side can not run here).
        String model = Files.readString(Path.of(
                "src/main/java/io/github/codingjona/jonacraft/building/client/CoveredModel.java"));
        check(model.contains("blendModeOf(data.original())") && model.contains("blendModeOf(data.covering())"),
                "both parts of the model carry their own blend mode");
        String client = Files.readString(Path.of(
                "src/main/java/io/github/codingjona/jonacraft/building/client/JonaCraftBuildingClient.java"));
        check(client.contains("COVERED_CLEAR") && client.contains("getColor(d.original()"),
                "clear twin registered on the client; tint delegates to the original");
    }

    private static Set<String> tagIds(String name) throws IOException {
        List<Object> values = list(object(parse(RES.resolve("data/jonacraft_building/tags/block/" + name + ".json")))
                .get("values"));
        Set<String> ids = new java.util.LinkedHashSet<>();
        for (Object o : values) {
            ids.add((String) o);
        }
        return ids;
    }

    // ------------------------------------------------------------------ resources
    private static void resources() throws IOException {
        check(Files.isDirectory(RES), "run from the module directory");
        Map<String, Object> mod = object(parse(RES.resolve("fabric.mod.json")));
        check("jonacraft_building".equals(mod.get("id")), "mod id");
        check("*".equals(mod.get("environment")), "mod runs on both sides");
        check("MIT".equals(mod.get("license")), "license");
        Map<String, Object> depends = object(mod.get("depends"));
        check("1.21.1".equals(depends.get("minecraft")) && ">=21".equals(depends.get("java"))
                && depends.containsKey("fabric-api"), "depends");
        for (Object key : depends.keySet()) {
            check(!((String) key).startsWith("jonacraft"), "no dependency on other JonaCraft modules");
        }
        List<Object> mixinRefs = list(mod.get("mixins"));
        check(mixinRefs.equals(List.of("jonacraft_building.mixins.json")), "common mixin config (no client env)");

        Map<String, Object> mixins = object(parse(RES.resolve("jonacraft_building.mixins.json")));
        check("JAVA_21".equals(mixins.get("compatibilityLevel")), "compatibility level");
        check("jonacraft_building.refmap.json".equals(mixins.get("refmap")), "refmap name");
        check(list(mixins.get("server")).isEmpty(), "no server-only mixins");
        List<Object> common = list(mixins.get("mixins"));
        List<Object> client = list(mixins.get("client"));
        check(!common.isEmpty(), "mixins listed");
        List<String> sources = new ArrayList<>();
        try (Stream<Path> files = Files.list(MIXIN_SRC)) {
            files.filter(Files::isRegularFile)
                    .forEach(f -> sources.add(f.getFileName().toString().replace(".java", "")));
        }
        for (Object name : common) {
            check(sources.contains((String) name), "common mixin class exists: " + name);
            check(!((String) name).contains("client"), "no client mixin in the common list: " + name);
        }
        check(sources.size() == common.size(), "every common mixin source is listed");
        List<String> clientSources = new ArrayList<>();
        try (Stream<Path> files = Files.list(MIXIN_SRC.resolve("client"))) {
            files.forEach(f -> clientSources.add("client." + f.getFileName().toString().replace(".java", "")));
        }
        for (Object name : client) {
            check(clientSources.contains((String) name), "client mixin class exists: " + name);
        }
        check(clientSources.size() == client.size(), "every client mixin source is listed");
        check(client.contains("client.SkullBlockRendererMixin"), "head renderer mixin is client-only");

        Path tags = RES.resolve("data/jonacraft_building/tags/block");
        for (String tag : List.of("low_support_objects", "never_support")) {
            Map<String, Object> json = object(parse(tags.resolve(tag + ".json")));
            check(Boolean.FALSE.equals(json.get("replace")), tag + " must not replace");
            List<Object> values = list(json.get("values"));
            check(!values.isEmpty(), tag + " has values");
            for (Object v : values) {
                String s = v instanceof String str ? str : (String) object(v).get("id");
                check(s.matches("#?[a-z0-9_.-]+:[a-z0-9_./-]+"), tag + ": bad id " + s);
            }
        }
        List<Object> objects = list(object(parse(tags.resolve("low_support_objects.json"))).get("values"));
        check(objects.contains("minecraft:lantern") && objects.contains("minecraft:torch")
                && objects.contains("#minecraft:candles") && objects.contains("#minecraft:flower_pots"),
                "default objects");
        check(!objects.contains("minecraft:wall_torch"), "wall torches stay vanilla");
        for (String head : FLOOR_HEADS) {
            check(objects.contains(head), "floor head missing from low_support_objects: " + head);
            check(!objects.contains(head.replace("_skull", "_wall_skull").replace("_head", "_wall_head")),
                    "wall variant of " + head + " must stay vanilla");
        }
        // Heads are drawn by a block entity renderer: the client mixin must translate the pose by the same
        // seat offset as the model/shape path, only for floor heads, around the single renderSkull call.
        String headMixin = Files.readString(MIXIN_SRC.resolve("client/SkullBlockRendererMixin.java"),
                StandardCharsets.UTF_8);
        check(headMixin.contains("LowSupport.seatOffset(state, level, skull.getBlockPos())")
                && headMixin.contains("instanceof SkullBlock") && headMixin.contains("pose.pushPose()")
                && headMixin.contains("pose.popPose()") && headMixin.contains("shift = At.Shift.AFTER"),
                "head renderer mixin seats floor heads and restores the pose");
        check(headMixin.contains("renderSkull(Lnet/minecraft/core/Direction;FFLcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/model/SkullModelBase;"
                + "Lnet/minecraft/client/renderer/RenderType;)V"), "renderSkull target descriptor (1.21.1)");
        String glue = Files.readString(Path.of("src/main/java/io/github/codingjona/jonacraft/building/LowSupport.java"),
                StandardCharsets.UTF_8);
        check(glue.contains("|| block instanceof SkullBlock") && glue.contains("return \"head\";"),
                "floor heads pass the class pre-filter and use the head config switch");
        for (Object o : objects) {
            String id = o instanceof String s ? s : (String) object(o).get("id");
            check(!id.contains("wall_"), "wall variants stay vanilla: " + o);
            // Entries of other mods (the Furniture oil lamp) must be optional so Building loads without them.
            check(id.startsWith("minecraft:") || id.startsWith("#minecraft:")
                    || (o instanceof Map<?, ?> m && Boolean.FALSE.equals(m.get("required"))), "optional entry: " + o);
        }
        List<Object> never = list(object(parse(tags.resolve("never_support.json"))).get("values"));
        check(never.contains("minecraft:cake") && never.contains("#minecraft:candle_cakes"), "cake stays vanilla");
    }

    // ------------------------------------------------------------------ tiny JSON reader
    private static Object parse(Path file) throws IOException {
        Json j = new Json(Files.readString(file, StandardCharsets.UTF_8));
        Object v = j.value();
        j.ws();
        check(j.i == j.s.length(), "trailing content in " + file);
        return v;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object o) {
        check(o instanceof Map, "expected object");
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object o) {
        check(o instanceof List, "expected array");
        return (List<Object>) o;
    }

    private static final class Json {
        final String s;
        int i;

        Json(String s) {
            this.s = s;
        }

        void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        Object value() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                Map<String, Object> m = new LinkedHashMap<>();
                i++;
                ws();
                if (s.charAt(i) == '}') {
                    i++;
                    return m;
                }
                while (true) {
                    ws();
                    String k = string();
                    ws();
                    expectChar(':');
                    check(m.put(k, value()) == null, "duplicate key " + k);
                    ws();
                    if (s.charAt(i) == ',') {
                        i++;
                    } else {
                        expectChar('}');
                        return m;
                    }
                }
            }
            if (c == '[') {
                List<Object> l = new ArrayList<>();
                i++;
                ws();
                if (s.charAt(i) == ']') {
                    i++;
                    return l;
                }
                while (true) {
                    l.add(value());
                    ws();
                    if (s.charAt(i) == ',') {
                        i++;
                    } else {
                        expectChar(']');
                        return l;
                    }
                }
            }
            if (c == '"') {
                return string();
            }
            for (String lit : List.of("true", "false", "null")) {
                if (s.startsWith(lit, i)) {
                    i += lit.length();
                    return lit.equals("null") ? null : Boolean.valueOf(lit);
                }
            }
            int start = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
            check(i > start, "bad JSON at " + start);
            return Double.parseDouble(s.substring(start, i));
        }

        String string() {
            expectChar('"');
            StringBuilder b = new StringBuilder();
            while (s.charAt(i) != '"') {
                char c = s.charAt(i++);
                if (c == '\\') {
                    char e = s.charAt(i++);
                    b.append(switch (e) {
                        case 'n' -> '\n';
                        case 't' -> '\t';
                        case 'u' -> {
                            char u = (char) Integer.parseInt(s.substring(i, i + 4), 16);
                            i += 4;
                            yield u;
                        }
                        default -> e;
                    });
                } else {
                    b.append(c);
                }
            }
            i++;
            return b.toString();
        }

        void expectChar(char c) {
            check(i < s.length() && s.charAt(i) == c, "expected '" + c + "' at " + i);
            i++;
        }
    }
}
