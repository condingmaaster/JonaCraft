package io.github.codingjona.jonacraft.combat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.function.Consumer;

/**
 * Optional bridge to the wildlife module's integration hooks ({@code WildlifeRuntime.postStagger(Entity, int)} and
 * {@code postPlayerAction(Entity, PlayerAction)}) without a compile dependency in either direction. The handles
 * are resolved once; if the class or a method is missing, or a call ever throws, the bridge logs one line and
 * switches itself off. Every call is then a no-op.
 */
public final class WildlifeBridge {
    public static final String WILDLIFE_MOD_ID = "jonacraft_wildlife";
    public static final String RUNTIME_CLASS = "io.github.codingjona.jonacraft.wildlife.entity.WildlifeRuntime";

    /** Bridge that never calls anything (wildlife not installed). */
    public static final WildlifeBridge OFF = new WildlifeBridge(null, null, null, s -> {});

    private final MethodHandle stagger; // (Object, int) void
    private final MethodHandle action;  // (Object, Object) void
    private final Object parry;         // PlayerAction.PARRY
    private final Consumer<String> log;
    private volatile boolean enabled;
    private int calls;

    private WildlifeBridge(MethodHandle stagger, MethodHandle action, Object parry, Consumer<String> log) {
        this.stagger = stagger;
        this.action = action;
        this.parry = parry;
        this.log = log;
        this.enabled = stagger != null && action != null && parry != null;
    }

    /**
     * Resolves the hooks in {@code className} via {@code loader}. Never throws: on any failure the result is
     * disabled and {@code log} has received exactly one line.
     */
    public static WildlifeBridge resolve(ClassLoader loader, String className, Consumer<String> log) {
        try {
            Class<?> c = Class.forName(className, false, loader);
            Method st = find(c, "postStagger", int.class);
            Method pa = find(c, "postPlayerAction", null);
            Class<?> kind = pa.getParameterTypes()[1];
            Object parry = null;
            for (Object o : kind.getEnumConstants() == null ? new Object[0] : kind.getEnumConstants()) {
                if (((Enum<?>) o).name().equals("PARRY")) {
                    parry = o;
                }
            }
            if (parry == null) {
                throw new NoSuchFieldException(kind.getName() + ".PARRY");
            }
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle sh = lookup.unreflect(st).asType(MethodType.methodType(void.class, Object.class, int.class));
            MethodHandle ah = lookup.unreflect(pa).asType(MethodType.methodType(void.class, Object.class, Object.class));
            return new WildlifeBridge(sh, ah, parry, log);
        } catch (Throwable t) {
            log.accept("wildlife bridge disabled: " + t);
            return new WildlifeBridge(null, null, null, s -> {});
        }
    }

    private static Method find(Class<?> c, String name, Class<?> second) throws NoSuchMethodException {
        for (Method m : c.getMethods()) {
            if (m.getName().equals(name) && Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 2
                    && !m.getParameterTypes()[0].isPrimitive()
                    && (second == null ? m.getParameterTypes()[1].isEnum() : m.getParameterTypes()[1] == second)) {
                return m;
            }
        }
        throw new NoSuchMethodException(c.getName() + "." + name);
    }

    public boolean enabled() {
        return enabled;
    }

    /** Number of hook calls that went through (for tests and the debug command). */
    public int calls() {
        return calls;
    }

    /** The given mob was staggered for {@code ticks}. */
    public void stagger(Object entity, int ticks) {
        if (!enabled || entity == null) {
            return;
        }
        try {
            stagger.invokeExact(entity, ticks);
            calls++;
        } catch (Throwable t) {
            fail(t);
        }
    }

    /** The given player just made a perfect parry. */
    public void parry(Object player) {
        if (!enabled || player == null) {
            return;
        }
        try {
            action.invokeExact(player, parry);
            calls++;
        } catch (Throwable t) {
            fail(t);
        }
    }

    private void fail(Throwable t) {
        if (enabled) {
            enabled = false;
            log.accept("wildlife bridge disabled after a failed call: " + t);
        }
    }
}
