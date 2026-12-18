package io.github.codingjona.jonacraft.combat.logic;

/**
 * Pure decisions of the damage hook, fed with facts the server reads from the damage source. Kept apart from
 * Minecraft types so every branch is tested.
 */
public final class DamageRules {
    /** Max distance (blocks) between attacker and defender for a parry. */
    public static final double PARRY_DISTANCE = 4.0;
    /** Max height difference (blocks, feet to feet) for a sweep victim of the heavy sword attack. */
    public static final double SWEEP_MAX_DY = 1.0;
    /** Half-angle (degrees, horizontal) of the heavy sword sweep. */
    public static final double SWEEP_CONE = 50.0;

    private DamageRules() {}

    /** Facts about one incoming damage event. */
    public record Hit(boolean attackerIsLiving, boolean attackerIsPlayer, boolean direct, boolean explosion,
                      boolean projectile, boolean bypassesShield) {}

    /**
     * A staggered mob's own melee blow is cancelled. Only a direct hit by the mob itself counts: its explosion
     * (an ignited creeper), its arrows and other projectiles, and damage it merely caused still land.
     */
    public static boolean cancelStaggeredHit(Hit hit, boolean attackerStaggered) {
        return attackerStaggered && hit.attackerIsLiving() && !hit.attackerIsPlayer() && hit.direct()
                && !hit.explosion() && !hit.projectile();
    }

    /**
     * Whether a hit may be parried at all (timing is the state machine's job): a direct melee blow by a living
     * attacker, not an explosion, not a damage type that bypasses shields, PvP only when enabled, close by and
     * from the front half like a vanilla shield block.
     */
    public static boolean parryable(Hit hit, boolean pvp, double distance, boolean frontal) {
        return hit.attackerIsLiving() && hit.direct() && !hit.explosion() && !hit.projectile()
                && !hit.bypassesShield() && (!hit.attackerIsPlayer() || pvp) && distance <= PARRY_DISTANCE
                && frontal;
    }

    /**
     * Vanilla {@code LivingEntity.isDamageSourceBlocked} angle rule: the horizontal vector from the source to the
     * defender, normalised, dotted with the defender's horizontal view vector (head yaw) must be negative, i.e.
     * the source is anywhere in the front half. A source exactly on the defender is not frontal.
     */
    public static boolean frontal(float headYawDegrees, double defenderX, double defenderZ, double sourceX,
            double sourceZ) {
        double vx = defenderX - sourceX;
        double vz = defenderZ - sourceZ;
        double len = Math.sqrt(vx * vx + vz * vz);
        if (len < 1.0E-4) {
            return false; // Vec3.normalize gives the zero vector below 1e-4; 0 < 0 is false
        }
        double yaw = Math.toRadians(headYawDegrees);
        double viewX = -Math.sin(yaw);
        double viewZ = Math.cos(yaw);
        return (vx / len) * viewX + (vz / len) * viewZ < 0;
    }

    /**
     * Sweep victim of the heavy sword attack: within reach measured to its bounding box, at most
     * {@link #SWEEP_MAX_DY} above or below, inside the horizontal sweep cone and in line of sight.
     */
    public static boolean sweepHits(double reachToBox, double reach, double dy, double lookX, double lookZ,
            double dx, double dz, boolean lineOfSight) {
        return reachToBox <= reach && Math.abs(dy) <= SWEEP_MAX_DY
                && CombatMath.inCone(lookX, 0, lookZ, dx, 0, dz, SWEEP_CONE) && lineOfSight;
    }
}
