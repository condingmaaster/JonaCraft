package io.github.codingjona.jonacraft.terra.fabric.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Answers the air above the ground without the aquifer search, with exactly the answer the search gives.
 *
 * <p>{@code computeSubstance} runs for every block with density 0 or less (all the air of a chunk, up to the top of
 * the world) and every call looks at the twelve aquifer centres around the block, finds the three nearest and
 * weighs them. Highlands is 448 blocks tall and most of the air is far above the ground, where nothing is going on.
 * Later Minecraft versions skip that search above a height computed from the surface of the chunk; this does the
 * same, and only where the answer is provably the same:
 * <ul>
 *   <li>All twelve candidate centres of the block (the cells {@code l..l+1, m-1..m+1, n..n+1} of the aquifer grid, fixed
 *       by the block's cell) lie more than 20 blocks above the preliminary surface of their own column. For such a
 *       centre {@code computeFluid} returns the picker's status for the centre at once (its first step), so the
 *       status is known without the surface sampling.</li>
 *   <li>All twelve statuses have the same fluid level {@code L}, and the lowest block of the cell column
 *       (y {@code 12 m - 1}) is not below {@code L}.</li>
 * </ul>
 * Then every candidate status gives air at the block, the fluid check of the vanilla method cannot return anything
 * but air (the lava test of the block's own picker status is kept, as in vanilla), and the pressure term between any
 * two of the statuses is 0 (equal levels), so vanilla ends with air whichever centres are nearest. The answer is
 * remembered per cell; the work is done once per cell instead of once per block. Vanilla's
 * {@code shouldScheduleFluidUpdate} flag is irrelevant for air (the chunk generator reads it only for blocks that
 * are not air).
 *
 * <p>Everything else, and every block whose cell does not qualify, runs the vanilla method unchanged. Switched off
 * with {@code -Djonacraft.terra.aquiferSkip=false} (the mixin is then not applied at all, see
 * {@code TerraMixinPlugin}).
 */
@Mixin(Aquifer.NoiseBasedAquifer.class)
abstract class NoiseBasedAquiferMixin {
    @Shadow @Final private NoiseChunk noiseChunk;
    @Shadow @Final private PositionalRandomFactory positionalRandomFactory;
    @Shadow @Final private long[] aquiferLocationCache;
    @Shadow @Final private Aquifer.FluidPicker globalFluidPicker;

    @Shadow
    private int getIndex(int gridX, int gridY, int gridZ) {
        throw new AssertionError();
    }

    @Unique private static final byte UNKNOWN = 0, SKY = 1, NOT_SKY = 2;
    /** Verdict per grid cell index (the cell of the block, as the first of its twelve candidates). */
    @Unique private byte[] jonacraftTerra$verdicts;

    @Inject(method = "computeSubstance", at = @At("HEAD"), cancellable = true, require = 0)
    private void jonacraftTerra$skyAir(DensityFunction.FunctionContext context, double density,
            CallbackInfoReturnable<BlockState> cir) {
        if (density > 0.0) return;
        int x = context.blockX(), y = context.blockY(), z = context.blockZ();
        int l = Math.floorDiv(x - 5, 16), m = Math.floorDiv(y + 1, 12), n = Math.floorDiv(z - 5, 16);
        int index = getIndex(l, m, n);
        byte[] verdicts = jonacraftTerra$verdicts;
        if (verdicts == null) jonacraftTerra$verdicts = verdicts = new byte[aquiferLocationCache.length];
        byte verdict = verdicts[index];
        if (verdict == UNKNOWN) verdicts[index] = verdict = jonacraftTerra$judge(l, m, n) ? SKY : NOT_SKY;
        if (verdict != SKY) return;
        // The lava test of the vanilla method, for the block's own picker status.
        if (globalFluidPicker.computeFluid(x, y, z).at(y).is(Blocks.LAVA)) return;
        cir.setReturnValue(Blocks.AIR.defaultBlockState());
    }

    @Unique
    private boolean jonacraftTerra$judge(int l, int m, int n) {
        int level = 0;
        boolean first = true;
        for (int u = 0; u <= 1; u++) {
            for (int v = -1; v <= 1; v++) {
                for (int w = 0; w <= 1; w++) {
                    int gx = l + u, gy = m + v, gz = n + w;
                    int cell = getIndex(gx, gy, gz);
                    long location = aquiferLocationCache[cell];
                    if (location == Long.MAX_VALUE) {
                        RandomSource random = positionalRandomFactory.at(gx, gy, gz);
                        location = BlockPos.asLong(gx * 16 + random.nextInt(10), gy * 12 + random.nextInt(9),
                                gz * 16 + random.nextInt(10));
                        aquiferLocationCache[cell] = location;
                    }
                    int cx = BlockPos.getX(location), cy = BlockPos.getY(location), cz = BlockPos.getZ(location);
                    // computeFluid's first step: a centre 12 blocks above the surface (+8) of its own column.
                    if (cy - 12 <= noiseChunk.preliminarySurfaceLevel(cx, cz) + 8) return false;
                    int centreLevel = ((FluidStatusAccessor) (Object) globalFluidPicker.computeFluid(cx, cy, cz))
                            .jonacraftTerra$fluidLevel();
                    if (first) {
                        level = centreLevel;
                        first = false;
                    } else if (centreLevel != level) {
                        return false;
                    }
                }
            }
        }
        return level <= 12 * m - 1;
    }
}
