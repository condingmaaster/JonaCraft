package io.github.codingjona.jonacraft.voicechat;

import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import io.github.codingjona.jonacraft.wildlife.entity.WildlifeRuntime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Minecraft side of the bridge. Knows the server and the wildlife noise entry point, but no voice chat classes,
 * so it is safe to load without Simple Voice Chat. {@link #submit} may be called from any thread.
 */
public final class VoiceBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger(JonaCraftVoicechat.MOD_ID);
    private static final Map<UUID, Long> LAST_POST_TICK = new HashMap<>(); // server thread only
    private static final Map<UUID, Stats> STATS = new HashMap<>(); // server thread only

    /** Log bookkeeping of one speaker for the current session; numbers only. */
    private static final class Stats {
        boolean announced;
        final java.util.EnumSet<VoiceLogic.Gate> announcedGates = java.util.EnumSet.noneOf(VoiceLogic.Gate.class);
        long summaryTick;
        boolean summaryStarted;
        int posted;
        int suppressed;
        VoiceLogic.Gate lastGate = VoiceLogic.Gate.OK;
        float lastLevel;
        float lastRange;
    }
    private static volatile MinecraftServer server;
    private static volatile VoiceConfig config = VoiceConfig.DEFAULTS;
    private static long posted; // server thread only

    private VoiceBridge() {}

    public static VoiceConfig config() { return config; }
    static void config(VoiceConfig value) { config = value == null ? VoiceConfig.DEFAULTS : value; }

    static void serverStarted(MinecraftServer value) { server = value; }

    static void serverStopped() {
        server = null;
        LAST_POST_TICK.clear();
        STATS.clear();
    }

    /** Server thread. */
    static void forget(UUID player) {
        LAST_POST_TICK.remove(player);
        STATS.remove(player);
    }

    /** Server thread; number of voice noises handed to the wildlife buffer since start. */
    public static long posted() { return posted; }

    /** Hands one loudness sample of a speaking player to the server thread. Any thread. */
    public static void submit(UUID player, float level, boolean whisper) {
        MinecraftServer current = server;
        if (current == null || player == null || !config.enabled()) return;
        current.execute(() -> post(current, player, level, whisper));
    }

    private static void post(MinecraftServer current, UUID id, float level, boolean whisper) {
        if (server != current) return;
        VoiceConfig cfg = config;
        ServerPlayer player = current.getPlayerList().getPlayer(id);
        if (player == null) return;
        long now = current.getTickCount();
        String name = player.getGameProfile().getName();
        Stats stats = STATS.computeIfAbsent(id, key -> new Stats());
        float range = VoiceLogic.range(level, whisper, cfg.minRange(), cfg.maxRange());
        VoiceLogic.Gate gate = VoiceLogic.gate(cfg.enabled(), player.isAlive(), player.isSpectator(),
                player.isCreative(), cfg.ignoreCreative(), range);
        stats.lastGate = gate;
        stats.lastLevel = level;
        stats.lastRange = range;
        if (gate != VoiceLogic.Gate.OK) {
            stats.suppressed++;
            if (stats.announcedGates.add(gate)) { // each reason once per speaker and session
                LOGGER.info("Voice of {} is NOT posted as wildlife noise: {} (loudness {}, whisper={}; config file"
                        + " config/{}.properties)", name, gate.reason(), format(level), whisper, JonaCraftVoicechat.MOD_ID);
            }
            summary(stats, name, now);
            return;
        }
        Long last = LAST_POST_TICK.get(id);
        if (last != null && !VoiceLogic.due(last, now, VoiceLogic.POST_INTERVAL_TICKS)) return;
        LAST_POST_TICK.put(id, now);
        WildlifeRuntime.postNoise(player.serverLevel(), player.getX(), player.getY(), player.getZ(), range,
                NoiseBuffer.Source.EXTERNAL, id);
        posted++;
        stats.posted++;
        if (!stats.announced) {
            stats.announced = true;
            LOGGER.info("First voice noise of {} posted to wildlife: loudness {}, range {} blocks, whisper={}, at"
                            + " {} {} {} in {} (creative={})", name, format(level), format(range), whisper,
                    format((float) player.getX()), format((float) player.getY()), format((float) player.getZ()),
                    player.serverLevel().dimension().location(), player.isCreative());
        }
        summary(stats, name, now);
    }

    // At most one line per speaker every SUMMARY_INTERVAL_TICKS, and only while samples keep arriving.
    private static void summary(Stats stats, String name, long now) {
        if (!stats.summaryStarted) {
            stats.summaryStarted = true;
            stats.summaryTick = now;
            return;
        }
        if (!VoiceLogic.due(stats.summaryTick, now, VoiceLogic.SUMMARY_INTERVAL_TICKS)) return;
        LOGGER.info("Voice bridge summary for {} (last {} ticks): posted={} suppressed={} last: loudness {}, range {}"
                        + " blocks, {}", name, now - stats.summaryTick, stats.posted, stats.suppressed,
                format(stats.lastLevel), format(stats.lastRange),
                stats.lastGate == VoiceLogic.Gate.OK ? "posted" : "gated by: " + stats.lastGate.reason());
        stats.summaryTick = now;
        stats.posted = 0;
        stats.suppressed = 0;
    }

    private static String format(float value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }
}
