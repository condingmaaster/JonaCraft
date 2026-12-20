package io.github.codingjona.jonacraft.core.settings;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * One setting of one module. Pure Java (no Minecraft types). A module publishes descriptors as plain maps of JDK
 * types, see {@link SettingsShare}, so modules without a dependency on Core can publish too.
 *
 * <p>Where the value lives: a <em>file-backed</em> setting names {@code file} (relative to the config directory) and
 * {@code key}; it is changed with {@link PropertiesEditor}, which edits only that line. A <em>live</em> setting has
 * a {@code setter} that applies the value at once; its optional {@code persist} callback is run once when the
 * screen closes (the module saves its own file). A setting may also have a {@code getter} for the current value.
 *
 * @param min       lowest value of an INT or DECIMAL setting
 * @param max       highest value
 * @param allowAuto INT only: the text {@code auto} is a valid value (the profile or a default decides)
 */
public record SettingDescriptor(String id, String module, String labelKey, SettingType type, String defaultValue,
                                double min, double max, List<String> choices, boolean allowAuto,
                                boolean needsRestart, String file, String key,
                                Supplier<String> getter, Function<String, String> setter, Runnable persist) {
    public static final String AUTO = "auto";

    public SettingDescriptor {
        if (isBlank(id) || isBlank(module) || isBlank(labelKey)) throw new IllegalArgumentException("id, module and label are required");
        if (type == null) throw new IllegalArgumentException("type is required");
        choices = choices == null ? List.of() : List.copyOf(choices);
        if (type == SettingType.CHOICE && choices.isEmpty()) throw new IllegalArgumentException("choices are required");
        if ((type == SettingType.INT || type == SettingType.DECIMAL) && !(min <= max)) throw new IllegalArgumentException("bad range");
        if (setter == null && (isBlank(file) || isBlank(key))) {
            throw new IllegalArgumentException("a setting needs a setter or a file and a key");
        }
        if (file != null && (file.contains("..") || file.startsWith("/") || file.startsWith("\\") || file.contains(":"))) {
            throw new IllegalArgumentException("config file must be a relative path inside the config directory");
        }
        if (key != null && !key.isBlank() && !key.matches("[A-Za-z0-9_.\\-]+")) throw new IllegalArgumentException("bad key " + key);
        allowAuto = allowAuto && type == SettingType.INT;
        try {
            defaultValue = normalize(type, defaultValue, min, max, choices, allowAuto);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("bad default for " + id + ": " + e.getMessage(), e);
        }
    }

    /** True when the value is applied at once through the setter. */
    public boolean live() { return setter != null; }

    /** Canonical form of {@code raw}; INT and DECIMAL are clamped into the range; throws on nonsense. */
    public String normalize(String raw) {
        return normalize(type, raw, min, max, choices, allowAuto);
    }

    /** {@link #normalize} or, for a missing or unusable stored value, the default. */
    public String valueOrDefault(String raw) {
        if (raw == null) return defaultValue;
        try {
            return normalize(raw);
        } catch (IllegalArgumentException e) {
            return defaultValue;
        }
    }

    static String normalize(SettingType type, String raw, double min, double max, List<String> choices, boolean allowAuto) {
        if (raw == null) throw new IllegalArgumentException("no value");
        String t = raw.trim();
        switch (type) {
            case BOOLEAN -> {
                return switch (t.toLowerCase(Locale.ROOT)) {
                    case "true", "on", "yes", "1" -> "true";
                    case "false", "off", "no", "0" -> "false";
                    default -> throw new IllegalArgumentException("not a boolean: " + t);
                };
            }
            case INT -> {
                if (allowAuto && t.equalsIgnoreCase(AUTO)) return AUTO;
                try {
                    long v = Long.parseLong(t);
                    return Long.toString(Math.max((long) Math.ceil(min), Math.min((long) Math.floor(max), v)));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("not a whole number: " + t);
                }
            }
            case DECIMAL -> {
                try {
                    double v = Double.parseDouble(t.replace(',', '.'));
                    if (!Double.isFinite(v)) throw new IllegalArgumentException("not finite");
                    v = Math.max(min, Math.min(max, v));
                    return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("not a number: " + t);
                }
            }
            default -> {
                for (String c : choices) if (c.equalsIgnoreCase(t)) return c;
                throw new IllegalArgumentException("not one of " + choices + ": " + t);
            }
        }
    }

    /**
     * Reads a descriptor from a published map. Keys: id, module, label, type, default, min, max, choices (List of
     * String), auto, restart, file, key, get (Supplier), set (Function String to String, returns an error text or
     * null), persist (Runnable). Throws {@link IllegalArgumentException} for anything unusable.
     */
    @SuppressWarnings("unchecked")
    public static SettingDescriptor fromMap(Map<?, ?> m) {
        try {
            SettingType type = SettingType.parse(str(m, "type"));
            List<String> choices = List.of();
            if (m.get("choices") instanceof List<?> list) {
                java.util.ArrayList<String> out = new java.util.ArrayList<>();
                for (Object o : list) out.add(String.valueOf(o));
                choices = out;
            }
            Object get = m.get("get"), set = m.get("set"), persist = m.get("persist");
            return new SettingDescriptor(str(m, "id"), str(m, "module"), str(m, "label"), type, str(m, "default"),
                    num(m.get("min"), 0), num(m.get("max"), type == SettingType.DECIMAL ? 1 : Integer.MAX_VALUE),
                    choices, Boolean.TRUE.equals(m.get("auto")), Boolean.TRUE.equals(m.get("restart")),
                    optStr(m, "file"), optStr(m, "key"),
                    get instanceof Supplier<?> s ? (Supplier<String>) s : null,
                    set instanceof Function<?, ?> f ? (Function<String, String>) f : null,
                    persist instanceof Runnable r ? r : null);
        } catch (ClassCastException | NullPointerException e) {
            throw new IllegalArgumentException("malformed setting map: " + e, e);
        }
    }

    private static String str(Map<?, ?> m, String k) {
        Object o = m.get(k);
        if (o == null) throw new IllegalArgumentException("missing " + k);
        return String.valueOf(o);
    }

    private static String optStr(Map<?, ?> m, String k) {
        Object o = m.get(k);
        return o == null ? null : String.valueOf(o);
    }

    private static double num(Object o, double fallback) {
        return o instanceof Number n ? n.doubleValue() : fallback;
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
}
