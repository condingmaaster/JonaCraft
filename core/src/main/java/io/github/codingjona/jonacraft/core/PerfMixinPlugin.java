package io.github.codingjona.jonacraft.core;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Gate of {@code jonacraft_core.mixins.json}: the measuring mixins are applied only when {@link PerfHooks#enabled()}
 * says so at startup. Off (the default), not a single hook is woven into Minecraft's classes.
 */
public final class PerfMixinPlugin implements IMixinConfigPlugin {
    @Override public void onLoad(String mixinPackage) {
        boolean on = PerfHooks.enabled();
        LoggerFactory.getLogger(JonaCraftCore.MOD_ID).info(on
                ? "JonaCraft perf hooks: applied (diagnostics requested at startup)"
                : "JonaCraft perf hooks: not applied (default; " + PerfHooks.CONFIG_KEY + "=true in core.properties"
                        + " or -D" + PerfHooks.PROPERTY + "=true to measure)");
    }

    @Override public String getRefMapperConfig() { return null; }

    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return PerfHooks.enabled();
    }

    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override public List<String> getMixins() { return null; }

    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                                   IMixinInfo mixinInfo) {}

    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                                    IMixinInfo mixinInfo) {}
}
