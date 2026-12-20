package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.GuardLogic;
import io.github.codingjona.jonacraft.wildlife.HerdLogic;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic;
import io.github.codingjona.jonacraft.wildlife.TacticsLogic;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Zombie positioning. APPROACH walks a spread slot around the target until the last few blocks, then steps
 * aside so the vanilla melee goal (priority 2) closes in and attacks exactly as before. Without a target the
 * zombie INVESTIGATEs where it last saw its prey or a noise it hears (also through walls), SEARCHes around that
 * place for a while once it has arrived, and a burning zombie with nothing else to do SEEKs SHADE (vanilla
 * zombies have no flee-sun goal). Everything else is vanilla wandering, slowed a little and swaying through the
 * shared move control. Sound never sets an attack target. With nothing else to do the zombie ROAMs: it walks
 * legs of about ten blocks along an individual heading, pauses and looks around in between, bends its way
 * towards nearby zombies that are getting far (and away from ones too close), stays out of the sun by day and
 * turns back when it is far from where it started.
 */
final class ZombieGoal extends MonsterGoal {
    static final int PRIORITY = 1;
    private static final double ENGAGE_DISTANCE = 5.0;
    private static final double HANDOVER_DISTANCE = 3.5;
    private static final double PACK_RANGE = 10.0;
    private static final int REPATH_TICKS = 15;
    private static final int SHADE_SAMPLES = 10;

    private static final int ROAM_MAX_TRIES = 12;

    private enum Mode { VANILLA, APPROACH, FLANK, WAIT, BACK_OFF, SIDESTEP, HOLD, RECOVER, HESITATE, STAGGERED, INVESTIGATE, SEARCH, SEEK_SHADE, ROAM }

    private final Zombie zombie;
    private Mode mode = Mode.VANILLA;
    private long lastSeen = Long.MIN_VALUE;
    private Vec3 lastSeenPos;
    private Vec3 destination;
    private long nextPath;
    private float slot;
    private int pack = 1;
    private Vec3 roamHome;
    private Vec3 roamTarget;
    private boolean roamWalking;
    private long roamPauseUntil;
    private int roamLeg;
    private int roamTurns;
    private int roamTries;
    private int roamMates;
    private long roamLegs;

    // Combat tactics (monsters.tactics.zombie). Only shift, steppedIn, flankStart, arrivedAt and lastHurtStamp are
    // reset when the target changes (see tactics()); the back-off and recover timers, the shield state and the avoid
    // budget deliberately carry over: they describe this zombie's own recent moves, not the target.
    private LivingEntity tacticTarget;
    private double bearing;
    private float flankSlot;
    private int order;
    private double shift;
    private boolean steppedIn;
    private long flankStart = Long.MIN_VALUE;
    private long arrivedAt = Long.MIN_VALUE;
    private int lastHurtStamp;
    private long lastBackOff = Long.MIN_VALUE;
    private long backOffUntil;
    private int backOffSide = 1;
    private long nextMoveTry;
    private Vec3 moveGoal;
    private boolean moveStarted;
    private final GuardLogic.Budget budget = new GuardLogic.Budget();
    private final GuardLogic.Shield shield = new GuardLogic.Shield();
    private long hesitateEnd;
    private long recoverBeats;
    private long hesitations;
    private boolean reckless;
    private String lastShield = "-";
    private long backOffs;
    private long stepIns;

    ZombieGoal(Zombie zombie, SmoothMoveControl control) {
        super(zombie, control);
        this.zombie = zombie;
    }

