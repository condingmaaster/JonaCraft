package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.SchoolLogic;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.lang.ref.WeakReference;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.AbstractSchoolingFish;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Development prototype: 3D schooling for vanilla cod, salmon and tropical fish (boids, see {@link SchoolLogic}) and
 * a slow solitary drift for pufferfish. Sits at priority 3 with the MOVE flag, i.e. above the vanilla random swim (4)
 * and below panic (0) and fleeing from players (2), which keep interrupting it exactly as before. It steers by
 * setting the velocity directly (the vanilla fish move control only moves along a path, so no path is used), reads
 * neighbours and blocks only at its think interval and is not active at all in the FAR tier (pure vanilla there).
 * Nothing is saved and no name tag is set: bucket state and despawn rules stay vanilla.
 */
final class FishSchoolGoal extends Goal {
    static final int PRIORITY = 3;
    private static final int TIER_REFRESH_TICKS = 20;
    private static final double TIER_SEARCH = 64.0;
    /** Vertical lift the vanilla fish move control adds each tick while the eye is in water; compensated. */
    private static final double MOVE_CONTROL_LIFT = 0.005;
    private static final double RESYNC_DIFFERENCE = 0.08;
    private static final float YAW_DEGREES_PER_TICK = 14f;
    private static final EntityTypeTest<Entity, LivingEntity> LIVING = EntityTypeTest.forClass(LivingEntity.class);

    // Server thread only. Used for the alarm hop and inspect. Weak keys AND weak values: the goal points back at its
    // fish, so a strong value would keep every removed fish alive in this static map.
    private static final Map<AbstractFish, WeakReference<FishSchoolGoal>> GOALS = new WeakHashMap<>();
    /** Predators are looked for in their own small query, so a big school can never crowd them out of the cap. */
    private static final int MAX_PREDATORS = 4;
    // Shared scratch for the bounded neighbour query; only ever used inside one think call.
    private static final List<LivingEntity> SCRATCH = new ArrayList<>(SchoolLogic.MAX_CANDIDATES);

    enum Mode { SCHOOL, LEAD, SOLO, SCATTER, REGROUP, YIELD, VANILLA }

    private final AbstractFish fish;
    private final SchoolLogic.Species species;
    private final long ownSeed;
    private final SchoolLogic.Input in = new SchoolLogic.Input();
    private final double[] cmd = new double[3];
    private final double[] want = new double[3];
    private final double[] vec = new double[3];
    private final double[] dirs = new double[SchoolLogic.PROBES * 3];
    // Water current: push read at think time, drift integrated per steering step.
    private final double[] push = new double[3];
    private final double[] drift = new double[3];
    // Streaming neighbour selection (filled by the scan predicate during one think).
    private final double[] nearD2 = new double[SchoolLogic.MAX_NEIGHBOURS];
    private final Object[] near = new Object[SchoolLogic.MAX_NEIGHBOURS];
    private double scanX, scanY, scanZ;
    private long scanNow;
    private double scanRate = 1.0;
    private int scanIndex, scanCount, lastScanned;
    private FishSchoolGoal scanAlarm;
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
    // Created once per goal (no per-think allocation): own species only, and predators only.
    private final Predicate<Entity> sameSpecies;
    private final Predicate<Entity> predators;

    private Locomotion.Tier tier = Locomotion.Tier.FAR;
    private long nextTierCheck = Long.MIN_VALUE;
    private long nextThink;
    private boolean running;
    private Mode mode = Mode.VANILLA;
    private String reason = "not started";
    private int blocked;
    private boolean surfaceAbove;
    private boolean bottomBelow;
    private int lastEscape = -1;
    // Threat bookkeeping.
    private int watchedId = -1;
    private double watchedDistance = Double.NaN;
    private double approach;
    private String threatName = "-";
    private double threatX, threatY, threatZ, threatDistance = Double.NaN;
    private long scatterUntil, regroupUntil;
    private int alarmHop;
    private int scatterSide;
    private int scatters;
    private double leaderDistance = Double.NaN;
    // Confined-water check (tier refresh) and the motion averages shown by inspect.
    private boolean confined;
    private int extentX = -1, extentZ = -1;
    private long motionTick = Long.MIN_VALUE;
    private float motionYaw;
    private double avgSpeed, avgTurn;

