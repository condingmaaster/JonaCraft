package io.github.codingjona.jonacraft.survival.rules;

import io.github.codingjona.jonacraft.survival.logic.Hint;
import io.github.codingjona.jonacraft.survival.logic.MealMemory;
import io.github.codingjona.jonacraft.survival.logic.PlayerSurvival;
import io.github.codingjona.jonacraft.survival.logic.SurvivalConfig;
import io.github.codingjona.jonacraft.survival.logic.SurvivalStep;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.tags.TagKey;

/**
 * Entry points for the module's mixins. Each first checks the config, so a mechanic that is switched off leaves
 * vanilla untouched. (With the master switch off the mixins are not applied at all, see SurvivalMixinPlugin.)
 */
public final class SurvivalHooks {
    private SurvivalHooks() {}

    /** {@code Player.causeFoodExhaustion}: thirst and tiredness read the same activity measure. */
    public static void onExhaustion(Player player, float amount) {
        if (!(player instanceof ServerPlayer p) || amount <= 0 || !Float.isFinite(amount)) {
            return;
        }
        SurvivalConfig cfg = SurvivalServer.config;
        if (!cfg.enabled() || SurvivalServer.exempt(p)) {
            return;
        }
        PlayerSurvival s = SurvivalData.of(p);
        s.pendingExhaustion = Math.min(1000f, s.pendingExhaustion + amount);
        float bonus = SurvivalStep.coldExhaustionBonus(s, cfg, p.level().getDifficulty() == Difficulty.PEACEFUL);
        if (bonus > 0) {
            p.getFoodData().addExhaustion(amount * bonus); // FoodData directly: no recursion into this hook
        }
    }

    /** {@code FoodData.tick}: natural regeneration also needs enough water and no Very hot zone. */
    public static boolean allowNaturalRegen(Player player) {
        if (!(player instanceof ServerPlayer p) || !SurvivalServer.config.enabled()) {
            return true;
        }
        return !SurvivalData.of(p).regenBlocked;
    }

    /** {@code Player.eat}: food variety scales the values passed to vanilla FoodData; never below the floor. */
    public static FoodProperties onEat(Player player, ItemStack stack, FoodProperties props) {
        if (!(player instanceof ServerPlayer p) || props == null) {
            return props;
        }
        SurvivalConfig cfg = SurvivalServer.config;
        if (!cfg.foodVarietyOn() || SurvivalServer.exempt(p)) {
            return props;
        }
        PlayerSurvival s = SurvivalData.of(p);
        MealMemory.Meal meal = meal(stack);
        MealMemory.Scaled scaled = s.meals.eat(meal, props.nutrition(), props.saturation(), cfg);
        s.wellFed = scaled.wellFed();
        if (scaled.repeats() > 0) {
            SurvivalServer.hintOnce(p, s, Hint.REPEAT_FOOD);
        }
        SurvivalServer.sync(p, s, false);
        return new FoodProperties(scaled.nutrition(), scaled.saturation(), props.canAlwaysEat(), props.eatSeconds(),
                props.usingConvertsTo(), props.effects());
    }

    /** Classifies a food with the module's item tags (data files: other mods' foods join through them). */
    public static MealMemory.Meal meal(ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        MealMemory.Group group = MealMemory.Group.NONE;
        for (Map.Entry<MealMemory.Group, TagKey<Item>> e : SurvivalTags.FOOD_GROUPS.entrySet()) {
            if (stack.is(e.getValue())) {
                group = e.getKey();
                break;
            }
        }
        return new MealMemory.Meal(id, group, stack.is(SurvivalTags.PREPARED), stack.is(SurvivalTags.NO_WELL_FED));
    }

    /** {@code LivingEntity.completeUsingItem}, before the stack is consumed. */
    public static void onFinishUsing(Player player, ItemStack stack) {
        if (player instanceof ServerPlayer p && !stack.isEmpty()) {
            Drinking.onFinishUsing(p, stack);
        }
    }
}
