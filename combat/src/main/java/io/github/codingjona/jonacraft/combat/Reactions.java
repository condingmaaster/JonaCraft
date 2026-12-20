package io.github.codingjona.jonacraft.combat;

import io.github.codingjona.jonacraft.combat.logic.Reaction;
import io.github.codingjona.jonacraft.combat.logic.ReactionBook;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import io.github.codingjona.jonacraft.combat.net.CombatPayloads;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Server side of {@link Reaction}: stumble, stun and knockdown of a mob.
 *
 * <p>Nothing here uses {@code setNoAi} (it is saved to the entity's NBT, a crash would leave the mob frozen for
 * good). Instead the goal selector's control flags MOVE / LOOK / JUMP are disabled, the navigation is stopped, a
 * transient movement-speed modifier is added (transient modifiers are never saved) and the mob's own melee blows
 * are cancelled as the stagger does. Everything is undone when the reaction ends, the mob dies or unloads, and the
 * server stops; a sweep on entity load removes a leftover modifier.
 *
 * <p>Verified in the 1.21.1 bytecode: {@code Mob.tick} calls {@code updateControlFlags()} every 5th tick after the
 * goal selector ran, which re-enables MOVE / JUMP / LOOK. The flags are therefore disabled again at the end of
 * every server tick for as long as a reaction runs (the goal selector of the next tick always sees them off).
 */
final class Reactions {
    static final ResourceLocation SLOW = ResourceLocation.fromNamespaceAndPath(JonaCraftCombat.MOD_ID, "reaction_slow");
    static final ResourceLocation ARMOR_BREAK = ResourceLocation.fromNamespaceAndPath(JonaCraftCombat.MOD_ID, "armor_break");
    /** Horizontal velocity of a grounded reacting mob is zeroed from this many ticks after the hit (the hit's own motion plays out first). */
    static final int SETTLE_TICKS = 3;

    /** The effects currently applied to one mob. */
    private static final class Live {
        final LivingEntity entity;
        EnumSet<Goal.Flag> flags = EnumSet.noneOf(Goal.Flag.class);
        /** The knockdown has touched the ground (dust and thud played once). */
        boolean landed;

        Live(LivingEntity entity) {
            this.entity = entity;
        }
    }

    private static final class Armor {
        final LivingEntity entity;
        final long until;

        Armor(LivingEntity entity, long until) {
            this.entity = entity;
            this.until = until;
        }
    }

    private static final ReactionBook BOOK = new ReactionBook();
    private static final Map<UUID, Live> LIVE = new HashMap<>();
    private static final Map<UUID, Armor> ARMOR = new HashMap<>();
    /** Mobs held by a grab: their velocity is driven by the grab, the reaction layer must not zero it. */
    private static final java.util.Set<UUID> HELD = new java.util.HashSet<>();
    static int started;
    static int released;
    static int sweeps;
    /** Reaction messages composed, and packets actually sent to tracking players (0 on a server without players). */
    static int syncs;
    /** States sent to players that started tracking a mob during its reaction. */
    static int lateJoins;
    /** The last composed message (debug evidence: kind and remaining ticks). */
    static String lastSync = "";
    static int wildlifeCalls() {
        return CombatServer.wildlife.calls();
    }
    static int payloadsSent;

    private Reactions() {}

    static EnumSet<Goal.Flag> flagsOf(Reaction r) {
        EnumSet<Goal.Flag> f = EnumSet.noneOf(Goal.Flag.class);
        if (r.disablesMove()) {
            f.add(Goal.Flag.MOVE);
        }
        if (r.disablesLook()) {
            f.add(Goal.Flag.LOOK);
        }
        if (r.disablesJump()) {
            f.add(Goal.Flag.JUMP);
        }
        return f;
    }

    /** Applies a reaction to {@code t} for {@code ticks}. Players (PvP on) only get the plain stagger. */
    static ReactionBook.Outcome apply(LivingEntity t, Reaction r, int ticks, long now) {
        return apply(t, r, ticks, now, false);
    }

