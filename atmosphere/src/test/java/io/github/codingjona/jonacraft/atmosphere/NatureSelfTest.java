package io.github.codingjona.jonacraft.atmosphere;

import io.github.codingjona.jonacraft.atmosphere.logic.AtmosphereIds;
import io.github.codingjona.jonacraft.atmosphere.logic.BedLifecycle;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterConfig;
import io.github.codingjona.jonacraft.atmosphere.logic.MeadowLife;
import io.github.codingjona.jonacraft.atmosphere.logic.MountainWind;
import io.github.codingjona.jonacraft.atmosphere.logic.RollingScan;
import io.github.codingjona.jonacraft.atmosphere.logic.ScanBudget;
import io.github.codingjona.jonacraft.atmosphere.logic.SliderLayout;
import io.github.codingjona.jonacraft.atmosphere.logic.SmoothLevel;
import io.github.codingjona.jonacraft.atmosphere.logic.StreamField;
import io.github.codingjona.jonacraft.atmosphere.logic.StreamVoices;
import io.github.codingjona.jonacraft.atmosphere.logic.VolumeGroup;

import java.util.HashSet;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

/**
 * Dependency-free checks of the Highlands nature sounds: rolling scan, scan budget, column walk, stream field,
 * voice selection and fades (with a synthetic world and a walking player), mountain wind curve and smoothing,
 * meadow insects, the new config switches and sliders, numbered lifecycle slots. Run from {@link AtmosphereSelfTest}.
 */
final class NatureSelfTest {
    private static int checks;

    private NatureSelfTest() {}

    /** Runs every check; returns the number of checks passed (throws on the first failure). */
    static int run() {
        checks = 0;
        rollingScan();
        scanBudget();
        columnWalk();
        streamField();
        streamVoices();
        streamSimulation();
        mountainWind();
        smoothLevel();
        meadowLife();
        natureConfig();
        lifecycleSlots();
        screenLayout();
        return checks;
    }

    // ------------------------------------------------------------ rolling scan and budget

    private static void rollingScan() {
        for (int radius : new int[]{1, 2, 7, StreamField.RADIUS, 32}) {
            RollingScan scan = new RollingScan(radius);
            int count = (2 * radius + 1) * (2 * radius + 1);
            equal(count, scan.columnCount());
            for (int pass = 0; pass < 3; pass++) {
                equal(pass, scan.pass());
                Set<Integer> seen = new HashSet<>();
                for (int i = 0; i < count; i++) {
                    int index = scan.next();
                    if (!seen.add(index)) throw new AssertionError("column twice in one pass, radius " + radius);
                    int dx = scan.dx(index);
                    int dz = scan.dz(index);
                    if (Math.abs(dx) > radius || Math.abs(dz) > radius) throw new AssertionError("offset out of range");
                }
                equal(count, seen.size());
            }
            equal(3, scan.pass());
            scan.reset();
            equal(0, scan.pass());
        }
        // Scattered order: the first tenth of a pass already touches all four quadrants and both halves of each axis.
        RollingScan scan = new RollingScan(StreamField.RADIUS);
        int[] quadrant = new int[4];
        for (int i = 0; i < scan.columnCount() / 10; i++) {
            int index = scan.next();
            quadrant[(scan.dx(index) >= 0 ? 1 : 0) + (scan.dz(index) >= 0 ? 2 : 0)]++;
        }
        for (int q : quadrant) check(q > scan.columnCount() / 10 / 8);
        throwsIae(() -> new RollingScan(0));
        throwsIae(() -> new RollingScan(65));
        // Pass length in ticks: the documented 53 ticks (2.6 s) for the shipped constants.
        equal(53, (new RollingScan(StreamField.RADIUS).columnCount() + StreamField.COLUMNS_PER_TICK - 1) / StreamField.COLUMNS_PER_TICK);
    }

    private static void scanBudget() {
        ScanBudget budget = new ScanBudget(StreamField.COLUMNS_PER_TICK, StreamField.LOOKUPS_PER_TICK,
                StreamField.WORST_COLUMN_LOOKUPS);
        check(StreamField.WORST_COLUMN_LOOKUPS * 4 <= StreamField.LOOKUPS_PER_TICK);
        // Cheap columns: the column cap binds.
        budget.begin();
        int columns = 0;
        while (budget.startColumn()) {
            columns++;
            check(budget.lookup());
        }
        equal(StreamField.COLUMNS_PER_TICK, columns);
        // Every column at its worst case: the read cap binds and is never exceeded.
        budget.begin();
        columns = 0;
        while (budget.startColumn()) {
            columns++;
            for (int i = 0; i < StreamField.WORST_COLUMN_LOOKUPS; i++) check(budget.lookup());
        }
        equal(StreamField.LOOKUPS_PER_TICK / StreamField.WORST_COLUMN_LOOKUPS, columns);
        check(budget.lookups() <= StreamField.LOOKUPS_PER_TICK);
        // Reads beyond the cap are refused, not counted.
        ScanBudget tiny = new ScanBudget(1, 3, 3);
        tiny.begin();
        check(tiny.startColumn());
        check(tiny.lookup() && tiny.lookup() && tiny.lookup());
        check(!tiny.lookup());
        equal(3, tiny.lookups());
        check(!tiny.startColumn());
        tiny.begin();
        equal(0, tiny.lookups());
        throwsIae(() -> new ScanBudget(0, 10, 1));
        throwsIae(() -> new ScanBudget(1, 10, 11));
    }

    // ------------------------------------------------------------ column walk

    /** A single column described from its top down: codes per y, everything below the list is solid. */
    private static StreamField.ColumnProbe column(int top, int... codesFromTop) {
        return (x, y, z) -> {
            int i = top - y;
            if (i < 0) return StreamField.COVER;
            return i < codesFromTop.length ? codesFromTop[i] : StreamField.SOLID;
        };
    }

