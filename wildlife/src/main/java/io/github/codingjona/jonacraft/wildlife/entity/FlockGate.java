package io.github.codingjona.jonacraft.wildlife.entity;

import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Wraps the vanilla follow-the-school-leader goal at its own priority. Joining and leaving schools (canUse, start,
 * stop) are passed through unchanged, so vanilla keeps forming schools, picking leaders and counting school size.
 * Only its tick, which paths each follower straight at the leader, is skipped while the school goal steers the fish;
 * the rest of the time (far tier, panic, fleeing, out of water) the vanilla goal runs exactly as before.
 */
final class FlockGate extends Goal {
    private final Goal vanilla;
    private final FishSchoolGoal school;

    FlockGate(Goal vanilla, FishSchoolGoal school) {
        this.vanilla = vanilla;
        this.school = school;
        setFlags(vanilla.getFlags());
    }

    Goal vanilla() { return vanilla; }

    @Override
    public boolean canUse() { return vanilla.canUse(); }

    @Override
    public boolean canContinueToUse() { return vanilla.canContinueToUse(); }

    @Override
    public boolean isInterruptable() { return vanilla.isInterruptable(); }

    @Override
    public void start() { vanilla.start(); }

    @Override
    public void stop() { vanilla.stop(); }

    @Override
    public boolean requiresUpdateEveryTick() { return vanilla.requiresUpdateEveryTick(); }

    @Override
    public void tick() {
        if (!school.steering()) vanilla.tick();
    }
}
