package io.github.codingjona.jonacraft.combat;

import io.github.codingjona.jonacraft.combat.logic.CombatConfig;
import io.github.codingjona.jonacraft.combat.logic.CombatMath;
import io.github.codingjona.jonacraft.combat.logic.CombatState;
import io.github.codingjona.jonacraft.combat.logic.CombatState.Phase;
import io.github.codingjona.jonacraft.combat.logic.DamageRules;
import io.github.codingjona.jonacraft.combat.logic.DamageRules.Hit;
import io.github.codingjona.jonacraft.combat.logic.KeyDefaults;
import io.github.codingjona.jonacraft.combat.logic.Move;
import io.github.codingjona.jonacraft.combat.logic.MoveCatalog;
import io.github.codingjona.jonacraft.combat.logic.MoveSpec;
import io.github.codingjona.jonacraft.combat.logic.Reaction;
import io.github.codingjona.jonacraft.combat.logic.ReactionBook;
import io.github.codingjona.jonacraft.combat.logic.ReactionPlayback;
import io.github.codingjona.jonacraft.combat.logic.ReactionPose;
import io.github.codingjona.jonacraft.combat.logic.ReactionBook.Outcome;
import java.util.UUID;
import io.github.codingjona.jonacraft.combat.logic.Reject;
import io.github.codingjona.jonacraft.combat.logic.ThrowArc;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Dependency-free self-test of the combat logic, data, config and resources. Does not start Minecraft. */
public final class CombatSelfTest {
    private static final Path RES = Path.of("src/main/resources");
    private static int checks;

    public static void main(String[] args) throws IOException {
        catalog();
        timelines();
        stamina();
        heavy();
        combo();
        parry();
        dodge();
        grab();
        switches();
        geometry();
        damageRules();
        keys();
        reactions();
        throwArc();
        reactionPose();
        BridgeSelfTest.run();
        PoseSelfTest.run();
        resources();
        System.out.println("CombatSelfTest passed: " + checks + " checks");
    }

    static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    static MoveCatalog defaults() {
        return MoveCatalog.parse(MoveCatalog.bundledDefaults(), null);
    }

    static CombatState fresh() {
        return new CombatState(CombatConfig.DEFAULTS, defaults());
    }

    private static void catalog() {
        MoveCatalog c = defaults();
        check(c.get(Move.DODGE).active() == 5, "dodge i-frames 5");
        check(c.get(Move.KICK).total() == 6, "kick is a fast 6 tick move");
        check(c.get(Move.KICK).knockback() <= 0.15f && c.get(Move.ROUNDHOUSE).knockback() <= 0.15f, "kicks have hardly any knockback");
        check(c.get(Move.KICK).turn() >= 120 && c.get(Move.KICK).turn() <= 160 && c.get(Move.ROUNDHOUSE).turn() >= 120
                && c.get(Move.ROUNDHOUSE).turn() <= 160, "kicks turn the target 120-160 degrees away");
        check(c.get(Move.KICK).reaction() == Reaction.STUMBLE && c.get(Move.KICK).stagger() == 12, "kick makes the target stumble 12 ticks");
        check(!c.get(Move.KICK).group().equals(c.get(Move.ROUNDHOUSE).group()), "kick has its own cooldown group");
        check(c.get(Move.HEAVY).reaction() == Reaction.STUN && c.get(Move.HEAVY).stagger() == 15, "heavy stuns 15 ticks");
        check(c.get(Move.HEAVY).x("armor_cut", 0) == 0.5f && c.get(Move.HEAVY).x("armor_ticks", 0) == 100f, "heavy armour break numbers");
        check(c.get(Move.HEAVY).knockback() <= 0.6f, "heavy knockback is moderate");
        MoveSpec tk = c.get(Move.TACKLE);
        check(tk.damage() == 1f && tk.knockback() == 0.5f && tk.lift() == 0.25f && tk.reaction() == Reaction.KNOCKDOWN
                && tk.stagger() == 30 && tk.x("runup", 0) > 0, "tackle numbers");
        check(c.get(Move.ROUNDHOUSE).group().equals("kick"), "roundhouse shares kick cooldown");
        check(c.get(Move.THROW).group().equals("grapple"), "throw group");
        check(c.get(Move.HEAVY).multMax() == 1.75f, "heavy mult max");
        check(c.get(Move.HOOK).stagger() == 20, "hook stagger");
        for (Move m : Move.values()) {
            MoveSpec s = c.get(m);
            check(s != null, "spec for " + m);
            check(s.cost() >= 0 && s.windup() >= 0 && s.active() >= 0 && s.recovery() >= 0, "non-negative " + m);
            if (m.phased()) {
                check(s.total() > 0, "phased move has a timeline " + m);
                check(s.cost() > 0, "every phased move costs stamina " + m);
            }
        }
        Properties o = new Properties();
        o.setProperty("move.kick.windup", "7");
        o.setProperty("move.kick.cost", "broken");
        o.setProperty("move.dodge.active", "9999");
        MoveCatalog t = MoveCatalog.parse(MoveCatalog.bundledDefaults(), o);
        check(t.get(Move.KICK).windup() == 7, "override applied");
        check(t.get(Move.KICK).cost() == 15f, "broken override keeps data value");
        check(t.get(Move.DODGE).active() == 200, "override clamped");
    }

