package io.github.codingjona.jonacraft.industry.logic;

/**
 * What the power gauge shows. Pure arithmetic, no Minecraft types.
 *
 * <p>The gauge sits in a shaft line and receives the same leases as a shaft ({@link RotationIntake}), so it
 * reads the network state the sources cached for it once a second; it never walks the grid itself. One
 * quantity exists in the network: power units per tick. The gauge shows it together with what it means for
 * a machine (rotation units per tick, {@link RotationIntake#POWER_PER_ROTATION} power each) and for the
 * shaft (turns per minute, from {@link SpinMotion#speedFor}).
 *
 * <p>Dial: the needle sweeps {@link #SWEEP} degrees, from {@link #MIN_ANGLE} at no power to
 * {@link #MAX_ANGLE} at {@link #FULL_SCALE} and above, linear in between. The dial texture marks every
 * 4 units and has a red zone up to 8 (the screw press runs from 6, at normal speed from 8).
 */
public final class PowerGauge {
    /** Power at which the needle reaches the end of the scale: two strong water wheels with room to spare. */
    public static final int FULL_SCALE = 32;
    /** Needle angle at no power, in degrees; positive turns clockwise as seen from the front. */
    public static final float MIN_ANGLE = -60.0f;
    public static final float MAX_ANGLE = 60.0f;
    public static final float SWEEP = MAX_ANGLE - MIN_ANGLE;
    /** Fraction of the remaining needle travel covered per tick, and the smallest step in degrees. */
    public static final float EASE = 0.25f;
    public static final float MIN_STEP = 0.5f;
    /** Upper bound of ticks integrated by one {@link Needle#advance}; more than a full sweep needs. */
    public static final int MAX_CATCH_UP = 100;

    /** Needle angle for a power value; clamped to the scale, so nonsense never sends it round the dial. */
    public static float needleAngle(int power) {
        int clamped = Math.max(0, Math.min(FULL_SCALE, power));
        return MIN_ANGLE + SWEEP * clamped / FULL_SCALE;
    }

    /** Turns per minute of a shaft carrying this power (0 at rest), rounded to a whole number. */
    public static int rpm(int power) { return rpm(power, 0); }

    /** Turns per minute of a shaft at a gear stage: half as many behind a reduction (see {@link GearStage#spinScale}). */
    public static int rpm(int power, int stage) {
        // degrees per tick * 20 ticks per second * 60 seconds / 360 degrees per turn
        return Math.round(SpinMotion.speedFor(power, stage) * 20.0f * 60.0f / 360.0f);
    }

    /** Whole rotation units per tick a single machine would gain from this power. */
    public static int rotationUnits(int power) {
        return Math.max(0, power) / RotationIntake.POWER_PER_ROTATION;
    }

