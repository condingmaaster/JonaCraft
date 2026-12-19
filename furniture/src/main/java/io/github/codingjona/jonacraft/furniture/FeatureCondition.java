package io.github.codingjona.jonacraft.furniture;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditionType;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;
import net.minecraft.core.HolderLookup;
import org.jetbrains.annotations.Nullable;

/**
 * Load condition {@code jonacraft_furniture:feature_enabled}: a data file with
 * <pre>"fabric:load_conditions": [{"condition": "jonacraft_furniture:feature_enabled", "feature": "oil_lamp"}]</pre>
 * is loaded only while that feature is switched on in {@code config/jonacraft_furniture.properties}. Unknown feature
 * names count as off.
 */
public record FeatureCondition(String feature) implements ResourceCondition {
    public static final MapCodec<FeatureCondition> CODEC = Codec.STRING.fieldOf("feature")
            .xmap(FeatureCondition::new, FeatureCondition::feature);
    public static final ResourceConditionType<FeatureCondition> TYPE =
            ResourceConditionType.create(JonaCraftFurniture.id("feature_enabled"), CODEC);

    static void register() {
        ResourceConditions.register(TYPE);
    }

    @Override
    public ResourceConditionType<?> getType() {
        return TYPE;
    }

    @Override
    public boolean test(@Nullable HolderLookup.Provider registryLookup) {
        return JonaCraftFurniture.config().enabled(feature);
    }
}
