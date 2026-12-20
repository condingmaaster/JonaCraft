package io.github.codingjona.jonacraft.survival.logic;

import java.util.Locale;

/**
 * Difficulty presets of the survival package. A preset only picks defaults; every value written explicitly in the
 * config wins (same rule as the performance profile, docs/design/PERFORMANCE.md section 4).
 */
public enum Preset {
    //            drain%  damage  murkyTicks  rate/100s  floor%  awakeTicksPerPoint
    GENTLE("gentle", 50, false, 100, 8, 70, 900),
    STANDARD("standard", 100, true, 200, 10, 40, 600),
    HARSH("harsh", 150, true, 400, 15, 40, 450);

    public final String id;
    /** Thirst drain in percent of the base rate. */
    public final int drainPercent;
    /** Whether thirst 0, Freezing and Overheating hurt (always only down to the vanilla starvation floors). */
    public final boolean damage;
    /** Duration of the vanilla Hunger effect after drinking murky water. */
    public final int murkyHungerTicks;
    /** Body temperature change in hundredths of a degree per second (doubled while wet). */
    public final int rateHundredths;
    /** Lowest food value a repeated meal can give, in percent. */
    public final int varietyFloorPercent;
    /** Ticks awake per tiredness point. */
    public final int awakeTicksPerPoint;

    Preset(String id, int drainPercent, boolean damage, int murkyHungerTicks, int rateHundredths,
           int varietyFloorPercent, int awakeTicksPerPoint) {
        this.id = id;
        this.drainPercent = drainPercent;
        this.damage = damage;
        this.murkyHungerTicks = murkyHungerTicks;
        this.rateHundredths = rateHundredths;
        this.varietyFloorPercent = varietyFloorPercent;
        this.awakeTicksPerPoint = awakeTicksPerPoint;
    }

    /** Parses a preset name; {@code null} for anything unknown. */
    public static Preset byId(String value) {
        if (value == null) {
            return null;
        }
        String v = value.trim().toLowerCase(Locale.ROOT);
        for (Preset p : values()) {
            if (p.id.equals(v)) {
                return p;
            }
        }
        return switch (v) {
            case "easy" -> GENTLE;
            case "normal", "default" -> STANDARD;
            case "hard" -> HARSH;
            default -> null;
        };
    }
}
