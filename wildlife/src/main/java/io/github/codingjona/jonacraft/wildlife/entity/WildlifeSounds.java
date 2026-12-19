package io.github.codingjona.jonacraft.wildlife.entity;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/**
 * Sound events of the wildlife mod's own creatures (the bird voices belong to the atmosphere mod, see
 * {@link BirdKind}). Files and provenance: {@code wildlife/SOUND_SOURCES.md}; all are played in the NEUTRAL
 * category like every vanilla animal.
 */
public final class WildlifeSounds {
    public static final SoundEvent DEER_AMBIENT = event("entity.deer.ambient");
    public static final SoundEvent DEER_ALARM = event("entity.deer.alarm");
    public static final SoundEvent DEER_HURT = event("entity.deer.hurt");
    public static final SoundEvent DEER_DEATH = event("entity.deer.death");
    public static final SoundEvent DEER_CALF = event("entity.deer.calf");
    public static final SoundEvent DEER_STEP = event("entity.deer.step");

    private WildlifeSounds() {}

    private static SoundEvent event(String path) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID, path));
    }

    static void register() {
        for (SoundEvent sound : new SoundEvent[] {DEER_AMBIENT, DEER_ALARM, DEER_HURT, DEER_DEATH, DEER_CALF, DEER_STEP}) {
            Registry.register(BuiltInRegistries.SOUND_EVENT, sound.getLocation(), sound);
        }
    }
}
