package io.github.codingjona.jonacraft.terra;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Pure checks of the citrine grotto rule ({@link CrystalGrotto}), no Minecraft: every cell it reads and writes lies
 * in the origin's chunk, so changing anything outside that chunk (what neighbouring chunks' decoration does, in
 * whatever order) never changes the result; the random draws are the same whatever the world holds; the clusters
 * sit on air with a stone support; and the sources run the rule after the carvers instead of in a decoration step.
 */
public final class CrystalGrottoSelfTest {
    private static int checks;

    /** A synthetic 3 x 3 chunk area, x and z -16..31 around chunk (0, 0) or any shift of it, y 0..31. */
    private static final int SIDE = 48, HEIGHT = 32;

    public static void main(String[] args) throws Exception {
        inChunk();
        int clusters = 0;
        int[] sizes = new int[3], facings = new int[6];
        for (int shift : new int[] {0, -1, 7, -71}) {
            for (long seed = 1; seed <= 300; seed++) clusters += world(seed, shift * 16, sizes, facings);
        }
        // The rule still grows clusters, of every size and on every face (floors, ceilings, four walls).
        check(clusters > 1000, "clusters grown: " + clusters);
        for (int n : sizes) check(n > clusters / 10, "every size occurs");
        for (int n : facings) check(n > clusters / 20, "every facing occurs");
        sources();
        System.out.println("CrystalGrottoSelfTest passed: " + checks + " checks (" + clusters
                + " clusters; sizes small/medium/large " + sizes[0] + "/" + sizes[1] + "/" + sizes[2] + ")");
    }

    private static void inChunk() {
        check(CrystalGrotto.inChunk(0, 0, 15, 15) && !CrystalGrotto.inChunk(0, 0, 16, 0)
                && !CrystalGrotto.inChunk(0, 0, 0, -1), "chunk (0, 0) is 0..15");
        // Negative coordinates: chunk -71 covers x -1136..-1121.
        check(CrystalGrotto.inChunk(-1130, -200, -1136, -208) && CrystalGrotto.inChunk(-1130, -200, -1121, -193)
                && !CrystalGrotto.inChunk(-1130, -200, -1137, -200) && !CrystalGrotto.inChunk(-1130, -200, -1120, -200)
                && !CrystalGrotto.inChunk(-1130, -200, -1130, -209), "negative chunk borders");
        for (int x = -40; x < 40; x++) {
            for (int z = -40; z < 40; z++) {
                check(CrystalGrotto.inChunk(x, z, Math.floorDiv(x, 16) * 16, Math.floorDiv(z, 16) * 16 + 15),
                        "same chunk as its corner");
            }
        }
    }

