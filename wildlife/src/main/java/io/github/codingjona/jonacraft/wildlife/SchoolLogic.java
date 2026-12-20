package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure 3D schooling arithmetic for fish (boids): cohesion, separation and alignment over a bounded set of
 * neighbours, a shared wander heading so a whole school turns together, avoidance of blocked water ahead, a depth
 * preference that keeps fish off the surface and the bottom, and a short scatter away from a threat followed by a
 * regroup. No Minecraft types and no allocation in the per-tick functions: callers pass reusable arrays. The
 * entity adapter only reads blocks and entities at its think interval and applies the resulting velocity.
 */
public final class SchoolLogic {
    /**
     * Tuning per species. Speeds are blocks per tick (vanilla fish cruise at roughly 0.07, flee at about 0.11).
     * {@code radius}: neighbour search radius; {@code separation}: personal space; {@code comfort}: distance to the
     * school centre below which no cohesion pull acts; {@code turnDegrees}: largest heading change per tick.
     */
    public enum Species {
        COD(0.060, 0.115, 5.0, 0.9, 1.6, 1.0, 1.0, 1.6, 0.35, 0.55, 9f, false),
        SALMON(0.068, 0.125, 5.0, 1.0, 1.8, 1.0, 1.1, 1.6, 0.35, 0.60, 8f, false),
        TROPICAL(0.050, 0.110, 4.0, 0.7, 1.3, 1.1, 0.9, 1.8, 0.30, 0.50, 12f, false),
        PUFFER(0.025, 0.060, 3.0, 2.0, 0.0, 0.0, 0.0, 1.2, 0.0, 1.0, 6f, true);

        private final double cruise, burst, radius, separation, comfort;
        private final double cohesionWeight, alignWeight, separationWeight, leaderWeight, wanderWeight;
        private final float turnDegrees;
        private final boolean solitary;

        Species(double cruise, double burst, double radius, double separation, double comfort, double cohesionWeight,
                double alignWeight, double separationWeight, double leaderWeight, double wanderWeight,
                float turnDegrees, boolean solitary) {
            this.cruise = cruise;
            this.burst = burst;
            this.radius = radius;
            this.separation = separation;
            this.comfort = comfort;
            this.cohesionWeight = cohesionWeight;
            this.alignWeight = alignWeight;
            this.separationWeight = separationWeight;
            this.leaderWeight = leaderWeight;
            this.wanderWeight = wanderWeight;
            this.turnDegrees = turnDegrees;
            this.solitary = solitary;
        }

        public double cruise() { return cruise; }
        public double burst() { return burst; }
        public double radius() { return radius; }
        public double separation() { return separation; }
        public double comfort() { return comfort; }
        public float turnDegrees() { return turnDegrees; }
        /** Solitary species only keep their distance from each other (no cohesion, alignment or leader). */
        public boolean solitary() { return solitary; }
    }

    /**
     * Neighbours used per fish: the nearest ones, chosen while scanning (see {@link #offerNearest}).
     * {@link #MAX_CANDIDATES} is now only the predator-list capacity of the adapter.
     */
    public static final int MAX_NEIGHBOURS = 6;
    public static final int MAX_CANDIDATES = 24;
    /** Weight of the avoidance vector against the social terms: blocked water always wins. */
    public static final double AVOID_WEIGHT = 2.5;
    /** Speed change for catching up with (or waiting for) the school, as a share of cruise speed at full pull. */
    public static final double CATCH_UP = 0.6;
    public static final double MIN_SPEED_SHARE = 0.55;
    /** Largest change of the velocity vector per tick (blocks per tick per tick). */
    public static final double MAX_ACCEL = 0.012;
    /** Steepest swim angle: |vertical| is capped at this share of the horizontal speed. */
    public static final double MAX_CLIMB = 0.6;
    /** Probe distance ahead for blocked-water checks, in blocks. */
    public static final double PROBE_DISTANCE = 2.0;
    public static final double PROBE_SIDE_DEGREES = 45.0;
    public static final double PROBE_PITCH_DEGREES = 35.0;
    /** Probe bits: forward, forward-left, forward-right, forward-up, forward-down. */
    public static final int FORWARD = 1, LEFT = 2, RIGHT = 4, UP = 8, DOWN = 16, ALL_PROBES = 31;
    public static final int PROBES = 5;

