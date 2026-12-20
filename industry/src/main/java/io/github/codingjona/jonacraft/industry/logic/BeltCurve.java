package io.github.codingjona.jonacraft.industry.logic;

/**
 * Geometry of a curved belt segment, pure Java. A curve is a quarter circle of radius half a block, centred
 * on the corner of the block that lies between the feeding side and the front.
 *
 * <p>Items ride the arc from the middle of the feeding edge, heading into the block (the feeder's
 * direction), to the middle of the front edge, heading along the belt's own facing; so a straight feeder and
 * the next straight belt join it without a kink. Positions are in blocks relative to the block's centre.
 * A track position (0 to {@link BeltTrack#LENGTH}) maps linearly to the angle, so the same
 * {@link BeltTrack} rules (gap, order, conservation) apply as on a straight belt; the arc is only how the
 * position is drawn and which way a carried entity is pushed.
 */
public final class BeltCurve {
    /** Block-relative point {x, z} of a curve at {@code t} (0 at the feeding edge, 1 at the front edge). */
    public static double[] point(double t, int fx, int fz, int sx, int sz) {
        double phi = clamp(t) * Math.PI / 2.0;
        // Corner: half a block towards the feeder and half a block towards the front.
        double cx = 0.5 * (sx + fx);
        double cz = 0.5 * (sz + fz);
        return new double[]{cx - 0.5 * (fx * Math.cos(phi) + sx * Math.sin(phi)),
                cz - 0.5 * (fz * Math.cos(phi) + sz * Math.sin(phi))};
    }

    /** Unit direction of travel {x, z} at {@code t}: against the feeding side at 0, along the facing at 1. */
    public static double[] heading(double t, int fx, int fz, int sx, int sz) {
        double phi = clamp(t) * Math.PI / 2.0;
        return new double[]{fx * Math.sin(phi) - sx * Math.cos(phi), fz * Math.sin(phi) - sz * Math.cos(phi)};
    }

    /** Track position to {@code t}: the whole track is the whole arc. */
    public static double t(int position) {
        return clamp(position / (double) BeltTrack.LENGTH);
    }

    /**
     * Direction a carried entity at block-relative (x, z) is pushed: the tangent of the arc at the angle
     * where the entity stands (clamped into the arc), so it is turned along the bend.
     */
    public static double[] pushDirection(double x, double z, int fx, int fz, int sx, int sz) {
        double cx = 0.5 * (sx + fx);
        double cz = 0.5 * (sz + fz);
        double cos = -2.0 * ((x - cx) * fx + (z - cz) * fz);
        double sin = -2.0 * ((x - cx) * sx + (z - cz) * sz);
        double phi = Math.max(0.0, Math.min(Math.PI / 2.0, Math.atan2(sin, cos)));
        return heading(phi * 2.0 / Math.PI, fx, fz, sx, sz);
    }

    private static double clamp(double t) { return Math.max(0.0, Math.min(1.0, t)); }

    private BeltCurve() {}
}
