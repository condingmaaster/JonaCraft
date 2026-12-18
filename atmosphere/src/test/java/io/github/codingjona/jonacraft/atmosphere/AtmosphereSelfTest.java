package io.github.codingjona.jonacraft.atmosphere;

import io.github.codingjona.jonacraft.atmosphere.logic.AtmosphereIds;
import io.github.codingjona.jonacraft.atmosphere.logic.BedMixer;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterConfig;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules.BiomeKind;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules.BlockKind;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules.Candidate;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules.Conditions;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterScheduler;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterType;
import io.github.codingjona.jonacraft.atmosphere.logic.VolumeGroup;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

/** Dependency-free self-test: emitter rules/scheduler/config and sound resource consistency. Never starts Minecraft. */
public final class AtmosphereSelfTest {
    private static int checks;
    private static final String ASSETS = "assets/" + AtmosphereIds.MOD_ID + "/";
    private static final int MAX_ONE_SHOT_BYTES = 80_000;
    private static final int MAX_LOOP_BYTES = 1_000_000;
    private static final long MAX_TOTAL_BYTES = 8_000_000L;

    public static void main(String[] args) throws Exception {
        ids();
        conditions();
        gating();
        scaling();
        schedulerBasics();
        schedulerSimulation();
        config();
        volumes();
        bedMixer();
        soundResources();
        languages();
        metadata();
        System.out.println("AtmosphereSelfTest passed: " + checks + " checks");
    }

    // ---------------------------------------------------------------- logic

    private static void ids() {
        Set<String> unique = new HashSet<>(AtmosphereIds.SOUND_EVENTS);
        equal(AtmosphereIds.SOUND_EVENTS.size(), unique.size());
        for (String path : AtmosphereIds.SOUND_EVENTS) check(path.matches("[a-z0-9_.]+"));
        equal("jonacraft_atmosphere:emitter.owl", AtmosphereIds.id(AtmosphereIds.OWL));
        Set<String> keys = new HashSet<>();
        for (EmitterType type : EmitterType.values()) {
            check(AtmosphereIds.SOUND_EVENTS.contains(type.soundEvent()));
            check(keys.add(type.key()));
            check(type.cooldownMin() > 0 && type.cooldownMax() >= type.cooldownMin());
            check(type.durationTicks() > 0 && type.minDistance() >= 0 && type.minDistance() < EmitterRules.RADIUS);
            check(type.baseChance() > 0 && type.baseChance() <= 1 && type.baseVolume() > 0 && type.baseVolume() <= 1);
            // Voices without a visible animal stay away from the camera and are much rarer than block sounds.
            if (!type.blockOwned()) check(type.minDistance() >= 10 && type.cooldownMin() >= 500);
        }
    }

    private static Conditions at(BiomeKind biome, long time, boolean rain, boolean thunder, int sinceRain) {
        return new Conditions(biome, time, rain, thunder, sinceRain);
    }

    private static final Conditions MAPLE_DAY = at(BiomeKind.MAPLE_WOOD, 6000, false, false, 100_000);
    private static final Conditions MAPLE_NIGHT = at(BiomeKind.MAPLE_WOOD, 18000, false, false, 100_000);
    private static final Conditions REDWOOD_DAY = at(BiomeKind.OLD_GROWTH_REDWOOD, 6000, false, false, 100_000);
    private static final Conditions REDWOOD_NIGHT = at(BiomeKind.OLD_GROWTH_REDWOOD, 18000, false, false, 100_000);
    private static final Conditions MAPLE_RAIN = at(BiomeKind.MAPLE_WOOD, 6000, true, false, 0);
    private static final Conditions MAPLE_THUNDER = at(BiomeKind.MAPLE_WOOD, 6000, true, true, 0);
    private static final Candidate HIGH_LEAVES = new Candidate(BlockKind.LEAVES, 15, 8, true, false, 0, 0, true);
    private static final Candidate TRUNK = new Candidate(BlockKind.LOG, 15, 6, false, true, 4, 14, false);
    private static final Candidate LITTER = new Candidate(BlockKind.LEAF_LITTER, 6, -1, false, false, 0, 0, false);
    private static final Candidate WATER = new Candidate(BlockKind.FLOWING_WATER, 5, -2, false, false, 0, 0, false);

    private static void conditions() {
        check(MAPLE_DAY.day() && !MAPLE_DAY.night() && !MAPLE_DAY.dawn());
        check(MAPLE_NIGHT.night() && !MAPLE_NIGHT.day());
        Conditions dawn = at(BiomeKind.MAPLE_WOOD, 23500, false, false, 5000);
        check(dawn.day() && dawn.dawn() && !dawn.night());
        equal(100L, at(BiomeKind.MAPLE_WOOD, 24100, false, false, 0).dayTime());
        equal(23999L, at(BiomeKind.MAPLE_WOOD, -1, false, false, 0).dayTime());
        equal(0, at(BiomeKind.MAPLE_WOOD, 0, false, false, -5).ticksSinceRain());
        check(at(BiomeKind.MAPLE_WOOD, 0, false, true, 0).raining());
        check(at(BiomeKind.MAPLE_WOOD, 0, false, false, EmitterRules.DRIP_AFTER_RAIN_TICKS - 1).wetLeaves());
        check(!at(BiomeKind.MAPLE_WOOD, 0, false, false, EmitterRules.DRIP_AFTER_RAIN_TICKS).wetLeaves());
        // Dusk (12000..13000) is neither day nor night: birds have stopped, owls have not started.
        Conditions dusk = at(BiomeKind.OLD_GROWTH_REDWOOD, 12500, false, false, 100_000);
        check(!dusk.day() && !dusk.night());
        throwsIae(() -> new Conditions(null, 0, false, false, 0));
        throwsIae(() -> new Candidate(null, 1, 0, false, false, 0, 0, false));
    }

