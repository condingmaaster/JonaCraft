package io.github.codingjona.jonacraft.terra;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tests {@link StreamPlanner} on synthetic terrain (no Minecraft): determinism (also across planning order),
 * downhill water levels, connected columns that stay under the ground or rest on it, bounded reach and cost,
 * the three ways a stream ends, and leaving closed basins (notches, tarns, nested basins) down to sea level.
 */
public final class StreamSelfTest {
    private static final int SEA = 63;
    /** {@code max_nodes} of the shipped {@code mountain_stream.json} (WorldgenDataSelfTest checks they agree). */
    static final int SHIPPED_MAX_NODES = 128;
    /** Fixed ceiling of terrain samples (noise columns in the game, about 0.05 ms each) for one plan. */
    private static final int SAMPLE_CEILING = 2_000; // measured 1309 (the large shallow basin)
    private static int checks;
    private static int streams;

    public static void main(String[] args) {
        // The shipped values except the spring chance (every cell rolls a spring, so the terrains have many).
        StreamPlanner.Params params = new StreamPlanner.Params(64, 1.0, 100, 230, SHIPPED_MAX_NODES, 8, 12, SEA);

        // A cone mountain falling to the sea, with ripples so paths are not straight.
        StreamPlanner.Terrain cone = (x, z) -> {
            double distance = Math.sqrt((double) x * x + (double) z * z);
            return (int) Math.round(SEA - 2 + Math.max(0, 200 - distance * 0.45) + 3 * Math.sin(x * 0.07) * Math.cos(z * 0.05));
        };
        int ends = 0;
        for (int cx = -6; cx <= 6; cx++) {
            for (int cz = -6; cz <= 6; cz++) {
                StreamPlanner.Stream stream = StreamPlanner.plan(20261219L, cx, cz, params, cone);
                if (stream == null) continue;
                verify(stream, params, cone);
                check(stream.equals(StreamPlanner.plan(20261219L, cx, cz, params, cone)), "deterministic plan");
                if (stream.end() == StreamPlanner.End.WATER) ends++;
            }
        }
        check(streams >= 20, "cone has streams: " + streams);
        check(ends > 0, "some streams reach the sea");
        check(!same(params, cone, 1L, 2L), "the seed moves the springs");

        // Flat land: no slope, no stream.
        StreamPlanner.Terrain flat = (x, z) -> 150;
        for (int cx = -3; cx <= 3; cx++) {
            for (int cz = -3; cz <= 3; cz++) check(StreamPlanner.plan(5L, cx, cz, params, flat) == null, "flat: none");
        }
        // Too low for springs: below min_spring_y nothing starts.
        StreamPlanner.Terrain low = (x, z) -> 80 + (x & 7);
        for (int cx = -3; cx <= 3; cx++) check(StreamPlanner.plan(5L, cx, 0, params, low) == null, "low: none");

        check(ends * 2 > streams, "most cone streams reach the sea (pits are left over notches and tarns): " + ends + " of " + streams);
        // A high bowl: streams run down its sides and stop in a pond at the bottom (no water level reached, the
        // rim lies far more than MAX_RISE above the bottom).
        StreamPlanner.Terrain bowl = (x, z) -> (int) Math.round(150 + Math.sqrt((double) x * x + (double) z * z) * 0.5);
        int ponds = 0;
        for (int cx = -3; cx <= 2; cx++) {
            for (int cz = -3; cz <= 2; cz++) {
                StreamPlanner.Stream stream = StreamPlanner.plan(9L, cx, cz, params, bowl);
                if (stream == null) continue;
                verify(stream, params, bowl);
                if (stream.end() == StreamPlanner.End.POND) {
                    ponds++;
                    check(stream.columns().size() > stream.centre(), "pond columns added");
                }
            }
        }
        check(ponds > 0, "bowl streams end in ponds");

        // A long even slope: the path stops at the length limit.
        StreamPlanner.Params shortPaths = new StreamPlanner.Params(64, 1.0, 100, 400, 10, 8, 4, SEA);
        StreamPlanner.Terrain ramp = (x, z) -> 300 - x / 2;
        StreamPlanner.Stream ramped = StreamPlanner.plan(3L, 0, 0, shortPaths, ramp);
        check(ramped != null && ramped.end() == StreamPlanner.End.LENGTH, "length limit");
        verify(ramped, shortPaths, ramp);

        List<StreamPlanner.Stream> coneStreams = new java.util.ArrayList<>();
        for (int cx = -6; cx <= 6; cx++) {
            for (int cz = -6; cz <= 6; cz++) {
                StreamPlanner.Stream stream = StreamPlanner.plan(20261219L, cx, cz, params, cone);
                if (stream != null) coneStreams.add(stream);
            }
        }
        columns("cone", coneStreams, 30, cone);
        List<StreamPlanner.Stream> bowlStreams = new java.util.ArrayList<>();
        for (long seed = 1; seed <= 12; seed++) {
            for (int cx = -3; cx <= 2; cx++) {
                for (int cz = -3; cz <= 2; cz++) {
                    StreamPlanner.Stream stream = StreamPlanner.plan(seed, cx, cz, params, bowl);
                    if (stream != null) bowlStreams.add(stream);
                }
            }
        }
        columns("bowl", bowlStreams, 16, bowl);

        basins(params);

        // The rules the feature codec checks at load time (MountainStreamFeature.Config.validate).
        check(rejected(() -> new StreamPlanner.Params(64, 0.5, 200, 100, 64, 8, 12, SEA)), "spring band min > max");
        check(rejected(() -> new StreamPlanner.Params(64, 0.5, 100, 230, 8, 64, 12, SEA)), "nodes min > max");
        check(rejected(() -> new StreamPlanner.Params(66, 0.5, 100, 230, 64, 8, 12, SEA)), "cell off the lattice");
        check(!rejected(() -> new StreamPlanner.Params(64, 0.45, 100, 230, 64, 8, 12, SEA)), "shipped values pass");

        cache();

        // Bank decoration: every share drawn, about as often as configured, over a large grid of positions.
        int[] drawn = new int[StreamBanks.Kind.values().length + 1];
        for (int x = -300; x < 300; x++) {
            for (int z = -300; z < 300; z++) {
                StreamBanks.Decoration decoration = StreamBanks.decide(x, z);
                drawn[decoration == null ? drawn.length - 1 : decoration.kind().ordinal()]++;
                check(decoration == null || decoration.count() >= 1 && decoration.count() <= 3, "pebble count 1 to 3");
                check(java.util.Objects.equals(decoration, StreamBanks.decide(x, z)), "decision is pure");
            }
        }
        int[] shares = {StreamBanks.PEBBLE_SHARE, StreamBanks.SEDGE_SHARE, StreamBanks.MOSS_SHARE};
        for (int i = 0; i < shares.length; i++) {
            check(Math.abs(drawn[i] / 3600.0 - shares[i]) < 1, "share of " + StreamBanks.Kind.values()[i]);
        }
        check(totalDecorations > 100, "scenarios cover bank decoration: " + totalDecorations);

        cooperativeCells();

        System.out.println("StreamSelfTest passed: " + checks + " checks, " + streams + " streams (synthetic terrain)");
    }

