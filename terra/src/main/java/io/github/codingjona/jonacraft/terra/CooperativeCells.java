package io.github.codingjona.jonacraft.terra;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * Computes the values of many keys once each, however many threads ask for them at the same time, and lets the
 * threads split a large cold set between them. Pure Java (the stream cache of the game is its only user; the
 * self-test drives it with plain numbers).
 *
 * <p>The values are pure functions of the key (a planned stream of a spring cell), kept by the caller in a cache:
 * {@code cached} returns the value or {@code null}, {@code compute} computes it <em>and stores it where
 * {@code cached} finds it</em>. A thread that needs a key nobody is computing claims it; a thread that needs a key
 * another thread has claimed does not compute it a second time but takes the next key and comes back for the
 * claimed ones. If the claiming thread fails, the waiting thread computes the key itself, so a failure never hides
 * a value and never blocks anyone for good.
 *
 * <p>No claim is ever held while its holder waits for something: {@code compute} must not call back into this
 * object. So waiting cannot form a cycle.
 *
 * @param <V> the value type; never {@code null}
 */
public final class CooperativeCells<V> {
    private final ConcurrentHashMap<Long, CompletableFuture<V>> inFlight = new ConcurrentHashMap<>();
    private final LongFunction<V> cached;
    private final LongFunction<V> compute;
    private final AtomicLong shared = new AtomicLong();

    public CooperativeCells(LongFunction<V> cached, LongFunction<V> compute) {
        this.cached = cached;
        this.compute = compute;
    }

    /** Keys that were found being computed by another thread (statistics). */
    public long shared() {
        return shared.get();
    }

    /** Keys being computed right now (statistics and tests). */
    public int inFlight() {
        return inFlight.size();
    }

    /** The value of one key: cached, computed here, or waited for from the thread that is computing it. */
    public V get(long key) {
        V known = cached.apply(key);
        if (known != null) return known;
        CompletableFuture<V> mine = new CompletableFuture<>();
        CompletableFuture<V> other = inFlight.putIfAbsent(key, mine);
        if (other == null) return run(key, mine);
        shared.incrementAndGet();
        return await(key, other);
    }

    /**
     * The values of all keys, in the order of the keys. The keys nobody has cached or claimed are computed by this
     * thread together with up to {@code maxHelpers} helper tasks on {@code helpers}, one helper for every
     * {@code keysPerHelper} such keys; the helpers and this thread take keys from the same list, so the total
     * work is that of one thread and the waiting shrinks with the helpers that get to run. The helper executor
     * is only asked for when there is enough work.
     */
    public List<V> getAll(long[] keys, Supplier<Executor> helpers, int maxHelpers, int keysPerHelper) {
        int count = keys.length;
        List<V> known = new ArrayList<>(count);
        List<CompletableFuture<V>> claims = new ArrayList<>(count);
        List<Integer> own = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            V value = cached.apply(keys[i]);
            known.add(value);
            if (value != null) {
                claims.add(null);
                continue;
            }
            CompletableFuture<V> mine = new CompletableFuture<>();
            CompletableFuture<V> other = inFlight.putIfAbsent(keys[i], mine);
            if (other == null) {
                own.add(i);
                claims.add(mine);
            } else {
                shared.incrementAndGet();
                claims.add(other);
            }
        }
        if (!own.isEmpty()) {
            AtomicInteger next = new AtomicInteger();
            Runnable work = () -> {
                int k;
                while ((k = next.getAndIncrement()) < own.size()) {
                    int i = own.get(k);
                    try {
                        run(keys[i], claims.get(i));
                    } catch (RuntimeException | Error e) {
                        // The claim carries the failure to whoever waits for it.
                    }
                }
            };
            int wanted = Math.min(maxHelpers, own.size() / Math.max(1, keysPerHelper));
            if (wanted > 0) {
                Executor executor = helpers.get();
                for (int h = 0; h < wanted; h++) executor.execute(work);
            }
            work.run();
        }
        List<V> values = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            V value = known.get(i);
            values.add(value != null ? value : await(keys[i], claims.get(i)));
        }
        return values;
    }

    /** Computes a key this thread has claimed, publishes it to the waiting threads and releases the claim. */
    private V run(long key, CompletableFuture<V> claim) {
        try {
            // Another thread may have finished this key between the cache miss and the claim.
            V value = cached.apply(key);
            if (value == null) value = compute.apply(key);
            claim.complete(value);
            return value;
        } catch (RuntimeException | Error e) {
            claim.completeExceptionally(e);
            throw e;
        } finally {
            inFlight.remove(key, claim);
        }
    }

    /** The result of a key another thread computes; if that failed, computes it here. */
    private V await(long key, CompletableFuture<V> claim) {
        try {
            return claim.join();
        } catch (CompletionException | CancellationException e) {
            return compute.apply(key);
        }
    }
}
