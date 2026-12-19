package io.github.codingjona.jonacraft.survival.rules;

import io.github.codingjona.jonacraft.survival.JonaCraftSurvival;
import io.github.codingjona.jonacraft.survival.logic.MealMemory;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;

/** All data tags of the module. Each is a plain data file that datapacks and other mods can extend. */
public final class SurvivalTags {
    private SurvivalTags() {}

    public static final TagKey<Biome> MURKY_WATER = TagKey.create(Registries.BIOME, id("murky_water"));
    public static final TagKey<Biome> SALTY_WATER = TagKey.create(Registries.BIOME, id("salty_water"));
    public static final TagKey<Block> HEAT_STRONG = TagKey.create(Registries.BLOCK, id("heat_source/strong"));
    public static final TagKey<Block> HEAT_WEAK = TagKey.create(Registries.BLOCK, id("heat_source/weak"));
    public static final TagKey<Block> CAMPFIRES = TagKey.create(Registries.BLOCK, id("rest_campfires"));
    public static final TagKey<Item> WARM_CLOTHING = TagKey.create(Registries.ITEM, id("warm_clothing"));
    public static final TagKey<Item> HOT_CLOTHING = TagKey.create(Registries.ITEM, id("hot_clothing"));
    public static final TagKey<Item> PREPARED = TagKey.create(Registries.ITEM, id("prepared"));
    public static final TagKey<Item> NO_WELL_FED = TagKey.create(Registries.ITEM, id("no_well_fed"));
    /** Seats that count as resting (optional lookup of {@code jonacraft_furniture:seat}, no compile dependency). */
    public static final TagKey<EntityType<?>> SEATS = TagKey.create(Registries.ENTITY_TYPE, id("seats"));
    public static final Map<MealMemory.Group, TagKey<Item>> FOOD_GROUPS = new EnumMap<>(MealMemory.Group.class);

    static {
        for (MealMemory.Group g : MealMemory.Group.values()) {
            if (g != MealMemory.Group.NONE) {
                FOOD_GROUPS.put(g, TagKey.create(Registries.ITEM, id("food_group/" + g.id())));
            }
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(JonaCraftSurvival.MOD_ID, path);
    }
}
