package io.github.codingjona.jonacraft.survival;

import io.github.codingjona.jonacraft.survival.logic.HookStatus;
import io.github.codingjona.jonacraft.survival.logic.HookTable;
import io.github.codingjona.jonacraft.survival.logic.HookTable.Hook;
import io.github.codingjona.jonacraft.survival.logic.HookTable.Side;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Start-up check of the mixin hooks. The plugin ({@link SurvivalMixinPlugin}) records per hook whether it is present;
 * this class reads those verdicts once the game is up (common hooks at server start, client hooks at client start),
 * logs one line per missing hook and switches the affected mechanic off through {@link HookStatus}, so nothing works
 * by halves. A target class that has not been loaded yet is loaded here (without initialising it) so that its mixins
 * are applied and judged. A hook that cannot be judged (class cannot be loaded, no verdict) is reported as
 * unverified and left on.
 */
public final class HookCheck {
    private HookCheck() {}

    private static final Set<Hook> decided = EnumSet.noneOf(Hook.class);
    private static final Set<Hook> missing = EnumSet.noneOf(Hook.class);
    private static boolean commonSummary;
    private static boolean clientSummary;

    /** Judges the common hooks, and the client hooks too when {@code client}. Safe to call more than once. */
    public static synchronized void verify(boolean client) {
        if (!SurvivalMixinPlugin.enabled()) {
            return;
        }
        List<Hook> newlyApplied = new ArrayList<>();
        for (Hook hook : Hook.values()) {
            if (decided.contains(hook) || (hook.side == Side.CLIENT && !client)) {
                continue;
            }
            String verdict = System.getProperty(hook.property());
            if (verdict == null) {
                load(hook);
                verdict = System.getProperty(hook.property());
            }
            if (verdict == null && System.getProperty(HookTable.targetProperty(hook.mixin)) == null) {
                JonaCraftSurvival.LOG.warn("[jonacraft_survival] {}: no verdict from the mixin plugin, hook left on"
                        + " (unverified)", hook.target);
                continue; // not decided: a later call may still judge it
            }
            decided.add(hook);
            if ("applied".equals(verdict)) {
                newlyApplied.add(hook);
            } else {
                missing.add(hook);
                JonaCraftSurvival.LOG.warn("[jonacraft_survival] {}", hook.missingLine());
            }
        }
        HookStatus.setOff(HookTable.mechanicsOff(missing));
        Side scope = client ? Side.CLIENT : Side.COMMON;
        boolean done = scope == Side.CLIENT ? clientSummary : commonSummary;
        if (!done && !newlyApplied.isEmpty()) {
            if (scope == Side.CLIENT) {
                clientSummary = true;
            } else {
                commonSummary = true;
            }
            int total = 0;
            for (Hook h : Hook.values()) {
                total += h.side == Side.COMMON || client ? 1 : 0;
            }
            JonaCraftSurvival.LOG.info("[jonacraft_survival] mixin hooks: {} of {} applied{}", decided.size()
                    - missing.size(), total, missing.isEmpty() ? " (all)" : ", " + missing.size() + " missing");
        }
    }

    /** Forces the transformation of the hook's target class (no static initialisation). */
    private static void load(Hook hook) {
        String target = System.getProperty(HookTable.targetProperty(hook.mixin));
        if (target == null) {
            return;
        }
        try {
            Class.forName(target, false, HookCheck.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError | RuntimeException e) {
            JonaCraftSurvival.LOG.warn("[jonacraft_survival] could not load {} to check {}: {}", target, hook.target,
                    e.toString());
        }
    }
}
