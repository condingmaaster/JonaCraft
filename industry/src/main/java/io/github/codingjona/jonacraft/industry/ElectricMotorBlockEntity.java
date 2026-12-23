package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.ElectricNet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Turns the energy a generator grants it into rotation along its axis, like the creative motor and the wind rotor.
 * A grant is valid for one lease; when no generator renews it the motor stops by itself. Nothing is saved.
 */
public final class ElectricMotorBlockEntity extends BlockEntity {
    private int granted;
    private long grantedAt = Long.MIN_VALUE / 2;
    private int sent;

    public ElectricMotorBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftIndustry.ELECTRIC_MOTOR_ENTITY, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ElectricMotorBlockEntity motor) {
        if (Math.floorMod(level.getGameTime() + pos.asLong() * 31L, (long) RotationGrid.INTERVAL) != 0) return;
        motor.send(level, pos);
    }

    void grant(int eu, long now) {
        granted = eu;
        grantedAt = now;
    }

    private void send(Level level, BlockPos pos) {
        int power = ElectricNet.motorPower(energy(level.getGameTime()));
        // Also called when dropping to 0, so the leases are withdrawn at once.
        if (power > 0 || sent > 0) RotationGrid.transmit(level, pos, power);
        sent = power;
    }

    /** Energy units per second received, 0 once the last grant is older than a lease. */
    public int energy(long now) {
        return now - grantedAt <= RotationGrid.LEASE ? granted : 0;
    }

    public int power(long now) { return ElectricNet.motorPower(energy(now)); }
}
