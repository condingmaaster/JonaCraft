package io.github.codingjona.jonacraft.industry.logic;

import java.util.Map;

/**
 * Per-feature on/off switches from the properties file ({@code <feature>.enabled}). Pure Java.
 *
 * <p>A switched-off feature keeps its blocks and items registered, so worlds that contain them still load
 * and nothing is deleted; its crafting recipes are not loaded (load condition
 * {@code jonacraft_industry:feature_enabled}), it is left out of the creative tabs, and placed blocks stay
 * inert: a press does not work and reports {@link MachineStatus#DISABLED}, a gauge shows nothing. A gauge
 * still passes rotation on, so switching it off never cuts a shaft line. A switched-off chute or belt keeps
 * the items it holds and moves nothing; a belt then also passes no rotation and takes no power.
 *
 * <p>A switched-off reduction gear ({@code reduction_gear.enabled}) keeps its block, but acts as a plain shaft
 * piece: rotation passes unchanged, the stage never changes.
 *
 * <p>{@code beltCarry} ({@code belt_carry.enabled}) is not a feature with recipes: off, running belts no
 * longer carry mobs and players standing on them. Likewise {@code turntable} ({@code turntable.enabled}): off,
 * a running hand mill no longer carries what stands on it round, and {@code turntableView}
 * ({@code turntable.rotate_player_view}, off by default): on, it also turns the camera of a player carried.
 */
public record FeatureSwitches(boolean press, boolean gauge, boolean chute, boolean belt, boolean beltCarry,
                              boolean gear, boolean turntable, boolean turntableView) {
    public static final FeatureSwitches DEFAULTS = new FeatureSwitches(true, true, true, true, true, true, true, false);

    /** The six older switches; the turntable is on and leaves a player's view alone. */
    public FeatureSwitches(boolean press, boolean gauge, boolean chute, boolean belt, boolean beltCarry, boolean gear) {
        this(press, gauge, chute, belt, beltCarry, gear, true, false);
    }

    /** The five oldest switches; the reduction gear is on. */
    public FeatureSwitches(boolean press, boolean gauge, boolean chute, boolean belt, boolean beltCarry) {
        this(press, gauge, chute, belt, beltCarry, true);
    }

    /** Feature switches for the screw press and power gauge only; the rest keep their defaults. */
    public FeatureSwitches(boolean press, boolean gauge) { this(press, gauge, true, true, true); }

    /** The four feature switches; belts carry entities (the default). */
    public FeatureSwitches(boolean press, boolean gauge, boolean chute, boolean belt) { this(press, gauge, chute, belt, true); }

    /** Reads {@code <feature>.enabled} for every feature; anything but true/false keeps the default. */
    public static FeatureSwitches from(Map<String, String> values) {
        return new FeatureSwitches(flag(values.get(IndustryIds.FEATURE_PRESS + ".enabled"), DEFAULTS.press),
                flag(values.get(IndustryIds.FEATURE_GAUGE + ".enabled"), DEFAULTS.gauge),
                flag(values.get(IndustryIds.FEATURE_CHUTE + ".enabled"), DEFAULTS.chute),
                flag(values.get(IndustryIds.FEATURE_BELT + ".enabled"), DEFAULTS.belt),
                flag(values.get(IndustryIds.SWITCH_BELT_CARRY + ".enabled"), DEFAULTS.beltCarry),
                flag(values.get(IndustryIds.FEATURE_GEAR + ".enabled"), DEFAULTS.gear),
                flag(values.get(IndustryIds.SWITCH_TURNTABLE + ".enabled"), DEFAULTS.turntable),
                flag(values.get(IndustryIds.KEY_TURNTABLE_VIEW), DEFAULTS.turntableView));
    }

    /** Whether the named feature is on; unknown names are off, so a typo in a recipe never enables anything. */
    public boolean enabled(String feature) {
        if (IndustryIds.FEATURE_PRESS.equals(feature)) return press;
        if (IndustryIds.FEATURE_GAUGE.equals(feature)) return gauge;
        if (IndustryIds.FEATURE_CHUTE.equals(feature)) return chute;
        if (IndustryIds.FEATURE_BELT.equals(feature)) return belt;
        if (IndustryIds.FEATURE_GEAR.equals(feature)) return gear;
        return false;
    }

    private static boolean flag(String text, boolean fallback) {
        if (text == null) return fallback;
        String trimmed = text.trim();
        if (trimmed.equalsIgnoreCase("true")) return true;
        if (trimmed.equalsIgnoreCase("false")) return false;
        return fallback;
    }
}
