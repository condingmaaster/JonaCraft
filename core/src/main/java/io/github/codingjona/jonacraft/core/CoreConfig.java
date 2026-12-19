package io.github.codingjona.jonacraft.core;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

/**
 * Global runtime safety limits. Invalid configuration is not silently rewritten. An invalid scheduler value rejects
 * the whole file (the caller falls back to the defaults); an unknown {@code profile} only falls back to balanced and
 * is reported in {@link #profileWarning()}, so a typo there never drops the scheduler settings.
 */
public record CoreConfig(int schemaVersion, int queueCapacity, int perModuleCapacity,
                         int maxTasksPerTick, long budgetNanos, PerformanceProfile profile, String profileWarning) {
    public static final int SCHEMA = 1;
    public static final int MAX_FILE_BYTES = 64 * 1024;

    public CoreConfig {
        if (schemaVersion != SCHEMA || queueCapacity < 1 || queueCapacity > 65536
                || perModuleCapacity < 1 || perModuleCapacity > queueCapacity
                || maxTasksPerTick < 1 || maxTasksPerTick > 1024
                || budgetNanos < 100_000L || budgetNanos > 10_000_000L) {
            throw new IllegalArgumentException("Invalid Core configuration bounds or schema");
        }
        java.util.Objects.requireNonNull(profile, "profile");
    }

    /** No profile warning. */
    public CoreConfig(int schemaVersion, int queueCapacity, int perModuleCapacity, int maxTasksPerTick,
                      long budgetNanos, PerformanceProfile profile) {
        this(schemaVersion, queueCapacity, perModuleCapacity, maxTasksPerTick, budgetNanos, profile, null);
    }

    /** Scheduler limits only; the performance profile is {@link PerformanceProfile#BALANCED}. */
    public CoreConfig(int schemaVersion, int queueCapacity, int perModuleCapacity, int maxTasksPerTick,
                      long budgetNanos) {
        this(schemaVersion, queueCapacity, perModuleCapacity, maxTasksPerTick, budgetNanos,
                PerformanceProfile.BALANCED);
    }

    public static CoreConfig defaults() {
        return new CoreConfig(SCHEMA, 4096, 256, 64, 1_000_000L);
    }

    public static CoreConfig parse(Properties properties) {
        CoreConfig d = defaults();
        String raw = properties.getProperty(PerformanceProfile.CONFIG_KEY);
        PerformanceProfile profile;
        String warning = null;
        try {
            profile = PerformanceProfile.parse(raw);
        } catch (IllegalArgumentException e) {
            profile = PerformanceProfile.BALANCED;
            warning = "Unknown profile '" + raw.trim() + "' in core.properties (performance | balanced | ultra);"
                    + " using balanced";
        }
        return new CoreConfig(
                readInt(properties, "schemaVersion", d.schemaVersion()),
                readInt(properties, "queueCapacity", d.queueCapacity()),
                readInt(properties, "perModuleCapacity", d.perModuleCapacity()),
                readInt(properties, "maxTasksPerTick", d.maxTasksPerTick()),
                readLong(properties, "budgetNanos", d.budgetNanos()),
                profile, warning);
    }

    public static CoreConfig load(Path file) throws IOException {
        if (Files.notExists(file)) {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            try {
                Files.writeString(file, """
                        # JonaCraft Core configuration; budget is in nanoseconds.
                        # profile = performance | balanced | ultra: defaults for every module's budgets and caps
                        # (see docs/design/PERFORMANCE.md). An explicit value in a module's own config wins.
                        # World generation is the same in every profile.
                        profile=balanced
                        # Measuring hooks behind /jonacraft perf (op only). Off: they are not even loaded into
                        # the game; read once at startup (or start Java with -Djonacraft.perf=true).
                        diagnostics.hooks=false
                        schemaVersion=1
                        queueCapacity=4096
                        perModuleCapacity=256
                        maxTasksPerTick=64
                        budgetNanos=1000000
                        """, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            } catch (java.nio.file.FileAlreadyExistsException ignored) {
                // Another initializer created it. Read that file below.
            }
        }
        Properties properties = new Properties();
        // Bound memory even when a file changes after opening; malformed UTF-8 fails.
        byte[] bytes;
        try (var in = Files.newInputStream(file)) {
            bytes = in.readNBytes(MAX_FILE_BYTES + 1);
        }
        if (bytes.length > MAX_FILE_BYTES) throw new IOException("Core configuration exceeds size limit");
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        try (var reader = new StringReader(text)) {
            properties.load(reader);
        }
        return parse(properties);
    }

    private static int readInt(Properties p, String key, int fallback) {
        try {
            return Integer.parseInt(p.getProperty(key, Integer.toString(fallback)).trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid integer for " + key, exception);
        }
    }

    private static long readLong(Properties p, String key, long fallback) {
        try {
            return Long.parseLong(p.getProperty(key, Long.toString(fallback)).trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid integer for " + key, exception);
        }
    }
}