    /** Every phased move: exact wind-up/active/recovery boundaries and one activation. */
    private static void timelines() {
        MoveCatalog c = defaults();
        for (Move m : new Move[] {Move.DODGE, Move.KICK, Move.ROUNDHOUSE, Move.GRAB}) {
            CombatState s = fresh();
            MoveSpec spec = c.get(m);
            long t0 = 1000;
            check(s.request(m, t0, false, true) == Reject.OK, m + " accepted");
            int activations = 0;
            for (long t = t0; t < t0 + spec.total() + 2; t++) {
                Phase expected = t < t0 + spec.windup() ? Phase.WINDUP
                        : t < t0 + spec.windup() + spec.active() ? Phase.ACTIVE
                        : t < t0 + spec.total() ? Phase.RECOVERY : Phase.IDLE;
                if (m == Move.GRAB && t >= t0 + spec.windup() + spec.active() - 1) {
                    break; // grab chains into an auto-throw, checked in grab()
                }
                check(s.phase(t) == expected, m + " phase at +" + (t - t0) + " expected " + expected + " got " + s.phase(t));
                Move fired = s.tick(t, 1, 1, false);
                if (fired == m) {
                    activations++;
                    check(t == t0 + spec.windup(), m + " activates exactly at end of wind-up");
                }
                if (t < t0 + spec.total()) {
                    Reject again = s.request(Move.KICK == m ? Move.DODGE : Move.KICK, t, false, true);
                    check(again == Reject.BUSY, m + " blocks other moves at +" + (t - t0) + " got " + again);
                }
            }
            if (m != Move.GRAB) {
                check(activations == 1, m + " activates once, got " + activations);
                long after = t0 + spec.total();
                Reject cd = s.request(m, after, false, true);
                check(spec.cooldown() == 0 || cd == Reject.COOLDOWN, m + " cooldown after recovery " + cd);
                check(s.request(m, after + Math.max(spec.cooldown(), Math.round(spec.x("lockout", 0))), false, true) == Reject.OK
                        || s.stamina() < spec.cost(),
                        m + " available after cooldown");
            }
        }
        // windup 0: dodge fires right on the request tick via pollActivation
        CombatState s = fresh();
        s.request(Move.DODGE, 50, false, true);
        check(s.pollActivation(50) == Move.DODGE, "dodge activates on request tick");
        check(s.pollActivation(50) == Move.NONE, "activation fires once");
        // kick has its own cooldown group, the roundhouse another
        s = fresh();
        s.request(Move.KICK, 0, false, true);
        MoveSpec k = defaults().get(Move.KICK);
        check(s.request(Move.KICK, k.total(), false, true) == Reject.COOLDOWN, "kick cooldown after recovery");
        check(s.request(Move.ROUNDHOUSE, k.total(), false, true) == Reject.COOLDOWN, "roundhouse right after a kick is locked out");
        check(s.request(Move.TACKLE, k.total(), false, true) == Reject.COOLDOWN, "tackle right after a kick is locked out");
        int lock = Math.round(k.x("lockout", 0));
        check(lock >= 8 && lock <= 20 && k.cooldown() < 20, "shared lockout is short: " + lock);
        check(s.request(Move.ROUNDHOUSE, k.total() + lock, false, true) == Reject.OK, "roundhouse after the lockout");
        CombatState d = fresh();
        d.request(Move.KICK, 0, false, true);
        check(d.request(Move.DODGE, k.total(), false, true) == Reject.OK, "dodge is not locked out after a kick");
        CombatState tk = fresh();
        tk.request(Move.TACKLE, 0, false, true);
        MoveSpec tks = defaults().get(Move.TACKLE);
        check(tk.request(Move.KICK, tks.total(), false, true) == Reject.COOLDOWN, "kick right after a tackle is locked out");
        check(tk.request(Move.KICK, tks.total() + lock, false, true) == Reject.OK, "kick after the tackle lockout");
        CombatState rf = fresh();
        rf.request(Move.TACKLE, 0, false, true);
        float spent = rf.stamina();
        rf.refund(defaults().get(Move.TACKLE).cost() * 2f / 3f);
        check(Math.abs(rf.stamina() - (spent + 35f * 2f / 3f)) < 1e-4, "tackle whiff refund");
        rf.refund(1000f);
        check(rf.stamina() == rf.staminaMax(), "refund never exceeds the maximum");
    }

    private static void stamina() {
        CombatState s = fresh();
        long t = 0;
        int accepted = 0;
        for (int i = 0; i < 20; i++) {
            Reject r = s.request(Move.DODGE, t, false, true);
            if (r == Reject.OK) {
                accepted++;
            }
            check(s.stamina() >= 0 && s.stamina() <= s.staminaMax(), "stamina bounded " + s.stamina());
            for (int k = 0; k < 20; k++) {
                s.tick(t++, 1, 1, false);
                check(s.stamina() >= 0 && s.stamina() <= s.staminaMax(), "stamina bounded in tick");
            }
        }
        check(accepted >= 4 && accepted < 20, "stamina limits dodges, accepted " + accepted);
        // empty: refused with NO_STAMINA, no state change
        CombatState e = fresh();
        long now = 0;
        while (e.stamina() >= 25) {
            check(e.request(Move.DODGE, now, false, true) == Reject.OK, "drain");
            now += 30; // past recovery + cooldown, but regen delay is 20 so regen interleaves; tick to keep it honest
            for (long u = now - 30; u < now; u++) {
                e.tick(u, 0, 1, false); // regen factor 0: no regeneration
            }
        }
        float before = e.stamina();
        check(e.request(Move.DODGE, now, false, true) == Reject.NO_STAMINA, "refused without stamina");
        check(e.stamina() == before && e.phase(now) == Phase.IDLE, "refusal has no side effect");
        check(e.request(Move.DODGE, now, true, true) == Reject.OK, "creative ignores stamina");
        check(e.stamina() == before, "creative spends nothing");
        // regeneration delay
        CombatState r = fresh();
        r.request(Move.KICK, 100, false, true);
        float afterSpend = r.stamina();
        for (long u = 100; u < 120; u++) {
            r.tick(u, 1, 1, false);
        }
        check(r.stamina() == afterSpend, "no regen within delay");
        r.tick(120, 1, 1, false);
        check(Math.abs(r.stamina() - (afterSpend + 0.6f)) < 1e-4, "regen after delay " + r.stamina());
        for (long u = 121; u < 1000; u++) {
            r.tick(u, 1, 1, false);
        }
        check(r.stamina() == r.staminaMax(), "regen caps at max");
        r.tick(1000, 1, 0.5f, false);
        check(r.stamina() == r.staminaMax() * 0.5f, "starving caps at half");
    }

    private static void heavy() {
        CombatConfig cfg = CombatConfig.DEFAULTS;
        CombatState s = fresh();
        check(s.request(Move.HEAVY, 0, false, true) == Reject.DISABLED, "heavy only via charge");
        check(s.startCharge(0, false) == Reject.OK, "charge starts");
        check(s.phase(5) == Phase.CHARGING, "charging phase");
        check(s.request(Move.KICK, 5, false, true) == Reject.BUSY, "no kick while charging");
        float st = s.stamina();
        check(s.releaseCharge(5, false, 1f) == Reject.TOO_SHORT, "short charge cancelled");
        check(s.stamina() == st && s.phase(5) == Phase.IDLE, "short charge costs nothing");
        s.startCharge(10, false);
        check(s.releaseCharge(10 + cfg.heavyMinCharge(), false, 0.5f) == Reject.COOLDOWN, "needs attack strength");
        s.startCharge(100, false);
        check(s.releaseCharge(100 + cfg.heavyMinCharge(), false, 1f) == Reject.OK, "min charge releases");
        check(Math.abs(s.heavyMultiplier(false) - 1.0f) < 1e-6, "min charge mult 1.0");
        check(s.pollActivation(100 + cfg.heavyMinCharge()) == Move.HEAVY, "heavy active on release");
        CombatState f = fresh();
        f.startCharge(0, false);
        f.releaseCharge(500, false, 1f);
        check(Math.abs(f.heavyMultiplier(false) - 1.75f) < 1e-6, "full charge capped at 1.75");
        check(Math.abs(f.heavyMultiplier(true) - 2.0f) < 1e-6, "unarmed hook 2.0");
        CombatState h = fresh();
        h.startCharge(0, false);
        h.releaseCharge(20, false, 1f);
        check(Math.abs(h.heavyMultiplier(false) - 1.375f) < 1e-6, "half charge mult " + h.heavyMultiplier(false));
        CombatState stuck = fresh();
        stuck.startCharge(0, false);
        for (long t = 0; t <= CombatState.CHARGE_TIMEOUT + 1; t++) {
            stuck.tick(t, 1, 1, false);
        }
        check(!stuck.charging(), "stuck charge dropped");
    }