    private static int walk(StreamField field, StreamField.ColumnProbe probe, int top) {
        ScanBudget budget = new ScanBudget(1, StreamField.WORST_COLUMN_LOOKUPS, StreamField.WORST_COLUMN_LOOKUPS);
        budget.begin();
        check(budget.startColumn());
        check(budget.lookup());                       // the heightmap read done by the client
        int moving = field.scanColumn(probe, budget, 0, top, 0);
        check(budget.lookups() <= StreamField.WORST_COLUMN_LOOKUPS);
        return moving;
    }

    private static void columnWalk() {
        int c = StreamField.COVER;
        int s = StreamField.SOLID;
        int w = StreamField.STILL_WATER;
        int m = StreamField.MOVING_WATER;
        StreamField field = new StreamField();
        equal(0, walk(field, column(80, s), 80));                         // dry ground
        equal(0, walk(field, column(80, w, w, s), 80));                   // lake: still water is silent
        equal(1, walk(field, column(80, m, w, s), 80));                   // one stream step
        equal(80, field.lastTop());
        equal(2, walk(field, column(80, m, m, w), 80));
        equal(5, walk(field, column(80, m, m, m, m, m, w), 80));          // small waterfall
        equal(3, walk(field, column(80, c, c, c, c, m, m, m, w), 80));    // canopy over a fall
        equal(76, field.lastTop());
        equal(0, walk(field, column(80, c, c, c, c, c, c, c, m), 80));    // canopy deeper than the skip limit
        equal(1, walk(field, column(80, c, c, c, c, c, c, m, w), 80));    // exactly at the skip limit
        int[] tall = new int[40];
        java.util.Arrays.fill(tall, m);
        equal(StreamField.MAX_FALL_SCAN, walk(field, column(80, tall), 80));
        int[] worst = new int[StreamField.MAX_CANOPY_SKIP + StreamField.MAX_FALL_SCAN + 5];
        java.util.Arrays.fill(worst, m);
        for (int i = 0; i < StreamField.MAX_CANOPY_SKIP; i++) worst[i] = c;
        equal(StreamField.MAX_FALL_SCAN, walk(field, column(80, worst), 80));
        equal(0, walk(field, column(80, w, m, m), 80));                   // still surface over moving water (waterlogged cover)
        // An exhausted budget stops the walk without reading on.
        ScanBudget empty = new ScanBudget(1, 1, 1);
        empty.begin();
        check(empty.lookup());
        int[] reads = {0};
        equal(0, field.scanColumn((x, y, z) -> { reads[0]++; return m; }, empty, 0, 80, 0));
        equal(0, reads[0]);
    }

    // ------------------------------------------------------------ stream field

    private static void streamField() {
        // Curves.
        equal(0.0, StreamField.babbleAmount(0));
        equal(0.0, StreamField.babbleAmount(Double.NaN));
        near(1.0, StreamField.babbleAmount(StreamField.BABBLE_FULL_WEIGHT));
        near(1.0, StreamField.babbleAmount(100));
        near(Math.sqrt(1.0 / 6.0), StreamField.babbleAmount(1));
        double previous = 0;
        for (int w = 1; w <= 8; w++) {
            double a = StreamField.babbleAmount(w);
            check(a >= previous && a > 0 && a <= 1);
            previous = a;
        }
        equal(0.0, StreamField.rushAmount(StreamField.RUSH_MIN_CELLS - 1));
        near(0.3, StreamField.rushAmount(StreamField.RUSH_MIN_CELLS));
        near(1.0, StreamField.rushAmount(StreamField.RUSH_FULL_CELLS));
        near(1.0, StreamField.rushAmount(StreamField.MAX_FALL_SCAN));
        check(StreamField.rushAmount(5) > StreamField.rushAmount(4));
        near(1.0, StreamField.distanceGain(0, 16));
        near(0.5, StreamField.distanceGain(8, 16));
        equal(0.0, StreamField.distanceGain(16, 16));
        equal(0.0, StreamField.distanceGain(40, 16));
        equal(0.0, StreamField.distanceGain(Double.NaN, 16));
        check(StreamField.RUSH_RANGE > StreamField.BABBLE_RANGE && StreamField.BABBLE_RANGE <= StreamField.RADIUS);
        equal(AtmosphereIds.STREAM_BABBLE, StreamField.Kind.BABBLE.soundEvent());
        equal(AtmosphereIds.STREAM_RUSH, StreamField.Kind.RUSH.soundEvent());
        // Keys: distinct for kind and every coordinate, also for negative cells.
        Set<Long> keys = new HashSet<>();
        for (StreamField.Kind kind : StreamField.Kind.values()) {
            for (int x = -3; x <= 3; x++) for (int y = -16; y <= 80; y += 16) for (int z = -3; z <= 3; z++) {
                check(keys.add(StreamField.key(kind, x, y, z)));
            }
        }
        check(keys.add(StreamField.key(StreamField.Kind.BABBLE, 7_000_000, 70, -7_000_000)));

        // Observation: steps babble at the surface, falls rush at the landing, still water nothing.
        StreamField field = new StreamField();
        field.beginTick(0, 70, 0, 0);
        field.observe(1, 64, 1, 0);
        equal(0, field.usedCount());
        field.observe(1, 64, 1, 1);
        field.observe(2, 64, 1, 2);
        equal(1, field.usedCount());
        int babble = field.find(StreamField.key(StreamField.Kind.BABBLE, 0, 16, 0));
        check(babble >= 0 && field.kind(babble) == StreamField.Kind.BABBLE);
        near(StreamField.babbleAmount(StreamField.STEP_WEIGHT + StreamField.DOUBLE_STEP_WEIGHT), field.amount(babble));
        near((1.5 * 1.0 + 2.5 * 1.5) / 2.5, field.x(babble));
        near(64.5, field.y(babble));
        field.observe(9, 70, 9, 6);                                        // lands at y 65
        int rush = field.find(StreamField.key(StreamField.Kind.RUSH, 2, 16, 2));
        check(rush >= 0);
        near(65.5, field.y(rush));
        near(StreamField.rushAmount(6), field.amount(rush));
        field.observe(10, 70, 9, 4);                                        // a lower column in the same cell: max
        near(StreamField.rushAmount(6), field.amount(rush));

        // Passes: values survive the next pass, then expire when not seen again.
        field.beginTick(0, 70, 0, 1);
        field.expire();
        equal(2, field.usedCount());
        near(StreamField.rushAmount(6), field.amount(rush));             // previous pass still counts
        field.observe(9, 67, 9, 3);                                         // weaker now, previous pass still wins
        near(StreamField.rushAmount(6), field.amount(rush));
        field.beginTick(0, 70, 0, 2);
        field.expire();
        equal(1, field.usedCount());                                        // babble cell not seen in pass 1
        check(field.find(StreamField.key(StreamField.Kind.BABBLE, 0, 16, 0)) < 0);
        near(StreamField.rushAmount(3), field.amount(rush));               // 6 was two passes ago
        field.beginTick(0, 70, 0, 4);
        field.expire();
        equal(0, field.usedCount());

        // Full table: the farthest cell gives way; a farther newcomer is dropped.
        StreamField full = new StreamField();
        full.beginTick(0, 64, 0, 0);
        for (int i = 0; i < StreamField.MAX_CELLS; i++) full.observe(4 * i, 64, 0, 1);
        equal(StreamField.MAX_CELLS, full.usedCount());
        long farthest = StreamField.key(StreamField.Kind.BABBLE, StreamField.MAX_CELLS - 1, 16, 0);
        check(full.find(farthest) >= 0);
        full.observe(0, 64, 8, 1);                                           // near: evicts the farthest
        check(full.find(farthest) < 0);
        check(full.find(StreamField.key(StreamField.Kind.BABBLE, 0, 16, 2)) >= 0);
        full.observe(10_000, 64, 0, 1);                                      // far: dropped
        check(full.find(StreamField.key(StreamField.Kind.BABBLE, 2500, 16, 0)) < 0);
        equal(StreamField.MAX_CELLS, full.usedCount());
        full.reset();
        equal(0, full.usedCount());
    }