    /** Threat rules: a predator this close, a player this close, or a player swimming at the fish inside the watch radius. */
    public static final double PREDATOR_RADIUS = 5.0;
    public static final double PLAYER_CLOSE = 4.0;
    public static final double PLAYER_WATCH = 12.0;
    /** Closing speed (blocks per tick) that counts as "swimming at it". */
    public static final double APPROACH_SPEED = 0.05;
    public static final int SCATTER_TICKS = 30;
    public static final int REGROUP_TICKS = 160;
    public static final double REGROUP_SEARCH_FACTOR = 3.2;
    public static final double REGROUP_COHESION = 2.0;
    public static final double FLEE_WEIGHT = 3.0;
    /** A scatter is passed on to calm neighbours at most this many hops from the fish that saw the threat. */
    public static final int ALARM_HOPS = 1;

    private SchoolLogic() {}

    /**
     * Reusable steering input of one fish. The adapter fills it at its think interval (neighbours, avoidance, depth,
     * flee) and refreshes the own position and velocity before each steering step.
     */
    public static final class Input {
        public double px, py, pz, vx, vy, vz;
        public final double[] nx = new double[MAX_NEIGHBOURS], ny = new double[MAX_NEIGHBOURS],
                nz = new double[MAX_NEIGHBOURS];
        public final double[] nvx = new double[MAX_NEIGHBOURS], nvy = new double[MAX_NEIGHBOURS],
                nvz = new double[MAX_NEIGHBOURS];
        public int count;
        public boolean hasLeader;
        public double lx, ly, lz;
        public double wx, wy, wz;
        public double ax, ay, az;
        public double depthBias;
        public double fx, fy, fz, fleeWeight;
        public double cohesionBoost = 1.0;

        public void clearSocial() {
            count = 0;
            hasLeader = false;
        }
    }

