package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic;
import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import io.github.codingjona.jonacraft.wildlife.PathBudget;
import io.github.codingjona.jonacraft.wildlife.TacticsLogic;
import java.util.EnumSet;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

/**
 * Base of the one goal added to a vanilla monster. It only ever moves the monster: targeting, attacks, damage,
 * equipment, burning and drops stay with the vanilla goals. Thinking is staggered by entity id and slowed by
 * the simulation tier; new paths go through the shared budget and a starved monster falls back to vanilla.
 *
 * <p>Hearing lives here because zombies and skeletons share it: {@link #listen} feeds audible noises into the
 * pure {@link MonsterLogic.Hearing} state and {@link #actHearing} walks where that state points. Sound never
 * sets an attack target; once the monster sees a valid target, vanilla targeting takes over.
 */
abstract class MonsterGoal extends Goal {
    static final String DEBUG_NAME_PREFIX = "[jc-wildlife] ";

    protected final Monster mob;
    protected final SmoothMoveControl control;
    private long nextThink = Long.MIN_VALUE;
    private int refusals;
    private long thoughts;
    private long pathsAsked;
    private long pathsStarved;
    private long pathsFailed;

    private static final int SEARCH_PAUSE_TICKS = 25;
    private static final int RETRY_TICKS = 10;
    private static final int EXHAUSTED_RETRY_TICKS = 40;
    protected final MonsterLogic.Hearing hearing = new MonsterLogic.Hearing();
    private NoiseBuffer.Noise following;
    private boolean hearWalking;
    private boolean hearAside;
    private long hearPathAt;
    private int hearVersion = -1;
    private long noisesHeard;
    private boolean hadTarget;
    private boolean wasPaused;
    private long beatOffered;
    private long beatPending;
    private long hesitateOffered;

    // The flags this goal takes while it runs. While it does not run it holds none (see canUse).
    private final EnumSet<Flag> ownFlags = EnumSet.noneOf(Flag.class);
    private int ownPriority = Integer.MIN_VALUE;

