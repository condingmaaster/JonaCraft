package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic;
import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Zombie positioning. APPROACH walks a spread slot around the target until the last few blocks, then steps
 * aside so the vanilla melee goal (priority 2) closes in and attacks exactly as before. Without a target the
 * zombie INVESTIGATEs where it last saw its prey or the loudest recent noise, and a burning zombie with nothing
 * else to do SEEKs SHADE (vanilla zombies have no flee-sun goal). Everything else is vanilla wandering, slowed
 * a little and swaying through the shared move control.
 */
final class ZombieGoal extends MonsterGoal {
    static final int PRIORITY = 1;
    private static final double ENGAGE_DISTANCE = 5.0;
    private static final double HANDOVER_DISTANCE = 3.5;
    private static final double PACK_RANGE = 10.0;
    private static final float MIN_LOUDNESS = 0.15f;
    private static final int REPATH_TICKS = 15;
    private static final int SHADE_SAMPLES = 10;

    private enum Mode { VANILLA, APPROACH, INVESTIGATE, SEEK_SHADE }

    private final Zombie zombie;
    private Mode mode = Mode.VANILLA;
    private long lastSeen = Long.MIN_VALUE;
    private Vec3 lastSeenPos;
    private Vec3 destination;
    private long interestUntil;
    private long nextPath;
    private float slot;
    private int pack = 1;

    ZombieGoal(Zombie zombie, SmoothMoveControl control) {
        super(zombie, control);
        this.zombie = zombie;
    }

    @Override protected boolean engaged() { return mode != Mode.VANILLA; }
    @Override protected String mode() { return mode.name(); }

    @Override
    protected void think(long now) {
        LivingEntity target = zombie.getTarget();
        Mode previous = mode;
        if (target != null && target.isAlive()) {
            if (zombie.getSensing().hasLineOfSight(target)) {
                lastSeen = now;
                lastSeenPos = target.position();
            }
            double distance = zombie.distanceTo(target);
            boolean far = distance > (mode == Mode.APPROACH ? HANDOVER_DISTANCE : ENGAGE_DISTANCE);
            mode = far && !starved() ? Mode.APPROACH : Mode.VANILLA;
            if (mode == Mode.APPROACH) assignSlot(target);
            tune(1.0, 0.25);
        } else if (lastSeenPos != null && !MonsterLogic.lostInterest(now, lastSeen)) {
            investigate(lastSeenPos, lastSeen + MonsterLogic.INTEREST_TICKS);
            lastSeenPos = null;
        } else if (mode == Mode.INVESTIGATE) {
            if (now >= interestUntil || destination == null || zombie.position().closerThan(destination, 2.0)
                    || starved()) {
                mode = Mode.VANILLA;
            }
        } else {
            NoiseBuffer.Noise noise = zombie.level() instanceof ServerLevel level
                    ? WildlifeRuntime.noise(level).loudestAt(zombie.getX(), zombie.getY(), zombie.getZ(), now) : null;
            if (noise != null && noise.loudnessAt(zombie.getX(), zombie.getY(), zombie.getZ()) >= MIN_LOUDNESS) {
                investigate(new Vec3(noise.x(), noise.y(), noise.z()), now + MonsterLogic.INTEREST_TICKS);
            } else if (burningInSun()) {
                if (mode != Mode.SEEK_SHADE) destination = shade(now);
                mode = destination == null || starved() ? Mode.VANILLA : Mode.SEEK_SHADE;
            } else {
                mode = Mode.VANILLA;
            }
        }
        if (mode == Mode.VANILLA) {
            // Aimless wandering is a slow shuffle; a vanilla chase or attack keeps its full vanilla speed.
            tune(zombie.getTarget() == null ? 0.75 : 1.0, 0.15);
            forgive();
        }
        if (mode != previous) nextPath = now;
    }

    private void tune(double speedScale, double sway) {
        if (control == null) return;
        control.setSmooth(true);
        control.setSpeedScale(speedScale);
        control.setSway(sway);
    }