    FishSchoolGoal(AbstractFish fish, SchoolLogic.Species species) {
        this.fish = fish;
        this.species = species;
        this.ownSeed = AdapterMath.seed(fish.getUUID());
        setFlags(EnumSet.of(Flag.MOVE));
        this.sameSpecies = e -> {
            if (e != fish && e.isAlive() && e.getType() == fish.getType()) scan(e);
            return false;
        };
        this.predators = e -> e.isAlive() && isPredator(e.getType());
        GOALS.put(fish, new WeakReference<>(this));
    }

    /** Species handled by this goal, or null for any other fish type (exact vanilla types only). */
    static SchoolLogic.Species speciesOf(EntityType<?> type) {
        if (type == EntityType.COD) return SchoolLogic.Species.COD;
        if (type == EntityType.SALMON) return SchoolLogic.Species.SALMON;
        if (type == EntityType.TROPICAL_FISH) return SchoolLogic.Species.TROPICAL;
        if (type == EntityType.PUFFERFISH) return SchoolLogic.Species.PUFFER;
        return null;
    }

    static FishSchoolGoal find(AbstractFish fish) {
        WeakReference<FishSchoolGoal> ref = GOALS.get(fish);
        return ref == null ? null : ref.get();
    }

    boolean steering() { return running; }

    /** Mean x/z offset of the chosen neighbours from this fish (null without neighbours or while not steering). */
    double[] neighbourOffset() {
        if (!running || in.count <= 0) return null;
        double x = 0, z = 0;
        for (int i = 0; i < in.count; i++) {
            x += in.nx[i] - fish.getX();
            z += in.nz[i] - fish.getZ();
        }
        return new double[] {x / in.count, z / in.count};
    }
    Mode mode() { return mode; }
    SchoolLogic.Species species() { return species; }
    Locomotion.Tier tier() { return tier; }

    @Override
    public boolean canUse() {
        return allowed(fish.level().getGameTime());
    }

    @Override
    public boolean canContinueToUse() {
        return allowed(fish.level().getGameTime());
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        running = true;
        fish.getNavigation().stop();
        Vec3 delta = fish.getDeltaMovement();
        cmd[0] = delta.x;
        cmd[1] = delta.y;
        cmd[2] = delta.z;
        drift[0] = drift[1] = drift[2] = 0;
        push[0] = push[1] = push[2] = 0;
        long now = fish.level().getGameTime();
        // Staggered by entity id: all fish of a freshly loaded chunk start on the same tick, but must not all think
        // on the same tick from then on.
        nextThink = AdapterMath.firstDecisionTick(now, fish.getId(),
                Math.max(1, SchoolLogic.thinkInterval(tier, WildlifeRuntime.fishThinkTicks())));
        mode = Mode.SCHOOL;
    }

    @Override
    public void stop() {
        running = false;
        if (mode != Mode.YIELD) mode = Mode.VANILLA;
        in.clearSocial();
    }

    @Override
    public void tick() {
        long now = fish.level().getGameTime();
        int interval = SchoolLogic.thinkInterval(tier, WildlifeRuntime.fishThinkTicks());
        if (interval <= 0) return;
        if (AdapterMath.decisionDue(now, nextThink, interval)) {
            think(now);
            nextThink = now + interval;
        }
        int steerEvery = SchoolLogic.steerInterval(tier);
        if (Math.floorMod(now + fish.getId(), steerEvery) == 0) steer(steerEvery);
    }

