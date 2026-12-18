package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic.BandMove;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Skeleton positioning on top of the vanilla bow goal, which already strafes and keeps a rough band while it
 * can see its target. This goal (priority 3, just above the bow goal) takes over only for two short moves the
 * vanilla goal lacks: RETREAT when the target gets inside the near edge of the band, and REPOSITION to a spot
 * with a clear line to a target it has not seen for a while. Each move is time-boxed and followed by a pause,
 * so shooting (interval, accuracy, damage) is always done by the untouched vanilla goal. Without a target the
 * skeleton INVESTIGATEs a noise it hears (also through walls) and SEARCHes around it, like the zombie; sound
 * never sets an attack target.
 */
final class SkeletonGoal extends MonsterGoal {
    static final int PRIORITY = 3;
    private static final double NEAR_EDGE = 4.5;
    private static final double FAR_EDGE = 14.0;
    private static final int MOVE_TICKS = 50;
    private static final int PAUSE_TICKS = 60;
    private static final int BLIND_TICKS = 40;
    private static final int SPOT_SAMPLES = 6;
    private static final double RETREAT_SPEED = 1.0;
    private static final int LOOK_BACK_PERIOD_TICKS = 30;
    private static final int LOOK_BACK_TICKS = 6;

    private enum Mode { VANILLA, RETREAT, REPOSITION, INVESTIGATE, SEARCH }

    private final Skeleton skeleton;
    private Mode mode = Mode.VANILLA;
    private BandMove band = BandMove.HOLD;
    private long lastSeen = Long.MIN_VALUE;
    private long moveUntil;
    private long pauseUntil;
    private Vec3 destination;
    private boolean pathStarted;
    private double lastDistance = Double.NaN;

    SkeletonGoal(Skeleton skeleton, SmoothMoveControl control) {
        super(skeleton, control);
        this.skeleton = skeleton;
    }

    @Override protected boolean engaged() { return mode != Mode.VANILLA; }
    @Override protected String mode() { return mode.name(); }

    @Override
    protected void think(long now) {
        if (control != null) control.setSmooth(true);
        LivingEntity target = skeleton.getTarget();
        if (target == null || !target.isAlive()) {
            band = BandMove.HOLD;
            lastDistance = Double.NaN;
            MonsterLogic.Hearing.Phase phase = listen(now);
            if (phase != MonsterLogic.Hearing.Phase.IDLE && starved()) {
                hearing.stop();
                phase = MonsterLogic.Hearing.Phase.IDLE;
            }
            mode = phase == MonsterLogic.Hearing.Phase.SEARCH ? Mode.SEARCH
                    : phase != MonsterLogic.Hearing.Phase.IDLE ? Mode.INVESTIGATE : Mode.VANILLA;
            if (mode == Mode.VANILLA) forgive();
            return;
        }
        hearing.stop();
        if (mode == Mode.INVESTIGATE || mode == Mode.SEARCH) mode = Mode.VANILLA;
        if (!skeleton.isHolding(Items.BOW)) {
            mode = Mode.VANILLA;
            band = BandMove.HOLD;
            lastDistance = Double.NaN;
            return;
        }
        boolean seen = skeleton.getSensing().hasLineOfSight(target);
        if (seen || lastSeen == Long.MIN_VALUE) lastSeen = now;
        lastDistance = skeleton.distanceTo(target);
        band = MonsterLogic.band(band, lastDistance, NEAR_EDGE, FAR_EDGE);
        if (mode != Mode.VANILLA) {
            boolean done = now >= moveUntil || starved() || (pathStarted && skeleton.getNavigation().isDone())
                    || (mode == Mode.RETREAT && band != BandMove.RETREAT) || (mode == Mode.REPOSITION && seen);
            if (done) {
                mode = Mode.VANILLA;
                pauseUntil = now + PAUSE_TICKS;
                forgive();
            }
            return;
        }
        if (now < pauseUntil) return;
        if (band == BandMove.RETREAT) {
            Vec3 away = DefaultRandomPos.getPosAway(skeleton, 10, 5, target.position());
            if (away != null) begin(Mode.RETREAT, away, now);
        } else if (!seen && now - lastSeen > BLIND_TICKS && lastDistance < 24.0) {
            Vec3 spot = sightSpot(target, now);
            if (spot != null) begin(Mode.REPOSITION, spot, now);
        }
    }

    private void begin(Mode next, Vec3 where, long now) {
        mode = next;
        destination = where;
        moveUntil = now + MOVE_TICKS;
        pathStarted = false;
    }

    // A fixed number of sampled standing spots at band distance; the first with a clear ray to the target wins.
    private Vec3 sightSpot(LivingEntity target, long now) {
        long seed = AdapterMath.seed(skeleton.getUUID());
        Vec3 eye = target.getEyePosition();
        for (int i = 0; i < SPOT_SAMPLES; i++) {
            int x = target.getBlockX() + AdapterMath.sampleOffset(seed, now, i * 2, 10);
            int z = target.getBlockZ() + AdapterMath.sampleOffset(seed, now, i * 2 + 1, 10);
            BlockPos column = new BlockPos(x, target.getBlockY(), z);
            if (!skeleton.level().isLoaded(column)) continue;
            int y = skeleton.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            Vec3 stand = new Vec3(x + 0.5, y, z + 0.5);
            double distance = stand.distanceTo(target.position());
            if (distance < MonsterLogic.BAND_NEAR || distance > MonsterLogic.BAND_FAR || Math.abs(y - target.getY()) > 4) continue;
            Vec3 from = stand.add(0, skeleton.getEyeHeight(), 0);
            if (skeleton.level().clip(new ClipContext(from, eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    skeleton)).getType() == HitResult.Type.MISS) {
                return stand;
            }
        }
        return null;
    }

    @Override
    protected void act(long now) {
        if (mode == Mode.INVESTIGATE || mode == Mode.SEARCH) {
            actHearing(now, 1.0);
            return;
        }
        LivingEntity target = skeleton.getTarget();
        // Retreating is a normal-speed turn-and-walk (vanilla skeletons walk at 1.0; faster looks like sliding)
        // with a short glance back now and then; only the reposition move keeps its eyes on the target.
        boolean glance = mode != Mode.RETREAT
                || Math.floorMod(now + skeleton.getId(), (long) LOOK_BACK_PERIOD_TICKS) < LOOK_BACK_TICKS;
        if (target != null && glance) skeleton.getLookControl().setLookAt(target, 30f, 30f);
        if (!pathStarted && destination != null) {
            pathStarted = walkTo(destination, RETREAT_SPEED, mode == Mode.RETREAT, now);
            if (pathStarted) skeleton.setXxa(0f);
        }
    }

    @Override
    protected String detail(long now) {
        return String.format(Locale.ROOT, "band=%s distance=%s lastSeenAgo=%s pauseLeft=%d holdingBow=%s", band,
                lastDistance != lastDistance ? "-" : String.format(Locale.ROOT, "%.1f", lastDistance),
                lastSeen == Long.MIN_VALUE ? "-" : Long.toString(now - lastSeen), Math.max(0, pauseUntil - now),
                skeleton.isHolding(Items.BOW));
    }
}
