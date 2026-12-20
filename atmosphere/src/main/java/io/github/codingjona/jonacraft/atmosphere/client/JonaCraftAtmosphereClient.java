package io.github.codingjona.jonacraft.atmosphere.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.codingjona.jonacraft.atmosphere.JonaCraftAtmosphere;
import io.github.codingjona.jonacraft.atmosphere.logic.BedLifecycle;
import io.github.codingjona.jonacraft.atmosphere.logic.BedMixer;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterConfig;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules.BiomeKind;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules.BlockKind;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterScheduler;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterType;
import io.github.codingjona.jonacraft.atmosphere.logic.VolumeGroup;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Client side of the soundscape.
 * <ul>
 * <li>Positional emitters: every client tick a few random blocks near the camera are looked at (loaded chunks
 * only, constant work, no scans). When a block fits an emitter (leaves, logs, leaf litter, flowing water) and the
 * pure {@link EmitterScheduler} agrees, the matching sound is played AT that block through the normal sound
 * engine, so distance attenuation, the vanilla volume sliders and sound mods apply.</li>
 * <li>Wind beds: one looping non-positional {@link BedSoundInstance} per biome, faded by the pure {@link BedMixer}.</li>
 * <li>Highlands nature sounds, independent of the biome: stream babble and waterfall rush ({@link StreamSounds}),
 * the mountain wind bed ({@link MountainWindSound}) and rare meadow insects ({@link MeadowSounds}).</li>
 * <li>Settings: the JonaCraft volume sliders ({@link AtmosphereSoundsScreen}), reachable from a button on the
 * vanilla Music &amp; Sounds screen and from an (unbound) key mapping; stored in the config directory.</li>
 * </ul>
 */
public final class JonaCraftAtmosphereClient implements ClientModInitializer {
    private static final int BIOME_REFRESH_TICKS = 20;
    private static final int MAX_BELOW_CAMERA = 8;
    private static final int WOODPECKER_PARTICLES = 4;
    private static final int OPTIONS_BUTTON_MAX_WIDTH = 150;
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final Component OPEN_LABEL = Component.translatable("jonacraft_atmosphere.options.open");

    private static volatile EmitterConfig config = EmitterConfig.defaults();
    private static Path configFile;

    private final EmitterScheduler scheduler = new EmitterScheduler();
    private final BedMixer mixer = new BedMixer();
    private final BedSoundInstance[] beds = new BedSoundInstance[BedMixer.Bed.values().length];
    private final BedLifecycle bedLifecycle = new BedLifecycle();
    private final RandomSource random = RandomSource.create();
    private final StreamSounds streams = new StreamSounds();
    private final MountainWindSound mountainWind = new MountainWindSound();
    private final MeadowSounds meadow = new MeadowSounds();
    private KeyMapping openKey;
    private ClientLevel lastLevel;
    private long ticks;
    private BiomeKind biome = BiomeKind.OTHER;

    /** Current settings; replaced as a whole whenever a slider moves. */
    public static EmitterConfig config() {
        return config;
    }

    public static void setConfig(EmitterConfig updated) {
        if (updated != null) config = updated;
    }