    private static boolean ok(EmitterType type, Conditions c, Candidate b) {
        return EmitterRules.eligible(type, c, b);
    }

    private static void gating() {
        // Nothing at all outside the JonaCraft biomes.
        Conditions elsewhere = at(BiomeKind.OTHER, 6000, false, false, 0);
        for (EmitterType type : EmitterType.values()) {
            for (Candidate candidate : new Candidate[]{HIGH_LEAVES, TRUNK, LITTER, WATER}) {
                check(!ok(type, elsewhere, candidate));
            }
        }
        // Songbirds: daytime, dry, high sunlit leaves, far from the camera.
        check(ok(EmitterType.SONGBIRD, MAPLE_DAY, HIGH_LEAVES));
        check(ok(EmitterType.SONGBIRD, REDWOOD_DAY, HIGH_LEAVES));
        check(!ok(EmitterType.SONGBIRD, MAPLE_NIGHT, HIGH_LEAVES));
        check(!ok(EmitterType.SONGBIRD, MAPLE_RAIN, HIGH_LEAVES));
        check(!ok(EmitterType.SONGBIRD, MAPLE_DAY, new Candidate(BlockKind.LEAVES, 15, 8, false, false, 0, 0, true)));
        check(!ok(EmitterType.SONGBIRD, MAPLE_DAY, new Candidate(BlockKind.LEAVES, 15, 2, true, false, 0, 0, true)));
        check(!ok(EmitterType.SONGBIRD, MAPLE_DAY, new Candidate(BlockKind.LEAVES, 9.9, 8, true, false, 0, 0, true)));
        check(!ok(EmitterType.SONGBIRD, MAPLE_DAY, new Candidate(BlockKind.LEAVES, 24.1, 8, true, false, 0, 0, true)));
        check(!ok(EmitterType.SONGBIRD, MAPLE_DAY, new Candidate(BlockKind.LEAVES, Double.NaN, 8, true, false, 0, 0, true)));
        check(!ok(EmitterType.SONGBIRD, MAPLE_DAY, TRUNK));
        // Owls: redwood nights only.
        check(ok(EmitterType.OWL, REDWOOD_NIGHT, HIGH_LEAVES));
        check(!ok(EmitterType.OWL, REDWOOD_DAY, HIGH_LEAVES));
        check(!ok(EmitterType.OWL, MAPLE_NIGHT, HIGH_LEAVES));
        check(!ok(EmitterType.OWL, at(BiomeKind.OLD_GROWTH_REDWOOD, 18000, true, true, 0), HIGH_LEAVES));
        check(ok(EmitterType.OWL, at(BiomeKind.OLD_GROWTH_REDWOOD, 18000, true, false, 0), HIGH_LEAVES));
        check(!ok(EmitterType.OWL, REDWOOD_NIGHT, new Candidate(BlockKind.LEAVES, 15, 4, true, false, 0, 0, true)));
        // Ravens: day, tree tops, tolerate rain but not thunder.
        check(ok(EmitterType.RAVEN, MAPLE_DAY, HIGH_LEAVES));
        check(ok(EmitterType.RAVEN, MAPLE_RAIN, HIGH_LEAVES));
        check(!ok(EmitterType.RAVEN, MAPLE_THUNDER, HIGH_LEAVES));
        check(!ok(EmitterType.RAVEN, MAPLE_NIGHT, HIGH_LEAVES));
        check(!ok(EmitterType.RAVEN, MAPLE_DAY, new Candidate(BlockKind.LEAVES, 11, 8, true, false, 0, 0, true)));
        // Woodpecker: exposed trunk several blocks up, dry day.
        check(ok(EmitterType.WOODPECKER, MAPLE_DAY, TRUNK));
        check(!ok(EmitterType.WOODPECKER, MAPLE_NIGHT, TRUNK));
        check(!ok(EmitterType.WOODPECKER, MAPLE_RAIN, TRUNK));
        check(!ok(EmitterType.WOODPECKER, MAPLE_DAY, new Candidate(BlockKind.LOG, 15, 6, false, false, 4, 14, false)));
        check(!ok(EmitterType.WOODPECKER, MAPLE_DAY, new Candidate(BlockKind.LOG, 15, 6, false, true, 3, 14, false)));
        check(!ok(EmitterType.WOODPECKER, MAPLE_DAY, new Candidate(BlockKind.LOG, 5, 6, false, true, 4, 14, false)));
        check(!ok(EmitterType.WOODPECKER, MAPLE_DAY, HIGH_LEAVES));
        // Block-owned sounds.
        check(ok(EmitterType.LEAF_RUSTLE, MAPLE_NIGHT, HIGH_LEAVES));
        check(ok(EmitterType.LEAF_RUSTLE, MAPLE_THUNDER, HIGH_LEAVES));
        check(!ok(EmitterType.LEAF_RUSTLE, MAPLE_DAY, new Candidate(BlockKind.LEAVES, 2, 1, false, false, 0, 0, false)));
        check(!ok(EmitterType.LEAF_RUSTLE, MAPLE_DAY, TRUNK));
        check(ok(EmitterType.LEAF_FALL, MAPLE_DAY, HIGH_LEAVES));
        check(!ok(EmitterType.LEAF_FALL, REDWOOD_DAY, HIGH_LEAVES));
        check(!ok(EmitterType.LEAF_FALL, MAPLE_RAIN, HIGH_LEAVES));
        check(!ok(EmitterType.LEAF_FALL, MAPLE_DAY, new Candidate(BlockKind.LEAVES, 15, 8, true, false, 0, 0, false)));
        check(ok(EmitterType.LITTER_SCUTTLE, MAPLE_DAY, LITTER));
        check(ok(EmitterType.LITTER_SCUTTLE, MAPLE_NIGHT, LITTER));
        check(!ok(EmitterType.LITTER_SCUTTLE, MAPLE_RAIN, LITTER));
        check(!ok(EmitterType.LITTER_SCUTTLE, MAPLE_DAY, HIGH_LEAVES));
        check(!ok(EmitterType.DRIP, MAPLE_DAY, HIGH_LEAVES));
        check(ok(EmitterType.DRIP, MAPLE_RAIN, HIGH_LEAVES));
        check(ok(EmitterType.DRIP, at(BiomeKind.MAPLE_WOOD, 6000, false, false, 600), HIGH_LEAVES));
        check(!ok(EmitterType.DRIP, MAPLE_RAIN, new Candidate(BlockKind.LEAVES, 15, 8, true, false, 0, 0, false)));
        check(ok(EmitterType.TRUNK_CREAK, REDWOOD_NIGHT, TRUNK));
        check(!ok(EmitterType.TRUNK_CREAK, MAPLE_DAY, TRUNK));
        check(!ok(EmitterType.TRUNK_CREAK, REDWOOD_DAY, new Candidate(BlockKind.LOG, 15, 6, false, true, 4, 9, false)));
        check(ok(EmitterType.WATER_TRICKLE, MAPLE_DAY, WATER));
        check(ok(EmitterType.WATER_TRICKLE, REDWOOD_NIGHT, new Candidate(BlockKind.FLOWING_WATER, 0, 0, false, false, 0, 0, false)));
        check(!ok(EmitterType.WATER_TRICKLE, MAPLE_DAY, LITTER));
    }

