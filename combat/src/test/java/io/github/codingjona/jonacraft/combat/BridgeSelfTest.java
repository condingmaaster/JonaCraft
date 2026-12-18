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

    static void run() {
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
