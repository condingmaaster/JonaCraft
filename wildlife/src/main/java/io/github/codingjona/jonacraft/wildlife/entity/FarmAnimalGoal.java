package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.FarmLogic;
import io.github.codingjona.jonacraft.wildlife.FarmLogic.Act;
import io.github.codingjona.jonacraft.wildlife.FarmLogic.Plan;
import io.github.codingjona.jonacraft.wildlife.FarmLogic.Species;
import io.github.codingjona.jonacraft.wildlife.HerdLogic;
import io.github.codingjona.jonacraft.wildlife.HomeRange;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import io.github.codingjona.jonacraft.wildlife.RhythmLogic;
import io.github.codingjona.jonacraft.wildlife.Spot;
import io.github.codingjona.jonacraft.wildlife.WaterSearch;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * The one goal added to a vanilla cow, mooshroom, sheep, pig or chicken. It sits at the priority of the vanilla
 * random stroll, so every other vanilla goal (float, panic, breed, tempt, follow parent, the sheep's eat-grass)
 * outranks it and interrupts it at once, and it never interrupts a stroll that is already running. While it runs
 * it holds MOVE and LOOK and thereby stands in for the aimless stroll and look-around: herd cohesion, a group
 * shift now and then, idle acts, and a step aside from a sprinting player. It yields entirely (vanilla takes over)
 * while the animal is in love, tempted, panicking, leashed, ridden, carrying a rider, in water or without AI.
 * Needs: a slow transient thirst sends the animal to water only along a short complete path (never against a
 * fence); at night it sleeps in place (no herd queries, a cheap wake check for noise and players).
 * Server thread only; all state is transient.
 */
public final class FarmAnimalGoal extends Goal {
    private static final int TEMPT_RANGE = 10;
    private static final int TEMPT_CHECK_TICKS = 10;
    private static final int WARY_CHECK_TICKS = 5;
    private static final double WARY_SCAN = 8.0;
    private static final int MOVE_TIMEOUT_TICKS = 100;
    private static final int PENDING_TICKS = 10;
    private static final double WAKE_PLAYER_RANGE = 6.0;
    /** Saved soft home point (x, y, z, stamp) and the dimension it belongs to; a plain compound like the wolf's. */
    static final AttachmentType<CompoundTag> HOME_STATE = AttachmentRegistry.createPersistent(
            ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID, "farm_home"), CompoundTag.CODEC);
    /** Legs of a walk home are this long; a few rejected paths in a row move the point instead. */
    private static final double HOME_LEG = 8.0;
    private static final int MAX_HOME_REJECTS = 3;

    private final Animal animal;
    private final Species species;
    private final SmoothMoveControl control;
    private final long seed;

    private boolean running;
    private Plan plan = Plan.IDLE;
    private Act act = Act.PAUSE;
    private long slot = Long.MIN_VALUE;
    private long moveUntil;
    private double[] pending;
    private Plan pendingPlan = Plan.IDLE;
    private long pendingUntil;
    private int failures;
    private long retryAfterSlot = Long.MIN_VALUE;
    private int mates;
    private double centroidDistance;
    private boolean leader = true;
    private boolean tempted;
    private long temptCheckedAt = -TEMPT_CHECK_TICKS;
    private UUID watched;
    private double watchedDistance;
    private long watchedAt;
    private long waryUntil;
    private String lastYield = "-";
    // Counters for inspect.
    private long pathRequests, pathsRejected, pathsRefused, drifts, shifts, stepAsides, stepAsideBlocked, idleActs;
    // Needs (transient): thirst, water search, night sleep.
    private float thirst;
    private long thirstAt = Long.MIN_VALUE;
    private final WaterProbe probe;
    private final WaterSearch.Sweep sweep = new WaterSearch.Sweep(FarmLogic.WATER_RADIUS);
    private Spot water;
    private int[] waterAt;
    private long drinkUntil = Long.MIN_VALUE;
    private boolean asleep;
    private long sleepSince;
    private long wakeHoldUntil = Long.MIN_VALUE;
    private long drinks, waterTrips, waterRejected, sleeps, wakes;
    // Soft home point: where the animal was first seen (saved). No pen detection: it only keeps the water search and
    // the daily drift around one place. A player leading the animal elsewhere (tempting, lead) moves it.
    private HomeRange home;
    private boolean homeLoaded;
    private boolean carried;
    private boolean returningHome;
    private int homeRejects;
    private final HomeRange.LegCounter homeCounter = new HomeRange.LegCounter();
    private long homeLegs, homeMoves;

    public FarmAnimalGoal(Animal animal, Species species, SmoothMoveControl control) {
        this.animal = animal;
        this.species = species;
        this.control = control;
        this.seed = AdapterMath.seed(animal.getUUID());
        this.probe = new WaterProbe(animal.level());
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** Forces the attachment type to register during mod initialisation. */
    static void registerState() {
        Objects.requireNonNull(HOME_STATE);
    }

    /** Species handled for exactly these vanilla types (mooshroom inherits the cow's goals and is a cow here). */
    public static Species speciesOf(EntityType<?> type) {
        if (type == EntityType.COW || type == EntityType.MOOSHROOM) return Species.COW;
        if (type == EntityType.SHEEP) return Species.SHEEP;
        if (type == EntityType.PIG) return Species.PIG;
        if (type == EntityType.CHICKEN) return Species.CHICKEN;
        return null;
    }

    /** Priority of the vanilla random stroll, or -1 when the animal has none (then nothing is attached). */
    public static int strollPriority(Animal animal) {
        for (WrappedGoal wrapped : animal.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof WaterAvoidingRandomStrollGoal) return wrapped.getPriority();
        }
        return -1;
    }

    public static FarmAnimalGoal find(Animal animal) {
        for (WrappedGoal wrapped : animal.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof FarmAnimalGoal goal) return goal;
        }
        return null;
    }

    static int attached(Animal animal) {
        int count = 0;
        for (WrappedGoal wrapped : animal.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof FarmAnimalGoal) count++;
        }
        return count;
    }

    /** Why vanilla must have the animal right now, or null when our calm behaviour may run. */
    private String yieldReason(long now) {
        if (!animal.isAlive()) return "dead";
        if (animal.isNoAi()) return "noAI";
        if (animal.isLeashed()) return "leashed";
        if (animal.isPassenger()) return "passenger";
        if (animal.isVehicle()) return "ridden";
        if (animal.isInLove()) return "inLove";
        if (animal.getLastHurtByMob() != null || animal.isOnFire() || animal.isFreezing()) return "panic";
        if (animal.isInWater()) return "inWater";
        if (WildlifeRuntime.paused(animal)) return "paused";
        if (tempted(now)) return "tempted";
        return null;
    }

    // Same rule as the vanilla TemptGoal (a non-spectator within 10 blocks holding a breeding item), cached.
    private boolean tempted(long now) {
        if (now - temptCheckedAt < TEMPT_CHECK_TICKS && now >= temptCheckedAt) return tempted;
        temptCheckedAt = now;
        Player player = animal.level().getNearestPlayer(animal, TEMPT_RANGE);
        tempted = player != null && !player.isSpectator() && holdsFood(player);
        return tempted;
    }

    private boolean holdsFood(Player player) {
        return animal.isFood(player.getMainHandItem()) || animal.isFood(player.getOffhandItem());
    }

    private boolean eligible(long now) {
        String reason = yieldReason(now);
        if (reason != null) {
            lastYield = reason;
            // Led, tempted, ridden or carried away: wherever it ends up is home afterwards (if that is far).
            if (reason.equals("tempted") || reason.equals("leashed") || reason.equals("passenger") || reason.equals("ridden")) {
                carried = true;
            }
        }
        return reason == null;
    }

    @Override
    public boolean canUse() {
        return !animal.level().isClientSide() && eligible(animal.level().getGameTime());
    }

    @Override
    public boolean canContinueToUse() {
        return eligible(animal.level().getGameTime());
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void start() {
        running = true;
        if (control != null) control.setOwnMove(true);
        plan = Plan.IDLE;
        pending = null;
        slot = Long.MIN_VALUE;
    }

    @Override
    public void stop() {
        running = false;
        if (asleep) {
            // Interrupted (panic after a hit, tempted, bred, leashed): awake for a while.
            asleep = false;
            wakes++;
            wakeHoldUntil = animal.level().getGameTime() + RhythmLogic.WAKE_HOLD_TICKS;
        }
        drinkUntil = Long.MIN_VALUE;
        if (control != null) control.setOwnMove(false);
        // Only our own walk is cancelled; the goal taking over sets its own path right after.
        if (plan != Plan.IDLE) animal.getNavigation().stop();
        plan = Plan.IDLE;
        pending = null;
    }

    @Override
    public void tick() {
        long now = animal.level().getGameTime();
        PathNavigation nav = animal.getNavigation();
        if (asleep) {
            sleep(now);
            return;
        }
        if (drinkUntil != Long.MIN_VALUE) {
            drink(now);
            return;
        }
        if (WildlifeRuntime.wariness() && (now + animal.getId()) % WARY_CHECK_TICKS == 0 && checkWary(now)) return;
        if (plan != Plan.IDLE) {
            if (nav.isDone() || now > moveUntil) {
                if (!nav.isDone()) nav.stop();
                boolean arrived = plan == Plan.DRINK && nav.isDone();
                plan = Plan.IDLE;
                if (arrived) startDrink(now);
            } else {
                return;
            }
        }
        if (pending != null) {
            if (now > pendingUntil) {
                pending = null;
            } else {
                tryMove(now, pending[0], pending[1], pendingPlan, false);
                if (plan != Plan.IDLE) return;
            }
        }
        long s = FarmLogic.slot(species, now, animal.getId());
        if (s != slot) {
            slot = s;
            newSlot(now);
            if (plan != Plan.IDLE) return;
        }
        applyAct(now);
    }

    // Once per slot: sleep at night, walk to reachable water when thirsty, keep up with the herd, let the leader
    // shift the herd, or pick an idle act.
    private void newSlot(long now) {
        pending = null;
        updateThirst(now, false);
        if (WildlifeRuntime.animalSleep() && now >= wakeHoldUntil && !animal.isBaby()
                && RhythmLogic.sleepDrive(RhythmLogic.Pattern.NIGHT_SLEEPING, animal.level().getDayTime())
                >= RhythmLogic.SLEEP_DRIVE) {
            asleep = true;
            sleepSince = now;
            sleeps++;
            animal.getNavigation().stop();
            act = FarmLogic.Act.PAUSE;
            return;
        }
        HomeRange h = WildlifeRuntime.animalWater() ? homePoint(now) : null;
        if (h != null && carried) {
            carried = false;
            if (h.distanceTo(animal.getX(), animal.getZ()) > HomeRange.FARM_RADIUS) moveHomeHere(now);
            h = home;
        }
        if (WildlifeRuntime.animalWater() && thirst >= FarmLogic.THIRSTY && slot >= retryAfterSlot && seekWater(now, h)) {
            return;
        }
        if (h != null && slot >= retryAfterSlot && walkHome(now, h)) return;
        List<Animal> herd = animal.level().getEntitiesOfClass(Animal.class,
                animal.getBoundingBox().inflate(species.herdRange(), 3.0, species.herdRange()),
                other -> other != animal && other.isAlive() && other.getType() == animal.getType());
        herd.sort((a, b) -> Double.compare(a.distanceToSqr(animal), b.distanceToSqr(animal)));
        mates = Math.min(herd.size(), HerdLogic.MAX_NEIGHBOURS);
        double[] xs = new double[mates], zs = new double[mates];
        int[] ids = new int[mates];
        for (int i = 0; i < mates; i++) {
            Animal mate = herd.get(i);
            xs[i] = mate.getX();
            zs[i] = mate.getZ();
            ids[i] = mate.getId();
        }
        double[] c = HerdLogic.centroid(xs, zs, mates);
        centroidDistance = c == null ? 0.0 : Math.hypot(c[0] - animal.getX(), c[1] - animal.getZ());
        leader = FarmLogic.leader(animal.getId(), ids, mates);
        boolean mayMove = slot >= retryAfterSlot;
        if (mayMove) {
            double[] drift = FarmLogic.driftTarget(animal.getX(), animal.getZ(), xs, zs, mates, species);
            if (drift != null) {
                tryMove(now, drift[0], drift[1], Plan.DRIFT, true);
                if (plan != Plan.IDLE || pending != null) return;
            } else if (leader && FarmLogic.shiftSlot(species, seed, slot, mates == 0)) {
                double[] shift = FarmLogic.shiftTarget(animal.getX(), animal.getZ(), seed, slot, species);
                tryMove(now, shift[0], shift[1], Plan.SHIFT, true);
                if (plan != Plan.IDLE || pending != null) return;
            }
        }
        act = FarmLogic.idleAct(species, seed, slot);
        idleActs++;
    }

    private String dimensionId() { return animal.level().dimension().location().toString(); }

    // The saved point when it is plausible (same dimension, not far away), else a new one where the animal stands.
    private HomeRange homePoint(long now) {
        if (!homeLoaded) {
            homeLoaded = true;
            CompoundTag saved = animal.getAttached(HOME_STATE);
            if (saved != null && saved.contains("Home", Tag.TAG_INT_ARRAY)
                    && HomeRange.sameDimension(saved.contains("Dim", Tag.TAG_STRING) ? saved.getString("Dim") : null,
                    dimensionId())) {
                home = HomeRange.decode(saved.getIntArray("Home"), animal.level().getMinBuildHeight(),
                        animal.level().getMaxBuildHeight());
            }
        }
        if (HomeRange.stale(home, animal.getX(), animal.getZ())) moveHomeHere(now);
        return home;
    }

    private void moveHomeHere(long now) {
        home = new HomeRange(animal.getBlockX(), animal.getBlockY(), animal.getBlockZ(), now);
        homeMoves++;
        returningHome = false;
        homeRejects = 0;
        homeCounter.reset();
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("Home", home.encode());
        tag.putString("Dim", dimensionId());
        animal.setAttached(HOME_STATE, tag);
    }

    // Beyond the radius: short legs back, one budgeted path per slot. A leg counts only when a path really started;
    // a few rejected paths or six legs without progress (a fence in the way) move the point here instead.
    private boolean walkHome(long now, HomeRange h) {
        double distance = h.distanceTo(animal.getX(), animal.getZ());
        returningHome = HomeRange.returning(returningHome, distance, HomeRange.FARM_RADIUS);
        if (!returningHome) {
            homeCounter.reset();
            homeRejects = 0;
            return false;
        }
        if (homeCounter.exhausted(distance) || homeRejects >= MAX_HOME_REJECTS) {
            moveHomeHere(now);
            return false;
        }
        double[] leg = h.legToward(animal.getX(), animal.getZ(), HOME_LEG);
        long rejectedBefore = pathsRejected;
        tryMove(now, leg[0], leg[1], Plan.SHIFT, true);
        if (plan == Plan.SHIFT) {
            homeCounter.started(distance);
            homeLegs++;
            homeRejects = 0;
            return true;
        }
        if (pathsRejected > rejectedBefore) homeRejects++;
        return pending != null;
    }

    private void updateThirst(long now, boolean drinking) {
        long elapsed = thirstAt == Long.MIN_VALUE ? 0L : AdapterMath.elapsedTicks(now, thirstAt);
        if (thirstAt == Long.MIN_VALUE) thirst = (seed >>> 40) / (float) (1L << 24) * 0.2f;
        else thirst = FarmLogic.thirst(thirst, elapsed, drinking);
        thirstAt = now;
    }

    // Remembered spot first, else a capped sweep step around the pen; then one short complete path or nothing.
    private boolean seekWater(long now, HomeRange h) {
        if (water == null) {
            if (sweep.waiting(now)) return false;
            BlockPos feet = animal.blockPosition();
            // Only water within the soft home's radius counts, so the search does not follow the herd's drift away.
            water = sweep.step(probe, feet.getX(), feet.getY(), feet.getZ(), seed, WaterSearch.DEFAULT_PROBES, now, h,
                    HomeRange.FARM_RADIUS, false);
            if (water == null) return false;
        }
        long rejectedBefore = pathsRejected;
        moveToCell(now, new BlockPos(water.x(), water.y(), water.z()), Plan.DRINK);
        if (plan == Plan.DRINK) {
            waterTrips++;
            return true;
        }
        if (pathsRejected > rejectedBefore) {
            // Behind a fence or too far round: never offered again by this sweep, and the next try backs off.
            waterRejected++;
            sweep.failed(water, now);
            water = null;
        }
        return false;
    }

    private void startDrink(long now) {
        if (water == null) return;
        if (!AdapterMath.withinReach(animal.getX() - (water.x() + 0.5), animal.getY() - water.y(),
                animal.getZ() - (water.z() + 0.5), 1.3, 1.5)) {
            // Stopped short (the spot taken by a herd mate): wait a growing number of slots before trying again.
            failures++;
            retryAfterSlot = slot + FarmLogic.retrySlots(failures);
            return;
        }
        waterAt = WaterSearch.waterBeside(probe, water.x(), water.y(), water.z());
        if (waterAt == null) {
            sweep.failed(water, now);
            water = null;
            return;
        }
        updateThirst(now, false);
        sweep.succeeded();
        drinks++;
        drinkUntil = now + FarmLogic.DRINK_TICKS;
    }

    private void drink(long now) {
        if (waterAt != null) animal.getLookControl().setLookAt(waterAt[0] + 0.5, waterAt[1] + 0.6, waterAt[2] + 0.5, 10f, 40f);
        if ((now + animal.getId()) % 10 != 0 && now < drinkUntil) return;
        updateThirst(now, true);
        if (thirst <= FarmLogic.QUENCHED || now >= drinkUntil) {
            drinkUntil = Long.MIN_VALUE;
            slot = Long.MIN_VALUE;
        }
    }

    // Asleep: stands still with the head low; every few ticks a noise, a player close by or the morning wakes it.
    private void sleep(long now) {
        animal.getLookControl().setLookAt(animal.getX() - Math.sin(Math.toRadians(animal.getYRot())),
                animal.getY() + 0.2, animal.getZ() + Math.cos(Math.toRadians(animal.getYRot())), 2f, 10f);
        if ((now + animal.getId()) % RhythmLogic.WAKE_CHECK_TICKS != 0) return;
        String why = null;
        if (RhythmLogic.sleepDrive(RhythmLogic.Pattern.NIGHT_SLEEPING, animal.level().getDayTime()) < RhythmLogic.SLEEP_DRIVE) {
            why = "morning";
        } else if (animal.level() instanceof ServerLevel server) {
            NoiseBuffer.Noise noise = WildlifeRuntime.noise(server).loudestAt(animal.getX(), animal.getY(), animal.getZ(),
                    now, sleepSince);
            if (noise != null && noise.loudnessAt(animal.getX(), animal.getY(), animal.getZ()) >= RhythmLogic.WAKE_LOUDNESS) {
                why = "noise";
            }
        }
        if (why == null) {
            Player player = animal.level().getNearestPlayer(animal, WAKE_PLAYER_RANGE);
            if (player != null && !player.isSpectator() && !player.isCreative() && !player.isShiftKeyDown()) why = "player";
        }
        if (why == null) return;
        asleep = false;
        slot = Long.MIN_VALUE;
        if (!"morning".equals(why)) {
            wakes++;
            wakeHoldUntil = now + RhythmLogic.WAKE_HOLD_TICKS;
        }
    }

    /**
     * Budgeted, short, complete path to a standing cell near (x, z); anything else is given up quietly and the
     * next attempt waits a growing number of slots (an animal in a pen does not keep asking for the impossible).
     */
    private void tryMove(long now, double x, double z, Plan kind, boolean first) {
        if (!WildlifeRuntime.budget().tryAcquire(now, animal.getId(), true)) {
            pathsRefused++;
            if (first) {
                pending = new double[] {x, z};
                pendingPlan = kind;
                pendingUntil = now + PENDING_TICKS;
            }
            return;
        }
        pending = null;
        pathRequests++;
        walkCell(now, standingCell(x, z), kind);
    }

    // The drinking spot is an exact cell; same budget, same complete-and-short rule.
    private void moveToCell(long now, BlockPos cell, Plan kind) {
        if (!WildlifeRuntime.budget().tryAcquire(now, animal.getId(), true)) {
            pathsRefused++;
            return;
        }
        pathRequests++;
        walkCell(now, cell, kind);
    }

    private void walkCell(long now, BlockPos cell, Plan kind) {
        Path path = cell == null || !animal.level().isLoaded(cell) ? null : animal.getNavigation().createPath(cell, 0);
        int maxNodes = kind == Plan.STEP_ASIDE ? FarmLogic.MAX_STEP_ASIDE_NODES
                : kind == Plan.DRINK ? FarmLogic.MAX_DRINK_NODES : FarmLogic.MAX_PATH_NODES;
        if (!FarmLogic.acceptPath(path != null, path != null && path.canReach(), path == null ? 0 : path.getNodeCount(),
                maxNodes) || !animal.getNavigation().moveTo(path, speed(kind))) {
            pathsRejected++;
            failures++;
            retryAfterSlot = slot + FarmLogic.retrySlots(failures);
            return;
        }
        failures = 0;
        plan = kind;
        moveUntil = now + (kind == Plan.DRINK ? 2 * MOVE_TIMEOUT_TICKS : MOVE_TIMEOUT_TICKS);
        if (kind == Plan.DRIFT) drifts++;
        else if (kind == Plan.SHIFT) shifts++;
    }

    private static double speed(Plan kind) {
        return kind == Plan.STEP_ASIDE ? Locomotion.Gait.TROT.speed() : Locomotion.Gait.WALK.speed();
    }

    // Feet cell at the animal's level, one up or one down; null without standing room (fence, wall, water).
    private BlockPos standingCell(double x, double z) {
        BlockPos base = BlockPos.containing(x, animal.getY(), z);
        for (int dy : new int[] {0, 1, -1}) {
            BlockPos pos = base.above(dy);
            if (standable(animal.level(), pos)) return pos;
        }
        return null;
    }

    private static boolean standable(Level level, BlockPos feet) {
        if (!level.isLoaded(feet)) return false;
        BlockPos below = feet.below();
        BlockState ground = level.getBlockState(below);
        if (!ground.isFaceSturdy(level, below, Direction.UP)) return false;
        BlockState body = level.getBlockState(feet), head = level.getBlockState(feet.above());
        return body.getCollisionShape(level, feet).isEmpty() && body.getFluidState().isEmpty()
                && head.getCollisionShape(level, feet.above()).isEmpty();
    }

    // Sampled every few ticks: a sprinting player closing in fast makes the animal step aside (never flee).
    private boolean checkWary(long now) {
        Player player = animal.level().getNearestPlayer(animal, WARY_SCAN);
        if (player == null || player.isSpectator()) {
            watched = null;
            return false;
        }
        double distance = animal.distanceTo(player);
        double approach = 0.0;
        if (player.getUUID().equals(watched) && now > watchedAt && now - watchedAt <= 2L * WARY_CHECK_TICKS) {
            approach = (watchedDistance - distance) / (now - watchedAt);
        }
        watched = player.getUUID();
        watchedDistance = distance;
        watchedAt = now;
        if (now < waryUntil || plan == Plan.STEP_ASIDE) return false;
        if (!FarmLogic.wary(distance, approach, player.isSprinting(), holdsFood(player), animal.isLeashed())) return false;
        double[][] candidates = FarmLogic.stepAsideCandidates(animal.getX(), animal.getZ(), player.getX(), player.getZ(),
                (seed & 1L) == 0L);
        int pick = FarmLogic.firstFree(candidates, (x, z) -> standingCell(x, z) != null, candidates.length);
        if (pick < 0) {
            waryUntil = now + FarmLogic.WARY_COOLDOWN_TICKS;
            stepAsideBlocked++;
            return false;
        }
        // A successful step replaces any drift path; a failed one leaves the current walk as it is.
        long before = pathsRejected;
        tryMove(now, candidates[pick][0], candidates[pick][1], Plan.STEP_ASIDE, false);
        // A refusal by the path budget costs no cooldown: the animal may react on the next check.
        if (plan == Plan.STEP_ASIDE || pathsRejected > before) waryUntil = now + FarmLogic.WARY_COOLDOWN_TICKS;
        if (plan == Plan.STEP_ASIDE) {
            stepAsides++;
            return true;
        }
        if (pathsRejected > before) {
            // No short complete way (a small pen): do nothing, and do not penalise the herd moves for it.
            failures = Math.max(0, failures - 1);
            retryAfterSlot = Long.MIN_VALUE;
            stepAsideBlocked++;
        }
        return false;
    }

    private void applyAct(long now) {
        double yaw = Math.toRadians(animal.getYRot());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        switch (act) {
            case GRAZE -> {
                // Head down on the grass in front (vanilla look control pitch); chickens peck in short bobs.
                boolean down = species != Species.CHICKEN || Math.floorMod(now + animal.getId(), 12L) < 6;
                double y = down ? animal.getY() : animal.getEyeY();
                animal.getLookControl().setLookAt(animal.getX() + fx * 1.2, y, animal.getZ() + fz * 1.2, 10f, 40f);
            }
            case LOOK_LEFT, LOOK_RIGHT, LOOK_BACK -> {
                double turn = Math.toRadians(act == Act.LOOK_LEFT ? -70 : act == Act.LOOK_RIGHT ? 70 : 150);
                double ry = yaw + turn;
                animal.getLookControl().setLookAt(animal.getX() - Math.sin(ry) * 6.0, animal.getEyeY(),
                        animal.getZ() + Math.cos(ry) * 6.0, 10f, 20f);
            }
            case LOOK_PLAYER -> {
                Player player = animal.level().getNearestPlayer(animal, 8.0);
                if (player != null && !player.isSpectator()) animal.getLookControl().setLookAt(player, 10f, 20f);
            }
            default -> { }
        }
    }

    /** Short state for the trace log. */
    String traceInfo() {
        String mode = running ? (asleep ? "SLEEP" : drinkUntil != Long.MIN_VALUE ? "DRINKING"
                : plan == Plan.IDLE ? "IDLE/" + act : plan.name()) : "VANILLA";
        return String.format(Locale.ROOT, "%s mates=%d centroidDist=%.2f", mode, mates, centroidDistance);
    }

    String[] describe() {
        long now = animal.level().getGameTime();
        String reason = yieldReason(now);
        String mode = running ? (plan == Plan.IDLE ? "IDLE act=" + act : plan.name())
                : reason != null ? "YIELD(" + reason + ") vanilla in charge"
                : "VANILLA (a vanilla goal of equal or higher priority is running)";
        return new String[] {
                String.format(Locale.ROOT, "farm %s: mode=%s baby=%s inLove=%s leashed=%s lastYield=%s",
                        species, mode, animal.isBaby(), animal.isInLove(), animal.isLeashed(), lastYield),
                String.format(Locale.ROOT, "herd: mates=%d distanceToCentroid=%.2f cohesion=%.1f leader=%s"
                                + " failures=%d retryAfterSlot=%s slot=%d", mates, centroidDistance, species.cohesion(),
                        leader, failures, retryAfterSlot == Long.MIN_VALUE ? "-" : Long.toString(retryAfterSlot), slot),
                String.format(Locale.ROOT, "goal: attachedGoals=%d idleActs=%d drifts=%d shifts=%d stepAsides=%d"
                                + " stepAsideBlocked=%d pathRequests=%d rejected=%d refused=%d budget(granted=%d refused=%d)",
                        attached(animal), idleActs, drifts, shifts, stepAsides, stepAsideBlocked, pathRequests,
                        pathsRejected, pathsRefused, WildlifeRuntime.budget().granted(), WildlifeRuntime.budget().refused()),
                String.format(Locale.ROOT, "needs: thirst=%.3f water=%s drinking=%s drinks=%d trips=%d rejected=%d"
                                + " sweep(probes=%d failures=%d backoff=%dt) | sleep: asleep=%s sleeps=%d wakes=%d",
                        thirst, water == null ? "-" : water.x() + "," + water.y() + "," + water.z(),
                        drinkUntil != Long.MIN_VALUE, drinks, waterTrips, waterRejected, sweep.probes(), sweep.failures(),
                        sweep.backoffLeft(now), asleep, sleeps, wakes)
                        + String.format(Locale.ROOT, " | home: %s dist=%.1f returning=%s legs=%d moves=%d reads peak=%d",
                        home == null ? "-" : home.x() + "," + home.y() + "," + home.z(),
                        home == null ? 0.0 : home.distanceTo(animal.getX(), animal.getZ()), returningHome, homeLegs,
                        homeMoves, sweep.peakReads()),
                control == null ? "movement: vanilla control (not replaced)" : control.describe()
        };
    }

    float thirst() { return thirst; }
    boolean asleep() { return asleep; }
    boolean drinking() { return drinkUntil != Long.MIN_VALUE; }
    long drinks() { return drinks; }

    /** Debug setter for the needs command (thirst only; farm animals keep no other need). */
    void setThirst(float value, long now) {
        thirst = io.github.codingjona.jonacraft.wildlife.Needs.unit(value);
        thirstAt = now;
        slot = Long.MIN_VALUE;
    }

    Animal animal() { return animal; }
}
