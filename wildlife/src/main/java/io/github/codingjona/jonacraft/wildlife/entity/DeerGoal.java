package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.AnimalMind;
import io.github.codingjona.jonacraft.wildlife.DeerLogic;
import io.github.codingjona.jonacraft.wildlife.DeerLogic.CalfMode;
import io.github.codingjona.jonacraft.wildlife.DeerLogic.Flee;
import io.github.codingjona.jonacraft.wildlife.DeerLogic.FleeStep;
import io.github.codingjona.jonacraft.wildlife.DeerLogic.HoldReason;
import io.github.codingjona.jonacraft.wildlife.HerdLogic;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.Locomotion.IdleAct;
import io.github.codingjona.jonacraft.wildlife.Needs;
import io.github.codingjona.jonacraft.wildlife.Needs.Activity;
import io.github.codingjona.jonacraft.wildlife.PathBudget;
import io.github.codingjona.jonacraft.wildlife.PerceptionSnapshot;
import io.github.codingjona.jonacraft.wildlife.Spot;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector.Decision;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector.Status;
import io.github.codingjona.jonacraft.wildlife.WildlifeAction;
import io.github.codingjona.jonacraft.wildlife.entity.DeerEntity.Posture;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The deer's whole behaviour. The pure {@link AnimalMind} picks FORAGE, DRINK, REST, FLEE or IDLE from needs
 * and a bounded perception; this goal carries the choice out through navigation (budgeted paths, gait speeds
 * ramped by {@link SmoothMoveControl}). While IDLE it runs the idle scheduler (glances, sniffing, small shifts)
 * and keeps loose herd spacing; when fleeing, herd members follow the lowest-UUID fleeing neighbour.
 */
final class DeerGoal extends Goal {
    static final double COHESION_RADIUS = 7.0;
    static final double SEPARATION_RADIUS = 1.6;
    private static final double HERD_RANGE = 24.0;
    private static final double PLAYER_RANGE = 12.0;
    private static final double WOLF_RANGE = 10.0;
    private static final float HERD_ALARM = 0.7f;
    private static final int SAMPLES = 6;
    private static final int SAMPLE_RADIUS = 6;
    private static final int CONSUME_TICKS = 60;
    private static final int FLEE_REPATH_TICKS = 20;
    private static final int THREAT_MEMORY_TICKS = 100;
    /** Adults also hold back for calves of the herd (not only their own) within this distance. */
    private static final double GUARD_RANGE = 10.0;
    private static final int CALF_FOLLOW_REPATH_TICKS = 20;
    private static final int CALF_RUN_REPATH_TICKS = 10;

    private final DeerEntity deer;
    private boolean scheduled;
    private long nextDecision;
    private Status pending = Status.RUNNING;
    private Activity activity = Activity.IDLE;
    private WildlifeAction action = WildlifeAction.IDLE;
    private Spot target;
    private boolean consuming;
    private boolean needsPath = true;
    private long phaseUntil;
    private int refusals;
    private Vec3 threatPos;
    // The threat as an entity when it is one (player, wolf): its position is re-read every tick of a flight.
    private Entity threatEntity;
    private long threatSeen = Long.MIN_VALUE;
    private long directThreatSeen = Long.MIN_VALUE;
    private float threat;
    private Vec3 fleeDestination;
    private long nextFleePath;
    private boolean leader = true;
    private long idleSlot = Long.MIN_VALUE;
    private IdleAct idleAct = IdleAct.STAND;
    private int herdSize;
    private double herdDistance;
    private final double[] herdX = new double[HerdLogic.MAX_NEIGHBOURS];
    private final double[] herdZ = new double[HerdLogic.MAX_NEIGHBOURS];
    private final DeerEntity[] neighbours = new DeerEntity[HerdLogic.MAX_NEIGHBOURS];
    private DeerEntity fleeLeader;
    // Family state. Calf side: mode towards the mother. Adult side: own calves and the calf furthest behind.
    private CalfMode calfMode = CalfMode.NO_MOTHER;
    private double motherDistance = -1;
    private boolean following;
    private long motherLostSince = Long.MIN_VALUE;
    private long nextAdoptTry = Long.MIN_VALUE;
    private int reunions;
    private long nextCalfPath;
    private long lastCall = -1_000_000L;
    private long lastAlarm = -1_000_000L;
    private int alarms;
    private int orphanCalls;
    private DeerEntity ownCalf;
    private double ownCalfDistance;
    private int calves;
    private DeerEntity laggingCalf;
    private double calfLag;
    private FleeStep fleeStep = FleeStep.RUN;
    // Holding back for a calf (adult side): whose calf, since when, how long waited, cooldown, progress check.
    private boolean laggingOwn;
    private boolean herdHurt;
    private long holdSince = Long.MIN_VALUE;
    private long waitTicks;
    private long holdCooldownUntil = -1_000_000L;
    private double threatAtHoldStart = Double.NaN;
    private double progressRef;
    private long progressAt;
    private boolean calfProgressing = true;
    private HoldReason holdReason = HoldReason.NO_CALF;
    private HoldReason holdEnd;
    private int cooldowns;
    private int calls, answers, adoptions, returns, waits, slowed;
    private int calfPaths, calfNoPath, sidesteps;
    // Calf side: progress towards the mother while following, and the sidestep around a blocking mob.
    private double calfProgressRef, calfProgressX, calfProgressZ;
    private long calfProgressAt = Long.MIN_VALUE;
    private long sidestepUntil = Long.MIN_VALUE;
    private int sidestepSide = 1;