    private static void scaling() {
        equal(1.0, EmitterRules.windFactor(MAPLE_DAY));
        equal(1.5, EmitterRules.windFactor(MAPLE_RAIN));
        equal(2.0, EmitterRules.windFactor(MAPLE_THUNDER));
        Conditions[] all = {MAPLE_DAY, MAPLE_NIGHT, MAPLE_RAIN, MAPLE_THUNDER, REDWOOD_DAY, REDWOOD_NIGHT};
        for (EmitterType type : EmitterType.values()) {
            for (Conditions c : all) {
                double chance = EmitterRules.chance(type, c);
                check(chance > 0 && chance <= 1);
                for (double roll : new double[]{-1, 0, 0.5, 0.999, 2, Double.NaN}) {
                    int cooldown = EmitterRules.cooldown(type, c, roll);
                    check(cooldown >= 1 && cooldown <= type.cooldownMax());
                    float volume = EmitterRules.volume(type, c, roll);
                    check(volume > 0 && volume <= 1.0f);
                    float pitch = EmitterRules.pitch(roll);
                    check(pitch >= 0.92f && pitch <= 1.0801f);
                }
            }
        }
        // Rustle gets more frequent and louder with the weather; birds sing more at dawn.
        check(EmitterRules.cooldown(EmitterType.LEAF_RUSTLE, MAPLE_RAIN, 0.5)
                < EmitterRules.cooldown(EmitterType.LEAF_RUSTLE, MAPLE_DAY, 0.5));
        check(EmitterRules.cooldown(EmitterType.LEAF_RUSTLE, MAPLE_THUNDER, 0.5)
                < EmitterRules.cooldown(EmitterType.LEAF_RUSTLE, MAPLE_RAIN, 0.5));
        check(EmitterRules.volume(EmitterType.LEAF_RUSTLE, MAPLE_THUNDER, 0.5)
                > EmitterRules.volume(EmitterType.LEAF_RUSTLE, MAPLE_RAIN, 0.5));
        check(EmitterRules.volume(EmitterType.LEAF_RUSTLE, MAPLE_RAIN, 0.5)
                > EmitterRules.volume(EmitterType.LEAF_RUSTLE, MAPLE_DAY, 0.5));
        check(EmitterRules.chance(EmitterType.LEAF_RUSTLE, MAPLE_THUNDER) > EmitterRules.chance(EmitterType.LEAF_RUSTLE, MAPLE_DAY));
        check(EmitterRules.chance(EmitterType.SONGBIRD, at(BiomeKind.MAPLE_WOOD, 23500, false, false, 9000))
                > EmitterRules.chance(EmitterType.SONGBIRD, MAPLE_DAY));
        equal(EmitterType.SONGBIRD.cooldownMin(), EmitterRules.cooldown(EmitterType.SONGBIRD, MAPLE_DAY, 0.0));
        equal(EmitterType.SONGBIRD.cooldownMax(), EmitterRules.cooldown(EmitterType.SONGBIRD, MAPLE_DAY, 1.0));
    }

