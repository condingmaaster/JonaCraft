package io.github.codingjona.jonacraft.survival.logic;

import java.util.EnumSet;
import java.util.Set;

/**
 * Every place where the module hooks into Minecraft with a mixin, and the mechanic that stops working when that hook
 * is not applied (another mod changed the target, or a different Minecraft build). Pure Java, no Minecraft classes: it
 * is read by the mixin plugin while classes are being transformed, by the start-up check and by the self-test.
 */
public final class HookTable {
    private HookTable() {}

    /** A part of the module that can be switched off at runtime because a hook it needs is missing. */
    public enum Mechanic {
        THIRST("thirst", "no thirst bar, no drinking, no thirst effects"),
        TEMPERATURE("body temperature", "no body temperature"),
        FOOD_VARIETY("food variety", "meals count the vanilla value"),
        WATER_QUALITY("water quality", "all water counts as fresh, nothing is marked or boiled"),
        REGEN_BLOCK("regeneration block", "thirst and heat no longer stop natural healing"),
        ACTIVITY("activity measure", "thirst and tiredness follow time only, no extra exhaustion in the cold"),
        SPRINT_PREDICTION("client sprint prediction",
                "the client does not predict the sprint block; the server still stops sprinting"),
        HAND_DRINK("drinking by hand", "water cannot be drunk by hand; bottles and cauldrons still work");

        public final String label;
        public final String effect;

        Mechanic(String label, String effect) {
            this.label = label;
            this.effect = effect;
        }
    }

    public enum Side { COMMON, CLIENT }

    /**
     * One hook. {@code mixin} is the simple name of the mixin class, {@code handler} the handler method in it
     * (the injected call, or for an accessor the generated method). {@code defined} is true for an accessor/invoker
     * (applied when the target class defines the method); otherwise a hook counts as applied when the target class
     * calls the handler from another method.
     */
    public enum Hook {
        BOTTLE_MARK("bottle_mark", Side.COMMON, "BottleItemMixin", "jonacraftSurvival$mark", false,
                "BottleItem.use", Mechanic.WATER_QUALITY),
        REGEN("regen", Side.COMMON, "FoodDataMixin", "jonacraftSurvival$regen", false,
                "FoodData.tick", Mechanic.REGEN_BLOCK),
        FINISH_USING("finish_using", Side.COMMON, "LivingEntityMixin", "jonacraftSurvival$finishUsing", false,
                "LivingEntity.completeUsingItem", Mechanic.THIRST),
        EXHAUSTION("exhaustion", Side.COMMON, "PlayerMixin", "jonacraftSurvival$exhaustion", false,
                "Player.causeFoodExhaustion", Mechanic.ACTIVITY),
        EAT("eat", Side.COMMON, "PlayerMixin", "jonacraftSurvival$variety", false,
                "Player.eat", Mechanic.FOOD_VARIETY),
        BIOME_TEMPERATURE("biome_temperature", Side.COMMON, "BiomeAccessor", "jonacraftSurvival$temperature", true,
                "Biome.getTemperature", Mechanic.TEMPERATURE),
        CLIENT_SPRINT("client_sprint", Side.CLIENT, "LocalPlayerMixin", "jonacraftSurvival$thirstSprint", false,
                "LocalPlayer.hasEnoughFoodToStartSprinting", Mechanic.SPRINT_PREDICTION),
        CLIENT_HAND_DRINK("client_hand_drink", Side.CLIENT, "MinecraftMixin", "jonacraftSurvival$drink", false,
                "Minecraft.startUseItem", Mechanic.HAND_DRINK);

        public final String id;
        public final Side side;
        public final String mixin;
        public final String handler;
        public final boolean defined;
        public final String target;
        public final Mechanic mechanic;

        Hook(String id, Side side, String mixin, String handler, boolean defined, String target, Mechanic mechanic) {
            this.id = id;
            this.side = side;
            this.mixin = mixin;
            this.handler = handler;
            this.defined = defined;
            this.target = target;
            this.mechanic = mechanic;
        }

        /** System property that carries the plugin's verdict ({@code applied} or {@code missing}). */
        public String property() {
            return "jonacraft_survival.hook." + id;
        }

        /** The one log line for a missing hook. */
        public String missingLine() {
            return target + " not applied: mechanic '" + mechanic.label + "' is off (" + mechanic.effect + ")";
        }
    }

    /** System property that carries the runtime name of a mixin's target class (set by the plugin). */
    public static String targetProperty(String mixinSimpleName) {
        return "jonacraft_survival.target." + mixinSimpleName;
    }

    /** The mechanics that must be off when exactly these hooks are missing. */
    public static Set<Mechanic> mechanicsOff(Set<Hook> missing) {
        Set<Mechanic> off = EnumSet.noneOf(Mechanic.class);
        for (Hook h : missing) {
            off.add(h.mechanic);
        }
        return off;
    }

    /** Simple class name of a (dotted or slashed) class name. */
    public static String simpleName(String className) {
        return className.substring(Math.max(className.lastIndexOf('.'), className.lastIndexOf('/')) + 1);
    }
}
