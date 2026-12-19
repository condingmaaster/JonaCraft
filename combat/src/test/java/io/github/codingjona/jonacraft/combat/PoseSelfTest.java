package io.github.codingjona.jonacraft.combat;

import io.github.codingjona.jonacraft.combat.logic.CombatState;
import io.github.codingjona.jonacraft.combat.logic.Move;
import io.github.codingjona.jonacraft.combat.logic.MoveCatalog;
import io.github.codingjona.jonacraft.combat.logic.PoseLibrary;
import io.github.codingjona.jonacraft.combat.logic.PosePlayback;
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
        // the hip throw visibly turns and bends the whole body, deepest at the launch tick (end of the wind-up)
        var th = cat.get(Move.THROW);
        float launch = th.windup() / (float) th.total();
        float[] atLaunch = PoseLibrary.sample(Move.THROW, launch);
        CombatSelfTest.check(atLaunch[PoseLibrary.ROOT_PITCH] >= 0.6f, "hip throw bends forward at the launch " + atLaunch[PoseLibrary.ROOT_PITCH]);
        CombatSelfTest.check(Math.abs(atLaunch[PoseLibrary.ROOT_YAW]) >= 0.3f, "hip throw pivots at the launch");
        float peakYaw = 0f;
        for (int i = 0; i <= 100; i++) {
            peakYaw = Math.max(peakYaw, Math.abs(PoseLibrary.sample(Move.THROW, i / 100f)[PoseLibrary.ROOT_YAW]));
        }
        CombatSelfTest.check(peakYaw >= 0.5f, "hip throw turns the hips by at least 0.5 rad: " + peakYaw);
        CombatSelfTest.check(PoseLibrary.sample(Move.TACKLE, 0.15f)[PoseLibrary.ROOT_PITCH] >= 0.6f, "tackle leans in");
        float[] chargeEnd = PoseLibrary.sample(Move.HEAVY, 0.18f);
        CombatSelfTest.check(PoseLibrary.CHARGE[PoseLibrary.ROOT_YAW] < -0.3f && chargeEnd[PoseLibrary.ROOT_YAW] > 0.3f,
                "heavy winds the body up and unwinds it through the hit");
        var kk = cat.get(Move.KICK);
        float contact = kk.windup() / (float) kk.total();
        CombatSelfTest.check(PoseLibrary.sample(Move.KICK, contact)[PoseLibrary.R_LEG_X] < -1.0f,
                "snap kick leg is nearly out when the kick activates (tick " + kk.windup() + " of " + kk.total() + ")");
        CombatSelfTest.check(PoseLibrary.CHANNELS == PoseLibrary.NAMES.length, "every channel has a name");
        CombatSelfTest.check(CombatState.stepMove(3, true) == Move.HOOK, "hook is the unarmed finisher");
        playback();
    }

    /** Client bookkeeping: first-person lookups (age 0) keep the entry, moves end, charges expire hard. */
    private static void playback() {
        PosePlayback pb = new PosePlayback();
        int kickTotal = CombatSelfTest.defaults().get(Move.KICK).total();
        pb.start(7, Move.KICK, kickTotal, 1000f, 1);
        // PlayerRenderer.renderHand calls setupAnim with ageInTicks 0 every first-person frame
        for (int i = 0; i < 5; i++) {
            CombatSelfTest.check(pb.poseAt(7, 0f) == null, "age 0 lookup returns no pose");
        }
        CombatSelfTest.check(pb.has(7), "age 0 lookup does not clear the entry");
        CombatSelfTest.check(pb.poseAt(7, 1002.5f) != null, "real clock still animates after age 0 lookups");
        CombatSelfTest.check(pb.poseAt(7, 990f) != null && pb.has(7), "clock behind the start: pose at 0, kept");
        CombatSelfTest.check(pb.poseAt(7, 1000f + kickTotal) == null && !pb.has(7), "move ends after its total");

        // charge pose: held while charging, explicit NONE stops it, otherwise a hard limit
        pb.start(8, Move.HEAVY, 0, 50f, 10);
        CombatSelfTest.check(pb.poseAt(8, 80f) != null, "charge pose while charging");
        pb.start(8, Move.NONE, 0, 90f, 12);
        CombatSelfTest.check(!pb.has(8) && pb.poseAt(8, 95f) == null, "NONE ends the charge pose");
        pb.start(8, Move.HEAVY, 0, 50f, 10);
        CombatSelfTest.check(pb.poseAt(8, 50f + PosePlayback.CHARGE_LIMIT) != null, "charge held up to the limit");
        CombatSelfTest.check(pb.poseAt(8, 51f + PosePlayback.CHARGE_LIMIT) == null && !pb.has(8),
                "charge pose expires on the entity clock");

        // prune: hard expiry on the client tick counter even if the entity is never rendered again
        pb.start(9, Move.HEAVY, 0, 0f, 100);
        pb.start(10, Move.KICK, kickTotal, 0f, 100);
        pb.prune(100 + kickTotal + PosePlayback.GRACE);
        CombatSelfTest.check(pb.has(9) && pb.has(10), "prune keeps entries inside their time");
        pb.prune(101 + kickTotal + PosePlayback.GRACE);
        CombatSelfTest.check(pb.has(9) && !pb.has(10), "prune drops a finished move nobody rendered");
        pb.prune(100 + PosePlayback.CHARGE_LIMIT + PosePlayback.GRACE);
        CombatSelfTest.check(pb.has(9), "prune keeps a charge inside its limit");
        pb.prune(101 + PosePlayback.CHARGE_LIMIT + PosePlayback.GRACE);
        CombatSelfTest.check(pb.size() == 0, "prune drops a stuck charge (lost NONE, died, changed dimension)");
        CombatSelfTest.check(PosePlayback.CHARGE_LIMIT > CombatState.CHARGE_TIMEOUT, "client limit above server timeout");
    }
}
