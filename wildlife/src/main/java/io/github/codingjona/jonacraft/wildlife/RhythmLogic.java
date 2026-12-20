package io.github.codingjona.jonacraft.wildlife;

/**
 * Daily rhythm: how strongly an animal wants to sleep at a time of day, which herd member keeps watch while the
 * others sleep, when a noise wakes a sleeper, and how rarely a sleeper thinks. Pure.
 *
 * <p>The drive (0..1) adds to the rest utility in {@link UtilitySelector}, so fatigue and time of day together
 * decide; a frightened, hungry or thirsty animal still gets up. Times are the vanilla day clock (0 = sunrise,
 * 6000 = noon, 12000 = sunset, 18000 = midnight).
 */
public final class RhythmLogic {
    public enum Pattern {
        /** Deer: active at dawn and dusk, dozing around midday, deep sleep in the middle of the night. */
        CREPUSCULAR,
        /** Wild wolves: rest through the day, lightly at night, hunt and roam at dusk and dawn. */
        DAY_RESTING,
        /** Farm animals: sleep at night in place. */
        NIGHT_SLEEPING
    }

    /** Drive at or above which resting counts as sleep (lowest decision rate, sentinel duty). */
    public static final float SLEEP_DRIVE = 0.3f;
    /** A sentinel watch lasts this long, then the next herd member takes over (about 2 real minutes). */
    public static final long SENTINEL_TICKS = 2400;
    public static final float WAKE_LOUDNESS = 0.15f;
    public static final float SENTINEL_WAKE_LOUDNESS = 0.08f;
    /** A noise this loud makes a sleeper bolt, not just wake. */
    public static final float STARTLE_LOUDNESS = 0.5f;
    /** Sleepers think at most this often; a cheap wake check runs every {@link #WAKE_CHECK_TICKS}. */
    public static final int SLEEP_DECISION_TICKS = 80;
    public static final int WAKE_CHECK_TICKS = 10;
    /** After being woken an animal stays awake at least this long. */
    public static final long WAKE_HOLD_TICKS = 600;
    /** Most herd members a sentinel choice considers (the herd box rarely holds more). */
    public static final int MAX_WATCH_MEMBERS = 8;

    private RhythmLogic() {}

    public static float sleepDrive(Pattern pattern, long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        if (pattern == null) return 0f;
        return switch (pattern) {
            // Midday doze 0.5 (full 4500-7500), deep night 1.0 (full 14500-21500); dawn and dusk awake.
            case CREPUSCULAR -> Math.max(0.5f * bump(t, 3500, 4500, 7500, 8500), bump(t, 13500, 14500, 21500, 22500));
            // Day rest 0.6 (full 2000-10000), light night rest 0.25 (full 15000-21000).
            case DAY_RESTING -> Math.max(0.6f * bump(t, 1000, 2000, 10000, 11000), 0.25f * bump(t, 14000, 15000, 21000, 22000));
            case NIGHT_SLEEPING -> bump(t, 12500, 13000, 23000, 23500);
        };
    }

    // 0 before start, ramps to 1 at full, 1 until end, ramps to 0 at stop.
    private static float bump(long t, long start, long full, long end, long stop) {
        if (t <= start || t >= stop) return 0f;
        if (t < full) return (t - start) / (float) (full - start);
        if (t <= end) return 1f;
        return (stop - t) / (float) (stop - end);
    }

    /**
     * Index of the sentinel among {@code n} watch candidates (adult herd members, the asking animal included), or
     * -1 for fewer than two. Rendezvous choice: every candidate gets a score from its seed and the watch slot, the
     * highest keeps watch. Every member computes the same answer from the same set in any order; a member joining or
     * leaving only changes the watch when it is (or would be) the sentinel itself; the watch rotates every
     * {@link #SENTINEL_TICKS}.
     */
    public static int sentinel(long[] seeds, int n, long gameTime) {
        int count = Math.max(0, Math.min(n, seeds == null ? 0 : seeds.length));
        if (count < 2) return -1;
        long slot = Math.floorDiv(gameTime, SENTINEL_TICKS);
        int best = -1;
        long bestScore = 0;
        for (int i = 0; i < count; i++) {
            long score = mix(seeds[i] ^ mix(slot * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L));
            if (best < 0 || Long.compareUnsigned(score, bestScore) > 0
                    || (score == bestScore && Long.compareUnsigned(seeds[i], seeds[best]) < 0)) {
                best = i;
                bestScore = score;
            }
        }
        return best;
    }

