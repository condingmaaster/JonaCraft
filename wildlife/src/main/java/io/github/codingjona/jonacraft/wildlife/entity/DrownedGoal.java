package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic;
import io.github.codingjona.jonacraft.wildlife.WaterLogic;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.item.Items;

/**
 * Drowned hearing (exactly {@code minecraft:drowned}) at the priority of its vanilla random stroll (7). Go to water
 * by day (1), the trident and melee attacks (2), go to the beach at night (5) and swim up (6) all outrank it, and it
 * does nothing while the drowned has a target. A calm drowned walks to a noise it hears and searches there, like the
 * zombie, but by day only while it is in water and the noise is in water too, so it never fights vanilla's day/night
 * water logic. Its move control stays the vanilla {@code DrownedMoveControl}. The trident range keeping is a separate
 * flagless goal ({@link DrownedRangeGoal}) so that this goal's flags can never interrupt the trident goal.
 */
final class DrownedGoal extends MonsterGoal {
    static final int PRIORITY = 7;

    private final Drowned drowned;
    private final DrownedRangeGoal range;
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
    private Locomotion.Tier tier = Locomotion.Tier.FAR;
    private long nextTierCheck;
    private boolean following;
    private String reason = "-";
    private long dayRefusals;

    DrownedGoal(Drowned drowned, DrownedRangeGoal range) {
        super(drowned, null);
        this.drowned = drowned;
        this.range = range;
    }

    @Override
    protected int decisionInterval() {
        long now = mob.level().getGameTime();
        if (now >= nextTierCheck || nextTierCheck - now > GuardianGoal.TIER_REFRESH_TICKS) {
            tier = FishSchoolGoal.waterTier(mob, tier);
            nextTierCheck = now + GuardianGoal.TIER_REFRESH_TICKS + Math.floorMod(mob.getId(), 5);
        }
        return tier.decisionInterval();
    }

    @Override protected boolean engaged() { return following; }

    @Override protected String mode() { return following ? hearing.phase().name() : "VANILLA"; }

    @Override
    protected void think(long now) {
        if (!WildlifeRuntime.drownedEnabled() || drowned.getTarget() != null) {
            hearing.stop();
            following = false;
            reason = drowned.getTarget() != null ? "target: vanilla attack" : "hearing switch off";
            return;
        }
        MonsterLogic.Hearing.Phase phase = listen(now);
        if (phase != MonsterLogic.Hearing.Phase.IDLE && starved()) {
            hearing.stop();
            phase = MonsterLogic.Hearing.Phase.IDLE;
            reason = "path budget starved";
        }
        if (phase != MonsterLogic.Hearing.Phase.IDLE) {
            boolean day = drowned.level().isDay();
            boolean noiseInWater = GuardianGoal.nearWater(drowned.level(),
                    BlockPos.containing(hearing.x(), hearing.y(), hearing.z()), probe);
            if (!WaterLogic.drownedHears(day, drowned.isInWater(), noiseInWater)) {
                hearing.stop();
                phase = MonsterLogic.Hearing.Phase.IDLE;
                dayRefusals++;
                reason = "day: " + (drowned.isInWater() ? "noise not in water" : "drowned not in water")
                        + " (vanilla day logic)";
            } else {
                reason = day ? "following noise in water (day)" : "following noise (night)";
            }
        }
        following = phase != MonsterLogic.Hearing.Phase.IDLE;
        if (!following) forgive();
    }

    @Override
    protected void act(long now) {
        if (drowned.getTarget() != null) return;
        actHearing(now, WaterLogic.DROWNED_HEAR_SPEED);
    }

    @Override
    protected String tacticSummary() {
        return range == null ? "range=off" : range.summary();
    }

    @Override
    protected String detail(long now) {
        return String.format(Locale.ROOT, "tier=%s reason=%s day=%s inWater=%s swimming=%s dayRefusals=%d trident=%s"
                        + " | %s", GuardianGoal.tierText(tier), reason, drowned.level().isDay(), drowned.isInWater(),
                drowned.isSwimming(), dayRefusals, drowned.isHolding(Items.TRIDENT), tacticSummary());
    }
}
