package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditionType;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;
import net.minecraft.core.HolderLookup;
import org.jetbrains.annotations.Nullable;

/**
 * Load condition {@code jonacraft_industry:feature_enabled}: a recipe (or any other data file) with
 * <pre>"fabric:load_conditions": [{"condition": "jonacraft_industry:feature_enabled", "feature": "press"}]</pre>
 * is loaded only while that feature is switched on in {@code config/jonacraft_industry.properties}
 * (see {@link IndustryConfig}). Unknown feature names count as off.
 */
public record FeatureCondition(String feature) implements ResourceCondition {
    public static final MapCodec<FeatureCondition> CODEC = Codec.STRING.fieldOf("feature")
            .xmap(FeatureCondition::new, FeatureCondition::feature);
    public static final ResourceConditionType<FeatureCondition> TYPE =
            ResourceConditionType.create(JonaCraftIndustry.id(IndustryIds.CONDITION_FEATURE), CODEC);

    static void register() { ResourceConditions.register(TYPE); }

    @Override public ResourceConditionType<?> getType() { return TYPE; }

    @Override public boolean test(@Nullable HolderLookup.Provider registryLookup) {
        return IndustryConfig.features().enabled(feature);
    }
}
