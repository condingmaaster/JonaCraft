package io.github.codingjona.jonacraft.combat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Optional stamina modifier offered by another module (survival: thirst, cold, tiredness) through Core's capability
 * registry ({@code PlayerStaminaModifier.KEY}), looked up by reflection so combat has no compile dependency on Core
 * or survival. Resolved once when the server has started (every mod has registered by then). Without Core, without a
 * registered modifier, or after any failure the bridge is off and both factors are exactly 1, so combat behaves as
 * before. Factors are clamped so another module can slow stamina down but never stop or boost it.
 */
public final class StaminaBridge {
    public static final String CORE_MOD_ID = "jonacraft_core";
    public static final String MODIFIER_CLASS = "io.github.codingjona.jonacraft.core.PlayerStaminaModifier";
    public static final String CORE_CLASS = "io.github.codingjona.jonacraft.core.JonaCraftCore";
    public static final float MIN_REGEN = 0.25f;
    public static final float MIN_MAX = 0.5f;

    /** Bridge that never calls anything. */
    public static final StaminaBridge OFF = new StaminaBridge(null, null, null, s -> {});

    private final Object modifier;
    private final MethodHandle regen; // (Object, Object) float
    private final MethodHandle max;   // (Object, Object) float
    private final Consumer<String> log;
    private volatile boolean enabled;

    private StaminaBridge(Object modifier, MethodHandle regen, MethodHandle max, Consumer<String> log) {
        this.modifier = modifier;
        this.regen = regen;
        this.max = max;
        this.log = log;
        this.enabled = modifier != null && regen != null && max != null;
    }

    /**
     * Looks up the modifier registered under {@code modifierClass.KEY} in {@code coreClass.capabilities()}. Never
     * throws. A missing registration is a normal "off" (one log line); a broken shape is off with one warning line.
     */
    public static StaminaBridge resolve(ClassLoader loader, String modifierClass, String coreClass, Consumer<String> log) {
        try {
            Class<?> type = Class.forName(modifierClass, false, loader);
            Field keyField = type.getField("KEY");
            if (!Modifier.isStatic(keyField.getModifiers())) {
                throw new NoSuchFieldException(modifierClass + ".KEY is not static");
            }
            Object key = keyField.get(null);
            Object registry = Class.forName(coreClass, true, loader).getMethod("capabilities").invoke(null);
            Method find = registry.getClass().getMethod("find", keyField.getType());
            Object found = ((Optional<?>) find.invoke(registry, key)).orElse(null);
            if (found == null) {
                log.accept("stamina bridge off: no stamina modifier registered");
                return new StaminaBridge(null, null, null, s -> {});
            }
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodType shape = MethodType.methodType(float.class, Object.class, Object.class);
            MethodHandle rh = lookup.unreflect(method(type, "regenFactor")).asType(shape);
            MethodHandle mh = lookup.unreflect(method(type, "maxFactor")).asType(shape);
            return new StaminaBridge(found, rh, mh, log);
        } catch (Throwable t) {
            log.accept("stamina bridge disabled: " + t);
            return new StaminaBridge(null, null, null, s -> {});
        }
    }

    private static Method method(Class<?> type, String name) throws NoSuchMethodException {
        for (Method m : type.getMethods()) {
            if (m.getName().equals(name) && !Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 1
                    && m.getReturnType() == float.class && !m.getParameterTypes()[0].isPrimitive()) {
                return m;
            }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    public boolean enabled() {
        return enabled;
    }

    /** Multiplier on stamina regeneration, in [{@value #MIN_REGEN}, 1]; 1 when off. */
    public float regenFactor(Object player) {
        return call(regen, player, MIN_REGEN);
    }

    /** Multiplier on the available stamina maximum, in [{@value #MIN_MAX}, 1]; 1 when off. */
    public float maxFactor(Object player) {
        return call(max, player, MIN_MAX);
    }

    private float call(MethodHandle h, Object player, float min) {
        if (!enabled || player == null) {
            return 1f;
        }
        try {
            float f = (float) h.invokeExact(modifier, player);
            return Float.isNaN(f) ? 1f : Math.max(min, Math.min(1f, f));
        } catch (Throwable t) {
            if (enabled) {
                enabled = false;
                log.accept("stamina bridge disabled after a failed call: " + t);
            }
            return 1f;
        }
    }
}
