package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.RaiderLogic;
import io.github.codingjona.jonacraft.wildlife.RaiderLogic.WitchMove;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Witch positioning on top of the vanilla ranged-attack goal (priority 2), which walks up to its range and throws but
 * never backs off. This goal (priority 1, above it; its {@code stop()} only resets its own timers) takes over for
 * short, time-boxed moves followed by a 40-tick pause in which only vanilla acts: BACK_OFF from a target inside 4.5
 * blocks, RECOVER (turn and walk about 12 blocks away, glancing back) when below half health with the target inside
 * 10 blocks, at most once per 15 s, so the vanilla healing potion (drunk automatically in {@code aiStep}) is not
 * interrupted by blows, and REPOSITION to a spot with a clear line after losing sight for 2 s. A target that is a
 * raider is an ally she is healing in a raid: then nothing is changed. Potions, aim, damage, targeting and raids stay
 * vanilla.
 */
final class WitchGoal extends MonsterGoal {
    static final int PRIORITY = 1;
    private static final int SPOT_SAMPLES = 6;
    private static final int LOOK_BACK_PERIOD_TICKS = 30;
    private static final int LOOK_BACK_TICKS = 8;

    private final Witch witch;
    private WitchMove mode = WitchMove.VANILLA;
    private Vec3 destination;
    private boolean pathStarted;
    private long moveUntil;
    private long pauseUntil;
    private long lastSeen = Long.MIN_VALUE;
    private long lastRecover = Long.MIN_VALUE;
    private double distance = Double.NaN;
    private boolean ally;
    private long backOffs, recovers, repositions, noSpot, noPath;

    WitchGoal(Witch witch, SmoothMoveControl control) {
        super(witch, control);
        this.witch = witch;
    }

    @Override protected boolean engaged() { return mode != WitchMove.VANILLA; }
    @Override protected String mode() { return mode.name(); }

    @Override
    protected void think(long now) {
        LivingEntity target = witch.getTarget();
        if (target == null || !target.isAlive()) {
            mode = WitchMove.VANILLA;
            distance = Double.NaN;
            ally = false;
            lastSeen = Long.MIN_VALUE;
            return;
        }
        ally = target instanceof Raider;
        distance = witch.distanceTo(target);
        boolean seen = witch.getSensing().hasLineOfSight(target);
        if (seen || lastSeen == Long.MIN_VALUE) lastSeen = now;
        float health = witch.getHealth() / witch.getMaxHealth();
        // Hurt badly while backing off: switch straight to the recovery retreat (no pause in between).
        if (mode == WitchMove.BACK_OFF && RaiderLogic.witchMove(ally, distance, health, seen, now - lastSeen, now,
                lastRecover) == WitchMove.RECOVER) {
            mode = WitchMove.VANILLA;
            pauseUntil = now;
        }
        if (mode != WitchMove.VANILLA) {
            boolean done = ally || now >= moveUntil || starved()
                    || (pathStarted && witch.getNavigation().isDone())
                    || (mode == WitchMove.REPOSITION && seen)
                    || (mode == WitchMove.BACK_OFF && distance > RaiderLogic.WITCH_NEAR + 2.5);
            if (done) {
                mode = WitchMove.VANILLA;
                pauseUntil = now + RaiderLogic.WITCH_PAUSE_TICKS;
                forgive();
            }
            return;
        }
        if (now < pauseUntil) return;
        WitchMove next = RaiderLogic.witchMove(ally, distance, health, seen, now - lastSeen, now, lastRecover);
        if (next == WitchMove.VANILLA) return;
        Vec3 where = next == WitchMove.REPOSITION ? sightSpot(target, now) : fleeSpot(next, target);
        if (where == null) {
            noSpot++;
            pauseUntil = now + RaiderLogic.WITCH_PAUSE_TICKS / 2;
            return;
        }
        mode = next;
        destination = where;
        pathStarted = false;
        moveUntil = now + RaiderLogic.witchMoveTicks(next);
        if (next == WitchMove.RECOVER) {
            lastRecover = now;
            recovers++;
        } else if (next == WitchMove.BACK_OFF) {
            backOffs++;
        } else {
            repositions++;
        }
    }

