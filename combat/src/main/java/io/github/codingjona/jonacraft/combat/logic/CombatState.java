package io.github.codingjona.jonacraft.combat.logic;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-player combat state machine. Pure and deterministic: every method takes the current game tick
 * ({@code now}); nothing reads a clock. The server owns one instance per player and drives it from requests,
 * vanilla attacks, shield use and its tick.
 *
 * <p>Timeline of a phased move accepted at tick {@code t}: wind-up {@code [t, t+w)}, active
 * {@code [t+w, t+w+a)}, recovery {@code [t+w+a, t+w+a+r)}, then idle. The cooldown of the move's group runs
 * until {@code t+w+a+r+cooldown}.
 */
public final class CombatState {
    public enum Phase { IDLE, CHARGING, WINDUP, ACTIVE, RECOVERY }

    /** Result of a counted light combo hit. */
    public record ComboHit(Move step, int index, float multiplier, float knockback, int stagger) {}

    private static final long NEVER = Long.MIN_VALUE / 4;
    /** A heavy charge held longer than this is dropped (key stuck, packet lost). */
    public static final int CHARGE_TIMEOUT = 100;

    private CombatConfig config;
    private MoveCatalog catalog;

    private float stamina;
    private long lastSpend = NEVER;

    private Move move = Move.NONE;
    private long activeStart;
    private long activeEnd;
    private long end;
    private boolean activated;
    private float chargeFraction;

    private boolean charging;
    private long chargeStart;
    private boolean autoThrown;

    private final Map<String, Long> cooldownUntil = new HashMap<>();
    /** Moves with {@code x_lockout} (kick, roundhouse, tackle) share one short lockout after each of them. */
    private long strikeLockoutUntil = NEVER;

    private int comboStep;
    private long lastComboTick = NEVER;

    private boolean shieldUp;
    private long lastRaise = NEVER;
    private long lastLower = NEVER;
    private boolean parryAllowed;
    private boolean parryUsed;
    private long counterUntil = NEVER;

    public CombatState(CombatConfig config, MoveCatalog catalog) {
        this.config = config;
        this.catalog = catalog;
        this.stamina = config.staminaMax();
    }

    public void reconfigure(CombatConfig config, MoveCatalog catalog) {
        this.config = config;
        this.catalog = catalog;
        stamina = Math.min(stamina, config.staminaMax());
    }

    /** Full reset (death, respawn, dimension change). */
    public void reset() {
        stamina = config.staminaMax();
        lastSpend = NEVER;
        move = Move.NONE;
        activated = false;
        charging = false;
        cooldownUntil.clear();
        strikeLockoutUntil = NEVER;
        comboStep = 0;
        lastComboTick = NEVER;
        shieldUp = false;
        lastRaise = NEVER;
        lastLower = NEVER;
        parryAllowed = false;
        parryUsed = false;
        counterUntil = NEVER;
    }

    // ---- queries ----

    public float stamina() {
        return stamina;
    }

    public float staminaMax() {
        return config.staminaMax();
    }

    public Move move() {
        return move;
    }

    public Phase phase(long now) {
        if (charging) {
            return Phase.CHARGING;
        }
        if (move == Move.NONE || now >= end) {
            return Phase.IDLE;
        }
        if (now < activeStart) {
            return Phase.WINDUP;
        }
        if (now < activeEnd) {
            return Phase.ACTIVE;
        }
        return Phase.RECOVERY;
    }

    /** Dodge i-frames: true exactly during the dodge's active ticks. */
    public boolean invulnerable(long now) {
        return move == Move.DODGE && now >= activeStart && now < activeEnd;
    }

    /** True if the last {@link #tick} turned an expiring grab into a throw (the server syncs the new move). */
    public boolean autoThrown() {
        return autoThrown;
    }

    public boolean charging() {
        return charging;
    }

    public long chargeTicks(long now) {
        return charging ? now - chargeStart : 0;
    }

    public float chargeFraction() {
        return chargeFraction;
    }

    public long cooldownUntil(Move m) {
        return cooldownUntil.getOrDefault(catalog.get(m).group(), NEVER);
    }

    public int comboStep() {
        return comboStep;
    }

    public boolean counterActive(long now) {
        return now < counterUntil;
    }

    /** Total timeline length of the current move (for animation sync). */
    public int currentTotal() {
        return move == Move.NONE ? 0 : catalog.get(move).total();
    }

    // ---- phased moves ----

