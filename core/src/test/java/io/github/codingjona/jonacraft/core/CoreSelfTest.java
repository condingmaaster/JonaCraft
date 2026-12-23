package io.github.codingjona.jonacraft.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

public final class CoreSelfTest {
    private static int checks;
    public static void main(String[] args) throws Exception {
        config();
        fairnessAndBackpressure();
        failureAndCancellation();
        timeBudget();
        prioritiesAndStaleness();
        moduleLimit();
        diagnostics();
        owningThread();
        capabilities();
        persistence();
        migrations();
        scopedSeeds();
        profiles();
        perfLedger();
        guidePages();
        seasons();
        System.out.println("CoreSelfTest passed: " + checks + " checks");
    }

    private static void config() throws Exception {
        Properties p = new Properties();
        equal(CoreConfig.defaults(), CoreConfig.parse(p));
        p.setProperty("queueCapacity", "oops");
        throwsType(IllegalArgumentException.class, () -> CoreConfig.parse(p));
        p.setProperty("queueCapacity", "1");
        throwsType(IllegalArgumentException.class, () -> CoreConfig.parse(p));
        Path dir = Files.createTempDirectory("jc-core-test");
        Path file = dir.resolve("core.properties");
        try {
            equal(CoreConfig.defaults(), CoreConfig.load(file));
            equal(CoreConfig.defaults(), CoreConfig.load(file));
            Files.writeString(file, "schemaVersion=99\n");
            throwsType(IllegalArgumentException.class, () -> CoreConfig.load(file));
            equal("schemaVersion=99\n", Files.readString(file));
            Files.write(file, new byte[CoreConfig.MAX_FILE_BYTES + 1]);
            throwsType(java.io.IOException.class, () -> CoreConfig.load(file));
            equal((long) CoreConfig.MAX_FILE_BYTES + 1, Files.size(file));
            Files.write(file, new byte[]{(byte) 0xc3, 0x28});
            throwsType(java.io.IOException.class, () -> CoreConfig.load(file));
        } finally {
            Files.deleteIfExists(file); Files.deleteIfExists(dir);
        }
    }

    private static void fairnessAndBackpressure() {
        TickScheduler s = new TickScheduler(new CoreConfig(1, 4, 2, 2, 1_000_000), () -> 0L, e -> {});
        List<String> order = new ArrayList<>();
        check(s.submit("a", () -> order.add("a1")));
        check(s.submit("a", () -> order.add("a2")));
        check(!s.submit("a", () -> {}));
        check(s.submit("b", () -> order.add("b1")));
        check(s.submit("b", () -> order.add("b2")));
        check(!s.submit("c", () -> {}));
        s.runTick();
        equal(List.of("a1", "b1"), order);
        equal(2, s.metrics().pending());
        s.runTick();
        equal(List.of("a1", "b1", "a2", "b2"), order);
        equal(0, s.metrics().pending());
        equal(2L, s.metrics().rejected());
        throwsType(IllegalArgumentException.class, () -> s.submit("BAD", () -> {}));
    }

    private static void failureAndCancellation() {
        List<RuntimeException> errors = new ArrayList<>();
        TickScheduler s = new TickScheduler(CoreConfig.defaults(), () -> 0L, errors::add);
        check(s.submit("a", () -> { throw new IllegalStateException("expected"); }));
        check(s.submit("a", () -> s.submit("b", () -> {})));
        s.runTick();
        equal(1, errors.size()); equal(1L, s.metrics().failed());
        equal(3L, s.metrics().executed());
        check(s.submit("a", () -> {}));
        s.clear();
        equal(1L, s.metrics().canceled()); equal(0, s.metrics().pending());
    }

    private static void timeBudget() {
        AtomicLong clock = new AtomicLong();
        TickScheduler s = new TickScheduler(new CoreConfig(1, 8, 8, 8, 100_000), clock::get, e -> {});
        check(s.submit("a", () -> clock.addAndGet(100_000)));
        check(s.submit("a", () -> {}));
        s.runTick();
        equal(1, s.metrics().pending());
        s.runTick();
        equal(0, s.metrics().pending());
    }

