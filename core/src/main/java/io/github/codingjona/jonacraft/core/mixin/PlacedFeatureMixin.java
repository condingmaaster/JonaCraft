package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import io.github.codingjona.jonacraft.core.PerfWorldgen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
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
    @Inject(method = "placeWithContext", at = @At("HEAD"))
    private void jonacraft$begin(PlacementContext context, RandomSource random, BlockPos origin,
                                 CallbackInfoReturnable<Boolean> info) {
        if (!PerfProbe.enabled) return;
        // Per worker thread, reset on a new measurement and at the start of every chunk decoration, so a feature
        // that threw cannot leave the depth counter wrong for longer than its own chunk.
        long[] state = PerfWorldgen.state();
        if (state[PerfWorldgen.FEATURE_DEPTH]++ != 0) return;
        int module = feature.unwrapKey()
                .map(key -> PerfLedger.namespaceIndex(key.location().getNamespace()))
                .orElse(PerfLedger.VANILLA);
        if (module == PerfLedger.VANILLA && feature.isBound()) {
            module = PerfProbe.moduleOf(feature.value().feature().getClass());
        }
        state[PerfWorldgen.FEATURE_MODULE] = module;
        state[PerfWorldgen.FEATURE] = System.nanoTime();
    }

    @Inject(method = "placeWithContext", at = @At("RETURN"))
    private void jonacraft$end(PlacementContext context, RandomSource random, BlockPos origin,
                               CallbackInfoReturnable<Boolean> info) {
        if (!PerfProbe.enabled) return;
        long[] state = PerfWorldgen.state();
        if (state[PerfWorldgen.FEATURE_DEPTH] > 0) state[PerfWorldgen.FEATURE_DEPTH]--;
        if (state[PerfWorldgen.FEATURE_DEPTH] != 0 || state[PerfWorldgen.FEATURE] == 0L) return;
        long nanos = System.nanoTime() - state[PerfWorldgen.FEATURE];
        state[PerfWorldgen.FEATURE] = 0L;
        int module = (int) state[PerfWorldgen.FEATURE_MODULE];
        PerfLedger ledger = PerfProbe.ledger();
        // The name is only built for a new slowest placement of the module (rare), never per placement.
        String name = nanos > ledger.featureMax(module)
                ? feature.unwrapKey().map(key -> key.location().toString()).orElse(null) : null;
        ledger.recordFeature(module, nanos, name);
        ledger.recordFeatureStat(feature, () -> feature.unwrapKey().map(key -> key.location().toString()).orElse("?"),
                nanos);
    }
}
