package io.github.codingjona.jonacraft.atmosphere.logic;

/**
 * Which moving-water cells are heard, and how loud: a fixed number of voice slots, each a looping positional
 * sound anchored to one cell of the {@link StreamField}.
 * <p>
 * Every {@link #SELECT_INTERVAL_TICKS} ticks the cells are scored by strength x linear distance gain (the same
 * curve the engine applies), a cell that is already heard gets a bonus so voices do not flap between two equal
 * cells, and the best are chosen greedily: at most {@link #MAX_BABBLE} babble and {@link #MAX_RUSH} rush voices,
 * {@link #MAX_VOICES} in all, two voices of the same kind at least {@link #MIN_SEPARATION} blocks apart. A slot
 * keeps its cell until it has faded out; then it may take a new one. Levels move at most
 * {@link #RISE_PER_TICK} up and {@link #FALL_PER_TICK} down per tick and only rise while the client holds a
 * sound instance for the slot, so nothing starts or stops abruptly. Pure Java, no allocation after construction.
 */
public final class StreamVoices {
    public static final int MAX_VOICES = 4;
    public static final int MAX_BABBLE = 3;
    public static final int MAX_RUSH = 2;
    public static final int SELECT_INTERVAL_TICKS = 10;
    public static final double MIN_SEPARATION = 6.0;
    public static final double HOLD_BONUS = 1.3;
    /** Cells scoring below this are not worth a voice (for example a single step more than about 14.7 blocks away). */
    public static final double MIN_SCORE = 0.04;
    /** Sum of all voice targets is scaled down to this, so many streams around do not add up to a roar. */
    public static final double MAX_TOTAL_TARGET = 1.6;
    /** Fade-in over 1.5 s, fade-out over 1 s at the most. */
    public static final float RISE_PER_TICK = 1.0f / 30.0f;
    public static final float FALL_PER_TICK = 1.0f / 20.0f;
    /** Anchor movement towards the cell's centre of moving water, blocks per tick. */
    public static final double GLIDE_PER_TICK = 0.25;

    private final boolean[] assigned = new boolean[MAX_VOICES];
    private final long[] key = new long[MAX_VOICES];
    private final StreamField.Kind[] kind = new StreamField.Kind[MAX_VOICES];
    private final double[] x = new double[MAX_VOICES];
    private final double[] y = new double[MAX_VOICES];
    private final double[] z = new double[MAX_VOICES];
    private final float[] level = new float[MAX_VOICES];
    private final float[] target = new float[MAX_VOICES];
    private final int[] candidates = new int[StreamField.MAX_CELLS];
    private final double[] scores = new double[StreamField.MAX_CELLS];
    private final int[] chosen = new int[MAX_VOICES];

    /**
     * Chooses the cells to be heard and sets the slots' targets; assigns new cells only to slots that are free
     * and for which the client holds no instance ({@code engineHeld[slot]} false).
     */
    public void select(StreamField field, double lx, double ly, double lz, boolean[] engineHeld) {
        select(field, lx, ly, lz, engineHeld, null);
    }

    /**
     * As above; {@code startable[slot]} (may be null: all true) tells which free slots could start an instance
     * right now. New cells go to those first, so a new voice does not wait out a slot's retry delay while another
     * slot is ready.
     */
    public void select(StreamField field, double lx, double ly, double lz, boolean[] engineHeld, boolean[] startable) {
        int count = 0;
        for (int i = 0; i < StreamField.MAX_CELLS; i++) {
            if (!field.used(i)) continue;
            double amount = field.amount(i);
            if (!(amount > 0)) continue;
            double score = amount * StreamField.distanceGain(distance(field, i, lx, ly, lz), field.kind(i).range());
            if (slotOf(field.key(i)) >= 0) score *= HOLD_BONUS;
            if (!(score >= MIN_SCORE)) continue;
            candidates[count] = i;
            scores[count] = score;
            count++;
        }
        int picked = 0;
        int babble = 0;
        int rush = 0;
        while (picked < MAX_VOICES) {
            int best = -1;
            for (int c = 0; c < count; c++) {
                if (scores[c] < 0) continue;
                int cell = candidates[c];
                boolean isRush = field.kind(cell) == StreamField.Kind.RUSH;
                if (isRush ? rush >= MAX_RUSH : babble >= MAX_BABBLE) continue;
                if (tooClose(field, cell, picked)) continue;
                if (best < 0 || scores[c] > scores[best]) best = c;
            }
            if (best < 0) break;
            int cell = candidates[best];
            chosen[picked++] = cell;
            if (field.kind(cell) == StreamField.Kind.RUSH) rush++; else babble++;
            scores[best] = -1.0;
        }
        double total = 0.0;
        for (int p = 0; p < picked; p++) total += field.amount(chosen[p]);
        double scale = total > MAX_TOTAL_TARGET ? MAX_TOTAL_TARGET / total : 1.0;
        for (int slot = 0; slot < MAX_VOICES; slot++) {
            if (!assigned[slot]) continue;
            int cell = chosenCell(field, picked, key[slot]);
            target[slot] = cell < 0 ? 0.0f : (float) Math.min(1.0, field.amount(cell) * scale);
        }
        for (int p = 0; p < picked; p++) {
            int cell = chosen[p];
            if (slotOf(field.key(cell)) >= 0) continue;
            int slot = freeSlot(engineHeld, startable);
            if (slot < 0) break;
            assigned[slot] = true;
            key[slot] = field.key(cell);
            kind[slot] = field.kind(cell);
            x[slot] = field.x(cell);
            y[slot] = field.y(cell);
            z[slot] = field.z(cell);
            level[slot] = 0.0f;
            target[slot] = (float) Math.min(1.0, field.amount(cell) * scale);
        }
    }

