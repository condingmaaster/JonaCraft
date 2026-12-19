package io.github.codingjona.jonacraft.furniture;

import io.github.codingjona.jonacraft.furniture.logic.LampCharge;
import io.github.codingjona.jonacraft.furniture.logic.LampFuel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Oil of one lamp, in ticks of light ({@code Fuel}), and the burn accounting: {@code Burning} is true while the lamp is
 * lit and being charged, {@code LastBurn} the game time of the last charge. Nothing ticks here; the lamp block's
 * scheduled check calls {@link #burnTo}. The client never needs the exact amount (the block state shows the level), so
 * nothing is sent.
 */
public class OilLampBlockEntity extends BlockEntity {
    private int fuel;
    private boolean burning;
    private long lastBurn;

    public OilLampBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftFurniture.OIL_LAMP, pos, state);
    }

    public int fuel() {
        return fuel;
    }

    /** Pours in one bottle if all of it fits. */
    boolean fill() {
        if (!LampFuel.canFill(fuel)) {
            return false;
        }
        fuel = LampFuel.fill(fuel);
        setChanged();
        return true;
    }

    /** The lamp was lit: charging starts now. */
    void startBurning(long now) {
        burning = true;
        lastBurn = now;
        setChanged();
    }

    /** Charges the time since the last charge (at most one check interval); starts charging if it had not. */
    void burnTo(long now) {
        if (burning) {
            fuel = LampFuel.burn(fuel, now, lastBurn);
        }
        burning = true;
        lastBurn = now;
        setChanged();
    }

    /** The lamp went out: charges the last partial interval and stops. */
    void stopBurning(long now) {
        if (burning) {
            fuel = LampFuel.burn(fuel, now, lastBurn);
            burning = false;
            setChanged();
        }
    }

    /** Placing a lamp item: takes over its oil (the lit state is in the block state; the first check starts burning). */
    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        LampCharge charge = input.get(LampComponents.LAMP_CHARGE);
        if (charge != null) {
            fuel = LampFuel.clamp(charge.fuel());
            setChanged();
        }
    }

    /**
     * Breaking: the lamp drops with its oil (charged up to now if it burns) and unlit, so it is never found lit in
     * a drop; an empty lamp adds nothing and drops as a plain, stackable lamp.
     */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        int left = burning && level != null ? LampFuel.burn(fuel, level.getGameTime(), lastBurn) : fuel;
        LampCharge charge = new LampCharge(left, false, 0L);
        if (!charge.isBlank()) {
            components.set(LampComponents.LAMP_CHARGE, charge);
            components.set(DataComponents.MAX_STACK_SIZE, LampComponents.CHARGED_STACK);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        fuel = LampFuel.clamp(tag.getInt("Fuel"));
        burning = tag.getBoolean("Burning");
        lastBurn = tag.getLong("LastBurn");
        // A live change (the data command) rather than a chunk load: bring the block state's level and flame up to
        // date at the next tick. Chunk loads have no level yet and need nothing, the state was saved with the data.
        if (level != null && !level.isClientSide) {
            OilLamps.checkNextTick(level, worldPosition, getBlockState().getBlock());
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Fuel", fuel);
        tag.putBoolean("Burning", burning);
        tag.putLong("LastBurn", lastBurn);
    }
}
