package io.github.codingjona.jonacraft.building.logic;

import java.util.List;
import java.util.Properties;

/** Immutable settings of {@code config/jonacraft_building.properties}. Parsing never throws; bad values fall back. */
public record BuildingConfig(boolean enabled, boolean seating, boolean lantern, boolean torch, boolean candle,
        boolean flowerPot, boolean head, boolean other, double minTopCoverage) {
    public static final BuildingConfig DEFAULTS = new BuildingConfig(true, true, true, true, true, true, true, true, 0.5);
    public static final List<String> KINDS = List.of("lantern", "torch", "candle", "flower_pot", "head", "other");

    public static BuildingConfig parse(Properties p) {
        BuildingConfig d = DEFAULTS;
        return new BuildingConfig(
                bool(p, "low_support.enabled", d.enabled),
                bool(p, "low_support.seating", d.seating),
                bool(p, "low_support.lantern", d.lantern),
                bool(p, "low_support.torch", d.torch),
                bool(p, "low_support.candle", d.candle),
                bool(p, "low_support.flower_pot", d.flowerPot),
                bool(p, "low_support.head", d.head),
                bool(p, "low_support.other", d.other),
                clampedDouble(p, "low_support.min_top_coverage", d.minTopCoverage, 0.1, 1.0));
    }

    /** Per-kind switch; unknown kinds use {@code other}. */
    public boolean allows(String kind) {
        if (!enabled) {
            return false;
        }
        return switch (kind) {
            case "lantern" -> lantern;
            case "torch" -> torch;
            case "candle" -> candle;
            case "flower_pot" -> flowerPot;
            case "head" -> head;
            default -> other;
        };
    }

    public String toFileText() {
        return "# JonaCraft Building - objects on low and partial blocks\n"
                + "# Master switch. false = vanilla placement and rendering everywhere.\n"
                + "low_support.enabled=" + enabled + "\n"
                + "# Shift objects down onto a surface below the block boundary (slab top, table top, carpet).\n"
                + "low_support.seating=" + seating + "\n"
                + "# Per kind (tag jonacraft_building:low_support_objects decides which blocks take part).\n"
                + "low_support.lantern=" + lantern + "\n"
                + "low_support.torch=" + torch + "\n"
                + "low_support.candle=" + candle + "\n"
                + "low_support.flower_pot=" + flowerPot + "\n"
                + "# Floor heads/skulls (wall heads stay vanilla). Vanilla already lets them stand anywhere; this only seats them.\n"
                + "low_support.head=" + head + "\n"
                + "low_support.other=" + other + "\n"
                + "# Fraction (0.1..1) of the object's footprint that must touch the top surface.\n"
                + "low_support.min_top_coverage=" + minTopCoverage + "\n";
    }

    private static boolean bool(Properties p, String key, boolean fallback) {
        String v = p.getProperty(key);
        if (v == null) {
            return fallback;
        }
        v = v.trim();
        if (v.equalsIgnoreCase("true")) {
            return true;
        }
        if (v.equalsIgnoreCase("false")) {
            return false;
        }
        return fallback;
    }

    private static double clampedDouble(Properties p, String key, double fallback, double min, double max) {
        String v = p.getProperty(key);
        if (v == null) {
            return fallback;
        }
        try {
            double d = Double.parseDouble(v.trim());
            if (Double.isNaN(d)) {
                return fallback;
            }
            return Math.max(min, Math.min(max, d));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
