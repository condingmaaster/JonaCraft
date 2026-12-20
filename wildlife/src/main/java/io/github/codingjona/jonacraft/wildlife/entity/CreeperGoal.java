package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.TacticsLogic;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Ocelot;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Creeper stalking (exactly {@code minecraft:creeper}, charged or not). Priority 3: below the vanilla swell
 * goal (2), which therefore always wins inside its range, and above the vanilla melee approach (4). Beyond the
 * hand-over distance the creeper CIRCLEs round to its target's back, SNEAKing at reduced speed while inside the
 * target's field of view; when the target looks straight at it from mid distance it was spotted: it ABORTs,
 * backs off out of sight, HOLDs still for a while and tries again from the other side (at most three times per
 * target, then plain vanilla). Fuse time, explosion radius, the swell/unswell rule and the ignition distance are
 * untouched: the goal never engages inside the hand-over distance and never swells. The move control is not
 * replaced. Keeping an eye on a creeper is the counter.
 */
final class CreeperGoal extends MonsterGoal {
    static final int PRIORITY = 3;
    private static final int REPATH_TICKS = 10;
    private static final double CAT_RANGE = 8.0;

    private enum Mode { VANILLA, CIRCLE, SNEAK, ABORT, HOLD }

    private final Creeper creeper;
    private Mode mode = Mode.VANILLA;
    private LivingEntity tacticTarget;
    private int aborts;
    private int side = 1;
    private long phaseUntil;
    private long nextPath;
    private double bearing;
    private boolean sight;
    private Vec3 retreat;
    private boolean retreatStarted;

    CreeperGoal(Creeper creeper) {
        super(creeper, null);
        this.creeper = creeper;
    }

    @Override protected boolean engaged() { return mode != Mode.VANILLA; }
    @Override protected String mode() { return mode.name(); }

    @Override
    protected void think(long now) {
        LivingEntity target = creeper.getTarget();
        if (target == null || !target.isAlive() || !WildlifeRuntime.creeperTactics() || starved()
                || creeper.getSwellDir() > 0 || creeper.isIgnited() || catNearby()) {
            mode = Mode.VANILLA;
            return;
        }
        if (target != tacticTarget) {
            tacticTarget = target;
            aborts = 0;
            side = Math.floorMod(AdapterMath.seed(creeper.getUUID()), 2L) == 0 ? 1 : -1;
        }
        double distance = creeper.distanceTo(target);
        bearing = TacticsLogic.relativeBearing(target.getX(), target.getZ(), target.getYHeadRot(), creeper.getX(), creeper.getZ());
        sight = target.hasLineOfSight(creeper);
        if (mode == Mode.ABORT) {
            if (now < phaseUntil) return;
            mode = Mode.HOLD;
            phaseUntil = now + TacticsLogic.CREEPER_PAUSE_TICKS;
            return;
        }
        if (mode == Mode.HOLD) {
            if (now < phaseUntil) return;
            side = -side;
        }
        switch (TacticsLogic.creeper(distance, bearing, sight, aborts)) {
            case VANILLA, CLOSE_IN -> mode = Mode.VANILLA;
            case ABORT -> {
                retreat = DefaultRandomPos.getPosAway(creeper, 10, 4, target.position());
                retreatStarted = false;
                // No way out (cornered): stand still in plain sight rather than pretending to hide.
                mode = retreat == null ? Mode.HOLD : Mode.ABORT;
                aborts++;
                phaseUntil = now + TacticsLogic.CREEPER_RETREAT_TICKS;
            }
            case SNEAK -> mode = Mode.SNEAK;
            case CIRCLE -> mode = Mode.CIRCLE;
        }
    }

    // Vanilla creepers flee cats; this goal shares priority 3 with that flight, so it stands aside near one.
    private boolean catNearby() {
        AABB box = creeper.getBoundingBox().inflate(CAT_RANGE, 3.0, CAT_RANGE);
        return !creeper.level().getEntitiesOfClass(Cat.class, box, Cat::isAlive).isEmpty()
                || !creeper.level().getEntitiesOfClass(Ocelot.class, box, Ocelot::isAlive).isEmpty();
    }

    @Override
    protected void act(long now) {
        LivingEntity target = creeper.getTarget();
        if (target == null) return;
        switch (mode) {
            case CIRCLE, SNEAK -> {
                creeper.getLookControl().setLookAt(target, 30f, 30f);
                if (now < nextPath && !creeper.getNavigation().isDone()) return;
                double current = TacticsLogic.relativeBearing(target.getX(), target.getZ(), target.getYHeadRot(),
                        creeper.getX(), creeper.getZ());
                double goal = Math.abs(current) < 5.0 ? side * 179.0 : 180.0;
                double way = TacticsLogic.circleWaypoint(current, goal);
                double distance = creeper.distanceTo(target);
                double radius = Math.max(TacticsLogic.CREEPER_HANDOVER + 0.5, Math.min(TacticsLogic.CREEPER_RING, distance));
                double[] p = TacticsLogic.pointAt(target.getX(), target.getZ(), target.getYHeadRot(), way, radius);
                Vec3 point = stand(p[0], p[1], target.getY());
                if (point != null && walkTo(point, TacticsLogic.creeperSpeed(distance, current), false, now)) {
                    nextPath = now + REPATH_TICKS;
                }
            }
            case ABORT -> {
                if (!retreatStarted && retreat != null) retreatStarted = walkTo(retreat, 1.0, true, now);
            }
            case HOLD -> creeper.getNavigation().stop();
            default -> { }
        }
    }

    private Vec3 stand(double x, double z, double refY) {
        BlockPos base = BlockPos.containing(x, refY, z);
        for (int dy : new int[] {0, 1, -1}) {
            BlockPos pos = base.above(dy);
            if (!creeper.level().isLoaded(pos)) return null;
            if (!creeper.level().getBlockState(pos).blocksMotion()
                    && !creeper.level().getBlockState(pos.above()).blocksMotion()
                    && creeper.level().getBlockState(pos.below()).blocksMotion()) {
                return new Vec3(x, pos.getY(), z);
            }
        }
        return null;
    }

    @Override
    protected String tacticSummary() {
        return String.format(Locale.ROOT, "bearing=%.0f sight=%s aborts=%d side=%d powered=%s swell=%d", bearing, sight,
                aborts, side, creeper.isPowered(), creeper.getSwellDir());
    }

    @Override
    protected String detail(long now) {
        return tacticSummary() + " phaseLeft=" + Math.max(0, phaseUntil - now);
    }
}