    MonsterGoal(Monster mob, SmoothMoveControl control) {
        this.mob = mob;
        this.control = control;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /**
     * Remembers the flags for running and leaves the goal flagless while it is idle. Vanilla's goal selector only asks
     * {@code canUse} of a goal whose flags are free or held by a goal of a worse priority; with MOVE/LOOK held while
     * idle, a goal at the priority of the random stroll (drowned, enderman, guardian) was not asked at all while the
     * stroll ran, so it neither thought nor heard (a drowned ignored a noise 2 blocks away for 16 s). Flagless while
     * idle, it is asked every evaluation and decides itself whether a running goal blocks it ({@link #blocked()}).
     */
    @Override
    public void setFlags(EnumSet<Flag> flags) {
        ownFlags.clear();
        ownFlags.addAll(flags);
        super.setFlags(EnumSet.noneOf(Flag.class));
    }

    /** Re-evaluates the mode; called at the tier's decision interval. */
    protected abstract void think(long now);
    /** Whether the goal currently wants to move the monster itself. */
    protected abstract boolean engaged();
    protected abstract void act(long now);
    protected abstract String mode();
    protected abstract String detail(long now);

    @Override
    public boolean canUse() {
        if (!mob.isAlive() || mob.isPassenger() || mob.isNoAi() || pausedByHook()) return false;
        if (wasPaused) {
            wasPaused = false;
            resumed(mob.level().getGameTime());
        }
        consider();
        if (!engaged() || blocked()) return false;
        // Take the flags only now: the selector then stops the goals holding them (as vanilla does for worse ones).
        super.setFlags(ownFlags);
        return true;
    }

    /**
     * The vanilla rule the selector would have applied: a running goal sharing a flag blocks this one when its
     * priority is better or equal, except a vanilla idle stroll at the same priority ({@link AdapterMath#goalBlocks}).
     * A mob ridden and steered by another mob has MOVE and LOOK disabled.
     */
    private boolean blocked() {
        if (ownFlags.isEmpty()) return false;
        if (mob.getControllingPassenger() instanceof net.minecraft.world.entity.Mob) return true;
        if (ownPriority == Integer.MIN_VALUE) {
            for (WrappedGoal wrapped : mob.goalSelector.getAvailableGoals()) {
                if (wrapped.getGoal() == this) ownPriority = wrapped.getPriority();
            }
        }
        for (WrappedGoal wrapped : mob.goalSelector.getAvailableGoals()) {
            if (!wrapped.isRunning() || wrapped.getGoal() == this) continue;
            boolean shares = false;
            for (Flag flag : wrapped.getFlags()) shares |= ownFlags.contains(flag);
            if (AdapterMath.goalBlocks(ownPriority, wrapped.getPriority(), shares,
                    wrapped.getGoal() instanceof net.minecraft.world.entity.ai.goal.RandomStrollGoal)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        return mob.isAlive() && !mob.isPassenger() && !pausedByHook() && engaged();
    }

    /**
     * A hook pause ({@link WildlifeRuntime#postStagger}: stumbling, stunned, knocked down) switches the goal off: it
     * neither starts nor continues, so nothing steers, looks or pounces until the pause ends, and a running goal
     * stops cleanly ({@link #stop()}: navigation stopped, flags released, hearing walk dropped).
     */
    private boolean pausedByHook() {
        boolean paused = !TacticsLogic.mayAct(holdsDuringPause(), mob.level().getGameTime(), WildlifeRuntime.pausedUntil(mob, null));
        if (paused) wasPaused = true;
        return paused;
    }

    /**
     * Called once when a hook pause (stumble, stun, knockdown) has ended and the goal may act again. A goal that kept
     * a timer or a half-finished move across the pause drops it here, so nothing fires the moment the mob gets up.
     */
    protected void resumed(long now) {}

    /**
     * End tick of the recover beat that follows a combat reaction of at least
     * {@link GuardLogic#RECOVER_MIN_PAUSE_TICKS} ticks, handed out once per reaction (0 when there is none). Meant to
     * be read inside {@link #think}: {@link #consider} forces a decision the moment a beat opens, because the FAR
     * tier thinks only every 40 ticks and the beat is 25 ticks long.
     */
    protected final long takeBeat() {
        long end = beatPending;
        beatPending = 0;
        return end;
    }

    /**
     * Whether this goal's combat tactics (and with them the recover beat) are switched on. With the switch off the goal
     * must behave exactly as before the beat existed, so nothing here forces a decision or reacts to a reaction.
     */
    protected boolean tacticsOn() { return false; }

    /** Whether pack mates of this goal's type hesitate when an ally goes down in a big combat reaction (melee mobs). */
    protected boolean hesitatesWithPack() { return false; }

    /** Makes the next {@link #consider} decide at once (a timed move of the subclass ran out between two decisions). */
    protected final void thinkNow(long now) { nextThink = now; }

    /** True for a goal that handles the pause itself and keeps its flags (the zombie). */
    protected boolean holdsDuringPause() { return false; }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        consider();
        if (engaged()) act(mob.level().getGameTime());
    }

    @Override
    public void start() {
        if (control != null) control.setOwnMove(true);
        // The vanilla bow goal strafes by writing a sideways input (xxa = +-0.5) that nothing resets when it is
        // interrupted; it only decays by 2 % per tick. Left in place it is added to our forward walk, which made
        // a retreating skeleton slide diagonally at more than twice its walking speed.
        mob.setXxa(0f);
    }

    @Override
    public void stop() {
        if (control != null) control.setOwnMove(false);
        mob.getNavigation().stop();
        refusals = 0;
        hearWalking = false;
        super.setFlags(EnumSet.noneOf(Flag.class));
    }

    /** Cheap per-call observation (every goal-selector evaluation, i.e. every one or two ticks). */
    protected void observe(long now) {}

    private void consider() {
        long now = mob.level().getGameTime();
        observe(now);
        long beat = tacticsOn() ? WildlifeRuntime.recoverWindowEnd(mob, now) : 0;
        if (beat != 0 && beat != beatOffered) {
            beatOffered = beat;
            beatPending = beat;
            nextThink = now;
        }
        if (hesitatesWithPack()) {
            long hesitate = WildlifeRuntime.hesitateUntil(mob, now);
            if (hesitate > now && hesitate != hesitateOffered) {
                hesitateOffered = hesitate;
                nextThink = now;
            }
        }
        int interval = decisionInterval();
        // A monster that is following a sound thinks at the fastest rate whatever its tier, and gaining or
        // losing a target is noticed at once so the vanilla attack goal is never held up by our own move.
        if (hearing.phase() != MonsterLogic.Hearing.Phase.IDLE) {
            interval = Math.min(interval, Locomotion.Tier.ACTIVE.decisionInterval());
            if (nextThink != Long.MIN_VALUE) nextThink = Math.min(nextThink, now + interval);
        }
        boolean hasTarget = mob.getTarget() != null;
        if (hasTarget != hadTarget) {
            hadTarget = hasTarget;
            if (nextThink != Long.MIN_VALUE) nextThink = now;
        }
        if (nextThink == Long.MIN_VALUE) nextThink = AdapterMath.firstDecisionTick(now, mob.getId(), interval);
        if (!AdapterMath.decisionDue(now, nextThink, interval)) return;
        nextThink = now + interval;
        thoughts++;
        String before = mode();
        think(now);
        beatPending = 0; // a beat nobody took (no target, mode not fit for it) is dropped, never carried over
        // Debug evidence: with "debug true" every combat mode change is logged with its tactic numbers.
        if (JonaCraftWildlife.tacticLogEnabled() && mob.getTarget() != null && !before.equals(mode())) {
            JonaCraftWildlife.logger().info(String.format(Locale.ROOT, "tactic %s %s t=%d %s -> %s dist=%.1f %s",
                    mob.getType().toShortString(), mob.getUUID().toString().substring(0, 8), now, before, mode(),
                    mob.distanceTo(mob.getTarget()), tacticSummary()));
        }
    }

    /**
     * Ticks between decisions: the smooth control's tier, or ACTIVE without one. Water monsters (no control of ours)
     * override this with their own tier by player distance.
     */
    protected int decisionInterval() {
        return control == null ? Locomotion.Tier.ACTIVE.decisionInterval() : control.tier().decisionInterval();
    }

    /** Short tactic numbers for the debug log; empty when the monster has no tactics. */
    protected String tacticSummary() { return ""; }

    /**
     * Budgeted walk to a point. Returns false when no path was started this tick; after too many refusals in a
     * row {@link #starved()} turns true and the subclass must let go.
     */
    protected boolean walkTo(Vec3 point, double speed, boolean urgent, long now) {
        return walk(point, speed, urgent, now) == Walk.STARTED;
    }

    /** Outcome of a budgeted walk request. */
    protected enum Walk {
        /** A path was found and the walk started. */
        STARTED,
        /** No budget slot this tick (or the target is not loaded): nothing was computed, asking again later is cheap. */
        REFUSED,
        /** The budget granted a slot and pathfinding found no path: asking again soon only burns budget. */
        NO_PATH
    }

    /**
     * Like {@link #walkTo} but tells a refused budget apart from a failed pathfind, so callers can give up (or wait)
     * after a granted attempt instead of re-pathfinding every few ticks.
     */
    protected Walk walk(Vec3 point, double speed, boolean urgent, long now) {
        pathsAsked++;
        if (!mob.level().isLoaded(net.minecraft.core.BlockPos.containing(point))) return Walk.REFUSED;
        if (!acquire(now, urgent)) return Walk.REFUSED;
        if (mob.getNavigation().moveTo(point.x, point.y, point.z, speed)) return Walk.STARTED;
        pathsFailed++;
        return Walk.NO_PATH;
    }

    private boolean acquire(long now, boolean urgent) {
        if (!WildlifeRuntime.budget().tryAcquire(now, mob.getId(), urgent)) {
            if (PathBudget.starved(++refusals)) pathsStarved++;
            return false;
        }
        refusals = 0;
        return true;
    }

    /**
     * Loudness (0..1) of a noise at this monster's head. Sound passes through blocks; every solid block on the
     * straight line costs a little range (one bounded ray sample, no collision shapes).
     */
    protected float loudness(NoiseBuffer.Noise noise) {
        return MonsterLogic.heardLoudness(noise.range(), distanceTo(noise), solidBetween(noise));
    }

    private double distanceTo(NoiseBuffer.Noise noise) {
        double dx = noise.x() - mob.getX(), dy = noise.y() + 1.0 - mob.getEyeY(), dz = noise.z() - mob.getZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private int solidBetween(NoiseBuffer.Noise noise) {
        Level level = mob.level();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return MonsterLogic.solidBlocksBetween(noise.x(), noise.y() + 1.0, noise.z(), mob.getX(), mob.getEyeY(),
                mob.getZ(), (x, y, z) -> level.isLoaded(pos.set(x, y, z)) && level.getBlockState(pos).blocksMotion());
    }

    /**
     * Think step of hearing: takes up the loudest noise that is newer than the last one this monster reacted
     * to (if it is audible here) and advances the investigate/search state. Returns the resulting phase.
     */
    protected MonsterLogic.Hearing.Phase listen(long now) {
        if (WildlifeRuntime.hearingEnabled() && mob.level() instanceof ServerLevel level) {
            NoiseBuffer.Noise noise = WildlifeRuntime.noise(level).loudestAt(mob.getX(), mob.getEyeY(), mob.getZ(),
                    now, hearing.lastNoiseTime(), NoiseBuffer.MONSTER_MASK);
            if (noise != null && takesUp(loudness(noise))
                    && hearing.hear(noise.x(), noise.y(), noise.z(), noise.time(), now)) {
                following = noise;
                noisesHeard++;
            }
        }
        MonsterLogic.Hearing.Phase phase = hearing.update(now,
                Math.sqrt(mob.distanceToSqr(hearing.x(), hearing.y(), hearing.z())));
        if (phase == MonsterLogic.Hearing.Phase.IDLE) following = null;
        return phase;
    }

    /** Whether a noise this loud (walls counted) is taken up; endermen are more aloof than zombies. */
    protected boolean takesUp(float loudness) { return MonsterLogic.audible(loudness); }

    /** Act step of hearing: turn, walk to the current approach point, or look around and check search points. */
    protected void actHearing(long now, double speed) {
        MonsterLogic.Hearing h = hearing;
        PathNavigation nav = mob.getNavigation();
        if (hearVersion != h.version()) {
            hearVersion = h.version();
            hearWalking = false;
            if (h.phase() == MonsterLogic.Hearing.Phase.SEARCH) {
                nav.stop();
                hearPathAt = now + SEARCH_PAUSE_TICKS;
            } else {
                hearPathAt = now;
            }
        }
        switch (h.phase()) {
            case TURN -> {
                nav.stop();
                mob.getLookControl().setLookAt(h.x(), h.y() + 1.5, h.z(), 30f, 30f);
            }
            case INVESTIGATE -> {
                if (hearWalking && nav.isDone()) {
                    hearWalking = false;
                    if (hearAside) h.arrivedAside();
                    hearPathAt = now + RETRY_TICKS;
                }
                if (hearWalking) return;
                mob.getLookControl().setLookAt(h.x(), h.y() + 1.5, h.z(), 30f, 30f);
                if (now < hearPathAt) return;
                double[] point = h.approach();
                if (!mob.level().isLoaded(BlockPos.containing(point[0], point[1], point[2]))
                        || !waypointAllowed(point[0], point[1], point[2])) {
                    approachFailed(h, now);
                    return;
                }
                pathsAsked++;
                if (!acquire(now, false)) return;
                Path path = nav.createPath(point[0], point[1], point[2], 1);
                if (path != null && !pathEndAllowed(path)) path = null;
                if (path != null && path.canReach() && nav.moveTo(path, speed)) {
                    hearWalking = true;
                    hearAside = !h.direct();
                    h.pathStarted();
                } else if (path != null && closer(path, h) && nav.moveTo(path, speed)) {
                    // No complete way: walk as near as the partial path gets (up to the wall), then try around.
                    hearWalking = true;
                    hearAside = true;
                } else {
                    approachFailed(h, now);
                }
            }
            case SEARCH -> {
                if (hearWalking && nav.isDone()) {
                    hearWalking = false;
                    h.nextSearchPoint();
                    hearPathAt = now + SEARCH_PAUSE_TICKS;
                }
                if (hearWalking) return;
                lookAround(now);
                if (now < hearPathAt) return;
                double[] point = h.searchPoint(AdapterMath.seed(mob.getUUID()));
                if (!mob.level().isLoaded(BlockPos.containing(point[0], point[1], point[2]))
                        || !waypointAllowed(point[0], point[1], point[2])) {
                    h.nextSearchPoint();
                    hearPathAt = now + RETRY_TICKS;
                    return;
                }
                pathsAsked++;
                if (!acquire(now, false)) return;
                Path path = nav.createPath(point[0], point[1], point[2], 1);
                if (path != null && pathEndAllowed(path) && nav.moveTo(path, speed * 0.8)) {
                    hearWalking = true;
                } else {
                    h.nextSearchPoint();
                    hearPathAt = now + RETRY_TICKS;
                }
            }
            default -> { }
        }
    }

    /** Whether a hearing approach or search point may be walked to; the drowned refuses dry points by day. */
    protected boolean waypointAllowed(double x, double y, double z) { return true; }

    // The end of a path is checked like a waypoint (a path to a wet point can still end on the shore).
    private boolean pathEndAllowed(Path path) {
        Node end = path.getEndNode();
        return end == null || waypointAllowed(end.x + 0.5, end.y, end.z + 0.5);
    }

    /** Slow individual sweep of the head while standing. */
    protected void lookAround(long now) {
        double yaw = Math.toRadians(MonsterLogic.lookAroundDegrees(AdapterMath.seed(mob.getUUID()), now));
        mob.getLookControl().setLookAt(mob.getX() - Math.sin(yaw) * 4.0, mob.getEyeY(),
                mob.getZ() + Math.cos(yaw) * 4.0, 20f, 20f);
    }

    String modeName() { return mode(); }

    private void approachFailed(MonsterLogic.Hearing h, long now) {
        h.pathFailed();
        if (h.exhausted()) {
            // Every candidate failed in a row: wait longer before the next round.
            h.pathStarted();
            hearPathAt = now + EXHAUSTED_RETRY_TICKS;
        } else {
            hearPathAt = now + RETRY_TICKS;
        }
    }

    // Whether the end of a partial path is clearly nearer to the heard place than the monster is now.
    private boolean closer(Path path, MonsterLogic.Hearing h) {
        Node end = path.getEndNode();
        if (end == null) return false;
        double dx = end.x + 0.5 - h.x(), dy = end.y - h.y(), dz = end.z + 0.5 - h.z();
        double endDistance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return endDistance + 1.5 < Math.sqrt(mob.distanceToSqr(h.x(), h.y(), h.z()));
    }

    /** One debug line: what the monster hears right now and what it is following. */
    private String describeHearing(long now) {
        StringBuilder line = new StringBuilder("hearing: enabled=").append(WildlifeRuntime.hearingEnabled());
        NoiseBuffer.Noise loudest = mob.level() instanceof ServerLevel level
                ? WildlifeRuntime.noise(level).loudestAt(mob.getX(), mob.getEyeY(), mob.getZ(), now,
                Long.MIN_VALUE, NoiseBuffer.MONSTER_MASK) : null;
        if (loudest == null) {
            line.append(" hears=nothing");
        } else {
            float loudness = loudness(loudest);
            line.append(String.format(Locale.ROOT, " hears=%s loudness=%.2f (%s, range %.1f, %d solid block(s) between,"
                            + " %.1f blocks away, age %dt)", loudest.source(), loudness,
                    MonsterLogic.audible(loudness) ? "audible" : "too quiet", loudest.range(), solidBetween(loudest),
                    distanceTo(loudest), now - loudest.time()));
        }
        MonsterLogic.Hearing h = hearing;
        line.append(" phase=").append(h.phase());
        if (h.phase() != MonsterLogic.Hearing.Phase.IDLE) {
            line.append(String.format(Locale.ROOT, " following=%s at %.1f,%.1f,%.1f (%.1f blocks away) interestLeft=%dt"
                            + " approach=%s walking=%s", !h.fromNoise() ? "last-seen target"
                            : following == null ? "noise" : following.source() + " noise", h.x(), h.y(), h.z(),
                    Math.sqrt(mob.distanceToSqr(h.x(), h.y(), h.z())),
                    Math.max(0, (h.phase() == MonsterLogic.Hearing.Phase.SEARCH ? h.phaseUntil() : h.interestUntil()) - now),
                    h.phase() == MonsterLogic.Hearing.Phase.SEARCH ? "search points" : h.direct() ? "direct"
                            : "alternative " + h.cursor(), hearWalking));
        }
        return line.append(" noisesHeard=").append(noisesHeard).toString();
    }

    /** Debug totals for the raid probe: path requests, granted-but-no-path, starved fallbacks. */
    long[] pathCounters() { return new long[] {pathsAsked, pathsFailed, pathsStarved}; }

    protected boolean starved() { return PathBudget.starved(refusals); }
    protected void forgive() { refusals = 0; }

    String[] describe() {
        long now = mob.level().getGameTime();
        return new String[] {
                String.format(java.util.Locale.ROOT, "mode=%s target=%s %s", mode(),
                        mob.getTarget() == null ? "-" : mob.getTarget().getType().toShortString(), detail(now)),
                describeHearing(now),
                control == null ? "movement: vanilla control (not replaced)" : control.describe(),
                String.format(java.util.Locale.ROOT, "goal: attachedGoals=%d thoughts=%d pathRequests=%d noPath=%d"
                                + " starved=%d budget(granted=%d refused=%d perTick=%d)", attached(mob), thoughts, pathsAsked,
                        pathsFailed, pathsStarved, WildlifeRuntime.budget().granted(), WildlifeRuntime.budget().refused(),
                        WildlifeRuntime.budget().perTick()) + " running=" + runningGoals(mob)
        };
    }

    /** Running goals as {@code Name@priority}, for inspect: shows which vanilla goal holds the move flag. */
    static String runningGoals(net.minecraft.world.entity.Mob mob) {
        StringBuilder names = new StringBuilder();
        for (WrappedGoal wrapped : mob.goalSelector.getAvailableGoals()) {
            if (!wrapped.isRunning()) continue;
            if (names.length() > 0) names.append(',');
            names.append(wrapped.getGoal().getClass().getSimpleName()).append('@').append(wrapped.getPriority());
        }
        return names.length() == 0 ? "-" : names.toString();
    }

    /** Number of our goals on a monster; must be exactly one for an affected monster. */
    static int attached(Monster mob) {
        int count = 0;
        for (WrappedGoal wrapped : mob.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof MonsterGoal) count++;
        }
        return count;
    }

    static MonsterGoal find(Monster mob) {
        for (WrappedGoal wrapped : mob.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof MonsterGoal goal) return goal;
        }
        return null;
    }

    /** Shows or clears the debug name tag. Only names carrying our prefix are ever replaced or removed. */
    void syncDebugName(boolean enabled) {
        Component current = mob.getCustomName();
        String text = current == null ? null : current.getString();
        boolean ours = text != null && text.startsWith(DEBUG_NAME_PREFIX);
        if (enabled && (text == null || ours)) {
            String wanted = DEBUG_NAME_PREFIX + mode();
            if (!wanted.equals(text)) {
                mob.setCustomName(Component.literal(wanted));
                mob.setCustomNameVisible(true);
            }
        } else if (!enabled && ours) {
            mob.setCustomName(null);
            mob.setCustomNameVisible(false);
        }
    }
}
