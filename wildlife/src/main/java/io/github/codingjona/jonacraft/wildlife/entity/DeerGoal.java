package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.AnimalMind;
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
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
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
    private DeerEntity fleeLeader;

    DeerGoal(DeerEntity deer) {
        this.deer = deer;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override public boolean canUse() { return deer.isAlive() && !deer.level().isClientSide(); }
    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void stop() {
        // Interrupted (panic after being hurt): drop everything and decide afresh afterwards.
        deer.getNavigation().stop();
        deer.setPosture(Posture.FLEE);
        consuming = false;
        needsPath = true;
        activity = Activity.FLEEING;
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
        if (reported || decision.action() != action || !Objects.equals(decision.target(), target)) {
            deer.getNavigation().stop();
            action = decision.action();
            target = decision.target();
            consuming = false;
            needsPath = true;
            activity = Activity.IDLE;
            idleSlot = Long.MIN_VALUE;
            refusals = 0;
        }
    }

    private PerceptionSnapshot perceive(long now) {
        Level level = deer.level();
        threat = 0f;
        Vec3 seen = null;
        Player player = level.getNearestPlayer(deer, PLAYER_RANGE);
        if (player != null && !player.isSpectator() && player.isAlive()) {
            float t = AdapterMath.threatFromDistance(deer.distanceTo(player), PLAYER_RANGE, player.isShiftKeyDown());
            if (t > threat) {
                threat = t;
                seen = player.position();
            }
        }
        for (Wolf wolf : level.getEntitiesOfClass(Wolf.class, deer.getBoundingBox().inflate(WOLF_RANGE, 4.0, WOLF_RANGE),
                w -> w.isAlive() && !w.isTame())) {
            float t = AdapterMath.threatFromDistance(deer.distanceTo(wolf), WOLF_RANGE, false);
            if (t > threat) {
                threat = t;
                seen = wolf.position();
            }
        }
        Vec3 startle = deer.startlePos(now);
        if (startle != null) {
            threat = 1f;
            seen = startle;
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
            DeerGoal theirs = other.goal();
            if (theirs != null && theirs.action == WildlifeAction.FLEE && theirs.threatPos != null) {
                // Only a deer that perceived the threat itself during this flight spreads alarm; second-hand
                // alarm is not passed on again, otherwise a herd would frighten itself forever.
                boolean firstHand = theirs.directThreatSeen != Long.MIN_VALUE;
                if (firstHand && threat < HERD_ALARM && seen == null) {
                    threat = Math.max(threat, HERD_ALARM);
                    seen = theirs.threatPos;
                }
                if (fleeLeader == null || other.getUUID().compareTo(fleeLeader.getUUID()) < 0) fleeLeader = other;
            }
        }
        double[] centre = HerdLogic.centroid(herdX, herdZ, herdSize);
        herdDistance = centre == null ? 0.0 : Math.hypot(centre[0] - deer.getX(), centre[1] - deer.getZ());
        leader = fleeLeader == null || deer.getUUID().compareTo(fleeLeader.getUUID()) < 0;
        if (seen != null) {
            threatPos = seen;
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
        deer.setPosture(Posture.FLEE);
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
            if (walkTo(destination.x, destination.y, destination.z, gaitSpeed(), true, now)) {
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
        float sociability = deer.mind().personality().sociability();
        double[] group = Locomotion.groupVector(deer.getX(), deer.getZ(), herdX, herdZ, herdSize,
                COHESION_RADIUS * (1.0 - sociability / 3.0), SEPARATION_RADIUS);
        double pull = Math.hypot(group[0], group[1]);
        if (pull > 0.15) {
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
                deer.control().describe()
        };
    }
}