    /** Cheap gate checked by the selector: switch, tier, water, and nothing vanilla-critical going on. */
    private boolean allowed(long now) {
        if (nextTierCheck == Long.MIN_VALUE) {
            // First call: tier now, later refreshes spread by entity id instead of all in the same tick.
            refreshTier();
            nextTierCheck = AdapterMath.firstDecisionTick(now + 1, fish.getId(), TIER_REFRESH_TICKS);
        } else if (now >= nextTierCheck || nextTierCheck - now > TIER_REFRESH_TICKS) {
            refreshTier();
            nextTierCheck = now + TIER_REFRESH_TICKS + Math.floorMod(fish.getId(), 5);
        } else {
            sampleMotion(now);
        }
        String why = yieldReason();
        if (why != null) {
            if (!running || mode != Mode.YIELD || !why.equals(reason)) {
                mode = Mode.YIELD;
                reason = why;
            }
            return false;
        }
        if (!running) reason = "-";
        return true;
    }

    private String yieldReason() {
        if (!WildlifeRuntime.fishEnabled(species)) return "switched off";
        if (tier == Locomotion.Tier.FAR) return "far tier (vanilla)";
        if (!fish.isInWater()) return "out of water (vanilla flop)";
        if (fish.isPassenger()) return "passenger";
        if (fish.isLeashed()) return "leashed";
        if (fish.getTarget() != null) return "has target";
        if (fish instanceof Pufferfish puffer && puffer.getPuffState() != 0) return "puffed (vanilla)";
        if (confined) return "confined water (vanilla idle)";
        return null;
    }

    private void refreshTier() {
        tier = waterTier(fish, tier);
        sampleMotion(fish.level().getGameTime());
        // Free water around the fish, at the tier refresh only (16 block lookups at most, every 20+ ticks).
        if (tier != Locomotion.Tier.FAR && fish.isInWater() && WildlifeRuntime.fishEnabled(species)) {
            BlockPos at = fish.blockPosition();
            extentX = 1 + freeRun(at, 1, 0) + freeRun(at, -1, 0);
            extentZ = 1 + freeRun(at, 0, 1) + freeRun(at, 0, -1);
            confined = SchoolLogic.confined(extentX, extentZ, confined);
        }
    }

    private int freeRun(BlockPos at, int dx, int dz) {
        Level level = fish.level();
        int run = 0;
        while (run < SchoolLogic.CONFINE_PROBE
                && water(level, at.getX() + dx * (run + 1) + 0.5, at.getY() + 0.5, at.getZ() + dz * (run + 1) + 0.5)) {
            run++;
        }
        return run;
    }

    /**
     * Running averages of the real speed and of the yaw change per tick (whoever moves the fish, this goal or
     * vanilla), for inspect and the {@code school} command: shows whether fish actually rest.
     */
    private void sampleMotion(long now) {
        float yaw = fish.getYRot();
        long dt = now - motionTick;
        if (motionTick != Long.MIN_VALUE && dt > 0 && dt <= 40) {
            double turn = Math.abs(Mth.wrapDegrees(yaw - motionYaw)) / dt;
            double speed = fish.getDeltaMovement().length();
            double a = Math.min(1.0, 0.05 * dt);
            avgTurn += (turn - avgTurn) * a;
            avgSpeed += (speed - avgSpeed) * a;
        }
        motionTick = now;
        motionYaw = yaw;
    }

    boolean confined() { return confined; }
    double avgSpeed() { return avgSpeed; }
    double avgTurn() { return avgTurn; }

    /** Tier of a water mob from the nearest player (or the {@code fishtier} override); shared by all water goals. */
    static Locomotion.Tier waterTier(Entity mob, Locomotion.Tier previous) {
        Locomotion.Tier forced = WildlifeRuntime.forcedWaterTier();
        if (forced != null) return forced;
        Player player = mob.level().getNearestPlayer(mob.getX(), mob.getY(), mob.getZ(), TIER_SEARCH,
                EntitySelector.NO_SPECTATORS);
        return Locomotion.tier(previous, player == null ? Double.NaN : Math.sqrt(mob.distanceToSqr(player)));
    }