    private static void combo() {
        CombatState s = fresh();
        CombatState.ComboHit a = s.comboHit(0, 1f, false, false);
        CombatState.ComboHit b = s.comboHit(12, 1f, false, false);
        CombatState.ComboHit c = s.comboHit(24, 1f, false, false);
        check(a.index() == 1 && b.index() == 2 && c.index() == 3, "combo ramps 1-2-3");
        check(a.multiplier() == 1.0f && b.multiplier() == 1.10f && c.multiplier() == 1.25f, "combo multipliers");
        check(c.stagger() == 10 && c.knockback() == 0.6f, "finisher stagger and knockback");
        check(s.comboHit(36, 1f, false, false).index() == 1, "after finisher starts again");
        // timeout breaks
        CombatState t = fresh();
        t.comboHit(0, 1f, false, false);
        check(t.comboHit(25, 1f, false, false).index() == 2, "inside window (25) continues");
        check(t.comboHit(51, 1f, false, false).index() == 1, "outside window (26) breaks");
        // spam clicking resets
        CombatState sp = fresh();
        sp.comboHit(0, 1f, false, false);
        check(sp.comboHit(3, 0.3f, false, false) == null, "weak hit not counted");
        check(sp.comboHit(15, 1f, false, false).index() == 1, "weak hit reset the combo");
        // unarmed names
        CombatState u = fresh();
        check(u.comboHit(0, 1f, true, false).step() == Move.JAB, "jab");
        check(u.comboHit(10, 1f, true, false).step() == Move.CROSS, "cross");
        CombatState.ComboHit hook = u.comboHit(20, 1f, true, false);
        check(hook.step() == Move.HOOK && hook.multiplier() == 1.35f && hook.stagger() == 20, "hook finisher");
        // own move running: not counted
        CombatState busy = fresh();
        busy.request(Move.KICK, 0, false, true);
        check(busy.comboHit(2, 1f, false, false) == null, "no combo during own move");
    }

    private static void parry() {
        CombatConfig cfg = CombatConfig.DEFAULTS;
        for (int ticks = 0; ticks <= 12; ticks++) {
            CombatState s = fresh();
            s.shieldRaised(1000);
            boolean parried = s.tryParry(1000 + ticks, ticks);
            check(parried == (ticks <= cfg.parryWindow()), "parry only inside window, ticks " + ticks);
            if (parried) {
                check(s.counterActive(1000 + ticks), "counter window opens");
                check(!s.counterActive(1000 + ticks + cfg.counterWindow()), "counter window closes");
            }
        }
        CombatState s = fresh();
        s.shieldRaised(100);
        check(s.tryParry(102, 2), "first parry");
        check(!s.tryParry(103, 3), "one parry per raise");
        check(s.consumeCounter(110) == 1f + cfg.counterBonus(), "counter bonus");
        check(s.consumeCounter(111) == 1f, "counter used up");
        s.shieldLowered(120, false);
        s.shieldRaised(125); // re-raise within lockout
        check(!s.tryParry(126, 1), "lockout after quick re-raise");
        s.shieldLowered(140, false);
        s.shieldRaised(200);
        check(s.tryParry(201, 1), "after lockout parry works again");
        CombatState w = fresh();
        w.shieldRaised(0);
        float st = w.stamina();
        w.shieldLowered(5, false);
        check(w.stamina() == st - 10f, "whiffed parry costs 10");
        CombatState hold = fresh();
        hold.shieldRaised(0);
        hold.shieldLowered(200, false);
        check(hold.stamina() == hold.staminaMax(), "normal blocking costs nothing");
        CombatState lowered = fresh();
        check(!lowered.tryParry(0, 0), "no parry without shield up");
    }

    private static void dodge() {
        CombatState s = fresh();
        long t0 = 500;
        s.request(Move.DODGE, t0, false, true);
        int frames = 0;
        for (long t = t0 - 2; t < t0 + 20; t++) {
            boolean inv = s.invulnerable(t);
            check(inv == (t >= t0 && t < t0 + 5), "i-frame exact at +" + (t - t0));
            if (inv) {
                frames++;
            }
            s.tick(t, 1, 1, false);
        }
        check(frames == 5, "exactly 5 i-frames");
        check(!fresh().invulnerable(0), "no i-frames idle");
        CombatState k = fresh();
        k.request(Move.KICK, 0, false, true);
        for (long t = 0; t < 20; t++) {
            check(!k.invulnerable(t), "kick gives no i-frames");
        }
    }

    private static void grab() {
        MoveCatalog c = defaults();
        CombatState s = fresh();
        check(s.request(Move.THROW, 0, false, true) == Reject.BUSY, "throw needs a grab");
        check(s.request(Move.GRAB, 0, false, true) == Reject.OK, "grab");
        check(s.request(Move.THROW, 1, false, true) == Reject.BUSY, "throw not during grab wind-up");
        s.tick(0, 1, 1, false);
        s.tick(1, 1, 1, false);
        check(s.tick(2, 1, 1, false) == Move.GRAB, "grab active after wind-up");
        check(s.request(Move.THROW, 5, false, true) == Reject.OK, "throw chains from grab");
        check(s.move() == Move.THROW, "now throwing");
        // auto-throw at the end of the hold
        CombatState a = fresh();
        a.request(Move.GRAB, 0, false, true);
        boolean auto = false;
        long holdEnd = c.get(Move.GRAB).windup() + c.get(Move.GRAB).active();
        for (long t = 0; t < holdEnd + 2; t++) {
            a.tick(t, 1, 1, false);
            auto |= a.autoThrown();
        }
        check(auto && a.move() == Move.THROW, "grab hold expiry throws");
        // takedown chain
        CombatState d = fresh();
        d.request(Move.GRAB, 0, false, true);
        for (long t = 0; t < 5; t++) {
            d.tick(t, 1, 1, false);
        }
        check(d.request(Move.TAKEDOWN, 5, false, true) == Reject.OK, "takedown chains");
        check(d.request(Move.GRAB, 6, false, true) == Reject.BUSY, "no new grab during takedown");
        check(!CombatMath.grabbableSize(1.4f, 0.9f, 1.0f, 2.0f), "wide mob not grabbable");
        check(CombatMath.grabbableSize(0.9f, 0.9f, 1.0f, 2.0f), "pig-size grabbable");
        check(CombatMath.grabbableSize(0.6f, 1.95f, 1.0f, 2.0f), "zombie-size grabbable");
        check(!CombatMath.grabbableSize(1.4f, 2.7f, 1.0f, 2.0f), "iron golem not grabbable");
    }

