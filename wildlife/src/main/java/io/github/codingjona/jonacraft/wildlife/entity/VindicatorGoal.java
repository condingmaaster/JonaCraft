package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.GuardLogic;
import io.github.codingjona.jonacraft.wildlife.RaiderLogic;
import io.github.codingjona.jonacraft.wildlife.TacticsLogic;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Vindicator tactics. Priority 3: above the vanilla melee goal (4), equal to the raider hold-ground goal, which
 * only runs for patrol members, and patrol members are never flanked. Targeting, attack, damage, door breaking,
 * raids and patrols stay vanilla; this goal only decides where the vindicator walks and when it holds back.
 *
 * <p>Group flank: when two or more vindicators chase the same target, the one nearest the target's facing charges
 * straight in (vanilla) and every other one first circles to a side or rear slot on a 3-block ring (never across the
 * target's face), then hands over to the vanilla melee goal on arrival, after 60 ticks at most, or as soon as it is
 * inside 3.5 blocks. The slot is frozen when the flank starts. One flank per 100 ticks, and only when the vindicator
 * has not hit for the vanilla melee cooldown (20 ticks): the melee goal's start() resets its cooldown to 0, so this
 * keeps the first hit after a flank no earlier than vanilla. Its stop() lowers the axe (setAggressive(false)); the
 * goal keeps the vindicator aggressive while it holds a move.
 *
 * <p>Shield (shared rule {@link GuardLogic.Shield}): a target that holds a raised shield in front of the vindicator
 * is not hammered. The vindicator goes round to the side when a complete path exists (SIDESTEP), else stands within
 * a few blocks and waits (HOLD) until the shield drops or turns away, then the vanilla melee goal strikes. After
 * about 5 s of avoiding it commits to the attack for 4 s ({@link GuardLogic.Budget}).
 *
 * <p>Low health: a lone vindicator (no other raider within 10 blocks) below 35 % health disengages (DISENGAGE): it
 * walks towards the nearest raider within 24 blocks, or away from the target, and keeps its distance until an ally
 * is within 5 blocks (regrouped), 120 ticks have passed, the budget cap is reached, or the target corners it (within
 * 2.5 blocks for 1.5 s: it then fights). A vindicator in a group never disengages.
 *
 * <p>Recover beat: after a stun, knockdown or hold of the player's moves it steps back and round for 25 ticks before
 * it attacks again (RECOVER); a vindicator next to an ally that was just thrown or knocked down hesitates for 12
 * ticks (HESITATE).
 */
final class VindicatorGoal extends MonsterGoal {
    static final int PRIORITY = 3;
    private static final int REPATH_TICKS = 10;

    private enum Mode { VANILLA, FLANK, SIDESTEP, HOLD, RECOVER, HESITATE, DISENGAGE }

    private final Vindicator vindicator;
    private Mode mode = Mode.VANILLA;
    private LivingEntity flankTarget;
    private float slot;
    private int order;
    private int group;
    private double bearing;
    private double distance = Double.NaN;
    private long flankUntil;
    private long lastFlankEnd = Long.MIN_VALUE;
    private long nextPath;
    private long flanks, arrivals, timeouts;
    private String lastEnd = "-";

    private final GuardLogic.Budget budget = new GuardLogic.Budget();
    private final GuardLogic.Shield shield = new GuardLogic.Shield();
    private long timedUntil;
    private Vec3 moveGoal;
    private boolean moveStarted;
    private long disengageStart;
    private long disengageCooldownUntil;
    private long lastThink = Long.MIN_VALUE;
    private int lastHurtStamp;
    private long nextMoveTry;
    private int corneredTicks;
    private long disengages, recoverBeats, hesitations;
    private String lastShield = "-";
    private String lastDisengage = "-";

    VindicatorGoal(Vindicator vindicator, SmoothMoveControl control) {
        super(vindicator, control);
        this.vindicator = vindicator;
    }

    @Override protected boolean engaged() { return mode != Mode.VANILLA; }
    @Override protected String mode() { return mode.name(); }
    @Override protected boolean hesitatesWithPack() { return true; }
    @Override protected boolean tacticsOn() { return true; }

    /** A hook pause (stumble, stun, knockdown) drops whatever move was half done; nothing resumes mid-way. */
    @Override
    protected void resumed(long now) {
        if (GuardLogic.dropOnResume(true, mode != Mode.VANILLA)) end(now, "paused");
    }

    @Override
    protected void think(long now) {
        LivingEntity target = vindicator.getTarget();
        if (target == null || !target.isAlive() || target instanceof Raider) {
            end(now, "no target");
            distance = Double.NaN;
            budget.tick(now, false);
            corneredTicks = 0;
            return;
        }
        long elapsed = lastThink == Long.MIN_VALUE ? 0 : Math.min(now - lastThink, GuardLogic.MAX_CHARGE_STEP);
        lastThink = now;
        distance = vindicator.distanceTo(target);
        bearing = TacticsLogic.relativeBearing(target.getX(), target.getZ(), target.getYHeadRot(), vindicator.getX(),
                vindicator.getZ());
        if (vindicator.isPatrolling()) {
            // A patrol member is held by the raider goal; tactics wait until it joins the fight for real.
            if (mode != Mode.VANILLA) end(now, "patrolling");
            return;
        }
        // Recover beat after the player's stun, knockdown or hold of this vindicator; a new one cancels older moves.
        long beat = takeBeat();
        if (beat != 0 && now < beat && beginRetreat(target, now, Mode.RECOVER, (int) Math.min(GuardLogic.RECOVER_TICKS, beat - now))) {
            recoverBeats++;
            return;
        }
        if (mode == Mode.RECOVER) {
            if (now < timedUntil) return;
            end(now, "recovered");
        }
        // An ally of its kind just went down next to it: a moment of hesitation.
        long hesitate = WildlifeRuntime.hesitateUntil(vindicator, now);
        if (hesitate > now) {
            if (mode != Mode.HESITATE) hesitations++;
            end(now, "hesitate");
            mode = Mode.HESITATE;
            timedUntil = hesitate;
            return;
        }
        if (mode == Mode.HESITATE) {
            if (now < timedUntil) return;
            end(now, "hesitated");
        }
        // Low health, alone: keep away from the target until regrouped, or the cap says fight.
        if (mode == Mode.DISENGAGE) {
            thinkDisengage(target, now, elapsed);
            return;
        }
        corneredTicks = 0;
        // Never while the vindicator is part of an active raid (it fights on there), and the cheap checks (health,
        // cooldown, budget) come before the box query for allies.
        if (!vindicator.hasActiveRaid() && now >= disengageCooldownUntil && budget.mayAvoid(now)
                && GuardLogic.lowHealth(GuardLogic.Role.VINDICATOR, vindicator.getHealth(), vindicator.getMaxHealth(), false)) {
            // Only a badly hurt vindicator looks round for allies (a bounded box query, once per decision).
            Raider ally = nearestRaider(GuardLogic.ALLY_SEEK_RANGE);
            boolean alone = ally == null || vindicator.distanceTo(ally) > GuardLogic.ALONE_RANGE;
            if (GuardLogic.startDisengage(GuardLogic.Role.VINDICATOR, vindicator.getHealth(), vindicator.getMaxHealth(),
                    alone, now, disengageCooldownUntil, budget)) {
                Vec3 where = ally != null ? ally.position() : DefaultRandomPos.getPosAway(vindicator, 12, 5, target.position());
                if (where != null && !starved()) {
                    mode = Mode.DISENGAGE;
                    moveGoal = where;
                    moveStarted = false;
                    disengageStart = now;
                    lastHurtStamp = vindicator.getLastHurtByMobTimestamp(); // only blows from now on end it
                    disengages++;
                    lastDisengage = ally != null ? "towards ally" : "away";
                    budget.tick(now, true);
                    return;
                }
            }
        }
        // A raised shield in front of it: round to the side or hold, never hammer it.
        GuardLogic.ShieldStep guard = shield.update(now, budget, WildlifeRuntime.blocking(target), bearing, distance,
                false, () -> startSideStep(target, now));
        if (guard == GuardLogic.ShieldStep.SIDESTEP || guard == GuardLogic.ShieldStep.HOLD) {
            lastShield = guard == GuardLogic.ShieldStep.SIDESTEP ? "sidestep" : "hold";
            if (mode == Mode.FLANK) end(now, "shield");
            mode = guard == GuardLogic.ShieldStep.SIDESTEP ? Mode.SIDESTEP : Mode.HOLD;
            return;
        }
        if (mode == Mode.SIDESTEP || mode == Mode.HOLD) end(now, "shield gone");
        lastShield = guard == GuardLogic.ShieldStep.COMMIT ? "commit" : "-";
        if (mode == Mode.FLANK) {
            if (target != flankTarget) end(now, "target changed");
            else if (RaiderLogic.flankArrived(bearing, slot)) {
                arrivals++;
                end(now, "arrived");
            } else if (now >= flankUntil) {
                timeouts++;
                end(now, "timeout");
            } else if (distance <= RaiderLogic.FLANK_MIN) end(now, "close");
            else if (starved()) end(now, "starved");
            return;
        }
        int count = assign(target);
        long sinceHit = vindicator.getLastHurtMob() == null ? Long.MAX_VALUE
                : (long) vindicator.tickCount - vindicator.getLastHurtMobTimestamp();
        if (order > 0 && RaiderLogic.flank(count, distance, vindicator.isPatrolling(), now, lastFlankEnd)
                && RaiderLogic.flankTimingOk(sinceHit)) {
            mode = Mode.FLANK;
            flankTarget = target;
            flankUntil = now + RaiderLogic.FLANK_MAX_TICKS;
            nextPath = now;
            flanks++;
        }
    }

    /** Whether the target hit this vindicator since the last call (the vanilla last-hurt-by data). */
    private boolean hitByTarget(LivingEntity target) {
        int stamp = vindicator.getLastHurtByMobTimestamp();
        if (stamp == lastHurtStamp) return false;
        lastHurtStamp = stamp;
        return vindicator.getLastHurtByMob() == target;
    }

    private void thinkDisengage(LivingEntity target, long now, long elapsed) {
        if (hitByTarget(target)) {
            // Caught and hit: no more running, it fights back (the budget commit also keeps it from avoiding at once).
            budget.commit(now);
            disengageCooldownUntil = now + GuardLogic.DISENGAGE_COOLDOWN_TICKS;
            lastDisengage = "hit";
            end(now, "disengage hit");
            return;
        }
        corneredTicks = distance <= GuardLogic.CORNERED_DISTANCE ? (int) Math.min(corneredTicks + elapsed, 200) : 0;
        Raider ally = nearestRaider(GuardLogic.REGROUPED_RANGE + 1.0);
        boolean allyNear = ally != null && vindicator.distanceTo(ally) <= GuardLogic.REGROUPED_RANGE;
        budget.tick(now, true);
        GuardLogic.DisengageEnd why = GuardLogic.endDisengage(GuardLogic.Role.VINDICATOR, vindicator.getHealth(),
                vindicator.getMaxHealth(), disengageStart, now, allyNear, corneredTicks, budget);
        if (why == GuardLogic.DisengageEnd.NONE && starved()) why = GuardLogic.DisengageEnd.TIMEOUT;
        if (why == GuardLogic.DisengageEnd.NONE) return;
        if (why == GuardLogic.DisengageEnd.CORNERED) budget.commit(now);
        disengageCooldownUntil = now + GuardLogic.DISENGAGE_COOLDOWN_TICKS;
        lastDisengage = why.name().toLowerCase(Locale.ROOT);
        end(now, "disengage " + lastDisengage);
    }

    private void end(long now, String why) {
        if (mode == Mode.FLANK) {
            lastFlankEnd = now;
        }
        if (mode != Mode.VANILLA) lastEnd = why;
        mode = Mode.VANILLA;
        flankTarget = null;
        // We kept the axe raised while holding a move; without a target vanilla would show crossed arms again.
        if (vindicator.getTarget() == null) vindicator.setAggressive(false);
        forgive();
    }

    private Raider nearestRaider(double range) {
        List<Raider> near = vindicator.level().getEntitiesOfClass(Raider.class,
                AABB.ofSize(vindicator.position(), range * 2, 6.0, range * 2), r -> r != vindicator && r.isAlive());
        Raider best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Raider r : near) {
            double d = r.distanceToSqr(vindicator);
            if (d < bestDistance) {
                bestDistance = d;
                best = r;
            }
        }
        return best;
    }

    /** Walks a short way out and round (the recover beat); false when there is no standing spot there. */
    private boolean beginRetreat(LivingEntity target, long now, Mode kind, int ticks) {
        int side = Math.floorMod(AdapterMath.seed(vindicator.getUUID()) + recoverBeats, 2L) == 0 ? 1 : -1;
        double rel = TacticsLogic.backOffBearing(bearing, side);
        double[] p = TacticsLogic.pointAt(target.getX(), target.getZ(), target.getYHeadRot(), rel,
                Math.min(6.0, distance + TacticsLogic.BACK_OFF_DISTANCE));
        Vec3 spot = ground(p[0], p[1], target.getY());
        if (spot == null) return false;
        if (mode == Mode.FLANK) end(now, "recover");
        mode = kind;
        moveGoal = spot;
        moveStarted = false;
        timedUntil = now + Math.max(1, ticks);
        return true;
    }

    /** Starts the walk to the side of a raised shield; true when a complete path exists. */
    private boolean startSideStep(LivingEntity target, long now) {
        double rel = TacticsLogic.shieldSide(bearing, AdapterMath.seed(vindicator.getUUID()));
        double[] p = TacticsLogic.pointAt(target.getX(), target.getZ(), target.getYHeadRot(), rel, 2.0);
        Vec3 side = ground(p[0], p[1], target.getY());
        boolean reachable = side != null && walkTo(side, 1.0, true, now)
                && vindicator.getNavigation().getPath() != null && vindicator.getNavigation().getPath().canReach();
        if (!reachable) vindicator.getNavigation().stop();
        return reachable;
    }

    // Facing-relative slots among the vindicators chasing the same target (fixed small box, at most six).
    private int assign(LivingEntity target) {
        List<Vindicator> others = vindicator.level().getEntitiesOfClass(Vindicator.class,
                AABB.ofSize(target.position(), RaiderLogic.GROUP_RANGE * 2, 8.0, RaiderLogic.GROUP_RANGE * 2),
                other -> other.isAlive() && other.getTarget() == target);
        others.sort((a, b) -> a.getUUID().compareTo(b.getUUID()));
        int n = Math.min(others.size(), TacticsLogic.FLANK_SLOTS.length);
        double[] bearings = new double[n];
        int self = -1;
        float yaw = target.getYHeadRot();
        for (int i = 0; i < n; i++) {
            Vindicator v = others.get(i);
            bearings[i] = TacticsLogic.relativeBearing(target.getX(), target.getZ(), yaw, v.getX(), v.getZ());
            if (v == vindicator) self = i;
        }
        group = others.size();
        if (self < 0) {
            slot = 180f;
            order = TacticsLogic.FLANK_SLOTS.length - 1;
            return group;
        }
        TacticsLogic.Slots slots = TacticsLogic.assignFlankSlots(bearings);
        slot = slots.angles()[self];
        order = slots.order()[self];
        return group;
    }

    @Override
    protected void act(long now) {
        LivingEntity target = vindicator.getTarget();
        if (mode == Mode.VANILLA || target == null) return;
        // The interrupted melee goal's stop() lowered the axe (setAggressive(false)); it stays raised while we hold a move.
        vindicator.setAggressive(true);
        vindicator.getLookControl().setLookAt(target, 30f, 30f);
        switch (mode) {
            case HOLD -> vindicator.getNavigation().stop();
            case HESITATE -> {
                vindicator.getNavigation().stop();
                if (now >= timedUntil) thinkNow(now);
            }
            case RECOVER -> {
                if (!moveStarted && moveGoal != null && now >= nextMoveTry) {
                    Walk walk = walk(moveGoal, 1.0, true, now);
                    switch (GuardLogic.pathReaction(walk == Walk.STARTED, walk != Walk.REFUSED)) {
                        case STARTED -> moveStarted = true;
                        case RETRY_LATER -> nextMoveTry = now + REPATH_TICKS / 2;
                        case GIVE_UP -> end(now, "no path"); // a granted attempt failed: no retry storm
                    }
                }
                if (now >= timedUntil) thinkNow(now);
            }
            case DISENGAGE -> {
                if (hitByTarget(target)) thinkNow(now);
                if (!moveStarted && moveGoal != null) {
                    if (now < nextMoveTry) return;
                    Walk walk = walk(moveGoal, 1.0, true, now);
                    switch (GuardLogic.pathReaction(walk == Walk.STARTED, walk != Walk.REFUSED)) {
                        case STARTED -> moveStarted = true;
                        case RETRY_LATER -> nextMoveTry = now + REPATH_TICKS / 2;
                        case GIVE_UP -> {
                            disengageCooldownUntil = now + GuardLogic.DISENGAGE_COOLDOWN_TICKS;
                            lastDisengage = "no path";
                            end(now, "disengage no path");
                        }
                    }
                } else if (vindicator.getNavigation().isDone() && now >= nextPath
                        && vindicator.distanceTo(target) < GuardLogic.VINDICATOR_DISTANCE - 3.0) {
                    // Caught up with while standing: step away again (budgeted, at most twice a second).
                    Vec3 away = DefaultRandomPos.getPosAway(vindicator, 8, 4, target.position());
                    if (away != null && walk(away, 1.0, true, now) == Walk.STARTED) nextPath = now + REPATH_TICKS * 2;
                    else nextPath = now + REPATH_TICKS;
                }
            }
            case FLANK -> flankStep(target, now);
            default -> { }
        }
    }

    private void flankStep(LivingEntity target, long now) {
        if (now < nextPath && !vindicator.getNavigation().isDone()) return;
        double current = TacticsLogic.relativeBearing(target.getX(), target.getZ(), target.getYHeadRot(),
                vindicator.getX(), vindicator.getZ());
        double way = TacticsLogic.circleWaypoint(current, slot);
        double radius = Math.abs(TacticsLogic.wrap(way - slot)) < 1.0 ? RaiderLogic.FLANK_RADIUS : RaiderLogic.FLANK_RADIUS + 0.5;
        double[] p = TacticsLogic.pointAt(target.getX(), target.getZ(), target.getYHeadRot(), way, radius);
        Vec3 goal = ground(p[0], p[1], target.getY());
        if (goal == null) {
            end(now, "no ground");
            return;
        }
        Walk walk = walk(goal, 1.0, false, now);
        if (walk == Walk.STARTED) nextPath = now + REPATH_TICKS;
        else if (walk == Walk.NO_PATH) end(now, "no path"); // a granted attempt failed: no retry storm on the budget
    }

    /** A standing spot at (x, z) within one block of the reference height, or null. */
    private Vec3 ground(double x, double z, double refY) {
        BlockPos base = BlockPos.containing(x, refY, z);
        for (int dy : new int[] {0, 1, -1}) {
            BlockPos pos = base.above(dy);
            if (!vindicator.level().isLoaded(pos)) return null;
            if (!vindicator.level().getBlockState(pos).blocksMotion()
                    && !vindicator.level().getBlockState(pos.above()).blocksMotion()
                    && vindicator.level().getBlockState(pos.below()).blocksMotion()) {
                return new Vec3(x, pos.getY(), z);
            }
        }
        return null;
    }

    @Override
    protected String tacticSummary() {
        return String.format(Locale.ROOT, "group=%d slot=%.0f order=%d bearing=%.0f flanks=%d arrivals=%d timeouts=%d"
                + " lastEnd=%s shield=%s holds=%d sideSteps=%d disengages=%d(%s) recoverBeats=%d hesitations=%d"
                + " avoided=%d commits=%d", group, slot, order, bearing, flanks, arrivals, timeouts, lastEnd, lastShield,
                shield.holds(), shield.sideSteps(), disengages, lastDisengage, recoverBeats, hesitations,
                budget.avoided(), budget.commits());
    }

    @Override
    protected String detail(long now) {
        return tacticSummary() + String.format(Locale.ROOT, " distance=%s flankLeft=%d patrolling=%s aggressive=%s raid=%s"
                        + " health=%.0f%% commitLeft=%d",
                distance != distance ? "-" : String.format(Locale.ROOT, "%.1f", distance),
                mode == Mode.FLANK ? Math.max(0, flankUntil - now) : 0, vindicator.isPatrolling(), vindicator.isAggressive(),
                vindicator.getCurrentRaid() != null, 100.0 * vindicator.getHealth() / vindicator.getMaxHealth(),
                budget.commitLeft(now));
    }
}