    private void think(long now) {
        Level level = fish.level();
        double px = fish.getX(), py = fish.getY() + fish.getBbHeight() * 0.5, pz = fish.getZ();
        // Neighbours (own species, capped) and predators (separate small query): bounded, into the shared scratch list.
        double reach = SchoolLogic.searchRadius(species, now < regroupUntil);
        double pr = SchoolLogic.PREDATOR_RADIUS;
        // Own species: the k nearest are kept while the world iterates the box (the predicate adds nothing to any
        // list), so the choice does not depend on the storage order; see SchoolLogic.offerNearest / scanTakes.
        scanX = px;
        scanY = py;
        scanZ = pz;
        scanNow = now;
        scanRate = SchoolLogic.scanRate(lastScanned);
        scanIndex = 0;
        scanCount = 0;
        scanAlarm = null;
        SCRATCH.clear();
        level.getEntities(LIVING, new AABB(px - reach, py - reach, pz - reach, px + reach, py + reach, pz + reach),
                sameSpecies, SCRATCH, 1);
        level.getEntities(LIVING, new AABB(px - pr, py - pr, pz - pr, px + pr, py + pr, pz + pr), predators, SCRATCH,
                MAX_PREDATORS);
        lastScanned = scanIndex;
        FishSchoolGoal alarm = scanAlarm;
        scanAlarm = null;
        LivingEntity predator = null;
        double predatorD2 = Double.MAX_VALUE;
        for (int i = 0; i < SCRATCH.size(); i++) {
            LivingEntity other = SCRATCH.get(i);
            double d2 = fish.distanceToSqr(other);
            if (d2 < predatorD2) {
                predatorD2 = d2;
                predator = other;
            }
        }
        SCRATCH.clear();
        int n = scanCount;
        in.count = n;
        for (int i = 0; i < n; i++) {
            LivingEntity other = (LivingEntity) near[i];
            in.nx[i] = other.getX();
            in.ny[i] = other.getY() + other.getBbHeight() * 0.5;
            in.nz[i] = other.getZ();
            FishSchoolGoal goal = other instanceof AbstractFish f ? find(f) : null;
            if (goal != null && goal.running) {
                in.nvx[i] = goal.cmd[0];
                in.nvy[i] = goal.cmd[1];
                in.nvz[i] = goal.cmd[2];
            } else {
                Vec3 v = other.getDeltaMovement();
                in.nvx[i] = v.x;
                in.nvy[i] = v.y;
                in.nvz[i] = v.z;
            }
        }
        for (int i = 0; i < n; i++) near[i] = null;

        // Vanilla school leader: a weak pull, and its seed gives the whole school the same wander heading.
        long seed = ownSeed;
        in.hasLeader = false;
        leaderDistance = Double.NaN;
        if (fish instanceof AbstractSchoolingFish schooling && schooling.isFollower() && schooling.leader != null
                && schooling.leader.isAlive()) {
            AbstractSchoolingFish leader = schooling.leader;
            seed = AdapterMath.seed(leader.getUUID());
            in.hasLeader = true;
            in.lx = leader.getX();
            in.ly = leader.getY() + leader.getBbHeight() * 0.5;
            in.lz = leader.getZ();
            leaderDistance = Math.sqrt(fish.distanceToSqr(leader));
        }
        SchoolLogic.wander(seed, now, vec);
        in.wx = vec[0];
        in.wy = vec[1];
        in.wz = vec[2];

        // Water current at the fish (flowing water only; a source block has no flow).
        probe.set(fish.getX(), fish.getY(), fish.getZ());
        FluidState fluid = level.getFluidState(probe);
        if (fluid.is(FluidTags.WATER) && !fluid.isSource()) {
            Vec3 flow = fluid.getFlow(level, probe);
            SchoolLogic.currentPush(flow.x, flow.y, flow.z, push);
        } else {
            push[0] = push[1] = push[2] = 0;
        }

        // Blocks: five probes ahead plus surface and bottom checks.
        float yaw = SchoolLogic.yawOf(cmd[0], cmd[2], fish.getYRot());
        float pitch = SchoolLogic.pitchOf(cmd[0], cmd[1], cmd[2]);
        SchoolLogic.probeDirections(yaw, pitch, dirs);
        blocked = 0;
        for (int i = 0; i < SchoolLogic.PROBES; i++) {
            if (!water(level, px + dirs[i * 3] * SchoolLogic.PROBE_DISTANCE,
                    py + dirs[i * 3 + 1] * SchoolLogic.PROBE_DISTANCE, pz + dirs[i * 3 + 2] * SchoolLogic.PROBE_DISTANCE)) {
                blocked |= 1 << i;
            }
        }
        boolean above1 = water(level, px, py + 1.0, pz);
        boolean above2 = above1 && water(level, px, py + 2.0, pz);
        boolean below1 = water(level, px, py - 1.0, pz);
        surfaceAbove = !above1;
        bottomBelow = !below1;
        in.depthBias = SchoolLogic.depthBias(above1, above2, below1);
        boolean preferLeft = ((ownSeed >>> 3) & 1L) == 0;
        lastEscape = SchoolLogic.avoidance(blocked, dirs, preferLeft, surfaceAbove, vec);
        in.ax = vec[0];
        in.ay = vec[1];
        in.az = vec[2];

        // Threats: nearest predator, or the nearest player close by or swimming at the fish.
        boolean threatened = false;
        double tx = 0, ty = 0, tz = 0;
        String name = "-";
        if (predator != null && SchoolLogic.threatened(true, Math.sqrt(predatorD2), 0)) {
            threatened = true;
            tx = predator.getX();
            ty = predator.getY();
            tz = predator.getZ();
            name = predator.getType().toShortString();
        }
        Player player = level.getNearestPlayer(px, py, pz, SchoolLogic.PLAYER_WATCH, EntitySelector.NO_SPECTATORS);
        if (player != null) {
            double d = Math.sqrt(player.distanceToSqr(px, py, pz));
            int elapsed = Math.max(1, SchoolLogic.thinkInterval(tier, WildlifeRuntime.fishThinkTicks()));
            approach = player.getId() == watchedId && Double.isFinite(watchedDistance)
                    ? (watchedDistance - d) / elapsed : 0.0;
            watchedId = player.getId();
            watchedDistance = d;
            if (!threatened && SchoolLogic.threatened(false, d, approach)) {
                threatened = true;
                tx = player.getX();
                ty = player.getY();
                tz = player.getZ();
                name = "player";
            }
        } else {
            watchedId = -1;
            watchedDistance = Double.NaN;
            approach = 0;
        }
        // Pufferfish defend themselves by puffing (vanilla); they never scatter.
        if (species.solitary()) threatened = false;
        int hop = 0;
        if (!threatened && mode != Mode.SCATTER && !species.solitary()) {
            // One-hop alarm: a neighbour that saw the threat itself sets this fish off too.
            if (alarm != null) {
                threatened = true;
                tx = alarm.threatX;
                ty = alarm.threatY;
                tz = alarm.threatZ;
                name = "alarm:" + alarm.threatName;
                hop = alarm.alarmHop + 1;
            }
        }
        double cx = px, cy = py, cz = pz;
        if (n > 0) {
            cx = 0;
            cy = 0;
            cz = 0;
            for (int i = 0; i < n; i++) {
                cx += in.nx[i];
                cy += in.ny[i];
                cz += in.nz[i];
            }
            cx /= n;
            cy /= n;
            cz /= n;
        }
        if (threatened) {
            boolean fresh = mode != Mode.SCATTER;
            threatX = tx;
            threatY = ty;
            threatZ = tz;
            threatName = name;
            threatDistance = Math.sqrt(sq(tx - px) + sq(ty - py) + sq(tz - pz));
            alarmHop = fresh ? hop : Math.min(alarmHop, hop);
            scatterUntil = now + SchoolLogic.SCATTER_TICKS;
            regroupUntil = scatterUntil + SchoolLogic.REGROUP_TICKS;
            if (fresh) {
                scatters++;
                if (JonaCraftWildlife.debugEnabled()) {
                    JonaCraftWildlife.logger().info(String.format(Locale.ROOT,
                            "fish %s %s scatters from %s at %.1f blocks (hop %d) t=%d",
                            fish.getType().toShortString(), fish.getUUID().toString().substring(0, 8), name,
                            threatDistance, alarmHop, now));
                }
            }
        }
        if (now < scatterUntil) {
            mode = Mode.SCATTER;
            scatterSide = SchoolLogic.scatter(px, py, pz, threatX, threatY, threatZ, cx, cy, cz, ownSeed, vec);
            in.fx = vec[0];
            in.fy = vec[1];
            in.fz = vec[2];
            in.fleeWeight = SchoolLogic.FLEE_WEIGHT;
            in.cohesionBoost = 1.0;
            // Followers ignore the leader while scattering.
            in.hasLeader = false;
        } else {
            in.fleeWeight = 0;
            in.fx = in.fy = in.fz = 0;
            if (now < regroupUntil) {
                mode = Mode.REGROUP;
                in.cohesionBoost = SchoolLogic.REGROUP_COHESION;
            } else {
                in.cohesionBoost = 1.0;
                boolean leads = fish instanceof AbstractSchoolingFish s && s.hasFollowers();
                mode = species.solitary() || n == 0 && !in.hasLeader ? Mode.SOLO : leads ? Mode.LEAD : Mode.SCHOOL;
            }
        }
        reason = "-";
    }

