package io.github.codingjona.jonacraft.wildlife;

import io.github.codingjona.jonacraft.wildlife.MemoryStore.Entry;
import io.github.codingjona.jonacraft.wildlife.MemoryStore.Type;
import io.github.codingjona.jonacraft.wildlife.Needs.Activity;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector.Decision;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector.Reason;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class WildlifeSelfTest {
    private static final SpeciesProfile WOLF = SpeciesProfile.wolf();
    private static final Spot FOOD = new Spot(10, 64, 0);
    private static final Spot WATER = new Spot(0, 64, 10);
    private static int checks;

    public static void main(String[] args) {
        needs();
        memory();
        decisions();
        retry();
        oscillation();
        check(simulate(11, null).equals(simulate(11, null)));
        check(!simulate(11, null).equals(simulate(12, null)));
        adapterMath();
        mind();
        System.out.println("WildlifeSelfTest passed: " + checks + " checks (pure logic, not Minecraft entities)");
    }

    private static void adapterMath() {
        Random random = new Random(7);
        boolean traitsDiffer = false;
        java.util.UUID first = new java.util.UUID(1L, 2L);
        for (int i = 0; i < 2000; i++) {
            java.util.UUID id = new java.util.UUID(random.nextLong(), random.nextLong());
            Personality p = AdapterMath.personalityFor(id);
            check(p.equals(AdapterMath.personalityFor(new java.util.UUID(id.getMostSignificantBits(),
                    id.getLeastSignificantBits()))));
            for (float trait : new float[]{p.curiosity(), p.courage(), p.sociability(), p.territoriality()}) {
                check(trait >= AdapterMath.TRAIT_MIN && trait <= AdapterMath.TRAIT_MAX);
            }
            Needs n = AdapterMath.initialNeeds(id);
            check(n.equals(AdapterMath.initialNeeds(id)) && n.fear() == 0f);
            for (float need : new float[]{n.hunger(), n.thirst(), n.fatigue()}) {
                check(need >= AdapterMath.INITIAL_NEED_MIN && need <= AdapterMath.INITIAL_NEED_MAX);
            }
            traitsDiffer |= !p.equals(AdapterMath.personalityFor(first));
            int offset = AdapterMath.sampleOffset(AdapterMath.seed(id), i, i % 12, 8);
            check(offset >= -8 && offset <= 8 && offset == AdapterMath.sampleOffset(AdapterMath.seed(id), i, i % 12, 8));
        }
        check(traitsDiffer);
        check(AdapterMath.personalityFor(null).equals(AdapterMath.personalityFor(null)));
        check(AdapterMath.sampleOffset(5, 5, 5, 0) == 0 && AdapterMath.sampleOffset(5, 5, 5, -3) == 0);
        // Samples are not all identical across indices and rounds.
        java.util.Set<Integer> offsets = new java.util.HashSet<>();
        for (int i = 0; i < 64; i++) offsets.add(AdapterMath.sampleOffset(99, i / 8, i % 8, 8));
        check(offsets.size() > 8);

        check(AdapterMath.threatFromDistance(0, 10, false) == 1f);
        check(AdapterMath.threatFromDistance(5, 10, false) == 0.5f);
        check(AdapterMath.threatFromDistance(10, 10, false) == 0f && AdapterMath.threatFromDistance(50, 10, false) == 0f);
        check(AdapterMath.threatFromDistance(1, 10, true) == 0f);
        check(AdapterMath.threatFromDistance(-4, 10, false) == 1f);
        check(AdapterMath.threatFromDistance(Double.NaN, 10, false) == 0f);
        check(AdapterMath.threatFromDistance(1, 0, false) == 0f && AdapterMath.threatFromDistance(1, Double.NaN, false) == 0f);
        for (int i = 0; i < 100; i++) {
            check(AdapterMath.threatFromDistance(i / 10.0, 10, false) >= AdapterMath.threatFromDistance((i + 1) / 10.0, 10, false));
        }

        for (int id = -25; id < 25; id++) {
            long tick = AdapterMath.firstDecisionTick(1000, id, 10);
            check(tick >= 1000 && tick < 1010);
            check(tick == AdapterMath.firstDecisionTick(1000, id + 10, 10));
        }
        check(AdapterMath.firstDecisionTick(7, 3, 0) == 7);
        check(!AdapterMath.decisionDue(99, 100, 10) && AdapterMath.decisionDue(100, 100, 10) && AdapterMath.decisionDue(500, 100, 10));
        check(AdapterMath.decisionDue(50, 100, 10) && !AdapterMath.decisionDue(90, 100, 10));
        check(AdapterMath.elapsedTicks(10, 4) == 6 && AdapterMath.elapsedTicks(4, 10) == 0 && AdapterMath.elapsedTicks(4, 4) == 0);
        check(AdapterMath.elapsedTicks(Long.MIN_VALUE, Long.MAX_VALUE) == 0);
        check(AdapterMath.withinReach(1.4, 0, 1.4, 2, 2) && !AdapterMath.withinReach(1.5, 0, 1.5, 2, 2));
        check(AdapterMath.withinReach(0, -2, 0, 2, 2) && !AdapterMath.withinReach(0, 2.1, 0, 2, 2));
    }

    private static void mind() {
        Needs hungry = new Needs(0.8f, 0f, 0.2f, 0f);
        PerceptionSnapshot seesFood = new PerceptionSnapshot(0, 64, 0, 0f, FOOD, null, true);
        AnimalMind m = new AnimalMind(WOLF, Personality.NEUTRAL, hungry);
        Decision d = m.think(5000, Activity.MOVING, seesFood, Status.RUNNING);
        // The first decision applies no elapsed time, whatever the absolute game time is.
        check(m.needs().equals(hungry) && d.action() == WildlifeAction.FORAGE && FOOD.equals(d.target()));
        check(m.decision() == d);
        m.think(5100, Activity.MOVING, seesFood, Status.RUNNING);
        check(m.needs().equals(hungry.update(WOLF, Activity.MOVING, 100)));
        Needs before = m.needs();
        m.rememberFood(FOOD, 5100);
        check(m.memory().recentCount() == 1 && m.memory().durableCount() == 0);
        m.think(5140, Activity.EATING, seesFood, Status.RUNNING);
        check(m.needs().hunger() < before.hunger() && m.needs().equals(before.update(WOLF, Activity.EATING, 40)));
        // Game time moving backwards: no need change, selector recreated, no failure booked.
        before = m.needs();
        check(m.think(50, Activity.EATING, seesFood, Status.BLOCKED).action() == WildlifeAction.FORAGE);
        check(m.needs().equals(before) && m.clockResets() == 1 && m.failures() == 0);
        // An honest BLOCKED report books a failure and a failed-target memory.
        m.think(60, Activity.MOVING, seesFood, Status.BLOCKED);
        check(m.failures() == 1 && m.memory().recall(Type.FAILED_TARGET, 60).size() == 1);

        AnimalMind thirsty = new AnimalMind(WOLF, Personality.NEUTRAL, new Needs(0f, 0.8f, 0f, 0f));
        check(thirsty.think(0, Activity.IDLE, PerceptionSnapshot.empty(0, 64, 0), Status.RUNNING).action() == WildlifeAction.IDLE);
        thirsty.rememberWater(WATER, 0);
        check(thirsty.memory().durableCount() == 1);
        d = thirsty.think(10, Activity.IDLE, PerceptionSnapshot.empty(0, 64, 0), Status.RUNNING);
        check(d.action() == WildlifeAction.DRINK && WATER.equals(d.target()));
        thirsty.think(70, Activity.DRINKING, PerceptionSnapshot.empty(0, 64, 0), Status.RUNNING);
        check(thirsty.needs().thirst() == 0f);
        d = thirsty.think(80, Activity.IDLE, PerceptionSnapshot.empty(0, 64, 0), Status.COMPLETED);
        check(d.action() == WildlifeAction.IDLE && thirsty.failures() == 0);

        AnimalMind scared = new AnimalMind(WOLF, Personality.NEUTRAL, Needs.CALM);
        d = scared.think(0, Activity.IDLE, new PerceptionSnapshot(0, 64, 0, 0.95f, null, null, false), Status.RUNNING);
        check(d.action() == WildlifeAction.FLEE && d.reason() == Reason.EMERGENCY && scared.needs().fear() == 0.95f);
        scared.think(200, Activity.FLEEING, PerceptionSnapshot.empty(0, 64, 0), Status.RUNNING);
        check(scared.needs().fear() < 0.95f && scared.needs().fatigue() > 0f);

        boolean threw = false;
        try { new AnimalMind(WOLF, null, Needs.CALM); } catch (IllegalArgumentException e) { threw = true; }
        check(threw);
    }

    private static void needs() {
        Needs bad = new Needs(Float.NaN, -3f, 7f, Float.POSITIVE_INFINITY);
        check(bad.hunger() == 0f && bad.thirst() == 0f && bad.fatigue() == 1f && bad.fear() == 1f);
        Personality p = new Personality(Float.NaN, 2f, -1f, 0.25f);
        check(p.curiosity() == 0.5f && p.courage() == 1f && p.sociability() == 0f && p.territoriality() == 0.25f);
        check(new PerceptionSnapshot(0, 0, 0, Float.NaN, null, null, false).threatLevel() == 0f);
        check(new Entry(Type.THREAT, 0, Float.NaN, 9f, 0, 0, 0, false).importance() == 1f);
        SpeciesProfile odd = new SpeciesProfile("test:odd", Float.NaN, -1f, 5f, 0, 0, 0, 0, 0, 0,
                Float.NaN, 9f, -1f, 1f, 99, 0, 0);
        check(odd.hungerRate() == 0f && odd.thirstRate() == 0f && odd.fatigueMovingRate() == 1f);
        check(odd.foodPreference() == 1f && odd.waterPreference() == 2f && odd.restPreference() == 0f);
        check(odd.retryBudget() == 8 && odd.retryCooldownTicks() == 1 && odd.failureCooldownTicks() == 1);

        Needs base = new Needs(0.5f, 0.5f, 0.5f, 0.5f);
        Needs moved = base.update(WOLF, Activity.MOVING, 600);
        check(moved.hunger() > base.hunger() && moved.thirst() > base.thirst() && moved.fatigue() > base.fatigue());
        check(moved.fear() < base.fear());
        check(base.update(WOLF, Activity.FLEEING, 600).fatigue() > moved.fatigue());
        check(base.update(WOLF, Activity.RESTING, 600).fatigue() < base.fatigue());
        check(base.update(WOLF, Activity.EATING, 20).hunger() < base.hunger());
        check(base.update(WOLF, Activity.DRINKING, 20).thirst() < base.thirst());
        check(base.update(WOLF, Activity.IDLE, 0).equals(base));
        check(base.update(WOLF, Activity.IDLE, -500).equals(base));
        check(base.update(WOLF, Activity.IDLE, Long.MIN_VALUE).equals(base));
        check(Needs.CALM.observeThreat(0.7f).fear() == 0.7f && base.observeThreat(0.2f).fear() == 0.5f);

        // Bounded catch-up: a huge gap equals the capped span and repeated gaps never starve the animal.
        check(base.update(WOLF, Activity.IDLE, Long.MAX_VALUE).equals(base.update(WOLF, Activity.IDLE, Needs.MAX_CATCH_UP_TICKS)));
        Needs unobserved = Needs.CALM;
        for (int i = 0; i < 10_000; i++) {
            unobserved = unobserved.update(WOLF, Activity.MOVING, 1_000_000L);
            check(unobserved.hunger() <= Needs.CATCH_UP_CEILING && unobserved.thirst() <= Needs.CATCH_UP_CEILING);
        }
        check(unobserved.hunger() == Needs.CATCH_UP_CEILING && unobserved.fatigue() == 1f);
        // Observed time still reaches the critical range, and a gap does not lower an already higher value.
        Needs observed = Needs.CALM;
        for (int i = 0; i < 30_000; i++) observed = observed.update(WOLF, Activity.IDLE, 1);
        check(observed.hunger() > 0.95f && observed.thirst() == 1f);
        check(observed.update(WOLF, Activity.IDLE, 1_000_000L).hunger() >= observed.hunger());
    }

    private static void memory() {
        MemoryStore store = new MemoryStore();
        for (int i = 0; i < 100; i++) {
            store.remember(new Entry(Type.FOOD_LOCATION, i, 0.5f, i == 3 ? 1f : 0.2f, i, 64, 0, false), i);
            store.remember(new Entry(Type.PLAYER_INTERACTION, i, 0.5f, i == 5 ? 1f : 0.2f, i, 64, 0, true), i);
            check(store.recentCount() <= MemoryStore.RECENT_CAP && store.durableCount() <= MemoryStore.DURABLE_CAP);
        }
        check(store.recentCount() == MemoryStore.RECENT_CAP && store.durableCount() == MemoryStore.DURABLE_CAP);
        check(store.entries().size() == 48 && store.entries().get(0).durable());
        // Important records survive; among equals the oldest goes first.
        check(store.confidenceAt(Type.FOOD_LOCATION, 3, 64, 0, 99) > 0f);
        check(store.confidenceAt(Type.PLAYER_INTERACTION, 5, 64, 0, 99) > 0f);
        check(store.confidenceAt(Type.FOOD_LOCATION, 4, 64, 0, 99) == 0f);
        check(store.confidenceAt(Type.FOOD_LOCATION, 99, 64, 0, 99) > 0f);
        List<Entry> order = store.recall(Type.FOOD_LOCATION, 99);
        check(order.get(0).x() == 3);
        for (int i = 2; i < order.size(); i++) check(order.get(i - 1).tick() < order.get(i).tick());
        // A low-value newcomer does not displace better records.
        store.remember(new Entry(Type.THREAT, 99, 0.01f, 0.01f, 500, 64, 0, false), 99);
        check(store.recentCount() == MemoryStore.RECENT_CAP && store.confidenceAt(Type.THREAT, 500, 64, 0, 99) == 0f);
        // Refreshing the same type and coordinates replaces instead of duplicating.
        store.remember(new Entry(Type.FOOD_LOCATION, 120, 0.9f, 0.5f, 3, 64, 0, false), 120);
        check(store.recentCount() == MemoryStore.RECENT_CAP && store.recall(Type.FOOD_LOCATION, 120).stream().filter(e -> e.x() == 3).count() == 1);

        MemoryStore decay = new MemoryStore();
        decay.remember(new Entry(Type.WATER_LOCATION, 0, 0.8f, 0.5f, 1, 2, 3, false), 0);
        decay.remember(new Entry(Type.PLAYER_INTERACTION, 0, 0.8f, 0.5f, 4, 5, 6, true), 0);
        Entry recent = decay.recall(Type.WATER_LOCATION, 0).get(0), durable = decay.recall(Type.PLAYER_INTERACTION, 0).get(0);
        check(recent.confidenceAt(0) == 0.8f && recent.confidenceAt(-50) == 0.8f);
        check(Math.abs(recent.confidenceAt(MemoryStore.RECENT_HALF_LIFE_TICKS) - 0.4f) < 1e-6f);
        check(Math.abs(durable.confidenceAt(MemoryStore.DURABLE_HALF_LIFE_TICKS) - 0.4f) < 1e-6f);
        float last = 1f;
        for (long t = 0; t <= 100_000; t += 500) {
            float c = recent.confidenceAt(t);
            check(c <= last && c >= 0f && (t == 0 || durable.confidenceAt(t) > c));
            last = c;
        }
        decay.forget(12_000);
        check(decay.recentCount() == 1 && decay.durableCount() == 1);
        decay.forget(30_000);
        check(decay.recentCount() == 0 && decay.durableCount() == 1);
        decay.forget(72_000L * 5);
        check(decay.durableCount() == 0 && decay.entries().isEmpty());
    }

    private static void decisions() {
        PerceptionSnapshot safe = new PerceptionSnapshot(0, 64, 0, 0f, FOOD, WATER, true);
        MemoryStore none = new MemoryStore();

        // Hungry safe animal forages the visible food.
        Decision d = selector().decide(0, new Needs(0.7f, 0.1f, 0.1f, 0f), safe, none, Status.RUNNING);
        check(d.action() == WildlifeAction.FORAGE && FOOD.equals(d.target()) && d.reason() == Reason.SELECTED);
        // A satisfied animal stays idle; nothing visible or remembered is infeasible, not a crash.
        check(selector().decide(0, new Needs(0.05f, 0.05f, 0.05f, 0f), safe, none, Status.RUNNING).action() == WildlifeAction.IDLE);
        check(selector().decide(0, new Needs(0.9f, 0.9f, 0.9f, 0f), PerceptionSnapshot.empty(0, 64, 0), none, Status.RUNNING).action() == WildlifeAction.IDLE);

        // Thirst overrides low hunger, including while already foraging.
        check(selector().decide(0, new Needs(0.3f, 0.8f, 0.1f, 0f), safe, none, Status.RUNNING).action() == WildlifeAction.DRINK);
        UtilitySelector busy = selector();
        check(busy.decide(0, new Needs(0.4f, 0.1f, 0.1f, 0f), safe, none, Status.RUNNING).action() == WildlifeAction.FORAGE);
        d = busy.decide(10, new Needs(0.4f, 0.8f, 0.1f, 0f), safe, none, Status.RUNNING);
        check(d.action() == WildlifeAction.DRINK && WATER.equals(d.target()));

        // Remembered food is used when confident enough and rejected once it has decayed.
        MemoryStore remembered = new MemoryStore();
        remembered.remember(new Entry(Type.FOOD_LOCATION, 0, 0.9f, 0.5f, 20, 64, 20, false), 0);
        PerceptionSnapshot blind = new PerceptionSnapshot(0, 64, 0, 0f, null, null, false);
        d = selector().decide(100, new Needs(0.8f, 0f, 0f, 0f), blind, remembered, Status.RUNNING);
        check(d.action() == WildlifeAction.FORAGE && new Spot(20, 64, 20).equals(d.target()));
        check(selector().decide(20_000, new Needs(0.8f, 0f, 0f, 0f), blind, remembered, Status.RUNNING).action() == WildlifeAction.IDLE);

        // Fear or an observed threat forces flight over any need; a mild threat does not.
        UtilitySelector scared = selector();
        check(scared.decide(0, new Needs(0.9f, 0.9f, 0.9f, 0f), safe, none, Status.RUNNING).action() != WildlifeAction.FLEE);
        PerceptionSnapshot threat = new PerceptionSnapshot(0, 64, 0, 0.9f, FOOD, WATER, true);
        d = scared.decide(10, new Needs(0.9f, 0.9f, 0.9f, 0f), threat, none, Status.RUNNING);
        check(d.action() == WildlifeAction.FLEE && d.reason() == Reason.EMERGENCY);
        check(selector().decide(0, new Needs(1f, 1f, 1f, 0.95f), safe, none, Status.RUNNING).action() == WildlifeAction.FLEE);
        // Lingering fear below the emergency threshold still outweighs a modest need, but not starvation.
        d = selector().decide(0, new Needs(0.3f, 0f, 0f, 0.5f), safe, none, Status.RUNNING);
        check(d.action() == WildlifeAction.FLEE && d.reason() == Reason.SELECTED);
        check(selector().decide(0, new Needs(1f, 0f, 0f, 0.3f), safe, none, Status.RUNNING).action() == WildlifeAction.FORAGE);
        // A held target is kept and scored as itself when a cheaper candidate appears.
        UtilitySelector pinned = selector();
        Decision first = pinned.decide(0, new Needs(0.8f, 0f, 0f, 0f), safe, none, Status.RUNNING);
        MemoryStore closer = new MemoryStore();
        closer.remember(new Entry(Type.FOOD_LOCATION, 0, 1f, 0.5f, 1, 64, 0, false), 0);
        d = pinned.decide(5, new Needs(0.8f, 0f, 0f, 0f), safe, closer, Status.RUNNING);
        check(first.action() == WildlifeAction.FORAGE && FOOD.equals(first.target()));
        check(d.reason() == Reason.CONTINUE && FOOD.equals(d.target()) && d.score() == first.score());
        PerceptionSnapshot mild = new PerceptionSnapshot(0, 64, 0, 0.1f, FOOD, WATER, true);
        check(selector().decide(0, new Needs(0.8f, 0.1f, 0.1f, 0f), mild, none, Status.RUNNING).action() == WildlifeAction.FORAGE);
        // Courage shifts the emergency threshold.
        PerceptionSnapshot medium = new PerceptionSnapshot(0, 64, 0, 0.7f, FOOD, WATER, true);
        Needs hungry = new Needs(1f, 0f, 0f, 0f);
        check(new UtilitySelector(WOLF, new Personality(0.5f, 0f, 0.5f, 0.5f)).decide(0, hungry, medium, none, Status.RUNNING).reason() == Reason.EMERGENCY);
        check(new UtilitySelector(WOLF, new Personality(0.5f, 1f, 0.5f, 0.5f)).decide(0, hungry, medium, none, Status.RUNNING).reason() != Reason.EMERGENCY);
        // Flight ends once fear has decayed and the threat is gone.
        Needs calm = new Needs(0.05f, 0.05f, 0.05f, 0.9f);
        long fleeTicks = 0;
        for (long t = 20; t < 2000; t += 10) {
            calm = calm.update(WOLF, Activity.FLEEING, 10);
            if (scared.decide(t, calm, safe, none, Status.RUNNING).action() != WildlifeAction.FLEE) break;
            fleeTicks += 10;
        }
        check(fleeTicks > 50 && fleeTicks < 1000 && scared.current() != WildlifeAction.FLEE);

        // Rest needs a safe spot, reduces fatigue and then ends on its own.
        check(selector().decide(0, new Needs(0f, 0f, 0.9f, 0f), blind, none, Status.RUNNING).action() == WildlifeAction.IDLE);
        UtilitySelector tired = selector();
        Needs n = new Needs(0.1f, 0.1f, 0.9f, 0f);
        check(tired.decide(0, n, safe, none, Status.RUNNING).action() == WildlifeAction.REST);
        long restTicks = 0;
        for (long t = 10; t < 10_000; t += 10) {
            n = n.update(WOLF, Activity.RESTING, 10);
            if (tired.decide(t, n, safe, none, Status.RUNNING).action() != WildlifeAction.REST) break;
            restTicks += 10;
        }
        check(n.fatigue() < UtilitySelector.MIN_NEED + 0.01f && restTicks > 1000 && restTicks < 3000 && tired.failures() == 0);
        // A threat interrupts rest.
        UtilitySelector woken = selector();
        check(woken.decide(0, new Needs(0f, 0f, 0.9f, 0f), safe, none, Status.RUNNING).action() == WildlifeAction.REST);
        check(woken.decide(10, new Needs(0f, 0f, 0.9f, 0f), threat, none, Status.RUNNING).action() == WildlifeAction.FLEE);
    }

    private static void retry() {
        // Visible food that can never be reached: short retries, then a long cooldown; no tight loop.
        UtilitySelector s = selector();
        MemoryStore memory = new MemoryStore();
        PerceptionSnapshot seen = new PerceptionSnapshot(0, 64, 0, 0f, FOOD, null, false);
        Needs hungry = new Needs(0.9f, 0f, 0f, 0f);
        WildlifeAction previous = WildlifeAction.IDLE;
        int attempts = 0, longestRun = 0, run = 0;
        long firstAttempt = -1, secondAttempt = -1, fourthAttempt = -1;
        for (long t = 0; t < 20_000; t += 10) {
            Status status = previous == WildlifeAction.FORAGE ? Status.BLOCKED : Status.RUNNING;
            WildlifeAction action = s.decide(t, hungry, seen, memory, status).action();
            if (action == WildlifeAction.FORAGE) {
                check(previous != WildlifeAction.FORAGE);
                attempts++;
                if (attempts == 1) firstAttempt = t;
                if (attempts == 2) secondAttempt = t;
                if (attempts == 4) fourthAttempt = t;
                run = 0;
            } else {
                check(action == WildlifeAction.IDLE);
                longestRun = Math.max(longestRun, ++run);
            }
            previous = action;
        }
        check(firstAttempt == 0 && secondAttempt - firstAttempt >= WOLF.retryCooldownTicks());
        check(fourthAttempt - firstAttempt >= WOLF.failureCooldownTicks());
        check(attempts >= 4 && attempts <= 3 * (20_000 / WOLF.failureCooldownTicks() + 1));
        check(longestRun * 10 >= WOLF.failureCooldownTicks() && s.failures() == attempts - (previous == WildlifeAction.FORAGE ? 1 : 0));
        check(memory.recall(Type.FAILED_TARGET, 20_000).size() == 1 && memory.recentCount() == 1);

        // A stalled controller that never reports an outcome is released by the timeout.
        UtilitySelector stalled = selector();
        MemoryStore stalledMemory = new MemoryStore();
        long released = -1;
        for (long t = 0; t < 2000 && released < 0; t += 10) {
            if (stalled.decide(t, hungry, seen, stalledMemory, Status.RUNNING).action() != WildlifeAction.FORAGE) released = t;
        }
        check(released == WildlifeAction.FORAGE.timeoutTicks() && stalled.failures() == 1);
        check(stalled.onCooldown(WildlifeAction.FORAGE, released) && !stalled.onCooldown(WildlifeAction.FORAGE, released + WOLF.retryCooldownTicks()));

        // After a failure the retry prefers a remembered alternative over the failed visible target.
        UtilitySelector alt = selector();
        MemoryStore altMemory = new MemoryStore();
        altMemory.remember(new Entry(Type.FOOD_LOCATION, 0, 1f, 0.5f, -12, 64, 0, false), 0);
        check(FOOD.equals(alt.decide(0, hungry, seen, altMemory, Status.RUNNING).target()));
        check(alt.decide(10, hungry, seen, altMemory, Status.BLOCKED).action() == WildlifeAction.IDLE);
        Decision retried = alt.decide(10 + WOLF.retryCooldownTicks(), hungry, seen, altMemory, Status.RUNNING);
        check(retried.action() == WildlifeAction.FORAGE && new Spot(-12, 64, 0).equals(retried.target()));
        // Completion clears the retry count: the next failure gets the short cooldown again.
        long t = 200;
        alt.decide(t, hungry, seen, altMemory, Status.COMPLETED);
        for (int i = 0; i < 2; i++) {
            while (alt.decide(t, hungry, seen, altMemory, Status.RUNNING).action() != WildlifeAction.FORAGE) t += 10;
            t += 10;
            check(alt.decide(t, hungry, seen, altMemory, Status.BLOCKED).action() == WildlifeAction.IDLE);
            check(!alt.onCooldown(WildlifeAction.FORAGE, t + WOLF.retryCooldownTicks()));
        }
    }

    private static void oscillation() {
        // Near-equal food and water utility with noise: no flip-flopping between the two.
        UtilitySelector s = selector();
        MemoryStore memory = new MemoryStore();
        PerceptionSnapshot seen = new PerceptionSnapshot(0, 64, 0, 0f, FOOD, WATER, false);
        Random noise = new Random(7);
        WildlifeAction previous = WildlifeAction.IDLE;
        long lastSwitch = -1, minDwell = Long.MAX_VALUE;
        int switches = 0;
        for (long t = 0; t < 200_000; t += 5) {
            Needs n = new Needs(0.6f + (noise.nextFloat() - 0.5f) * 0.06f, 0.6f / 1.1f + (noise.nextFloat() - 0.5f) * 0.06f, 0f, 0f);
            // Completing every 300 ticks keeps both actions alive instead of ending in cooldown.
            Status status = t % 300 == 0 && t > 0 ? Status.COMPLETED : Status.RUNNING;
            WildlifeAction action = s.decide(t, n, seen, memory, status).action();
            if (action != previous) {
                if (lastSwitch >= 0) minDwell = Math.min(minDwell, t - lastSwitch);
                lastSwitch = t;
                switches++;
                previous = action;
            }
        }
        check(switches >= 1 && switches == s.switches());
        check(minDwell >= 300 && switches <= 200_000 / 300);

        // Closed loop with evolving needs over a long run: bounded switching and a minimum dwell time.
        List<long[]> stats = new ArrayList<>();
        simulate(3, stats);
        long ticks = stats.get(0)[0], simSwitches = stats.get(0)[1], simMinDwell = stats.get(0)[2], maxNeed = stats.get(0)[3];
        check(simSwitches > 20 && simSwitches < ticks / 200);
        check(simMinDwell >= 40);
        check(maxNeed < 90);
    }

    // Deterministic closed-loop run: needs evolve from the chosen action, perception follows a seeded script.
    private static List<WildlifeAction> simulate(long seed, List<long[]> stats) {
        UtilitySelector s = selector();
        MemoryStore memory = new MemoryStore();
        Random script = new Random(seed);
        Needs n = new Needs(0.2f, 0.2f, 0.2f, 0f);
        List<WildlifeAction> actions = new ArrayList<>();
        WildlifeAction previous = WildlifeAction.IDLE;
        long ticks = 400_000, lastSwitch = -1, minDwell = Long.MAX_VALUE, actionStart = 0;
        float maxNeed = 0f, threat = 0f;
        for (long t = 0; t < ticks; t += 10) {
            if (t % 200 == 0) threat = script.nextInt(60) == 0 ? 0.95f : 0f;
            boolean foodSeen = script.nextInt(4) != 0, waterSeen = script.nextInt(4) != 0;
            PerceptionSnapshot seen = new PerceptionSnapshot(0, 64, 0, threat, foodSeen ? FOOD : null, waterSeen ? WATER : null, threat == 0f);
            if (foodSeen) memory.remember(new Entry(Type.FOOD_LOCATION, t, 1f, 0.5f, FOOD.x(), FOOD.y(), FOOD.z(), false), t);
            if (waterSeen) memory.remember(new Entry(Type.WATER_LOCATION, t, 1f, 0.5f, WATER.x(), WATER.y(), WATER.z(), false), t);
            n = n.observeThreat(threat);
            // One in 200 targeted steps is blocked to exercise failure handling.
            Status status = previous.targeted() && script.nextInt(200) == 0 ? Status.BLOCKED : Status.RUNNING;
            Decision decision = s.decide(t, n, seen, memory, status);
            WildlifeAction action = decision.action();
            if (action != previous) {
                // Dwell is measured for voluntary switches only; failures and emergencies may preempt at once.
                boolean voluntary = status == Status.RUNNING && decision.reason() != Reason.EMERGENCY;
                if (lastSwitch >= 0 && voluntary) minDwell = Math.min(minDwell, t - lastSwitch);
                lastSwitch = t;
                actionStart = t;
                previous = action;
            }
            actions.add(action);
            boolean arrived = t - actionStart >= 40;
            Activity activity = switch (action) {
                case FORAGE -> arrived ? Activity.EATING : Activity.MOVING;
                case DRINK -> arrived ? Activity.DRINKING : Activity.MOVING;
                case REST -> Activity.RESTING;
                case FLEE -> Activity.FLEEING;
                default -> Activity.IDLE;
            };
            n = n.update(WOLF, activity, 10);
            maxNeed = Math.max(maxNeed, Math.max(n.hunger(), n.thirst()));
            memory.forget(t);
            check(memory.recentCount() <= MemoryStore.RECENT_CAP);
        }
        if (stats != null) stats.add(new long[]{ticks, s.switches(), minDwell, (long) (maxNeed * 100)});
        return actions;
    }

    private static UtilitySelector selector() {
        return new UtilitySelector(WOLF, Personality.NEUTRAL);
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("Wildlife check failed at " + checks);
        checks++;
    }
}
