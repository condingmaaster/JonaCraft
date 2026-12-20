package io.github.codingjona.jonacraft.core.settings;

/** Kinds of setting the plain settings screen can show. */
public enum SettingType {
    BOOLEAN, INT, CHOICE, DECIMAL;

    public static SettingType parse(String text) {
        if (text == null) throw new IllegalArgumentException("missing type");
        return switch (text.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "boolean", "bool" -> BOOLEAN;
            case "int", "integer" -> INT;
            case "choice" -> CHOICE;
            case "decimal", "double", "float" -> DECIMAL;
            default -> throw new IllegalArgumentException("unknown type " + text);
        };
    }
}
