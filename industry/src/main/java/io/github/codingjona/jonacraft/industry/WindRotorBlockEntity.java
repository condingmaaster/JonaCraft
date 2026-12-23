package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import io.github.codingjona.jonacraft.industry.logic.SpinMotion;
import io.github.codingjona.jonacraft.industry.logic.WindRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Measures the wind about once a second (staggered by position) and sends it into the line along the rotor's axis,
 * like the creative motor does. Reads at most {@link WindRule#CELLS} block states plus one sky test per second.
 * The measured values are kept only for the status line and the client update; nothing needs saving.
 */
public final class WindRotorBlockEntity extends BlockEntity {
    private static final String POWER_KEY = "Power";
    private static final String FREE_KEY = "Free";
    private static final String WIND_KEY = "Wind";

    private final SpinMotion motion = new SpinMotion();
    private int power;
    private int free;
    private int wind;

    public WindRotorBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftIndustry.WIND_ROTOR_ENTITY, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WindRotorBlockEntity rotor) {
        if (Math.floorMod(level.getGameTime() + pos.asLong() * 31L, (long) RotationGrid.INTERVAL) != 0) return;
        rotor.measure(level, pos, state);
    }

    void measure(Level level, BlockPos pos, BlockState state) {
        boolean sky = level.canSeeSky(pos.above());
        int windNow = WindRule.wind(pos.getY(), sky, level.isRaining(), level.isThundering(), level.getGameTime(),
                pos.asLong());
        int freeNow = windNow > 0 ? countFree(level, pos, state) : 0;
        int now = WindRule.power(windNow, freeNow);
        // Also sent when dropping to 0, so the leases are withdrawn at once.
        if (now > 0 || power > 0) RotationGrid.transmit(level, pos, now);
        if (now != power || freeNow != free || windNow != wind) {
            power = now;
            free = freeNow;
            wind = windNow;
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        }
    }

    /** Cells of the 5 x 5 plane across the axis (centre excluded) that do not block, as the blades see them. */
    private static int countFree(Level level, BlockPos pos, BlockState state) {
        boolean alongX = state.getValue(WindRotorBlock.AXIS) == net.minecraft.core.Direction.Axis.X;
        int free = 0;
        BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
        for (int a = -2; a <= 2; a++) {
            for (int b = -2; b <= 2; b++) {
                if (a == 0 && b == 0) continue;
                // Axis X: the plane is Y/Z; axis Z: the plane is X/Y.
                if (alongX) cell.set(pos.getX(), pos.getY() + a, pos.getZ() + b);
                else cell.set(pos.getX() + b, pos.getY() + a, pos.getZ());
                BlockState there = level.getBlockState(cell);
                if (there.getCollisionShape(level, cell).isEmpty()) free++;
            }
        }
        return free;
    }

    public int power() { return power; }
    public int free() { return free; }
    public int wind() { return wind; }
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
        tag.putInt(FREE_KEY, free);
        tag.putInt(WIND_KEY, wind);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        power = Math.max(0, Math.min(RotationNetwork.MAX_POWER, tag.getInt(POWER_KEY)));
        free = Math.max(0, Math.min(WindRule.CELLS, tag.getInt(FREE_KEY)));
        wind = Math.max(0, Math.min(WindRule.MAX_POWER, tag.getInt(WIND_KEY)));
        motion.setPower(power);
    }
}
