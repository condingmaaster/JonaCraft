package io.github.codingjona.jonacraft.atmosphere.client;

import io.github.codingjona.jonacraft.atmosphere.JonaCraftAtmosphere;
import io.github.codingjona.jonacraft.atmosphere.logic.BedLifecycle;
import io.github.codingjona.jonacraft.atmosphere.logic.EmitterConfig;
import io.github.codingjona.jonacraft.atmosphere.logic.RollingScan;
import io.github.codingjona.jonacraft.atmosphere.logic.ScanBudget;
import io.github.codingjona.jonacraft.atmosphere.logic.StreamField;
import io.github.codingjona.jonacraft.atmosphere.logic.StreamVoices;
import io.github.codingjona.jonacraft.atmosphere.logic.VolumeGroup;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * Stream babble and waterfall rush, client side: a rolling, budgeted column scan around the camera feeds the pure
 * {@link StreamField}; the pure {@link StreamVoices} picks up to four cells to be heard; one looping positional
 * {@link LoopSoundInstance} per voice slot, started and stopped through a {@link BedLifecycle}. Nothing is read
 * or played while the switch, the master switch or a needed slider is off.
 */
final class StreamSounds {
    private final RollingScan scan = new RollingScan(StreamField.RADIUS);
    private final ScanBudget budget = new ScanBudget(StreamField.COLUMNS_PER_TICK, StreamField.LOOKUPS_PER_TICK,
            StreamField.WORST_COLUMN_LOOKUPS);
    private final StreamField field = new StreamField();
    private final StreamVoices voices = new StreamVoices();
    private final BedLifecycle lifecycle = new BedLifecycle(StreamVoices.MAX_VOICES);
    private final LoopSoundInstance[] instances = new LoopSoundInstance[StreamVoices.MAX_VOICES];
    private final LoopSoundInstance.Source[] sources = new LoopSoundInstance.Source[StreamVoices.MAX_VOICES];
    private final boolean[] held = new boolean[StreamVoices.MAX_VOICES];
    private final boolean[] startable = new boolean[StreamVoices.MAX_VOICES];
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private final StreamField.ColumnProbe probe = this::classify;
    private ClientLevel level;
    private boolean idle = true;

    StreamSounds() {
        for (int i = 0; i < sources.length; i++) {
            int slot = i;
            sources[i] = new LoopSoundInstance.Source() {
                @Override
                public float volume() {
                    return JonaCraftAtmosphereClient.config().effectiveVolume(voices.level(slot), VolumeGroup.STREAMS);
                }

                @Override
                public double x() { return voices.x(slot); }

                @Override
                public double y() { return voices.y(slot); }

                @Override
                public double z() { return voices.z(slot); }
            };
        }
    }

    void tick(ClientLevel level, Vec3 camera, SoundManager sounds, EmitterConfig config, boolean engineReady, long now) {
        boolean on = config.masterEnabled() && config.streamsEnabled() && engineReady
                && config.gain(VolumeGroup.STREAMS) > 0.0f;
        if (!on) {
            stop(sounds);
            return;
        }
        idle = false;
        this.level = level;
        field.beginTick(camera.x, camera.y, camera.z, scan.pass());
        scanColumns(level, Mth.floor(camera.x), Mth.floor(camera.z));
        field.expire();
        if (now % StreamVoices.SELECT_INTERVAL_TICKS == 0) {
            for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) startable[slot] = lifecycle.canStartAt(slot, now);
            voices.select(field, camera.x, camera.y, camera.z, held, startable);
        }
        voices.tick(field, held);
        for (int slot = 0; slot < StreamVoices.MAX_VOICES; slot++) {
            LoopSoundInstance instance = instances[slot];
            boolean alive = instance != null && !instance.isStopped() && sounds.isActive(instance);
            switch (lifecycle.step(slot, now, voices.audible(slot), true, alive)) {
                case RELEASE -> release(sounds, slot);
                case START -> {
                    release(sounds, slot);
                    instances[slot] = new LoopSoundInstance(JonaCraftAtmosphere.sound(voices.kind(slot).soundEvent()),
                            sources[slot], true);
                    sounds.play(instances[slot]);
                }
                case NONE -> { }
            }
            held[slot] = lifecycle.held(slot);
        }
    }

    /** Budgeted rolling scan: at most COLUMNS_PER_TICK columns and LOOKUPS_PER_TICK reads, loaded chunks only. */
    private void scanColumns(ClientLevel level, int centerX, int centerZ) {
        budget.begin();
        int minY = level.getMinBuildHeight();
        while (budget.startColumn()) {
            int index = scan.next();
            int x = centerX + scan.dx(index);
            int z = centerZ + scan.dz(index);
            if (!level.hasChunk(x >> 4, z >> 4) || !budget.lookup()) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            if (top < minY) continue;
            int moving = field.scanColumn(probe, budget, x, top, z);
            if (moving > 0) field.observe(x, field.lastTop(), z, moving);
        }
    }

    /** Cover is what the MOTION_BLOCKING heightmap itself lets through (blocksMotion), plus leaves. */
    @SuppressWarnings("deprecation")
    private int classify(int x, int y, int z) {
        BlockState state = level.getBlockState(cursor.set(x, y, z));
        FluidState fluid = state.getFluidState();
        if (fluid.is(FluidTags.WATER)) return fluid.isSource() ? StreamField.STILL_WATER : StreamField.MOVING_WATER;
        if (state.isAir() || state.is(BlockTags.LEAVES) || !state.blocksMotion()) return StreamField.COVER;
        return StreamField.SOLID;
    }

    private void release(SoundManager sounds, int slot) {
        LoopSoundInstance instance = instances[slot];
        if (instance == null) return;
        instance.end();
        sounds.stop(instance);
        instances[slot] = null;
    }

    /** Stops every voice at once and forgets the field; costs nothing once idle. */
    void stop(SoundManager sounds) {
        if (idle) return;
        idle = true;
        for (int slot = 0; slot < instances.length; slot++) {
            release(sounds, slot);
            held[slot] = false;
        }
        lifecycle.reset();
        voices.reset();
        field.reset();
        scan.reset();
        level = null;
    }
}