    private static void schedulerBasics() {
        EmitterConfig on = EmitterConfig.defaults();
        EmitterScheduler scheduler = new EmitterScheduler();
        scheduler.reset(0, () -> 0.0);
        equal(EmitterScheduler.MAX_SAMPLES_PER_TICK, scheduler.sampleBudget(on, BiomeKind.MAPLE_WOOD));
        equal(0, scheduler.sampleBudget(on, BiomeKind.OTHER));
        equal(0, scheduler.sampleBudget(EmitterConfig.parse("enabled=false"), BiomeKind.MAPLE_WOOD));
        check(EmitterScheduler.MAX_SAMPLES_PER_TICK <= 4 && EmitterScheduler.MAX_CONCURRENT <= 6);

        // Rolls of 0 always pick the first ready type and always pass the chance test.
        EmitterScheduler.Emission first = scheduler.offer(on, MAPLE_DAY, WATER, 0, () -> 0.0);
        check(first != null && first.type() == EmitterType.WATER_TRICKLE);
        equal(1, scheduler.activeCount(0));
        check(!scheduler.ready(EmitterType.WATER_TRICKLE, 1));
        // Global gap: nothing else may start right away, even another type.
        check(scheduler.offer(on, MAPLE_DAY, LITTER, EmitterScheduler.MIN_GAP_TICKS - 1, () -> 0.0) == null);
        EmitterScheduler.Emission second = scheduler.offer(on, MAPLE_DAY, LITTER, EmitterScheduler.MIN_GAP_TICKS, () -> 0.0);
        check(second != null && second.type() == EmitterType.LITTER_SCUTTLE);
        // Same type is on cooldown.
        check(scheduler.offer(on, MAPLE_DAY, LITTER, 2L * EmitterScheduler.MIN_GAP_TICKS, () -> 0.0) == null);
        // A failed chance roll changes nothing.
        EmitterScheduler fresh = new EmitterScheduler();
        fresh.reset(0, () -> 0.0);
        double[] failing = {0.0, 0.9999};
        int[] index = {0};
        check(fresh.offer(on, MAPLE_DAY, LITTER, 0, () -> failing[index[0]++ % 2]) == null);
        equal(0, fresh.activeCount(0));
        check(fresh.ready(EmitterType.LITTER_SCUTTLE, 0));
        // Master switch and per-type switches.
        check(fresh.offer(EmitterConfig.parse("enabled=off"), MAPLE_DAY, LITTER, 0, () -> 0.0) == null);
        check(fresh.offer(EmitterConfig.parse("emitter.litter_scuttle=false"), MAPLE_DAY, LITTER, 0, () -> 0.0) == null);
        // Reset staggers first emissions: with roll 1.0 nothing is ready at tick 0.
        fresh.reset(100, () -> 1.0);
        for (EmitterType type : EmitterType.values()) {
            check(!fresh.ready(type, 100));
            check(fresh.ready(type, 100 + type.cooldownMin()));
        }
        // Rain memory.
        EmitterScheduler weather = new EmitterScheduler();
        check(weather.ticksSinceRain() > EmitterRules.DRIP_AFTER_RAIN_TICKS);
        weather.observeWeather(true);
        equal(0, weather.ticksSinceRain());
        weather.observeWeather(false);
        weather.observeWeather(false);
        equal(2, weather.ticksSinceRain());
        weather.reset(0, () -> 0.0);
        check(weather.ticksSinceRain() > EmitterRules.DRIP_AFTER_RAIN_TICKS);
    }

    /** Long randomized run: caps, gaps, cooldowns and gates hold whatever the world offers. */
    private static void schedulerSimulation() {
        Random random = new Random(20261218L);
        EmitterConfig config = EmitterConfig.parse("emitter.raven=false");
        EmitterScheduler scheduler = new EmitterScheduler();
        scheduler.reset(0, random::nextDouble);
        Map<EmitterType, Long> last = new EnumMap<>(EmitterType.class);
        Map<EmitterType, Integer> counts = new EnumMap<>(EmitterType.class);
        List<long[]> playing = new ArrayList<>();
        long lastAny = Long.MIN_VALUE / 2;
        int total = 0;
        int ticks = 240_000;                       // ten in-game days
        BlockKind[] kinds = BlockKind.values();
        for (long now = 0; now < ticks; now++) {
            boolean rain = (now / 9000) % 4 == 3;
            boolean thunder = rain && (now / 9000) % 8 == 7;
            scheduler.observeWeather(rain);
            BiomeKind biome = (now / 60_000) % 2 == 0 ? BiomeKind.MAPLE_WOOD : BiomeKind.OLD_GROWTH_REDWOOD;
            Conditions conditions = new Conditions(biome, now, rain, thunder, scheduler.ticksSinceRain());
            for (int sample = 0; sample < scheduler.sampleBudget(config, biome); sample++) {
                Candidate candidate = new Candidate(kinds[random.nextInt(kinds.length)], random.nextDouble() * 30,
                        random.nextInt(30) - 8, random.nextBoolean(), random.nextBoolean(), random.nextInt(5),
                        random.nextInt(20), random.nextBoolean());
                EmitterScheduler.Emission emission = scheduler.offer(config, conditions, candidate, now, random::nextDouble);
                if (emission == null) continue;
                EmitterType type = emission.type();
                total++;
                if (!(EmitterRules.eligible(type, conditions, candidate) && type != EmitterType.RAVEN
                        && candidate.distance() >= type.minDistance() && candidate.distance() <= EmitterRules.RADIUS
                        && now - lastAny >= EmitterScheduler.MIN_GAP_TICKS
                        && emission.volume() > 0 && emission.volume() <= 1 && emission.pitch() > 0.9f && emission.pitch() < 1.1f)) {
                    throw new AssertionError("Bad emission " + emission + " at " + now);
                }
                Long previous = last.put(type, now);
                int minCooldown = EmitterRules.cooldown(type, new Conditions(biome, now, true, true, 0), 0.0);
                if (previous != null && now - previous < Math.min(minCooldown, (int) (type.cooldownMin() * 0.4))) {
                    throw new AssertionError("Cooldown violated for " + type + " at " + now);
                }
                lastAny = now;
                counts.merge(type, 1, Integer::sum);
                playing.add(new long[]{now + type.durationTicks()});
                final long time = now;
                playing.removeIf(entry -> entry[0] <= time);
                if (playing.size() > EmitterScheduler.MAX_CONCURRENT || scheduler.activeCount(now) > EmitterScheduler.MAX_CONCURRENT) {
                    throw new AssertionError("Concurrent cap exceeded at " + now);
                }
            }
        }
        checks += total;
        check(total > 500);
        check(!counts.containsKey(EmitterType.RAVEN));
        for (EmitterType type : EmitterType.values()) {
            if (type == EmitterType.RAVEN) continue;
            int count = counts.getOrDefault(type, 0);
            check(count > 0);
            check(count <= ticks / type.cooldownMin() * 3 + 1);
        }
        // Voices stay sparse: all animal voices together are rarer than the block-owned sounds.
        int voices = 0;
        int blocks = 0;
        for (Map.Entry<EmitterType, Integer> entry : counts.entrySet()) {
            if (entry.getKey().blockOwned()) blocks += entry.getValue(); else voices += entry.getValue();
        }
        check(voices * 4 < blocks);
        // On average clearly less than one emission per second.
        check(total < ticks / 20);
    }