    private static void prioritiesAndStaleness() {
        AtomicLong clock = new AtomicLong();
        List<String> order = new ArrayList<>();
        List<RuntimeException> errors = new ArrayList<>();
        TickScheduler s = new TickScheduler(new CoreConfig(1, 16, 8, 16, 100_000), clock::get, errors::add);
        check(s.submit("a", () -> order.add("normal")));
        for (int i = 0; i < 4; i++) {
            int n = i;
            check(s.submit("a", TickScheduler.Priority.URGENT, () -> true,
                    () -> { order.add("urgent" + n); clock.addAndGet(10); }));
        }
        check(s.submit("b", () -> order.add("b")));
        check(s.submit("b", TickScheduler.Priority.NORMAL, () -> false,
                () -> { throw new AssertionError("stale work ran"); }));
        check(s.submit("b", TickScheduler.Priority.NORMAL,
                () -> { throw new IllegalStateException("guard"); }, () -> {}));
        s.runTick();
        equal(List.of("urgent0", "b", "urgent1", "urgent2", "normal", "urgent3"), order);
        equal(7L, s.metrics().executed());
        equal(1L, s.metrics().canceled());
        equal(1L, s.metrics().failed());
        equal(1, errors.size());
        var a = s.moduleMetrics().get("a");
        equal(5L, a.executed()); equal(40L, a.totalNanos()); equal(10L, a.maxNanos());
        equal(1L, s.moduleMetrics().get("b").canceled());
        check(s.submit("a", () -> {})); check(s.submit("b", () -> order.add("after")));
        equal(1, s.cancelModule("a")); equal(0, s.cancelModule("a"));
        s.runTick();
        equal("after", order.getLast());
        equal(0, s.metrics().pending());
        equal(s.metrics().accepted(), s.metrics().executed() + s.metrics().canceled());
        equal(5L, a.executed()); // immutable historical snapshot
        throwsType(UnsupportedOperationException.class, () -> s.moduleMetrics().clear());
    }

    private static void moduleLimit() {
        TickScheduler s = new TickScheduler(CoreConfig.defaults(), () -> 0L, e -> {});
        for (int i = 0; i < TickScheduler.MAX_TRACKED_MODULES; i++) {
            check(s.submit("m" + i, () -> {}));
        }
        s.clear();
        equal(TickScheduler.MAX_TRACKED_MODULES, s.moduleMetrics().size());
        check(!s.submit("overflow", () -> {}));
        check(s.submit("m0", () -> {}));
        s.runTick();
        equal(1L, s.metrics().executed());
    }

    private static void diagnostics() {
        AtomicLong clock = new AtomicLong();
        TickScheduler s = new TickScheduler(CoreConfig.defaults(), clock::get, e -> {});
        for (int i = 0; i < 20; i++) check(s.submit("module_" + i, () -> {}));
        check(s.submit("heavy", () -> clock.addAndGet(42)));
        s.runTick();
        List<String> lines = CoreDiagnostics.describe(s);
        equal(18, lines.size());
        check(lines.getFirst().contains("pending=0"));
        check(lines.get(1).startsWith("heavy:"));
        check(lines.getLast().endsWith("5"));
        throwsType(UnsupportedOperationException.class, () -> lines.clear());
    }

