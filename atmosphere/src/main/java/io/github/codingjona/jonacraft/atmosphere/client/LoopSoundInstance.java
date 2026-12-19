package io.github.codingjona.jonacraft.atmosphere.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * Looping sound whose volume (and, when positional, position) is read every tick from a {@link Source}, in the
 * vanilla Ambient/Environment category. Positional instances use linear attenuation over the sound's
 * {@code attenuation_distance}; non-positional ones play relative to the listener without attenuation (like
 * {@link BedSoundInstance}). Created only when a voice starts, never per tick.
 */
final class LoopSoundInstance extends AbstractTickableSoundInstance {
    /** Live values of one voice. */
    interface Source {
        float volume();
        double x();
        double y();
        double z();
    }

    private final Source source;
    private final boolean positional;

    LoopSoundInstance(SoundEvent event, Source source, boolean positional) {
        super(event, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
        this.source = source;
        this.positional = positional;
        this.looping = true;
        this.delay = 0;
        this.relative = !positional;
        this.attenuation = positional ? SoundInstance.Attenuation.LINEAR : SoundInstance.Attenuation.NONE;
        update();
    }

    @Override
    public void tick() {
        update();
    }

    private void update() {
        this.volume = Math.max(0.0f, Math.min(1.0f, source.volume()));
        if (positional) {
            this.x = source.x();
            this.y = source.y();
            this.z = source.z();
        }
    }

    /** Voices start at the beginning of their fade-in. */
    @Override
    public boolean canStartSilent() {
        return true;
    }

    void end() {
        stop();
    }
}
