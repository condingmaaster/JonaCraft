package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.TurntableRule;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Applies {@link TurntableRule} to the world for one running hand mill: what stands on top of it is moved round
 * the axis of the block by the angle of one tick. Server thread only for mobs, armor stands and items; players
 * move on their own client, so the client applies the same step to the local player ({@link #carryOne}).
 *
 * <p>Bounded and gentle: one entity query over the block's top once per tick of a turning mill (at most
 * {@link TurntableRule#MAX_CARRIED} entities carried), no chunk is loaded, nothing is damaged or pushed, the height
 * never changes, and a step that would put the body into a block is not taken at all. The mobs' own AI is not
 * stopped: a mob that walks off is simply no longer on the mill.
 */
public final class Turntable {
    private Turntable() {}

    /** Mobs (not players), armor stands and item entities: everything else is left alone. */
    private static boolean carriable(Entity entity) {
        return (entity instanceof LivingEntity && !(entity instanceof Player)) || entity instanceof ItemEntity;
    }

    /** Server: carries everything standing on the mill at {@code pos} one step; returns how many were carried. */
    static int carryAll(Level level, BlockPos pos, int speedStep) {
        double degrees = TurntableRule.degreesPerTick(speedStep);
        if (degrees <= 0.0 || level.isClientSide) return 0;
        // The block's footprint, from just under the stone's top to a mob's head height above the hopper.
        AABB zone = new AABB(pos.getX(), pos.getY() + TurntableRule.STONE_TOP - TurntableRule.BAND_TOLERANCE, pos.getZ(),
                pos.getX() + 1.0, pos.getY() + TurntableRule.HOPPER_TOP + 2.0, pos.getZ() + 1.0);
        List<Entity> found = level.getEntities((Entity) null, zone, Turntable::carriable);
        int carried = 0;
        boolean itemTick = (level.getGameTime() & 1L) == 0;
        for (Entity entity : found) {
            if (carried >= TurntableRule.MAX_CARRIED) break;
            // Dropped items move every second tick by twice the angle: the same speed with half the position updates.
            boolean item = entity instanceof ItemEntity;
            if (item && !itemTick) continue;
            if (carryOne(entity, pos, item ? degrees * 2.0 : degrees, false)) carried++;
        }
        return carried;
    }

    /**
     * Moves one entity round the axis of the mill at {@code pos} by {@code degrees} if it stands on it; turns its
     * body (and, for {@code view}, also its look direction) by the same angle. Returns whether it was carried.
     */
    public static boolean carryOne(Entity entity, BlockPos pos, double degrees, boolean view) {
        boolean flying = (entity instanceof LivingEntity living && living.isFallFlying())
                || (entity instanceof Player player && player.getAbilities().flying);
        // A leashed or sleeping mob stays where it is: the leash would drag the holder or snap, a sleeper is not standing.
        if (entity instanceof net.minecraft.world.entity.Mob mob && mob.isLeashed()) return false;
        if (entity instanceof LivingEntity sleeper && sleeper.isSleeping()) return false;
        if (!TurntableRule.eligible(entity.onGround(), entity.isPassenger(), entity.isShiftKeyDown(), flying,
                entity.isSpectator())) {
            return false;
        }
        if (!TurntableRule.onTop(entity.getY() - pos.getY())) return false;
        TurntableRule.Carry carry = TurntableRule.carry(pos.getX() + 0.5, pos.getZ() + 0.5, entity.getX(), entity.getZ(),
                entity.getYRot(), degrees);
        if (carry == null) return false;
        // Never into a block or another solid thing: the step is skipped, the entity just stands.
        AABB moved = entity.getBoundingBox().move(carry.x() - entity.getX(), 0.0, carry.z() - entity.getZ());
        if (!entity.level().noCollision(entity, moved)) return false;
        entity.setPos(carry.x(), entity.getY(), carry.z());
        if (entity instanceof LivingEntity living) {
            float turn = (float) degrees;
            living.yBodyRot += turn;
            living.yBodyRotO += turn;
            if (!(entity instanceof Player) || view) {
                living.setYRot(carry.yaw());
                living.setYHeadRot(living.getYHeadRot() + turn);
                living.yHeadRotO += turn;
            }
        }
        return true;
    }
}