    @Override
    public void onInitializeClient() {
        configFile = FabricLoader.getInstance().getConfigDir().resolve(EmitterConfig.FILE_NAME);
        config = loadConfig(configFile, FabricLoader.getInstance().isModLoaded(EmitterConfig.WILDLIFE_MOD_ID));
        AtmosphereSettings.publish();
        openKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.jonacraft_atmosphere.sounds",
                InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.jonacraft"));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof SoundOptionsScreen) ensureOptionsButton(client, screen);
        });
    }

    /**
     * Reads the settings; writes the default file once if none exists and rewrites a file of the old format
     * (so that "auto" becomes visible and editable). Never throws.
     */
    private static EmitterConfig loadConfig(Path file, boolean wildlifePresent) {
        EmitterConfig loaded = EmitterConfig.defaults(wildlifePresent);
        try {
            if (Files.isRegularFile(file)) {
                if (Files.size(file) > EmitterConfig.MAX_TEXT_LENGTH) return loaded;
                loaded = EmitterConfig.parse(Files.readString(file, StandardCharsets.UTF_8), wildlifePresent);
                if (loaded.legacyFormat()) write(file, loaded);
            } else {
                write(file, loaded);
            }
        } catch (IOException | RuntimeException exception) {
            // Unreadable or unwritable config is not fatal: keep what was read, or the safe defaults.
        }
        return loaded;
    }

    /** Persists the current settings (temporary file, then atomic move). Never throws. */
    public static void saveConfig() {
        Path file = configFile;
        if (file == null) return;
        try {
            write(file, config);
        } catch (IOException | RuntimeException exception) {
            // Settings stay active for this session even if they cannot be stored.
        }
    }

    private static void write(Path file, EmitterConfig value) throws IOException {
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, value.toText(), StandardCharsets.UTF_8);
        try {
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException atomicMoveUnsupported) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Adds "JonaCraft Sounds..." to the vanilla Music &amp; Sounds screen: to the right of Done when there is
     * room, otherwise in the top-right corner. Fabric fires AFTER_INIT again on every resize while this screen
     * keeps its widgets (it only re-arranges them), so the button is added only if it is not there yet. Its
     * position is derived from the Done button and refreshed from the one global client tick listener; no
     * per-screen listener is registered.
     */
    private static void ensureOptionsButton(Minecraft client, Screen screen) {
        OptionsButton open = findOptionsButton(screen);
        if (open == null) {
            open = new OptionsButton(button -> client.setScreen(new AtmosphereSoundsScreen(screen)));
            Screens.getButtons(screen).add(open);
        }
        placeOptionsButton(screen, open);
    }

    private static OptionsButton findOptionsButton(Screen screen) {
        for (AbstractWidget widget : Screens.getButtons(screen)) {
            if (widget instanceof OptionsButton button) return button;
        }
        return null;
    }

    /** Marker type so the button can be found again on the screen it was added to. */
    private static final class OptionsButton extends Button {
        OptionsButton(OnPress onPress) {
            super(0, 0, OPTIONS_BUTTON_MAX_WIDTH, 20, OPEN_LABEL, onPress, DEFAULT_NARRATION);
        }
    }

    private static void placeOptionsButton(Screen screen, Button open) {
        Font font = Screens.getTextRenderer(screen);
        int wanted = Math.min(OPTIONS_BUTTON_MAX_WIDTH, font.width(OPEN_LABEL) + 12);
        AbstractWidget done = null;
        for (AbstractWidget widget : Screens.getButtons(screen)) {
            if (widget != open && widget instanceof Button && CommonComponents.GUI_DONE.equals(widget.getMessage())) {
                done = widget;
            }
        }
        if (done != null) {
            int x = done.getX() + done.getWidth() + 8;
            int space = screen.width - x - 6;
            if (space >= wanted) {
                open.setWidth(Math.min(space, OPTIONS_BUTTON_MAX_WIDTH));
                open.setPosition(x, done.getY());
                return;
            }
        }
        open.setWidth(wanted);
        open.setPosition(screen.width - wanted - 6, 6);
    }

    private void tick(Minecraft client) {
        if (client.screen instanceof SoundOptionsScreen) {
            OptionsButton open = findOptionsButton(client.screen);
            if (open != null) placeOptionsButton(client.screen, open);
        }
        while (openKey.consumeClick()) {
            if (client.screen == null) client.setScreen(new AtmosphereSoundsScreen(null));
        }
        ClientLevel level = client.level;
        if (level == null || client.player == null) {
            lastLevel = null;
            stopBeds(client.getSoundManager());
            stopNature(client.getSoundManager());
            return;
        }
        if (client.isPaused()) return;
        ticks++;
        EmitterConfig config = JonaCraftAtmosphereClient.config;
        if (level != lastLevel) {
            lastLevel = level;
            biome = BiomeKind.OTHER;
            scheduler.reset(ticks, random::nextDouble);
            stopNature(client.getSoundManager());
        }
        scheduler.observeWeather(level.isRaining());
        Vec3 camera = client.gameRenderer.getMainCamera().getPosition();
        BlockPos cameraPos = BlockPos.containing(camera);
        if (ticks % BIOME_REFRESH_TICKS == 0 || biome == BiomeKind.OTHER && ticks % 5 == 0) {
            biome = biomeKind(level.getBiome(cameraPos));
        }
        tickBeds(client.getSoundManager(), client.options, config);
        tickNature(client, level, config);
        int budget = scheduler.sampleBudget(config, biome);
        if (budget == 0) return;
        EmitterRules.Conditions conditions = new EmitterRules.Conditions(biome, level.getDayTime(), level.isRaining(),
                level.isThundering(), scheduler.ticksSinceRain());
        for (int i = 0; i < budget; i++) {
            sample(level, camera, cameraPos, conditions, config);
        }
    }

    /**
     * Keeps at most one looping instance per bed; fades come from the mixer, start/stop decisions from the pure
     * {@link BedLifecycle}. {@code SoundManager.isActive} alone is not a reliable "still playing" signal (after
     * the engine drops a channel because the category slider is at zero it reports true again 20 ticks after
     * the start), so a zero master or Ambient slider is treated as "do not hold an instance" explicitly.
     */
    private void tickBeds(SoundManager sounds, Options options, EmitterConfig config) {
        mixer.tick(biome, config.masterEnabled());
        boolean engineReady = engineReady(options);
        for (BedMixer.Bed bed : BedMixer.Bed.values()) {
            int i = bed.ordinal();
            BedSoundInstance instance = beds[i];
            boolean alive = instance != null && !instance.isStopped() && sounds.isActive(instance);
            switch (bedLifecycle.step(bed, ticks, mixer.audible(bed), engineReady, alive)) {
                case RELEASE -> releaseBed(sounds, i);
                case START -> {
                    releaseBed(sounds, i);                   // never two instances for one bed
                    beds[i] = new BedSoundInstance(bed, () -> mixer.volume(bed, JonaCraftAtmosphereClient.config));
                    sounds.play(beds[i]);
                }
                case NONE -> { }
            }
        }
    }

    /** Stops the bed's instance in the engine (and marks it stopped in case the engine starts it late), then forgets it. */
    private void releaseBed(SoundManager sounds, int index) {
        BedSoundInstance instance = beds[index];
        if (instance == null) return;
        instance.end();
        sounds.stop(instance);
        beds[index] = null;
    }

    /** Streams, mountain wind and insects; each does nothing at all while its switch is off. */
    private void tickNature(Minecraft client, ClientLevel level, EmitterConfig config) {
        SoundManager sounds = client.getSoundManager();
        boolean engineReady = engineReady(client.options);
        Vec3 camera = client.gameRenderer.getMainCamera().getPosition();
        streams.tick(level, camera, sounds, config, engineReady, ticks);
        mountainWind.tick(level, client.gameRenderer.getMainCamera(), sounds, config, engineReady, ticks);
        meadow.tick(level, camera, config, mountainWind.target(), ticks);
    }

    private void stopNature(SoundManager sounds) {
        streams.stop(sounds);
        mountainWind.stop(sounds);
        meadow.reset();
    }

    /** The engine would keep a new Ambient/Environment sound: master and Ambient sliders above zero. */
    private static boolean engineReady(Options options) {
        return options.getSoundSourceVolume(SoundSource.MASTER) > 0.0f
                && options.getSoundSourceVolume(SoundSource.AMBIENT) > 0.0f;
    }

    private void stopBeds(SoundManager sounds) {
        mixer.reset();
        bedLifecycle.reset();
        for (int i = 0; i < beds.length; i++) releaseBed(sounds, i);
    }

    private static BiomeKind biomeKind(Holder<Biome> holder) {
        if (holder.is(JonaCraftAtmosphere.MAPLE_WOOD)) return BiomeKind.MAPLE_WOOD;
        if (holder.is(JonaCraftAtmosphere.OLD_GROWTH_REDWOOD)) return BiomeKind.OLD_GROWTH_REDWOOD;
        return BiomeKind.OTHER;
    }

    /** Looks at one random column near the camera; a fixed, small number of block lookups. */
    private void sample(ClientLevel level, Vec3 camera, BlockPos cameraPos, EmitterRules.Conditions conditions,
                        EmitterConfig config) {
        int radius = EmitterRules.RADIUS;
        int x = cameraPos.getX() + random.nextInt(2 * radius + 1) - radius;
        int z = cameraPos.getZ() + random.nextInt(2 * radius + 1) - radius;
        if (!level.hasChunk(x >> 4, z >> 4)) return;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        if (top < level.getMinBuildHeight()) return;
        int low = Math.max(level.getMinBuildHeight(), cameraPos.getY() - MAX_BELOW_CAMERA);
        int y = top;
        if (top > low && random.nextBoolean()) y = low + random.nextInt(top - low + 1);
        BlockPos pos = new BlockPos(x, y, z);
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return;

        BlockKind kind;
        boolean skyAccess = false;
        boolean airBelow = false;
        int trunkBelow = 0;
        Direction exposed = null;
        FluidState fluid = state.getFluidState();
        if (fluid.is(FluidTags.WATER) && !fluid.isSource()) {
            kind = BlockKind.FLOWING_WATER;
        } else if (state.is(JonaCraftAtmosphere.LEAF_LITTER)) {
            kind = BlockKind.LEAF_LITTER;
        } else if (state.is(BlockTags.LEAVES)) {
            kind = BlockKind.LEAVES;
            skyAccess = level.canSeeSky(pos.above());
            airBelow = level.getBlockState(pos.below()).isAir();
        } else if (state.is(BlockTags.LOGS)) {
            kind = BlockKind.LOG;
            int start = random.nextInt(HORIZONTAL.length);
            for (int i = 0; i < HORIZONTAL.length && exposed == null; i++) {
                Direction side = HORIZONTAL[(start + i) % HORIZONTAL.length];
                if (level.getBlockState(pos.relative(side)).isAir()) exposed = side;
            }
            while (trunkBelow < EmitterRules.MIN_TRUNK_BELOW
                    && level.getBlockState(pos.below(trunkBelow + 1)).is(BlockTags.LOGS)) {
                trunkBelow++;
            }
        } else {
            // Leaf litter is usually a thin non-blocking layer resting on the top block of the column.
            BlockPos above = pos.above();
            BlockState resting = level.getBlockState(above);
            if (!resting.is(JonaCraftAtmosphere.LEAF_LITTER)) return;
            kind = BlockKind.LEAF_LITTER;
            pos = above;
            state = resting;
        }

        double sx = pos.getX() + 0.5;
        double sy = pos.getY() + 0.5;
        double sz = pos.getZ() + 0.5;
        double distance = Math.sqrt(camera.distanceToSqr(sx, sy, sz));
        EmitterRules.Candidate candidate = new EmitterRules.Candidate(kind, distance, pos.getY() - cameraPos.getY(),
                skyAccess, exposed != null, trunkBelow, top - pos.getY(), airBelow);
        EmitterScheduler.Emission emission = scheduler.offer(config, conditions, candidate, ticks, random::nextDouble);
        if (emission == null) return;

        EmitterType type = emission.type();
        float volume = config.effectiveVolume(emission.volume(), VolumeGroup.of(type));
        if (volume <= 0.0f) return;                          // slider at 0: nothing to play (and no particles)
        if (type == EmitterType.DRIP) {
            sy -= 1.0;
        } else if (type == EmitterType.WOODPECKER && exposed != null) {
            sx += exposed.getStepX() * 0.55;
            sz += exposed.getStepZ() * 0.55;
            if (config.particlesEnabled()) {
                BlockParticleOption bark = new BlockParticleOption(ParticleTypes.BLOCK, state);
                for (int i = 0; i < WOODPECKER_PARTICLES; i++) {
                    level.addParticle(bark, sx, sy + (random.nextDouble() - 0.5) * 0.4, sz, 0.0, 0.0, 0.0);
                }
            }
        }
        SoundSource source = type.blockOwned() ? SoundSource.BLOCKS : SoundSource.AMBIENT;
        level.playLocalSound(sx, sy, sz, JonaCraftAtmosphere.sound(type.soundEvent()), source,
                volume, emission.pitch(), false);
    }
}
