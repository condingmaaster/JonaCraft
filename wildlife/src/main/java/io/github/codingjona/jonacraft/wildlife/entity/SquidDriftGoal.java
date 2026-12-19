package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.WaterLogic;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.lang.ref.WeakReference;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

/**
 * Development prototype: squid and glow squid drift gently away from a player close by or a predator (guardian,
 * drowned, axolotl) instead of bobbing about next to it. Flagless and added after the vanilla goals, so the vanilla
 * random movement (0) and flee-when-hurt (1) goals keep running; this goal only overwrites the squid's own movement
 * vector (the same value vanilla's random movement writes) while a threat is there. Ink, flee after a hit, tentacle
 * animation and the out-of-water behaviour stay vanilla. FAR tier and recently hurt squid: nothing.
 */
final class SquidDriftGoal extends Goal {
    static final int PRIORITY = 2;
    private static final int TIER_REFRESH_TICKS = 20;
    private static final double PROBE_DISTANCE = 2.0;
    private static final double[] ROTATIONS = {0.0, 60.0, -60.0};
    private static final EntityTypeTest<Entity, LivingEntity> LIVING = EntityTypeTest.forClass(LivingEntity.class);
    // Weak values too: the goal points back at its squid, a strong value would keep removed squid alive.
    private static final Map<Squid, WeakReference<SquidDriftGoal>> GOALS = new WeakHashMap<>();
    /** Only possible threats count against the query cap (other squid or fish can never crowd them out). */
    private static final Predicate<Entity> THREATS = e -> e.isAlive() && (isPredator(e.getType())
            || e instanceof Player p && !p.isSpectator());
    private static final List<LivingEntity> SCRATCH = new ArrayList<>(16);

    private final Squid squid;
    private final long seed;
    private final double[] drift = new double[3];
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
    private Locomotion.Tier tier = Locomotion.Tier.FAR;
    private long nextTierCheck;
    private long nextThink;
    private boolean drifting;
    private String threat = "-";
    private double threatDistance = Double.NaN;
    private String reason = "-";
    private int drifts, blockedAll;

    SquidDriftGoal(Squid squid) {
        this.squid = squid;
        this.seed = AdapterMath.seed(squid.getUUID());
        setFlags(EnumSet.noneOf(Flag.class));
        GOALS.put(squid, new WeakReference<>(this));
    }

    static SquidDriftGoal find(Squid squid) {
        WeakReference<SquidDriftGoal> ref = GOALS.get(squid);
        return ref == null ? null : ref.get();
    }

    static boolean enabledFor(Squid squid) {
        return squid.getType() == EntityType.GLOW_SQUID ? WildlifeRuntime.glowSquidEnabled()
                : WildlifeRuntime.squidEnabled();
    }

    @Override
    public boolean canUse() {
        return enabledFor(squid);
    }

    @Override
    public boolean canContinueToUse() {
        return enabledFor(squid);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        drifting = false;
    }

    @Override
    public void tick() {
        long now = squid.level().getGameTime();
        if (now >= nextTierCheck || nextTierCheck - now > TIER_REFRESH_TICKS) {
            tier = FishSchoolGoal.waterTier(squid, tier);
            nextTierCheck = now + TIER_REFRESH_TICKS + Math.floorMod(squid.getId(), 5);
        }
        int interval = switch (tier) {
            case ACTIVE -> 10;
            case NEAR -> 20;
            case FAR -> 0;
        };
        if (interval == 0) {
            drifting = false;
            reason = "far tier (vanilla)";
            return;
        }
        if (AdapterMath.decisionDue(now, nextThink, interval)) {
            nextThink = now + interval;
            think(now);
        }
        // A hit is checked every tick, not only at think time: the vanilla flee goal must get the vector at once.
        if (drifting && recentlyHurt()) {
            drifting = false;
            reason = "hurt: vanilla flee";
        }
        // Re-applied every tick while drifting: vanilla's random movement may re-roll the vector at any tick.
        if (drifting) squid.setMovementVector((float) drift[0], (float) drift[1], (float) drift[2]);
    }

    private boolean recentlyHurt() {
        return WaterLogic.squidYieldsToFlee(squid.getLastHurtByMob() != null,
                squid.tickCount - squid.getLastHurtByMobTimestamp());
    }

    private void think(long now) {
        drifting = false;
        if (!squid.isInWater()) {
            reason = "out of water (vanilla)";
            return;
        }
        if (recentlyHurt()) {
            reason = "hurt: vanilla flee";
            return;
        }
        if (squid.isPassenger() || squid.isLeashed()) {
            reason = "passenger/leashed";
            return;
        }
        Level level = squid.level();
        double px = squid.getX(), py = squid.getY() + squid.getBbHeight() * 0.5, pz = squid.getZ();
        double r = WaterLogic.SQUID_PREDATOR;
        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        SCRATCH.clear();
        level.getEntities(LIVING, new AABB(px - r, py - r, pz - r, px + r, py + r, pz + r), THREATS, SCRATCH, 16);
        for (int i = 0; i < SCRATCH.size(); i++) {
            LivingEntity other = SCRATCH.get(i);
            EntityType<?> type = other.getType();
            boolean predator = isPredator(type);
            boolean player = other instanceof Player p && !p.isSpectator();
            if (!predator && !player) continue;
            double d = Math.sqrt(other.distanceToSqr(px, py, pz));
            if (WaterLogic.squidThreat(predator, d, player && other.isShiftKeyDown()) && d < best) {
                best = d;
                nearest = other;
            }
        }
        SCRATCH.clear();
        if (nearest == null) {
            reason = "calm";
            threat = "-";
            threatDistance = Double.NaN;
            return;
        }
        threat = nearest instanceof Player ? "player" : nearest.getType().toShortString();
        threatDistance = best;
        for (double rotation : ROTATIONS) {
            WaterLogic.squidDrift(px, py, pz, nearest.getX(), nearest.getY() + nearest.getBbHeight() * 0.5,
                    nearest.getZ(), rotation, seed, drift);
            double h = Math.sqrt(drift[0] * drift[0] + drift[2] * drift[2]);
            double scale = h > 1.0e-6 ? PROBE_DISTANCE / h : 0;
            if (water(level, px + drift[0] * scale, py + drift[1] * scale, pz + drift[2] * scale)) {
                if (!drifting) drifts++;
                drifting = true;
                reason = String.format(Locale.ROOT, "drifting (turned %.0f)", rotation);
                return;
            }
        }
        blockedAll++;
        reason = "no free water away from threat";
    }

    private static boolean isPredator(EntityType<?> type) {
        return type == EntityType.GUARDIAN || type == EntityType.ELDER_GUARDIAN || type == EntityType.DROWNED
                || type == EntityType.AXOLOTL;
    }

    private boolean water(Level level, double x, double y, double z) {
        probe.set(x, y, z);
        return level.isLoaded(probe) && level.getFluidState(probe).is(FluidTags.WATER)
                && !level.getBlockState(probe).blocksMotion();
    }

    String[] describe() {
        return new String[] {
                String.format(Locale.ROOT, "drift: tier=%s%s drifting=%s reason=%s threat=%s dist=%.1f", tier,
                        WildlifeRuntime.forcedWaterTier() != null ? "(forced)" : "", drifting, reason, threat,
                        threatDistance),
                String.format(Locale.ROOT, "vector=%.3f %.3f %.3f drifts=%d blockedAll=%d; ink, flee-when-hurt and"
                        + " random swim stay vanilla", drift[0], drift[1], drift[2], drifts, blockedAll)
        };
    }
}
