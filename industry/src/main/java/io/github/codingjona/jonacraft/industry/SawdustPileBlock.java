package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Thin layered sawdust around a saw bench. Shapes, layer property, support rule and replaceability are
 * those of snow layers; unlike snow it never melts. Water flow washes it away (not solid), it burns, and
 * breaking it drops sawdust per layer (loot table). Grown only by {@link ProcessingBlockEntity}.
 */
public final class SawdustPileBlock extends SnowLayerBlock {
    public static final MapCodec<SawdustPileBlock> CODEC = simpleCodec(SawdustPileBlock::new);

    public SawdustPileBlock(Properties properties) { super(properties); }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Override public MapCodec<SnowLayerBlock> codec() { return (MapCodec) CODEC; }

    /** Sawdust does not melt in light; the block is not randomly ticking anyway. */
    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) { }
}
