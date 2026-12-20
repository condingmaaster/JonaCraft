package io.github.codingjona.jonacraft.combat;

import java.util.ArrayList;
import java.util.List;

/** Wildlife bridge: resolution against stand-in classes, and every fallback path (missing, incomplete, throwing). */
public final class BridgeSelfTest {
    private BridgeSelfTest() {}

    /** Same shape as WildlifeRuntime's hooks (first parameter Entity there). */
    public static final class GoodRuntime {
        public enum PlayerAction { PARRY }

        static final List<String> CALLS = new ArrayList<>();

        public static void postStagger(Object entity, int ticks) {
            CALLS.add("stagger " + entity + " " + ticks);
        }

        public static void postPlayerAction(Object player, PlayerAction kind) {
            CALLS.add("action " + player + " " + kind);
        }
    }

    /** The enum lacks PARRY. */
    public static final class NoParryRuntime {
        public enum PlayerAction { DODGE }

        public static void postStagger(Object entity, int ticks) {}

        public static void postPlayerAction(Object player, PlayerAction kind) {}
    }

    /** Resolves, but every call throws. */
    public static final class ThrowingRuntime {
        public enum PlayerAction { PARRY }

        static int stagger;

        public static void postStagger(Object entity, int ticks) {
            stagger++;
            throw new IllegalStateException("boom");
        }

        public static void postPlayerAction(Object player, PlayerAction kind) {
            throw new IllegalStateException("boom");
        }
    }

    /** Stand-in for Core's capability key, registry and core class. */
    public record FakeKey(String id) {}

    public static final class FakeRegistry {
        final java.util.Map<FakeKey, Object> entries = new java.util.HashMap<>();

        public java.util.Optional<Object> find(FakeKey key) {
            return java.util.Optional.ofNullable(entries.get(key));
        }
    }

    public static final class FakeCore {
        static final FakeRegistry REGISTRY = new FakeRegistry();

        public static FakeRegistry capabilities() {
            return REGISTRY;
        }
    }

    /** Same shape as Core's PlayerStaminaModifier (parameter Player there). */
    public interface FakeModifier {
        FakeKey KEY = new FakeKey("jonacraft:player_stamina_modifier");

        float regenFactor(Object player);

        float maxFactor(Object player);
    }

    static void stamina() {
        ClassLoader cl = BridgeSelfTest.class.getClassLoader();
        List<String> log = new ArrayList<>();
        String mod = FakeModifier.class.getName();
        String core = FakeCore.class.getName();

        StaminaBridge none = StaminaBridge.resolve(cl, mod, core, log::add);
        CombatSelfTest.check(!none.enabled() && log.size() == 1 && none.regenFactor("steve") == 1f
                && none.maxFactor("steve") == 1f, "no modifier registered: off, factors exactly 1");

        float[] value = {0.6f, 0.9f};
        FakeCore.REGISTRY.entries.put(FakeModifier.KEY, new FakeModifier() {
            public float regenFactor(Object player) {
                return value[0];
            }

            public float maxFactor(Object player) {
                return value[1];
            }
        });
        log.clear();
        StaminaBridge on = StaminaBridge.resolve(cl, mod, core, log::add);
        CombatSelfTest.check(on.enabled() && log.isEmpty(), "registered modifier resolves");
        CombatSelfTest.check(on.regenFactor("steve") == 0.6f && on.maxFactor("steve") == 0.9f, "factors forwarded");
        value[0] = 0.01f;
        value[1] = 7f;
        CombatSelfTest.check(on.regenFactor("steve") == StaminaBridge.MIN_REGEN && on.maxFactor("steve") == 1f,
                "factors clamped: may slow, never stop or boost");
        value[0] = Float.NaN;
        CombatSelfTest.check(on.regenFactor("steve") == 1f && on.regenFactor(null) == 1f, "NaN and null -> 1");

        FakeCore.REGISTRY.entries.put(FakeModifier.KEY, new FakeModifier() {
            public float regenFactor(Object player) {
                throw new IllegalStateException("boom");
            }

            public float maxFactor(Object player) {
                return 0.5f;
            }
        });
        log.clear();
        StaminaBridge throwing = StaminaBridge.resolve(cl, mod, core, log::add);
        CombatSelfTest.check(throwing.regenFactor("steve") == 1f && !throwing.enabled() && log.size() == 1,
                "a throwing modifier disables the bridge once");
        CombatSelfTest.check(throwing.maxFactor("steve") == 1f && log.size() == 1, "then silent factors of 1");
        FakeCore.REGISTRY.entries.clear();

        log.clear();
        StaminaBridge missing = StaminaBridge.resolve(cl, "io.github.codingjona.jonacraft.core.Nope", core, log::add);
        CombatSelfTest.check(!missing.enabled() && log.size() == 1 && missing.regenFactor("steve") == 1f,
                "no Core: off, one log line");
        log.clear();
        StaminaBridge noKey = StaminaBridge.resolve(cl, String.class.getName(), core, log::add);
        CombatSelfTest.check(!noKey.enabled() && log.size() == 1, "class without KEY: off");
        CombatSelfTest.check(!StaminaBridge.OFF.enabled() && StaminaBridge.OFF.maxFactor("steve") == 1f, "OFF bridge");
    }

