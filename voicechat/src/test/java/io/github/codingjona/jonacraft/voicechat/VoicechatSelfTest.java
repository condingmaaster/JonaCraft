package io.github.codingjona.jonacraft.voicechat;

import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import java.util.Properties;
import java.util.Random;

public final class VoicechatSelfTest {
    private static int checks;

    public static void main(String[] args) {
        levels();
        ranges();
        gates();
        speaker();
        config();
        System.out.println("VoicechatSelfTest passed: " + checks + " checks (pure logic, no Minecraft or voice chat)");
    }

    private static short[] sine(int amplitude) {
        short[] samples = new short[960];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (short) Math.round(amplitude * Math.sin(2 * Math.PI * 440 * i / 48000.0));
        }
        return samples;
    }

    private static void levels() {
        check(VoiceLogic.rms(null) == 0f && VoiceLogic.rms(new short[0]) == 0f && VoiceLogic.rms(new short[960]) == 0f);
        short[] full = new short[960];
        java.util.Arrays.fill(full, Short.MIN_VALUE);
        check(VoiceLogic.rms(full) == 1f);
        // A sine has an RMS of amplitude / sqrt(2).
        check(Math.abs(VoiceLogic.rms(sine(16000)) - 16000 / 32768.0 / Math.sqrt(2)) < 0.005);
        check(VoiceLogic.level(0f) == 0f && VoiceLogic.level(-1f) == 0f && VoiceLogic.level(Float.NaN) == 0f);
        check(VoiceLogic.level(1f) == 1f && VoiceLogic.level(5f) == 1f);
        check(VoiceLogic.level(Float.POSITIVE_INFINITY) == 1f);
        // -50 dB and below is silence, -15 dB and above is the maximum, -32.5 dB is the middle.
        check(VoiceLogic.level(db(-60)) == 0f && VoiceLogic.level(db(-50.5f)) == 0f);
        check(VoiceLogic.level(db(-15)) > 0.999f && VoiceLogic.level(db(-5)) == 1f);
        check(Math.abs(VoiceLogic.level(db(-32.5f)) - 0.5f) < 0.001f);
        float previous = 0f;
        for (int amplitude = 0; amplitude <= 32767; amplitude += 37) {
            float level = VoiceLogic.level(VoiceLogic.rms(sine(amplitude)));
            check(level >= previous && level >= 0f && level <= 1f);
            previous = level;
        }
        check(previous == 1f);
        check(VoiceLogic.level(VoiceLogic.rms(sine(20))) == 0f); // faint background stays silent
        Random random = new Random(3);
        for (int i = 0; i < 500; i++) {
            short[] noise = new short[1 + random.nextInt(2000)];
            for (int j = 0; j < noise.length; j++) noise[j] = (short) random.nextInt();
            float rms = VoiceLogic.rms(noise);
            check(rms >= 0f && rms <= 1f && VoiceLogic.clamp01(VoiceLogic.level(rms)) == VoiceLogic.level(rms));
        }
        check(VoiceLogic.clamp01(Float.NaN) == 0f && VoiceLogic.clamp01(-3f) == 0f && VoiceLogic.clamp01(3f) == 1f);
    }

    private static float db(float value) {
        return (float) Math.pow(10.0, value / 20.0);
    }

    private static void ranges() {
        check(VoiceLogic.range(0f, false, 4f, 16f) == 0f && VoiceLogic.range(-1f, false, 4f, 16f) == 0f);
        check(VoiceLogic.range(Float.NaN, false, 4f, 16f) == 0f);
        check(VoiceLogic.range(0.5f, false, Float.NaN, 16f) == 0f && VoiceLogic.range(0.5f, false, 4f, Float.NaN) == 0f);
        check(VoiceLogic.range(1f, false, 4f, 16f) == 16f && VoiceLogic.range(7f, false, 4f, 16f) == 16f);
        check(VoiceLogic.range(0.5f, false, 4f, 16f) == 10f);
        check(VoiceLogic.range(VoiceLogic.FIXED_LEVEL, false, 4f, 16f) == 10f);
        check(VoiceLogic.range(0.5f, true, 4f, 16f) == 5f && VoiceLogic.range(1f, true, 4f, 16f) == 8f);
        check(VoiceLogic.range(0.5f, false, 16f, 4f) == 16f); // inverted bounds collapse to the minimum
        check(VoiceLogic.range(0.5f, false, -5f, -1f) == 0f);
        for (int i = 1; i <= 1000; i++) {
            float level = i / 1000f;
            float normal = VoiceLogic.range(level, false, 4f, 16f);
            float whisper = VoiceLogic.range(level, true, 4f, 16f);
            check(normal > 4f - 1e-4f && normal <= 16f && whisper == normal * VoiceLogic.WHISPER_FACTOR);
            check(normal >= VoiceLogic.range((i - 1) / 1000f, false, 4f, 16f));
            check(normal <= NoiseBuffer.MAX_RANGE);
        }
    }

    private static void gates() {
        check(VoiceLogic.mayPost(true, true, false, false, true));
        check(!VoiceLogic.mayPost(false, true, false, false, true));
        check(!VoiceLogic.mayPost(true, false, false, false, true));
        check(!VoiceLogic.mayPost(true, true, true, false, true) && !VoiceLogic.mayPost(true, true, true, false, false));
        check(!VoiceLogic.mayPost(true, true, true, true, false));
        check(!VoiceLogic.mayPost(true, true, false, true, true));
        check(VoiceLogic.mayPost(true, true, false, true, false));
        // The gate names the first reason and agrees with mayPost for every combination.
        for (int bits = 0; bits < 32; bits++) {
            boolean enabled = (bits & 1) != 0, alive = (bits & 2) != 0, spectator = (bits & 4) != 0;
            boolean creative = (bits & 8) != 0, ignore = (bits & 16) != 0;
            VoiceLogic.Gate loud = VoiceLogic.gate(enabled, alive, spectator, creative, ignore, 8f);
            check((loud == VoiceLogic.Gate.OK) == VoiceLogic.mayPost(enabled, alive, spectator, creative, ignore));
            VoiceLogic.Gate silent = VoiceLogic.gate(enabled, alive, spectator, creative, ignore, 0f);
            check(silent != VoiceLogic.Gate.OK && (loud != VoiceLogic.Gate.OK ? silent == loud : silent == VoiceLogic.Gate.SILENT));
        }
        check(VoiceLogic.gate(false, false, true, true, true, 0f) == VoiceLogic.Gate.DISABLED);
        check(VoiceLogic.gate(true, false, true, true, true, 5f) == VoiceLogic.Gate.DEAD);
        check(VoiceLogic.gate(true, true, true, true, true, 5f) == VoiceLogic.Gate.SPECTATOR);
        check(VoiceLogic.gate(true, true, false, true, true, 5f) == VoiceLogic.Gate.CREATIVE);
        check(VoiceLogic.gate(true, true, false, true, false, 5f) == VoiceLogic.Gate.OK);
        check(VoiceLogic.gate(true, true, false, false, true, Float.NaN) == VoiceLogic.Gate.SILENT);
        for (VoiceLogic.Gate g : VoiceLogic.Gate.values()) check(!g.reason().isEmpty());
        // A creative player with the default config is heard (the owner tests in creative).
        VoiceConfig def = VoiceConfig.DEFAULTS;
        check(VoiceLogic.gate(def.enabled(), true, false, true, def.ignoreCreative(), 5f) == VoiceLogic.Gate.OK);
        // Normal speech of about -30 dBFS RMS: loudness 0.571. With the old max_range 16 that was 10.86 blocks
        // (a monster reacts from 0.15 loudness, i.e. only within 9.2 blocks); with the default 24 it is 15.43.
        check(Math.abs(VoiceLogic.range(VoiceLogic.levelOfDb(-30f), false, 4f, 16f) - 10.857f) < 0.01f);
        // Quiet speech of -40 dBFS: 7.43 blocks with the old default, 9.71 with the new one.
        check(Math.abs(VoiceLogic.range(VoiceLogic.levelOfDb(-40f), false, 4f, 16f) - 7.429f) < 0.01f);
        check(Math.abs(VoiceLogic.range(VoiceLogic.levelOfDb(-40f), false, def.minRange(), def.maxRange()) - 9.714f) < 0.01f);
        float speech = VoiceLogic.level((float) Math.pow(10.0, -30.0 / 20.0));
        check(Math.abs(speech - 20f / 35f) < 1e-3f && Math.abs(VoiceLogic.levelOfDb(-30f) - speech) < 1e-3f);
        float speechRange = VoiceLogic.range(speech, false, def.minRange(), def.maxRange());
        check(Math.abs(speechRange - 15.429f) < 0.01f);
        check(VoiceLogic.levelOfDb(-60f) == 0f && VoiceLogic.levelOfDb(0f) == 1f);
        check(VoiceLogic.SUMMARY_INTERVAL_TICKS >= 200);
        check(VoiceLogic.due(0, 10, 10) && !VoiceLogic.due(0, 9, 10) && VoiceLogic.due(100, 5, 10));
        check(VoiceLogic.due(5, 5, 0) && !VoiceLogic.due(5, 5, 1));
        check(VoiceLogic.POST_INTERVAL_TICKS == 10 && VoiceLogic.POST_INTERVAL_MILLIS == 500L);
        check(VoiceLogic.MEASURE_EVERY >= 5);
    }

    private static void speaker() {
        SpeakerState fresh = new SpeakerState();
        check(!fresh.due(0) && !fresh.due(1_000_000) && !fresh.whispered());
        check(fresh.drain(0) == SpeakerState.UNMEASURED);

        // One packet every 20 ms for 60 s: every 5th is measured, one window is drained every 500 ms.
        SpeakerState state = new SpeakerState();
        int measured = 0, drains = 0;
        long lastDrain = Long.MIN_VALUE;
        for (int i = 0; i < 3000; i++) {
            long now = 1000 + i * 20L;
            if (state.onPacket(false, now)) {
                measured++;
                check(i % VoiceLogic.MEASURE_EVERY == 0);
                state.measured(0.25f + (i % 50) / 100f);
            }
            if (state.due(now)) {
                check(lastDrain == Long.MIN_VALUE || now - lastDrain >= VoiceLogic.POST_INTERVAL_MILLIS);
                float level = state.drain(now);
                check(level >= 0.25f && level <= 1f);
                check(!state.due(now) && !state.whispered());
                lastDrain = now;
                drains++;
            }
        }
        check(measured == 600 && state.packets() == 3000);
        check(drains == 120); // the first packet at once, then one per 500 ms
        check(drains <= 60_000 / VoiceLogic.POST_INTERVAL_MILLIS);

        // The peak of the window wins, levels are clamped, and a drain starts a new window.
        SpeakerState peak = new SpeakerState();
        peak.onPacket(false, 0);
        peak.measured(0.2f);
        peak.measured(0.7f);
        peak.measured(0.4f);
        peak.measured(Float.NaN);
        check(peak.drain(0) == 0.7f);
        check(peak.drain(0) == SpeakerState.UNMEASURED && !peak.due(10_000));
        peak.onPacket(false, 100);
        peak.measured(9f);
        check(!peak.due(499) && peak.due(500) && peak.drain(500) == 1f);

        // A window is whispered only when every packet in it was.
        SpeakerState whisper = new SpeakerState();
        whisper.onPacket(true, 0);
        whisper.onPacket(true, 20);
        check(whisper.whispered());
        whisper.onPacket(false, 40);
        check(!whisper.whispered());
        whisper.drain(40);
        whisper.onPacket(true, 60);
        check(whisper.whispered());

        // Unmeasured packets (2nd to 5th) still make the window due; the caller then uses the fixed level.
        SpeakerState unmeasured = new SpeakerState();
        check(unmeasured.onPacket(false, 0));
        unmeasured.drain(0);
        check(!unmeasured.onPacket(false, 600) && unmeasured.due(600));
        check(unmeasured.drain(600) == SpeakerState.UNMEASURED);

        // A clock that ran backwards does not block the speaker forever.
        SpeakerState backwards = new SpeakerState();
        backwards.onPacket(false, 10_000);
        backwards.drain(10_000);
        backwards.onPacket(false, 50);
        check(backwards.due(50));

        check(!state.stale(1000 + 2999 * 20L, 60_000) && state.stale(1000 + 2999 * 20L + 60_001, 60_000));
        check(state.stale(0, 60_000));
    }

    private static void config() {
        check(VoiceConfig.RANGE_CEILING == NoiseBuffer.MAX_RANGE);
        VoiceConfig d = VoiceConfig.DEFAULTS;
        check(d.enabled() && !d.ignoreCreative() && d.minRange() == 4f && d.maxRange() == 24f);
        // An existing file keeps its value: nothing is migrated.
        check(config("true", "4", "16", "true").ignoreCreative() && !config("true", "4", "16", "false").ignoreCreative());
        check(VoiceConfig.from(null).equals(d) && VoiceConfig.from(new Properties()).equals(d));

        Properties written = new Properties();
        try {
            written.load(new java.io.StringReader(VoiceConfig.defaults()));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        check(written.size() == 4 && VoiceConfig.from(written).equals(d));

        check(config("false", "2", "30", "false").equals(new VoiceConfig(false, 2f, 30f, false)));
        check(config("OFF", " 6.5 ", "9", " No ").equals(new VoiceConfig(false, 6.5f, 9f, false)));
        check(config("maybe", "abc", "", "2").equals(d));
        check(config("true", "NaN", "Infinity", "false").equals(d));
        VoiceConfig low = config("true", "-10", "0", "true");
        check(low.minRange() == VoiceConfig.RANGE_FLOOR && low.maxRange() == VoiceConfig.RANGE_FLOOR);
        VoiceConfig high = config("true", "1000", "1e30", "true");
        check(high.minRange() == VoiceConfig.RANGE_CEILING && high.maxRange() == VoiceConfig.RANGE_CEILING);
        VoiceConfig inverted = config("true", "20", "8", "true");
        check(inverted.minRange() == 20f && inverted.maxRange() == 20f);
        VoiceConfig direct = new VoiceConfig(true, Float.NaN, Float.NEGATIVE_INFINITY, true);
        check(direct.minRange() == 4f && direct.maxRange() == 24f);

        Random random = new Random(9);
        String[] junk = {"", " ", "x", "1e99", "-1e99", "NaN", "0x10", "12,5", "٣", "true", "-0", "1e-40"};
        for (int i = 0; i < 2000; i++) {
            String min = random.nextBoolean() ? junk[random.nextInt(junk.length)]
                    : Float.toString((random.nextFloat() - 0.3f) * 200f);
            String max = random.nextBoolean() ? junk[random.nextInt(junk.length)]
                    : Float.toString((random.nextFloat() - 0.3f) * 200f);
            VoiceConfig c = config(junk[random.nextInt(junk.length)], min, max, junk[random.nextInt(junk.length)]);
            check(c.minRange() >= VoiceConfig.RANGE_FLOOR && c.maxRange() <= VoiceConfig.RANGE_CEILING
                    && c.minRange() <= c.maxRange());
            float range = VoiceLogic.range(random.nextFloat(), random.nextBoolean(), c.minRange(), c.maxRange());
            check(range >= 0f && range <= NoiseBuffer.MAX_RANGE);
        }
        check(VoiceConfig.flag(null, true) && !VoiceConfig.flag(null, false) && VoiceConfig.flag("1", false));
        check(VoiceConfig.number(null, 3f) == 3f && VoiceConfig.number("7", 3f) == 7f);
    }

    private static VoiceConfig config(String enabled, String min, String max, String ignoreCreative) {
        Properties p = new Properties();
        p.setProperty(VoiceConfig.ENABLED, enabled);
        p.setProperty(VoiceConfig.MIN_RANGE, min);
        p.setProperty(VoiceConfig.MAX_RANGE, max);
        p.setProperty(VoiceConfig.IGNORE_CREATIVE, ignoreCreative);
        return VoiceConfig.from(p);
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("Voicechat check failed at " + checks);
        checks++;
    }
}
