package io.github.codingjona.jonacraft.survival;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import io.github.codingjona.jonacraft.survival.logic.HookTable;
import io.github.codingjona.jonacraft.survival.logic.HookTable.Hook;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Gate and watchdog of both survival mixin configs. With {@code enabled=false} in
 * {@code config/jonacraft_survival.properties} not a single hook is woven into Minecraft's classes (read once at
 * startup; never throws; a missing or unreadable file means enabled).
 * <p>
 * Every injection is optional ({@code require = 0}, configs not required), so a mod that changes a target cannot stop
 * the game from starting. After each mixin is applied this plugin checks that the hook is really present (the target
 * calls the handler, or for the accessor defines the method) and publishes the verdict as a system property
 * ({@link Hook#property()}); {@code HookCheck} reads it at start and switches the affected mechanic off with one log
 * line. No Minecraft class is touched here: the plugin runs while classes are being transformed.
 */
public final class SurvivalMixinPlugin implements IMixinConfigPlugin {
    private static Boolean enabled;

    static synchronized boolean enabled() {
        if (enabled == null) {
            boolean on = true;
            try {
                Path file = FabricLoader.getInstance().getConfigDir().resolve("jonacraft_survival.properties");
                if (Files.exists(file)) {
                    Properties p = new Properties();
                    try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                        p.load(in);
                    }
                    on = !"false".equalsIgnoreCase(p.getProperty("enabled", "true").trim());
                }
            } catch (Exception e) {
                on = true;
            }
            enabled = on;
        }
        return enabled;
    }

    @Override public void onLoad(String mixinPackage) {
        if (!enabled()) {
            LoggerFactory.getLogger("JonaCraft Survival").info(
                    "[jonacraft_survival] master switch off: mixins in {} not applied", mixinPackage);
        }
    }

    @Override public String getRefMapperConfig() { return null; }

    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (enabled()) {
            // The runtime name of the target (intermediary in a normal install), so the start-up check can load it.
            System.setProperty(HookTable.targetProperty(HookTable.simpleName(mixinClassName)), targetClassName);
        }
        return enabled();
    }

    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override public List<String> getMixins() { return null; }

    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                                   IMixinInfo mixinInfo) {}

    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                                    IMixinInfo mixinInfo) {
        String simple = HookTable.simpleName(mixinClassName);
        for (Hook hook : Hook.values()) {
            if (hook.mixin.equals(simple)) {
                System.setProperty(hook.property(), applied(targetClass, hook) ? "applied" : "missing");
            }
        }
    }

    /** True if the target class carries the hook: a call of the handler from another method, or the accessor method. */
    public static boolean applied(ClassNode target, Hook hook) {
        for (MethodNode method : target.methods) {
            if (hook.defined) {
                if (method.name.contains(hook.handler)) {
                    return true;
                }
                continue;
            }
            // MixinExtras' WrapOperation is rewritten after postApply: at this point the target holds a generated
            // method "wrapOperation$...$<handler>" that carries the handler's code, while the original call site is
            // still unchanged. That method only exists when the injection matched.
            if (method.name.startsWith("wrapOperation$") && method.name.contains(hook.handler)) {
                return true;
            }
            // Callers whose name contains the handler (MixinExtras' generated wrapper for WrapOperation) count too:
            // the handler never calls itself, so a call to it from anywhere proves the injection.
            if (method.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.owner.equals(target.name)
                        && call.name.contains(hook.handler)) {
                    return true;
                }
            }
        }
        return false;
    }
}
