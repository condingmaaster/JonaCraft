package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.ElectricNet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Walks the connected electric parts around one position (at most {@link ElectricNet#MAX_NODES}, loaded chunks only)
 * and, for the generator with the lowest position, shares the energy of all generators between all motors. Server
 * thread only. Every generator calls this about once a second; only the lead does the balancing, the others return.
 */
public final class ElectricGrid {
    /** Result of one walk. */
    public record Component(List<BlockPos> generators, List<BlockPos> motors, List<BlockPos> batteries, int cables,
                            boolean truncated) {}

    private ElectricGrid() {}

    public static Component collect(Level level, BlockPos start) {
        List<BlockPos> generators = new ArrayList<>();
        List<BlockPos> motors = new ArrayList<>();
        List<BlockPos> batteries = new ArrayList<>();
        int cables = 0;
        boolean truncated = false;
        Set<Long> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start.asLong());
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            var block = level.getBlockState(pos).getBlock();
            if (block instanceof GeneratorBlock) generators.add(pos);
            else if (block instanceof ElectricMotorBlock) motors.add(pos);
            else if (block instanceof BatteryBlock) batteries.add(pos);
            else cables++;
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (seen.contains(next.asLong()) || !level.isLoaded(next)) continue;
                if (!(level.getBlockState(next).getBlock() instanceof ElectricPart)) continue;
                if (seen.size() >= ElectricNet.MAX_NODES) {
                    truncated = true;
                    continue;
                }
                seen.add(next.asLong());
                queue.add(next.immutable());
            }
        }
        return new Component(generators, motors, batteries, cables, truncated);
    }

    /**
     * Called by a generator after it refreshed its own output. If it is the lead of its component, hands out the
     * summed output of all generators to the motors.
     */
    public static void balance(Level level, BlockPos self) {
        Component component = collect(level, self);
        if (component.truncated()) {
            // Too large to see whole: no balancing, motors run out of their grant and stop; the generator says why.
            if (level.getBlockEntity(self) instanceof GeneratorBlockEntity entity) entity.networkSummary(-1, 0, component.cables(), 0, 0);
            return;
        }
        BlockPos lead = self;
        for (BlockPos generator : component.generators()) if (generator.asLong() < lead.asLong()) lead = generator;
        if (!lead.equals(self)) return;
        int supply = 0;
        for (BlockPos generator : component.generators()) {
            if (level.getBlockEntity(generator) instanceof GeneratorBlockEntity entity) supply += entity.produced();
        }
        List<ElectricMotorBlockEntity> motors = new ArrayList<>();
        for (BlockPos motor : component.motors()) {
            if (level.getBlockEntity(motor) instanceof ElectricMotorBlockEntity entity) motors.add(entity);
        }
        List<BatteryBlockEntity> batteries = new ArrayList<>();
        for (BlockPos battery : component.batteries()) {
            if (level.getBlockEntity(battery) instanceof BatteryBlockEntity entity) batteries.add(entity);
        }
        int[] demands = new int[motors.size()];
        java.util.Arrays.fill(demands, ElectricNet.MOTOR_DEMAND);
        int[] stored = new int[batteries.size()];
        for (int i = 0; i < stored.length; i++) stored[i] = batteries.get(i).stored();
        ElectricNet.Balance balance = ElectricNet.balance(supply, demands, stored, (int) (level.getGameTime() / RotationGrid.INTERVAL));
        long now = level.getGameTime();
        for (int i = 0; i < motors.size(); i++) motors.get(i).grant(balance.grants()[i], now);
        int charge = 0;
        for (int i = 0; i < batteries.size(); i++) {
            batteries.get(i).change(balance.batteryDelta()[i]);
            charge += batteries.get(i).stored();
        }
        if (level.getBlockEntity(self) instanceof GeneratorBlockEntity entity) entity.networkSummary(supply, motors.size(), component.cables(), batteries.size(), charge);
    }
}
