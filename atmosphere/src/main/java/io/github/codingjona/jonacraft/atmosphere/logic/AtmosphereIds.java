package io.github.codingjona.jonacraft.atmosphere.logic;

import java.util.List;

/**
 * Pure-Java identifiers of the Atmosphere module. No Minecraft classes, so tests and other modules
 * (for example Wildlife animals that should emit these sounds themselves) can refer to them safely.
 */
public final class AtmosphereIds {
    public static final String MOD_ID = "jonacraft_atmosphere";

    /** Optional biomes owned by the Terra module; referenced by key only, never required. */
    public static final String TERRA_NAMESPACE = "jonacraft_terra";
    public static final String BIOME_MAPLE_WOOD = "maple_wood";
    public static final String BIOME_OLD_GROWTH_REDWOOD = "old_growth_redwood";

    /** Block tag (in this mod's namespace) for fallen-leaf / leaf-litter blocks. */
    public static final String TAG_LEAF_LITTER = "leaf_litter";

    // Non-positional biome beds and mood sounds (applied through biome effects).
    public static final String MAPLE_LOOP = "ambient.maple_wood.loop";
    public static final String MAPLE_MOOD = "ambient.maple_wood.mood";
    public static final String REDWOOD_LOOP = "ambient.old_growth_redwood.loop";
    public static final String REDWOOD_MOOD = "ambient.old_growth_redwood.mood";

    // Positional one-shots (mono). Animal voices are meant to be reused by Wildlife entities later.
    public static final String SONGBIRD = "emitter.songbird";
    public static final String OWL = "emitter.owl";
    public static final String RAVEN = "emitter.raven";
    public static final String WOODPECKER = "emitter.woodpecker";
    public static final String LEAF_RUSTLE = "emitter.leaf_rustle";
    public static final String LEAF_FALL = "emitter.leaf_fall";
    public static final String LITTER_SCUTTLE = "emitter.litter_scuttle";
    public static final String DRIP = "emitter.drip";
    public static final String TRUNK_CREAK = "emitter.trunk_creak";
    public static final String WATER_TRICKLE = "emitter.water_trickle";

    // Block sound set for dry leaf litter (see JonaCraftAtmosphere.LEAF_LITTER_SOUNDS).
    public static final String LITTER_STEP = "block.leaf_litter.step";
    public static final String LITTER_BREAK = "block.leaf_litter.break";
    public static final String LITTER_PLACE = "block.leaf_litter.place";
    public static final String LITTER_HIT = "block.leaf_litter.hit";
    public static final String LITTER_FALL = "block.leaf_litter.fall";

    /** Every sound event registered by this mod, in registration order. Must match sounds.json exactly. */
    public static final List<String> SOUND_EVENTS = List.of(
            MAPLE_LOOP, MAPLE_MOOD, REDWOOD_LOOP, REDWOOD_MOOD,
            SONGBIRD, OWL, RAVEN, WOODPECKER, LEAF_RUSTLE, LEAF_FALL, LITTER_SCUTTLE, DRIP, TRUNK_CREAK, WATER_TRICKLE,
            LITTER_STEP, LITTER_BREAK, LITTER_PLACE, LITTER_HIT, LITTER_FALL);

    private AtmosphereIds() {}

    public static String id(String path) {
        return MOD_ID + ":" + path;
    }
}