    // ------------------------------------------------------------ voices

    private static void streamVoices() {
        StreamField field = new StreamField();
        StreamVoices voices = new StreamVoices();
        boolean[] held = new boolean[StreamVoices.MAX_VOICES];
        // A row of babbling cells every 4 blocks along x and two waterfalls, listener at the origin.
        field.beginTick(0, 64, 0, 0);
        for (int x = -40; x <= 40; x += 4) for (int i = 0; i < 6; i++) field.observe(x + (i % 4), 64, i / 4, 1);
        field.observe(3, 70, 6, 6);
        field.observe(-9, 70, 6, 8);
        voices.select(field, 0, 64, 0, held);
        int babble = 0;
        int rush = 0;
        for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) {
            if (!voices.audible(slot)) continue;
            if (voices.kind(slot) == StreamField.Kind.RUSH) rush++; else babble++;
            equal(0.0f, voices.level(slot));
            check(voices.target(slot) > 0 && voices.target(slot) <= 1);
        }
        equal(StreamVoices.MAX_VOICES, babble + rush);
        check(rush == StreamVoices.MAX_RUSH && babble == StreamVoices.MAX_VOICES - StreamVoices.MAX_RUSH);
        // Same-kind voices keep their distance; the sum of targets is capped.
        double total = 0;
        for (int a = 0; a < StreamVoices.MAX_VOICES; a++) {
            total += voices.target(a);
            for (int b = a + 1; b < StreamVoices.MAX_VOICES; b++) {
                if (voices.kind(a) != voices.kind(b)) continue;
                double dx = voices.x(a) - voices.x(b);
                double dz = voices.z(a) - voices.z(b);
                check(Math.sqrt(dx * dx + dz * dz) >= StreamVoices.MIN_SEPARATION - 1e-9);
            }
        }
        check(total <= StreamVoices.MAX_TOTAL_TARGET + 1e-6);
        // Nothing rises without a held instance; with one, it rises by at most RISE_PER_TICK per tick.
        for (int t = 0; t < 10; t++) voices.tick(field, held);
        for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) equal(0.0f, voices.level(slot));
        java.util.Arrays.fill(held, true);
        float[] last = new float[StreamVoices.MAX_VOICES];
        for (int t = 0; t < 60; t++) {
            voices.tick(field, held);
            for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) {
                float level = voices.level(slot);
                check(level - last[slot] <= StreamVoices.RISE_PER_TICK + 1e-6f && level <= voices.target(slot) + 1e-6f);
                last[slot] = level;
            }
        }
        for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) near(voices.target(slot), voices.level(slot));
        // Hysteresis: a slightly stronger new cell does not take over a held one.
        long[] before = keys(voices);
        field.observe(5, 64, -8, 1);
        voices.select(field, 0, 64, 0, held);
        check(java.util.Arrays.equals(before, keys(voices)));
        // Walking away: all targets drop to zero, levels fall gradually, slots free up.
        float loudest = 0.0f;
        for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) loudest = Math.max(loudest, voices.level(slot));
        voices.select(field, 500, 64, 500, held);
        for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) equal(0.0f, voices.target(slot));
        int ticks = 0;
        while (voices.activeCount() > 0 && ticks < 100) {
            float[] was = new float[StreamVoices.MAX_VOICES];
            for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) was[slot] = voices.level(slot);
            voices.tick(field, held);
            for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) {
                check(was[slot] - voices.level(slot) <= StreamVoices.FALL_PER_TICK + 1e-6f);
            }
            ticks++;
        }
        equal(0, voices.activeCount());
        check(ticks >= (int) (loudest / StreamVoices.FALL_PER_TICK) && ticks <= (int) Math.ceil(loudest / StreamVoices.FALL_PER_TICK) + 1);
        // A slot still held by the engine is not reused until it is released.
        StreamVoices busy = new StreamVoices();
        boolean[] allHeld = {true, true, true, true};
        busy.select(field, 0, 64, 0, allHeld);
        equal(0, busy.activeCount());
        busy.reset();
        equal(0, busy.activeCount());
        // A free slot still waiting out its retry delay is used only when no ready slot is free.
        StreamField one = new StreamField();
        one.beginTick(0, 64, 0, 0);
        one.observe(2, 64, 2, 1);
        one.observe(10, 64, 2, 1);
        StreamVoices picky = new StreamVoices();
        boolean[] none = new boolean[StreamVoices.MAX_VOICES];
        picky.select(one, 0, 64, 0, none, new boolean[]{false, false, true, true});
        check(!picky.audible(0) && !picky.audible(1) && picky.audible(2) && picky.audible(3));
        StreamVoices fallback = new StreamVoices();
        fallback.select(one, 0, 64, 0, none, new boolean[]{false, false, false, false});
        check(fallback.audible(0) && fallback.audible(1));
        BedLifecycle retry = new BedLifecycle(2);
        check(retry.canStartAt(0, 0));
        retry.step(0, 0, true, true, false);
        check(!retry.canStartAt(0, 1));
        retry.step(0, 1, false, true, true);
        check(!retry.canStartAt(0, BedLifecycle.RETRY_TICKS - 1) && retry.canStartAt(0, BedLifecycle.RETRY_TICKS));
        // A voiced cell is pinned: a nearer newcomer in a full table evicts another cell, never the voiced one.
        StreamField crowded = new StreamField();
        crowded.beginTick(0, 64, 0, 0);
        crowded.observe(4 * 60, 64, 0, 6);                                 // a far waterfall (rush), x 240, lands at y 59
        for (int i = 0; i < StreamField.MAX_CELLS - 1; i++) crowded.observe(4 * i, 64, 0, 1);
        equal(StreamField.MAX_CELLS, crowded.usedCount());
        StreamVoices anchored = new StreamVoices();
        anchored.select(crowded, 238, 62, 0, none);                       // listener beside the waterfall
        long fall = StreamField.key(StreamField.Kind.RUSH, 60, 14, 0);
        boolean voiced = false;
        for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) voiced |= anchored.audible(slot) && anchored.cellKey(slot) == fall;
        check(voiced);
        anchored.tick(crowded, none);
        check(crowded.pinned(crowded.find(fall)));
        crowded.beginTick(0, 64, 0, 0);                                      // listener walks back to the origin
        crowded.observe(0, 64, 8, 1);                                        // newcomer near the listener
        check(crowded.find(fall) >= 0);                                      // the farthest cell, but voiced: kept
        check(crowded.find(StreamField.key(StreamField.Kind.BABBLE, StreamField.MAX_CELLS - 2, 16, 0)) < 0);
        check(crowded.find(StreamField.key(StreamField.Kind.BABBLE, 0, 16, 2)) >= 0);
        crowded.clearPins();
        check(!crowded.pinned(crowded.find(fall)));
    }

    private static long[] keys(StreamVoices voices) {
        long[] keys = new long[StreamVoices.MAX_VOICES];
        for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) keys[slot] = voices.audible(slot) ? voices.cellKey(slot) : -1;
        return keys;
    }

    /**
     * Synthetic Highlands slope: a stream along z = 0 falling one block every second column, a 7-block waterfall
     * at x = 20, a canopy over x 0..9, a still lake around (-50, 30) and dry ground elsewhere. A player walks the
     * stream, stands at the waterfall and at the lake. Budget, caps, fades and placement are checked every tick.
     */
    private static void streamSimulation() {
        StreamField.ColumnProbe world = NatureSelfTest::worldAt;
        RollingScan scan = new RollingScan(StreamField.RADIUS);
        ScanBudget budget = new ScanBudget(StreamField.COLUMNS_PER_TICK, StreamField.LOOKUPS_PER_TICK,
                StreamField.WORST_COLUMN_LOOKUPS);
        StreamField field = new StreamField();
        StreamVoices voices = new StreamVoices();
        BedLifecycle lifecycle = new BedLifecycle(StreamVoices.MAX_VOICES);
        boolean[] held = new boolean[StreamVoices.MAX_VOICES];
        float[] last = new float[StreamVoices.MAX_VOICES];
        int maxLookups = 0;
        long totalLookups = 0;
        int rushTicksAtFall = 0;
        int voicedTicksAtLake = 0;
        int voicedTicksOnStream = 0;
        int voicedTicksAtFlat = 0;
        int ticks = 14_000;
        for (long now = 0; now < ticks; now++) {
            double px;
            double pz;
            if (now < 4000) {                                   // walk the stream from x -70 to 70 beside it
                px = -70 + now * 140.0 / 4000;
                pz = 3;
            } else if (now < 6000) {                            // stand at the foot of the waterfall
                px = 22;
                pz = 3;
            } else if (now < 9000) {                            // stand by the lake, far from the stream
                px = -50;
                pz = 32;
            } else if (now < 12000) {                           // back on the stream bank under the canopy
                px = 5;
                pz = 2;
            } else {                                             // beside the flat stretch of raised sources
                px = -76;
                pz = 3;
            }
            double py = groundAt((int) Math.floor(px), (int) Math.floor(pz)) + 1.6;
            field.beginTick(px, py, pz, scan.pass());
            budget.begin();
            while (budget.startColumn()) {
                int index = scan.next();
                int x = (int) Math.floor(px) + scan.dx(index);
                int z = (int) Math.floor(pz) + scan.dz(index);
                if (!budget.lookup()) throw new AssertionError("heightmap read refused");
                int moving = field.scanColumn(world, budget, x, topAt(x, z), z);
                if (moving > 0) field.observe(x, field.lastTop(), z, moving);
            }
            if (budget.lookups() > StreamField.LOOKUPS_PER_TICK || budget.columns() > StreamField.COLUMNS_PER_TICK) {
                throw new AssertionError("budget exceeded at " + now);
            }
            maxLookups = Math.max(maxLookups, budget.lookups());
            totalLookups += budget.lookups();
            field.expire();
            if (field.usedCount() > StreamField.MAX_CELLS) throw new AssertionError("cell table");
            if (now % StreamVoices.SELECT_INTERVAL_TICKS == 0) voices.select(field, px, py, pz, held);
            voices.tick(field, held);
            boolean rushLoud = false;
            int active = 0;
            for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) {
                BedLifecycle.Action action = lifecycle.step(slot, now, voices.audible(slot), true, held[slot]);
                if (action == BedLifecycle.Action.START && held[slot]) throw new AssertionError("double start");
                held[slot] = lifecycle.held(slot);
                float level = voices.level(slot);
                if (level < 0 || level > 1 || Math.abs(level - last[slot]) > Math.max(StreamVoices.RISE_PER_TICK, StreamVoices.FALL_PER_TICK) + 1e-6f) {
                    throw new AssertionError("level jump at " + now + " slot " + slot);
                }
                if (level > 0 && !held[slot] && last[slot] < level) throw new AssertionError("rising without instance");
                last[slot] = level;
                if (voices.audible(slot)) {
                    active++;
                    // Voices sit on the stream (z 0 or the waterfall at z 0), never on the lake.
                    if (voices.z(slot) < -0.5 || voices.z(slot) > 2.5) throw new AssertionError("voice off the stream at " + now);
                    if (voices.kind(slot) == StreamField.Kind.RUSH && level > 0.3f) rushLoud = true;
                }
            }
            if (active > StreamVoices.MAX_VOICES) throw new AssertionError("too many voices");
            if (now >= 4400 && now < 6000 && rushLoud) rushTicksAtFall++;
            if (now >= 6400 && now < 9000 && active > 0) voicedTicksAtLake++;
            if (now >= 9400 && now < 12000 && active > 0) voicedTicksOnStream++;
            if (now >= 12400 && active > 0) voicedTicksAtFlat++;
        }
        checks += ticks;
        System.out.printf(java.util.Locale.ROOT, "Stream simulation: %d ticks, reads per tick max %d, mean %.1f; loud rush ticks at the fall %d/1600, voiced ticks at the lake %d, at the flat stretch %d%n",
                ticks, maxLookups, totalLookups / (double) ticks, rushTicksAtFall, voicedTicksAtLake, voicedTicksAtFlat);
        check(maxLookups <= StreamField.LOOKUPS_PER_TICK);
        check(totalLookups / ticks <= StreamField.LOOKUPS_PER_TICK);
        check(rushTicksAtFall > 1500);                        // the waterfall is heard loud and steadily
        equal(0, voicedTicksAtLake);                          // still water stays silent
        check(voicedTicksOnStream > 2500);                    // babble under the canopy
        equal(0, voicedTicksAtFlat);                          // a flat stretch of sources is still water
    }

    // Synthetic terrain written the way terra's MountainStreamFeature writes a stream (StreamColumns.Water):
    // per column, sources from `level` to `source`, then, below a higher upstream neighbour, falling water up to
    // that neighbour's surface with one flowing (level 7) cell on top; a capped column gets a solid ledge there
    // instead. Two blocks wide (z 0 and 1), flowing towards +x.

    private static boolean onStream(int x, int z) {
        return (z == 0 || z == 1) && x >= -80 && x <= 80;
    }

    private static boolean inLake(int x, int z) {
        return (x + 50) * (x + 50) + (z - 32) * (z - 32) <= 64;
    }

    /** Source surface: a flat stretch of raised sources up to x -50, then 1 block down every third column, 7 at x 20. */
    private static int sourceAt(int x) {
        int y = 140 - Math.floorDiv(Math.max(x, -50) + 80, 3);
        return x >= 20 ? y - 6 : y;
    }

    /** Water top: the upstream neighbour's surface where it is higher (step or fall), else the own surface. */
    private static int waterTop(int x) {
        return Math.max(sourceAt(x), sourceAt(x - 1));
    }

    /** One capped column (ledge instead of a step), as terra writes where a raise chain was cut. */
    private static boolean capped(int x) {
        return x == -20;
    }

    private static int groundAt(int x, int z) {
        if (inLake(x, z)) return 120;
        if (onStream(x, z)) return sourceAt(x) - 2;                  // the bed below two source blocks
        int distance = z < 0 ? -z : z - 1;
        return waterTop(x) + 1 + Math.min(3, distance);
    }

    private static boolean canopy(int x, int z) {
        return x >= 0 && x <= 9 && z >= -1 && z <= 2;
    }

    /** y of the block below the MOTION_BLOCKING surface. */
    private static int topAt(int x, int z) {
        int top = onStream(x, z) ? waterTop(x) : inLake(x, z) ? 124 : groundAt(x, z);
        return canopy(x, z) ? top + 4 : top;
    }

    private static int worldAt(int x, int y, int z) {
        if (inLake(x, z)) return y > 124 ? StreamField.COVER : y > 120 ? StreamField.STILL_WATER : StreamField.SOLID;
        if (onStream(x, z)) {
            int source = sourceAt(x);
            int top = waterTop(x);
            if (y > top) return StreamField.COVER;
            if (y > source) return capped(x) ? StreamField.SOLID : StreamField.MOVING_WATER;   // flowing 7 / falling
            return y >= source - 1 ? StreamField.STILL_WATER : StreamField.SOLID;            // sources, then bed
        }
        return y > groundAt(x, z) ? StreamField.COVER : StreamField.SOLID;
    }

    // ------------------------------------------------------------ mountain wind

    private static void mountainWind() {
        // Ring geometry: 16 distinct points, near ring at 12, far ring at 32 (diagonals rounded).
        Set<Long> points = new HashSet<>();
        for (int i = 0; i < MountainWind.RING_POINTS; i++) {
            int dx = MountainWind.ringDx(i);
            int dz = MountainWind.ringDz(i);
            double r = Math.sqrt(dx * dx + dz * dz);
            double expected = i < 8 ? MountainWind.NEAR_RADIUS : MountainWind.FAR_RADIUS;
            check(Math.abs(r - expected) <= 1.0);
            check(points.add(((long) dx << 32) ^ (dz & 0xFFFFFFFFL)));
        }
        // Curve: valleys and low ground silent, ridges and peaks loud, monotonic in height above the surroundings.
        equal(0.0, MountainWind.level(-10, 70, 0, 0, 15, 0, 0, false));
        equal(0.0, MountainWind.level(0, 80, 1, 0, 15, 0, 0, false));
        double peak = MountainWind.level(30, 220, 1, 0, 15, 0, 0, false);
        check(peak > 0.95 && peak <= 1.0);
        double previous = -1;
        for (int relief = -10; relief <= 40; relief += 2) {
            double v = MountainWind.level(relief, 120, 0.8, 0, 15, 0, 0, false);
            check(v >= previous - 1e-12 && v >= 0 && v <= 1);
            previous = v;
        }
        previous = -1;
        for (int y = 60; y <= 260; y += 10) {
            double v = MountainWind.level(0, y, 0.5, 0, 15, 0, 0, false);
            check(v >= previous - 1e-12);
            previous = v;
        }
        // A high plateau alone is windy, but less than a ridge; a hollow up there is calmer than the open plateau.
        double plateau = MountainWind.level(0, 220, 0.5, 0, 15, 0, 0, false);
        check(plateau > 0.3 && plateau < peak);
        check(MountainWind.level(-6, 220, 0.0, 0, 15, 0, 0, false) < plateau);
        // Forest, roofs, caves and water take it away.
        check(MountainWind.level(30, 220, 1, 1, 15, 0, 0, false) <= peak * (1 - MountainWind.MAX_SHELTER) + 1e-9);
        check(MountainWind.level(30, 220, 1, 0, 7, 0, 0, false) < 0.25 * peak);
        equal(0.0, MountainWind.level(30, 220, 1, 0, 0, 0, 0, false));
        equal(0.0, MountainWind.level(30, 220, 1, 0, 15, 1, 1, true));
        equal(0.0, MountainWind.level(Double.NaN, 220, 1, 0, 15, 0, 0, false));
        // Weather raises it, never above 1; thunder is heard a little even lower down.
        double calm = MountainWind.level(10, 150, 0.6, 0, 15, 0, 0, false);
        double rain = MountainWind.level(10, 150, 0.6, 0, 15, 1, 0, false);
        double storm = MountainWind.level(10, 150, 0.6, 0, 15, 1, 1, false);
        check(calm > 0 && rain > calm && storm > rain && storm <= 1.0);
        equal(1.0, MountainWind.level(40, 250, 1, 0, 15, 1, 1, false));
        check(MountainWind.level(-10, 70, 0, 0, 15, 1, 1, false) > 0);
        check(MountainWind.level(-10, 70, 0, 0, 15, 1, 1, false) <= MountainWind.THUNDER_FLOOR + 1e-9);
        for (float bad : new float[]{-1, 2, Float.NaN}) {
            double v = MountainWind.level(10, 150, 0.6, 0, 15, bad, bad, false);
            check(v >= 0 && v <= 1);
        }

        // Ring bookkeeping: not enough loaded points means silence; a peak ring gives the peak value.
        MountainWind wind = new MountainWind();
        equal(0.0, wind.target(200, 15, 0, 0, false));
        for (int i = 0; i < MountainWind.RING_POINTS; i++) equal(i, wind.nextRingPoint());
        equal(0, wind.nextRingPoint());
        for (int i = 0; i < MountainWind.MIN_VALID_POINTS - 1; i++) wind.record(i, 170, false);
        equal(0.0, wind.target(200, 15, 0, 0, false));
        for (int i = 0; i < MountainWind.RING_POINTS; i++) wind.record(i, 170, false);
        near(MountainWind.level(30, 200, 1, 0, 15, 0, 0, false), wind.target(200, 15, 0, 0, false));
        for (int i = 0; i < MountainWind.RING_POINTS; i++) wind.record(i, 170, i % 2 == 0);
        near(MountainWind.level(30, 200, 1, 0.5, 15, 0, 0, false), wind.target(200, 15, 0, 0, false));
        wind.invalidate(0);
        equal(MountainWind.RING_POINTS - 1, wind.validCount());
        wind.reset();
        equal(0, wind.validCount());
        // Rolling refresh: the whole ring is renewed every RING_POINTS / RING_SAMPLES_PER_TICK ticks.
        equal(8, MountainWind.RING_POINTS / MountainWind.RING_SAMPLES_PER_TICK);
    }

    private static void smoothLevel() {
        // The shipped wind smoothing (the client builds its SmoothLevel from exactly these constants).
        double follow = MountainWind.FOLLOW;
        double rise = MountainWind.MAX_RISE;
        double fall = MountainWind.MAX_FALL;
        SmoothLevel level = new SmoothLevel(follow, rise, fall);
        equal(0.0, level.level());
        // From silence to full: never faster than the cap, no overshoot, reaches the target.
        int ticks = 0;
        double previous = 0;
        while (level.level() < 0.999 && ticks < 2000) {
            double v = level.step(1.0);
            check(v - previous <= rise + 1e-12 && v <= 1.0);
            previous = v;
            ticks++;
        }
        check(ticks >= 80 && ticks < 2000);
        // Back down: capped, and exactly zero at the end so the instance can be released.
        ticks = 0;
        while (level.level() > 0 && ticks < 2000) {
            double v = level.step(0.0);
            check(previous - v <= fall + 1e-12 && v >= 0);
            previous = v;
            ticks++;
        }
        equal(0.0, level.level());
        check(ticks >= 60 && ticks < 2000);
        // A target that jumps every tick never moves the level by more than the caps.
        Random random = new Random(5);
        for (int i = 0; i < 20_000; i++) {
            double before = level.level();
            double after = level.step(random.nextInt(10) == 0 ? Double.NaN : random.nextDouble() * 3 - 1);
            if (after - before > rise + 1e-12 || before - after > fall + 1e-12 || after < 0 || after > 1) {
                throw new AssertionError("smooth level jump");
            }
        }
        checks++;
        level.reset();
        equal(0.0, level.level());
        throwsIae(() -> new SmoothLevel(0, 0.1, 0.1));
        throwsIae(() -> new SmoothLevel(0.1, 0, 0.1));
    }

    // ------------------------------------------------------------ meadow

    private static void meadowLife() {
        check(MeadowLife.grassyPlant("short_grass") && MeadowLife.grassyPlant("tall_grass") && MeadowLife.grassyPlant("fern"));
        check(MeadowLife.grassyPlant("large_fern") && MeadowLife.grassyPlant("heather") && MeadowLife.grassyPlant("alpine_grass"));
        check(MeadowLife.grassyPlant("block\\tall_grass") && MeadowLife.grassyPlant("block/short_grass"));
        check(!MeadowLife.grassyPlant("grass_block") && !MeadowLife.grassyPlant("seagrass") && !MeadowLife.grassyPlant("tall_seagrass"));
        check(!MeadowLife.grassyPlant("dead_bush") && !MeadowLife.grassyPlant("stone") && !MeadowLife.grassyPlant(null));
        MeadowLife.Spot meadow = new MeadowLife.Spot(8, true, true, 0.8f);
        long noon = 6000;
        long dusk = 13000;
        long midnight = 18000;
        long dawn = 23500;
        check(MeadowLife.eligible(MeadowLife.Insect.GRASSHOPPER, meadow, noon, false, 0.0));
        check(!MeadowLife.eligible(MeadowLife.Insect.GRASSHOPPER, meadow, dusk, false, 0.0));
        check(!MeadowLife.eligible(MeadowLife.Insect.CRICKET, meadow, noon, false, 0.0));
        check(MeadowLife.eligible(MeadowLife.Insect.CRICKET, meadow, dusk, false, 0.0));
        check(MeadowLife.eligible(MeadowLife.Insect.CRICKET, meadow, midnight, false, 0.0));
        check(MeadowLife.chance(MeadowLife.Insect.CRICKET, dusk) > MeadowLife.chance(MeadowLife.Insect.CRICKET, midnight));
        for (MeadowLife.Insect insect : MeadowLife.Insect.values()) {
            check(!MeadowLife.eligible(insect, meadow, dawn, false, 0.0));
            check(!MeadowLife.eligible(insect, meadow, insect == MeadowLife.Insect.CRICKET ? dusk : noon, true, 0.0));
            check(!MeadowLife.eligible(insect, meadow, insect == MeadowLife.Insect.CRICKET ? dusk : noon, false, 0.5));
            long time = insect == MeadowLife.Insect.CRICKET ? dusk : noon;
            check(!MeadowLife.eligible(insect, new MeadowLife.Spot(8, false, true, 0.8f), time, false, 0));
            check(!MeadowLife.eligible(insect, new MeadowLife.Spot(8, true, false, 0.8f), time, false, 0));
            check(!MeadowLife.eligible(insect, new MeadowLife.Spot(8, true, true, 0.2f), time, false, 0));
            check(!MeadowLife.eligible(insect, new MeadowLife.Spot(2, true, true, 0.8f), time, false, 0));
            check(!MeadowLife.eligible(insect, new MeadowLife.Spot(17, true, true, 0.8f), time, false, 0));
            check(MeadowLife.eligible(insect, new MeadowLife.Spot(insect.maxDistance(), true, true, 0.8f), time, false, 0));
            check(!MeadowLife.eligible(insect, new MeadowLife.Spot(insect.maxDistance() + 0.5, true, true, 0.8f), time, false, 0));
            check(!MeadowLife.eligible(insect, new MeadowLife.Spot(Double.NaN, true, true, 0.8f), time, false, 0));
            check(insect.cooldownMin() >= 100 && insect.cooldownMax() >= insect.cooldownMin());
            check(insect.baseVolume() > 0 && insect.baseVolume() <= 1);
        }
        check(!MeadowLife.active(dawn, false, 0) && MeadowLife.active(noon, false, 0) && !MeadowLife.active(noon, true, 0));
        equal(AtmosphereIds.CRICKET, MeadowLife.Insect.CRICKET.soundEvent());
        equal(AtmosphereIds.GRASSHOPPER, MeadowLife.Insect.GRASSHOPPER.soundEvent());

        // Ten days on a perfect meadow, one spot per tick: rare, one at a time, cooldowns respected.
        MeadowLife life = new MeadowLife();
        Random random = new Random(1219);
        life.reset(0, random::nextDouble);
        int[] counts = new int[MeadowLife.Insect.values().length];
        long[] lastAt = {Long.MIN_VALUE / 2, Long.MIN_VALUE / 2};
        long lastAny = Long.MIN_VALUE / 2;
        int days = 10;
        for (long now = 0; now < days * 24_000L; now++) {
            MeadowLife.Emission emission = life.offer(meadow, now, false, 0.1, now, random::nextDouble);
            if (emission == null) continue;
            MeadowLife.Insect insect = emission.insect();
            if (!MeadowLife.eligible(insect, meadow, now, false, 0.1)) throw new AssertionError("ineligible insect");
            if (now - lastAt[insect.ordinal()] < insect.cooldownMin()) throw new AssertionError("cooldown");
            if (now - lastAny < insect.durationTicks() && now - lastAny < MeadowLife.Insect.CRICKET.durationTicks()) {
                throw new AssertionError("two insects at once");
            }
            if (!(emission.volume() > 0 && emission.volume() <= 1 && emission.pitch() > 0.9f && emission.pitch() < 1.1f)) {
                throw new AssertionError("bad emission");
            }
            lastAt[insect.ordinal()] = now;
            lastAny = now;
            counts[insect.ordinal()]++;
        }
        int hoppers = counts[MeadowLife.Insect.GRASSHOPPER.ordinal()];
        int crickets = counts[MeadowLife.Insect.CRICKET.ordinal()];
        // Grasshoppers: about one every 40 s of daylight at best; crickets busier at dusk but still sparse.
        check(hoppers > 5 * days && hoppers <= days * 10_000 / MeadowLife.Insect.GRASSHOPPER.cooldownMin() + days);
        check(crickets > 5 * days && crickets <= days * 10_500 / MeadowLife.Insect.CRICKET.cooldownMin() + days);
        checks += hoppers + crickets;
        System.out.printf(java.util.Locale.ROOT, "Meadow simulation: %d days, %d grasshoppers, %d crickets%n", days, hoppers, crickets);
    }

    // ------------------------------------------------------------ config and slots

    private static void natureConfig() {
        EmitterConfig defaults = EmitterConfig.defaults();
        check(defaults.streamsEnabled() && defaults.mountainWindEnabled() && defaults.meadowLifeEnabled());
        String text = defaults.toText();
        check(text.contains("streams=true\n") && text.contains("mountain_wind=true\n") && text.contains("meadow_life=true\n"));
        EmitterConfig off = EmitterConfig.parse("format=2\nstreams=false\nmountain_wind=off\nmeadow_life=no\n");
        check(!off.streamsEnabled() && !off.mountainWindEnabled() && !off.meadowLifeEnabled() && off.masterEnabled());
        EmitterConfig again = EmitterConfig.parse(off.toText());
        check(!again.streamsEnabled() && !again.mountainWindEnabled() && !again.meadowLifeEnabled());
        equal(off.toText(), again.toText());
        // Slider copies keep the switches; garbage keeps the default; master off leaves them as they are.
        EmitterConfig moved = off.withVolume(VolumeGroup.STREAMS, 30).withDefaultVolumes();
        check(!moved.streamsEnabled() && !moved.mountainWindEnabled() && !moved.meadowLifeEnabled());
        check(EmitterConfig.parse("streams=maybe").streamsEnabled());
        EmitterConfig master = EmitterConfig.parse("enabled=false");
        check(!master.masterEnabled() && master.streamsEnabled());
        // Old files without these keys keep them on.
        EmitterConfig old = EmitterConfig.parse("enabled=true\nemitter.owl=false\n");
        check(old.streamsEnabled() && old.mountainWindEnabled() && old.meadowLifeEnabled());
        // Sliders of the new features: full by default, round trip, effective volume only scales down.
        for (VolumeGroup group : new VolumeGroup[]{VolumeGroup.STREAMS, VolumeGroup.MOUNTAIN_WIND, VolumeGroup.MEADOW}) {
            equal(100, defaults.volumePercent(group));
            check(text.contains("volume." + group.key() + "=100\n"));
            equal(25, EmitterConfig.parse("volume." + group.key() + "=25").volumePercent(group));
            EmitterConfig half = defaults.withVolume(group, 50).withVolume(VolumeGroup.MASTER, 50);
            near(0.25, half.gain(group));
            near(0.2, half.effectiveVolume(0.8f, group));
        }
        // The new events are registered, unique, and their ids follow the conventions the resource check relies on.
        check(AtmosphereIds.STREAM_BABBLE.startsWith("loop.") && AtmosphereIds.STREAM_RUSH.startsWith("loop."));
        check(AtmosphereIds.MOUNTAIN_WIND_LOOP.endsWith(".loop"));
        for (String event : new String[]{AtmosphereIds.STREAM_BABBLE, AtmosphereIds.STREAM_RUSH, AtmosphereIds.MOUNTAIN_WIND_LOOP,
                AtmosphereIds.CRICKET, AtmosphereIds.GRASSHOPPER}) {
            check(AtmosphereIds.SOUND_EVENTS.contains(event));
        }
    }

    /** The settings screen keeps every slider and both buttons on screen, with full rows from scaled height 240. */
    private static void screenLayout() {
        int sliders = VolumeGroup.values().length;
        equal(6, SliderLayout.rows(sliders));
        for (int height = 188; height <= 1200; height++) {
            SliderLayout layout = SliderLayout.of(height, sliders);
            check(layout.top() >= SliderLayout.TITLE_SPACE);
            check(layout.row() > SliderLayout.WIDGET_HEIGHT && layout.row() <= SliderLayout.ROW_HEIGHT);
            int lastRow = layout.rowY(SliderLayout.rows(sliders) - 1);
            check(lastRow + SliderLayout.WIDGET_HEIGHT < layout.bottom());
            check(layout.bottom() + SliderLayout.WIDGET_HEIGHT <= height - SliderLayout.BOTTOM_MARGIN);
            if (height >= 240) equal(SliderLayout.ROW_HEIGHT, layout.row());
        }
        // No empty row: the buttons follow the last slider row directly.
        SliderLayout at240 = SliderLayout.of(240, sliders);
        equal(at240.rowY(SliderLayout.rows(sliders)) + SliderLayout.BUTTON_GAP, at240.bottom());
    }

    private static void lifecycleSlots() {
        BedLifecycle slots = new BedLifecycle(StreamVoices.MAX_VOICES);
        equal(StreamVoices.MAX_VOICES, slots.slots());
        equal(2, new BedLifecycle().slots());
        equal(BedLifecycle.Action.START, slots.step(2, 0, true, true, false));
        check(slots.held(2) && !slots.held(0) && !slots.held(1) && !slots.held(3));
        equal(BedLifecycle.Action.START, slots.step(0, 0, true, true, false));   // slots are independent
        equal(BedLifecycle.Action.RELEASE, slots.step(2, 1, false, true, true));
        equal(BedLifecycle.Action.NONE, slots.step(2, 2, true, true, false));    // retry delay per slot
        equal(BedLifecycle.Action.START, slots.step(2, BedLifecycle.RETRY_TICKS, true, true, false));
        equal(BedLifecycle.Action.RELEASE, slots.step(0, 3, true, false, true)); // engine not ready
        slots.reset();
        for (int i = 0; i < slots.slots(); i++) check(!slots.held(i));
        throwsIae(() -> new BedLifecycle(0));
    }

    // ------------------------------------------------------------ helpers

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Nature check failed (after " + checks + " passed checks)");
        checks++;
    }

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + " but got " + actual);
        checks++;
    }

    private static void near(double expected, double actual) {
        if (Math.abs(expected - actual) > 1e-5) throw new AssertionError("Expected " + expected + " but got " + actual);
        checks++;
    }

    private static void throwsIae(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException");
    }
}
