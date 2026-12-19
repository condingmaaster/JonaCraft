package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure decisions for the small, additive villager layer. Villagers run on the vanilla {@code Brain}, which is never
 * replaced or edited; the adapter only writes two memories the brain already understands: {@code LOOK_TARGET}
 * (the core "look at target" behaviour turns the head for a short time) and {@code HEARD_BELL_TIME} (exactly what a
 * rung bell writes: the brain switches to its own HIDE activity, walks to a hiding place and returns to its
 * schedule 300 ticks later). Whether to write either, and when to leave the villager completely alone, is decided
 * here. No Minecraft types.
 */
public final class VillagerLogic {
    /** What a villager does about a noise it hears. */
    public enum Reaction { NONE, LOOK, HIDE }

    /** Same audibility threshold as monsters. */
    public static final float LOOK_MIN = MonsterLogic.HEARING_MIN_LOUDNESS;
    /** A fight (a hostile mob hitting or being hit) at least this loud sends the villager indoors. */
    public static final float HIDE_MIN_FIGHT = 0.3f;
    /** An external noise (voice bridge, test command) must be this loud to send a villager indoors. */
    public static final float HIDE_MIN_EXTERNAL = 0.6f;
    /** Ticks the look target stays set (the brain forgets it afterwards). */
    public static final int LOOK_TICKS = 50;
    /** Listening is staggered: one check per villager every this many ticks. */
    public static final int LISTEN_INTERVAL = 10;
    /** A villager that hid is not sent again for this long after it was sent (vanilla hiding lasts 300 ticks). */
    public static final int HIDE_COOLDOWN_TICKS = 400;

    /** Brain activities during which nothing of ours may happen (vanilla names, see {@code Activity}). */
    private static final String[] BUSY_ACTIVITIES = {"panic", "raid", "pre_raid", "hide", "celebrate"};

    private VillagerLogic() {}

    /**
     * Why the villager must be left completely alone right now, or null when the additive layer may act.
     * {@code activity} is the brain's active non-core activity name (null when unknown).
     */
    public static String busy(boolean sleeping, boolean trading, boolean passenger, boolean noAi, boolean raidHere,
                              String activity) {
        if (noAi) return "noAI";
        if (sleeping) return "sleeping";
        if (trading) return "trading";
        if (passenger) return "passenger";
        if (raidHere) return "raid";
        if (activity != null) {
            for (String busy : BUSY_ACTIVITIES) if (busy.equals(activity)) return "activity:" + activity;
        }
        return null;
    }

    /**
     * Reaction to the loudest new noise heard ({@code loudness} already includes walls). Block breaking and sprinting
     * only ever make the villager look; a fight involving a hostile mob close by, or a very loud external noise,
     * sends it indoors through the brain's own bell reaction (at most once per {@link #HIDE_COOLDOWN_TICKS}).
     */
    public static Reaction react(NoiseBuffer.Source source, float loudness, boolean hideEnabled, long now, long lastHide) {
        if (source == null || !(loudness >= LOOK_MIN)) return Reaction.NONE;
        boolean loud = (source == NoiseBuffer.Source.FIGHT && loudness >= HIDE_MIN_FIGHT)
                || (source == NoiseBuffer.Source.EXTERNAL && loudness >= HIDE_MIN_EXTERNAL);
        boolean cooled = lastHide == Long.MIN_VALUE || now < lastHide || now - lastHide >= HIDE_COOLDOWN_TICKS;
        if (hideEnabled && loud && cooled) return Reaction.HIDE;
        return Reaction.LOOK;
    }

    /** Smoothed gait only while calm: switched on, and nothing makes the villager busy. */
    public static boolean smoothGait(boolean enabled, String busyReason) {
        return enabled && busyReason == null;
    }

    /** Whether this villager listens on this tick (staggered by entity id). */
    public static boolean listenTick(long now, int entityId) {
        return Math.floorMod(now + entityId, (long) LISTEN_INTERVAL) == 0;
    }
}
