package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure positioning decisions for illagers and witches: pillagers keep crossbow range and spread out, vindicators
 * flank in a group, witches keep their distance, back off to recover and reposition when they lose sight. Only
 * where and when they move; targeting, raids, patrols, attacks, crossbow charging, potions and damage stay vanilla.
 * Angles follow {@link TacticsLogic} (Minecraft yaw, relative bearings seen from the target). No Minecraft types.
 */
public final class RaiderLogic {
    private RaiderLogic() {}

    // ---- Pillager ------------------------------------------------------------------------------------------

    /**
     * What a pillager adds while the vanilla crossbow goal stands and shoots. Applied as the vanilla strafe input
     * (the same mechanism the vanilla bow goal uses), never by interrupting the crossbow goal: that goal clears the
     * target and empties a charged crossbow when it is stopped.
     */
    public enum PillagerMove { HOLD, BACK_OFF, SPREAD }

    /** A target closer than this makes the pillager back off; it stops once beyond {@link #KEEP_RELEASE}. */
    public static final double KEEP_NEAR = 5.0;
    public static final double KEEP_RELEASE = 6.5;
    /** Another raider closer than this makes the pillager side-step away; it stops beyond {@link #SPREAD_RELEASE}. */
    public static final double SPREAD_DISTANCE = 2.5;
    public static final double SPREAD_RELEASE = 3.5;
    /** Strafe inputs (vanilla bow goal: 0.5 each). */
    public static final float STRAFE_BACK = -0.5f;
    public static final float STRAFE_SIDE = 0.5f;
    public static final float BACK_SIDE = 0.2f;
    /** At most this long in one strafe move before it is re-decided. */
    public static final int PILLAGER_DECIDE_TICKS = 10;

    /**
     * Next move with hysteresis. {@code inRange}: the crossbow goal is standing (it sees the target within its
     * attack radius and has stopped walking). {@code allyDistance}: nearest other raider with any target (NaN: none).
     */
    public static PillagerMove pillagerMove(PillagerMove previous, double distance, double allyDistance, boolean inRange) {
        return pillagerMove(previous, distance, allyDistance, inRange, false);
    }

    /** A badly hurt pillager keeps the far edge of its crossbow range. */
    public static final double KEEP_NEAR_HURT = 7.0;
    public static final double KEEP_RELEASE_HURT = 7.8;

    /**
     * Like the four-argument form; {@code hurt} (below {@link GuardLogic#lowHealthBelow}) raises the back-off
     * distance to the far edge of the crossbow's 8-block range. A pillager cannot walk off to allies without
     * stopping the vanilla crossbow goal (which would clear its target and empty the crossbow), so keeping that
     * range with the strafe input is as far as its disengaging goes.
     */
    public static PillagerMove pillagerMove(PillagerMove previous, double distance, double allyDistance, boolean inRange,
                                            boolean hurt) {
        if (!inRange || !(distance >= 0.0)) return PillagerMove.HOLD;
        double near = previous == PillagerMove.BACK_OFF ? (hurt ? KEEP_RELEASE_HURT : KEEP_RELEASE)
                : (hurt ? KEEP_NEAR_HURT : KEEP_NEAR);
        if (distance < near) return PillagerMove.BACK_OFF;
        double spread = previous == PillagerMove.SPREAD ? SPREAD_RELEASE : SPREAD_DISTANCE;
        if (allyDistance >= 0.0 && allyDistance < spread) return PillagerMove.SPREAD;
        return PillagerMove.HOLD;
    }

    public static float strafeForward(PillagerMove move) {
        return move == PillagerMove.BACK_OFF ? STRAFE_BACK : 0f;
    }

    /** Sideways input; {@code side} is +1 (towards the mob's left, positive vanilla xxa) or -1. */
    public static float strafeSide(PillagerMove move, int side) {
        int s = side >= 0 ? 1 : -1;
        return move == PillagerMove.SPREAD ? STRAFE_SIDE * s : move == PillagerMove.BACK_OFF ? BACK_SIDE * s : 0f;
    }

    /**
     * Side to step to so that an ally at (ax, az) ends up further away, for a mob at (px, pz) facing (tx, tz):
     * +1 = towards the mob's left (positive vanilla xxa), -1 = right. Ties use the seed.
     */
    public static int sideAwayFrom(double px, double pz, double tx, double tz, double ax, double az, long seed) {
        double fx = tx - px, fz = tz - pz;
        // Left of the facing direction in Minecraft's frame (yaw 0 faces +z, its left is +x).
        double lx = fz, lz = -fx;
        double dot = (ax - px) * lx + (az - pz) * lz;
        if (Math.abs(dot) < 1.0e-9) return (seed & 1L) == 0L ? 1 : -1;
        return dot > 0 ? -1 : 1;
    }

    /** Side for backing off when nobody is near: a slow individual alternation so a pillager arcs, not a line. */
    public static int backSide(long seed, long now) {
        return Math.floorMod(Math.floorDiv(now, 40L) + seed, 2L) == 0 ? 1 : -1;
    }

