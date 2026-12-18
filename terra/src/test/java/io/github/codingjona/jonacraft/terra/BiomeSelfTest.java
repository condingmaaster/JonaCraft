package io.github.codingjona.jonacraft.terra;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public final class BiomeSelfTest {
    private static int checks;

    public static void main(String[] args) {
        BiomeSelector selector = BiomeSelector.verticalSlice();
        check(selector.ids().size() == 5 && new HashSet<>(selector.ids()).size() == 5);
        for (long seed : new long[]{1, 42, -42, 764201, -920175}) verify(selector, seed);
        ruleOrderDoesNotMatter();
        invalidInputRejected();
        System.out.println("BiomeSelfTest passed: " + checks + " checks (pure selection, no Minecraft biomes)");
    }

    private static void verify(BiomeSelector selector, long seed) {
        TerrainPreview preview = new TerrainPreview(seed);
        Set<String> known = new HashSet<>(selector.ids());
        Set<String> seen = new HashSet<>();
        int isolated = 0, total = 0;
        for (int z = -640; z <= 640; z += 8) {
            for (int x = -640; x <= 640; x += 8) {
                var sample = preview.sample(x, z);
                String biome = selector.select(sample);
                check(known.contains(biome));
                check(biome.equals(BiomeSelector.RIVER) == sample.inChannel());
                if (biome.equals(BiomeSelector.ALPINE_MEADOW)) check(sample.surface() >= 150);
                if (biome.equals(BiomeSelector.MAPLE_WOOD) || biome.equals(BiomeSelector.OLD_GROWTH_REDWOOD))
                    check(sample.surface() >= 70 && sample.surface() < 150);
                if (biome.equals(BiomeSelector.VALLEY_MEADOW)) check(sample.surface() < 70);
                // Same input, same answer: a fresh sampler and selector must agree.
                check(biome.equals(BiomeSelector.verticalSlice().select(new TerrainPreview(seed).sample(x, z))));
                seen.add(biome);
                total++;
                if (!biome.equals(selector.select(preview.sample(x + 8, z)))
                        && !biome.equals(selector.select(preview.sample(x - 8, z)))
                        && !biome.equals(selector.select(preview.sample(x, z + 8)))
                        && !biome.equals(selector.select(preview.sample(x, z - 8)))) isolated++;
            }
        }
        // The slice region must show the river, the valley, both forests and the high meadow.
        check(seen.equals(known));
        // Regions should be coherent, not a patchwork of single-cell biomes.
        check(isolated * 1000 <= total);
    }

    private static void ruleOrderDoesNotMatter() {
        List<BiomeRule> rules = new ArrayList<>(List.of(
                new BiomeRule("test:a", 48, 244, 0.5, 0.5, 0.2),
                new BiomeRule("test:b", 48, 244, 0.5, 0.5, 0.2),
                new BiomeRule("test:c", 100, 244, 0.2, 0.2, 0.2)));
        BiomeSelector reference = new BiomeSelector("test:river", "test:fallback", rules);
        Random random = new Random(11);
        for (int round = 0; round < 20; round++) {
            Collections.shuffle(rules, random);
            BiomeSelector shuffled = new BiomeSelector("test:river", "test:fallback", rules);
            for (int i = 0; i < 200; i++) {
                var sample = new TerrainPreview.Sample(48 + random.nextInt(197), 0, 20, random.nextInt(10) == 0,
                        random.nextDouble(), random.nextDouble());
                check(reference.select(sample).equals(shuffled.select(sample)));
            }
        }
        // Exact tie between a and b resolves to the smaller id.
        check(reference.select(new TerrainPreview.Sample(60, 0, 20, false, 0.5, 0.5)).equals("test:a"));
        // No rule allows the height: fallback.
        BiomeSelector high = new BiomeSelector("test:river", "test:fallback",
                List.of(new BiomeRule("test:c", 100, 244, 0.2, 0.2, 0.2)));
        check(high.select(new TerrainPreview.Sample(60, 0, 20, false, 0.2, 0.2)).equals("test:fallback"));
        check(high.select(new TerrainPreview.Sample(60, 0, 20, true, 0.2, 0.2)).equals("test:river"));
    }

    private static void invalidInputRejected() {
        rejects(() -> new BiomeRule("NoNamespace", 48, 244, 0.5, 0.5, 0.2));
        rejects(() -> new BiomeRule("test:a", 200, 100, 0.5, 0.5, 0.2));
        rejects(() -> new BiomeRule("test:a", 0, 100, 0.5, 0.5, 0.2));
        rejects(() -> new BiomeRule("test:a", 48, 244, 1.5, 0.5, 0.2));
        rejects(() -> new BiomeRule("test:a", 48, 244, 0.5, Double.NaN, 0.2));
        rejects(() -> new BiomeRule("test:a", 48, 244, 0.5, 0.5, 0));
        rejects(() -> new BiomeRule("test:a", 48, 244, 0.5, 0.5, Double.NaN));
        BiomeRule a = new BiomeRule("test:a", 48, 244, 0.5, 0.5, 0.2);
        rejects(() -> new BiomeSelector("test:river", "test:fallback", List.of()));
        rejects(() -> new BiomeSelector("test:river", "test:fallback", List.of(a, a)));
        rejects(() -> new BiomeSelector("test:river", "test:river", List.of(a)));
        rejects(() -> new BiomeSelector("test:a", "test:fallback", List.of(a)));
        rejects(() -> new BiomeSelector("test:river", "test:fallback", null));
        rejects(() -> BiomeSelector.verticalSlice().select(null));
    }

    private static void rejects(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException | NullPointerException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Expected rejection at " + checks);
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("Biome check failed at " + checks);
        checks++;
    }
}
