package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.WaterLogic;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.lang.ref.WeakReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

/**
 * Development prototype: a dolphin that strayed more than 10 blocks from the other dolphins around it swims back
 * to them (budgeted path at the vanilla chase speed, at most 5 s, then 10 s cooldown). Priority 3 with the MOVE flag,
 * so breathing and finding water (0), treasure leading (1) and swimming with a player (2) always win, and it only
 * starts while no vanilla MOVE goal other than the random swim is running, the dolphin has no target, holds nothing
 * (play with items), has plenty of air and no guardian is near (vanilla avoidance). Combat, item play and boat
 * following stay vanilla. Known cost: the vanilla jump goal (priority 5, MOVE+JUMP) cannot start during a return
 * (at most 5 s, then 10 s cooldown), so jumps are delayed, not changed. FAR tier: never starts.
 */
final class DolphinPodGoal extends Goal {
    static final int PRIORITY = 3;
    private static final int TIER_REFRESH_TICKS = 20;
    private static final double GUARDIAN_CLEARANCE = 10.0;
    private static final int AIM_INTERVAL = 20;
    private static final EntityTypeTest<net.minecraft.world.entity.Entity, Dolphin> DOLPHINS =
            EntityTypeTest.forClass(Dolphin.class);
    // Weak values too: the goal points back at its dolphin, a strong value would keep removed dolphins alive.
    private static final Map<Dolphin, WeakReference<DolphinPodGoal>> GOALS = new WeakHashMap<>();
    private static final List<Dolphin> SCRATCH = new ArrayList<>(WaterLogic.POD_CANDIDATES);

    private final Dolphin dolphin;
    /** Other live dolphins inside the pod sphere (not just the query cube), so far corners never take the slots. */
    private final Predicate<Dolphin> podMate;
    private final long seed;
    private final double[] offset = new double[2];
    private final double[] d2 = new double[WaterLogic.POD_CANDIDATES];
    private final int[] pick = new int[WaterLogic.POD_MEMBERS];
    private final Dolphin[] cand = new Dolphin[WaterLogic.POD_CANDIDATES];
    private Locomotion.Tier tier = Locomotion.Tier.FAR;
    private long nextTierCheck;
    private long nextThink;
    private boolean running;
    private long startedAt;
    private long cooldownUntil;
    private long nextAim;
    private int mates;
    private double cx, cy, cz, centreDistance = Double.NaN;
    private String state = "idle";
    private String reason = "-";
    private int returns, arrivals, giveUps, refusals;
    private boolean pathFailed;

    DolphinPodGoal(Dolphin dolphin) {
        this.dolphin = dolphin;
        this.seed = AdapterMath.seed(dolphin.getUUID());
        WaterLogic.podOffset(seed, offset);
        setFlags(EnumSet.of(Flag.MOVE));
        this.podMate = other -> other != dolphin && other.isAlive() && other.getType() == EntityType.DOLPHIN
                && other.distanceToSqr(dolphin) <= WaterLogic.POD_RADIUS * WaterLogic.POD_RADIUS;
        GOALS.put(dolphin, new WeakReference<>(this));
    }

    static DolphinPodGoal find(Dolphin dolphin) {
        WeakReference<DolphinPodGoal> ref = GOALS.get(dolphin);
        return ref == null ? null : ref.get();
    }

    @Override
    public boolean canUse() {
        long now = dolphin.level().getGameTime();
        refreshTier(now);
        int interval = interval();
        if (interval <= 0) {
            reason = !WildlifeRuntime.dolphinsEnabled() ? "switched off" : "far tier (vanilla)";
            return false;
        }
        if (!AdapterMath.decisionDue(now, nextThink, interval)) return false;
        nextThink = now + interval;
        String why = blocker();
        if (why != null) {
            reason = why;
            return false;
        }
        measurePod();
        if (!WaterLogic.podStraggler(mates, centreDistance, cooldownUntil - now, dolphin.getAirSupply())) {
            reason = mates == 0 ? "no pod mates" : now < cooldownUntil ? "cooldown" : centreDistance > WaterLogic.POD_STRAY
                    ? "low air" : "with pod";
            return false;
        }
        if (!WildlifeRuntime.budget().tryAcquire(now, dolphin.getId(), false)) {
            // Not this tick's stagger slot or the tick's allowance is used up: come back on the next own slot (at most
            // 4 ticks), not every tick (each retry reruns the goal scan, guardian search and pod measurement).
            refusals++;
            reason = "path budget";
            nextThink = io.github.codingjona.jonacraft.wildlife.PathBudget.nextSlot(now, dolphin.getId());
            return false;
        }
        reason = "-";
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        long now = dolphin.level().getGameTime();
        if (!WildlifeRuntime.dolphinsEnabled() || !dolphin.isInWater() || dolphin.getTarget() != null) return false;
        // The full check (goal scan, guardian search, pod) every 10 ticks only.
        if (Math.floorMod(now - startedAt, 10L) == 0) {
            if (blocker() != null) return false;
            measurePod();
        }
        WaterLogic.PodStep step = WaterLogic.podProgress(mates, centreDistance, now - startedAt, pathFailed);
        if (step == WaterLogic.PodStep.ARRIVED) arrivals++;
        if (step == WaterLogic.PodStep.GIVE_UP) giveUps++;
        if (step != WaterLogic.PodStep.RETURN) state = step.name().toLowerCase(Locale.ROOT);
        return step == WaterLogic.PodStep.RETURN;
    }

