package io.github.codingjona.jonacraft.industry.logic;

/**
 * The numbers behind a machine's status text, gathered in one place so the block entity (right-click line),
 * the menu sync (screen) and the self-test all use the same values. Pure Java.
 *
 * <p>{@code got} is the power this machine receives, {@code needs} its minimum, {@code supply}, {@code machines}
 * and {@code belts} what the lease says about the line it hangs on (total power, machines and belts sharing
 * it). {@code have} and {@code needInput} are the input items held and the items one operation needs while
 * the input is short (0 otherwise), {@code beltCost} what the line's belts take from the supply (one unit per
 * started {@link RotationNetwork#beltsPerPower()} belts). All values are non-negative except {@code gear}.
 *
 * <p>Behind a reduction gear ({@code gear} not 0, a stage within {@link GearStage#MAX_STAGE}) {@code got} is
 * the machine's <em>force</em> ({@link GearStage#force} of its {@code power}), the number its minimum is
 * checked against; {@code power} is the real power arriving. Without a gear the two are the same.
 */
public record StatusFacts(int got, int needs, int supply, int machines, int belts, int have, int needInput,
                          int beltCost, int gear, int power) {
    public static final StatusFacts NONE = new StatusFacts(0, 0, 0, 0, 0, 0, 0, 0);

    /** Facts of a machine without a gear before it: its force is its power. */
    public StatusFacts(int got, int needs, int supply, int machines, int belts, int have, int needInput, int beltCost) {
        this(got, needs, supply, machines, belts, have, needInput, beltCost, 0, got);
    }

    /** Facts of a line whose belt cost follows from the belt count by the current rule. */
    public StatusFacts(int got, int needs, int supply, int machines, int belts, int have, int needInput) {
        this(got, needs, supply, machines, belts, have, needInput, RotationNetwork.lineCost(Math.max(0, belts)));
    }

    public StatusFacts {
        got = Math.max(0, got);
        needs = Math.max(0, needs);
        supply = Math.max(0, supply);
        machines = Math.max(0, machines);
        belts = Math.max(0, belts);
        have = Math.max(0, have);
        needInput = Math.max(0, needInput);
        beltCost = Math.max(0, beltCost);
        gear = GearStage.clamp(gear);
        power = Math.max(0, power);
    }

    /** The facts of one machine from its leases and its state, as of game tick {@code now}. */
    public static StatusFacts of(RotationIntake intake, long now, MillState state, MillRecipes recipes, int minPower) {
        return new StatusFacts(intake.lastForce(), minPower, intake.supply(now), intake.info(now), intake.belts(now),
                state.inputCount(), state.inputNeeded(recipes), intake.beltCost(now), intake.lastStage(), intake.lastRate());
    }

    /** Language key suffix for a count: {@code one} for exactly 1, {@code other} for anything else. */
    public static String plural(int count) { return count == 1 ? "one" : "other"; }

    /** Language key suffix for the belts of the line: {@code none}, {@code one} or {@code other}. */
    public static String beltsKey(int belts) { return belts <= 0 ? "none" : plural(belts); }

    /** Whether the line numbers are known (a lease arrived); a press that never got power has none to show. */
    public boolean lineKnown() { return supply > 0 || machines > 0 || belts > 0; }
}
