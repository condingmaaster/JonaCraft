package io.github.codingjona.jonacraft.wildlife;

import java.util.function.BooleanSupplier;

/**
 * Pure rules for how monsters answer a player's defence and the player's new combat moves: a raised shield, a mob at
 * low health, the beat after a knockdown or stun, and the moment an ally is thrown. Like {@link TacticsLogic} it only
 * decides WHERE and WHEN a monster moves; damage, health, attack interval, arrows and fuses are never touched.
 *
 * <p>Fairness is one shared rule, the {@link Budget}: whatever a mob does instead of attacking (holding in front of a
 * shield, side-stepping, disengaging) is added up, and once it has avoided for {@link #AVOID_CAP_TICKS} it commits to
 * the attack for {@link #COMMIT_TICKS} before it may avoid again. So no tactic makes a mob unhittable or lets it kite
 * for ever; the cap is deliberately independent of the player's stamina (the combat module is only read, not
 * changed), because a stalemate that lasts 5 s costs the player nothing and ends by itself.
 */
public final class GuardLogic {
    private GuardLogic() {}

    // ---- Fairness budget -----------------------------------------------------------------------------------

    /** Ticks of avoiding (holding, side-stepping, disengaging) after which a mob must commit to attacking. */
    public static final int AVOID_CAP_TICKS = 100;
    /** Ticks a committed mob attacks without avoiding anything. */
    public static final int COMMIT_TICKS = 80;
    /** A mob that has not avoided for this long starts again with an empty budget. */
    public static final int AVOID_FORGET_TICKS = 200;
    /** Longest gap one {@link Budget#tick} may charge: the FAR tier decides every 40 ticks. */
    public static final int MAX_CHARGE_STEP = 40;

    /** Per-mob avoid budget. Server thread only. */
    public static final class Budget {
        private long avoided;
        private long lastTick = Long.MIN_VALUE;
        private long commitUntil = Long.MIN_VALUE;
        private long commits;

        /** Records one decision: {@code avoiding} charges the ticks since the previous call. */
        public void tick(long now, boolean avoiding) {
            long gap = lastTick == Long.MIN_VALUE ? 0 : Math.max(0, now - lastTick);
            lastTick = now;
            if (!avoiding) {
                if (gap > AVOID_FORGET_TICKS) avoided = 0;
                return;
            }
            // A long silence before this call means the avoiding is new: charge nothing for the silence itself.
            avoided += gap > AVOID_FORGET_TICKS ? 0 : Math.min(gap, MAX_CHARGE_STEP);
            if (avoided >= AVOID_CAP_TICKS) commit(now);
        }

        /** Forces the commit window now (also used when a disengaging mob is cornered). */
        public void commit(long now) {
            commitUntil = now + COMMIT_TICKS;
            avoided = 0;
            commits++;
        }

        public boolean mayAvoid(long now) {
            return commitUntil == Long.MIN_VALUE || now >= commitUntil;
        }

        public boolean committing(long now) { return !mayAvoid(now); }
        public long avoided() { return avoided; }
        public long commits() { return commits; }
        public long commitLeft(long now) { return commitUntil == Long.MIN_VALUE ? 0 : Math.max(0, commitUntil - now); }
    }

    // ---- Raised shield, melee mobs -------------------------------------------------------------------------

    public enum ShieldStep {
        /** Nothing special: vanilla melee (or the normal approach) goes on. */
        NONE,
        /** Go round to the side of the shield (the pre-existing zombie rule). */
        SIDESTEP,
        /** Stand and watch within a few blocks; strike as soon as the shield drops or turns away. */
        HOLD,
        /** The mob has avoided long enough: it presses the attack for a while. */
        COMMIT
    }

    /** The melee mob reacts to a shield only this close; further away it simply keeps approaching. */
    public static final double SHIELD_ENGAGE = 6.0;
    /** A mob holds (instead of walking in) once it is this close to the shield. */
    public static final double SHIELD_HOLD_DISTANCE = 3.4;

    /** Whether a blow from this bearing (relative to the target's facing) would land on a raised shield. */
    public static boolean shieldCovers(boolean blocking, double bearing) {
        return blocking && Math.abs(TacticsLogic.wrap(bearing)) <= TacticsLogic.SHIELD_FRONT;
    }

    /** Per-mob state of the shield reaction of melee mobs (zombie, vindicator). */
    public static final class Shield {
        private ShieldStep step = ShieldStep.NONE;
        private long sideUntil;
        private long lastSide = Long.MIN_VALUE;
        private long holds;
        private long sideSteps;
        private long commits;

        public ShieldStep step() { return step; }
        public long holds() { return holds; }
        public long sideSteps() { return sideSteps; }
        public long commits() { return commits; }