    @Override protected boolean engaged() { return mode != Mode.VANILLA; }
    @Override protected boolean hesitatesWithPack() { return WildlifeRuntime.zombieTactics(); }
    @Override protected boolean tacticsOn() { return WildlifeRuntime.zombieTactics(); }
    /** The zombie's STAGGERED mode keeps MOVE/LOOK on purpose, so the vanilla melee goal stays out during a pause. */
    @Override protected boolean holdsDuringPause() { return true; }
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
            if (WildlifeRuntime.zombieTactics()) {
                tactics(target, distance, now);
                tune(1.0, mode == Mode.APPROACH ? 0.25 : 0.0);
            } else {
                boolean far = distance > (mode == Mode.APPROACH ? HANDOVER_DISTANCE : ENGAGE_DISTANCE);
                mode = far && !starved() ? Mode.APPROACH : Mode.VANILLA;
                if (mode == Mode.APPROACH) assignSlot(target);
                tune(1.0, 0.25);
            }
            hearing.stop();
        } else {
            if (lastSeenPos != null && !MonsterLogic.lostInterest(now, lastSeen)) {
                hearing.track(lastSeenPos.x, lastSeenPos.y, lastSeenPos.z, lastSeen + MonsterLogic.INTEREST_TICKS);
            }
            lastSeenPos = null;
            MonsterLogic.Hearing.Phase phase = listen(now);
            if (phase != MonsterLogic.Hearing.Phase.IDLE && starved()) {
                hearing.stop();
                phase = MonsterLogic.Hearing.Phase.IDLE;
            }
            if (phase == MonsterLogic.Hearing.Phase.SEARCH) {
                mode = Mode.SEARCH;
                tune(0.75, 0.15);
            } else if (phase != MonsterLogic.Hearing.Phase.IDLE) {
                mode = Mode.INVESTIGATE;
                tune(0.85, 0.2);
            } else if (burningInSun()) {
                if (mode != Mode.SEEK_SHADE) destination = shade(now);
                mode = destination == null || starved() ? Mode.VANILLA : Mode.SEEK_SHADE;
            } else if (WildlifeRuntime.roamEnabled() && !zombie.isOnFire() && !starved()) {
                if (mode != Mode.ROAM) {
                    roamWalking = false;
                    roamPauseUntil = now + MonsterLogic.roamPause(AdapterMath.seed(zombie.getUUID()), roamLeg) / 2;
                    if (roamHome == null) roamHome = zombie.position();
                }
                mode = Mode.ROAM;
                tune(0.85, 0.2);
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

    /**
     * Group tactics against one target. Far away the zombie simply approaches. In the last metres the zombie
     * nearest the target's facing direction keeps the front slot and hands over to the vanilla melee goal at
     * the usual distance; the others circle (never across the target's face) to side/rear slots on a slightly
     * wider ring, wait there for their stagger delay and only then step in, so attacks come one after another.
     * A zombie hit by its target backs off a little and comes again from another angle; one facing a raised
     * shield goes round to the side when a path exists. A badly hurt zombie is reckless and does neither; it
     * never flees.
     */
    private void tactics(LivingEntity target, double distance, long now) {
        if (target != tacticTarget) {
            tacticTarget = target;
            shift = 0.0;
            steppedIn = false;
            flankStart = Long.MIN_VALUE;
            arrivedAt = Long.MIN_VALUE;
            lastHurtStamp = zombie.getLastHurtByMobTimestamp();
        }
        if (starved()) {
            mode = Mode.VANILLA;
            return;
        }
        reckless = TacticsLogic.reckless(zombie.getHealth(), zombie.getMaxHealth());
        assignFlank(target);
        Mode previous = mode;
        // 1. A hook from a player-combat module pauses the attack (holding MOVE/LOOK keeps the melee goal out).
        if (now < WildlifeRuntime.pausedUntil(zombie, target)) {
            mode = Mode.STAGGERED;
            return;
        }
        // 1b. Just got up from a stun, knockdown or hold: a short recover beat (step back and round, no attack), so
        // the player's throw has a visible consequence. Reckless zombies skip it: they never back off.
        long beat = takeBeat();
        if (beat != 0 && now < beat && !reckless
                && beginRetreat(target, distance, now, Mode.RECOVER, (int) Math.min(GuardLogic.RECOVER_TICKS, beat - now))) {
            recoverBeats++;
            return;
        }
        if (mode == Mode.RECOVER && now < backOffUntil) return;
        // 1c. A pack mate was just thrown or knocked down next to this zombie: it hesitates for a moment.
        long hesitate = WildlifeRuntime.hesitateUntil(zombie, now);
        if (hesitate > now && !reckless) {
            if (mode != Mode.HESITATE) hesitations++;
            hesitateEnd = hesitate;
            mode = Mode.HESITATE;
            return;
        }
        // 2. Just hit by the target: back off and come again from another angle.
        int stamp = zombie.getLastHurtByMobTimestamp();
        if (stamp != lastHurtStamp) {
            lastHurtStamp = stamp;
            if (zombie.getLastHurtByMob() == target
                    && TacticsLogic.backOff(now, lastBackOff, pack <= 1, distance, reckless)
                    && beginRetreat(target, distance, now, Mode.BACK_OFF, TacticsLogic.BACK_OFF_TICKS)) {
                lastBackOff = now;
                backOffs++;
                return;
            }
        }
        if (mode == Mode.BACK_OFF || mode == Mode.RECOVER) {
            if (now < backOffUntil) return;
            shift = TacticsLogic.wrap(shift + backOffSide * 60.0);
            steppedIn = false;
            flankStart = now;
            arrivedAt = Long.MIN_VALUE;
        }
        // 3. A raised shield in front of the zombie: round to the side if there is a way, else stand and wait for it
        // to drop (never hammering it); after about 5 s of avoiding it commits (GuardLogic.Budget).
        GuardLogic.ShieldStep guard = shield.update(now, budget, WildlifeRuntime.blocking(target), bearing, distance,
                reckless, () -> startSideStep(target, now));
        if (guard == GuardLogic.ShieldStep.SIDESTEP) {
            lastShield = "sidestep";
            mode = Mode.SIDESTEP;
            return;
        }
        if (guard == GuardLogic.ShieldStep.HOLD) {
            lastShield = "hold";
            mode = Mode.HOLD;
            return;
        }
        lastShield = guard == GuardLogic.ShieldStep.COMMIT ? "commit"
                : reckless && WildlifeRuntime.blocking(target) && GuardLogic.shieldCovers(true, bearing) ? "press" : "-";
        // 4. Approach, flank, wait, step in.
        if (steppedIn) {
            if (distance <= ENGAGE_DISTANCE) {
                mode = Mode.VANILLA;
                return;
            }
            steppedIn = false;
            flankStart = Long.MIN_VALUE;
            arrivedAt = Long.MIN_VALUE;
        }
        if (distance > MonsterLogic.SPREAD_START) {
            mode = Mode.APPROACH;
            slot = 0f;
            flankStart = Long.MIN_VALUE;
            arrivedAt = Long.MIN_VALUE;
            return;
        }
        if (order == 0 && shift == 0.0) {
            // The front zombie: straight in like a vanilla zombie, handing over at the usual distance.
            slot = 0f;
            boolean far = distance > (previous == Mode.APPROACH ? HANDOVER_DISTANCE : ENGAGE_DISTANCE);
            mode = far ? Mode.APPROACH : Mode.VANILLA;
            if (!far) stepIn();
            return;
        }
        if (flankStart == Long.MIN_VALUE) flankStart = now;
        if (now - flankStart > TacticsLogic.FLANK_MAX_TICKS) {
            stepIn();
            mode = Mode.VANILLA;
            return;
        }
        double[] p = TacticsLogic.pointAt(target.getX(), target.getZ(), target.getYHeadRot(), flankSlot + shift,
                TacticsLogic.FLANK_RADIUS);
        double dx = p[0] - zombie.getX(), dz = p[1] - zombie.getZ();
        if (dx * dx + dz * dz <= TacticsLogic.SLOT_ARRIVE * TacticsLogic.SLOT_ARRIVE) {
            if (arrivedAt == Long.MIN_VALUE) arrivedAt = now;
            mode = Mode.WAIT;
            if (now - arrivedAt >= TacticsLogic.staggerDelay(order)) {
                stepIn();
                mode = Mode.VANILLA;
            }
        } else {
            mode = Mode.FLANK;
        }
    }

    /** Walks a short way out and round (back-off after a hit, or the recover beat after a reaction); false: no spot. */
    private boolean beginRetreat(LivingEntity target, double distance, long now, Mode kind, int ticks) {
        int side = Math.floorMod(AdapterMath.seed(zombie.getUUID()) + backOffs + recoverBeats, 2L) == 0 ? 1 : -1;
        double rel = TacticsLogic.backOffBearing(bearing, side);
        double[] p = TacticsLogic.pointAt(target.getX(), target.getZ(), target.getYHeadRot(), rel,
                Math.min(ENGAGE_DISTANCE, distance + TacticsLogic.BACK_OFF_DISTANCE));
        Vec3 spot = ground(p[0], p[1], target.getY());
        if (spot == null) return false;
        backOffSide = side;
        backOffUntil = now + Math.max(1, ticks);
        moveGoal = spot;
        moveStarted = false;
        mode = kind;
        return true;
    }

    /** Starts the walk to the side of a raised shield; true when a complete path exists (the shield rule asks this). */
    private boolean startSideStep(LivingEntity target, long now) {
        double rel = TacticsLogic.shieldSide(bearing, AdapterMath.seed(zombie.getUUID()));
        double[] p = TacticsLogic.pointAt(target.getX(), target.getZ(), target.getYHeadRot(), rel, 2.0);
        Vec3 side = ground(p[0], p[1], target.getY());
        boolean reachable = side != null && walkTo(side, 1.0, true, now)
                && zombie.getNavigation().getPath() != null && zombie.getNavigation().getPath().canReach();
        if (!reachable) zombie.getNavigation().stop();
        return reachable;
    }

    @Override
    protected String tacticSummary() {
        return !WildlifeRuntime.zombieTactics() ? "tactics=off" : String.format(Locale.ROOT,
                "slot=%.0f order=%d bearing=%.0f shift=%.0f pack=%d delay=%d reckless=%s shield=%s avoided=%d commitLeft=%d",
                flankSlot, order, bearing, shift, pack, TacticsLogic.staggerDelay(order), reckless, lastShield,
                budget.avoided(), budget.commitLeft(zombie.level().getGameTime()));
    }

    private void stepIn() {
        if (!steppedIn) stepIns++;
        steppedIn = true;
    }

    // Facing-relative slot and attack order among the zombies chasing the same target nearby (fixed small box).
    private void assignFlank(LivingEntity target) {
        List<Zombie> others = zombie.level().getEntitiesOfClass(Zombie.class,
                AABB.ofSize(target.position(), PACK_RANGE * 2, 8.0, PACK_RANGE * 2),
                other -> other.isAlive() && other.getTarget() == target);
        others.sort((a, b) -> a.getUUID().compareTo(b.getUUID()));
        float yaw = target.getYHeadRot();
        int n = Math.min(others.size(), MonsterLogic.MAX_SLOTS);
        double[] bearings = new double[n];
        int self = -1;
        for (int i = 0; i < n; i++) {
            Zombie z = others.get(i);
            bearings[i] = TacticsLogic.relativeBearing(target.getX(), target.getZ(), yaw, z.getX(), z.getZ());
            if (z == zombie) self = i;
        }
        bearing = TacticsLogic.relativeBearing(target.getX(), target.getZ(), yaw, zombie.getX(), zombie.getZ());
        pack = Math.max(1, n);
        if (self < 0) {
            // Beyond the first six: a rear slot, attacking last.
            flankSlot = 180f;
            order = MonsterLogic.MAX_SLOTS - 1;
            return;
        }
        TacticsLogic.Slots slots = TacticsLogic.assignFlankSlots(bearings);
        flankSlot = slots.angles()[self];
        order = slots.order()[self];
    }

    /** A standing spot at (x, z) within one block of the reference height, or null. Never the roof heightmap. */
    private Vec3 ground(double x, double z, double refY) {
        BlockPos base = BlockPos.containing(x, refY, z);
        for (int dy : new int[] {0, 1, -1}) {
            BlockPos pos = base.above(dy);
            if (!zombie.level().isLoaded(pos)) return null;
            if (!zombie.level().getBlockState(pos).blocksMotion()
                    && !zombie.level().getBlockState(pos.above()).blocksMotion()
                    && zombie.level().getBlockState(pos.below()).blocksMotion()) {
                return new Vec3(x, pos.getY(), z);
            }
        }
        return null;
    }

    private void tune(double speedScale, double sway) {
        if (control == null) return;
        control.setSmooth(true);
        control.setSpeedScale(speedScale);
        control.setSway(sway);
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
            case FLANK -> {
                if (target == null) return;
                zombie.getLookControl().setLookAt(target, 30f, 30f);
                if (now < nextPath && !zombie.getNavigation().isDone()) return;
                double current = TacticsLogic.relativeBearing(target.getX(), target.getZ(), target.getYHeadRot(),
                        zombie.getX(), zombie.getZ());
                double slotRel = flankSlot + shift;
                double way = TacticsLogic.circleWaypoint(current, slotRel);
                double radius = Math.abs(TacticsLogic.wrap(way - slotRel)) < 1.0 ? TacticsLogic.FLANK_RADIUS
                        : TacticsLogic.FLANK_RADIUS + 0.5;
                double[] p = TacticsLogic.pointAt(target.getX(), target.getZ(), target.getYHeadRot(), way, radius);
                Vec3 goal = ground(p[0], p[1], target.getY());
                if (goal == null) goal = target.position();
                if (walkTo(goal, 1.0, false, now)) nextPath = now + REPATH_TICKS / 2;
            }
            case WAIT, STAGGERED, HOLD -> {
                zombie.getNavigation().stop();
                if (target != null) zombie.getLookControl().setLookAt(target, 30f, 30f);
            }
            case HESITATE -> {
                zombie.getNavigation().stop();
                if (target != null) zombie.getLookControl().setLookAt(target, 30f, 30f);
                if (now >= hesitateEnd) thinkNow(now);
            }
            case BACK_OFF, RECOVER -> {
                if (target != null) zombie.getLookControl().setLookAt(target, 30f, 30f);
                if (!moveStarted && moveGoal != null && now >= nextMoveTry) {
                    Walk walk = walk(moveGoal, 1.0, true, now);
                    switch (GuardLogic.pathReaction(walk == Walk.STARTED, walk != Walk.REFUSED)) {
                        case STARTED -> moveStarted = true;
                        case RETRY_LATER -> nextMoveTry = now + REPATH_TICKS / 3;
                        case GIVE_UP -> {
                            // A granted attempt found no way: stop here instead of asking again every tick.
                            moveStarted = true;
                            backOffUntil = now;
                        }
                    }
                }
                if (now >= backOffUntil) thinkNow(now);
            }
            case SIDESTEP -> {
                if (target != null) zombie.getLookControl().setLookAt(target, 30f, 30f);
            }
            case INVESTIGATE, SEARCH -> actHearing(now, 1.0);
            case ROAM -> roam(now);
            case SEEK_SHADE -> {
                if (destination == null) return;
                if (!burningInSun()) {
                    mode = Mode.VANILLA;
                    return;
                }
                if (now >= nextPath && zombie.getNavigation().isDone() && walkTo(destination, 1.1, true, now)) {
                    nextPath = now + REPATH_TICKS * 4;
                }
            }
            default -> { }
        }
    }

    private void roam(long now) {
        if (roamWalking) {
            if (!zombie.getNavigation().isDone()) return;
            roamWalking = false;
            roamLeg++;
            roamLegs++;
            roamPauseUntil = now + MonsterLogic.roamPause(AdapterMath.seed(zombie.getUUID()), roamLeg);
        }
        lookAround(now);
        if (now < roamPauseUntil) return;
        if (roamTarget == null) roamTarget = roamGoal();
        if (roamTarget != null && walkTo(roamTarget, 1.0, false, now)) {
            roamWalking = true;
            roamTarget = null;
            roamTries = 0;
            return;
        }
        // No spot, no path, or simply not this zombie's path slot (the budget staggers requests over four
        // ticks, so the retry must come on the following ticks): after a dozen tries turn a quarter and wait.
        if (++roamTries >= ROAM_MAX_TRIES) {
            roamTries = 0;
            roamTurns++;
            roamTarget = null;
            roamPauseUntil = now + MonsterLogic.ROAM_PAUSE_MIN_TICKS;
        }
    }

    // One walkable spot about a leg away along the heading, bent by the nearby zombies; never out into the sun.
    private Vec3 roamGoal() {
        List<Zombie> mates = zombie.level().getEntitiesOfClass(Zombie.class, AABB.ofSize(zombie.position(),
                        MonsterLogic.ROAM_NEIGHBOUR_RANGE * 2, 6.0, MonsterLogic.ROAM_NEIGHBOUR_RANGE * 2),
                other -> other != zombie && other.isAlive() && other.getTarget() == null);
        int n = Math.min(mates.size(), HerdLogic.MAX_NEIGHBOURS);
        roamMates = n;
        double[] xs = new double[n], zs = new double[n];
        for (int i = 0; i < n; i++) {
            xs[i] = mates.get(i).getX();
            zs[i] = mates.get(i).getZ();
        }
        double[] group = Locomotion.groupVector(zombie.getX(), zombie.getZ(), xs, zs, n,
                MonsterLogic.ROAM_COHESION_RADIUS, MonsterLogic.ROAM_SEPARATION_RADIUS);
        float heading = MonsterLogic.roamHeading(AdapterMath.seed(zombie.getUUID()), roamLeg, roamTurns);
        Vec3 home = roamHome == null ? zombie.position() : roamHome;
        double[] dir = MonsterLogic.roamDirection(heading, group[0], group[1], home.x - zombie.getX(), home.z - zombie.getZ());
        Vec3 toward = zombie.position().add(dir[0] * MonsterLogic.ROAM_LEG, 0, dir[1] * MonsterLogic.ROAM_LEG);
        Vec3 spot = DefaultRandomPos.getPosTowards(zombie, 10, 4, toward, Math.PI / 3);
        // Nothing walkable that way (a wall, a cliff): any spot the vanilla stroll would accept is better than standing.
        if (spot == null) spot = DefaultRandomPos.getPos(zombie, 10, 4);
        if (spot == null) return null;
        if (zombie.level().isDay() && zombie.level().canSeeSky(BlockPos.containing(spot))) return null;
        return spot;
    }

    @Override
    protected String detail(long now) {
        String tactic = !WildlifeRuntime.zombieTactics() ? "tactics=off" : String.format(Locale.ROOT,
                "tactics(slot=%.0fdeg order=%d bearing=%.0fdeg shift=%.0f delay=%dt steppedIn=%s reckless=%s shield=%s"
                        + " backOffs=%d sideSteps=%d holds=%d commits=%d recoverBeats=%d hesitations=%d stepIns=%d)", flankSlot, order, bearing, shift,
                TacticsLogic.staggerDelay(order), steppedIn, reckless, lastShield, backOffs, shield.sideSteps(), shield.holds(), shield.commits(), recoverBeats, hesitations, stepIns);
        return tactic + " " + String.format(Locale.ROOT, "roam(legs=%d walking=%s pauseLeft=%d mates=%d turns=%d) slot=%.0fdeg pack=%d"
                        + " lastSeenAgo=%s shade=%s", roamLegs, roamWalking, Math.max(0, roamPauseUntil - now), roamMates,
                roamTurns, slot, pack,
                lastSeen == Long.MIN_VALUE ? "-" : Long.toString(now - lastSeen),
                destination == null ? "-" : String.format(Locale.ROOT, "%.1f,%.1f,%.1f", destination.x, destination.y, destination.z));
    }
}