    /**
     * Desired velocity {x, y, z} (blocks per tick) for one fish, written into {@code out}. Social terms (cohesion
     * beyond the comfort radius, separation inside the personal space, alignment with neighbours' velocities, a weak
     * pull toward the vanilla school leader), the shared wander heading, avoidance, depth preference and a flee
     * vector are summed, the climb angle is capped and the length set to the species' speed. Never NaN.
     */
    public static void steer(Species s, Input in, double[] out) {
        double dx = 0, dy = 0, dz = 0;
        int n = Math.max(0, Math.min(in.count, MAX_NEIGHBOURS));
        double centroidDistance = 0;
        double ux = 0, uy = 0, uz = 0, pullShare = 0;
        if (n > 0 && !s.solitary) {
            double cx = 0, cy = 0, cz = 0;
            for (int i = 0; i < n; i++) {
                cx += in.nx[i];
                cy += in.ny[i];
                cz += in.nz[i];
            }
            cx = cx / n - in.px;
            cy = cy / n - in.py;
            cz = cz / n - in.pz;
            centroidDistance = Math.sqrt(cx * cx + cy * cy + cz * cz);
            if (centroidDistance > s.comfort && centroidDistance > 1.0e-6) {
                pullShare = Math.min(1.0, (centroidDistance - s.comfort) / s.radius);
                double pull = pullShare * s.cohesionWeight * Math.max(1.0, finite(in.cohesionBoost, 1.0));
                ux = cx / centroidDistance;
                uy = cy / centroidDistance;
                uz = cz / centroidDistance;
                dx += ux * pull;
                dy += uy * pull;
                dz += uz * pull;
            }
            double ax = 0, ay = 0, az = 0;
            int moving = 0;
            for (int i = 0; i < n; i++) {
                double sp = Math.sqrt(in.nvx[i] * in.nvx[i] + in.nvy[i] * in.nvy[i] + in.nvz[i] * in.nvz[i]);
                if (!(sp > 0.01)) continue;
                ax += in.nvx[i] / sp;
                ay += in.nvy[i] / sp;
                az += in.nvz[i] / sp;
                moving++;
            }
            // Alignment fades out for a fish far from the others: a straggler first closes up, then matches heading
            // (otherwise it would swim parallel to the school forever).
            double alignFade = Math.max(0.0, 1.0 - Math.max(0.0, centroidDistance - s.comfort) / s.radius);
            if (moving > 0 && alignFade > 0) {
                double al = Math.sqrt(ax * ax + ay * ay + az * az);
                if (al > 1.0e-6) {
                    double w = s.alignWeight * alignFade;
                    dx += ax / al * w;
                    dy += ay / al * w * 0.5;
                    dz += az / al * w;
                }
            }
        }
        for (int i = 0; i < n; i++) {
            double ox = in.px - in.nx[i], oy = in.py - in.ny[i], oz = in.pz - in.nz[i];
            double d = Math.sqrt(ox * ox + oy * oy + oz * oz);
            if (!(d < s.separation)) continue;
            double push = (s.separation - d) / s.separation * s.separationWeight;
            if (d < 1.0e-4) {
                // Exactly on top of each other: a fixed sideways push by index, so the pair always separates.
                double angle = i * 2.399963;
                dx += Math.cos(angle) * push;
                dz += Math.sin(angle) * push;
            } else {
                dx += ox / d * push;
                dy += oy / d * push;
                dz += oz / d * push;
            }
        }
        if (in.hasLeader && !s.solitary) {
            double ox = in.lx - in.px, oy = in.ly - in.py, oz = in.lz - in.pz;
            double d = Math.sqrt(ox * ox + oy * oy + oz * oz);
            if (d > s.comfort * 1.5) {
                double w = s.leaderWeight * Math.min(1.0, d / s.radius);
                dx += ox / d * w;
                dy += oy / d * w;
                dz += oz / d * w;
            }
        }
        dx += finite(in.wx, 0) * s.wanderWeight;
        dy += finite(in.wy, 0) * s.wanderWeight;
        dz += finite(in.wz, 0) * s.wanderWeight;
        dx += finite(in.ax, 0) * AVOID_WEIGHT;
        dy += finite(in.ay, 0) * AVOID_WEIGHT;
        dz += finite(in.az, 0) * AVOID_WEIGHT;
        dy += finite(in.depthBias, 0);
        double flee = Math.max(0.0, finite(in.fleeWeight, 0));
        dx += finite(in.fx, 0) * flee;
        dy += finite(in.fy, 0) * flee;
        dz += finite(in.fz, 0) * flee;
        double h = Math.sqrt(dx * dx + dz * dz);
        double maxY = Math.max(h, 0.35) * MAX_CLIMB;
        dy = Math.max(-maxY, Math.min(maxY, dy));
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!(length > 1.0e-6)) {
            // Nothing pulls anywhere: keep going the way the fish already swims (or stand still).
            double sp = Math.sqrt(in.vx * in.vx + in.vy * in.vy + in.vz * in.vz);
            if (sp > 1.0e-6 && Double.isFinite(sp)) {
                out[0] = in.vx / sp * s.cruise;
                out[1] = in.vy / sp * s.cruise;
                out[2] = in.vz / sp * s.cruise;
            } else {
                out[0] = out[1] = out[2] = 0;
            }
            return;
        }
        double speed = s.cruise;
        if (flee > 0) {
            speed = s.burst;
        } else if (pullShare > 0) {
            // Catch up when the others are ahead, ease off when they are behind: two halves of a school swimming
            // side by side merge instead of keeping their gap forever.
            double ahead = (ux * dx + uy * dy + uz * dz) / length;
            speed = Math.max(s.cruise * MIN_SPEED_SHARE,
                    Math.min(s.burst, s.cruise * (1.0 + CATCH_UP * pullShare * ahead)));
        }
        out[0] = dx / length * speed;
        out[1] = dy / length * speed;
        out[2] = dz / length * speed;
    }

    /**
     * One velocity step from the current velocity {@code cur} toward the desired {@code want}: the heading turns by at
     * most {@code turnDegrees x ticks}, the speed changes by at most {@link #MAX_ACCEL} x ticks and the vector by at
     * most the same amount per component length. Writes into {@code out} (may be the same array as {@code cur}).
     */
    public static void velocityStep(double[] cur, double[] want, float turnDegrees, int ticks, double[] out) {
        int t = Math.max(1, ticks);
        double cx = finite(cur[0], 0), cy = finite(cur[1], 0), cz = finite(cur[2], 0);
        double wx = finite(want[0], 0), wy = finite(want[1], 0), wz = finite(want[2], 0);
        double cs = Math.sqrt(cx * cx + cy * cy + cz * cz), ws = Math.sqrt(wx * wx + wy * wy + wz * wz);
        double tx, ty, tz;
        if (cs < 0.01 || ws < 1.0e-6) {
            tx = wx;
            ty = wy;
            tz = wz;
        } else {
            double ux = cx / cs, uy = cy / cs, uz = cz / cs;
            double vx = wx / ws, vy = wy / ws, vz = wz / ws;
            double dot = Math.max(-1.0, Math.min(1.0, ux * vx + uy * vy + uz * vz));
            double angle = Math.acos(dot);
            double max = Math.toRadians(Math.max(0f, turnDegrees)) * t;
            double rx = vx, ry = vy, rz = vz;
            if (angle > max) {
                // Rotate u toward v by max inside their common plane (Rodrigues without allocating).
                double px = vx - ux * dot, py = vy - uy * dot, pz = vz - uz * dot;
                double pl = Math.sqrt(px * px + py * py + pz * pz);
                if (pl < 1.0e-9) {
                    // Exactly opposite: turn in the horizontal plane (fish turn round sideways, not over the top).
                    px = -uz;
                    py = 0;
                    pz = ux;
                    pl = Math.sqrt(px * px + pz * pz);
                    if (pl < 1.0e-9) {
                        px = 1;
                        pl = 1;
                    }
                }
                px /= pl;
                py /= pl;
                pz /= pl;
                double cos = Math.cos(max), sin = Math.sin(max);
                rx = ux * cos + px * sin;
                ry = uy * cos + py * sin;
                rz = uz * cos + pz * sin;
            }
            double speed = Locomotion.approach(cs, ws, MAX_ACCEL * t, MAX_ACCEL * t);
            tx = rx * speed;
            ty = ry * speed;
            tz = rz * speed;
        }
        double ex = tx - cx, ey = ty - cy, ez = tz - cz;
        double el = Math.sqrt(ex * ex + ey * ey + ez * ez), cap = MAX_ACCEL * 2 * t;
        if (el > cap) {
            ex = ex / el * cap;
            ey = ey / el * cap;
            ez = ez / el * cap;
        }
        out[0] = cx + ex;
        out[1] = cy + ey;
        out[2] = cz + ez;
    }

    /**
     * Shared wander heading as a unit vector: a slow sum of two sines in yaw and a small one in pitch, derived only
     * from the school's seed and the game time. Every member of a school uses its leader's seed, so they all get the
     * same heading at the same tick and the school turns together without any communication. At most about
     * 2.5 degrees of heading change per tick.
     */
    public static void wander(long seed, long tick, double[] out) {
        double base = Math.floorMod(mix(seed), 3600L) / 10.0;
        double p1 = 900 + Math.floorMod(mix(seed + 1), 600L);
        double p2 = 300 + Math.floorMod(mix(seed + 2), 200L);
        double p3 = 400 + Math.floorMod(mix(seed + 3), 300L);
        double f1 = Math.floorMod(mix(seed + 4), 628L) / 100.0;
        double f2 = Math.floorMod(mix(seed + 5), 628L) / 100.0;
        double f3 = Math.floorMod(mix(seed + 6), 628L) / 100.0;
        double yaw = Math.toRadians(base + 140.0 * Math.sin(tick * 2 * Math.PI / p1 + f1)
                + 60.0 * Math.sin(tick * 2 * Math.PI / p2 + f2));
        double pitch = Math.toRadians(12.0 * Math.sin(tick * 2 * Math.PI / p3 + f3));
        double c = Math.cos(pitch);
        // Minecraft yaw convention: 0 = +z (south), 90 = -x (west).
        out[0] = -Math.sin(yaw) * c;
        out[1] = Math.sin(pitch);
        out[2] = Math.cos(yaw) * c;
    }

    /**
     * Directions of the five probes for a heading (yaw/pitch in degrees, Minecraft convention), as unit vectors
     * written into {@code out} as 15 numbers: forward, left, right, up, down.
     */
    public static void probeDirections(float yawDegrees, float pitchDegrees, double[] out) {
        double pitch = Math.max(-45.0, Math.min(45.0, pitchDegrees));
        direction(yawDegrees, pitch, out, 0);
        direction(yawDegrees - PROBE_SIDE_DEGREES, pitch, out, 3);
        direction(yawDegrees + PROBE_SIDE_DEGREES, pitch, out, 6);
        direction(yawDegrees, Math.min(80.0, pitch + PROBE_PITCH_DEGREES), out, 9);
        direction(yawDegrees, Math.max(-80.0, pitch - PROBE_PITCH_DEGREES), out, 12);
    }

    /** Unit vector for yaw and pitch in degrees (pitch positive = up), written at {@code offset}. */
    public static void direction(double yawDegrees, double pitchDegrees, double[] out, int offset) {
        double yaw = Math.toRadians(yawDegrees), pitch = Math.toRadians(pitchDegrees);
        double c = Math.cos(pitch);
        out[offset] = -Math.sin(yaw) * c;
        out[offset + 1] = Math.sin(pitch);
        out[offset + 2] = Math.cos(yaw) * c;
    }

    /**
     * Avoidance vector from the blocked probes ({@code blocked} = bit mask of {@link #FORWARD} .. {@link #DOWN},
     * directions from {@link #probeDirections}): every blocked probe pushes back along itself; when the way ahead is
     * blocked the first free probe (preferred side, other side, then down or up as the depth suggests) pulls, and with
     * everything blocked the fish turns back. Returns the number of the probe chosen as the way out (0..4), -1 when
     * the forward probe is free, 5 for "turn back".
     */
    public static int avoidance(int blocked, double[] dirs, boolean preferLeft, boolean preferDown, double[] out) {
        out[0] = out[1] = out[2] = 0;
        int mask = blocked & ALL_PROBES;
        if (mask == 0) return -1;
        for (int i = 0; i < PROBES; i++) {
            if ((mask & (1 << i)) == 0) continue;
            double w = i == 0 ? 1.0 : 0.6;
            out[0] -= dirs[i * 3] * w;
            out[1] -= dirs[i * 3 + 1] * w;
            out[2] -= dirs[i * 3 + 2] * w;
        }
        if ((mask & FORWARD) == 0) {
            normalise(out);
            return -1;
        }
        int first = preferLeft ? 1 : 2, second = preferLeft ? 2 : 1;
        int third = preferDown ? 4 : 3, fourth = preferDown ? 3 : 4;
        int[] order = {first, second, third, fourth};
        for (int i : order) {
            if ((mask & (1 << i)) != 0) continue;
            out[0] += dirs[i * 3] * 1.5;
            out[1] += dirs[i * 3 + 1] * 1.5;
            out[2] += dirs[i * 3 + 2] * 1.5;
            normalise(out);
            return i;
        }
        out[0] = -dirs[0];
        out[1] = 0;
        out[2] = -dirs[2];
        normalise(out);
        return 5;
    }

    /**
     * Vertical preference from three block checks around the fish: no water one block above (surface right there)
     * pushes down hard, no water two above pushes down gently, no water below (bottom) pushes up gently. A one-block
     * deep layer gives no push either way.
     */
    public static double depthBias(boolean waterAbove1, boolean waterAbove2, boolean waterBelow1) {
        if (!waterAbove1 && !waterBelow1) return 0.0;
        if (!waterAbove1) return -0.8;
        double bias = waterAbove2 ? 0.0 : -0.35;
        if (!waterBelow1) bias += 0.35;
        return bias;
    }

    /** Whether something at this distance counts as a threat worth scattering from. */
    public static boolean threatened(boolean predator, double distance, double approachPerTick) {
        if (!(distance >= 0) || !Double.isFinite(distance)) return false;
        if (predator) return distance <= PREDATOR_RADIUS;
        if (distance <= PLAYER_CLOSE) return true;
        return distance <= PLAYER_WATCH && approachPerTick >= APPROACH_SPEED;
    }

    /**
     * Scatter direction (unit vector into {@code out}): away from the threat, mostly level, split sideways by the
     * fish's side of the line from the threat through the school centre (the "fountain" split). A fish right on the
     * line picks its side from the seed. Returns the side used (+1 or -1).
     */
    public static int scatter(double px, double py, double pz, double tx, double ty, double tz,
                              double cx, double cy, double cz, long seed, double[] out) {
        double ax = px - tx, ay = (py - ty) * 0.5, az = pz - tz;
        double al = Math.sqrt(ax * ax + ay * ay + az * az);
        if (!(al > 1.0e-6)) {
            ax = (seed & 2L) == 0 ? 1 : -1;
            ay = 0;
            az = 0;
            al = 1;
        }
        ax /= al;
        ay /= al;
        az /= al;
        double lx = -az, lz = ax;
        double ll = Math.sqrt(lx * lx + lz * lz);
        int side;
        if (ll < 1.0e-6) {
            lx = 1;
            lz = 0;
            ll = 1;
        }
        lx /= ll;
        lz /= ll;
        double off = (px - cx) * lx + (pz - cz) * lz;
        side = off > 0.2 ? 1 : off < -0.2 ? -1 : ((seed & 1L) == 0 ? 1 : -1);
        out[0] = ax + lx * side * 0.8;
        out[1] = ay;
        out[2] = az + lz * side * 0.8;
        normalise(out);
        return side;
    }

    /**
     * Indices of the {@code k} nearest candidates by squared distance ({@code d2}), nearest first, into {@code out}.
     * Partial selection, O(count x k), no allocation. Returns how many were written. NaN distances are skipped.
     */
    public static int nearest(double[] d2, int count, int k, int[] out) {
        int n = Math.max(0, Math.min(count, d2.length));
        int want = Math.max(0, Math.min(k, out.length));
        int written = 0;
        for (int i = 0; i < n; i++) {
            double d = d2[i];
            if (!(d >= 0)) continue;
            if (written < want) {
                int j = written++;
                while (j > 0 && d2[out[j - 1]] > d) {
                    out[j] = out[j - 1];
                    j--;
                }
                out[j] = i;
            } else if (want > 0 && d < d2[out[want - 1]]) {
                int j = want - 1;
                while (j > 0 && d2[out[j - 1]] > d) {
                    out[j] = out[j - 1];
                    j--;
                }
                out[j] = i;
            }
        }
        return written;
    }

    /**
     * Streaming k-nearest: offers one candidate ({@code item} at squared distance {@code d2}) to the sorted best list
     * ({@code best}/{@code payload}, nearest first, {@code count} filled). Returns the new count. Used while the world
     * iterates the query box, so the result does not depend on the iteration order (entity storage visits the
     * lowest x first, which made a "first 24" cap see only the western half of a dense school). No allocation.
     */
    public static int offerNearest(double[] best, Object[] payload, int count, int k, double d2, Object item) {
        int want = Math.max(0, Math.min(k, Math.min(best.length, payload.length)));
        int n = Math.max(0, Math.min(count, want));
        if (!(d2 >= 0) || want == 0) return n;
        int j;
        if (n < want) {
            j = n++;
        } else if (d2 < best[want - 1]) {
            j = want - 1;
        } else {
            return n;
        }
        while (j > 0 && best[j - 1] > d2) {
            best[j] = best[j - 1];
            payload[j] = payload[j - 1];
            j--;
        }
        best[j] = d2;
        payload[j] = item;
        return n;
    }

    /** Wider-search candidates considered per scan on average; past this the scan samples (see {@link #scanTakes}). */
    public static final int SCAN_FULL = 64;

    /** Sampling rate for this scan from the number of candidates the previous scan of the same fish met. */
    public static double scanRate(int lastScanned) {
        return lastScanned <= SCAN_FULL ? 1.0 : (double) SCAN_FULL / lastScanned;
    }

    /**
     * Whether a candidate of a neighbour scan is considered. Everything within the social radius always is (close
     * neighbours and separation must never be dropped). Farther candidates are sampled at {@code rate} by a hash of
     * the candidate and the tick, which does not depend on the order the world visits entities in, so a crowded box
     * is thinned evenly in every direction (a "first N" cap only saw the western, lowest-x part).
     */
    public static boolean scanTakes(double d2, double alwaysD2, long candidateId, long tick, double rate) {
        if (!(d2 >= 0)) return false;
        if (d2 <= alwaysD2 || rate >= 1.0) return true;
        long h = candidateId * 0x9E3779B97F4A7C15L + tick * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53 < rate;
    }

    /** Mean distance of the points to their centroid (school spread); 0 for fewer than two points. */
    public static double spread(double[] xs, double[] ys, double[] zs, int count) {
        int n = Math.max(0, Math.min(count, Math.min(xs.length, Math.min(ys.length, zs.length))));
        if (n < 2) return 0.0;
        double cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < n; i++) {
            cx += xs[i];
            cy += ys[i];
            cz += zs[i];
        }
        cx /= n;
        cy /= n;
        cz /= n;
        double sum = 0;
        for (int i = 0; i < n; i++) {
            double dx = xs[i] - cx, dy = ys[i] - cy, dz = zs[i] - cz;
            sum += Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        return sum / n;
    }

    /**
     * How far a fish looks for others of its kind: twice the social radius for schooling fish, so a fish that was
     * split off (by a scatter, a wall or vanilla leader changes) still sees the school and swims back; the nearest
     * {@link #MAX_NEIGHBOURS} are used either way. Solitary species only care about their personal space.
     */
    public static double searchRadius(Species s) {
        return searchRadius(s, false);
    }

    /** While regrouping after a scatter the search reaches further still, so split halves find each other again. */
    public static double searchRadius(Species s, boolean regrouping) {
        if (s.solitary) return s.radius;
        return s.radius * (regrouping ? REGROUP_SEARCH_FACTOR : 2.0);
    }

    /** Vanilla's per-tick water current push on a non-player entity (normalized flow times 0.014). */
    public static final double CURRENT_PUSH = 0.014;
    /** Share of its velocity a fish keeps per tick in water (vanilla fish travel). */
    public static final double WATER_DRAG = 0.9;

    /**
     * The current push for a raw fluid flow vector, as vanilla applies it to mobs: normalized, times
     * {@link #CURRENT_PUSH}; zero for still water (or a non-finite flow). Written into {@code out} as x, y, z.
     */
    public static void currentPush(double fx, double fy, double fz, double[] out) {
        double len = Math.sqrt(fx * fx + fy * fy + fz * fz);
        if (!(len > 1.0e-6) || !Double.isFinite(len)) {
            out[0] = out[1] = out[2] = 0;
            return;
        }
        out[0] = fx / len * CURRENT_PUSH;
        out[1] = fy / len * CURRENT_PUSH;
        out[2] = fz / len * CURRENT_PUSH;
    }

    /**
     * Advances the drift the water gives a steered fish by {@code ticks}: each tick it loses the water drag and gains
     * the push, exactly as the push accumulates on a free vanilla fish (terminal speed push / 0.1, about 0.14 b/t).
     * The steering adds its own command on top of this drift instead of overwriting the fluid push.
     */
    public static void carry(double[] drift, double[] push, int ticks) {
        for (int t = 0; t < Math.max(1, Math.min(ticks, 40)); t++) {
            for (int i = 0; i < 3; i++) {
                double d = drift[i] * WATER_DRAG + push[i];
                drift[i] = Double.isFinite(d) ? d : 0.0;
            }
        }
    }

    /** Blocks probed from the fish's block in each of the four horizontal directions to measure its free water. */
    public static final int CONFINE_PROBE = 4;

    /**
     * Whether the water around a fish is too small to school in (tank, aquarium, garden pool), from the free water
     * extent along x and along z through the fish's block (1 plus the water blocks found on both sides, each side
     * at most {@link #CONFINE_PROBE}). Schooling there means every probe hits glass and the fish never rests, so the
     * goal yields to vanilla idling. Enter when one side is at most 2 wide or both at most 4; leave only once the
     * water is clearly open (narrow side at least 4 and long side at least 6), so a fish at the edge of a pool does
     * not flip between the two every refresh.
     */
    public static boolean confined(int extentX, int extentZ, boolean wasConfined) {
        int narrow = Math.min(extentX, extentZ), wide = Math.max(extentX, extentZ);
        if (wasConfined) return !(narrow >= 4 && wide >= 6);
        return narrow <= 2 || wide <= 4;
    }

    /** Ticks between thinks (neighbour query, probes, threat check) per tier; 0 = this tier is left to vanilla. */
    public static int thinkInterval(Locomotion.Tier tier) {
        return thinkInterval(tier, DEFAULT_THINK_TICKS);
    }

    /** Default ACTIVE think interval (balanced profile); see {@link PerformanceTuning}. */
    public static final int DEFAULT_THINK_TICKS = 5;

    /** As {@link #thinkInterval(Locomotion.Tier)} with the ACTIVE interval given; NEAR thinks half as often. */
    public static int thinkInterval(Locomotion.Tier tier, int activeTicks) {
        if (tier == null) return 0;
        int active = Math.max(1, activeTicks);
        return switch (tier) {
            case ACTIVE -> active;
            case NEAR -> active * 2;
            case FAR -> 0;
        };
    }

    /** Ticks between steering steps per tier (velocity is only touched on these ticks). */
    public static int steerInterval(Locomotion.Tier tier) {
        return tier == Locomotion.Tier.ACTIVE ? 1 : 2;
    }

    /** Facing yaw (degrees, Minecraft convention) for a horizontal velocity; {@code fallback} when nearly still. */
    public static float yawOf(double vx, double vz, float fallback) {
        if (vx * vx + vz * vz < 1.0e-6) return fallback;
        return (float) (Math.toDegrees(Math.atan2(vz, vx)) - 90.0);
    }

    /** Pitch (degrees, positive = up) of a velocity; 0 when nearly still. */
    public static float pitchOf(double vx, double vy, double vz) {
        double h = Math.sqrt(vx * vx + vz * vz);
        if (h * h + vy * vy < 1.0e-6) return 0f;
        return (float) Math.toDegrees(Math.atan2(vy, h));
    }

    private static void normalise(double[] v) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (l > 1.0e-9) {
            v[0] /= l;
            v[1] /= l;
            v[2] /= l;
        } else {
            v[0] = v[1] = v[2] = 0;
        }
    }

    private static double finite(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
    }

    // SplitMix64 finalizer.
    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
