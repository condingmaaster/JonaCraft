package io.github.codingjona.jonacraft.atmosphere.client;

import io.github.codingjona.jonacraft.atmosphere.JonaCraftAtmosphere;
import io.github.codingjona.jonacraft.atmosphere.logic.BedMixer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

import java.util.function.Supplier;

/**
 * Looping, non-positional wind bed (relative to the listener, no distance attenuation), in the vanilla
 * Ambient/Environment category. Its volume is read every tick from the pure {@link BedMixer}, so fades and
 * slider changes apply immediately. Modelled on vanilla's biome loop sound.
 */
final class BedSoundInstance extends AbstractTickableSoundInstance {
    private final BedMixer.Bed bed;
    private final Supplier<Float> volumeSource;

    BedSoundInstance(BedMixer.Bed bed, Supplier<Float> volumeSource) {
        super(JonaCraftAtmosphere.sound(bed.soundEvent()), SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
        this.bed = bed;
        this.volumeSource = volumeSource;
        this.looping = true;
        this.delay = 0;
        this.relative = true;
        this.attenuation = SoundInstance.Attenuation.NONE;
        this.volume = volumeSource.get();
    }

    BedMixer.Bed bed() {
        return bed;
    }

    @Override
    public void tick() {
        this.volume = volumeSource.get();
    }

    /** The bed starts at the beginning of its fade-in (and possibly with the slider at 0). */
    @Override
    public boolean canStartSilent() {
        return true;
    }

    void end() {
        stop();
    }
}
