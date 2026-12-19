package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.CreativeMotorRule;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Ticks the creative test motor: about once a second (staggered by position, like the water wheel) it renews
 * its leases along its axis through {@link RotationGrid}. The setting lives in the block state, so there is
 * nothing to save here; the power sent last is only remembered to withdraw the leases when it goes to off.
 */
public final class CreativeMotorBlockEntity extends BlockEntity {
    private int sent;

    public CreativeMotorBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftIndustry.CREATIVE_MOTOR_ENTITY, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CreativeMotorBlockEntity motor) {
        if (Math.floorMod(level.getGameTime() + pos.asLong() * 31L, (long) RotationGrid.INTERVAL) != 0) return;
        motor.send(level, pos, state);
    }

    /** Evaluates the line now with the state's setting; also called right after a click changed it. */
    void send(Level level, BlockPos pos, BlockState state) {
        int now = CreativeMotorRule.power(state.getValue(CreativeMotorBlock.SETTING));
        // Also called when going to off, so the leases are withdrawn at once.
        if (now > 0 || sent > 0) RotationGrid.transmit(level, pos, now);
        sent = now;
    }
}