    // Vanilla random spot away from the target; the land variant (ground spots only) as fallback, since the default
    // one often found nothing in the server run (noSpot counter).
    private Vec3 fleeSpot(WitchMove move, LivingEntity target) {
        int distance = RaiderLogic.witchFleeDistance(move);
        Vec3 spot = DefaultRandomPos.getPosAway(witch, distance, 5, target.position());
        return spot != null ? spot : LandRandomPos.getPosAway(witch, distance, 7, target.position());
    }

    // A fixed number of sampled standing spots 6-10 blocks from the target; the first with a clear ray wins.
    private Vec3 sightSpot(LivingEntity target, long now) {
        long seed = AdapterMath.seed(witch.getUUID());
        Vec3 eye = target.getEyePosition();
        for (int i = 0; i < SPOT_SAMPLES; i++) {
            int x = target.getBlockX() + AdapterMath.sampleOffset(seed, now, i * 2, 10);
            int z = target.getBlockZ() + AdapterMath.sampleOffset(seed, now, i * 2 + 1, 10);
            if (!witch.level().isLoaded(new BlockPos(x, target.getBlockY(), z))) continue;
            int y = witch.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            Vec3 stand = new Vec3(x + 0.5, y, z + 0.5);
            double d = stand.distanceTo(target.position());
            if (d < 6.0 || d > 10.0 || Math.abs(y - target.getY()) > 4) continue;
            if (witch.level().clip(new ClipContext(stand.add(0, witch.getEyeHeight(), 0), eye, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, witch)).getType() == HitResult.Type.MISS) {
                return stand;
            }
        }
        return null;
    }

    @Override
    protected void act(long now) {
        LivingEntity target = witch.getTarget();
        boolean turnAway = mode == WitchMove.RECOVER;
        boolean glance = !turnAway || Math.floorMod(now + witch.getId(), (long) LOOK_BACK_PERIOD_TICKS) < LOOK_BACK_TICKS;
        if (target != null && glance) witch.getLookControl().setLookAt(target, 30f, 30f);
        if (!pathStarted && destination != null && mode != WitchMove.VANILLA) {
            Walk walk = walk(destination, 1.0, mode != WitchMove.REPOSITION, now);
            pathStarted = walk == Walk.STARTED;
            if (walk == Walk.NO_PATH) {
                // A granted attempt found no way: end the move (and pause) instead of re-pathfinding every tick.
                noPath++;
                mode = WitchMove.VANILLA;
                pauseUntil = now + RaiderLogic.WITCH_PAUSE_TICKS;
                forgive();
            }
        }
    }

    @Override
    protected String tacticSummary() {
        return String.format(Locale.ROOT, "ally=%s health=%.0f%% drinking=%s backOffs=%d recovers=%d repositions=%d"
                        + " noSpot=%d noPath=%d", ally, 100.0 * witch.getHealth() / witch.getMaxHealth(), witch.isDrinkingPotion(),
                backOffs, recovers, repositions, noSpot, noPath);
    }

    @Override
    protected String detail(long now) {
        return tacticSummary() + String.format(Locale.ROOT, " distance=%s lastSeenAgo=%s pauseLeft=%d moveLeft=%d raid=%s",
                distance != distance ? "-" : String.format(Locale.ROOT, "%.1f", distance),
                lastSeen == Long.MIN_VALUE ? "-" : Long.toString(now - lastSeen), Math.max(0, pauseUntil - now),
                mode == WitchMove.VANILLA ? 0 : Math.max(0, moveUntil - now), witch.getCurrentRaid() != null);
    }
}
