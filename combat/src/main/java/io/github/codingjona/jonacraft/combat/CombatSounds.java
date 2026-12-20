package io.github.codingjona.jonacraft.combat;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/**
 * The combat module's own sound events (files synthesized by {@code combat/tools/synth_combat_sounds.py}, see
 * {@code combat/SOUND_SOURCES.md}). Registered from the common initializer; the server plays them, the client
 * resolves them through {@code assets/jonacraft_combat/sounds.json}.
 */
public final class CombatSounds {
    public static final SoundEvent KICK_SWING = event("move.kick_swing");
    public static final SoundEvent KICK_HIT = event("move.kick_hit");
    public static final SoundEvent HEAVY_HIT = event("move.heavy_hit");
    public static final SoundEvent TACKLE_HIT = event("move.tackle_hit");
    public static final SoundEvent THROW_WHOOSH = event("move.throw_whoosh");
    public static final SoundEvent LAND = event("move.land");

    private CombatSounds() {}

    private static SoundEvent event(String path) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(JonaCraftCombat.MOD_ID, path);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    /** Loads the class, which registers the events. */
    public static void register() {
        // the static initializer does the work
    }
}
