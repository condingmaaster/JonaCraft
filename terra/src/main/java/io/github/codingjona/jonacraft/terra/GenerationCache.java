package io.github.codingjona.jonacraft.terra;

import java.util.concurrent.ConcurrentHashMap;

/**
 * A bounded, thread-safe cache with two generations: new entries go into the young map; when it is full it
 * becomes the old map and the previous old map is dropped as a whole (no per-entry work, no global clear).
 * A hit in the old map moves the entry back into the young one, so values in steady use survive. At most
 * {@code 2 * generationSize} entries are held.
 *
 * <p>Meant for pure values: if two threads race on a rotation, an entry may be lost and computed again, which
 * changes nothing but time.
 */
public final class GenerationCache<K, V> {
    private final int generationSize;
    private volatile ConcurrentHashMap<K, V> young = new ConcurrentHashMap<>();
    private volatile ConcurrentHashMap<K, V> old = new ConcurrentHashMap<>();

    public GenerationCache(int generationSize) {
        if (generationSize < 1) throw new IllegalArgumentException("generationSize");
        this.generationSize = generationSize;
    }

    /** The cached value or {@code null}. */
    public V get(K key) {
        V value = young.get(key);
        if (value != null) return value;
        value = old.get(key);
        if (value != null) put(key, value);
        return value;
    }

    public void put(K key, V value) {
        ConcurrentHashMap<K, V> map = young;
        map.put(key, value);
        if (map.size() >= generationSize) rotate(map);
    }

    private synchronized void rotate(ConcurrentHashMap<K, V> full) {
        if (young != full) return; // another thread rotated already
        old = full;
        young = new ConcurrentHashMap<>();
    }

    /** Entries currently held (both generations, an entry may be counted twice briefly). */
    public int size() {
        return young.size() + old.size();
    }
}