    // ---- Vindicator ----------------------------------------------------------------------------------------

    public static final double FLANK_MIN = 3.5;
    public static final double FLANK_MAX = 12.0;
    public static final double FLANK_RADIUS = 3.0;
    /** Arrived when within this many degrees of the slot bearing. */
    public static final double FLANK_ARRIVE_DEGREES = 25.0;
    public static final int FLANK_MAX_TICKS = 60;
    public static final int FLANK_COOLDOWN_TICKS = 100;
    /**
     * Half-width of the box searched for vindicators chasing the same target. Covers the whole flank start range
     * (12 blocks) so a flanker always finds itself in the group (the server run showed rear-slot fallbacks at 10).
     */
    public static final int GROUP_RANGE = 13;

    /**
     * Whether a vindicator should flank instead of charging straight in: only in a group (two or more vindicators on
     * the same target), only at mid range, never as a member of a patrol (patrol members hold ground as a group in
     * vanilla), and not while the cooldown after the last flank runs.
     */
    public static boolean flank(int vindicatorsOnTarget, double distance, boolean patrolling, long now, long lastFlankEnd) {
        if (patrolling || vindicatorsOnTarget < 2) return false;
        if (!(distance > FLANK_MIN && distance < FLANK_MAX)) return false;
        return lastFlankEnd == Long.MIN_VALUE || now < lastFlankEnd || now - lastFlankEnd >= FLANK_COOLDOWN_TICKS;
    }

    /** Vanilla melee cooldown ({@code MeleeAttackGoal.resetAttackCooldown}: 20 ticks between hits). */
    public static final int MELEE_COOLDOWN_TICKS = 20;

    /**
     * Whether flanking may start, as far as attack timing goes. Interrupting the vanilla melee goal resets its attack
     * cooldown when it starts again ({@code start()} sets it to 0), so a flank only starts once the vanilla cooldown
     * would have run out anyway (no hit for {@link #MELEE_COOLDOWN_TICKS}); the hit after the flank is then never
     * earlier than in vanilla. {@code ticksSinceLastHit} is Long.MAX_VALUE when it never hit; a negative value (a
     * reset clock) counts as not cooled.
     */
    public static boolean flankTimingOk(long ticksSinceLastHit) {
        return ticksSinceLastHit >= MELEE_COOLDOWN_TICKS;
    }

    /** Whether a flanker standing at relative bearing {@code current} has reached its slot. */
    public static boolean flankArrived(double current, double slot) {
        return Math.abs(TacticsLogic.wrap(current - slot)) <= FLANK_ARRIVE_DEGREES;
    }

    // ---- Witch ---------------------------------------------------------------------------------------------

    public enum WitchMove { VANILLA, BACK_OFF, RECOVER, REPOSITION }

    /** Closer than this the witch backs off (her potions splash her too, and she is slow to throw). */
    public static final double WITCH_NEAR = 4.5;
    /** Below this health fraction with the target near, she backs off far to recover (vanilla drinks healing). */
    public static final double WITCH_HURT = 0.5;
    public static final double WITCH_HURT_RANGE = 10.0;
    public static final int WITCH_BLIND_TICKS = 40;
    public static final double WITCH_BLIND_RANGE = 20.0;
    public static final int WITCH_MOVE_TICKS = 40;
    public static final int WITCH_RECOVER_TICKS = 70;
    public static final int WITCH_PAUSE_TICKS = 40;
    public static final int WITCH_RECOVER_COOLDOWN_TICKS = 300;

    /**
     * Next witch move. Nothing at all when the "target" is an ally she wants to heal (raid support stays vanilla).
     * Priority: recover when hurt and pressed (at most once per cooldown), then back off from a close target, then
     * reposition after losing sight for a while.
     */
    public static WitchMove witchMove(boolean targetIsAlly, double distance, double healthFraction, boolean seen,
                                      long unseenTicks, long now, long lastRecover) {
        if (targetIsAlly || !(distance >= 0.0)) return WitchMove.VANILLA;
        boolean recoverReady = lastRecover == Long.MIN_VALUE || now < lastRecover
                || now - lastRecover >= WITCH_RECOVER_COOLDOWN_TICKS;
        if (healthFraction < WITCH_HURT && distance < WITCH_HURT_RANGE && recoverReady) return WitchMove.RECOVER;
        if (distance < WITCH_NEAR) return WitchMove.BACK_OFF;
        if (!seen && unseenTicks > WITCH_BLIND_TICKS && distance < WITCH_BLIND_RANGE) return WitchMove.REPOSITION;
        return WitchMove.VANILLA;
    }

    /** Time box of a witch move. */
    public static int witchMoveTicks(WitchMove move) {
        return move == WitchMove.RECOVER ? WITCH_RECOVER_TICKS : move == WitchMove.VANILLA ? 0 : WITCH_MOVE_TICKS;
    }

    /** How far a witch tries to get away: far for recovering, a few blocks for backing off. */
    public static int witchFleeDistance(WitchMove move) {
        return move == WitchMove.RECOVER ? 12 : 7;
    }
}
