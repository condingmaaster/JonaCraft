package io.github.codingjona.jonacraft.core.settings;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * One setting of one module. Pure Java (no Minecraft types). A module publishes descriptors as plain maps of JDK
 * types, see {@link SettingsShare}, so modules without a dependency on Core can publish too.
 *
 * <p>Where the value lives: a <em>file-backed</em> setting names {@code file} (a {@code .properties} file below the
 * config directory) and {@code key}; it is changed with {@link PropertiesEditor}, which edits only that line. A
 * <em>live</em> setting has a {@code setter} that applies the value at once; its optional {@code persist} callback
 * is run once per screen close (identical callbacks only once). A setting may also have a {@code getter}.
 *
 * <p>The screen must show what the game will use, so {@link #normalize} accepts exactly what the module's own reader
 * accepts: booleans {@code true}/{@code false} (plus {@code on/off/yes/no/1/0} only when {@code lenientBool} is set
 * for a module whose reader takes them); numbers without a decimal comma; a choice or one of its {@code aliases}.
 * Whole numbers and decimals are clamped into the range (infinity clamps too); NaN, text and, for whole numbers, a
 * fraction are not values at all. A stored value that is not a value is "unreadable": the screen shows the default.
 *
 * @param min         lowest value of an INT or DECIMAL setting
 * @param max         highest value
 * @param allowAuto   INT only: the text {@code auto} (or blank, or {@code profile}) is a valid value
 * @param aliases     CHOICE only: other spellings the module reads, mapped to the canonical choice
 * @param dependsOn   id of a BOOLEAN setting that must be on for this one to have any effect, or null
 * @param lenientBool BOOLEAN only: the module's reader also takes on/off/yes/no/1/0
 */
public record SettingDescriptor(String id, String module, String labelKey, SettingType type, String defaultValue,
                                double min, double max, List<String> choices, Map<String, String> aliases,
                                boolean allowAuto, boolean needsRestart, boolean lenientBool, String dependsOn,
                                String file, String key,
                                Supplier<String> getter, Function<String, String> setter, Runnable persist) {
    public static final String AUTO = "auto";

    public SettingDescriptor {
        if (isBlank(id) || isBlank(module) || isBlank(labelKey)) throw new IllegalArgumentException("id, module and label are required");
        if (type == null) throw new IllegalArgumentException("type is required");
        choices = choices == null ? List.of() : List.copyOf(choices);
        aliases = aliases == null ? Map.of() : Map.copyOf(aliases);
        if (type == SettingType.CHOICE && choices.isEmpty()) throw new IllegalArgumentException("choices are required");
        for (String canonical : aliases.values()) {
            if (!choices.contains(canonical)) throw new IllegalArgumentException("alias target " + canonical + " is not a choice");
        }
        if ((type == SettingType.INT || type == SettingType.DECIMAL) && !(min <= max)) throw new IllegalArgumentException("bad range");
        if (setter == null && (isBlank(file) || isBlank(key))) {
            throw new IllegalArgumentException("a setting needs a setter or a file and a key");
        }
        if (file != null) file = checkFile(file);
        if (key != null && !key.isBlank() && !key.matches("[A-Za-z0-9_.\\-]+")) throw new IllegalArgumentException("bad key " + key);
        allowAuto = allowAuto && type == SettingType.INT;
        lenientBool = lenientBool && type == SettingType.BOOLEAN;
        if (dependsOn != null && (dependsOn.isBlank() || dependsOn.equals(id))) throw new IllegalArgumentException("bad dependsOn");
        try {
            defaultValue = normalize(type, defaultValue, min, max, choices, aliases, allowAuto, lenientBool);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("bad default for " + id + ": " + e.getMessage(), e);
        }
    }

    /** A relative {@code .properties} path without {@code ..}, drive or leading slash; returned with {@code /} separators. */
    static String checkFile(String file) {
        if (!file.endsWith(".properties")) throw new IllegalArgumentException("config file must end in .properties: " + file);
        if (file.contains("\\") || file.contains(":") || file.startsWith("/") || file.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("config file must be a relative path inside the config directory: " + file);
        }
        Path p = Path.of(file);
        if (p.isAbsolute()) throw new IllegalArgumentException("config file must be relative: " + file);
        for (Path part : p) {
            if (part.toString().equals("..") || part.toString().isEmpty()) {
                throw new IllegalArgumentException("config file must stay inside the config directory: " + file);
            }
        }
        return p.normalize().toString().replace('\\', '/');
    }

    /** True when the value is applied at once through the setter. */
    public boolean live() { return setter != null; }

    /** Canonical form of {@code raw}; INT and DECIMAL are clamped into the range; throws on a non-value. */
    public String normalize(String raw) {
        return normalize(type, raw, min, max, choices, aliases, allowAuto, lenientBool);
    }

    /** {@link #normalize} or, for a missing or unreadable stored value, the default. */
    public String valueOrDefault(String raw) {
        if (raw == null) return defaultValue;
        try {
            return normalize(raw);
        } catch (IllegalArgumentException e) {
            return defaultValue;
        }
    }

    /** True when a value is present but is not one the module's reader understands (so it uses its default). */
    public boolean unreadable(String raw) {
        if (raw == null) return false;
        try {
            normalize(raw);
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    static String normalize(SettingType type, String raw, double min, double max, List<String> choices,
                            Map<String, String> aliases, boolean allowAuto, boolean lenientBool) {
        if (raw == null) throw new IllegalArgumentException("no value");
        String t = raw.trim();
        switch (type) {
            case BOOLEAN -> {
                String v = t.toLowerCase(Locale.ROOT);
                if (v.equals("true")) return "true";
                if (v.equals("false")) return "false";
                if (lenientBool) {
                    switch (v) {
                        case "on", "yes", "1" -> { return "true"; }
                        case "off", "no", "0" -> { return "false"; }
                        default -> { }
                    }
                }
                throw new IllegalArgumentException("not a boolean: " + t);
            }
            case INT -> {
                if (allowAuto && (t.isEmpty() || t.equalsIgnoreCase(AUTO) || t.equalsIgnoreCase("profile"))) return AUTO;
                try {
                    long v = Long.parseLong(t);
                    return Long.toString(Math.max((long) Math.ceil(min), Math.min((long) Math.floor(max), v)));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("not a whole number: " + t);
                }
            }
            case DECIMAL -> {
                try {
                    double v = Double.parseDouble(t);               // no decimal comma, like the modules' readers
                    if (Double.isNaN(v)) throw new IllegalArgumentException("not a number");
                    v = Math.max(min, Math.min(max, v));
                    return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("not a number: " + t);
                }
            }
            default -> {
                for (String c : choices) if (c.equalsIgnoreCase(t)) return c;
                String alias = aliases.get(t.toLowerCase(Locale.ROOT));
                if (alias != null) return alias;
                throw new IllegalArgumentException("not one of " + choices + ": " + t);
            }
        }
    }

    /**
     * Reads a descriptor from a published map. Keys: id, module, label, type, default (all String); min, max
     * (Number); choices (List of String); aliases (Map String to String); auto, restart, lenient (Boolean);
     * dependsOn, file, key (String); get (Supplier), set (Function String to String, returns an error text or
     * null), persist (Runnable). A key that is present with the wrong type rejects the descriptor with a message
     * naming the key; nothing is coerced.
     */
    @SuppressWarnings("unchecked")
    public static SettingDescriptor fromMap(Map<?, ?> m) {
        SettingType type = SettingType.parse(reqString(m, "type"));
        List<String> choices = List.of();
        Object c = m.get("choices");
        if (c != null) {
            if (!(c instanceof List<?> list)) throw new IllegalArgumentException("'choices' must be a List of String");
            java.util.ArrayList<String> out = new java.util.ArrayList<>();
            for (Object o : list) {
                if (!(o instanceof String s)) throw new IllegalArgumentException("'choices' must be a List of String");
                out.add(s);
            }
            choices = out;
        }
        Map<String, String> aliases = Map.of();
        Object a = m.get("aliases");
        if (a != null) {
            if (!(a instanceof Map<?, ?> am)) throw new IllegalArgumentException("'aliases' must be a Map of String to String");
            Map<String, String> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : am.entrySet()) {
                if (!(e.getKey() instanceof String k) || !(e.getValue() instanceof String v)) {
                    throw new IllegalArgumentException("'aliases' must be a Map of String to String");
                }
                out.put(k.toLowerCase(Locale.ROOT), v);
            }
            aliases = out;
        }
        Object get = m.get("get"), set = m.get("set"), persist = m.get("persist");
        if (get != null && !(get instanceof Supplier<?>)) throw new IllegalArgumentException("'get' must be a Supplier");
        if (set != null && !(set instanceof Function<?, ?>)) throw new IllegalArgumentException("'set' must be a Function");
        if (persist != null && !(persist instanceof Runnable)) throw new IllegalArgumentException("'persist' must be a Runnable");
        return new SettingDescriptor(reqString(m, "id"), reqString(m, "module"), reqString(m, "label"), type,
                reqString(m, "default"), optNumber(m, "min", 0),
                optNumber(m, "max", type == SettingType.DECIMAL ? 1 : Integer.MAX_VALUE),
                choices, aliases, optBool(m, "auto"), optBool(m, "restart"), optBool(m, "lenient"),
                optString(m, "dependsOn"), optString(m, "file"), optString(m, "key"),
                (Supplier<String>) get, (Function<String, String>) set, (Runnable) persist);
    }

    private static String reqString(Map<?, ?> m, String k) {
        Object o = m.get(k);
        if (o == null) throw new IllegalArgumentException("missing '" + k + "'");
        if (!(o instanceof String s)) throw new IllegalArgumentException("'" + k + "' must be a String, not " + o.getClass().getSimpleName());
        return s;
    }

    private static String optString(Map<?, ?> m, String k) {
        Object o = m.get(k);
        if (o == null) return null;
        if (!(o instanceof String s)) throw new IllegalArgumentException("'" + k + "' must be a String, not " + o.getClass().getSimpleName());
        return s;
    }

    private static boolean optBool(Map<?, ?> m, String k) {
        Object o = m.get(k);
        if (o == null) return false;
        if (!(o instanceof Boolean b)) throw new IllegalArgumentException("'" + k + "' must be a Boolean, not " + o.getClass().getSimpleName());
        return b;
    }

    private static double optNumber(Map<?, ?> m, String k, double fallback) {
        Object o = m.get(k);
        if (o == null) return fallback;
        if (!(o instanceof Number n)) throw new IllegalArgumentException("'" + k + "' must be a Number, not " + o.getClass().getSimpleName());
        return n.doubleValue();
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
}