    private static void config() {
        EmitterConfig defaults = EmitterConfig.defaults();
        check(defaults.masterEnabled() && defaults.particlesEnabled());
        equal(EmitterType.values().length, defaults.enabledCount());
        EmitterConfig round = EmitterConfig.parse(defaults.toText());
        check(round.masterEnabled() && round.particlesEnabled());
        equal(defaults.toText(), round.toText());
        EmitterConfig custom = EmitterConfig.parse("# comment\n enabled = OFF \r\nemitter.owl=no\nemitter.drip=0\n"
                + "woodpecker_particles=false\nemitter.songbird=yes\n");
        check(!custom.masterEnabled() && !custom.particlesEnabled());
        check(!custom.enabled(EmitterType.OWL) && !custom.enabled(EmitterType.DRIP) && custom.enabled(EmitterType.SONGBIRD));
        equal(custom.toText(), EmitterConfig.parse(custom.toText()).toText());
        // Malformed input never throws and keeps safe defaults.
        for (String bad : new String[]{null, "", "====", "enabled", "enabled=maybe", "emitter.=false", "emitter.unknown=false",
                "=false", "\u0000\u0001\u0002", "enabled=true=false", "x".repeat(100_000), "emitter.owl=\n\n\n", "[section]\n{json: 1}"}) {
            EmitterConfig parsed = EmitterConfig.parse(bad);
            check(parsed.masterEnabled());
            equal(EmitterType.values().length, parsed.enabledCount());
        }
        check(!EmitterConfig.parse("ENABLED=False").masterEnabled());
        check(EmitterConfig.parse("emitter.owl=false\nemitter.owl=true").enabled(EmitterType.OWL));
        check(EmitterConfig.FILE_NAME.endsWith(".properties"));
    }

    private static void volumes() {
        EmitterConfig defaults = EmitterConfig.defaults();
        // Defaults: wind clearly quieter, everything else full.
        for (VolumeGroup group : VolumeGroup.values()) {
            equal(group == VolumeGroup.WIND ? 40 : 100, group.defaultPercent());
            equal(group.defaultPercent(), defaults.volumePercent(group));
            check(group.key().matches("[a-z]+"));
        }
        // Every emitter belongs to exactly one category slider, never to master or wind.
        for (EmitterType type : EmitterType.values()) {
            VolumeGroup group = VolumeGroup.of(type);
            check(group != VolumeGroup.MASTER && group != VolumeGroup.WIND);
            equal(!type.blockOwned(), group == VolumeGroup.ANIMALS);
        }
        equal(VolumeGroup.LEAVES, VolumeGroup.of(EmitterType.LEAF_RUSTLE));
        equal(VolumeGroup.LEAVES, VolumeGroup.of(EmitterType.LEAF_FALL));
        equal(VolumeGroup.LEAVES, VolumeGroup.of(EmitterType.LITTER_SCUTTLE));
        equal(VolumeGroup.DRIPS, VolumeGroup.of(EmitterType.DRIP));
        equal(VolumeGroup.CREAK, VolumeGroup.of(EmitterType.TRUNK_CREAK));
        equal(VolumeGroup.WATER, VolumeGroup.of(EmitterType.WATER_TRICKLE));
        equal(0, VolumeGroup.clampPercent(-5));
        equal(100, VolumeGroup.clampPercent(101));
        equal(37, VolumeGroup.clampPercent(37));

        // Old config files (switches only, no volume keys) keep working and get default volumes.
        EmitterConfig old = EmitterConfig.parse("enabled=true\nwoodpecker_particles=false\nemitter.owl=false\n");
        check(old.masterEnabled() && !old.particlesEnabled() && !old.enabled(EmitterType.OWL));
        for (VolumeGroup group : VolumeGroup.values()) equal(group.defaultPercent(), old.volumePercent(group));

        // Round trip of every slider value, switches untouched.
        EmitterConfig custom = EmitterConfig.parse("emitter.drip=false");
        int value = 3;
        for (VolumeGroup group : VolumeGroup.values()) {
            custom = custom.withVolume(group, value);
            value += 13;
        }
        EmitterConfig read = EmitterConfig.parse(custom.toText());
        equal(custom.toText(), read.toText());
        value = 3;
        for (VolumeGroup group : VolumeGroup.values()) {
            equal(value, read.volumePercent(group));
            value += 13;
        }
        check(!read.enabled(EmitterType.DRIP) && read.enabled(EmitterType.OWL) && read.masterEnabled());
        for (int percent = 0; percent <= 100; percent++) {
            equal(percent, EmitterConfig.parse(defaults.withVolume(VolumeGroup.WIND, percent).toText()).volumePercent(VolumeGroup.WIND));
        }
        // withVolume is a copy and clamps; reset restores volumes but keeps switches.
        EmitterConfig changed = defaults.withVolume(VolumeGroup.WATER, 250).withVolume(VolumeGroup.DRIPS, -7);
        equal(100, changed.volumePercent(VolumeGroup.WATER));
        equal(0, changed.volumePercent(VolumeGroup.DRIPS));
        equal(100, defaults.volumePercent(VolumeGroup.DRIPS));
        EmitterConfig reset = EmitterConfig.parse("emitter.owl=false\nvolume.wind=90\nvolume.master=5").withDefaultVolumes();
        equal(40, reset.volumePercent(VolumeGroup.WIND));
        equal(100, reset.volumePercent(VolumeGroup.MASTER));
        check(!reset.enabled(EmitterType.OWL));

        // Accepted spellings and clamps.
        equal(55, EmitterConfig.parse("volume.wind=55").volumePercent(VolumeGroup.WIND));
        equal(55, EmitterConfig.parse(" VOLUME.Wind = 55 % ").volumePercent(VolumeGroup.WIND));
        equal(13, EmitterConfig.parse("volume.wind=12.6").volumePercent(VolumeGroup.WIND));
        equal(0, EmitterConfig.parse("volume.wind=-20").volumePercent(VolumeGroup.WIND));
        equal(100, EmitterConfig.parse("volume.wind=4000").volumePercent(VolumeGroup.WIND));
        equal(100, EmitterConfig.parse("volume.wind=1e30").volumePercent(VolumeGroup.WIND));
        equal(70, EmitterConfig.parse("volume.wind=10\nvolume.wind=70").volumePercent(VolumeGroup.WIND));
        // Malformed values fall back to the default of that slider and never throw.
        for (String bad : new String[]{"", " ", "loud", "true", "NaN", "Infinity", "-Infinity", "50%%", "5 0", "0x20", "1,5",
                "99999999999999999999", "%", "=", "\u0000"}) {
            EmitterConfig parsed = EmitterConfig.parse("volume.wind=" + bad + "\nvolume.unknown=10\nvolume.=10\nvolume.water=30");
            equal(40, parsed.volumePercent(VolumeGroup.WIND));
            equal(30, parsed.volumePercent(VolumeGroup.WATER));
            equal(100, parsed.volumePercent(VolumeGroup.MASTER));
        }

        // Effective volume = base x category x master, only ever scaling down.
        near(1.0f, defaults.gain(VolumeGroup.MASTER));
        near(0.4f, defaults.gain(VolumeGroup.WIND));
        near(0.6f, defaults.effectiveVolume(0.6f, VolumeGroup.LEAVES));
        EmitterConfig half = defaults.withVolume(VolumeGroup.MASTER, 50).withVolume(VolumeGroup.ANIMALS, 50);
        near(0.5f, half.gain(VolumeGroup.MASTER));
        near(0.25f, half.gain(VolumeGroup.ANIMALS));
        near(0.2f, half.effectiveVolume(0.8f, VolumeGroup.ANIMALS));
        near(0.4f, half.effectiveVolume(0.8f, VolumeGroup.LEAVES));
        near(0.5f, half.effectiveVolume(5.0f, VolumeGroup.LEAVES));        // bases above 1 are clamped first
        equal(0.0f, half.effectiveVolume(0.0f, VolumeGroup.LEAVES));
        equal(0.0f, half.effectiveVolume(-1.0f, VolumeGroup.LEAVES));
        equal(0.0f, half.effectiveVolume(Float.NaN, VolumeGroup.LEAVES));
        equal(0.0f, defaults.withVolume(VolumeGroup.MASTER, 0).effectiveVolume(1.0f, VolumeGroup.WATER));
        equal(0.0f, defaults.withVolume(VolumeGroup.WATER, 0).effectiveVolume(1.0f, VolumeGroup.WATER));
        for (VolumeGroup group : VolumeGroup.values()) {
            for (int master = 0; master <= 100; master += 20) {
                for (int own = 0; own <= 100; own += 20) {
                    EmitterConfig c = defaults.withVolume(group, own).withVolume(VolumeGroup.MASTER, master);
                    for (float base : new float[]{0.05f, 0.5f, 1.0f}) {
                        float volume = c.effectiveVolume(base, group);
                        check(volume >= 0.0f && volume <= base + 1e-6f);
                    }
                }
            }
        }
    }