    private static void owningThread() throws InterruptedException {
        TickScheduler s = new TickScheduler(CoreConfig.defaults(), e -> {});
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try { s.submit("a", () -> {}); } catch (Throwable t) { error.set(t); }
        });
        thread.start(); thread.join();
        check(error.get() instanceof IllegalStateException);
    }

    private static void capabilities() {
        CapabilityRegistry r = new CapabilityRegistry();
        var key = new CapabilityRegistry.Key<>("test:service", 1, String.class);
        check(r.find(key).isEmpty());
        r.register(key, "hello");
        equal("hello", r.find(key).orElseThrow());
        check(r.find(new CapabilityRegistry.Key<>("test:service", 2, String.class)).isEmpty());
        throwsType(IllegalStateException.class, () -> r.register(key, "duplicate"));
        throwsType(IllegalArgumentException.class, () -> r.find(new CapabilityRegistry.Key<>("test:service", 1, Integer.class)));
        r.freeze();
        throwsType(IllegalStateException.class, () -> r.register(new CapabilityRegistry.Key<>("test:other", 1, String.class), "late"));
    }

    private static void persistence() throws Exception {
        Path dir = Files.createTempDirectory("jc-state-test");
        try {
            VersionedStateStore store = new VersionedStateStore(dir, 32);
            check(store.read("wildlife", "memory").isEmpty());
            byte[] original = {1, 2, 3};
            VersionedStateStore.Payload payload = new VersionedStateStore.Payload(1, original);
            original[0] = 9;
            byte[] returned = payload.bytes(); returned[1] = 9;
            store.write("wildlife", "memory", payload);
            var first = store.read("wildlife", "memory").orElseThrow();
            equal(1, first.schema());
            check(java.util.Arrays.equals(new byte[]{1, 2, 3}, first.bytes()));
            store.write("wildlife", "memory", new VersionedStateStore.Payload(2, new byte[]{4}));
            var second = store.read("wildlife", "memory").orElseThrow();
            equal(2, second.schema());
            check(java.util.Arrays.equals(new byte[]{4}, second.bytes()));
            throwsType(IllegalArgumentException.class, () -> store.write("wildlife", "memory",
                    new VersionedStateStore.Payload(2, new byte[33])));
            equal(2, store.read("wildlife", "memory").orElseThrow().schema());
            throwsType(IllegalArgumentException.class, () -> store.read("..", "memory"));
            Path saved = dir.resolve("wildlife").resolve("memory.jcs");
            byte[] corrupted = Files.readAllBytes(saved);
            corrupted[16] ^= 1;
            Files.write(saved, corrupted);
            throwsType(java.io.IOException.class, () -> store.read("wildlife", "memory"));
            try (var stream = Files.list(saved.getParent())) {
                equal(1L, stream.count());
            }
        } finally {
            try (var stream = Files.walk(dir)) {
                for (Path path : stream.sorted(java.util.Comparator.reverseOrder()).toList())
                    Files.deleteIfExists(path);
            }
        }
    }

    private static void migrations() throws Exception {
        var old = new VersionedStateStore.Payload(1, new byte[]{1});
        java.util.Map<Integer, java.util.function.UnaryOperator<byte[]>> steps = java.util.Map.of(
            1, data -> { data[0]++; return data; },
            2, data -> new byte[]{data[0], 3});
        var result = StateMigration.migrate(old, 3, 8, steps);
        equal(3, result.schema());
        check(java.util.Arrays.equals(new byte[]{2, 3}, result.bytes()));
        check(java.util.Arrays.equals(new byte[]{1}, old.bytes()));
        equal(1, StateMigration.migrate(old, 1, 8, steps).schema());
        throwsType(java.io.IOException.class, () -> StateMigration.migrate(old, 4, 8, steps));
        throwsType(java.io.IOException.class, () -> StateMigration.migrate(result, 2, 8, steps));
        throwsType(java.io.IOException.class, () -> StateMigration.migrate(old, 3, 1, steps));
        throwsType(java.io.IOException.class, () -> StateMigration.migrate(old, 100, 8, steps));
        throwsType(java.io.IOException.class, () -> StateMigration.migrate(old, 2, 8,
                java.util.Map.of(1, data -> { throw new IllegalStateException("bad codec"); })));
    }

    private static void scopedSeeds() {
        long first = ScopedSeed.derive(42, "terra:height", 1, -32, 99);
        equal(-7309619572170040935L, first);
        equal(first, ScopedSeed.derive(42, "terra:height", 1, -32, 99));
        check(first != ScopedSeed.derive(43, "terra:height", 1, -32, 99));
        check(first != ScopedSeed.derive(42, "terra:river", 1, -32, 99));
        check(first != ScopedSeed.derive(42, "terra:height", 1, 99, -32));
        check(first != ScopedSeed.derive(42, "terra:height", 1, -32, 99, 0));
        check(ScopedSeed.derive(Long.MIN_VALUE, "wildlife:needs", Long.MAX_VALUE) ==
              ScopedSeed.derive(Long.MIN_VALUE, "wildlife:needs", Long.MAX_VALUE));
        throwsType(IllegalArgumentException.class, () -> ScopedSeed.derive(42, "INVALID"));
        throwsType(IllegalArgumentException.class, () -> ScopedSeed.derive(42, "terra", new long[17]));
    }

    private static void profiles() throws Exception {
        equal(PerformanceProfile.BALANCED, CoreConfig.defaults().profile());
        equal(PerformanceProfile.BALANCED, PerformanceProfile.parse(null));
        equal(PerformanceProfile.BALANCED, PerformanceProfile.parse("  "));
        equal(PerformanceProfile.PERFORMANCE, PerformanceProfile.parse("Performance"));
        equal(PerformanceProfile.ULTRA, PerformanceProfile.parse(" ultra "));
        equal(PerformanceProfile.PERFORMANCE, PerformanceProfile.parse("low"));
        throwsType(IllegalArgumentException.class, () -> PerformanceProfile.parse("fast"));
        for (PerformanceProfile p : PerformanceProfile.values()) equal(p, PerformanceProfile.parse(p.id()));
        equal("jonacraft_core:performance_profile", PerformanceProfile.SHARE_KEY);
        Properties p = new Properties();
        p.setProperty("profile", "performance");
        equal(PerformanceProfile.PERFORMANCE, CoreConfig.parse(p).profile());
        // The profile never changes the scheduler limits.
        CoreConfig low = CoreConfig.parse(p);
        CoreConfig d = CoreConfig.defaults();
        check(low.queueCapacity() == d.queueCapacity() && low.budgetNanos() == d.budgetNanos()
                && low.maxTasksPerTick() == d.maxTasksPerTick() && low.perModuleCapacity() == d.perModuleCapacity());
        check(low.profileWarning() == null);
        // A typo in the profile falls back to balanced with a warning and keeps the scheduler settings.
        p.setProperty("profile", "turbo");
        p.setProperty("maxTasksPerTick", "32");
        CoreConfig typo = CoreConfig.parse(p);
        equal(PerformanceProfile.BALANCED, typo.profile());
        equal(32, typo.maxTasksPerTick());
        check(typo.profileWarning() != null && typo.profileWarning().contains("turbo"));
        // A bad scheduler value still rejects the file (the caller uses the defaults).
        p.setProperty("maxTasksPerTick", "many");
        throwsType(IllegalArgumentException.class, () -> CoreConfig.parse(p));
        // The written default file names the profile and parses back to the defaults.
        Path dir = Files.createTempDirectory("jc-core-profile");
        Path file = dir.resolve("core.properties");
        try {
            equal(CoreConfig.defaults(), CoreConfig.load(file));
            check(Files.readString(file).contains("profile=balanced"));
            check(Files.readString(file).contains("diagnostics.hooks=false"));
            check(!PerfHooks.requested(null, file));
            Files.writeString(file, Files.readString(file).replace("diagnostics.hooks=false", "diagnostics.hooks=true"));
            check(PerfHooks.requested(null, file));
            check(PerfHooks.requested("true", null) && !PerfHooks.requested("false", file)
                    && !PerfHooks.requested(null, null) && !PerfHooks.requested(null, dir.resolve("missing")));
            Files.writeString(file, Files.readString(file).replace("profile=balanced", "profile=ultra"));
            equal(PerformanceProfile.ULTRA, CoreConfig.load(file).profile());
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }

    private static void perfLedger() {
        equal(PerfLedger.MODULES.indexOf("wildlife"),
                PerfLedger.moduleIndex("io.github.codingjona.jonacraft.wildlife.entity.FishSchoolGoal"));
        equal(PerfLedger.MODULES.indexOf("industry"),
                PerfLedger.moduleIndex("io.github.codingjona.jonacraft.industry.BeltBlockEntity"));
        equal(PerfLedger.VANILLA, PerfLedger.moduleIndex("net.minecraft.world.entity.ai.goal.FloatGoal"));
        equal(PerfLedger.VANILLA, PerfLedger.moduleIndex("io.github.codingjona.jonacraft.example.CoreExample"));
        equal(PerfLedger.VANILLA, PerfLedger.moduleIndex("io.github.codingjona.jonacraft"));
        equal(PerfLedger.VANILLA, PerfLedger.moduleIndex(null));
        equal(PerfLedger.MODULES.indexOf("terra"), PerfLedger.namespaceIndex("jonacraft_terra"));
        equal(PerfLedger.VANILLA, PerfLedger.namespaceIndex("minecraft"));
        equal(PerfLedger.VANILLA, PerfLedger.namespaceIndex("jonacraft_unknown"));

        PerfLedger ledger = new PerfLedger();
        int w = PerfLedger.MODULES.indexOf("wildlife");
        int i = PerfLedger.MODULES.indexOf("industry");
        equal(0L, ledger.tickPercentile(95));
        // Tick 1: a goal (1000 ns) containing a path search (400 ns, nested), and a belt (300 ns).
        ledger.record(w, PerfLedger.Section.PATH, 400, false);
        ledger.record(w, PerfLedger.Section.GOAL, 1000, true);
        ledger.record(i, PerfLedger.Section.BLOCK_ENTITY, 300, true);
        ledger.endTick(5_000_000);
        // Tick 2: two goals.
        ledger.record(w, PerfLedger.Section.GOAL, 200, true);
        ledger.record(w, PerfLedger.Section.GOAL, 300, true);
        ledger.endTick(1_000_000);
        equal(2L, ledger.ticks());
        equal(1500L, ledger.total(w, PerfLedger.Section.GOAL));
        equal(3L, ledger.calls(w, PerfLedger.Section.GOAL));
        equal(1000L, ledger.worstNanos(w, PerfLedger.Section.GOAL));
        equal(2L, ledger.worstCalls(w, PerfLedger.Section.GOAL));
        equal(400L, ledger.total(w, PerfLedger.Section.PATH));
        // Nested path time is not counted twice in the module total.
        equal(1500L, ledger.exclusive(w));
        equal(1000L, ledger.exclusiveWorst(w));
        equal(300L, ledger.exclusive(i));
        check(Math.abs(ledger.meanTickNanos() - 3_000_000.0) < 1e-6);
        equal(5_000_000L, ledger.maxTickNanos());
        equal(1_000_000L, ledger.tickPercentile(50));
        equal(5_000_000L, ledger.tickPercentile(95));
        equal(1_000_000L, ledger.tickPercentile(0));
        // Negative or out-of-range input is clamped, never thrown.
        ledger.record(-5, PerfLedger.Section.ENTITY, -10, true);
        equal(0L, ledger.total(PerfLedger.VANILLA, PerfLedger.Section.ENTITY));
        equal(1L, ledger.calls(PerfLedger.VANILLA, PerfLedger.Section.ENTITY));
        // World generation: stages and outermost features, from any thread.
        ledger.recordStage(PerfLedger.Stage.NOISE, 2_000_000);
        ledger.recordStage(PerfLedger.Stage.NOISE, 4_000_000);
        equal(2L, ledger.stageCount(PerfLedger.Stage.NOISE));
        equal(6_000_000L, ledger.stageTotal(PerfLedger.Stage.NOISE));
        equal(4_000_000L, ledger.stageMax(PerfLedger.Stage.NOISE));
        ledger.recordFeature(PerfLedger.MODULES.indexOf("terra"), 700);
        equal(1L, ledger.featureCount(PerfLedger.MODULES.indexOf("terra")));
        equal(700L, ledger.featureMax(PerfLedger.MODULES.indexOf("terra")));
        check(ledger.featureWorstName(PerfLedger.MODULES.indexOf("terra")) == null);
        ledger.recordFeature(PerfLedger.MODULES.indexOf("terra"), 900, "jonacraft_terra:slow");
        ledger.recordFeature(PerfLedger.MODULES.indexOf("terra"), 800, "jonacraft_terra:fast");
        equal(900L, ledger.featureMax(PerfLedger.MODULES.indexOf("terra")));
        check("jonacraft_terra:slow".equals(ledger.featureWorstName(PerfLedger.MODULES.indexOf("terra"))));
        equal(3L, ledger.featureCount(PerfLedger.MODULES.indexOf("terra")));
        List<String> lines = ledger.describe();
        check(lines.stream().anyMatch(l -> l.startsWith("perf worldgen features terra:")
                && l.endsWith("(jonacraft_terra:slow)")));
        check(lines.stream().noneMatch(l -> l.startsWith("perf worldgen terrain digest")));
        // Terrain digest: independent of the order chunks finish in, sensitive to content and position.
        PerfLedger d1 = new PerfLedger(), d2 = new PerfLedger(), d3 = new PerfLedger(), d4 = new PerfLedger();
        d1.recordTerrain(1, 2, 11L);
        d1.recordTerrain(-3, 4, 22L);
        d2.recordTerrain(-3, 4, 22L);
        d2.recordTerrain(1, 2, 11L);
        d3.recordTerrain(1, 2, 12L);
        d3.recordTerrain(-3, 4, 22L);
        d4.recordTerrain(2, 1, 11L);
        d4.recordTerrain(-3, 4, 22L);
        equal(d1.terrainDigest(), d2.terrainDigest());
        equal(2L, d1.terrainChunks());
        check(d1.terrainDigest() != d3.terrainDigest() && d1.terrainDigest() != d4.terrainDigest());
        check(d1.describe().stream().anyMatch(l -> l.startsWith("perf worldgen terrain digest: ")
                && l.endsWith(" over 2 chunks")));
        check(lines.get(0).startsWith("perf: ticks=2 mspt mean=3.00"));
        check(lines.stream().anyMatch(l -> l.startsWith("perf wildlife: total") && l.contains("path")));
        check(lines.stream().anyMatch(l -> l.startsWith("perf worldgen noise: chunks=2")));
        check(lines.stream().noneMatch(l -> l.startsWith("perf combat")));
        // Per-feature lines: costliest first, bounded.
        Object featureA = new Object(), featureB = new Object();
        PerfLedger perFeature = new PerfLedger(1);
        for (int filler = 0; filler < PerfLedger.TOP_FEATURES + 5; filler++) {
            perFeature.recordFeatureStat(new Object(), () -> "minecraft:filler", 10);
        }
        perFeature.recordFeatureStat(featureA, () -> "minecraft:small", 1_000);
        perFeature.recordFeatureStat(featureB, () -> "minecraft:big", 5_000_000);
        perFeature.recordFeatureStat(featureB, () -> "never asked", 7_000_000);
        List<String> featureLines = perFeature.describe().stream()
                .filter(l -> l.startsWith("perf worldgen feature ")).toList();
        equal(PerfLedger.TOP_FEATURES, featureLines.size());
        check(featureLines.get(0).startsWith("perf worldgen feature minecraft:big: placements=2 "));
        check(featureLines.get(0).endsWith("max 7.000"));
        check(featureLines.stream().anyMatch(l -> l.startsWith("perf worldgen feature minecraft:small:")));
        check(lines.size() <= 1 + PerfLedger.MODULES.size() + PerfLedger.Stage.values().length
                + PerfLedger.MODULES.size() + PerfLedger.TOP_FEATURES);
        // The tick sample ring is bounded; percentiles stay defined after it wraps.
        PerfLedger wrap = new PerfLedger();
        for (int t = 0; t < PerfLedger.MAX_TICK_SAMPLES + 10; t++) wrap.endTick(t < 10 ? 99_000_000L : 1_000L);
        equal(1_000L, wrap.tickPercentile(99.9));
        equal(99_000_000L, wrap.maxTickNanos());
        // Normal players never start a measurement: the placeholder ledger stays tiny, start() allocates the ring.
        equal(1, PerfProbe.ledger().tickCapacity());
        equal(PerfLedger.MAX_TICK_SAMPLES, new PerfLedger().tickCapacity());
        PerfLedger tiny = new PerfLedger(1);
        tiny.endTick(5L);
        tiny.endTick(7L);
        equal(7L, tiny.tickPercentile(50));
        // A section that never exits (it threw) is repaired by the enclosing exit.
        int terra = PerfLedger.MODULES.indexOf("terra"), wildlife = PerfLedger.MODULES.indexOf("wildlife");
        long outer = PerfProbe.enter(terra);
        PerfProbe.enter(wildlife);
        equal(wildlife, PerfProbe.currentModule());
        PerfProbe.exit(terra, PerfLedger.Section.GOAL, outer);
        equal(PerfLedger.VANILLA, PerfProbe.currentModule());
        check(outer != 0L);
        // Digest: an all-air section in one multiplication equals 4096 single FNV steps.
        long h = 0x1234_5678_9abc_def0L, loop = h;
        for (int k = 0; k < 4096; k++) loop = (loop ^ 0) * 0x100000001b3L;
        equal(loop, BlockDigest.airSection(h, 0));
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("check failed");
        checks++;
    }

    private static void equal(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual))
            throw new AssertionError("Expected " + expected + ", got " + actual);
        checks++;
    }

    private static void seasons() {
        int d = 8;
        long day = Seasons.TICKS_PER_DAY;
        check(Seasons.season(0, d) == Seasons.Season.SPRING);
        check(Seasons.season(8 * day, d) == Seasons.Season.SUMMER);
        check(Seasons.season(16 * day, d) == Seasons.Season.AUTUMN);
        check(Seasons.season(24 * day, d) == Seasons.Season.WINTER);
        check(Seasons.season(32 * day, d) == Seasons.Season.SPRING);
        check(Seasons.dayInSeason(0, d) == 1 && Seasons.dayInSeason(8 * day - 1, d) == 8 && Seasons.dayInSeason(8 * day, d) == 1);
        check(Seasons.season(-5, d) == Seasons.Season.SPRING);
        // Midsummer is warmest and fastest, midwinter coldest and slowest, the middle of spring is neutral.
        double summer = Seasons.temperatureOffset(12 * day, d);
        double winter = Seasons.temperatureOffset(28 * day, d);
        check(Math.abs(summer - Seasons.TEMPERATURE_AMPLITUDE) < 1e-9 && Math.abs(winter + Seasons.TEMPERATURE_AMPLITUDE) < 1e-9);
        check(Math.abs(Seasons.temperatureOffset(4 * day, d)) < 1e-9);
        check(Math.abs(Seasons.growthFactor(12 * day, d) - 1.45) < 1e-9 && Math.abs(Seasons.growthFactor(28 * day, d) - 0.55) < 1e-9);
        // Smooth: no step larger than a small fraction of the amplitude between neighbouring ticks, any year length.
        for (int days : new int[] {1, 2, 5, 8, 64}) {
            double last = Seasons.temperatureOffset(0, days);
            for (long t = 1000; t < 6L * Seasons.yearLength(days) * day; t += 1000) {
                double now = Seasons.temperatureOffset(t, days);
                check(Math.abs(now - last) < 0.05 && Math.abs(now) <= Seasons.TEMPERATURE_AMPLITUDE + 1e-9);
                double growth = Seasons.growthFactor(t, days);
                check(growth >= 0.55 - 1e-9 && growth <= 1.45 + 1e-9);
                last = now;
            }
        }
        // The year repeats exactly.
        check(Math.abs(Seasons.temperatureOffset(5 * day, d) - Seasons.temperatureOffset(37 * day, d)) < 1e-9);
        // Config: defaults, clamping, nonsense.
        var props = new java.util.Properties();
        check(SeasonsConfig.parse(props).equals(SeasonsConfig.defaults()));
        props.setProperty("days_per_season", "1000");
        check(SeasonsConfig.parse(props).daysPerSeason() == Seasons.MAX_DAYS);
        props.setProperty("days_per_season", "0");
        check(SeasonsConfig.parse(props).daysPerSeason() == Seasons.MIN_DAYS);
        props.setProperty("days_per_season", "seven");
        props.setProperty("enabled", "false");
        check(SeasonsConfig.parse(props).daysPerSeason() == Seasons.DEFAULT_DAYS && !SeasonsConfig.parse(props).enabled());
        for (String lang : new String[] {"en_us", "de_de"}) {
            String text;
            try {
                text = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/jonacraft_core/lang/" + lang + ".json"));
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            }
            for (String key : new String[] {"spring", "summer", "autumn", "winter", "now", "off"}) check(text.contains("jonacraft_core.season." + key));
        }
    }

    private static void guidePages() throws Exception {
        var keys = GuidePages.pageKeys();
        check(keys.size() == GuidePages.COUNT);
        check(keys.stream().distinct().count() == keys.size());
        for (String lang : new String[] {"en_us", "de_de"}) {
            var file = java.nio.file.Path.of("src/main/resources/assets/jonacraft_core/lang/" + lang + ".json");
            var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject();
            for (String key : keys) {
                check(json.has(key));
                int length = json.get(key).getAsString().length();
                check(length > 20 && length <= GuidePages.MAX_PAGE_CHARS);
            }
        }
    }

    @FunctionalInterface interface Throwing { void run() throws Exception; }
    private static void throwsType(Class<? extends Throwable> expected, Throwing body) {
        try {
            body.run();
        } catch (Throwable failure) {
            if (!expected.isInstance(failure)) throw new AssertionError("Unexpected exception", failure);
            checks++;
            return;
        }
        throw new AssertionError("Expected " + expected.getName());
    }
}

