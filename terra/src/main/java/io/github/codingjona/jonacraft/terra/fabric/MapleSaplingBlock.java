package io.github.codingjona.jonacraft.terra.fabric;

import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Vanilla sapling behaviour; the subclass only exists because the vanilla constructor is protected. */
public final class MapleSaplingBlock extends SaplingBlock {
    public MapleSaplingBlock(TreeGrower grower, BlockBehaviour.Properties properties) {
        super(grower, properties);
    }
}
