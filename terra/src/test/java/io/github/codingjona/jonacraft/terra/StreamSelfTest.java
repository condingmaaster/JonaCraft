package io.github.codingjona.jonacraft.terra;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tests {@link StreamPlanner} on synthetic terrain (no Minecraft): determinism, downhill water levels,
 * connected columns that stay under the ground, bounded reach, and the three ways a stream ends.
 */
public final class StreamSelfTest {
    private static final int SEA = 63;
    private static int checks;
    private static int streams;

    public static void main(String[] args) {
        StreamPlanner.Params params = new StreamPlanner.Params(64, 1.0, 100, 230, 64, 8, 12, SEA);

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

        // A high bowl: streams run down its sides and stop in a pond at the bottom (no water level reached).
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

        System.out.println("StreamSelfTest passed: " + checks + " checks, " + streams + " streams (synthetic terrain)");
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

    private static void verify(StreamPlanner.Stream stream, StreamPlanner.Params params, StreamPlanner.Terrain terrain) {
        streams++;
        List<StreamPlanner.Column> columns = stream.columns();
        check(stream.centre() >= params.minNodes() && stream.centre() <= columns.size(), "centre line length");
        StreamPlanner.Column spring = columns.get(0);
        check(spring.x() == stream.springX() && spring.z() == stream.springZ() && spring.water() == stream.springY(),
                "spring is the first column");
        check(stream.springY() + 1 >= params.minSpringY() && stream.springY() + 1 <= params.maxSpringY(),
                "spring height band");
        check(stream.springY() - stream.mouth().water() >= params.minDrop() - 1, "stream falls");
        Set<Long> keys = new HashSet<>();
        for (StreamPlanner.Column column : columns) {
            check(keys.add(StreamPlanner.key(column.x(), column.z())), "column listed once");
            check(Math.abs(column.x() - stream.springX()) <= params.reach()
                    && Math.abs(column.z() - stream.springZ()) <= params.reach(), "within planning reach");
            check(column.x() >= stream.minX() && column.x() <= stream.maxX() && column.z() >= stream.minZ()
                    && column.z() <= stream.maxZ(), "inside bounding box");
            // Water one below the ground, allowing one block for the bilinear lattice heights.
            check(column.water() <= terrain.surface(column.x(), column.z()), "water under the ground surface");
        }
        for (int i = 1; i < stream.centre(); i++) {
            StreamPlanner.Column previous = columns.get(i - 1), current = columns.get(i);
            check(Math.abs(previous.x() - current.x()) + Math.abs(previous.z() - current.z()) == 1,
                    "4-connected centre line");
            check(current.water() <= previous.water(), "water never flows uphill");
        }
    }

    private static void check(boolean value, String what) {
        if (!value) throw new AssertionError("Stream check failed: " + what);
        checks++;
    }
}