    /** Even slope falling towards -x into the sea (ground below sea level for x below about 10). */
    private static double ramp(int x, int z) {
        return SEA - 3 + 0.45 * x + Math.sin(z * 0.045);
    }

    /**
     * Closed basins on the way down: a single box-shaped basin (tarn), many shallow pits (notches and small
     * tarns), a nested basin (an upper sub-basin spills over an inner ridge into a lower one, whose tarn then
     * rises over the ridge and submerges the first), and the order and cost bounds of planning.
     */
    private static void basins(StreamPlanner.Params params) {
        // One basin: floor 5 below the ramp at its lower edge, walls up the slope and along its sides.
        StreamPlanner.Terrain basin = (x, z) -> (int) Math.round(x >= 150 && x <= 190 && Math.abs(z) <= 32
                ? ramp(150, 0) - 5 : ramp(x, z));
        List<StreamPlanner.Stream> basinStreams = all(params, basin, 20261219L, 2, 5, -3, 3);
        int crossed = 0;
        for (StreamPlanner.Stream stream : basinStreams) {
            if (stream.tarns() > 0 && stream.end() == StreamPlanner.End.WATER) crossed++;
            if (System.getenv("STREAM_DEBUG") != null) System.out.println("    basin " + stream.end() + " t" + stream.tarns()
                    + " n" + stream.notches() + " " + stream.columns().get(0) + " -> " + stream.mouth() + " c" + stream.centre());
        }
        check(crossed > 0, "a stream fills the basin and runs on to the sea");
        long basinPonds = basinStreams.stream().filter(s -> s.end() == StreamPlanner.End.POND).count();
        check(basinPonds == 0, "no basin-slope stream ends in a pond (only at sea level or the length limit): " + basinPonds);
        columns("basin", basinStreams, 12, basin, false);
        check(lastDeep > 20 && lastNatural > 0, "basin: deep tarn and mouth columns and sea water beside them are checked");

        // Shallow pits everywhere: bumps steeper than the slope.
        StreamPlanner.Terrain pits = (x, z) -> (int) Math.round(ramp(x, z) + 5 * Math.sin(x * 0.15) + 1.5 * Math.cos(z * 0.11));
        List<StreamPlanner.Stream> pitStreams = all(params, pits, 7L, 2, 5, -4, 4);
        int notched = 0, tarned = 0;
        long pitEnds = 0;
        for (StreamPlanner.Stream stream : pitStreams) {
            notched += stream.notches();
            tarned += stream.tarns();
            if (stream.end() == StreamPlanner.End.WATER) pitEnds++;
            if (System.getenv("STREAM_DEBUG") != null) System.out.println("    pits " + stream.end() + " t" + stream.tarns()
                    + " n" + stream.notches() + " " + stream.columns().get(0) + " -> " + stream.mouth() + " c" + stream.centre());
        }
        check(notched > 0 && tarned > 0, "pits are left over notches and tarns: " + notched + " " + tarned);
        long pitPonds = pitStreams.stream().filter(s -> s.end() == StreamPlanner.End.POND).count();
        check(pitPonds == 0 && pitEnds * 3 >= pitStreams.size(),
                "pit-slope streams end at sea level or the length limit, never in a pit: " + pitEnds + " " + pitPonds);
        columns("pits", pitStreams, 12, pits, false);

        // Nested: upper sub-basin floor 3 above the lower one, an inner ridge between them, rim at the lower edge.
        double rim = ramp(148, 0);
        StreamPlanner.Terrain nested = (x, z) -> {
            if (x < 150 || x > 210 || Math.abs(z) > 20) return (int) Math.round(ramp(x, z));
            if (x < 172) return (int) Math.round(rim - 8);
            if (x <= 176) return (int) Math.round(rim - 3);
            return (int) Math.round(rim - 6);
        };
        List<StreamPlanner.Stream> nestedStreams = all(params, nested, 11L, 2, 5, -1, 0);
        boolean ridge = false, upper = false;
        for (StreamPlanner.Stream stream : nestedStreams) {
            if (System.getenv("STREAM_DEBUG") != null) System.out.println("    nested " + stream.end() + " t" + stream.tarns()
                    + " n" + stream.notches() + " " + stream.columns().get(0) + " -> " + stream.mouth() + " c" + stream.centre());
            if (System.getenv("STREAM_DEBUG") != null) {
                for (StreamPlanner.Column column : stream.columns()) {
                    if (column.z() == 0 && column.x() % 4 == 0 && column.x() >= 140 && column.x() <= 212) System.out.print(" " + column);
                }
                System.out.println();
            }
            check(stream.end() != StreamPlanner.End.POND, "nested: no stream ends in the basin");
            for (StreamPlanner.Column column : stream.columns()) {
                // The ridge (x 172..176) lies under the merged tarn: water above its ground.
                if (column.x() >= 173 && column.x() <= 175 && Math.abs(column.z()) < 18
                        && column.water() >= nested.surface(column.x(), column.z()) - 1) {
                    ridge = true;
                }
                if (column.x() >= 184 && column.x() <= 204 && Math.abs(column.z()) < 18
                        && column.water() >= nested.surface(174, 0) - 1) {
                    upper = true;
                }
            }
        }
        check(ridge && upper, "nested: the lower tarn rises over the inner ridge and submerges the upper sub-basin");
        columns("nested", nestedStreams, 12, nested, false);

        // A lake above sea level in a basin on the slope (aquifer water in the game): streams that run into it end
        // at its surface on the shore, both with the lake there and, fail-safe, with the lake missing (the
        // terrain reported water that is not there): then the mouth must be held by its banks.
        int lakeGround = (int) Math.round(ramp(150, 0)) - 8;
        int lakeTop = lakeGround + 3;
        // A round basin (diagonal shores, so side columns of the last steps may stand in the lake).
        StreamPlanner.Terrain lakeTerrain = new StreamPlanner.Terrain() {
            private boolean inside(int x, int z) {
                return (x - 172) * (x - 172) + z * z <= 26 * 26;
            }

            @Override public int surface(int x, int z) {
                return inside(x, z) ? lakeGround : (int) Math.round(ramp(x, z));
            }

            @Override public int water(int x, int z) {
                return inside(x, z) ? lakeTop : StreamPlanner.NO_WATER;
            }
        };
        List<StreamPlanner.Stream> lakeStreams = all(params, lakeTerrain, 20261219L, 2, 5, -3, 3);
        int lakeEnds = 0;
        for (StreamPlanner.Stream stream : lakeStreams) {
            if (System.getenv("STREAM_DEBUG") != null) System.out.println("    lake " + stream.end() + " t" + stream.tarns()
                    + " n" + stream.notches() + " " + stream.columns().get(0) + " -> " + stream.mouth() + " c" + stream.centre());
            if (stream.end() != StreamPlanner.End.LAKE) continue;
            lakeEnds++;
            check(stream.mouth().water() == lakeTop, "a stream joins the lake at its surface");
        }
        check(lakeEnds > 0, "streams end at the lake: " + lakeEnds + " of " + lakeStreams.size());
        columns("lake", lakeStreams, 12, lakeTerrain, false, true);
        check(lastNatural > 0, "lake: lake water beside the mouths is checked");
        columns("lake missing", lakeStreams, 12, lakeTerrain, false, false);
        // Without the water report the same terrain gives no lake end.
        for (StreamPlanner.Stream stream : all(params, basin, 20261219L, 2, 5, -3, 3)) {
            check(stream.end() != StreamPlanner.End.LAKE, "no lake end without surface water");
        }

        // Planning order and shared terrain caches do not change a plan (chunks generate in any order).
        java.util.Map<Long, Integer> memo = new java.util.concurrent.ConcurrentHashMap<>();
        StreamPlanner.Terrain shared = (x, z) -> memo.computeIfAbsent(StreamPlanner.key(x, z), k -> pits.surface(x, z));
        List<int[]> cells = new java.util.ArrayList<>();
        for (int cx = 2; cx <= 5; cx++) for (int cz = -4; cz <= 4; cz++) cells.add(new int[] {cx, cz});
        java.util.Collections.shuffle(cells, new java.util.Random(42));
        for (int[] cell : cells) {
            StreamPlanner.Stream fresh = StreamPlanner.plan(7L, cell[0], cell[1], params, pits);
            StreamPlanner.Stream cached = StreamPlanner.plan(7L, cell[0], cell[1], params, shared);
            check(fresh == null ? cached == null : fresh.equals(cached), "plan independent of order and caches");
        }

        // A large shallow basin: a flat floor 3 blocks below its lower rim, 110 x 240 blocks, so a flood from a pit
        // in it runs into the flood-point limit (the flat floor fills in position order) before it finds the rim.
        int shallowFloor = (int) Math.round(ramp(150, 0)) - 3;
        StreamPlanner.Terrain shallow = (x, z) -> x >= 150 && x <= 260 && Math.abs(z) <= 120
                ? shallowFloor : (int) Math.round(ramp(x, z));
        List<StreamPlanner.Stream> shallowStreams = all(params, shallow, 7L, 2, 5, -4, 4);
        check(shallowStreams.stream().anyMatch(st -> st.end() == StreamPlanner.End.POND),
                "a stream ends in the large shallow basin (flood limit)");

        // Cost bound: terrain samples per plan (each a noise column in the game), a fixed ceiling.
        int worst = 0;
        for (StreamPlanner.Terrain terrain : List.of(basin, pits, nested, ramp(), shallow, lakeTerrain)) {
            for (int cx = 2; cx <= 5; cx++) {
                for (int cz = -4; cz <= 4; cz++) {
                    int[] count = {0};
                    StreamPlanner.plan(7L, cx, cz, params, (x, z) -> {
                        count[0]++;
                        return terrain.surface(x, z);
                    });
                    worst = Math.max(worst, count[0]);
                }
            }
        }
        check(worst <= SAMPLE_CEILING, "terrain samples per plan bounded: " + worst);
        System.out.println("  basins: " + crossed + " streams through the tarn, pits " + notched + " notches " + tarned
                + " tarns " + pitEnds + "/" + pitStreams.size() + " at sea level, nested " + nestedStreams.size()
                + " streams; at most " + worst + " terrain samples per plan");
    }

