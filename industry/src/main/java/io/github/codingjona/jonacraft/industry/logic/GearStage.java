package io.github.codingjona.jonacraft.industry.logic;

/**
 * What a reduction gear does to the numbers a machine sees. Pure integer arithmetic, no Minecraft types.
 *
 * <p>The network keeps one quantity, power per tick, and a gear passes it on unchanged: nothing is created or
 * lost. What changes is the <em>gear stage</em> {@code k} of a cell, counted from the source (stage 0) and
 * bounded by {@link #MAX_STAGE}: rotation that enters a gear at its small wheel and leaves at its big one
 * (slow, strong) adds one, the other way round subtracts one. A machine at stage {@code k} sees
 * <em>force</em> = power * 2^k and checks its minimum against that ({@link #force}); its work rate stays
 * what the real power gives, but behind a reduction ({@code k > 0}) its speed cap drops from
 * {@link MillState#MAX_SPEED} to {@code MAX_SPEED >> k} ({@link #speedCap}), so a reduction makes a weak
 * source start a press without making it faster.
 */
public final class GearStage {
    /** Largest stage in either direction; a gear that would pass it carries no rotation ({@code Gear limit}). */
    public static final int MAX_STAGE = 2;

    /** A stage clamped into {@code -MAX_STAGE..MAX_STAGE}. */
    public static int clamp(int stage) { return Math.max(-MAX_STAGE, Math.min(MAX_STAGE, stage)); }

    /**
     * The force of a power at a stage: doubled per reduction, halved (rounded down) per gear the other way.
     * A power above zero is never less than 1 here, so a machine that takes any power keeps running.
     */
    public static int force(int power, int stage) {
        if (power <= 0) return 0;
        int k = clamp(stage);
        return k >= 0 ? power << k : Math.max(1, power >> -k);
    }

    /** Most work steps per tick a machine at this stage may take: {@code MAX_SPEED >> k} behind a reduction. */
    public static int speedCap(int stage) {
        int k = clamp(stage);
        return k > 0 ? MillState.MAX_SPEED >> k : MillState.MAX_SPEED;
    }

    /** Work steps per tick for a delivered power at a stage: what the power gives, within {@link #speedCap}. */
    public static int speedFor(int power, int stage) {
        return Math.min(MillState.speedFor(power), speedCap(stage));
    }

    /** Factor on the shaft's visible turning speed at a stage: 1/2 per reduction, 2 per gear the other way. */
    public static float spinScale(int stage) {
        return switch (clamp(stage)) {
            case -2 -> 4.0f;
            case -1 -> 2.0f;
            case 1 -> 0.5f;
            case 2 -> 0.25f;
            default -> 1.0f;
        };
    }

    private GearStage() {}
}
