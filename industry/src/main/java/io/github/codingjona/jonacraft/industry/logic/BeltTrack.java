package io.github.codingjona.jonacraft.industry.logic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The items riding on one conveyor belt segment. Pure Java, no Minecraft types; the payload type is left
 * open ({@code T} is an item stack of one item in the game, an integer in the self-test).
 *
 * <p>Positions run from 0 (the back edge) to {@link #LENGTH} (the front edge). Items keep at least
 * {@link #GAP} apart and a segment holds at most {@link #MAX_ITEMS}; they never overtake each other
 * and never leave on their own: the owner takes the front item with {@link #removeFront} once it has
 * reached the front edge and the next place has accepted it. A blocked front item just waits, and the
 * items behind it close up to {@link #GAP} and wait too. Nothing is ever created or dropped here.
 *
 * <p>The list is ordered front first. Every operation is O({@link #MAX_ITEMS}).
 */
public final class BeltTrack<T> {
    /** Length of one segment in position units. */
    public static final int LENGTH = 1000;
    /** Smallest distance between two items. */
    public static final int GAP = 250;
    /** Where items coming in from the back start. */
    public static final int BACK = 0;
    /** Where items coming in from the top or a side start: the middle, as if they fell onto the belt. */
    public static final int MIDDLE = LENGTH / 2;
    /**
     * Upper bound of items on one segment. This is a rule of its own: the gap rule alone would allow five
     * (at 0, 250, 500, 750 and 1000), the cap keeps it at four.
     */
    public static final int MAX_ITEMS = 4;
    /** Units per tick at one power unit: 50 ticks (2.5 s) per segment. */
    public static final int SLOW = 20;
    /** Units per tick at two or more power units: 25 ticks (1.25 s) per segment. */
    public static final int FAST = 40;

    /** One riding item. */
    public static final class Entry<T> {
        private final T item;
        private int position;

        Entry(T item, int position) {
            this.item = item;
            this.position = position;
        }

        public T item() { return item; }
        public int position() { return position; }
    }

    private final List<Entry<T>> entries = new ArrayList<>(MAX_ITEMS);

    /** Belt speed in units per tick for the delivered power: none without power, faster from two units on. */
    public static int speedFor(int power) {
        if (power <= 0) return 0;
        return power >= 2 ? FAST : SLOW;
    }

    /** Clamps a stored or synced position into the track. */
    public static int clampPosition(int position) { return Math.max(0, Math.min(LENGTH, position)); }

    public int size() { return entries.size(); }
    public boolean isEmpty() { return entries.isEmpty(); }
    public boolean isFull() { return entries.size() >= MAX_ITEMS; }

    /** The entries, front first; read-only. */
    public List<Entry<T>> entries() { return Collections.unmodifiableList(entries); }

    /** Whether an item could be put down at {@code position} without breaking the gap rule. */
    public boolean canInsert(int position) {
        if (entries.size() >= MAX_ITEMS || position < 0 || position > LENGTH) return false;
        for (Entry<T> entry : entries) {
            if (Math.abs(entry.position - position) < GAP) return false;
        }
        return true;
    }

    /** Puts an item down at {@code position}; false (and nothing changed) when {@link #canInsert} says no. */
    public boolean insert(T item, int position) {
        if (item == null || !canInsert(position)) return false;
        int index = 0;
        while (index < entries.size() && entries.get(index).position > position) index++;
        entries.add(index, new Entry<>(item, position));
        return true;
    }

    /**
     * Restores an entry while loading, keeping the order and gap rule: entries that would break them are
     * refused (false) so the caller can keep the item elsewhere instead of losing it.
     */
    public boolean restore(T item, int position) { return insert(item, clampPosition(position)); }

    /**
     * Moves every item forward by up to {@code speed}: the front item up to the front edge, every other one
     * up to {@link #GAP} behind the one in front of it. Returns whether anything moved.
     */
    public boolean step(int speed) {
        if (speed <= 0 || entries.isEmpty()) return false;
        boolean moved = false;
        int limit = LENGTH;
        for (Entry<T> entry : entries) {
            int target = Math.min(entry.position + speed, limit);
            if (target > entry.position) {
                entry.position = target;
                moved = true;
            }
            limit = entry.position - GAP;
        }
        return moved;
    }

    /**
     * How many items count as the head of the segment: those within one {@link #GAP} of the front edge
     * (position {@code LENGTH - GAP} or more). Only these may be handed on out of order; with the gap rule
     * that is the front item and, once it has closed up, the one right behind it.
     */
    public int headCount() {
        int count = 0;
        for (Entry<T> entry : entries) {
            if (entry.position < LENGTH - GAP) break;
            count++;
        }
        return count;
    }

    /** The item at the front edge, waiting to leave; null when the front item has not arrived yet. */
    public T front() {
        if (entries.isEmpty()) return null;
        Entry<T> first = entries.get(0);
        return first.position >= LENGTH ? first.item : null;
    }

    /** Removes and returns the front item if it is at the front edge; null otherwise. */
    public T removeFront() {
        T item = front();
        if (item != null) entries.remove(0);
        return item;
    }

    /**
     * Removes and returns the entry at {@code index} (0 is the front item) wherever it is: a belt whose front
     * item the target refuses may hand on an item behind it that the target takes. The others keep their
     * order and positions; nothing is created or lost.
     */
    public T removeAt(int index) {
        return index >= 0 && index < entries.size() ? entries.remove(index).item : null;
    }

    /** The items, front first (a copy). */
    public List<T> itemsFrontFirst() {
        List<T> items = new ArrayList<>(entries.size());
        for (Entry<T> entry : entries) items.add(entry.item);
        return items;
    }

    /** The item at {@code index} (front first), or null. */
    public T itemAt(int index) {
        return index >= 0 && index < entries.size() ? entries.get(index).item : null;
    }

    /** Removes everything (breaking the belt drops it all); returns the items, front first. */
    public List<T> clear() {
        List<T> items = new ArrayList<>(entries.size());
        for (Entry<T> entry : entries) items.add(entry.item);
        entries.clear();
        return items;
    }
}
