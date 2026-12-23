package io.github.codingjona.jonacraft.terra;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Structural guard for the bundled data and asset files (worldgen, wood families, lang, metadata). The game is never launched by this test, so it only
 * catches syntax errors, typos in ids and missing keys; it cannot prove that Minecraft accepts the data.
 */
public final class WorldgenDataSelfTest {
    private static final String BIOME_ID = "jonacraft_terra:maple_wood";
    private static final String PRESET_ID = "jonacraft_terra:maple_wood_preview";
    private static final String DATA = "data/jonacraft_terra/worldgen/";
    private static final String ASSETS = "assets/jonacraft_terra/";
    private static final String TREES = "jonacraft_terra:trees_maple_wood";
    private static final String LITTER = "jonacraft_terra:fallen_maple_leaves_patch";
    private static final String REDWOOD_BIOME_ID = "jonacraft_terra:old_growth_redwood";
    private static final String REDWOOD_TREES = "jonacraft_terra:trees_old_growth_redwood";
    private static final String ALPINE_BIOME_ID = "jonacraft_terra:alpine_meadow";
    private static final List<String> BIOMES = List.of("maple_wood", "old_growth_redwood", "alpine_meadow",
            "valley_floodplain");
    private static final List<String> PRESETS = List.of("maple_wood_preview", "old_growth_redwood_preview",
            "alpine_meadow_preview", "terra_preview", "highlands");
    private static final List<String> MAPLE_FEATURES = List.of(TREES, LITTER);
    private static final List<String> MAPLE_TREES = List.of("maple_small_red", "maple_small_orange",
            "maple_small_golden", "maple_medium_red", "maple_medium_orange", "maple_medium_golden", "maple_large");
    private static final List<String> CAVE = TerraIds.CAVE_FEATURES.stream().map(TerraIds::id).toList();
    private static int checks;

    public static void main(String[] args) throws IOException {
        parserRejectsBrokenJson();
        check(BiomeSelector.MAPLE_WOOD.equals(BIOME_ID), "selector constant");
        check(BiomeSelector.verticalSlice().ids().contains(BIOME_ID), "biome id in selector rule table");
        biome();
        preset();
        tagAndLang();
        modMetadata();
        blockAssets();
        lootRecipesAndTags();
        vanillaSignPack();
        mapleWorldgen();
        redwoodBiome();
        redwoodWorldgen();
        larchWorldgen();
        alderWorldgen();
        floodplainBiome();
        plantAssetsAndData();
        alpineBiome();
        caveLife();
        citrine();
        worldgenReferences();
        featureOrder();
        highlands();
        codeFeatures();
        profileIndependence();
        System.out.println("WorldgenDataSelfTest passed: " + checks
                + " checks (JSON structure only, Minecraft not launched)");
    }

    private static void biome() throws IOException {
        Map<String, Object> biome = object(load(DATA + "biome/maple_wood.json"));
        double temperature = number(biome, "temperature");
        double downfall = number(biome, "downfall");
        check(temperature >= 0.5 && temperature <= 0.8, "temperate temperature");
        check(downfall >= 0.4 && downfall <= 0.9, "temperate downfall");
        check(Boolean.TRUE.equals(biome.get("has_precipitation")), "has_precipitation");

        Map<String, Object> effects = object(biome.get("effects"));
        for (String key : List.of("sky_color", "fog_color", "water_color", "water_fog_color",
                "foliage_color", "grass_color")) {
            double colour = number(effects, key);
            check(colour == Math.rint(colour) && colour >= 0 && colour <= 0xFFFFFF, "colour " + key);
        }
        // Autumn look: foliage is clearly more red than green or blue.
        int foliage = (int) number(effects, "foliage_color");
        int red = foliage >> 16 & 255, green = foliage >> 8 & 255, blue = foliage & 255;
        check(red > green + 40 && green > blue, "warm foliage colour");

        Map<String, Object> spawners = object(biome.get("spawners"));
        for (String category : List.of("monster", "creature", "ambient", "axolotls",
                "underground_water_creature", "water_creature", "water_ambient", "misc")) {
            for (Object entry : list(spawners.get(category))) {
                Map<String, Object> spawner = object(entry);
                vanillaId(spawner.get("type"));
                check(number(spawner, "weight") >= 1, "spawner weight");
                check(number(spawner, "minCount") >= 1
                        && number(spawner, "minCount") <= number(spawner, "maxCount"), "spawner counts");
            }
        }
        check(spawners.size() == 8, "no unknown spawn category");
        check(!list(spawners.get("creature")).isEmpty() && !list(spawners.get("monster")).isEmpty(),
                "animals and monsters spawn");
        object(biome.get("spawn_costs"));

        Map<String, Object> carvers = object(biome.get("carvers"));
        check(carvers.size() == 1, "only the air carver step exists in 1.21.1");
        for (Object carver : list(carvers.get("air"))) vanillaId(carver);

        List<Object> steps = list(biome.get("features"));
        check(steps.size() == 11, "11 feature steps");
        List<String> vegetation = new ArrayList<>();
        int features = 0;
        for (int step = 0; step < steps.size(); step++) {
            for (Object feature : list(steps.get(step))) {
                if (step == 9 && MAPLE_FEATURES.contains(feature)) placedFeature((String) feature);
                else if (step == 7 && CAVE.contains(feature)) placedFeature((String) feature);
                else vanillaId(feature);
                if (step == 9) vegetation.add((String) feature);
                features++;
            }
        }
        check(features >= 40, "default ores, springs and vegetation present");
        check(vegetation.containsAll(MAPLE_FEATURES), "maple trees and leaf litter in vegetal decoration step");
        check(vegetation.stream().noneMatch(id -> id.startsWith("minecraft:trees_")), "no vanilla tree feature left");
        // The vanilla features keep their relative forest order (a different order can crash world
        // creation); the maple features take the slot of the vanilla trees, litter after the trees.
        check(vegetation.indexOf("minecraft:forest_flowers") < vegetation.indexOf(TREES)
                && vegetation.indexOf(TREES) < vegetation.indexOf(LITTER)
                && vegetation.indexOf(LITTER) < vegetation.indexOf("minecraft:flower_default")
                && vegetation.indexOf("minecraft:flower_default") < vegetation.indexOf("minecraft:patch_grass_forest"),
                "vanilla forest vegetation order");
        check(list(steps.get(10)).equals(List.of("minecraft:freeze_top_layer")), "top layer step");
        check(biome.size() == 8, "no unknown top-level biome key");
    }

    private static void preset() throws IOException {
        check(files(DATA + "world_preset/").equals(suffixed(PRESETS, ".json")), "preset files");
        Map<String, Object> maple = overworldSource("maple_wood_preview");
        check(maple.equals(Map.of("type", "minecraft:fixed", "biome", BIOME_ID)), "fixed maple biome source");
        Map<String, Object> redwood = overworldSource("old_growth_redwood_preview");
        check(redwood.equals(Map.of("type", "minecraft:fixed", "biome", REDWOOD_BIOME_ID)),
                "fixed redwood biome source");
        Map<String, Object> alpine = overworldSource("alpine_meadow_preview");
        check(alpine.equals(Map.of("type", "minecraft:fixed", "biome", ALPINE_BIOME_ID)), "fixed alpine biome source");
        // Squares of 4 << (scale + 2) blocks; all biomes share one feature order, see featureOrder().
        Map<String, Object> both = overworldSource("terra_preview");
        check("minecraft:checkerboard".equals(both.get("type")) && both.size() == 3, "checkerboard biome source");
        check(list(both.get("biomes")).equals(BIOMES.stream().map(TerraIds::id).toList())
                && list(both.get("biomes")).subList(0, 3).equals(List.of(BIOME_ID, REDWOOD_BIOME_ID, ALPINE_BIOME_ID)),
                "checkerboard alternates every biome");
        check(number(both, "scale") >= 3 && number(both, "scale") <= 6, "checkerboard squares of 128-1024 blocks");
    }

    /** Checks the three dimensions of one of our presets and returns the overworld biome source. */
    private static Map<String, Object> overworldSource(String preset) throws IOException {
        return overworldSource(preset, "minecraft:overworld", "minecraft:overworld");
    }

    private static Map<String, Object> overworldSource(String preset, String type, String settings) throws IOException {
        Map<String, Object> dimensions = object(object(load(DATA + "world_preset/" + preset + ".json"))
                .get("dimensions"));
        check(dimensions.size() == 3, "three dimensions");
        Map<String, Object> overworld = generator(dimensions, "minecraft:overworld", type, settings);
        Map<String, Object> nether = object(generator(dimensions, "minecraft:the_nether", "minecraft:the_nether",
                "minecraft:nether")
                .get("biome_source"));
        check("minecraft:multi_noise".equals(nether.get("type"))
                && "minecraft:nether".equals(nether.get("preset")), "vanilla nether biome source");
        Map<String, Object> end = object(generator(dimensions, "minecraft:the_end", "minecraft:the_end", "minecraft:end")
                .get("biome_source"));
        check("minecraft:the_end".equals(end.get("type")) && end.size() == 1, "vanilla end biome source");
        return object(overworld.get("biome_source"));
    }

    private static Map<String, Object> generator(Map<String, Object> dimensions, String id, String type,
            String settings) {
        Map<String, Object> dimension = object(dimensions.get(id));
        check(type.equals(dimension.get("type")), "dimension type " + id);
        Map<String, Object> generator = object(dimension.get("generator"));
        check("minecraft:noise".equals(generator.get("type")), "noise generator " + id);
        check(settings.equals(generator.get("settings")), "noise settings " + id);
        return generator;
    }

    private static void tagAndLang() throws IOException {
        Map<String, Object> tag = object(load("data/minecraft/tags/worldgen/world_preset/normal.json"));
        check(Boolean.FALSE.equals(tag.get("replace")), "tag must not replace vanilla presets");
        check(list(tag.get("values")).equals(PRESETS.stream().map(TerraIds::id).toList()),
                "presets listed on Create World screen");
        check(PRESETS.contains(PRESET_ID.substring(PRESET_ID.indexOf(':') + 1)), "maple preset kept");
        for (String language : List.of("en_us", "de_de")) {
            Map<String, Object> lang = object(load("assets/jonacraft_terra/lang/" + language + ".json"));
            List<String> keys = new ArrayList<>();
            for (String biome : BIOMES) keys.add("biome.jonacraft_terra." + biome);
            for (String preset : PRESETS) keys.add("generator.jonacraft_terra." + preset);
            keys.add(TerraIds.SIGN_PACK_NAME_KEY);
            keys.add(TerraIds.SIGN_PACK_NAME_KEY + ".description");
            keys.add(TerraIds.SIGN_PACK_LIGHT_NAME_KEY);
            keys.add(TerraIds.SIGN_PACK_LIGHT_NAME_KEY + ".description");
            for (TerraIds.Wood wood : TerraIds.WOODS) keys.add("tag.item.jonacraft_terra." + wood.logsTag());
            for (String block : TerraIds.BLOCKS) keys.add("block.jonacraft_terra." + block);
            for (String item : TerraIds.ITEMS) keys.add("item.jonacraft_terra." + item);
            // Wall signs have no item, but vanilla names them too (shown by /setblock feedback and debug tools).
            for (String block : TerraIds.SIGN_BLOCKS) keys.add("block.jonacraft_terra." + block);
            for (String key : keys) {
                check(lang.get(key) instanceof String text && !text.isBlank(), language + " " + key);
            }
            check(lang.keySet().equals(Set.copyOf(keys)), language + " has no stray key");
        }
    }

    private static void modMetadata() throws IOException {
        Map<String, Object> mod = object(load("fabric.mod.json"));
        check(BiomeSelector.NAMESPACE.equals(mod.get("id")), "mod id equals data namespace");
        check("MIT".equals(mod.get("license")), "license");
        check(mod.get("version") instanceof String version && version.matches("[0-9][0-9A-Za-z.+-]*"),
                "version was expanded");
        Map<String, Object> depends = object(mod.get("depends"));
        check("1.21.1".equals(depends.get("minecraft")) && ">=21".equals(depends.get("java")), "game and java");
        check(depends.containsKey("jonacraft_core") && depends.containsKey("fabric-api"), "module dependencies");
        String entry = (String) list(object(mod.get("entrypoints")).get("main")).get(0);
        check(WorldgenDataSelfTest.class.getClassLoader()
                .getResource(entry.replace('.', '/') + ".class") != null, "entrypoint class exists");
        String client = (String) list(object(mod.get("entrypoints")).get("client")).get(0);
        check(client.contains(".client.") && exists(client.replace('.', '/') + ".class"),
                "client entrypoint class exists in a client package");
        // Common classes must load on a dedicated server: no reference to any client package.
        String base = entry.substring(0, entry.lastIndexOf('.')).replace('.', '/') + "/";
        List<String> commons = new ArrayList<>(List.of(TerraIds.class.getName().replace('.', '/') + ".class"));
        for (String file : files(base)) {
            if (file.endsWith(".class")) commons.add(base + file);
        }
        check(commons.contains(base + "JonaCraftTerra.class") && commons.contains(base + "WoodFamily.class")
                && commons.size() >= 5, "common classes found: " + commons);
        for (String common : commons) {
            check(!new String(bytes(common), StandardCharsets.ISO_8859_1).contains("/client/"),
                    "no client reference in " + common);
        }
    }

    // ---- blocks: client assets

    /** Block state properties of a block as written in variant keys (sorted by name); null for multipart. */
    private static Map<String, List<String>> properties(String block) {
        List<String> facing = List.of("east", "north", "south", "west");
        List<String> bool = List.of("false", "true");
        for (TerraIds.Wood wood : TerraIds.WOODS) {
            if (wood.pillars().contains(block)) return Map.of("axis", List.of("x", "y", "z"));
            if (block.equals(wood.sapling())) return Map.of("stage", List.of("0", "1"));
            if (block.equals(wood.stairs())) return Map.of("facing", facing, "half", List.of("bottom", "top"),
                    "shape", List.of("inner_left", "inner_right", "outer_left", "outer_right", "straight"));
            if (block.equals(wood.slab())) return Map.of("type", List.of("bottom", "double", "top"));
            if (block.equals(wood.fence())) return null;
            if (block.equals(wood.fenceGate())) return Map.of("facing", facing, "in_wall", bool, "open", bool);
            if (block.equals(wood.door())) return Map.of("facing", facing, "half", List.of("lower", "upper"),
                    "hinge", List.of("left", "right"), "open", bool);
            if (block.equals(wood.trapdoor())) return Map.of("facing", facing, "half", List.of("bottom", "top"),
                    "open", bool);
            if (block.equals(wood.pressurePlate())) return Map.of("powered", bool);
            if (block.equals(wood.button())) return Map.of("face", List.of("ceiling", "floor", "wall"),
                    "facing", facing, "powered", bool);
        }
        if (TerraIds.DOUBLE_PLANTS.contains(block)) return Map.of("half", List.of("lower", "upper"));
        if (TerraIds.PEBBLES.contains(block)) return Map.of("pebbles", List.of("1", "2", "3"), "waterlogged", bool);
        if (TerraIds.CLUSTERS.contains(block) || TerraIds.CITRINE_CLUSTERS.contains(block)) return Map.of("facing", List.of("down", "east", "north", "south",
                "up", "west"));
        return Map.of();
    }

    /** Every combination of the given properties in the vanilla variant key form {@code a=1,b=2}. */
    private static Set<String> variantKeys(Map<String, List<String>> properties) {
        Set<String> keys = new TreeSet<>(Set.of(""));
        for (String name : new TreeSet<>(properties.keySet())) {
            Set<String> next = new TreeSet<>();
            for (String key : keys) {
                for (String value : properties.get(name)) next.add((key.isEmpty() ? "" : key + ",") + name + "=" + value);
            }
            keys = next;
        }
        return keys;
    }

