package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic;
import io.github.codingjona.jonacraft.wildlife.WaterLogic;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.level.Level;

/**
 * Careful guardian layer (exactly {@code minecraft:guardian}; the elder guardian stays completely vanilla) at the
 * priority of its vanilla random stroll (7). The laser attack goal (4) and the move-towards-restriction goal (5)
 * outrank it, and it does nothing while the guardian has a target, so the laser, its charge-up and the thorns
 * spikes are never touched. A calm guardian in water that hears a noise in water (at least 0.25 loud, walls counted,
 * inside its home restriction if it has one) turns towards it, drifts slowly closer (0.7) on budgeted paths, stops
 * 8 blocks short and lingers 3 s looking at the place. Sound never sets a target; spotting a player stays vanilla.
 */
final class GuardianGoal extends MonsterGoal {
    static final int PRIORITY = 7;
    static final int TIER_REFRESH_TICKS = 20;

    private final Guardian guardian;
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
    private Locomotion.Tier tier = Locomotion.Tier.FAR;
    private long nextTierCheck;
    private WaterLogic.GuardianStep step = WaterLogic.GuardianStep.IDLE;
    private long lingerUntil = Long.MIN_VALUE;
    private double lingerX, lingerY, lingerZ;
    private long stops, refused;
    private String reason = "-";

    GuardianGoal(Guardian guardian) {
        super(guardian, null);
        this.guardian = guardian;
    }

    @Override
    protected int decisionInterval() {
        long now = mob.level().getGameTime();
        if (now >= nextTierCheck || nextTierCheck - now > TIER_REFRESH_TICKS) {
            tier = FishSchoolGoal.waterTier(mob, tier);
            nextTierCheck = now + TIER_REFRESH_TICKS + Math.floorMod(mob.getId(), 5);
        }
        return tier.decisionInterval();
    }

    @Override protected boolean engaged() {
        return step == WaterLogic.GuardianStep.TURN || step == WaterLogic.GuardianStep.DRIFT
                || step == WaterLogic.GuardianStep.LINGER;
    }

    @Override protected String mode() { return engaged() ? step.name() : "VANILLA"; }

    @Override
    protected boolean takesUp(float loudness) { return WaterLogic.guardianInterested(loudness); }

    @Override
    protected void think(long now) {
        if (!WildlifeRuntime.guardiansEnabled() || guardian.getTarget() != null) {
            hearing.stop();
            lingerUntil = Long.MIN_VALUE;
            step = WaterLogic.GuardianStep.IDLE;
            reason = guardian.getTarget() != null ? "target: vanilla laser" : "switch off";
            return;
        }
        MonsterLogic.Hearing.Phase phase = listen(now);
        if (phase != MonsterLogic.Hearing.Phase.IDLE && starved()) {
            hearing.stop();
            phase = MonsterLogic.Hearing.Phase.IDLE;
            reason = "path budget starved";
        }
        if (phase != MonsterLogic.Hearing.Phase.IDLE) {
            BlockPos at = BlockPos.containing(hearing.x(), hearing.y(), hearing.z());
            boolean inside = !guardian.hasRestriction() || guardian.isWithinRestriction(at);
            if (!WaterLogic.guardianMayFollow(guardian.isInWater(), nearWater(guardian.level(), at, probe), inside)) {
                hearing.stop();
                phase = MonsterLogic.Hearing.Phase.IDLE;
                refused++;
                reason = !guardian.isInWater() ? "out of water" : !inside ? "noise outside restriction"
                        : "noise not in water";
            } else {
                reason = "following noise";
            }
        }
        double toNoise = Math.sqrt(guardian.distanceToSqr(hearing.x(), hearing.y(), hearing.z()));
        step = WaterLogic.guardianStep(phase, toNoise, now, lingerUntil);
        if (step == WaterLogic.GuardianStep.STOP) linger(now);
        if (step == WaterLogic.GuardianStep.IDLE) forgive();
    }

    private void linger(long now) {
        lingerX = hearing.x();
        lingerY = hearing.y();
        lingerZ = hearing.z();
        hearing.stop();
        lingerUntil = now + WaterLogic.GUARDIAN_LINGER_TICKS;
        stops++;
        guardian.getNavigation().stop();
        // Guardians coast far under water drag (0.9 per tick); without a brake they overshot the stand-off by 2-3
        // blocks on the headless server.
        guardian.setDeltaMovement(guardian.getDeltaMovement().scale(WaterLogic.GUARDIAN_BRAKE));
        step = WaterLogic.GuardianStep.LINGER;
        reason = "stand-off reached";
    }

    @Override
    protected void act(long now) {
        switch (step) {
            case TURN, DRIFT -> {
                if (guardian.getTarget() != null) return;
                // Re-checked every tick: never closer than the stand-off, whatever the think rate.
                if (step == WaterLogic.GuardianStep.DRIFT && WaterLogic.guardianStep(hearing.phase(),
                        Math.sqrt(guardian.distanceToSqr(hearing.x(), hearing.y(), hearing.z())), now, lingerUntil)
                        == WaterLogic.GuardianStep.STOP) {
                    linger(now);
                    return;
                }
                actHearing(now, WaterLogic.GUARDIAN_SPEED);
            }
            case LINGER -> {
                guardian.getNavigation().stop();
                guardian.getLookControl().setLookAt(lingerX, lingerY + 0.5, lingerZ, 10f, 20f);
                if (now >= lingerUntil) step = WaterLogic.GuardianStep.IDLE;
            }
            default -> { }
        }
    }

    /**
     * Whether a place counts as "in water": the block itself or one of its six neighbours holds water (a block broken
     * under water is air for a few ticks before the water flows in).
     */
    static boolean nearWater(Level level, BlockPos at, BlockPos.MutableBlockPos probe) {
        if (!level.isLoaded(at)) return false;
        if (level.getFluidState(at).is(FluidTags.WATER)) return true;
        for (Direction direction : Direction.values()) {
            probe.setWithOffset(at, direction);
            if (level.isLoaded(probe) && level.getFluidState(probe).is(FluidTags.WATER)) return true;
        }
        return false;
    }

    static String tierText(Locomotion.Tier tier) {
        return tier + (WildlifeRuntime.forcedWaterTier() != null ? "(forced)" : "");
    }

    @Override
    protected String detail(long now) {
        return String.format(Locale.ROOT, "tier=%s step=%s reason=%s lingerLeft=%d stops=%d refusedNoises=%d"
                        + " standoff=%.1f inWater=%s restriction=%s laser=vanilla", tierText(tier), step, reason,
                lingerUntil == Long.MIN_VALUE ? 0 : Math.max(0, lingerUntil - now), stops, refused,
                WaterLogic.GUARDIAN_STANDOFF, guardian.isInWater(), guardian.hasRestriction()
                        ? guardian.getRestrictCenter().toShortString() + " r" + (int) guardian.getRestrictRadius() : "-");
    }
}
