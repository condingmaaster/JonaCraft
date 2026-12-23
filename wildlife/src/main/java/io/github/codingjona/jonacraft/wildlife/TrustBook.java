package io.github.codingjona.jonacraft.wildlife;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * What one wild animal thinks of a few players: trust from 0 to 100 for at most {@link #MAX_ENTRIES} players (the
 * lowest is forgotten first). Feeding raises it (with a cooldown and smaller steps the higher it is), it fades by 1
 * per game day without contact, and hurting the animal drops it to 0 and locks any gain for three days. Trust is not
 * taming: it only shrinks how far the animal lets that player come. Pure logic; saved as a tag list on the entity.
 */
public final class TrustBook {
    public static final int MAX_ENTRIES = 4;
    public static final int MAX_TRUST = 100;
    public static final long FEED_COOLDOWN = 200L;
    public static final long DECAY_TICKS = 24_000L;
    public static final long HARM_LOCK = 72_000L;
    private static final double MIN_RADIUS_FACTOR = 0.2;

    private record Entry(String player, int trust, long touched, long lastFeed, long lockedUntil) {}

    private final List<Entry> entries = new ArrayList<>();

    /** Trust of this player now, after fading. */
    public int trust(String player, long now) {
        Entry entry = find(player);
        return entry == null ? 0 : faded(entry, now);
    }

    public boolean locked(String player, long now) {
        Entry entry = find(player);
        return entry != null && now < entry.lockedUntil();
    }

    /** True if the feeding counted: not locked, and not within the cooldown of the last gain. */
    public boolean feed(String player, long now) {
        Entry entry = find(player);
        int current = entry == null ? 0 : faded(entry, now);
        if (entry != null && (now < entry.lockedUntil() || now - entry.lastFeed() < FEED_COOLDOWN)) return false;
        int next = Math.min(MAX_TRUST, current + gain(current));
        put(new Entry(player, next, now, now, entry == null ? 0 : entry.lockedUntil()), now);
        return true;
    }

    /** The player hurt the animal: no trust, and no new trust for {@link #HARM_LOCK} ticks. */
    public void harm(String player, long now) {
        put(new Entry(player, 0, now, Long.MIN_VALUE / 2, now + HARM_LOCK), now);
    }

    /** Step of one feeding at this trust. */
    public static int gain(int trust) {
        return trust < 40 ? 10 : trust < 70 ? 6 : 3;
    }

    /** Share of the usual flight distance this animal keeps from a player it trusts this much: 1 down to 0.2. */
    public static double radiusFactor(int trust) {
        int clamped = Math.max(0, Math.min(MAX_TRUST, trust));
        return Math.max(MIN_RADIUS_FACTOR, 1.0 - 0.8 * clamped / MAX_TRUST);
    }

    private static int faded(Entry entry, long now) {
        long days = Math.max(0L, now - entry.touched()) / DECAY_TICKS;
        return (int) Math.max(0L, entry.trust() - days);
    }

    private Entry find(String player) {
        for (Entry entry : entries) if (entry.player().equals(player)) return entry;
        return null;
    }

    private void put(Entry entry, long now) {
        entries.removeIf(old -> old.player().equals(entry.player()));
        entries.add(entry);
        while (entries.size() > MAX_ENTRIES) {
            Entry weakest = entries.get(0);
            for (Entry candidate : entries) {
                if (candidate.player().equals(entry.player())) continue;
                if (weakest.player().equals(entry.player()) || faded(candidate, now) < faded(weakest, now)) weakest = candidate;
            }
            entries.remove(weakest);
        }
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Entry entry : entries) {
            CompoundTag item = new CompoundTag();
            item.putString("p", entry.player());
            item.putInt("t", entry.trust());
            item.putLong("at", entry.touched());
            item.putLong("fed", entry.lastFeed());
            item.putLong("lock", entry.lockedUntil());
            list.add(item);
        }
        tag.put("trust", list);
        return tag;
    }

    /** Reads a saved book; bad or oversized data is cut down to what is valid. */
    public static TrustBook fromTag(CompoundTag tag) {
        TrustBook book = new TrustBook();
        ListTag list = tag.getList("trust", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && book.entries.size() < MAX_ENTRIES; i++) {
            CompoundTag item = list.getCompound(i);
            String player = item.getString("p");
            if (player.isEmpty() || player.length() > 64 || book.find(player) != null) continue;
            book.entries.add(new Entry(player, Math.max(0, Math.min(MAX_TRUST, item.getInt("t"))), item.getLong("at"),
                    item.getLong("fed"), item.getLong("lock")));
        }
        return book;
    }
}
