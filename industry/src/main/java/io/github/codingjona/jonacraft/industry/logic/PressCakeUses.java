package io.github.codingjona.jonacraft.industry.logic;

import java.util.List;

/**
 * What press cake and animal feed are good for; pure data so the self-test can check it against the files and
 * the game registers exactly these values.
 *
 * <p>Press cake: food for the animals whose vanilla food tags it joins ({@link #CAKE_FOOD_TAGS}), a weak
 * furnace fuel ({@link #CAKE_FUEL_TICKS}, one and a half sticks) and compost ({@link #CAKE_COMPOST_CHANCE}).
 * It cannot be eaten by players. Animal feed ({@link #FEED_PER_CRAFT} from one press cake and one flour) is
 * accepted by every farm animal tag in {@link #FEED_FOOD_TAGS}, so one feed item serves the whole farm, and is
 * not fuel or compost.
 */
public final class PressCakeUses {
    /** Vanilla item tags (under {@code data/minecraft/tags/item}) that list press cake. */
    public static final List<String> CAKE_FOOD_TAGS = List.of("cow_food", "sheep_food", "goat_food", "pig_food", "chicken_food");
    /** Vanilla item tags that list the animal feed: all farm animals the press cake feeds. */
    public static final List<String> FEED_FOOD_TAGS = CAKE_FOOD_TAGS;
    /** Burn time of press cake in a furnace: a stick burns 100 ticks. */
    public static final int CAKE_FUEL_TICKS = 150;
    /** Burn time of a vanilla stick, for comparison. */
    public static final int STICK_FUEL_TICKS = 100;
    /** Chance a layer of compost rises when press cake is put in a composter. */
    public static final float CAKE_COMPOST_CHANCE = 0.65f;
    /** Animal feed one crafting of press cake plus flour gives. */
    public static final int FEED_PER_CRAFT = 2;
    /**
     * The mod's deer do not read an item tag yet (their food is fixed in code). The tag this module fills when
     * they do, in the wildlife namespace, with the entry marked {@code required: false}.
     */
    public static final String DEER_FOOD_TAG = "jonacraft_wildlife:deer_food";

    private PressCakeUses() {}
}