    /**
     * Advances fades and anchors by one tick. A slot whose cell vanished from the field fades out; a slot that has
     * faded out completely is freed. Levels only rise while {@code engineHeld[slot]}. Pins the voiced cells in
     * the field so a newcomer never evicts them.
     */
    public void tick(StreamField field, boolean[] engineHeld) {
        field.clearPins();
        for (int slot = 0; slot < MAX_VOICES; slot++) {
            if (assigned[slot]) field.pin(key[slot]);
        }
        for (int slot = 0; slot < MAX_VOICES; slot++) {
            if (!assigned[slot]) continue;
            int cell = field.find(key[slot]);
            if (cell < 0) {
                target[slot] = 0.0f;
            } else {
                x[slot] = glide(x[slot], field.x(cell));
                y[slot] = glide(y[slot], field.y(cell));
                z[slot] = glide(z[slot], field.z(cell));
            }
            float delta = target[slot] - level[slot];
            if (!engineHeld[slot] && delta > 0) delta = 0.0f;
            level[slot] = Math.max(0.0f, Math.min(1.0f, level[slot] + Math.max(-FALL_PER_TICK, Math.min(RISE_PER_TICK, delta))));
            if (level[slot] <= 0.0f && target[slot] <= 0.0f) assigned[slot] = false;
        }
    }

    /** Everything silent and free at once (switch off, level unloaded). */
    public void reset() {
        for (int slot = 0; slot < MAX_VOICES; slot++) {
            assigned[slot] = false;
            level[slot] = 0.0f;
            target[slot] = 0.0f;
        }
    }

    /** True while the slot has a cell: its sound instance should exist. */
    public boolean audible(int slot) { return assigned[slot]; }
    public StreamField.Kind kind(int slot) { return kind[slot]; }
    public float level(int slot) { return level[slot]; }
    public float target(int slot) { return target[slot]; }
    public long cellKey(int slot) { return key[slot]; }
    public double x(int slot) { return x[slot]; }
    public double y(int slot) { return y[slot]; }
    public double z(int slot) { return z[slot]; }

    public int activeCount() {
        int count = 0;
        for (boolean a : assigned) if (a) count++;
        return count;
    }

    private static double glide(double from, double to) {
        double delta = to - from;
        return from + Math.max(-GLIDE_PER_TICK, Math.min(GLIDE_PER_TICK, delta));
    }

    private static double distance(StreamField field, int cell, double lx, double ly, double lz) {
        double dx = field.x(cell) - lx;
        double dy = field.y(cell) - ly;
        double dz = field.z(cell) - lz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private boolean tooClose(StreamField field, int cell, int picked) {
        for (int p = 0; p < picked; p++) {
            int other = chosen[p];
            if (field.kind(other) != field.kind(cell)) continue;
            double dx = field.x(other) - field.x(cell);
            double dy = field.y(other) - field.y(cell);
            double dz = field.z(other) - field.z(cell);
            if (dx * dx + dy * dy + dz * dz < MIN_SEPARATION * MIN_SEPARATION) return true;
        }
        return false;
    }

    private int chosenCell(StreamField field, int picked, long id) {
        for (int p = 0; p < picked; p++) if (field.key(chosen[p]) == id) return chosen[p];
        return -1;
    }

    private int slotOf(long id) {
        for (int slot = 0; slot < MAX_VOICES; slot++) if (assigned[slot] && key[slot] == id) return slot;
        return -1;
    }

    private int freeSlot(boolean[] engineHeld, boolean[] startable) {
        int waiting = -1;
        for (int slot = 0; slot < MAX_VOICES; slot++) {
            if (assigned[slot] || engineHeld[slot]) continue;
            if (startable == null || startable[slot]) return slot;
            if (waiting < 0) waiting = slot;
        }
        return waiting;
    }
}