    @Override
    public void start() {
        running = true;
        startedAt = dolphin.level().getGameTime();
        pathFailed = !dolphin.getNavigation().moveTo(cx + offset[0], cy, cz + offset[1], WaterLogic.POD_SPEED);
        nextAim = startedAt + AIM_INTERVAL;
        returns++;
        state = "return";
    }

    @Override
    public void stop() {
        running = false;
        dolphin.getNavigation().stop();
        cooldownUntil = dolphin.level().getGameTime() + WaterLogic.POD_COOLDOWN_TICKS;
        if ("return".equals(state)) state = "interrupted";
    }

    @Override
    public void tick() {
        long now = dolphin.level().getGameTime();
        // The pod moves: re-aim about every second (budgeted, retried on the next ticks when refused); give up when
        // no path is found.
        if (now >= nextAim && WildlifeRuntime.budget().tryAcquire(now, dolphin.getId(), false)) {
            pathFailed = !dolphin.getNavigation().moveTo(cx + offset[0], cy, cz + offset[1], WaterLogic.POD_SPEED);
            nextAim = now + AIM_INTERVAL;
        }
    }

    private int interval() {
        if (!WildlifeRuntime.dolphinsEnabled()) return 0;
        return switch (tier) {
            case ACTIVE -> 20;
            case NEAR -> 40;
            case FAR -> 0;
        };
    }

    private void refreshTier(long now) {
        if (now >= nextTierCheck || nextTierCheck - now > TIER_REFRESH_TICKS) {
            tier = FishSchoolGoal.waterTier(dolphin, tier);
            nextTierCheck = now + TIER_REFRESH_TICKS + Math.floorMod(dolphin.getId(), 5);
        }
    }

    // Anything vanilla is doing that must not be interrupted, or null.
    private String blocker() {
        if (!dolphin.isInWater()) return "out of water";
        if (dolphin.getTarget() != null) return "has target";
        if (dolphin.isPassenger() || dolphin.isLeashed()) return "passenger/leashed";
        if (!dolphin.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) return "playing with item";
        if (!running && dolphin.getAirSupply() < WaterLogic.POD_MIN_AIR) return "low air";
        for (WrappedGoal wrapped : dolphin.goalSelector.getAvailableGoals()) {
            if (wrapped.isRunning() && wrapped.getGoal() != this && wrapped.getFlags().contains(Flag.MOVE)
                    && !(wrapped.getGoal() instanceof RandomSwimmingGoal)) {
                return "vanilla " + wrapped.getGoal().getClass().getSimpleName();
            }
        }
        if (!dolphin.level().getEntitiesOfClass(Guardian.class, dolphin.getBoundingBox().inflate(GUARDIAN_CLEARANCE),
                Guardian::isAlive).isEmpty()) {
            return "guardian near (vanilla avoid)";
        }
        return null;
    }

    private void measurePod() {
        double r = WaterLogic.POD_RADIUS;
        double px = dolphin.getX(), py = dolphin.getY(), pz = dolphin.getZ();
        SCRATCH.clear();
        dolphin.level().getEntities(DOLPHINS, new AABB(px - r, py - r, pz - r, px + r, py + r, pz + r),
                podMate, SCRATCH, WaterLogic.POD_CANDIDATES);
        int count = 0;
        for (int i = 0; i < SCRATCH.size(); i++) {
            Dolphin other = SCRATCH.get(i);
            if (other == dolphin || other.getType() != EntityType.DOLPHIN) continue;
            double dd = dolphin.distanceToSqr(other);
            if (dd > r * r) continue;
            cand[count] = other;
            d2[count] = dd;
            count++;
        }
        SCRATCH.clear();
        mates = io.github.codingjona.jonacraft.wildlife.SchoolLogic.nearest(d2, count, WaterLogic.POD_MEMBERS, pick);
        if (mates == 0) {
            centreDistance = Double.NaN;
        } else {
            cx = cy = cz = 0;
            for (int i = 0; i < mates; i++) {
                Dolphin other = cand[pick[i]];
                cx += other.getX();
                cy += other.getY();
                cz += other.getZ();
            }
            cx /= mates;
            cy /= mates;
            cz /= mates;
            centreDistance = Math.sqrt(dolphin.distanceToSqr(cx, cy, cz));
        }
        for (int i = 0; i < count; i++) cand[i] = null;
    }

    String[] describe() {
        long now = dolphin.level().getGameTime();
        return new String[] {
                String.format(Locale.ROOT, "pod: tier=%s%s state=%s running=%s reason=%s", tier,
                        WildlifeRuntime.forcedWaterTier() != null ? "(forced)" : "", state, running, reason),
                String.format(Locale.ROOT, "mates=%d centreDistance=%.1f (stray > %.0f, arrived <= %.0f) cooldown=%dt"
                                + " air=%d returns=%d arrivals=%d giveUps=%d budgetRefusals=%d", mates, centreDistance,
                        WaterLogic.POD_STRAY, WaterLogic.POD_ARRIVED, Math.max(0, cooldownUntil - now),
                        dolphin.getAirSupply(), returns, arrivals, giveUps, refusals),
                "vanilla untouched: breathing, treasure, swim-with-player, jumping, item play, boats, combat; move control "
                        + dolphin.getMoveControl().getClass().getSimpleName()
        };
    }
}
