package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.MonsterLogic;
import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import io.github.codingjona.jonacraft.wildlife.VillagerLogic;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.Level;

/**
 * The additive villager layer. Villagers are driven by the vanilla {@code Brain}; this goal never replaces, removes or
 * reorders anything in it. It holds no goal flags (so it can never block or interrupt anything), and it only writes
 * two memories the brain already handles: {@code LOOK_TARGET} for a short glance towards a noise, and
 * {@code HEARD_BELL_TIME}, the memory a rung bell writes, so the brain's own bell reaction sends the villager to a
 * hiding place for vanilla's 300 ticks when a fight with a hostile mob breaks out close by. While the villager
 * sleeps, trades, panics, hides, celebrates, rides or a raid is on, it does nothing at all. Optionally the smooth
 * move control rounds the villager's own walking while it is calm (switched off in every busy state).
 * Server thread only; all state is transient.
 */
public final class VillagerGoal extends Goal {
    private static final int BUSY_CHECK_TICKS = 5;

    private final Villager villager;
    private final SmoothMoveControl control;
    private String busy = "-";
    private String activity = "-";
    private long lastNoiseTime = Long.MIN_VALUE;
    private long lastHide = Long.MIN_VALUE;
    private long heard, looks, hides, skippedBusy;
    private String last = "-";

    public VillagerGoal(Villager villager, SmoothMoveControl control) {
        this.villager = villager;
        this.control = control;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        return !villager.level().isClientSide() && villager.isAlive();
    }

    @Override
    public boolean canContinueToUse() { return villager.isAlive(); }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void stop() {
        if (control != null) control.setSmooth(false);
    }

    @Override
    public void tick() {
        long now = villager.level().getGameTime();
        boolean listen = WildlifeRuntime.villagerHearing() && VillagerLogic.listenTick(now, villager.getId());
        if (listen || Math.floorMod(now + villager.getId(), (long) BUSY_CHECK_TICKS) == 0) updateBusy();
        if (control != null) control.setSmooth(VillagerLogic.smoothGait(WildlifeRuntime.villagerGait(), busy));
        if (listen) listen(now);
    }

    private void updateBusy() {
        Optional<Activity> active = villager.getBrain().getActiveNonCoreActivity();
        activity = active.isPresent() ? active.get().getName() : null;
        boolean raid = villager.level() instanceof ServerLevel server && server.getRaidAt(villager.blockPosition()) != null;
        busy = VillagerLogic.busy(villager.isSleeping(), villager.isTrading(), villager.isPassenger(), villager.isNoAi(),
                raid, activity);
    }

    private void listen(long now) {
        if (!(villager.level() instanceof ServerLevel level)) return;
        NoiseBuffer.Noise noise = WildlifeRuntime.noise(level).loudestAt(villager.getX(), villager.getEyeY(),
                villager.getZ(), now, lastNoiseTime, NoiseBuffer.ALL);
        if (noise == null) return;
        float loudness = loudness(noise);
        VillagerLogic.Reaction reaction = VillagerLogic.react(noise.source(), loudness, WildlifeRuntime.villagerHide(),
                now, lastHide);
        if (reaction == VillagerLogic.Reaction.NONE) return;
        // Taken up (or deliberately ignored while busy): the same noise is never reacted to twice.
        lastNoiseTime = noise.time();
        heard++;
        if (busy != null) {
            skippedBusy++;
            last = String.format(Locale.ROOT, "ignored %s %.2f (%s) t=%d", noise.source(), loudness, busy, now);
            return;
        }
        Brain<Villager> brain = villager.getBrain();
        BlockPos at = BlockPos.containing(noise.x(), noise.y(), noise.z());
        brain.setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(at), VillagerLogic.LOOK_TICKS);
        looks++;
        if (reaction == VillagerLogic.Reaction.HIDE) {
            // Exactly what a rung bell writes; the brain's ReactToBell behaviour switches to HIDE (not during raids).
            brain.setMemory(MemoryModuleType.HEARD_BELL_TIME, now);
            lastHide = now;
            hides++;
        }
        last = String.format(Locale.ROOT, "%s %s loudness=%.2f at %d,%d,%d t=%d", reaction, noise.source(), loudness,
                at.getX(), at.getY(), at.getZ(), now);
        if (JonaCraftWildlife.debugEnabled()) {
            JonaCraftWildlife.logger().info("villager {} {}", villager.getUUID().toString().substring(0, 8), last);
        }
    }

    // Same rule as monsters: distance fade, every solid block on the straight line costs one block of range.
    private float loudness(NoiseBuffer.Noise noise) {
        double dx = noise.x() - villager.getX(), dy = noise.y() + 1.0 - villager.getEyeY(), dz = noise.z() - villager.getZ();
        Level level = villager.level();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int solid = MonsterLogic.solidBlocksBetween(noise.x(), noise.y() + 1.0, noise.z(), villager.getX(),
                villager.getEyeY(), villager.getZ(),
                (x, y, z) -> level.isLoaded(pos.set(x, y, z)) && level.getBlockState(pos).blocksMotion());
        return MonsterLogic.heardLoudness(noise.range(), Math.sqrt(dx * dx + dy * dy + dz * dz), solid);
    }

    static VillagerGoal find(Villager villager) {
        for (WrappedGoal wrapped : villager.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof VillagerGoal goal) return goal;
        }
        return null;
    }

    static int attached(Villager villager) {
        int count = 0;
        for (WrappedGoal wrapped : villager.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof VillagerGoal) count++;
        }
        return count;
    }

    String[] describe() {
        updateBusy();
        Brain<Villager> brain = villager.getBrain();
        return new String[] {
                String.format(Locale.ROOT, "villager: activity=%s busy=%s sleeping=%s trading=%s baby=%s brain untouched"
                                + " (lookTarget=%s heardBell=%s)", activity, busy == null ? "no" : busy, villager.isSleeping(),
                        villager.isTrading(), villager.isBaby(), brain.hasMemoryValue(MemoryModuleType.LOOK_TARGET),
                        brain.getMemory(MemoryModuleType.HEARD_BELL_TIME).map(t -> Long.toString(t)).orElse("-")),
                String.format(Locale.ROOT, "hearing: enabled=%s hide=%s heard=%d looks=%d hides=%d ignoredBusy=%d last=%s",
                        WildlifeRuntime.villagerHearing(), WildlifeRuntime.villagerHide(), heard, looks, hides, skippedBusy,
                        last),
                control == null ? "movement: vanilla control (not replaced; villagers.gait=" + WildlifeRuntime.villagerGait() + ")"
                        : control.describe(),
                "goal: attachedGoals=" + attached(villager) + " flags=none"
        };
    }
}