    /** Largest candidate set one sentinel choice looks at (sorted by id; the herd box rarely holds that many). */
    public static final int MAX_WATCH_CANDIDATES = 64;

    /** Number of watch groups for {@code n} adult candidates: one up to 8, else {@code ceil(n / 8)}. */
    public static int watchGroups(int n) {
        return n <= MAX_WATCH_MEMBERS ? 1 : (n + MAX_WATCH_MEMBERS - 1) / MAX_WATCH_MEMBERS;
    }

    /** Group of the candidate at {@code rank} (0-based, ids sorted): contiguous, sizes differ by at most one. */
    public static int watchGroup(int rank, int n) {
        if (n <= 0 || rank < 0) return 0;
        return (int) ((long) Math.min(rank, n - 1) * watchGroups(n) / n);
    }

    /**
     * Whether the candidate at {@code rank} keeps watch. Every member of a herd calls this with the same
     * id-sorted seeds, so all agree: the candidates are split into groups of at most {@link #MAX_WATCH_MEMBERS}
     * (by sorted order), and each group of two or more has exactly one sentinel ({@link #sentinel}).
     */
    public static boolean keepsWatch(long[] sortedSeeds, int n, int rank, long gameTime) {
        int count = Math.max(0, Math.min(Math.min(n, MAX_WATCH_CANDIDATES), sortedSeeds == null ? 0 : sortedSeeds.length));
        if (rank < 0 || rank >= count) return false;
        int group = watchGroup(rank, count);
        int start = rank;
        while (start > 0 && watchGroup(start - 1, count) == group) start--;
        int end = rank;
        while (end + 1 < count && watchGroup(end + 1, count) == group) end++;
        long[] members = java.util.Arrays.copyOfRange(sortedSeeds, start, end + 1);
        return sentinel(members, members.length, gameTime) == rank - start;
    }

    /** Longest extra lie after the end of the sleep window, individual per animal (15 s). */
    public static final long WAKE_MARGIN_MAX_TICKS = 300;
    /** At or above this fatigue an animal keeps lying after its window has ended. */
    public static final float EXHAUSTED_FATIGUE = 0.5f;

    /** Individual wake margin 0..{@link #WAKE_MARGIN_MAX_TICKS}, so a herd does not spring up in the same tick. */
    public static long wakeMargin(long seed) {
        return Math.floorMod(seed >>> 7, WAKE_MARGIN_MAX_TICKS + 1);
    }

    /**
     * Whether a sleeper that lay down inside its window rises now: the window (sleep drive at or above
     * {@link #SLEEP_DRIVE}) ended at least {@code margin} ticks ago, and it is not exhausted. For deer that is
     * after 22200 (night) or 7900 (midday doze) plus the margin, i.e. by 22500 and 8200 at the latest.
     */
    public static boolean wakesAtWindowEnd(Pattern pattern, long dayTime, long margin, float fatigue) {
        long m = Math.max(0L, Math.min(margin, WAKE_MARGIN_MAX_TICKS));
        boolean over = sleepDrive(pattern, dayTime) < SLEEP_DRIVE && sleepDrive(pattern, dayTime - m) < SLEEP_DRIVE;
        return over && !(fatigue >= EXHAUSTED_FATIGUE);
    }

    public static float wakeLoudness(boolean sentinel) {
        return sentinel ? SENTINEL_WAKE_LOUDNESS : WAKE_LOUDNESS;
    }

    /** Decision interval: the tier's while awake, at least {@link #SLEEP_DECISION_TICKS} while asleep. */
    public static int decisionInterval(int tierInterval, boolean asleep) {
        int base = Math.max(1, tierInterval);
        return asleep ? Math.max(base, SLEEP_DECISION_TICKS) : base;
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
