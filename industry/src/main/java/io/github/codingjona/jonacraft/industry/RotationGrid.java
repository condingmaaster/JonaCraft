package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.RotationIntake;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Applies {@link RotationNetwork} to the world for one source. Server thread only.
 *
 * <p>Bounded work: one call reaches no more than {@link RotationNetwork#MAX_NODES} parts plus
 * {@link RotationNetwork#MAX_BELTS} belts and reads at most
 * six positions around each of them (two for anything but a gearbox), all connected to the source. Positions in chunks that are not loaded count as empty, so nothing is ever
 * loaded and a line simply ends at the edge of the loaded world. Sources call this about once a second
 * ({@link #INTERVAL}); in between, receivers live on the lease they were granted.
 */
public final class RotationGrid {
    /** Ticks between two evaluations of one source. */
    public static final int INTERVAL = 20;
    /** Validity of a granted lease: one missed renewal is tolerated, then the receiver stops. */
    public static final int LEASE = INTERVAL + 10;

    /**
     * Evaluates the line of the source at {@code source} and grants (or, with no supply, withdraws) its
     * leases. Returns the evaluation, mainly for diagnostics.
     */
    public static RotationNetwork.Result transmit(Level level, BlockPos source, int supply) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        long now = level.getGameTime();
        RotationNetwork.Result result = RotationNetwork.evaluate((x, y, z) -> {
            cursor.set(x, y, z);
            if (!level.isLoaded(cursor)) return RotationNetwork.Part.NONE;
            BlockState state = level.getBlockState(cursor);
            return state.getBlock() instanceof RotationPart part ? part.rotationPart(state) : RotationNetwork.Part.NONE;
        }, source.getX(), source.getY(), source.getZ(), supply, (int) (now / INTERVAL));
        long key = source.asLong();
        // The machine that falls shortest of its minimum, for the lease's line information.
        int unmetNeed = 0;
        int unmetGets = 0;
        for (int node = 1; node < result.count(); node++) {
            if (result.kind(node) != RotationNetwork.Kind.CONSUMER) continue;
            cursor.set(result.x(node), result.y(node), result.z(node));
            // The block state is enough (the grid walk just read it): no block entity lookup per machine.
            if (level.getBlockState(cursor).getBlock() instanceof ProcessingBlock block) {
                int min = block.machine().minPower();
                if (result.power(node) < min && min > unmetNeed) {
                    unmetNeed = min;
                    unmetGets = result.power(node);
                }
            }
        }
        RotationIntake.Line line = new RotationIntake.Line(result.supply(), result.machines(), result.belts(),
                unmetNeed, unmetGets, result.beltNeed());
        for (int node = 1; node < result.count(); node++) {
            if (result.kind(node) == RotationNetwork.Kind.SOURCE) continue;
            cursor.set(result.x(node), result.y(node), result.z(node));
            BlockEntity entity = level.getBlockEntity(cursor);
            if (entity instanceof RotationReceiver receiver) {
                RotationIntake intake = receiver.rotationIntake();
                intake.offer(key, result.power(node), now, LEASE, line);
            }
            // A belt also learns why its line stands still (the whole line gets no power then).
            if (entity instanceof BeltBlockEntity belt) {
                belt.lineNotice(result.beltLine(), result.beltNeed(), result.supply(), now + LEASE);
            }
        }
        return result;
    }

    private RotationGrid() {}
}