    /**
     * One reading: the numbers the gauge prints. All values are within their bounds. {@code power} is what the
     * line carries, {@code gear} the gear stage of the gauge's own cell (see {@link GearStage}); the needle
     * shows the <em>force</em> {@link GearStage#force} of the two, which is what a machine's minimum is checked
     * against. {@code unmetNeed} and {@code unmetGets} are forces, {@code unmetGear} the stage of that machine.
     * {@code jam}: the gears of the line contradict each other; {@code limit}: a gear on it is past the limit.
     */
    public record Reading(int power, int sources, int machines, int belts, int unmetNeed, int unmetGets,
                          int gear, int unmetGear, boolean jam, boolean limit) {
        public Reading {
            power = Math.max(0, Math.min(RotationNetwork.MAX_POWER, power));
            sources = Math.max(0, Math.min(RotationIntake.SLOTS, sources));
            machines = Math.max(0, Math.min(RotationNetwork.MAX_NODES, machines));
            belts = Math.max(0, Math.min(RotationNetwork.MAX_BELTS, belts));
            unmetNeed = Math.max(0, Math.min(RotationNetwork.MAX_POWER * 4, unmetNeed));
            unmetGets = Math.max(0, Math.min(RotationNetwork.MAX_POWER * 4, unmetGets));
            gear = GearStage.clamp(gear);
            unmetGear = GearStage.clamp(unmetGear);
        }

        /** A reading without gears. */
        public Reading(int power, int sources, int machines, int belts, int unmetNeed, int unmetGets) {
            this(power, sources, machines, belts, unmetNeed, unmetGets, 0, 0, false, false);
        }

        /** A reading of a line where every machine has what it needs. */
        public Reading(int power, int sources, int machines, int belts) { this(power, sources, machines, belts, 0, 0); }

        /** A reading of a line without belts. */
        public Reading(int power, int sources, int machines) { this(power, sources, machines, 0); }

        public static Reading of(RotationIntake intake, long now) {
            // The rate first: it also settles the stage the leases agree on.
            int power = intake.rate(now);
            int[] unmet = intake.unmet(now);
            return new Reading(power, intake.sources(now), intake.info(now), intake.belts(now),
                    unmet[0], unmet[1], intake.lastStage(), unmet[2], intake.jammed(now), intake.gearLimit(now));
        }

        /** True when at least one machine on the line gets less than its minimum. */
        public boolean unmet() { return unmetNeed > 0; }

        /** The force at the gauge: the power doubled per reduction before it, halved per gear the other way. */
        public int force() { return GearStage.force(power, gear); }

        public int rpm() { return PowerGauge.rpm(power, gear); }
        public int rotationUnits() { return PowerGauge.rotationUnits(power); }
        /** The needle shows the force, so the dial's red zone (what a press needs) reads the same behind a gear. */
        public float needleAngle() { return PowerGauge.needleAngle(force()); }

        /** Run level of the belts ({@link RotationNetwork#beltPower}): 0 when the line cannot pay its cost. */
        public int beltShare() { return RotationNetwork.beltPower(power, belts, machines); }

        /** What the belt line takes from the power in total ({@link RotationNetwork#lineCharge}). */
        public int beltCharge() { return RotationNetwork.lineCharge(power, belts, machines); }

        /**
         * Power each machine on the line gets after the belt line took its cost, rounded down (0 without machines).
         * Exact for one source; with several sources whose lines reach different machines it is an estimate,
         * which the text says.
         */
        public int share() { return machines == 0 ? 0 : (power - beltCharge()) / machines; }
    }

    /**
     * Client-side needle motion: eases towards the angle of the last synced power, integrated from the
     * game time like {@link SpinMotion}, so an update never makes it jump. The angle stays within
     * [{@link #MIN_ANGLE}, {@link #MAX_ANGLE}]; a needle at its target is bit-identical under further steps.
     */
    public static final class Needle {
        private static final long UNSET = Long.MIN_VALUE;
        private float target = MIN_ANGLE;
        private float angle = MIN_ANGLE;
        private float delta;
        private long tick = UNSET;

        public void setPower(int power) { target = needleAngle(power); }

        public float target() { return target; }
        public float angle() { return angle; }

        /** One game tick: closes {@link #EASE} of the gap, at least {@link #MIN_STEP} degrees, never overshoots. */
        public void step() {
            float missing = target - angle;
            if (missing == 0.0f) {
                delta = 0.0f;
                return;
            }
            float change = Math.max(Math.abs(missing) * EASE, MIN_STEP);
            float before = angle;
            angle = change >= Math.abs(missing) ? target : angle + (missing > 0 ? change : -change);
            delta = angle - before;
        }

        /** Integrates whole ticks up to {@code gameTick}; the first call only records the time. */
        public void advance(long gameTick) {
            if (tick == UNSET) {
                tick = gameTick;
                return;
            }
            long steps = gameTick - tick;
            tick = gameTick;
            if (steps <= 0) return;
            if (steps > MAX_CATCH_UP) steps = MAX_CATCH_UP;
            for (long i = 0; i < steps && angle != target; i++) step();
            if (angle == target) delta = 0.0f;
        }

        /** Angle {@code partialTick} (0..1) of the way through the last step. */
        public float angle(float partialTick) {
            if (delta == 0.0f) return angle;
            float partial = partialTick >= 0.0f && partialTick <= 1.0f ? partialTick : 1.0f; // also catches NaN
            return angle - delta * (1.0f - partial);
        }
    }

    private PowerGauge() {}
}