    static void run() {
        stamina();
        ClassLoader cl = BridgeSelfTest.class.getClassLoader();
        List<String> log = new ArrayList<>();

        WildlifeBridge good = WildlifeBridge.resolve(cl, GoodRuntime.class.getName(), log::add);
        CombatSelfTest.check(good.enabled() && log.isEmpty(), "bridge resolves the hooks");
        good.stagger("zombie", 30);
        good.parry("steve");
        good.stagger(null, 5);
        CombatSelfTest.check(GoodRuntime.CALLS.equals(List.of("stagger zombie 30", "action steve PARRY")),
                "bridge forwards stagger and PARRY: " + GoodRuntime.CALLS);
        CombatSelfTest.check(good.calls() == 2, "bridge counts calls");

        WildlifeBridge missing = WildlifeBridge.resolve(cl, "io.github.codingjona.jonacraft.wildlife.Nope", log::add);
        CombatSelfTest.check(!missing.enabled() && log.size() == 1, "missing class: disabled, one log line");
        missing.stagger("zombie", 30);
        missing.parry("steve");
        CombatSelfTest.check(missing.calls() == 0 && log.size() == 1, "disabled bridge is a silent no-op");

        log.clear();
        WildlifeBridge noParry = WildlifeBridge.resolve(cl, NoParryRuntime.class.getName(), log::add);
        CombatSelfTest.check(!noParry.enabled() && log.size() == 1, "enum without PARRY: disabled, one log line");

        log.clear();
        WildlifeBridge wrongShape = WildlifeBridge.resolve(cl, String.class.getName(), log::add);
        CombatSelfTest.check(!wrongShape.enabled() && log.size() == 1, "class without hooks: disabled");

        log.clear();
        WildlifeBridge throwing = WildlifeBridge.resolve(cl, ThrowingRuntime.class.getName(), log::add);
        CombatSelfTest.check(throwing.enabled() && log.isEmpty(), "throwing runtime resolves");
        throwing.stagger("zombie", 10);
        CombatSelfTest.check(!throwing.enabled() && log.size() == 1, "a throwing call disables the bridge once");
        throwing.stagger("zombie", 10);
        throwing.parry("steve");
        CombatSelfTest.check(ThrowingRuntime.stagger == 1 && log.size() == 1, "no further calls or log lines");

        CombatSelfTest.check(!WildlifeBridge.OFF.enabled(), "OFF bridge is disabled");
        WildlifeBridge.OFF.stagger("zombie", 10);
        WildlifeBridge.OFF.parry("steve");
        CombatSelfTest.check(WildlifeBridge.OFF.calls() == 0, "OFF bridge does nothing");
    }
}
