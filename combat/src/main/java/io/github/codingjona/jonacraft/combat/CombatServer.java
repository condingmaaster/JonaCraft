package io.github.codingjona.jonacraft.combat;

import io.github.codingjona.jonacraft.combat.logic.CombatConfig;
import io.github.codingjona.jonacraft.combat.logic.CombatMath;
import io.github.codingjona.jonacraft.combat.logic.CombatState;
import io.github.codingjona.jonacraft.combat.logic.DamageRules;
import io.github.codingjona.jonacraft.combat.logic.Move;
import io.github.codingjona.jonacraft.combat.logic.MoveCatalog;
import io.github.codingjona.jonacraft.combat.logic.MoveSpec;
import io.github.codingjona.jonacraft.combat.logic.Reaction;
import io.github.codingjona.jonacraft.combat.logic.ThrowArc;
import io.github.codingjona.jonacraft.combat.logic.Reject;
import io.github.codingjona.jonacraft.combat.net.CombatPayloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-authoritative combat: per-player state, request validation, move effects, stagger, throws. */
public final class CombatServer {
    public static final TagKey<EntityType<?>> GRAB_IMMUNE = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(JonaCraftCombat.MOD_ID, "grab_immune"));
    static final ResourceLocation COMBO_MODIFIER = ResourceLocation.fromNamespaceAndPath(JonaCraftCombat.MOD_ID, "combo");
    static final ResourceLocation TACKLE_SLOW = ResourceLocation.fromNamespaceAndPath(JonaCraftCombat.MOD_ID, "tackle_slow");
    static final ResourceLocation CHARGE_SLOW = ResourceLocation.fromNamespaceAndPath(JonaCraftCombat.MOD_ID, "charge_slow");
    static final double CONE_DEGREES = 60;
    static final int MAX_REQUESTS_PER_TICK = 4;

    /** Per-actor data next to the pure state machine. */
    static final class Actor {
        final ServerPlayer player;
        final CombatState state;
        int dodgeKeys;
        int targetHint = -1;
        LivingEntity held;
        boolean shieldWas;
        long requestTick = Long.MIN_VALUE;
        int requestsThisTick;
        float lastSentStamina = -1;
        byte lastReject;
        boolean comboModifier;
        /** Consecutive ticks the player has been sprinting (the tackle needs a run-up). */
        int sprintTicks;
        boolean tackleSlow;

        Actor(ServerPlayer player, CombatState state) {
            this.player = player;
            this.state = state;
        }
    }

    record Thrown(LivingEntity target, ServerPlayer thrower, long start, float damage, int stagger) {}

    /** Debug evidence of the last hip throw: how it went ("ARC ..." or "SLAM ...") and where it landed. */
    static String lastThrow = "";
    static Vec3 lastLanding;
    static int arcThrows;
    static int slams;

    record Finisher(LivingEntity target, ServerPlayer attacker, float knockback, int stagger) {}

    static CombatConfig config = CombatConfig.DEFAULTS;
    static MoveCatalog catalog = MoveCatalog.parse(MoveCatalog.bundledDefaults(), null);

    private static final Map<UUID, Actor> ACTORS = new LinkedHashMap<>();
    private static final Map<UUID, Long> STAGGERED = new HashMap<>();
    private static final List<Thrown> THROWN = new ArrayList<>();
    /** Thrown mobs that just landed: fall damage on top of the throw's impact is cancelled until this tick. */
    private static final Map<UUID, Long> NO_FALL = new HashMap<>();
    /** Projectiles and fangs of a staggered mob that were refused at spawn (debug evidence). */
    static int refusedLaunches;
    static String lastRefused = "";
    /** Fall damage cancelled for thrown mobs (debug evidence). */
    static int fallCancelled;
    private static final List<Finisher> FINISHERS = new ArrayList<>();
    /** Fake actors registered by the debug command; every other FakePlayer is never kept as an actor. */
    private static final Set<UUID> DEBUG_ACTORS = new HashSet<>();
    /** Optional hooks into the wildlife module (set at init when it is loaded). */
    static WildlifeBridge wildlife = WildlifeBridge.OFF;
    static volatile StaminaBridge stamina = StaminaBridge.OFF;

    private CombatServer() {}

    static void configure(CombatConfig cfg, MoveCatalog cat) {
        config = cfg;
        catalog = cat;
        for (Actor a : ACTORS.values()) {
            a.state.reconfigure(cfg, cat);
        }
    }

    static Actor actor(ServerPlayer p) {
        Actor a = ACTORS.get(p.getUUID());
        if (a == null || a.player != p) {
            a = new Actor(p, new CombatState(config, catalog));
            ACTORS.put(p.getUUID(), a);
        }
        return a;
    }

    static CombatState stateOf(ServerPlayer p) {
        return actor(p).state;
    }

    static void forget(ServerPlayer p) {
        Actor a = ACTORS.remove(p.getUUID());
        if (a != null) {
            releaseHeld(a);
            removeModifiers(a);
        }
    }

    /** The actor lets go of its grabbed mob (the mob is no longer held by the reaction layer). */
    private static void releaseHeld(Actor a) {
        if (a.held != null) {
            Reactions.unhold(a.held);
            a.held = null;
        }
    }

    /**
     * Server stopping or stopped: every static list and map is emptied so entities of a closed (single-player) world
     * are never acted on in the next one. Reactions are released first by {@link Reactions#releaseAll}.
     */
    static void clearAll() {
        for (Actor a : ACTORS.values()) {
            releaseHeld(a);
            removeModifiers(a);
        }
        ACTORS.clear();
        DEBUG_ACTORS.clear();
        STAGGERED.clear();
        THROWN.clear();
        NO_FALL.clear();
        FINISHERS.clear();
    }

    static void reset(ServerPlayer p) {
        Actor a = actor(p);
        boolean posed = a.state.charging() || a.state.move() != Move.NONE;
        removeModifiers(a);
        a.state.reset();
        releaseHeld(a);
        a.lastSentStamina = -1;
        if (posed) {
            broadcast(p, Move.NONE, 0, (byte) 0); // viewers must not keep a charge or move pose
        }
    }

    private static boolean creative(ServerPlayer p) {
        return p.getAbilities().instabuild;
    }

    private static long now(ServerPlayer p) {
        return p.serverLevel().getGameTime();
    }

    // ------------------------------------------------------------------ requests

    /** Entry point for a client request (already on the server thread). Returns the outcome for tests/logging. */
    static Reject handle(ServerPlayer p, CombatPayloads.MoveRequest req) {
        if (!p.isAlive() || p.isSpectator() || p.isSleeping() || !config.enabled()) {
            return Reject.DISABLED;
        }
        Actor a = actor(p);
        long now = now(p);
        if (a.requestTick != now) {
            a.requestTick = now;
            a.requestsThisTick = 0;
        }
        if (++a.requestsThisTick > MAX_REQUESTS_PER_TICK) {
            return Reject.BUSY;
        }
        CombatState s = a.state;
        boolean creative = creative(p);
        boolean unarmed = p.getMainHandItem().isEmpty();
        a.targetHint = req.targetHint();
        Reject r;
        switch (req.action()) {
            case CombatPayloads.MoveRequest.DODGE -> {
                boolean ok = !p.isFallFlying() && !p.isPassenger() && !p.isInWater();
                a.dodgeKeys = req.arg() & 15;
                r = s.request(Move.DODGE, now, creative, ok);
            }
            case CombatPayloads.MoveRequest.KICK -> {
                if (s.move() == Move.GRAB && s.phase(now) == CombatState.Phase.ACTIVE) {
                    r = s.request(Move.TAKEDOWN, now, creative, true);
                } else if (p.isSprinting() && !p.isPassenger() && !p.isInWater()
                        && a.sprintTicks >= catalog.get(Move.TACKLE).x("runup", 10) && config.moveEnabled(Move.TACKLE)) {
                    r = s.request(Move.TACKLE, now, creative, true); // kick key while running = tackle
                } else {
                    r = s.request(unarmed ? Move.ROUNDHOUSE : Move.KICK, now, creative, true);
                }
            }
            case CombatPayloads.MoveRequest.HEAVY_START -> {
                r = s.startCharge(now, creative);
                if (r == Reject.OK) {
                    AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
                    if (speed != null && !speed.hasModifier(CHARGE_SLOW)) {
                        speed.addTransientModifier(new AttributeModifier(CHARGE_SLOW, -0.4,
                                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                    }
                    broadcast(p, Move.HEAVY, 0, variant(p));
                }
            }
            case CombatPayloads.MoveRequest.HEAVY_RELEASE -> {
                removeChargeSlow(p);
                r = s.releaseCharge(now, creative, p.getAttackStrengthScale(0.5f));
                if (r != Reject.OK) {
                    broadcast(p, Move.NONE, 0, (byte) 0);
                }
            }
            case CombatPayloads.MoveRequest.GRAB -> {
                if (s.move() == Move.GRAB && s.phase(now) == CombatState.Phase.ACTIVE) {
                    r = s.request(Move.THROW, now, creative, true);
                } else if (!unarmed) {
                    r = Reject.WRONG_WEAPON;
                } else if (s.phase(now) != CombatState.Phase.IDLE) {
                    r = Reject.BUSY;
                } else {
                    LivingEntity t = findTarget(p, catalog.get(Move.GRAB).reach(), a.targetHint, true);
                    if (t == null) {
                        r = Reject.NO_TARGET;
                    } else {
                        r = s.request(Move.GRAB, now, creative, true);
                        if (r == Reject.OK) {
                            a.held = t;
                        }
                    }
                }
            }
            default -> r = Reject.DISABLED;
        }
        if (r == Reject.OK) {
            Move m = s.move();
            if (s.phase(now) != CombatState.Phase.CHARGING && m != Move.NONE) {
                broadcast(p, m, s.currentTotal(), variant(p));
                Move fired = s.pollActivation(now);
                if (fired != Move.NONE) {
                    perform(a, fired, now);
                }
            }
        }
        a.lastReject = (byte) r.ordinal();
        sendStamina(a, true);
        return r;
    }

    // ------------------------------------------------------------------ tick

    static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            actor(p);
        }
        Iterator<Actor> it = ACTORS.values().iterator();
        while (it.hasNext()) {
            Actor a = it.next();
            ServerPlayer p = a.player;
            boolean debug = DEBUG_ACTORS.contains(p.getUUID());
            if (!debug && (p.isRemoved() || p instanceof FakePlayer)) {
                removeModifiers(a);
                it.remove();
                continue;
            }
            removeComboModifier(a); // fallback; normally removed right after the attack (afterAttack)
            long now = now(p);
            a.sprintTicks = p.isSprinting() ? (p.onGround() ? a.sprintTicks + 1 : a.sprintTicks) : 0;
            if (a.tackleSlow && a.state.move() != Move.TACKLE) {
                removeTackleSlow(p);
                a.tackleSlow = false;
            }
            pollShield(a, now);
            float regen = 1f;
            if (p.isSprinting()) {
                regen *= 0.5f;
            }
            if (a.shieldWas) {
                regen *= 0.5f;
            }
            int food = p.getFoodData().getFoodLevel();
            if (food <= 6) {
                regen *= 0.5f;
            }
            float maxFactor = food == 0 ? 0.5f : 1f;
            // Optional modifier from another module via Core (exactly 1 when absent).
            regen *= stamina.regenFactor(p);
            maxFactor *= stamina.maxFactor(p);
            Move before = a.state.move();
            boolean wasCharging = a.state.charging();
            if (wasCharging && (!p.isAlive() || p.isSpectator() || !config.enabled())) {
                a.state.cancelCharge(); // died or left play while charging: no release will come
            }
            Move fired = a.state.tick(now, regen, maxFactor, creative(p));
            if (wasCharging && !a.state.charging()) {
                broadcast(p, Move.NONE, 0, (byte) 0); // charge ended without release (timeout, death)
            }
            if (a.state.autoThrown()) {
                broadcast(p, Move.THROW, a.state.currentTotal(), variant(p));
            }
            if (fired != Move.NONE) {
                perform(a, fired, now);
            }
            if (!a.state.charging()) {
                removeChargeSlow(p);
            }
            holdGrabbed(a, now);
            if (before != Move.NONE && a.state.move() == Move.NONE && a.held != null) {
                releaseHeld(a); // grab recovered without a throw
            }
            sendStamina(a, false);
        }
        tickThrown(server);
        for (Finisher f : FINISHERS) {
            if (f.target.isAlive() && f.target.distanceTo(f.attacker) < 6) {
                push(f.attacker, f.target, f.knockback);
                stagger(f.target, f.stagger, f.attacker.serverLevel().getGameTime());
            }
        }
        FINISHERS.clear();
        if (server.getTickCount() % 100 == 0) {
            long t = server.overworld().getGameTime();
            STAGGERED.values().removeIf(until -> until < t - 200);
        }
    }

    private static void pollShield(Actor a, long now) {
        ServerPlayer p = a.player;
        ItemStack use = p.getUseItem();
        boolean shield = p.isUsingItem() && !use.isEmpty() && use.getItem().getUseAnimation(use) == UseAnim.BLOCK;
        if (shield && !a.shieldWas) {
            a.state.shieldRaised(now - p.getTicksUsingItem());
        } else if (!shield && a.shieldWas) {
            a.state.shieldLowered(now, creative(p));
        }
        a.shieldWas = shield;
    }

    /**
     * Keeps the grabbed mob in the player's hands: in front during the grab, hoisted up beside the shoulder during
     * the wind-up of the throw. Only velocity is used (no teleport, no passenger): the mob is pulled towards the
     * hold point and the reaction layer keeps it from walking, looking or attacking.
     */
    private static void holdGrabbed(Actor a, long now) {
        LivingEntity t = a.held;
        Move m = a.state.move();
        if (t == null || (m != Move.GRAB && m != Move.THROW && m != Move.TAKEDOWN)) {
            return;
        }
        if (!t.isAlive() || t.level() != a.player.level() || t.distanceTo(a.player) > 4) {
            releaseHeld(a);
            return;
        }
        CombatState.Phase ph = a.state.phase(now);
        boolean pin = (m == Move.GRAB && ph == CombatState.Phase.ACTIVE)
                || (m != Move.GRAB && ph == CombatState.Phase.WINDUP);
        if (!pin) {
            return;
        }
        Vec3 look = a.player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : flat.normalize();
        boolean hoist = m == Move.THROW;
        double ahead = hoist ? 0.5 : 1.2;
        Vec3 hold = a.player.position().add(flat.x * ahead, hoist ? 1.0 : 0.1, flat.z * ahead);
        Vec3 pull = hold.subtract(t.position()).scale(0.5);
        t.setDeltaMovement(pull.x, Math.max(-0.3, Math.min(0.35, pull.y)), pull.z);
        t.hurtMarked = true;
        Reactions.hold(t, now);
    }

    private static void tickThrown(MinecraftServer server) {
        Iterator<Thrown> it = THROWN.iterator();
        while (it.hasNext()) {
            Thrown th = it.next();
            LivingEntity t = th.target;
            long now = t.level().getGameTime();
            long age = now - th.start;
            if (!t.isAlive() || t.isRemoved() || age > 60) {
                NO_FALL.put(t.getUUID(), now + 3);
                it.remove();
                continue;
            }
            if (age >= 4 && (t.onGround() || t.isInWater())) {
                NO_FALL.put(t.getUUID(), now + 3); // the impact is the damage: no fall damage on top of it
                t.resetFallDistance();
                DamageSource src = t.damageSources().playerAttack(th.thrower);
                hurtQuiet(t, src, th.damage);
                if (t.isAlive()) {
                    t.setDeltaMovement(Vec3.ZERO); // the impact is the end of the throw, hurt() must not move it again
                    t.hurtMarked = true;
                    Reactions.apply(t, Reaction.KNOCKDOWN, th.stagger, now);
                }
                lastLanding = t.position();
                JonaCraftCombat.LOG.debug("[jonacraft_combat] throw landed: {} at {} age {}", t.getType(), t.position(), age);
                it.remove();
            }
        }
    }

    // ------------------------------------------------------------------ effects

    private static void perform(Actor a, Move m, long now) {
        ServerPlayer p = a.player;
        MoveSpec spec = catalog.get(m);
        if (!creative(p) && spec.exhaustion() > 0) {
            p.causeFoodExhaustion(spec.exhaustion());
        }
        switch (m) {
            case DODGE -> {
                double[] dir = CombatMath.dodgeVector(p.getYRot(), a.dodgeKeys);
                double speed = spec.knockback();
                p.setDeltaMovement(dir[0] * speed, 0.1, dir[1] * speed);
                p.hurtMarked = true;
                sound(p, SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.6f, 1.6f);
            }
            case KICK, ROUNDHOUSE -> {
                LivingEntity t = findTarget(p, spec.reach(), a.targetHint, false);
                if (t != null) {
                    float dmg = spec.damage() * a.state.consumeCounter(now);
                    hurtQuiet(t, p.damageSources().playerAttack(p), dmg);
                    push(p, t, spec.knockback());
                    turnAway(p, t, spec.turn());
                    react(t, spec, now);
                    CombatFx.sound(t, CombatSounds.KICK_HIT, 1f, m == Move.KICK ? 1.0f : 0.85f);
                }
                CombatFx.sound(p, CombatSounds.KICK_SWING, 0.8f, m == Move.KICK ? 1.1f : 0.9f);
                CombatFx.kickArc(p);
            }
            case HEAVY -> heavy(a, spec, now);
            case TACKLE -> tackle(a, spec, now);
            case GRAB -> {
                LivingEntity t = a.held;
                if (t == null || !grabbable(p, t) || !t.isAlive()
                        || reachTo(p, t) > spec.reach() + 0.5) {
                    releaseHeld(a);
                    sound(p, SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.6f, 1.2f);
                } else {
                    Reactions.hold(t, now);
                    sound(p, SoundEvents.PLAYER_ATTACK_WEAK, 0.8f, 0.8f);
                }
            }
            case THROW -> {
                LivingEntity t = a.held;
                releaseHeld(a);
                if (t != null && t.isAlive()) {
                    hipThrow(p, t, spec, a.state.consumeCounter(now), now);
                }
            }
            case TAKEDOWN -> {
                LivingEntity t = a.held;
                releaseHeld(a);
                if (t != null && t.isAlive()) {
                    slam(p, t, spec, spec.damage() * a.state.consumeCounter(now), now);
                }
            }
            default -> {
            }
        }
    }

    private static void heavy(Actor a, MoveSpec spec, long now) {
        ServerPlayer p = a.player;
        ItemStack weapon = p.getMainHandItem();
        boolean unarmed = weapon.isEmpty();
        boolean sword = weapon.is(ItemTags.SWORDS);
        boolean axe = weapon.is(ItemTags.AXES);
        float mult = a.state.heavyMultiplier(unarmed) * a.state.consumeCounter(now);
        LivingEntity t = findTarget(p, spec.reach(), a.targetHint, false);
        boolean full = a.state.chargeFraction() >= 0.999f;
        if (t != null) {
            DamageSource src = p.damageSources().playerAttack(p);
            float base = attackDamage(p, t, src);
            hurtQuiet(t, src, base * mult);
            push(p, t, spec.knockback()); // the total moderate knockback: hurt()'s own 0.4 is cancelled
            if (full || unarmed) {
                int ticks = unarmed ? Math.round(spec.x("unarmed_stun", spec.stagger())) : spec.stagger();
                Reactions.apply(t, spec.reaction(), ticks, now);
            }
            if (!t.getType().is(GRAB_IMMUNE) && !(t instanceof Player && !config.pvp())) {
                Reactions.breakArmor(t, spec.x("armor_cut", 0.5f), Math.round(spec.x("armor_ticks", 100)), now);
                wearArmor(t, Math.round(spec.x("armor_wear", 6) * (0.4f + 0.6f * a.state.chargeFraction())));
            }
            if (t instanceof Player victim && config.pvp() && victim.isBlocking()) {
                victim.disableShield(); // any weapon (or fist) knocks a raised shield down in PvP
            }
            CombatFx.sparks(t, a.state.chargeFraction());
            CombatFx.sound(t, CombatSounds.HEAVY_HIT, 1f, 0.95f + 0.1f * a.state.chargeFraction());
        } else {
            CombatFx.sound(p, CombatSounds.KICK_SWING, 1f, 0.6f);
        }
        if (sword) {
            float sweep = config.sweepFraction();
            DamageSource src = p.damageSources().playerAttack(p);
            Vec3 look = p.getLookAngle();
            for (LivingEntity o : candidates(p, spec.reach())) {
                if (o == t || !DamageRules.sweepHits(reachTo(p, o), spec.reach(), o.getY() - p.getY(), look.x, look.z,
                        o.getX() - p.getX(), o.getZ() - p.getZ(), p.hasLineOfSight(o))) {
                    continue;
                }
                hurtQuiet(o, src, attackDamage(p, o, src) * a.state.heavyMultiplier(false) * sweep);
                push(p, o, 0.6f);
            }
            if (p.level() instanceof ServerLevel sl) {
                Vec3 l = p.getLookAngle();
                sl.sendParticles(ParticleTypes.SWEEP_ATTACK, p.getX() + l.x, p.getY(0.5), p.getZ() + l.z, 1, 0, 0, 0, 0);
            }
            sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1f, 1f);
        }
        p.resetAttackStrengthTicker();
    }

    /**
     * The hip throw: the opponent flies in an arc over the hip and lands behind the player (see {@link ThrowArc}).
     * Before launching the arc is sampled for collisions and the landing chunk checked; if anything blocks it
     * (a low ceiling, a wall, an unloaded chunk, the world border) the opponent is slammed down in place instead.
     */
    private static void hipThrow(ServerPlayer p, LivingEntity t, MoveSpec spec, float counter, long now) {
        float damage = spec.damage() * counter;
        double drop = Math.max(0, Math.min(1.5, t.getY() - p.getY()));
        ThrowArc.Plan plan = ThrowArc.plan(t.getX(), t.getZ(), p.getX(), p.getZ(), p.getYRot(),
                spec.x("behind", 2f), spec.lift(), spec.knockback(), drop);
        String blocked = arcBlocked(p.level(), t, plan, Math.round(spec.x("samples", 6)));
        if (blocked != null) {
            slams++;
            lastThrow = "SLAM (" + blocked + ")";
            MoveSpec down = catalog.get(Move.TAKEDOWN); // a blocked throw is a takedown, with the takedown's damage
            slam(p, t, down, down.damage() * counter, now);
            return;
        }
        arcThrows++;
        lastThrow = String.format(java.util.Locale.ROOT, "ARC v=(%.3f, %.3f, %.3f) air=%d ticks apex=%.2f predicted landing=(%.2f, %.2f)",
                plan.vx(), plan.vy(), plan.vz(), plan.airTicks(), plan.apex(), plan.landX(), plan.landZ());
        t.setDeltaMovement(plan.vx(), plan.vy(), plan.vz());
        t.setOnGround(false);
        t.resetFallDistance();
        t.hurtMarked = true;
        Reactions.launched(t, now, plan.airTicks() + 6);
        Reactions.apply(t, Reaction.STUN, plan.airTicks() + 6, now); // no steering in the air
        THROWN.add(new Thrown(t, p, now, damage, spec.stagger()));
        CombatFx.sound(p, CombatSounds.THROW_WHOOSH, 0.9f, 1f);
    }

    /** How far below the landing spot there must be ground, in blocks. */
    static final double GROUND_WITHIN = 3.0;

    /**
     * Null if the planned arc is free, otherwise why it is not. Checks the landing chunk and world border, then
     * {@code samples} points of the arc, then the whole swept path in steps no larger than half the entity's width
     * (so a thin wall or a glass pane between two sample points is not missed), then the landing box itself and that
     * there is ground within {@link #GROUND_WITHIN} blocks below it (no throwing someone off a ledge).
     */
    private static String arcBlocked(Level level, LivingEntity t, ThrowArc.Plan plan, int samples) {
        BlockPos land = BlockPos.containing(plan.landX(), t.getY(), plan.landZ());
        if (!level.hasChunkAt(land)) {
            return "landing chunk not loaded";
        }
        if (!level.getWorldBorder().isWithinBounds(land)) {
            return "landing outside the world border";
        }
        AABB box = t.getBoundingBox();
        int n = Math.max(2, plan.airTicks());
        for (int i = 1; i <= Math.max(1, samples); i++) {
            int tick = Math.max(1, Math.round(i * (n - 1) / (float) Math.max(1, samples)));
            double[] o = ThrowArc.offset(plan, tick);
            if (!level.noCollision(t, box.move(o[0], o[1], o[2]))) {
                return "blocked at flight tick " + tick + " of " + n;
            }
        }
        double stepMax = Math.max(0.1, t.getBbWidth() / 2.0);
        double[] prev = ThrowArc.offset(plan, 0);
        for (int tick = 1; tick <= n - 1; tick++) {
            double[] cur = ThrowArc.offset(plan, tick);
            double len = Math.sqrt(Math.pow(cur[0] - prev[0], 2) + Math.pow(cur[1] - prev[1], 2) + Math.pow(cur[2] - prev[2], 2));
            int parts = Math.max(1, (int) Math.ceil(len / stepMax));
            for (int k = 1; k <= parts; k++) {
                double f = k / (double) parts;
                if (!level.noCollision(t, box.move(prev[0] + (cur[0] - prev[0]) * f, prev[1] + (cur[1] - prev[1]) * f,
                        prev[2] + (cur[2] - prev[2]) * f))) {
                    return "swept path blocked between flight ticks " + (tick - 1) + " and " + tick + " of " + n;
                }
            }
            prev = cur;
        }
        double[] end = ThrowArc.offset(plan, n);
        AABB landBox = box.move(end[0], Math.min(0, end[1]) + 0.001, end[2]);
        if (!level.noCollision(t, landBox)) {
            return "landing spot is blocked";
        }
        return landingHazard(level, landBox);
    }

    /**
     * Null if the landing box has acceptable ground, otherwise why not: lava, fire, magma, a cactus, a campfire,
     * powder snow, a berry bush or a wither rose in the box or on the first ground below it, or no ground within
     * {@link #GROUND_WITHIN} blocks (a ledge, the void). Water counts as ground (the mob lands in it).
     */
    static String landingHazard(Level level, AABB box) {
        int minX = Mth.floor(box.minX + 1e-3);
        int maxX = Mth.floor(box.maxX - 1e-3);
        int minZ = Mth.floor(box.minZ + 1e-3);
        int maxZ = Mth.floor(box.maxZ - 1e-3);
        int feet = Mth.floor(box.minY + 1e-3);
        int top = Math.max(feet, Mth.floor(box.maxY - 1e-3));
        int bottom = Math.max(level.getMinBuildHeight(), feet - (int) GROUND_WITHIN);
        boolean anyGround = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = top; y >= bottom; y--) {
                    pos.set(x, y, z);
                    var state = level.getBlockState(pos);
                    String bad = hazardName(state);
                    if (bad != null) {
                        return "landing on " + bad;
                    }
                    if (state.getFluidState().is(net.minecraft.tags.FluidTags.WATER)
                            || !state.getCollisionShape(level, pos).isEmpty()) {
                        anyGround = true;
                        break;
                    }
                }
            }
        }
        return anyGround ? null : "no ground within " + (int) GROUND_WITHIN + " blocks below the landing spot";
    }

    private static String hazardName(net.minecraft.world.level.block.state.BlockState state) {
        if (state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
            return "lava";
        }
        if (state.is(net.minecraft.tags.BlockTags.FIRE)) {
            return "fire";
        }
        if (state.is(net.minecraft.tags.BlockTags.CAMPFIRES)) {
            return "a campfire";
        }
        if (state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) {
            return "magma";
        }
        if (state.is(net.minecraft.world.level.block.Blocks.CACTUS)) {
            return "a cactus";
        }
        if (state.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)) {
            return "powder snow";
        }
        if (state.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)
                || state.is(net.minecraft.world.level.block.Blocks.WITHER_ROSE)) {
            return "a harmful plant";
        }
        return null;
    }

    /** The takedown (also the fallback of a blocked hip throw): the opponent is driven to the ground in place. */
    private static void slam(ServerPlayer p, LivingEntity t, MoveSpec spec, float damage, long now) {
        hurtQuiet(t, p.damageSources().playerAttack(p), damage);
        if (t.isAlive()) {
            t.setDeltaMovement(0, -0.6, 0);
            t.hurtMarked = true;
            react(t, spec, now);
        }
        CombatFx.puff(t, 8);
        sound(p, SoundEvents.PLAYER_ATTACK_STRONG, 1f, 0.7f); // the landing thud and dust follow from the knockdown
    }

    /** Tackle: the target is thrown a short way and knocked down, the player loses sprint and recovers slowly. */
    private static void tackle(Actor a, MoveSpec spec, long now) {
        ServerPlayer p = a.player;
        p.setSprinting(false);
        a.sprintTicks = 0;
        LivingEntity t = findTarget(p, spec.reach(), a.targetHint, false);
        if (t != null) {
            AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null && !creative(p)) {
                speed.removeModifier(TACKLE_SLOW);
                speed.addTransientModifier(new AttributeModifier(TACKLE_SLOW, -spec.x("self_slow", 0.5f),
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                a.tackleSlow = true;
            }
        } else {
            // a tackle that hits nothing: the sprint is still lost, but only a third of the stamina stays spent and
            // there is no self-slow
            a.state.refund(spec.cost() * 2f / 3f);
            CombatFx.sound(p, CombatSounds.KICK_SWING, 0.9f, 0.6f);
            return;
        }
        hurtQuiet(t, p.damageSources().playerAttack(p), spec.damage() * a.state.consumeCounter(now));
        double dx = t.getX() - p.getX();
        double dz = t.getZ() - p.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-4) {
            dx = -Math.sin(Math.toRadians(p.getYRot()));
            dz = Math.cos(Math.toRadians(p.getYRot()));
            len = 1;
        }
        double resist = Math.max(0, 1.0 - t.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        double v = spec.knockback() * resist;
        t.setDeltaMovement(dx / len * v, spec.lift() * resist, dz / len * v);
        t.setOnGround(false);
        t.hurtMarked = true;
        Reactions.launched(t, now, Reactions.LAUNCH_TICKS + 8);
        react(t, spec, now);
        CombatFx.puff(t, 6);
        CombatFx.sound(t, CombatSounds.TACKLE_HIT, 1f, 1f);
    }

    /** The reaction the move causes on its target; moves without a {@code react} keep the old stagger. */
    static void react(LivingEntity t, MoveSpec spec, long now) {
        Reaction kind = spec.reaction();
        if (kind == Reaction.NONE) {
            stagger(t, spec.stagger(), now);
        } else {
            int ticks = spec.stagger() > 0 ? spec.stagger() : catalog.reactionTicks(kind);
            Reactions.apply(t, kind, ticks, now);
        }
    }

    /**
     * {@code hurt()} without the vanilla 0.4 knockback (and its small hop): the velocity before the call is put
     * back afterwards and re-sent. The caller then adds exactly the knockback its move wants through {@link #push}.
     */
    static boolean hurtQuiet(LivingEntity t, DamageSource source, float amount) {
        Vec3 before = t.getDeltaMovement();
        boolean hit = t.hurt(source, amount);
        if (hit && t.isAlive()) {
            t.setDeltaMovement(before);
            t.hurtMarked = true;
        }
        return hit;
    }

    /**
     * Turns {@code t} so that it faces {@code degrees} away from the direction to the attacker: 180 = looking
     * straight away, 140 = mostly away over one shoulder. The side alternates with the entity id. Body, head and
     * previous-tick rotations are set together so the turn is not interpolated back; the server then broadcasts it.
     */
    static void turnAway(Entity from, LivingEntity t, float degrees) {
        if (degrees <= 0 || t.getType().is(GRAB_IMMUNE) || t instanceof Player) {
            return;
        }
        double dx = from.getX() - t.getX();
        double dz = from.getZ() - t.getZ();
        float toward = dx * dx + dz * dz < 1e-6 ? from.getYRot() + 180f
                : (float) Math.toDegrees(Math.atan2(-dx, dz)); // yaw that looks at the attacker (0 = +Z)
        float yaw = Mth.wrapDegrees(toward + ((t.getId() & 1) == 0 ? degrees : -degrees));
        t.setYRot(yaw);
        t.yRotO = yaw;
        t.setYBodyRot(yaw);
        t.yBodyRotO = yaw;
        t.setYHeadRot(yaw);
        t.yHeadRotO = yaw;
    }

    private static void wearArmor(LivingEntity t, int amount) {
        if (amount <= 0) {
            return;
        }
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                EquipmentSlot.FEET}) {
            ItemStack stack = t.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.isDamageableItem()) {
                stack.hurtAndBreak(amount, t, slot);
            }
        }
    }

    /** Attack damage attribute incl. weapon, then enchantment bonuses against this target. */
    private static float attackDamage(ServerPlayer p, LivingEntity target, DamageSource src) {
        float base = (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE);
        return EnchantmentHelper.modifyDamage(p.serverLevel(), p.getMainHandItem(), target, src, base);
    }

    static void push(Entity from, LivingEntity t, float strength) {
        if (strength <= 0) {
            return;
        }
        double dx = t.getX() - from.getX();
        double dz = t.getZ() - from.getZ();
        if (dx * dx + dz * dz < 1e-6) {
            dx = -Math.sin(Math.toRadians(from.getYRot()));
            dz = Math.cos(Math.toRadians(from.getYRot()));
        }
        // LivingEntity.knockback pushes *away* from (x, z), i.e. it expects attacker minus target
        t.knockback(strength, -dx, -dz);
        t.hurtMarked = true;
        Reactions.launched(t, t.level().getGameTime(), Reactions.LAUNCH_TICKS);
    }

    /** Stagger: slowness (no particles) + the attacks of this mob are cancelled until the time runs out. */
    static void stagger(LivingEntity t, int ticks, long now) {
        if (ticks <= 0 || t.getType().is(GRAB_IMMUNE)) {
            return;
        }
        if (t instanceof Player && !config.pvp()) {
            return;
        }
        t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 3, false, false, true));
        cancelAttacks(t, ticks, now);
    }

    /** Refresh of a running cancel (the grab hold): only the end time moves, no wildlife call. */
    static void keepAttacksCancelled(LivingEntity t, int ticks, long now) {
        STAGGERED.merge(t.getUUID(), now + ticks, Math::max);
    }

    /** The melee blows of {@code t} are cancelled for {@code ticks} (and the wildlife module pauses its tactics). */
    static void cancelAttacks(LivingEntity t, int ticks, long now) {
        STAGGERED.merge(t.getUUID(), now + ticks, Math::max);
        if (!(t instanceof Player)) {
            wildlife.stagger(t, ticks);
        }
    }

    /** Posts a pause to the wildlife module for a mob (not for players). */
    static void pauseWildlife(LivingEntity t, int ticks) {
        if (!(t instanceof Player)) {
            wildlife.stagger(t, ticks);
        }
    }

    /** Whether {@code id} is flying in a throw right now (its motion belongs to the arc). */
    static boolean isThrown(UUID id) {
        for (Thrown th : THROWN) {
            if (th.target.getUUID().equals(id)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Called by the {@code ServerLevel.addFreshEntity} mixin: true if {@code e} is a projectile or evoker fang whose
     * owner is a mob that is staggered, stunned or knocked down right now. The entity is then never added, so a
     * piglin's crossbow bolt, a breeze's wind charge or a skeleton's arrow simply does not leave the mob.
     */
    public static boolean refuseSpawn(Entity e) {
        if (e.level().isClientSide() || !config.enabled() || STAGGERED.isEmpty()) {
            return false;
        }
        Entity owner = e instanceof net.minecraft.world.entity.projectile.Projectile p ? p.getOwner()
                : e instanceof net.minecraft.world.entity.projectile.EvokerFangs f ? f.getOwner() : null;
        if (!(owner instanceof net.minecraft.world.entity.Mob) || !staggered(owner, e.level().getGameTime())) {
            return false;
        }
        refusedLaunches++;
        lastRefused = e.getType().getDescriptionId() + " of " + owner.getType().getDescriptionId();
        return true;
    }

    static boolean staggered(Entity e, long now) {
        Long until = STAGGERED.get(e.getUUID());
        return until != null && until > now;
    }

    // ------------------------------------------------------------------ damage hook

    /** Facts about a damage source for {@link DamageRules}. */
    static DamageRules.Hit hitOf(DamageSource source) {
        Entity attacker = source.getEntity();
        return new DamageRules.Hit(attacker instanceof LivingEntity, attacker instanceof Player,
                attacker != null && source.getDirectEntity() == attacker, source.is(DamageTypeTags.IS_EXPLOSION),
                source.is(DamageTypeTags.IS_PROJECTILE), source.is(DamageTypeTags.BYPASSES_SHIELD));
    }

    /** {@code ServerLivingEntityEvents.ALLOW_DAMAGE}: dodge i-frames, perfect parry, staggered attackers. */
    static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
        if (victim.level().isClientSide() || !config.enabled()) {
            return true;
        }
        Entity attacker = source.getEntity();
        long now = victim.level().getGameTime();
        if (source.is(DamageTypeTags.IS_FALL)) {
            Long until = NO_FALL.get(victim.getUUID());
            if (isThrown(victim.getUUID()) || (until != null && until >= now)) {
                fallCancelled++; // a thrown mob takes the impact of the throw, not a fall on top of it
                return false;
            }
        }
        DamageRules.Hit hit = hitOf(source);
        // get, never create: this runs inside the actor loop of tick() (a move's hurt() call)
        Actor a = victim instanceof ServerPlayer p ? ACTORS.get(p.getUUID()) : null;
        if (a != null && a.player == victim) {
            ServerPlayer p = a.player;
            if (attacker != null && a.state.invulnerable(now)) {
                return false;
            }
            if (attacker instanceof LivingEntity la) {
                Vec3 from = source.getSourcePosition();
                boolean frontal = from != null
                        && DamageRules.frontal(p.getYHeadRot(), p.getX(), p.getZ(), from.x, from.z);
                if (DamageRules.parryable(hit, config.pvp(), la.distanceTo(p), frontal)) {
                    pollShield(a, now);
                    if (a.shieldWas && a.state.tryParry(now, p.getTicksUsingItem())) {
                        MoveSpec parry = catalog.get(Move.PARRY);
                        push(p, la, parry.knockback());
                        stagger(la, parry.stagger(), now);
                        sound(p, SoundEvents.SHIELD_BLOCK, 1f, 1.5f);
                        if (p.level() instanceof ServerLevel sl) {
                            sl.sendParticles(ParticleTypes.CRIT, la.getX(), la.getY(0.7), la.getZ(), 12, 0.3, 0.3, 0.3, 0.2);
                        }
                        broadcast(p, Move.PARRY, 10, (byte) 0);
                        wildlife.parry(p);
                        return false;
                    }
                }
            }
        }
        return !(attacker != null && DamageRules.cancelStaggeredHit(hit, staggered(attacker, now)));
    }

    // ------------------------------------------------------------------ light combo

    /** {@code AttackEntityCallback} (HEAD of ServerPlayer.attack, before vanilla computes damage). */
    static InteractionResult onAttack(Player player, Level level, InteractionHand hand, Entity entity) {
        if (level.isClientSide() || !(player instanceof ServerPlayer p) || !(entity instanceof LivingEntity target)
                || !config.enabled() || player.isSpectator() || player instanceof FakePlayer) {
            return InteractionResult.PASS;
        }
        if (target instanceof Player && !config.pvp()) {
            return InteractionResult.PASS;
        }
        Actor a = actor(p);
        long now = now(p);
        boolean unarmed = p.getMainHandItem().isEmpty();
        CombatState.ComboHit hit = a.state.comboHit(now, p.getAttackStrengthScale(0.5f), unarmed, creative(p));
        float mult = (hit == null ? 1f : hit.multiplier()) * a.state.consumeCounter(now);
        if (mult != 1f) {
            AttributeInstance dmg = p.getAttribute(Attributes.ATTACK_DAMAGE);
            if (dmg != null) {
                dmg.removeModifier(COMBO_MODIFIER);
                dmg.addTransientModifier(new AttributeModifier(COMBO_MODIFIER, mult - 1f,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                a.comboModifier = true;
            }
        }
        if (hit != null) {
            if (hit.knockback() > 0 || hit.stagger() > 0) {
                FINISHERS.add(new Finisher(target, p, hit.knockback(), hit.stagger()));
            }
            broadcast(p, hit.step(), 8, variant(p));
            sendStamina(a, true);
        }
        return InteractionResult.PASS;
    }

    /** RETURN of {@code Player.attack} (common mixin): the hit has resolved, drop the combo damage modifier now. */
    public static void afterAttack(Player player) {
        if (player instanceof ServerPlayer p) {
            Actor a = ACTORS.get(p.getUUID());
            if (a != null && a.player == p) {
                removeComboModifier(a);
            }
        }
    }

    // ------------------------------------------------------------------ targeting

    private static List<LivingEntity> candidates(ServerPlayer p, double reach) {
        AABB box = p.getBoundingBox().inflate(reach + 1.0);
        return p.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e != p && e.isAlive() && !e.isSpectator() && (!(e instanceof Player) || config.pvp())
                        && !protectedTarget(e));
    }

    /**
     * Friendly entities no move may target or react: tamed animals (wolves, cats, parrots, horses, ...), villagers
     * and wandering traders, allays, foxes that trust a player, name-tagged mobs, leashed mobs and armour stands.
     * Other hostile mobs, neutral wild animals and (PvP on) players are not protected. Switch: {@code targets.protect_friendly}.
     */
    static boolean protectedTarget(LivingEntity e) {
        if (!config.protectFriendly()) {
            return false;
        }
        if (e instanceof net.minecraft.world.entity.TamableAnimal ta && ta.isTame()) {
            return true;
        }
        if (e instanceof net.minecraft.world.entity.animal.horse.AbstractHorse h && h.isTamed()) {
            return true;
        }
        if (e instanceof net.minecraft.world.entity.animal.allay.Allay) {
            return true;
        }
        if (e instanceof net.minecraft.world.entity.animal.Fox fox && !fox.getTrustedUUIDs().isEmpty()) {
            return true; // a fox that trusts a player
        }
        if (!(e instanceof Player) && e.hasCustomName()) {
            return true; // name-tagged: somebody cares about this mob
        }
        return e instanceof net.minecraft.world.entity.npc.AbstractVillager
                || e instanceof net.minecraft.world.entity.decoration.ArmorStand
                || (e instanceof net.minecraft.world.entity.Mob m && m.isLeashed());
    }

    static double reachTo(ServerPlayer p, LivingEntity e) {
        Vec3 eye = p.getEyePosition();
        AABB b = e.getBoundingBox();
        return CombatMath.distanceToBox(eye.x, eye.y, eye.z, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
    }

    private static boolean valid(ServerPlayer p, LivingEntity e, double reach, boolean grab) {
        if (e == p || !e.isAlive() || e.isRemoved() || e.level() != p.level() || protectedTarget(e)) {
            return false;
        }
        if (e instanceof Player && !(config.pvp() && (!grab || config.grabPlayers()))) {
            return false;
        }
        if (grab && !grabbable(p, e)) {
            return false;
        }
        if (reachTo(p, e) > reach) {
            return false;
        }
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        Vec3 c = e.getBoundingBox().getCenter();
        return CombatMath.inCone(look.x, look.y, look.z, c.x - eye.x, c.y - eye.y, c.z - eye.z, CONE_DEGREES)
                && p.hasLineOfSight(e);
    }

    /** Flyers and swimmers have no ground to be thrown onto: bees, phantoms, vexes, bats, fish, squids and the like. */
    static boolean airOrWaterBound(LivingEntity e) {
        if (e.isNoGravity() || e instanceof net.minecraft.world.entity.FlyingMob
                || e instanceof net.minecraft.world.entity.animal.FlyingAnimal
                || e instanceof net.minecraft.world.entity.ambient.Bat
                || e instanceof net.minecraft.world.entity.animal.WaterAnimal
                || e instanceof net.minecraft.world.entity.monster.Guardian) {
            return true;
        }
        return e instanceof net.minecraft.world.entity.Mob m
                && (m.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.FlyingPathNavigation
                        || m.getMoveControl() instanceof net.minecraft.world.entity.ai.control.FlyingMoveControl);
    }

    static boolean grabbable(ServerPlayer p, LivingEntity e) {
        return !e.getType().is(GRAB_IMMUNE) && !e.isPassenger() && !e.isVehicle() && !airOrWaterBound(e)
                && !Reactions.immune(e, e.level().getGameTime())
                && CombatMath.grabbableSize(e.getBbWidth(), e.getBbHeight(), config.grabMaxWidth(), config.grabMaxHeight());
    }

    /** The hinted entity if it passes every check, otherwise the nearest valid entity in the cone. */
    static LivingEntity findTarget(ServerPlayer p, double reach, int hint, boolean grab) {
        if (hint >= 0 && p.level().getEntity(hint) instanceof LivingEntity h && valid(p, h, reach, grab)) {
            return h;
        }
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : candidates(p, reach)) {
            if (!valid(p, e, reach, grab)) {
                continue;
            }
            double d = reachTo(p, e);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ sync and helpers

    private static byte variant(ServerPlayer p) {
        ItemStack w = p.getMainHandItem();
        if (w.isEmpty()) {
            return 3;
        }
        if (w.is(ItemTags.SWORDS)) {
            return 1;
        }
        return (byte) (w.is(ItemTags.AXES) ? 2 : 0);
    }

    static void broadcast(ServerPlayer p, Move m, int total, byte variant) {
        CombatPayloads.MoveState msg = new CombatPayloads.MoveState(p.getId(), (byte) m.ordinal(), total, variant);
        if (p.connection != null && ServerPlayNetworking.canSend(p, CombatPayloads.MoveState.TYPE)) {
            ServerPlayNetworking.send(p, msg);
        }
        for (ServerPlayer other : PlayerLookup.tracking(p)) {
            if (other != p && ServerPlayNetworking.canSend(other, CombatPayloads.MoveState.TYPE)) {
                ServerPlayNetworking.send(other, msg);
            }
        }
    }

    private static void sendStamina(Actor a, boolean force) {
        ServerPlayer p = a.player;
        float st = a.state.stamina();
        if (!force && Math.round(st) == Math.round(a.lastSentStamina)) {
            return;
        }
        if (!force && p.serverLevel().getGameTime() % 2 != 0) {
            return;
        }
        a.lastSentStamina = st;
        if (p.connection != null && !(p instanceof net.fabricmc.fabric.api.entity.FakePlayer)
                && ServerPlayNetworking.canSend(p, CombatPayloads.Stamina.TYPE)) {
            ServerPlayNetworking.send(p, new CombatPayloads.Stamina(st, a.state.staminaMax(), a.lastReject));
        }
        a.lastReject = 0;
    }

    private static void sound(ServerPlayer p, SoundEvent e, float vol, float pitch) {
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), e, SoundSource.PLAYERS, vol, pitch);
    }

    private static void removeComboModifier(Actor a) {
        if (a.comboModifier) {
            AttributeInstance dmg = a.player.getAttribute(Attributes.ATTACK_DAMAGE);
            if (dmg != null) {
                dmg.removeModifier(COMBO_MODIFIER);
            }
            a.comboModifier = false;
        }
    }

    private static void removeChargeSlow(ServerPlayer p) {
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.hasModifier(CHARGE_SLOW)) {
            speed.removeModifier(CHARGE_SLOW);
        }
    }

    private static void removeTackleSlow(ServerPlayer p) {
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.hasModifier(TACKLE_SLOW)) {
            speed.removeModifier(TACKLE_SLOW);
        }
    }

    private static void removeModifiers(Actor a) {
        a.comboModifier = true;
        removeComboModifier(a);
        removeChargeSlow(a.player);
        removeTackleSlow(a.player);
        a.tackleSlow = false;
    }

    /** Debug hook for the test command. */
    static void debugRegister(ServerPlayer fake) {
        DEBUG_ACTORS.add(fake.getUUID());
        ACTORS.put(fake.getUUID(), new Actor(fake, new CombatState(config, catalog)));
    }

    /** Debug hook: whether the actor currently carries the tackle self-slow. */
    static boolean debugTackleSlow(ServerPlayer p) {
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        return speed != null && speed.hasModifier(TACKLE_SLOW);
    }

    /** Debug hook: the fake actor has been sprinting for {@code ticks}. */
    static void debugSprint(ServerPlayer fake, int ticks) {
        Actor a = ACTORS.get(fake.getUUID());
        if (a != null) {
            a.sprintTicks = ticks;
        }
        fake.setSprinting(true);
    }

    static void debugRemove(ServerPlayer fake) {
        DEBUG_ACTORS.remove(fake.getUUID());
        ACTORS.remove(fake.getUUID());
    }
}
