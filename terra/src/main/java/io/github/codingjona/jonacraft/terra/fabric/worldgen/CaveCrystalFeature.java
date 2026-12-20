package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.codingjona.jonacraft.terra.CrystalGrotto;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * A crystal grotto: from a cave-air origin, tries random air blocks within {@code radius} and grows a cluster
 * from any stone face next to them (floor, wall or ceiling, chosen at random among the faces present). Larger
 * clusters grow near the centre, small ones at the edge. Highlands only (see {@link HighlandsOnly}).
 *
 * <p>The rule is {@link CrystalGrotto}: every read and write stays in the origin's chunk. The feature is not
 * listed in any biome; {@link AfterCarvers} runs it right after the carvers of the chunk, when the chunk holds
 * only terrain that every run generates the same, so the clusters of a seed do not depend on the order in which
 * chunks are decorated.
 */
public final class CaveCrystalFeature extends Feature<CaveCrystalFeature.Config> {
    public record Config(Block small, Block medium, Block large, int radius, int tries) implements FeatureConfiguration {
        public static final Codec<Config> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("small").forGetter(Config::small),
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("medium").forGetter(Config::medium),
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("large").forGetter(Config::large),
                Codec.intRange(1, 7).fieldOf("radius").forGetter(Config::radius),
                Codec.intRange(1, 128).fieldOf("tries").forGetter(Config::tries)
        ).apply(instance, Config::new));
    }

    public CaveCrystalFeature() {
        super(Config.CODEC);
    }

    @Override public boolean place(FeaturePlaceContext<Config> context) {
        if (!HighlandsOnly.applies(context.chunkGenerator())) return false;
        Config config = context.config();
        RandomSource random = context.random();
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        var clusters = CrystalGrotto.plan(origin.getX(), origin.getY(), origin.getZ(), config.radius(), config.tries(),
                new CrystalGrotto.Draws() {
                    @Override public int nextInt(int bound) {
                        return random.nextInt(bound);
                    }

                    @Override public double nextDouble() {
                        return random.nextDouble();
                    }
                },
                new CrystalGrotto.Cells() {
                    @Override public boolean air(int x, int y, int z) {
                        return level.getBlockState(pos.set(x, y, z)).isAir();
                    }

                    @Override public boolean support(int x, int y, int z, int face) {
                        BlockState stone = level.getBlockState(pos.set(x, y, z));
                        return stone.is(BlockTags.BASE_STONE_OVERWORLD)
                                && stone.isFaceSturdy(level, pos, FACES[face]);
                    }
                });
        Block[] sizes = {config.small(), config.medium(), config.large()};
        for (CrystalGrotto.Cluster cluster : clusters) {
            BlockState state = sizes[cluster.size()].defaultBlockState();
            if (state.hasProperty(AmethystClusterBlock.FACING)) {
                state = state.setValue(AmethystClusterBlock.FACING, FACES[cluster.facing()]);
            }
            level.setBlock(pos.set(cluster.x(), cluster.y(), cluster.z()), state, 2);
        }
        return !clusters.isEmpty();
    }

    private static final Direction[] FACES = Direction.values();
}
