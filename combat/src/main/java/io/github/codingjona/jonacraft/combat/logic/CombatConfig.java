package io.github.codingjona.jonacraft.combat.logic;

import java.util.EnumSet;
import java.util.Properties;
import java.util.Set;

/**
 * Settings of {@code config/jonacraft_combat.properties}. Parsing never throws; bad values fall back to defaults.
 * Move numbers live in {@link MoveCatalog}; this record holds switches and global rules.
 */
public record CombatConfig(boolean enabled, Set<Move> enabledMoves, float staminaMax, float regenPerTick,
        int regenDelay, int comboWindow, int parryWindow, int parryLockout, int counterWindow, float counterBonus,
        int heavyMinCharge, int heavyMaxCharge, float heavyUnarmedMultMax, float sweepFraction,
        float minAttackStrength, boolean pvp, boolean grabPlayers, float grabMaxWidth, float grabMaxHeight,
        boolean hud, boolean animThirdPerson, boolean animFirstPerson, Set<Reaction> enabledReactions,
        boolean animReactions, boolean protectFriendly) {

    /** Switchable reactions of hit mobs. */
    public static final Set<Reaction> REACTIONS = EnumSet.of(Reaction.STUMBLE, Reaction.STUN, Reaction.KNOCKDOWN);

    /** Switchable moves (one {@code moves.<id>} key each). Combo steps share {@code moves.combo}. */
    public static final Set<Move> SWITCHABLE = EnumSet.of(Move.DODGE, Move.KICK, Move.ROUNDHOUSE, Move.HEAVY,
            Move.GRAB, Move.THROW, Move.TAKEDOWN, Move.TACKLE, Move.COMBO_1, Move.PARRY);

    public static final CombatConfig DEFAULTS = new CombatConfig(true, EnumSet.copyOf(SWITCHABLE), 100f, 0.6f, 20,
            25, 6, 10, 30, 0.5f, 10, 30, 2.0f, 0.5f, 0.9f, false, false, 1.0f, 2.0f, true, true, true,
            EnumSet.copyOf(REACTIONS), true, true);

    /** False if the master switch or the switch of this reaction is off (the move then uses the plain stagger). */
    public boolean reactionEnabled(Reaction r) {
        return enabled && enabledReactions.contains(r);
    }

    public boolean moveEnabled(Move m) {
        if (!enabled) {
            return false;
        }
        Move key = switch (m) {
            case COMBO_1, COMBO_2, COMBO_3, JAB, CROSS, HOOK -> Move.COMBO_1;
            default -> m;
        };
        return enabledMoves.contains(key);
    }

    private static String switchKey(Move m) {
        return m == Move.COMBO_1 ? "combo" : m.id();
    }

    public static CombatConfig parse(Properties p) {
        CombatConfig d = DEFAULTS;
        Set<Move> moves = EnumSet.noneOf(Move.class);
        for (Move m : SWITCHABLE) {
            if (bool(p, "moves." + switchKey(m), true)) {
                moves.add(m);
            }
        }
        Set<Reaction> reactions = EnumSet.noneOf(Reaction.class);
        for (Reaction r : REACTIONS) {
            if (bool(p, "reactions." + r.id(), true)) {
                reactions.add(r);
            }
        }
        int minCharge = integer(p, "heavy.min_charge", d.heavyMinCharge, 1, 100);
        return new CombatConfig(
                bool(p, "enabled", d.enabled),
                moves,
                real(p, "stamina.max", d.staminaMax, 10, 1000),
                real(p, "stamina.regen_per_tick", d.regenPerTick, 0, 50),
                integer(p, "stamina.regen_delay", d.regenDelay, 0, 400),
                integer(p, "combo.window", d.comboWindow, 2, 200),
                integer(p, "parry.window", d.parryWindow, 0, 40),
                integer(p, "parry.lockout", d.parryLockout, 0, 200),
                integer(p, "parry.counter_window", d.counterWindow, 0, 200),
                real(p, "parry.counter_bonus", d.counterBonus, 0, 5),
                minCharge,
                Math.max(minCharge, integer(p, "heavy.max_charge", d.heavyMaxCharge, 1, 200)),
                real(p, "heavy.unarmed_mult_max", d.heavyUnarmedMultMax, 0, 10),
                real(p, "heavy.sweep_fraction", d.sweepFraction, 0, 1),
                real(p, "attack.min_strength", d.minAttackStrength, 0, 1),
                bool(p, "pvp.enabled", d.pvp),
                bool(p, "unarmed.grab_players", d.grabPlayers),
                real(p, "unarmed.grab_max_width", d.grabMaxWidth, 0.1f, 4),
                real(p, "unarmed.grab_max_height", d.grabMaxHeight, 0.1f, 4),
                bool(p, "hud.stamina_bar", d.hud),
                bool(p, "animation.third_person", d.animThirdPerson),
                bool(p, "animation.first_person", d.animFirstPerson),
                reactions,
                bool(p, "animation.reactions", d.animReactions),
                bool(p, "targets.protect_friendly", d.protectFriendly));
    }

    public String toFileText() {
        StringBuilder b = new StringBuilder();
        b.append("# JonaCraft Combat - player combat moves. See docs/design/COMBAT.md.\n");
        b.append("# Master switch. false = vanilla combat only.\n");
        b.append("enabled=").append(enabled).append('\n');
        b.append("# Per move (combo = light combo and unarmed jab/cross/hook).\n");
        for (Move m : SWITCHABLE) {
            b.append("moves.").append(switchKey(m)).append('=').append(enabledMoves.contains(m)).append('\n');
        }
        b.append("# Reactions of hit mobs (false = the move only staggers: slowness and cancelled attacks).\n");
        for (Reaction r : REACTIONS) {
            b.append("reactions.").append(r.id()).append('=').append(enabledReactions.contains(r)).append('\n');
        }
        b.append("stamina.max=").append(staminaMax).append('\n');
        b.append("stamina.regen_per_tick=").append(regenPerTick).append('\n');
        b.append("# Ticks after the last spend before stamina regenerates.\n");
        b.append("stamina.regen_delay=").append(regenDelay).append('\n');
        b.append("# Ticks allowed between two light combo hits.\n");
        b.append("combo.window=").append(comboWindow).append('\n');
        b.append("# Perfect parry: shield raised for at most this many ticks when the hit lands.\n");
        b.append("parry.window=").append(parryWindow).append('\n');
        b.append("parry.lockout=").append(parryLockout).append('\n');
        b.append("parry.counter_window=").append(counterWindow).append('\n');
        b.append("parry.counter_bonus=").append(counterBonus).append('\n');
        b.append("heavy.min_charge=").append(heavyMinCharge).append('\n');
        b.append("heavy.max_charge=").append(heavyMaxCharge).append('\n');
        b.append("heavy.unarmed_mult_max=").append(heavyUnarmedMultMax).append('\n');
        b.append("heavy.sweep_fraction=").append(sweepFraction).append('\n');
        b.append("# Vanilla attack strength (0..1) needed for combo steps and heavy release.\n");
        b.append("attack.min_strength=").append(minAttackStrength).append('\n');
        b.append("# Moves never affect players unless true (V1 is not tuned for PvP).\n");
        b.append("pvp.enabled=").append(pvp).append('\n');
        b.append("unarmed.grab_players=").append(grabPlayers).append('\n');
        b.append("unarmed.grab_max_width=").append(grabMaxWidth).append('\n');
        b.append("unarmed.grab_max_height=").append(grabMaxHeight).append('\n');
        b.append("# Own tamed animals, villagers, traders, leashed animals and armour stands are never hit or reacted.\n");
        b.append("targets.protect_friendly=").append(protectFriendly).append('\n');
        b.append("# Client only.\n");
        b.append("hud.stamina_bar=").append(hud).append('\n');
        b.append("animation.third_person=").append(animThirdPerson).append('\n');
        b.append("animation.first_person=").append(animFirstPerson).append('\n');
        b.append("# Lay hit mobs down and sway them (client renderer).\n");
        b.append("animation.reactions=").append(animReactions).append('\n');
        b.append("# Optional move data overrides: move.<id>.<field>=<value> (see jonacraft_combat/moves.properties).\n");
        return b.toString();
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

    private static int integer(Properties p, String key, int fallback, int min, int max) {
        String v = p.getProperty(key);
        if (v == null) {
            return fallback;
        }
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(v.trim())));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static float real(Properties p, String key, float fallback, float min, float max) {
        String v = p.getProperty(key);
        if (v == null) {
            return fallback;
        }
        try {
            float f = Float.parseFloat(v.trim());
            return Float.isFinite(f) ? Math.max(min, Math.min(max, f)) : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
