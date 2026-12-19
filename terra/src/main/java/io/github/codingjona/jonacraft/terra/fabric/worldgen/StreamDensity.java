package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * A memoised copy of the noise router's final density for scanning one column at a time, giving exactly the
 * values of the router's own single-point evaluation (every density function is a pure function of the point).
 *
 * <p>Evaluated point by point (outside a {@code NoiseChunk}), the vanilla cache markers do nothing, so every
 * density sample recomputes the whole climate part of the terrain: continentalness, erosion, ridges and the large
 * offset, factor and jaggedness splines, about half the cost of a sample, although they do not depend on y. This
 * copy replaces each {@code flat_cache} and {@code cache_2d} marker by a last-column memo (the wrapped functions
 * are two-dimensional by construction, which is why vanilla may cache them per column) and every other marker and
 * every referenced density function by a last-point memo, so a function referenced twice in one sample (the
 * sloped cheese) is computed once. Equal subtrees share one memo.
 *
 * <p>Not thread-safe: the memos are plain fields. {@link StreamCache} keeps a pool and lends one copy to one
 * thread at a time.
 */
final class StreamDensity {
    private final DensityFunction finalDensity;

    StreamDensity(DensityFunction router) {
        Map<DensityFunction, DensityFunction> shared = new HashMap<>();
        this.finalDensity = router.mapAll(function -> shared.computeIfAbsent(function, StreamDensity::memo));
    }

    double compute(int x, int y, int z) {
        return finalDensity.compute(new DensityFunction.SinglePointContext(x, y, z));
    }

    private static DensityFunction memo(DensityFunction function) {
        if (function instanceof DensityFunctions.MarkerOrMarked marker) {
            String type = String.valueOf((Object) marker.type());
            return type.equals("FlatCache") || type.equals("Cache2D")
                    ? new ColumnMemo(marker.wrapped(), function) : new PointMemo(marker.wrapped(), function);
        }
        if (function instanceof DensityFunctions.HolderHolder holder) {
            return new PointMemo(holder.function().value(), function);
        }
        return function;
    }

    /** Remembers the value of the last column (x, z); for functions that do not depend on y. */
    private static final class ColumnMemo implements DensityFunction {
        private final DensityFunction wrapped;
        private final DensityFunction original;
        private boolean known;
        private int lastX, lastZ;
        private double value;

        ColumnMemo(DensityFunction wrapped, DensityFunction original) {
            this.wrapped = wrapped;
            this.original = original;
        }

        @Override public double compute(FunctionContext context) {
            int x = context.blockX(), z = context.blockZ();
            if (known && x == lastX && z == lastZ) return value;
            value = wrapped.compute(context);
            lastX = x;
            lastZ = z;
            known = true;
            return value;
        }

        @Override public void fillArray(double[] values, ContextProvider provider) {
            provider.fillAllDirectly(values, this);
        }

        @Override public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(new ColumnMemo(wrapped.mapAll(visitor), original));
        }

        @Override public double minValue() {
            return wrapped.minValue();
        }

        @Override public double maxValue() {
            return wrapped.maxValue();
        }

        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            return original.codec();
        }
    }

    /** Remembers the value of the last point (x, y, z). */
    private static final class PointMemo implements DensityFunction {
        private final DensityFunction wrapped;
        private final DensityFunction original;
        private boolean known;
        private int lastX, lastY, lastZ;
        private double value;

        PointMemo(DensityFunction wrapped, DensityFunction original) {
            this.wrapped = wrapped;
            this.original = original;
        }

        @Override public double compute(FunctionContext context) {
            int x = context.blockX(), y = context.blockY(), z = context.blockZ();
            if (known && x == lastX && y == lastY && z == lastZ) return value;
            value = wrapped.compute(context);
            lastX = x;
            lastY = y;
            lastZ = z;
            known = true;
            return value;
        }

        @Override public void fillArray(double[] values, ContextProvider provider) {
            provider.fillAllDirectly(values, this);
        }

        @Override public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(new PointMemo(wrapped.mapAll(visitor), original));
        }

        @Override public double minValue() {
            return wrapped.minValue();
        }

        @Override public double maxValue() {
            return wrapped.maxValue();
        }

        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            return original.codec();
        }
    }
}