    private static StreamPlanner.Terrain ramp() {
        return (x, z) -> (int) Math.round(ramp(x, z));
    }

    private static List<StreamPlanner.Stream> all(StreamPlanner.Params params, StreamPlanner.Terrain terrain, long seed,
            int cx0, int cx1, int cz0, int cz1) {
        List<StreamPlanner.Stream> found = new java.util.ArrayList<>();
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                StreamPlanner.Stream stream = StreamPlanner.plan(seed, cx, cz, params, terrain);
                if (stream == null) continue;
                verify(stream, params, terrain);
                check(stream.equals(StreamPlanner.plan(seed, cx, cz, params, terrain)), "deterministic plan");
                found.add(stream);
            }
        }
        check(!found.isEmpty(), "terrain has streams");
        return found;
    }

    /**
     * {@link StreamColumns}: chunk by chunk writes of all streams with a pure "structure" predicate that blocks
     * scattered patches and a pure "cold" predicate. Every chunk must decide each column the same way as a
     * window shifted by half a chunk, and the written cells must be stable under the vanilla fluid rules
     * (simulated below), both with every cold surface source frozen to ice and with none frozen.
     */
    private static void columns(String name, List<StreamPlanner.Stream> all, int chunks, StreamPlanner.Terrain terrain) {
        columns(name, all, chunks, terrain, true);
    }

    private static void columns(String name, List<StreamPlanner.Stream> all, int chunks, StreamPlanner.Terrain terrain,
            boolean coverage) {
        columns(name, all, chunks, terrain, coverage, true);
    }

    /** @param lakes whether the lakes {@link StreamPlanner.Terrain#water} reports are really there */
    private static void columns(String name, List<StreamPlanner.Stream> all, int chunks, StreamPlanner.Terrain terrain,
            boolean coverage, boolean lakes) {
        java.util.Map<Long, Integer> planned = new java.util.HashMap<>();
        java.util.Map<Long, Integer> floors = new java.util.HashMap<>();
        for (StreamPlanner.Stream stream : all) {
            for (StreamPlanner.Column column : stream.columns()) {
                planned.merge(StreamPlanner.key(column.x(), column.z()), column.water(), Math::min);
                floors.merge(StreamPlanner.key(column.x(), column.z()), column.floor(), Math::min);
            }
        }
        // Blocked: 24-block squares on a coarse grid, about one in five, like structures.
        StreamColumns.Blocked blocked = (x, z, water) -> Math.floorMod(Math.floorDiv(x, 24) * 7 + Math.floorDiv(z, 24) * 3, 5) == 0;
        // Cold: 40-block squares, one in three, above y 100 (temperature falls with height).
        StreamColumns.Cold cold = (x, y, z) -> y > 100 && Math.floorMod(Math.floorDiv(x, 40) + 2 * Math.floorDiv(z, 40), 3) == 0;
        int m = StreamColumns.MARGIN;
        java.util.Map<Long, StreamColumns.Water> water = new java.util.HashMap<>();
        java.util.Map<Long, java.util.SortedSet<Integer>> banks = new java.util.HashMap<>();
        java.util.Map<Long, StreamBanks.Decoration> decorations = new java.util.HashMap<>();
        for (int chunkX = -chunks; chunkX < chunks; chunkX++) {
            for (int chunkZ = -chunks; chunkZ < chunks; chunkZ++) {
                int x0 = chunkX * 16, z0 = chunkZ * 16;
                StreamColumns.Plan plan = StreamColumns.plan(window(planned, x0 - m, z0 - m, x0 + 15 + m, z0 + 15 + m),
                        window(floors, x0 - m, z0 - m, x0 + 15 + m, z0 + 15 + m), blocked, cold, x0, z0, x0 + 15, z0 + 15);
                water.putAll(plan.water());
                banks.putAll(plan.banks());
                java.util.Map<Long, StreamBanks.Decoration> decorated = StreamBanks.decorate(plan, planned.keySet());
                for (long key : decorated.keySet()) {
                    int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
                    check(x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15, "bank decoration stays in the chunk");
                    check(plan.banks().containsKey(key), "bank decoration only on bank columns");
                    check(!planned.containsKey(key) && !plan.water().containsKey(key),
                            "bank decoration never on a planned stream column");
                }
                decorations.putAll(decorated);
                for (long key : plan.water().keySet()) {
                    int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
                    check(x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15, "writes stay in the chunk");
                }
            }
        }
        // A window shifted by half a chunk decides every column the same way (generation order is irrelevant).
        int shifted = 0;
        for (int wx = -chunks + 1; wx < chunks - 1; wx += 2) {
            for (int wz = -chunks + 1; wz < chunks - 1; wz += 2) {
                int x0 = wx * 16 + 8, z0 = wz * 16 + 8;
                StreamColumns.Plan plan = StreamColumns.plan(window(planned, x0 - m, z0 - m, x0 + 15 + m, z0 + 15 + m),
                        window(floors, x0 - m, z0 - m, x0 + 15 + m, z0 + 15 + m), blocked, cold, x0, z0, x0 + 15, z0 + 15);
                for (var entry : plan.water().entrySet()) {
                    check(entry.getValue().equals(water.get(entry.getKey())), name + ": same water in any window");
                    shifted++;
                }
                plan.banks().forEach((key, value) -> check(value.equals(banks.get(key)), name + ": same banks in any window"));
                StreamBanks.decorate(plan, planned.keySet()).forEach((key, value) ->
                        check(value.equals(decorations.get(key)), name + ": same bank decoration in any window"));
            }
        }
        int edge = chunks * 16 - 1;
        int blockedColumns = 0;
        for (java.util.Map.Entry<Long, Integer> entry : planned.entrySet()) {
            long key = entry.getKey();
            int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
            if (Math.abs(x) >= edge || Math.abs(z) >= edge) continue;
            boolean isBlocked = blocked.test(x, z, entry.getValue());
            if (isBlocked) blockedColumns++;
            check(water.containsKey(key) != isBlocked, "water exactly in planned, unblocked columns");
        }
        Cells cells = new Cells(water, banks, cold, terrain);
        cells.lakes = lakes;
        // Bank decoration: never on a column any chunk writes water into, and its cell (one above the highest bank
        // level, or one higher where the ground rises a block) is air no written water stands in or flows into.
        int[] kinds = new int[StreamBanks.Kind.values().length];
        int besideWater = 0;
        for (java.util.Map.Entry<Long, StreamBanks.Decoration> entry : decorations.entrySet()) {
            long key = entry.getKey();
            int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
            check(!water.containsKey(key) && !planned.containsKey(key), "bank decoration never on planned water");
            kinds[entry.getValue().kind().ordinal()]++;
            int last = banks.get(key).last();
            check(cells.at(x, last + 1, z) == Kind.AIR, "bank decoration cell is air: " + name + " " + x + " " + z);
            for (int y = last + 1; y <= last + 2; y++) {
                check(!cells.at(x, y + 1, z).water(), "no water above a bank decoration");
                for (int[] side : SIDES) {
                    // Water beside it is fine when it cannot spread sideways: a falling or flowing cell over water.
                    Kind next = cells.at(x + side[0], y, z + side[1]);
                    if (!next.water()) continue;
                    besideWater++;
                    check(next != Kind.SOURCE && cells.at(x + side[0], y - 1, z + side[1]).water(),
                            "no water flows into a bank decoration: " + name + " " + x + " " + y + " " + z);
                }
            }
        }
        check(decorations.isEmpty() || decorations.size() * 100 <= banks.size() * (StreamBanks.PEBBLE_SHARE
                + StreamBanks.SEDGE_SHARE + StreamBanks.MOSS_SHARE + 10), "decoration share of the banks");
        System.out.println("  " + name + ": " + decorations.size() + " of " + banks.size() + " bank columns decorated ("
                + kinds[0] + " pebbles, " + kinds[1] + " sedge, " + kinds[2] + " moss; " + besideWater
                + " faces beside falling water)");
        totalDecorations += decorations.size();
        int steps = 0, capped = 0, raised = 0, filled = 0, interruptions = 0, frozen = 0, deep = 0, natural = 0, ledges = 0;
        // Modes: as written; every cold surface source frozen; every cell that is not stream water taken by tree
        // leaves (solid for fluids), which is what trees may do around the stream once they cannot replace its
        // water (TreeFeatureMixin).
        for (int mode = 0; mode < 3; mode++) {
            boolean freeze = mode == 1;
            cells.freeze = freeze;
            cells.leafy = mode == 2;
            for (java.util.Map.Entry<Long, StreamColumns.Water> entry : water.entrySet()) {
                int x = StreamPlanner.keyX(entry.getKey()), z = StreamPlanner.keyZ(entry.getKey());
                if (Math.abs(x) >= edge || Math.abs(z) >= edge) continue;
                StreamColumns.Water own = entry.getValue();
                for (int[] side : SIDES) {
                    long next = StreamPlanner.key(x + side[0], z + side[1]);
                    check(water.containsKey(next) || banks.containsKey(next), "every neighbour is water or banked");
                    if (mode == 0 && !water.containsKey(next) && planned.containsKey(next)) interruptions++;
                    if (water.containsKey(next)) continue;
                    // Existing sea-level water beside the stream (a river at the mouth) must not spread into it.
                    for (int y = own.level(); y <= own.top(); y++) {
                        if (cells.at(x + side[0], y, z + side[1]) != Kind.SOURCE) continue;
                        if (mode == 0) natural++;
                        check(!spreads(cells, x + side[0], y, z + side[1], Kind.SOURCE),
                                "sea-level water beside the stream stays: " + name + " " + (x + side[0]) + " " + y + " " + (z + side[1]));
                    }
                }
                for (int y = own.level(); y <= own.top(); y++) {
                    Kind kind = cells.at(x, y, z);
                    if (!kind.water()) {
                        if (freeze && y == own.source() && kind == Kind.SOLID && !own.capped()) frozen++;
                        continue;
                    }
                    String where = name + " " + x + " " + y + " " + z + (freeze ? " frozen" : mode == 2 ? " leafy" : "");
                    if (!stable(cells, x, y, z, kind)) dump(cells, planned, floors, x, y, z);
                    check(stable(cells, x, y, z, kind), "fluid tick keeps the cell: " + where + " " + kind);
                    check(!spreads(cells, x, y, z, kind), "water does not spread: " + where + " " + kind);
                }
                if (mode == 0) {
                    if (own.capped()) capped++;
                    if (own.capped() && !own.ice()) ledges++;
                    else if (own.top() > own.source()) steps++;
                    if (own.source() > own.level()) raised++;
                    if (own.bottom() < own.level() - 1) filled++;
                    if (own.level() < own.source() && floors.getOrDefault(entry.getKey(), own.source()) < planned.get(entry.getKey())) deep++;
                }
            }
        }
        check(!coverage || steps > 20 && capped > 5 && raised > 0 && filled > 3 && interruptions > 5 && frozen > 5
                        && (blockedColumns > 50 || chunks < 10) && shifted > 100,
                name + ": test covers steps, caps, raised sources, filled supports, interruptions, frozen sources"
                        + " and blocked columns: " + steps + " " + capped + " " + raised + " " + filled + " "
                        + interruptions + " " + frozen + " " + blockedColumns + " " + shifted);
        System.out.println("  " + name + ": " + water.size() + " water columns, " + steps + " steps, " + capped
                + " capped, " + raised + " raised sources, " + filled + " filled supports, " + interruptions
                + " interruptions, " + frozen + " frozen surfaces, " + deep + " deep (tarn or mouth) columns, " + natural
                + " sea-level cells beside them, " + ledges + " stone ledges (cut raise chains)");
        lastDeep = deep;
        lastNatural = natural;
    }

    private static int lastDeep, lastNatural;
    private static int totalDecorations;

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Prints the neighbourhood of a failing cell (diagnostics only). */
    private static void dump(Cells cells, java.util.Map<Long, Integer> planned, java.util.Map<Long, Integer> floors,
            int x, int y, int z) {
        for (int dz = -2; dz <= 2; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                long key = StreamPlanner.key(x + dx, z + dz);
                System.out.println("    " + (x + dx) + " " + (z + dz) + " planned " + planned.get(key) + "/" + floors.get(key)
                        + " water " + cells.water.get(key) + " banks " + cells.banks.get(key) + " ground "
                        + (cells.terrain.surface(x + dx, z + dz) - 1) + " cells y-1..y+1 " + cells.at(x + dx, y - 1, z + dz)
                        + " " + cells.at(x + dx, y, z + dz) + " " + cells.at(x + dx, y + 1, z + dz));
            }
        }
    }

    private enum Kind {
        SOURCE(8), FALLING(8), FLOWING_7(7), SOLID(0), AIR(0);

        final int amount;

        Kind(int amount) {
            this.amount = amount;
        }

        boolean water() {
            return amount > 0;
        }
    }

    /**
     * The blocks the feature writes, with the worst case elsewhere: air above every written column and bank,
     * solid ground below, sea-level sources where the terrain lies below sea level. With {@code freeze}, every
     * surface source in a cold spot is ice.
     */
    private static final class Cells {
        final java.util.Map<Long, StreamColumns.Water> water;
        final java.util.Map<Long, java.util.SortedSet<Integer>> banks;
        final StreamColumns.Cold cold;
        final StreamPlanner.Terrain terrain;
        boolean freeze;
        /** Every cell that would be air is a leaf block instead (solid for fluids). */
        boolean leafy;
        /** Lakes reported by the terrain are there (false: the planner was told of a lake that is missing). */
        boolean lakes = true;

        private boolean lake(int x, int y, int z) {
            if (!lakes) return false;
            int top = terrain.water(x, z);
            return top != StreamPlanner.NO_WATER && y <= top && y > terrain.surface(x, z) - 1;
        }

        Cells(java.util.Map<Long, StreamColumns.Water> water, java.util.Map<Long, java.util.SortedSet<Integer>> banks,
                StreamColumns.Cold cold, StreamPlanner.Terrain terrain) {
            this.water = water;
            this.banks = banks;
            this.cold = cold;
            this.terrain = terrain;
        }

        Kind at(int x, int y, int z) {
            Kind kind = written(x, y, z);
            return leafy && kind == Kind.AIR ? Kind.SOLID : kind;
        }

        private Kind written(int x, int y, int z) {
            long key = StreamPlanner.key(x, z);
            StreamColumns.Water w = water.get(key);
            if (w != null) {
                if (y < w.level()) return Kind.SOLID;
                if (y <= w.source()) {
                    boolean surface = y == w.source() && w.top() == w.source();
                    return freeze && surface && cold.test(x, y, z) ? Kind.SOLID : Kind.SOURCE;
                }
                if (y <= w.top()) return w.capped() ? Kind.SOLID : y == w.top() ? Kind.FLOWING_7 : Kind.FALLING;
                // The feature clears above a column only up to fluid: lake water above it stays.
                return lake(x, y, z) ? Kind.SOURCE : Kind.AIR;
            }
            // Sea-level water where the ground lies below sea level (rivers, the sea) and lake water above sea
            // level; banks never replace either.
            if (y <= SEA && y > terrain.surface(x, z) - 1) return Kind.SOURCE;
            if (lake(x, y, z)) return Kind.SOURCE;
            java.util.SortedSet<Integer> bank = banks.get(key);
            if (bank != null) return y <= bank.last() ? Kind.SOLID : Kind.AIR;
            return Kind.SOLID;
        }
    }

    /** Vanilla FlowingFluid.getNewLiquid for a non-source cell gives the same state (sources never change). */
    private static boolean stable(Cells cells, int x, int y, int z, Kind kind) {
        if (kind == Kind.SOURCE) return true;
        Kind expected;
        if (cells.at(x, y + 1, z).water()) {
            expected = Kind.FALLING;
        } else {
            int sources = 0, max = 0;
            for (int[] side : SIDES) {
                Kind next = cells.at(x + side[0], y, z + side[1]);
                if (next == Kind.SOURCE) sources++;
                max = Math.max(max, next.amount);
            }
            Kind below = cells.at(x, y - 1, z);
            if (sources >= 2 && (below == Kind.SOLID || below == Kind.SOURCE)) expected = Kind.SOURCE;
            else expected = max - 1 == 7 ? Kind.FLOWING_7 : Kind.AIR;
        }
        return expected == kind;
    }

    /** Vanilla FlowingFluid.spread: water moves into air below, or sideways when it cannot fall. */
    private static boolean spreads(Cells cells, int x, int y, int z, Kind kind) {
        Kind below = cells.at(x, y - 1, z);
        if (below == Kind.AIR) return true;
        boolean hole = below.water();
        if (kind != Kind.SOURCE && hole) return false;
        for (int[] side : SIDES) {
            if (cells.at(x + side[0], y, z + side[1]) == Kind.AIR) return true;
        }
        return false;
    }

    /**
     * {@link GenerationCache} (the StreamCache store): bounded size, no global clear (recent and reused values
     * survive a rotation), and correct values under concurrent use.
     */
    private static void cache() {
        GenerationCache<Long, Long> cache = new GenerationCache<>(100);
        for (long i = 0; i < 10_000; i++) {
            cache.put(i, i * 3);
            check(cache.size() <= 200, "at most two generations held");
            // Entry 0 is read all the time and must stay.
            if (i > 0) check(Long.valueOf(0).equals(cache.get(0L)), "a value in use survives rotations");
        }
        check(cache.get(5_000L) == null, "old values are dropped");
        GenerationCache<Long, Long> plain = new GenerationCache<>(100);
        for (long i = 0; i < 1_000; i++) plain.put(i, i * 3);
        // The last put rotated: the newest full generation is still there (a rotation never empties the cache).
        for (long i = 900; i < 1_000; i++) check(Long.valueOf(i * 3).equals(plain.get(i)), "recent values survive a rotation");
        check(plain.get(899L) == null, "older generation dropped");

        GenerationCache<Long, Long> shared = new GenerationCache<>(64);
        java.util.concurrent.atomic.AtomicInteger wrong = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger over = new java.util.concurrent.atomic.AtomicInteger();
        List<Thread> threads = new java.util.ArrayList<>();
        for (int t = 0; t < 8; t++) {
            long seed = t;
            Thread thread = new Thread(() -> {
                java.util.Random random = new java.util.Random(seed);
                for (int i = 0; i < 200_000; i++) {
                    long key = random.nextInt(1_000);
                    Long value = shared.get(key);
                    if (value == null) shared.put(key, key * key);
                    else if (value != key * key) wrong.incrementAndGet();
                    // Racing puts may overfill a generation slightly before it rotates, never by much.
                    if (shared.size() > 2 * 64 + 16) over.incrementAndGet();
                }
            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }
        check(wrong.get() == 0, "concurrent values stay correct");
        check(over.get() == 0, "concurrent size stays bounded: " + over.get());
    }

    private static boolean rejected(Runnable create) {
        try {
            create.run();
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static java.util.Map<Long, Integer> window(java.util.Map<Long, Integer> planned, int x0, int z0, int x1, int z1) {
        java.util.Map<Long, Integer> part = new java.util.HashMap<>();
        planned.forEach((key, value) -> {
            int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
            if (x >= x0 && x <= x1 && z >= z0 && z <= z1) part.put(key, value);
        });
        return part;
    }

    private static boolean same(StreamPlanner.Params params, StreamPlanner.Terrain terrain, long a, long b) {
        for (int cx = -2; cx <= 2; cx++) {
            for (int cz = -2; cz <= 2; cz++) {
                StreamPlanner.Stream first = StreamPlanner.plan(a, cx, cz, params, terrain);
                StreamPlanner.Stream second = StreamPlanner.plan(b, cx, cz, params, terrain);
                if (first == null ? second != null : !first.equals(second)) return false;
            }
        }
        return true;
    }

    private static boolean nearMouth(StreamPlanner.Stream stream, StreamPlanner.Column column) {
        return Math.abs(column.x() - stream.mouth().x()) <= StreamPlanner.LAKE_RAISE_RADIUS
                && Math.abs(column.z() - stream.mouth().z()) <= StreamPlanner.LAKE_RAISE_RADIUS;
    }

    private static void verify(StreamPlanner.Stream stream, StreamPlanner.Params params, StreamPlanner.Terrain terrain) {
        streams++;
        List<StreamPlanner.Column> columns = stream.columns();
        check(stream.centre() >= params.minNodes() && stream.centre() <= columns.size(), "centre line length");
        StreamPlanner.Column spring = columns.get(0);
        check(spring.x() == stream.springX() && spring.z() == stream.springZ() && spring.water() == stream.springY(),
                "spring is the first column");
        // A spring in a tarn of its own stream starts at the tarn level, at most MAX_RISE above its ground.
        check(stream.springY() + 1 >= params.minSpringY() && stream.springY() + 1 <= params.maxSpringY() + StreamPlanner.MAX_RISE,
                "spring height band");
        check(stream.springY() - stream.mouth().water() >= params.minDrop() - 1, "stream falls");
        Set<Long> keys = new HashSet<>();
        for (StreamPlanner.Column column : columns) {
            check(keys.add(StreamPlanner.key(column.x(), column.z())), "column listed once");
            check(Math.abs(column.x() - stream.springX()) <= params.reach()
                    && Math.abs(column.z() - stream.springZ()) <= params.reach(), "within planning reach");
            check(column.x() >= stream.minX() && column.x() <= stream.maxX() && column.z() >= stream.minZ()
                    && column.z() <= stream.maxZ(), "inside bounding box");
            // A channel source one below the ground (allowing one block for the bilinear lattice heights); a deep
            // column (tarn, river mouth) reaches down to its ground, never floats above it.
            int ground = lattice(terrain, column.x(), column.z()) - 1;
            check(column.floor() <= column.water(), "floor not above water");
            check(column.floor() <= ground + 1, "water rests on the ground: " + column);
            check(column.water() >= params.seaLevel(), "never below sea level");
            if (column.floor() == column.water() && column.water() > params.seaLevel()) {
                check(column.water() <= ground + 1, "channel water under the ground surface");
            } else if (column.water() > params.seaLevel() && !(stream.end() == StreamPlanner.End.LAKE
                    && column.water() == stream.mouth().water() && nearMouth(stream, column))) {
                check(column.water() - column.floor() <= StreamPlanner.MAX_RISE + 1, "tarn depth bounded: " + column);
            }
        }
        if (stream.end() == StreamPlanner.End.LAKE) {
            int lake = stream.mouth().water();
            check(lake > params.seaLevel(), "a lake end lies above sea level");
            check(lattice(terrain, stream.mouth().x(), stream.mouth().z()) - 1 <= lake, "lake mouth on the shore");
            for (int i = 0; i < stream.centre() - 1; i++) {
                StreamPlanner.Column column = columns.get(i);
                int ground = lattice(terrain, column.x(), column.z()) - 1;
                check(ground > lake, "only the mouth reaches the lake shore");
            }
        }
        if (stream.end() == StreamPlanner.End.WATER) {
            check(stream.mouth().water() == params.seaLevel(), "a stream that reaches the water ends at sea level");
            check(lattice(terrain, stream.mouth().x(), stream.mouth().z()) - 1 <= params.seaLevel(), "mouth on sea-level ground");
            for (int i = 0; i < stream.centre() - 1; i++) {
                StreamPlanner.Column column = columns.get(i);
                check(lattice(terrain, column.x(), column.z()) - 1 > params.seaLevel(), "only the mouth reaches sea-level ground");
            }
        }
        for (int i = 1; i < stream.centre(); i++) {
            StreamPlanner.Column previous = columns.get(i - 1), current = columns.get(i);
            check(Math.abs(previous.x() - current.x()) + Math.abs(previous.z() - current.z()) == 1,
                    "4-connected centre line");
            check(current.water() <= previous.water(), "water never flows uphill");
        }
    }

    /** The planner's view of the surface: terrain on the 4-block lattice, bilinear in between (as StreamPlanner). */
    private static int lattice(StreamPlanner.Terrain terrain, int x, int z) {
        int s = StreamPlanner.SPACING;
        int nx = Math.floorDiv(x, s), nz = Math.floorDiv(z, s);
        double fx = (x - nx * s) / (double) s, fz = (z - nz * s) / (double) s;
        int h00 = terrain.surface(nx * s, nz * s);
        if (fx == 0 && fz == 0) return h00;
        if (fz == 0) return (int) Math.floor(h00 * (1 - fx) + terrain.surface(nx * s + s, nz * s) * fx + 0.5);
        if (fx == 0) return (int) Math.floor(h00 * (1 - fz) + terrain.surface(nx * s, nz * s + s) * fz + 0.5);
        double top = h00 * (1 - fx) + terrain.surface(nx * s + s, nz * s) * fx;
        double bottom = terrain.surface(nx * s, nz * s + s) * (1 - fx) + terrain.surface(nx * s + s, nz * s + s) * fx;
        return (int) Math.floor(top * (1 - fz) + bottom * fz + 0.5);
    }

    /**
     * {@link CooperativeCells}, the cold-cell sharing of the stream cache: with eight threads asking for
     * overlapping windows of 240 keys, every key is computed exactly once in total (the contract: a cold area is
     * planned once, not once per chunk), every thread gets every value in key order, helpers really share a cold
     * list, and a failing computation neither loses the value nor blocks the waiting threads.
     */
    private static void cooperativeCells() {
        java.util.concurrent.ConcurrentHashMap<Long, Integer> store = new java.util.concurrent.ConcurrentHashMap<>();
        java.util.concurrent.atomic.AtomicIntegerArray calls = new java.util.concurrent.atomic.AtomicIntegerArray(1000);
        java.util.Set<String> computingThreads = java.util.concurrent.ConcurrentHashMap.newKeySet();
        CooperativeCells<Integer> cells = new CooperativeCells<>(store::get, key -> {
            calls.incrementAndGet((int) key);
            computingThreads.add(Thread.currentThread().getName());
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            int value = (int) key * 3 + 1;
            store.put(key, value);
            return value;
        });
        java.util.concurrent.ExecutorService helpers = java.util.concurrent.Executors.newFixedThreadPool(3, task -> {
            Thread thread = new Thread(task, "cells-helper");
            thread.setDaemon(true);
            return thread;
        });
        int threads = 8;
        java.util.concurrent.ExecutorService callers = java.util.concurrent.Executors.newFixedThreadPool(threads);
        java.util.concurrent.CyclicBarrier start = new java.util.concurrent.CyclicBarrier(threads);
        List<java.util.concurrent.Future<Boolean>> results = new java.util.ArrayList<>();
        for (int t = 0; t < threads; t++) {
            int offset = t * 10;
            results.add(callers.submit(() -> {
                long[] keys = new long[240];
                for (int i = 0; i < keys.length; i++) keys[i] = offset + i;
                start.await();
                List<Integer> values = cells.getAll(keys, () -> helpers, 3, 12);
                boolean ok = values.size() == keys.length;
                for (int i = 0; ok && i < keys.length; i++) ok = values.get(i) == keys[i] * 3 + 1;
                return ok;
            }));
        }
        try {
            for (java.util.concurrent.Future<Boolean> result : results) {
                check(result.get(60, java.util.concurrent.TimeUnit.SECONDS), "every thread gets every value in key order");
            }
        } catch (Exception e) {
            throw new AssertionError("Stream check failed: cooperative cells: " + e, e);
        } finally {
            callers.shutdownNow();
        }
        int keysAsked = 70 + 240, computed = 0, twice = 0;
        for (int key = 0; key < keysAsked; key++) {
            computed += calls.get(key);
            if (calls.get(key) > 1) twice++;
        }
        check(twice == 0, "every cold cell is planned once in total, not once per asking thread: " + twice + " twice");
        check(computed == keysAsked, "cells planned: " + computed + " of " + keysAsked + " asked for");
        check(settled(cells), "no claim is left behind");
        check(cells.shared() > 0, "threads found cells being planned by others: " + cells.shared());
        check(computingThreads.contains("cells-helper"), "helper threads take part in a cold list");
        helpers.shutdownNow();

        // A failing computation: the claiming thread sees the exception, a waiting thread plans the cell itself,
        // and the next ask succeeds.
        java.util.concurrent.atomic.AtomicInteger attempts = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.ConcurrentHashMap<Long, Integer> flaky = new java.util.concurrent.ConcurrentHashMap<>();
        CooperativeCells<Integer> fragile = new CooperativeCells<>(flaky::get, key -> {
            if (attempts.incrementAndGet() == 1) throw new IllegalStateException("planned badly once");
            flaky.put(key, (int) key);
            return (int) key;
        });
        boolean thrown = false;
        try {
            fragile.get(7L);
        } catch (IllegalStateException e) {
            thrown = true;
        }
        check(thrown && settled(fragile), "a failing cell reports to its asker and leaves no claim");
        check(fragile.get(7L) == 7, "the next ask plans it again");
        attempts.set(0);
        flaky.clear();
        List<Integer> values = fragile.getAll(new long[] {1, 2, 3}, () -> Runnable::run, 0, 12);
        check(values.equals(List.of(1, 2, 3)) && settled(fragile),
                "a list survives one failing cell (planned again by the thread that asked): " + values);
    }

    /** True once no claim is left; a helper thread publishes a value a moment before it drops its claim. */
    private static boolean settled(CooperativeCells<?> cells) {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (cells.inFlight() != 0 && System.nanoTime() < deadline) Thread.onSpinWait();
        return cells.inFlight() == 0;
    }

    private static void check(boolean value, String what) {
        if (!value) throw new AssertionError("Stream check failed: " + what);
        checks++;
    }
}