    /**
     * Requests a phased move. THROW and TAKEDOWN are only accepted while a GRAB is active (they chain from it);
     * HEAVY must use {@link #startCharge}/{@link #releaseCharge}.
     */
    public Reject request(Move m, long now, boolean creative, boolean weaponOk) {
        if (!m.phased() || m == Move.HEAVY || !config.moveEnabled(m)) {
            return Reject.DISABLED;
        }
        if (!weaponOk) {
            return Reject.WRONG_WEAPON;
        }
        MoveSpec spec = catalog.get(m);
        boolean chain = m == Move.THROW || m == Move.TAKEDOWN;
        if (chain) {
            if (move != Move.GRAB || phase(now) != Phase.ACTIVE) {
                return Reject.BUSY;
            }
        } else {
            if (phase(now) != Phase.IDLE) {
                return Reject.BUSY;
            }
            if (cooldownUntil.getOrDefault(spec.group(), NEVER) > now
                    || (spec.x("lockout", 0) > 0 && strikeLockoutUntil > now)) {
                return Reject.COOLDOWN;
            }
        }
        if (!creative && stamina < spec.cost()) {
            return Reject.NO_STAMINA;
        }
        spend(spec.cost(), now, creative);
        begin(spec, now);
        return Reject.OK;
    }

    /** Gives back stamina that a move spent but did not use (a tackle that hit nothing). Never above the maximum. */
    public void refund(float amount) {
        stamina = Math.min(config.staminaMax(), stamina + Math.max(0f, amount));
    }

    private void begin(MoveSpec spec, long now) {
        move = spec.move();
        activeStart = now + spec.windup();
        activeEnd = activeStart + spec.active();
        end = activeEnd + spec.recovery();
        activated = false;
        cooldownUntil.put(spec.group(), end + spec.cooldown());
        float lock = spec.x("lockout", 0);
        if (lock > 0) {
            strikeLockoutUntil = end + Math.round(lock);
        }
    }

    /** Starts charging the heavy attack. Stamina is checked now but spent on release. */
    public Reject startCharge(long now, boolean creative) {
        if (!config.moveEnabled(Move.HEAVY)) {
            return Reject.DISABLED;
        }
        if (phase(now) != Phase.IDLE) {
            return Reject.BUSY;
        }
        MoveSpec spec = catalog.get(Move.HEAVY);
        if (cooldownUntil.getOrDefault(spec.group(), NEVER) > now) {
            return Reject.COOLDOWN;
        }
        if (!creative && stamina < spec.cost()) {
            return Reject.NO_STAMINA;
        }
        charging = true;
        chargeStart = now;
        return Reject.OK;
    }

    /** Releases the heavy charge. {@code attackStrength} is vanilla's getAttackStrengthScale(0.5f). */
    public Reject releaseCharge(long now, boolean creative, float attackStrength) {
        if (!charging) {
            return Reject.BUSY;
        }
        charging = false;
        long ticks = now - chargeStart;
        if (ticks < config.heavyMinCharge()) {
            return Reject.TOO_SHORT;
        }
        if (attackStrength < config.minAttackStrength()) {
            return Reject.COOLDOWN;
        }
        MoveSpec spec = catalog.get(Move.HEAVY);
        if (!creative && stamina < spec.cost()) {
            return Reject.NO_STAMINA;
        }
        int span = config.heavyMaxCharge() - config.heavyMinCharge();
        chargeFraction = span <= 0 ? 1f : Math.max(0f, Math.min(1f, (ticks - config.heavyMinCharge()) / (float) span));
        spend(spec.cost(), now, creative);
        begin(spec, now);
        return Reject.OK;
    }

    public void cancelCharge() {
        charging = false;
    }

    /** Damage multiplier of the heavy hit that was just released. */
    public float heavyMultiplier(boolean unarmed) {
        MoveSpec spec = catalog.get(Move.HEAVY);
        float max = unarmed ? config.heavyUnarmedMultMax() : spec.multMax();
        return spec.multMin() + (max - spec.multMin()) * chargeFraction;
    }

    /**
     * Returns the move whose active phase starts at or before {@code now} and has not fired yet (once per move),
     * otherwise {@link Move#NONE}. Call right after an accepted request (wind-up 0) and every tick.
     */
    public Move pollActivation(long now) {
        if (move != Move.NONE && !activated && now >= activeStart && now < end) {
            activated = true;
            return move;
        }
        return Move.NONE;
    }

