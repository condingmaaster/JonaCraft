package io.github.codingjona.jonacraft.industry.client;

import io.github.codingjona.jonacraft.industry.JonaCraftIndustry;
import io.github.codingjona.jonacraft.industry.ProcessingBlockEntity;
import io.github.codingjona.jonacraft.industry.Turntable;
import io.github.codingjona.jonacraft.industry.logic.TurntableRule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * The turntable for the local player. A player moves on their own client, so the server cannot carry them; this
 * applies the same step as the server does to mobs ({@link Turntable#carryOne}) to the player standing on a
 * running hand mill. The mill's speed step and the camera switch ({@code turntable.rotate_player_view}) are the
 * ones the server synced, so every client agrees with the server's config. Runs at the start of each client tick.
 */
final class TurntableClient {
    private TurntableClient() {}

    static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null || client.isPaused()) return;
        // The cell the feet stand in, or on top of (feet exactly on the hopper's top are in the cell above).
        BlockPos cell = BlockPos.containing(player.getX(), player.getY() - 1.0e-3, player.getZ());
        BlockEntity entity = client.level.getBlockEntity(cell);
        if (!(entity instanceof ProcessingBlockEntity mill) || mill.machine() != JonaCraftIndustry.HAND_MILL_MACHINE) return;
        double degrees = TurntableRule.degreesPerTick(mill.turntableStep());
        if (degrees > 0.0) Turntable.carryOne(player, cell, degrees, mill.turntableView());
    }
}
