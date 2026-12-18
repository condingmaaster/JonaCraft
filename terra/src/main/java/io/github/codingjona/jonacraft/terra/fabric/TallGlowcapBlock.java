package io.github.codingjona.jonacraft.terra.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** Two-block glowcap: the vanilla double plant, but standing on any full solid block like the small one. */
public final class TallGlowcapBlock extends DoublePlantBlock {
    public TallGlowcapBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return state.isSolidRender(level, pos);
    }
}
