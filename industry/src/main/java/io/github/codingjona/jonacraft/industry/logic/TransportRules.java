package io.github.codingjona.jonacraft.industry.logic;

/**
 * Rules shared by the chute and the conveyor belt. Pure Java, no Minecraft types.
 *
 * <p>Every move is one item, and is planned before anything changes: {@link #insertSlot} and
 * {@link #extractSlot} only pick a slot from a read-only {@link SlotView}; the caller then commits the
 * move on the server thread in the same tick, so an item is always in exactly one inventory.
 */
public final class TransportRules {
    /** Ticks between two moves of a chute: one item per 0.8 s, half as fast as a vanilla hopper (8 ticks). */
    public static final int CHUTE_INTERVAL = 16;
    /** Ticks a chute with nothing to do sleeps before it looks again (sooner when a neighbour changes). */
    public static final int CHUTE_IDLE = 40;
    /** Ticks a chute whose target refused waits before it tries again. */
    public static final int CHUTE_RETRY = 20;
    /** Ticks a belt whose front item was refused waits before it tries again. */
    public static final int BELT_RETRY = 10;

    /** Belt sound: one emitter every this many segments along a line (by {@code x + z}), not one per belt. */
    public static final int BELT_SOUND_SPACING = 4;
    /** Length of the belt loop's seamless core in seconds; the file carries {@link #BELT_SOUND_OVERLAP} more. */
    public static final double BELT_SOUND_CORE = 2.0;
    /** Seconds the file runs past the core: a copy of its start that fades out while the next play fades in. */
    public static final double BELT_SOUND_OVERLAP = 0.1;
    /** Ticks between two starts of the belt loop at pitch 1.0: the core's length. */
    public static final int BELT_SOUND_LOOP = 40;
    /** At most this many belt loops start on one client in one loop period, however many belts run. */
    public static final int BELT_SOUND_VOICES = 4;
    /** Belts farther than this from the player start no loop (the sound fades out by 10 blocks anyway). */
    public static final int BELT_SOUND_RANGE = 12;

    /**
     * Fraction of its horizontal speed an entity keeps from one tick to the next on the ground (block
     * friction 0.6 times air drag 0.91, as for most blocks).
     */
    public static final double GROUND_KEEP = 0.6 * 0.91;

    /** Speed in blocks per tick a running belt carries items, and therefore mobs and players, at. */
    public static double carrySpeed(int speed) {
        return Math.max(0, speed) / (double) BeltTrack.LENGTH;
    }

    /**
     * Push added each tick to an entity on a running belt so that, with the ground slowing it down, it settles
     * at {@link #carrySpeed}: v = (v + push) * keep gives v = push * keep / (1 - keep). Far below what walking
     * adds, so anyone can walk off a belt in any direction.
     */
    public static double carryPush(int speed) {
        return carrySpeed(speed) * (1 - GROUND_KEEP) / GROUND_KEEP;
    }

    /** Whether the belt at {@code (x, z)} is one of the few that carry the line's running sound. */
    public static boolean beltEmits(int x, int z) {
        return Math.floorMod(x + z, BELT_SOUND_SPACING) == 0;
    }

    /**
     * Pitch of the belt loop: 1.0 at the slow speed, 1.25 at the fast one. 1.25 plays the 2.0 s core in exactly
     * 32 ticks, so the restart period stays a whole number of ticks and the loop has no gap.
     */
    public static float beltPitch(int speed) {
        return speed > BeltTrack.SLOW ? 1.25f : 1.0f;
    }

    /** Ticks between two starts of the belt loop at this speed: the core's length at the pitch it plays at. */
    public static int beltSoundPeriod(int speed) {
        return Math.round(BELT_SOUND_LOOP / beltPitch(speed));
    }

    /** Read-only view of a target or source inventory, as far as one item of one kind is concerned. */
    public interface SlotView {
        int size();
        /** Whether this slot may be used through the face in question (insert or extract). */
        boolean allowed(int slot);
        boolean empty(int slot);
        /** Whether the slot holds the very item being moved (same item, same components). */
        boolean same(int slot);
        int count(int slot);
        /** Largest count this slot may hold of the item being moved. */
        int limit(int slot);
    }

    /**
     * The slot that should take one more item: a slot already holding the same item with room first (so
     * stacks fill up), otherwise the first allowed empty slot; -1 when the target is full for this item.
     */
    public static int insertSlot(SlotView view) {
        int empty = -1;
        for (int slot = 0; slot < view.size(); slot++) {
            if (!view.allowed(slot)) continue;
            if (view.empty(slot)) {
                if (empty < 0 && view.limit(slot) > 0) empty = slot;
            } else if (view.same(slot) && view.count(slot) < view.limit(slot)) {
                return slot;
            }
        }
        return empty;
    }

    /** The first allowed slot that holds anything; -1 when there is nothing to take. */
    public static int extractSlot(SlotView view) {
        return extractSlot(view, slot -> true);
    }

    /**
     * The first allowed slot that holds anything the receiver of the item would take right now
     * ({@code wanted} is asked per slot); -1 when there is nothing to take that could be delivered. A chute
     * uses this so that a container with mixed items never gives it one that its target refuses, which
     * would block everything behind it.
     */
    public static int extractSlot(SlotView view, java.util.function.IntPredicate wanted) {
        for (int slot = 0; slot < view.size(); slot++) {
            if (view.allowed(slot) && !view.empty(slot) && view.count(slot) > 0 && wanted.test(slot)) return slot;
        }
        return -1;
    }

    /** Default of {@code belt.bypass_items}: every item on the delivering segment may be handed on. */
    public static final int BYPASS_DEFAULT = BeltTrack.MAX_ITEMS;

    /** The config value clamped into 1..{@link BeltTrack#MAX_ITEMS}; null or nonsense is the default. */
    public static int bypassReach(String text) {
        if (text == null) return BYPASS_DEFAULT;
        try {
            return Math.max(1, Math.min(BeltTrack.MAX_ITEMS, Integer.parseInt(text.trim())));
        } catch (NumberFormatException exception) {
            return BYPASS_DEFAULT;
        }
    }

    /**
     * Index of the item a belt should hand on: 0 (the front item) when it is taken, otherwise the first item
     * behind it that is, otherwise -1. The items behind keep their order.
     */
    public static <T> int handOnIndex(java.util.List<T> frontFirst, java.util.function.Predicate<T> taken) {
        return handOnIndex(frontFirst, taken, BeltTrack.MAX_ITEMS);
    }

    /**
     * Like {@link #handOnIndex(java.util.List, java.util.function.Predicate)}, but only among the first
     * {@code reach} items (config {@code belt.bypass_items}, {@link #BYPASS_DEFAULT} = every item of a segment;
     * 1 = strict order). Among those the front-most accepted item goes first.
     */
    public static <T> int handOnIndex(java.util.List<T> frontFirst, java.util.function.Predicate<T> taken, int reach) {
        for (int i = 0; i < Math.min(reach, frontFirst.size()); i++) {
            if (taken.test(frontFirst.get(i))) return i;
        }
        return -1;
    }

    /**
     * Where a chute sends its item, as {dx, dy, dz} from the chute: straight down, or one block down and one
     * block towards {@code dx, dz} for a chute pointing sideways. Chutes only ever move items downhill.
     */
    public static int[] chuteTarget(int dx, int dz) {
        if (Math.abs(dx) + Math.abs(dz) != 1) return new int[]{0, -1, 0};
        return new int[]{dx, -1, dz};
    }

    private TransportRules() {}
}