    private void investigate(Vec3 where, long until) {
        mode = Mode.INVESTIGATE;
        destination = where;
        interestUntil = until;
        tune(0.85, 0.2);
    }

    private boolean burningInSun() {
        return zombie.isOnFire() && zombie.level().isDay() && zombie.level().canSeeSky(zombie.blockPosition());
    }

    // Deterministic slot among the zombies chasing the same target nearby; the query box is fixed and small.
    private void assignSlot(LivingEntity target) {
        List<Zombie> others = zombie.level().getEntitiesOfClass(Zombie.class,
                AABB.ofSize(zombie.position(), PACK_RANGE * 2, 8.0, PACK_RANGE * 2),
                other -> other.isAlive() && other.getTarget() == target);
        int rank = 0;
        for (Zombie other : others) {
            if (other != zombie && other.getUUID().compareTo(zombie.getUUID()) < 0) rank++;
        }
        pack = Math.min(MonsterLogic.MAX_SLOTS, Math.max(1, others.size()));
        slot = MonsterLogic.spreadAngle(rank, pack);
    }

    // Like vanilla's flee-sun sampling: a fixed number of nearby columns, first one without sky wins.
    private Vec3 shade(long now) {
        long seed = AdapterMath.seed(zombie.getUUID());
        for (int i = 0; i < SHADE_SAMPLES; i++) {
            BlockPos pos = zombie.blockPosition().offset(AdapterMath.sampleOffset(seed, now, i * 2, 10),
                    AdapterMath.sampleOffset(seed, now, i * 2 + 1, 3), AdapterMath.sampleOffset(seed, now, i * 2 + 40, 10));
            if (!zombie.level().isLoaded(pos)) continue;
            if (!zombie.level().canSeeSky(pos) && zombie.level().getBlockState(pos).isAir()
                    && zombie.level().getBlockState(pos.below()).blocksMotion()) {
                return Vec3.atBottomCenterOf(pos);
            }
        }
        return null;
    }

    @Override
    protected void act(long now) {
        LivingEntity target = zombie.getTarget();
        switch (mode) {
            case APPROACH -> {
                if (target == null) return;
                zombie.getLookControl().setLookAt(target, 30f, 30f);
                if (now < nextPath && !zombie.getNavigation().isDone()) return;
                double[] point = MonsterLogic.approachPoint(zombie.getX(), zombie.getZ(), target.getX(), target.getZ(), slot);
                int y = zombie.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        (int) Math.floor(point[0]), (int) Math.floor(point[1]));
                // A slot on a roof or in a pit is no use: fall back to the target's own position.
                Vec3 goal = Math.abs(y - target.getY()) <= 2.0 ? new Vec3(point[0], y, point[1]) : target.position();
                if (walkTo(goal, 1.0, false, now) || walkTo(target.position(), 1.0, false, now)) nextPath = now + REPATH_TICKS;
            }
            case INVESTIGATE, SEEK_SHADE -> {
                if (destination == null) return;
                if (mode == Mode.SEEK_SHADE && !burningInSun()) {
                    mode = Mode.VANILLA;
                    return;
                }
                if (now >= nextPath && zombie.getNavigation().isDone()
                        && walkTo(destination, mode == Mode.SEEK_SHADE ? 1.1 : 0.85, mode == Mode.SEEK_SHADE, now)) {
                    nextPath = now + REPATH_TICKS * 4;
                }
            }
            default -> { }
        }
    }

    @Override
    protected String detail(long now) {
        return String.format(Locale.ROOT, "slot=%.0fdeg pack=%d lastSeenAgo=%s destination=%s", slot, pack,
                lastSeen == Long.MIN_VALUE ? "-" : Long.toString(now - lastSeen),
                destination == null ? "-" : String.format(Locale.ROOT, "%.1f,%.1f,%.1f", destination.x, destination.y, destination.z));
    }
}
