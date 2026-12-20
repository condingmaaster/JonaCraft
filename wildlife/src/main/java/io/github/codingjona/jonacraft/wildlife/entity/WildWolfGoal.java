package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.AnimalMind;
import io.github.codingjona.jonacraft.wildlife.HerdLogic;
import io.github.codingjona.jonacraft.wildlife.HomeRange;
import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import io.github.codingjona.jonacraft.wildlife.RhythmLogic;
import io.github.codingjona.jonacraft.wildlife.WaterSearch;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.Locomotion.IdleAct;
import io.github.codingjona.jonacraft.wildlife.PathBudget;
import io.github.codingjona.jonacraft.wildlife.Needs;
import io.github.codingjona.jonacraft.wildlife.Needs.Activity;
import io.github.codingjona.jonacraft.wildlife.PerceptionSnapshot;
import io.github.codingjona.jonacraft.wildlife.SpeciesProfile;
import io.github.codingjona.jonacraft.wildlife.Spot;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector.Decision;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector.Status;
import io.github.codingjona.jonacraft.wildlife.WildlifeAction;
import java.util.EnumSet;
import java.util.Objects;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * Drives a wild (untamed, adult, unleashed, not fighting) vanilla wolf with the pure wildlife decision logic.
 * Tamed wolves never activate this goal. Needs, up to three known water spots and the home range anchor are saved
 * with the wolf through a Fabric data attachment (refreshed every {@link #SAVE_INTERVAL_TICKS} and on unload); the
 * rest is transient. Runs only on the server thread as part of the wolf's own goal selector.
 */
public final class WildWolfGoal extends Goal {
    /** Below float/panic/sit/avoid/leap/melee (1-5); shares 6 with the owner-only follow goal; above stroll (8). */
    public static final int PRIORITY = 6;
    public static final String DEBUG_NAME_PREFIX = "[jc-wildlife] ";

    private static final SpeciesProfile SPECIES = SpeciesProfile.wolf();
    private static final double REACH_HORIZONTAL = 2.0;
    private static final double REACH_VERTICAL = 2.0;
    private static final int EAT_TICKS = 40;
    private static final int DRINK_TICKS = 60;
    private static final float QUENCHED = 0.02f;
    private static final int THREAT_MEMORY_TICKS = 100;
    private static final int FLEE_REPATH_TICKS = 20;
    private static final double PACK_RANGE = 16.0;
    private static final double PACK_COHESION = 8.0;
    private static final double PACK_SEPARATION = 1.5;

    private static final int SEARCH_DRINK_TICKS = 200;
    private static final double WAKE_PLAYER_RANGE = 8.0;
    private static final float DESPERATE_THIRST = 0.8f;
    static final long SAVE_INTERVAL_TICKS = 200;
    /** Saved state of a vanilla wolf (needs, water, home); a plain compound so a removed mod leaves no codec behind. */
    static final AttachmentType<CompoundTag> STATE = AttachmentRegistry.createPersistent(
            ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID, "wolf_needs"), CompoundTag.CODEC);

    private enum Phase { TRAVEL, CONSUME }

    private final Wolf wolf;
    private final AnimalMind mind;
    private final SmoothMoveControl control;
    private int refusals;
    // Idle life of a calm wild wolf: one scheduled act per idle slot (a glance, or closing up with the pack).
    private long idleSlot = Long.MIN_VALUE;
    private IdleAct idleAct = IdleAct.STAND;
    private boolean idleMode;
    private long idleUntil;
    private Vec3 idleLook;
    private int packSize;
    private double packDistance;
    private boolean scheduled;
    private long nextDecision;
    private Status pending = Status.RUNNING;
    private Activity activity = Activity.IDLE;
    private WildlifeAction action = WildlifeAction.IDLE;
    private Spot target;
    private Phase phase = Phase.TRAVEL;
    private boolean needsPath = true;
    private int waterLegs;
    private boolean onLeg;
    private long phaseUntil;
    private Vec3 threatPos;
    private long threatSeenTick;
    private long nextFleePathTick;
    private Spot knownWater;
    private boolean sittingByUs;
    private final WaterProbe probe;
    private final WaterSearch.Sweep sweep = new WaterSearch.Sweep();
    private int[] waterAt;
    private float sleepDrive;
    private long restSince;
    private long wakeHoldUntil = Long.MIN_VALUE;
    private String wakeReason = "-";
    private Locomotion.Tier lastTier;
    private HomeRange home;
    private boolean returningHome;
    private final HomeRange.LegCounter legs = new HomeRange.LegCounter();
    private float lastThreat;
    private long lastSave = Long.MIN_VALUE;
    private int drinks, waterPaths, waterUnreachable, wakes, homeLegs, anchors;

    public WildWolfGoal(Wolf wolf, SmoothMoveControl control) {
        this.wolf = wolf;
        this.control = control;
        this.probe = new WaterProbe(wolf.level());
        CompoundTag saved = wolf.getAttached(STATE);
        Needs initial = AdapterMath.initialNeeds(wolf.getUUID());
        if (saved != null && saved.contains("Thirst")) {
            initial = new Needs(saved.getFloat("Hunger"), saved.getFloat("Thirst"), saved.getFloat("Fatigue"), 0f);
        }
        this.mind = new AnimalMind(SPECIES, AdapterMath.personalityFor(wolf.getUUID()), initial);
        if (saved != null) {
            int minY = wolf.level().getMinBuildHeight(), maxY = wolf.level().getMaxBuildHeight();
            long now = wolf.level().getGameTime();
            // Anchor and water saved in another dimension are ignored (a new anchor is set where the wolf stands);
            // a save without the key counts as this dimension.
            boolean sameDimension = HomeRange.sameDimension(
                    saved.contains("Dim", Tag.TAG_STRING) ? saved.getString("Dim") : null, dimensionId());
            if (sameDimension && saved.contains("Water", Tag.TAG_INT_ARRAY)) {
                mind.restoreWater(WaterSearch.decode(saved.getIntArray("Water"), minY, maxY, now), now);
            }
            if (sameDimension && saved.contains("Home", Tag.TAG_INT_ARRAY)) {
                home = HomeRange.decode(saved.getIntArray("Home"), minY, maxY);
            }
        }
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** Forces the attachment type to register during mod initialisation. */
    static void registerState() {
        Objects.requireNonNull(STATE);
    }

    /** Writes needs, known water and home into the wolf's attachment (saved with the entity). Wild wolves only. */
    void save() {
        if (!wild() || wolf.level().isClientSide()) return;
        long now = wolf.level().getGameTime();
        Needs n = mind.needs();
        CompoundTag tag = new CompoundTag();
        tag.putFloat("Hunger", n.hunger());
        tag.putFloat("Thirst", n.thirst());
        tag.putFloat("Fatigue", n.fatigue());
        int[] water = WaterSearch.encode(mind.knownWater(now));
        if (water.length > 0) tag.putIntArray("Water", water);
        if (home != null) tag.putIntArray("Home", home.encode());
        if (home != null || water.length > 0) tag.putString("Dim", dimensionId());
        wolf.setAttached(STATE, tag);
        lastSave = now;
    }

    private String dimensionId() { return wolf.level().dimension().location().toString(); }

    /** Untamed, adult and not leashed: the only wolves this adapter may ever influence. */
    public boolean wild() {
        return wolf.isAlive() && !wolf.isTame() && !wolf.isBaby() && !wolf.isLeashed();
    }

    // A wolf with an attack target is left to vanilla combat.
    private boolean eligible() {
        return wild() && wolf.getTarget() == null && !wolf.level().isClientSide() && !WildlifeRuntime.paused(wolf);
    }

    @Override
    public boolean canUse() {
        // Tamed wolves keep the unmodified vanilla movement: smoothing is only ever on for wild ones.
        if (control != null) control.setSmooth(wild());
        if (!eligible()) return false;
        think();
        return action != WildlifeAction.IDLE || startIdle(wolf.level().getGameTime());
    }

    @Override
    public boolean canContinueToUse() {
        if (!eligible()) return false;
        if (action != WildlifeAction.IDLE) return true;
        return idleMode && wolf.level().getGameTime() < idleUntil && (idleLook != null || !wolf.getNavigation().isDone());
    }

    // Ticked every tick so the staggered path budget slot is always reachable.
    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void start() {
        if (control != null) control.setOwnMove(true);
        resetExecution();
    }

    @Override
    public void stop() {
        if (control != null) control.setOwnMove(false);
        wolf.getNavigation().stop();
        idleMode = false;
        resetExecution();
    }

    @Override
    public void tick() {
        think();
        if (action != WildlifeAction.IDLE) {
            idleMode = false;
            if (pending == Status.RUNNING) execute(wolf.level().getGameTime());
        } else if (idleMode && idleLook != null) {
            wolf.getLookControl().setLookAt(idleLook.x, idleLook.y, idleLook.z, 10f, 20f);
        }
    }

    /**
     * Once per idle slot: keep loose pack spacing (bounded neighbour box, at most four wild pack mates), or
     * glance around. Vanilla strolling is never interrupted, and standing/sniffing slots leave the wolf to it.
     */
    private boolean startIdle(long now) {
        long slot = Locomotion.idleSlot(now, wolf.getId());
        if (slot == idleSlot) return false;
        idleSlot = slot;
        idleMode = false;
        idleLook = null;
        idleAct = IdleAct.STAND;
        if (!wolf.getNavigation().isDone() || wolf.isInSittingPose()) return false;
        java.util.List<Wolf> pack = wolf.level().getEntitiesOfClass(Wolf.class,
                wolf.getBoundingBox().inflate(PACK_RANGE, 4.0, PACK_RANGE),
                other -> other != wolf && other.isAlive() && !other.isTame() && !other.isBaby());
        if (WildlifeRuntime.wolfHome()) {
            anchor(pack);
            double homeDistance = home.distanceTo(wolf.getX(), wolf.getZ());
            returningHome = HomeRange.returning(returningHome, homeDistance, HomeRange.WOLF_RADIUS);
            if (returningHome) {
                if (legs.exhausted(homeDistance)) {
                    // No way back: the anchor moves here instead of an endless walk against an obstacle. Only legs
                    // that really started count (a refused path or a failed moveTo is no attempt).
                    home = new HomeRange(wolf.getBlockX(), wolf.getBlockY(), wolf.getBlockZ(), now);
                    anchors++;
                    returningHome = false;
                    legs.reset();
                    return false;
                }
                // Out of the home range (chased off, wandered after prey): trot back in legs.
                if (!WildlifeRuntime.budget().tryAcquire(now, wolf.getId(), true)) {
                    idleSlot = Long.MIN_VALUE;
                    return false;
                }
                double[] leg = home.legToward(wolf.getX(), wolf.getZ(), HomeRange.RETURN_LEG);
                int bx = (int) Math.floor(leg[0]), bz = (int) Math.floor(leg[1]);
                int y = probe.loaded(bx, bz) ? probe.surface(bx, bz) : wolf.getBlockY();
                if (!wolf.level().isLoaded(new BlockPos(bx, y, bz))
                        || !wolf.getNavigation().moveTo(leg[0], y, leg[1], Locomotion.Gait.WALK.speed())) {
                    return false;
                }
                legs.started(homeDistance);
                homeLegs++;
                idleAct = IdleAct.SHIFT;
                idleUntil = now + 200;
                idleMode = true;
                return true;
            }
            legs.reset();
        }
        packSize = Math.min(pack.size(), HerdLogic.MAX_NEIGHBOURS);
        double[] xs = new double[packSize], zs = new double[packSize];
        for (int i = 0; i < packSize; i++) {
            xs[i] = pack.get(i).getX();
            zs[i] = pack.get(i).getZ();
        }
        double[] centre = HerdLogic.centroid(xs, zs, packSize);
        packDistance = centre == null ? 0.0 : Math.hypot(centre[0] - wolf.getX(), centre[1] - wolf.getZ());
        double[] group = Locomotion.groupVector(wolf.getX(), wolf.getZ(), xs, zs, packSize, PACK_COHESION, PACK_SEPARATION);
        double pull = Math.hypot(group[0], group[1]);
        if (pull > 0.05) {
            // canUse only runs on every other tick, so the id stagger could never line up for half of all
            // wolves: ask without the stagger (the per-tick cap still applies).
            if (!WildlifeRuntime.budget().tryAcquire(now, wolf.getId(), true)) {
                // No path allowance on this tick: try again on the next evaluation instead of losing the slot.
                idleSlot = Long.MIN_VALUE;
                return false;
            }
            double step = packDistance > PACK_COHESION ? Math.min(packDistance, 8.0) : 2.0;
            Vec3 spot = new Vec3(wolf.getX() + group[0] / pull * step, wolf.getY(), wolf.getZ() + group[1] / pull * step);
            if (!wolf.level().isLoaded(BlockPos.containing(spot))
                    || !wolf.getNavigation().moveTo(spot.x, spot.y, spot.z, Locomotion.Gait.WALK.speed())) {
                return false;
            }
            idleAct = IdleAct.SHIFT;
            idleUntil = now + 80;
            idleMode = true;
            return true;
        }
        idleAct = Locomotion.idleAct(AdapterMath.seed(wolf.getUUID()), slot);
        float yaw = wolf.getYRot() + switch (idleAct) {
            case LOOK_LEFT -> -70f;
            case LOOK_RIGHT -> 70f;
            case LOOK_BACK -> 150f;
            default -> Float.NaN;
        };
        if (yaw != yaw) return false;
        double rad = Math.toRadians(yaw);
        idleLook = new Vec3(wolf.getX() - Math.sin(rad) * 6.0, wolf.getEyeY(), wolf.getZ() + Math.cos(rad) * 6.0);
        idleUntil = now + 30;
        idleMode = true;
        return true;
    }

    // Home anchor: kept while plausible (the newest one of a pack mate within the range wins, so a pack keeps one
    // range when a stuck wolf moves its own), else taken from a pack mate within the range, else set here.
    private void anchor(java.util.List<Wolf> pack) {
        long now = wolf.level().getGameTime();
        if (!HomeRange.stale(home, wolf.getX(), wolf.getZ())) {
            for (int i = 0; i < pack.size() && i < RhythmLogic.MAX_WATCH_MEMBERS; i++) {
                WildWolfGoal theirs = JonaCraftWildlife.findWolfGoal(pack.get(i));
                HomeRange h = theirs == null ? null : theirs.home;
                if (h != null && h.newerThan(home) && h.distanceTo(wolf.getX(), wolf.getZ()) <= HomeRange.WOLF_RADIUS) {
                    home = h;
                }
            }
            return;
        }
        HomeRange adopted = null;
        for (int i = 0; adopted == null && i < pack.size() && i < RhythmLogic.MAX_WATCH_MEMBERS; i++) {
            WildWolfGoal theirs = JonaCraftWildlife.findWolfGoal(pack.get(i));
            HomeRange h = theirs == null ? null : theirs.home;
            if (h != null && h.distanceTo(wolf.getX(), wolf.getZ()) <= HomeRange.WOLF_RADIUS) adopted = h;
        }
        home = adopted != null ? adopted : new HomeRange(wolf.getBlockX(), wolf.getBlockY(), wolf.getBlockZ(), now);
        anchors++;
    }

    private void think() {
        long now = wolf.level().getGameTime();
        Locomotion.Tier tier = control == null ? null : control.tier();
        if (!scheduled) {
            nextDecision = AdapterMath.firstDecisionTick(now, wolf.getId(), interval());
            scheduled = true;
        } else if (tier != lastTier) {
            nextDecision = now;
        }
        lastTier = tier;
        if (action == WildlifeAction.REST && Math.floorMod(now + wolf.getId(), RhythmLogic.WAKE_CHECK_TICKS) == 0) {
            wakeCheck(now);
        }
        if (!AdapterMath.decisionDue(now, nextDecision, interval())) return;
        nextDecision = now + interval();
        boolean reported = pending != Status.RUNNING;
        Decision decision = mind.think(now, activity, perceive(now), pending);
        pending = Status.RUNNING;
        if (reported || decision.action() != action || !Objects.equals(decision.target(), target)) {
            // Drop the path of the action being left; vanilla paths (previous action IDLE) are not touched.
            if (action != WildlifeAction.IDLE) wolf.getNavigation().stop();
            action = decision.action();
            target = decision.target();
            resetExecution();
            restSince = now;
        }
        if (lastSave == Long.MIN_VALUE || lastSave > now || now - lastSave >= SAVE_INTERVAL_TICKS) save();
    }

    // Resting: a noise or a player close by gets the wolf up (and keeps it up for a while).
    private void wakeCheck(long now) {
        String why = null;
        // Hurt (also by fall, lava or a trap, which leave no attack target) or burning: up at once and awake for a while.
        if (wolf.hurtTime > 0) why = "hurt";
        else if (wolf.isOnFire() || wolf.isFreezing()) why = "fire";
        if (why == null && wolf.level() instanceof ServerLevel server) {
            NoiseBuffer.Noise noise = WildlifeRuntime.noise(server).loudestAt(wolf.getX(), wolf.getY(), wolf.getZ(), now,
                    restSince);
            if (noise != null && noise.loudnessAt(wolf.getX(), wolf.getY(), wolf.getZ()) >= RhythmLogic.WAKE_LOUDNESS) {
                why = "noise";
            }
        }
        if (why == null) {
            Player player = wolf.level().getNearestPlayer(wolf, WAKE_PLAYER_RANGE);
            if (player != null && !player.isSpectator() && !player.isCreative()) why = "player";
        }
        if (why == null) return;
        wakes++;
        wakeReason = why;
        wakeHoldUntil = now + RhythmLogic.WAKE_HOLD_TICKS;
        report(Status.COMPLETED, now);
    }

    private PerceptionSnapshot perceive(long now) {
        Player player = WolfPerception.threat(wolf);
        float threat = WolfPerception.threatLevel(wolf, player);
        lastThreat = threat;
        if (threat > 0f) {
            threatPos = player.position();
            threatSeenTick = now;
        }
        Needs needs = mind.needs();
        Spot food = null;
        if (needs.hunger() >= UtilitySelector.MIN_NEED) {
            ItemEntity item = WolfPerception.nearestFood(wolf, wolf.position(), WolfPerception.FOOD_RADIUS, 3.0);
            if (item != null) food = new Spot(item.getBlockX(), item.getBlockY(), item.getBlockZ());
        }
        if (WildlifeRuntime.wolfWater()) {
            knownWater = findWater(now, needs);
        } else if (needs.thirst() >= UtilitySelector.MIN_NEED) {
            if (!WolfPerception.knownWaterValid(wolf, knownWater)) {
                knownWater = WolfPerception.sampleWater(wolf, now / AdapterMath.DECISION_INTERVAL_TICKS);
            }
        } else {
            knownWater = null;
        }
        sleepDrive = WildlifeRuntime.wolfSleep() && now >= wakeHoldUntil
                ? RhythmLogic.sleepDrive(RhythmLogic.Pattern.DAY_RESTING, wolf.level().getDayTime()) : 0f;
        HomeRange h = WildlifeRuntime.wolfHome() ? home : null;
        boolean safeRest = threat <= 0f && wolf.onGround() && !wolf.isInWater() && !wolf.isOnFire() && !wolf.isFreezing()
                && now >= wakeHoldUntil
                && (h == null || h.distanceTo(wolf.getX(), wolf.getZ()) <= HomeRange.WOLF_RADIUS);
        return new PerceptionSnapshot(wolf.getBlockX(), wolf.getBlockY(), wolf.getBlockZ(), threat, food, knownWater,
                safeRest, false, sleepDrive, false);
    }

    // Same bounded sweep as the deer: memory first, then a capped number of probe columns per decision.
    private Spot findWater(long now, Needs needs) {
        if (needs.thirst() < UtilitySelector.MIN_NEED) return null;
        // Danger perceived: no search and no walk to water until it is gone.
        if (needs.fear() >= UtilitySelector.NEEDS_THREAT_FLOOR || lastThreat >= UtilitySelector.NEEDS_THREAT_FLOOR) return null;
        if (action == WildlifeAction.DRINK && target != null) return null;
        if (sweep.waiting(now) || mind.bestWater(now) != null) return null;
        HomeRange h = WildlifeRuntime.wolfHome() ? home : null;
        BlockPos feet = wolf.blockPosition();
        Spot found = sweep.step(probe, feet.getX(), feet.getY(), feet.getZ(), AdapterMath.seed(wolf.getUUID()),
                WaterSearch.DEFAULT_PROBES, now, h, HomeRange.WOLF_RADIUS + HomeRange.WATER_MARGIN,
                needs.thirst() >= DESPERATE_THIRST);
        if (found != null) mind.rememberWater(found, now);
        return found;
    }

    private void execute(long now) {
        switch (action) {
            case FORAGE -> travelThenConsume(now, true);
            case DRINK -> travelThenConsume(now, false);
            case REST -> rest();
            case FLEE -> flee(now);
            default -> { }
        }
    }

    private void travelThenConsume(long now, boolean food) {
        if (target == null) {
            report(Status.BLOCKED, now);
            return;
        }
        if (!food && WildlifeRuntime.wolfWater()) {
            travelThenDrink(now);
            return;
        }
        PathNavigation navigation = wolf.getNavigation();
        BlockPos pos = new BlockPos(target.x(), target.y(), target.z());
        double cx = target.x() + 0.5, cy = target.y(), cz = target.z() + 0.5;
        if (!wolf.level().isLoaded(pos)) {
            report(Status.BLOCKED, now);
            return;
        }
        if (phase == Phase.CONSUME) {
            navigation.stop();
            wolf.getLookControl().setLookAt(cx, cy, cz);
            if (!food && !WolfPerception.isWater(wolf.level(), pos)) {
                report(Status.BLOCKED, now);
            } else if (now >= phaseUntil || (!food && mind.needs().thirst() <= QUENCHED)) {
                report(Status.COMPLETED, now);
            }
            return;
        }
        if (!wolf.level().isLoaded(pos)) {
            report(Status.BLOCKED, now);
            return;
        }
        if (AdapterMath.withinReach(wolf.getX() - cx, wolf.getY() - cy, wolf.getZ() - cz,
                REACH_HORIZONTAL, REACH_VERTICAL)) {
            navigation.stop();
            if (food ? !eatOne(now) : !WolfPerception.isWater(wolf.level(), pos)) {
                report(Status.BLOCKED, now);
                return;
            }
            if (!food) mind.rememberWater(target, now);
            activity = food ? Activity.EATING : Activity.DRINKING;
            phase = Phase.CONSUME;
            phaseUntil = now + (food ? EAT_TICKS : DRINK_TICKS);
            return;
        }
        if (needsPath) {
            if (!WildlifeRuntime.budget().tryAcquire(now, wolf.getId(), false)) {
                // No path allowance this tick: wait; after too many refusals give the action up cleanly.
                if (PathBudget.starved(++refusals)) {
                    refusals = 0;
                    report(Status.BLOCKED, now);
                }
                return;
            }
            refusals = 0;
            needsPath = false;
            Path path = navigation.createPath(pos, 1);
            if (path == null || !navigation.moveTo(path, gaitSpeed())) {
                report(Status.BLOCKED, now);
                return;
            }
            activity = Activity.MOVING;
        } else if (navigation.isDone()) {
            // The path ended (or was lost) short of the target.
            report(Status.BLOCKED, now);
        }
    }

    // Water found by the sweep: the target is the stand cell beside it; only complete paths are walked.
    private void travelThenDrink(long now) {
        PathNavigation navigation = wolf.getNavigation();
        BlockPos pos = new BlockPos(target.x(), target.y(), target.z());
        if (phase == Phase.CONSUME) {
            navigation.stop();
            if (waterAt != null) wolf.getLookControl().setLookAt(waterAt[0] + 0.5, waterAt[1] + 0.8, waterAt[2] + 0.5);
            if (now >= phaseUntil || mind.needs().thirst() <= UtilitySelector.QUENCHED) report(Status.COMPLETED, now);
            return;
        }
        if (!wolf.level().isLoaded(pos)) {
            report(Status.BLOCKED, now);
            return;
        }
        if (AdapterMath.withinReach(wolf.getX() - (target.x() + 0.5), wolf.getY() - target.y(),
                wolf.getZ() - (target.z() + 0.5), 1.3, 1.5)) {
            navigation.stop();
            waterAt = WaterSearch.waterBeside(probe, target.x(), target.y(), target.z());
            if (waterAt == null) {
                mind.forgetWater(target);
                sweep.failed(target, now);
                report(Status.BLOCKED, now);
                return;
            }
            mind.rememberWater(target, now);
            sweep.succeeded();
            drinks++;
            activity = Activity.DRINKING;
            phase = Phase.CONSUME;
            phaseUntil = now + SEARCH_DRINK_TICKS;
            return;
        }
        if (needsPath) {
            if (!WildlifeRuntime.budget().tryAcquire(now, wolf.getId(), false)) {
                if (PathBudget.starved(++refusals)) {
                    refusals = 0;
                    report(Status.BLOCKED, now);
                }
                return;
            }
            refusals = 0;
            needsPath = false;
            waterPaths++;
            Path path = navigation.createPath(pos, 0);
            Node end = path == null ? null : path.getEndNode();
            WaterSearch.PathVerdict verdict = path == null ? WaterSearch.PathVerdict.UNREACHABLE
                    : WaterSearch.pathVerdict(true, path.canReach(),
                            Math.sqrt(wolf.distanceToSqr(target.x() + 0.5, target.y(), target.z() + 0.5)),
                            end == null ? Double.NaN : Math.sqrt(end.distanceToSqr(pos)),
                            wolf.getAttributeValue(Attributes.FOLLOW_RANGE), waterLegs);
            if (verdict == WaterSearch.PathVerdict.UNREACHABLE) {
                waterUnreachable++;
                sweep.failed(target, now);
                mind.forgetWater(target);
                report(Status.BLOCKED, now);
                return;
            }
            // A leg (water beyond the path range): walk it, then ask again from its end.
            onLeg = verdict == WaterSearch.PathVerdict.LEG;
            if (onLeg) waterLegs++;
            navigation.moveTo(path, gaitSpeed());
            activity = Activity.MOVING;
        } else if (navigation.isDone()) {
            if (onLeg) {
                onLeg = false;
                needsPath = true;
            } else {
                report(Status.BLOCKED, now);
            }
        }
    }

    // Consumes exactly one item from the nearest food stack at the target; false when none is left.
    private boolean eatOne(long now) {
        Vec3 center = new Vec3(target.x() + 0.5, target.y() + 0.5, target.z() + 0.5);
        ItemEntity item = WolfPerception.nearestFood(wolf, center, REACH_HORIZONTAL, REACH_VERTICAL);
        if (item == null) return false;
        ItemStack rest = item.getItem().copy();
        rest.shrink(1);
        if (rest.isEmpty()) item.discard();
        else item.setItem(rest);
        mind.rememberFood(target, now);
        wolf.playSound(SoundEvents.GENERIC_EAT, 1f, 1f);
        return true;
    }

    private void rest() {
        wolf.getNavigation().stop();
        activity = Activity.RESTING;
        // Pose flag only (TamableAnimal.setInSittingPose); the owner's sit order (orderedToSit) is never touched.
        if (!wolf.isInSittingPose()) {
            wolf.setInSittingPose(true);
            sittingByUs = true;
        }
    }

    private void flee(long now) {
        PathNavigation navigation = wolf.getNavigation();
        if ((needsPath || navigation.isDone()) && now >= nextFleePathTick
                && WildlifeRuntime.budget().tryAcquire(now, wolf.getId(), true)) {
            needsPath = false;
            if (threatPos != null && AdapterMath.elapsedTicks(now, threatSeenTick) <= THREAT_MEMORY_TICKS) {
                nextFleePathTick = now + FLEE_REPATH_TICKS;
                Vec3 away = DefaultRandomPos.getPosAway(wolf, 16, 7, threatPos);
                if (away == null || !navigation.moveTo(away.x, away.y, away.z, gaitSpeed())) {
                    activity = Activity.IDLE;
                    report(Status.BLOCKED, now);
                    return;
                }
            }
        }
        activity = navigation.isDone() ? Activity.IDLE : Activity.FLEEING;
    }

    // Decisions slow down with distance to the nearest player (simulation tier).
    private int interval() {
        int base = control == null ? AdapterMath.DECISION_INTERVAL_TICKS : control.tier().decisionInterval();
        return RhythmLogic.decisionInterval(base, action == WildlifeAction.REST && WildlifeRuntime.wolfSleep());
    }

    // Walk, trot or sprint from the action and how pressing it is; the move control ramps toward it.
    private double gaitSpeed() {
        Needs n = mind.needs();
        float urgency = switch (action) {
            case FLEE -> n.fear();
            case FORAGE -> n.hunger();
            case DRINK -> n.thirst();
            default -> 0f;
        };
        return Locomotion.groundGait(action, urgency).speed();
    }

    private void report(Status status, long now) {
        pending = status;
        activity = Activity.IDLE;
        nextDecision = now;
    }

    private void resetExecution() {
        phase = Phase.TRAVEL;
        needsPath = true;
        waterLegs = 0;
        onLeg = false;
        activity = Activity.IDLE;
        if (sittingByUs) {
            sittingByUs = false;
            // If the wolf was tamed meanwhile, its pose belongs to vanilla again.
            if (!wolf.isTame()) wolf.setInSittingPose(false);
        }
    }

    /** Shows or clears the debug name tag. Only names carrying our prefix are ever replaced or removed. */
    void syncDebugName(boolean enabled) {
        Component current = wolf.getCustomName();
        String text = current == null ? null : current.getString();
        boolean ours = text != null && text.startsWith(DEBUG_NAME_PREFIX);
        boolean show = enabled && wild();
        if (show && (text == null || ours)) {
            String wanted = DEBUG_NAME_PREFIX + action;
            if (!wanted.equals(text)) {
                wolf.setCustomName(Component.literal(wanted));
                wolf.setCustomNameVisible(true);
            }
        } else if (!show && ours) {
            wolf.setCustomName(null);
            wolf.setCustomNameVisible(false);
        }
    }

    /** One chat line per entry: decision, needs, memory/statistics. */
    String[] describe() {
        Decision d = mind.decision();
        Needs n = mind.needs();
        java.util.Locale root = java.util.Locale.ROOT;
        String spot = d.target() == null ? "-" : d.target().x() + "," + d.target().y() + "," + d.target().z();
        return new String[] {
                String.format(root, "action=%s reason=%s score=%.2f target=%s activity=%s vanillaCombat=%s",
                        d.action(), d.reason(), d.score(), spot, activity, wolf.getTarget() != null),
                String.format(root, "needs: hunger=%.2f thirst=%.2f fatigue=%.2f fear=%.2f",
                        n.hunger(), n.thirst(), n.fatigue(), n.fear()),
                String.format(root, "memory: recent=%d durable=%d | switches=%d failures=%d | courage=%.2f curiosity=%.2f",
                        mind.memory().recentCount(), mind.memory().durableCount(), mind.switches(), mind.failures(),
                        mind.personality().courage(), mind.personality().curiosity()),
                String.format(root, "idle: act=%s active=%s | pack: mates=%d distanceToCentroid=%.1f cohesionRadius=%.1f",
                        idleAct, idleMode, packSize, packDistance, PACK_COHESION),
                describeNeeds(),
                control == null ? "movement: vanilla control (not replaced)" : control.describe()
        };
    }

    private String describeNeeds() {
        long now = wolf.level().getGameTime();
        Spot best = mind.bestWater(now);
        return String.format(java.util.Locale.ROOT,
                "water: known=%d best=%s drinks=%d paths=%d unreachable=%d probes=%d failures=%d backoff=%dt"
                        + " | rest: drive=%.2f resting=%s wakes=%d lastWake=%s | home: %s dist=%.1f returning=%s legs=%d"
                        + " anchors=%d saved=%dt ago",
                mind.waterMemories(now), best == null ? "-" : best.x() + "," + best.y() + "," + best.z(), drinks,
                waterPaths, waterUnreachable, sweep.probes(), sweep.failures(), sweep.backoffLeft(now),
                sleepDrive, action == WildlifeAction.REST, wakes, wakeReason,
                home == null ? "-" : home.x() + "," + home.y() + "," + home.z(),
                home == null ? 0.0 : home.distanceTo(wolf.getX(), wolf.getZ()), returningHome, homeLegs, anchors,
                lastSave == Long.MIN_VALUE ? -1L : now - lastSave);
    }

    AnimalMind mind() { return mind; }
    WildlifeAction action() { return action; }
    HomeRange home() { return home; }
    boolean returningHome() { return returningHome; }
    int drinks() { return drinks; }
    int waterPaths() { return waterPaths; }
    int waterUnreachable() { return waterUnreachable; }
    int wakes() { return wakes; }
    long probes() { return sweep.probes(); }

    Wolf wolf() { return wolf; }
}
