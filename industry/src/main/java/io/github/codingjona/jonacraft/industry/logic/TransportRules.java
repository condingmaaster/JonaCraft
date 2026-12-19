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
        for (int slot = 0; slot < view.size(); slot++) {
            if (view.allowed(slot) && !view.empty(slot) && view.count(slot) > 0) return slot;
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
