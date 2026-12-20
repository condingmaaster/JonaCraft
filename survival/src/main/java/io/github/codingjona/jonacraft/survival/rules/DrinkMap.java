package io.github.codingjona.jonacraft.survival.rules;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.codingjona.jonacraft.survival.JonaCraftSurvival;
import io.github.codingjona.jonacraft.survival.logic.WaterQuality;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * Datapack map of other drinks: {@code data/<namespace>/jonacraft_survival/drinks/*.json} with
 * {@code {"drinks": {"<item id>": {"thirst": 6, "quality": "fresh", "harmless_only": false}}}}. Files are read in id order; a later entry for
 * the same item replaces an earlier one. {@code harmless_only} (optional, default false) withholds the thirst when the
 * item has a harmful effect. Water bottles are handled separately (quality marker).
 */
public final class DrinkMap implements SimpleSynchronousResourceReloadListener {
    /**
     * @param harmlessOnly the drink gives no thirst when the item carries a harmful effect (potion effects, stew
     *                     effects, food effects of category harmful: poison, harming, weakness, slowness, wither...)
     */
    public record Drink(int thirst, WaterQuality quality, boolean harmlessOnly) {}

    private static volatile Map<String, Drink> drinks = Map.of();

    public static Drink get(String itemId) {
        return drinks.get(itemId);
    }

    public static int size() {
        return drinks.size();
    }

    @Override
    public ResourceLocation getFabricId() {
        return ResourceLocation.fromNamespaceAndPath(JonaCraftSurvival.MOD_ID, "drinks");
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<String, Drink> next = new HashMap<>();
        Map<ResourceLocation, Resource> files = new TreeMap<>(manager.listResources("jonacraft_survival/drinks",
                id -> id.getPath().endsWith(".json")));
        for (Map.Entry<ResourceLocation, Resource> file : files.entrySet()) {
            try (Reader in = file.getValue().openAsReader()) {
                parse(JsonParser.parseReader(in), next, file.getKey().toString());
            } catch (Exception e) {
                JonaCraftSurvival.LOG.warn("[jonacraft_survival] skipping drink file {}: {}", file.getKey(), e.toString());
            }
        }
        drinks = Map.copyOf(next);
        JonaCraftSurvival.LOG.info("[jonacraft_survival] drinks map: {} entries from {} files", next.size(), files.size());
    }

    /** Parses one file into {@code into}; bad entries are skipped with a log line. */
    public static void parse(JsonElement root, Map<String, Drink> into, String source) {
        JsonObject map = root.getAsJsonObject().getAsJsonObject("drinks");
        if (map == null) {
            return;
        }
        for (Map.Entry<String, JsonElement> e : map.entrySet()) {
            try {
                JsonObject o = e.getValue().getAsJsonObject();
                int thirst = Math.max(0, Math.min(20, o.get("thirst").getAsInt()));
                WaterQuality q = o.has("quality") ? WaterQuality.byId(o.get("quality").getAsString()) : WaterQuality.FRESH;
                if (ResourceLocation.tryParse(e.getKey()) == null || q == null) {
                    throw new IllegalArgumentException("bad id or quality");
                }
                boolean harmless = o.has("harmless_only") && o.get("harmless_only").getAsBoolean();
                into.put(e.getKey(), new Drink(thirst, q, harmless));
            } catch (RuntimeException ex) {
                JonaCraftSurvival.LOG.warn("[jonacraft_survival] {}: bad drink entry {}: {}", source, e.getKey(), ex.toString());
            }
        }
    }
}