        /**
         * One decision. {@code sideWay} is asked only when a side-step is allowed (cooldown over) and says whether a
         * way round exists (it may start the walk, as the zombie's does).
         */
        public ShieldStep update(long now, Budget budget, boolean blocking, double bearing, double distance,
                                 boolean reckless, BooleanSupplier sideWay) {
            boolean frontal = !reckless && shieldCovers(blocking, bearing) && distance <= SHIELD_ENGAGE;
            if (!frontal) {
                budget.tick(now, false);
                return step = ShieldStep.NONE;
            }
            if (!budget.mayAvoid(now)) {
                budget.tick(now, false);
                if (step != ShieldStep.COMMIT) commits++;
                return step = ShieldStep.COMMIT;
            }
            if (step == ShieldStep.SIDESTEP && now < sideUntil) {
                budget.tick(now, true);
                return step;
            }
            if (lastSide == Long.MIN_VALUE || now - lastSide >= TacticsLogic.SHIELD_COOLDOWN_TICKS) {
                // The cooldown counts from the attempt, found or not: a failed pathfind is not repeated every decision.
                lastSide = now;
                if (sideWay.getAsBoolean()) {
                    sideUntil = now + TacticsLogic.SHIELD_STEP_TICKS;
                    sideSteps++;
                    budget.tick(now, true);
                    return step = ShieldStep.SIDESTEP;
                }
            }
            if (distance <= SHIELD_HOLD_DISTANCE) {
                budget.tick(now, true);
                if (step != ShieldStep.HOLD) holds++;
                return step = ShieldStep.HOLD;
            }
            budget.tick(now, false);
            return step = ShieldStep.NONE;
        }
    }

    // ---- Raised shield, archers ----------------------------------------------------------------------------

    public enum ArcherStep {
        /** Shoot as before. */
        SHOOT,
        /** Keep the bow down for a moment instead of shooting into the shield. */
        HOLD_FIRE,
        /** Reposition for an angle the shield does not cover. */
        ANGLE
    }

    /** How long an archer keeps its bow down against a raised shield. */
    public static final int ARCHER_HOLD_TICKS = 30;
    /** Closer than this the normal distance band (retreat) decides; the shield rule does not apply. */
    public static final double ARCHER_MIN_DISTANCE = 4.5;
    public static final double ARCHER_MAX_DISTANCE = 24.0;
    /** A new firing spot must be at least this many degrees further round the shield to be worth walking to. */
    public static final double ARCHER_MIN_GAIN = 10.0;

    /** Per-archer state of the shield reaction: hold the bow down, then try one new angle, then shoot. */
    public static final class Archer {
        private ArcherStep step = ArcherStep.SHOOT;
        private long raisedAt = Long.MIN_VALUE;
        private boolean angled;
        private long holds;
        private long angles;
        private long lastSeen = Long.MIN_VALUE;

        public ArcherStep step() { return step; }
        public long holds() { return holds; }
        public long angles() { return angles; }

        /** Marks that the angle move was done for this raising, so the next decision is HOLD_FIRE or SHOOT. */
        public void angleDone() { angled = true; angles++; }

        public ArcherStep update(long now, Budget budget, boolean blocking, double bearing, double distance) {
            boolean covered = shieldCovers(blocking, bearing) && distance >= ARCHER_MIN_DISTANCE
                    && distance <= ARCHER_MAX_DISTANCE;
            if (!covered) {
                // A shield that stays down for a while is a new raising next time.
                if (lastSeen != Long.MIN_VALUE && now - lastSeen > 10) {
                    raisedAt = Long.MIN_VALUE;
                    angled = false;
                }
                budget.tick(now, false);
                return step = ArcherStep.SHOOT;
            }
            lastSeen = now;
            if (!budget.mayAvoid(now)) {
                budget.tick(now, false);
                return step = ArcherStep.SHOOT;
            }
            if (raisedAt == Long.MIN_VALUE) raisedAt = now;
            long held = now - raisedAt;
            if (held < ARCHER_HOLD_TICKS) {
                budget.tick(now, true);
                if (step != ArcherStep.HOLD_FIRE) holds++;
                return step = ArcherStep.HOLD_FIRE;
            }
            if (!angled) {
                budget.tick(now, true);
                return step = ArcherStep.ANGLE;
            }
            budget.tick(now, false);
            return step = ArcherStep.SHOOT;
        }
    }

    /** Whether a firing spot at bearing {@code candidate} is a real gain over the current {@code bearing}. */
    public static boolean angleGain(double bearing, double candidate) {
        return Math.abs(TacticsLogic.wrap(candidate)) >= Math.abs(TacticsLogic.wrap(bearing)) + ARCHER_MIN_GAIN;
    }

