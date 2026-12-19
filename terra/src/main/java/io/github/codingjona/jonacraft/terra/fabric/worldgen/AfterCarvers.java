package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Places the features of the placed-feature tag {@code jonacraft_terra:after_carvers} in a chunk right after its
 * carvers (called by {@code ChunkStatusTasksMixin}), through a {@link ChunkLocalRegion}.
 *
 * <p>Why there: when a chunk decorates, its neighbours may or may not have decorated already, and their features
 * (ores, sculk, stone blobs, lichen, geodes) write across the border into it. Which of those writes a feature of
 * the chunk sees therefore depends on the order the worker threads finish chunks in, which differs between two
 * runs of one seed. After its own carvers and before anyone decorates, a chunk holds only noise, surface and
 * carvers, which are identical in every run, and no other chunk writes into it until it is done here (a neighbour
 * only decorates once all its neighbours have their carvers). A feature that reads and writes only this chunk at
 * this point therefore places the same blocks for a seed in every run.
 *
 * <p>Seeds: the decoration seed of the chunk, as vanilla, with the feature's index in the tag and step
 * {@link #STEP}, which no vanilla step uses, so these features never share a seed with a decoration feature.
 * The clusters are in {@code #minecraft:features_cannot_replace}, so later lakes, geodes and dungeons, which may
 * run in either order, leave them alone.
 *
 * <p>Failures: a feature that throws is logged (once per server start) and skipped, and the chunk continues. These
 * are cosmetic features (citrine), so unlike vanilla decoration, where an exception fails the chunk, they must
 * never stop world generation; a skipped feature may have written part of its blocks. A missing or empty tag
 * (broken data pack) is also logged once and means no features here.
 */
public final class AfterCarvers {
    public static final TagKey<PlacedFeature> TAG = TagKey.create(Registries.PLACED_FEATURE,
            JonaCraftTerra.id("after_carvers"));
    /** Generation step index used for the feature seeds (vanilla uses 0 to 10). */
    public static final int STEP = 100;

    private static final AtomicBoolean WARNED_TAG = new AtomicBoolean();
    private static final AtomicBoolean WARNED_FAILURE = new AtomicBoolean();

    private AfterCarvers() {}

    /** Lets the next server start log its warnings again (called when a server stops). */
    public static void resetWarnings() {
        WARNED_TAG.set(false);
        WARNED_FAILURE.set(false);
    }

    public static void place(ServerLevel level, ChunkGenerator generator, StaticCache2D<GenerationChunkHolder> cache,
            ChunkStep step, ChunkAccess chunk) {
        if (!HighlandsOnly.applies(generator)) return;
        var features = level.registryAccess().registryOrThrow(Registries.PLACED_FEATURE).getTag(TAG);
        if (features.isEmpty() || features.get().size() == 0) {
            if (!WARNED_TAG.getAndSet(true)) {
                JonaCraftTerra.LOGGER.warn("Placed-feature tag #{} is missing or empty: no citrine grottos are"
                        + " generated (check the jonacraft_terra data and data packs)", TAG.location());
            }
            return;
        }
        ChunkPos pos = chunk.getPos();
        ChunkLocalRegion region = new ChunkLocalRegion(level, cache, step, chunk);
        WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(0L));
        long seed = random.setDecorationSeed(level.getSeed(), pos.getMinBlockX(), pos.getMinBlockZ());
        var origin = SectionPos.of(pos, chunk.getMinSection()).origin();
        HolderSet<PlacedFeature> set = features.get();
        for (int index = 0; index < set.size(); index++) {
            Holder<PlacedFeature> feature = set.get(index);
            random.setFeatureSeed(seed, index, STEP);
            String name = feature.unwrapKey().map(key -> key.location().toString()).orElse("?");
            region.setCurrentlyGenerating(() -> "after carvers: " + name);
            try {
                feature.value().place(region, generator, random, origin);
            } catch (RuntimeException e) {
                if (!WARNED_FAILURE.getAndSet(true)) {
                    JonaCraftTerra.LOGGER.error("After-carvers feature {} failed in chunk {}; skipped there (logged"
                            + " once per server start, later failures are skipped silently)", name, pos, e);
                }
            } finally {
                region.setCurrentlyGenerating(null);
            }
        }
    }
}
