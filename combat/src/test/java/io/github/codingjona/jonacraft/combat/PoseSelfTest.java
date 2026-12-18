package io.github.codingjona.jonacraft.combat;

import io.github.codingjona.jonacraft.combat.logic.CombatState;
import io.github.codingjona.jonacraft.combat.logic.Move;
import io.github.codingjona.jonacraft.combat.logic.MoveCatalog;
import io.github.codingjona.jonacraft.combat.logic.PoseLibrary;
import java.util.List;

/** Pose sampler: continuity, bounded speed, neutral start/end and chaining of every animation. */
final class PoseSelfTest {
    /** Max change of any rotation channel between two samples 1/20 tick apart (continuity). */
    static final double MAX_STEP = 0.1;
    /** Max change of any rotation channel per game tick (no snapping). */
    static final double MAX_PER_TICK = 1.0;
    /** Max |offset| of a rotation channel (~115 degrees) and of a first-person translation (blocks). */
    static final double MAX_ROT = 2.2;
    static final double MAX_FP_TRANSLATE = 0.3;

    private PoseSelfTest() {}

    static void run() {
        MoveCatalog cat = CombatSelfTest.defaults();
        for (Move m : Move.values()) {
            if (!PoseLibrary.has(m)) {
                CombatSelfTest.check(m == Move.NONE, "every move has an animation: " + m);
                continue;
            }
            List<PoseLibrary.Key> keys = PoseLibrary.keys(m);
            CombatSelfTest.check(keys.get(0).t() == 0f && keys.get(keys.size() - 1).t() == 1f, m + " keys span 0..1");
            for (int i = 1; i < keys.size(); i++) {
                CombatSelfTest.check(keys.get(i).t() > keys.get(i - 1).t(), m + " key times increase");
            }
            int total = m.phased() ? cat.get(m).total() : (m == Move.PARRY ? 10 : 8);
            CombatSelfTest.check(total > 0, m + " has a duration");
            int samples = total * 20;
            float[] prev = PoseLibrary.sample(m, 0f);
            float[] prevTick = prev;
            for (int i = 1; i <= samples; i++) {
                float[] cur = PoseLibrary.sample(m, i / (float) samples);
                for (int c = 0; c < PoseLibrary.CHANNELS; c++) {
                    CombatSelfTest.check(Math.abs(cur[c] - prev[c]) <= MAX_STEP,
                            m + " jump in " + PoseLibrary.NAMES[c] + " at sample " + i);
                    double limit = c >= PoseLibrary.FP_X && c <= PoseLibrary.FP_Z ? MAX_FP_TRANSLATE : MAX_ROT;
                    CombatSelfTest.check(Math.abs(cur[c]) <= limit, m + " " + PoseLibrary.NAMES[c] + " within range");
                }
                if (i % 20 == 0) {
                    for (int c = 0; c < PoseLibrary.CHANNELS; c++) {
                        CombatSelfTest.check(Math.abs(cur[c] - prevTick[c]) <= MAX_PER_TICK,
                                m + " too fast in " + PoseLibrary.NAMES[c] + " at tick " + i / 20);
                    }
                    prevTick = cur;
                }
                prev = cur;
            }
            float[] end = PoseLibrary.sample(m, 1f);
            for (int c = 0; c < PoseLibrary.CHANNELS; c++) {
                CombatSelfTest.check(end[c] == 0f, m + " ends neutral in " + PoseLibrary.NAMES[c]);
            }
            float[] start = PoseLibrary.sample(m, 0f);
            float[] expectedStart = switch (m) {
                case HEAVY -> PoseLibrary.CHARGE;
                case THROW, TAKEDOWN -> PoseLibrary.GRAB_HOLD;
                default -> new float[PoseLibrary.CHANNELS];
            };
            for (int c = 0; c < PoseLibrary.CHANNELS; c++) {
                CombatSelfTest.check(start[c] == expectedStart[c], m + " starts where its predecessor ends, " + PoseLibrary.NAMES[c]);
            }
        }
        // the charge pose blends in smoothly from neutral and holds
        float[] prev = PoseLibrary.sampleCharge(0);
        for (int c = 0; c < PoseLibrary.CHANNELS; c++) {
            CombatSelfTest.check(prev[c] == 0f, "charge starts neutral");
        }
        for (int i = 1; i <= 200; i++) {
            float[] cur = PoseLibrary.sampleCharge(i / 20f);
            for (int c = 0; c < PoseLibrary.CHANNELS; c++) {
                CombatSelfTest.check(Math.abs(cur[c] - prev[c]) <= MAX_STEP, "charge blend continuous");
            }
            prev = cur;
        }
        float[] held = PoseLibrary.sampleCharge(50);
        for (int c = 0; c < PoseLibrary.CHANNELS; c++) {
            CombatSelfTest.check(held[c] == PoseLibrary.CHARGE[c], "charge holds");
        }
        // the grab hold covers the whole active phase (pinned pose while holding)
        var g = cat.get(Move.GRAB);
        float holdFrom = g.windup() / (float) g.total();
        float holdTo = (g.windup() + g.active()) / (float) g.total();
        float[] mid = PoseLibrary.sample(Move.GRAB, (holdFrom + holdTo) / 2);
        for (int c = 0; c < PoseLibrary.CHANNELS; c++) {
            CombatSelfTest.check(mid[c] == PoseLibrary.GRAB_HOLD[c], "grab holds during active phase");
        }
        // the kick's leg is extended during the active phase (visible contact)
        var k = cat.get(Move.KICK);
        float active = (k.windup() + 1) / (float) k.total();
        CombatSelfTest.check(PoseLibrary.sample(Move.KICK, active)[PoseLibrary.R_LEG_X] < -1.2f, "kick extended when active");
        CombatSelfTest.check(CombatState.stepMove(3, true) == Move.HOOK, "hook is the unarmed finisher");
    }
}
