package io.github.codingjona.jonacraft.atmosphere.logic;

/**
 * Fade state of the two wind beds. The client plays at most one looping sound per bed and asks this
 * class every tick how loud it should be: beds fade in when the camera is in their biome, fade out
 * otherwise (so a biome change is a cross-fade), and follow the wind and master sliders immediately.
 */
public final class BedMixer {
    /** Fade length in client ticks (2 seconds, like vanilla biome loops). */
    public static final int FADE_TICKS = 40;

    public enum Bed {
        MAPLE_WOOD(EmitterRules.BiomeKind.MAPLE_WOOD, AtmosphereIds.MAPLE_LOOP),
        OLD_GROWTH_REDWOOD(EmitterRules.BiomeKind.OLD_GROWTH_REDWOOD, AtmosphereIds.REDWOOD_LOOP);

        private final EmitterRules.BiomeKind biome;
        private final String soundEvent;

        Bed(EmitterRules.BiomeKind biome, String soundEvent) {
            this.biome = biome;
            this.soundEvent = soundEvent;
        }

        public EmitterRules.BiomeKind biome() { return biome; }
        public String soundEvent() { return soundEvent; }
    }

    private final int[] fade = new int[Bed.values().length];
    private final boolean[] wanted = new boolean[Bed.values().length];

    /** Advances the fades by one tick. {@code active} is false when the soundscape is switched off. */
    public void tick(EmitterRules.BiomeKind biome, boolean active) {
        for (Bed bed : Bed.values()) {
            int i = bed.ordinal();
            wanted[i] = active && bed.biome() == biome;
            fade[i] = Math.max(0, Math.min(FADE_TICKS, fade[i] + (wanted[i] ? 1 : -1)));
        }
    }

    /** Immediately silences everything (level unloaded). */
    public void reset() {
        for (int i = 0; i < fade.length; i++) {
            fade[i] = 0;
            wanted[i] = false;
        }
    }

    /** Fade position 0..1. */
    public float level(Bed bed) {
        return fade[bed.ordinal()] / (float) FADE_TICKS;
    }

    /** True while the bed's sound instance should exist: it is fading in, playing or still fading out. */
    public boolean audible(Bed bed) {
        return wanted[bed.ordinal()] || fade[bed.ordinal()] > 0;
    }

    /** Volume for the bed's sound instance right now: fade x wind slider x master slider, 0..1. */
    public float volume(Bed bed, EmitterConfig config) {
        return Math.max(0.0f, Math.min(1.0f, level(bed) * config.gain(VolumeGroup.WIND)));
    }
}
