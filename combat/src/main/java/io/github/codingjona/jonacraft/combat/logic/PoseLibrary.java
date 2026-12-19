package io.github.codingjona.jonacraft.combat.logic;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Original keyframe choreography for every move, as additive offsets (radians / blocks) on top of the vanilla
 * pose. Pure: the client mixins sample it, the self-test checks continuity, an offline tool draws it.
 *
 * <p>Third-person channels rotate {@code HumanoidModel} parts; first-person channels transform the hand's
 * PoseStack inside {@code ItemInHandRenderer.renderArmWithItem}. Every animation ends at the neutral pose (all
 * zero). HEAVY, THROW and TAKEDOWN start where their predecessor (charge pose / grab hold) ends. The root channels
 * turn and tilt the whole model around its hips (legs included), which the model parts alone cannot do.
 */
public final class PoseLibrary {
    private PoseLibrary() {}

    /** Channel indices into a pose array. */
    public static final int BODY_X = 0, BODY_Y = 1, R_ARM_X = 2, R_ARM_Y = 3, R_ARM_Z = 4, L_ARM_X = 5, L_ARM_Y = 6,
            L_ARM_Z = 7, R_LEG_X = 8, R_LEG_Z = 9, L_LEG_X = 10, L_LEG_Z = 11,
            FP_X = 12, FP_Y = 13, FP_Z = 14, FP_ROT_X = 15, FP_ROT_Y = 16,
            /** Whole-body turn (radians, positive = to the left) and forward lean about the hips: applied by the renderer mixin, not the model. */
            ROOT_YAW = 17, ROOT_PITCH = 18;
    public static final int CHANNELS = 19;
    public static final String[] NAMES = {"bodyX", "bodyY", "rArmX", "rArmY", "rArmZ", "lArmX", "lArmY", "lArmZ",
            "rLegX", "rLegZ", "lLegX", "lLegZ", "fpX", "fpY", "fpZ", "fpRotX", "fpRotY",
            "rootYaw", "rootPitch"};

    /** One keyframe: time in [0,1] of the move's timeline and the pose at that time. */
    public record Key(float t, float[] pose) {}

    /** Ticks the charge pose takes to blend in after HEAVY_START. */
    public static final float CHARGE_BLEND_TICKS = 6f;

    static float[] pose(float... kv) {
        float[] p = new float[CHANNELS];
        for (int i = 0; i + 1 < kv.length; i += 2) {
            p[(int) kv[i]] = kv[i + 1];
        }
        return p;
    }

    static final float[] NEUTRAL = new float[CHANNELS];

    /** Held while charging the heavy attack: weapon arm drawn back and up, torso wound up, guard arm forward. */
    public static final float[] CHARGE = pose(R_ARM_X, -2.1f, R_ARM_Z, 0.25f, BODY_Y, -0.45f, L_ARM_X, -0.6f,
            L_ARM_Y, 0.3f, R_LEG_X, 0.25f, L_LEG_X, -0.25f, FP_X, 0.08f, FP_Y, 0.06f, FP_Z, 0.18f, FP_ROT_X, 0.45f,
            ROOT_YAW, -0.35f, ROOT_PITCH, -0.12f);
    /** Grab hold: both arms forward and slightly inward, torso leaning in. */
    public static final float[] GRAB_HOLD = pose(R_ARM_X, -1.35f, R_ARM_Y, -0.3f, L_ARM_X, -1.35f, L_ARM_Y, 0.3f,
            BODY_X, 0.15f, FP_Y, 0.05f, FP_Z, -0.12f, FP_ROT_X, -0.25f, ROOT_PITCH, 0.1f);

    private static final Map<Move, List<Key>> ANIMS = new EnumMap<>(Move.class);

