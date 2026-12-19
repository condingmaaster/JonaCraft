package io.github.codingjona.jonacraft.atmosphere.client;

import io.github.codingjona.jonacraft.atmosphere.JonaCraftAtmosphere;
import io.github.codingjona.jonacraft.atmosphere.logic.AtmosphereIds;
import io.github.codingjona.jonacraft.atmosphere.logic.BedLifecycle;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterConfig;
import io.github.codingjona.jonacraft.atmosphere.logic.MountainWind;
import io.github.codingjona.jonacraft.atmosphere.logic.SmoothLevel;
import io.github.codingjona.jonacraft.atmosphere.logic.VolumeGroup;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;

/**
 * Wind bed on ridges and peaks, client side: two ring points per tick feed the pure {@link MountainWind}, the
 * pure {@link SmoothLevel} fades (at least 4 s from silence to full, 3 s back down) and one looping
 * non-positional {@link LoopSoundInstance} is held through a {@link BedLifecycle} while the level is above zero.
 * With the switch off the target is zero: the bed fades out, after which nothing is read or played.
 */
final class MountainWindSound {
    /** One-pole follow per tick and caps: full level from silence takes at least 80 ticks, silence at least 60. */
    static final double FOLLOW = 0.03;
    static final double MAX_RISE = 1.0 / 80.0;
    static final double MAX_FALL = 1.0 / 60.0;

    private final MountainWind wind = new MountainWind();
    private final SmoothLevel smooth = new SmoothLevel(FOLLOW, MAX_RISE, MAX_FALL);
    private final BedLifecycle lifecycle = new BedLifecycle(1);
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private final LoopSoundInstance.Source source = new LoopSoundInstance.Source() {
        @Override
        public float volume() {
            return JonaCraftAtmosphereClient.config().effectiveVolume((float) smooth.level(), VolumeGroup.MOUNTAIN_WIND);
        }

        @Override
        public double x() { return 0.0; }

        @Override
        public double y() { return 0.0; }

        @Override
        public double z() { return 0.0; }
    };
    private LoopSoundInstance instance;
    private double target;

    /** Current target 0..1 (before smoothing); insects use it as "how windy is it here". */
    double target() {
        return target;
    }

    void tick(ClientLevel level, Camera camera, SoundManager sounds, EmitterConfig config, boolean engineReady, long now) {
        boolean on = config.masterEnabled() && config.mountainWindEnabled() && config.gain(VolumeGroup.MOUNTAIN_WIND) > 0.0f;
        if (!on && smooth.level() <= 0.0 && instance == null && !lifecycle.held(0)) {
            target = 0.0;
            return;
        }
        Vec3 position = camera.getPosition();
        if (on) {
            int cx = BlockPos.containing(position).getX();
            int cz = BlockPos.containing(position).getZ();
            for (int s = 0; s < MountainWind.RING_SAMPLES_PER_TICK; s++) {
                int i = wind.nextRingPoint();
                int x = cx + MountainWind.ringDx(i);
                int z = cz + MountainWind.ringDz(i);
                if (!level.hasChunk(x >> 4, z >> 4)) {
                    wind.invalidate(i);
                    continue;
                }
                int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                wind.record(i, surface, level.getBlockState(cursor.set(x, surface - 1, z)).is(BlockTags.LEAVES));
            }
            int sky = level.getBrightness(LightLayer.SKY, BlockPos.containing(position));
            boolean submerged = camera.getFluidInCamera() != FogType.NONE;
            target = wind.target(position.y, sky, level.getRainLevel(1.0f), level.getThunderLevel(1.0f), submerged);
        } else {
            target = 0.0;
        }
        // The level only rises while an instance is held, so the bed always starts at the bottom of its fade.
        smooth.step(lifecycle.held(0) ? target : 0.0);
        boolean ready = engineReady && config.gain(VolumeGroup.MOUNTAIN_WIND) > 0.0f;
        boolean alive = instance != null && !instance.isStopped() && sounds.isActive(instance);
        boolean audible = smooth.level() > 0.0 || target > SmoothLevel.SILENCE;
        switch (lifecycle.step(0, now, audible, ready, alive)) {
            case RELEASE -> release(sounds);
            case START -> {
                release(sounds);
                instance = new LoopSoundInstance(JonaCraftAtmosphere.sound(AtmosphereIds.MOUNTAIN_WIND_LOOP), source, false);
                sounds.play(instance);
            }
            case NONE -> { }
        }
    }

    private void release(SoundManager sounds) {
        if (instance == null) return;
        instance.end();
        sounds.stop(instance);
        instance = null;
    }

    /** Level unloaded: silence at once and forget the ring. */
    void stop(SoundManager sounds) {
        release(sounds);
        lifecycle.reset();
        smooth.reset();
        wind.reset();
        target = 0.0;
    }
}
