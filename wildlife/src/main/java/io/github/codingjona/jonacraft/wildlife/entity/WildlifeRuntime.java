package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.ConfigLogic;
import io.github.codingjona.jonacraft.wildlife.GuardLogic;
import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import io.github.codingjona.jonacraft.wildlife.PathBudget;
import io.github.codingjona.jonacraft.wildlife.PerformanceTuning;
import io.github.codingjona.jonacraft.wildlife.TacticsLogic;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Server-thread shared state of the wildlife mod: path budget, per-level noise buffers and the config. */
public final class WildlifeRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger(JonaCraftWildlife.MOD_ID);
    private static final Map<ResourceKey<Level>, NoiseBuffer> NOISE = new HashMap<>();
    private static PathBudget budget = new PathBudget(PathBudget.DEFAULT_PER_TICK);
    private static boolean zombies = true;
    private static boolean skeletons = true;
    private static boolean hearing = true;
    private static boolean roam = true;
    private static boolean zombieTactics = true;
    private static boolean skeletonTactics = true;
    private static boolean spiderTactics = true;
    private static boolean creeperTactics = true;
    private static boolean pillagerTactics = true;
    private static boolean vindicatorTactics = true;
    private static boolean witchTactics = true;
    private static boolean endermen = true;
    private static boolean drowned = true;
    private static boolean drownedTactics = true;
    private static boolean guardians = true;
    private static boolean villagerHearing = true;
    private static boolean villagerHide = true;
    private static boolean villagerGait = true;
    private static boolean cows = true;
    private static boolean sheep = true;
    private static boolean pigs = true;
    private static boolean chickens = true;
    private static boolean wariness = true;
    private static boolean animalWater = true;
    private static boolean animalSleep = true;
    private static boolean deerWater = true;
    private static boolean deerSleep = true;
    private static boolean deerHome = true;
    private static boolean wolfWater = true;
    private static boolean wolfSleep = true;
    private static boolean wolfHome = true;
    private static boolean cod = true;
    private static boolean salmon = true;
    private static boolean tropicalFish = true;
    private static boolean pufferfish = true;
    private static boolean dolphins = true;
    private static boolean squid = true;
    private static boolean glowSquid = true;
    // Test aid (a headless server has no player to measure distance to): null = tier by nearest player.
    private static io.github.codingjona.jonacraft.wildlife.Locomotion.Tier forcedWaterTier;
    // Performance knobs: raw file values kept so the profile (known only once every mod is initialised) can be
    // applied at server start; an explicit value in the file always wins over the profile.
    private static Properties tuningSource = new Properties();
    private static volatile int fishThinkTicks = io.github.codingjona.jonacraft.wildlife.SchoolLogic.DEFAULT_THINK_TICKS;
    // Server thread only. Weak keys: a removed entity or a logged-out player never stays referenced.
    private static final Map<Entity, Long> STAGGER = new WeakHashMap<>();
    private static final Map<Entity, Long> PARRY = new WeakHashMap<>();
    // One entry per mob in a combat reaction: {first tick, end tick} of the whole episode (renewals only move the end).
    private static final Map<Entity, long[]> EPISODE = new WeakHashMap<>();
    // Test aid: entities that count as holding a raised shield (a headless server has no player to raise one).
    private static final java.util.Set<Entity> TEST_BLOCKING = java.util.Collections.newSetFromMap(new WeakHashMap<>());
    // The last few big reactions {tick, x, z}, with the type of the mob that went down; pack mates nearby hesitate.
    private static final int DOWN_SLOTS = 8;
    private static final long[][] DOWN = new long[DOWN_SLOTS][3];
    private static final net.minecraft.world.entity.EntityType<?>[] DOWN_TYPE = new net.minecraft.world.entity.EntityType<?>[DOWN_SLOTS];
    private static final int[] DOWN_ID = new int[DOWN_SLOTS];
    private static final ResourceKey<?>[] DOWN_LEVEL = new ResourceKey<?>[DOWN_SLOTS];
    private static int downNext;
    private static long lastDown = Long.MIN_VALUE / 2;
    /** Ticks mobs hesitate after the player's successful parry. */
    public static final int PARRY_HESITATION_TICKS = 15;

    private WildlifeRuntime() {}

    public static PathBudget budget() { return budget; }
    /** ACTIVE-tier school think interval for this session (profile default or explicit config value). */
    public static int fishThinkTicks() { return fishThinkTicks; }

    /**
     * Applies the performance profile published by JonaCraft Core (absent: wildlife's own default, balanced).
     * Called at server start, when every mod's initializer has run.
     */
    static void applyProfile() {
        Object shared = FabricLoader.getInstance().getObjectShare().get(PerformanceTuning.SHARE_KEY);
        PerformanceTuning.Profile profile = PerformanceTuning.profile(shared);
        PerformanceTuning.Values values = PerformanceTuning.resolve(tuningSource, profile);
        fishThinkTicks = values.fishThinkTicks();
        LOGGER.info("Wildlife performance: profile={} fish_think_ticks={}{}", profile.name().toLowerCase(
                java.util.Locale.ROOT), fishThinkTicks,
                PerformanceTuning.isExplicit(tuningSource, PerformanceTuning.FISH_THINK_TICKS) ? " (explicit)" : "");
    }
    public static boolean zombiesEnabled() { return zombies; }
    public static boolean skeletonsEnabled() { return skeletons; }
    public static boolean hearingEnabled() { return hearing; }
    public static boolean roamEnabled() { return roam; }
    public static boolean zombieTactics() { return zombieTactics; }
    public static boolean skeletonTactics() { return skeletonTactics; }
    public static boolean spiderTactics() { return spiderTactics; }
    public static boolean creeperTactics() { return creeperTactics; }
    public static boolean wariness() { return wariness; }
    public static boolean pillagerTactics() { return pillagerTactics; }
    public static boolean vindicatorTactics() { return vindicatorTactics; }
    public static boolean witchTactics() { return witchTactics; }
    public static boolean endermenEnabled() { return endermen; }
    public static boolean drownedEnabled() { return drowned; }
    public static boolean drownedTactics() { return drownedTactics; }
    public static boolean guardiansEnabled() { return guardians; }
    public static boolean villagerHearing() { return villagerHearing; }
    public static boolean villagerHide() { return villagerHide; }
    public static boolean villagerGait() { return villagerGait; }
    /** Whether the villager layer is attached at all (any of its parts on). */
    public static boolean villagersEnabled() { return villagerHearing || villagerGait; }

    /** Whether the farm-animal goal may be attached to this species (config switch). */
    public static boolean animalEnabled(io.github.codingjona.jonacraft.wildlife.FarmLogic.Species species) {
        return switch (species) {
            case COW -> cows;
            case SHEEP -> sheep;
            case PIG -> pigs;
            case CHICKEN -> chickens;
        };
    }

    /** Whether the school goal may be attached to this fish species (config switch). */
    public static boolean fishEnabled(io.github.codingjona.jonacraft.wildlife.SchoolLogic.Species species) {
        return switch (species) {
            case COD -> cod;
            case SALMON -> salmon;
            case TROPICAL -> tropicalFish;
            case PUFFER -> pufferfish;
        };
    }

    public static boolean animalWater() { return animalWater; }
    public static boolean animalSleep() { return animalSleep; }
    public static boolean deerWater() { return deerWater; }
    public static boolean deerSleep() { return deerSleep; }
    public static boolean deerHome() { return deerHome; }
    public static boolean wolfWater() { return wolfWater; }
    public static boolean wolfSleep() { return wolfSleep; }
    public static boolean wolfHome() { return wolfHome; }

    public static boolean dolphinsEnabled() { return dolphins; }
    public static boolean squidEnabled() { return squid; }
    public static boolean glowSquidEnabled() { return glowSquid; }

    /** Tier forced by the {@code fishtier} test command for every water goal; null when measured from players. */
    public static io.github.codingjona.jonacraft.wildlife.Locomotion.Tier forcedWaterTier() { return forcedWaterTier; }

    static void forceWaterTier(io.github.codingjona.jonacraft.wildlife.Locomotion.Tier tier) { forcedWaterTier = tier; }

    /** Kinds of player action a combat module can report through {@link #postPlayerAction}. */
    public enum PlayerAction { PARRY }

    /**
     * Integration hook for a player-combat module (no compile dependency in either direction): the given mob was
     * staggered, e.g. by a heavy player blow, and pauses its tactics and its attack for {@code ticks} (clamped to
     * two seconds). Every monster goal, and the deer, wild wolf and farm animal goals, switch off while it lasts and
     * resume afterwards (the zombie keeps its own STAGGERED mode). Server thread only.
     */
    public static void postStagger(Entity entity, int ticks) {
        if (entity == null || entity.level().isClientSide()) return;
        int pause = TacticsLogic.clampPause(ticks);
        if (pause <= 0) return;
        long now = entity.level().getGameTime();
        Long previous = STAGGER.get(entity);
        STAGGER.put(entity, now + pause);
        long[] episode = EPISODE.get(entity);
        if (episode == null || previous == null || previous <= now) {
            // A new reaction (the earlier one, if any, is over).
            episode = new long[] {now, now + pause, 0};
            EPISODE.put(entity, episode);
        } else {
            episode[1] = now + pause;
        }
        // Once the reaction has lasted long enough to count as big (a stun, a knockdown, a hold that goes on: the
        // thrown mob), pack mates nearby hesitate. Once per reaction.
        if (episode[2] == 0 && GuardLogic.bigReaction((int) Math.min(Integer.MAX_VALUE, episode[1] - episode[0]))) {
            episode[2] = 1;
            noteDown(entity, now);
        }
    }

    private static void noteDown(Entity entity, long now) {
        lastDown = now;
        int slot = downNext;
        downNext = (downNext + 1) % DOWN_SLOTS;
        DOWN[slot][0] = now;
        DOWN[slot][1] = Double.doubleToLongBits(entity.getX());
        DOWN[slot][2] = Double.doubleToLongBits(entity.getZ());
        DOWN_TYPE[slot] = entity.getType();
        DOWN_ID[slot] = entity.getId();
        DOWN_LEVEL[slot] = entity.level().dimension();
    }

    /**
     * End tick of the recover beat of a mob whose combat reaction (stun, knockdown, hold: at least
     * {@link GuardLogic#RECOVER_MIN_PAUSE_TICKS} long) has just ended, or 0 when it has none. The value identifies the
     * reaction, so a goal can act on each beat once. Server thread only.
     */
    static long recoverWindowEnd(Entity mob, long now) {
        if (EPISODE.isEmpty()) return 0;
        long[] episode = EPISODE.get(mob);
        if (episode == null || now < episode[1]) return 0;
        if (episode[1] - episode[0] < GuardLogic.RECOVER_MIN_PAUSE_TICKS || now >= episode[1] + GuardLogic.RECOVER_TICKS) {
            EPISODE.remove(mob);
            return 0;
        }
        return episode[1] + GuardLogic.RECOVER_TICKS;
    }

    /**
     * Game time until which {@code mob} hesitates because a mob of its own type within
     * {@link GuardLogic#HESITATE_RANGE} blocks has just gone down in a big combat reaction (knockdown, stun, hold,
     * e.g. thrown by the player); 0 for none. Server thread only.
     */
    static long hesitateUntil(Entity mob, long now) {
        if (now - lastDown >= GuardLogic.HESITATE_TICKS) return 0;
        long until = 0;
        for (int i = 0; i < DOWN_SLOTS; i++) {
            if (DOWN_TYPE[i] == null || DOWN_TYPE[i] != mob.getType() || DOWN_ID[i] == mob.getId()
                    || !mob.level().dimension().equals(DOWN_LEVEL[i])) continue;
            double dx = mob.getX() - Double.longBitsToDouble(DOWN[i][1]);
            double dz = mob.getZ() - Double.longBitsToDouble(DOWN[i][2]);
            if (GuardLogic.hesitates(dx * dx + dz * dz, now - DOWN[i][0])) until = Math.max(until, DOWN[i][0] + GuardLogic.HESITATE_TICKS);
        }
        return until;
    }

    /** Whether the entity holds a raised shield (or counts as doing so through the test aid). */
    static boolean blocking(net.minecraft.world.entity.LivingEntity entity) {
        return entity.isBlocking() || (!TEST_BLOCKING.isEmpty() && TEST_BLOCKING.contains(entity));
    }

    /** Test aid for headless runs: lets the entity count as holding a raised shield (or not). */
    static void testBlocking(Entity entity, boolean on) {
        if (on) TEST_BLOCKING.add(entity); else TEST_BLOCKING.remove(entity);
    }

    static boolean testBlocking(Entity entity) { return TEST_BLOCKING.contains(entity); }

    /**
     * Integration hook for a player-combat module: the player just did {@code kind}. After a PARRY the zombies
     * whose target is that player hesitate for {@link #PARRY_HESITATION_TICKS} before attacking again.
     */
    public static void postPlayerAction(Entity player, PlayerAction kind) {
        if (player == null || kind == null || player.level().isClientSide()) return;
        if (kind == PlayerAction.PARRY) PARRY.put(player, player.level().getGameTime() + PARRY_HESITATION_TICKS);
    }

    /** Game time until which a hook pauses this mob's attack (staggered itself or its target just parried); 0 for none. */
    static long pausedUntil(Entity mob, Entity target) {
        long until = 0;
        Long stagger = STAGGER.get(mob);
        if (stagger != null) until = stagger;
        Long parry = target == null ? null : PARRY.get(target);
        if (parry != null) until = Math.max(until, parry);
        return until;
    }

    /** True while a combat hook pause holds this mob (stumbling, stunned, knocked down). */
    static boolean paused(Entity mob) {
        return io.github.codingjona.jonacraft.wildlife.TacticsLogic.pauseActive(mob.level().getGameTime(),
                pausedUntil(mob, null));
    }

    /**
     * Public entry point for anything that wants animals and monsters to hear something: posts a noise at a
     * position. {@code range} is the distance in blocks at which it fades out. Server thread only.
     */
    public static void postNoise(ServerLevel level, double x, double y, double z, float range,
                                 NoiseBuffer.Source source, UUID sourceId) {
        noise(level).post(new NoiseBuffer.Noise(x, y, z, range, source, sourceId, level.getGameTime()));
    }

    public static NoiseBuffer noise(ServerLevel level) {
        return NOISE.computeIfAbsent(level.dimension(), key -> new NoiseBuffer());
    }

    static void reset() {
        NOISE.clear();
        STAGGER.clear();
        PARRY.clear();
        EPISODE.clear();
        TEST_BLOCKING.clear();
        java.util.Arrays.fill(DOWN_TYPE, null);
        lastDown = Long.MIN_VALUE / 2;
        forcedWaterTier = null;
        budget = new PathBudget(PathBudget.DEFAULT_PER_TICK);
    }

    /** Reads the switches; writes the default file when none exists. Never throws. */
    static void loadConfig() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve(JonaCraftWildlife.MOD_ID + ".properties");
        Properties properties = new Properties();
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, ConfigLogic.defaults(), StandardCharsets.UTF_8);
            }
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Wildlife config {} could not be read, using defaults: {}", file, e.toString());
            properties = new Properties();
        }
        tuningSource = properties;
        zombies = ConfigLogic.monster(properties, ConfigLogic.ZOMBIE);
        skeletons = ConfigLogic.monster(properties, ConfigLogic.SKELETON);
        hearing = ConfigLogic.monster(properties, ConfigLogic.HEARING);
        roam = ConfigLogic.monster(properties, ConfigLogic.ROAM);
        zombieTactics = ConfigLogic.tactic(properties, ConfigLogic.TACTICS_ZOMBIE);
        skeletonTactics = ConfigLogic.tactic(properties, ConfigLogic.TACTICS_SKELETON);
        spiderTactics = ConfigLogic.tactic(properties, ConfigLogic.TACTICS_SPIDER);
        creeperTactics = ConfigLogic.tactic(properties, ConfigLogic.TACTICS_CREEPER);
        pillagerTactics = ConfigLogic.tactic(properties, ConfigLogic.TACTICS_PILLAGER);
        vindicatorTactics = ConfigLogic.tactic(properties, ConfigLogic.TACTICS_VINDICATOR);
        witchTactics = ConfigLogic.tactic(properties, ConfigLogic.TACTICS_WITCH);
        endermen = ConfigLogic.monster(properties, ConfigLogic.ENDERMAN);
        drowned = ConfigLogic.monster(properties, ConfigLogic.DROWNED);
        drownedTactics = ConfigLogic.tactic(properties, ConfigLogic.TACTICS_DROWNED);
        guardians = ConfigLogic.monster(properties, ConfigLogic.GUARDIAN);
        LOGGER.info("Wildlife config: monsters.drowned={} tactics.drowned={} monsters.guardian={}", drowned,
                drownedTactics, guardians);
        villagerHearing = ConfigLogic.villager(properties, ConfigLogic.VILLAGER_HEARING);
        // Hiding is a reaction to something heard, so it needs hearing as well.
        villagerHide = villagerHearing && ConfigLogic.villager(properties, ConfigLogic.VILLAGER_HIDE);
        villagerGait = ConfigLogic.villager(properties, ConfigLogic.VILLAGER_GAIT);
        cows = ConfigLogic.animal(properties, ConfigLogic.ANIMAL_COW);
        sheep = ConfigLogic.animal(properties, ConfigLogic.ANIMAL_SHEEP);
        pigs = ConfigLogic.animal(properties, ConfigLogic.ANIMAL_PIG);
        chickens = ConfigLogic.animal(properties, ConfigLogic.ANIMAL_CHICKEN);
        wariness = ConfigLogic.animal(properties, ConfigLogic.ANIMAL_WARINESS);
        animalWater = ConfigLogic.animal(properties, ConfigLogic.ANIMAL_DRINK);
        animalSleep = ConfigLogic.animal(properties, ConfigLogic.ANIMAL_SLEEP);
        deerWater = ConfigLogic.flag(properties.getProperty(ConfigLogic.DEER_WATER), true);
        deerSleep = ConfigLogic.flag(properties.getProperty(ConfigLogic.DEER_SLEEP), true);
        deerHome = ConfigLogic.flag(properties.getProperty(ConfigLogic.DEER_HOME), true);
        wolfWater = ConfigLogic.flag(properties.getProperty(ConfigLogic.WOLF_WATER), true);
        wolfSleep = ConfigLogic.flag(properties.getProperty(ConfigLogic.WOLF_SLEEP), true);
        wolfHome = ConfigLogic.flag(properties.getProperty(ConfigLogic.WOLF_HOME), true);
        LOGGER.info("Wildlife config: needs(animals.water={} animals.sleep={} deer.water={} deer.sleep={} deer.home={}"
                + " wolves.water={} wolves.sleep={} wolves.home={})", animalWater, animalSleep, deerWater, deerSleep,
                deerHome, wolfWater, wolfSleep, wolfHome);
        cod = ConfigLogic.water(properties, ConfigLogic.WATER_COD);
        salmon = ConfigLogic.water(properties, ConfigLogic.WATER_SALMON);
        tropicalFish = ConfigLogic.water(properties, ConfigLogic.WATER_TROPICAL);
        pufferfish = ConfigLogic.water(properties, ConfigLogic.WATER_PUFFER);
        dolphins = ConfigLogic.water(properties, ConfigLogic.WATER_DOLPHIN);
        squid = ConfigLogic.water(properties, ConfigLogic.WATER_SQUID);
        glowSquid = ConfigLogic.water(properties, ConfigLogic.WATER_GLOW_SQUID);
        LOGGER.info("Wildlife config: water(cod={} salmon={} tropical_fish={} pufferfish={} dolphin={} squid={}"
                + " glow_squid={})", cod, salmon, tropicalFish, pufferfish, dolphins, squid, glowSquid);
        LOGGER.info("Wildlife config: monsters.zombie={} monsters.skeleton={} monsters.hearing={} monsters.roam={}"
                        + " tactics(zombie={} skeleton={} spider={} creeper={})", zombies, skeletons, hearing, roam,
                zombieTactics, skeletonTactics, spiderTactics, creeperTactics);
        LOGGER.info("Wildlife config: animals(cow={} sheep={} pig={} chicken={} wariness={})", cows, sheep, pigs,
                chickens, wariness);
        LOGGER.info("Wildlife config: tactics(pillager={} vindicator={} witch={}) monsters.enderman={}"
                        + " villagers(hearing={} hide={} gait={})", pillagerTactics, vindicatorTactics, witchTactics,
                endermen, villagerHearing, villagerHide, villagerGait);
    }
}
