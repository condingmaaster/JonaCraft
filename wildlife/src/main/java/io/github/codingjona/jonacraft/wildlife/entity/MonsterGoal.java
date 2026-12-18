package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.PathBudget;
import java.util.EnumSet;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

/**
 * Base of the one goal added to a vanilla monster. It only ever moves the monster: targeting, attacks, damage,
 * equipment, burning and drops stay with the vanilla goals. Thinking is staggered by entity id and slowed by
 * the simulation tier; new paths go through the shared budget and a starved monster falls back to vanilla.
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

    MonsterGoal(Monster mob, SmoothMoveControl control) {
        this.mob = mob;
        this.control = control;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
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
        if (!mob.isAlive() || mob.isPassenger() || mob.isNoAi()) return false;
        consider();
        return engaged();
    }

    @Override
    public boolean canContinueToUse() {
        return mob.isAlive() && !mob.isPassenger() && engaged();
    }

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
    }

    @Override
    public void stop() {
        if (control != null) control.setOwnMove(false);
        mob.getNavigation().stop();
        refusals = 0;
    }

    private void consider() {
        long now = mob.level().getGameTime();
        int interval = control == null ? Locomotion.Tier.ACTIVE.decisionInterval() : control.tier().decisionInterval();
        if (nextThink == Long.MIN_VALUE) nextThink = AdapterMath.firstDecisionTick(now, mob.getId(), interval);
        if (!AdapterMath.decisionDue(now, nextThink, interval)) return;
        nextThink = now + interval;
        thoughts++;
        think(now);
    }

    /**
     * Budgeted walk to a point. Returns false when no path was started this tick; after too many refusals in a
     * row {@link #starved()} turns true and the subclass must let go.
     */
    protected boolean walkTo(Vec3 point, double speed, boolean urgent, long now) {
        pathsAsked++;
        if (!mob.level().isLoaded(net.minecraft.core.BlockPos.containing(point))) return false;
        if (!WildlifeRuntime.budget().tryAcquire(now, mob.getId(), urgent)) {
            if (PathBudget.starved(++refusals)) pathsStarved++;
            return false;
        }
        refusals = 0;
        return mob.getNavigation().moveTo(point.x, point.y, point.z, speed);
    }

    protected boolean starved() { return PathBudget.starved(refusals); }
    protected void forgive() { refusals = 0; }

    String[] describe() {
        long now = mob.level().getGameTime();
        return new String[] {
                String.format(java.util.Locale.ROOT, "mode=%s target=%s %s", mode(),
                        mob.getTarget() == null ? "-" : mob.getTarget().getType().toShortString(), detail(now)),
                control == null ? "movement: vanilla control (not replaced)" : control.describe(),
                String.format(java.util.Locale.ROOT, "goal: attachedGoals=%d thoughts=%d pathRequests=%d starved=%d"
                                + " budget(granted=%d refused=%d perTick=%d)", attached(mob), thoughts, pathsAsked,
                        pathsStarved, WildlifeRuntime.budget().granted(), WildlifeRuntime.budget().refused(),
                        WildlifeRuntime.budget().perTick())
        };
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
