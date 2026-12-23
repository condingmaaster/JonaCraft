package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.Spot;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Bounded server-side world queries for one wolf. Never loads chunks; block reads are capped per call. */
final class WolfPerception {
    static final double THREAT_RADIUS = 10.0;
    static final double FOOD_RADIUS = 8.0;
    static final int WATER_RADIUS = 8;
    static final int WATER_SAMPLES = 6;
    static final double KNOWN_WATER_RANGE = 24.0;
    private static final int[] WATER_DY = {0, -1, -2, 1};

    private WolfPerception() {}

    /** Nearest player that counts as a threat, or null. Spectators and players offering wolf items are ignored. */
    static Player threat(Wolf wolf) {
        Player player = wolf.level().getNearestPlayer(wolf, THREAT_RADIUS);
        if (player == null || player.isSpectator() || !player.isAlive()) return null;
        if (player.isHolding(Items.BONE) || player.isHolding(wolf::isFood)) return null;
        return player;
    }

    static float threatLevel(Wolf wolf, Player player) {
        return player == null ? 0f
                : AdapterMath.threatFromDistance(wolf.distanceTo(player), THREAT_RADIUS * TrustHooks.radiusFactor(wolf, player),
                        player.isShiftKeyDown());
    }

    /** Nearest dropped wolf food (vanilla wolf_food item tag via Wolf.isFood) around a point. */
    static ItemEntity nearestFood(Wolf wolf, Vec3 center, double horizontal, double vertical) {
        AABB box = AABB.ofSize(center, horizontal * 2, vertical * 2, horizontal * 2);
        List<ItemEntity> items = wolf.level().getEntitiesOfClass(ItemEntity.class, box,
                item -> item.isAlive() && !item.getItem().isEmpty() && wolf.isFood(item.getItem()));
        ItemEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (ItemEntity item : items) {
            double distance = item.distanceToSqr(center);
            if (distance < bestDistance) {
                best = item;
                bestDistance = distance;
            }
        }
        return best;
    }

    static boolean isWater(Level level, BlockPos pos) {
        return level.isLoaded(pos) && level.getFluidState(pos).is(FluidTags.WATER);
    }

    /** A still valid, nearby previously seen water spot keeps its place; otherwise null. */
    static boolean knownWaterValid(Wolf wolf, Spot spot) {
        if (spot == null || spot.distanceTo(wolf.getBlockX(), wolf.getBlockY(), wolf.getBlockZ()) > KNOWN_WATER_RANGE) {
            return false;
        }
        return isWater(wolf.level(), new BlockPos(spot.x(), spot.y(), spot.z()));
    }

    /** Samples a fixed number of columns (at most WATER_SAMPLES * 4 water reads) for open surface water. */
    static Spot sampleWater(Wolf wolf, long round) {
        Level level = wolf.level();
        long seed = AdapterMath.seed(wolf.getUUID());
        BlockPos origin = wolf.blockPosition();
        for (int i = 0; i < WATER_SAMPLES; i++) {
            int dx = AdapterMath.sampleOffset(seed, round, i * 2, WATER_RADIUS);
            int dz = AdapterMath.sampleOffset(seed, round, i * 2 + 1, WATER_RADIUS);
            BlockPos column = origin.offset(dx, 0, dz);
            if (!level.isLoaded(column)) continue;
            for (int dy : WATER_DY) {
                BlockPos pos = column.offset(0, dy, 0);
                if (!level.getFluidState(pos).is(FluidTags.WATER)) continue;
                BlockPos above = pos.above();
                if (level.getFluidState(above).is(FluidTags.WATER) || level.getBlockState(above).blocksMotion()) continue;
                return new Spot(pos.getX(), pos.getY(), pos.getZ());
            }
        }
        return null;
    }
}
