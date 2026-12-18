package io.github.codingjona.jonacraft.terra;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Chooses a biome id from a {@link TerrainPreview.Sample}.
 * Pure and deterministic: the result depends only on the sample and the rule table,
 * so it is identical regardless of chunk order, threads or cache state.
 * Not yet connected to Minecraft biome registration.
 */
public final class BiomeSelector {
    public static final String NAMESPACE = "jonacraft_terra";
    public static final String RIVER = NAMESPACE + ":river";
    public static final String ALPINE_MEADOW = NAMESPACE + ":alpine_meadow";
    public static final String OLD_GROWTH_REDWOOD = NAMESPACE + ":old_growth_redwood";
    public static final String MAPLE_WOOD = NAMESPACE + ":maple_wood";
    public static final String VALLEY_MEADOW = NAMESPACE + ":valley_meadow";

    /** First vertical slice: forest beside a mountain valley with one river. */
    public static BiomeSelector verticalSlice() {
        return new BiomeSelector(RIVER, VALLEY_MEADOW, List.of(
                new BiomeRule(ALPINE_MEADOW, 150, TerrainPreview.MAX_SURFACE, 0.25, 0.60, 0.35),
                new BiomeRule(OLD_GROWTH_REDWOOD, 70, 149, 0.50, 0.85, 0.20),
                new BiomeRule(MAPLE_WOOD, 70, 149, 0.45, 0.60, 0.20)));
    }

    private final String river;
    private final String fallback;
    private final List<BiomeRule> rules;

    /**
     * @param river    id used for every column inside the river channel
     * @param fallback id used when no rule allows the surface height
     * @param rules    candidate rules; ties are broken by id so rule order never matters
     */
    public BiomeSelector(String river, String fallback, List<BiomeRule> rules) {
        Objects.requireNonNull(rules);
        if (rules.isEmpty() || rules.size() > 256) throw new IllegalArgumentException("Need 1-256 biome rules");
        Set<String> ids = new HashSet<>();
        ids.add(validId(river));
        if (!ids.add(validId(fallback))) throw new IllegalArgumentException("River and fallback must differ");
        for (BiomeRule rule : rules) {
            if (!ids.add(rule.id())) throw new IllegalArgumentException("Duplicate biome id: " + rule.id());
        }
        this.river = river;
        this.fallback = fallback;
        List<BiomeRule> sorted = new ArrayList<>(rules);
        sorted.sort(Comparator.comparing(BiomeRule::id));
        this.rules = List.copyOf(sorted);
    }

    public String select(TerrainPreview.Sample sample) {
        Objects.requireNonNull(sample);
        if (sample.inChannel()) return river;
        String best = fallback;
        double bestScore = Double.POSITIVE_INFINITY;
        for (BiomeRule rule : rules) {
            if (!rule.allows(sample.surface())) continue;
            double score = rule.score(sample.temperature(), sample.moisture());
            if (score < bestScore) {
                bestScore = score;
                best = rule.id();
            }
        }
        return best;
    }

    /** Every id this selector can return, in a stable order. */
    public List<String> ids() {
        List<String> all = new ArrayList<>();
        all.add(river);
        all.add(fallback);
        rules.forEach(rule -> all.add(rule.id()));
        return List.copyOf(all);
    }

    private static String validId(String id) {
        Objects.requireNonNull(id);
        if (!id.matches("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,64}"))
            throw new IllegalArgumentException("Invalid biome id: " + id);
        return id;
    }
}
