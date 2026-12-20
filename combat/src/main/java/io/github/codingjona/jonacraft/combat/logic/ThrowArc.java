package io.github.codingjona.jonacraft.combat.logic;

/**
 * Ballistic arc of the hip throw, in vanilla's own motion rules for a living entity in the air: each tick the
 * entity moves by its velocity, then the horizontal velocity is multiplied by {@link #AIR_DRAG} (0.91) and the
 * vertical one becomes {@code (vy - 0.08) * 0.98}. Pure, so the self-test can check that the predicted landing
 * point lies behind the player; the server only samples the arc for collisions before it launches.
 */
public final class ThrowArc {
    private ThrowArc() {}

    public static final double GRAVITY = 0.08;
    public static final double AIR_DRAG = 0.91;
    public static final double VERTICAL_DRAG = 0.98;
    /** Upper bound of the simulation, a throw never flies this long. */
    public static final int MAX_TICKS = 60;

    /**
     * @param vx,vy,vz  launch velocity (blocks per tick)
     * @param airTicks  ticks until the entity is back at launch height
     * @param landX,landZ predicted landing point
     * @param apex      highest point above the launch height
     */
    public record Plan(double vx, double vy, double vz, int airTicks, double landX, double landZ, double apex) {}

    /** Height above the launch point after {@code ticks} ticks of flight with launch speed {@code vy}. */
    public static double height(double vy, int ticks) {
        double y = 0;
        double v = vy;
        for (int i = 0; i < ticks; i++) {
            y += v;
            v = (v - GRAVITY) * VERTICAL_DRAG;
        }
        return y;
    }

    /** Ticks until a launch with {@code vy} is back at the launch height; {@link #MAX_TICKS} if never. */
    public static int airTicks(double vy) {
        return airTicks(vy, 0);
    }

    /**
     * Ticks until a launch with {@code vy} has fallen to {@code drop} blocks below the launch height (the ground is
     * lower than the launch point when the opponent was hoisted up first); {@link #MAX_TICKS} if never.
     */
    public static int airTicks(double vy, double drop) {
        double y = 0;
        double v = vy;
        for (int i = 1; i <= MAX_TICKS; i++) {
            y += v;
            v = (v - GRAVITY) * VERTICAL_DRAG;
            if (y <= -drop) {
                return i;
            }
        }
        return MAX_TICKS;
    }

    /** Highest point of the arc above the launch height. */
    public static double apex(double vy) {
        double best = 0;
        double y = 0;
        double v = vy;
        for (int i = 1; i <= MAX_TICKS && v > 0; i++) {
            y += v;
            v = (v - GRAVITY) * VERTICAL_DRAG;
            best = Math.max(best, y);
        }
        return best;
    }

    /** Horizontal distance travelled in {@code ticks} ticks by a launch with horizontal speed {@code v0}. */
    public static double travelled(double v0, int ticks) {
        return v0 * (1.0 - Math.pow(AIR_DRAG, ticks)) / (1.0 - AIR_DRAG);
    }

    /** Unit vector (x, z) behind a player looking along {@code yawDegrees} (Minecraft: yaw 0 looks along +Z). */
    public static double[] behind(float yawDegrees) {
        double yaw = Math.toRadians(yawDegrees);
        return new double[] {Math.sin(yaw), -Math.cos(yaw)};
    }

    /**
     * Plans a throw of an entity at {@code (fromX, fromZ)} over the player at {@code (playerX, playerZ)} facing
     * {@code yaw}: it should land {@code behind} blocks behind the player. The horizontal speed is derived from
     * the air time of the vertical launch speed {@code vy} (from {@code drop} blocks above the ground) and capped at
     * {@code maxHorizontal}.
     */
    public static Plan plan(double fromX, double fromZ, double playerX, double playerZ, float yawDegrees,
            double behind, double vy, double maxHorizontal, double drop) {
        double[] back = behind(yawDegrees);
        double tx = playerX + back[0] * behind;
        double tz = playerZ + back[1] * behind;
        double dx = tx - fromX;
        double dz = tz - fromZ;
        double dist = Math.sqrt(dx * dx + dz * dz);
        int n = airTicks(vy, drop);
        double v0 = dist * (1.0 - AIR_DRAG) / (1.0 - Math.pow(AIR_DRAG, n));
        v0 = Math.min(v0, maxHorizontal);
        double dirX = dist < 1e-6 ? back[0] : dx / dist;
        double dirZ = dist < 1e-6 ? back[1] : dz / dist;
        double flown = travelled(v0, n);
        return new Plan(dirX * v0, vy, dirZ * v0, n, fromX + dirX * flown, fromZ + dirZ * flown, apex(vy));
    }

    /** Offset {x, y, z} from the launch point after {@code ticks} ticks of the planned flight. */
    public static double[] offset(Plan p, int ticks) {
        double v0 = Math.sqrt(p.vx * p.vx + p.vz * p.vz);
        double flown = travelled(v0, ticks);
        double dirX = v0 < 1e-9 ? 0 : p.vx / v0;
        double dirZ = v0 < 1e-9 ? 0 : p.vz / v0;
        return new double[] {dirX * flown, height(p.vy, ticks), dirZ * flown};
    }
}
