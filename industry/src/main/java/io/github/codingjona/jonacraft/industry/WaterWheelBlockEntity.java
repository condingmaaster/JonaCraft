package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.SpinMotion;
import io.github.codingjona.jonacraft.industry.logic.WaterWheelRule;
import io.github.codingjona.jonacraft.industry.logic.WheelGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * Rotation source. About once a second (staggered by position, so wheels do not all work in the same tick)
 * it looks at the water around its body, works out its power with {@link WaterWheelRule} and renews its
 * leases along the axle through {@link RotationGrid}. Positions in chunks that are not loaded are never
 * loaded. Nothing needs saving: the power is recomputed, and is written to the tag
 * only for the client.
 */
public final class WaterWheelBlockEntity extends BlockEntity {
    private static final String POWER_KEY = "Power";
    /** The big wheel turns slower than the thin shafts it drives. */
    private static final float GEAR = 0.4f;

    private final SpinMotion motion = new SpinMotion(GEAR);
    private int power;

    public WaterWheelBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftIndustry.WATER_WHEEL_ENTITY, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WaterWheelBlockEntity wheel) {
        if (Math.floorMod(level.getGameTime() + pos.asLong() * 31L, (long) RotationGrid.INTERVAL) != 0) return;
        int now = wheel.measure(level, pos, state);
        // Also called without power, so the leases are withdrawn at once when the water is gone.
        if (now > 0 || wheel.power > 0) RotationGrid.transmit(level, pos, now);
        if (now == wheel.power) return;
        wheel.power = now;
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
    }

    /**
     * Works out the power; never loads a chunk and looks at no more than twenty-eight positions.
     *
     * <p>With its body in place the wheel is driven by flowing water in the twelve positions straight out
     * from the body (below, above and beside it). A hub without a body first tries to form it, which
     * needs the eight positions free and dry; where that is not so it keeps the rule it had before bodies
     * existed: flowing water in the eight positions
     * around the hub drives it and anything solid there jams it.
     */
    private int measure(Level level, BlockPos pos, BlockState state) {
        if (!state.hasProperty(WaterWheelBlock.AXIS)) return 0;
        Direction.Axis axis = state.getValue(WaterWheelBlock.AXIS);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        if (!WaterWheelBlock.bodyComplete(level, pos, axis) && !WaterWheelBlock.formBody(level, pos, axis, false)) {
            int flowing = 0;
            for (int[] at : WheelGeometry.spots()) {
                WaterWheelBlock.spot(cursor, pos, axis, at[0], at[1]);
                if (!level.isLoaded(cursor)) return 0;
                BlockState there = level.getBlockState(cursor);
                if (WaterWheelBlock.isPart(there, axis, at[0], at[1])) continue;
                if (there.blocksMotion()) return WaterWheelRule.power(flowing, true);
                if (flows(there.getFluidState())) flowing++;
            }
            return WaterWheelRule.power(flowing, false);
        }
        int flowing = 0;
        for (int[] at : WheelGeometry.ring()) {
            WaterWheelBlock.spot(cursor, pos, axis, at[0], at[1]);
            if (level.isLoaded(cursor) && flows(level.getFluidState(cursor))) flowing++;
        }
        return WaterWheelRule.power(flowing, false);
    }

    private static boolean flows(FluidState fluid) {
        return fluid.is(FluidTags.WATER) && !fluid.isSource();
    }

    /** Degrees per tick the wheel turns at for its current power; the same value on server and client. */
    public float degreesPerTick() { return SpinMotion.speedFor(power) * GEAR; }

    public int power() { return power; }

    /** Client-side prediction of the turn; advanced by the renderer only. */
    public SpinMotion motion() { return motion; }

    @Override public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(POWER_KEY, power);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        power = Math.max(0, Math.min(WaterWheelRule.MAX_POWER, tag.getInt(POWER_KEY)));
        motion.setPower(power);
    }
}
