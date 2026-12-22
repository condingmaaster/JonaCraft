package io.github.codingjona.jonacraft.terra.fabric;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Mixin config plugin of {@code jonacraft_terra.mixins.json}. It only watches {@code ChunkStatusTasksMixin}: that
 * injection is optional ({@code require = 0}), so a mod that changes {@code generateCarvers} cannot stop the game.
 * After the mixin is applied this checks that the target class really calls the handler and logs the outcome once;
 * without the call there are simply no citrine grottos. The result is also published as the system property
 * {@link #HOOK_PROPERTY} ({@code applied} or {@code missing}), which {@code TerraWorldgen} checks again at server
 * start (a system property, because this class may be loaded apart from the game classes). No Minecraft class is
 * touched here: the plugin runs while classes are being transformed.
 */
public final class TerraMixinPlugin implements IMixinConfigPlugin {
    public static final String HOOK_PROPERTY = "jonacraft_terra.afterCarversHook";
    /** {@code -Djonacraft.terra.aquiferSkip=false} leaves the aquifer shortcut ({@code NoiseBasedAquiferMixin}) off. */
    public static final String AQUIFER_SKIP_PROPERTY = "jonacraft.terra.aquiferSkip";
    private static final String MIXIN = "ChunkStatusTasksMixin";
    private static final String HANDLER = "jonacraftTerra$afterCarvers";
    private static final Logger LOGGER = LoggerFactory.getLogger("jonacraft_terra");

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // The aquifer shortcut gives vanilla's own answers faster; this switch exists to prove that (A/B runs) and
        // as a way out if another mod changes the aquifer.
        if (mixinClassName.endsWith(".NoiseBasedAquiferMixin")) {
            return !"false".equals(System.getProperty(AQUIFER_SKIP_PROPERTY));
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName,
            IMixinInfo mixinInfo) {
        if (!mixinClassName.endsWith("." + MIXIN)) return;
        boolean applied = callsHandler(targetClass);
        System.setProperty(HOOK_PROPERTY, applied ? "applied" : "missing");
        if (applied) {
            LOGGER.info("Citrine grotto hook applied: after-carvers features run at the end of each chunk's carvers");
        } else {
            LOGGER.warn("Citrine grotto hook NOT applied: {} has no generateCarvers call site that matched (another"
                    + " mod may change it); no citrine grottos will generate", targetClassName);
        }
    }

    /** True if a method of the class other than the handler itself calls the handler. */
    static boolean callsHandler(ClassNode target) {
        for (MethodNode method : target.methods) {
            if (method.name.contains(HANDLER) || method.instructions == null) continue;
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.owner.equals(target.name)
                        && call.name.contains(HANDLER)) {
                    return true;
                }
            }
        }
        return false;
    }
}
