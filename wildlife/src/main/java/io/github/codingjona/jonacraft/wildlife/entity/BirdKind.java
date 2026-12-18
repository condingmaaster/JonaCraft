package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.BirdLogic;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/** The bird species sharing {@link BirdEntity}. Voices are atmosphere-mod sounds addressed by id only. */
public enum BirdKind {
    SONGBIRD("songbird", BirdLogic.Profile.songbird(), "emitter.songbird", 3, 0.35f, 0.4f, 4.0, 1.0f),
    WOODPECKER("woodpecker", BirdLogic.Profile.woodpecker(), "emitter.woodpecker", 1, 0.35f, 0.45f, 5.0, 1.5f),
    OWL("owl", BirdLogic.Profile.owl(), "emitter.owl", 1, 0.5f, 0.7f, 8.0, 2.0f),
    RAVEN("raven", BirdLogic.Profile.raven(), "emitter.raven", 1, 0.5f, 0.6f, 8.0, 2.0f);

    private final String path;
    private final BirdLogic.Profile profile;
    private final SoundEvent voice;
    private final int variants;
    private final float width;
    private final float height;
    private final double health;
    private final float voiceVolume;

    BirdKind(String path, BirdLogic.Profile profile, String sound, int variants, float width, float height,
             double health, float voiceVolume) {
        this.path = path;
        this.profile = profile;
        // Not registered on purpose: without the atmosphere mod the client simply has no such sound.
        this.voice = SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath("jonacraft_atmosphere", sound));
        this.variants = variants;
        this.width = width;
        this.height = height;
        this.health = health;
        this.voiceVolume = voiceVolume;
    }

    public String path() { return path; }
    public BirdLogic.Profile profile() { return profile; }
    public SoundEvent voice() { return voice; }
    public int variants() { return variants; }
    public float width() { return width; }
    public float height() { return height; }
    public double health() { return health; }
    public float voiceVolume() { return voiceVolume; }
}