    private static void blockAssets() throws IOException {
        int expected = 0;
        for (TerraIds.Wood wood : TerraIds.WOODS) {
            check(wood.woodBlocks().size() == 13 && wood.blocks().size() == 14 + wood.leaves().size()
                    + wood.extras().size(), "family size of " + wood.name());
            check(!wood.leaves().isEmpty() && wood.blocks().stream().allMatch(path -> path.contains(wood.name())),
                    "every block of " + wood.name() + " carries the wood name");
            expected += wood.blocks().size();
        }
        check(TerraIds.WOOD_BLOCKS.size() == expected && TerraIds.BLOCKS.size() == expected
                + TerraIds.PLANTS.size() + TerraIds.STONES.size() + TerraIds.CAVE_PLANTS.size()
                + TerraIds.CLUSTERS.size() + TerraIds.CITRINE_CLUSTERS.size() + TerraIds.PEBBLES.size()
                && Set.copyOf(TerraIds.BLOCKS).size() == TerraIds.BLOCKS.size(), "distinct block ids");
        check(TerraIds.MAPLE.blocks().size() == 18, "eighteen maple blocks");
        check(TerraIds.REDWOOD.blocks().size() == 15 && TerraIds.LARCH.blocks().size() == 15
                && TerraIds.ALDER.blocks().size() == 15
                && TerraIds.WOODS.equals(List.of(TerraIds.MAPLE, TerraIds.REDWOOD, TerraIds.LARCH, TerraIds.ALDER)),
                "fifteen redwood, fifteen larch and fifteen alder blocks");
        check(TerraIds.BLOCKS.containsAll(List.of("maple_log", "stripped_maple_log", "maple_wood", "maple_planks",
                "red_maple_leaves", "orange_maple_leaves", "golden_maple_leaves", "maple_sapling",
                "fallen_maple_leaves")), "the nine original block ids are unchanged");
        List<String> allBlocks = new ArrayList<>(TerraIds.BLOCKS);
        allBlocks.addAll(TerraIds.SIGN_BLOCKS);
        List<String> allItems = new ArrayList<>(TerraIds.BLOCKS);
        allItems.addAll(TerraIds.SIGN_ITEMS);
        List<String> itemModels = new ArrayList<>(allItems);
        itemModels.addAll(TerraIds.ITEMS);
        check(Set.copyOf(itemModels).size() == allItems.size() + TerraIds.ITEMS.size(), "plain items are no blocks");
        check(Set.copyOf(allBlocks).size() == TerraIds.BLOCKS.size() + 4 * TerraIds.WOODS.size()
                && Set.copyOf(allItems).size() == TerraIds.BLOCKS.size() + 2 * TerraIds.WOODS.size()
                && allBlocks.containsAll(allItems), "four sign blocks and two sign items per family");
        check(files(ASSETS + "blockstates/").equals(suffixed(allBlocks, ".json")),
                "one block state file per block, no stray file");
        check(files(ASSETS + "models/item/").equals(suffixed(itemModels, ".json")),
                "one item model per item, no stray file");

        Set<String> textures = new TreeSet<>();
        Set<String> usedModels = new TreeSet<>();
        for (String block : TerraIds.BLOCKS) {
            Map<String, Object> state = object(load(ASSETS + "blockstates/" + block + ".json"));
            Map<String, List<String>> properties = properties(block);
            List<String> models = new ArrayList<>();
            if (properties == null) {
                check(state.keySet().equals(Set.of("multipart")), "multipart block state of " + block);
                List<Object> parts = list(state.get("multipart"));
                check(parts.size() == 5, "fence post and four sides: " + block);
                Set<String> sides = new TreeSet<>();
                for (Object part : parts) {
                    Map<String, Object> entry = object(part);
                    check(object(entry.get("apply")).get("model") instanceof String, "multipart model of " + block);
                    if (entry.containsKey("when")) {
                        Map<String, Object> when = object(entry.get("when"));
                        check(when.size() == 1 && "true".equals(when.values().iterator().next()),
                                "fence side condition of " + block);
                        sides.addAll(when.keySet());
                    }
                }
                check(sides.equals(Set.of("east", "north", "south", "west")), "four fence sides of " + block);
            } else {
                check(state.keySet().equals(Set.of("variants")), "variant block state of " + block);
                check(object(state.get("variants")).keySet().equals(variantKeys(properties)),
                        "block state variants of " + block);
            }
            strings(state, "model", models);
            check(!models.isEmpty(), "models of " + block);
            for (String model : models) {
                textures.addAll(model(model));
                usedModels.add(model.substring(model.indexOf('/') + 1) + ".json");
            }

            Map<String, Object> item = object(load(ASSETS + "models/item/" + block + ".json"));
            String parent = (String) item.get("parent");
            if ("minecraft:item/generated".equals(parent)) {
                check(item.size() == 2 && object(item.get("textures")).size() == 1, "flat item model of " + block);
                textures.add(texture((String) object(item.get("textures")).get("layer0")));
            } else {
                // Fences and buttons have a dedicated inventory model, trapdoors show their bottom model.
                String suffix = isAny(block, TerraIds.Wood::fence) || isAny(block, TerraIds.Wood::button)
                        ? "_inventory" : isAny(block, TerraIds.Wood::trapdoor) ? "_bottom" : "";
                check(TerraIds.id("block/" + block + suffix).equals(parent) && item.size() == 1,
                        "item model parent of " + block);
                textures.addAll(model(parent));
                usedModels.add(block + suffix + ".json");
            }
        }
        signAssets(textures, usedModels);
        for (String item : TerraIds.ITEMS) {
            check(object(load(ASSETS + "models/item/" + item + ".json")).equals(Map.of("parent",
                    "minecraft:item/generated", "textures", Map.of("layer0", TerraIds.id("item/" + item)))),
                    "flat item model of " + item);
            textures.add(texture(TerraIds.id("item/" + item)));
        }
        for (TerraIds.Wood wood : TerraIds.WOODS) {
            check("minecraft:item/generated".equals(object(load(ASSETS + "models/item/" + wood.door() + ".json"))
                    .get("parent")), "door item is a flat icon: " + wood.door());
        }
        check(files(ASSETS + "models/block/").equals(usedModels), "every block model file is used: "
                + files(ASSETS + "models/block/") + " vs " + usedModels);
        for (String leaves : TerraIds.LEAVES) {
            check("minecraft:block/leaves".equals(object(load(ASSETS + "models/block/" + leaves + ".json"))
                    .get("parent")), "leaves parent of " + leaves);
        }
        Set<String> textureFiles = new TreeSet<>();
        for (String folder : List.of("block", "item")) {
            for (String file : files(ASSETS + "textures/" + folder + "/")) {
                textureFiles.add(ASSETS + "textures/" + folder + "/" + file);
            }
        }
        check(textures.equals(textureFiles), "every texture file is used and every reference exists: "
                + textureFiles + " vs " + textures);
        // One texture per plant and stone, a second one for the upper half of a double plant.
        // Lichen stone has three textures; cave plants, clusters and plain items one each; the three citrine
        // clusters share one facet texture.
        // River pebbles: one block texture for the stones and a flat item icon.
        check(textures.size() == 14 + 11 + 11 + 11 + 2 * TerraIds.WOODS.size() + TerraIds.PLANTS.size()
                + TerraIds.DOUBLE_PLANTS.size() + TerraIds.STONES.size() + TerraIds.LICHEN_STONE_MODELS.size() - 1
                + TerraIds.CAVE_PLANTS.size() + TerraIds.CLUSTERS.size() + 1 + TerraIds.ITEMS.size()
                + 2 * TerraIds.PEBBLES.size(),
                "14 maple, 11 redwood, 11 larch and 11 alder textures, two sign icons per family, plants and stones: "
                        + textures.size());
        for (String texture : textures) png(texture, 16, 16);
    }

    /** Checks the PNG header: 8-bit RGBA of the given size. Pixels are not decoded. */
    private static void png(String texture, int width, int height) throws IOException {
        byte[] png = bytes(texture);
        check(png.length > 33 && (png[0] & 255) == 0x89 && png[1] == 'P' && png[2] == 'N' && png[3] == 'G'
                && png[12] == 'I' && png[13] == 'H' && png[14] == 'D' && png[15] == 'R', "PNG header " + texture);
        check(int32(png, 16) == width && int32(png, 20) == height, width + "x" + height + " texture " + texture);
        check(png[24] == 8 && png[25] == 6, "8-bit RGBA texture " + texture);
    }

    /**
     * Signs are drawn by the vanilla block entity renderer: the block models only name the break particle,
     * the wall blocks reuse the model of their standing or ceiling block, and the renderer textures live
     * where Fabric's sign mixins look for a namespaced wood type {@code jonacraft_terra:<wood>}:
     * {@code textures/entity/signs/<wood>.png}, {@code textures/entity/signs/hanging/<wood>.png} (both in
     * the 64x32 layout of the vanilla models) and {@code textures/gui/hanging_signs/<wood>.png} (16x16).
     */
    private static void signAssets(Set<String> textures, Set<String> usedModels) throws IOException {
        Set<String> woods = new TreeSet<>();
        for (TerraIds.Wood wood : TerraIds.WOODS) {
            woods.add(wood.name() + ".png");
            check(wood.signBlocks().equals(List.of(wood.name() + "_sign", wood.name() + "_wall_sign",
                    wood.name() + "_hanging_sign", wood.name() + "_wall_hanging_sign")), "vanilla sign naming");
            check(wood.signItems().equals(List.of(wood.sign(), wood.hangingSign())), "sign items of " + wood.name());
            Map<String, String> modelOf = Map.of(wood.sign(), wood.sign(), wood.wallSign(), wood.sign(),
                    wood.hangingSign(), wood.hangingSign(), wood.wallHangingSign(), wood.hangingSign());
            for (String block : wood.signBlocks()) {
                // One variant for every state: rotation, facing, attached and waterlogged do not change the model.
                check(object(load(ASSETS + "blockstates/" + block + ".json")).equals(Map.of("variants",
                        Map.of("", Map.of("model", TerraIds.id("block/" + modelOf.get(block)))))),
                        "sign block state of " + block);
            }
            Map<String, String> particleOf = Map.of(wood.sign(), wood.planks(), wood.hangingSign(), wood.strippedLog());
            for (String item : wood.signItems()) {
                String particle = TerraIds.id("block/" + particleOf.get(item));
                check(object(load(ASSETS + "models/block/" + item + ".json")).equals(Map.of("textures",
                        Map.of("particle", particle))), "particle-only sign model of " + item);
                textures.add(texture(particle));
                usedModels.add(item + ".json");
                check(object(load(ASSETS + "models/item/" + item + ".json")).equals(Map.of("parent",
                        "minecraft:item/generated", "textures", Map.of("layer0", TerraIds.id("item/" + item)))),
                        "flat sign item model of " + item);
                textures.add(texture(TerraIds.id("item/" + item)));
            }
        }
        String entity = ASSETS + "textures/entity/signs/";
        String gui = ASSETS + "textures/gui/hanging_signs/";
        check(files(entity).equals(woods), "one sign texture per family");
        check(files(entity + "hanging/").equals(woods), "one hanging sign texture per family");
        check(files(gui).equals(woods), "one hanging sign edit screen texture per family");
        for (String wood : woods) {
            png(entity + wood, 64, 32);
            png(entity + "hanging/" + wood, 64, 32);
            png(gui + wood, 16, 16);
        }
    }

    /**
     * The two built-in resource packs that redraw the vanilla sign textures. The default pack covers all
     * eleven vanilla woods, with spruce, dark oak, mangrove and crimson as dark as their planks; the optional
     * light pack holds lighter boards for exactly those four.
     */
    private static void vanillaSignPack() throws IOException {
        List<String> woods = TerraIds.VANILLA_SIGN_WOODS;
        check(woods.equals(List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry",
                "bamboo", "crimson", "warped")), "the eleven vanilla 1.21.1 sign woods");
        for (TerraIds.Wood own : TerraIds.WOODS) check(!woods.contains(own.name()), "own wood is not vanilla");
        List<String> dark = TerraIds.DARK_SIGN_WOODS;
        check(dark.equals(List.of("spruce", "dark_oak", "mangrove", "crimson")) && woods.containsAll(dark),
                "the four dark woods");
        check(TerraIds.SIGN_PACK_NAME_KEY.equals("pack.jonacraft_terra.signs")
                && TerraIds.SIGN_PACK_LIGHT_NAME_KEY.equals("pack.jonacraft_terra.signs_light")
                && !TerraIds.SIGN_PACK.equals(TerraIds.SIGN_PACK_LIGHT), "pack ids and name keys");
        String client = (String) list(object(object(load("fabric.mod.json")).get("entrypoints")).get("client")).get(0);
        String clientClass = new String(bytes(client.replace('.', '/') + ".class"), StandardCharsets.ISO_8859_1);
        check(clientClass.contains("registerBuiltinResourcePack") && clientClass.contains("DEFAULT_ENABLED")
                && clientClass.contains("NORMAL") && !clientClass.contains("ALWAYS_ENABLED"),
                "packs are registered by the client entrypoint: one enabled by default, one optional");