    // ---- Low health ----------------------------------------------------------------------------------------

    public enum Role { SKELETON, VINDICATOR, PILLAGER }

    /**
     * Health fraction below which the role disengages. The undead zombie never does (it is reckless below 30 %),
     * nor does the creeper; the spider is not asked to (its pounce is its only answer and it is fast).
     */
    public static double lowHealthBelow(Role role) {
        return switch (role) {
            case SKELETON -> 0.30;
            case VINDICATOR -> 0.35;
            case PILLAGER -> 0.40;
        };
    }

    /** Hysteresis: a mob that disengaged only counts as recovered once it is this far above its threshold. */
    public static final double RECOVERED_MARGIN = 0.15;

    public static boolean lowHealth(Role role, double health, double maxHealth, boolean wasLow) {
        if (!(maxHealth > 0) || health != health) return false;
        double fraction = health / maxHealth;
        double limit = lowHealthBelow(role) + (wasLow ? RECOVERED_MARGIN : 0.0);
        return fraction < limit;
    }

    /** A lone vindicator disengages; with another raider within this range it fights on with the group. */
    public static final double ALONE_RANGE = 10.0;
    /** Allies up to this far away are walked towards; further, or none, means walking away instead. */
    public static final double ALLY_SEEK_RANGE = 24.0;
    /** Blocks a vindicator tries to put between itself and the target. */
    public static final double VINDICATOR_DISTANCE = 9.0;
    /** A skeleton retreats while the target is nearer than this (instead of the normal 4.5) when it is hurt badly. */
    public static final double SKELETON_HURT_NEAR = 10.0;
    /** An ally this close counts as "regrouped": the mob returns. */
    public static final double REGROUPED_RANGE = 5.0;
    public static final int DISENGAGE_MAX_TICKS = 120;
    /** A disengaging mob this close to the target for this long is cornered and commits. */
    public static final double CORNERED_DISTANCE = 2.5;
    public static final int CORNERED_TICKS = 30;
    /** After coming back, a mob does not disengage again for this long. */
    public static final int DISENGAGE_COOLDOWN_TICKS = 300;

    public enum DisengageEnd { NONE, REGROUPED, RECOVERED, TIMEOUT, CORNERED, CAPPED }

    /** Whether a mob that is not disengaging now starts to. */
    public static boolean startDisengage(Role role, double health, double maxHealth, boolean alone, long now,
                                         long cooldownUntil, Budget budget) {
        if (now < cooldownUntil || !budget.mayAvoid(now)) return false;
        if (role == Role.VINDICATOR && !alone) return false;
        return lowHealth(role, health, maxHealth, false);
    }

    /**
     * Whether a disengaging mob has to stop and come back, and why. {@code corneredTicks}: how long the target has
     * been within {@link #CORNERED_DISTANCE}.
     */
    public static DisengageEnd endDisengage(Role role, double health, double maxHealth, long startedAt, long now,
                                            boolean allyNear, int corneredTicks, Budget budget) {
        if (!budget.mayAvoid(now)) return DisengageEnd.CAPPED;
        if (corneredTicks >= CORNERED_TICKS) return DisengageEnd.CORNERED;
        if (allyNear) return DisengageEnd.REGROUPED;
        if (!lowHealth(role, health, maxHealth, true)) return DisengageEnd.RECOVERED;
        if (now - startedAt >= DISENGAGE_MAX_TICKS) return DisengageEnd.TIMEOUT;
        return DisengageEnd.NONE;
    }

    // ---- Reactions of the player's moves: recover beat and hesitation --------------------------------------

    /** A combat reaction at least this long (stun, knockdown, a hold) is followed by a recover beat. */
    public static final int RECOVER_MIN_PAUSE_TICKS = 15;
    /** Length of the recover beat: the mob gets up, steps back and round, and does not attack. */
    public static final int RECOVER_TICKS = 25;
    /** A pack member this close to an ally that just went down hesitates. */
    public static final double HESITATE_RANGE = 6.0;
    public static final int HESITATE_TICKS = 12;

    /** Whether a combat reaction that has lasted {@code ticks} (stun, knockdown, hold) is big: recover beat, pack mates hesitate. */
    public static boolean bigReaction(int ticks) {
        return ticks >= RECOVER_MIN_PAUSE_TICKS;
    }

    /** Whether a mob at squared horizontal distance {@code distSq} from the fallen ally, {@code age} ticks later, hesitates. */
    public static boolean hesitates(double distSq, long age) {
        return age >= 0 && age < HESITATE_TICKS && distSq <= HESITATE_RANGE * HESITATE_RANGE;
    }
}
