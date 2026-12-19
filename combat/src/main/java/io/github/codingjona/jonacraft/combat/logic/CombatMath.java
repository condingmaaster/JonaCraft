package io.github.codingjona.jonacraft.combat.logic;

/** Pure geometry helpers shared by server validation and tests. Minecraft yaw: 0 = +Z (south), 90 = -X (west). */
public final class CombatMath {
    private CombatMath() {}

    /** Dodge direction codes sent by the client (bit set of pressed movement keys). */
    public static final int FORWARD = 1;
    public static final int BACK = 2;
    public static final int LEFT = 4;
    public static final int RIGHT = 8;

    /**
     * Horizontal unit vector {x, z} for a dodge relative to the player's yaw. Opposite keys cancel; no key = back-step.
     */
    public static double[] dodgeVector(float yawDegrees, int keys) {
        double f = ((keys & FORWARD) != 0 ? 1 : 0) - ((keys & BACK) != 0 ? 1 : 0);
        double s = ((keys & LEFT) != 0 ? 1 : 0) - ((keys & RIGHT) != 0 ? 1 : 0);
        if (f == 0 && s == 0) {
            f = -1;
        }
        double yaw = Math.toRadians(yawDegrees);
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        // forward = (-sin, cos); left = (cos, sin) — same convention as vanilla Entity.getInputVector
        double x = f * -sin + s * cos;
        double z = f * cos + s * sin;
        double len = Math.sqrt(x * x + z * z);
        return new double[] {x / len, z / len};
    }

    /** True if direction (dx,dy,dz) lies within {@code maxAngleDeg} of the look vector. */
    public static boolean inCone(double lx, double ly, double lz, double dx, double dy, double dz, double maxAngleDeg) {
        double ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
        double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (ll < 1e-9) {
            return false;
        }
        if (dl < 1e-9) {
            return true;
        }
        double cos = (lx * dx + ly * dy + lz * dz) / (ll * dl);
        return cos >= Math.cos(Math.toRadians(maxAngleDeg));
    }

    /** Distance from point p to the axis-aligned box [min,max] (0 inside). */
    public static double distanceToBox(double px, double py, double pz, double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ) {
        double dx = Math.max(Math.max(minX - px, 0), px - maxX);
        double dy = Math.max(Math.max(minY - py, 0), py - maxY);
        double dz = Math.max(Math.max(minZ - pz, 0), pz - maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Whether a mob of this size may be grabbed/thrown. */
    public static boolean grabbableSize(float width, float height, float maxWidth, float maxHeight) {
        return width <= maxWidth + 1e-6 && height <= maxHeight + 1e-6;
    }
}
