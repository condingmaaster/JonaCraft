package io.github.codingjona.jonacraft.survival.rules;

import com.mojang.serialization.Codec;
import io.github.codingjona.jonacraft.survival.JonaCraftSurvival;
import io.github.codingjona.jonacraft.survival.logic.MealMemory;
import io.github.codingjona.jonacraft.survival.logic.PlayerSurvival;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Per-player storage: a persistent Fabric data attachment on the player entity, so it is saved with the player
 * (relog, server restart) and copied on death ({@code copyOnDeath}; the respawn handler then applies
 * {@link PlayerSurvival#resetOnDeath()}). The tag carries a schema version; unknown or bad values are sanitised.
 */
public final class SurvivalData {
    private SurvivalData() {}

    public static final Codec<PlayerSurvival> CODEC = CompoundTag.CODEC.xmap(SurvivalData::read, SurvivalData::write);
    private static AttachmentType<PlayerSurvival> type;

    public static void register() {
        if (type == null) {
            type = AttachmentRegistry.<PlayerSurvival>create(
                    ResourceLocation.fromNamespaceAndPath(JonaCraftSurvival.MOD_ID, "player"),
                    b -> b.persistent(CODEC).copyOnDeath().initializer(PlayerSurvival::new));
        }
    }

    /** The player's state, created with fresh defaults on first access. */
    public static PlayerSurvival of(Player player) {
        return player.getAttachedOrCreate(type);
    }

    public static void set(Player player, PlayerSurvival state) {
        player.setAttached(type, state);
    }

    public static CompoundTag write(PlayerSurvival s) {
        CompoundTag t = new CompoundTag();
        t.putInt("v", PlayerSurvival.SCHEMA);
        t.putFloat("thirst", s.thirst);
        t.putFloat("body", s.body);
        t.putInt("wet", s.wetTicks);
        t.putFloat("tired", s.tiredness);
        t.putInt("hints", s.hints);
        t.putInt("thirst_timer", s.thirstDamageTimer);
        t.putInt("temp_timer", s.temperatureDamageTimer);
        ListTag meals = new ListTag();
        for (MealMemory.Meal m : s.meals.meals()) {
            CompoundTag e = new CompoundTag();
            e.putString("id", m.id());
            e.putString("group", m.group().id());
            e.putBoolean("prepared", m.prepared());
            e.putBoolean("excluded", m.excluded());
            meals.add(e);
        }
        t.put("meals", meals);
        return t;
    }

    /** Never throws: missing keys keep defaults, a newer schema is read field by field as far as known. */
    public static PlayerSurvival read(CompoundTag t) {
        PlayerSurvival s = new PlayerSurvival();
        try {
            int version = t.getInt("v");
            if (version > PlayerSurvival.SCHEMA) {
                JonaCraftSurvival.LOG.warn("[jonacraft_survival] player data schema {} is newer than {}, reading known fields",
                        version, PlayerSurvival.SCHEMA);
            }
            if (t.contains("thirst", Tag.TAG_ANY_NUMERIC)) {
                s.thirst = t.getFloat("thirst");
            }
            s.body = t.getFloat("body");
            s.wetTicks = t.getInt("wet");
            s.tiredness = t.getFloat("tired");
            s.hints = t.getInt("hints");
            s.thirstDamageTimer = t.getInt("thirst_timer");
            s.temperatureDamageTimer = t.getInt("temp_timer");
            ListTag meals = t.getList("meals", Tag.TAG_COMPOUND);
            for (int i = 0; i < meals.size() && i < MealMemory.MAX_CAPACITY; i++) {
                CompoundTag e = meals.getCompound(i);
                String id = e.getString("id");
                if (ResourceLocation.tryParse(id) == null || id.isEmpty()) {
                    continue;
                }
                s.meals.record(new MealMemory.Meal(id, MealMemory.Group.byId(e.getString("group")),
                        e.getBoolean("prepared"), e.getBoolean("excluded")), MealMemory.MAX_CAPACITY);
            }
        } catch (RuntimeException e) {
            JonaCraftSurvival.LOG.warn("[jonacraft_survival] bad player data, using defaults: {}", e.toString());
            s = new PlayerSurvival();
        }
        s.sanitize();
        return s;
    }
}