    private static void switches() throws IOException {
        Properties p = new Properties();
        p.setProperty("moves.dodge", "false");
        p.setProperty("moves.combo", "false");
        p.setProperty("moves.parry", "false");
        p.setProperty("stamina.max", "abc");
        p.setProperty("parry.window", "99");
        CombatConfig cfg = CombatConfig.parse(p);
        check(!cfg.moveEnabled(Move.DODGE) && cfg.moveEnabled(Move.KICK), "per-move switch");
        check(cfg.staminaMax() == 100f, "bad number falls back");
        check(cfg.parryWindow() == 40, "window clamped");
        CombatState s = new CombatState(cfg, defaults());
        check(s.request(Move.DODGE, 0, false, true) == Reject.DISABLED, "disabled dodge refused");
        check(s.comboHit(0, 1f, false, false) == null && !cfg.moveEnabled(Move.HOOK), "combo switch covers unarmed");
        s.shieldRaised(0);
        check(!s.tryParry(1, 1), "disabled parry");
        Properties off = new Properties();
        off.setProperty("enabled", "false");
        CombatConfig none = CombatConfig.parse(off);
        for (Move m : Move.values()) {
            check(!none.moveEnabled(m), "master switch disables " + m);
        }
        CombatState n = new CombatState(none, defaults());
        check(n.startCharge(0, false) == Reject.DISABLED, "master switch heavy");
        check(fresh().request(Move.KICK, 0, false, false) == Reject.WRONG_WEAPON, "weapon check");
        Properties round = new Properties();
        round.load(new StringReader(CombatConfig.DEFAULTS.toFileText()));
        check(CombatConfig.parse(round).equals(CombatConfig.DEFAULTS), "default file round-trips");
        check(!CombatConfig.DEFAULTS.pvp() && !CombatConfig.DEFAULTS.grabPlayers(), "PvP off by default");
    }

    private static void geometry() {
        double[] fwd = CombatMath.dodgeVector(0, CombatMath.FORWARD);
        check(Math.abs(fwd[0]) < 1e-9 && Math.abs(fwd[1] - 1) < 1e-9, "yaw 0 forward = +Z");
        double[] back = CombatMath.dodgeVector(0, 0);
        check(Math.abs(back[1] + 1) < 1e-9, "no key = back-step");
        double[] left = CombatMath.dodgeVector(0, CombatMath.LEFT);
        check(Math.abs(left[0] - 1) < 1e-9, "yaw 0 left = +X (vanilla input vector)");
        double[] w = CombatMath.dodgeVector(90, CombatMath.FORWARD);
        check(Math.abs(w[0] + 1) < 1e-9, "yaw 90 forward = -X");
        double[] diag = CombatMath.dodgeVector(0, CombatMath.FORWARD | CombatMath.RIGHT);
        check(Math.abs(Math.hypot(diag[0], diag[1]) - 1) < 1e-9, "diagonal normalised");
        double[] cancel = CombatMath.dodgeVector(0, CombatMath.LEFT | CombatMath.RIGHT);
        check(Math.abs(cancel[1] + 1) < 1e-9, "opposite keys cancel to back-step");
        check(CombatMath.inCone(0, 0, 1, 0.5, 0, 1, 60), "inside cone");
        check(!CombatMath.inCone(0, 0, 1, 1, 0, -0.1, 60), "behind not in cone");
        check(CombatMath.distanceToBox(0, 0, 0, 1, -1, -1, 2, 1, 1) == 1, "box distance");
        check(CombatMath.distanceToBox(1.5, 0, 0, 1, -1, -1, 2, 1, 1) == 0, "inside box");
    }

    private static void damageRules() {
        Hit melee = new Hit(true, false, true, false, false, false);
        Hit explosion = new Hit(true, false, true, true, false, false); // ignited creeper: direct = causing = creeper
        Hit arrow = new Hit(true, false, false, false, true, false);
        Hit indirect = new Hit(true, false, false, false, false, false);
        Hit pvp = new Hit(true, true, true, false, false, false);
        Hit bypass = new Hit(true, false, true, false, false, true);
        Hit noAttacker = new Hit(false, false, false, false, false, false);
        check(DamageRules.cancelStaggeredHit(melee, true), "staggered mob melee is cancelled");
        check(!DamageRules.cancelStaggeredHit(melee, false), "unstaggered mob melee lands");
        check(!DamageRules.cancelStaggeredHit(explosion, true), "staggered creeper explosion still lands");
        check(!DamageRules.cancelStaggeredHit(arrow, true), "staggered skeleton's arrow still lands");
        check(!DamageRules.cancelStaggeredHit(indirect, true), "damage merely caused by a staggered mob lands");
        check(!DamageRules.cancelStaggeredHit(pvp, true), "player attackers are never cancelled here");
        check(!DamageRules.cancelStaggeredHit(noAttacker, true), "no attacker, no cancel");

        check(DamageRules.parryable(melee, false, 2, true), "frontal close melee is parryable");
        check(!DamageRules.parryable(melee, false, 2, false), "a blow from behind is not parryable");
        check(!DamageRules.parryable(melee, false, 4.5, true), "too far is not parryable");
        check(!DamageRules.parryable(explosion, false, 2, true), "explosions are not parryable");
        check(!DamageRules.parryable(arrow, false, 2, true), "projectiles are not parryable");
        check(!DamageRules.parryable(bypass, false, 2, true), "shield-bypassing damage is not parryable");
        check(!DamageRules.parryable(pvp, false, 2, true) && DamageRules.parryable(pvp, true, 2, true), "PvP rule");

        // vanilla isDamageSourceBlocked: yaw 0 looks to +Z; a source in the front half is blocked
        check(DamageRules.frontal(0f, 0, 0, 0, 2), "source straight ahead is frontal");
        check(DamageRules.frontal(0f, 0, 0, 1.9, 0.1), "source at the side, slightly ahead is frontal");
        check(!DamageRules.frontal(0f, 0, 0, 2, -0.1), "source at the side, slightly behind is not");
        check(!DamageRules.frontal(0f, 0, 0, 0, -2), "source behind is not frontal");
        check(!DamageRules.frontal(0f, 0, 0, 0, 0), "source on the defender is not frontal (vanilla zero vector)");
        check(DamageRules.frontal(90f, 0, 0, -2, 0), "yaw 90 looks to -X");
        check(!DamageRules.frontal(90f, 0, 0, 2, 0), "yaw 90: +X is behind");
        check(DamageRules.frontal(-90f, 5, 5, 7, 5.5), "yaw -90 looks to +X, any defender position");

        // heavy sweep: reach to the box, height, cone, line of sight
        check(DamageRules.sweepHits(2.5, 3, 0, 0, 1, 1, 2, true), "sweep victim in front");
        check(!DamageRules.sweepHits(2.5, 3, 0, 0, 1, 1, 2, false), "no sweep through a wall");
        check(!DamageRules.sweepHits(3.2, 3, 0, 0, 1, 1, 2, true), "no sweep beyond reach");
        check(!DamageRules.sweepHits(2.5, 3, 1.5, 0, 1, 1, 2, true), "no sweep a floor up");
        check(!DamageRules.sweepHits(2.5, 3, -1.5, 0, 1, 1, 2, true), "no sweep a floor down");
        check(!DamageRules.sweepHits(2.5, 3, 0, 0, 1, 2, -0.5, true), "no sweep behind");
    }

