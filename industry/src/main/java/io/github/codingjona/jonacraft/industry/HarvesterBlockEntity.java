package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.HarvestRule;
import io.github.codingjona.jonacraft.industry.logic.RotationIntake;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * Harvests ripe crops in a 5 x 5 square in front of it and replants them from their own seeds. Runs on rotation
 * (at least 4 power); each cycle reads at most 25 block states and harvests at most 3 crops. The drops go into a
 * container above or below it, or fall to the ground when there is none or it is full. Nothing is saved.
 */
public final class HarvesterBlockEntity extends BlockEntity implements RotationReceiver {
    private final RotationIntake intake = new RotationIntake();
    private long nextCycle;
    private int cursor;
    private int harvested;

    public HarvesterBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftIndustry.HARVESTER_ENTITY, pos, state);
    }

    @Override public RotationIntake rotationIntake() { return intake; }

    public int harvested() { return harvested; }

    public int power(long now) { return intake.rate(now); }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HarvesterBlockEntity machine) {
        long now = level.getGameTime();
        if (now < machine.nextCycle) return;
        int period = HarvestRule.period(machine.intake.rate(now));
        if (period == 0) {
            machine.nextCycle = now + 20;   // look again in a second
            return;
        }
        machine.nextCycle = now + period;
        machine.cycle((ServerLevel) level, pos, state);
    }

    private void cycle(ServerLevel level, BlockPos pos, BlockState state) {
        Direction ahead = state.getValue(HarvesterBlock.FACING);
        Direction right = ahead.getClockWise();
        int[][] cells = HarvestRule.cells();
        int done = 0;
        for (int i = 0; i < cells.length && done < HarvestRule.PER_CYCLE; i++) {
            int[] cell = cells[(cursor + i) % cells.length];
            BlockPos at = pos.relative(ahead, cell[1]).relative(right, cell[0]);
            if (!level.isLoaded(at)) continue;
            BlockState crop = level.getBlockState(at);
            if (crop.getBlock() instanceof CropBlock block && block.isMaxAge(crop)) {
                harvest(level, pos, at, crop, block);
                done++;
            }
        }
        cursor = (cursor + cells.length / 2) % cells.length;
    }

    private void harvest(ServerLevel level, BlockPos pos, BlockPos at, BlockState crop, CropBlock block) {
        List<ItemStack> drops = new ArrayList<>(Block.getDrops(crop, level, at, null));
        ItemStack seed = block.getCloneItemStack(level, at, crop);
        boolean replant = false;
        for (ItemStack drop : drops) {
            if (!drop.isEmpty() && drop.is(seed.getItem())) {
                drop.shrink(1);
                replant = true;
                break;
            }
        }
        level.setBlock(at, replant ? block.getStateForAge(0) : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                Block.UPDATE_ALL);
        harvested++;
        for (ItemStack drop : drops) {
            if (drop.isEmpty()) continue;
            ItemStack rest = drop;
            for (Direction side : new Direction[] {Direction.UP, Direction.DOWN}) {
                if (rest.isEmpty()) break;
                Container container = HopperBlockEntity.getContainerAt(level, pos.relative(side));
                if (container != null) rest = HopperBlockEntity.addItem(null, container, rest, side.getOpposite());
            }
            if (!rest.isEmpty()) Block.popResource(level, pos.above(), rest);
        }
    }
}
