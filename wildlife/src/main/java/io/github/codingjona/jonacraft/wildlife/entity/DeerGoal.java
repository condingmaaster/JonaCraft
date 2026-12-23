package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.AnimalMind;
import io.github.codingjona.jonacraft.wildlife.DeerLogic;
import io.github.codingjona.jonacraft.wildlife.DeerLogic.CalfMode;
import io.github.codingjona.jonacraft.wildlife.DeerLogic.Flee;
import io.github.codingjona.jonacraft.wildlife.DeerLogic.FleeStep;
import io.github.codingjona.jonacraft.wildlife.DeerLogic.HoldReason;
import io.github.codingjona.jonacraft.wildlife.HerdLogic;
import io.github.codingjona.jonacraft.wildlife.HomeRange;
import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import io.github.codingjona.jonacraft.wildlife.RhythmLogic;
import io.github.codingjona.jonacraft.wildlife.WaterSearch;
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
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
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
    /** Adults also hold back for calves of the herd (not only their own) within this distance. */
    private static final double GUARD_RANGE = 10.0;
    private static final int CALF_FOLLOW_REPATH_TICKS = 20;
    private static final int CALF_RUN_REPATH_TICKS = 10;
    /** Longest drink; it ends earlier once thirst is quenched. */
    private static final int DRINK_TICKS = 200;
    /** A herd member joining a drink may stop this close to the shared spot when water is beside it. */
    private static final double SOCIAL_DRINK_REACH = 3.0;
    private static final double WAKE_PLAYER_RANGE = 8.0;
    private static final int SHELTER_SAMPLES = 6;
    private static final int SHELTER_RADIUS = 8;
    private static final int SHELTER_WALK_TICKS = 100;
    private static final float DESPERATE_THIRST = 0.8f;
    /** A herd of thirsty deer drifts downhill from this thirst on when no water lies within the sweep. */
    private static final float DRIFT_THIRST = 0.3f;
    /** Herd members looked at when taking over the newest anchor. */
    private static final int ANCHOR_SCAN = 16;
    /** A calf that missed its mother's drink walks to her water itself from this thirst on... */
    private static final float CALF_OWN_DRINK = 0.4f;
    /** ...and only while she is this close (otherwise it follows her first). */
    private static final double CALF_DRINK_LEASH = 16.0;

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
    // The threat as an entity when it is one (player, wolf): its position is re-read every tick of a flight.
    private Entity threatEntity;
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
    private final DeerEntity[] neighbours = new DeerEntity[HerdLogic.MAX_NEIGHBOURS];
    private DeerEntity fleeLeader;
    // Family state. Calf side: mode towards the mother. Adult side: own calves and the calf furthest behind.
    private CalfMode calfMode = CalfMode.NO_MOTHER;
    private double motherDistance = -1;
    private boolean following;
    private long motherLostSince = Long.MIN_VALUE;
    private long nextAdoptTry = Long.MIN_VALUE;
    private int reunions;
    private long nextCalfPath;
    private long lastCall = -1_000_000L;
    private long lastAlarm = -1_000_000L;
    private int alarms;
    private int orphanCalls;
    private DeerEntity ownCalf;
    private double ownCalfDistance;
    private int calves;
    private DeerEntity laggingCalf;
    private double calfLag;
    private FleeStep fleeStep = FleeStep.RUN;
    // Holding back for a calf (adult side): whose calf, since when, how long waited, cooldown, progress check.
    private boolean laggingOwn;
    private boolean herdHurt;
    private long holdSince = Long.MIN_VALUE;
    private long waitTicks;
    private long holdCooldownUntil = -1_000_000L;
    private double threatAtHoldStart = Double.NaN;
    private double progressRef;
    private long progressAt;
    private boolean calfProgressing = true;
    private HoldReason holdReason = HoldReason.NO_CALF;
    private HoldReason holdEnd;
    private int cooldowns;
    private int calls, answers, adoptions, returns, waits, slowed;
    private int calfPaths, calfNoPath, sidesteps;
    // Calf side: progress towards the mother while following, and the sidestep around a blocking mob.
    private double calfProgressRef, calfProgressX, calfProgressZ;
    private long calfProgressAt = Long.MIN_VALUE;
    private long sidestepUntil = Long.MIN_VALUE;
    private int sidestepSide = 1;
    // Needs: water search, daily rhythm, home range.
    private final WaterProbe probe;
    private final WaterSearch.Sweep sweep = new WaterSearch.Sweep();
    private Spot sharedWater;
    private boolean socialDrink;
    private boolean socialTarget;
    private int[] waterAt;
    private int shortStops;
    private int waterLegs;
    private boolean onLeg;
    private boolean sentinel;
    private float sleepDrive;
    private boolean asleep;
    private boolean restSettled;
    private long restSince;
    private long wakeHoldUntil = Long.MIN_VALUE;
    private String wakeReason = "-";
    private boolean returningHome;
    private final HomeRange.LegCounter legs = new HomeRange.LegCounter();
    // Water behind a failed path: other bank cells of the same water (bounded), walked to instead of the target.
    private Spot walkTarget;
    private java.util.List<Spot> altQueue;
    private final java.util.List<Spot> altTried = new ArrayList<>();
    private int altTries;
    // A dry area: downhill legs towards lower ground (streams run downhill), a bounded number per episode.
    private int downhillLegs;
    private boolean driftOnLeg;
    private int driftTotal, altUsed, altFound;
    // Rest that began inside the sleep window ends with it (dawn, end of the midday doze) unless exhausted.
    private boolean restInWindow;
    private int watchGroup = -1, watchGroups;
    private boolean calfAtWater;
    private Locomotion.Tier lastTier;
    private int waterPaths, waterUnreachable, drinks, wakes, watchSlots, homeLegs, anchors, anchorsTaken, shelters;

    DeerGoal(DeerEntity deer) {
        this.deer = deer;
        this.probe = new WaterProbe(deer.level());
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // A combat pause (stumble, stun, knockdown) switches the goal off: no walk to water, no flight, until it ends.
    @Override public boolean canUse() {
        return deer.isAlive() && !deer.level().isClientSide() && !WildlifeRuntime.paused(deer);
    }
    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void stop() {
        // Interrupted: by panic after being hurt (run), or by breeding/tempting (stand); decide afresh afterwards.
        deer.getNavigation().stop();
        boolean panic = deer.getLastHurtByMob() != null || deer.isOnFire() || deer.isFreezing();
        deer.setPosture(panic ? Posture.FLEE : Posture.STAND);
        consuming = false;
        needsPath = true;
        activity = panic ? Activity.FLEEING : Activity.IDLE;
        if (panic) {
            // Hurt (also while drinking or asleep): stay afraid and awake after the vanilla panic run.
            long now = deer.level().getGameTime();
            if (asleep) wake(now, "hurt");
            wakeHoldUntil = now + RhythmLogic.WAKE_HOLD_TICKS;
            deer.mind().startle(HERD_ALARM);
        }
        asleep = false;
    }

    @Override
    public void tick() {
        long now = deer.level().getGameTime();
        Locomotion.Tier tier = deer.control().tier();
        int interval = RhythmLogic.decisionInterval(tier.decisionInterval(), asleep);
        if (!scheduled) {
            nextDecision = AdapterMath.firstDecisionTick(now, deer.getId(), interval);
            scheduled = true;
        } else if (tier != lastTier) {
            // A player came near or left: look again now instead of finishing a long (sleeping) interval.
            nextDecision = now;
        }
        lastTier = tier;
        if (asleep && Math.floorMod(now + deer.getId(), RhythmLogic.WAKE_CHECK_TICKS) == 0) wakeCheck(now);
        if (AdapterMath.decisionDue(now, nextDecision, interval)) {
            nextDecision = now + interval;
            think(now);
            if (deer.isBaby()) decideCalf(now);
        }
        if (deer.isBaby() && calfMode != CalfMode.NO_MOTHER && !calfOwnDrink()) {
            calf(now);
            return;
        }
        if (pending != Status.RUNNING) return;
        switch (action) {
            case FORAGE -> travelThenConsume(now, true);
            case DRINK -> travelThenConsume(now, false);
            case REST -> rest(now);
            case FLEE -> flee(now);
            default -> idle(now);
        }
    }

    // A calf on its own drink trip (see findWater): the drink behaviour runs instead of the calf behaviour, unless
    // its mother flees or has moved away.
    private boolean calfOwnDrink() {
        if (action != WildlifeAction.DRINK || target == null || pending != Status.RUNNING) return false;
        if (calfMode == CalfMode.RUN_TO_MOTHER || !WildlifeRuntime.deerWater()) return false;
        DeerEntity mother = deer.mother();
        return mother != null && deer.distanceTo(mother) <= CALF_DRINK_LEASH && !target.equals(sharedWater);
    }

    private void think(long now) {
        AnimalMind mind = deer.mind();
        boolean reported = pending != Status.RUNNING;
        Decision decision = mind.think(now, activity, perceive(now), pending);
        pending = Status.RUNNING;
        if (decision.action() != WildlifeAction.FLEE) directThreatSeen = Long.MIN_VALUE;
        if (decision.action() == WildlifeAction.FLEE && action != WildlifeAction.FLEE && !deer.isBaby()
                && directThreatSeen != Long.MIN_VALUE
                && AdapterMath.elapsedTicks(now, lastAlarm) >= DeerLogic.ALARM_COOLDOWN_TICKS) {
            // Only a deer that saw the threat itself snorts; the herd hears it and follows the flight.
            lastAlarm = now;
            alarms++;
            deer.call(WildlifeSounds.DEER_ALARM);
        }
        if (reported || decision.action() != action || !Objects.equals(decision.target(), target)) {
            deer.getNavigation().stop();
            action = decision.action();
            target = decision.target();
            consuming = false;
            needsPath = true;
            activity = Activity.IDLE;
            idleSlot = Long.MIN_VALUE;
            refusals = 0;
            fleeStep = FleeStep.RUN;
            holdSince = Long.MIN_VALUE;
            if (action != WildlifeAction.FLEE) herdHurt = false;
            restSettled = false;
            restSince = now;
            restInWindow = action == WildlifeAction.REST && sleepDrive >= RhythmLogic.SLEEP_DRIVE;
            shortStops = 0;
            waterLegs = 0;
            onLeg = false;
            walkTarget = null;
            altQueue = null;
            altTries = 0;
            altTried.clear();
            socialTarget = action == WildlifeAction.DRINK && socialDrink && target != null && target.equals(sharedWater);
        }
        asleep = action == WildlifeAction.REST && WildlifeRuntime.deerSleep();
    }

    private PerceptionSnapshot perceive(long now) {
        Level level = deer.level();
        threat = 0f;
        Vec3 seen = null;
        Entity seenEntity = null;
        Player player = level.getNearestPlayer(deer, PLAYER_RANGE);
        // A player holding deer food is no threat: the vanilla tempt goal lets the deer follow them instead.
        if (player != null && !player.isSpectator() && player.isAlive()
                && !DeerEntity.isDeerFood(player.getMainHandItem()) && !DeerEntity.isDeerFood(player.getOffhandItem())) {
            float t = AdapterMath.threatFromDistance(deer.distanceTo(player), PLAYER_RANGE * TrustHooks.radiusFactor(deer, player),
                    player.isShiftKeyDown());
            if (t > threat) {
                threat = t;
                seen = player.position();
                seenEntity = player;
            }
        }
        for (Wolf wolf : level.getEntitiesOfClass(Wolf.class, deer.getBoundingBox().inflate(WOLF_RANGE, 4.0, WOLF_RANGE),
                w -> w.isAlive() && !w.isTame())) {
            float t = AdapterMath.threatFromDistance(deer.distanceTo(wolf), WOLF_RANGE, false);
            if (t > threat) {
                threat = t;
                seen = wolf.position();
                seenEntity = wolf;
            }
        }
        Vec3 startle = deer.startlePos(now);
        if (startle != null) {
            threat = 1f;
            seen = startle;
            seenEntity = null;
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
            neighbours[i] = other;
            DeerGoal theirs = other.goal();
            if (theirs != null && theirs.action == WildlifeAction.FLEE && theirs.threatPos != null) {
                // Only a deer that perceived the threat itself during this flight spreads alarm; second-hand
                // alarm is not passed on again, otherwise a herd would frighten itself forever.
                boolean firstHand = DeerLogic.firstHandAlarm(theirs.directThreatSeen, now);
                if (firstHand && threat < HERD_ALARM && seen == null) {
                    threat = Math.max(threat, HERD_ALARM);
                    seen = theirs.threatPos;
                    seenEntity = theirs.threatEntity;
                }
                // Calves run to their mothers and never lead the herd's flight.
                if (!other.isBaby() && (fleeLeader == null || other.getUUID().compareTo(fleeLeader.getUUID()) < 0)) {
                    fleeLeader = other;
                }
            }
        }
        if (!deer.isBaby()) perceiveCalves(herd, seen != null ? seen : threatPos);
        HomeRange home = WildlifeRuntime.deerHome() ? anchor(herd, now) : null;
        sentinel = false;
        sleepDrive = WildlifeRuntime.deerSleep() && now >= wakeHoldUntil
                ? RhythmLogic.sleepDrive(RhythmLogic.Pattern.CREPUSCULAR, level.getDayTime()) : 0f;
        watchGroup = -1;
        if (sleepDrive >= RhythmLogic.SLEEP_DRIVE && !deer.isBaby()) sentinel = watchKeeper(herd, now);
        sharedWater = null;
        if (WildlifeRuntime.deerWater()) {
            double best = Double.MAX_VALUE;
            for (int i = 0; i < herdSize; i++) {
                DeerGoal theirs = neighbours[i].goal();
                if (theirs == null || theirs.action != WildlifeAction.DRINK || theirs.target == null) continue;
                double d = deer.distanceToSqr(neighbours[i]);
                if (d < best && !sweep.isFailed(theirs.target)) {
                    best = d;
                    sharedWater = theirs.target;
                }
            }
        }
        socialDrink = sharedWater != null;
        double[] centre = HerdLogic.centroid(herdX, herdZ, herdSize);
        herdDistance = centre == null ? 0.0 : Math.hypot(centre[0] - deer.getX(), centre[1] - deer.getZ());
        leader = fleeLeader == null || deer.getUUID().compareTo(fleeLeader.getUUID()) < 0;
        for (int i = herdSize; i < neighbours.length; i++) neighbours[i] = null;
        if (seen != null) {
            threatPos = seen;
            threatEntity = seenEntity;
            threatSeen = now;
        }
        Needs needs = deer.mind().needs();
        long round = now / Math.max(1, deer.control().tier().decisionInterval());
        Spot food = needs.hunger() >= UtilitySelector.MIN_NEED ? sampleGrass(round) : null;
        Spot water = WildlifeRuntime.deerWater() ? findWater(now, needs, home)
                : needs.thirst() >= UtilitySelector.MIN_NEED ? sampleWater(round) : null;
        // Never lie down away from the herd (a straggler walks back first), outside the home range or just after
        // being woken.
        boolean safeRest = threat <= 0f && deer.onGround() && !deer.isInWater()
                && (herdSize == 0 || herdDistance <= COHESION_RADIUS * 1.5)
                && now >= wakeHoldUntil
                && (home == null || home.distanceTo(deer.getX(), deer.getZ()) <= HomeRange.DEER_RADIUS);
        return new PerceptionSnapshot(deer.getBlockX(), deer.getBlockY(), deer.getBlockZ(), threat, food, water, safeRest,
                socialDrink, sleepDrive, sentinel);
    }

    /**
     * Water to offer the selector: a herd member's drinking spot first (the herd drinks together), then a herd
     * member's remembered water, then a capped step of this deer's own sweep. Nothing while a back-off runs, while
     * already on the way to water, or when the deer remembers water itself (the selector recalls that).
     */
    private Spot findWater(long now, Needs needs, HomeRange home) {
        float gate = socialDrink ? UtilitySelector.SOCIAL_DRINK_GATE : UtilitySelector.MIN_NEED;
        if (needs.thirst() < gate) return null;
        // Danger perceived (well below the flee threshold): no walk to water, no drink, until it is gone.
        if (Math.max(threat, needs.fear()) >= UtilitySelector.NEEDS_THREAT_FLOOR) return null;
        // A herd member's spot that proved unreachable is on the failed list ({@link #travelThenDrink}), so it is not
        // offered again; that list does the work a back-off check would do without keeping the deer from joining a
        // drink at another, reachable place.
        if (sharedWater != null) return sharedWater;
        if (deer.isBaby() && deer.mother() != null) {
            // A calf drinks beside its drinking mother; when it missed her drink and is still thirsty it walks to
            // the water she knows, but only while she is close (calfOwnDrink).
            DeerEntity mother = deer.mother();
            if (needs.thirst() < CALF_OWN_DRINK || deer.distanceTo(mother) > CALF_DRINK_LEASH) return null;
            Spot hers = mother.mind().bestWater(now);
            return hers != null && !sweep.isFailed(hers) ? hers : null;
        }
        if (action == WildlifeAction.DRINK && target != null) return null;
        if (sweep.waiting(now) || deer.mind().bestWater(now) != null) return null;
        double reach = HomeRange.DEER_RADIUS + HomeRange.WATER_MARGIN;
        boolean desperate = needs.thirst() >= DESPERATE_THIRST;
        for (int i = 0; i < herdSize; i++) {
            Spot known = neighbours[i].mind().bestWater(now);
            if (known != null && !sweep.isFailed(known) && WaterSearch.accept(known, home, reach, desperate)) return known;
        }
        BlockPos feet = deer.blockPosition();
        Spot found = sweep.step(probe, feet.getX(), feet.getY(), feet.getZ(), AdapterMath.seed(deer.getUUID()),
                WaterSearch.DEFAULT_PROBES, now, home, reach, desperate);
        // Remembered at once (and forgotten again if it proves unreachable), so the sweep does not run again.
        if (found != null) deer.mind().rememberWater(found, now);
        return found;
    }

    /**
     * The home range anchor: kept while plausible, otherwise taken over from the mother or a herd member nearby
     * (so a herd shares one), otherwise set where the deer stands.
     */
    private HomeRange anchor(List<DeerEntity> herd, long now) {
        HomeRange home = deer.home();
        if (!HomeRange.stale(home, deer.getX(), deer.getZ())) {
            // The anchor belongs to the herd: the newest one nearby (a stuck member moved it) is taken over, so a
            // herd keeps one range. Only an anchor that this deer is itself within range of counts.
            HomeRange newest = home;
            for (int i = 0; i < herd.size() && i < ANCHOR_SCAN; i++) {
                HomeRange theirs = herd.get(i).home();
                if (theirs != null && theirs.newerThan(newest)
                        && theirs.distanceTo(deer.getX(), deer.getZ()) <= HomeRange.DEER_RADIUS) {
                    newest = theirs;
                }
            }
            if (newest != home) {
                deer.setHome(newest);
                anchorsTaken++;
            }
            return newest;
        }
        HomeRange adopted = null;
        DeerEntity mother = deer.isBaby() ? deer.mother() : null;
        if (mother != null && !HomeRange.stale(mother.home(), deer.getX(), deer.getZ())) adopted = mother.home();
        for (int i = 0; adopted == null && i < herd.size() && i < ANCHOR_SCAN; i++) {
            HomeRange theirs = herd.get(i).home();
            if (theirs != null && theirs.distanceTo(deer.getX(), deer.getZ()) <= HomeRange.DEER_RADIUS) adopted = theirs;
        }
        if (adopted == null) adopted = new HomeRange(deer.getBlockX(), deer.getBlockY(), deer.getBlockZ(), now);
        deer.setHome(adopted);
        anchors++;
        return adopted;
    }

    // Whether this deer keeps watch. Every adult member sorts the same candidates by UUID (itself included); they are
    // split into groups of at most eight by sorted order and each group has one sentinel (RhythmLogic.keepsWatch).
    private boolean watchKeeper(List<DeerEntity> herd, long now) {
        List<UUID> ids = new ArrayList<>(herd.size() + 1);
        ids.add(deer.getUUID());
        for (DeerEntity other : herd) {
            if (!other.isBaby()) ids.add(other.getUUID());
        }
        ids.sort(UUID::compareTo);
        int n = Math.min(ids.size(), RhythmLogic.MAX_WATCH_CANDIDATES);
        long[] seeds = new long[n];
        int rank = -1;
        for (int i = 0; i < n; i++) {
            seeds[i] = AdapterMath.seed(ids.get(i));
            if (ids.get(i).equals(deer.getUUID())) rank = i;
        }
        watchGroups = RhythmLogic.watchGroups(n);
        watchGroup = rank < 0 ? -1 : RhythmLogic.watchGroup(rank, n);
        return rank >= 0 && RhythmLogic.keepsWatch(seeds, n, rank, now);
    }

    // While asleep, every few ticks: hurt, a noise, a fleeing herd member or a player close by wakes the deer.
    private void wakeCheck(long now) {
        if (deer.hurtTime > 0) {
            wake(now, "hurt");
            return;
        }
        if (restInWindow && RhythmLogic.wakesAtWindowEnd(RhythmLogic.Pattern.CREPUSCULAR, deer.level().getDayTime(),
                RhythmLogic.wakeMargin(AdapterMath.seed(deer.getUUID())), deer.mind().needs().fatigue())) {
            // The night's sleep (or the midday doze) is over: up with the herd, as farm animals rise in the morning.
            wake(now, "dawn");
            return;
        }
        NoiseBuffer.Noise noise = WildlifeRuntime.noise((ServerLevel) deer.level())
                .loudestAt(deer.getX(), deer.getY(), deer.getZ(), now, restSince);
        float loudness = noise == null ? 0f : noise.loudnessAt(deer.getX(), deer.getY(), deer.getZ());
        if (loudness >= RhythmLogic.WAKE_LOUDNESS) {
            wake(now, "noise");
            if (loudness >= RhythmLogic.STARTLE_LOUDNESS) {
                deer.mind().startle(loudness);
                threatPos = new Vec3(noise.x(), noise.y(), noise.z());
                threatEntity = null;
                threatSeen = now;
                directThreatSeen = now;
            }
            return;
        }
        for (int i = 0; i < herdSize; i++) {
            DeerEntity other = neighbours[i];
            DeerGoal theirs = other == null || !other.isAlive() ? null : other.goal();
            if (theirs != null && theirs.action == WildlifeAction.FLEE) {
                wake(now, "herd");
                return;
            }
        }
        Player player = deer.level().getNearestPlayer(deer, WAKE_PLAYER_RANGE);
        if (player != null && !player.isSpectator() && !player.isCreative()) wake(now, "player");
    }

    private void wake(long now, String reason) {
        wakes++;
        wakeReason = reason;
        asleep = false;
        wakeHoldUntil = now + RhythmLogic.WAKE_HOLD_TICKS;
        nextDecision = now;
        deer.setPosture(Posture.ALERT);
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
        if (!food && WildlifeRuntime.deerWater()) {
            travelThenDrink(now);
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
            if (!deer.level().isLoaded(pos)) {
                report(Status.BLOCKED, now);
                return;
            }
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

    /**
     * Water as found by the sweep: the target is the stand cell beside the water. One budgeted path per attempt,
     * kept only when it reaches the cell; an unreachable spot is reported, never offered again by this sweep and
     * further attempts back off. Drinking lasts until thirst is quenched (at most {@link #DRINK_TICKS}).
     */
    private void travelThenDrink(long now) {
        // The stand cell walked to: the decision's target, or another bank cell of the same water after a failed path.
        Spot stand = walkTarget != null ? walkTarget : target;
        double cx = stand.x() + 0.5, cy = stand.y(), cz = stand.z() + 0.5;
        if (consuming) {
            if (waterAt != null) deer.getLookControl().setLookAt(waterAt[0] + 0.5, waterAt[1] + 0.8, waterAt[2] + 0.5);
            if (now >= phaseUntil || deer.mind().needs().thirst() <= UtilitySelector.QUENCHED) report(Status.COMPLETED, now);
            return;
        }
        deer.setPosture(threat > 0f ? Posture.ALERT : Posture.STAND);
        double dx = deer.getX() - cx, dy = deer.getY() - cy, dz = deer.getZ() - cz;
        boolean there = AdapterMath.withinReach(dx, dy, dz, 1.3, 1.5);
        boolean near = !there && socialTarget && AdapterMath.withinReach(dx, dy, dz, SOCIAL_DRINK_REACH, 2.0)
                && (deer.getNavigation().isDone() || Math.floorMod(now + deer.getId(), 5) == 0);
        if (there || near) {
            BlockPos feet = deer.blockPosition();
            waterAt = there ? WaterSearch.waterBeside(probe, stand.x(), stand.y(), stand.z())
                    : WaterSearch.waterBeside(probe, feet.getX(), feet.getY(), feet.getZ());
            if (waterAt == null && near) waterAt = waterAround(feet);
            if (waterAt != null) {
                deer.getNavigation().stop();
                consuming = true;
                phaseUntil = now + DRINK_TICKS;
                activity = Activity.DRINKING;
                deer.setPosture(Posture.DRINK);
                drinks++;
                sweep.succeeded();
                deer.mind().rememberWater(stand, now);
                if (!stand.equals(target)) {
                    // Reached by another bank cell: that cell is the water this deer knows from now on.
                    deer.mind().forgetWater(target);
                }
                downhillLegs = 0;
                return;
            }
            if (there) {
                // The water is gone (drained, frozen, built over): forget it.
                deer.mind().forgetWater(target);
                deer.mind().forgetWater(stand);
                sweep.failed(target, now);
                report(Status.BLOCKED, now);
                return;
            }
        }
        if (needsPath) {
            if (!deer.level().isLoaded(BlockPos.containing(cx, cy, cz))) {
                report(Status.BLOCKED, now);
                return;
            }
            if (!WildlifeRuntime.budget().tryAcquire(now, deer.getId(), false)) {
                refusals++;
                if (PathBudget.starved(refusals)) report(Status.BLOCKED, now);
                return;
            }
            refusals = 0;
            waterPaths++;
            Path path = deer.getNavigation().createPath(new BlockPos(stand.x(), stand.y(), stand.z()), 0);
            WaterSearch.PathVerdict verdict = verdict(path, cx, cy, cz, waterLegs);
            if (verdict == WaterSearch.PathVerdict.LEG) {
                // Water beyond the path range: walk the partial path, then ask again from its end.
                waterLegs++;
                onLeg = true;
                deer.getNavigation().moveTo(path, gaitSpeed());
                needsPath = false;
                activity = Activity.MOVING;
                return;
            }
            onLeg = false;
            if (verdict == WaterSearch.PathVerdict.UNREACHABLE) {
                waterUnreachable++;
                if (nextBank(stand)) return;
                // Every bank cell tried: the water counts as failed (also when a herd member led here: the failed
                // list stops the shared spot from being offered, and asked for, again at every decision).
                sweep.failed(target, now);
                deer.mind().forgetWater(target);
                deer.mind().forgetWater(stand);
                report(Status.BLOCKED, now);
                return;
            }
            deer.getNavigation().moveTo(path, gaitSpeed());
            needsPath = false;
            activity = Activity.MOVING;
        } else if (deer.getNavigation().isDone()) {
            // End of a leg, or stopped short (pushed, the cell taken): a fresh path, counted against the budget
            // again; short stops not forever, legs capped by MAX_LEGS.
            needsPath = true;
            if (onLeg) onLeg = false;
            else if (++shortStops > 3) report(Status.BLOCKED, now);
        }
    }

    /**
     * After a failed path: picks another walkable bank cell of the same water (found once per water with a capped
     * number of reads, at most {@link WaterSearch#MAX_ALT_TRIES} tried) and arranges for a path to it on the next
     * tick. False when none is left.
     */
    private boolean nextBank(Spot failedStand) {
        if (!altTried.contains(failedStand)) altTried.add(failedStand);
        if (altQueue == null) {
            int[] water = WaterSearch.waterBeside(probe, failedStand.x(), failedStand.y(), failedStand.z());
            altQueue = new ArrayList<>();
            if (water != null) {
                altQueue.addAll(WaterSearch.bankAlternatives(probe, water[0], water[1], water[2], deer.getBlockX(),
                        deer.getBlockZ(), altTried, WaterSearch.MAX_ALT_TRIES));
                altFound += altQueue.size();
            }
        }
        while (altTries < WaterSearch.MAX_ALT_TRIES && !altQueue.isEmpty()) {
            Spot next = altQueue.remove(0);
            if (altTried.contains(next) || sweep.isFailed(next)) continue;
            altTries++;
            altUsed++;
            altTried.add(next);
            walkTarget = next;
            needsPath = true;
            onLeg = false;
            waterLegs = 0;
            shortStops = 0;
            return true;
        }
        return false;
    }

    private WaterSearch.PathVerdict verdict(Path path, double cx, double cy, double cz, int legsDone) {
        if (path == null) return WaterSearch.PathVerdict.UNREACHABLE;
        Node end = path.getEndNode();
        double endToTarget = end == null ? Double.NaN : Math.sqrt(end.distanceToSqr(BlockPos.containing(cx, cy, cz)));
        return WaterSearch.pathVerdict(true, path.canReach(), Math.sqrt(deer.distanceToSqr(cx, cy, cz)), endToTarget,
                deer.getAttributeValue(Attributes.FOLLOW_RANGE), legsDone);
    }

    // Water one or two blocks down in the 3x3 ring around a cell (a herd member drinking beside the lead).
    private int[] waterAround(BlockPos feet) {
        for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
                if (ox == 0 && oz == 0) continue;
                for (int dy = 1; dy <= 2; dy++) {
                    if (probe.water(feet.getX() + ox, feet.getY() - dy, feet.getZ() + oz)) {
                        return new int[] {feet.getX() + ox, feet.getY() - dy, feet.getZ() + oz};
                    }
                }
            }
        }
        return null;
    }

    private void rest(long now) {
        activity = Activity.RESTING;
        if (!restSettled && WildlifeRuntime.deerSleep()) {
            // Night sleep: first a short walk under leaves if a sheltered spot is close (one try per rest).
            if (restSince == now && sleepDrive >= RhythmLogic.SLEEP_DRIVE
                    && !probe.sheltered(deer.getBlockX(), deer.getBlockZ())) {
                BlockPos shelter = shelterNear(now);
                if (shelter != null && walkTo(shelter.getX() + 0.5, shelter.getY(), shelter.getZ() + 0.5,
                        Locomotion.Gait.WALK.speed(), false, now)) {
                    shelters++;
                }
            }
            if (!deer.getNavigation().isDone() && now - restSince < SHELTER_WALK_TICKS) {
                activity = Activity.MOVING;
                deer.setPosture(Posture.STAND);
                return;
            }
            restSettled = true;
        }
        deer.getNavigation().stop();
        deer.setPosture(Posture.LIE);
    }

    private BlockPos shelterNear(long now) {
        BlockPos feet = deer.blockPosition();
        long seed = AdapterMath.seed(deer.getUUID());
        long round = now / RhythmLogic.SLEEP_DECISION_TICKS;
        for (int i = 0; i < SHELTER_SAMPLES; i++) {
            int x = feet.getX() + AdapterMath.sampleOffset(seed, round, 40 + i * 2, SHELTER_RADIUS);
            int z = feet.getZ() + AdapterMath.sampleOffset(seed, round, 41 + i * 2, SHELTER_RADIUS);
            if (!probe.sheltered(x, z)) continue;
            int y = probe.surface(x, z);
            if (Math.abs(y - feet.getY()) <= 2 && probe.standable(x, y, z)) return new BlockPos(x, y, z);
        }
        return null;
    }

    private void flee(long now) {
        FleeStep step = holdForCalf(now);
        if (step == FleeStep.WAIT && laggingCalf != null) {
            deer.getNavigation().stop();
            deer.getLookControl().setLookAt(laggingCalf, 30f, 30f);
            deer.setPosture(Posture.ALERT);
            needsPath = true;
            activity = Activity.FLEEING;
            return;
        }
        deer.setPosture(Posture.FLEE);
        if (!deer.getNavigation().isDone()) deer.getNavigation().setSpeedModifier(fleeSpeed());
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
            if (walkTo(destination.x, destination.y, destination.z, fleeSpeed(), true, now)) {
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
        if (ownCalf != null && DeerLogic.motherReturns(ownCalfDistance)) {
            // A mother does not wander off: she walks back to a calf that has fallen behind (or called for her).
            idleAct = IdleAct.SHIFT;
            deer.getLookControl().setLookAt(ownCalf, 30f, 30f);
            double speed = ownCalfDistance > 2 * DeerLogic.RETURN_DISTANCE
                    ? Locomotion.Gait.TROT.speed() : Locomotion.Gait.WALK.speed();
            if (walkTo(ownCalf.getX(), ownCalf.getY(), ownCalf.getZ(), speed, false, now)) returns++;
            else idleSlot = Long.MIN_VALUE; // not this budget slot: try again next tick
            return;
        }
        HomeRange home = WildlifeRuntime.deerHome() ? deer.home() : null;
        double homeDistance = home == null ? 0.0 : home.distanceTo(deer.getX(), deer.getZ());
        returningHome = home != null && HomeRange.returning(returningHome, homeDistance, HomeRange.DEER_RADIUS);
        if (returningHome) {
            // Driven out of the home range (a flight): walk back in legs; the herd shares the anchor and comes along.
            idleAct = IdleAct.SHIFT;
            if (deer.getNavigation().isDone()) {
                if (legs.exhausted(homeDistance)) {
                    // No way back (river, cliff, fence): this becomes home instead of trying forever. Only legs that
                    // really started count (a refused path or a failed moveTo is no attempt against an obstacle).
                    deer.setHome(new HomeRange(deer.getBlockX(), deer.getBlockY(), deer.getBlockZ(), now));
                    anchors++;
                    returningHome = false;
                    legs.reset();
                    return;
                }
                double[] leg = home.legToward(deer.getX(), deer.getZ(), HomeRange.RETURN_LEG);
                if (walkTo(leg[0], groundY(leg[0], leg[1]), leg[1], Locomotion.Gait.WALK.speed(), false, now)) {
                    legs.started(homeDistance);
                    homeLegs++;
                } else {
                    idleSlot = Long.MIN_VALUE;
                }
            }
            return;
        }
        legs.reset();
        if (dryDrift(now, home)) return;
        float sociability = deer.mind().personality().sociability();
        double[] group = Locomotion.groupVector(deer.getX(), deer.getZ(), herdX, herdZ, herdSize,
                COHESION_RADIUS * (1.0 - sociability / 3.0), SEPARATION_RADIUS);
        double pull = Math.hypot(group[0], group[1]);
        if (pull > 0.05) {
            idleAct = IdleAct.SHIFT;
            double step = HerdLogic.shouldRegroup(herdDistance, 0, COHESION_RADIUS, sociability, herdSize)
                    ? Math.min(herdDistance, 8.0) : 2.0;
            double x = deer.getX() + group[0] / pull * step, z = deer.getZ() + group[1] / pull * step;
            int y = deer.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            if (Math.abs(y - deer.getY()) <= 4) walkTo(x, y, z, Locomotion.Gait.WALK.speed(), false, now);
            return;
        }
        if (sentinel) {
            // Keeping watch while the herd sleeps: stands with the head up and looks around in turn; no wandering.
            watchSlots++;
            idleAct = IdleAct.STAND;
            float watchYaw = deer.getYRot();
            int turn = (int) Math.floorMod(slot, 3L);
            glance(turn == 0 ? watchYaw - 70f : turn == 1 ? watchYaw + 70f : watchYaw + 150f);
            deer.setPosture(Posture.ALERT);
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
                if (home != null && HomeRange.shiftHome(homeDistance, HomeRange.DEER_RADIUS)) {
                    // Near the edge of the range: small shifts lean homewards.
                    double[] leg = home.legToward(deer.getX(), deer.getZ(), 5.0);
                    walkTo(leg[0], groundY(leg[0], leg[1]), leg[1], Locomotion.Gait.WALK.speed(), false, now);
                } else {
                    Vec3 spot = DefaultRandomPos.getPos(deer, 5, 2);
                    if (spot != null) walkTo(spot.x, spot.y, spot.z, Locomotion.Gait.WALK.speed(), false, now);
                }
            }
            default -> { }
        }
    }

    /**
     * A thirsty deer whose sweep found no water: drifts downhill in legs of {@link WaterSearch#DOWNHILL_LEG} blocks
     * (streams run downhill) inside its home range, looks around with a short sweep after each leg, and gives up
     * after {@link WaterSearch#DOWNHILL_MAX_LEGS} legs or at the lowest point until the next full sweep has run dry
     * again. Between legs it behaves normally (grazes, idles). Calves follow their mother instead.
     */
    private boolean dryDrift(long now, HomeRange home) {
        if (!WildlifeRuntime.deerWater() || deer.isBaby() || threat > 0f) return false;
        if (deer.mind().needs().thirst() < DRIFT_THIRST) {
            downhillLegs = 0;
            driftOnLeg = false;
            return false;
        }
        if (!deer.getNavigation().isDone()) return false;
        if (driftOnLeg) {
            // The leg is over: sweep the new surroundings (a short one) before going further.
            driftOnLeg = false;
            sweep.relocated();
            return false;
        }
        if (downhillLegs >= WaterSearch.DOWNHILL_MAX_LEGS) {
            if (!sweep.waiting(now)) downhillLegs = 0; // the back-off is over: a new episode may begin
            return false;
        }
        if (!sweep.dry()) return false;
        BlockPos feet = deer.blockPosition();
        int dir = WaterSearch.downhillDirection(probe, feet.getX(), feet.getY(), feet.getZ(), home, HomeRange.DEER_RADIUS,
                AdapterMath.seed(deer.getUUID()));
        if (dir < 0) {
            downhillLegs = WaterSearch.DOWNHILL_MAX_LEGS; // nothing lower inside the range: stay until the next sweep
            return false;
        }
        int[] t = WaterSearch.downhillTarget(feet.getX(), feet.getZ(), dir);
        idleAct = IdleAct.SHIFT;
        if (walkTo(t[0] + 0.5, groundY(t[0], t[1]), t[1] + 0.5, Locomotion.Gait.WALK.speed(), false, now)) {
            downhillLegs++;
            driftTotal++;
            driftOnLeg = true;
        } else {
            idleSlot = Long.MIN_VALUE;
        }
        return true;
    }

    /**
     * Holding back for a calf, re-evaluated every tick of a flight (the rules are {@link DeerLogic#fleeStep}): the
     * threat's and the calf's positions are re-read, a calf that is leashed, riding or not getting nearer holds
     * nobody, and damage to this deer, the calf or a herd neighbour ends every hold for the rest of the flight.
     */
    private FleeStep holdForCalf(long now) {
        if (threatEntity != null) {
            if (threatEntity.isAlive() && !threatEntity.isRemoved() && threatEntity.level() == deer.level()) {
                threatPos = threatEntity.position();
            } else {
                threatEntity = null;
            }
        }
        if (laggingCalf != null && (!laggingCalf.isAlive() || laggingCalf.isRemoved())) laggingCalf = null;
        double tx = threatPos == null ? Double.NaN : threatPos.x, tz = threatPos == null ? Double.NaN : threatPos.z;
        calfLag = laggingCalf == null ? 0.0
                : DeerLogic.lagBehind(deer.getX(), deer.getZ(), laggingCalf.getX(), laggingCalf.getZ(), tx, tz);
        if (deer.hurtTime > 0 || (laggingCalf != null && laggingCalf.hurtTime > 0)) herdHurt = true;
        for (int i = 0; i < herdSize && !herdHurt; i++) {
            DeerEntity other = neighbours[i];
            if (other != null && other.hurtTime > 0 && deer.distanceToSqr(other) <= GUARD_RANGE * GUARD_RANGE) {
                herdHurt = true;
            }
        }
        double threatDistance = threatPos == null ? Double.NaN : Math.hypot(tx - deer.getX(), tz - deer.getZ());
        boolean holding = fleeStep != FleeStep.RUN && holdSince != Long.MIN_VALUE;
        if (holding && AdapterMath.elapsedTicks(now, progressAt) >= DeerLogic.PROGRESS_WINDOW_TICKS) {
            calfProgressing = DeerLogic.progressing(progressRef, calfLag);
            progressRef = calfLag;
            progressAt = now;
        }
        boolean calfFree = laggingCalf != null && !laggingCalf.isLeashed() && !laggingCalf.isPassenger()
                && (!holding || calfProgressing);
        Flee flee = DeerLogic.fleeStep(calfLag, threatDistance, laggingOwn, calfFree, herdHurt, now < holdCooldownUntil,
                holding ? threatAtHoldStart : Double.NaN, holding ? AdapterMath.elapsedTicks(now, holdSince) : 0L,
                holding ? waitTicks : 0L);
        FleeStep step = flee.step();
        if (DeerLogic.startsCooldown(fleeStep, flee)) {
            holdCooldownUntil = now + DeerLogic.HOLD_COOLDOWN_TICKS;
            cooldowns++;
        }
        if (fleeStep != FleeStep.RUN && step == FleeStep.RUN) {
            holdEnd = flee.reason();
            holdSince = Long.MIN_VALUE;
            needsPath = true;
        } else if (step != FleeStep.RUN && !holding) {
            holdSince = now;
            waitTicks = 0;
            threatAtHoldStart = threatDistance;
            progressRef = calfLag;
            progressAt = now;
            calfProgressing = true;
        }
        if (step != fleeStep) {
            if (step == FleeStep.WAIT) waits++;
            else if (step == FleeStep.SLOW) slowed++;
        }
        if (step == FleeStep.WAIT) waitTicks++;
        fleeStep = step;
        holdReason = flee.reason();
        return step;
    }

    private double fleeSpeed() {
        return DeerLogic.fleeSpeed(fleeStep == FleeStep.WAIT ? FleeStep.SLOW : fleeStep, gaitSpeed());
    }

    // ---- Family ---------------------------------------------------------------------------------------------

    // Adult side, at decision time: own calves (any distance in the herd box) and the calf furthest behind in a
    // flight among own calves and calves of the herd within GUARD_RANGE.
    private void perceiveCalves(List<DeerEntity> herd, Vec3 threatAt) {
        ownCalf = null;
        ownCalfDistance = 0.0;
        calves = 0;
        laggingCalf = null;
        calfLag = 0.0;
        laggingOwn = false;
        DeerEntity otherCalf = null;
        double otherLag = 0.0;
        UUID me = deer.getUUID();
        double tx = threatAt == null ? Double.NaN : threatAt.x, tz = threatAt == null ? Double.NaN : threatAt.z;
        for (DeerEntity other : herd) {
            if (!other.isBaby()) continue;
            boolean mine = me.equals(other.motherId());
            double d = deer.distanceTo(other);
            if (!mine && d > GUARD_RANGE) continue;
            double lag = DeerLogic.lagBehind(deer.getX(), deer.getZ(), other.getX(), other.getZ(), tx, tz);
            if (mine) {
                calves++;
                if (ownCalf == null || d < ownCalfDistance) {
                    ownCalf = other;
                    ownCalfDistance = d;
                }
                if (lag > calfLag) {
                    calfLag = lag;
                    laggingCalf = other;
                    laggingOwn = true;
                }
            } else if (lag > otherLag) {
                otherLag = lag;
                otherCalf = other;
            }
        }
        // Her own calf first; somebody else's calf only when none of her own is behind.
        if (!(calfLag > DeerLogic.KEEP_LAG) && otherLag > calfLag) {
            calfLag = otherLag;
            laggingCalf = otherCalf;
            laggingOwn = false;
        }
    }

    // Calf side, at decision time: find (or adopt) the mother and choose the mode towards her.
    private void decideCalf(long now) {
        DeerEntity mother = deer.mother();
        DeerEntity birthMother = deer.returnedBirthMother();
        if (birthMother != null && birthMother != mother) {
            // The real mother turned up again after the calf was fostered: it goes back to her.
            deer.reunite(birthMother);
            mother = birthMother;
            reunions++;
        }
        if (mother == null) {
            if (motherLostSince == Long.MIN_VALUE) motherLostSince = now;
            if (DeerLogic.shouldAdopt(deer.motherId() != null, deer.motherDead(),
                    AdapterMath.elapsedTicks(now, motherLostSince)) && now >= nextAdoptTry) {
                nextAdoptTry = now + DeerLogic.MOTHER_LOST_TICKS;
                adopt();
                mother = deer.mother();
            }
        }
        if (mother != null) motherLostSince = Long.MIN_VALUE;
        motherDistance = mother == null ? -1.0 : deer.distanceTo(mother);
        DeerGoal hers = mother == null ? null : mother.goal();
        boolean motherFleeing = hers != null && hers.action == WildlifeAction.FLEE;
        boolean motherResting = mother != null && mother.posture() == Posture.LIE;
        calfAtWater = mother != null && mother.posture() == Posture.DRINK && motherDistance <= SOCIAL_DRINK_REACH
                && waterAround(deer.blockPosition()) != null;
        CalfMode mode = DeerLogic.calfMode(motherDistance, motherFleeing, motherResting,
                action == WildlifeAction.FLEE, following);
        if (mode != calfMode) {
            nextCalfPath = now;
            calfProgressAt = Long.MIN_VALUE;
            sidestepUntil = Long.MIN_VALUE;
            if (calfMode == CalfMode.NO_MOTHER) deer.getNavigation().stop();
        }
        calfMode = mode;
        following = mode == CalfMode.FOLLOW || mode == CalfMode.RUN_TO_MOTHER;
        if (mother != null) orphanCalls = 0;
        if (DeerLogic.calfCalls(mode, motherDistance, AdapterMath.elapsedTicks(now, lastCall), orphanCalls)) {
            lastCall = now;
            calls++;
            if (mode == CalfMode.NO_MOTHER) orphanCalls++;
            deer.call(WildlifeSounds.DEER_CALF);
            if (hers != null) hers.hearCalf(deer, now);
        }
    }

    // The mother hears her calf call: she turns to it and, if it is far, walks back in her next idle slot.
    private void hearCalf(DeerEntity calf, long now) {
        answers++;
        ownCalf = calf;
        ownCalfDistance = deer.distanceTo(calf);
        idleSlot = Long.MIN_VALUE;
        if (action != WildlifeAction.FLEE && AdapterMath.elapsedTicks(now, lastCall) >= DeerLogic.CALL_COOLDOWN_TICKS) {
            // A soft contact grunt back, so the calf (and the player) can hear where she is.
            lastCall = now;
            deer.call(WildlifeSounds.DEER_AMBIENT);
        }
        if (action == WildlifeAction.IDLE) deer.getLookControl().setLookAt(calf, 30f, 30f);
    }

    // An orphan (mother dead or never known, or out of reach for minutes) takes the nearest doe, or the nearest
    // adult, as mother; a mother that was only out of reach stays remembered and gets the calf back on return.
    private void adopt() {
        // One query also catches the other calves (a little wider, they may trail their mother), to know which
        // does already have one. Every adult in range is a candidate; pickFoster scans them all for the nearest.
        double reach = DeerLogic.MOTHER_RANGE + DeerLogic.FOLLOW_START;
        List<DeerEntity> near = deer.level().getEntitiesOfClass(DeerEntity.class,
                deer.getBoundingBox().inflate(reach, 6.0, reach), other -> other != deer && other.isAlive());
        Set<UUID> mothers = new HashSet<>();
        List<DeerEntity> adults = new ArrayList<>();
        for (DeerEntity other : near) {
            if (!other.isBaby()) adults.add(other);
            else if (other.motherId() != null) mothers.add(other.motherId());
        }
        int n = adults.size();
        double[] distance = new double[n];
        boolean[] adult = new boolean[n];
        boolean[] antlers = new boolean[n];
        boolean[] hasCalf = new boolean[n];
        for (int i = 0; i < n; i++) {
            DeerEntity other = adults.get(i);
            distance[i] = deer.distanceTo(other);
            adult[i] = true;
            antlers[i] = other.hasAntlers();
            hasCalf[i] = mothers.contains(other.getUUID());
        }
        int pick = DeerLogic.pickFoster(distance, adult, antlers, hasCalf, n);
        if (pick >= 0) {
            deer.foster(adults.get(pick));
            adoptions++;
        }
    }

    // A calf with a mother: stay close, copy her grazing, lie down beside her, run to her when she flees.
    private void calf(long now) {
        DeerEntity mother = deer.mother();
        if (mother == null) {
            calfMode = CalfMode.NO_MOTHER;
            following = false;
            return;
        }
        double distance = deer.distanceTo(mother);
        switch (calfMode) {
            case LIE_BY -> {
                deer.getNavigation().stop();
                deer.setPosture(Posture.LIE);
                activity = Activity.RESTING;
            }
            case STAY -> {
                activity = deer.getNavigation().isDone() ? Activity.IDLE : Activity.MOVING;
                if (mother.posture() == Posture.DRINK && calfAtWater) {
                    // Drinks beside its mother when there is water within reach.
                    deer.setPosture(Posture.DRINK);
                    activity = Activity.DRINKING;
                } else if (mother.posture() == Posture.GRAZE
                        && grazable(deer.level().getBlockState(deer.blockPosition().below()))) {
                    // Grazes with her, and that feeds it (before, the copied pose left its hunger rising).
                    deer.setPosture(Posture.GRAZE);
                    activity = Activity.EATING;
                } else {
                    deer.setPosture(Posture.STAND);
                }
                long slot = Locomotion.idleSlot(now, deer.getId());
                if (slot != idleSlot) {
                    idleSlot = slot;
                    idleAct = Locomotion.idleAct(AdapterMath.seed(deer.getUUID()), slot);
                    if (idleAct == IdleAct.LOOK_LEFT || idleAct == IdleAct.LOOK_RIGHT) {
                        glance(deer.getYRot() + (idleAct == IdleAct.LOOK_LEFT ? -70f : 70f));
                    } else {
                        deer.getLookControl().setLookAt(mother, 20f, 20f);
                    }
                }
            }
            default -> {
                boolean run = calfMode == CalfMode.RUN_TO_MOTHER;
                deer.setPosture(run ? Posture.FLEE : Posture.STAND);
                activity = run ? Activity.FLEEING : Activity.MOVING;
                if (!run && distance <= DeerLogic.FOLLOW_STOP) {
                    deer.getNavigation().stop();
                    following = false;
                    calfMode = CalfMode.STAY;
                    return;
                }
                // Walking around something: let the sidestep finish (or time out) before heading for her again.
                if (now < sidestepUntil && !deer.getNavigation().isDone()) return;
                if (calfProgressAt == Long.MIN_VALUE || calfProgressRef - distance >= DeerLogic.CALF_MIN_PROGRESS) {
                    calfProgressRef = distance;
                    calfProgressAt = now;
                    calfProgressX = deer.getX();
                    calfProgressZ = deer.getZ();
                } else if (DeerLogic.calfStuck(calfProgressRef, distance,
                        Math.hypot(deer.getX() - calfProgressX, deer.getZ() - calfProgressZ),
                        AdapterMath.elapsedTicks(now, calfProgressAt))) {
                    // Paths ignore mobs: a straight walk into a deer that does not give way never ends. Step aside;
                    // keep the side while it works, switch when no path leads there.
                    double[] step = DeerLogic.sidestep(mother.getX() - deer.getX(), mother.getZ() - deer.getZ(),
                            sidestepSide);
                    int refusedBefore = refusals;
                    double speed = DeerLogic.calfGait(calfMode, distance).speed();
                    if (walkTo(deer.getX() + step[0], deer.getY(), deer.getZ() + step[1], speed, run, now)) {
                        sidesteps++;
                        sidestepUntil = now + DeerLogic.SIDESTEP_TICKS;
                        nextCalfPath = sidestepUntil;
                    } else if (refusals != refusedBefore + 1) {
                        sidestepSide = -sidestepSide;
                    } else {
                        return;
                    }
                    calfProgressRef = distance;
                    calfProgressAt = now;
                    calfProgressX = deer.getX();
                    calfProgressZ = deer.getZ();
                    return;
                }
                if (now >= nextCalfPath || deer.getNavigation().isDone()) {
                    double speed = DeerLogic.calfGait(calfMode, distance).speed();
                    int refusedBefore = refusals;
                    if (walkTo(mother.getX(), mother.getY(), mother.getZ(), speed, run, now)) {
                        nextCalfPath = now + (run ? CALF_RUN_REPATH_TICKS : CALF_FOLLOW_REPATH_TICKS);
                        calfPaths++;
                    } else if (refusals != refusedBefore + 1) {
                        calfNoPath++;
                    }
                }
            }
        }
    }

    private int groundY(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        return probe.loaded(bx, bz) ? probe.surface(bx, bz) : deer.getBlockY();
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
                describeFamily(),
                describeNeeds(),
                deer.control().describe()
        };
    }

    private String describeNeeds() {
        long now = deer.level().getGameTime();
        HomeRange home = deer.home();
        Spot best = deer.mind().bestWater(now);
        return String.format(Locale.ROOT,
                "water: known=%d best=%s social=%s drinks=%d paths=%d unreachable=%d sweep=%d/%d probes=%d found=%d"
                        + " failures=%d backoff=%dt | sleep: drive=%.2f asleep=%s sentinel=%s watchSlots=%d wakes=%d"
                        + " lastWake=%s shelters=%d | home: %s dist=%.1f returning=%s legs=%d anchors=%d taken=%d"
                        + " | search: reads last=%d peak=%d alts=%d/%d drift=%d dry=%s watch=%d/%d",
                deer.mind().waterMemories(now), best == null ? "-" : best.x() + "," + best.y() + "," + best.z(),
                socialDrink, drinks, waterPaths, waterUnreachable, sweep.cursor(), sweep.limit(), sweep.probes(),
                sweep.found(), sweep.failures(), sweep.backoffLeft(now), sleepDrive, asleep, sentinel,
                watchSlots, wakes, wakeReason, shelters,
                home == null ? "-" : home.x() + "," + home.y() + "," + home.z() + "@" + home.stamp(),
                home == null ? 0.0 : home.distanceTo(deer.getX(), deer.getZ()), returningHome, homeLegs, anchors, anchorsTaken,
                sweep.lastReads(), sweep.peakReads(), altUsed, altFound, driftTotal, sweep.dry(), watchGroup + 1, watchGroups);
    }

    // Compact state for the herd summary command.
    boolean asleep() { return asleep; }
    boolean sentinel() { return sentinel; }
    boolean returningHome() { return returningHome; }
    int watchGroup() { return watchGroup; }
    int watchGroups() { return watchGroups; }
    int peakReads() { return sweep.peakReads(); }
    int drinks() { return drinks; }
    int waterPaths() { return waterPaths; }
    int waterUnreachable() { return waterUnreachable; }
    int wakes() { return wakes; }
    WildlifeAction action() { return action; }
    long probes() { return sweep.probes(); }

    private String describeFamily() {
        if (deer.isBaby()) {
            UUID mother = deer.motherId();
            UUID birth = deer.birthMotherId();
            long lost = motherLostSince == Long.MIN_VALUE ? 0
                    : AdapterMath.elapsedTicks(deer.level().getGameTime(), motherLostSince);
            return String.format(Locale.ROOT,
                    "family: calf age=%d growth=%.2f mother=%s motherLoaded=%s motherDead=%s motherLost=%dt "
                            + "birthMother=%s motherDist=%.1f mode=%s calls=%d orphanCalls=%d adoptions=%d reunions=%d"
                            + " paths=%d noPath=%d sidesteps=%d navDone=%s",
                    deer.getAge(), DeerLogic.growth(deer.getAge()), mother == null ? "-" : mother.toString().substring(0, 8),
                    deer.mother() != null, deer.motherDead(), lost, birth == null ? "-" : birth.toString().substring(0, 8),
                    motherDistance, calfMode, calls, orphanCalls, adoptions, reunions, calfPaths, calfNoPath, sidesteps,
                    deer.getNavigation().isDone());
        }
        return String.format(Locale.ROOT,
                "family: adult age=%d inLove=%s calves=%d nearestCalf=%s calfLag=%.1f lagCalf=%s fleeStep=%s hold=%s"
                        + " holdEnd=%s waited=%dt cooldowns=%d waits=%d slowed=%d returns=%d answers=%d alarms=%d",
                deer.getAge(), deer.isInLove(), calves, ownCalf == null ? "-" : String.format(Locale.ROOT, "%.1f", ownCalfDistance),
                calfLag, laggingCalf == null ? "-" : laggingOwn ? "own" : "herd", fleeStep, holdReason,
                holdEnd == null ? "-" : holdEnd, waitTicks, cooldowns, waits, slowed, returns, answers, alarms);
    }
}