    /** The hip throw arc: vanilla air rules, landing behind the player for every facing and opponent position. */
    private static void throwArc() {
        MoveSpec th = defaults().get(Move.THROW);
        MoveSpec gr = defaults().get(Move.GRAB);
        check(gr.active() == 6, "the grab pins for about 6 ticks");
        check(th.lift() == 0.55f && th.x("behind", 0) == 2f && th.reaction() == Reaction.KNOCKDOWN && th.stagger() == 30,
                "throw numbers from the data file");
        int air = ThrowArc.airTicks(th.lift());
        check(air >= 13 && air <= 16, "air time of vy 0.55 is about 14 ticks: " + air);
        check(ThrowArc.apex(th.lift()) > 1.5 && ThrowArc.apex(th.lift()) < 2.5, "apex " + ThrowArc.apex(th.lift()));
        check(Math.abs(ThrowArc.height(th.lift(), air + 1)) < 1.0, "flight ends near the launch height");
        // hand-computed vanilla step: tick 1 moves by vy, then vy = (vy - 0.08) * 0.98
        check(Math.abs(ThrowArc.height(0.55, 1) - 0.55) < 1e-9 && Math.abs(ThrowArc.height(0.55, 2) - (0.55 + 0.47 * 0.98)) < 1e-9,
                "vertical motion follows (vy - 0.08) * 0.98");
        check(Math.abs(ThrowArc.travelled(0.4, 2) - (0.4 + 0.4 * 0.91)) < 1e-9, "horizontal motion decays by 0.91 per tick");
        for (int yaw = -180; yaw <= 180; yaw += 15) {
            double[] fwd = {-Math.sin(Math.toRadians(yaw)), Math.cos(Math.toRadians(yaw))};
            for (double ahead : new double[] {0.6, 1.2, 2.0}) {
                for (double side : new double[] {-0.8, 0, 0.8}) {
                    double px = 10;
                    double pz = -4;
                    double mx = px + fwd[0] * ahead + fwd[1] * side;
                    double mz = pz + fwd[1] * ahead - fwd[0] * side;
                    ThrowArc.Plan p = ThrowArc.plan(mx, mz, px, pz, yaw, 2.0, th.lift(), th.knockback(), 0);
                    double dot = (p.landX() - px) * fwd[0] + (p.landZ() - pz) * fwd[1];
                    check(dot < -0.5, "landing is behind the player (dot " + dot + ") yaw " + yaw + " ahead " + ahead + " side " + side);
                    check(Math.hypot(p.vx(), p.vz()) <= th.knockback() + 1e-9, "horizontal speed is capped");
                    check(Math.abs(p.vy() - th.lift()) < 1e-9 && p.airTicks() == air, "launch uses the data lift");
                    double[] off = ThrowArc.offset(p, p.airTicks());
                    check(Math.abs(mx + off[0] - p.landX()) < 1e-6 && Math.abs(mz + off[2] - p.landZ()) < 1e-6,
                            "sampled arc ends at the predicted landing");
                }
            }
        }
        // the standard case (opponent 1.2 in front) lands very close to 2 blocks behind and needs about 0.4 per tick
        ThrowArc.Plan std = ThrowArc.plan(0, 1.2, 0, 0, 0, 2.0, 0.55, 0.6, 0);
        check(Math.abs(std.landZ() + 2.0) < 0.05 && Math.abs(Math.hypot(std.vx(), std.vz()) - 0.4) < 0.1,
                "standard throw: lands " + std.landZ() + " horizontal " + Math.hypot(std.vx(), std.vz()));
        // hoisted opponent: falls further, the plan still lands on the target
        ThrowArc.Plan hoisted = ThrowArc.plan(0, 0.5, 0, 0, 0, 2.0, 0.55, 0.6, 1.0);
        check(hoisted.airTicks() > ThrowArc.airTicks(0.55) && hoisted.landZ() < -1.5, "a hoisted opponent still lands behind");
    }