    /**
     * Advances one tick: fires a pending activation, auto-throws a grab whose hold ran out, ends finished moves,
     * drops stuck charges and regenerates stamina.
     *
     * @param regenFactor multiplier on regeneration (sprinting, shield, hunger)
     * @param maxFactor   fraction of max stamina currently available (starving = 0.5)
     * @return the move that became active this tick, or NONE
     */
    public Move tick(long now, float regenFactor, float maxFactor, boolean creative) {
        autoThrown = false;
        Move fired = pollActivation(now);
        if (move == Move.GRAB && activated && now == activeEnd - 1) {
            // last hold tick: throw automatically if possible, otherwise the grab simply recovers
            autoThrown = request(Move.THROW, now, creative, true) == Reject.OK;
        }
        if (move != Move.NONE && now >= end) {
            move = Move.NONE;
            activated = false;
        }
        if (charging && now - chargeStart > CHARGE_TIMEOUT) {
            charging = false;
        }
        regen(now, regenFactor, maxFactor);
        return fired;
    }

    // ---- light combo ----

    /**
     * Called for every vanilla melee attack. Counts a combo step only with full attack strength and when no own
     * move is running; a hit outside the window starts again at step 1; a weak hit resets the combo.
     *
     * @return the counted step, or null when the hit is not part of a combo
     */
    public ComboHit comboHit(long now, float attackStrength, boolean unarmed, boolean creative) {
        if (!config.moveEnabled(Move.COMBO_1)) {
            return null;
        }
        if (phase(now) != Phase.IDLE || attackStrength < config.minAttackStrength()) {
            comboStep = 0;
            return null;
        }
        int next = comboStep > 0 && comboStep < 3 && now - lastComboTick <= config.comboWindow() ? comboStep + 1 : 1;
        MoveSpec spec = catalog.get(stepMove(next, unarmed));
        if (!creative && stamina < spec.cost()) {
            next = 1;
            spec = catalog.get(stepMove(1, unarmed));
        }
        spend(spec.cost(), now, creative);
        comboStep = next == 3 ? 0 : next;
        lastComboTick = now;
        return new ComboHit(spec.move(), next, spec.multMin(), spec.knockback(), spec.stagger());
    }

    public static Move stepMove(int index, boolean unarmed) {
        return switch (index) {
            case 2 -> unarmed ? Move.CROSS : Move.COMBO_2;
            case 3 -> unarmed ? Move.HOOK : Move.COMBO_3;
            default -> unarmed ? Move.JAB : Move.COMBO_1;
        };
    }

    // ---- parry ----

    /** The player started using a shield this tick. Re-raising within the lockout after lowering gives no parry. */
    public void shieldRaised(long now) {
        parryAllowed = now - lastLower >= config.parryLockout();
        lastRaise = now;
        parryUsed = false;
        shieldUp = true;
    }

    /** The player stopped using the shield; a quick raise that parried nothing costs stamina. */
    public void shieldLowered(long now, boolean creative) {
        if (shieldUp && parryAllowed && !parryUsed && now - lastRaise <= config.parryLockout()
                && config.moveEnabled(Move.PARRY)) {
            spend(Math.min(stamina, catalog.get(Move.PARRY).cost()), now, creative);
        }
        shieldUp = false;
        lastLower = now;
    }

    /**
     * A melee hit is about to land while the shield is in use.
     *
     * @param ticksUsing vanilla getTicksUsingItem() (0 on the tick the shield was raised)
     * @return true for a perfect parry (consumes this raise's parry and opens the counter window)
     */
    public boolean tryParry(long now, int ticksUsing) {
        if (!config.moveEnabled(Move.PARRY) || !shieldUp || !parryAllowed || parryUsed
                || ticksUsing < 0 || ticksUsing > config.parryWindow()) {
            return false;
        }
        parryUsed = true;
        counterUntil = now + config.counterWindow();
        return true;
    }

    /** Uses up the counter window: returns 1 + bonus inside it, otherwise 1. */
    public float consumeCounter(long now) {
        if (now < counterUntil) {
            counterUntil = NEVER;
            return 1f + config.counterBonus();
        }
        return 1f;
    }

    // ---- stamina ----

    /** Debug/test hook (used by the server test command): sets stamina, clamped to [0, max]. */
    public void debugSetStamina(float value, long now) {
        stamina = Math.max(0f, Math.min(config.staminaMax(), value));
        lastSpend = now;
    }

    private void spend(float cost, long now, boolean creative) {
        if (creative || cost <= 0) {
            return;
        }
        stamina = Math.max(0f, stamina - cost);
        lastSpend = now;
    }

    private void regen(long now, float factor, float maxFactor) {
        float effMax = config.staminaMax() * Math.max(0f, Math.min(1f, maxFactor));
        if (stamina > effMax) {
            stamina = effMax;
        }
        if (charging || now - lastSpend < config.regenDelay()) {
            return;
        }
        stamina = Math.min(effMax, stamina + config.regenPerTick() * Math.max(0f, factor));
    }
}
