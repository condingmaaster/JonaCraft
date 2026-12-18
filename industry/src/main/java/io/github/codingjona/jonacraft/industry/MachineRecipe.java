package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.codingjona.jonacraft.core.JonaCraftCore;
import io.github.codingjona.jonacraft.industry.logic.MillRecipes;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Datapack recipe of a one-input machine ({@code data/<namespace>/recipe/*.json}):
 * <pre>
 * { "type": "jonacraft_industry:milling",
 *   "ingredient": { "item": "minecraft:raw_iron" },        // or { "tag": "..." }
 *   "result": { "id": "jonacraft_industry:iron_concentrate", "count": 2 },
 *   "work": 40,                                             // optional, default 40
 *   "secondary": { "id": "minecraft:flint", "count": 1 },   // optional by-product
 *   "secondary_chance": 0.25 }                              // optional, default 1.0
 * </pre>
 * Being ordinary recipes, they are loaded with the world, replaced by {@code /reload}, synchronised to
 * clients by the game and can carry {@code fabric:load_conditions} to skip entries for absent mods.
 * Machines do not use these objects directly: {@link Kind#table} turns them into the pure
 * {@link MillRecipes} table (item ids and counts only; components on results are not supported).
 */
public final class MachineRecipe implements Recipe<SingleRecipeInput> {
    /** One recipe family (milling, sawing): its type, serializer and the cached table per side. */
    public static final class Kind {
        /** Ticks after which a cached table is rebuilt, so a reload shows up without any hook. */
        private static final int REFRESH = 100;

        private final String name;
        private final RecipeType<MachineRecipe> type;
        private final RecipeSerializer<MachineRecipe> serializer;
        private Cache serverCache;
        private Cache clientCache;

        private record Cache(RecipeManager manager, long builtAt, MillRecipes table) { }

        public Kind(String name) {
            this.name = name;
            this.type = new RecipeType<>() {
                @Override public String toString() { return name; }
            };
            MapCodec<MachineRecipe> codec = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(recipe -> recipe.ingredient),
                    ItemStack.STRICT_CODEC.fieldOf("result").forGetter(recipe -> recipe.result),
                    Codec.intRange(1, 100_000).optionalFieldOf("work", 40).forGetter(recipe -> recipe.work),
                    ItemStack.STRICT_CODEC.optionalFieldOf("secondary").forGetter(recipe ->
                            recipe.secondary.isEmpty() ? Optional.empty() : Optional.of(recipe.secondary)),
                    Codec.floatRange(0.0f, 1.0f).optionalFieldOf("secondary_chance", 1.0f).forGetter(recipe -> recipe.chance)
            ).apply(instance, (ingredient, result, work, secondary, chance) ->
                    new MachineRecipe(this, ingredient, result, work, secondary.orElse(ItemStack.EMPTY), chance)));
            StreamCodec<RegistryFriendlyByteBuf, MachineRecipe> streamCodec = StreamCodec.composite(
                    Ingredient.CONTENTS_STREAM_CODEC, recipe -> recipe.ingredient,
                    ItemStack.STREAM_CODEC, recipe -> recipe.result,
                    ByteBufCodecs.VAR_INT, recipe -> recipe.work,
                    ItemStack.OPTIONAL_STREAM_CODEC, recipe -> recipe.secondary,
                    ByteBufCodecs.FLOAT, recipe -> recipe.chance,
                    (ingredient, result, work, secondary, chance) ->
                            new MachineRecipe(this, ingredient, result, work, secondary, chance));
            this.serializer = new RecipeSerializer<>() {
                @Override public MapCodec<MachineRecipe> codec() { return codec; }
                @Override public StreamCodec<RegistryFriendlyByteBuf, MachineRecipe> streamCodec() { return streamCodec; }
            };
        }

        public String name() { return name; }
        public RecipeType<MachineRecipe> type() { return type; }
        public RecipeSerializer<MachineRecipe> serializer() { return serializer; }

        /**
         * The current recipe table of the level's side. Cached; called from the owning thread of the level
         * only (server thread or client thread), each of which has its own cache.
         */
        public MillRecipes table(Level level) {
            RecipeManager manager = level.getRecipeManager();
            long now = level.getGameTime();
            Cache cache = level.isClientSide ? clientCache : serverCache;
            if (cache != null && cache.manager == manager && now >= cache.builtAt && now - cache.builtAt < REFRESH) {
                return cache.table;
            }
            cache = new Cache(manager, now, build(manager));
            if (level.isClientSide) clientCache = cache;
            else serverCache = cache;
            return cache.table;
        }

        /** Recipes in id order, so that the first recipe for an item wins deterministically. */
        private MillRecipes build(RecipeManager manager) {
            List<RecipeHolder<MachineRecipe>> holders = new ArrayList<>(manager.getAllRecipesFor(type));
            holders.sort(Comparator.comparing(holder -> holder.id().toString()));
            List<MillRecipes.Recipe> recipes = new ArrayList<>();
            Set<String> inputs = new HashSet<>();
            for (RecipeHolder<MachineRecipe> holder : holders) {
                MachineRecipe recipe = holder.value();
                if (recipe.result.isEmpty()) continue;
                String output = BuiltInRegistries.ITEM.getKey(recipe.result.getItem()).toString();
                String extra = recipe.secondary.isEmpty() ? ""
                        : BuiltInRegistries.ITEM.getKey(recipe.secondary.getItem()).toString();
                for (ItemStack stack : recipe.ingredient.getItems()) {
                    String input = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                    if (!inputs.add(input)) continue;
                    try {
                        MillRecipes.Recipe entry = new MillRecipes.Recipe(input, output, recipe.result.getCount(), recipe.work,
                                extra, recipe.secondary.getCount(), Math.round(recipe.chance * MillRecipes.ALWAYS));
                        // A batch larger than the result's stack size could never be stored legally.
                        String problem = MillRecipes.oversized(entry, Machine::maxStack);
                        if (problem != null) throw new IllegalArgumentException(problem);
                        recipes.add(entry);
                    } catch (IllegalArgumentException exception) {
                        inputs.remove(input);
                        JonaCraftCore.LOGGER.warn("Ignoring {} recipe {}: {}", name, holder.id(), exception.getMessage());
                    }
                }
            }
            return new MillRecipes(recipes, Machine::maxStack);
        }
    }

    private final Kind kind;
    private final Ingredient ingredient;
    private final ItemStack result;
    private final int work;
    private final ItemStack secondary;
    private final float chance;

    private MachineRecipe(Kind kind, Ingredient ingredient, ItemStack result, int work, ItemStack secondary, float chance) {
        this.kind = kind;
        this.ingredient = ingredient;
        this.result = result;
        this.work = work;
        this.secondary = secondary;
        this.chance = chance;
    }

    @Override public boolean matches(SingleRecipeInput input, Level level) { return ingredient.test(input.item()); }
    @Override public ItemStack assemble(SingleRecipeInput input, HolderLookup.Provider registries) { return result.copy(); }
    @Override public boolean canCraftInDimensions(int width, int height) { return true; }
    @Override public ItemStack getResultItem(HolderLookup.Provider registries) { return result; }
    /** Keeps machine recipes out of the vanilla recipe book, which has no category for them. */
    @Override public boolean isSpecial() { return true; }
    @Override public RecipeSerializer<?> getSerializer() { return kind.serializer; }
    @Override public RecipeType<?> getType() { return kind.type; }
}
