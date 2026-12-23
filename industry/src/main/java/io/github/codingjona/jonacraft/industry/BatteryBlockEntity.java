package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.ElectricNet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A battery's charge in energy units, saved with the block; changed only by {@link ElectricGrid#balance}. */
public final class BatteryBlockEntity extends BlockEntity {
    private int stored;

    public BatteryBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftIndustry.BATTERY_ENTITY, pos, state);
    }

    public int stored() { return stored; }

    void change(int delta) {
        int now = Math.max(0, Math.min(ElectricNet.BATTERY_CAPACITY, stored + delta));
        if (now != stored) {
            stored = now;
            setChanged();
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Stored", stored);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        stored = Math.max(0, Math.min(ElectricNet.BATTERY_CAPACITY, tag.getInt("Stored")));
    }
}
