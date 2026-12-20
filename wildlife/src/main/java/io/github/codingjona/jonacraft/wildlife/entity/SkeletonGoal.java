package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.GuardLogic;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic.BandMove;
import io.github.codingjona.jonacraft.wildlife.TacticsLogic;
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

    private enum Mode { VANILLA, RETREAT, REPOSITION, SHIFT, HIDE, HOLD_FIRE, RECOVER, INVESTIGATE, SEARCH }

    // Shield, low health and recover beat (monsters.tactics.skeleton); the budget is the shared fairness cap.
    private final GuardLogic.Budget budget = new GuardLogic.Budget();
    private final GuardLogic.Archer archer = new GuardLogic.Archer();
    private boolean hurt;
    private boolean hurtRetreat;
    private boolean hurtHop;
    private final GuardLogic.HurtRetreat hurtWindow = new GuardLogic.HurtRetreat();
    private static final int HURT_HOP_TICKS = 30;
    private static final int HURT_PAUSE_TICKS = 40;
    private long holdStart;
    private long holdFires, angles, recoverBeats, hurtRetreats;
    private String lastGuard = "-";

    // Combat tactics (monsters.tactics.skeleton).
    private static final int TACTIC_PAUSE_TICKS = 20;
    private LivingEntity tacticTarget;
    private boolean wasUsing;
    private boolean shotFired;
    private int shotsHere;
    private boolean hitSinceMove;
    private int lastHurtStamp;
    private double distanceAtShot = Double.NaN;
    private long lastHide = Long.MIN_VALUE;
    private boolean coverHere;
    private boolean lowHealth;
    private String lastPick = "-";
    private long shots;
    private long shifts;
    private long hides;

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
    @Override protected boolean tacticsOn() { return WildlifeRuntime.skeletonTactics(); }
    @Override protected String mode() { return mode.name(); }

    @Override
    protected void think(long now) {
        if (control != null) control.setSmooth(true);
        LivingEntity target = skeleton.getTarget();
        if (target == null || !target.isAlive()) {
            band = BandMove.HOLD;
            lastDistance = Double.NaN;
            archer.reset();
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
            archer.reset();
            mode = Mode.VANILLA;
            band = BandMove.HOLD;
            lastDistance = Double.NaN;
            return;
        }
        boolean seen = skeleton.getSensing().hasLineOfSight(target);
        if (seen || lastSeen == Long.MIN_VALUE) lastSeen = now;
        lastDistance = skeleton.distanceTo(target);
        boolean tactics = WildlifeRuntime.skeletonTactics();
        // Badly hurt (below 30 %, recovered above 45 %): keep further from the target, towards allies when there are
        // some, until regrouped (an ally within 5 blocks), recovered, or the avoid budget says fight (GuardLogic).
        // The retreat lasts 100 ticks at most (hops of 30 ticks, the bow goal shoots in the 40-tick pauses between them:
        // our goal outranks it and holds MOVE and LOOK while it moves, and the bow goal cancels any path every tick
        // while it sees its target, so moving and shooting at once is not possible with the vanilla goal), then it
        // cannot start again for 200 ticks (GuardLogic.HurtRetreat). Raiders in a raid (none of these) never retreat.
        double nearEdge = NEAR_EDGE;
        hurt = tactics && GuardLogic.lowHealth(GuardLogic.Role.SKELETON, skeleton.getHealth(), skeleton.getMaxHealth(), hurt);
        hurtRetreat = hurtWindow.allowed(now, hurt && budget.mayAvoid(now) && !allyNear());
        if (hurtRetreat) nearEdge = GuardLogic.SKELETON_HURT_NEAR;
        if (tactics && !seen) archer.reset(); // a raising seen before a gap in sight is not the one seen after it
        band = MonsterLogic.band(band, lastDistance, nearEdge, FAR_EDGE);
        if (tactics && target != tacticTarget) {
            tacticTarget = target;
            archer.reset();
            shotsHere = 0;
            hitSinceMove = false;
            distanceAtShot = Double.NaN;
            lastHurtStamp = skeleton.getLastHurtByMobTimestamp();
        }
        if (tactics) {
            int stamp = skeleton.getLastHurtByMobTimestamp();
            if (stamp != lastHurtStamp) {
                lastHurtStamp = stamp;
                if (skeleton.getLastHurtByMob() == target) hitSinceMove = true;
            }
        }
        if (tactics) {
            // Just got up from a stun, knockdown or hold: step to another firing spot before it shoots again.
            long beat = takeBeat();
            if (beat != 0 && now < beat && mode != Mode.INVESTIGATE && mode != Mode.SEARCH) {
                Vec3 spot = firingSpot(target, now);
                if (spot == null) spot = DefaultRandomPos.getPosAway(skeleton, 6, 3, target.position());
                if (spot != null) {
                    recoverBeats++;
                    begin(Mode.RECOVER, spot, now);
                    moveUntil = now + Math.min(GuardLogic.RECOVER_TICKS, beat - now);
                    return;
                }
            }
        }
        if (mode != Mode.VANILLA) {
            boolean shieldGone = mode == Mode.HOLD_FIRE && !WildlifeRuntime.blocking(target);
            boolean done = now >= moveUntil || starved() || shieldGone
                    || (mode != Mode.HIDE && pathStarted && skeleton.getNavigation().isDone())
                    || (mode == Mode.RETREAT && band != BandMove.RETREAT) || (mode == Mode.REPOSITION && seen);
            if (done) {
                pauseUntil = now + (mode == Mode.SHIFT || mode == Mode.HIDE || mode == Mode.HOLD_FIRE
                        || mode == Mode.RECOVER ? TACTIC_PAUSE_TICKS
                        : mode == Mode.RETREAT && hurtHop ? HURT_PAUSE_TICKS : PAUSE_TICKS);
                hurtHop = false;
                mode = Mode.VANILLA;
                forgive();
            }
            return;
        }
        if (tactics && shotFired) {
            // Right after a shot: step behind cover while "reloading" when the target is close and closing in.
            shotFired = false;
            lowHealth = skeleton.getHealth() / skeleton.getMaxHealth() < TacticsLogic.LOW_HEALTH;
            Vec3 cover = coverNext(skeleton.blockPosition(), target);
            coverHere = cover != null;
            boolean hideNow = TacticsLogic.hide(lastDistance, distanceAtShot, coverHere, now, lastHide);
            distanceAtShot = lastDistance;
            if (hideNow && band != BandMove.RETREAT) {
                lastHide = now;
                hides++;
                begin(Mode.HIDE, cover, now);
                moveUntil = now + TacticsLogic.HIDE_TICKS;
                return;
            }
        }
        if (tactics && seen) {
            // A raised shield in front of the target would only eat the arrow: bow down for a moment, then one try at
            // another angle, then shoot anyway (and after about 5 s of avoiding altogether, the budget says shoot).
            double rel = TacticsLogic.relativeBearing(target.getX(), target.getZ(), target.getYHeadRot(),
                    skeleton.getX(), skeleton.getZ());
            GuardLogic.ArcherStep step = archer.update(now, budget, WildlifeRuntime.blocking(target), rel, lastDistance);
            lastGuard = step.name().toLowerCase(Locale.ROOT);
            if (step == GuardLogic.ArcherStep.HOLD_FIRE && band != BandMove.RETREAT) {
                holdFires++;
                begin(Mode.HOLD_FIRE, null, now);
                holdStart = now;
                moveUntil = now + GuardLogic.ARCHER_HOLD_TICKS;
                return;
            }
            if (step == GuardLogic.ArcherStep.ANGLE && band != BandMove.RETREAT) {
                Vec3 spot = angleSpot(target, rel);
                archer.angleDone();
                if (spot != null) {
                    angles++;
                    begin(Mode.SHIFT, spot, now);
                    moveUntil = now + TacticsLogic.SHIFT_TICKS;
                    return;
                }
            }
        }
        if (now < pauseUntil) return;
        if (tactics && seen && band != BandMove.RETREAT
                && TacticsLogic.shouldShift(shotsHere, hitSinceMove, lowHealth, coverHere)) {
            shotsHere = 0;
            hitSinceMove = false;
            Vec3 spot = firingSpot(target, now);
            if (spot != null) {
                shifts++;
                begin(Mode.SHIFT, spot, now);
                moveUntil = now + TacticsLogic.SHIFT_TICKS;
                return;
            }
            // No usable spot (cornered, open field without cover when hurt): just keep shooting.
        }
        if (band == BandMove.RETREAT) {
            Vec3 away = hurtRetreat ? retreatTowardAllies(target) : null;
            if (away == null) away = DefaultRandomPos.getPosAway(skeleton, 10, 5, target.position());
            if (away != null) {
                begin(Mode.RETREAT, away, now);
                if (hurtRetreat) {
                    hurtRetreats++;
                    hurtHop = true;
                    budget.tick(now, true);
                    moveUntil = now + HURT_HOP_TICKS;
                }
            }
        } else if (!seen && now - lastSeen > BLIND_TICKS && lastDistance < 24.0) {
            Vec3 spot = sightSpot(target, now);
            if (spot != null) begin(Mode.REPOSITION, spot, now);
        }
    }

    /** An ally of any hostile kind within the regroup range (a bounded box query, only asked while badly hurt). */
    private boolean allyNear() {
        if (!hurt) return false;
        return !skeleton.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class,
                skeleton.getBoundingBox().inflate(GuardLogic.REGROUPED_RANGE, 2.0, GuardLogic.REGROUPED_RANGE),
                m -> m != skeleton && m.isAlive()).isEmpty();
    }

    /** A spot towards the nearest hostile ally within 20 blocks, kept on the far side of it from the target; or null. */
    private Vec3 retreatTowardAllies(LivingEntity target) {
        net.minecraft.world.entity.monster.Monster best = null;
        double bestDistance = Double.MAX_VALUE;
        for (net.minecraft.world.entity.monster.Monster m : skeleton.level().getEntitiesOfClass(
                net.minecraft.world.entity.monster.Monster.class, skeleton.getBoundingBox().inflate(20.0, 4.0, 20.0),
                m -> m != skeleton && m.isAlive() && m.distanceToSqr(target) > skeleton.distanceToSqr(target))) {
            double d = m.distanceToSqr(skeleton);
            if (d < bestDistance) {
                bestDistance = d;
                best = m;
            }
        }
        return best == null ? null : DefaultRandomPos.getPosTowards(skeleton, 10, 5, best.position(), Math.PI / 3);
    }

    // Like firingSpot, but only to get round a shield: the candidate must be clearly further round the target's
    // facing (GuardLogic.angleGain) and have a clear ray to it; the one furthest round wins. Bounded: 8 candidates.
    private Vec3 angleSpot(LivingEntity target, double currentBearing) {
        double dx = target.getX() - skeleton.getX(), dz = target.getZ() - skeleton.getZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0e-6) return null;
        double ux = dx / length, uz = dz / length;
        Vec3 best = null;
        double bestBearing = Math.abs(TacticsLogic.wrap(currentBearing));
        int start = (int) Math.floorMod(AdapterMath.seed(skeleton.getUUID()) + angles, (long) TacticsLogic.FIRING_CANDIDATES);
        for (int k = 0; k < TacticsLogic.FIRING_CANDIDATES; k++) {
            double[] off = TacticsLogic.firingOffset(start + k);
            double[] w = TacticsLogic.rotate(off[0], off[1] * 2.0, ux, uz);
            BlockPos cell = stand(BlockPos.containing(skeleton.getX() + w[0], skeleton.getY(), skeleton.getZ() + w[1]));
            if (cell == null) continue;
            Vec3 at = Vec3.atBottomCenterOf(cell);
            if (at.distanceTo(target.position()) < NEAR_EDGE) continue;
            double rel = TacticsLogic.relativeBearing(target.getX(), target.getZ(), target.getYHeadRot(), at.x, at.z);
            if (!GuardLogic.angleGain(currentBearing, rel) || Math.abs(TacticsLogic.wrap(rel)) <= bestBearing) continue;
            if (!clear(at.add(0, skeleton.getEyeHeight(), 0), target)) continue;
            bestBearing = Math.abs(TacticsLogic.wrap(rel));
            best = at;
        }
        return best;
    }

    /** A hook pause drops whatever move was half done: nothing fires or resumes the moment the skeleton gets up. */
    @Override
    protected void resumed(long now) {
        if (!GuardLogic.dropOnResume(WildlifeRuntime.skeletonTactics(), mode != Mode.INVESTIGATE && mode != Mode.SEARCH)) return;
        mode = Mode.VANILLA;
        shotFired = false;
        pauseUntil = now + TACTIC_PAUSE_TICKS;
    }

    private void begin(Mode next, Vec3 where, long now) {
        mode = next;
        destination = where;
        moveUntil = now + MOVE_TICKS;
        pathStarted = false;
    }

    @Override
    protected void observe(long now) {
        // A shot is the bow being released while the vanilla bow goal is in charge (our own moves also end the
        // draw, but then the mode is not VANILLA).
        boolean using = skeleton.isUsingItem();
        if (wasUsing && !using && mode == Mode.VANILLA && skeleton.getTarget() != null && skeleton.isHolding(Items.BOW)) {
            shots++;
            shotsHere++;
            shotFired = true;
        }
        wasUsing = using;
    }

    // Bounded: FIRING_CANDIDATES lateral cells; each needs a clear ray to the target, cover adds up to four rays.
    private Vec3 firingSpot(LivingEntity target, long now) {
        double dx = target.getX() - skeleton.getX(), dz = target.getZ() - skeleton.getZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0e-6) return null;
        double ux = dx / length, uz = dz / length;
        boolean day = skeleton.level().isDay();
        int start = (int) Math.floorMod(AdapterMath.seed(skeleton.getUUID()) + shifts, (long) TacticsLogic.FIRING_CANDIDATES);
        Vec3 best = null;
        int bestScore = -1;
        String pick = "none";
        for (int k = 0; k < TacticsLogic.FIRING_CANDIDATES; k++) {
            double[] off = TacticsLogic.firingOffset(start + k);
            double[] w = TacticsLogic.rotate(off[0], off[1], ux, uz);
            BlockPos cell = stand(BlockPos.containing(skeleton.getX() + w[0], skeleton.getY(), skeleton.getZ() + w[1]));
            if (cell == null) continue;
            double distance = Vec3.atBottomCenterOf(cell).distanceTo(target.position());
            if (distance < NEAR_EDGE) continue;
            boolean sight = clear(Vec3.atBottomCenterOf(cell).add(0, skeleton.getEyeHeight(), 0), target);
            boolean cover = sight && coverNext(cell, target) != null;
            boolean shade = day && !skeleton.level().canSeeSky(cell);
            int score = TacticsLogic.firingScore(sight, cover, shade, lowHealth);
            if (score > bestScore) {
                bestScore = score;
                best = Vec3.atBottomCenterOf(cell);
                pick = String.format(Locale.ROOT, "%d,%d,%d cover=%s shade=%s", cell.getX(), cell.getY(), cell.getZ(),
                        cover, shade);
                if (score >= 2 && !(lowHealth && day && !shade)) break;
            }
        }
        lastPick = pick;
        return best;
    }

    /** A neighbouring standing cell of {@code cell} out of the target's sight (something solid to step behind). */
    private Vec3 coverNext(BlockPos cell, LivingEntity target) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos n = stand(cell.relative(d));
            if (n == null || !n.equals(cell.relative(d))) continue;
            if (!clear(Vec3.atBottomCenterOf(n).add(0, skeleton.getEyeHeight(), 0), target)) return Vec3.atBottomCenterOf(n);
        }
        return null;
    }

    private boolean clear(Vec3 from, LivingEntity target) {
        return skeleton.level().clip(new ClipContext(from, target.getEyePosition(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, skeleton)).getType() == HitResult.Type.MISS;
    }

    /** The cell itself or one above/below it if a skeleton can stand there; null otherwise. */
    private BlockPos stand(BlockPos cell) {
        for (int dy : new int[] {0, 1, -1}) {
            BlockPos pos = cell.above(dy);
            if (!skeleton.level().isLoaded(pos)) return null;
            if (!skeleton.level().getBlockState(pos).blocksMotion()
                    && !skeleton.level().getBlockState(pos.above()).blocksMotion()
                    && skeleton.level().getBlockState(pos.below()).blocksMotion()) {
                return pos;
            }
        }
        return null;
    }

    @Override
    protected String tacticSummary() {
        return !WildlifeRuntime.skeletonTactics() ? "tactics=off" : String.format(Locale.ROOT,
                "shots=%d shotsHere=%d shifts=%d hides=%d hit=%s lowHealth=%s coverHere=%s pick=%s shield=%s holdFires=%d"
                        + " angles=%d hurt=%s hurtRetreats=%d(windows=%d) recoverBeats=%d avoided=%d commits=%d", shots, shotsHere,
                shifts, hides, hitSinceMove, lowHealth, coverHere, lastPick, lastGuard, holdFires, angles, hurt,
                hurtRetreats, hurtWindow.windows(), recoverBeats, budget.avoided(), budget.commits());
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
        boolean turnAway = mode == Mode.RETREAT || mode == Mode.HIDE;
        boolean glance = !turnAway
                || Math.floorMod(now + skeleton.getId(), (long) LOOK_BACK_PERIOD_TICKS) < LOOK_BACK_TICKS;
        if (target != null && glance) skeleton.getLookControl().setLookAt(target, 30f, 30f);
        if (mode == Mode.HOLD_FIRE) {
            skeleton.getNavigation().stop();
            // End the hold on time (the FAR tier thinks only every 40 ticks) or the moment the shield is lowered.
            if (target == null || now >= holdStart + GuardLogic.ARCHER_HOLD_TICKS || !WildlifeRuntime.blocking(target)) {
                thinkNow(now);
            }
        }
        if (!pathStarted && destination != null) {
            pathStarted = walkTo(destination, RETREAT_SPEED, turnAway, now);
            if (pathStarted) skeleton.setXxa(0f);
        }
    }

    @Override
    protected String detail(long now) {
        return tacticSummary() + " " + String.format(Locale.ROOT, "band=%s distance=%s lastSeenAgo=%s pauseLeft=%d holdingBow=%s", band,
                lastDistance != lastDistance ? "-" : String.format(Locale.ROOT, "%.1f", lastDistance),
                lastSeen == Long.MIN_VALUE ? "-" : Long.toString(now - lastSeen), Math.max(0, pauseUntil - now),
                skeleton.isHolding(Items.BOW));
    }
}