    // One same-species candidate of the current think's scan: thinned past SCAN_FULL, k nearest kept, alarm noted.
    private void scan(Entity other) {
        scanIndex++;
        double d2 = sq(other.getX() - scanX) + sq(other.getY() + other.getBbHeight() * 0.5 - scanY) + sq(other.getZ() - scanZ);
        if (!SchoolLogic.scanTakes(d2, species.radius() * species.radius(), other.getId(), scanNow, scanRate)) return;
        scanCount = SchoolLogic.offerNearest(nearD2, near, scanCount, SchoolLogic.MAX_NEIGHBOURS, d2, other);
        if (scanAlarm == null && other instanceof AbstractFish f) {
            FishSchoolGoal goal = find(f);
            // Only a fish within the social radius passes its alarm on, not one seen by the wider search.
            if (goal != null && goal.running && goal.mode == Mode.SCATTER
                    && d2 <= species.radius() * species.radius()
                    && goal.alarmHop < SchoolLogic.ALARM_HOPS
                    && goal.scatterUntil - scanNow > SchoolLogic.SCATTER_TICKS / 2) {
                scanAlarm = goal;
            }
        }
    }

    private void steer(int ticks) {
        in.px = fish.getX();
        in.py = fish.getY() + fish.getBbHeight() * 0.5;
        in.pz = fish.getZ();
        // Water current: the drift is integrated like vanilla's push on a free fish and the command goes on top of it
        // (the push vanilla added this tick is part of the drift, so overwriting the velocity does not lose it).
        SchoolLogic.carry(drift, push, ticks);
        // Resync with the real velocity after a knock-back or anything else that moved the fish.
        Vec3 delta = fish.getDeltaMovement();
        if (sq(delta.x - cmd[0] * 0.9 - drift[0]) + sq(delta.y - cmd[1] * 0.9 - drift[1])
                + sq(delta.z - cmd[2] * 0.9 - drift[2]) > RESYNC_DIFFERENCE * RESYNC_DIFFERENCE) {
            cmd[0] = delta.x - drift[0];
            cmd[1] = delta.y - drift[1];
            cmd[2] = delta.z - drift[2];
        }
        in.vx = cmd[0];
        in.vy = cmd[1];
        in.vz = cmd[2];
        SchoolLogic.steer(species, in, want);
        SchoolLogic.velocityStep(cmd, want, species.turnDegrees(), ticks, cmd);
        // Never break through the surface or dig into the bottom.
        if (surfaceAbove && cmd[1] > 0) cmd[1] = 0;
        if (bottomBelow && cmd[1] < 0) cmd[1] = 0;
        double lift = fish.isEyeInFluid(FluidTags.WATER) ? MOVE_CONTROL_LIFT : 0.0;
        fish.setDeltaMovement(cmd[0] + drift[0], cmd[1] - lift + drift[1], cmd[2] + drift[2]);
        float targetYaw = SchoolLogic.yawOf(cmd[0], cmd[2], fish.getYRot());
        float yaw = Mth.approachDegrees(fish.getYRot(), targetYaw, YAW_DEGREES_PER_TICK * ticks);
        fish.setYRot(yaw);
        fish.yBodyRot = yaw;
        fish.setYHeadRot(yaw);
    }

