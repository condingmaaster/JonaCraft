package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Times each outermost placed feature while perf is on and charges it to the module that owns the configured
 * feature (registry namespace, e.g. {@code jonacraft_terra:maple_tree}, else the feature class's package).
 */
@Mixin(PlacedFeature.class)
abstract class PlacedFeatureMixin {
    @Shadow @Final private Holder<ConfiguredFeature<?, ?>> feature;
    /** [0] start of the outermost placement, [1] nesting depth, [2] its module, [3] measuring generation. */
    @Unique private static final ThreadLocal<long[]> JONACRAFT$STATE = ThreadLocal.withInitial(() -> new long[4]);

    @Inject(method = "placeWithContext", at = @At("HEAD"))
    private void jonacraft$begin(PlacementContext context, RandomSource random, BlockPos origin,
                                 CallbackInfoReturnable<Boolean> info) {
        if (!PerfProbe.enabled) return;
        long[] state = JONACRAFT$STATE.get();
        if (state[3] != PerfProbe.generation()) {
            // A previous measurement was stopped in the middle of a placement on this thread.
            state[0] = 0L;
            state[1] = 0L;
            state[3] = PerfProbe.generation();
        }
        if (state[1]++ != 0) return;
        int module = feature.unwrapKey()
                .map(key -> PerfLedger.namespaceIndex(key.location().getNamespace()))
                .orElse(PerfLedger.VANILLA);
        if (module == PerfLedger.VANILLA && feature.isBound()) {
            module = PerfProbe.moduleOf(feature.value().feature().getClass());
        }
        state[2] = module;
        state[0] = System.nanoTime();
    }

    @Inject(method = "placeWithContext", at = @At("RETURN"))
    private void jonacraft$end(PlacementContext context, RandomSource random, BlockPos origin,
                               CallbackInfoReturnable<Boolean> info) {
        if (!PerfProbe.enabled) return;
        long[] state = JONACRAFT$STATE.get();
        if (state[3] != PerfProbe.generation()) return;
        if (state[1] > 0) state[1]--;
        if (state[1] != 0 || state[0] == 0L) return;
        long nanos = System.nanoTime() - state[0];
        PerfLedger ledger = PerfProbe.ledger();
        // The name is only built for a new slowest placement of the module (rare), never per placement.
        String name = nanos > ledger.featureMax((int) state[2])
                ? feature.unwrapKey().map(key -> key.location().toString()).orElse(null) : null;
        ledger.recordFeature((int) state[2], nanos, name);
        state[0] = 0L;
    }
}