    private static void bedMixer() {
        EmitterConfig config = EmitterConfig.defaults();
        BedMixer mixer = new BedMixer();
        BedMixer.Bed maple = BedMixer.Bed.MAPLE_WOOD;
        BedMixer.Bed redwood = BedMixer.Bed.OLD_GROWTH_REDWOOD;
        equal(AtmosphereIds.MAPLE_LOOP, maple.soundEvent());
        equal(AtmosphereIds.REDWOOD_LOOP, redwood.soundEvent());
        check(!mixer.audible(maple) && !mixer.audible(redwood));
        equal(0.0f, mixer.volume(maple, config));
        // Outside the biomes nothing ever becomes audible.
        for (int i = 0; i < 100; i++) mixer.tick(BiomeKind.OTHER, true);
        check(!mixer.audible(maple) && !mixer.audible(redwood));
        // Fade in over FADE_TICKS, monotonically, up to wind x master.
        float previous = 0.0f;
        for (int i = 1; i <= BedMixer.FADE_TICKS; i++) {
            mixer.tick(BiomeKind.MAPLE_WOOD, true);
            check(mixer.audible(maple) && !mixer.audible(redwood));
            float volume = mixer.volume(maple, config);
            check(volume > previous && volume <= 0.4f + 1e-6f);
            previous = volume;
        }
        near(1.0f, mixer.level(maple));
        near(0.4f, mixer.volume(maple, config));
        mixer.tick(BiomeKind.MAPLE_WOOD, true);
        near(1.0f, mixer.level(maple));
        // Sliders apply immediately, without touching the fade.
        near(0.2f, mixer.volume(maple, config.withVolume(VolumeGroup.MASTER, 50)));
        near(1.0f, mixer.volume(maple, config.withVolume(VolumeGroup.WIND, 100)));
        equal(0.0f, mixer.volume(maple, config.withVolume(VolumeGroup.WIND, 0)));
        check(mixer.audible(maple));                                   // slider at 0 keeps the single instance alive
        // Biome change: cross-fade, both audible in between, sum of levels stays 1.
        for (int i = 1; i < BedMixer.FADE_TICKS; i++) {
            mixer.tick(BiomeKind.OLD_GROWTH_REDWOOD, true);
            check(mixer.audible(maple) && mixer.audible(redwood));
            near(1.0f, mixer.level(maple) + mixer.level(redwood));
        }
        mixer.tick(BiomeKind.OLD_GROWTH_REDWOOD, true);
        check(!mixer.audible(maple) && mixer.audible(redwood));
        near(1.0f, mixer.level(redwood));
        // Leaving the biomes or switching the soundscape off fades out; reset silences at once.
        mixer.tick(BiomeKind.OTHER, true);
        check(mixer.audible(redwood) && mixer.level(redwood) < 1.0f);
        for (int i = 0; i < BedMixer.FADE_TICKS; i++) mixer.tick(BiomeKind.OTHER, true);
        check(!mixer.audible(redwood));
        for (int i = 0; i < 10; i++) mixer.tick(BiomeKind.MAPLE_WOOD, true);
        mixer.tick(BiomeKind.MAPLE_WOOD, false);
        check(mixer.audible(maple) && mixer.level(maple) < 10.0f / BedMixer.FADE_TICKS);
        mixer.reset();
        check(!mixer.audible(maple) && !mixer.audible(redwood));
        equal(0.0f, mixer.level(maple));
        // Rapid biome flicker never leaves the 0..1 range.
        Random random = new Random(7);
        for (int i = 0; i < 5000; i++) {
            mixer.tick(BiomeKind.values()[random.nextInt(3)], random.nextInt(10) != 0);
            for (BedMixer.Bed bed : BedMixer.Bed.values()) {
                float level = mixer.level(bed);
                float volume = mixer.volume(bed, config);
                if (!(level >= 0 && level <= 1 && volume >= 0 && volume <= 0.4f + 1e-6f)) throw new AssertionError("fade range");
            }
        }
        checks++;
    }