    static {
        ANIMS.put(Move.DODGE, List.of(
                new Key(0f, NEUTRAL),
                new Key(0.18f, pose(BODY_X, 0.3f, R_ARM_Z, 0.55f, L_ARM_Z, -0.55f, R_LEG_X, -0.35f, L_LEG_X, 0.35f,
                        R_LEG_Z, 0.15f, L_LEG_Z, -0.15f, FP_X, -0.1f, FP_Y, -0.12f, FP_ROT_Y, 0.15f)),
                new Key(0.5f, pose(BODY_X, 0.25f, R_ARM_Z, 0.45f, L_ARM_Z, -0.45f, R_LEG_X, -0.25f, L_LEG_X, 0.25f,
                        R_LEG_Z, 0.1f, L_LEG_Z, -0.1f, FP_X, -0.06f, FP_Y, -0.1f, FP_ROT_Y, 0.1f)),
                new Key(1f, NEUTRAL)));
        // Snap kick (6 ticks): chamber the knee, lean back at the hips, whip the leg out and pull it back.
        ANIMS.put(Move.KICK, List.of(
                new Key(0f, NEUTRAL),
                new Key(0.22f, pose(R_LEG_X, -0.8f, BODY_X, -0.1f, ROOT_PITCH, -0.08f, R_ARM_X, -0.6f, L_ARM_X, -0.8f,
                        L_ARM_Y, 0.2f, FP_Y, -0.03f, FP_ROT_X, 0.08f)),
                new Key(0.5f, pose(R_LEG_X, -1.4f, BODY_X, -0.2f, ROOT_PITCH, -0.14f, R_ARM_X, -0.5f, L_ARM_X, -0.7f,
                        L_ARM_Y, 0.2f, FP_Y, -0.1f, FP_Z, 0.04f, FP_ROT_X, 0.2f)),
                new Key(0.66f, pose(R_LEG_X, -1.25f, BODY_X, -0.16f, ROOT_PITCH, -0.1f, R_ARM_X, -0.5f, L_ARM_X, -0.7f,
                        L_ARM_Y, 0.2f, FP_Y, -0.08f, FP_Z, 0.03f, FP_ROT_X, 0.16f)),
                new Key(0.83f, pose(R_LEG_X, -0.55f, BODY_X, -0.06f, ROOT_PITCH, -0.04f, R_ARM_X, -0.25f, L_ARM_X, -0.35f,
                        FP_Y, -0.03f)),
                new Key(1f, NEUTRAL)));
        // Roundhouse: wind the torso, leg swings out to the side and around, arms counter-balance.
        ANIMS.put(Move.ROUNDHOUSE, List.of(
                new Key(0f, NEUTRAL),
                new Key(0.3f, pose(BODY_Y, -0.5f, R_LEG_X, -0.7f, R_LEG_Z, 0.6f, R_ARM_Z, 0.5f, L_ARM_X, -0.8f,
                        FP_X, 0.06f, FP_Y, -0.05f, FP_ROT_Y, -0.15f)),
                new Key(0.45f, pose(BODY_Y, 0.55f, R_LEG_X, -1.25f, R_LEG_Z, 0.95f, R_ARM_Z, 0.7f, L_ARM_X, -0.6f,
                        L_ARM_Z, -0.4f, FP_X, -0.08f, FP_Y, -0.12f, FP_ROT_Y, 0.2f)),
                new Key(0.55f, pose(BODY_Y, 0.6f, R_LEG_X, -1.1f, R_LEG_Z, 0.8f, R_ARM_Z, 0.6f, L_ARM_X, -0.5f,
                        L_ARM_Z, -0.35f, FP_X, -0.07f, FP_Y, -0.1f, FP_ROT_Y, 0.18f)),
                new Key(1f, NEUTRAL)));
        // Heavy strike from the wound-up charge pose: the whole body unwinds, the arm drives through, settle.
        ANIMS.put(Move.HEAVY, List.of(
                new Key(0f, CHARGE),
                new Key(0.18f, pose(R_ARM_X, -0.35f, R_ARM_Z, -0.2f, BODY_Y, 0.55f, BODY_X, 0.2f, L_ARM_X, -0.3f,
                        R_LEG_X, -0.3f, L_LEG_X, 0.3f, FP_X, -0.1f, FP_Y, -0.08f, FP_Z, -0.28f, FP_ROT_X, -0.6f,
                        ROOT_YAW, 0.45f, ROOT_PITCH, 0.25f)),
                new Key(0.35f, pose(R_ARM_X, -0.25f, R_ARM_Z, -0.15f, BODY_Y, 0.5f, BODY_X, 0.18f, L_ARM_X, -0.25f,
                        R_LEG_X, -0.25f, L_LEG_X, 0.25f, FP_X, -0.08f, FP_Y, -0.08f, FP_Z, -0.2f, FP_ROT_X, -0.45f,
                        ROOT_YAW, 0.4f, ROOT_PITCH, 0.22f)),
                new Key(1f, NEUTRAL)));
        // Armed light combo: subtle body twist on top of vanilla's swing; the finisher leans in.
        ANIMS.put(Move.COMBO_1, List.of(new Key(0f, NEUTRAL),
                new Key(0.3f, pose(BODY_Y, 0.25f, FP_ROT_Y, 0.05f)), new Key(1f, NEUTRAL)));
        ANIMS.put(Move.COMBO_2, List.of(new Key(0f, NEUTRAL),
                new Key(0.3f, pose(BODY_Y, -0.3f, L_ARM_X, -0.3f, FP_ROT_Y, -0.08f)), new Key(1f, NEUTRAL)));
        ANIMS.put(Move.COMBO_3, List.of(new Key(0f, NEUTRAL),
                new Key(0.3f, pose(BODY_Y, 0.45f, BODY_X, 0.2f, R_LEG_X, -0.3f, L_LEG_X, 0.2f, FP_Z, -0.1f,
                        FP_ROT_X, -0.2f)),
                new Key(1f, NEUTRAL)));
        // Unarmed strikes: jab (lead straight), cross (rear straight with torso turn), hook (arc).
        ANIMS.put(Move.JAB, List.of(new Key(0f, NEUTRAL),
                new Key(0.3f, pose(R_ARM_X, -1.5f, BODY_Y, 0.2f, L_ARM_X, -0.9f, L_ARM_Y, 0.3f, FP_Z, -0.25f,
                        FP_Y, 0.04f)),
                new Key(1f, NEUTRAL)));
        ANIMS.put(Move.CROSS, List.of(new Key(0f, NEUTRAL),
                new Key(0.3f, pose(L_ARM_X, -1.55f, BODY_Y, -0.4f, R_ARM_X, -0.9f, R_ARM_Y, -0.3f, R_LEG_X, 0.15f,
                        FP_X, -0.12f, FP_Z, 0.06f, FP_ROT_Y, -0.2f)),
                new Key(1f, NEUTRAL)));
        ANIMS.put(Move.HOOK, List.of(new Key(0f, NEUTRAL),
                new Key(0.2f, pose(R_ARM_X, -1.2f, R_ARM_Y, 0.7f, BODY_Y, -0.3f, L_ARM_X, -0.8f, FP_X, 0.12f,
                        FP_ROT_Y, 0.3f)),
                new Key(0.45f, pose(R_ARM_X, -1.35f, R_ARM_Y, -0.45f, BODY_Y, 0.5f, L_ARM_X, -0.7f, FP_X, -0.14f,
                        FP_Z, -0.12f, FP_ROT_Y, -0.35f)),
                new Key(1f, NEUTRAL)));
        ANIMS.put(Move.GRAB, List.of(
                new Key(0f, NEUTRAL),
                new Key(2f / 12f, GRAB_HOLD),
                new Key(8f / 12f, GRAB_HOLD),
                new Key(1f, NEUTRAL)));
        // Hip throw (16 ticks, the launch is at 4): both arms pull the opponent in, the body pivots on the hips towards
        // him, bends deeply forward at the launch tick and straightens up again while the opponent flies.
        ANIMS.put(Move.THROW, List.of(
                new Key(0f, GRAB_HOLD),
                new Key(0.12f, pose(R_ARM_X, -1.0f, R_ARM_Y, -0.5f, L_ARM_X, -1.0f, L_ARM_Y, 0.5f, BODY_X, 0.2f,
                        R_LEG_X, 0.2f, L_LEG_X, -0.2f, ROOT_YAW, 0.55f, ROOT_PITCH, 0.15f, FP_X, 0.1f, FP_Y, 0.0f,
                        FP_Z, 0.04f, FP_ROT_Y, -0.25f)),
                new Key(0.25f, pose(R_ARM_X, -0.45f, R_ARM_Y, 0.35f, L_ARM_X, -0.5f, L_ARM_Y, -0.1f, BODY_X, 0.35f,
                        R_LEG_X, -0.2f, L_LEG_X, 0.25f, ROOT_YAW, 0.35f, ROOT_PITCH, 0.75f, FP_X, -0.1f, FP_Y, -0.2f,
                        FP_Z, -0.1f, FP_ROT_X, -0.7f, FP_ROT_Y, 0.3f)),
                new Key(0.45f, pose(R_ARM_X, -0.3f, L_ARM_X, -0.3f, BODY_X, 0.25f, ROOT_YAW, 0.15f, ROOT_PITCH, 0.45f,
                        R_LEG_X, -0.1f, L_LEG_X, 0.1f, FP_Y, -0.1f, FP_ROT_X, -0.3f)),
                new Key(1f, NEUTRAL)));
        // Takedown: pull the opponent down in front, bending forward with a dropped stance.
        ANIMS.put(Move.TAKEDOWN, List.of(
                new Key(0f, GRAB_HOLD),
                new Key(0.25f, pose(R_ARM_X, -0.7f, L_ARM_X, -0.7f, BODY_X, 0.25f, ROOT_PITCH, 0.5f, R_LEG_X, -0.35f,
                        L_LEG_X, 0.35f, FP_Y, -0.15f, FP_ROT_X, -0.4f)),
                new Key(0.45f, pose(R_ARM_X, -0.6f, L_ARM_X, -0.6f, BODY_X, 0.2f, ROOT_PITCH, 0.45f, R_LEG_X, -0.3f,
                        L_LEG_X, 0.3f, FP_Y, -0.13f, FP_ROT_X, -0.35f)),
                new Key(1f, NEUTRAL)));
        // Tackle: dive in with both arms forward, body bent over the lead leg, then straighten up slowly.
        ANIMS.put(Move.TACKLE, List.of(new Key(0f, NEUTRAL),
                new Key(0.15f, pose(BODY_X, 0.15f, ROOT_PITCH, 0.7f, R_ARM_X, -1.5f, L_ARM_X, -1.5f, R_ARM_Y, -0.2f,
                        L_ARM_Y, 0.2f, R_LEG_X, -0.7f, L_LEG_X, 0.5f, FP_Z, -0.2f, FP_Y, -0.06f, FP_ROT_X, -0.3f)),
                new Key(0.4f, pose(BODY_X, 0.15f, ROOT_PITCH, 0.6f, R_ARM_X, -1.3f, L_ARM_X, -1.3f, R_LEG_X, -0.5f,
                        L_LEG_X, 0.4f, FP_Z, -0.12f, FP_Y, -0.08f, FP_ROT_X, -0.2f)),
                new Key(1f, NEUTRAL)));
        // Parry: quick snap of the shield arm and torso, then settle.
        ANIMS.put(Move.PARRY, List.of(new Key(0f, NEUTRAL),
                new Key(0.25f, pose(L_ARM_X, -0.45f, L_ARM_Y, 0.3f, BODY_Y, -0.25f, FP_X, 0.05f, FP_Z, -0.06f)),
                new Key(1f, NEUTRAL)));
    }