        // Black text on a board of relative luminance L has the WCAG contrast (L + 0.05) / 0.05. 3:1, the
        // WCAG minimum for large or bold text (sign glyphs are bold pixel letters), needs L >= 0.10. The light
        // pack must reach it. The default pack follows the planks instead: its dark woods are reported, and
        // only a floor of 0.02 (1.4:1, a board that is not simply black) is enforced.
        Map<String, Double> standard = signPack(TerraIds.SIGN_PACK, TerraIds.SIGN_PACK_NAME_KEY, woods, 0.02);
        Map<String, Double> light = signPack(TerraIds.SIGN_PACK_LIGHT, TerraIds.SIGN_PACK_LIGHT_NAME_KEY, dark, 0.10);
        check(standard.size() == 11 && light.size() == 4, "55 and 20 pack textures measured");
        for (String wood : woods) {
            double board = standard.get(wood);
            if (dark.contains(wood)) {
                check(board < light.get(wood), "light pack is lighter for " + wood);
                System.out.printf(java.util.Locale.ROOT, "Sign board %s: default luminance %.3f = %.2f:1 against"
                        + " black text, light pack %.3f = %.2f:1%n", wood, board, (board + 0.05) / 0.05,
                        light.get(wood), (light.get(wood) + 0.05) / 0.05);
            } else {
                check(board >= 0.10, "board of " + wood + " carries black text at 3:1 or better: " + board);
            }
        }
    }

    /**
     * Checks one sign pack: metadata, exactly five textures per wood with the sizes the vanilla sign models
     * and edit screen expect, opaque boards. Returns the lowest board luminance per wood.
     */
    private static Map<String, Double> signPack(String id, String nameKey, List<String> woods, double floor)
            throws IOException {
        String pack = "resourcepacks/" + id + "/";
        check(id.matches("[a-z_]+") && files(pack).equals(Set.of("pack.mcmeta")), "pack root holds only pack.mcmeta");
        Map<String, Object> meta = object(load(pack + "pack.mcmeta"));
        Map<String, Object> info = object(meta.get("pack"));
        // 34 is pack_version.resource in version.json of the 1.21.1 jar.
        check(meta.size() == 1 && info.size() == 2 && number(info, "pack_format") == 34, "resource pack format 34");
        Map<String, Object> description = object(info.get("description"));
        check((nameKey + ".description").equals(description.get("translate"))
                && description.get("fallback") instanceof String text && !text.isBlank(), "pack description " + id);

        String textures = pack + "assets/minecraft/textures/";
        Set<String> items = new TreeSet<>(suffixed(woods, "_sign.png"));
        items.addAll(suffixed(woods, "_hanging_sign.png"));
        check(files(textures + "entity/signs/").equals(suffixed(woods, ".png")), "pack sign textures " + id);
        check(files(textures + "entity/signs/hanging/").equals(suffixed(woods, ".png")), "pack hanging signs " + id);
        check(files(textures + "gui/hanging_signs/").equals(suffixed(woods, ".png")), "pack edit screens " + id);
        check(files(textures + "item/").equals(items), "pack item icons " + id);
        for (String name : List.of("assets/", "assets/minecraft/", "assets/minecraft/textures/",
                "assets/minecraft/textures/entity/", "assets/minecraft/textures/gui/")) {
            check(files(pack + name).isEmpty(), "no stray pack file in " + id + " " + name);
        }
        Map<String, Double> lowest = new LinkedHashMap<>();
        for (String wood : woods) {
            png(textures + "entity/signs/" + wood + ".png", 64, 32);
            png(textures + "entity/signs/hanging/" + wood + ".png", 64, 32);
            png(textures + "gui/hanging_signs/" + wood + ".png", 16, 16);
            png(textures + "item/" + wood + "_sign.png", 16, 16);
            png(textures + "item/" + wood + "_hanging_sign.png", 16, 16);
            // Board faces inside their one pixel frame: sign front and back (box 24x12x2 at 0,0), hanging
            // board front and back (box 14x10x2 at 0,12), edit screen board (14x10 at 1,6).
            double[] boards = {
                    boardLuminance(textures + "entity/signs/" + wood + ".png", 3, 3, 22, 10),
                    boardLuminance(textures + "entity/signs/" + wood + ".png", 29, 3, 22, 10),
                    boardLuminance(textures + "entity/signs/hanging/" + wood + ".png", 3, 15, 12, 8),
                    boardLuminance(textures + "entity/signs/hanging/" + wood + ".png", 19, 15, 12, 8),
                    boardLuminance(textures + "gui/hanging_signs/" + wood + ".png", 2, 7, 12, 8)};
            double darkest = 1;
            for (double board : boards) {
                check(board >= floor && board < 0.9, "board luminance of " + wood + " in " + id + ": " + board);
                darkest = Math.min(darkest, board);
            }
            lowest.put(wood, darkest);
        }
        return lowest;
    }

    /** Average relative luminance (sRGB, 0 black to 1 white) of an opaque rectangle of a PNG. */
    private static double boardLuminance(String path, int x0, int y0, int width, int height) throws IOException {
        java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes(path)));
        check(image != null, "PNG decodes: " + path);
        double sum = 0;
        for (int y = y0; y < y0 + height; y++) {
            for (int x = x0; x < x0 + width; x++) {
                int argb = image.getRGB(x, y);
                if ((argb >>> 24) != 255) throw new AssertionError("Transparent board pixel in " + path);
                sum += 0.2126 * linear(argb >> 16 & 255) + 0.7152 * linear(argb >> 8 & 255)
                        + 0.0722 * linear(argb & 255);
            }
        }
        checks++;
        return sum / (width * height);
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static boolean isAny(String block, java.util.function.Function<TerraIds.Wood, String> member) {
        return TerraIds.WOODS.stream().anyMatch(wood -> member.apply(wood).equals(block));
    }

    private static Set<String> suffixed(List<String> names, String suffix) {
        Set<String> out = new TreeSet<>();
        for (String name : names) out.add(name + suffix);
        return out;
    }

    /** File names directly inside a resource folder (the test resources are plain directories). */
    private static Set<String> files(String folder) throws IOException {
        java.net.URL url = WorldgenDataSelfTest.class.getClassLoader().getResource(folder);
        if (url == null || !"file".equals(url.getProtocol())) throw new AssertionError("No folder: " + folder);
        try (java.util.stream.Stream<java.nio.file.Path> stream
                = java.nio.file.Files.list(java.nio.file.Path.of(url.toURI()))) {
            Set<String> names = new TreeSet<>();
            stream.filter(java.nio.file.Files::isRegularFile).forEach(path -> names.add(path.getFileName().toString()));
            checks++;
            return names;
        } catch (java.net.URISyntaxException e) {
            throw new AssertionError(e);
        }
    }

    /** Checks one of our block models and returns the texture files it uses. */
    private static Set<String> model(String id) throws IOException {
        check(id.startsWith("jonacraft_terra:block/"), "own block model: " + id);
        Map<String, Object> model = object(load(ASSETS + "models/" + id.substring(id.indexOf(':') + 1) + ".json"));
        check(model.get("parent") instanceof String parent && parent.startsWith("minecraft:block/"),
                "vanilla parent of " + id);
        Set<String> files = new TreeSet<>();
        for (Object value : object(model.get("textures")).values()) {
            String reference = (String) value;
            if (!reference.startsWith("#")) files.add(texture(reference));
        }
        check(!files.isEmpty(), "model uses a texture: " + id);
        return files;
    }

    private static String texture(String id) {
        check(id != null && id.matches("jonacraft_terra:(block|item)/[a-z_]+"), "own texture id: " + id);
        String path = ASSETS + "textures/" + id.substring(id.indexOf(':') + 1) + ".png";
        check(exists(path), "texture file " + path);
        return path;
    }

    // ---- blocks: loot, recipes, tags

    private static void lootRecipesAndTags() throws IOException {
        String loot = "data/jonacraft_terra/loot_table/blocks/";
        List<String> lootBlocks = new ArrayList<>(TerraIds.BLOCKS);
        // Wall signs have a table of their own that drops the sign item (dropsLike is not usable, see WoodFamily).
        lootBlocks.addAll(TerraIds.SIGN_BLOCKS);
        check(files(loot).equals(suffixed(lootBlocks, ".json")), "one loot table per block, no stray file");
        Set<String> recipes = new TreeSet<>();
        List<String> logTags = new ArrayList<>();
        List<String> logs = new ArrayList<>();
        for (TerraIds.Wood wood : TerraIds.WOODS) {
            for (String block : wood.blocks()) {
                Map<String, Object> table = object(load(loot + block + ".json"));
                check("minecraft:block".equals(table.get("type")), "loot type of " + block);
                check(TerraIds.id("blocks/" + block).equals(table.get("random_sequence")), "loot sequence of " + block);
                check(table.size() == 3 && list(table.get("pools")).size() == (wood.leaves().contains(block) ? 2 : 1),
                        "loot pools of " + block);
                List<String> drops = new ArrayList<>();
                strings(table.get("pools"), "name", drops);
                List<String> expected = wood.leaves().contains(block)
                        ? List.of(TerraIds.id(block), TerraIds.id(wood.sapling()), "minecraft:stick")
                        : List.of(TerraIds.id(block));
                check(drops.equals(expected), "drops of " + block + ": " + drops);
            }
            // A door is two blocks but must drop one item: only the lower half drops.
            Map<String, Object> doorEntry = object(list(object(list(object(load(loot + wood.door() + ".json"))
                    .get("pools")).get(0)).get("entries")).get(0));
            check(list(doorEntry.get("conditions")).equals(List.of(Map.of("block", TerraIds.id(wood.door()),
                    "condition", "minecraft:block_state_property", "properties", Map.of("half", "lower")))),
                    "door drops from the lower half only");
            // A double slab drops two slabs.
            Map<String, Object> slabEntry = object(list(object(list(object(load(loot + wood.slab() + ".json"))
                    .get("pools")).get(0)).get("entries")).get(0));
            Map<String, Object> setCount = object(list(slabEntry.get("functions")).get(0));
            check("minecraft:set_count".equals(setCount.get("function")) && number(setCount, "count") == 2
                    && list(setCount.get("conditions")).equals(List.of(Map.of("block", TerraIds.id(wood.slab()),
                    "condition", "minecraft:block_state_property", "properties", Map.of("type", "double")))),
                    "double slab drops two");

            Map<String, String> signDrops = Map.of(wood.sign(), wood.sign(), wood.wallSign(), wood.sign(),
                    wood.hangingSign(), wood.hangingSign(), wood.wallHangingSign(), wood.hangingSign());
            for (String sign : wood.signBlocks()) {
                check(object(load(loot + sign + ".json")).equals(Map.of("type", "minecraft:block",
                        "random_sequence", TerraIds.id("blocks/" + sign), "pools", List.of(Map.of(
                                "bonus_rolls", 0.0, "rolls", 1.0,
                                "conditions", List.of(Map.of("condition", "minecraft:survives_explosion")),
                                "entries", List.of(Map.of("type", "minecraft:item",
                                        "name", TerraIds.id(signDrops.get(sign)))))))),
                        "sign block drops its sign item: " + sign);
            }

            Map<String, String> planks = Map.of("item", TerraIds.id(wood.planks()));
            Map<String, String> stick = Map.of("item", "minecraft:stick");
            shaped(wood.sign(), 3, List.of("###", "###", " X "), Map.of("#", planks, "X", stick), recipes);
            shaped(wood.hangingSign(), 6, List.of("X X", "###", "###"), Map.of("#",
                    Map.of("item", TerraIds.id(wood.strippedLog())), "X", Map.of("item", "minecraft:chain")), recipes);
            Map<String, Object> fromLogs = recipe(wood.planks(), 4, recipes);
            check("minecraft:crafting_shapeless".equals(fromLogs.get("type")) && list(fromLogs.get("ingredients"))
                    .equals(List.of(Map.of("tag", TerraIds.id(wood.logsTag())))), "planks from any log of the family");
            shaped(wood.wood(), 3, List.of("##", "##"), Map.of("#", Map.of("item", TerraIds.id(wood.log()))), recipes);
            shaped(wood.strippedWood(), 3, List.of("##", "##"),
                    Map.of("#", Map.of("item", TerraIds.id(wood.strippedLog()))), recipes);
            shaped(wood.stairs(), 4, List.of("#  ", "## ", "###"), Map.of("#", planks), recipes);
            shaped(wood.slab(), 6, List.of("###"), Map.of("#", planks), recipes);
            shaped(wood.fence(), 3, List.of("W#W", "W#W"), Map.of("W", planks, "#", stick), recipes);
            shaped(wood.fenceGate(), 1, List.of("#W#", "#W#"), Map.of("W", planks, "#", stick), recipes);
            shaped(wood.door(), 3, List.of("##", "##", "##"), Map.of("#", planks), recipes);
            shaped(wood.trapdoor(), 2, List.of("###", "###"), Map.of("#", planks), recipes);
            shaped(wood.pressurePlate(), 1, List.of("##"), Map.of("#", planks), recipes);
            Map<String, Object> button = recipe(wood.button(), 1, recipes);
            check("minecraft:crafting_shapeless".equals(button.get("type"))
                    && list(button.get("ingredients")).equals(List.of(planks)), "button from one plank");

            List<String> family = wood.pillars().stream().map(TerraIds::id).toList();
            for (String kind : List.of("block", "item")) {
                check(tag("jonacraft_terra", kind, wood.logsTag()).equals(family), kind + " tag " + wood.logsTag());
            }
            logTags.add("#" + TerraIds.id(wood.logsTag()));
            logs.addAll(family);
        }
        for (Map.Entry<String, String> dye : TerraIds.DYES.entrySet()) {
            String name = dye.getValue() + "_dye_from_" + dye.getKey();
            check(object(load("data/jonacraft_terra/recipe/" + name + ".json")).equals(Map.of(
                    "type", "minecraft:crafting_shapeless", "category", "misc", "group", dye.getValue() + "_dye",
                    "ingredients", List.of(Map.of("item", TerraIds.id(dye.getKey()))),
                    "result", Map.of("count", 1.0, "id", "minecraft:" + dye.getValue() + "_dye"))),
                    "dye recipe " + name);
            recipes.add(name + ".json");
        }
        recipes.addAll(List.of("crystal_block.json", "crystal_lamp.json", "glowcap_stew.json", "citrine_block.json",
                "cobblestone_from_river_pebbles.json"));
        check(files("data/jonacraft_terra/recipe/").equals(recipes), "no stray recipe file");
        check(files("data/jonacraft_terra/tags/block/").equals(files("data/jonacraft_terra/tags/item/"))
                && files("data/jonacraft_terra/tags/item/").size() == TerraIds.WOODS.size(), "one log tag per family");

        List<String> leaves = TerraIds.LEAVES.stream().map(TerraIds::id).toList();
        for (String kind : List.of("block", "item")) {
            // Leaf decay measures the distance to blocks in minecraft:logs. Furnace fuel comes from these item tags.
            check(tag("minecraft", kind, "logs").equals(logs), kind + " tag logs");
            check(tag("minecraft", kind, "logs_that_burn").equals(logs), kind + " tag logs_that_burn");
            check(tag("minecraft", kind, "leaves").equals(leaves), kind + " tag leaves");
            check(tag("minecraft", kind, "saplings").equals(TerraIds.SAPLINGS.stream().map(TerraIds::id).toList()),
                    kind + " tag saplings");
            memberTag(kind, "planks", TerraIds.Wood::planks);
            memberTag(kind, "wooden_stairs", TerraIds.Wood::stairs);
            memberTag(kind, "wooden_slabs", TerraIds.Wood::slab);
            memberTag(kind, "wooden_fences", TerraIds.Wood::fence);
            memberTag(kind, "fence_gates", TerraIds.Wood::fenceGate);
            memberTag(kind, "wooden_doors", TerraIds.Wood::door);
            memberTag(kind, "wooden_trapdoors", TerraIds.Wood::trapdoor);
            memberTag(kind, "wooden_pressure_plates", TerraIds.Wood::pressurePlate);
            memberTag(kind, "wooden_buttons", TerraIds.Wood::button);
        }
        // Vanilla composes block tag signs from standing_signs and wall_signs, all_hanging_signs from the two
        // hanging tags, and lists both in mineable/axe and wall_post_override; only the leaf tags are extended.
        memberTag("block", "standing_signs", TerraIds.Wood::sign);
        memberTag("block", "wall_signs", TerraIds.Wood::wallSign);
        memberTag("block", "ceiling_hanging_signs", TerraIds.Wood::hangingSign);
        memberTag("block", "wall_hanging_signs", TerraIds.Wood::wallHangingSign);
        // Item tags: also what makes signs furnace fuel and lets hanging signs be recognised by vanilla.
        memberTag("item", "signs", TerraIds.Wood::sign);
        memberTag("item", "hanging_signs", TerraIds.Wood::hangingSign);
        for (String composed : List.of("signs", "all_signs", "all_hanging_signs")) {
            check(!files("data/minecraft/tags/block/").contains(composed + ".json"),
                    "composed tag left to vanilla: " + composed);
        }
        check(files("data/minecraft/tags/item/").size() == 16, "sixteen vanilla item tags extended");
        // 23rd: features_cannot_replace lists the citrine clusters (CrystalGrottoSelfTest checks its content).
        check(files("data/minecraft/tags/block/").size() == 23, "23 vanilla block tags extended");
        for (String raw : List.of("logs", "logs_that_burn")) {
            check(list(object(load("data/minecraft/tags/item/" + raw + ".json")).get("values")).equals(logTags),
                    raw + " lists the family tags");
        }
        List<String> axe = tag("minecraft", "block", "mineable/axe");
        List<String> wooden = new ArrayList<>();
        for (TerraIds.Wood wood : TerraIds.WOODS) wood.woodBlocks().forEach(path -> wooden.add(TerraIds.id(path)));
        check(Set.copyOf(axe).equals(Set.copyOf(wooden)), "axe tag holds every wood block");
        List<String> extras = new ArrayList<>();
        for (TerraIds.Wood wood : TerraIds.WOODS) wood.extras().forEach(path -> extras.add(TerraIds.id(path)));
        String litter = TerraIds.id(TerraIds.FALLEN_MAPLE_LEAVES);
        check(extras.equals(List.of(litter)), "leaf litter is the only extra block");
        check(tag("minecraft", "block", "mineable/hoe").containsAll(leaves)
                && tag("minecraft", "block", "mineable/hoe").contains(litter), "hoe tag");
        check(tag("minecraft", "block", "overworld_natural_logs").equals(TerraIds.WOODS.stream()
                .map(wood -> TerraIds.id(wood.log())).toList()), "natural logs tag");
        // Trees and saplings must be able to grow through the leaf litter.
        List<String> growThrough = new ArrayList<>(List.of(litter));
        for (String plant : TerraIds.SHEARED) growThrough.add(TerraIds.id(plant));
        List<String> sword = new ArrayList<>(growThrough);
        sword.add(TerraIds.id(TerraIds.MOUNTAIN_HEATHER));
        for (String plant : TerraIds.FLOWERS) growThrough.add(TerraIds.id(plant));
        growThrough.add(TerraIds.id(TerraIds.MOUNTAIN_HEATHER));
        check(tag("minecraft", "block", "replaceable_by_trees").equals(growThrough), "replaceable_by_trees tag");
        check(tag("minecraft", "block", "sword_efficient").equals(sword), "sword_efficient tag");
    }

    /** Alpine plants and stones: models, loot and the vanilla tags that give them their behaviour. */
    private static void plantAssetsAndData() throws IOException {
        List<String> allPlants = new ArrayList<>(TerraIds.PLANTS);
        allPlants.addAll(TerraIds.CAVE_PLANTS);
        check(TerraIds.PLANTS.containsAll(TerraIds.FLOWERS) && allPlants.containsAll(TerraIds.DOUBLE_PLANTS)
                && TerraIds.FLOWERS.size() >= 3 && allPlants.containsAll(TerraIds.DYES.keySet()),
                "plant id lists");
        String loot = "data/jonacraft_terra/loot_table/blocks/";
        Map<String, Object> shears = Map.of("condition", "minecraft:match_tool", "predicate",
                Map.of("items", "minecraft:shears"));
        for (String plant : TerraIds.PLANTS) {
            boolean tall = TerraIds.DOUBLE_PLANTS.contains(plant);
            for (String model : tall ? List.of(plant + "_bottom", plant + "_top") : List.of(plant)) {
                check(object(load(ASSETS + "models/block/" + model + ".json")).equals(Map.of("parent",
                        "minecraft:block/cross", "textures", Map.of("cross", TerraIds.id("block/" + model)))),
                        "untinted cross model " + model);
            }
            check(object(load(ASSETS + "models/item/" + plant + ".json")).equals(Map.of("parent",
                    "minecraft:item/generated", "textures", Map.of("layer0",
                            TerraIds.id("block/" + plant + (tall ? "_top" : ""))))), "flat plant item " + plant);
            Map<String, Object> table = object(load(loot + plant + ".json"));
            check("minecraft:block".equals(table.get("type")) && table.size() == 3
                    && TerraIds.id("blocks/" + plant).equals(table.get("random_sequence")), "loot table of " + plant);
            List<String> drops = new ArrayList<>();
            strings(table.get("pools"), "name", drops);
            boolean grass = TerraIds.SHEARED.contains(plant);
            // Sheared plants drop only to shears; a double plant has one pool per half and drops the short form.
            String drop = tall ? TerraIds.SHORT_FORMS.get(plant) : plant;
            check(Set.copyOf(drops).equals(Set.of(TerraIds.id(drop)))
                    && drops.size() == (tall ? 2 : 1), "drops of " + plant + ": " + drops);
            for (Object pool : list(table.get("pools"))) {
                check(list(object(pool).get("conditions")).contains(shears) == grass, "shears rule of " + plant);
            }
            if (tall) {
                List<String> halves = new ArrayList<>();
                strings(table.get("pools"), "half", halves);
                check(halves.equals(List.of("lower", "upper", "upper", "lower")), "each half checks the other: " + plant);
            }
        }
        for (String stone : TerraIds.STONES) {
            List<String> drops = new ArrayList<>();
            strings(object(load(loot + stone + ".json")).get("pools"), "name", drops);
            check(drops.equals(List.of(TerraIds.id(stone))), "stone drops itself: " + stone);
        }
        List<String> cubes = new ArrayList<>(TerraIds.STONES);
        cubes.addAll(TerraIds.LICHEN_STONE_MODELS);
        for (String cube : cubes) {
            check(object(load(ASSETS + "models/block/" + cube + ".json")).equals(Map.of("parent",
                    "minecraft:block/cube_all", "textures", Map.of("all", TerraIds.id("block/" + cube)))),
                    "cube model of " + cube);
        }
        // Lichen stone: every model with all four rotations of the top face, chosen by weight.
        List<Object> lichen = list(object(object(load(ASSETS + "blockstates/lichen_stone.json")).get("variants")).get(""));
        Set<String> lichenModels = new TreeSet<>();
        for (Object variant : lichen) {
            Map<String, Object> entry = object(variant);
            lichenModels.add((String) entry.get("model"));
            check(number(entry, "weight") >= 1 && (!entry.containsKey("y") || List.of(90.0, 180.0, 270.0)
                    .contains(entry.get("y"))), "lichen stone variant");
        }
        check(lichen.size() == 4 * TerraIds.LICHEN_STONE_MODELS.size() && lichenModels.equals(Set.copyOf(
                TerraIds.LICHEN_STONE_MODELS.stream().map(name -> TerraIds.id("block/" + name)).toList())),
                "lichen stone variants");
        List<String> flowers = TerraIds.FLOWERS.stream().map(TerraIds::id).toList();
        // small_flowers is part of vanilla flowers (bees, enderman_holdable) and of the suspicious stew recipe.
        check(tag("minecraft", "block", "small_flowers").equals(flowers), "block tag small_flowers");
        check(tag("minecraft", "item", "small_flowers").equals(flowers), "item tag small_flowers");
        check(tag("minecraft", "block", "replaceable").equals(List.of(TerraIds.id(TerraIds.ALPINE_GRASS),
                TerraIds.id(TerraIds.TALL_ALPINE_GRASS), TerraIds.id(TerraIds.SEDGE))), "replaceable grasses");
        check(TerraIds.SHEARED.equals(List.of(TerraIds.ALPINE_GRASS, TerraIds.TALL_ALPINE_GRASS, TerraIds.SEDGE)),
                "grasses that drop only to shears");
        List<String> pickaxe = new ArrayList<>(TerraIds.STONES);
        pickaxe.addAll(TerraIds.CLUSTERS);
        pickaxe.addAll(TerraIds.CITRINE_CLUSTERS);
        pickaxe.addAll(TerraIds.PEBBLES);
        check(tag("minecraft", "block", "mineable/pickaxe").equals(pickaxe.stream().map(TerraIds::id).toList()),
                "pickaxe tag");
        check(TerraIds.BLOCKS.containsAll(TerraIds.PLANTS) && TerraIds.BLOCKS.containsAll(TerraIds.STONES),
                "plants and stones are registered blocks");
        riverPebbles();
    }

    /**
     * River pebbles: one to three stones per block (three models, four rotations each, the same for dry and
     * waterlogged), dropping one pebble per stone; four pebbles make a cobblestone.
     */
    private static void riverPebbles() throws IOException {
        String pebbles = TerraIds.RIVER_PEBBLES;
        check(TerraIds.PEBBLES.equals(List.of(pebbles)) && TerraIds.BLOCKS.contains(pebbles), "pebble ids");
        Map<String, Object> variants = object(object(load(ASSETS + "blockstates/" + pebbles + ".json")).get("variants"));
        for (int n = 1; n <= 3; n++) {
            String model = TerraIds.id("block/" + pebbles + "_" + n);
            for (String water : List.of("false", "true")) {
                List<Object> options = list(variants.get("pebbles=" + n + ",waterlogged=" + water));
                Set<Double> turns = new TreeSet<>();
                for (Object option : options) {
                    Map<String, Object> entry = object(option);
                    check(model.equals(entry.get("model")), "pebble model for count " + n);
                    turns.add(entry.containsKey("y") ? number(entry, "y") : 0.0);
                }
                check(options.size() == 4 && turns.equals(Set.of(0.0, 90.0, 180.0, 270.0)), "four pebble rotations");
            }
            Map<String, Object> block = object(load(ASSETS + "models/block/" + pebbles + "_" + n + ".json"));
            List<Object> elements = list(block.get("elements"));
            check(elements.size() == 2 * n, "two boxes (body and rounded top) per stone: " + n);
            for (Object element : elements) {
                List<Object> from = list(object(element).get("from"));
                List<Object> to = list(object(element).get("to"));
                for (int axis = 0; axis < 3; axis++) {
                    double a = ((Number) from.get(axis)).doubleValue(), b = ((Number) to.get(axis)).doubleValue();
                    check(a >= 0 && b <= 16 && a < b, "pebble box inside the block");
                }
                check(((Number) to.get(1)).doubleValue() <= 4, "pebbles stay low");
            }
        }
        Map<String, Object> table = object(load("data/jonacraft_terra/loot_table/blocks/" + pebbles + ".json"));
        List<Object> functions = list(object(list(object(list(table.get("pools")).get(0)).get("entries")).get(0))
                .get("functions"));
        for (int n = 2; n <= 3; n++) {
            Map<String, Object> setCount = object(functions.get(n - 2));
            check("minecraft:set_count".equals(setCount.get("function")) && number(setCount, "count") == n
                    && list(setCount.get("conditions")).equals(List.of(Map.of("condition",
                    "minecraft:block_state_property", "block", TerraIds.id(pebbles),
                    "properties", Map.of("pebbles", String.valueOf(n))))), "pebble block drops " + n);
        }
        check(object(load("data/jonacraft_terra/recipe/cobblestone_from_river_pebbles.json")).equals(Map.of(
                "type", "minecraft:crafting_shaped", "category", "building",
                "key", Map.of("#", Map.of("item", TerraIds.id(pebbles))), "pattern", List.of("##", "##"),
                "result", Map.of("count", 1.0, "id", "minecraft:cobblestone"))), "cobblestone from pebbles");
    }

    /** Glowcaps, crystals and the lamp: assets, loot, uses and the bounded underground features of every biome. */
    private static void caveLife() throws IOException {
        String loot = "data/jonacraft_terra/loot_table/blocks/";
        String recipe = "data/jonacraft_terra/recipe/";
        String glowcap = TerraIds.id(TerraIds.GLOWCAP_MUSHROOM);
        String shard = TerraIds.id(TerraIds.CRYSTAL_SHARD);
        check(TerraIds.CAVE_PLANTS.equals(List.of(TerraIds.GLOWCAP_MUSHROOM, TerraIds.TALL_GLOWCAP))
                && TerraIds.DOUBLE_PLANTS.contains(TerraIds.TALL_GLOWCAP) && TerraIds.CLUSTERS.size() == 2
                && TerraIds.STONES.containsAll(List.of(TerraIds.CRYSTAL_BLOCK, TerraIds.CRYSTAL_LAMP))
                && TerraIds.ITEMS.equals(List.of(TerraIds.CRYSTAL_SHARD, TerraIds.GLOWCAP_STEW, TerraIds.CITRINE_SHARD)),
                "cave id lists");
        for (String model : List.of("glowcap_mushroom", "tall_glowcap_bottom", "tall_glowcap_top",
                "blue_crystal_cluster", "violet_crystal_cluster")) {
            check(object(load(ASSETS + "models/block/" + model + ".json")).equals(Map.of("parent",
                    "minecraft:block/cross", "textures", Map.of("cross", TerraIds.id("block/" + model)))),
                    "cross model " + model);
        }
        for (String cluster : TerraIds.CLUSTERS) {
            // The vanilla amethyst cluster rotations: the model points up.
            Map<String, Object> variants = object(object(load(ASSETS + "blockstates/" + cluster + ".json")).get("variants"));
            String model = TerraIds.id("block/" + cluster);
            check(variants.get("facing=up").equals(Map.of("model", model))
                    && variants.get("facing=down").equals(Map.of("model", model, "x", 180.0))
                    && variants.get("facing=north").equals(Map.of("model", model, "x", 90.0))
                    && variants.get("facing=east").equals(Map.of("model", model, "x", 90.0, "y", 90.0))
                    && variants.get("facing=south").equals(Map.of("model", model, "x", 90.0, "y", 180.0))
                    && variants.get("facing=west").equals(Map.of("model", model, "x", 90.0, "y", 270.0)),
                    "cluster rotations of " + cluster);
            // Silk touch keeps the cluster, anything else breaks it into two to four shards.
            Map<String, Object> table = object(load(loot + cluster + ".json"));
            List<Object> children = list(object(list(object(list(table.get("pools")).get(0)).get("entries")).get(0))
                    .get("children"));
            Map<String, Object> whole = object(children.get(0));
            Map<String, Object> broken = object(children.get(1));
            List<String> enchantments = new ArrayList<>();
            strings(whole.get("conditions"), "enchantments", enchantments);
            check(children.size() == 2 && TerraIds.id(cluster).equals(whole.get("name"))
                    && enchantments.equals(List.of("minecraft:silk_touch")), "silk touch drop of " + cluster);
            Map<String, Object> count = object(object(list(broken.get("functions")).get(0)).get("count"));
            check(shard.equals(broken.get("name")) && !broken.containsKey("conditions")
                    && number(count, "min") == 2 && number(count, "max") == 4, "shard drop of " + cluster);
            check(TerraIds.id("blocks/" + cluster).equals(table.get("random_sequence")), "loot sequence " + cluster);
        }
        List<String> drops = new ArrayList<>();
        strings(object(load(loot + "glowcap_mushroom.json")).get("pools"), "name", drops);
        Map<String, Object> tall = object(load(loot + "tall_glowcap.json"));
        strings(tall.get("pools"), "name", drops);
        List<String> halves = new ArrayList<>();
        strings(tall.get("pools"), "half", halves);
        check(drops.equals(List.of(glowcap, TerraIds.id(TerraIds.TALL_GLOWCAP))) && halves.equals(List.of("lower")),
                "glowcaps drop themselves, the tall one once");

        // Uses: shards make the block and, around a glowcap, the lamp; glowcaps make stew and cyan dye.
        check(object(load(recipe + "crystal_block.json")).equals(Map.of("type", "minecraft:crafting_shaped",
                "category", "building", "key", Map.of("#", Map.of("item", shard)), "pattern", List.of("##", "##"),
                "result", Map.of("count", 1.0, "id", TerraIds.id(TerraIds.CRYSTAL_BLOCK)))), "crystal block recipe");
        check(object(load(recipe + "crystal_lamp.json")).equals(Map.of("type", "minecraft:crafting_shaped",
                "category", "building", "key", Map.of("#", Map.of("item", shard), "G", Map.of("item", glowcap)),
                "pattern", List.of(" # ", "#G#", " # "),
                "result", Map.of("count", 1.0, "id", TerraIds.id(TerraIds.CRYSTAL_LAMP)))), "crystal lamp recipe");
        check(object(load(recipe + "glowcap_stew.json")).equals(Map.of("type", "minecraft:crafting_shapeless",
                "category", "misc", "ingredients", List.of(Map.of("item", glowcap), Map.of("item", glowcap),
                        Map.of("item", "minecraft:bowl")),
                "result", Map.of("count", 1.0, "id", TerraIds.id(TerraIds.GLOWCAP_STEW)))), "glowcap stew recipe");
        check("cyan".equals(TerraIds.DYES.get(TerraIds.GLOWCAP_MUSHROOM)), "glowcap dye");

        // Underground decoration: the same three features at the end of step 7 of every biome.
        check(CAVE.size() == 3, "three cave features");
        for (String biome : BIOMES) {
            List<Object> step = list(list(object(load(DATA + "biome/" + biome + ".json")).get("features")).get(7));
            check(step.size() >= CAVE.size() && step.subList(step.size() - CAVE.size(), step.size()).equals(CAVE),
                    "cave features close the underground decoration step of " + biome);
        }
        Set<String> placedStates = new TreeSet<>();
        for (String name : TerraIds.CAVE_FEATURES) {
            Map<String, Object> patch = object(load(DATA + "configured_feature/" + name + ".json"));
            Map<String, Object> config = object(patch.get("config"));
            check("minecraft:random_patch".equals(patch.get("type")) && number(config, "tries") <= 24
                    && number(config, "xz_spread") <= 3 && number(config, "y_spread") <= 1, "small bounded patch " + name);
            List<String> filters = new ArrayList<>();
            strings(object(config.get("feature")).get("placement"), "blocks", filters);
            check(filters.equals(List.of("minecraft:air")), "patch only replaces air: " + name);
            List<String> states = new ArrayList<>();
            strings(config, "Name", states);
            placedStates.addAll(states);
            List<String> facings = new ArrayList<>();
            strings(config, "facing", facings);
            Map<String, Object> placed = placedFeature(TerraIds.id(name));
            check(placementTypes(placed).equals(List.of("minecraft:count", "minecraft:in_square",
                    "minecraft:height_range", "minecraft:environment_scan", "minecraft:random_offset",
                    "minecraft:biome")), "cave placement of " + name);
            List<Object> placement = list(placed.get("placement"));
            check(number(object(placement.get(0)), "count") <= 8, "few attempts per chunk: " + name);
            Map<String, Object> height = object(object(placement.get(1 + 1)).get("height"));
            double low = number(object(height.get("min_inclusive")), "absolute");
            double high = number(object(height.get("max_inclusive")), "absolute");
            Map<String, Object> scan = object(placement.get(3));
            boolean down = "down".equals(scan.get("direction_of_search"));
            check(number(scan, "max_steps") <= 12 && (down || "up".equals(scan.get("direction_of_search")))
                    && number(object(placement.get(4)), "y_spread") == (down ? 1 : -1)
                    && number(object(placement.get(4)), "xz_spread") == 0, "floor or ceiling scan of " + name);
            if (name.startsWith("crystal")) {
                // Deepslate range; a cluster on a floor points up, one under a ceiling points down.
                check(low >= -64 && high <= 0, "crystals in the deepslate range: " + name);
                check(states.size() == 2 && facings.equals(List.of(down ? "up" : "down", down ? "up" : "down")),
                        "cluster facing of " + name);
            } else {
                check(low >= -64 && high <= 48 && down, "glowcaps on cave floors below the surface");
            }
        }
        List<String> expected = new ArrayList<>(TerraIds.CAVE_PLANTS);
        expected.addAll(TerraIds.CLUSTERS);
        check(placedStates.equals(Set.copyOf(expected.stream().map(TerraIds::id).toList())),
                "cave features place every cave plant and cluster: " + placedStates);
    }

    /**
     * Citrine (TERRA.md, Highlands section "Citrine grottos"): three cluster sizes with element models on one facet
     * texture, size-dependent shard drops, the block recipe and the grotto feature placed by code.
     */
    private static void citrine() throws IOException {
        String loot = "data/jonacraft_terra/loot_table/blocks/";
        String shard = TerraIds.id(TerraIds.CITRINE_SHARD);
        String texture = TerraIds.id("block/citrine_crystal");
        check(TerraIds.CITRINE_CLUSTERS.equals(List.of("small_citrine_cluster", "medium_citrine_cluster",
                "large_citrine_cluster")) && TerraIds.STONES.contains(TerraIds.CITRINE_BLOCK)
                && TerraIds.ITEMS.contains(TerraIds.CITRINE_SHARD), "citrine id lists");
        // Shards when broken without silk touch: small 1, medium 1-2, large 2-4.
        double[][] shards = {{1, 1}, {1, 2}, {2, 4}};
        double previousTop = 0;
        for (int size = 0; size < 3; size++) {
            String cluster = TerraIds.CITRINE_CLUSTERS.get(size);
            String model = TerraIds.id("block/" + cluster);
            Map<String, Object> variants = object(object(load(ASSETS + "blockstates/" + cluster + ".json")).get("variants"));
            check(variants.get("facing=up").equals(Map.of("model", model))
                    && variants.get("facing=down").equals(Map.of("model", model, "x", 180.0))
                    && variants.get("facing=north").equals(Map.of("model", model, "x", 90.0))
                    && variants.get("facing=east").equals(Map.of("model", model, "x", 90.0, "y", 90.0))
                    && variants.get("facing=south").equals(Map.of("model", model, "x", 90.0, "y", 180.0))
                    && variants.get("facing=west").equals(Map.of("model", model, "x", 90.0, "y", 270.0)),
                    "cluster rotations of " + cluster);
            Map<String, Object> json = object(load(ASSETS + "models/block/" + cluster + ".json"));
            check("minecraft:block/block".equals(json.get("parent"))
                    && object(json.get("textures")).equals(Map.of("particle", "#crystal", "crystal", texture)),
                    "element model textures of " + cluster);
            List<Object> elements = list(json.get("elements"));
            check(elements.size() >= 6 && elements.size() <= 40, "element count of " + cluster);
            double top = 0;
            for (Object element : elements) {
                Map<String, Object> box = object(element);
                List<Object> from = list(box.get("from"));
                List<Object> to = list(box.get("to"));
                for (int axis = 0; axis < 3; axis++) {
                    double a = ((Number) from.get(axis)).doubleValue();
                    double b = ((Number) to.get(axis)).doubleValue();
                    check(a < b && a >= 0 && b <= 16, "element inside the block: " + cluster);
                }
                top = Math.max(top, ((Number) to.get(1)).doubleValue());
                if (box.containsKey("rotation")) {
                    Map<String, Object> rotation = object(box.get("rotation"));
                    check(List.of(-45.0, -22.5, 0.0, 22.5, 45.0).contains(number(rotation, "angle"))
                            && List.of("x", "y", "z").contains(rotation.get("axis")), "vanilla rotation in " + cluster);
                }
                for (Object face : object(box.get("faces")).values()) {
                    Map<String, Object> entry = object(face);
                    check("#crystal".equals(entry.get("texture")), "face texture variable in " + cluster);
                    for (Object uv : list(entry.get("uv"))) {
                        double value = ((Number) uv).doubleValue();
                        check(value >= 0 && value <= 16, "face uv inside the texture: " + cluster);
                    }
                }
            }
            check(top > previousTop, "each citrine size is taller than the one before: " + cluster + " " + top);
            previousTop = top;

            Map<String, Object> table = object(load(loot + cluster + ".json"));
            List<Object> children = list(object(list(object(list(table.get("pools")).get(0)).get("entries")).get(0))
                    .get("children"));
            Map<String, Object> whole = object(children.get(0));
            Map<String, Object> broken = object(children.get(1));
            List<String> enchantments = new ArrayList<>();
            strings(whole.get("conditions"), "enchantments", enchantments);
            check(children.size() == 2 && TerraIds.id(cluster).equals(whole.get("name"))
                    && enchantments.equals(List.of("minecraft:silk_touch")), "silk touch drop of " + cluster);
            List<Object> functions = list(broken.get("functions"));
            double low = 1;
            double high = 1;
            if (functions.size() == 3) {
                Map<String, Object> count = object(object(functions.get(0)).get("count"));
                low = number(count, "min");
                high = number(count, "max");
            }
            // Fortune like vanilla amethyst clusters: ore_drops bonus after the base count, before explosion decay.
            Map<String, Object> bonus = object(functions.get(functions.size() - 2));
            check(shard.equals(broken.get("name")) && low == shards[size][0] && high == shards[size][1]
                    && "minecraft:apply_bonus".equals(bonus.get("function"))
                    && "minecraft:fortune".equals(bonus.get("enchantment"))
                    && "minecraft:ore_drops".equals(bonus.get("formula"))
                    && "minecraft:explosion_decay".equals(object(functions.get(functions.size() - 1)).get("function")),
                    "shard drop of " + cluster);
            check(TerraIds.id("blocks/" + cluster).equals(table.get("random_sequence")), "loot sequence " + cluster);
        }
        check(object(load("data/jonacraft_terra/recipe/citrine_block.json")).equals(Map.of(
                "type", "minecraft:crafting_shaped", "category", "building", "key", Map.of("#", Map.of("item", shard)),
                "pattern", List.of("##", "##"), "result", Map.of("count", 1.0, "id", TerraIds.id(TerraIds.CITRINE_BLOCK)))),
                "citrine block recipe");

        // The grotto: our feature type with the three sizes, a bounded radius, a few attempts below the surface.
        Map<String, Object> grotto = object(load(DATA + "configured_feature/" + TerraIds.CRYSTAL_FEATURE + ".json"));
        check(TerraIds.id(TerraIds.CRYSTAL_FEATURE_TYPE).equals(grotto.get("type")) && grotto.size() == 2, "grotto type");
        Map<String, Object> config = object(grotto.get("config"));
        check(config.keySet().equals(Set.of("small", "medium", "large", "radius", "tries"))
                && TerraIds.id(TerraIds.CITRINE_CLUSTERS.get(0)).equals(config.get("small"))
                && TerraIds.id(TerraIds.CITRINE_CLUSTERS.get(1)).equals(config.get("medium"))
                && TerraIds.id(TerraIds.CITRINE_CLUSTERS.get(2)).equals(config.get("large")), "grotto blocks");
        // Radius 7 or less keeps every write inside the 3x3 chunk area a feature may touch.
        check(number(config, "radius") >= 1 && number(config, "radius") <= 7
                && number(config, "tries") >= 1 && number(config, "tries") <= 128, "grotto size limits");
        Map<String, Object> placed = placedFeature(TerraIds.id(TerraIds.CRYSTAL_FEATURE));
        check(placementTypes(placed).equals(List.of("minecraft:count", "minecraft:in_square", "minecraft:height_range")),
                "grotto placement");
        List<Object> placement = list(placed.get("placement"));
        check(number(object(placement.get(0)), "count") <= 8, "few grotto attempts per chunk");
        Map<String, Object> height = object(object(placement.get(2)).get("height"));
        check(number(object(height.get("min_inclusive")), "absolute") >= -60
                && number(object(height.get("max_inclusive")), "absolute") <= 48, "grottos below the surface");
    }

    /** The alpine meadow: vanilla meadow lists with our own vegetation and boulders. */
    private static void alpineBiome() throws IOException {
        check(BiomeSelector.ALPINE_MEADOW.equals(ALPINE_BIOME_ID), "alpine selector constant");
        check(BiomeSelector.verticalSlice().ids().contains(ALPINE_BIOME_ID), "alpine id in selector rule table");
        Map<String, Object> biome = object(load(DATA + "biome/alpine_meadow.json"));
        check(biome.keySet().equals(object(load(DATA + "biome/maple_wood.json")).keySet()) && biome.size() == 8,
                "same top-level keys as the maple biome");
        // Cool, but above the 0.15 snow threshold at sea level; snow starts higher up the slopes.
        check(number(biome, "temperature") >= 0.2 && number(biome, "temperature") <= 0.4, "cool temperature");
        check(number(biome, "downfall") >= 0.5 && number(biome, "downfall") <= 0.9, "moist downfall");
        check(Boolean.TRUE.equals(biome.get("has_precipitation")), "has_precipitation");
        Map<String, Object> effects = object(biome.get("effects"));
        check(effects.keySet().equals(Set.of("sky_color", "fog_color", "water_color", "water_fog_color",
                "foliage_color", "grass_color", "mood_sound", "music")), "effect keys");
        for (String key : List.of("sky_color", "fog_color", "water_color", "water_fog_color",
                "foliage_color", "grass_color")) {
            double colour = number(effects, key);
            check(colour == Math.rint(colour) && colour >= 0 && colour <= 0xFFFFFF, "colour " + key);
        }
        int grass = (int) number(effects, "grass_color");
        check((grass >> 8 & 255) > (grass >> 16 & 255) + 30 && (grass >> 8 & 255) > (grass & 255) + 30, "fresh green grass");
        Map<String, Object> spawners = object(biome.get("spawners"));
        check(spawners.size() == 8, "no unknown spawn category");
        for (Object category : spawners.values()) {
            for (Object entry : list(category)) {
                Map<String, Object> spawner = object(entry);
                vanillaId(spawner.get("type"));
                check(number(spawner, "weight") >= 1 && number(spawner, "minCount") >= 1
                        && number(spawner, "minCount") <= number(spawner, "maxCount"), "spawner numbers");
            }
        }
        check(!list(spawners.get("creature")).isEmpty() && !list(spawners.get("monster")).isEmpty(),
                "animals and monsters spawn");
        Map<String, Object> carvers = object(biome.get("carvers"));
        check(carvers.size() == 1, "only the air carver step exists in 1.21.1");
        for (Object carver : list(carvers.get("air"))) vanillaId(carver);
        List<Object> steps = list(biome.get("features"));
        check(steps.size() == 11, "11 feature steps");
        int features = 0;
        for (int step = 0; step < steps.size(); step++) {
            for (Object feature : list(steps.get(step))) {
                if (((String) feature).startsWith("jonacraft_terra:")) {
                    check(step == 2 || step == 7 || step == 9, "own features only decorate: " + feature);
                    placedFeature((String) feature);
                } else {
                    vanillaId(feature);
                }
                features++;
            }
        }
        check(features >= 40, "default ores and springs present");
        check(list(steps.get(2)).equals(List.of("minecraft:amethyst_geode", "jonacraft_terra:lichen_boulder")),
                "boulder step");
        List<Object> vegetation = list(steps.get(9));
        check(vegetation.containsAll(List.of("minecraft:glow_lichen", "jonacraft_terra:patch_tall_alpine_grass",
                "jonacraft_terra:patch_alpine_grass", "jonacraft_terra:alpine_flowers",
                "jonacraft_terra:patch_mountain_heather", "jonacraft_terra:patch_edelweiss",
                "jonacraft_terra:patch_alpine_aster"))
                && vegetation.indexOf("minecraft:glow_lichen") == 0,
                "alpine vegetation");
        // Larches take the slot of the vanilla meadow trees: last in the step, after the flowers.
        check("jonacraft_terra:trees_alpine_larch".equals(vegetation.get(vegetation.size() - 1)), "larches last");
        check(vegetation.stream().noneMatch(id -> ((String) id).startsWith("minecraft:trees_")
                || ((String) id).startsWith("minecraft:flower_")), "no vanilla trees or flowers");
        check(list(steps.get(10)).equals(List.of("minecraft:freeze_top_layer")), "top layer step");

        // Every plant is offered by the meadow's flower feature; all patches are bounded.
        List<String> states = new ArrayList<>();
        Map<String, Object> flowers = object(object(load(DATA + "configured_feature/alpine_flowers.json")).get("config"));
        strings(flowers, "Name", states);
        check(Set.copyOf(states).equals(Set.copyOf(TerraIds.PLANTS.stream()
                        .filter(plant -> !TerraIds.VALLEY_PLANTS.contains(plant)).map(TerraIds::id).toList())),
                "flower feature offers every alpine plant: " + states);
        for (String name : List.of("alpine_flowers", "patch_alpine_grass", "patch_tall_alpine_grass",
                "patch_mountain_heather", "patch_edelweiss", "patch_alpine_aster")) {
            Map<String, Object> patch = object(load(DATA + "configured_feature/" + name + ".json"));
            Map<String, Object> config = object(patch.get("config"));
            check(List.of("minecraft:flower", "minecraft:random_patch").contains(patch.get("type"))
                    && number(config, "tries") <= 96 && number(config, "xz_spread") <= 7
                    && number(config, "y_spread") <= 3, "bounded patch " + name);
            List<String> filters = new ArrayList<>();
            strings(object(config.get("feature")).get("placement"), "blocks", filters);
            check(filters.equals(List.of("minecraft:air")), "patch only replaces air: " + name);
            List<String> types = placementTypes(placedFeature(TerraIds.id(name)));
            check(types.contains("minecraft:in_square") && types.contains("minecraft:heightmap")
                    && "minecraft:biome".equals(types.get(types.size() - 1)), "surface placement of " + name);
        }
        // Flower-rich: several drifts per chunk, each still one bounded patch.
        Map<String, Object> drifts = object(list(placedFeature("jonacraft_terra:alpine_flowers").get("placement")).get(0));
        check("minecraft:count".equals(drifts.get("type")) && number(drifts, "count") >= 2
                && number(drifts, "count") <= 4, "two to four flower drifts per chunk");
        // Double plants are placed by their lower half; simple_block adds the upper one.
        List<String> halves = new ArrayList<>();
        for (String name : List.of("alpine_flowers", "patch_tall_alpine_grass")) {
            strings(load(DATA + "configured_feature/" + name + ".json"), "half", halves);
        }
        check(halves.equals(List.of("lower", "lower")), "double plants placed by the lower half");
        check(object(load(DATA + "configured_feature/lichen_boulder.json")).equals(Map.of("type",
                "minecraft:forest_rock", "config", Map.of("state", Map.of("Name",
                        TerraIds.id(TerraIds.LICHEN_STONE))))), "boulder feature");
        check(placementTypes(placedFeature("jonacraft_terra:lichen_boulder")).equals(List.of(
                "minecraft:rarity_filter", "minecraft:in_square", "minecraft:heightmap", "minecraft:biome")),
                "boulder placement");
    }

    private static void memberTag(String kind, String name, java.util.function.Function<TerraIds.Wood, String> member)
            throws IOException {
        check(tag("minecraft", kind, name).equals(TerraIds.WOODS.stream().map(wood -> TerraIds.id(member.apply(wood)))
                .toList()), kind + " tag " + name);
    }

    /** Loads the recipe named like its result block and checks the result. */
    private static Map<String, Object> recipe(String block, double count, Set<String> seen) throws IOException {
        Map<String, Object> recipe = object(load("data/jonacraft_terra/recipe/" + block + ".json"));
        seen.add(block + ".json");
        Map<String, Object> result = object(recipe.get("result"));
        check((TerraIds.BLOCKS.contains(block) || TerraIds.SIGN_ITEMS.contains(block))
                && TerraIds.id(block).equals(result.get("id")), "recipe result " + block);
        check(number(result, "count") == count && result.size() == 2, "recipe count " + block);
        check(recipe.get("category") instanceof String && recipe.get("group") instanceof String,
                "recipe book category and group of " + block);
        return recipe;
    }

    private static void shaped(String block, double count, List<String> pattern, Map<String, ?> keys,
            Set<String> seen) throws IOException {
        Map<String, Object> recipe = recipe(block, count, seen);
        check("minecraft:crafting_shaped".equals(recipe.get("type")), "shaped recipe " + block);
        check(list(recipe.get("pattern")).equals(pattern), "pattern of " + block);
        check(object(recipe.get("key")).equals(keys), "ingredients of " + block);
        check(recipe.size() == 6, "recipe keys of " + block);
    }

    /** Loads a tag, checks every entry is one of our block ids or one of our tags, returns it flattened. */
    private static List<String> tag(String namespace, String kind, String name) throws IOException {
        Map<String, Object> tag = object(load("data/" + namespace + "/tags/" + kind + "/" + name + ".json"));
        check(Boolean.FALSE.equals(tag.get("replace")) && tag.size() == 2, "tag does not replace: " + name);
        List<String> flat = new ArrayList<>();
        for (Object value : list(tag.get("values"))) {
            String id = (String) value;
            if (id.startsWith("#jonacraft_terra:")) {
                check(!namespace.equals("jonacraft_terra"), "no nested own tag");
                flat.addAll(tag("jonacraft_terra", kind, id.substring(id.indexOf(':') + 1)));
            } else {
                blockId(id);
                flat.add(id);
            }
        }
        check(!flat.isEmpty() && Set.copyOf(flat).size() == flat.size(), "tag entries distinct: " + name);
        return flat;
    }

    // ---- maple trees and leaf litter

    private static void mapleWorldgen() throws IOException {
        String sapling = TerraIds.id(TerraIds.MAPLE_SAPLING);
        List<String> leafIds = TerraIds.MAPLE.leaves().stream().map(TerraIds::id).toList();
        Set<String> tonesUsed = new TreeSet<>();
        for (String name : MAPLE_TREES) {
            Map<String, Object> feature = object(load(DATA + "configured_feature/" + name + ".json"));
            check("minecraft:tree".equals(feature.get("type")), "tree feature " + name);
            Map<String, Object> config = object(feature.get("config"));
            check(config.keySet().equals(Set.of("decorators", "dirt_provider", "foliage_placer", "foliage_provider",
                    "force_dirt", "ignore_vines", "minimum_size", "trunk_placer", "trunk_provider")),
                    "tree config keys of " + name);
            check(object(config.get("trunk_provider")).get("state").equals(Map.of("Name",
                    TerraIds.id(TerraIds.MAPLE_LOG), "Properties", Map.of("axis", "y"))), "maple trunk of " + name);
            Map<String, Object> foliage = object(config.get("foliage_provider"));
            check("minecraft:weighted_state_provider".equals(foliage.get("type")), "weighted foliage of " + name);
            double best = 0;
            double total = 0;
            for (Object entry : list(foliage.get("entries"))) {
                Map<String, Object> state = object(object(entry).get("data"));
                check(leafIds.contains(state.get("Name")), "maple foliage of " + name);
                check(state.get("Properties").equals(Map.of("distance", "7", "persistent", "false",
                        "waterlogged", "false")), "decaying leaf state of " + name);
                tonesUsed.add((String) state.get("Name"));
                double weight = number(object(entry), "weight");
                check(weight >= 1 && weight == Math.rint(weight), "foliage weight of " + name);
                best = Math.max(best, weight);
                total += weight;
            }
            check(best * 2 >= total, "one dominant tone in " + name);
            Map<String, Object> trunk = object(config.get("trunk_placer"));
            Map<String, Object> placer = object(config.get("foliage_placer"));
            vanillaId(trunk.get("type"));
            vanillaId(placer.get("type"));
            vanillaId(object(config.get("minimum_size")).get("type"));
            double height = number(trunk, "base_height");
            check(height >= 4 && height + number(trunk, "height_rand_a") + number(trunk, "height_rand_b") <= 16,
                    "trunk height of " + name);
            // A blob crown around one trunk decays beyond 6 blocks (x + z) from the log: radius 3 is the limit.
            check(number(placer, "radius") <= 3 && number(placer, "radius") >= 2, "crown radius of " + name);

            Map<String, Object> placed = object(load(DATA + "placed_feature/" + name + "_checked.json"));
            check(TerraIds.id(name).equals(placed.get("feature")), "checked feature of " + name);
            Map<String, Object> filter = object(list(placed.get("placement")).get(0));
            check("minecraft:block_predicate_filter".equals(filter.get("type"))
                    && list(placed.get("placement")).size() == 1, "sapling filter of " + name);
            check(filter.get("predicate").equals(Map.of("type", "minecraft:would_survive", "state",
                    Map.of("Name", sapling, "Properties", Map.of("stage", "0")))), "would_survive of " + name);
        }
        check(tonesUsed.size() == 3 && leafIds.size() == 3, "all three leaf tones grow");

        check(selector("trees_maple_wood").equals(Set.copyOf(MAPLE_TREES)), "forest selector offers every tree");
        check(selector(TerraIds.SAPLING_TREE).equals(Set.of("maple_small_red", "maple_small_orange",
                "maple_small_golden")), "sapling grows the small trees");
        check(selector(TerraIds.SAPLING_SECONDARY_TREE).equals(Set.of("maple_medium_red", "maple_medium_orange",
                "maple_medium_golden")), "sapling rarely grows the medium trees");

        Map<String, Object> trees = placedFeature(TREES);
        check(placementTypes(trees).equals(List.of("minecraft:count", "minecraft:in_square",
                "minecraft:surface_water_depth_filter", "minecraft:heightmap", "minecraft:biome")),
                "vanilla forest tree placement");

        Map<String, Object> litter = placedFeature(LITTER);
        check(placementTypes(litter).equals(List.of("minecraft:count", "minecraft:in_square",
                "minecraft:heightmap", "minecraft:biome")), "litter placement");
        Map<String, Object> patch = object(load(DATA + "configured_feature/fallen_maple_leaves_patch.json"));
        check("minecraft:random_patch".equals(patch.get("type")), "litter patch type");
        Map<String, Object> patchConfig = object(patch.get("config"));
        check(number(patchConfig, "tries") <= 96 && number(patchConfig, "xz_spread") <= 7, "bounded litter patch");
        Map<String, Object> inner = object(patchConfig.get("feature"));
        check(object(object(object(object(inner.get("feature")).get("config")).get("to_place")).get("state"))
                .equals(Map.of("Name", TerraIds.id(TerraIds.FALLEN_MAPLE_LEAVES))), "litter block state");
        List<String> predicates = new ArrayList<>();
        strings(inner.get("placement"), "type", predicates);
        check(predicates.containsAll(List.of("minecraft:matching_blocks", "minecraft:would_survive")),
                "litter only replaces air where it survives");

        // Every own id anywhere in the worldgen files resolves to a block or a feature file.
        List<String> files = new ArrayList<>(List.of("biome/maple_wood", "configured_feature/trees_maple_wood",
                "configured_feature/" + TerraIds.SAPLING_TREE, "configured_feature/" + TerraIds.SAPLING_SECONDARY_TREE,
                "configured_feature/fallen_maple_leaves_patch", "placed_feature/trees_maple_wood",
                "placed_feature/fallen_maple_leaves_patch"));
        for (String name : MAPLE_TREES) {
            files.add("configured_feature/" + name);
            files.add("placed_feature/" + name + "_checked");
        }
        for (String file : files) {
            List<String> all = new ArrayList<>();
            strings(load(DATA + file + ".json"), null, all);
            for (String value : all) {
                if (!value.startsWith("jonacraft_terra:")) continue;
                String path = value.substring(value.indexOf(':') + 1);
                check(TerraIds.BLOCKS.contains(path) || exists(DATA + "configured_feature/" + path + ".json")
                        || exists(DATA + "placed_feature/" + path + ".json"), "dangling id " + value + " in " + file);
            }
        }
    }

    // ---- redwood biome, trees and cross-file references

    private static void redwoodBiome() throws IOException {
        check(BiomeSelector.OLD_GROWTH_REDWOOD.equals(REDWOOD_BIOME_ID), "redwood selector constant");
        check(BiomeSelector.verticalSlice().ids().contains(REDWOOD_BIOME_ID), "redwood id in selector rule table");
        Map<String, Object> biome = object(load(DATA + "biome/old_growth_redwood.json"));
        check(biome.keySet().equals(object(load(DATA + "biome/maple_wood.json")).keySet()) && biome.size() == 8,
                "same top-level keys as the maple biome");
        double temperature = number(biome, "temperature");
        // Cool but above the 0.15 snow threshold at sea level, and wet.
        check(temperature >= 0.25 && temperature <= 0.5, "cool temperature");
        check(number(biome, "downfall") >= 0.8 && number(biome, "downfall") <= 1.0, "humid downfall");
        check(Boolean.TRUE.equals(biome.get("has_precipitation")), "has_precipitation");
        Map<String, Object> effects = object(biome.get("effects"));
        for (String key : List.of("sky_color", "fog_color", "water_color", "water_fog_color",
                "foliage_color", "grass_color")) {
            double colour = number(effects, key);
            check(colour == Math.rint(colour) && colour >= 0 && colour <= 0xFFFFFF, "colour " + key);
        }
        for (String key : List.of("foliage_color", "grass_color")) {
            int colour = (int) number(effects, key);
            check((colour >> 8 & 255) > (colour >> 16 & 255) + 30 && (colour >> 8 & 255) > (colour & 255) + 30,
                    "green " + key);
        }
        check(effects.keySet().equals(Set.of("sky_color", "fog_color", "water_color", "water_fog_color",
                "foliage_color", "grass_color", "mood_sound", "music")), "effect keys");
        Map<String, Object> spawners = object(biome.get("spawners"));
        check(spawners.size() == 8, "no unknown spawn category");
        for (Object category : spawners.values()) {
            for (Object entry : list(category)) {
                Map<String, Object> spawner = object(entry);
                vanillaId(spawner.get("type"));
                check(number(spawner, "weight") >= 1 && number(spawner, "minCount") >= 1
                        && number(spawner, "minCount") <= number(spawner, "maxCount"), "spawner numbers");
            }
        }
        check(!list(spawners.get("creature")).isEmpty() && !list(spawners.get("monster")).isEmpty(),
                "animals and monsters spawn");
        Map<String, Object> carvers = object(biome.get("carvers"));
        check(carvers.size() == 1, "only the air carver step exists in 1.21.1");
        for (Object carver : list(carvers.get("air"))) vanillaId(carver);

        List<Object> steps = list(biome.get("features"));
        check(steps.size() == 11, "11 feature steps");
        int features = 0;
        for (int step = 0; step < steps.size(); step++) {
            for (Object feature : list(steps.get(step))) {
                if (REDWOOD_TREES.equals(feature)) check(step == 9, "trees in the vegetal decoration step");
                else if (step == 7 && CAVE.contains(feature)) placedFeature((String) feature);
                else vanillaId(feature);
                features++;
            }
        }
        check(features >= 40, "default ores, springs and vegetation present");
        // The vanilla old growth spruce taiga order with only the tree feature replaced.
        check(list(steps.get(9)).equals(List.of("minecraft:glow_lichen", "minecraft:patch_large_fern", REDWOOD_TREES,
                "minecraft:flower_default", "minecraft:patch_grass_taiga", "minecraft:patch_dead_bush",
                "minecraft:brown_mushroom_old_growth", "minecraft:red_mushroom_old_growth",
                "minecraft:brown_mushroom_normal", "minecraft:red_mushroom_normal", "minecraft:patch_sugar_cane",
                "minecraft:patch_pumpkin", "minecraft:patch_berry_common")), "old growth taiga vegetation order");
        check(list(steps.get(2)).equals(List.of("minecraft:amethyst_geode", "minecraft:forest_rock")),
                "mossy boulders step");
        check(list(steps.get(10)).equals(List.of("minecraft:freeze_top_layer")), "top layer step");
    }

    private static void redwoodWorldgen() throws IOException {
        Map<String, Object> log = Map.of("Name", TerraIds.id(TerraIds.REDWOOD.log()), "Properties", Map.of("axis", "y"));
        Map<String, Object> leaves = Map.of("Name", TerraIds.id(TerraIds.REDWOOD_LEAVES), "Properties",
                Map.of("distance", "7", "persistent", "false", "waterlogged", "false"));
        Map<String, Object> sapling = Map.of("Name", TerraIds.id(TerraIds.REDWOOD_SAPLING), "Properties",
                Map.of("stage", "0"));
        check(TerraIds.REDWOOD.sapling().equals(TerraIds.REDWOOD_SAPLING)
                && TerraIds.REDWOOD.leaves().equals(List.of(TerraIds.REDWOOD_LEAVES)), "redwood family members");
        // The sapling's grower keys (TerraIds) must be the configured feature file names.
        for (String name : List.of(TerraIds.REDWOOD_TREE, TerraIds.REDWOOD_MEGA_TREE)) {
            boolean mega = name.equals(TerraIds.REDWOOD_MEGA_TREE);
            Map<String, Object> feature = object(load(DATA + "configured_feature/" + name + ".json"));
            check("minecraft:tree".equals(feature.get("type")) && feature.size() == 2, "tree feature " + name);
            Map<String, Object> config = object(feature.get("config"));
            check(config.keySet().equals(Set.of("decorators", "dirt_provider", "foliage_placer", "foliage_provider",
                    "force_dirt", "ignore_vines", "minimum_size", "trunk_placer", "trunk_provider")),
                    "tree config keys of " + name);
            check(object(config.get("trunk_provider")).equals(Map.of("type", "minecraft:simple_state_provider",
                    "state", log)), "redwood trunk of " + name);
            check(object(config.get("foliage_provider")).equals(Map.of("type", "minecraft:simple_state_provider",
                    "state", leaves)), "decaying redwood foliage of " + name);
            Map<String, Object> trunk = object(config.get("trunk_placer"));
            Map<String, Object> placer = object(config.get("foliage_placer"));
            // A 2x2 sapling square only grows a tree whose trunk placer builds a 2x2 trunk.
            check((mega ? "minecraft:giant_trunk_placer" : "minecraft:straight_trunk_placer").equals(trunk.get("type"))
                    && trunk.size() == 4, "trunk placer of " + name);
            double base = number(trunk, "base_height");
            double tallest = base + number(trunk, "height_rand_a") + number(trunk, "height_rand_b");
            // Codec limits: base 0-32, both random parts 0-24. Far below the build limit even on a peak at y 256.
            check(base <= 32 && number(trunk, "height_rand_a") <= 24 && number(trunk, "height_rand_b") <= 24
                    && base >= (mega ? 20 : 12) && tallest <= (mega ? 40 : 24), "trunk height of " + name);
            Map<String, Object> minimum = object(config.get("minimum_size"));
            check("minecraft:two_layers_feature_size".equals(minimum.get("type")), "feature size of " + name);
            if (mega) {
                check("minecraft:mega_pine_foliage_placer".equals(placer.get("type")), "mega crown of " + name);
                Map<String, Object> crown = object(placer.get("crown_height"));
                check(number(crown, "min_inclusive") >= 8 && number(crown, "max_inclusive") <= 24
                        && number(crown, "max_inclusive") < base, "crown shorter than the trunk of " + name);
                Map<String, Object> ground = object(list(config.get("decorators")).get(0));
                check("minecraft:alter_ground".equals(ground.get("type")) && "minecraft:podzol".equals(
                        object(object(ground.get("provider")).get("state")).get("Name")), "podzol under " + name);
            } else {
                check("minecraft:spruce_foliage_placer".equals(placer.get("type")), "conical crown of " + name);
                // Radius 3 around one trunk stays within the leaf decay distance of 6.
                check(number(object(placer.get("radius")), "max_inclusive") <= 3, "narrow crown of " + name);
                Map<String, Object> bare = object(placer.get("trunk_height"));
                check(number(bare, "min_inclusive") >= 4 && number(bare, "max_inclusive") <= 24
                        && number(bare, "max_inclusive") < base - 3, "bare lower trunk of " + name);
                check(list(config.get("decorators")).isEmpty(), "no decorators on " + name);
            }
            Map<String, Object> placed = placedFeature(TerraIds.id(name + "_checked"));
            check(TerraIds.id(name).equals(placed.get("feature")), "checked feature of " + name);
            check(list(placed.get("placement")).equals(List.of(Map.of("type", "minecraft:block_predicate_filter",
                    "predicate", Map.of("type", "minecraft:would_survive", "state", sapling)))),
                    "would_survive on the redwood sapling: " + name);
        }
        check(selector("trees_old_growth_redwood").equals(Set.of(TerraIds.REDWOOD_TREE, TerraIds.REDWOOD_MEGA_TREE)),
                "forest selector offers both redwoods");
        check(placementTypes(placedFeature(REDWOOD_TREES)).equals(List.of("minecraft:count", "minecraft:in_square",
                "minecraft:surface_water_depth_filter", "minecraft:heightmap", "minecraft:biome")),
                "vanilla forest tree placement for redwoods");
    }

    /** Larch trees: slender spruce-shaped conifers in two sizes, scattered over the alpine meadow. */
    private static void larchWorldgen() throws IOException {
        Map<String, Object> log = Map.of("Name", TerraIds.id(TerraIds.LARCH.log()), "Properties", Map.of("axis", "y"));
        Map<String, Object> leaves = Map.of("Name", TerraIds.id(TerraIds.LARCH_LEAVES), "Properties",
                Map.of("distance", "7", "persistent", "false", "waterlogged", "false"));
        Map<String, Object> sapling = Map.of("Name", TerraIds.id(TerraIds.LARCH_SAPLING), "Properties",
                Map.of("stage", "0"));
        check(TerraIds.LARCH.sapling().equals(TerraIds.LARCH_SAPLING)
                && TerraIds.LARCH.leaves().equals(List.of(TerraIds.LARCH_LEAVES)), "larch family members");
        double smallest = 0;
        for (String name : List.of(TerraIds.LARCH_TREE, TerraIds.LARCH_TALL_TREE)) {
            Map<String, Object> feature = object(load(DATA + "configured_feature/" + name + ".json"));
            check("minecraft:tree".equals(feature.get("type")) && feature.size() == 2, "tree feature " + name);
            Map<String, Object> config = object(feature.get("config"));
            check(config.keySet().equals(Set.of("decorators", "dirt_provider", "foliage_placer", "foliage_provider",
                    "force_dirt", "ignore_vines", "minimum_size", "trunk_placer", "trunk_provider")),
                    "tree config keys of " + name);
            check(object(config.get("trunk_provider")).equals(Map.of("type", "minecraft:simple_state_provider",
                    "state", log)), "larch trunk of " + name);
            check(object(config.get("foliage_provider")).equals(Map.of("type", "minecraft:simple_state_provider",
                    "state", leaves)), "decaying larch foliage of " + name);
            Map<String, Object> trunk = object(config.get("trunk_placer"));
            check("minecraft:straight_trunk_placer".equals(trunk.get("type")) && trunk.size() == 4,
                    "single straight trunk of " + name);
            double base = number(trunk, "base_height");
            double tallest = base + number(trunk, "height_rand_a") + number(trunk, "height_rand_b");
            check(base > smallest && base >= 8 && tallest <= 20, "trunk height of " + name);
            smallest = tallest;                                   // the tall larch starts above the small one
            Map<String, Object> placer = object(config.get("foliage_placer"));
            check("minecraft:spruce_foliage_placer".equals(placer.get("type")), "conical crown of " + name);
            // Slender: whorls of at most two blocks, well inside the leaf decay distance of 6.
            check(number(object(placer.get("radius")), "max_inclusive") <= 2, "narrow crown of " + name);
            Map<String, Object> bare = object(placer.get("trunk_height"));
            check(number(bare, "min_inclusive") >= 2 && number(bare, "max_inclusive") < base - 3,
                    "bare lower trunk of " + name);
            check(list(config.get("decorators")).isEmpty(), "no decorators on " + name);
            Map<String, Object> placed = placedFeature(TerraIds.id(name + "_checked"));
            check(TerraIds.id(name).equals(placed.get("feature")), "checked feature of " + name);
            check(list(placed.get("placement")).equals(List.of(Map.of("type", "minecraft:block_predicate_filter",
                    "predicate", Map.of("type", "minecraft:would_survive", "state", sapling)))),
                    "would_survive on the larch sapling: " + name);
        }
        check(selector("trees_alpine_larch").equals(Set.of(TerraIds.LARCH_TREE, TerraIds.LARCH_TALL_TREE)),
                "selector offers both larches");
        Map<String, Object> trees = placedFeature("jonacraft_terra:trees_alpine_larch");
        check(placementTypes(trees).equals(List.of("minecraft:rarity_filter", "minecraft:in_square",
                "minecraft:surface_water_depth_filter", "minecraft:heightmap", "minecraft:biome")),
                "scattered tree placement for larches");
        check(number(object(list(trees.get("placement")).get(0)), "chance") >= 2, "the meadow stays open");
    }

    /**
     * Alder trees: the single-stemmed tree (straight trunk, narrow conical blob crown) and the multi-stemmed clump
     * (cherry trunk placer: leaning side stems with small crowns), both of alder logs and decaying alder leaves.
     */
    private static void alderWorldgen() throws IOException {
        Map<String, Object> log = Map.of("Name", TerraIds.id(TerraIds.ALDER.log()), "Properties", Map.of("axis", "y"));
        Map<String, Object> leaves = Map.of("Name", TerraIds.id(TerraIds.ALDER_LEAVES), "Properties",
                Map.of("distance", "7", "persistent", "false", "waterlogged", "false"));
        Map<String, Object> sapling = Map.of("Name", TerraIds.id(TerraIds.ALDER_SAPLING), "Properties",
                Map.of("stage", "0"));
        check(TerraIds.ALDER.sapling().equals(TerraIds.ALDER_SAPLING)
                && TerraIds.ALDER.leaves().equals(List.of(TerraIds.ALDER_LEAVES)), "alder family members");
        for (String name : List.of(TerraIds.ALDER_TREE, TerraIds.ALDER_CLUMP_TREE)) {
            Map<String, Object> feature = object(load(DATA + "configured_feature/" + name + ".json"));
            check("minecraft:tree".equals(feature.get("type")) && feature.size() == 2, "tree feature " + name);
            Map<String, Object> config = object(feature.get("config"));
            check(config.keySet().equals(Set.of("decorators", "dirt_provider", "foliage_placer", "foliage_provider",
                    "force_dirt", "ignore_vines", "minimum_size", "trunk_placer", "trunk_provider")),
                    "tree config keys of " + name);
            check(object(config.get("trunk_provider")).equals(Map.of("type", "minecraft:simple_state_provider",
                    "state", log)), "alder trunk of " + name);
            check(object(config.get("foliage_provider")).equals(Map.of("type", "minecraft:simple_state_provider",
                    "state", leaves)), "decaying alder foliage of " + name);
            Map<String, Object> placer = object(config.get("foliage_placer"));
            // Blob rows shrink by one every two rows upwards: radius 2 gives rows of 1, 1, 2, 2(, 3) from the top,
            // a narrow cone well inside the leaf decay distance.
            check("minecraft:blob_foliage_placer".equals(placer.get("type")) && number(placer, "radius") == 2
                    && number(placer, "height") >= 3 && number(placer, "height") <= 4, "narrow rounded crown of " + name);
            check(list(config.get("decorators")).isEmpty(), "no decorators on " + name);
            Map<String, Object> trunk = object(config.get("trunk_placer"));
            double base = number(trunk, "base_height");
            double tallest = base + number(trunk, "height_rand_a") + number(trunk, "height_rand_b");
            if (name.equals(TerraIds.ALDER_TREE)) {
                check("minecraft:straight_trunk_placer".equals(trunk.get("type")) && trunk.size() == 4
                        && base >= 6 && tallest <= 12, "single straight alder stem, 6 to 12 high");
            } else {
                check("minecraft:cherry_trunk_placer".equals(trunk.get("type")) && base >= 5 && tallest <= 10,
                        "multi-stemmed alder clump");
                List<Double> counts = new ArrayList<>();
                for (Object entry : list(object(trunk.get("branch_count")).get("distribution"))) {
                    counts.add(number(object(entry), "data"));
                }
                check(!counts.isEmpty() && counts.stream().allMatch(c -> c >= 1 && c <= 3), "one to three side stems");
                check(number(object(trunk.get("branch_horizontal_length")), "max_inclusive") <= 3,
                        "side stems stay close to the main stem");
            }
            Map<String, Object> placed = placedFeature(TerraIds.id(name + "_checked"));
            check(TerraIds.id(name).equals(placed.get("feature")), "checked feature of " + name);
            check(list(placed.get("placement")).equals(List.of(Map.of("type", "minecraft:block_predicate_filter",
                    "predicate", Map.of("type", "minecraft:would_survive", "state", sapling)))),
                    "would_survive on the alder sapling: " + name);
        }
        check(selector("trees_valley_floodplain").equals(Set.of(TerraIds.ALDER_TREE, TerraIds.ALDER_CLUMP_TREE)),
                "selector offers both alder forms");
        Map<String, Object> trees = placedFeature("jonacraft_terra:trees_valley_floodplain");
        check(placementTypes(trees).equals(List.of("minecraft:count", "minecraft:in_square",
                "minecraft:surface_water_depth_filter", "minecraft:heightmap", "minecraft:biome")),
                "grove placement for alders");
        double most = 0;
        for (Object entry : list(object(object(list(trees.get("placement")).get(0)).get("count")).get("distribution"))) {
            most = Math.max(most, number(object(entry), "data"));
        }
        check(most <= 4, "an open floodplain: at most four alders a chunk");
        check(number(object(list(trees.get("placement")).get(2)), "max_water_depth") == 0,
                "alders root on dry ground (never on stream or lake water)");
    }

    /**
     * The valley floodplain: plains layout with alders, the waterline sedge and the two wet-meadow flowers in the
     * vegetation step, cave features at the end of step 7, temperate climate and wet-meadow colours.
     */
    private static void floodplainBiome() throws IOException {
        Map<String, Object> biome = object(load(DATA + "biome/" + TerraIds.FLOODPLAIN + ".json"));
        Map<String, Object> maple = object(load(DATA + "biome/maple_wood.json"));
        check(biome.keySet().equals(maple.keySet()), "same top-level keys as the maple biome");
        check(number(biome, "temperature") >= 0.5 && number(biome, "temperature") <= 0.8, "temperate, never snowy");
        check(number(biome, "downfall") >= 0.7 && number(biome, "downfall") <= 0.9, "wet downfall");
        Map<String, Object> effects = object(biome.get("effects"));
        for (String key : List.of("sky_color", "fog_color", "water_color", "water_fog_color",
                "foliage_color", "grass_color")) {
            double colour = number(effects, key);
            check(colour == Math.rint(colour) && colour >= 0 && colour <= 0xFFFFFF, "colour " + key);
        }
        int grass = (int) number(effects, "grass_color");
        check((grass >> 8 & 255) > (grass >> 16 & 255) + 30 && (grass >> 8 & 255) > (grass & 255) + 30,
                "lush green grass");
        Map<String, Object> spawners = object(biome.get("spawners"));
        check(spawners.size() == 8, "no unknown spawn category");
        for (Object category : spawners.values()) {
            for (Object entry : list(category)) {
                Map<String, Object> spawner = object(entry);
                vanillaId(spawner.get("type"));
                check(number(spawner, "weight") >= 1 && number(spawner, "minCount") >= 1
                        && number(spawner, "minCount") <= number(spawner, "maxCount"), "spawner numbers");
            }
        }
        List<Object> steps = list(biome.get("features"));
        check(steps.size() == 11, "11 feature steps");
        for (int step = 0; step < steps.size(); step++) {
            for (Object feature : list(steps.get(step))) {
                if (((String) feature).startsWith("jonacraft_terra:")) {
                    check(step == 7 || step == 9, "own features only decorate: " + feature);
                    placedFeature((String) feature);
                } else {
                    vanillaId(feature);
                }
            }
        }
        List<Object> vegetation = list(steps.get(9));
        List<String> own = List.of("jonacraft_terra:trees_valley_floodplain", "jonacraft_terra:patch_sedge",
                "jonacraft_terra:patch_marsh_marigold", "jonacraft_terra:patch_meadowsweet");
        check(vegetation.containsAll(own) && vegetation.indexOf("minecraft:glow_lichen") == 0, "floodplain vegetation");
        check(vegetation.stream().noneMatch(id -> ((String) id).startsWith("minecraft:trees_")
                || ((String) id).startsWith("minecraft:flower_")), "no vanilla trees or flowers");
        check(list(steps.get(10)).equals(List.of("minecraft:freeze_top_layer")), "top layer step");
        // Every valley plant has a bounded patch that only fills air; the sedge only at the waterline.
        for (String plant : TerraIds.VALLEY_PLANTS) {
            Map<String, Object> patch = object(load(DATA + "configured_feature/patch_" + plant + ".json"));
            Map<String, Object> config = object(patch.get("config"));
            check("minecraft:random_patch".equals(patch.get("type")) && number(config, "tries") <= 64
                    && number(config, "xz_spread") <= 7 && number(config, "y_spread") <= 3, "bounded patch " + plant);
            List<String> names = new ArrayList<>();
            strings(config, "Name", names);
            check(names.equals(List.of(TerraIds.id(plant))), "patch places " + plant);
            List<String> filters = new ArrayList<>();
            strings(object(config.get("feature")).get("placement"), "blocks", filters);
            check(filters.equals(List.of("minecraft:air")), "patch only replaces air: " + plant);
            List<String> predicates = new ArrayList<>();
            strings(object(config.get("feature")).get("placement"), "type", predicates);
            check(plant.equals(TerraIds.SEDGE) == predicates.contains("minecraft:matching_fluids"),
                    "waterline rule of " + plant);
            List<String> types = placementTypes(placedFeature(TerraIds.id("patch_" + plant)));
            check(types.contains("minecraft:in_square") && types.contains("minecraft:heightmap")
                    && "minecraft:biome".equals(types.get(types.size() - 1)), "surface placement of " + plant);
        }
    }

    /** Every own id in any worldgen file resolves to a block, a biome or a feature file; no unused feature files. */
    private static void worldgenReferences() throws IOException {
        check(files(DATA + "biome/").equals(suffixed(BIOMES, ".json")), "biome files");
        Set<String> referenced = new TreeSet<>();
        for (String folder : List.of("biome", "configured_feature", "placed_feature", "world_preset")) {
            for (String file : files(DATA + folder + "/")) {
                List<String> all = new ArrayList<>();
                strings(load(DATA + folder + "/" + file), null, all);
                for (String value : all) {
                    if (!value.startsWith("jonacraft_terra:")) continue;
                    String path = value.substring(value.indexOf(':') + 1);
                    boolean block = TerraIds.BLOCKS.contains(path);
                    boolean configured = exists(DATA + "configured_feature/" + path + ".json");
                    boolean placed = exists(DATA + "placed_feature/" + path + ".json");
                    boolean highlands = path.equals("highlands") && exists(DATA + "noise_settings/highlands.json")
                            && exists("data/jonacraft_terra/dimension_type/highlands.json");
                    boolean featureType = folder.equals("configured_feature") && TerraIds.FEATURE_TYPES.contains(path);
                    check(block || configured || placed || BIOMES.contains(path) || highlands || featureType,
                            "dangling id " + value + " in " + folder + "/" + file);
                    if (folder.equals("placed_feature") && configured) referenced.add("configured_feature/" + path);
                    if (!folder.equals("placed_feature") && !folder.equals("world_preset") && placed) {
                        referenced.add("placed_feature/" + path);
                    }
                }
            }
        }
        // Sapling features are referenced from code only.
        for (String name : List.of(TerraIds.SAPLING_TREE, TerraIds.SAPLING_SECONDARY_TREE, TerraIds.REDWOOD_TREE,
                TerraIds.REDWOOD_MEGA_TREE, TerraIds.LARCH_TREE, TerraIds.LARCH_TALL_TREE, TerraIds.ALDER_TREE,
                TerraIds.ALDER_CLUMP_TREE)) {
            check(exists(DATA + "configured_feature/" + name + ".json"), "sapling feature file " + name);
            referenced.add("configured_feature/" + name);
        }
        // Highlands streams (and other code-placed features) are added to the biomes by code.
        for (String name : TerraIds.CODE_FEATURES) {
            check(exists(DATA + "placed_feature/" + name + ".json"), "code-placed feature file " + name);
            referenced.add("placed_feature/" + name);
        }
        for (String folder : List.of("configured_feature", "placed_feature")) {
            for (String file : files(DATA + folder + "/")) {
                String name = folder + "/" + file.substring(0, file.length() - ".json".length());
                check(referenced.contains(name), "unused worldgen file " + name);
            }
        }
    }

    /**
     * Biomes of one biome source must agree on a feature order: Minecraft (FeatureSorter) links every feature
     * to the next one in each biome's flattened step lists and refuses to create the world if the union of
     * those links has a cycle. Nodes are (step, feature), exactly as in the game.
     */
    private static void featureOrder() throws IOException {
        List<List<String>> biomes = new ArrayList<>();
        for (String biome : BIOMES) {
            List<String> flat = new ArrayList<>();
            List<Object> steps = list(object(load(DATA + "biome/" + biome + ".json")).get("features"));
            for (int step = 0; step < steps.size(); step++) {
                for (Object feature : list(steps.get(step))) flat.add(step + ":" + feature);
            }
            check(Set.copyOf(flat).size() == flat.size(), "no feature twice in one step of " + biome);
            biomes.add(flat);
        }
        List<Object> preview = list(overworldSource("terra_preview").get("biomes"));
        check(biomes.size() == preview.size() && preview.equals(BIOMES.stream().map(TerraIds::id).toList()),
                "every checkerboard biome is ordered together");
        check(hasCommonOrder(biomes), "the terra_preview biomes admit one feature order: " + BIOMES);
        check(!hasCommonOrder(List.of(List.of("9:a", "9:b", "9:c"), List.of("9:c", "9:a"))),
                "order check detects a cycle");
        check(hasCommonOrder(List.of(List.of("9:a", "9:b", "9:c"), List.of("9:a", "9:x", "9:c"))),
                "order check accepts compatible lists");
    }

    /**
     * Features placed by code (TerraWorldgen) rather than by biome files: the mountain streams (the grottos are checked in citrine()). Their files must
     * match the codec in MountainStreamFeature, and no biome file may list them (they would run twice).
     */
    private static void codeFeatures() throws IOException {
        for (String biome : BIOMES) {
            List<String> all = new ArrayList<>();
            strings(object(load(DATA + "biome/" + biome + ".json")).get("features"), null, all);
            for (String name : TerraIds.CODE_FEATURES) {
                check(!all.contains(TerraIds.id(name)), name + " is not listed by " + biome);
            }
        }
        Map<String, Object> placed = placedFeature(TerraIds.id(TerraIds.STREAM_FEATURE));
        check(list(placed.get("placement")).isEmpty(), "streams run once per chunk, at the chunk origin");
        Map<String, Object> stream = object(load(DATA + "configured_feature/" + TerraIds.STREAM_FEATURE + ".json"));
        check(TerraIds.id(TerraIds.STREAM_FEATURE_TYPE).equals(stream.get("type")) && stream.size() == 2,
                "stream feature type");
        Map<String, Object> config = object(stream.get("config"));
        check(config.keySet().equals(Set.of("cell_size", "spring_chance", "min_spring_y", "max_spring_y", "max_nodes",
                "min_nodes", "min_drop")), "stream config keys: " + config.keySet());
        double cell = number(config, "cell_size");
        check(cell == Math.rint(cell) && cell >= 16 && cell <= 1024 && cell % StreamPlanner.SPACING == 0,
                "spring cell size");
        check(number(config, "spring_chance") > 0 && number(config, "spring_chance") <= 1, "spring chance");
        // Springs on slopes above the valleys and below the snow-capped summits of the 448-block Highlands world.
        double low = number(config, "min_spring_y"), high = number(config, "max_spring_y");
        check(low > 63 + 16 && low < high && high <= 383, "spring height band");
        double maxNodes = number(config, "max_nodes"), minNodes = number(config, "min_nodes");
        check(minNodes >= 2 && minNodes <= maxNodes && maxNodes <= 128, "path length limits");
        check(maxNodes == StreamSelfTest.SHIPPED_MAX_NODES, "StreamSelfTest plans with the shipped max_nodes");
        check(number(config, "min_drop") >= 4, "streams must fall");
        for (String key : config.keySet()) {
            check(key.equals("spring_chance") || number(config, key) == Math.rint(number(config, key)),
                    "integer stream setting " + key);
        }
        // The planner accepts the same values the codec does.
        StreamPlanner.Params params = new StreamPlanner.Params((int) cell, number(config, "spring_chance"), (int) low,
                (int) high, (int) maxNodes, (int) minNodes, (int) number(config, "min_drop"), 63);
        check(params.reach() <= 1024, "bounded planning reach");
    }

    private static final List<String> CLIMATE_AXES = List.of("temperature", "humidity", "continentalness", "erosion",
            "depth", "weirdness");

    /**
     * The Highlands preset (see TERRA.md "Development prototype: Highlands preset"): own dimension type and noise
     * settings, an explicit multi-noise parameter list mixing our three biomes with vanilla ones, and a feature order
     * shared by every biome of that list, vanilla biomes loaded from the Minecraft jar on the test classpath.
     */
    private static void highlands() throws IOException {
        String id = TerraIds.id("highlands");
        Map<String, Object> source = overworldSource("highlands", id, id);
        check("minecraft:multi_noise".equals(source.get("type")) && source.size() == 2, "explicit multi-noise source");

        // Dimension type: a moderate raise of the ceiling, within the codec limits of DimensionType (heights are
        // multiples of 16, at least 16, min_y >= -2032 and min_y + height <= 2032).
        Map<String, Object> type = object(load("data/jonacraft_terra/dimension_type/highlands.json"));
        int minY = (int) number(type, "min_y"), height = (int) number(type, "height");
        check(minY == -64 && height == 448 && number(type, "logical_height") == height, "highlands height -64..383");
        check(minY % 16 == 0 && height % 16 == 0 && minY >= -2032 && minY + height <= 2032, "dimension codec limits");
        Map<String, Object> vanillaType = object(load("data/minecraft/dimension_type/overworld.json"));
        for (String key : vanillaType.keySet()) {
            if (!List.of("height", "logical_height").contains(key)) {
                check(vanillaType.get(key).equals(type.get(key)), "dimension type as vanilla overworld: " + key);
            }
        }
        check(type.keySet().equals(vanillaType.keySet()), "no extra dimension type keys");

        // Noise settings: vanilla overworld apart from the height and our density functions.
        Map<String, Object> settings = object(load(DATA + "noise_settings/highlands.json"));
        Map<String, Object> noise = object(settings.get("noise"));
        check(number(noise, "min_y") == minY && number(noise, "height") == height, "noise range = dimension range");
        check(number(settings, "sea_level") == 63 && Boolean.TRUE.equals(settings.get("aquifers_enabled"))
                && Boolean.TRUE.equals(settings.get("ore_veins_enabled")), "sea level, aquifers and ore veins kept");
        Map<String, Object> vanillaSettings = object(load("data/minecraft/worldgen/noise_settings/overworld.json"));
        for (String key : List.of("default_block", "default_fluid", "surface_rule", "spawn_target",
                "legacy_random_source", "disable_mob_generation")) {
            check(vanillaSettings.get(key).equals(settings.get(key)), "noise settings as vanilla: " + key);
        }
        Map<String, Object> router = object(settings.get("noise_router"));
        for (String key : List.of("continents", "erosion", "ridges")) {
            check(TerraIds.id("highlands/" + key).equals(router.get(key)), "router uses our " + key);
        }
        // Biome (climate) depth uses the unboosted offset, terrain depth the boosted one: deep dark stays deep.
        check(TerraIds.id("highlands/depth_climate").equals(router.get("depth")), "router depth is the climate depth");
        Map<String, Object> climateDepth = object(load(DATA + "density_function/highlands/depth_climate.json"));
        Map<String, Object> terrainDepth = object(load(DATA + "density_function/highlands/depth.json"));
        check(climateDepth.get("argument1").equals(terrainDepth.get("argument1")), "same gradient in both depths");
        check(TerraIds.id("highlands/offset_vanilla").equals(climateDepth.get("argument2")), "climate depth uses the vanilla offset");
        check(TerraIds.id("highlands/offset").equals(terrainDepth.get("argument2")), "terrain depth keeps the boosted offset");
        List<String> refs = new ArrayList<>();
        strings(settings, null, refs);
        for (String file : files(DATA + "density_function/highlands/")) {
            strings(load(DATA + "density_function/highlands/" + file), null, refs);
        }
        Set<String> ownFunctions = new TreeSet<>();
        for (String ref : refs) {
            if (ref.startsWith("jonacraft_terra:")) {
                String path = ref.substring(ref.indexOf(':') + 1);
                check(path.startsWith("highlands/") && exists(DATA + "density_function/" + path + ".json"),
                        "own density function " + ref);
                ownFunctions.add(path.substring("highlands/".length()) + ".json");
            } else if (ref.startsWith("minecraft:overworld/") || ref.equals("minecraft:shift_x") || ref.equals("minecraft:shift_z")) {
                check(exists("data/minecraft/worldgen/density_function/" + ref.substring(10) + ".json"),
                        "vanilla density function " + ref);
            }
            check(!ref.equals("minecraft:overworld/depth") && !ref.equals("minecraft:overworld/offset")
                    && !ref.equals("minecraft:overworld/sloped_cheese"), "no vanilla terrain shaper left: " + ref);
        }
        check(ownFunctions.equals(files(DATA + "density_function/highlands/")), "every own density function used");
        gradients(settings, minY + height);

        // The parameter list.
        List<Object> entries = list(source.get("biomes"));
        Set<String> biomes = new TreeSet<>();
        List<double[][]> boxes = new ArrayList<>();
        for (Object element : entries) {
            Map<String, Object> entry = object(element);
            check(entry.keySet().equals(Set.of("biome", "parameters")), "parameter entry keys");
            String biome = (String) entry.get("biome");
            Map<String, Object> parameters = object(entry.get("parameters"));
            check(parameters.keySet().equals(Set.of("temperature", "humidity", "continentalness", "erosion", "depth",
                    "weirdness", "offset")), "six climate axes and offset");
            double offset = number(parameters, "offset");
            check(offset >= 0 && offset <= 1, "offset in [0,1]");
            double[][] box = new double[6][];
            for (int axis = 0; axis < 6; axis++) {
                Object value = parameters.get(CLIMATE_AXES.get(axis));
                double low, high;
                if (value instanceof Double point) {
                    low = high = point;
                } else {
                    List<Object> range = list(value);
                    check(range.size() == 2 && range.get(0) instanceof Double && range.get(1) instanceof Double,
                            "range of two numbers");
                    low = (Double) range.get(0);
                    high = (Double) range.get(1);
                }
                check(-2 <= low && low <= high && high <= 2, "range within [-2, 2]");
                box[axis] = new double[] {low, high};
            }
            if (biomes.add(biome)) {
                String path = biome.substring(biome.indexOf(':') + 1);
                check(biome.startsWith("jonacraft_terra:") ? BIOMES.contains(path)
                        : biome.startsWith("minecraft:") && exists("data/minecraft/worldgen/biome/" + path + ".json"),
                        "biome resolves: " + biome);
            }
            if (box[4][0] <= 0 && box[4][1] >= 0) boxes.add(box);
        }
        for (String biome : List.of(BIOME_ID, REDWOOD_BIOME_ID, ALPINE_BIOME_ID, TerraIds.id(TerraIds.FLOODPLAIN),
                "minecraft:river",
                "minecraft:frozen_river", "minecraft:jagged_peaks", "minecraft:frozen_peaks", "minecraft:stony_peaks",
                "minecraft:deep_ocean", "minecraft:beach", "minecraft:plains", "minecraft:lush_caves")) {
            check(biomes.contains(biome), "highlands lists " + biome);
        }
        check(!biomes.contains("minecraft:meadow") && !biomes.contains("minecraft:birch_forest"),
                "replaced vanilla biomes are gone");
        floodplainSelection(entries);
        // Nearest match always picks something; this also proves there is no gap: every surface climate of a
        // deterministic 6^5 grid over the vanilla range [-1, 1] lies inside at least one box.
        double[] grid = {-0.97, -0.6, -0.2, 0.15, 0.55, 0.95};
        int[] index = new int[5];
        for (int n = 0; n < 7776; n++) {
            for (int axis = 0, rest = n; axis < 5; axis++, rest /= 6) index[axis] = rest % 6;
            double[] point = {grid[index[0]], grid[index[1]], grid[index[2]], grid[index[3]], 0, grid[index[4]]};
            boolean inside = false;
            for (double[][] box : boxes) {
                boolean all = true;
                for (int axis = 0; axis < 6 && all; axis++) {
                    all = box[axis][0] <= point[axis] && point[axis] <= box[axis][1];
                }
                if (all) {
                    inside = true;
                    break;
                }
            }
            check(inside, "surface climate covered: " + java.util.Arrays.toString(point));
        }

        // Feature order across the whole list (FeatureSorter refuses the world otherwise).
        List<List<String>> flats = new ArrayList<>();
        for (String biome : biomes) {
            String path = biome.substring(biome.indexOf(':') + 1);
            String file = biome.startsWith("minecraft:") ? "data/minecraft/worldgen/biome/" + path + ".json"
                    : DATA + "biome/" + path + ".json";
            List<String> flat = new ArrayList<>();
            List<Object> steps = list(object(load(file)).get("features"));
            for (int step = 0; step < steps.size(); step++) {
                for (Object feature : list(steps.get(step))) flat.add(step + ":" + feature);
            }
            flats.add(flat);
        }
        check(flats.size() == biomes.size() && biomes.size() > 40, "every listed biome ordered");
        check(hasCommonOrder(flats), "the Highlands biomes admit one feature order");
    }

    /** Bounds of the river-bank part of the floodplain rule of gen_highlands.py (weirdness band beside the river). */
    private static final double[] FLOOD_W = {0.08, 0.15};
    private static final double[] FLOOD_C = {-0.11, 0.3};
    private static final double[] FLOOD_E = {-0.2225, 0.55};
    private static final double[] FLOOD_T = {-0.45, 0.2};
    /** Bounds of the mountain-valley part: the valley slice |w| < 0.08 at mountainous erosion, inland. */
    private static final double VALLEY_W = 0.08;
    private static final double[] VALLEY_C = {-0.11, 1.0};
    private static final double[] VALLEY_E = {-0.78, -0.375};
    private static final double[] VALLEY_T = {-0.45, 0.55};

    private static boolean bankRule(double t, double c, double e, double w) {
        return FLOOD_T[0] <= t && t <= FLOOD_T[1] && FLOOD_C[0] <= c && c <= FLOOD_C[1] && FLOOD_E[0] <= e
                && e <= FLOOD_E[1] && FLOOD_W[0] <= Math.abs(w) && Math.abs(w) <= FLOOD_W[1];
    }

    private static boolean valleyRule(double t, double c, double e, double w) {
        return VALLEY_T[0] <= t && t <= VALLEY_T[1] && VALLEY_C[0] <= c && c <= VALLEY_C[1] && VALLEY_E[0] <= e
                && e <= VALLEY_E[1] && Math.abs(w) <= VALLEY_W;
    }

    private static boolean floodRule(double t, double c, double e, double w) {
        return bankRule(t, c, e, w) || valleyRule(t, c, e, w);
    }

    /**
     * Floodplain selection in the Highlands list: every floodplain box is a surface box (depth 0 or 1) inside the
     * valley-floor rule, and a grid of surface climates resolved by nearest match (the game's rule: smallest sum
     * of squared distances to the boxes, offsets 0) picks the floodplain only inside the rule, and there for every
     * lowland humidity. Grid values avoid every box boundary, so no tie decides.
     */
    private static void floodplainSelection(List<Object> entries) {
        String flood = TerraIds.id(TerraIds.FLOODPLAIN);
        List<String> names = new ArrayList<>();
        List<double[][]> boxes = new ArrayList<>();
        int floodBoxes = 0, valleyBoxes = 0;
        for (Object element : entries) {
            Map<String, Object> entry = object(element);
            Map<String, Object> parameters = object(entry.get("parameters"));
            double[][] box = new double[6][];
            for (int axis = 0; axis < 6; axis++) {
                Object value = parameters.get(CLIMATE_AXES.get(axis));
                box[axis] = value instanceof Double point ? new double[] {point, point}
                        : new double[] {(Double) list(value).get(0), (Double) list(value).get(1)};
            }
            if (flood.equals(entry.get("biome"))) {
                floodBoxes++;
                check((box[4][0] == 0 && box[4][1] == 0) || (box[4][0] == 1 && box[4][1] == 1),
                        "floodplain only at the surface (depth 0 or 1)");
                boolean positive = box[5][0] >= 0;
                double wLow = positive ? box[5][0] : -box[5][1];
                double wHigh = positive ? box[5][1] : -box[5][0];
                boolean bank = wLow >= FLOOD_W[0] && wHigh <= FLOOD_W[1] && box[2][0] >= FLOOD_C[0]
                        && box[2][1] <= FLOOD_C[1] && box[3][0] >= FLOOD_E[0] && box[3][1] <= FLOOD_E[1]
                        && box[0][0] >= FLOOD_T[0] && box[0][1] <= FLOOD_T[1];
                boolean valley = box[5][0] >= -VALLEY_W && box[5][1] <= VALLEY_W && box[2][0] >= VALLEY_C[0]
                        && box[2][1] <= VALLEY_C[1] && box[3][0] >= VALLEY_E[0] && box[3][1] <= VALLEY_E[1]
                        && box[0][0] >= VALLEY_T[0] && box[0][1] <= VALLEY_T[1];
                check(bank != valley, "floodplain box on a river bank or a mountain valley floor: "
                        + java.util.Arrays.deepToString(box));
                if (valley) valleyBoxes++;
                check(number(parameters, "offset") == 0, "floodplain offset 0");
            }
            names.add((String) entry.get("biome"));
            boxes.add(box);
        }
        check(floodBoxes >= 4 && valleyBoxes >= 4, "floodplain boxes present: " + floodBoxes + ", valley " + valleyBoxes);
        double[] temperatures = {-0.8, -0.3, -0.1, 0.1, 0.4, 0.8};
        double[] humidities = {-0.5, -0.2, 0.0, 0.2, 0.5};
        double[] continents = {-0.3, -0.15, 0.0, 0.2, 0.5, 0.8};
        double[] erosions = {-0.5, -0.3, -0.1, 0.2, 0.5, 0.7};
        double[] weirdness = {-0.5, -0.12, -0.1, -0.05, 0.05, 0.1, 0.12, 0.5};
        int total = 0;
        int floods = 0;
        int ruled = 0;
        int core = 0;
        int coreFlood = 0;
        int valleyCore = 0;
        int valleyFlood = 0;
        Map<String, Integer> others = new java.util.TreeMap<>();
        for (int n = 0; n < 6 * 5 * 6 * 6 * 8; n++) {
            int rest = n;
            double t = temperatures[rest % 6];
            rest /= 6;
            double h = humidities[rest % 5];
            rest /= 5;
            double c = continents[rest % 6];
            rest /= 6;
            double e = erosions[rest % 6];
            rest /= 6;
            double w = weirdness[rest % 8];
            double[] point = {t, h, c, e, 0, w};
            String best = null;
            double bestDistance = Double.MAX_VALUE;
            for (int i = 0; i < boxes.size(); i++) {
                double distance = 0;
                for (int axis = 0; axis < 6; axis++) {
                    double d = Math.max(0, Math.max(boxes.get(i)[axis][0] - point[axis],
                            point[axis] - boxes.get(i)[axis][1]));
                    distance += d * d;
                }
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = names.get(i);
                }
            }
            total++;
            boolean rule = floodRule(t, c, e, w);
            if (rule) ruled++;
            if (flood.equals(best)) {
                floods++;
                check(rule, "floodplain only on the valley floor: " + java.util.Arrays.toString(point));
            }
            // Mountain valley floors, inland, drier half of the humidity range (maple and redwood keep the humid
            // part): every one is floodplain.
            if (valleyRule(t, c, e, w) && c > 0.03 && h <= 0.0) {
                valleyCore++;
                if (flood.equals(best)) valleyFlood++;
                else others.merge(best, 1, Integer::sum);
            }
            // Lowland humidities below the windswept erosion band: plains and forests there, all replaced.
            if (bankRule(t, c, e, w) && (h == -0.2 || h == 0.0) && e < 0.45) {
                core++;
                if (flood.equals(best)) coreFlood++;
                else others.merge(best, 1, Integer::sum);
            }
        }
        check(floods > 0 && core > 0 && coreFlood == core, "every lowland valley-floor climate is floodplain: "
                + coreFlood + " of " + core + ", others " + others);
        check(valleyCore > 0 && valleyFlood == valleyCore, "every dry mountain valley floor is floodplain: "
                + valleyFlood + " of " + valleyCore + ", others " + others);
        check(floods <= ruled && floods * 10 <= total, "the floodplain stays a small share of the surface");
        System.out.println("Highlands floodplain selection: " + floods + " of " + total + " surface grid climates ("
                + ruled + " inside the rule, " + coreFlood + " of " + core + " lowland river banks, " + valleyFlood
                + " of " + valleyCore + " dry mountain valley floors), " + floodBoxes + " parameter boxes (" + valleyBoxes
                + " valley)");
    }

    /** Every height gradient of the router either belongs to the bottom layers or reaches the raised ceiling. */
    private static void gradients(Object value, int top) {
        if (value instanceof Map<?, ?> map) {
            if ("minecraft:y_clamped_gradient".equals(map.get("type"))) {
                double to = (Double) map.get("to_y");
                check(to <= -40 || to >= top - 48, "gradient reaches the new top: " + map);
            }
            for (Object child : map.values()) gradients(child, top);
        } else if (value instanceof List<?> values) {
            for (Object child : values) gradients(child, top);
        }
    }

    /** Kahn's algorithm on the union of consecutive-feature links: true when no cycle exists. */
    private static boolean hasCommonOrder(List<List<String>> lists) {
        Map<String, Set<String>> next = new LinkedHashMap<>();
        Map<String, Integer> incoming = new LinkedHashMap<>();
        for (List<String> flat : lists) {
            for (int i = 0; i < flat.size(); i++) {
                next.computeIfAbsent(flat.get(i), key -> new TreeSet<>());
                incoming.putIfAbsent(flat.get(i), 0);
                if (i > 0 && next.get(flat.get(i - 1)).add(flat.get(i))) incoming.merge(flat.get(i), 1, Integer::sum);
            }
        }
        List<String> ready = new ArrayList<>();
        incoming.forEach((node, count) -> { if (count == 0) ready.add(node); });
        int sorted = 0;
        while (!ready.isEmpty()) {
            String node = ready.remove(ready.size() - 1);
            sorted++;
            for (String follower : next.get(node)) {
                if (incoming.merge(follower, -1, Integer::sum) == 0) ready.add(follower);
            }
        }
        return sorted == next.size();
    }

    /** Checks a random selector of checked tree features and returns the tree names it can pick. */
    private static Set<String> selector(String name) throws IOException {
        Map<String, Object> feature = object(load(DATA + "configured_feature/" + name + ".json"));
        check("minecraft:random_selector".equals(feature.get("type")), "selector type of " + name);
        Map<String, Object> config = object(feature.get("config"));
        List<String> picks = new ArrayList<>(List.of((String) config.get("default")));
        for (Object entry : list(config.get("features"))) {
            double chance = number(object(entry), "chance");
            check(chance > 0 && chance < 1, "selector chance in " + name);
            picks.add((String) object(entry).get("feature"));
        }
        Set<String> names = new TreeSet<>();
        for (String pick : picks) {
            check(pick.matches("jonacraft_terra:[a-z_]+_checked") && exists(DATA + "placed_feature/"
                    + pick.substring(pick.indexOf(':') + 1) + ".json"), "selector entry " + pick);
            check(names.add(pick.substring(pick.indexOf(':') + 1, pick.length() - "_checked".length())),
                    "selector entry listed once: " + pick);
        }
        return names;
    }

    /** Loads one of our placed features and checks that its configured feature file exists. */
    private static Map<String, Object> placedFeature(String id) throws IOException {
        check(id.startsWith("jonacraft_terra:"), "own placed feature: " + id);
        String path = id.substring(id.indexOf(':') + 1);
        Map<String, Object> placed = object(load(DATA + "placed_feature/" + path + ".json"));
        check(placed.get("feature") instanceof String feature && feature.startsWith("jonacraft_terra:")
                && exists(DATA + "configured_feature/" + feature.substring(feature.indexOf(':') + 1) + ".json"),
                "configured feature of " + id);
        check(placed.size() == 2, "placed feature keys of " + id);
        return placed;
    }

    private static List<String> placementTypes(Map<String, Object> placed) {
        List<String> types = new ArrayList<>();
        for (Object modifier : list(placed.get("placement"))) types.add((String) object(modifier).get("type"));
        return types;
    }

    private static void blockId(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        check(id.startsWith("jonacraft_terra:") && (TerraIds.BLOCKS.contains(path)
                || TerraIds.SIGN_BLOCKS.contains(path)), "registered block id: " + id);
    }

    /** Collects string values depth-first; with a key only the values stored under that key. */
    private static void strings(Object value, String key, List<String> out) {
        if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getValue() instanceof String text) {
                    if (key == null || key.equals(entry.getKey())) out.add(text);
                } else {
                    strings(entry.getValue(), key, out);
                }
            }
        } else if (value instanceof List<?> values) {
            for (Object element : values) {
                if (element instanceof String text) {
                    if (key == null) out.add(text);
                } else {
                    strings(element, key, out);
                }
            }
        }
    }

    private static boolean exists(String path) {
        return WorldgenDataSelfTest.class.getClassLoader().getResource(path) != null;
    }

    private static byte[] bytes(String path) throws IOException {
        try (InputStream in = WorldgenDataSelfTest.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new AssertionError("Missing resource: " + path);
            checks++;
            return in.readAllBytes();
        }
    }

    private static int int32(byte[] data, int at) {
        return (data[at] & 255) << 24 | (data[at + 1] & 255) << 16 | (data[at + 2] & 255) << 8 | data[at + 3] & 255;
    }

    private static void parserRejectsBrokenJson() {
        check(object(Json.parse("{\"a\":[1,-2.5e1,true,null,\"x\\n\\u0041\"]}")).get("a")
                .equals(java.util.Arrays.asList(1.0, -25.0, true, null, "x\nA")), "parser values");
        for (String broken : List.of("", "{", "{\"a\":1,}", "[1,]", "{\"a\":1}x", "{a:1}", "{\"a\":1,\"a\":2}",
                "[01]", "\"\\q\"", "[1 2]", "nul", "{\"a\" 1}", "// c\n{}")) {
            try {
                Json.parse(broken);
            } catch (IllegalArgumentException expected) {
                checks++;
                continue;
            }
            throw new AssertionError("Parser accepted broken JSON: " + broken);
        }
    }

    private static Object load(String path) throws IOException {
        try (InputStream in = WorldgenDataSelfTest.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new AssertionError("Missing resource: " + path);
            try {
                Object value = Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                checks++;
                return value;
            } catch (IllegalArgumentException e) {
                throw new AssertionError("Invalid JSON in " + path + ": " + e.getMessage());
            }
        }
    }

    private static void vanillaId(Object value) {
        check(value instanceof String id && id.matches("minecraft:[a-z0-9_]+"), "vanilla id: " + value);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        check(value instanceof Map, "expected object, got " + value);
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        check(value instanceof List, "expected array, got " + value);
        return (List<Object>) value;
    }

    private static double number(Map<String, Object> map, String key) {
        check(map.get(key) instanceof Double, "expected number at " + key);
        return (Double) map.get(key);
    }

    /**
     * World generation must be the same in every performance profile (docs/design/PERFORMANCE.md): no terra source or
     * data file may read the profile or the perf probe. The runtime half of this (equal block digests of the same
     * region under the performance and ultra profiles) is in the measurement notes.
     */
    private static void profileIndependence() throws IOException {
        java.nio.file.Path root = java.nio.file.Path.of("src", "main");
        if (!java.nio.file.Files.isDirectory(root)) root = java.nio.file.Path.of("terra", "src", "main");
        check(java.nio.file.Files.isDirectory(root), "terra sources found for the profile scan");
        List<String> banned = List.of("PerformanceProfile", "performance_profile", "JonaCraftCore.profile",
                "PerfProbe", "PerfLedger");
        int scanned = 0;
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(root)) {
            for (java.nio.file.Path file : (Iterable<java.nio.file.Path>) files::iterator) {
                String name = file.toString().replace('\\', '/');
                if (!java.nio.file.Files.isRegularFile(file) || !(name.endsWith(".java") || name.endsWith(".json"))) {
                    continue;
                }
                String text = java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
                for (String word : banned) check(!text.contains(word), name + " must not use " + word);
                scanned++;
            }
        }
        check(scanned > 50, "profile scan covered the terra sources (" + scanned + " files)");
    }

    private static void check(boolean value, String what) {
        if (!value) throw new AssertionError("Worldgen data check failed: " + what);
        checks++;
    }

    /** Minimal strict RFC 8259 parser: no comments, trailing commas or duplicate keys. Test use only. */
    private static final class Json {
        private final String text;
        private int at;

        private Json(String text) {
            this.text = text;
        }

        static Object parse(String text) {
            Json json = new Json(text);
            Object value = json.value(0);
            json.space();
            if (json.at != text.length()) throw json.error("trailing content");
            return value;
        }

        private Object value(int depth) {
            if (depth > 64) throw error("nesting too deep");
            space();
            if (at >= text.length()) throw error("unexpected end");
            char c = text.charAt(at);
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (literal("true")) return Boolean.TRUE;
            if (literal("false")) return Boolean.FALSE;
            if (literal("null")) return null;
            return number();
        }

        private Map<String, Object> object(int depth) {
            Map<String, Object> map = new LinkedHashMap<>();
            at++;
            space();
            if (peek('}')) return map;
            while (true) {
                space();
                if (at >= text.length() || text.charAt(at) != '"') throw error("expected key");
                String key = string();
                space();
                expect(':');
                Object value = value(depth + 1);
                if (map.containsKey(key)) throw error("duplicate key " + key);
                map.put(key, value);
                space();
                if (peek('}')) return map;
                expect(',');
            }
        }

        private List<Object> array(int depth) {
            List<Object> values = new ArrayList<>();
            at++;
            space();
            if (peek(']')) return values;
            while (true) {
                values.add(value(depth + 1));
                space();
                if (peek(']')) return values;
                expect(',');
            }
        }

        private String string() {
            StringBuilder out = new StringBuilder();
            at++;
            while (true) {
                if (at >= text.length()) throw error("unterminated string");
                char c = text.charAt(at++);
                if (c == '"') return out.toString();
                if (c < 0x20) throw error("control character in string");
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                if (at >= text.length()) throw error("unterminated escape");
                char escape = text.charAt(at++);
                switch (escape) {
                    case '"', '\\', '/' -> out.append(escape);
                    case 'b' -> out.append('\b');
                    case 'f' -> out.append('\f');
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case 'u' -> {
                        if (at + 4 > text.length() || !text.substring(at, at + 4).matches("[0-9a-fA-F]{4}"))
                            throw error("bad unicode escape");
                        out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                        at += 4;
                    }
                    default -> throw error("bad escape");
                }
            }
        }

        private Double number() {
            int start = at;
            while (at < text.length() && "+-.eE0123456789".indexOf(text.charAt(at)) >= 0) at++;
            String token = text.substring(start, at);
            if (!token.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) throw error("bad value");
            return Double.valueOf(token);
        }

        private boolean literal(String word) {
            if (!text.startsWith(word, at)) return false;
            at += word.length();
            return true;
        }

        private boolean peek(char c) {
            if (at < text.length() && text.charAt(at) == c) {
                at++;
                return true;
            }
            return false;
        }

        private void expect(char c) {
            if (!peek(c)) throw error("expected '" + c + "'");
        }

        private void space() {
            while (at < text.length() && " \t\r\n".indexOf(text.charAt(at)) >= 0) at++;
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at offset " + at);
        }
    }
}
