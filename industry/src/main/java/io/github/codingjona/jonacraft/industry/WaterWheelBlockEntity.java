package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.SpinMotion;
import io.github.codingjona.jonacraft.industry.logic.WaterWheelRule;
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
 * it looks at the eight positions around it, works out its power with {@link WaterWheelRule} and renews its
 * leases along the axle through {@link RotationGrid}. Positions in chunks that are not loaded stop the
 * wheel rather than being loaded. Nothing needs saving: the power is recomputed, and is written to the tag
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

    /** Looks at the eight positions around the wheel in its plane; never loads a chunk. */
    private int measure(Level level, BlockPos pos, BlockState state) {
        if (!state.hasProperty(WaterWheelBlock.AXIS)) return 0;
        boolean alongX = state.getValue(WaterWheelBlock.AXIS) == Direction.Axis.X;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int flowing = 0;
        for (int side = -1; side <= 1; side++) {
            for (int up = -1; up <= 1; up++) {
                if (side == 0 && up == 0) continue;
                cursor.set(pos.getX() + (alongX ? 0 : side), pos.getY() + up, pos.getZ() + (alongX ? side : 0));
                if (!level.isLoaded(cursor)) return 0;
                if (level.getBlockState(cursor).blocksMotion()) return WaterWheelRule.power(flowing, true);
                FluidState fluid = level.getFluidState(cursor);
                if (fluid.is(FluidTags.WATER) && !fluid.isSource()) flowing++;
            }
        }
        return WaterWheelRule.power(flowing, false);
    }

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
