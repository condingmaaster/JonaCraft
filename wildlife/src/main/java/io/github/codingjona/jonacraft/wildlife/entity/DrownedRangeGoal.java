package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.WaterLogic;
import java.util.EnumSet;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.item.Items;

/**
 * Trident drowned keep their range. The vanilla trident goal ({@code DrownedTridentAttackGoal}, a
 * {@link RangedAttackGoal}) must never be interrupted: its {@code stop()} ends the throw charge. So this goal holds
 * no flags and never touches navigation; it only acts while the trident goal is running and standing (trident in
 * hand, target in its 10-block radius and in sight, path stopped). When the target comes inside 4 blocks it backs
 * off until 6.5: on land with the vanilla strafe input (the move control refuses to step off ledges), while swimming
 * with a small horizontal push away (vanilla's swim control ignores strafing), only into free water. Aiming,
 * charging, throwing, melee drowned, targeting and the day/night water logic stay vanilla.
 */
final class DrownedRangeGoal extends Goal {
    static final int PRIORITY = 2;

    private final Drowned drowned;
    private final double[] nudge = new double[2];
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
    private WrappedGoal tridentGoal;
    private boolean backing;
    private boolean strafed;
    private double distance = Double.NaN;
    private long backOffs, strafeTicks, swimTicks, blocked;

    DrownedRangeGoal(Drowned drowned) {
        this.drowned = drowned;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        return WildlifeRuntime.drownedTactics() && drowned.isAlive() && !drowned.isNoAi() && drowned.getTarget() != null;
    }

    @Override
    public boolean canContinueToUse() { return canUse(); }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void stop() {
        if (strafed) {
            drowned.setZza(0f);
            drowned.setXxa(0f);
        }
        strafed = false;
        backing = false;
    }

    /** Whether the vanilla trident goal is running and standing still to throw (found once in the goal selector). */
    private boolean standing(LivingEntity target) {
        if (tridentGoal == null) {
            for (WrappedGoal wrapped : drowned.goalSelector.getAvailableGoals()) {
                if (wrapped.getGoal() instanceof RangedAttackGoal) tridentGoal = wrapped;
            }
            if (tridentGoal == null) return false;
        }
        return tridentGoal.isRunning() && target.isAlive() && drowned.isHolding(Items.TRIDENT)
                && drowned.getNavigation().isDone() && distance <= WaterLogic.DROWNED_TRIDENT_RANGE
                && drowned.getSensing().hasLineOfSight(target);
    }

    @Override
    public void tick() {
        LivingEntity target = drowned.getTarget();
        if (target == null) {
            backing = false;
            return;
        }
        distance = drowned.distanceTo(target);
        boolean next = WaterLogic.drownedBackOff(backing, distance, standing(target));
        if (next && !backing) backOffs++;
        backing = next;
        if (!backing) return;
        if (drowned.isSwimming()) {
            // DrownedMoveControl swims only along a path and ignores strafing: push gently through free water.
            WaterLogic.drownedNudge(drowned.getX(), drowned.getZ(), target.getX(), target.getZ(), nudge);
            probe.set(drowned.getX() + nudge[0] / WaterLogic.DROWNED_SWIM_NUDGE,
                    drowned.getY() + drowned.getBbHeight() * 0.5, drowned.getZ() + nudge[1] / WaterLogic.DROWNED_SWIM_NUDGE);
            if (drowned.level().isLoaded(probe) && drowned.level().getFluidState(probe).is(FluidTags.WATER)
                    && !drowned.level().getBlockState(probe).blocksMotion()) {
                drowned.setDeltaMovement(drowned.getDeltaMovement().add(nudge[0], 0, nudge[1]));
                swimTicks++;
            } else {
                blocked++;
            }
        } else {
            drowned.lookAt(target, 30f, 30f);
            drowned.getMoveControl().strafe(WaterLogic.DROWNED_STRAFE_BACK, 0f);
            strafed = true;
            strafeTicks++;
        }
    }

    String summary() {
        return String.format(Locale.ROOT, "range: backing=%s distance=%s backOffs=%d strafeTicks=%d swimTicks=%d"
                        + " blocked=%d (back off < %.1f until %.1f) flags=none", backing,
                distance != distance ? "-" : String.format(Locale.ROOT, "%.1f", distance), backOffs, strafeTicks,
                swimTicks, blocked, WaterLogic.DROWNED_BACK_OFF, WaterLogic.DROWNED_BACK_OFF_UNTIL);
    }
}
