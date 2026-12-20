package io.github.codingjona.jonacraft.survival.logic;

import io.github.codingjona.jonacraft.survival.logic.HookTable.Mechanic;
import java.util.EnumSet;
import java.util.Set;

/**
 * Which mechanics are switched off because a mixin hook is missing. Everything is on until the start-up check has
 * decided (common hooks at server start, client hooks at client start).
 */
public final class HookStatus {
    private HookStatus() {}

    private static volatile Set<Mechanic> off = EnumSet.noneOf(Mechanic.class);

    public static boolean on(Mechanic m) {
        return !off.contains(m);
    }

    /** Replaces the set of switched-off mechanics. */
    public static void setOff(Set<Mechanic> mechanics) {
        Set<Mechanic> copy = EnumSet.noneOf(Mechanic.class);
        copy.addAll(mechanics);
        off = copy;
    }

    public static Set<Mechanic> off() {
        Set<Mechanic> copy = EnumSet.noneOf(Mechanic.class);
        copy.addAll(off);
        return copy;
    }
}