    /** One random cave world: plans every origin of the centre chunk twice, with everything outside it redrawn. */
    private static int world(long seed, int base, int[] sizes, int[] facings) {
        Random random = new Random(seed);
        byte[] cells = new byte[SIDE * SIDE * HEIGHT];
        // Caves: about 40 % air in blobs, the rest stone, some "other" blocks (ores, lichen) that are neither.
        for (int i = 0; i < cells.length; i++) cells[i] = STONE;
        for (int blob = 0; blob < 40; blob++) {
            int cx = random.nextInt(SIDE), cy = random.nextInt(HEIGHT), cz = random.nextInt(SIDE);
            int r = 2 + random.nextInt(4);
            for (int x = cx - r; x <= cx + r; x++) {
                for (int y = cy - r; y <= cy + r; y++) {
                    for (int z = cz - r; z <= cz + r; z++) {
                        if (x < 0 || y < 0 || z < 0 || x >= SIDE || y >= HEIGHT || z >= SIDE) continue;
                        if ((x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz) <= r * r) {
                            cells[index(x, y, z)] = AIR;
                        }
                    }
                }
            }
        }
        for (int i = 0; i < cells.length; i++) if (random.nextInt(20) == 0) cells[i] = OTHER;
        byte[] other = cells.clone();
        // Everything outside the centre chunk is redrawn: what neighbouring chunks might look like after their
        // decoration, in another run.
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z++) {
                if (x >= 16 && x < 32 && z >= 16 && z < 32) continue;
                for (int y = 0; y < HEIGHT; y++) other[index(x, y, z)] = (byte) random.nextInt(3);
            }
        }
        int total = 0;
        for (int attempt = 0; attempt < 12; attempt++) {
            int ox = base + random.nextInt(16), oy = 6 + random.nextInt(20), oz = base + random.nextInt(16);
            long drawSeed = random.nextLong();
            int[] drawsA = new int[1], drawsB = new int[1];
            List<int[]> readsA = new ArrayList<>();
            var a = CrystalGrotto.plan(ox, oy, oz, 5, 64, draws(drawSeed, drawsA), view(cells, base, readsA));
            var b = CrystalGrotto.plan(ox, oy, oz, 5, 64, draws(drawSeed, drawsB), view(other, base, new ArrayList<>()));
            check(a.equals(b), "same clusters whatever lies outside the chunk");
            check(drawsA[0] == drawsB[0] && drawsA[0] == 64 * (3 + 5 + 1), "same draws whatever the world holds");
            for (int[] read : readsA) check(CrystalGrotto.inChunk(ox, oz, read[0], read[2]), "every read in the chunk");
            Set<List<Integer>> seen = new HashSet<>();
            for (CrystalGrotto.Cluster cluster : a) {
                check(CrystalGrotto.inChunk(ox, oz, cluster.x(), cluster.z()), "every write in the chunk");
                check(seen.add(List.of(cluster.x(), cluster.y(), cluster.z())), "one cluster per cell");
                check(cells[index(cluster.x() - base + 16, cluster.y(), cluster.z() - base + 16)] == AIR,
                        "clusters grow in air");
                int[] step = CrystalGrotto.FACE_STEPS[cluster.facing() ^ 1];
                int sx = cluster.x() + step[0], sy = cluster.y() + step[1], sz = cluster.z() + step[2];
                check(CrystalGrotto.inChunk(ox, oz, sx, sz)
                        && cells[index(sx - base + 16, sy, sz - base + 16)] == STONE, "support is stone in the chunk");
                int dx = cluster.x() - ox, dy = cluster.y() - oy, dz = cluster.z() - oz;
                check(dx * dx + dy * dy + dz * dz <= 25, "within the radius");
                sizes[cluster.size()]++;
                facings[cluster.facing()]++;
            }
            total += a.size();
        }
        return total;
    }

    private static final byte AIR = 0, STONE = 1, OTHER = 2;

    private static int index(int x, int y, int z) {
        return (y * SIDE + z) * SIDE + x;
    }

    private static CrystalGrotto.Draws draws(long seed, int[] count) {
        Random random = new Random(seed);
        return new CrystalGrotto.Draws() {
            @Override public int nextInt(int bound) {
                count[0]++;
                return random.nextInt(bound);
            }

            @Override public double nextDouble() {
                count[0]++;
                return random.nextDouble();
            }
        };
    }

    /** World view; block (base, base) is local (16, 16), the corner of the centre chunk. */
    private static CrystalGrotto.Cells view(byte[] cells, int base, List<int[]> reads) {
        return new CrystalGrotto.Cells() {
            byte at(int x, int y, int z) {
                reads.add(new int[] {x, y, z});
                int lx = x - base + 16, lz = z - base + 16;
                if (lx < 0 || lz < 0 || lx >= SIDE || lz >= SIDE || y < 0 || y >= HEIGHT) return OTHER;
                return cells[index(lx, y, lz)];
            }

            @Override public boolean air(int x, int y, int z) {
                return at(x, y, z) == AIR;
            }

            @Override public boolean support(int x, int y, int z, int face) {
                return at(x, y, z) == STONE;
            }
        };
    }

    /**
     * The world side: the grotto runs from the after-carvers tag through the chunk-local region, no biome lists it,
     * and it is no longer appended to a decoration step; the clusters are protected from later features.
     */
    private static void sources() throws Exception {
        Path root = Path.of("src", "main");
        if (!Files.isDirectory(root)) root = Path.of("terra", "src", "main");
        check(Files.isDirectory(root), "terra sources found");
        Path java = root.resolve("java/io/github/codingjona/jonacraft/terra/fabric");
        String worldgen = read(java.resolve("worldgen/TerraWorldgen.java"));
        check(!worldgen.contains("CRYSTAL_FEATURE)") && !worldgen.contains("UNDERGROUND_DECORATION"),
                "the grotto is not added to a decoration step");
        String mixin = read(java.resolve("mixin/ChunkStatusTasksMixin.java"));
        check(mixin.contains("\"generateCarvers\"") && mixin.contains("AfterCarvers.place"), "runs after the carvers");
        check(read(root.resolve("resources/jonacraft_terra.mixins.json")).contains("\"ChunkStatusTasksMixin\""),
                "mixin registered");
        String tag = read(root.resolve("resources/data/jonacraft_terra/tags/worldgen/placed_feature/after_carvers.json"));
        check(tag.contains("\"jonacraft_terra:" + TerraIds.CRYSTAL_FEATURE + "\""), "grotto in the after-carvers tag");
        String protect = read(root.resolve("resources/data/minecraft/tags/block/features_cannot_replace.json"));
        check(protect.contains("\"replace\": false"), "protection tag adds to vanilla");
        for (String cluster : TerraIds.CITRINE_CLUSTERS) {
            check(protect.contains("\"jonacraft_terra:" + cluster + "\""), cluster + " protected from later features");
        }
        String region = read(java.resolve("worldgen/ChunkLocalRegion.java"));
        for (String method : List.of("getBlockState(", "getFluidState(", "setBlock(", "isStateAtPosition(",
                "getNoiseBiome(", "getBlockEntity(", "getHeight(")) {
            check(region.contains("@Override public") && region.contains(method), "chunk-local region cuts " + method);
        }
        int biomes = 0;
        try (Stream<Path> files = Files.list(root.resolve("resources/data/jonacraft_terra/worldgen/biome"))) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.toString().replace('\\', '/');
                check(name.endsWith(".json"), "biome file " + name);
                check(!read(file).contains("jonacraft_terra:" + TerraIds.CRYSTAL_FEATURE), name + " does not list the grotto");
                biomes++;
            }
        }
        check(biomes >= 4, "biome files scanned");
    }

    private static String read(Path file) throws Exception {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private static void check(boolean value, String what) {
        if (!value) throw new AssertionError("Crystal grotto check failed: " + what);
        checks++;
    }
}
