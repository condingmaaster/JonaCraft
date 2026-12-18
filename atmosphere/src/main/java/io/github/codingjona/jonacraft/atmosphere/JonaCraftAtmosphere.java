package io.github.codingjona.jonacraft.atmosphere;

import io.github.codingjona.jonacraft.atmosphere.logic.AtmosphereIds;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.AmbientMoodSettings;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Common entrypoint of the Atmosphere module: registers the sound events and gives the JonaCraft biomes
 * their wind bed and mood sound through biome modifications. No client-only code. Terra is optional:
 * biomes are selected by key, so nothing happens when they are absent.
 */
public final class JonaCraftAtmosphere implements ModInitializer {
    public static final String MOD_ID = AtmosphereIds.MOD_ID;

    public static final ResourceKey<Biome> MAPLE_WOOD = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(AtmosphereIds.TERRA_NAMESPACE, AtmosphereIds.BIOME_MAPLE_WOOD));
    public static final ResourceKey<Biome> OLD_GROWTH_REDWOOD = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(AtmosphereIds.TERRA_NAMESPACE, AtmosphereIds.BIOME_OLD_GROWTH_REDWOOD));
    /** Fallen-leaf blocks; other modules add their blocks to this tag (optional entries). */
    public static final TagKey<Block> LEAF_LITTER = TagKey.create(Registries.BLOCK, id(AtmosphereIds.TAG_LEAF_LITTER));

    private static final Map<String, Holder.Reference<SoundEvent>> SOUNDS = registerSounds();

    /** Dry leaf-litter block sounds, ready for a block owner (for example Terra's fallen leaves) to adopt. */
    public static final SoundType LEAF_LITTER_SOUNDS = new SoundType(1.0f, 1.0f,
            sound(AtmosphereIds.LITTER_BREAK), sound(AtmosphereIds.LITTER_STEP), sound(AtmosphereIds.LITTER_PLACE),
            sound(AtmosphereIds.LITTER_HIT), sound(AtmosphereIds.LITTER_FALL));

    private static final int MOOD_TICK_DELAY = 6000;
    private static final int MOOD_BLOCK_SEARCH_EXTENT = 8;
    private static final double MOOD_SOUND_OFFSET = 2.0;

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** Registered sound event for a path from {@link AtmosphereIds#SOUND_EVENTS}. */
    public static SoundEvent sound(String path) {
        return holder(path).value();
    }

    public static Holder<SoundEvent> holder(String path) {
        Holder.Reference<SoundEvent> holder = SOUNDS.get(path);
        if (holder == null) throw new IllegalArgumentException("Unknown atmosphere sound: " + path);
        return holder;
    }

    private static Map<String, Holder.Reference<SoundEvent>> registerSounds() {
        Map<String, Holder.Reference<SoundEvent>> sounds = new LinkedHashMap<>();
        for (String path : AtmosphereIds.SOUND_EVENTS) {
            ResourceLocation id = id(path);
            sounds.put(path, Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, id,
                    SoundEvent.createVariableRangeEvent(id)));
        }
        return sounds;
    }

    @Override
    public void onInitialize() {
        BiomeModifications.create(id("biome_soundscapes"))
                .add(ModificationPhase.REPLACEMENTS, BiomeSelectors.includeByKey(MAPLE_WOOD), context -> {
                    context.getEffects().setAmbientSound(holder(AtmosphereIds.MAPLE_LOOP));
                    context.getEffects().setMoodSound(mood(AtmosphereIds.MAPLE_MOOD));
                })
                .add(ModificationPhase.REPLACEMENTS, BiomeSelectors.includeByKey(OLD_GROWTH_REDWOOD), context -> {
                    context.getEffects().setAmbientSound(holder(AtmosphereIds.REDWOOD_LOOP));
                    context.getEffects().setMoodSound(mood(AtmosphereIds.REDWOOD_MOOD));
                });
    }

    private static AmbientMoodSettings mood(String path) {
        return new AmbientMoodSettings(holder(path), MOOD_TICK_DELAY, MOOD_BLOCK_SEARCH_EXTENT, MOOD_SOUND_OFFSET);
    }
}