    DeerGoal(DeerEntity deer) {
        this.deer = deer;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override public boolean canUse() { return deer.isAlive() && !deer.level().isClientSide(); }
    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void stop() {
        // Interrupted: by panic after being hurt (run), or by breeding/tempting (stand); decide afresh afterwards.
        deer.getNavigation().stop();
        boolean panic = deer.getLastHurtByMob() != null || deer.isOnFire() || deer.isFreezing();
        deer.setPosture(panic ? Posture.FLEE : Posture.STAND);
        consuming = false;
        needsPath = true;
        activity = panic ? Activity.FLEEING : Activity.IDLE;
    }

    @Override
    public void tick() {
        long now = deer.level().getGameTime();
        int interval = deer.control().tier().decisionInterval();
        if (!scheduled) {
            nextDecision = AdapterMath.firstDecisionTick(now, deer.getId(), interval);
            scheduled = true;
        }
        if (AdapterMath.decisionDue(now, nextDecision, interval)) {
            nextDecision = now + interval;
            think(now);
            if (deer.isBaby()) decideCalf(now);
        }
        if (deer.isBaby() && calfMode != CalfMode.NO_MOTHER) {
            calf(now);
            return;
        }
        if (pending != Status.RUNNING) return;
        switch (action) {
            case FORAGE -> travelThenConsume(now, true);
            case DRINK -> travelThenConsume(now, false);
            case REST -> rest();
            case FLEE -> flee(now);
            default -> idle(now);
        }
    }

    private void think(long now) {
        AnimalMind mind = deer.mind();
        boolean reported = pending != Status.RUNNING;
        Decision decision = mind.think(now, activity, perceive(now), pending);
        pending = Status.RUNNING;
        if (decision.action() != WildlifeAction.FLEE) directThreatSeen = Long.MIN_VALUE;
        if (decision.action() == WildlifeAction.FLEE && action != WildlifeAction.FLEE && !deer.isBaby()
                && directThreatSeen != Long.MIN_VALUE
                && AdapterMath.elapsedTicks(now, lastAlarm) >= DeerLogic.ALARM_COOLDOWN_TICKS) {
            // Only a deer that saw the threat itself snorts; the herd hears it and follows the flight.
            lastAlarm = now;
            alarms++;
            deer.call(WildlifeSounds.DEER_ALARM);
        }
        if (reported || decision.action() != action || !Objects.equals(decision.target(), target)) {
            deer.getNavigation().stop();
            action = decision.action();
            target = decision.target();
            consuming = false;
            needsPath = true;
            activity = Activity.IDLE;
            idleSlot = Long.MIN_VALUE;
            refusals = 0;
            fleeStep = FleeStep.RUN;
            holdSince = Long.MIN_VALUE;
            if (action != WildlifeAction.FLEE) herdHurt = false;
        }
    }

    private PerceptionSnapshot perceive(long now) {
        Level level = deer.level();
        threat = 0f;
        Vec3 seen = null;
        Entity seenEntity = null;
        Player player = level.getNearestPlayer(deer, PLAYER_RANGE);
        // A player holding deer food is no threat: the vanilla tempt goal lets the deer follow them instead.
        if (player != null && !player.isSpectator() && player.isAlive()
                && !DeerEntity.isDeerFood(player.getMainHandItem()) && !DeerEntity.isDeerFood(player.getOffhandItem())) {
            float t = AdapterMath.threatFromDistance(deer.distanceTo(player), PLAYER_RANGE, player.isShiftKeyDown());
            if (t > threat) {
                threat = t;
                seen = player.position();
                seenEntity = player;
            }
        }
        for (Wolf wolf : level.getEntitiesOfClass(Wolf.class, deer.getBoundingBox().inflate(WOLF_RANGE, 4.0, WOLF_RANGE),
                w -> w.isAlive() && !w.isTame())) {
            float t = AdapterMath.threatFromDistance(deer.distanceTo(wolf), WOLF_RANGE, false);
            if (t > threat) {
                threat = t;
                seen = wolf.position();
                seenEntity = wolf;
            }
        }
        Vec3 startle = deer.startlePos(now);
        if (startle != null) {
            threat = 1f;
            seen = startle;
            seenEntity = null;
        }
        if (threat > 0f) directThreatSeen = now;
        // Herd: a fixed small box, at most MAX_NEIGHBOURS members used. A fleeing neighbour alarms this deer.
        List<DeerEntity> herd = level.getEntitiesOfClass(DeerEntity.class,
                deer.getBoundingBox().inflate(HERD_RANGE, 6.0, HERD_RANGE), other -> other != deer && other.isAlive());
        herdSize = Math.min(herd.size(), HerdLogic.MAX_NEIGHBOURS);
        fleeLeader = null;
        for (int i = 0; i < herdSize; i++) {
            DeerEntity other = herd.get(i);
            herdX[i] = other.getX();
            herdZ[i] = other.getZ();
            neighbours[i] = other;
            DeerGoal theirs = other.goal();
            if (theirs != null && theirs.action == WildlifeAction.FLEE && theirs.threatPos != null) {
                // Only a deer that perceived the threat itself during this flight spreads alarm; second-hand
                // alarm is not passed on again, otherwise a herd would frighten itself forever.
                boolean firstHand = theirs.directThreatSeen != Long.MIN_VALUE;
                if (firstHand && threat < HERD_ALARM && seen == null) {
                    threat = Math.max(threat, HERD_ALARM);
                    seen = theirs.threatPos;
                    seenEntity = theirs.threatEntity;
                }
                // Calves run to their mothers and never lead the herd's flight.
                if (!other.isBaby() && (fleeLeader == null || other.getUUID().compareTo(fleeLeader.getUUID()) < 0)) {
                    fleeLeader = other;
                }
            }
        }
        if (!deer.isBaby()) perceiveCalves(herd, seen != null ? seen : threatPos);
        double[] centre = HerdLogic.centroid(herdX, herdZ, herdSize);
        herdDistance = centre == null ? 0.0 : Math.hypot(centre[0] - deer.getX(), centre[1] - deer.getZ());
        leader = fleeLeader == null || deer.getUUID().compareTo(fleeLeader.getUUID()) < 0;
        for (int i = herdSize; i < neighbours.length; i++) neighbours[i] = null;
        if (seen != null) {
            threatPos = seen;
            threatEntity = seenEntity;
            threatSeen = now;
        }
        Needs needs = deer.mind().needs();
        long round = now / Math.max(1, deer.control().tier().decisionInterval());
        Spot food = needs.hunger() >= UtilitySelector.MIN_NEED ? sampleGrass(round) : null;
        Spot water = needs.thirst() >= UtilitySelector.MIN_NEED ? sampleWater(round) : null;
        // Never lie down away from the herd: a straggler walks back first.
        boolean safeRest = threat <= 0f && deer.onGround() && !deer.isInWater()
                && (herdSize == 0 || herdDistance <= COHESION_RADIUS * 1.5);
        return new PerceptionSnapshot(deer.getBlockX(), deer.getBlockY(), deer.getBlockZ(), threat, food, water, safeRest);
    }

    private static boolean grazable(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(BlockTags.ANIMALS_SPAWNABLE_ON);
    }

    // The block underfoot first, then a fixed number of nearby columns (one heightmap and one block read each).
    private Spot sampleGrass(long round) {
        Level level = deer.level();
        BlockPos feet = deer.blockPosition();
        if (grazable(level.getBlockState(feet.below()))) return new Spot(feet.getX(), feet.getY(), feet.getZ());
        long seed = AdapterMath.seed(deer.getUUID());
        for (int i = 0; i < SAMPLES; i++) {
            int x = feet.getX() + AdapterMath.sampleOffset(seed, round, i * 2, SAMPLE_RADIUS);
            int z = feet.getZ() + AdapterMath.sampleOffset(seed, round, i * 2 + 1, SAMPLE_RADIUS);
            if (!level.isLoaded(new BlockPos(x, feet.getY(), z))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (Math.abs(y - feet.getY()) <= 3 && grazable(level.getBlockState(new BlockPos(x, y - 1, z)))) {
                return new Spot(x, y, z);
            }
        }
        return null;
    }

    private Spot sampleWater(long round) {
        Level level = deer.level();
        BlockPos feet = deer.blockPosition();
        long seed = AdapterMath.seed(deer.getUUID());
        for (int i = 0; i < SAMPLES; i++) {
            int x = feet.getX() + AdapterMath.sampleOffset(seed, round, 20 + i * 2, 8);
            int z = feet.getZ() + AdapterMath.sampleOffset(seed, round, 21 + i * 2, 8);
            if (!level.isLoaded(new BlockPos(x, feet.getY(), z))) continue;
            for (int dy = 0; dy >= -2; dy--) {
                BlockPos pos = new BlockPos(x, feet.getY() + dy, z);
                if (level.getFluidState(pos).is(FluidTags.WATER) && level.getBlockState(pos.above()).isAir()) {
                    return new Spot(x, pos.getY(), z);
                }
            }
        }
        return null;
    }

    private double gaitSpeed() {
        Needs n = deer.mind().needs();
        float urgency = switch (action) {
            case FLEE -> Math.max(n.fear(), threat);
            case FORAGE -> n.hunger();
            case DRINK -> n.thirst();
            default -> 0f;
        };
        return Locomotion.groundGait(action, urgency).speed();
    }

    // Budgeted path start; false when nothing was started this tick.
    private boolean walkTo(double x, double y, double z, double speed, boolean urgent, long now) {
        if (!deer.level().isLoaded(BlockPos.containing(x, y, z))) return false;
        if (!WildlifeRuntime.budget().tryAcquire(now, deer.getId(), urgent)) {
            refusals++;
            return false;
        }
        refusals = 0;
        return deer.getNavigation().moveTo(x, y, z, speed);
    }

    private void travelThenConsume(long now, boolean food) {
        if (target == null) {
            report(Status.BLOCKED, now);
            return;
        }
        double cx = target.x() + 0.5, cy = target.y(), cz = target.z() + 0.5;
        if (consuming) {
            deer.getLookControl().setLookAt(cx, cy, cz);
            if (now >= phaseUntil) {
                if (food) deer.mind().rememberFood(target, now);
                else deer.mind().rememberWater(target, now);
                report(Status.COMPLETED, now);
            }
            return;
        }
        deer.setPosture(threat > 0f ? Posture.ALERT : Posture.STAND);
        if (AdapterMath.withinReach(deer.getX() - cx, deer.getY() - cy, deer.getZ() - cz, food ? 1.2 : 2.2, 2.5)) {
            deer.getNavigation().stop();
            BlockPos pos = new BlockPos(target.x(), target.y(), target.z());
            boolean valid = food ? grazable(deer.level().getBlockState(pos.below()))
                    : deer.level().getFluidState(pos).is(FluidTags.WATER);
            if (!valid) {
                report(Status.BLOCKED, now);
                return;
            }
            consuming = true;
            phaseUntil = now + CONSUME_TICKS;
            activity = food ? Activity.EATING : Activity.DRINKING;
            deer.setPosture(food ? Posture.GRAZE : Posture.DRINK);
            return;
        }
        if (needsPath) {
            if (!walkTo(cx, cy, cz, gaitSpeed(), false, now)) {
                if (PathBudget.starved(refusals) || refusals == 0) report(Status.BLOCKED, now);
                return;
            }
            needsPath = false;
            activity = Activity.MOVING;
        } else if (deer.getNavigation().isDone()) {
            report(Status.BLOCKED, now);
        }
    }

    private void rest() {
        deer.getNavigation().stop();
        activity = Activity.RESTING;
        deer.setPosture(Posture.LIE);
    }

    private void flee(long now) {
        FleeStep step = holdForCalf(now);
        if (step == FleeStep.WAIT && laggingCalf != null) {
            deer.getNavigation().stop();
            deer.getLookControl().setLookAt(laggingCalf, 30f, 30f);
            deer.setPosture(Posture.ALERT);
            needsPath = true;
            activity = Activity.FLEEING;
            return;
        }
        deer.setPosture(Posture.FLEE);
        if (!deer.getNavigation().isDone()) deer.getNavigation().setSpeedModifier(fleeSpeed());
        if ((needsPath || deer.getNavigation().isDone()) && now >= nextFleePath) {
            Vec3 destination = null;
            if (!leader && fleeLeader != null && fleeLeader.goal() != null && fleeLeader.goal().fleeDestination != null) {
                // Follow the herd's leader: same destination, shifted by an individual offset so nobody stacks.
                long seed = AdapterMath.seed(deer.getUUID());
                destination = fleeLeader.goal().fleeDestination.add(AdapterMath.sampleOffset(seed, 1, 0, 3), 0,
                        AdapterMath.sampleOffset(seed, 1, 1, 3));
            } else if (threatPos != null && AdapterMath.elapsedTicks(now, threatSeen) <= THREAT_MEMORY_TICKS) {
                destination = DefaultRandomPos.getPosAway(deer, 16, 7, threatPos);
            }
            if (destination == null) {
                activity = Activity.IDLE;
                return;
            }
            if (walkTo(destination.x, destination.y, destination.z, fleeSpeed(), true, now)) {
                needsPath = false;
                nextFleePath = now + FLEE_REPATH_TICKS;
                fleeDestination = destination;
            }
        }
        activity = deer.getNavigation().isDone() ? Activity.IDLE : Activity.FLEEING;
    }

    // Calm life: herd spacing first, otherwise one scheduled act per idle slot.
    private void idle(long now) {
        activity = deer.getNavigation().isDone() ? Activity.IDLE : Activity.MOVING;
        long slot = Locomotion.idleSlot(now, deer.getId());
        if (slot == idleSlot) {
            if (idleAct == IdleAct.SNIFF && deer.getNavigation().isDone()) deer.setPosture(Posture.GRAZE);
            return;
        }
        idleSlot = slot;
        deer.setPosture(threat > 0f ? Posture.ALERT : Posture.STAND);
        if (ownCalf != null && DeerLogic.motherReturns(ownCalfDistance)) {
            // A mother does not wander off: she walks back to a calf that has fallen behind (or called for her).
            idleAct = IdleAct.SHIFT;
            deer.getLookControl().setLookAt(ownCalf, 30f, 30f);
            double speed = ownCalfDistance > 2 * DeerLogic.RETURN_DISTANCE
                    ? Locomotion.Gait.TROT.speed() : Locomotion.Gait.WALK.speed();
            if (walkTo(ownCalf.getX(), ownCalf.getY(), ownCalf.getZ(), speed, false, now)) returns++;
            else idleSlot = Long.MIN_VALUE; // not this budget slot: try again next tick
            return;
        }
        float sociability = deer.mind().personality().sociability();
        double[] group = Locomotion.groupVector(deer.getX(), deer.getZ(), herdX, herdZ, herdSize,
                COHESION_RADIUS * (1.0 - sociability / 3.0), SEPARATION_RADIUS);
        double pull = Math.hypot(group[0], group[1]);
        if (pull > 0.05) {
            idleAct = IdleAct.SHIFT;
            double step = HerdLogic.shouldRegroup(herdDistance, 0, COHESION_RADIUS, sociability, herdSize)
                    ? Math.min(herdDistance, 8.0) : 2.0;
            double x = deer.getX() + group[0] / pull * step, z = deer.getZ() + group[1] / pull * step;
            int y = deer.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            if (Math.abs(y - deer.getY()) <= 4) walkTo(x, y, z, Locomotion.Gait.WALK.speed(), false, now);
            return;
        }
        idleAct = Locomotion.idleAct(AdapterMath.seed(deer.getUUID()), slot);
        float yaw = deer.getYRot();
        switch (idleAct) {
            case LOOK_LEFT -> glance(yaw - 70f);
            case LOOK_RIGHT -> glance(yaw + 70f);
            case LOOK_BACK -> {
                glance(yaw + 150f);
                deer.setPosture(Posture.ALERT);
            }
            case SHIFT -> {
                Vec3 spot = DefaultRandomPos.getPos(deer, 5, 2);
                if (spot != null) walkTo(spot.x, spot.y, spot.z, Locomotion.Gait.WALK.speed(), false, now);
            }
            default -> { }
        }
    }

    /**
     * Holding back for a calf, re-evaluated every tick of a flight (the rules are {@link DeerLogic#fleeStep}): the
     * threat's and the calf's positions are re-read, a calf that is leashed, riding or not getting nearer holds
     * nobody, and damage to this deer, the calf or a herd neighbour ends every hold for the rest of the flight.
     */
    private FleeStep holdForCalf(long now) {
        if (threatEntity != null) {
            if (threatEntity.isAlive() && !threatEntity.isRemoved() && threatEntity.level() == deer.level()) {
                threatPos = threatEntity.position();
            } else {
                threatEntity = null;
            }
        }
        if (laggingCalf != null && (!laggingCalf.isAlive() || laggingCalf.isRemoved())) laggingCalf = null;
        double tx = threatPos == null ? Double.NaN : threatPos.x, tz = threatPos == null ? Double.NaN : threatPos.z;
        calfLag = laggingCalf == null ? 0.0
                : DeerLogic.lagBehind(deer.getX(), deer.getZ(), laggingCalf.getX(), laggingCalf.getZ(), tx, tz);
        if (deer.hurtTime > 0 || (laggingCalf != null && laggingCalf.hurtTime > 0)) herdHurt = true;
        for (int i = 0; i < herdSize && !herdHurt; i++) {
            DeerEntity other = neighbours[i];
            if (other != null && other.hurtTime > 0 && deer.distanceToSqr(other) <= GUARD_RANGE * GUARD_RANGE) {
                herdHurt = true;
            }
        }
        double threatDistance = threatPos == null ? Double.NaN : Math.hypot(tx - deer.getX(), tz - deer.getZ());
        boolean holding = fleeStep != FleeStep.RUN && holdSince != Long.MIN_VALUE;
        if (holding && AdapterMath.elapsedTicks(now, progressAt) >= DeerLogic.PROGRESS_WINDOW_TICKS) {
            calfProgressing = DeerLogic.progressing(progressRef, calfLag);
            progressRef = calfLag;
            progressAt = now;
        }
        boolean calfFree = laggingCalf != null && !laggingCalf.isLeashed() && !laggingCalf.isPassenger()
                && (!holding || calfProgressing);
        Flee flee = DeerLogic.fleeStep(calfLag, threatDistance, laggingOwn, calfFree, herdHurt, now < holdCooldownUntil,
                holding ? threatAtHoldStart : Double.NaN, holding ? AdapterMath.elapsedTicks(now, holdSince) : 0L,
                holding ? waitTicks : 0L);
        FleeStep step = flee.step();
        if (DeerLogic.startsCooldown(fleeStep, flee)) {
            holdCooldownUntil = now + DeerLogic.HOLD_COOLDOWN_TICKS;
            cooldowns++;
        }
        if (fleeStep != FleeStep.RUN && step == FleeStep.RUN) {
            holdEnd = flee.reason();
            holdSince = Long.MIN_VALUE;
            needsPath = true;
        } else if (step != FleeStep.RUN && !holding) {
            holdSince = now;
            waitTicks = 0;
            threatAtHoldStart = threatDistance;
            progressRef = calfLag;
            progressAt = now;
            calfProgressing = true;
        }
        if (step != fleeStep) {
            if (step == FleeStep.WAIT) waits++;
            else if (step == FleeStep.SLOW) slowed++;
        }
        if (step == FleeStep.WAIT) waitTicks++;
        fleeStep = step;
        holdReason = flee.reason();
        return step;
    }

    private double fleeSpeed() {
        return DeerLogic.fleeSpeed(fleeStep == FleeStep.WAIT ? FleeStep.SLOW : fleeStep, gaitSpeed());
    }

    // ---- Family ---------------------------------------------------------------------------------------------

    // Adult side, at decision time: own calves (any distance in the herd box) and the calf furthest behind in a
    // flight among own calves and calves of the herd within GUARD_RANGE.
    private void perceiveCalves(List<DeerEntity> herd, Vec3 threatAt) {
        ownCalf = null;
        ownCalfDistance = 0.0;
        calves = 0;
        laggingCalf = null;
        calfLag = 0.0;
        laggingOwn = false;
        DeerEntity otherCalf = null;
        double otherLag = 0.0;
        UUID me = deer.getUUID();
        double tx = threatAt == null ? Double.NaN : threatAt.x, tz = threatAt == null ? Double.NaN : threatAt.z;
        for (DeerEntity other : herd) {
            if (!other.isBaby()) continue;
            boolean mine = me.equals(other.motherId());
            double d = deer.distanceTo(other);
            if (!mine && d > GUARD_RANGE) continue;
            double lag = DeerLogic.lagBehind(deer.getX(), deer.getZ(), other.getX(), other.getZ(), tx, tz);
            if (mine) {
                calves++;
                if (ownCalf == null || d < ownCalfDistance) {
                    ownCalf = other;
                    ownCalfDistance = d;
                }
                if (lag > calfLag) {
                    calfLag = lag;
                    laggingCalf = other;
                    laggingOwn = true;
                }
            } else if (lag > otherLag) {
                otherLag = lag;
                otherCalf = other;
            }
        }
        // Her own calf first; somebody else's calf only when none of her own is behind.
        if (!(calfLag > DeerLogic.KEEP_LAG) && otherLag > calfLag) {
            calfLag = otherLag;
            laggingCalf = otherCalf;
            laggingOwn = false;
        }
    }

    // Calf side, at decision time: find (or adopt) the mother and choose the mode towards her.
    private void decideCalf(long now) {
        DeerEntity mother = deer.mother();
        DeerEntity birthMother = deer.returnedBirthMother();
        if (birthMother != null && birthMother != mother) {
            // The real mother turned up again after the calf was fostered: it goes back to her.
            deer.reunite(birthMother);
            mother = birthMother;
            reunions++;
        }
        if (mother == null) {
            if (motherLostSince == Long.MIN_VALUE) motherLostSince = now;
            if (DeerLogic.shouldAdopt(deer.motherId() != null, deer.motherDead(),
                    AdapterMath.elapsedTicks(now, motherLostSince)) && now >= nextAdoptTry) {
                nextAdoptTry = now + DeerLogic.MOTHER_LOST_TICKS;
                adopt();
                mother = deer.mother();
            }
        }
        if (mother != null) motherLostSince = Long.MIN_VALUE;
        motherDistance = mother == null ? -1.0 : deer.distanceTo(mother);
        DeerGoal hers = mother == null ? null : mother.goal();
        boolean motherFleeing = hers != null && hers.action == WildlifeAction.FLEE;
        boolean motherResting = mother != null && mother.posture() == Posture.LIE;
        CalfMode mode = DeerLogic.calfMode(motherDistance, motherFleeing, motherResting,
                action == WildlifeAction.FLEE, following);
        if (mode != calfMode) {
            nextCalfPath = now;
            calfProgressAt = Long.MIN_VALUE;
            sidestepUntil = Long.MIN_VALUE;
            if (calfMode == CalfMode.NO_MOTHER) deer.getNavigation().stop();
        }
        calfMode = mode;
        following = mode == CalfMode.FOLLOW || mode == CalfMode.RUN_TO_MOTHER;
        if (mother != null) orphanCalls = 0;
        if (DeerLogic.calfCalls(mode, motherDistance, AdapterMath.elapsedTicks(now, lastCall), orphanCalls)) {
            lastCall = now;
            calls++;
            if (mode == CalfMode.NO_MOTHER) orphanCalls++;
            deer.call(WildlifeSounds.DEER_CALF);
            if (hers != null) hers.hearCalf(deer, now);
        }
    }

    // The mother hears her calf call: she turns to it and, if it is far, walks back in her next idle slot.
    private void hearCalf(DeerEntity calf, long now) {
        answers++;
        ownCalf = calf;
        ownCalfDistance = deer.distanceTo(calf);
        idleSlot = Long.MIN_VALUE;
        if (action != WildlifeAction.FLEE && AdapterMath.elapsedTicks(now, lastCall) >= DeerLogic.CALL_COOLDOWN_TICKS) {
            // A soft contact grunt back, so the calf (and the player) can hear where she is.
            lastCall = now;
            deer.call(WildlifeSounds.DEER_AMBIENT);
        }
        if (action == WildlifeAction.IDLE) deer.getLookControl().setLookAt(calf, 30f, 30f);
    }

    // An orphan (mother dead or never known, or out of reach for minutes) takes the nearest doe, or the nearest
    // adult, as mother; a mother that was only out of reach stays remembered and gets the calf back on return.
    private void adopt() {
        // One query also catches the other calves (a little wider, they may trail their mother), to know which
        // does already have one. Every adult in range is a candidate; pickFoster scans them all for the nearest.
        double reach = DeerLogic.MOTHER_RANGE + DeerLogic.FOLLOW_START;
        List<DeerEntity> near = deer.level().getEntitiesOfClass(DeerEntity.class,
                deer.getBoundingBox().inflate(reach, 6.0, reach), other -> other != deer && other.isAlive());
        Set<UUID> mothers = new HashSet<>();
        List<DeerEntity> adults = new ArrayList<>();
        for (DeerEntity other : near) {
            if (!other.isBaby()) adults.add(other);
            else if (other.motherId() != null) mothers.add(other.motherId());
        }
        int n = adults.size();
        double[] distance = new double[n];
        boolean[] adult = new boolean[n];
        boolean[] antlers = new boolean[n];
        boolean[] hasCalf = new boolean[n];
        for (int i = 0; i < n; i++) {
            DeerEntity other = adults.get(i);
            distance[i] = deer.distanceTo(other);
            adult[i] = true;
            antlers[i] = other.hasAntlers();
            hasCalf[i] = mothers.contains(other.getUUID());
        }
        int pick = DeerLogic.pickFoster(distance, adult, antlers, hasCalf, n);
        if (pick >= 0) {
            deer.foster(adults.get(pick));
            adoptions++;
        }
    }

    // A calf with a mother: stay close, copy her grazing, lie down beside her, run to her when she flees.
    private void calf(long now) {
        DeerEntity mother = deer.mother();
        if (mother == null) {
            calfMode = CalfMode.NO_MOTHER;
            following = false;
            return;
        }
        double distance = deer.distanceTo(mother);
        switch (calfMode) {
            case LIE_BY -> {
                deer.getNavigation().stop();
                deer.setPosture(Posture.LIE);
                activity = Activity.RESTING;
            }
            case STAY -> {
                activity = deer.getNavigation().isDone() ? Activity.IDLE : Activity.MOVING;
                deer.setPosture(mother.posture() == Posture.GRAZE ? Posture.GRAZE : Posture.STAND);
                long slot = Locomotion.idleSlot(now, deer.getId());
                if (slot != idleSlot) {
                    idleSlot = slot;
                    idleAct = Locomotion.idleAct(AdapterMath.seed(deer.getUUID()), slot);
                    if (idleAct == IdleAct.LOOK_LEFT || idleAct == IdleAct.LOOK_RIGHT) {
                        glance(deer.getYRot() + (idleAct == IdleAct.LOOK_LEFT ? -70f : 70f));
                    } else {
                        deer.getLookControl().setLookAt(mother, 20f, 20f);
                    }
                }
            }
            default -> {
                boolean run = calfMode == CalfMode.RUN_TO_MOTHER;
                deer.setPosture(run ? Posture.FLEE : Posture.STAND);
                activity = run ? Activity.FLEEING : Activity.MOVING;
                if (!run && distance <= DeerLogic.FOLLOW_STOP) {
                    deer.getNavigation().stop();
                    following = false;
                    calfMode = CalfMode.STAY;
                    return;
                }
                // Walking around something: let the sidestep finish (or time out) before heading for her again.
                if (now < sidestepUntil && !deer.getNavigation().isDone()) return;
                if (calfProgressAt == Long.MIN_VALUE || calfProgressRef - distance >= DeerLogic.CALF_MIN_PROGRESS) {
                    calfProgressRef = distance;
                    calfProgressAt = now;
                    calfProgressX = deer.getX();
                    calfProgressZ = deer.getZ();
                } else if (DeerLogic.calfStuck(calfProgressRef, distance,
                        Math.hypot(deer.getX() - calfProgressX, deer.getZ() - calfProgressZ),
                        AdapterMath.elapsedTicks(now, calfProgressAt))) {
                    // Paths ignore mobs: a straight walk into a deer that does not give way never ends. Step aside;
                    // keep the side while it works, switch when no path leads there.
                    double[] step = DeerLogic.sidestep(mother.getX() - deer.getX(), mother.getZ() - deer.getZ(),
                            sidestepSide);
                    int refusedBefore = refusals;
                    double speed = DeerLogic.calfGait(calfMode, distance).speed();
                    if (walkTo(deer.getX() + step[0], deer.getY(), deer.getZ() + step[1], speed, run, now)) {
                        sidesteps++;
                        sidestepUntil = now + DeerLogic.SIDESTEP_TICKS;
                        nextCalfPath = sidestepUntil;
                    } else if (refusals != refusedBefore + 1) {
                        sidestepSide = -sidestepSide;
                    } else {
                        return;
                    }
                    calfProgressRef = distance;
                    calfProgressAt = now;
                    calfProgressX = deer.getX();
                    calfProgressZ = deer.getZ();
                    return;
                }
                if (now >= nextCalfPath || deer.getNavigation().isDone()) {
                    double speed = DeerLogic.calfGait(calfMode, distance).speed();
                    int refusedBefore = refusals;
                    if (walkTo(mother.getX(), mother.getY(), mother.getZ(), speed, run, now)) {
                        nextCalfPath = now + (run ? CALF_RUN_REPATH_TICKS : CALF_FOLLOW_REPATH_TICKS);
                        calfPaths++;
                    } else if (refusals != refusedBefore + 1) {
                        calfNoPath++;
                    }
                }
            }
        }
    }

    private void glance(float yaw) {
        double rad = Math.toRadians(yaw);
        deer.getLookControl().setLookAt(deer.getX() - Math.sin(rad) * 6.0, deer.getEyeY(), deer.getZ() + Math.cos(rad) * 6.0,
                8f, 20f);
    }

    private void report(Status status, long now) {
        pending = status;
        activity = Activity.IDLE;
        consuming = false;
        nextDecision = now;
    }

    String[] describe() {
        Decision d = deer.mind().decision();
        Needs n = deer.mind().needs();
        String spot = d.target() == null ? "-" : d.target().x() + "," + d.target().y() + "," + d.target().z();
        return new String[] {
                String.format(Locale.ROOT, "action=%s reason=%s score=%.2f target=%s activity=%s posture=%s idleAct=%s antlers=%s",
                        d.action(), d.reason(), d.score(), spot, activity, deer.posture(), idleAct, deer.hasAntlers()),
                String.format(Locale.ROOT, "needs: hunger=%.3f thirst=%.3f fatigue=%.3f fear=%.2f threat=%.2f",
                        n.hunger(), n.thirst(), n.fatigue(), n.fear(), threat),
                String.format(Locale.ROOT, "herd: neighbours=%d distanceToCentroid=%.1f cohesionRadius=%.1f fleeLeader=%s",
                        herdSize, herdDistance, COHESION_RADIUS,
                        action != WildlifeAction.FLEE ? "-" : leader ? "self" : fleeLeader.getUUID().toString().substring(0, 8)),
                describeFamily(),
                deer.control().describe()
        };
    }

    private String describeFamily() {
        if (deer.isBaby()) {
            UUID mother = deer.motherId();
            UUID birth = deer.birthMotherId();
            long lost = motherLostSince == Long.MIN_VALUE ? 0
                    : AdapterMath.elapsedTicks(deer.level().getGameTime(), motherLostSince);
            return String.format(Locale.ROOT,
                    "family: calf age=%d growth=%.2f mother=%s motherLoaded=%s motherDead=%s motherLost=%dt "
                            + "birthMother=%s motherDist=%.1f mode=%s calls=%d orphanCalls=%d adoptions=%d reunions=%d"
                            + " paths=%d noPath=%d sidesteps=%d navDone=%s",
                    deer.getAge(), DeerLogic.growth(deer.getAge()), mother == null ? "-" : mother.toString().substring(0, 8),
                    deer.mother() != null, deer.motherDead(), lost, birth == null ? "-" : birth.toString().substring(0, 8),
                    motherDistance, calfMode, calls, orphanCalls, adoptions, reunions, calfPaths, calfNoPath, sidesteps,
                    deer.getNavigation().isDone());
        }
        return String.format(Locale.ROOT,
                "family: adult age=%d inLove=%s calves=%d nearestCalf=%s calfLag=%.1f lagCalf=%s fleeStep=%s hold=%s"
                        + " holdEnd=%s waited=%dt cooldowns=%d waits=%d slowed=%d returns=%d answers=%d alarms=%d",
                deer.getAge(), deer.isInLove(), calves, ownCalf == null ? "-" : String.format(Locale.ROOT, "%.1f", ownCalfDistance),
                calfLag, laggingCalf == null ? "-" : laggingOwn ? "own" : "herd", fleeStep, holdReason,
                holdEnd == null ? "-" : holdEnd, waitTicks, cooldowns, waits, slowed, returns, answers, alarms);
    }
}
