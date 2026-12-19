package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.FarmLogic;
import io.github.codingjona.jonacraft.wildlife.FarmLogic.Act;
import io.github.codingjona.jonacraft.wildlife.FarmLogic.Plan;
import io.github.codingjona.jonacraft.wildlife.FarmLogic.Species;
import io.github.codingjona.jonacraft.wildlife.HerdLogic;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
 * Server thread only; all state is transient.
 */
public final class FarmAnimalGoal extends Goal {
    private static final int TEMPT_RANGE = 10;
    private static final int TEMPT_CHECK_TICKS = 10;
    private static final int WARY_CHECK_TICKS = 5;
    private static final double WARY_SCAN = 8.0;
    private static final int MOVE_TIMEOUT_TICKS = 100;
    private static final int PENDING_TICKS = 10;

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

    public FarmAnimalGoal(Animal animal, Species species, SmoothMoveControl control) {
        this.animal = animal;
        this.species = species;
        this.control = control;
        this.seed = AdapterMath.seed(animal.getUUID());
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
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
        if (reason != null) lastYield = reason;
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
        if (WildlifeRuntime.wariness() && (now + animal.getId()) % WARY_CHECK_TICKS == 0 && checkWary(now)) return;
        if (plan != Plan.IDLE) {
            if (nav.isDone() || now > moveUntil) {
                if (!nav.isDone()) nav.stop();
                plan = Plan.IDLE;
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

    // Once per slot: keep up with the herd, let the leader shift the herd, or pick an idle act.
    private void newSlot(long now) {
        pending = null;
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
        BlockPos cell = standingCell(x, z);
        Path path = cell == null ? null : animal.getNavigation().createPath(cell, 0);
        int maxNodes = kind == Plan.STEP_ASIDE ? FarmLogic.MAX_STEP_ASIDE_NODES : FarmLogic.MAX_PATH_NODES;
        if (!FarmLogic.acceptPath(path != null, path != null && path.canReach(), path == null ? 0 : path.getNodeCount(),
                maxNodes) || !animal.getNavigation().moveTo(path, speed(kind))) {
            pathsRejected++;
            failures++;
            retryAfterSlot = slot + FarmLogic.retrySlots(failures);
            return;
        }
        failures = 0;
        plan = kind;
        moveUntil = now + MOVE_TIMEOUT_TICKS;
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
        String mode = running ? (plan == Plan.IDLE ? "IDLE/" + act : plan.name()) : "VANILLA";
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
                control == null ? "movement: vanilla control (not replaced)" : control.describe()
        };
    }

    Animal animal() { return animal; }
}
