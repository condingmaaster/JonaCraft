package io.github.codingjona.jonacraft.atmosphere.client;

import io.github.codingjona.jonacraft.atmosphere.JonaCraftAtmosphere;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterConfig;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules.BiomeKind;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterRules.BlockKind;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterScheduler;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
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

/**
 * Client-only positional emitters: every client tick a few random blocks near the camera are looked at
 * (loaded chunks only, constant work, no scans). When a block fits an emitter (leaves, logs, leaf litter,
 * flowing water) and the pure {@link EmitterScheduler} agrees, the matching sound is played AT that block
 * through the normal sound engine, so distance attenuation, the vanilla volume sliders and sound mods apply.
 */
public final class JonaCraftAtmosphereClient implements ClientModInitializer {
    private static final int BIOME_REFRESH_TICKS = 20;
    private static final int MAX_BELOW_CAMERA = 8;
    private static final int WOODPECKER_PARTICLES = 4;
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private final EmitterScheduler scheduler = new EmitterScheduler();
    private final RandomSource random = RandomSource.create();
    private EmitterConfig config = EmitterConfig.defaults();
    private ClientLevel lastLevel;
    private long ticks;
    private BiomeKind biome = BiomeKind.OTHER;

    @Override
    public void onInitializeClient() {
        config = loadConfig(FabricLoader.getInstance().getConfigDir().resolve(EmitterConfig.FILE_NAME));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    /** Reads the switches; writes the default file once if none exists. Never throws. */
    private static EmitterConfig loadConfig(Path file) {
        try {
            if (Files.isRegularFile(file)) {
                if (Files.size(file) > 16_384) return EmitterConfig.defaults();
                return EmitterConfig.parse(Files.readString(file, StandardCharsets.UTF_8));
            }
            Files.createDirectories(file.getParent());
            Files.writeString(file, EmitterConfig.defaults().toText(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException exception) {
            // Unreadable or unwritable config is not fatal: keep the safe defaults.
        }
        return EmitterConfig.defaults();
    }

    private void tick(Minecraft client) {
        ClientLevel level = client.level;
        if (level == null || client.player == null) {
            lastLevel = null;
            return;
        }
        if (client.isPaused()) return;
        ticks++;
        if (level != lastLevel) {
            lastLevel = level;
            biome = BiomeKind.OTHER;
            scheduler.reset(ticks, random::nextDouble);
        }
        scheduler.observeWeather(level.isRaining());
        Vec3 camera = client.gameRenderer.getMainCamera().getPosition();
        BlockPos cameraPos = BlockPos.containing(camera);
        if (ticks % BIOME_REFRESH_TICKS == 0 || biome == BiomeKind.OTHER && ticks % 5 == 0) {
            biome = biomeKind(level.getBiome(cameraPos));
        }
        int budget = scheduler.sampleBudget(config, biome);
        if (budget == 0) return;
        EmitterRules.Conditions conditions = new EmitterRules.Conditions(biome, level.getDayTime(), level.isRaining(),
                level.isThundering(), scheduler.ticksSinceRain());
        for (int i = 0; i < budget; i++) {
            sample(level, camera, cameraPos, conditions);
        }
    }

    private static BiomeKind biomeKind(Holder<Biome> holder) {
        if (holder.is(JonaCraftAtmosphere.MAPLE_WOOD)) return BiomeKind.MAPLE_WOOD;
        if (holder.is(JonaCraftAtmosphere.OLD_GROWTH_REDWOOD)) return BiomeKind.OLD_GROWTH_REDWOOD;
        return BiomeKind.OTHER;
    }

    /** Looks at one random column near the camera; a fixed, small number of block lookups. */
    private void sample(ClientLevel level, Vec3 camera, BlockPos cameraPos, EmitterRules.Conditions conditions) {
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
                emission.volume(), emission.pitch(), false);
    }
}