    /**
     * @param quiet a reaction that is refreshed every tick (the grab hold): extending it sends nothing and does not
     *              call the wildlife module again
     */
    static ReactionBook.Outcome apply(LivingEntity t, Reaction r, int ticks, long now, boolean quiet) {
        if (r == Reaction.NONE || ticks <= 0 || t.level().isClientSide() || t.getType().is(CombatServer.GRAB_IMMUNE)
                || CombatServer.protectedTarget(t)) {
            return ReactionBook.Outcome.IGNORED;
        }
        if (!CombatServer.config.reactionEnabled(r)) {
            CombatServer.stagger(t, ticks, now); // switched off: the old plain stagger
            return ReactionBook.Outcome.STARTED;
        }
        if (t instanceof Player) {
            if (!CombatServer.config.pvp()) {
                return ReactionBook.Outcome.IGNORED;
            }
            CombatServer.stagger(t, ticks, now);
            return ReactionBook.Outcome.STARTED;
        }
        if (!(t instanceof Mob mob) || !t.isAlive()) {
            return ReactionBook.Outcome.IGNORED;
        }
        ReactionBook.Entry before = BOOK.entry(t.getUUID());
        long untilBefore = before == null ? 0 : before.until();
        ReactionBook.Outcome o = BOOK.apply(t.getUUID(), r, now, ticks);
        if (o == ReactionBook.Outcome.IGNORED) {
            return o;
        }
        if (o == ReactionBook.Outcome.EXTENDED) {
            if (quiet) {
                CombatServer.keepAttacksCancelled(t, ticks, now);
                return o;
            }
            CombatServer.cancelAttacks(t, ticks, now);
            ReactionBook.Entry e = BOOK.entry(t.getUUID());
            if (e != null && e.until() > untilBefore) {
                sync(t, r, (int) (e.until() - now)); // the client lengthens the running reaction, it does not restart it
            }
            return o;
        }
        CombatServer.cancelAttacks(t, ticks, now);
        Live live = LIVE.computeIfAbsent(t.getUUID(), k -> new Live(t));
        engage(live, mob, r);
        started++;
        ReactionBook.Entry e = BOOK.entry(t.getUUID());
        sync(t, r, e == null ? ticks : (int) (e.until() - now)); // the remaining time, not the requested one
        return o;
    }

    /** The mob is held in a grab: stunned for a few ticks (refreshed every tick) and not slowed to a stop. */
    static void hold(LivingEntity t, long now) {
        ReactionBook.Outcome o = apply(t, Reaction.STUN, 4, now, true);
        if (LIVE.containsKey(t.getUUID())) {
            HELD.add(t.getUUID());
        } else if (o == ReactionBook.Outcome.IGNORED && !(t instanceof net.minecraft.world.entity.Mob)
                && !(t instanceof Player) && !CombatServer.protectedTarget(t)) {
            CombatServer.stagger(t, 4, now);
        }
    }

    static void unhold(LivingEntity t) {
        HELD.remove(t.getUUID());
    }