    private static void near(float expected, float actual) {
        if (Math.abs(expected - actual) > 1e-5f) throw new AssertionError("Expected " + expected + " but got " + actual);
        checks++;
    }

    // ------------------------------------------------------------ resources

    private static void soundResources() throws IOException {
        Map<String, Object> sounds = object(json(ASSETS + "sounds.json"));
        equal(new HashSet<>(AtmosphereIds.SOUND_EVENTS), sounds.keySet());
        Set<String> files = new HashSet<>();
        long totalBytes = 0;
        for (String event : AtmosphereIds.SOUND_EVENTS) {
            Map<String, Object> definition = object(sounds.get(event));
            equal("subtitles." + AtmosphereIds.MOD_ID + "." + event, definition.get("subtitle"));
            check(!definition.containsKey("replace"));
            List<Object> variants = list(definition.get("sounds"));
            boolean loop = event.endsWith(".loop");
            boolean block = event.startsWith("block.");
            check(loop ? variants.size() == 1 : variants.size() >= 2);
            Set<String> names = new HashSet<>();
            for (Object entry : variants) {
                Map<String, Object> variant = object(entry);
                String name = (String) variant.get("name");
                check(name.startsWith(AtmosphereIds.MOD_ID + ":") && names.add(name));
                check(!variant.containsKey("type"));
                equal(loop, Boolean.TRUE.equals(variant.get("stream")));
                number(variant, "volume", 0.05, 1.0, true);
                number(variant, "pitch", 0.5, 1.5, false);
                number(variant, "weight", 1, 20, false);
                number(variant, "attenuation_distance", 8, 64, !loop && !block);
                String path = ASSETS + "sounds/" + name.substring(name.indexOf(':') + 1) + ".ogg";
                int[] header = oggHeader(path);
                int size = header[0];
                check(size > 1000 && size <= (loop ? MAX_LOOP_BYTES : MAX_ONE_SHOT_BYTES));
                equal(loop ? 2 : 1, header[1]);        // positional sounds must be mono; only the beds are stereo
                equal(44100, header[2]);
                if (files.add(path)) totalBytes += size;
            }
        }
        check(totalBytes <= MAX_TOTAL_BYTES);
        check(files.size() >= 50);
        // Every emitter sound has enough variants not to repeat audibly.
        check(list(object(sounds.get(AtmosphereIds.SONGBIRD)).get("sounds")).size() >= 8);
        // Provenance: every shipped file is documented.
        Path sources = Path.of("SOUND_SOURCES.md");
        check(Files.isRegularFile(sources));
        String provenance = Files.readString(sources, StandardCharsets.UTF_8);
        for (String path : files) {
            String relative = path.substring((ASSETS + "sounds/").length());
            if (!provenance.contains("`" + relative + "`")) throw new AssertionError("Undocumented sound: " + relative);
            checks++;
        }
        check(provenance.contains("Public domain") && provenance.contains("CC0") && provenance.contains("2026-12-18"));
    }

    /** Returns {file size, channels, sample rate} after validating the Ogg page and Vorbis identification header. */
    private static int[] oggHeader(String path) throws IOException {
        byte[] data;
        try (InputStream stream = open(path)) {
            data = stream.readAllBytes();
        }
        check(data.length > 64 && data[0] == 'O' && data[1] == 'g' && data[2] == 'g' && data[3] == 'S');
        int segments = data[26] & 0xFF;
        int packet = 27 + segments;
        check(data[packet] == 1 && new String(data, packet + 1, 6, StandardCharsets.US_ASCII).equals("vorbis"));
        int channels = data[packet + 11] & 0xFF;
        int rate = (data[packet + 12] & 0xFF) | (data[packet + 13] & 0xFF) << 8 | (data[packet + 14] & 0xFF) << 16
                | (data[packet + 15] & 0xFF) << 24;
        return new int[]{data.length, channels, rate};
    }

    private static void number(Map<String, Object> map, String key, double min, double max, boolean required) {
        Object value = map.get(key);
        if (value == null) {
            check(!required);
            return;
        }
        double number = (Double) value;
        check(number >= min && number <= max);
    }

