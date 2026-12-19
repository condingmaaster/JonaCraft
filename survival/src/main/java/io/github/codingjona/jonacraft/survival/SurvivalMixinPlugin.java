package io.github.codingjona.jonacraft.survival;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Gate of both survival mixin configs: with {@code enabled=false} in {@code config/jonacraft_survival.properties}
 * not a single hook is woven into Minecraft's classes. Read once at startup; never throws (a missing or unreadable
 * file means enabled, the default).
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
        return enabled();
    }

    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override public List<String> getMixins() { return null; }

    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                                   IMixinInfo mixinInfo) {}

    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                                    IMixinInfo mixinInfo) {}
}
