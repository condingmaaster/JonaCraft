package io.github.codingjona.jonacraft.ascension.logic;

/** The three skills of the first slice; the id is used in saves, translation keys and attribute modifiers. */
public enum Skill {
    GATHERING("gathering"), FARMING("farming"), COMBAT("combat");

    private final String id;

    Skill(String id) { this.id = id; }

    public String id() { return id; }
}