    private static void engage(Live live, Mob mob, Reaction r) {
        EnumSet<Goal.Flag> want = flagsOf(r);
        for (Goal.Flag f : live.flags) {
            if (!want.contains(f)) {
                mob.goalSelector.enableControlFlag(f);
            }
        }
        for (Goal.Flag f : want) {
            mob.goalSelector.disableControlFlag(f);
        }
        live.flags = want;
        live.landed = r != Reaction.KNOCKDOWN;
        mob.getNavigation().stop();
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SLOW);
            double slow = CombatServer.catalog.reactionSlow(r);
            if (slow > 0) {
                speed.addTransientModifier(new AttributeModifier(SLOW, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
    }

    /** Ends the reaction of {@code id} now: flags back on, modifier off, clients told. Safe to call twice. */
    static void release(UUID id) {
        BOOK.remove(id);
        HELD.remove(id);
        Live live = LIVE.remove(id);
        if (live == null) {
            return;
        }
        if (live.entity instanceof Mob mob) {
            for (Goal.Flag f : live.flags) {
                mob.goalSelector.enableControlFlag(f);
            }
            AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) {
                speed.removeModifier(SLOW);
            }
        }
        live.flags = EnumSet.noneOf(Goal.Flag.class);
        released++;
        sync(live.entity, Reaction.NONE, 0);
    }

    /** Every tick (end of the server tick): re-assert the flags, expire what is over. */
    static void tick(MinecraftServer server) {
        if (BOOK.size() == 0 && ARMOR.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        for (UUID id : BOOK.ids()) {
            ReactionBook.Entry e = BOOK.entry(id);
            Live live = LIVE.get(id);
            if (e == null || live == null || !live.entity.isAlive() || live.entity.isRemoved() || e.until() <= now) {
                release(id);
                continue;
            }
            if (live.entity instanceof Mob mob) {
                // Mob.tick re-enables the flags every 5th tick; turn them off again before the next goal tick
                for (Goal.Flag f : live.flags) {
                    mob.goalSelector.disableControlFlag(f);
                }
                mob.getNavigation().stop();
                if (!live.landed && mob.onGround() && now - e.start() >= 2) {
                    live.landed = true;
                    CombatFx.landing(mob); // dust and thud once the knocked-down mob touches the ground
                }
                if (e.reaction().disablesMove() && mob.onGround() && now - e.start() >= SETTLE_TICKS
                        && !HELD.contains(id)) {
                    Vec3 v = mob.getDeltaMovement();
                    mob.setDeltaMovement(0, v.y, 0);
                }
            }
        }
        for (UUID id : new ArrayList<>(ARMOR.keySet())) {
            Armor a = ARMOR.get(id);
            if (a.until <= now || !a.entity.isAlive() || a.entity.isRemoved()) {
                releaseArmor(id);
            }
        }
    }

    /** Server stopping, world change or reload: everything off. */
    static void releaseAll() {
        for (UUID id : new ArrayList<>(BOOK.ids())) {
            release(id);
        }
        for (UUID id : new ArrayList<>(ARMOR.keySet())) {
            releaseArmor(id);
        }
        LIVE.clear();
        BOOK.clear();
    }

    /** The entity leaves the world (chunk unload, death, removal): its reaction ends with it. */
    static void onUnload(Entity e) {
        UUID id = e.getUUID();
        HELD.remove(id);
        if (LIVE.containsKey(id) || BOOK.entry(id) != null) {
            release(id);
        }
        if (ARMOR.containsKey(id)) {
            releaseArmor(id);
        }
    }

    /** Entity load: a leftover modifier without a running reaction (lost state) is removed. */
    static void onLoad(Entity e) {
        if (!(e instanceof LivingEntity le) || le.level().isClientSide()) {
            return;
        }
        AttributeInstance speed = le.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.hasModifier(SLOW) && !LIVE.containsKey(e.getUUID())) {
            speed.removeModifier(SLOW);
            sweeps++;
            JonaCraftCombat.LOG.warn("[jonacraft_combat] removed a leftover reaction modifier from {}", le.getType());
        }
        AttributeInstance armor = le.getAttribute(Attributes.ARMOR);
        if (armor != null && armor.hasModifier(ARMOR_BREAK) && !ARMOR.containsKey(e.getUUID())) {
            armor.removeModifier(ARMOR_BREAK);
            sweeps++;
            JonaCraftCombat.LOG.warn("[jonacraft_combat] removed a leftover armour modifier from {}", le.getType());
        }
    }

    // ------------------------------------------------------------------ armour break (heavy attack)

    /** Lowers the armour of {@code t} by {@code cut} (0..1) for {@code ticks}; a second hit refreshes the timer. */
    static void breakArmor(LivingEntity t, float cut, int ticks, long now) {
        AttributeInstance armor = t.getAttribute(Attributes.ARMOR);
        if (armor == null || cut <= 0 || ticks <= 0 || t.level().isClientSide()) {
            return;
        }
        armor.removeModifier(ARMOR_BREAK);
        armor.addTransientModifier(new AttributeModifier(ARMOR_BREAK, -cut, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        ARMOR.put(t.getUUID(), new Armor(t, now + ticks));
    }

    private static void releaseArmor(UUID id) {
        Armor a = ARMOR.remove(id);
        if (a != null) {
            AttributeInstance armor = a.entity.getAttribute(Attributes.ARMOR);
            if (armor != null) {
                armor.removeModifier(ARMOR_BREAK);
            }
        }
    }

    static boolean armorBroken(LivingEntity t) {
        return ARMOR.containsKey(t.getUUID());
    }

    // ------------------------------------------------------------------ sync and debug

    /** Tells the clients tracking {@code t} about its reaction (the visible part, see the client renderer mixin). */
    private static void sync(LivingEntity t, Reaction r, int ticks) {
        if (!(t.level() instanceof ServerLevel)) {
            return;
        }
        syncs++;
        lastSync = r + " " + ticks + " ticks";
        CombatPayloads.ReactionState msg = new CombatPayloads.ReactionState(t.getId(), (byte) r.ordinal(), ticks);
        for (ServerPlayer sp : PlayerLookup.tracking(t)) {
            if (sp.connection != null && ServerPlayNetworking.canSend(sp, CombatPayloads.ReactionState.TYPE)) {
                ServerPlayNetworking.send(sp, msg);
                payloadsSent++;
            }
        }
    }

    /** A player starts tracking {@code e} in the middle of a reaction: it gets the state with the remaining time. */
    static void onStartTracking(Entity e, ServerPlayer player) {
        ReactionBook.Entry en = BOOK.entry(e.getUUID());
        long now = e.level().getGameTime();
        if (en != null && en.until() > now && player.connection != null
                && ServerPlayNetworking.canSend(player, CombatPayloads.ReactionState.TYPE)) {
            ServerPlayNetworking.send(player, new CombatPayloads.ReactionState(e.getId(), (byte) en.reaction().ordinal(),
                    (int) (en.until() - now)));
            payloadsSent++;
            lateJoins++;
        }
    }

    static Reaction current(LivingEntity t, long now) {
        return BOOK.current(t.getUUID(), now);
    }

    /** One line for the debug command: reaction, disabled flags, navigation, AI, modifiers, running goals. */
    static String describe(LivingEntity t, long now) {
        Reaction r = BOOK.current(t.getUUID(), now);
        Live live = LIVE.get(t.getUUID());
        ReactionBook.Entry e = BOOK.entry(t.getUUID());
        StringBuilder b = new StringBuilder();
        b.append(String.format(Locale.ROOT, "reaction=%s left=%s disabled=%s payloads(composed=%d sent=%d)", r,
                e == null ? "-" : String.valueOf(Math.max(0, e.until() - now)), live == null ? "[]" : live.flags,
                syncs, payloadsSent));
        if (t instanceof Mob m) {
            List<String> running = new ArrayList<>();
            for (WrappedGoal w : m.goalSelector.getAvailableGoals()) {
                if (w.isRunning() && !w.getFlags().isEmpty()) {
                    running.add(w.getGoal().getClass().getSimpleName() + w.getFlags());
                }
            }
            AttributeInstance speed = m.getAttribute(Attributes.MOVEMENT_SPEED);
            b.append(String.format(Locale.ROOT, " nav=%s noAi=%s speedModifier=%s runningGoals=%s",
                    m.getNavigation().isDone() ? "idle" : "path", m.isNoAi(), speed != null && speed.hasModifier(SLOW),
                    running));
        }
        return b.toString();
    }
}
