package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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
 * clusters grow near the centre, small ones at the edge. Highlands only (see {@link HighlandsOnly}); every
 * write stays within {@code radius} (at most 7) of an origin inside the chunk, so inside the 3x3 chunk area
 * the game allows.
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
        int radius = config.radius();
        int tries = config.tries();
        // Every random number is drawn up front, the same count whatever the world looks like. The world read
        // below can depend on the order neighbouring chunks finished in; drawing only after a successful read
        // would let that order shift every later roll (and the rolls of the placements after this one).
        int[] offsets = new int[tries * 3];
        int[][] order = new int[tries][FACES.length];
        double[] rolls = new double[tries];
        for (int attempt = 0; attempt < tries; attempt++) {
            for (int axis = 0; axis < 3; axis++) offsets[attempt * 3 + axis] = random.nextInt(2 * radius + 1) - radius;
            int[] faces = order[attempt];
            for (int i = 0; i < faces.length; i++) faces[i] = i;
            // Random face order, so floors, walls and ceilings are equally likely where all exist.
            for (int i = faces.length - 1; i > 0; i--) {
                int j = random.nextInt(i + 1);
                int swap = faces[i];
                faces[i] = faces[j];
                faces[j] = swap;
            }
            rolls[attempt] = random.nextDouble();
        }
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        if (!level.getBlockState(origin).isAir()) return false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos support = new BlockPos.MutableBlockPos();
        int placed = 0;
        for (int attempt = 0; attempt < tries; attempt++) {
            int dx = offsets[attempt * 3], dy = offsets[attempt * 3 + 1], dz = offsets[attempt * 3 + 2];
            double distance = (dx * dx + dy * dy + dz * dz) / (double) (radius * radius);
            if (distance > 1) continue;
            pos.setWithOffset(origin, dx, dy, dz);
            if (!level.getBlockState(pos).isAir()) continue;
            double roll = rolls[attempt];
            Block block = roll < 0.55 * (1 - distance) ? config.large()
                    : roll < 0.85 - 0.3 * distance ? config.medium() : config.small();
            for (int face : order[attempt]) {
                Direction towards = FACES[face];
                support.setWithOffset(pos, towards);
                BlockState stone = level.getBlockState(support);
                if (!stone.is(BlockTags.BASE_STONE_OVERWORLD)
                        || !stone.isFaceSturdy(level, support, towards.getOpposite())) {
                    continue;
                }
                BlockState cluster = block.defaultBlockState();
                if (cluster.hasProperty(AmethystClusterBlock.FACING)) {
                    cluster = cluster.setValue(AmethystClusterBlock.FACING, towards.getOpposite());
                }
                if (!cluster.canSurvive(level, pos)) continue;
                level.setBlock(pos, cluster, 2);
                placed++;
                break;
            }
        }
        return placed > 0;
    }

    private static final Direction[] FACES = Direction.values();
}
