package io.github.codingjona.jonacraft.industry.logic;

import java.util.Locale;

/**
 * Why a processing machine is or is not working, the same for every machine (hand mill, saw bench, screw
 * press). Pure Java. Decided by {@link MillState#status}; the block entity shows it in the action bar, writes
 * it into its block data as {@code Status} and sends its {@link #ordinal()} to the open screen.
 *
 * <p>Order matters only for {@link #byIndex}: new values are appended, never inserted.
 */
public enum MachineStatus {
    /** Work progresses (or will on the next tick: rotation is stored or arriving). */
    RUNNING,
    /** The input slot is empty. */
    NO_INPUT,
    /** The input has no recipe (possible after a datapack change). */
    NO_RECIPE,
    /** Fewer input items than one operation needs. */
    MORE_INPUT,
    /** The recipe needs a vessel (a glass bottle) and the vessel slot is empty or holds something else. */
    NO_VESSEL,
    /** The output or by-product slot cannot take the next batch. */
    OUTPUT_FULL,
    /** Nothing turns the machine: no stored rotation and no shaft power. */
    NO_ROTATION,
    /** Shaft power arrives but less than the machine's minimum. */
    TOO_SLOW,
    /** Switched off in the config file. */
    DISABLED,
    /** Belts only: the belt line is longer than one evaluation may follow, so the whole line stands still. */
    LINE_TOO_LONG,
    /** The gears of the machine's network contradict each other (see {@link GearStage}): nothing turns. */
    GEAR_CONFLICT;

    private static final MachineStatus[] VALUES = values();

    /** Lower-case name, used in language keys ({@code status.jonacraft_industry.<key>}) and block data. */
    public String key() { return name().toLowerCase(Locale.ROOT); }

    /** True when the machine is waiting for rotation rather than for items. */
    public boolean isRotation() { return this == NO_ROTATION || this == TOO_SLOW || this == LINE_TOO_LONG || this == GEAR_CONFLICT; }

    /** The status with this index, or {@link #NO_INPUT} for anything out of range (a stale or forged value). */
    public static MachineStatus byIndex(int index) {
        return index >= 0 && index < VALUES.length ? VALUES[index] : NO_INPUT;
    }
}
