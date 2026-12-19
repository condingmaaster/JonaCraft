package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.RaiderLogic;
import io.github.codingjona.jonacraft.wildlife.TacticsLogic;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Vindicator group flanking. Priority 3: above the vanilla melee goal (4), equal to the raider hold-ground goal, which
 * only runs for patrol members, and patrol members are never flanked. When two or more vindicators chase the same
 * target, the one nearest the target's facing charges straight in (vanilla) and every other one first circles to a
 * side or rear slot on a 3-block ring (never across the target's face), then hands over to the vanilla melee goal on
 * arrival, after 60 ticks at most, or as soon as it is inside 3.5 blocks. The slot is frozen when the flank starts.
 * One flank per 100 ticks, and only when the vindicator has not hit for the vanilla melee cooldown (20 ticks): the
 * melee goal's start() resets its cooldown to 0, so this keeps the first hit after a flank no earlier than vanilla.
 * Its stop() lowers the axe (setAggressive(false)); the flank keeps the vindicator aggressive. Otherwise interrupting
 * the melee goal only drops a creative/spectator target, which vanilla would drop too.
 * Targeting, attack, damage, door breaking, raids and patrols stay vanilla.
 */
final class VindicatorGoal extends MonsterGoal {
    static final int PRIORITY = 3;
    private static final int REPATH_TICKS = 10;

    private enum Mode { VANILLA, FLANK }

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

    VindicatorGoal(Vindicator vindicator, SmoothMoveControl control) {
        super(vindicator, control);
        this.vindicator = vindicator;
    }

    @Override protected boolean engaged() { return mode != Mode.VANILLA; }
    @Override protected String mode() { return mode.name(); }

    @Override
    protected void think(long now) {
        LivingEntity target = vindicator.getTarget();
        if (target == null || !target.isAlive() || target instanceof Raider) {
            end(now, "no target");
            distance = Double.NaN;
            return;
        }
        distance = vindicator.distanceTo(target);
        bearing = TacticsLogic.relativeBearing(target.getX(), target.getZ(), target.getYHeadRot(), vindicator.getX(),
                vindicator.getZ());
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

    private void end(long now, String why) {
        if (mode == Mode.FLANK) {
            lastFlankEnd = now;
            lastEnd = why;
        }
        mode = Mode.VANILLA;
        flankTarget = null;
        // We kept the axe raised while flanking; without a target vanilla would show crossed arms again.
        if (vindicator.getTarget() == null) vindicator.setAggressive(false);
        forgive();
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
        if (mode != Mode.FLANK || target == null) return;
        // The interrupted melee goal's stop() lowered the axe (setAggressive(false)); it stays raised while flanking.
        vindicator.setAggressive(true);
        vindicator.getLookControl().setLookAt(target, 30f, 30f);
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
                + " lastEnd=%s", group, slot, order, bearing, flanks, arrivals, timeouts, lastEnd);
    }

    @Override
    protected String detail(long now) {
        return tacticSummary() + String.format(Locale.ROOT, " distance=%s flankLeft=%d patrolling=%s aggressive=%s raid=%s",
                distance != distance ? "-" : String.format(Locale.ROOT, "%.1f", distance),
                mode == Mode.FLANK ? Math.max(0, flankUntil - now) : 0, vindicator.isPatrolling(), vindicator.isAggressive(),
                vindicator.getCurrentRaid() != null);
    }
}
