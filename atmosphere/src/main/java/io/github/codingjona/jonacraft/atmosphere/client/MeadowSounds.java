package io.github.codingjona.jonacraft.atmosphere.client;

import io.github.codingjona.jonacraft.atmosphere.JonaCraftAtmosphere;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterConfig;
import io.github.codingjona.jonacraft.atmosphere.logic.MeadowLife;
import io.github.codingjona.jonacraft.atmosphere.logic.VolumeGroup;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Grasshoppers and crickets, client side: at most one random column per tick (and none outside their hours, in
 * rain or in wind), a handful of reads, and a one-shot played at the plant through the normal sound engine in the
 * Ambient/Environment category. All rules and rates live in the pure {@link MeadowLife}.
 */
final class MeadowSounds {
    private final MeadowLife life = new MeadowLife();
    private final RandomSource random = RandomSource.create();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private boolean started;

    void tick(ClientLevel level, Vec3 camera, EmitterConfig config, double wind, long now) {
        if (!config.masterEnabled() || !config.meadowLifeEnabled() || config.gain(VolumeGroup.MEADOW) <= 0.0f) return;
        if (!started) {
            life.reset(now, random::nextDouble);
            started = true;
        }
        long dayTime = level.getDayTime();
        boolean raining = level.isRaining();
        if (!MeadowLife.active(dayTime, raining, wind)) return;
        int radius = MeadowLife.RADIUS;
        BlockPos center = BlockPos.containing(camera);
        int x = center.getX() + random.nextInt(2 * radius + 1) - radius;
        int z = center.getZ() + random.nextInt(2 * radius + 1) - radius;
        if (!level.hasChunk(x >> 4, z >> 4)) return;
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        BlockState plant = level.getBlockState(cursor.set(x, surface, z));
        boolean grassy = plant.is(BlockTags.FLOWERS)
                || MeadowLife.grassyPlant(BuiltInRegistries.BLOCK.getKey(plant.getBlock()).getPath());
        if (!grassy) return;
        double px = x + 0.5;
        double py = surface + 0.3;
        double pz = z + 0.5;
        double distance = Math.sqrt(camera.distanceToSqr(px, py, pz));
        float temperature = level.getBiome(cursor).value().getBaseTemperature();
        MeadowLife.Spot spot = new MeadowLife.Spot(distance, true, level.canSeeSky(cursor), temperature);
        MeadowLife.Emission emission = life.offer(spot, dayTime, raining, wind, now, random::nextDouble);
        if (emission == null) return;
        float volume = config.effectiveVolume(emission.volume(), VolumeGroup.MEADOW);
        if (volume <= 0.0f) return;
        level.playLocalSound(px, py, pz, JonaCraftAtmosphere.sound(emission.insect().soundEvent()), SoundSource.AMBIENT,
                volume, emission.pitch(), false);
    }

    /** Level unloaded: the next level staggers its first insects again. */
    void reset() {
        started = false;
    }
}