    /** The visible reaction: angle curves (bounds, continuity, ease in/out), client bookkeeping and the switches. */
    private static void reactionPose() {
        int total = defaults().reactionTicks(Reaction.KNOCKDOWN);
        check(ReactionPose.knockdownAngle(0, total) == 0f && ReactionPose.knockdownAngle(total, total) == 0f,
                "knockdown starts and ends upright");
        check(ReactionPose.knockdownAngle(ReactionPose.EASE_IN, total) == ReactionPose.DOWN_DEGREES
                && ReactionPose.knockdownAngle(total / 2f, total) == ReactionPose.DOWN_DEGREES, "knockdown holds lying down");
        check(ReactionPose.knockdownAngle(total - ReactionPose.EASE_OUT, total) == ReactionPose.DOWN_DEGREES,
                "knockdown gets up over the last " + ReactionPose.EASE_OUT + " ticks");
        float prev = 0f;
        float maxStep = 0f;
        for (int i = 1; i <= total * 20; i++) {
            float a = ReactionPose.knockdownAngle(i / 20f, total);
            check(a >= 0f && a <= ReactionPose.DOWN_DEGREES, "knockdown angle in range");
            maxStep = Math.max(maxStep, Math.abs(a - prev));
            prev = a;
        }
        check(maxStep <= 6f, "knockdown angle is continuous (max step per 1/20 tick " + maxStep + " degrees)");
        check(ReactionPose.knockdownAngle(1f, 3) > 0f && ReactionPose.knockdownAngle(1.5f, 3) <= ReactionPose.DOWN_DEGREES,
                "very short knockdowns still ease");
        check(ReactionPose.knockdownAngle(5, 0) == 0f && ReactionPose.knockdownAngle(-1, 30) == 0f, "no angle without a duration");
        for (Reaction r : new Reaction[] {Reaction.STUMBLE, Reaction.STUN}) {
            int t = defaults().reactionTicks(r);
            float peak = 0f;
            for (int i = 0; i <= t * 20; i++) {
                float roll = ReactionPose.swayRoll(r, i / 20f, t);
                check(Math.abs(roll) <= 7.001f, "sway is small: " + r);
                peak = Math.max(peak, Math.abs(roll));
            }
            check(peak > 1.5f, "sway is visible: " + r + " " + peak);
            check(Math.abs(ReactionPose.swayRoll(r, t - 0.01f, t)) < 0.3f, "sway ends calmly: " + r);
        }
        check(ReactionPose.swayRoll(Reaction.KNOCKDOWN, 5, 30) == 0f && ReactionPose.swayRoll(Reaction.NONE, 5, 30) == 0f,
                "knockdown does not sway");

        ReactionPlayback pb = new ReactionPlayback();
        pb.start(5, Reaction.KNOCKDOWN, 30, 100f, 1);
        check(pb.poseAt(5, 99f).downDegrees() == 0f, "age before the start: upright, entry kept");
        check(pb.poseAt(5, 112f).downDegrees() == ReactionPose.DOWN_DEGREES && pb.has(5), "lying down mid-reaction");
        check(pb.poseAt(5, 130f) == null && !pb.has(5), "entry ends with its duration");
        pb.start(6, Reaction.STUN, 15, 0f, 1);
        // hit again while lying down: the same curve goes on, only its end moves (no new ease-in)
        ReactionPlayback again = new ReactionPlayback();
        again.start(1, Reaction.KNOCKDOWN, 30, 100f, 1);
        float mid = again.poseAt(1, 112f).downDegrees();
        again.start(1, Reaction.KNOCKDOWN, 30, 112f, 13);
        check(again.poseAt(1, 112f).downDegrees() == mid && mid == ReactionPose.DOWN_DEGREES, "a second knockdown does not restart the ease-in");
        check(again.has(1) && again.poseAt(1, 135f) != null && again.poseAt(1, 135f).downDegrees() == ReactionPose.DOWN_DEGREES,
                "the second knockdown lengthens the first (42 ticks in all)");
        check(again.poseAt(1, 142.5f) == null, "and ends after the extended duration");
        again.start(2, Reaction.STUN, 15, 0f, 1);
        again.start(2, Reaction.KNOCKDOWN, 30, 5f, 6);
        check(again.poseAt(2, 6f).downDegrees() < ReactionPose.DOWN_DEGREES, "another kind starts its own curve");
        check(pb.poseAt(6, 3f).downDegrees() == 0f, "stun does not lie down");
        pb.start(6, Reaction.NONE, 0, 4f, 2);
        check(!pb.has(6), "NONE ends the reaction at once");
        pb.start(7, Reaction.KNOCKDOWN, 30, 0f, 10);
        pb.prune(10 + 30 + ReactionPlayback.GRACE);
        check(pb.has(7), "prune keeps an entry inside its time");
        pb.prune(11 + 30 + ReactionPlayback.GRACE);
        check(!pb.has(7), "prune drops a reaction nobody rendered (lost end message, unloaded entity)");

        check(CombatConfig.DEFAULTS.protectFriendly(), "friendly targets are protected by default");
        Properties friendly = new Properties();
        friendly.setProperty("targets.protect_friendly", "false");
        check(!CombatConfig.parse(friendly).protectFriendly(), "protect_friendly switch");
        Properties off = new Properties();
        off.setProperty("reactions.knockdown", "false");
        off.setProperty("animation.reactions", "false");
        CombatConfig cfg = CombatConfig.parse(off);
        check(!cfg.reactionEnabled(Reaction.KNOCKDOWN) && cfg.reactionEnabled(Reaction.STUN) && !cfg.animReactions(),
                "reaction switches");
        Properties master = new Properties();
        master.setProperty("enabled", "false");
        for (Reaction r : CombatConfig.REACTIONS) {
            check(!CombatConfig.parse(master).reactionEnabled(r), "master switch disables the reaction " + r);
            check(CombatConfig.DEFAULTS.reactionEnabled(r), "reactions are on by default " + r);
        }
        String client = null;
        try {
            client = Files.readString(Path.of("src/main/java/io/github/codingjona/jonacraft/combat/client/mixin/LivingEntityRendererMixin.java"));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        check(client.contains("require = 0") && client.contains("setupRotations(Lnet/minecraft/world/entity/LivingEntity;"),
                "renderer mixin cannot stop the game and targets setupRotations");
    }

    /** Reaction kinds, durations from the data file, priority and the "never stays frozen" bookkeeping. */
    private static void reactions() {
        MoveCatalog c = defaults();
        check(c.reactionTicks(Reaction.STUMBLE) == 12 && c.reactionTicks(Reaction.STUN) == 15
                && c.reactionTicks(Reaction.KNOCKDOWN) == 30, "reaction durations come from the data file");
        for (Reaction r : Reaction.values()) {
            if (r != Reaction.NONE) {
                check(c.reactionSlow(r) > 0 && c.reactionSlow(r) <= 1, "reaction slows the mob: " + r);
                check(r.cancelsAttacks() && r.disablesMove() && r.disablesLook(), "every reaction stops moving and looking: " + r);
            }
        }
        check(!Reaction.STUMBLE.disablesJump() && Reaction.STUN.disablesJump() && Reaction.KNOCKDOWN.disablesJump(),
                "stumble may jump, stun and knockdown may not");
        check(Reaction.KNOCKDOWN.renderDown() && !Reaction.STUN.renderDown() && !Reaction.STUMBLE.renderDown(),
                "only knockdown lies down");
        check(Reaction.KNOCKDOWN.priority() > Reaction.STUN.priority() && Reaction.STUN.priority() > Reaction.STUMBLE.priority()
                && Reaction.STUMBLE.priority() > Reaction.NONE.priority(), "priority knockdown > stun > stumble");
        Properties o = new Properties();
        o.setProperty("move.reaction.stun.ticks", "20");
        o.setProperty("move.reaction.stumble.slow", "nope");
        MoveCatalog t = MoveCatalog.parse(MoveCatalog.bundledDefaults(), o);
        check(t.reactionTicks(Reaction.STUN) == 20 && t.reactionSlow(Reaction.STUMBLE) == 0.6f, "reaction overrides, bad value keeps data");

        ReactionBook book = new ReactionBook();
        UUID id = UUID.randomUUID();
        check(book.apply(id, Reaction.STUMBLE, 100, 12) == Outcome.STARTED && book.current(id, 111) == Reaction.STUMBLE,
                "stumble starts");
        check(book.current(id, 112) == Reaction.NONE, "stumble is over exactly after 12 ticks");
        check(book.apply(id, Reaction.STUN, 105, 15) == Outcome.REPLACED && book.current(id, 106) == Reaction.STUN,
                "stun replaces stumble");
        check(book.entry(id).until() == 120, "replacing never shortens the end tick (stun 105+15)");
        check(book.apply(id, Reaction.STUMBLE, 106, 12) == Outcome.IGNORED && book.current(id, 106) == Reaction.STUN,
                "stumble cannot replace a running stun");
        check(book.apply(id, Reaction.KNOCKDOWN, 107, 30) == Outcome.REPLACED && book.current(id, 108) == Reaction.KNOCKDOWN,
                "knockdown replaces stun");
        check(book.apply(id, Reaction.STUN, 108, 15) == Outcome.IGNORED, "stun cannot replace knockdown");
        check(book.apply(id, Reaction.KNOCKDOWN, 120, 30) == Outcome.EXTENDED && book.entry(id).until() == 150,
                "same kind extends to the later end");
        check(book.apply(id, Reaction.NONE, 120, 30) == Outcome.IGNORED && book.apply(id, Reaction.STUN, 120, 0) == Outcome.IGNORED,
                "empty requests change nothing");
        // never frozen: every booked reaction is reported expired once its end tick has passed
        check(book.expired(149).isEmpty() && book.expired(150).size() == 1, "expiry list reports the entry at its end tick");
        book.remove(id);
        check(book.size() == 0 && book.current(id, 0) == Reaction.NONE, "removed entry is gone");
        UUID late = UUID.randomUUID();
        book.apply(late, Reaction.STUN, 0, 10_000);
        check(book.entry(late).until() == ReactionBook.MAX_TICKS, "durations are capped at " + ReactionBook.MAX_TICKS);
        book.apply(late, Reaction.STUN, 300, 15); // the old one ran out unnoticed: a new one starts cleanly
        check(book.entry(late).start() == 300 || book.entry(late).until() >= 315, "an overdue entry does not block a new one");
        for (int i = 0; i < 1000; i++) {
            UUID u = UUID.randomUUID();
            book.apply(u, Reaction.byOrdinal(1 + i % 3), i, 1 + i % 40);
        }
        int left = book.size();
        for (UUID u : book.expired(5000)) {
            book.remove(u);
        }
        check(book.size() == 0 && left > 900, "after the end tick nothing stays booked");
        // target-side immunity after a knockdown: stun and knockdown refused, stumble allowed, then it runs out
        UUID imm = UUID.randomUUID();
        check(!book.refuses(imm, Reaction.KNOCKDOWN, 0), "no immunity before a knockdown");
        book.grantImmunity(imm, 100);
        check(book.refuses(imm, Reaction.KNOCKDOWN, 99) && book.refuses(imm, Reaction.STUN, 99), "stun and knockdown refused while immune");
        check(!book.refuses(imm, Reaction.STUMBLE, 99), "a stumble is still allowed while immune");
        check(book.immune(imm, 50) && !book.immune(imm, 100), "immunity ends at its end tick");
        check(!book.refuses(imm, Reaction.KNOCKDOWN, 100) && book.immuneCount() == 0, "an expired immunity is swept");
        book.grantImmunity(imm, 200);
        book.grantImmunity(imm, 150);
        check(book.immuneUntil(imm) == 200, "a shorter grant does not shorten the immunity");
        book.pruneImmunity(300);
        check(book.immuneCount() == 0, "pruning drops expired immunity");
        book.grantImmunity(imm, 999);
        book.forgetImmunity(imm);
        check(!book.refuses(imm, Reaction.STUN, 0), "forgotten immunity is gone");
        check(MoveCatalog.parse(MoveCatalog.bundledDefaults(), null).reactionImmunity(Reaction.KNOCKDOWN) == 40,
                "knockdown immunity is 40 ticks in moves.properties");
    }

    /** Default keys: no collision with vanilla or Simple Voice Chat, no two combat bindings on one key, ids renamed. */
    private static void keys() throws IOException {
        int[] defaults = {KeyDefaults.DODGE, KeyDefaults.KICK, KeyDefaults.HEAVY, KeyDefaults.GRAB};
        String[] names = {"dodge", "kick", "heavy", "grab"};
        var blocked = KeyDefaults.blocked();
        check(blocked.containsKey((int) 'M') && blocked.containsKey((int) 'N')
                && blocked.containsKey((int) 'H') && blocked.containsKey((int) 'B')
                && blocked.containsKey(KeyDefaults.KEY_CAPS_LOCK), "blocked list holds the voice chat keys");
        check(blocked.containsKey((int) 'X') && blocked.containsKey((int) 'C') && blocked.containsKey((int) 'F'),
                "every vanilla key is blocked, the creative-only activators C and X too: one key press reaches one binding");
        for (int key : KeyDefaults.vanilla().keySet()) {
            for (int i = 0; i < defaults.length; i++) {
                check(defaults[i] != key, names[i] + " default sits on vanilla's " + KeyDefaults.vanilla().get(key));
            }
            check(!KeyDefaults.tolerated().containsKey(key), "a vanilla key is never a tolerated overlap");
        }
        check(KeyDefaults.tolerated().containsKey((int) 'V') && KeyDefaults.tolerated().containsKey((int) 'G')
                && KeyDefaults.tolerated().size() == 2, "only Simple Voice Chat's V and G are tolerated overlaps");
        for (int i = 0; i < defaults.length; i++) {
            check(KeyDefaults.inReach(defaults[i]), names[i] + " default " + defaults[i] + " is out of reach of the left hand on W A S D");
        }
        check(!KeyDefaults.inReach('U') && !KeyDefaults.inReach('I'), "U and I are out of reach");
        for (int i = 0; i < defaults.length; i++) {
            check(!blocked.containsKey(defaults[i]), names[i] + " default " + defaults[i] + " collides with "
                    + blocked.get(defaults[i]));
            for (int j = i + 1; j < defaults.length; j++) {
                check(defaults[i] != defaults[j], names[i] + " and " + names[j] + " share a default key");
            }
        }
        check(blocked.containsKey((int) 'Z') && blocked.containsKey((int) 'Y'),
                "Z and Y are blocked: they swap places on a QWERTZ keyboard, so label and position would disagree");
        check(KeyDefaults.KICK == 'V' && KeyDefaults.GRAB == 'G' && KeyDefaults.HEAVY == 'R'
                && KeyDefaults.DODGE == KeyDefaults.KEY_LEFT_ALT, "documented defaults");
        check(!KeyDefaults.KICK_ID.equals("key.jonacraft_combat.kick") && !KeyDefaults.GRAB_ID.equals("key.jonacraft_combat.grab")
                && !KeyDefaults.KICK_ID.equals("key.jonacraft_combat.kick2") && !KeyDefaults.GRAB_ID.equals("key.jonacraft_combat.grab2")
                && !KeyDefaults.KICK_ID.equals("key.jonacraft_combat.kick3") && !KeyDefaults.GRAB_ID.equals("key.jonacraft_combat.grab3")
                && !KeyDefaults.GRAB_ID.equals("key.jonacraft_combat.grab4"),
                "kick and grab ids are renamed again so options.txt cannot keep the old keys");
        Path lang = RES.resolve("assets/jonacraft_combat/lang");
        for (String f : new String[] {"en_us.json", "de_de.json"}) {
            Set<String> k = langKeys(lang.resolve(f));
            for (String id : new String[] {KeyDefaults.DODGE_ID, KeyDefaults.KICK_ID, KeyDefaults.HEAVY_ID, KeyDefaults.GRAB_ID}) {
                check(k.contains(id), f + " has a text for " + id);
            }
        }
    }

    /** Sound events: every event has a subtitle, every file exists and is documented, loudness data is listed. */
    private static void sounds() throws IOException {
        String json = Files.readString(RES.resolve("assets/jonacraft_combat/sounds.json"), StandardCharsets.UTF_8);
        String doc = Files.readString(Path.of("SOUND_SOURCES.md"), StandardCharsets.UTF_8);
        String java = Files.readString(Path.of("src/main/java/io/github/codingjona/jonacraft/combat/CombatSounds.java"),
                StandardCharsets.UTF_8);
        Matcher ev = Pattern.compile("\"(move\\.[a-z_]+)\"\\s*:\\s*\\{").matcher(json);
        int events = 0;
        while (ev.find()) {
            events++;
            check(java.contains("event(\"" + ev.group(1) + "\")"), "sound event is registered in CombatSounds: " + ev.group(1));
            check(json.contains("subtitles.jonacraft_combat." + ev.group(1)), "subtitle key for " + ev.group(1));
            check(Files.readString(RES.resolve("assets/jonacraft_combat/lang/en_us.json"), StandardCharsets.UTF_8)
                    .contains("subtitles.jonacraft_combat." + ev.group(1)), "subtitle text for " + ev.group(1));
        }
        check(events == 6, "six sound events: " + events);
        Matcher f = Pattern.compile("jonacraft_combat:move/([a-z0-9_]+)").matcher(json);
        int files = 0;
        while (f.find()) {
            files++;
            Path ogg = RES.resolve("assets/jonacraft_combat/sounds/move/" + f.group(1) + ".ogg");
            check(Files.exists(ogg) && Files.size(ogg) > 1000 && Files.size(ogg) < 100_000, "sound file exists and is small: " + ogg);
            check(doc.contains(f.group(1) + ".ogg"), "sound file is documented in SOUND_SOURCES.md: " + f.group(1));
        }
        check(files == 9, "nine sound files: " + files);
    }

    /** Keys of a flat lang JSON file (all keys are simple strings). */
    static Set<String> langKeys(Path file) throws IOException {
        String json = Files.readString(file, StandardCharsets.UTF_8);
        Set<String> keys = new TreeSet<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        while (m.find()) {
            check(!m.group(2).isBlank(), "lang value not blank: " + file.getFileName() + " " + m.group(1));
            check(keys.add(m.group(1)), "lang key unique: " + m.group(1));
        }
        return keys;
    }

    private static void resources() throws IOException {
        Path lang = RES.resolve("assets/jonacraft_combat/lang");
        Set<String> en = langKeys(lang.resolve("en_us.json"));
        Set<String> de = langKeys(lang.resolve("de_de.json"));
        // plus the settings screen: group name, master switch and one label per switchable move (CombatSettings)
        int settingsLabels = 2 + CombatConfig.SWITCHABLE.size();
        check(en.size() == 5 + 6 + settingsLabels, "en_us has the five key texts, six subtitles and the settings labels: " + en);
        check(en.equals(de), "en_us and de_de have identical keys: " + en + " vs " + de);
        sounds();
        String common = Files.readString(RES.resolve("jonacraft_combat.mixins.json"), StandardCharsets.UTF_8);
        check(common.contains("\"package\": \"io.github.codingjona.jonacraft.combat.mixin\"")
                && common.contains("PlayerAttackMixin") && !common.contains("\"client\""), "common mixin config");
        check(Files.readString(RES.resolve("fabric.mod.json"), StandardCharsets.UTF_8)
                .contains("\"jonacraft_combat.mixins.json\""), "common mixins registered");
        String mod = Files.readString(RES.resolve("fabric.mod.json"), StandardCharsets.UTF_8);
        check(mod.contains("\"id\": \"jonacraft_combat\""), "mod id");
        check(mod.contains("\"license\": \"MIT\"") && mod.contains("\"java\": \">=21\""), "license and java");
        check(mod.contains("\"environment\": \"client\""), "client mixins are client-only");
        String mixins = Files.readString(RES.resolve("jonacraft_combat.client.mixins.json"), StandardCharsets.UTF_8);
        check(mixins.contains("client.mixin") && mixins.contains("\"mixins\": []"), "mixin package is client-only");
        check(Files.exists(RES.resolve("data/jonacraft_combat/tags/entity_type/grab_immune.json")), "immune tag");
        Properties data = new Properties();
        try (Reader r = Files.newBufferedReader(RES.resolve("jonacraft_combat/moves.properties"), StandardCharsets.UTF_8)) {
            data.load(r);
        }
        for (String key : data.stringPropertyNames()) {
            String id = key.substring(0, key.indexOf('.'));
            if (id.equals("reaction")) {
                String r = key.substring("reaction.".length(), key.indexOf('.', "reaction.".length()));
                check(Reaction.byId(r) != Reaction.NONE, "reaction key names a reaction: " + key);
                continue;
            }
            check(Move.byId(id) != null, "data key names a move: " + key);
        }
        // the common package must not reference client classes
        try (var files = Files.walk(Path.of("src/main/java/io/github/codingjona/jonacraft/combat"))) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                // Compare with forward slashes so the check is the same on Windows.
                String path = f.toString().replace('\\', '/');
                if (path.contains("/client/")) {
                    continue;
                }
                String src = Files.readString(f, StandardCharsets.UTF_8);
                check(!src.contains("net.minecraft.client") && !src.contains(".client."), "no client import in " + f);
                if (path.contains("/logic/")) {
                    check(!src.contains("import net.minecraft") && !src.contains("import net.fabricmc"),
                            "logic is pure: " + f);
                }
            }
        }
    }
}