    private boolean water(Level level, double x, double y, double z) {
        probe.set(x, y, z);
        if (!level.isLoaded(probe)) return false;
        if (!level.getFluidState(probe).is(FluidTags.WATER)) return false;
        BlockState state = level.getBlockState(probe);
        return !state.blocksMotion();
    }

    private static boolean isPredator(EntityType<?> type) {
        return type == EntityType.AXOLOTL || type == EntityType.DOLPHIN || type == EntityType.DROWNED
                || type == EntityType.GUARDIAN || type == EntityType.ELDER_GUARDIAN;
    }

    private static double sq(double v) {
        return v * v;
    }

    String[] describe() {
        long now = fish.level().getGameTime();
        String leader = "-";
        if (fish instanceof AbstractSchoolingFish s) {
            if (s.isFollower() && s.leader != null) {
                leader = String.format(Locale.ROOT, "follows %s at %.1f", s.leader.getUUID().toString().substring(0, 8),
                        leaderDistance);
            } else if (s.hasFollowers()) {
                leader = "leads " + s.schoolSize;
            } else {
                leader = "alone";
            }
        }
        double speed = Math.sqrt(cmd[0] * cmd[0] + cmd[1] * cmd[1] + cmd[2] * cmd[2]);
        return new String[] {
                String.format(Locale.ROOT, "school: species=%s tier=%s%s mode=%s running=%s reason=%s",
                        species, tier, WildlifeRuntime.forcedWaterTier() != null ? "(forced)" : "", mode, running, reason),
                String.format(Locale.ROOT, "neighbours=%d scanned=%d vanilla=%s inWater=%s surfaceAbove=%s"
                                + " bottomBelow=%s blockedProbes=%s escape=%d", in.count, lastScanned, leader,
                        fish.isInWater(), surfaceAbove,
                        bottomBelow, Integer.toBinaryString(blocked), lastEscape),
                String.format(Locale.ROOT, "velocity=%.3f b/t (cruise %.3f) threat=%s dist=%.1f approach=%.3f"
                                + " scatterLeft=%dt regroupLeft=%dt hop=%d side=%d scatters=%d", speed, species.cruise(),
                        threatName, threatDistance, approach, Math.max(0, scatterUntil - now),
                        Math.max(0, regroupUntil - now), alarmHop, scatterSide, scatters),
                String.format(Locale.ROOT, "water: extent=%dx%d confined=%s avgSpeed=%.3f b/t avgTurn=%.1f deg/t"
                                + " current=%.3f %.3f %.3f drift=%.3f %.3f %.3f", extentX, extentZ, confined, avgSpeed,
                        avgTurn, push[0], push[1], push[2], drift[0], drift[1], drift[2]),
                String.format(Locale.ROOT, "fromBucket=%s persistent=%s (vanilla, never written by this goal)",
                        fish.fromBucket(), fish.isPersistenceRequired() || fish.fromBucket())
        };
    }
}