    private static void languages() throws IOException {
        Map<String, Object> english = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> german = object(json(ASSETS + "lang/de_de.json"));
        equal(english.keySet(), german.keySet());
        List<String> ui = new ArrayList<>(List.of("jonacraft_atmosphere.options.open", "jonacraft_atmosphere.options.title",
                "jonacraft_atmosphere.options.reset", "key.jonacraft_atmosphere.sounds", "key.categories.jonacraft"));
        for (VolumeGroup group : VolumeGroup.values()) ui.add("jonacraft_atmosphere.options.volume." + group.key());
        for (String key : ui) {
            for (Map<String, Object> lang : List.of(english, german)) {
                check(lang.get(key) instanceof String string && !string.isBlank() && string.length() <= 40);
            }
        }
        equal(AtmosphereIds.SOUND_EVENTS.size() + ui.size(), english.size());
        for (String event : AtmosphereIds.SOUND_EVENTS) {
            String key = "subtitles." + AtmosphereIds.MOD_ID + "." + event;
            for (Map<String, Object> lang : List.of(english, german)) {
                Object text = lang.get(key);
                check(text instanceof String string && !string.isBlank() && string.length() <= 48);
            }
        }
    }

    private static void metadata() throws IOException {
        Map<String, Object> mod = object(json("fabric.mod.json"));
        equal(AtmosphereIds.MOD_ID, mod.get("id"));
        equal("MIT", mod.get("license"));
        equal("*", mod.get("environment"));
        check(mod.get("version") instanceof String version && !version.isBlank());
        Map<String, Object> entrypoints = object(mod.get("entrypoints"));
        equal(List.of("io.github.codingjona.jonacraft.atmosphere.JonaCraftAtmosphere"), entrypoints.get("main"));
        equal(List.of("io.github.codingjona.jonacraft.atmosphere.client.JonaCraftAtmosphereClient"), entrypoints.get("client"));
        Map<String, Object> depends = object(mod.get("depends"));
        equal("1.21.1", depends.get("minecraft"));
        equal(">=21", depends.get("java"));
        check(depends.containsKey("fabric-api") && depends.containsKey("fabricloader"));
        check(!depends.containsKey("jonacraft_terra") && !depends.containsKey("jonacraft_core"));   // Terra stays optional
        // The leaf-litter tag must only use optional entries for foreign blocks.
        Map<String, Object> tag = object(json("data/" + AtmosphereIds.MOD_ID + "/tags/block/" + AtmosphereIds.TAG_LEAF_LITTER + ".json"));
        equal(Boolean.FALSE, tag.get("replace"));
        List<Object> values = list(tag.get("values"));
        check(!values.isEmpty());
        for (Object value : values) {
            Map<String, Object> entry = object(value);
            check(((String) entry.get("id")).matches("[a-z0-9_]+:[a-z0-9_/]+"));
            equal(Boolean.FALSE, entry.get("required"));
        }
    }

    private static InputStream open(String path) {
        InputStream stream = AtmosphereSelfTest.class.getClassLoader().getResourceAsStream(path);
        if (stream == null) throw new AssertionError("Missing resource: " + path);
        checks++;
        return stream;
    }

    private static Object json(String path) throws IOException {
        try (InputStream stream = open(path)) {
            try {
                return new Json(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).document();
            } catch (RuntimeException exception) {
                throw new AssertionError("Invalid JSON in " + path + ": " + exception.getMessage(), exception);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        if (!(value instanceof Map)) throw new AssertionError("Expected JSON object but got " + value);
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        if (!(value instanceof List)) throw new AssertionError("Expected JSON array but got " + value);
        return (List<Object>) value;
    }

    /** Minimal strict JSON reader for test resources (objects, arrays, strings, numbers, literals). */
    private static final class Json {
        private final String text;
        private int at;

        Json(String text) { this.text = text; }

        Object document() {
            Object value = value();
            space();
            if (at != text.length()) throw error("trailing content");
            return value;
        }

        private Object value() {
            space();
            if (at >= text.length()) throw error("unexpected end");
            char c = text.charAt(at);
            if (c == '{') {
                at++;
                Map<String, Object> map = new LinkedHashMap<>();
                space();
                if (peek('}')) return map;
                do {
                    space();
                    String key = string();
                    space();
                    expect(':');
                    if (map.put(key, value()) != null) throw error("duplicate key " + key);
                    space();
                } while (peek(','));
                expect('}');
                return map;
            }
            if (c == '[') {
                at++;
                List<Object> values = new ArrayList<>();
                space();
                if (peek(']')) return values;
                do {
                    values.add(value());
                    space();
                } while (peek(','));
                expect(']');
                return values;
            }
            if (c == '"') return string();
            if (text.startsWith("true", at)) { at += 4; return Boolean.TRUE; }
            if (text.startsWith("false", at)) { at += 5; return Boolean.FALSE; }
            int start = at;
            while (at < text.length() && "+-0123456789.eE".indexOf(text.charAt(at)) >= 0) at++;
            if (start == at) throw error("unexpected character '" + c + "'");
            return Double.valueOf(text.substring(start, at));
        }

        private String string() {
            expect('"');
            StringBuilder builder = new StringBuilder();
            while (true) {
                if (at >= text.length()) throw error("unterminated string");
                char c = text.charAt(at++);
                if (c == '"') return builder.toString();
                if (c == '\\') {
                    char escaped = text.charAt(at++);
                    switch (escaped) {
                        case '"', '\\', '/' -> builder.append(escaped);
                        case 'n' -> builder.append('\n');
                        case 't' -> builder.append('\t');
                        case 'u' -> { builder.append((char) Integer.parseInt(text.substring(at, at + 4), 16)); at += 4; }
                        default -> throw error("unsupported escape");
                    }
                } else {
                    builder.append(c);
                }
            }
        }

        private void space() { while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++; }
        private boolean peek(char c) {
            if (at < text.length() && text.charAt(at) == c) { at++; return true; }
            return false;
        }
        private void expect(char c) { if (!peek(c)) throw error("expected '" + c + "'"); }
        private RuntimeException error(String message) { return new IllegalStateException(message + " at offset " + at); }
    }

    // -------------------------------------------------------------- helpers

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Check failed (after " + checks + " passed checks)");
        checks++;
    }

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected " + expected + " but got " + actual);
        }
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
