package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.MillRecipes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.function.Supplier;

/**
 * What distinguishes one processing machine (hand mill, saw bench) from another. Everything else — the
 * conserved state, the container view, hopper faces, shaft power, menu, screen and persistence — is shared
 * by {@link ProcessingBlockEntity}, {@link ProcessingMenu} and the client screen. Language keys follow the
 * pattern {@code <category>.jonacraft_industry.<name>.<suffix>}; the screen texture is
 * {@code textures/gui/container/<name>.png}.
 */
public final class Machine {
    private final String name;
    private final MachineRecipe.Kind recipes;
    private final MillRecipes fallback;
    private final Supplier<BlockEntityType<ProcessingBlockEntity>> entityType;
    private final Supplier<MenuType<ProcessingMenu>> menuType;
    private final SoundEvent workSound;
    private final float workVolume;
    private final float workPitch;

    public Machine(String name, MachineRecipe.Kind recipes, MillRecipes fallback,
                   Supplier<BlockEntityType<ProcessingBlockEntity>> entityType,
                   Supplier<MenuType<ProcessingMenu>> menuType,
                   SoundEvent workSound, float workVolume, float workPitch) {
        this.name = name;
        this.recipes = recipes;
        this.fallback = fallback;
        this.entityType = entityType;
        this.menuType = menuType;
        this.workSound = workSound;
        this.workVolume = workVolume;
        this.workPitch = workPitch;
    }

    public String name() { return name; }
    public BlockEntityType<ProcessingBlockEntity> entityType() { return entityType.get(); }
    public MenuType<ProcessingMenu> menuType() { return menuType.get(); }
    /** Played quietly, at a limited rate, while work progresses. */
    public SoundEvent workSound() { return workSound; }
    public float workVolume() { return workVolume; }
    public float workPitch() { return workPitch; }
    /**
     * Played once per crank. The mill keeps the vanilla grindstone turn, which is a stone wheel being
     * turned by hand and fits; the saw bench uses one of its own saw strokes instead of a stone sound.
     */
    public SoundEvent crankSound() { return workSound == JonaCraftIndustry.GRIND_SOUND ? SoundEvents.GRINDSTONE_USE : workSound; }
    public float crankPitch() { return workSound == JonaCraftIndustry.GRIND_SOUND ? 0.8f : 1.1f; }

    /** Largest stack of an item by id; 64 for ids that are not registered (they never reach a slot). */
    public static int maxStack(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? 64 : BuiltInRegistries.ITEM.getOptional(location)
                .map(item -> item.getDefaultMaxStackSize()).orElse(64);
    }

    public String key(String category, String suffix) {
        return category + "." + IndustryIds.MOD_ID + "." + name + (suffix.isEmpty() ? "" : "." + suffix);
    }

    /** The world's recipes of this machine; the built-in table where no world is known. */
    public MillRecipes table(Level level) {
        return level == null ? fallback : recipes.table(level);
    }

    /** Only plain stacks (no custom components) of items with a recipe: machines store ids and counts only. */
    public boolean accepts(Level level, ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty()
                && table(level).find(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()).isPresent();
    }
}