    public static List<Key> keys(Move m) {
        return ANIMS.get(m);
    }

    public static boolean has(Move m) {
        return ANIMS.containsKey(m);
    }

    /** Smoothstep-interpolated pose at {@code progress} in [0,1] (clamped). Unknown moves return neutral. */
    public static float[] sample(Move m, float progress) {
        List<Key> keys = ANIMS.get(m);
        float[] out = new float[CHANNELS];
        if (keys == null) {
            return out;
        }
        float t = Math.max(0f, Math.min(1f, progress));
        Key a = keys.get(0);
        Key b = keys.get(keys.size() - 1);
        for (int i = 0; i + 1 < keys.size(); i++) {
            if (t >= keys.get(i).t() && t <= keys.get(i + 1).t()) {
                a = keys.get(i);
                b = keys.get(i + 1);
                break;
            }
        }
        float span = b.t() - a.t();
        float u = span <= 0 ? 1f : (t - a.t()) / span;
        float s = u * u * (3f - 2f * u);
        for (int c = 0; c < CHANNELS; c++) {
            out[c] = a.pose()[c] + (b.pose()[c] - a.pose()[c]) * s;
        }
        return out;
    }

    /** Charge pose blended in over {@link #CHARGE_BLEND_TICKS}. */
    public static float[] sampleCharge(float ticksCharging) {
        float u = Math.max(0f, Math.min(1f, ticksCharging / CHARGE_BLEND_TICKS));
        float s = u * u * (3f - 2f * u);
        float[] out = new float[CHANNELS];
        for (int c = 0; c < CHANNELS; c++) {
            out[c] = CHARGE[c] * s;
        }
        return out;
    }
}
