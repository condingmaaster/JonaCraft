package io.github.codingjona.jonacraft.voicechat;

import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import io.github.codingjona.jonacraft.wildlife.entity.WildlifeRuntime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Minecraft side of the bridge. Knows the server and the wildlife noise entry point, but no voice chat classes,
 * so it is safe to load without Simple Voice Chat. {@link #submit} may be called from any thread.
 */
public final class VoiceBridge {
    private static final Map<UUID, Long> LAST_POST_TICK = new HashMap<>(); // server thread only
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
    }

    /** Server thread. */
    static void forget(UUID player) { LAST_POST_TICK.remove(player); }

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
        if (player == null || !VoiceLogic.mayPost(cfg.enabled(), player.isAlive(), player.isSpectator(),
                player.isCreative(), cfg.ignoreCreative())) {
            return;
        }
        float range = VoiceLogic.range(level, whisper, cfg.minRange(), cfg.maxRange());
        if (range <= 0f) return;
        long now = current.getTickCount();
        Long last = LAST_POST_TICK.get(id);
        if (last != null && !VoiceLogic.due(last, now, VoiceLogic.POST_INTERVAL_TICKS)) return;
        LAST_POST_TICK.put(id, now);
        WildlifeRuntime.postNoise(player.serverLevel(), player.getX(), player.getY(), player.getZ(), range,
                NoiseBuffer.Source.EXTERNAL, id);
        posted++;
    }
}
