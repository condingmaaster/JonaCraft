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
        trustBook();
        try { deerFoodTag(); } catch (Exception exception) { throw new AssertionError(exception); }
        memory();
        decisions();
        retry();
        oscillation();
        check(simulate(11, null).equals(simulate(11, null)));
        check(!simulate(11, null).equals(simulate(12, null)));
        adapterMath();
        mind();
        birds();
        locomotion();
        budgetAndNoise();
        monsters();
        hearing();
        herdAndDeer();
        zombieTactics();
        farmAnimals();
        villagers();
        raiders();
        guardLogic();
        endermen();
        deerFamily();
        fishSchools();
        dolphinsAndSquid();
        drownedAndGuardian();
        waterQaFixes();
        goalTies();
        calfSidestep();
        performanceTuning();
        needsBehaviour();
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

    private static void birds() {
        BirdLogic.Profile song = BirdLogic.Profile.songbird(), owl = BirdLogic.Profile.owl();
        BirdLogic.Profile pecker = BirdLogic.Profile.woodpecker(), raven = BirdLogic.Profile.raven();
        // Schedule: diurnal birds are up by day, owls by night, rain grounds everyone, time wraps per day.
        check(BirdLogic.awake(song, 1000, false) && BirdLogic.awake(song, 6000, false));
        check(BirdLogic.awake(song, 23500, false) && !BirdLogic.awake(song, 13000, false));
        check(!BirdLogic.awake(song, 18000, false) && !BirdLogic.awake(song, 6000, true));
        check(BirdLogic.awake(owl, 18000, false) && !BirdLogic.awake(owl, 6000, false));
        check(!BirdLogic.awake(owl, 18000, true) && !BirdLogic.awake(owl, 12999, false));
        check(BirdLogic.awake(song, 24000L * 7 + 1000, false) && BirdLogic.awake(song, -23000, false));
        for (long t = 0; t < 24000; t += 250) check(!(BirdLogic.awake(song, t, false) && BirdLogic.awake(owl, t, false)));
        // Flee thresholds: inside the distance only, never for sneaking players, roosting birds tolerate more.
        check(BirdLogic.fleeTriggered(song, 4.9, false, BirdLogic.State.PERCHED));
        check(!BirdLogic.fleeTriggered(song, 5.0, false, BirdLogic.State.PERCHED));
        check(!BirdLogic.fleeTriggered(song, 1.0, true, BirdLogic.State.SINGING));
        check(!BirdLogic.fleeTriggered(song, 3.0, false, BirdLogic.State.ROOSTING));
        check(BirdLogic.fleeTriggered(song, 2.0, false, BirdLogic.State.ROOSTING));
        check(!BirdLogic.fleeTriggered(song, Double.NaN, false, BirdLogic.State.PERCHED));
        check(BirdLogic.fleeTriggered(raven, 9.0, false, BirdLogic.State.GROUND)
                && !BirdLogic.fleeTriggered(song, 9.0, false, BirdLogic.State.GROUND));
        // Transitions.
        BirdLogic.State S = BirdLogic.State.SINGING, P = BirdLogic.State.PERCHED, F = BirdLogic.State.FLYING;
        BirdLogic.State R = BirdLogic.State.ROOSTING, X = BirdLogic.State.FLEEING;
        check(BirdLogic.next(song, P, facts(true, true, false, false, true, true, false)) == X);
        check(BirdLogic.next(song, R, facts(false, true, false, false, true, false, false)) == X);
        check(BirdLogic.next(song, P, facts(true, false, false, false, true, true, false)) == S);
        check(BirdLogic.next(pecker, P, facts(true, false, false, false, true, true, false)) == BirdLogic.State.DRUMMING);
        check(BirdLogic.next(song, P, facts(true, false, false, false, true, false, false)) == P);
        check(BirdLogic.next(song, P, facts(true, false, false, true, true, false, false)) == F);
        check(BirdLogic.next(song, P, facts(false, false, false, true, true, true, false)) == R);
        check(BirdLogic.next(song, S, facts(true, false, false, false, true, false, false)) == S);
        check(BirdLogic.next(song, S, facts(true, false, false, true, true, false, false)) == P);
        check(BirdLogic.next(song, S, facts(false, false, false, false, true, false, false)) == R);
        check(BirdLogic.next(song, F, facts(true, false, false, false, false, false, false)) == F);
        check(BirdLogic.next(song, F, facts(true, false, true, false, true, false, false)) == P);
        check(BirdLogic.next(song, F, facts(false, false, true, false, true, false, false)) == R);
        check(BirdLogic.next(raven, F, facts(true, false, true, false, true, false, true)) == BirdLogic.State.GROUND);
        check(BirdLogic.next(raven, BirdLogic.State.GROUND, facts(true, false, false, true, true, false, true)) == F);
        check(BirdLogic.next(song, R, facts(true, false, false, false, true, false, false)) == P);
        check(BirdLogic.next(song, R, facts(false, false, false, true, true, true, false)) == R);
        check(BirdLogic.next(song, X, facts(true, false, false, false, false, false, false)) == X);
        check(BirdLogic.next(song, X, facts(true, false, false, true, false, false, false)) == F);
        check(BirdLogic.next(song, P, facts(true, false, false, false, false, false, false)) == F);
        // A day in the life: never sings at night or in rain, sings by day.
        int sungByDay = 0;
        BirdLogic.State state = P;
        for (long t = 0; t < 24000; t += 10) {
            boolean awake = BirdLogic.awake(song, t, t > 3000 && t < 5000);
            state = BirdLogic.next(song, state, facts(awake, false, false, t % 60 == 0, true, t % 200 == 0, false));
            if (state == F) state = P;
            if (state == S) {
                check(awake);
                sungByDay++;
            }
            if (!awake) check(state == R);
        }
        check(sungByDay > 20);
        // Perch scoring.
        float leaves = BirdLogic.perchScore(song, BirdLogic.PerchKind.LEAVES, 4, 2, false, false);
        check(leaves > BirdLogic.perchScore(song, BirdLogic.PerchKind.LOG_TOP, 4, 2, false, false));
        check(leaves > BirdLogic.perchScore(song, BirdLogic.PerchKind.LEAVES, 12, 2, false, false));
        check(leaves > BirdLogic.perchScore(song, BirdLogic.PerchKind.LEAVES, 4, 9, false, false));
        check(leaves > BirdLogic.perchScore(song, BirdLogic.PerchKind.LEAVES, 4, 2, true, false));
        check(BirdLogic.perchScore(song, BirdLogic.PerchKind.LEAVES, 4, 2, true, false) >= 0f);
        check(BirdLogic.perchScore(song, BirdLogic.PerchKind.LEAVES, 4, 11, false, false) < 0f);
        check(BirdLogic.perchScore(song, BirdLogic.PerchKind.NONE, 4, 2, false, false) < 0f);
        check(BirdLogic.perchScore(song, BirdLogic.PerchKind.LOG_SIDE, 4, 2, false, false) < 0f);
        check(BirdLogic.perchScore(song, BirdLogic.PerchKind.LEAVES, 4, Double.NaN, false, false) < 0f);
        check(BirdLogic.perchScore(pecker, BirdLogic.PerchKind.LOG_SIDE, 4, 2, false, false) > 0f);
        check(BirdLogic.perchScore(pecker, BirdLogic.PerchKind.LOG_SIDE, 1, 2, false, false) < 0f);
        check(BirdLogic.perchScore(pecker, BirdLogic.PerchKind.LEAVES, 4, 2, false, false) < 0f);
        check(BirdLogic.perchScore(raven, BirdLogic.PerchKind.GROUND, 0, 2, false, true) > 0f);
        check(BirdLogic.perchScore(raven, BirdLogic.PerchKind.LEAVES, 6, 2, false, true) < 0f);
        check(BirdLogic.selectPerch(new float[]{-1f, 0.4f, 1.2f, 1.2f}, 4) == 2);
        check(BirdLogic.selectPerch(new float[]{-1f, -1f}, 2) == -1 && BirdLogic.selectPerch(new float[]{0.5f}, 0) == -1);
        // Timing stays inside the profile's intervals and is deterministic.
        for (int i = 0; i < 500; i++) {
            int delay = BirdLogic.callDelay(song, 42L + i, i);
            check(delay >= song.callMinTicks() && delay <= song.callMaxTicks() && delay == BirdLogic.callDelay(song, 42L + i, i));
            int stay = BirdLogic.perchDuration(song, 42L + i, i);
            check(stay >= song.perchMinTicks() && stay <= song.perchMaxTicks());
            float roll = BirdLogic.roll(i, i * 3L);
            check(roll >= 0f && roll < 1f);
        }
        // Population cap.
        check(BirdLogic.capAllows(song, 0) && BirdLogic.capAllows(song, song.localCap() - 1));
        check(!BirdLogic.capAllows(song, song.localCap()) && !BirdLogic.capAllows(song, -1));
        int cap = song.localCap(), culled = 0;
        for (int rank = 0; rank < cap + 3; rank++) if (BirdLogic.shouldCull(song, cap + 3, rank)) culled++;
        check(culled == 1 && BirdLogic.shouldCull(song, cap + 3, cap + 2) && !BirdLogic.shouldCull(song, cap + 3, cap));
        // Repeated checks shrink a crowd one at a time and stop exactly at the cap.
        int crowd = cap + 4, rounds = 0;
        while (true) {
            int gone = 0;
            for (int rank = 0; rank < crowd; rank++) if (BirdLogic.shouldCull(song, crowd, rank)) gone++;
            if (gone == 0) break;
            check(gone == 1);
            crowd -= gone;
            rounds++;
        }
        check(crowd == cap && rounds == 4);
        check(!BirdLogic.shouldCull(song, cap, cap - 1) && !BirdLogic.shouldCull(song, cap, cap + 5));
        // Profiles sanitise their input.
        BirdLogic.Profile odd = new BirdLogic.Profile("x", false, false, Double.NaN, 1, 0, 999, 1, 0, 999, 999, 7f, -3);
        check(odd.fleeDistance() == 0.0 && odd.callMinTicks() == 20 && odd.callMaxTicks() == 20 && odd.callPoseTicks() == 20);
        check(odd.homeRadius() == 24 && odd.localCap() == 32 && odd.groundChance() == 1f && odd.preferredHeight() == 0);
        moreBirds(song, pecker, owl, raven);
    }

    private static void moreBirds(BirdLogic.Profile song, BirdLogic.Profile pecker, BirdLogic.Profile owl,
                                  BirdLogic.Profile raven) {
        // Trunk-side perches: only trunk sides, only several blocks up, best near the preferred height and home.
        BirdLogic.PerchKind side = BirdLogic.PerchKind.LOG_SIDE;
        for (int h = 0; h < BirdLogic.MIN_CLING_HEIGHT; h++) check(BirdLogic.perchScore(pecker, side, h, 2, false, false) < 0f);
        for (int h = BirdLogic.MIN_CLING_HEIGHT; h <= 20; h++) check(BirdLogic.perchScore(pecker, side, h, 2, false, false) > 0f);
        check(BirdLogic.perchScore(pecker, BirdLogic.PerchKind.LOG_TOP, 6, 2, false, false) < 0f);
        check(BirdLogic.perchScore(pecker, BirdLogic.PerchKind.GROUND, 0, 2, false, false) < 0f);
        check(BirdLogic.perchScore(song, side, 5, 2, false, false) < 0f);
        float atPreferred = BirdLogic.perchScore(pecker, side, pecker.preferredHeight(), 2, false, false);
        check(atPreferred > BirdLogic.perchScore(pecker, side, pecker.preferredHeight() + 6, 2, false, false));
        check(atPreferred > BirdLogic.perchScore(pecker, side, pecker.preferredHeight(), 9, false, false));
        check(atPreferred > BirdLogic.perchScore(pecker, side, pecker.preferredHeight(), 2, true, false));
        check(BirdLogic.perchScore(pecker, side, 5, pecker.homeRadius() + 1, false, false) < 0f);
        // A remembered trunk loses to a fresh one right after use, so the bird really changes trees.
        float[] two = {BirdLogic.perchScore(pecker, side, 5, 1, true, false), BirdLogic.perchScore(pecker, side, 4, 8, false, false)};
        check(BirdLogic.selectPerch(two, 2) == 1);
        // Cling height: never on short trunks, otherwise several blocks up and below the top of the trunk.
        for (int trunk = -2; trunk < BirdLogic.MIN_TRUNK; trunk++) check(BirdLogic.clingHeight(trunk, 7L) == -1);
        boolean[] heights = new boolean[BirdLogic.MAX_CLING_HEIGHT + 1];
        for (int trunk = BirdLogic.MIN_TRUNK; trunk <= 40; trunk++) {
            for (long salt = -50; salt < 50; salt++) {
                int up = BirdLogic.clingHeight(trunk, salt);
                check(up >= BirdLogic.MIN_CLING_HEIGHT && up <= BirdLogic.MAX_CLING_HEIGHT && up <= Math.max(BirdLogic.MIN_CLING_HEIGHT, trunk - 1));
                check(up == BirdLogic.clingHeight(trunk, salt));
                if (trunk == 40) heights[up] = true;
            }
        }
        for (int h = BirdLogic.MIN_CLING_HEIGHT; h <= BirdLogic.MAX_CLING_HEIGHT; h++) check(heights[h]);
        check(BirdLogic.clingHeight(BirdLogic.MIN_TRUNK, 3L) == BirdLogic.MIN_CLING_HEIGHT);
        // The trunk sweep examines every column of the home square exactly once per cycle, for any seed.
        for (int radius : new int[] {2, 10, 12, 24}) {
            int area = (2 * radius + 1) * (2 * radius + 1), samples = 48, rounds = (area + samples - 1) / samples;
            for (long seed : new long[] {0L, 1L, -99L, 0x1234567890ABCDEFL}) {
                boolean[] seen = new boolean[area];
                int distinct = 0;
                for (long round = 5; round < 5 + rounds; round++) {
                    for (int i = 0; i < samples; i++) {
                        int index = BirdLogic.sweepIndex(seed, round, i, samples, radius);
                        check(index >= 0 && index < area);
                        if (!seen[index]) { seen[index] = true; distinct++; }
                    }
                }
                check(distinct == area);
            }
        }
        check(BirdLogic.sweepIndex(3L, 7L, 5, 48, 12) == BirdLogic.sweepIndex(3L, 7L, 5, 48, 12));
        check(BirdLogic.sweepIndex(3L, 7L, 5, 48, 12) != BirdLogic.sweepIndex(3L, 7L, 6, 48, 12));
        check(BirdLogic.perchScore(pecker, side, BirdLogic.clingHeight(BirdLogic.MIN_TRUNK, 3L), 0, false, false) > 0f);

        // Drum scheduling: bursts of DRUM_BURST rolls a few seconds apart, the long pause between bursts.
        for (long seed = 1; seed <= 40; seed++) {
            for (long n = 0; n < 60; n++) {
                int delay = BirdLogic.drumDelay(pecker, seed, n);
                check(delay == BirdLogic.drumDelay(pecker, seed, n) && delay == BirdLogic.nextCallDelay(pecker, seed, n));
                if (n % BirdLogic.DRUM_BURST == 0) {
                    check(delay >= pecker.callMinTicks() && delay <= pecker.callMaxTicks());
                } else {
                    check(delay >= BirdLogic.DRUM_GAP_MIN && delay <= BirdLogic.DRUM_GAP_MAX);
                    // The pose of one roll always ends before the next roll starts.
                    check(delay >= pecker.callPoseTicks());
                }
            }
        }
        check(BirdLogic.DRUM_GAP_MAX < pecker.callMinTicks());
        check(BirdLogic.nextCallDelay(song, 5L, 4L) == BirdLogic.callDelay(song, 5L, 4L));
        check(BirdLogic.nextCallDelay(owl, 5L, 4L) == BirdLogic.callDelay(owl, 5L, 4L));
        int bursts = 0, rolls = 0;
        for (long t = 0, n = 1, next = BirdLogic.drumDelay(pecker, 9L, 1); t < 24000; t++) {
            if (t < next) continue;
            rolls++;
            if (n % BirdLogic.DRUM_BURST == 0) bursts++;
            next = t + BirdLogic.drumDelay(pecker, 9L, ++n);
        }
        // Over one game day of uninterrupted drumming: a plausible number of bursts, three rolls each.
        check(bursts >= 24000 / (pecker.callMaxTicks() + 2 * BirdLogic.DRUM_GAP_MAX) - 1);
        check(bursts <= 24000 / (pecker.callMinTicks() + 2 * BirdLogic.DRUM_GAP_MIN) + 1);
        check(rolls >= bursts * BirdLogic.DRUM_BURST - 2 && rolls <= bursts * BirdLogic.DRUM_BURST + 2);
        // A drumming woodpecker goes back to plain clinging when the pose timer ends, and roosts at dusk.
        BirdLogic.State DR = BirdLogic.State.DRUMMING, PE = BirdLogic.State.PERCHED, RO = BirdLogic.State.ROOSTING;
        check(BirdLogic.next(pecker, DR, facts(true, false, false, false, true, false, false)) == DR);
        check(BirdLogic.next(pecker, DR, facts(true, false, false, true, true, false, false)) == PE);
        check(BirdLogic.next(pecker, DR, facts(false, false, false, false, true, false, false)) == RO);
        check(BirdLogic.next(pecker, RO, facts(false, false, false, false, true, true, false)) == RO);
        check(BirdLogic.next(pecker, DR, facts(true, true, false, false, true, false, false)) == BirdLogic.State.FLEEING);
        check(BirdLogic.fallbackPerchDuration(pecker) == BirdLogic.FALLBACK_PERCH_TICKS);
        check(BirdLogic.fallbackPerchDuration(pecker) < pecker.perchMinTicks());

        // Nocturnal schedule: the owl is up exactly between nightfall and first light, never in rain, and the
        // transition table turns that into roost by day, perch and hoot by night.
        for (long day = 0; day < 3; day++) {
            for (int t = 0; t < BirdLogic.DAY_LENGTH; t += 50) {
                boolean night = t >= BirdLogic.NIGHTFALL && t < BirdLogic.FIRST_LIGHT;
                check(BirdLogic.awake(owl, day * BirdLogic.DAY_LENGTH + t, false) == night);
                check(!BirdLogic.awake(owl, day * BirdLogic.DAY_LENGTH + t, true));
            }
        }
        check(BirdLogic.awake(owl, -6000, false) && !BirdLogic.awake(owl, -18000, false));
        check(BirdLogic.next(owl, BirdLogic.State.FLYING, facts(false, false, true, false, true, false, false)) == RO);
        check(BirdLogic.next(owl, RO, facts(false, false, false, true, true, true, false)) == RO);
        check(BirdLogic.next(owl, RO, facts(true, false, false, false, true, false, false)) == PE);
        check(BirdLogic.next(owl, PE, facts(true, false, false, false, true, true, false)) == BirdLogic.State.SINGING);
        check(BirdLogic.next(owl, BirdLogic.State.SINGING, facts(false, false, false, false, true, false, false)) == RO);
        check(BirdLogic.next(owl, PE, facts(false, false, false, false, true, true, false)) == RO);
        // The owl flees only at close range, and a roosting owl lets a player come closer still.
        check(!BirdLogic.fleeTriggered(owl, 3.5, false, PE) && BirdLogic.fleeTriggered(owl, 2.5, false, PE));
        check(!BirdLogic.fleeTriggered(owl, 2.0, false, RO) && BirdLogic.fleeTriggered(owl, 1.0, false, RO));
        check(owl.fleeDistance() < song.fleeDistance() && song.fleeDistance() < raven.fleeDistance());
        // Watching players: only the awake owl on its perch, only within the watch distance.
        check(BirdLogic.watches(owl, PE, 8.0, true) && BirdLogic.watches(owl, BirdLogic.State.SINGING, 11.9, true));
        check(BirdLogic.watches(owl, PE, BirdLogic.WATCH_DISTANCE, true) && !BirdLogic.watches(owl, PE, BirdLogic.WATCH_DISTANCE + 0.1, true));
        check(!BirdLogic.watches(owl, PE, 8.0, false) && !BirdLogic.watches(owl, RO, 8.0, true));
        check(!BirdLogic.watches(owl, BirdLogic.State.FLYING, 8.0, true) && !BirdLogic.watches(owl, BirdLogic.State.FLEEING, 2.0, true));
        check(!BirdLogic.watches(owl, PE, Double.NaN, true) && !BirdLogic.watches(owl, PE, -1.0, true));
        check(!BirdLogic.watches(song, PE, 3.0, true) && !BirdLogic.watches(raven, PE, 3.0, true));

        // Ground-walk schedule: only species with a ground share, only awake, about that share of the visits.
        int groundVisits = 0, visits = 4000;
        for (long n = 0; n < visits; n++) {
            check(!BirdLogic.wantsGround(song, 77L, n, true) && !BirdLogic.wantsGround(owl, 77L, n, true));
            check(!BirdLogic.wantsGround(raven, 77L, n, false));
            if (BirdLogic.wantsGround(raven, 77L, n, true)) groundVisits++;
        }
        check(Math.abs(groundVisits / (float) visits - raven.groundChance()) < 0.04f);
        for (long seed = 1; seed <= 30; seed++) {
            for (long n = 0; n < 40; n++) {
                int ground = BirdLogic.groundDuration(seed, n), stroll = BirdLogic.strollDelay(seed, n);
                check(ground >= BirdLogic.GROUND_MIN_TICKS && ground <= BirdLogic.GROUND_MAX_TICKS);
                check(stroll >= BirdLogic.STROLL_MIN_TICKS && stroll <= BirdLogic.STROLL_MAX_TICKS);
                check(ground == BirdLogic.groundDuration(seed, n) && stroll == BirdLogic.strollDelay(seed, n));
            }
        }
        // Every ground visit has room for several short walks.
        check(BirdLogic.GROUND_MIN_TICKS >= 2 * BirdLogic.STROLL_MAX_TICKS);
        BirdLogic.State GR = BirdLogic.State.GROUND, FL = BirdLogic.State.FLYING;
        check(BirdLogic.next(raven, FL, facts(true, false, true, false, true, false, false)) == PE);
        check(BirdLogic.next(raven, GR, facts(true, false, false, false, true, true, true)) == GR);
        check(BirdLogic.next(raven, GR, facts(false, false, false, false, true, false, true)) == FL);
        check(BirdLogic.next(raven, GR, facts(true, true, false, false, true, false, true)) == BirdLogic.State.FLEEING);
        check(BirdLogic.fleeTriggered(raven, 9.5, false, GR) && !BirdLogic.fleeTriggered(raven, 9.5, true, GR));
        check(BirdLogic.perchScore(raven, BirdLogic.PerchKind.GROUND, 0, 2, false, false) < 0f);
        check(BirdLogic.perchScore(raven, BirdLogic.PerchKind.LEAVES, 8, 2, false, false) > 0f);
        lowFlight(song, pecker, owl, raven);
        // Rarer species are capped lower than the songbird.
        check(pecker.localCap() <= 2 && owl.localCap() <= 2 && raven.localCap() <= 3 && song.localCap() > raven.localCap());
    }

    private static void lowFlight(BirdLogic.Profile song, BirdLogic.Profile pecker, BirdLogic.Profile owl,
                                  BirdLogic.Profile raven) {
        BirdLogic.PerchKind leaves = BirdLogic.PerchKind.LEAVES;
        // Bands: songbird low/mid, raven mid/high, owl mid/high; all start above the ground.
        BirdLogic.Band sb = BirdLogic.band(song), rb = BirdLogic.band(raven), ob = BirdLogic.band(owl);
        check(sb.low() >= 1 && sb.high() <= 8 && rb.low() > sb.low() && rb.high() > sb.high() && ob.high() >= rb.high());
        check(sb.contains(3) && !sb.contains(0) && sb.miss(sb.high() + 3) == 3 && sb.miss(sb.low()) == 0);
        // A low perch in the band beats the canopy top of the same tree for every awake non-clinging bird.
        for (BirdLogic.Profile p : new BirdLogic.Profile[] {song, owl, raven}) {
            BirdLogic.Band b = BirdLogic.band(p);
            int mid = (b.low() + b.high()) / 2;
            float low = BirdLogic.perchScoreLow(p, leaves, mid, 3, false, false, false, false);
            float canopyTop = BirdLogic.perchScoreLow(p, leaves, 14, 3, false, false, true, false);
            float canopyInBand = BirdLogic.perchScoreLow(p, leaves, mid, 3, false, false, true, false);
            check(low > canopyTop && low > canopyInBand && canopyTop >= 0f);
            // Inside the band is better than below or above it, and farther outside is worse.
            check(low > BirdLogic.perchScoreLow(p, leaves, b.high() + 2, 3, false, false, false, false));
            check(BirdLogic.perchScoreLow(p, leaves, b.high() + 2, 3, false, false, false, false)
                    > BirdLogic.perchScoreLow(p, leaves, b.high() + 5, 3, false, false, false, false));
            // The place just left still loses, so the bird moves on.
            check(low > BirdLogic.perchScoreLow(p, leaves, mid, 3, true, false, false, false));
            // Still unusable stays unusable.
            check(BirdLogic.perchScoreLow(p, BirdLogic.PerchKind.NONE, mid, 3, false, false, false, false) < 0f);
            check(BirdLogic.perchScoreLow(p, leaves, mid, p.homeRadius() + 3, false, false, false, false) < 0f);
        }
        // Fences, walls and raised rocks are low perches like a log top.
        check(BirdLogic.perchScoreLow(song, BirdLogic.PerchKind.POST, 2, 3, false, false, false, false)
                > BirdLogic.perchScoreLow(song, leaves, 14, 3, false, false, true, false));
        // The owl's day roost is the exception: asleep it prefers the canopy top.
        check(BirdLogic.perchScoreLow(owl, leaves, 10, 3, false, false, true, true)
                > BirdLogic.perchScoreLow(owl, leaves, 8, 3, false, false, false, true));
        check(BirdLogic.perchScoreLow(song, leaves, 12, 3, false, false, true, true)
                < BirdLogic.perchScoreLow(song, leaves, 3, 3, false, false, false, true));
        // Clinging and ground scores are unchanged.
        check(BirdLogic.perchScoreLow(pecker, BirdLogic.PerchKind.LOG_SIDE, 5, 2, false, false, false, false)
                == BirdLogic.perchScore(pecker, BirdLogic.PerchKind.LOG_SIDE, 5, 2, false, false));
        check(BirdLogic.perchScoreLow(raven, BirdLogic.PerchKind.GROUND, 0, 2, false, true, false, false)
                == BirdLogic.perchScore(raven, BirdLogic.PerchKind.GROUND, 0, 2, false, true));
        // Cruise base: level with the landing place, never lower than the clearance above the ground.
        check(Math.abs(BirdLogic.cruiseBase(68.0, 64.0) - 68.3) < 1e-9);
        check(BirdLogic.cruiseBase(64.0, 64.0) == 64.0 + BirdLogic.CRUISE_CLEARANCE);
        check(BirdLogic.cruiseBase(Double.NaN, 64.0) == 64.0 + BirdLogic.CRUISE_CLEARANCE);
        check(Math.abs(BirdLogic.cruiseBase(70.0, Double.NaN) - 70.3) < 1e-9);
        // Cruise rise: the smallest step that clears every sample, blocked beyond the limit or when one is blocked.
        check(BirdLogic.cruiseRise(new int[] {0, 0, 0}, 3) == 0);
        check(BirdLogic.cruiseRise(new int[] {0, 2, 1}, 3) == 2);
        check(BirdLogic.cruiseRise(new int[] {0, -1, 0}, 3) == -1);
        check(BirdLogic.cruiseRise(new int[] {0, BirdLogic.MAX_RISE + 1}, 2) == -1);
        check(BirdLogic.cruiseRise(new int[] {0, 9}, 1) == 0 && BirdLogic.cruiseRise(new int[0], 0) == 0);
        // Route fallback order: direct, then the side offsets in their fixed order, then over the canopy.
        boolean[] none = new boolean[BirdLogic.SIDE_OFFSETS.length];
        check(BirdLogic.chooseRoute(true, none) == BirdLogic.ROUTE_DIRECT);
        check(BirdLogic.chooseRoute(false, none) == BirdLogic.ROUTE_OVER_CANOPY);
        for (int i = 0; i < none.length; i++) {
            boolean[] sides = new boolean[none.length];
            for (int j = i; j < sides.length; j++) sides[j] = true;
            check(BirdLogic.chooseRoute(false, sides) == 1 + i);
            check(BirdLogic.chooseRoute(true, sides) == BirdLogic.ROUTE_DIRECT);
        }
        check(Math.abs(BirdLogic.SIDE_OFFSETS[0]) <= Math.abs(BirdLogic.SIDE_OFFSETS[BirdLogic.SIDE_OFFSETS.length - 1]));
        // Ground forays: songbirds only, awake only, about the foray share, a few seconds long.
        int forays = 0, visits = 4000;
        for (long n = 0; n < visits; n++) {
            check(!BirdLogic.wantsForage(song, 5L, n, false) && !BirdLogic.wantsForage(owl, 5L, n, true));
            check(!BirdLogic.wantsForage(pecker, 5L, n, true) && !BirdLogic.wantsForage(raven, 5L, n, true));
            if (BirdLogic.wantsForage(song, 5L, n, true)) forays++;
            int d = BirdLogic.forageDuration(5L, n);
            check(d >= BirdLogic.FORAGE_MIN_TICKS && d <= BirdLogic.FORAGE_MAX_TICKS && d < BirdLogic.GROUND_MIN_TICKS);
        }
        check(Math.abs(forays / (float) visits - BirdLogic.FORAGE_CHANCE) < 0.04f);
    }

    private static BirdLogic.Facts facts(boolean awake, boolean threatened, boolean arrived, boolean timer,
                                         boolean hasPerch, boolean callDue, boolean ground) {
        return new BirdLogic.Facts(awake, threatened, arrived, timer, hasPerch, callDue, ground);
    }

    private static void locomotion() {
        // Gaits follow action and urgency.
        check(Locomotion.groundGait(WildlifeAction.REST, 1f) == Locomotion.Gait.REST);
        check(Locomotion.groundGait(WildlifeAction.FLEE, 0.9f) == Locomotion.Gait.SPRINT);
        check(Locomotion.groundGait(WildlifeAction.FLEE, 0.1f) == Locomotion.Gait.TROT);
        check(Locomotion.groundGait(WildlifeAction.FORAGE, 0.3f) == Locomotion.Gait.WALK);
        check(Locomotion.groundGait(WildlifeAction.DRINK, 0.9f) == Locomotion.Gait.TROT);
        check(Locomotion.groundGait(WildlifeAction.IDLE, Float.NaN) == Locomotion.Gait.WALK);
        check(Locomotion.Gait.WALK.speed() < Locomotion.Gait.TROT.speed()
                && Locomotion.Gait.TROT.speed() < Locomotion.Gait.SPRINT.speed() && Locomotion.Gait.REST.speed() == 0.0);
        check(Locomotion.birdGait(1.0, 0.2, false) == Locomotion.Gait.HOP);
        check(Locomotion.birdGait(8.0, 3.0, false) == Locomotion.Gait.FLAP);
        check(Locomotion.birdGait(8.0, -2.0, false) == Locomotion.Gait.GLIDE);
        check(Locomotion.birdGait(1.0, 0.0, true) == Locomotion.Gait.FLAP);
        // Speed ramps without jumps or overshoot, up and down.
        double speed = 0.0, previous = 0.0;
        int ticksToTrot = 0;
        while (speed < Locomotion.Gait.TROT.speed()) {
            speed = Locomotion.approach(speed, Locomotion.Gait.TROT.speed(), Locomotion.ACCELERATION, Locomotion.BRAKING);
            check(speed - previous <= Locomotion.ACCELERATION + 1e-9 && speed <= Locomotion.Gait.TROT.speed());
            previous = speed;
            ticksToTrot++;
        }
        check(ticksToTrot >= 10 && ticksToTrot <= 40);
        while (speed > 0.0) {
            speed = Locomotion.approach(speed, 0.0, Locomotion.ACCELERATION, Locomotion.BRAKING);
            check(previous - speed <= Locomotion.BRAKING + 1e-9 && speed >= 0.0);
            previous = speed;
        }
        check(Locomotion.approach(Double.NaN, 1.0, 0.1, 0.1) == 0.1 && Locomotion.approach(1.0, 1.0, 0.1, 0.1) == 1.0);
        check(Locomotion.approach(0.5, 1.0, -1.0, -1.0) == 0.5);
        // Arrival eases down monotonically and never below the floor.
        double last = Double.MAX_VALUE;
        for (double d = 6.0; d >= 0.0; d -= 0.25) {
            double v = Locomotion.arrivalSpeed(d, Locomotion.ARRIVAL_RADIUS, 1.0, Locomotion.MIN_ARRIVAL_FACTOR);
            check(v <= last + 1e-9 && v >= Locomotion.MIN_ARRIVAL_FACTOR - 1e-9 && v <= 1.0);
            last = v;
        }
        check(Locomotion.arrivalSpeed(10, 3, 1.2, 0.5) == 1.2 && Locomotion.arrivalSpeed(Double.NaN, 3, 1.2, 0.5) == 1.2);
        check(Math.abs(Locomotion.arrivalSpeed(0, 3, 1.0, 0.45) - 0.45) < 1e-9);
        // Turning: limited step, shortest way round, converges, wraps.
        check(Locomotion.angleDifference(350f, 10f) == 20f && Locomotion.angleDifference(10f, 350f) == -20f);
        check(Math.abs(Locomotion.angleDifference(0f, 180f)) == 180f);
        check(Locomotion.turnToward(0f, 90f, 18f) == 18f && Locomotion.turnToward(0f, -90f, 18f) == -18f);
        check(Locomotion.turnToward(350f, 10f, 18f) == 368f && Locomotion.turnToward(0f, 5f, 18f) == 5f);
        Random random = new Random(3);
        for (int i = 0; i < 500; i++) {
            float yaw = random.nextFloat() * 720f - 360f, wanted = random.nextFloat() * 720f - 360f;
            int steps = 0;
            while (Math.abs(Locomotion.angleDifference(yaw, wanted)) > 0.01f && steps < 20) {
                float next = Locomotion.turnToward(yaw, wanted, Locomotion.MAX_TURN_DEGREES);
                check(Math.abs(next - yaw) <= Locomotion.MAX_TURN_DEGREES + 1e-3f);
                check(Math.abs(Locomotion.angleDifference(next, wanted)) <= Math.abs(Locomotion.angleDifference(yaw, wanted)) + 1e-3f);
                yaw = next;
                steps++;
            }
            check(steps <= 11);
        }
        check(Locomotion.turnSlowdown(0f) == 1.0 && Math.abs(Locomotion.turnSlowdown(90f) - 0.35) < 1e-9);
        check(Locomotion.turnSlowdown(-170f) == Locomotion.turnSlowdown(90f) && Locomotion.turnSlowdown(45f) > 0.35);
        // Look-ahead: far away it is the next node; close by it leans toward the following node, at most half way.
        double[] xs = {5.5, 5.5, 9.5}, zs = {0.5, 4.5, 4.5};
        double[] far = Locomotion.lookAhead(0.5, 0.5, xs, zs, 0, 3, 1.5, true);
        check(far[0] == 5.5 && far[1] == 0.5);
        double[] close = Locomotion.lookAhead(5.0, 0.5, xs, zs, 0, 3, 1.5, true);
        check(close[0] == 5.5 && close[1] > 0.5 && close[1] <= 2.5);
        double[] at = Locomotion.lookAhead(5.5, 0.5, xs, zs, 0, 3, 1.5, true);
        check(Math.abs(at[1] - 2.5) < 1e-9);
        check(Locomotion.lookAhead(5.0, 0.5, xs, zs, 0, 3, 1.5, false)[1] == 0.5);
        check(Locomotion.lookAhead(5.0, 4.0, xs, zs, 2, 3, 1.5, true)[0] == 9.5);
        check(Locomotion.lookAhead(0, 0, xs, zs, 3, 3, 1.5, true) == null && Locomotion.lookAhead(0, 0, xs, zs, -1, 3, 1.5, true) == null);
        // Group vector: pull when far from the herd, push when crowded, nothing when comfortable, bounded length.
        double[] hx = {10, 12, 11, 9}, hz = {0, 1, -1, 0};
        double[] pull = Locomotion.groupVector(-10, 0, hx, hz, 4, 6, 1.5);
        check(pull[0] > 0.5 && Math.abs(pull[1]) < 0.1);
        double[] calm = Locomotion.groupVector(10.5, 3.0, hx, hz, 4, 6, 1.5);
        check(calm[0] == 0 && calm[1] == 0);
        double[] push = Locomotion.groupVector(10.4, 0, hx, hz, 4, 6, 1.5);
        check(push[0] > 0);
        check(Locomotion.groupVector(0, 0, hx, hz, 0, 6, 1.5)[0] == 0);
        for (int i = 0; i < 300; i++) {
            double[] v = Locomotion.groupVector(random.nextDouble() * 60 - 30, random.nextDouble() * 60 - 30, hx, hz, 4, 6, 1.5);
            check(Math.sqrt(v[0] * v[0] + v[1] * v[1]) <= 1.0 + 1e-9);
        }
        // Smoothing never touches a vanilla-driven fight, mounts, leashed, baby or AI-less mobs.
        check(Locomotion.smoothing(true, false, false, false) == Locomotion.Smoothing.FULL);
        check(Locomotion.smoothing(true, true, false, false) == Locomotion.Smoothing.OFF);
        check(Locomotion.smoothing(true, true, true, false) == Locomotion.Smoothing.COMBAT);
        check(Locomotion.smoothing(true, false, true, true) == Locomotion.Smoothing.OFF);
        check(Locomotion.smoothing(false, false, true, false) == Locomotion.Smoothing.OFF);
        check(Locomotion.COMBAT_TURN_DEGREES > Locomotion.MAX_TURN_DEGREES);
        // Tiers with hysteresis: no flicker at a border, correct at the extremes, unknown distance is FAR.
        check(Locomotion.tier(null, 5) == Locomotion.Tier.ACTIVE && Locomotion.tier(null, 30) == Locomotion.Tier.NEAR);
        check(Locomotion.tier(null, 100) == Locomotion.Tier.FAR && Locomotion.tier(Locomotion.Tier.ACTIVE, Double.NaN) == Locomotion.Tier.FAR);
        check(Locomotion.tier(Locomotion.Tier.ACTIVE, 18) == Locomotion.Tier.ACTIVE && Locomotion.tier(Locomotion.Tier.NEAR, 18) == Locomotion.Tier.NEAR);
        check(Locomotion.tier(Locomotion.Tier.ACTIVE, 21) == Locomotion.Tier.NEAR);
        check(Locomotion.tier(Locomotion.Tier.NEAR, 50) == Locomotion.Tier.NEAR && Locomotion.tier(Locomotion.Tier.FAR, 50) == Locomotion.Tier.FAR);
        Locomotion.Tier tier = Locomotion.Tier.NEAR;
        int changes = 0;
        for (int i = 0; i < 400; i++) {
            Locomotion.Tier next = Locomotion.tier(tier, 16.0 + (i % 2 == 0 ? 1.5 : -1.5));
            if (next != tier) changes++;
            tier = next;
        }
        check(changes <= 1);
        check(Locomotion.Tier.ACTIVE.decisionInterval() < Locomotion.Tier.NEAR.decisionInterval()
                && Locomotion.Tier.NEAR.decisionInterval() < Locomotion.Tier.FAR.decisionInterval());
        check(Locomotion.Tier.ACTIVE.steeringInterval() == 1);
        // Idle scheduler: deterministic, varied, mostly calm, never the same glance twice running.
        int[] counts = new int[Locomotion.IdleAct.values().length];
        for (long slot = 0; slot < 2000; slot++) {
            Locomotion.IdleAct act = Locomotion.idleAct(77L, slot);
            check(act == Locomotion.idleAct(77L, slot));
            counts[act.ordinal()]++;
        }
        for (int c : counts) check(c > 0);
        check(counts[Locomotion.IdleAct.STAND.ordinal()] > 700);
        check(Locomotion.idleSlot(0, 1) != Locomotion.idleSlot(600, 1) && Locomotion.idleSlot(120, 5) == Locomotion.idleSlot(121, 5));
        // Sway: bounded, smooth from tick to tick, individual.
        double maxStep = 0, maxAbs = 0;
        for (long t = 0; t < 2000; t++) {
            double a = Locomotion.sway(9L, t, 0.25), b = Locomotion.sway(9L, t + 1, 0.25);
            maxStep = Math.max(maxStep, Math.abs(b - a));
            maxAbs = Math.max(maxAbs, Math.abs(a));
        }
        check(maxAbs <= 0.25 + 1e-9 && maxAbs > 0.2 && maxStep < 0.06);
        check(Locomotion.sway(9L, 100, 0.25) != Locomotion.sway(10L, 100, 0.25) && Locomotion.sway(9L, 5, -1) == 0.0);
    }

    private static void budgetAndNoise() {
        PathBudget budget = new PathBudget(3);
        int granted = 0;
        for (int id = 0; id < 40; id++) if (budget.tryAcquire(100, id * PathBudget.STAGGER, false)) granted++;
        check(granted == 3 && budget.granted() == 3 && budget.refused() == 37);
        check(budget.tryAcquire(101, 3, false) && !budget.tryAcquire(101, 4, false));
        // Off-slot callers wait without counting as refused; urgent callers skip the stagger but not the cap.
        PathBudget urgent = new PathBudget(2);
        check(!urgent.tryAcquire(0, 1, false) && urgent.refused() == 0);
        check(urgent.tryAcquire(0, 1, true) && urgent.tryAcquire(0, 2, true) && !urgent.tryAcquire(0, 3, true));
        // Over time every caller gets its turn.
        PathBudget fair = new PathBudget(2);
        boolean[] served = new boolean[16];
        for (long t = 0; t < 64; t++) for (int id = 0; id < 16; id++) if (!served[id] && fair.tryAcquire(t, id, false)) served[id] = true;
        for (boolean b : served) check(b);
        check(!PathBudget.starved(PathBudget.MAX_STARVED_TRIES - 1) && PathBudget.starved(PathBudget.MAX_STARVED_TRIES));
        check(new PathBudget(-5).perTick() == 1 && new PathBudget(999).perTick() == 64);

        NoiseBuffer noise = new NoiseBuffer();
        java.util.UUID who = new java.util.UUID(1, 2);
        check(noise.loudestAt(0, 64, 0, 0) == null);
        noise.post(new NoiseBuffer.Noise(0, 64, 0, 16f, NoiseBuffer.Source.BLOCK_BREAK, who, 100));
        noise.post(new NoiseBuffer.Noise(30, 64, 0, 16f, NoiseBuffer.Source.PLAYER_SPRINT, who, 100));
        check(noise.size(100) == 2);
        check(noise.loudestAt(4, 64, 0, 110).source() == NoiseBuffer.Source.BLOCK_BREAK);
        check(noise.loudestAt(26, 64, 0, 110).source() == NoiseBuffer.Source.PLAYER_SPRINT);
        check(noise.loudestAt(15, 64, 0, 110).x() == 30.0 || noise.loudestAt(15, 64, 0, 110).x() == 0.0);
        check(noise.loudestAt(200, 64, 0, 110) == null);
        // Merge: same kind close by refreshes one entry and keeps the larger range; another kind stays separate.
        noise.post(new NoiseBuffer.Noise(1, 64, 1, 8f, NoiseBuffer.Source.BLOCK_BREAK, who, 150));
        check(noise.size(150) == 2 && noise.merged() == 1);
        NoiseBuffer.Noise merged = noise.loudestAt(1, 64, 1, 150);
        check(merged.range() == 16f && merged.time() == 150 && merged.x() == 1.0);
        noise.post(new NoiseBuffer.Noise(1, 64, 1, 8f, NoiseBuffer.Source.EXTERNAL, null, 150));
        check(noise.size(150) == 3);
        // Expiry, also when the clock runs backwards.
        check(noise.size(150 + NoiseBuffer.LIFETIME_TICKS + 1) == 0 && noise.loudestAt(1, 64, 1, 400) == null);
        check(noise.size(10) == 0);
        // Capacity: never more than CAPACITY entries, the oldest make room.
        NoiseBuffer full = new NoiseBuffer();
        for (int i = 0; i < NoiseBuffer.CAPACITY * 3; i++) {
            full.post(new NoiseBuffer.Noise(i * 10, 64, 0, 12f, NoiseBuffer.Source.BLOCK_BREAK, null, 1000 + i));
            check(full.size(1000 + i) <= NoiseBuffer.CAPACITY);
        }
        check(full.size(1000 + NoiseBuffer.CAPACITY * 3) == NoiseBuffer.CAPACITY);
        check(full.loudestAt((NoiseBuffer.CAPACITY * 3 - 1) * 10, 64, 0, 1100) != null && full.loudestAt(0, 64, 0, 1100) == null);
        // Invalid input is ignored or sanitised.
        NoiseBuffer odd = new NoiseBuffer();
        odd.post(null);
        odd.post(new NoiseBuffer.Noise(Double.NaN, 0, 0, 10f, NoiseBuffer.Source.BLOCK_BREAK, null, 0));
        odd.post(new NoiseBuffer.Noise(0, 0, 0, Float.NaN, NoiseBuffer.Source.BLOCK_BREAK, null, 0));
        odd.post(new NoiseBuffer.Noise(0, 0, 0, -4f, null, null, 0));
        check(odd.size(0) == 0 && odd.posted() == 0);
        check(new NoiseBuffer.Noise(0, 0, 0, 1e9f, null, null, 0).range() == NoiseBuffer.MAX_RANGE);
        check(new NoiseBuffer.Noise(0, 0, 0, 5f, null, null, 0).source() == NoiseBuffer.Source.EXTERNAL);
        NoiseBuffer.Noise n = new NoiseBuffer.Noise(0, 0, 0, 10f, NoiseBuffer.Source.EXTERNAL, null, 0);
        check(n.loudnessAt(0, 0, 0) == 1f && n.loudnessAt(10, 0, 0) == 0f && Math.abs(n.loudnessAt(5, 0, 0) - 0.5f) < 1e-6f);
        full.clear();
        check(full.size(1100) == 0);

        java.util.Properties props = new java.util.Properties();
        check(ConfigLogic.monster(props, ConfigLogic.ZOMBIE) && ConfigLogic.monster(null, ConfigLogic.SKELETON));
        props.setProperty(ConfigLogic.ZOMBIE, " OFF ");
        check(!ConfigLogic.monster(props, ConfigLogic.ZOMBIE) && ConfigLogic.monster(props, ConfigLogic.SKELETON));
        props.setProperty(ConfigLogic.MONSTERS, "false");
        check(!ConfigLogic.monster(props, ConfigLogic.SKELETON));
        props.setProperty(ConfigLogic.MONSTERS, "banana");
        props.setProperty(ConfigLogic.SKELETON, "");
        check(ConfigLogic.monster(props, ConfigLogic.SKELETON) && !ConfigLogic.monster(props, ConfigLogic.ZOMBIE));
        check(ConfigLogic.flag("1", false) && !ConfigLogic.flag("no", true) && ConfigLogic.flag(null, true));
        java.util.Properties written = new java.util.Properties();
        try {
            written.load(new java.io.StringReader(ConfigLogic.defaults()));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        check(written.size() == 43 && ConfigLogic.monster(written, ConfigLogic.ROAM) && ConfigLogic.monster(written, ConfigLogic.ZOMBIE) && ConfigLogic.monster(written, ConfigLogic.SKELETON));
        // Hearing switch: on by default (also when the key is missing in an older file), off with the master switch.
        check(ConfigLogic.monster(written, ConfigLogic.HEARING) && ConfigLogic.monster(new java.util.Properties(), ConfigLogic.HEARING));
        written.setProperty(ConfigLogic.HEARING, "false");
        check(!ConfigLogic.monster(written, ConfigLogic.HEARING) && ConfigLogic.monster(written, ConfigLogic.ZOMBIE));
        written.setProperty(ConfigLogic.HEARING, "true");
        written.setProperty(ConfigLogic.MONSTERS, "false");
        check(!ConfigLogic.monster(written, ConfigLogic.HEARING));
        // Newer-than filter and snapshot of the noise buffer.
        NoiseBuffer timed = new NoiseBuffer();
        timed.post(new NoiseBuffer.Noise(0, 64, 0, 16f, NoiseBuffer.Source.EXTERNAL, null, 100));
        timed.post(new NoiseBuffer.Noise(20, 64, 0, 16f, NoiseBuffer.Source.EXTERNAL, null, 130));
        check(timed.loudestAt(1, 64, 0, 140, Long.MIN_VALUE).x() == 0.0 && timed.loudestAt(1, 64, 0, 140, 99).x() == 0.0);
        check(timed.loudestAt(1, 64, 0, 140, 100) == null && timed.loudestAt(8, 64, 0, 140, 100).x() == 20.0);
        check(timed.loudestAt(8, 64, 0, 140, 130) == null);
        timed.post(new NoiseBuffer.Noise(1, 64, 0, 12f, NoiseBuffer.Source.EXTERNAL, null, 150)); // refreshes the first
        check(timed.loudestAt(1, 64, 0, 150, 100).time() == 150 && timed.size(150) == 2);
        java.util.List<NoiseBuffer.Noise> listed = timed.snapshot(150);
        check(listed.size() == 2 && listed.get(0).time() == 150 && listed.get(1).time() == 130);
        check(timed.snapshot(150 + NoiseBuffer.LIFETIME_TICKS + 1).isEmpty());
    }

    private static void monsters() {
        // Spread slots: alone straight on; a group fans out symmetrically with distinct angles.
        check(MonsterLogic.spreadAngle(0, 1) == 0f && MonsterLogic.spreadAngle(5, 1) == 0f);
        for (int count = 2; count <= MonsterLogic.MAX_SLOTS; count++) {
            java.util.Set<Float> angles = new java.util.HashSet<>();
            float sum = 0f;
            for (int rank = 0; rank < count; rank++) {
                float a = MonsterLogic.spreadAngle(rank, count);
                check(a >= -180f && a <= 180f && a == MonsterLogic.spreadAngle(rank, count));
                angles.add(a);
                sum += a;
            }
            check(angles.size() == count);
            if (count % 2 == 1) check(Math.abs(sum) < 1e-3f);
        }
        check(MonsterLogic.spreadAngle(0, 4) == 0f && MonsterLogic.spreadAngle(1, 4) == -MonsterLogic.spreadAngle(2, 4));
        check(MonsterLogic.spreadAngle(40, 99) == MonsterLogic.spreadAngle(40 % MonsterLogic.MAX_SLOTS, MonsterLogic.MAX_SLOTS));
        // Approach point: the target itself when far or for slot 0; near, a point close to the target, never
        // farther from it than the pursuer already is.
        double[] straight = MonsterLogic.approachPoint(20, 0, 0, 0, 120f);
        check(straight[0] == 0 && straight[1] == 0);
        check(MonsterLogic.approachPoint(5, 0, 0, 0, 0f)[0] == 0);
        Random random = new Random(11);
        for (int i = 0; i < 2000; i++) {
            double px = random.nextDouble() * 24 - 12, pz = random.nextDouble() * 24 - 12;
            float slot = MonsterLogic.spreadAngle(random.nextInt(6), 2 + random.nextInt(5));
            double[] point = MonsterLogic.approachPoint(px, pz, 1, -2, slot);
            double fromTarget = Math.hypot(point[0] - 1, point[1] + 2), pursuer = Math.hypot(px - 1, pz + 2);
            check(fromTarget <= MonsterLogic.SPREAD_RADIUS + 1e-9 && fromTarget <= pursuer + 1e-9);
        }
        double[] left = MonsterLogic.approachPoint(4, 0, 0, 0, 60f), right = MonsterLogic.approachPoint(4, 0, 0, 0, -60f);
        check(Math.abs(left[0] - right[0]) < 1e-9 && Math.abs(left[1] + right[1]) < 1e-9 && Math.abs(left[1]) > 0.5);
        // Interest.
        check(!MonsterLogic.lostInterest(100, 100) && !MonsterLogic.lostInterest(100 + MonsterLogic.INTEREST_TICKS, 100));
        check(MonsterLogic.lostInterest(101 + MonsterLogic.INTEREST_TICKS, 100) && MonsterLogic.lostInterest(50, 100));
        // Distance band with a dead zone.
        MonsterLogic.BandMove H = MonsterLogic.BandMove.HOLD, A = MonsterLogic.BandMove.ADVANCE, B = MonsterLogic.BandMove.RETREAT;
        check(MonsterLogic.band(H, 3, 7, 12) == B && MonsterLogic.band(H, 20, 7, 12) == A && MonsterLogic.band(H, 9, 7, 12) == H);
        check(MonsterLogic.band(B, 7.5, 7, 12) == B && MonsterLogic.band(H, 7.5, 7, 12) == H && MonsterLogic.band(B, 8.5, 7, 12) == H);
        check(MonsterLogic.band(A, 11.5, 7, 12) == A && MonsterLogic.band(A, 10.5, 7, 12) == H);
        check(MonsterLogic.band(A, Double.NaN, 7, 12) == H);
        MonsterLogic.BandMove move = H;
        int flips = 0;
        for (int i = 0; i < 200; i++) {
            MonsterLogic.BandMove next = MonsterLogic.band(move, 7.0 + (i % 2 == 0 ? 0.3 : -0.3), 7, 12);
            if (next != move) flips++;
            move = next;
        }
        check(flips <= 1);
        // Strafe side: only +1/-1, both occur, stable for a while.
        int plus = 0, changes = 0, lastSide = 0;
        for (long t = 0; t < 4000; t++) {
            int side = MonsterLogic.strafeSide(1234L, t);
            check(side == 1 || side == -1);
            if (side == 1) plus++;
            if (lastSide != 0 && side != lastSide) changes++;
            lastSide = side;
        }
        check(plus > 1000 && plus < 3000 && changes >= 20 && changes <= 4000 / 60 + 1);
    }

    private static void herdAndDeer() {
        check(HerdLogic.centroid(new double[0], new double[0], 0) == null);
        double[] c = HerdLogic.centroid(new double[]{0, 4, 2, 2, 100}, new double[]{0, 0, 2, -2, 100}, 5);
        check(c[0] == 2.0 && c[1] == 0.0);
        check(HerdLogic.shouldRegroup(10, 0, 7, 0.5f, 3) && !HerdLogic.shouldRegroup(3, 0, 7, 0.5f, 3));
        check(!HerdLogic.shouldRegroup(100, 0, 7, 0.5f, 0) && !HerdLogic.shouldRegroup(100, 0, 0, 0.5f, 2));
        check(HerdLogic.shouldRegroup(5, 0, 7, 1f, 2) && !HerdLogic.shouldRegroup(5, 0, 7, 0f, 2));
        // The deer profile through the unchanged selector: grazes when hungry, flees when threatened, rests when tired.
        SpeciesProfile deer = SpeciesProfile.deer();
        MemoryStore memory = new MemoryStore();
        Spot grass = new Spot(3, 64, 0);
        PerceptionSnapshot meadow = new PerceptionSnapshot(0, 64, 0, 0f, grass, WATER, true);
        Decision graze = new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0.8f, 0.1f, 0.1f, 0f), meadow, memory, Status.RUNNING);
        check(graze.action() == WildlifeAction.FORAGE && grass.equals(graze.target()));
        PerceptionSnapshot stalked = new PerceptionSnapshot(0, 64, 0, 0.8f, grass, WATER, true);
        check(new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0.8f, 0.1f, 0.1f, 0f), stalked, memory, Status.RUNNING).action() == WildlifeAction.FLEE);
        check(new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0.05f, 0.05f, 0.8f, 0f), meadow, memory, Status.RUNNING).action() == WildlifeAction.REST);
        check(new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0.1f, 0.9f, 0.1f, 0f), meadow, memory, Status.RUNNING).action() == WildlifeAction.DRINK);
        check(new UtilitySelector(deer, Personality.NEUTRAL).decide(0, Needs.CALM, meadow, memory, Status.RUNNING).action() == WildlifeAction.IDLE);
        // A deer startles at a milder threat than a wolf of the same character.
        PerceptionSnapshot uneasy = new PerceptionSnapshot(0, 64, 0, 0.3f, null, null, true);
        Needs fed = new Needs(0.05f, 0.05f, 0.05f, 0f);
        check(new UtilitySelector(deer, Personality.NEUTRAL).decide(0, fed, uneasy, memory, Status.RUNNING).action() == WildlifeAction.FLEE);
        check(deer.fleePreference() > WOLF.fleePreference() && deer.hungerRate() > WOLF.hungerRate());
    }

    private static void hearing() {
        // Walls: a one-block wall on the line counts once however finely it is sampled; open air counts nothing.
        MonsterLogic.Solid wall = (x, y, z) -> x == 10;
        check(MonsterLogic.solidBlocksBetween(13.5, 1, 3.5, 6.5, 1.7, 3.5, wall) == 1);
        check(MonsterLogic.solidBlocksBetween(6.5, 1.7, 3.5, 13.5, 1, 3.5, wall) == 1);
        check(MonsterLogic.solidBlocksBetween(13.5, 1, 3.5, 11.5, 1, 9.5, wall) == 0);
        check(MonsterLogic.solidBlocksBetween(0, 0, 0, 0, 0, 0, wall) == 0 && MonsterLogic.solidBlocksBetween(0, 0, 0, 30, 0, 0, null) == 0);
        MonsterLogic.Solid thick = (x, y, z) -> x >= 8 && x <= 10;
        check(MonsterLogic.solidBlocksBetween(13.5, 1, 3.5, 6.5, 1, 3.5, thick) == 3);
        // Everything solid: capped, and never more than MAX_RAY_SAMPLES probes however long the line is.
        int[] probes = {0};
        MonsterLogic.Solid rock = (x, y, z) -> {
            probes[0]++;
            return true;
        };
        check(MonsterLogic.solidBlocksBetween(0, 0, 0, 40, 3, 9, rock) == MonsterLogic.MAX_WALL_BLOCKS);
        check(probes[0] == MonsterLogic.MAX_WALL_BLOCKS);
        Random random = new Random(21);
        for (int i = 0; i < 500; i++) {
            probes[0] = 0;
            MonsterLogic.Solid none = (x, y, z) -> {
                probes[0]++;
                return false;
            };
            int n = MonsterLogic.solidBlocksBetween(random.nextDouble() * 96 - 48, random.nextDouble() * 20, random.nextDouble() * 96 - 48,
                    random.nextDouble() * 96 - 48, random.nextDouble() * 20, random.nextDouble() * 96 - 48, none);
            check(n == 0 && probes[0] <= MonsterLogic.MAX_RAY_SAMPLES);
        }
        check(MonsterLogic.solidBlocksBetween(0, 0, 0, Double.NaN, 0, 0, rock) == 0);
        // Loudness: same as the buffer's own fall-off without walls, a little less range per wall block.
        NoiseBuffer.Noise n12 = new NoiseBuffer.Noise(0, 0, 0, 12f, NoiseBuffer.Source.EXTERNAL, null, 0);
        check(Math.abs(MonsterLogic.heardLoudness(12f, 6, 0) - n12.loudnessAt(6, 0, 0)) < 1e-6f);
        check(MonsterLogic.muffledRange(12f, 1) == 12f - MonsterLogic.WALL_ATTENUATION && MonsterLogic.muffledRange(12f, -3) == 12f);
        check(MonsterLogic.muffledRange(3f, 99) == 0f && MonsterLogic.muffledRange(Float.NaN, 0) == 0f);
        check(MonsterLogic.muffledRange(30f, 99) == 30f - MonsterLogic.MAX_WALL_BLOCKS * MonsterLogic.WALL_ATTENUATION);
        check(MonsterLogic.heardLoudness(12f, 7, 1) < MonsterLogic.heardLoudness(12f, 7, 0) && MonsterLogic.heardLoudness(12f, 7, 1) > 0f);
        check(MonsterLogic.heardLoudness(12f, 12, 0) == 0f && MonsterLogic.heardLoudness(12f, Double.NaN, 0) == 0f
                && MonsterLogic.heardLoudness(0f, 0, 0) == 0f && MonsterLogic.heardLoudness(12f, -1, 0) == 1f);
        // The server test case: range 12 behind a one-block wall, 7 blocks away, is clearly audible.
        check(MonsterLogic.audible(MonsterLogic.heardLoudness(12f, 7.0, 1)));
        // Normal speech through the voice bridge (-30 dBFS: loudness 20/35). With the bridge's old max_range 16 the
        // range was 10.86 blocks: heard up to 9.2 blocks in the open, 8.4 behind a one-block wall. With the
        // default 24 the range is 15.43 blocks: heard up to 13.1 blocks in the open, 12.2 behind a one-block wall.
        float oldSpeech = 4f + 12f * 20f / 35f;
        check(MonsterLogic.audible(MonsterLogic.heardLoudness(oldSpeech, 9.2, 0)) && !MonsterLogic.audible(MonsterLogic.heardLoudness(oldSpeech, 9.3, 0)));
        check(MonsterLogic.audible(MonsterLogic.heardLoudness(oldSpeech, 8.3, 1)) && !MonsterLogic.audible(MonsterLogic.heardLoudness(oldSpeech, 8.5, 1)));
        float speech = 4f + 20f * 20f / 35f;
        check(MonsterLogic.audible(MonsterLogic.heardLoudness(speech, 13.1, 0)) && !MonsterLogic.audible(MonsterLogic.heardLoudness(speech, 13.2, 0)));
        check(MonsterLogic.audible(MonsterLogic.heardLoudness(speech, 12.2, 1)) && !MonsterLogic.audible(MonsterLogic.heardLoudness(speech, 12.4, 1)));
        check(MonsterLogic.audible(MonsterLogic.HEARING_MIN_LOUDNESS) && !MonsterLogic.audible(MonsterLogic.HEARING_MIN_LOUDNESS - 0.01f));
        // The quietest voice (min_range 4) still reaches a monster 3 blocks away behind a one-block wall? No: 3 blocks of
        // range are left, so only up to 2.5 blocks. Documented, not hidden.
        check(!MonsterLogic.audible(MonsterLogic.heardLoudness(4f, 3.0, 1)) && MonsterLogic.audible(MonsterLogic.heardLoudness(4f, 2.5, 1)));

        // Approach candidates: a bounded fixed set of distinct points on two rings.
        java.util.Set<String> points = new java.util.HashSet<>();
        for (int i = 0; i < MonsterLogic.APPROACH_CANDIDATES; i++) {
            double[] o = MonsterLogic.approachOffset(i);
            double r = Math.sqrt(o[0] * o[0] + o[1] * o[1]);
            check(Math.abs(r - (i < 8 ? 2.0 : 4.0)) < 1e-9);
            points.add(Math.round(o[0] * 100) + ":" + Math.round(o[1] * 100));
            double[] again = MonsterLogic.approachOffset(i + MonsterLogic.APPROACH_CANDIDATES);
            check(again[0] == o[0] && again[1] == o[1]);
        }
        check(points.size() == MonsterLogic.APPROACH_CANDIDATES);
        for (int step = 0; step < 8; step++) {
            double[] a = MonsterLogic.searchOffset(77L, step), b = MonsterLogic.searchOffset(77L, step + 1);
            check(Math.abs(Math.sqrt(a[0] * a[0] + a[1] * a[1]) - MonsterLogic.SEARCH_STEP) < 1e-9);
            check(Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) > 1.0);
        }
        for (long t = 0; t < 200; t++) {
            float yaw = MonsterLogic.lookAroundDegrees(-12345L, t);
            check(yaw >= 0f && yaw < 360f);
        }

        // Roaming: headings swing but stay individual and bounded, pauses stay in their bounds, a blocked way
        // turns a quarter, companions bend the direction, and far from home the way home wins.
        for (int i = 0; i < 500; i++) {
            long seed = random.nextLong();
            int leg = random.nextInt(1000);
            float heading = MonsterLogic.roamHeading(seed, leg, 0);
            check(heading >= 0f && heading < 360f && heading == MonsterLogic.roamHeading(seed, leg, 0));
            float base = Math.floorMod(seed, 360L);
            check(Math.abs(Locomotion.angleDifference(base, heading)) <= 60.5f);
            check(Math.abs(Math.abs(Locomotion.angleDifference(heading, MonsterLogic.roamHeading(seed, leg, 1))) - 90f) < 0.01f);
            int pause = MonsterLogic.roamPause(seed, leg);
            check(pause >= MonsterLogic.ROAM_PAUSE_MIN_TICKS && pause <= MonsterLogic.ROAM_PAUSE_MAX_TICKS);
            double[] dir = MonsterLogic.roamDirection(heading, random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1,
                    random.nextDouble() * 80 - 40, random.nextDouble() * 80 - 40);
            check(Math.abs(Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1]) - 1.0) < 1e-6);
        }
        java.util.Set<Integer> pauses = new java.util.HashSet<>();
        for (int leg = 0; leg < 40; leg++) pauses.add(MonsterLogic.roamPause(99L, leg));
        check(pauses.size() > 10);
        double[] plain = MonsterLogic.roamDirection(0f, 0, 0, 0, 0);
        check(Math.abs(plain[0] - 1.0) < 1e-9 && Math.abs(plain[1]) < 1e-9);
        double[] pulled = MonsterLogic.roamDirection(0f, 0, 1, 0, 0);
        check(pulled[1] > 0.7 && pulled[0] > 0.0);
        double[] nan = MonsterLogic.roamDirection(0f, Double.NaN, 0, 0, 0);
        check(nan[0] == plain[0] && nan[1] == plain[1]);
        double[] homeward = MonsterLogic.roamDirection(0f, 0, 1, -(MonsterLogic.ROAM_HOME_RADIUS + 1), 0);
        check(Math.abs(homeward[0] + 1.0) < 1e-9 && Math.abs(homeward[1]) < 1e-9);
        double[] nearHome = MonsterLogic.roamDirection(0f, 0, 0, -(MonsterLogic.ROAM_HOME_RADIUS - 1), 0);
        check(nearHome[0] > 0.99);

        // State machine: idle -> turn -> investigate -> search -> idle.
        MonsterLogic.Hearing h = new MonsterLogic.Hearing();
        check(h.phase() == MonsterLogic.Hearing.Phase.IDLE && h.update(0, 100) == MonsterLogic.Hearing.Phase.IDLE && !h.fromNoise());
        check(h.hear(10, 64, 0, 1000, 1000) && h.phase() == MonsterLogic.Hearing.Phase.TURN && h.fromNoise());
        check(!h.hear(50, 64, 0, 1000, 1001) && !h.hear(50, 64, 0, 900, 1001) && h.x() == 10.0);
        check(!h.hear(Double.NaN, 64, 0, 2000, 1001) && h.lastNoiseTime() == 1000);
        check(h.update(1000 + MonsterLogic.TURN_TICKS - 1, 10) == MonsterLogic.Hearing.Phase.TURN);
        check(h.update(1000 + MonsterLogic.TURN_TICKS, 10) == MonsterLogic.Hearing.Phase.INVESTIGATE);
        double[] p = h.approach();
        check(h.direct() && p[0] == 10 && p[1] == 64 && p[2] == 0);
        // Still walking when the interest would run out, but a repeated noise refreshes it and moves the target.
        int version = h.version();
        check(h.hear(10.5, 64, 0.5, 1150, 1150) && h.version() == version && h.x() == 10.0); // small shift: keep the path
        check(h.interestUntil() == 1150 + MonsterLogic.HEARING_INTEREST_TICKS);
        check(h.update(1000 + MonsterLogic.HEARING_INTEREST_TICKS + 5, 6) == MonsterLogic.Hearing.Phase.INVESTIGATE);
        check(h.hear(20, 64, 0, 1200, 1200) && h.version() == version + 1 && h.x() == 20.0 && h.direct());
        // No path: direct fails, then the alternatives in order, all around the target.
        h.pathFailed();
        check(!h.direct() && h.cursor() == 0 && !h.exhausted());
        double[] alt = h.approach();
        check(Math.abs(alt[0] - 22.0) < 1e-9 && Math.abs(alt[2]) < 1e-9 && alt[1] == 64);
        java.util.Set<String> tried = new java.util.HashSet<>();
        for (int i = 0; i < MonsterLogic.APPROACH_CANDIDATES; i++) {
            double[] a = h.approach();
            double d = Math.sqrt((a[0] - 20) * (a[0] - 20) + a[2] * a[2]);
            check(d > 1.9 && d < 4.1);
            tried.add(Math.round(a[0] * 100) + ":" + Math.round(a[2] * 100));
            check(!h.exhausted());
            h.pathFailed();
        }
        check(tried.size() == MonsterLogic.APPROACH_CANDIDATES && h.exhausted() && h.cursor() == 0);
        h.pathStarted();
        check(!h.exhausted());
        // Arrived at an alternative: direct is tried again first, then the next alternative.
        h.arrivedAside();
        check(h.direct() && h.cursor() == 1);
        h.pathFailed();
        check(!h.direct() && h.cursor() == 1);
        // Interest runs out while the place stays unreachable: give up.
        check(h.update(1200 + MonsterLogic.HEARING_INTEREST_TICKS - 1, 5) == MonsterLogic.Hearing.Phase.INVESTIGATE);
        check(h.update(1200 + MonsterLogic.HEARING_INTEREST_TICKS, 5) == MonsterLogic.Hearing.Phase.IDLE && !h.fromNoise());
        // The old noise does not wake it again; a newer one does, and arriving starts a bounded search.
        check(!h.hear(20, 64, 0, 1200, 1500) && h.phase() == MonsterLogic.Hearing.Phase.IDLE);
        check(h.hear(0, 64, 0, 2000, 2000) && h.direct());
        h.update(2000 + MonsterLogic.TURN_TICKS, 9);
        int before = h.version();
        check(h.update(2100, MonsterLogic.ARRIVE_DISTANCE) == MonsterLogic.Hearing.Phase.SEARCH && h.version() == before + 1);
        double[] s0 = h.searchPoint(5L);
        h.nextSearchPoint();
        double[] s1 = h.searchPoint(5L);
        check(s0[1] == 64 && (s0[0] != s1[0] || s0[2] != s1[2]) && Math.abs(Math.sqrt(s0[0] * s0[0] + s0[2] * s0[2]) - MonsterLogic.SEARCH_STEP) < 1e-9);
        check(h.update(2100 + MonsterLogic.SEARCH_TICKS - 1, 3) == MonsterLogic.Hearing.Phase.SEARCH);
        // A noise at the same place keeps the search going; one far away sends it off again.
        check(h.hear(1, 64, 1, 2200, 2200) && h.phase() == MonsterLogic.Hearing.Phase.SEARCH && h.x() == 0.0);
        check(h.update(2100 + MonsterLogic.SEARCH_TICKS, 3) == MonsterLogic.Hearing.Phase.SEARCH);
        check(h.hear(30, 64, 0, 2250, 2250) && h.phase() == MonsterLogic.Hearing.Phase.INVESTIGATE && h.x() == 30.0);
        check(h.update(2260, 1.0) == MonsterLogic.Hearing.Phase.SEARCH);
        // The noise stops: the search ends by itself after SEARCH_TICKS.
        check(h.update(2260 + MonsterLogic.SEARCH_TICKS, 1.0) == MonsterLogic.Hearing.Phase.IDLE);
        check(h.update(99999, 0.0) == MonsterLogic.Hearing.Phase.IDLE);
        // Last-seen tracking uses the same walk-and-search without counting as a noise.
        MonsterLogic.Hearing t = new MonsterLogic.Hearing();
        t.track(5, 70, 5, 400);
        check(t.phase() == MonsterLogic.Hearing.Phase.INVESTIGATE && !t.fromNoise() && t.lastNoiseTime() == Long.MIN_VALUE);
        check(t.update(399, 8) == MonsterLogic.Hearing.Phase.INVESTIGATE && t.update(400, 8) == MonsterLogic.Hearing.Phase.IDLE);
        t.track(5, 70, 5, 900);
        t.stop();
        check(t.phase() == MonsterLogic.Hearing.Phase.IDLE);
        // Whatever happens, the machine always ends idle once noises stop (bounded: interest plus two search spans).
        for (int run = 0; run < 300; run++) {
            MonsterLogic.Hearing m = new MonsterLogic.Hearing();
            long now = 0, lastNoise = 0;
            for (int i = 0; i < 40; i++) {
                now += random.nextInt(30);
                if (random.nextInt(3) == 0) {
                    m.hear(random.nextInt(40), 64, random.nextInt(40), now, now);
                    lastNoise = now;
                }
                if (random.nextBoolean()) m.pathFailed(); else m.arrivedAside();
                m.update(now, random.nextDouble() * 12);
                double[] a = m.approach();
                check(a[0] == a[0] && a[2] == a[2] && m.cursor() >= 0 && m.cursor() < MonsterLogic.APPROACH_CANDIDATES);
            }
            long end = Math.max(now, lastNoise) + MonsterLogic.HEARING_INTEREST_TICKS;
            // At most three steps are left: turn -> investigate, arrive -> search, search runs out.
            for (int k = 0; k < 3; k++) m.update(end + (long) k * MonsterLogic.SEARCH_TICKS, 1.0);
            check(m.phase() == MonsterLogic.Hearing.Phase.IDLE);
        }
    }

    private static UtilitySelector selector() {
        return new UtilitySelector(WOLF, Personality.NEUTRAL);
    }

    private static void zombieTactics() {
        // Geometry: yaw 0 looks south (+z); a point south of the target is straight in front (bearing 0).
        check(Math.abs(TacticsLogic.relativeBearing(0, 0, 0, 0, 5)) < 1e-9);
        check(Math.abs(Math.abs(TacticsLogic.relativeBearing(0, 0, 0, 0, -5)) - 180) < 1e-9);
        check(Math.abs(TacticsLogic.relativeBearing(0, 0, 0, -5, 0) - 90) < 1e-9);
        check(Math.abs(TacticsLogic.relativeBearing(0, 0, 90, -5, 0)) < 1e-9);
        double[] p = TacticsLogic.pointAt(10, 10, 0, 90, 2);
        check(Math.abs(p[0] - 8) < 1e-9 && Math.abs(p[1] - 10) < 1e-9);
        for (int i = -720; i <= 720; i += 7) {
            double w = TacticsLogic.wrap(i);
            check(w > -180 && w <= 180 && Math.abs(TacticsLogic.wrap(w - i)) < 1e-9);
        }
        check(TacticsLogic.wrap(Double.NaN) == 0.0);

        // Slots: nearest the facing gets the front and order 0; the others take distinct facing-relative slots.
        TacticsLogic.Slots s = TacticsLogic.assignFlankSlots(new double[] {40, -10, -70});
        check(s.angles()[1] == 0f && s.order()[1] == 0);
        check(s.angles()[0] == 90f && s.order()[0] == 1);
        check(s.angles()[2] == -90f && s.order()[2] == 2);
        // Everyone in front: still one front slot, the rest fan out to the sides and the rear.
        s = TacticsLogic.assignFlankSlots(new double[] {5, 3, -4, 1, 2, -2});
        java.util.Set<Float> distinct = new java.util.HashSet<>();
        java.util.Set<Integer> orders = new java.util.HashSet<>();
        for (int i = 0; i < 6; i++) {
            distinct.add(s.angles()[i]);
            orders.add(s.order()[i]);
        }
        check(distinct.size() == 6 && orders.size() == 6 && s.angles()[3] == 0f && s.order()[3] == 0);
        // Deterministic and independent of who computes it.
        TacticsLogic.Slots again = TacticsLogic.assignFlankSlots(new double[] {5, 3, -4, 1, 2, -2});
        check(java.util.Arrays.equals(s.angles(), again.angles()) && java.util.Arrays.equals(s.order(), again.order()));
        // A lone zombie is the front zombie; seven reuse slots; empty input is fine.
        s = TacticsLogic.assignFlankSlots(new double[] {170});
        check(s.angles()[0] == 0f && s.order()[0] == 0);
        check(TacticsLogic.assignFlankSlots(new double[0]).angles().length == 0);
        check(TacticsLogic.assignFlankSlots(null).angles().length == 0);
        s = TacticsLogic.assignFlankSlots(new double[] {0, 10, 20, 30, 40, 50, 60});
        check(s.order()[6] == 6 && s.angles()[6] == 0f);

        // Stagger: the front attacks first, then one slot after another, bounded.
        check(TacticsLogic.staggerDelay(0) == 0 && TacticsLogic.staggerDelay(1) == TacticsLogic.STAGGER_TICKS);
        check(TacticsLogic.staggerDelay(2) > TacticsLogic.staggerDelay(1) && TacticsLogic.staggerDelay(-3) == 0);
        check(TacticsLogic.staggerDelay(99) == TacticsLogic.staggerDelay(5));

        // Circling: one step at a time, never across the face of the target.
        check(TacticsLogic.circleWaypoint(80, 90) == 90);
        check(TacticsLogic.circleWaypoint(20, 120) == 80);
        double w = TacticsLogic.circleWaypoint(30, -90);
        check(w == 90); // the short way (-60 deg through the front) is refused: round the back instead
        double c = 30;
        for (int i = 0; i < 10 && c != -90; i++) {
            c = TacticsLogic.circleWaypoint(c, -90);
            check(Math.abs(c) >= TacticsLogic.FRONT_CONE);
        }
        check(c == -90);
        check(TacticsLogic.circleWaypoint(100, 0) == 40); // the front zombie may walk straight to its slot

        // Back-off: cooldown, not when reckless, never a lone zombie that is already adjacent.
        check(TacticsLogic.backOff(100, Long.MIN_VALUE, false, 2.0, false));
        check(!TacticsLogic.backOff(100, Long.MIN_VALUE, true, 2.0, false));
        check(TacticsLogic.backOff(100, Long.MIN_VALUE, true, 4.0, false));
        check(!TacticsLogic.backOff(100, 50, false, 2.0, false));
        check(TacticsLogic.backOff(130, 50, false, 2.0, false));
        check(!TacticsLogic.backOff(100, Long.MIN_VALUE, false, 2.0, true));
        check(TacticsLogic.reckless(5, 20) && !TacticsLogic.reckless(10, 20) && !TacticsLogic.reckless(5, 0)
                && !TacticsLogic.reckless(Double.NaN, 20));
        check(TacticsLogic.backOffBearing(170, 1) == -140 && TacticsLogic.backOffBearing(0, -1) == -50);

        // Shield: side-step only in front of a blocking target with a path; otherwise press or ignore.
        check(TacticsLogic.shield(true, 10, false, true) == TacticsLogic.ShieldReaction.SIDESTEP);
        check(TacticsLogic.shield(true, 10, false, false) == TacticsLogic.ShieldReaction.PRESS);
        check(TacticsLogic.shield(true, 10, true, true) == TacticsLogic.ShieldReaction.PRESS);
        check(TacticsLogic.shield(true, 120, false, true) == TacticsLogic.ShieldReaction.NONE);
        check(TacticsLogic.shield(false, 0, false, true) == TacticsLogic.ShieldReaction.NONE);
        check(TacticsLogic.shieldSide(20, 0) == TacticsLogic.SHIELD_SIDE && TacticsLogic.shieldSide(-20, 0) == -TacticsLogic.SHIELD_SIDE);
        check(Math.abs(TacticsLogic.shieldSide(0, 7)) == TacticsLogic.SHIELD_SIDE);

        // Skeleton: shift after a few shots or a hit; hurt and in the open after every shot.
        check(!TacticsLogic.shouldShift(2, false, false, false) && TacticsLogic.shouldShift(3, false, false, false));
        check(TacticsLogic.shouldShift(0, true, false, true));
        check(TacticsLogic.shouldShift(1, false, true, false) && !TacticsLogic.shouldShift(1, false, true, true));
        // Candidates: lateral on both sides, never towards the target, all distinct.
        java.util.Set<String> cells = new java.util.HashSet<>();
        boolean left = false, right = false;
        for (int i = 0; i < TacticsLogic.FIRING_CANDIDATES; i++) {
            double[] o = TacticsLogic.firingOffset(i);
            check(o[0] <= 0 && Math.abs(o[1]) >= 2 && Math.abs(o[1]) <= 4);
            left |= o[1] < 0;
            right |= o[1] > 0;
            cells.add(o[0] + "/" + o[1]);
        }
        check(left && right && cells.size() == TacticsLogic.FIRING_CANDIDATES);
        double[] r = TacticsLogic.rotate(1, 0, 0, 1);
        check(Math.abs(r[0]) < 1e-9 && Math.abs(r[1] - 1) < 1e-9);
        r = TacticsLogic.rotate(0, 2, 1, 0);
        check(Math.abs(r[0]) < 1e-9 && Math.abs(Math.abs(r[1]) - 2) < 1e-9);
        // Scores: sight required; cover preferred; hurt archers need cover or shade.
        check(TacticsLogic.firingScore(false, true, true, false) == -1);
        check(TacticsLogic.firingScore(true, true, false, false) > TacticsLogic.firingScore(true, false, false, false));
        check(TacticsLogic.firingScore(true, false, false, true) == -1 && TacticsLogic.firingScore(true, false, true, true) >= 0);
        check(TacticsLogic.firingScore(true, true, true, true) > TacticsLogic.firingScore(true, true, false, true));
        // Hide: close, closing in, cover at hand, cooldown.
        check(TacticsLogic.hide(5, 7, true, 100, Long.MIN_VALUE));
        check(!TacticsLogic.hide(5, 5.5, true, 100, Long.MIN_VALUE));
        check(!TacticsLogic.hide(10, 13, true, 100, Long.MIN_VALUE));
        check(!TacticsLogic.hide(5, 7, false, 100, Long.MIN_VALUE));
        check(!TacticsLogic.hide(5, 7, true, 100, 50) && TacticsLogic.hide(5, 7, true, 200, 50));
        check(!TacticsLogic.hide(5, Double.NaN, true, 100, Long.MIN_VALUE));

        // Spider: climb above the eye line, lurk while unseen (bounded), pounce; give up out of reach or too long.
        check(TacticsLogic.spider(-1, 3, false, 0, 10) == TacticsLogic.SpiderStep.CLIMB);
        check(TacticsLogic.spider(1, 3, false, 0, 10) == TacticsLogic.SpiderStep.LURK);
        check(TacticsLogic.spider(1, 3, false, TacticsLogic.LURK_TICKS, 10) == TacticsLogic.SpiderStep.POUNCE);
        check(TacticsLogic.spider(1, 3, true, 0, 10) == TacticsLogic.SpiderStep.POUNCE);
        check(TacticsLogic.spider(1, 5, false, 0, 10) == TacticsLogic.SpiderStep.GIVE_UP);
        check(TacticsLogic.spider(-1, 9, false, 0, 10) == TacticsLogic.SpiderStep.GIVE_UP);
        check(TacticsLogic.spider(-1, 3, false, 0, TacticsLogic.WALL_MAX_TICKS + 1) == TacticsLogic.SpiderStep.GIVE_UP);
        check(TacticsLogic.looking(10) && TacticsLogic.looking(-30) && !TacticsLogic.looking(45) && !TacticsLogic.looking(180));
        double[] leap = TacticsLogic.leap(3, 4, 0, 0);
        check(Math.abs(leap[0] - 0.24) < 1e-9 && Math.abs(leap[1] - 0.32) < 1e-9);
        leap = TacticsLogic.leap(0, 0, 0.1, 0.2);
        check(leap[0] == 0.1 && leap[1] == 0.2);
        java.util.Set<String> wallCells = new java.util.HashSet<>();
        for (int i = 0; i < TacticsLogic.WALL_SAMPLES; i++) {
            double[] o = TacticsLogic.wallOffset(i);
            double rr = Math.sqrt(o[0] * o[0] + o[1] * o[1]);
            check(rr >= TacticsLogic.WALL_RING_MIN - 1e-9 && rr <= TacticsLogic.WALL_RING_MAX + 1e-9 && rr <= TacticsLogic.POUNCE_REACH);
            wallCells.add(Math.round(o[0] * 10) + "/" + Math.round(o[1] * 10));
        }
        check(wallCells.size() == TacticsLogic.WALL_SAMPLES);

        // Creeper: vanilla inside hand-over (fuse and swell untouched), abort when spotted at mid range only.
        check(TacticsLogic.creeper(4.0, 0, true, 0) == TacticsLogic.CreeperStep.VANILLA);
        check(TacticsLogic.creeper(2.0, 180, false, 0) == TacticsLogic.CreeperStep.VANILLA);
        check(TacticsLogic.creeper(8, 5, true, 0) == TacticsLogic.CreeperStep.ABORT);
        check(TacticsLogic.creeper(8, 5, false, 0) == TacticsLogic.CreeperStep.SNEAK); // a wall in between: not spotted
        check(TacticsLogic.creeper(20, 5, true, 0) == TacticsLogic.CreeperStep.SNEAK); // too far to count as spotted
        check(TacticsLogic.creeper(8, 40, true, 0) == TacticsLogic.CreeperStep.SNEAK);
        check(TacticsLogic.creeper(8, 90, true, 0) == TacticsLogic.CreeperStep.CIRCLE);
        check(TacticsLogic.creeper(8, 170, true, 0) == TacticsLogic.CreeperStep.CLOSE_IN);
        check(TacticsLogic.creeper(8, 5, true, TacticsLogic.MAX_ABORTS) == TacticsLogic.CreeperStep.VANILLA);
        check(TacticsLogic.creeper(Double.NaN, 5, true, 0) == TacticsLogic.CreeperStep.VANILLA);
        check(TacticsLogic.creeperSpeed(8, 20) == TacticsLogic.SNEAK_SPEED && TacticsLogic.creeperSpeed(8, 150) == 1.0
                && TacticsLogic.creeperSpeed(14, 20) == 1.0);
        // The creeper's own moves never reach into the swell range.
        check(TacticsLogic.CREEPER_HANDOVER > 3.0);

        // Hook pause is bounded.
        check(TacticsLogic.clampPause(500) == TacticsLogic.MAX_HOOK_PAUSE_TICKS && TacticsLogic.clampPause(-1) == 0);

        // Config: tactics on by default (also missing in an old file), off with their own or either master switch.
        java.util.Properties props = new java.util.Properties();
        check(ConfigLogic.tactic(props, ConfigLogic.TACTICS_ZOMBIE) && ConfigLogic.tactic(null, ConfigLogic.TACTICS_CREEPER));
        props.setProperty(ConfigLogic.TACTICS_ZOMBIE, "off");
        check(!ConfigLogic.tactic(props, ConfigLogic.TACTICS_ZOMBIE) && ConfigLogic.tactic(props, ConfigLogic.TACTICS_SPIDER));
        props.setProperty(ConfigLogic.TACTICS, "false");
        check(!ConfigLogic.tactic(props, ConfigLogic.TACTICS_SPIDER));
        props.setProperty(ConfigLogic.TACTICS, "true");
        props.setProperty(ConfigLogic.MONSTERS, "false");
        check(!ConfigLogic.tactic(props, ConfigLogic.TACTICS_SKELETON));
    }

    private static void farmAnimals() {
        // Smoothing for farm animals: only our own moves, every vanilla-driven move is OFF.
        check(Locomotion.smoothing(true, false, false, false, true) == Locomotion.Smoothing.OFF);
        check(Locomotion.smoothing(true, false, true, false, true) == Locomotion.Smoothing.FULL);
        check(Locomotion.smoothing(true, false, true, true, true) == Locomotion.Smoothing.OFF);
        check(Locomotion.smoothing(false, false, true, false, true) == Locomotion.Smoothing.OFF);
        check(Locomotion.smoothing(true, false, false, false, false) == Locomotion.Smoothing.FULL);
        for (int mask = 0; mask < 16; mask++) {
            boolean e = (mask & 1) != 0, t = (mask & 2) != 0, o = (mask & 4) != 0, x = (mask & 8) != 0;
            check(Locomotion.smoothing(e, t, o, x, false) == Locomotion.smoothing(e, t, o, x));
            if (!o) check(Locomotion.smoothing(e, t, o, x, true) == Locomotion.Smoothing.OFF);
        }

        for (FarmLogic.Species sp : FarmLogic.Species.values()) {
            // Idle schedule: deterministic, all acts occur, no glance twice in a row, grazing is common.
            java.util.EnumMap<FarmLogic.Act, Integer> seen = new java.util.EnumMap<>(FarmLogic.Act.class);
            for (long seed = 1; seed <= 20; seed++) {
                FarmLogic.Act prev = null;
                for (long slot = 0; slot < 200; slot++) {
                    FarmLogic.Act a = FarmLogic.idleAct(sp, seed * 7919, slot);
                    check(a == FarmLogic.idleAct(sp, seed * 7919, slot));
                    boolean glance = a == FarmLogic.Act.LOOK_LEFT || a == FarmLogic.Act.LOOK_RIGHT || a == FarmLogic.Act.LOOK_BACK;
                    if (glance) check(a != prev);
                    seen.merge(a, 1, Integer::sum);
                    prev = a;
                }
            }
            check(seen.size() == FarmLogic.Act.values().length);
            check(seen.get(FarmLogic.Act.GRAZE) > seen.get(FarmLogic.Act.LOOK_PLAYER));
            check(sp.slotTicks() >= 20 && sp.cohesion() > sp.separation() && sp.herdRange() >= sp.cohesion());
            // Slots are staggered per entity id and advance once per slot length.
            check(FarmLogic.slot(sp, 0, 3) != FarmLogic.slot(sp, sp.slotTicks(), 3));
            check(FarmLogic.slot(sp, 1000, 3) == FarmLogic.slot(sp, 1000, 3));

            // Drift: a straggler 15 blocks away walks toward the herd, never more than MAX_DRIFT_STEP.
            double[] xs = {15, 16, 15.5}, zs = {0, 1, -1};
            double[] d = FarmLogic.driftTarget(0, 0, xs, zs, 3, sp);
            check(d != null && d[0] > 0 && Math.hypot(d[0], d[1]) <= FarmLogic.MAX_DRIFT_STEP + 1e-9);
            // Within the cohesion radius and well spaced: no move.
            double[] xs2 = {2.5, -2.5}, zs2 = {0, 0};
            check(FarmLogic.driftTarget(0, 0, xs2, zs2, 2, sp) == null);
            // Stacked on a neighbour: a short step away, not toward it.
            double[] xs3 = {0.3}, zs3 = {0};
            double[] sep = FarmLogic.driftTarget(0, 0, xs3, zs3, 1, sp);
            check(sep != null && sep[0] < 0 && Math.abs(Math.hypot(sep[0], sep[1]) - FarmLogic.SEPARATION_STEP) < 1e-9);
            // Alone: nothing to drift to; the bounded neighbour count is respected (extra members ignored).
            check(FarmLogic.driftTarget(0, 0, new double[0], new double[0], 0, sp) == null);
            double[] many = {20, 20, 20, 20, -500}, manyZ = {0, 0, 0, 0, 0};
            double[] dm = FarmLogic.driftTarget(0, 0, many, manyZ, 5, sp);
            check(dm != null && dm[0] > 0);

            // Group shift: only on some slots, the lone animal half as often, targets within range.
            int shiftsHerd = 0, shiftsAlone = 0;
            for (long slot = 0; slot < 4000; slot++) {
                if (FarmLogic.shiftSlot(sp, 42, slot, false)) shiftsHerd++;
                if (FarmLogic.shiftSlot(sp, 42, slot, true)) shiftsAlone++;
                double[] t = FarmLogic.shiftTarget(10, 10, 42, slot, sp);
                double len = Math.hypot(t[0] - 10, t[1] - 10);
                check(len >= 1.99 && len <= 5.01);
            }
            check(shiftsHerd > 4000 / sp.shiftEvery() / 2 && shiftsHerd < 4000 / sp.shiftEvery() * 2);
            check(shiftsAlone < shiftsHerd);
        }
        // Leader: lowest id; followers never shift on their own.
        check(FarmLogic.leader(3, new int[] {5, 9}, 2));
        check(!FarmLogic.leader(7, new int[] {5, 9}, 2));
        check(FarmLogic.leader(7, new int[0], 0) && FarmLogic.leader(7, null, 3));

        // Wariness: sprinting, close, closing in fast; never with food, on a lead, walking or from afar.
        check(FarmLogic.wary(3.0, 0.25, true, false, false));
        check(!FarmLogic.wary(3.0, 0.25, false, false, false));
        check(!FarmLogic.wary(3.0, 0.25, true, true, false));
        check(!FarmLogic.wary(3.0, 0.25, true, false, true));
        check(!FarmLogic.wary(7.0, 0.25, true, false, false));
        check(!FarmLogic.wary(3.0, 0.05, true, false, false));
        check(!FarmLogic.wary(3.0, -0.3, true, false, false));
        check(!FarmLogic.wary(Double.NaN, 0.3, true, false, false));
        // Step aside: sideways, never toward the player, preferred side first, about two blocks.
        double[][] c = FarmLogic.stepAsideCandidates(0, 0, -4, 0, true);
        check(c.length == 4);
        for (double[] cell : c) {
            check(cell[0] >= -1e-9);
            double len = Math.hypot(cell[0], cell[1]);
            check(len >= 1.9 && len <= 2.8);
        }
        check(Math.signum(c[0][1]) == Math.signum(c[1][1]) && Math.signum(c[0][1]) == -Math.signum(c[2][1]));
        double[][] c2 = FarmLogic.stepAsideCandidates(0, 0, -4, 0, false);
        check(Math.signum(c2[0][1]) == -Math.signum(c[0][1]));
        check(FarmLogic.stepAsideCandidates(1, 1, 1, 1, true).length == 4);
        // Pen smaller than the step: no free cell, do nothing; the first free one is taken; tests are bounded.
        check(FarmLogic.firstFree(c, (x, z) -> false, 4) == -1);
        check(FarmLogic.firstFree(c, (x, z) -> z * c[2][1] > 0, 4) == 2);
        int[] tests = {0};
        FarmLogic.firstFree(c, (x, z) -> { tests[0]++; return false; }, 2);
        check(tests[0] == 2);
        check(FarmLogic.firstFree(null, (x, z) -> true, 4) == -1);
        // Path acceptance: complete and short only (a mate across a fence gives a partial path: rejected).
        check(FarmLogic.acceptPath(true, true, 8, FarmLogic.MAX_PATH_NODES));
        check(!FarmLogic.acceptPath(true, false, 8, FarmLogic.MAX_PATH_NODES));
        check(!FarmLogic.acceptPath(false, false, 0, FarmLogic.MAX_PATH_NODES));
        check(!FarmLogic.acceptPath(true, true, FarmLogic.MAX_PATH_NODES + 1, FarmLogic.MAX_PATH_NODES));
        check(!FarmLogic.acceptPath(true, true, 0, FarmLogic.MAX_PATH_NODES));
        // Back-off after rejected moves: 1, 2, 4, 8, capped; a penned animal asks at most once per 8 slots.
        check(FarmLogic.retrySlots(0) == 0 && FarmLogic.retrySlots(1) == 1 && FarmLogic.retrySlots(2) == 2);
        check(FarmLogic.retrySlots(3) == 4 && FarmLogic.retrySlots(4) == 8 && FarmLogic.retrySlots(50) == FarmLogic.MAX_RETRY_SLOTS);
        int asks = 0;
        long retryAfter = Long.MIN_VALUE;
        int failures = 0;
        for (long slot = 0; slot < 100; slot++) {
            if (slot < retryAfter) continue;
            asks++;
            failures++;
            retryAfter = slot + FarmLogic.retrySlots(failures);
        }
        check(asks <= 100 / FarmLogic.MAX_RETRY_SLOTS + 4);

        // Config: animals on by default, off with their own or the master switch.
        java.util.Properties props = new java.util.Properties();
        check(ConfigLogic.animal(props, ConfigLogic.ANIMAL_COW) && ConfigLogic.animal(null, ConfigLogic.ANIMAL_CHICKEN));
        props.setProperty(ConfigLogic.ANIMAL_SHEEP, "false");
        check(!ConfigLogic.animal(props, ConfigLogic.ANIMAL_SHEEP) && ConfigLogic.animal(props, ConfigLogic.ANIMAL_PIG));
        props.setProperty(ConfigLogic.ANIMALS, "off");
        check(!ConfigLogic.animal(props, ConfigLogic.ANIMAL_COW) && !ConfigLogic.animal(props, ConfigLogic.ANIMAL_WARINESS));
        check(ConfigLogic.defaults().contains(ConfigLogic.ANIMAL_CHICKEN + "=true"));
    }

    private static void villagers() {
        // Busy gate: every vanilla state that must never be disturbed blocks the layer.
        check(VillagerLogic.busy(false, false, false, false, false, null) == null);
        check(VillagerLogic.busy(false, false, false, false, false, "idle") == null);
        check(VillagerLogic.busy(false, false, false, false, false, "work") == null);
        check(VillagerLogic.busy(false, false, false, false, false, "meet") == null);
        check(VillagerLogic.busy(false, false, false, false, false, "rest") == null);
        check("sleeping".equals(VillagerLogic.busy(true, false, false, false, false, "rest")));
        check("trading".equals(VillagerLogic.busy(false, true, false, false, false, "work")));
        check("passenger".equals(VillagerLogic.busy(false, false, true, false, false, null)));
        check("noAI".equals(VillagerLogic.busy(true, true, true, true, true, "panic")));
        check("raid".equals(VillagerLogic.busy(false, false, false, false, true, "idle")));
        for (String activity : new String[] {"panic", "raid", "pre_raid", "hide", "celebrate"}) {
            check(("activity:" + activity).equals(VillagerLogic.busy(false, false, false, false, false, activity)));
        }
        // Reactions: quiet noises nothing, ordinary noises a glance, a close fight or a very loud external noise hides.
        long none = Long.MIN_VALUE;
        check(VillagerLogic.react(NoiseBuffer.Source.BLOCK_BREAK, 0.1f, true, 100, none) == VillagerLogic.Reaction.NONE);
        check(VillagerLogic.react(NoiseBuffer.Source.FIGHT, Float.NaN, true, 100, none) == VillagerLogic.Reaction.NONE);
        check(VillagerLogic.react(null, 0.9f, true, 100, none) == VillagerLogic.Reaction.NONE);
        check(VillagerLogic.react(NoiseBuffer.Source.BLOCK_BREAK, 0.95f, true, 100, none) == VillagerLogic.Reaction.LOOK);
        check(VillagerLogic.react(NoiseBuffer.Source.PLAYER_SPRINT, 0.95f, true, 100, none) == VillagerLogic.Reaction.LOOK);
        check(VillagerLogic.react(NoiseBuffer.Source.FIGHT, 0.2f, true, 100, none) == VillagerLogic.Reaction.LOOK);
        check(VillagerLogic.react(NoiseBuffer.Source.FIGHT, 0.3f, true, 100, none) == VillagerLogic.Reaction.HIDE);
        check(VillagerLogic.react(NoiseBuffer.Source.FIGHT, 0.9f, false, 100, none) == VillagerLogic.Reaction.LOOK);
        check(VillagerLogic.react(NoiseBuffer.Source.EXTERNAL, 0.5f, true, 100, none) == VillagerLogic.Reaction.LOOK);
        check(VillagerLogic.react(NoiseBuffer.Source.EXTERNAL, 0.6f, true, 100, none) == VillagerLogic.Reaction.HIDE);
        // Hide cooldown, and a clock that went backwards (time set) does not lock hiding forever.
        check(VillagerLogic.react(NoiseBuffer.Source.FIGHT, 0.9f, true, 100 + VillagerLogic.HIDE_COOLDOWN_TICKS - 1, 100)
                == VillagerLogic.Reaction.LOOK);
        check(VillagerLogic.react(NoiseBuffer.Source.FIGHT, 0.9f, true, 100 + VillagerLogic.HIDE_COOLDOWN_TICKS, 100)
                == VillagerLogic.Reaction.HIDE);
        check(VillagerLogic.react(NoiseBuffer.Source.FIGHT, 0.9f, true, 50, 100) == VillagerLogic.Reaction.HIDE);
        // Over a long fight with a hit every 10 ticks a villager is sent at most once per cooldown.
        long lastHide = none;
        int sent = 0;
        for (long t = 0; t < 20000; t += 10) {
            if (VillagerLogic.react(NoiseBuffer.Source.FIGHT, 0.8f, true, t, lastHide) == VillagerLogic.Reaction.HIDE) {
                lastHide = t;
                sent++;
            }
        }
        check(sent == (20000 - 1) / VillagerLogic.HIDE_COOLDOWN_TICKS + 1);
        // After hiding a villager works for a good while: at least two minutes beyond the vanilla hide time.
        check(VillagerLogic.HIDE_COOLDOWN_TICKS - VillagerLogic.VANILLA_HIDE_TICKS >= 2400);
        // No hiding place (no bed within 32, no home): only a glance, never the bell memory.
        check(VillagerLogic.confirmHide(VillagerLogic.Reaction.HIDE, false) == VillagerLogic.Reaction.LOOK);
        check(VillagerLogic.confirmHide(VillagerLogic.Reaction.HIDE, true) == VillagerLogic.Reaction.HIDE);
        check(VillagerLogic.confirmHide(VillagerLogic.Reaction.LOOK, false) == VillagerLogic.Reaction.LOOK);
        check(VillagerLogic.confirmHide(VillagerLogic.Reaction.NONE, true) == VillagerLogic.Reaction.NONE);
        // Safety net: our own stale bell memory is released after the vanilla hide time plus slack, never earlier,
        // never a newer (real bell) value, nothing when we wrote nothing; a clock that went back releases at once.
        check(VillagerLogic.BELL_RELEASE_TICKS > VillagerLogic.VANILLA_HIDE_TICKS);
        check(!VillagerLogic.releaseBell(1000 + VillagerLogic.BELL_RELEASE_TICKS, 1000, 1000));
        check(VillagerLogic.releaseBell(1001 + VillagerLogic.BELL_RELEASE_TICKS, 1000, 1000));
        check(!VillagerLogic.releaseBell(1000 + 10 * VillagerLogic.BELL_RELEASE_TICKS, 1000, 1500));
        check(!VillagerLogic.releaseBell(5000, none, 1000));
        check(VillagerLogic.releaseBell(500, 1000, 1000));
        for (long t = 1000; t <= 1000 + VillagerLogic.VANILLA_HIDE_TICKS; t++) check(!VillagerLogic.releaseBell(t, 1000, 1000));
        // Gait only while calm.
        check(VillagerLogic.smoothGait(true, null) && !VillagerLogic.smoothGait(false, null)
                && !VillagerLogic.smoothGait(true, "trading") && !VillagerLogic.smoothGait(true, "-"));
        // Listening stagger: every villager listens exactly once per interval.
        for (int id = 0; id < 50; id++) {
            int hits = 0;
            for (long t = 1000; t < 1000 + VillagerLogic.LISTEN_INTERVAL; t++) if (VillagerLogic.listenTick(t, id)) hits++;
            check(hits == 1);
        }
        // Fight noises can never push out monster-relevant noises and hold at most FIGHT_CAPACITY slots.
        NoiseBuffer full = new NoiseBuffer();
        for (int i = 0; i < NoiseBuffer.CAPACITY; i++) {
            full.post(new NoiseBuffer.Noise(i * 10, 64, 0, 16f, NoiseBuffer.Source.BLOCK_BREAK, null, 100 + i));
        }
        for (int i = 0; i < 20; i++) full.post(new NoiseBuffer.Noise(i * 10, 64, 50, 12f, NoiseBuffer.Source.FIGHT, null, 140 + i));
        int breaks = 0, fightSlots = 0;
        for (NoiseBuffer.Noise n : full.snapshot(160)) {
            if (n.source() == NoiseBuffer.Source.BLOCK_BREAK) breaks++;
            if (n.source() == NoiseBuffer.Source.FIGHT) fightSlots++;
        }
        check(breaks == NoiseBuffer.CAPACITY && fightSlots == 0);
        NoiseBuffer mixed = new NoiseBuffer();
        for (int i = 0; i < 10; i++) mixed.post(new NoiseBuffer.Noise(i * 10, 64, 0, 16f, NoiseBuffer.Source.BLOCK_BREAK, null, 100 + i));
        for (int i = 0; i < 40; i++) mixed.post(new NoiseBuffer.Noise(i * 10, 64, 50, 12f, NoiseBuffer.Source.FIGHT, null, 120 + i));
        breaks = 0;
        fightSlots = 0;
        long newestFight = Long.MIN_VALUE;
        for (NoiseBuffer.Noise n : mixed.snapshot(170)) {
            if (n.source() == NoiseBuffer.Source.BLOCK_BREAK) breaks++;
            if (n.source() == NoiseBuffer.Source.FIGHT) {
                fightSlots++;
                newestFight = Math.max(newestFight, n.time());
            }
        }
        check(breaks == 10 && fightSlots == NoiseBuffer.FIGHT_CAPACITY && newestFight == 159);
        // A new block break still gets in after a flood of fights (free slots remain).
        mixed.post(new NoiseBuffer.Noise(500, 64, 0, 16f, NoiseBuffer.Source.BLOCK_BREAK, null, 171));
        check(mixed.loudestAt(500, 64, 0, 172, Long.MIN_VALUE, NoiseBuffer.MONSTER_MASK).time() == 171);
        // Noise masks: monsters never hear fights, villagers hear everything.
        NoiseBuffer buffer = new NoiseBuffer();
        buffer.post(new NoiseBuffer.Noise(0, 64, 0, 12f, NoiseBuffer.Source.FIGHT, null, 10));
        buffer.post(new NoiseBuffer.Noise(10, 64, 0, 16f, NoiseBuffer.Source.BLOCK_BREAK, null, 12));
        check(buffer.loudestAt(1, 64, 0, 20, Long.MIN_VALUE, NoiseBuffer.ALL).source() == NoiseBuffer.Source.FIGHT);
        check(buffer.loudestAt(1, 64, 0, 20, Long.MIN_VALUE, NoiseBuffer.MONSTER_MASK).source() == NoiseBuffer.Source.BLOCK_BREAK);
        check(buffer.loudestAt(1, 64, 0, 20).source() == NoiseBuffer.Source.FIGHT);
        check(buffer.loudestAt(1, 64, 0, 20, Long.MIN_VALUE, NoiseBuffer.Source.FIGHT.bit()).x() == 0.0);
        check(buffer.loudestAt(1, 64, 0, 20, Long.MIN_VALUE, 0) == null);
        check((NoiseBuffer.MONSTER_MASK & NoiseBuffer.Source.FIGHT.bit()) == 0
                && (NoiseBuffer.MONSTER_MASK & NoiseBuffer.Source.BLOCK_BREAK.bit()) != 0
                && (NoiseBuffer.MONSTER_MASK & NoiseBuffer.Source.EXTERNAL.bit()) != 0
                && (NoiseBuffer.MONSTER_MASK & NoiseBuffer.Source.PLAYER_SPRINT.bit()) != 0);
        // A fight and a block break in the same place do not merge (different kinds).
        buffer.post(new NoiseBuffer.Noise(0.5, 64, 0, 12f, NoiseBuffer.Source.BLOCK_BREAK, null, 14));
        check(buffer.size(20) == 3);
        // Config: villager switches default on, master switch off disables all of them.
        java.util.Properties props = new java.util.Properties();
        check(ConfigLogic.villager(props, ConfigLogic.VILLAGER_HEARING) && ConfigLogic.villager(null, ConfigLogic.VILLAGER_GAIT));
        props.setProperty(ConfigLogic.VILLAGER_HIDE, "no");
        check(!ConfigLogic.villager(props, ConfigLogic.VILLAGER_HIDE) && ConfigLogic.villager(props, ConfigLogic.VILLAGER_HEARING));
        props.setProperty(ConfigLogic.VILLAGERS, "false");
        check(!ConfigLogic.villager(props, ConfigLogic.VILLAGER_GAIT) && !ConfigLogic.villager(props, ConfigLogic.VILLAGER_HEARING));
        // Villager switches are independent of the monster master switch.
        props = new java.util.Properties();
        props.setProperty(ConfigLogic.MONSTERS, "false");
        check(ConfigLogic.villager(props, ConfigLogic.VILLAGER_HEARING) && !ConfigLogic.monster(props, ConfigLogic.ENDERMAN));
        check(ConfigLogic.defaults().contains(ConfigLogic.VILLAGER_GAIT + "=true")
                && ConfigLogic.defaults().contains(ConfigLogic.VILLAGER_HIDE + "=true"));
    }

    private static void raiders() {
        // The group search box covers the whole flank start range, so a flanker always finds itself in its group.
        // Flank timing: never within the vanilla melee cooldown after a hit (no damage-rate gain), never-hit is fine.
        check(RaiderLogic.MELEE_COOLDOWN_TICKS == 20);
        for (long t = -5; t < RaiderLogic.MELEE_COOLDOWN_TICKS; t++) check(!RaiderLogic.flankTimingOk(t));
        check(RaiderLogic.flankTimingOk(RaiderLogic.MELEE_COOLDOWN_TICKS) && RaiderLogic.flankTimingOk(Long.MAX_VALUE));
        check(RaiderLogic.GROUP_RANGE >= RaiderLogic.FLANK_MAX);
        RaiderLogic.PillagerMove hold = RaiderLogic.PillagerMove.HOLD;
        RaiderLogic.PillagerMove back = RaiderLogic.PillagerMove.BACK_OFF;
        RaiderLogic.PillagerMove spread = RaiderLogic.PillagerMove.SPREAD;
        // Only while the crossbow goal stands; walking towards the target stays vanilla.
        check(RaiderLogic.pillagerMove(hold, 2.0, 1.0, false) == hold);
        check(RaiderLogic.pillagerMove(back, 2.0, 1.0, false) == hold);
        check(RaiderLogic.pillagerMove(hold, Double.NaN, 1.0, true) == hold);
        // Keep range with hysteresis.
        check(RaiderLogic.pillagerMove(hold, 4.9, Double.NaN, true) == back);
        check(RaiderLogic.pillagerMove(hold, 5.5, Double.NaN, true) == hold);
        check(RaiderLogic.pillagerMove(back, 6.0, Double.NaN, true) == back);
        check(RaiderLogic.pillagerMove(back, 6.6, Double.NaN, true) == hold);
        // Backing off wins over spreading.
        check(RaiderLogic.pillagerMove(hold, 3.0, 1.0, true) == back);
        // Spread with hysteresis; no ally (NaN) never spreads.
        check(RaiderLogic.pillagerMove(hold, 7.0, 2.0, true) == spread);
        check(RaiderLogic.pillagerMove(hold, 7.0, 3.0, true) == hold);
        check(RaiderLogic.pillagerMove(spread, 7.0, 3.0, true) == spread);
        check(RaiderLogic.pillagerMove(spread, 7.0, 3.6, true) == hold);
        check(RaiderLogic.pillagerMove(spread, 7.0, Double.NaN, true) == hold);
        // Strafe inputs.
        check(RaiderLogic.strafeForward(back) < 0f && RaiderLogic.strafeForward(spread) == 0f && RaiderLogic.strafeForward(hold) == 0f);
        check(RaiderLogic.strafeSide(spread, 1) > 0f && RaiderLogic.strafeSide(spread, -1) < 0f && RaiderLogic.strafeSide(hold, 1) == 0f);
        check(Math.abs(RaiderLogic.strafeSide(back, -1)) < Math.abs(RaiderLogic.strafeSide(spread, -1)));
        check(Math.abs(RaiderLogic.strafeForward(back)) <= 0.5f && Math.abs(RaiderLogic.strafeSide(spread, 1)) <= 0.5f);
        // Side away from an ally: a pillager at the origin facing +z (south); its left is +x.
        check(RaiderLogic.sideAwayFrom(0, 0, 0, 10, 2, 0, 0) == -1);  // ally on the left: step right
        check(RaiderLogic.sideAwayFrom(0, 0, 0, 10, -2, 0, 0) == 1);  // ally on the right: step left
        check(RaiderLogic.sideAwayFrom(0, 0, 10, 0, 0, -2, 0) == -1); // facing +x (east), left is -z
        check(RaiderLogic.sideAwayFrom(0, 0, 0, 10, 0, 3, 4) != RaiderLogic.sideAwayFrom(0, 0, 0, 10, 0, 3, 5));
        // The step really increases the distance to the ally: apply the side as a world vector and compare.
        Random random = new Random(41);
        for (int i = 0; i < 2000; i++) {
            double px = random.nextDouble() * 20 - 10, pz = random.nextDouble() * 20 - 10;
            double tx = px + random.nextDouble() * 20 - 10, tz = pz + random.nextDouble() * 20 - 10;
            double ax = px + random.nextDouble() * 4 - 2, az = pz + random.nextDouble() * 4 - 2;
            double fx = tx - px, fz = tz - pz, f = Math.hypot(fx, fz);
            if (f < 0.1) continue;
            int side = RaiderLogic.sideAwayFrom(px, pz, tx, tz, ax, az, i);
            double lx = fz / f, lz = -fx / f; // unit left
            double nx = px + lx * side * 0.3, nz = pz + lz * side * 0.3;
            double lateral = Math.abs((ax - px) * lx + (az - pz) * lz);
            if (lateral > 0.05) check(Math.hypot(ax - nx, az - nz) > Math.hypot(ax - px, az - pz));
        }
        // Back-off side alternates slowly (every 40 ticks), never every tick.
        int changes = 0;
        for (long t = 1; t < 400; t++) if (RaiderLogic.backSide(7, t) != RaiderLogic.backSide(7, t - 1)) changes++;
        check(changes >= 9 && changes <= 10);

        // Vindicator flanking: group only, mid range, never in a patrol, with cooldown.
        long none = Long.MIN_VALUE;
        check(!RaiderLogic.flank(1, 8.0, false, 100, none));
        check(RaiderLogic.flank(2, 8.0, false, 100, none) && RaiderLogic.flank(5, 4.0, false, 100, none));
        check(!RaiderLogic.flank(3, 8.0, true, 100, none));
        check(!RaiderLogic.flank(3, 3.5, false, 100, none) && !RaiderLogic.flank(3, 12.0, false, 100, none));
        check(!RaiderLogic.flank(3, Double.NaN, false, 100, none));
        check(!RaiderLogic.flank(3, 8.0, false, 100 + RaiderLogic.FLANK_COOLDOWN_TICKS - 1, 100));
        check(RaiderLogic.flank(3, 8.0, false, 100 + RaiderLogic.FLANK_COOLDOWN_TICKS, 100));
        check(RaiderLogic.flank(3, 8.0, false, 50, 100));
        check(RaiderLogic.flankArrived(80, 90) && RaiderLogic.flankArrived(-170, 170) && !RaiderLogic.flankArrived(0, 90));
        // Slots for a group of three vindicators: one front (vanilla charge), two on different sides.
        TacticsLogic.Slots slots = TacticsLogic.assignFlankSlots(new double[] {5, 40, -60});
        check(slots.angles()[0] == 0f && slots.order()[0] == 0);
        check(slots.angles()[1] == 90f && slots.angles()[2] == -90f);
        // A flanker circling from the front to its side slot never crosses the face of the target.
        for (double start = -170; start <= 170; start += 10) {
            for (float slot : new float[] {90f, -90f, 180f}) {
                double current = start;
                for (int step = 0; step < 6 && Math.abs(TacticsLogic.wrap(current - slot)) > 1e-6; step++) {
                    double next = TacticsLogic.circleWaypoint(current, slot);
                    check(Math.abs(TacticsLogic.wrap(next - current)) <= TacticsLogic.CIRCLE_STEP + 1e-9);
                    current = next;
                }
                check(RaiderLogic.flankArrived(current, slot));
            }
        }

        // Witch: allies (raid healing) are never treated as a threat.
        RaiderLogic.WitchMove v = RaiderLogic.WitchMove.VANILLA;
        check(RaiderLogic.witchMove(true, 2.0, 0.1, true, 0, 100, none) == v);
        check(RaiderLogic.witchMove(false, Double.NaN, 0.1, true, 0, 100, none) == v);
        check(RaiderLogic.witchMove(false, 8.0, 1.0, true, 0, 100, none) == v);
        check(RaiderLogic.witchMove(false, 4.0, 1.0, true, 0, 100, none) == RaiderLogic.WitchMove.BACK_OFF);
        check(RaiderLogic.witchMove(false, 8.0, 0.4, true, 0, 100, none) == RaiderLogic.WitchMove.RECOVER);
        check(RaiderLogic.witchMove(false, 11.0, 0.4, true, 0, 100, none) == v);
        // Recover cooldown; inside it a close target still means backing off.
        check(RaiderLogic.witchMove(false, 8.0, 0.4, true, 0, 150, 100) == v);
        check(RaiderLogic.witchMove(false, 3.0, 0.4, true, 0, 150, 100) == RaiderLogic.WitchMove.BACK_OFF);
        check(RaiderLogic.witchMove(false, 8.0, 0.4, true, 0, 100 + RaiderLogic.WITCH_RECOVER_COOLDOWN_TICKS, 100)
                == RaiderLogic.WitchMove.RECOVER);
        // Reposition after losing sight for a while, only within range.
        check(RaiderLogic.witchMove(false, 12.0, 1.0, false, RaiderLogic.WITCH_BLIND_TICKS, 100, none) == v);
        check(RaiderLogic.witchMove(false, 12.0, 1.0, false, RaiderLogic.WITCH_BLIND_TICKS + 1, 100, none)
                == RaiderLogic.WitchMove.REPOSITION);
        check(RaiderLogic.witchMove(false, 25.0, 1.0, false, 500, 100, none) == v);
        check(RaiderLogic.witchMoveTicks(RaiderLogic.WitchMove.RECOVER) > RaiderLogic.witchMoveTicks(RaiderLogic.WitchMove.BACK_OFF)
                && RaiderLogic.witchMoveTicks(v) == 0);
        check(RaiderLogic.witchFleeDistance(RaiderLogic.WitchMove.RECOVER) > RaiderLogic.witchFleeDistance(RaiderLogic.WitchMove.BACK_OFF));
        // A pressed, hurt witch over a long fight recovers at most once per cooldown.
        long lastRecover = none;
        int recovers = 0;
        for (long t = 0; t < 3000; t += 10) {
            if (RaiderLogic.witchMove(false, 6.0, 0.3, true, 0, t, lastRecover) == RaiderLogic.WitchMove.RECOVER) {
                lastRecover = t;
                recovers++;
            }
        }
        check(recovers == 3000 / RaiderLogic.WITCH_RECOVER_COOLDOWN_TICKS);
        // Config: own switches under the tactics master.
        java.util.Properties props = new java.util.Properties();
        check(ConfigLogic.tactic(props, ConfigLogic.TACTICS_PILLAGER) && ConfigLogic.tactic(props, ConfigLogic.TACTICS_WITCH));
        props.setProperty(ConfigLogic.TACTICS_VINDICATOR, "off");
        check(!ConfigLogic.tactic(props, ConfigLogic.TACTICS_VINDICATOR) && ConfigLogic.tactic(props, ConfigLogic.TACTICS_PILLAGER));
        props.setProperty(ConfigLogic.TACTICS, "false");
        check(!ConfigLogic.tactic(props, ConfigLogic.TACTICS_PILLAGER) && !ConfigLogic.tactic(props, ConfigLogic.TACTICS_WITCH));
    }

    /**
     * Shield reaction, low-health disengaging, the commit cap and the recover/hesitate rules of {@link GuardLogic},
     * driven with injected perception (bearings, distances, health, the shield flag) at the decision rates of the
     * simulation tiers (every 5, 10 or 40 ticks).
     */
    private static void guardLogic() {
        // ---- Budget: avoiding is capped, then the mob commits, then it may avoid again. ----
        GuardLogic.Budget budget = new GuardLogic.Budget();
        check(budget.mayAvoid(0) && !budget.committing(0));
        long t = 0;
        for (; budget.mayAvoid(t) && t < 1000; t += 5) budget.tick(t, true);
        check(t >= GuardLogic.AVOID_CAP_TICKS && t <= GuardLogic.AVOID_CAP_TICKS + 10);
        long committedAt = t - 5;   // the tick that crossed the cap
        check(budget.committing(t) && budget.commits() == 1 && budget.avoided() == 0);
        check(budget.committing(committedAt + GuardLogic.COMMIT_TICKS - 1));
        check(budget.mayAvoid(committedAt + GuardLogic.COMMIT_TICKS));
        // A mob that did not avoid for a long time starts with an empty budget; a long silence is not charged.
        GuardLogic.Budget fresh = new GuardLogic.Budget();
        for (long k = 0; k < 90; k += 10) fresh.tick(k, true);
        check(fresh.avoided() == 80);
        fresh.tick(90, false);
        fresh.tick(90 + GuardLogic.AVOID_FORGET_TICKS + 1, false);
        check(fresh.avoided() == 0);
        fresh.tick(5000, true);
        check(fresh.avoided() == 0 && fresh.mayAvoid(5000));
        // A slow tier (every 40 ticks) charges at most MAX_CHARGE_STEP per decision, so it cannot skip the rule.
        GuardLogic.Budget slow = new GuardLogic.Budget();
        slow.tick(0, true);
        slow.tick(40, true);
        check(slow.avoided() == GuardLogic.MAX_CHARGE_STEP);

        // ---- Shield, melee mobs: bearing 0 = straight in front of the target's facing. ----
        for (int interval : new int[] {5, 10, 40}) {
            GuardLogic.Shield shield = new GuardLogic.Shield();
            GuardLogic.Budget b = new GuardLogic.Budget();
            // Not blocking, behind or beside the shield, reckless, or far away: nothing special.
            check(shield.update(0, b, false, 0, 2.0, false, () -> true) == GuardLogic.ShieldStep.NONE);
            check(shield.update(5, b, true, 120, 2.0, false, () -> true) == GuardLogic.ShieldStep.NONE);
            check(shield.update(10, b, true, -100, 2.0, false, () -> true) == GuardLogic.ShieldStep.NONE);
            check(shield.update(15, b, true, 0, 2.0, true, () -> true) == GuardLogic.ShieldStep.NONE);
            check(shield.update(20, b, true, 0, 9.0, false, () -> true) == GuardLogic.ShieldStep.NONE);
            // Shield up, in front, one block from the shield, no way round: it holds, and keeps holding.
            GuardLogic.Shield held = new GuardLogic.Shield();
            GuardLogic.Budget hb = new GuardLogic.Budget();
            int avoidingTicks = 0;
            long now = 1000;
            boolean sawCommit = false;
            long commitStart = -1;
            for (long k = 0; k < 400; k += interval) {
                GuardLogic.ShieldStep step = held.update(now + k, hb, true, 15, 2.0, false, () -> false);
                if (step == GuardLogic.ShieldStep.COMMIT) {
                    if (!sawCommit) commitStart = k;
                    sawCommit = true;
                } else if (!sawCommit) {
                    check(step == GuardLogic.ShieldStep.HOLD);   // never NONE: no frontal blow during the avoid time
                    avoidingTicks += interval;
                } else {
                    // The commit window is over: avoiding is allowed again, and it lasted the stated time.
                    check(step == GuardLogic.ShieldStep.HOLD && k - commitStart >= GuardLogic.COMMIT_TICKS - interval);
                    break;
                }
            }
            check(sawCommit && avoidingTicks >= GuardLogic.AVOID_CAP_TICKS - interval
                    && avoidingTicks <= GuardLogic.AVOID_CAP_TICKS + 2 * Math.max(interval, GuardLogic.MAX_CHARGE_STEP));
            check(held.holds() >= 1 && held.commits() == 1);
        }
        // With a way round the first answer is the side-step (40 ticks); the cooldown then holds it back from a second.
        GuardLogic.Shield side = new GuardLogic.Shield();
        GuardLogic.Budget sb = new GuardLogic.Budget();
        check(side.update(0, sb, true, 5, 4.0, false, () -> true) == GuardLogic.ShieldStep.SIDESTEP);
        int asked = 0;
        for (long k = 10; k < TacticsLogic.SHIELD_STEP_TICKS; k += 10) {
            check(side.update(k, sb, true, 5, 3.0, false, () -> true) == GuardLogic.ShieldStep.SIDESTEP);
        }
        // Step over, cooldown (60 from the start) still running: close to the shield it holds, farther it approaches.
        check(side.update(TacticsLogic.SHIELD_STEP_TICKS, sb, true, 5, 3.0, false, () -> false) == GuardLogic.ShieldStep.HOLD);
        check(side.update(TacticsLogic.SHIELD_STEP_TICKS + 10, sb, true, 5, 5.0, false, () -> false) == GuardLogic.ShieldStep.NONE);
        // The shield drops: the very next decision is NONE (the mob strikes), and nothing was charged to the cap.
        check(side.update(50, sb, false, 5, 3.0, false, () -> true) == GuardLogic.ShieldStep.NONE);
        check(side.sideSteps() == 1);
        // The way-round question is only asked when a side-step is allowed (cooldown over).
        int[] calls = {0};
        GuardLogic.Shield cool = new GuardLogic.Shield();
        GuardLogic.Budget cb = new GuardLogic.Budget();
        cool.update(0, cb, true, 5, 3.0, false, () -> { calls[0]++; return false; });
        cool.update(10, cb, true, 5, 3.0, false, () -> { calls[0]++; return false; });
        check(calls[0] == 1);
        cool.update(TacticsLogic.SHIELD_COOLDOWN_TICKS + 10, cb, true, 5, 3.0, false, () -> { calls[0]++; return false; });
        check(calls[0] == 2);
        check(GuardLogic.shieldCovers(true, 70) && !GuardLogic.shieldCovers(true, 71) && !GuardLogic.shieldCovers(false, 0));

        // ---- Fairness over a long fight: a shield held up for ever is answered with about 58 % avoiding and 42 % pressing (110 ticks, then 80). ----
        GuardLogic.Shield endless = new GuardLogic.Shield();
        GuardLogic.Budget eb = new GuardLogic.Budget();
        int avoid = 0, press = 0, longestAvoid = 0, run = 0;
        for (long k = 0; k < 1800; k += 10) {
            GuardLogic.ShieldStep step = endless.update(k, eb, true, 0, 2.5, false, () -> false);
            boolean avoiding = step == GuardLogic.ShieldStep.HOLD || step == GuardLogic.ShieldStep.SIDESTEP;
            if (avoiding) {
                avoid += 10;
                run += 10;
                longestAvoid = Math.max(longestAvoid, run);
            } else {
                press += 10;
                run = 0;
            }
        }
        check(longestAvoid <= GuardLogic.AVOID_CAP_TICKS + 20);
        check(press >= GuardLogic.COMMIT_TICKS * 8 && avoid <= 1800 * 0.62 && avoid >= 1800 * 0.50);

        // ---- Shield, archers: bow down for 30 ticks, one try at an angle, then shoot; resets when it was lowered. ----
        GuardLogic.Archer archer = new GuardLogic.Archer();
        GuardLogic.Budget ab = new GuardLogic.Budget();
        check(archer.update(0, ab, false, 0, 12.0) == GuardLogic.ArcherStep.SHOOT);
        check(archer.update(100, ab, true, 5, 3.0) == GuardLogic.ArcherStep.SHOOT);          // inside the retreat band
        check(archer.update(100, ab, true, 100, 12.0) == GuardLogic.ArcherStep.SHOOT);       // shield does not cover it
        long start = 1000;
        check(archer.update(start, ab, true, 5, 12.0) == GuardLogic.ArcherStep.HOLD_FIRE);
        check(archer.update(start + 10, ab, true, 5, 12.0) == GuardLogic.ArcherStep.HOLD_FIRE);
        check(archer.update(start + 20, ab, true, 5, 12.0) == GuardLogic.ArcherStep.HOLD_FIRE);
        check(archer.update(start + GuardLogic.ARCHER_HOLD_TICKS, ab, true, 5, 12.0) == GuardLogic.ArcherStep.ANGLE);
        archer.angleDone();
        check(archer.update(start + 40, ab, true, 5, 12.0) == GuardLogic.ArcherStep.SHOOT);
        check(archer.update(start + 50, ab, true, 5, 12.0) == GuardLogic.ArcherStep.SHOOT);
        check(archer.holds() == 1 && archer.angles() == 1);
        // Shield lowered for a while, raised again: a fresh episode.
        check(archer.update(start + 60, ab, false, 5, 12.0) == GuardLogic.ArcherStep.SHOOT);
        check(archer.update(start + 80, ab, false, 5, 12.0) == GuardLogic.ArcherStep.SHOOT);
        check(archer.update(start + 90, ab, true, 5, 12.0) == GuardLogic.ArcherStep.HOLD_FIRE);
        check(archer.holds() == 2);
        // A hold that the budget cap ends: shooting.
        GuardLogic.Archer capped = new GuardLogic.Archer();
        GuardLogic.Budget cap = new GuardLogic.Budget();
        for (long k = 0; k < 90; k += 10) cap.tick(k, true);
        cap.tick(100, true);
        check(cap.committing(100));
        check(capped.update(105, cap, true, 0, 12.0) == GuardLogic.ArcherStep.SHOOT);
        check(GuardLogic.angleGain(0, 11) && !GuardLogic.angleGain(0, 9) && GuardLogic.angleGain(-20, 60)
                && !GuardLogic.angleGain(60, 20));
        // However long the shield stays up, an archer spends at most hold + one move before it shoots.
        GuardLogic.Archer steady = new GuardLogic.Archer();
        GuardLogic.Budget stb = new GuardLogic.Budget();
        int nonShoot = 0;
        for (long k = 0; k < 600; k += 10) {
            GuardLogic.ArcherStep step = steady.update(k, stb, true, 0, 14.0);
            if (step == GuardLogic.ArcherStep.ANGLE) steady.angleDone();
            if (step != GuardLogic.ArcherStep.SHOOT) nonShoot += 10;
        }
        check(nonShoot <= GuardLogic.ARCHER_HOLD_TICKS + 20);

        // ---- Low health: who, when, and when it comes back. ----
        check(GuardLogic.lowHealthBelow(GuardLogic.Role.SKELETON) == 0.30);
        check(GuardLogic.lowHealthBelow(GuardLogic.Role.VINDICATOR) == 0.35);
        check(GuardLogic.lowHealthBelow(GuardLogic.Role.PILLAGER) == 0.40);
        check(GuardLogic.lowHealth(GuardLogic.Role.SKELETON, 5.9, 20, false));
        check(!GuardLogic.lowHealth(GuardLogic.Role.SKELETON, 6.1, 20, false));
        check(GuardLogic.lowHealth(GuardLogic.Role.SKELETON, 8.9, 20, true));     // hysteresis: recovered above 45 %
        check(!GuardLogic.lowHealth(GuardLogic.Role.SKELETON, 9.1, 20, true));
        check(!GuardLogic.lowHealth(GuardLogic.Role.VINDICATOR, 10, 0, false) && !GuardLogic.lowHealth(
                GuardLogic.Role.VINDICATOR, Double.NaN, 24, false));
        GuardLogic.Budget db = new GuardLogic.Budget();
        // A lone hurt vindicator starts; one with allies, a healthy one, one on cooldown or one that must commit do not.
        check(GuardLogic.startDisengage(GuardLogic.Role.VINDICATOR, 8, 24, true, 100, 0, db));
        check(!GuardLogic.startDisengage(GuardLogic.Role.VINDICATOR, 8, 24, false, 100, 0, db));
        check(!GuardLogic.startDisengage(GuardLogic.Role.VINDICATOR, 20, 24, true, 100, 0, db));
        check(!GuardLogic.startDisengage(GuardLogic.Role.VINDICATOR, 8, 24, true, 100, 500, db));
        check(GuardLogic.startDisengage(GuardLogic.Role.SKELETON, 5, 20, false, 100, 0, db));   // skeletons need no group
        check(GuardLogic.startDisengage(GuardLogic.Role.PILLAGER, 9, 24, false, 100, 0, db));
        GuardLogic.Budget spent = new GuardLogic.Budget();
        spent.commit(100);
        check(!GuardLogic.startDisengage(GuardLogic.Role.VINDICATOR, 8, 24, true, 120, 0, spent));
        check(GuardLogic.startDisengage(GuardLogic.Role.VINDICATOR, 8, 24, true, 100 + GuardLogic.COMMIT_TICKS, 0, spent));
        // How it ends.
        GuardLogic.Budget eb2 = new GuardLogic.Budget();
        GuardLogic.Role v = GuardLogic.Role.VINDICATOR;
        check(GuardLogic.endDisengage(v, 8, 24, 0, 30, false, 0, eb2) == GuardLogic.DisengageEnd.NONE);
        check(GuardLogic.endDisengage(v, 8, 24, 0, 30, true, 0, eb2) == GuardLogic.DisengageEnd.REGROUPED);
        check(GuardLogic.endDisengage(v, 8, 24, 0, 30, false, GuardLogic.CORNERED_TICKS, eb2) == GuardLogic.DisengageEnd.CORNERED);
        check(GuardLogic.endDisengage(v, 20, 24, 0, 30, false, 0, eb2) == GuardLogic.DisengageEnd.RECOVERED);
        check(GuardLogic.endDisengage(v, 8, 24, 0, GuardLogic.DISENGAGE_MAX_TICKS, false, 0, eb2) == GuardLogic.DisengageEnd.TIMEOUT);
        // A disengage that is never ended by anything else is ended by the cap, before the timeout, and the mob then
        // commits for the commit window: the player cannot be kited for ever.
        GuardLogic.Budget kite = new GuardLogic.Budget();
        long endedAt = -1;
        GuardLogic.DisengageEnd why = GuardLogic.DisengageEnd.NONE;
        for (long k = 0; k < 400; k += 10) {
            kite.tick(k, true);
            why = GuardLogic.endDisengage(v, 8, 24, 0, k, false, 0, kite);
            if (why != GuardLogic.DisengageEnd.NONE) {
                endedAt = k;
                break;
            }
        }
        check(why == GuardLogic.DisengageEnd.CAPPED && endedAt >= 90 && endedAt <= 110 && endedAt < GuardLogic.DISENGAGE_MAX_TICKS);
        check(!GuardLogic.startDisengage(v, 8, 24, true, endedAt + 10, 0, kite));
        // The pillager: backs off to the far edge of its crossbow range when hurt, and only then.
        check(RaiderLogic.pillagerMove(RaiderLogic.PillagerMove.HOLD, 6.5, Double.NaN, true, false) == RaiderLogic.PillagerMove.HOLD);
        check(RaiderLogic.pillagerMove(RaiderLogic.PillagerMove.HOLD, 6.5, Double.NaN, true, true) == RaiderLogic.PillagerMove.BACK_OFF);
        check(RaiderLogic.pillagerMove(RaiderLogic.PillagerMove.BACK_OFF, 7.5, Double.NaN, true, true) == RaiderLogic.PillagerMove.BACK_OFF);
        check(RaiderLogic.pillagerMove(RaiderLogic.PillagerMove.BACK_OFF, 7.9, Double.NaN, true, true) == RaiderLogic.PillagerMove.HOLD);
        check(RaiderLogic.pillagerMove(RaiderLogic.PillagerMove.HOLD, 7.5, Double.NaN, false, true) == RaiderLogic.PillagerMove.HOLD);
        check(RaiderLogic.KEEP_RELEASE_HURT < 8.0 && RaiderLogic.pillagerMove(RaiderLogic.PillagerMove.HOLD, 4.9, Double.NaN, true)
                == RaiderLogic.PillagerMove.BACK_OFF);

        // ---- Recover beat and hesitation after the player's moves. ----
        check(!GuardLogic.bigReaction(12) && !GuardLogic.bigReaction(14) && GuardLogic.bigReaction(15) && GuardLogic.bigReaction(30));
        check(GuardLogic.RECOVER_TICKS == 25 && GuardLogic.RECOVER_TICKS < 40);   // fits inside one FAR-tier interval of 40
        check(GuardLogic.hesitates(0.0, 0) && GuardLogic.hesitates(35.9, 11));
        check(!GuardLogic.hesitates(36.1, 5) && !GuardLogic.hesitates(4.0, GuardLogic.HESITATE_TICKS) && !GuardLogic.hesitates(4.0, -1));
        // The pause plus the beat is bounded: the longest hook pause is 40 ticks, the beat 25, so a mob is back to
        // attacking within 65 ticks of the hit that started it, with no further input.
        check(TacticsLogic.MAX_HOOK_PAUSE_TICKS + GuardLogic.RECOVER_TICKS == 65);
        guardLogicFixes();
    }

    /** Follow-up checks: budget forgetting, reaction episodes, archer reset, retreat window, path answers, drop rules. */
    private static void guardLogicFixes() {
        // Budget: forgotten 200 ticks after the LAST avoiding decision, not after any decision.
        GuardLogic.Budget b = new GuardLogic.Budget();
        for (long k = 0; k <= 40; k += 10) b.tick(k, true);          // 40 ticks of avoiding
        check(b.avoided() == 40);
        for (long k = 50; k <= 230; k += 10) b.tick(k, false);       // 190 ticks without avoiding: still counted
        check(b.avoided() == 40);
        b.tick(241, false);                                          // more than 200 after the last avoid (t=40)
        check(b.avoided() == 0);
        // Separate short avoids less than 200 ticks apart keep adding up and end in a commit; further apart never do.
        GuardLogic.Budget near = new GuardLogic.Budget();
        long t = 0;
        for (int burst = 0; burst < 12 && near.mayAvoid(t); burst++) {
            for (int i = 0; i < 4; i++, t += 10) near.tick(t, true);
            for (int i = 0; i < 12; i++, t += 10) near.tick(t, false);   // 120 ticks quiet, then the next burst
        }
        check(near.commits() >= 1);
        GuardLogic.Budget far = new GuardLogic.Budget();
        t = 0;
        for (int burst = 0; burst < 12; burst++) {
            for (int i = 0; i < 4; i++, t += 10) far.tick(t, true);
            for (int i = 0; i < 25; i++, t += 10) far.tick(t, false);    // 250 ticks quiet
        }
        check(far.commits() == 0 && far.mayAvoid(t));
        // A commit empties the count and the forget clock.
        GuardLogic.Budget c = new GuardLogic.Budget();
        c.tick(0, true);
        c.commit(10);
        check(c.avoided() == 0 && c.committing(50) && !c.committing(10 + GuardLogic.COMMIT_TICKS));

        // Reaction episodes (keys are plain objects here). A stumble is 12 ticks, a stun 15, a knockdown 30.
        GuardLogic.Episodes ep = new GuardLogic.Episodes();
        Object mob = new Object(), mate = new Object(), other = new Object(), level = "overworld";
        Object zombie = "zombie", skeleton = "skeleton";
        // Chained stumbles are never big: no window, no hesitation, however long the chain.
        long now = 100;
        for (int i = 0; i < 6; i++, now += 12) ep.post(mob, zombie, 1, level, 0, 0, now, 12);
        check(ep.recoverWindowEnd(mob, now - 1) == 0);
        check(ep.recoverWindowEnd(mob, now + 5) == 0);
        check(ep.hesitateUntil(zombie, 2, level, 1, 1, now - 12) == 0);
        // A stun: nothing while it runs, a window for RECOVER_TICKS after it, the same value every time, then gone.
        ep.post(mob, zombie, 1, level, 10, 10, 1000, 15);
        check(ep.recoverWindowEnd(mob, 1005) == 0 && ep.recoverWindowEnd(mob, 1014) == 0);
        long end = ep.recoverWindowEnd(mob, 1015);
        check(end == 1015 + GuardLogic.RECOVER_TICKS && ep.recoverWindowEnd(mob, 1030) == end);
        check(ep.recoverWindowEnd(mob, end) == 0 && ep.recoverWindowEnd(mob, 1015) == 0);   // over, and forgotten
        // A hold: the first pause is big, renewals ahead of the end extend the same episode (one window, at the end).
        ep.post(mob, zombie, 1, level, 10, 10, 2000, 15);
        ep.post(mob, zombie, 1, level, 10, 10, 2008, 10);
        ep.post(mob, zombie, 1, level, 10, 10, 2016, 10);
        check(ep.recoverWindowEnd(mob, 2025) == 0);
        check(ep.recoverWindowEnd(mob, 2026) == 2026 + GuardLogic.RECOVER_TICKS);
        // Hit again inside the window: a new episode, no beat from the old one while the new one runs.
        ep.post(mob, zombie, 1, level, 10, 10, 2030, 12);
        check(ep.recoverWindowEnd(mob, 2035) == 0);
        check(ep.recoverWindowEnd(mob, 2042) == 0);   // the new one was a stumble: small
        // Hesitation: same type, other id, within 6 blocks, for 12 ticks after the fall; not the faller, not others.
        ep.post(mate, zombie, 7, level, 100, 100, 3000, 30);
        check(ep.hesitateUntil(zombie, 8, level, 103, 104, 3000) == 3000 + GuardLogic.HESITATE_TICKS);
        check(ep.hesitateUntil(zombie, 8, level, 103, 104, 3011) == 3000 + GuardLogic.HESITATE_TICKS);
        check(ep.hesitateUntil(zombie, 8, level, 103, 104, 3012) == 0);
        check(ep.hesitateUntil(zombie, 7, level, 100, 100, 3001) == 0);          // the one that went down
        check(ep.hesitateUntil(skeleton, 8, level, 103, 104, 3001) == 0);        // other type
        check(ep.hesitateUntil(zombie, 8, level, 107, 100, 3001) == 0);          // 7 blocks away
        check(ep.hesitateUntil(zombie, 8, "nether", 103, 104, 3001) == 0);       // other dimension
        ep.post(other, zombie, 9, level, 100, 100, 3002, 12);                    // a stumble next to it: nothing new
        check(ep.hesitateUntil(zombie, 8, level, 103, 104, 3013) == 0);
        ep.clear();
        check(ep.hesitateUntil(zombie, 8, level, 103, 104, 3001) == 0 && ep.recoverWindowEnd(mate, 3040) == 0);

        // Archer reset: after an unseen gap or a target change the next raising starts with a hold again.
        GuardLogic.Archer a = new GuardLogic.Archer();
        GuardLogic.Budget ab = new GuardLogic.Budget();
        check(a.update(0, ab, true, 0, 12.0) == GuardLogic.ArcherStep.HOLD_FIRE);
        check(a.update(30, ab, true, 0, 12.0) == GuardLogic.ArcherStep.ANGLE);
        a.angleDone();
        check(a.update(40, ab, true, 0, 12.0) == GuardLogic.ArcherStep.SHOOT);
        a.reset();
        check(a.update(50, ab, true, 0, 12.0) == GuardLogic.ArcherStep.HOLD_FIRE);
        check(a.update(80, ab, true, 0, 12.0) == GuardLogic.ArcherStep.ANGLE);

        // Skeleton retreat window: 100 ticks at most, then 200 ticks without; an end by recovery needs no cooldown.
        GuardLogic.HurtRetreat r = new GuardLogic.HurtRetreat();
        check(!r.allowed(0, false));
        check(r.allowed(10, true) && r.allowed(60, true) && r.allowed(109, true));
        check(!r.allowed(110, true));                                        // 100 ticks used up
        check(!r.allowed(200, true) && !r.allowed(309, true));               // cooldown (200 from the end)
        check(r.allowed(310, true) && r.windows() == 2);
        check(!r.allowed(320, false) && r.allowed(330, true));               // recovered at 320: may start again at once
        check(r.windows() == 3);

        // Answers of a budgeted walk request.
        check(GuardLogic.pathReaction(true, true) == GuardLogic.PathReaction.STARTED);
        check(GuardLogic.pathReaction(false, false) == GuardLogic.PathReaction.RETRY_LATER);   // refused: ask later
        check(GuardLogic.pathReaction(false, true) == GuardLogic.PathReaction.GIVE_UP);        // NO_PATH: end the move
        // A half-done combat move is dropped when a pause ends, only with the tactics switched on.
        check(GuardLogic.dropOnResume(true, true) && !GuardLogic.dropOnResume(false, true)
                && !GuardLogic.dropOnResume(true, false) && !GuardLogic.dropOnResume(false, false));
        // The shield test aid marks neither players (not even the operator) nor monsters, nor dead things.
        check(GuardLogic.markableForShield(false, false, true) && !GuardLogic.markableForShield(true, false, true)
                && !GuardLogic.markableForShield(false, true, true) && !GuardLogic.markableForShield(false, false, false));
    }

    private static void endermen() {
        long none = Long.MIN_VALUE;
        MonsterLogic.Hearing.Phase idle = MonsterLogic.Hearing.Phase.IDLE;
        check(EndermanLogic.step(idle, 20, 100, none) == EndermanLogic.Step.IDLE);
        check(EndermanLogic.step(null, 20, 100, none) == EndermanLogic.Step.IDLE);
        check(EndermanLogic.step(MonsterLogic.Hearing.Phase.TURN, 20, 100, none) == EndermanLogic.Step.TURN);
        check(EndermanLogic.step(MonsterLogic.Hearing.Phase.INVESTIGATE, 20, 100, none) == EndermanLogic.Step.DRIFT);
        check(EndermanLogic.step(MonsterLogic.Hearing.Phase.SEARCH, 20, 100, none) == EndermanLogic.Step.DRIFT);
        check(EndermanLogic.step(MonsterLogic.Hearing.Phase.INVESTIGATE, EndermanLogic.STANDOFF, 100, none) == EndermanLogic.Step.STOP);
        check(EndermanLogic.step(MonsterLogic.Hearing.Phase.INVESTIGATE, 2.0, 100, none) == EndermanLogic.Step.STOP);
        // Lingering wins until it runs out, whatever the phase.
        check(EndermanLogic.step(MonsterLogic.Hearing.Phase.INVESTIGATE, 20, 100, 150) == EndermanLogic.Step.LINGER);
        check(EndermanLogic.step(idle, 20, 149, 150) == EndermanLogic.Step.LINGER);
        check(EndermanLogic.step(idle, 20, 150, 150) == EndermanLogic.Step.IDLE);
        // More aloof than monsters, slower than a walk, stand-off well outside melee and stare-trigger range.
        check(!EndermanLogic.interested(MonsterLogic.HEARING_MIN_LOUDNESS) && EndermanLogic.interested(0.25f)
                && !EndermanLogic.interested(Float.NaN));
        check(EndermanLogic.DRIFT_SPEED < Locomotion.Gait.WALK.speed() && EndermanLogic.STANDOFF >= 5.0);
        // A simulated approach: drifting stops at the stand-off and never ends closer than it by more than one step.
        double distance = 20.0;
        long lingerUntil = none;
        long t = 0;
        for (; t < 400; t++) {
            EndermanLogic.Step step = EndermanLogic.step(MonsterLogic.Hearing.Phase.INVESTIGATE, distance, t, lingerUntil);
            if (step == EndermanLogic.Step.DRIFT) distance -= 0.2;
            if (step == EndermanLogic.Step.STOP) lingerUntil = t + EndermanLogic.LINGER_TICKS;
            if (step == EndermanLogic.Step.LINGER) break;
        }
        check(distance <= EndermanLogic.STANDOFF && distance > EndermanLogic.STANDOFF - 0.21 && lingerUntil != none);
        java.util.Properties props = new java.util.Properties();
        check(ConfigLogic.monster(props, ConfigLogic.ENDERMAN));
        props.setProperty(ConfigLogic.ENDERMAN, "false");
        check(!ConfigLogic.monster(props, ConfigLogic.ENDERMAN) && ConfigLogic.monster(props, ConfigLogic.ZOMBIE));
    }

    // Holding back for a calf in a flight: who waits, for how long, and everything that ends a hold.
    private static DeerLogic.FleeStep hold(double lag, double threat, boolean own, boolean free, boolean hurt,
                                           boolean cooldown, double atStart, long held, long waited) {
        return DeerLogic.fleeStep(lag, threat, own, free, hurt, cooldown, atStart, held, waited).step();
    }

    private static void deerHold() {
        DeerLogic.FleeStep run = DeerLogic.FleeStep.RUN, slow = DeerLogic.FleeStep.SLOW, wait = DeerLogic.FleeStep.WAIT;
        double nan = Double.NaN;
        // No calf behind: run.
        check(hold(0, 10, true, true, false, false, nan, 0, 0) == run);
        check(hold(nan, 10, true, true, false, false, nan, 0, 0) == run);
        // The own mother trots for a calf 3..7 behind and waits beyond 7, also without a known threat position.
        check(hold(5, 10, true, true, false, false, nan, 0, 0) == slow);
        check(hold(9, 10, true, true, false, false, nan, 0, 0) == wait);
        check(hold(9, nan, true, true, false, false, nan, 0, 0) == wait);
        // The wait is hard-capped; past the cap she runs.
        check(hold(9, 10, true, true, false, false, 10, 30, DeerLogic.WAIT_CAP_TICKS - 1) == wait);
        check(hold(9, 10, true, true, false, false, 10, 30, DeerLogic.WAIT_CAP_TICKS) == run);
        check(DeerLogic.fleeStep(9, 10, true, true, false, false, 10, 30, DeerLogic.WAIT_CAP_TICKS).reason()
                == DeerLogic.HoldReason.WAIT_CAP);
        // Another adult never waits for somebody else's calf and slows only briefly.
        check(hold(9, 10, false, true, false, false, nan, 0, 0) == slow);
        check(hold(9, 10, false, true, false, false, 10, DeerLogic.OTHER_SLOW_TICKS - 1, 0) == slow);
        check(hold(9, 10, false, true, false, false, 10, DeerLogic.OTHER_SLOW_TICKS, 0) == run);
        // A calf that cannot come (leashed, riding, stuck), damage in the herd, or the cooldown: full run.
        check(hold(9, 10, true, false, false, false, nan, 0, 0) == run);
        check(hold(9, 10, true, true, true, false, nan, 0, 0) == run);
        check(hold(9, 10, true, true, false, true, nan, 0, 0) == run);
        check(DeerLogic.fleeStep(9, 10, true, false, false, false, nan, 0, 0).reason() == DeerLogic.HoldReason.CALF_HELD);
        // Threat within THREAT_CLOSE, or closing in since the hold began: full run.
        check(hold(9, 3, true, true, false, false, nan, 0, 0) == run);
        check(hold(9, 4, true, true, false, false, nan, 0, 0) == run);
        check(hold(9, 8.4, true, true, false, false, 10, 10, 10) == run);
        check(hold(9, 8.6, true, true, false, false, 10, 10, 10) == wait);
        check(hold(9, 12, true, true, false, false, 10, 10, 10) == wait);
        // Cooldown starts only when a hold ends with the calf still behind, never when it caught up.
        DeerLogic.Flee capped = DeerLogic.fleeStep(9, 10, true, true, false, false, 10, 30, DeerLogic.WAIT_CAP_TICKS);
        check(DeerLogic.startsCooldown(wait, capped) && DeerLogic.startsCooldown(slow, capped));
        check(!DeerLogic.startsCooldown(run, capped));
        check(!DeerLogic.startsCooldown(wait, DeerLogic.fleeStep(1, 10, true, true, false, false, 10, 30, 30)));
        check(!DeerLogic.startsCooldown(wait, DeerLogic.fleeStep(9, 10, true, true, false, false, 10, 30, 3)));
        // Progress: a calf must get PROGRESS_MIN nearer per window.
        check(DeerLogic.progressing(9, 8.4) && !DeerLogic.progressing(9, 8.7) && !DeerLogic.progressing(9, 9.5));
        check(!DeerLogic.progressing(nan, 5) && !DeerLogic.progressing(9, nan));
        // A stuck calf as a sequence: hold, then it is not progressing, then everybody runs, and the cooldown holds.
        double lag = 9;
        long t = 0;
        DeerLogic.FleeStep step = run;
        boolean free = true, cooldown = false;
        double ref = lag;
        int heldTicks = 0;
        for (; t < 400; t++) {
            if (step != run && t % DeerLogic.PROGRESS_WINDOW_TICKS == 0 && t > 0) {
                free = DeerLogic.progressing(ref, lag);
                ref = lag;
            }
            DeerLogic.Flee f = DeerLogic.fleeStep(lag, 10, true, free, false, cooldown, 10, heldTicks, heldTicks);
            if (DeerLogic.startsCooldown(step, f)) cooldown = true;
            step = f.step();
            if (step != run) heldTicks++;
        }
        check(step == run && cooldown && heldTicks <= DeerLogic.PROGRESS_WINDOW_TICKS);
    }

    private static void deerFamily() {
        // Growth: newborn 0, half-way 0.5, adult 1, clamped below the vanilla start age.
        check(DeerLogic.growth(-24000) == 0f && DeerLogic.growth(0) == 1f && DeerLogic.growth(500) == 1f);
        check(Math.abs(DeerLogic.growth(-12000) - 0.5f) < 1e-6f && DeerLogic.growth(-40000) == 0f);
        check(DeerLogic.growthPercent(-24000) == 0 && DeerLogic.growthPercent(-6000) == 75
                && DeerLogic.growthPercent(0) == 100);
        float previous = -1f;
        for (int age = -24000; age <= 0; age += 1000) {
            float s = DeerLogic.fawnScale(DeerLogic.growth(age));
            check(s > previous && s >= DeerLogic.FAWN_SCALE_BIRTH && s <= DeerLogic.FAWN_SCALE_GROWN);
            previous = s;
        }
        check(DeerLogic.fawnScale(-1f) == DeerLogic.FAWN_SCALE_BIRTH
                && DeerLogic.fawnScale(2f) == DeerLogic.FAWN_SCALE_GROWN);

        // Mother: the doe when exactly one parent has antlers, else the first parent.
        check(DeerLogic.chooseMother(true, false) == 1 && DeerLogic.chooseMother(false, true) == 0);
        check(DeerLogic.chooseMother(false, false) == 0 && DeerLogic.chooseMother(true, true) == 0);

        // Calf modes with follow hysteresis.
        check(DeerLogic.calfMode(Double.NaN, false, false, false, false) == DeerLogic.CalfMode.NO_MOTHER);
        check(DeerLogic.calfMode(-1, true, false, true, false) == DeerLogic.CalfMode.NO_MOTHER);
        check(DeerLogic.calfMode(2, false, false, false, false) == DeerLogic.CalfMode.STAY);
        check(DeerLogic.calfMode(5, false, false, false, false) == DeerLogic.CalfMode.FOLLOW);
        check(DeerLogic.calfMode(2.5, false, false, false, true) == DeerLogic.CalfMode.FOLLOW);
        check(DeerLogic.calfMode(1.5, false, false, false, true) == DeerLogic.CalfMode.STAY);
        check(DeerLogic.calfMode(1, true, false, false, false) == DeerLogic.CalfMode.RUN_TO_MOTHER);
        check(DeerLogic.calfMode(1, false, true, true, false) == DeerLogic.CalfMode.RUN_TO_MOTHER);
        check(DeerLogic.calfMode(3, false, true, false, false) == DeerLogic.CalfMode.LIE_BY);
        check(DeerLogic.calfMode(6, false, true, false, false) == DeerLogic.CalfMode.FOLLOW);
        check(DeerLogic.calfGait(DeerLogic.CalfMode.RUN_TO_MOTHER, 1) == Locomotion.Gait.SPRINT);
        check(DeerLogic.calfGait(DeerLogic.CalfMode.FOLLOW, 5) == Locomotion.Gait.WALK);
        check(DeerLogic.calfGait(DeerLogic.CalfMode.FOLLOW, 12) == Locomotion.Gait.TROT);

        // Calls: only calm, separated calves (or orphans), with a cooldown.
        check(DeerLogic.calfCalls(DeerLogic.CalfMode.FOLLOW, 10, 100, 0));
        check(DeerLogic.calfCalls(DeerLogic.CalfMode.FOLLOW, 10, 100, 7)); // orphan count does not limit a calf with a mother
        check(!DeerLogic.calfCalls(DeerLogic.CalfMode.FOLLOW, 10, 20, 0));
        check(!DeerLogic.calfCalls(DeerLogic.CalfMode.FOLLOW, 5, 100, 0));
        check(!DeerLogic.calfCalls(DeerLogic.CalfMode.RUN_TO_MOTHER, 20, 100, 0));
        check(!DeerLogic.calfCalls(DeerLogic.CalfMode.STAY, 20, 100, 0));
        check(DeerLogic.calfCalls(DeerLogic.CalfMode.NO_MOTHER, Double.NaN, DeerLogic.CALL_COOLDOWN_TICKS, 0));
        // Orphan: a few calls with doubling gaps, then silence (only the normal ambient sound remains).
        check(!DeerLogic.calfCalls(DeerLogic.CalfMode.NO_MOTHER, Double.NaN, DeerLogic.CALL_COOLDOWN_TICKS, 1));
        check(DeerLogic.calfCalls(DeerLogic.CalfMode.NO_MOTHER, Double.NaN, 2L * DeerLogic.CALL_COOLDOWN_TICKS, 1));
        check(DeerLogic.calfCalls(DeerLogic.CalfMode.NO_MOTHER, Double.NaN, 4L * DeerLogic.CALL_COOLDOWN_TICKS, 2));
        check(!DeerLogic.calfCalls(DeerLogic.CalfMode.NO_MOTHER, Double.NaN, 1_000_000L, DeerLogic.ORPHAN_CALLS));
        check(!DeerLogic.calfCalls(DeerLogic.CalfMode.NO_MOTHER, Double.NaN, 1_000_000L, -1));
        int orphan = 0;
        long last = -1_000_000L;
        for (long t = 0; t < 24000; t += 20) {
            if (DeerLogic.calfCalls(DeerLogic.CalfMode.NO_MOTHER, Double.NaN, t - last, orphan)) {
                orphan++;
                last = t;
            }
        }
        check(orphan == DeerLogic.ORPHAN_CALLS);

        // Lag: counts only for a calf on the threat side of the adult; plain distance without a threat.
        check(DeerLogic.lagBehind(0, 0, 0, 6, 0, 20) == 6.0);
        check(DeerLogic.lagBehind(0, 0, 0, -6, 0, 20) == 0.0);
        check(DeerLogic.lagBehind(0, 0, 3, 4, Double.NaN, Double.NaN) == 5.0);
        deerHold();
        check(DeerLogic.fleeSpeed(DeerLogic.FleeStep.RUN, 1.6) == 1.6);
        check(DeerLogic.fleeSpeed(DeerLogic.FleeStep.SLOW, 1.6) == Locomotion.Gait.TROT.speed());
        check(DeerLogic.fleeSpeed(DeerLogic.FleeStep.SLOW, 0.9) == 0.9);
        check(DeerLogic.fleeSpeed(DeerLogic.FleeStep.WAIT, 1.6) == 0.0);
        check(DeerLogic.motherReturns(9) && !DeerLogic.motherReturns(8) && !DeerLogic.motherReturns(2));

        // Natural herds: never the first member, needs a free doe, about NATURAL_CALF_CHANCE of the rest.
        check(!DeerLogic.naturalCalf(0, 3, 0f) && !DeerLogic.naturalCalf(2, 0, 0f) && DeerLogic.naturalCalf(1, 1, 0.1f));
        check(!DeerLogic.naturalCalf(1, 1, DeerLogic.NATURAL_CALF_CHANCE));
        Random random = new Random(31);
        int calves = 0;
        for (int i = 0; i < 10000; i++) {
            if (DeerLogic.naturalCalf(1, 1, random.nextFloat())) calves++;
            int age = DeerLogic.naturalCalfAge(random.nextFloat());
            check(age >= DeerLogic.NATURAL_CALF_AGE_MIN && age < DeerLogic.NATURAL_CALF_AGE_MAX);
        }
        check(calves > 3200 && calves < 3800);
        check(DeerLogic.naturalCalfAge(0f) == -24000 && DeerLogic.naturalCalfAge(-5f) == -24000
                && DeerLogic.naturalCalfAge(5f) < DeerLogic.NATURAL_CALF_AGE_MAX);

        // Foster mother: nearest doe in range, else nearest adult, never a calf or anything out of range.
        double[] dist = {3, 5, 9, 30};
        boolean[] none = new boolean[4];
        check(DeerLogic.pickFoster(dist, new boolean[]{false, true, true, true},
                new boolean[]{false, true, false, false}, none, 4) == 2);
        check(DeerLogic.pickFoster(dist, new boolean[]{false, true, true, true},
                new boolean[]{false, true, true, false}, none, 4) == 1);
        check(DeerLogic.pickFoster(dist, new boolean[]{false, false, false, true},
                new boolean[]{false, false, false, false}, none, 4) == -1);
        check(DeerLogic.pickFoster(dist, new boolean[]{true, true, true, true},
                new boolean[]{false, false, false, false}, none, 0) == -1);
        check(DeerLogic.pickFoster(new double[]{Double.NaN}, new boolean[]{true}, new boolean[]{false},
                new boolean[]{false}, 1) == -1);
        // A doe with her own calf only when no free doe is in range; then the nearest doe; a free adult before a
        // busy one; and order does not matter (the nearest is found anywhere in the list, also past 8 entries).
        boolean[] all = {true, true, true, true};
        boolean[] does = new boolean[4];
        check(DeerLogic.pickFoster(dist, all, does, new boolean[]{true, true, false, false}, 4) == 2);
        check(DeerLogic.pickFoster(dist, all, does, new boolean[]{true, true, true, false}, 4) == 0);
        check(DeerLogic.pickFoster(dist, all, new boolean[]{true, true, true, true},
                new boolean[]{true, false, false, false}, 4) == 1);
        check(DeerLogic.pickFoster(dist, all, new boolean[]{true, true, true, true},
                new boolean[]{true, true, true, true}, 4) == 0);
        check(DeerLogic.pickFoster(dist, all, new boolean[]{true, false, true, true},
                new boolean[]{false, true, false, false}, 4) == 1);
        int many = 20;
        double[] far = new double[many];
        boolean[] manyAdult = new boolean[many];
        for (int i = 0; i < many; i++) {
            far[i] = 20 - i * 0.5;
            manyAdult[i] = true;
        }
        check(DeerLogic.pickFoster(far, manyAdult, new boolean[many], new boolean[many], many) == many - 1);

        // Adoption timing: a mother only out of reach keeps her calf for minutes, a dead or unknown one does not.
        check(!DeerLogic.shouldAdopt(true, false, DeerLogic.MOTHER_LOST_TICKS));
        check(!DeerLogic.shouldAdopt(true, false, DeerLogic.MOTHER_ABSENT_ADOPT_TICKS - 1));
        check(DeerLogic.shouldAdopt(true, false, DeerLogic.MOTHER_ABSENT_ADOPT_TICKS));
        check(!DeerLogic.shouldAdopt(true, true, DeerLogic.MOTHER_LOST_TICKS - 1));
        check(DeerLogic.shouldAdopt(true, true, DeerLogic.MOTHER_LOST_TICKS));
        check(DeerLogic.shouldAdopt(false, false, DeerLogic.MOTHER_LOST_TICKS));
        check(!DeerLogic.shouldAdopt(false, false, 0));
        check(DeerLogic.MOTHER_ABSENT_ADOPT_TICKS >= 20 * DeerLogic.MOTHER_LOST_TICKS);
    }

    private static void fishSchools() {
        SchoolLogic.Species cod = SchoolLogic.Species.COD;
        double[] out = new double[3];

        // Config: every fish switch on by default and in the default file; off by itself or with the water master.
        java.util.Properties water = new java.util.Properties();
        try {
            water.load(new java.io.StringReader(ConfigLogic.defaults()));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        for (String key : new String[] {ConfigLogic.WATER_COD, ConfigLogic.WATER_SALMON, ConfigLogic.WATER_TROPICAL,
                ConfigLogic.WATER_PUFFER}) {
            check("true".equals(water.getProperty(key)) && ConfigLogic.water(water, key));
            check(ConfigLogic.water(null, key) && ConfigLogic.water(new java.util.Properties(), key));
        }
        check("true".equals(water.getProperty(ConfigLogic.WATER)));
        water.setProperty(ConfigLogic.WATER_SALMON, "off");
        check(!ConfigLogic.water(water, ConfigLogic.WATER_SALMON) && ConfigLogic.water(water, ConfigLogic.WATER_COD));
        water.setProperty(ConfigLogic.WATER, "false");
        check(!ConfigLogic.water(water, ConfigLogic.WATER_COD));
        // The water switches are independent of the monster and animal masters.
        water.setProperty(ConfigLogic.WATER, "true");
        water.setProperty(ConfigLogic.MONSTERS, "false");
        water.setProperty(ConfigLogic.ANIMALS, "false");
        check(ConfigLogic.water(water, ConfigLogic.WATER_COD));

        // Separation: a neighbour almost on top pushes away; exactly on top still separates.
        SchoolLogic.Input in = new SchoolLogic.Input();
        in.count = 1;
        in.nx[0] = 0.3;
        SchoolLogic.steer(cod, in, out);
        check(out[0] < 0);
        check(Math.abs(Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]) - cod.cruise()) < 1e-9);
        in.nx[0] = 0;
        SchoolLogic.steer(cod, in, out);
        check(out[0] * out[0] + out[2] * out[2] > 0);

        // Cohesion: a group far away along +x pulls towards it.
        in = new SchoolLogic.Input();
        in.count = 3;
        for (int i = 0; i < 3; i++) {
            in.nx[i] = 4.5;
            in.nz[i] = i - 1;
        }
        SchoolLogic.steer(cod, in, out);
        check(out[0] > 0 && Math.abs(out[2]) < out[0]);
        // Inside the comfort radius there is no pull: only alignment and wander act (here none), so it keeps its course.
        in.nx[0] = 1.2;
        in.nx[1] = 1.2;
        in.nx[2] = 1.2;
        in.nz[0] = 0;
        in.nz[1] = 0.1;
        in.nz[2] = -0.1;
        in.vz = 0.05;
        SchoolLogic.steer(cod, in, out);
        check(out[2] > 0);

        // Alignment: neighbours swimming +z at a comfortable distance turn the fish to +z.
        in = new SchoolLogic.Input();
        in.count = 2;
        in.nx[0] = 1.2;
        in.nx[1] = -1.2;
        in.nvz[0] = 0.06;
        in.nvz[1] = 0.06;
        SchoolLogic.steer(cod, in, out);
        check(out[2] > 0.9 * cod.cruise());

        // Leader pull only beyond 1.5x the comfort distance.
        in = new SchoolLogic.Input();
        in.hasLeader = true;
        in.lz = 5;
        SchoolLogic.steer(cod, in, out);
        check(out[2] > 0);
        in.lz = 1;
        SchoolLogic.steer(cod, in, out);
        check(out[0] == 0 && out[1] == 0 && out[2] == 0);

        // Solitary pufferfish: no cohesion, alignment or leader, only spacing.
        in = new SchoolLogic.Input();
        in.count = 2;
        in.nx[0] = 4;
        in.nx[1] = 4.2;
        in.nvz[0] = 0.05;
        in.hasLeader = true;
        in.lx = 6;
        SchoolLogic.steer(SchoolLogic.Species.PUFFER, in, out);
        check(out[0] == 0 && out[1] == 0 && out[2] == 0);
        in.nx[0] = 1;
        SchoolLogic.steer(SchoolLogic.Species.PUFFER, in, out);
        check(out[0] < 0);
        check(Math.abs(Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2])
                - SchoolLogic.Species.PUFFER.cruise()) < 1e-9);

        // Flee uses the burst speed; the climb is capped.
        in = new SchoolLogic.Input();
        in.fx = 1;
        in.fleeWeight = SchoolLogic.FLEE_WEIGHT;
        SchoolLogic.steer(cod, in, out);
        check(Math.abs(Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]) - cod.burst()) < 1e-9);
        in = new SchoolLogic.Input();
        in.wy = 1;
        SchoolLogic.steer(cod, in, out);
        check(out[1] > 0 && out[0] == 0 && out[2] == 0);
        in.wx = 1;
        in.wy = 5;
        SchoolLogic.steer(cod, in, out);
        check(out[1] <= Math.sqrt(out[0] * out[0] + out[2] * out[2]) * SchoolLogic.MAX_CLIMB + 1e-9);

        // Garbage in, finite out.
        in = new SchoolLogic.Input();
        in.count = 99;
        in.wx = Double.NaN;
        in.ax = Double.POSITIVE_INFINITY;
        in.depthBias = Double.NaN;
        in.fleeWeight = Double.NaN;
        in.cohesionBoost = Double.NaN;
        in.nx[2] = Double.NaN;
        SchoolLogic.steer(cod, in, out);
        check(Double.isFinite(out[0]) && Double.isFinite(out[1]) && Double.isFinite(out[2]));
        in = new SchoolLogic.Input();
        in.count = -3;
        SchoolLogic.steer(cod, in, out);
        check(out[0] == 0 && out[1] == 0 && out[2] == 0);

        // Velocity step: bounded turn and acceleration, exact arrival when close, sideways turn when reversed.
        Random random = new Random(5);
        double[] cur = new double[3], want = new double[3], next = new double[3];
        for (int i = 0; i < 2000; i++) {
            for (int k = 0; k < 3; k++) {
                cur[k] = (random.nextDouble() - 0.5) * 0.15;
                want[k] = (random.nextDouble() - 0.5) * 0.15;
            }
            int ticks = 1 + random.nextInt(2);
            SchoolLogic.velocityStep(cur, want, 9f, ticks, next);
            double cs = len(cur), ns = len(next);
            check(Double.isFinite(ns));
            check(Math.abs(ns - cs) <= SchoolLogic.MAX_ACCEL * 2 * ticks + 1e-9);
            if (cs >= 0.02 && ns > 1e-6) {
                double dot = (cur[0] * next[0] + cur[1] * next[1] + cur[2] * next[2]) / (cs * ns);
                double angle = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot))));
                check(angle <= 9.0 * ticks + 15.0);
            }
        }
        cur[0] = 0.06;
        cur[1] = 0;
        cur[2] = 0;
        want[0] = 0.061;
        want[1] = 0;
        want[2] = 0.001;
        SchoolLogic.velocityStep(cur, want, 9f, 1, next);
        check(Math.abs(next[0] - want[0]) < 1e-9 && Math.abs(next[2] - want[2]) < 1e-9);
        want[0] = -0.06;
        want[2] = 0;
        SchoolLogic.velocityStep(cur, want, 9f, 1, next);
        check(Math.abs(next[1]) < 1e-12 && next[2] != 0);
        SchoolLogic.velocityStep(cur, cur, 9f, 1, cur);
        check(Math.abs(cur[0] - 0.06) < 1e-12);

        // Wander: unit vector, identical for the whole school at a tick, slow, different between schools.
        double[] w1 = new double[3], w2 = new double[3];
        long seed = 0x5EEDL;
        double maxTurn = 0;
        int differ = 0;
        for (long t = 0; t < 4000; t++) {
            SchoolLogic.wander(seed, t, w1);
            check(Math.abs(len(w1) - 1.0) < 1e-9);
            check(Math.abs(w1[1]) <= Math.sin(Math.toRadians(12.0)) + 1e-9);
            SchoolLogic.wander(seed, t, w2);
            check(w1[0] == w2[0] && w1[1] == w2[1] && w1[2] == w2[2]);
            SchoolLogic.wander(seed, t + 1, w2);
            double dot = w1[0] * w2[0] + w1[1] * w2[1] + w1[2] * w2[2];
            maxTurn = Math.max(maxTurn, Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot)))));
            SchoolLogic.wander(seed + 77, t, w2);
            if (w1[0] * w2[0] + w1[2] * w2[2] < 0.9) differ++;
        }
        check(maxTurn < 3.0);
        check(differ > 1000);

        // Probes: unit vectors; forward follows the yaw convention (0 = +z, 90 = -x); up is above forward.
        double[] dirs = new double[SchoolLogic.PROBES * 3];
        SchoolLogic.probeDirections(0f, 0f, dirs);
        check(Math.abs(dirs[2] - 1.0) < 1e-9 && Math.abs(dirs[0]) < 1e-9);
        check(dirs[10] > 0 && dirs[13] < 0);
        check(dirs[3] > 0 && dirs[6] < 0);
        SchoolLogic.probeDirections(90f, 70f, dirs);
        check(dirs[0] < -0.5 * Math.cos(Math.toRadians(45)) + 1e-9);
        for (int i = 0; i < SchoolLogic.PROBES; i++) {
            check(Math.abs(Math.sqrt(dirs[i * 3] * dirs[i * 3] + dirs[i * 3 + 1] * dirs[i * 3 + 1]
                    + dirs[i * 3 + 2] * dirs[i * 3 + 2]) - 1.0) < 1e-9);
        }

        // Avoidance: nothing blocked, side blocked, forward blocked (escape left or right), all blocked (turn back).
        SchoolLogic.probeDirections(0f, 0f, dirs);
        double[] av = new double[3];
        check(SchoolLogic.avoidance(0, dirs, true, false, av) == -1 && av[0] == 0 && av[1] == 0 && av[2] == 0);
        check(SchoolLogic.avoidance(SchoolLogic.LEFT, dirs, true, false, av) == -1 && av[0] < 0);
        check(SchoolLogic.avoidance(SchoolLogic.FORWARD, dirs, true, false, av) == 1 && av[0] > 0);
        check(SchoolLogic.avoidance(SchoolLogic.FORWARD, dirs, false, false, av) == 2 && av[0] < 0);
        check(SchoolLogic.avoidance(SchoolLogic.FORWARD | SchoolLogic.LEFT, dirs, true, false, av) == 2);
        check(SchoolLogic.avoidance(SchoolLogic.FORWARD | SchoolLogic.LEFT | SchoolLogic.RIGHT, dirs, true, true, av) == 4
                && av[1] < 0);
        check(SchoolLogic.avoidance(SchoolLogic.FORWARD | SchoolLogic.LEFT | SchoolLogic.RIGHT, dirs, true, false, av) == 3
                && av[1] > 0);
        check(SchoolLogic.avoidance(SchoolLogic.ALL_PROBES, dirs, true, false, av) == 5 && av[2] < -0.99);
        check(SchoolLogic.avoidance(-1, dirs, true, false, av) == 5);

        // Depth: surface right above pushes down hard, near the surface gently, bottom pushes up, thin layer neutral.
        check(SchoolLogic.depthBias(true, true, true) == 0.0);
        check(SchoolLogic.depthBias(false, false, true) < -0.5);
        check(SchoolLogic.depthBias(true, false, true) < 0 && SchoolLogic.depthBias(true, false, true) > -0.5);
        check(SchoolLogic.depthBias(true, true, false) > 0);
        check(SchoolLogic.depthBias(false, false, false) == 0.0);
        check(SchoolLogic.depthBias(true, false, false) == 0.0);

        // Threats: predators within 5, players within 4 or approaching within 12.
        check(SchoolLogic.threatened(true, 4.9, 0));
        check(!SchoolLogic.threatened(true, 5.1, 1));
        check(SchoolLogic.threatened(false, 3.9, 0));
        check(!SchoolLogic.threatened(false, 8, 0.02));
        check(SchoolLogic.threatened(false, 8, 0.06));
        check(!SchoolLogic.threatened(false, 12.5, 0.5));
        check(!SchoolLogic.threatened(false, Double.NaN, 1));
        check(!SchoolLogic.threatened(true, Double.POSITIVE_INFINITY, 1));
        check(!SchoolLogic.threatened(true, -1, 1));

        // Scatter: away from the threat, split by side of the school; centred fish pick a side from the seed.
        double[] sc = new double[3];
        int side = SchoolLogic.scatter(0, 0, 0, -5, 0, 0, 0, 0, -2, 1L, sc);
        check(sc[0] > 0 && Math.abs(len(sc) - 1) < 1e-9);
        check(side == 1 && sc[2] > 0);
        side = SchoolLogic.scatter(0, 0, -4, -5, 0, 0, 0, 0, -2, 1L, sc);
        check(side == -1 && sc[2] < 0 && sc[0] > 0);
        int sideA = SchoolLogic.scatter(0, 0, 0, -5, 0, 0, 0, 0, 0, 0L, sc);
        int sideB = SchoolLogic.scatter(0, 0, 0, -5, 0, 0, 0, 0, 0, 1L, sc);
        check(sideA != sideB);
        SchoolLogic.scatter(1, 2, 3, 1, 2, 3, 1, 2, 3, 2L, sc);
        check(Math.abs(len(sc) - 1) < 1e-9);

        // Nearest-k partial selection.
        int[] pick = new int[3];
        double[] d2 = {9, 1, Double.NaN, 4, 0.5, 16};
        check(SchoolLogic.nearest(d2, d2.length, 3, pick) == 3);
        check(pick[0] == 4 && pick[1] == 1 && pick[2] == 3);
        check(SchoolLogic.nearest(d2, 2, 3, pick) == 2 && pick[0] == 1 && pick[1] == 0);
        check(SchoolLogic.nearest(d2, 99, 0, pick) == 0);
        for (int r = 0; r < 300; r++) {
            int count = random.nextInt(SchoolLogic.MAX_CANDIDATES + 1);
            double[] dd = new double[count];
            for (int i = 0; i < count; i++) dd[i] = random.nextDouble() * 100;
            int[] got = new int[SchoolLogic.MAX_NEIGHBOURS];
            int written = SchoolLogic.nearest(dd, count, SchoolLogic.MAX_NEIGHBOURS, got);
            double[] sorted = dd.clone();
            java.util.Arrays.sort(sorted);
            check(written == Math.min(count, SchoolLogic.MAX_NEIGHBOURS));
            for (int i = 0; i < written; i++) check(dd[got[i]] == sorted[i]);
        }

        // Spread, think tiers, facing.
        check(SchoolLogic.spread(new double[] {0, 2}, new double[] {0, 0}, new double[] {0, 0}, 2) == 1.0);
        check(SchoolLogic.spread(new double[] {5}, new double[] {5}, new double[] {5}, 1) == 0.0);
        check(SchoolLogic.searchRadius(cod) > cod.radius()
                && SchoolLogic.searchRadius(SchoolLogic.Species.PUFFER) == SchoolLogic.Species.PUFFER.radius());
        check(SchoolLogic.searchRadius(cod, true) > SchoolLogic.searchRadius(cod, false)
                && SchoolLogic.searchRadius(SchoolLogic.Species.PUFFER, true) == SchoolLogic.Species.PUFFER.radius());
        check(SchoolLogic.thinkInterval(Locomotion.Tier.FAR) == 0 && SchoolLogic.thinkInterval(null) == 0);
        check(SchoolLogic.thinkInterval(Locomotion.Tier.ACTIVE) < SchoolLogic.thinkInterval(Locomotion.Tier.NEAR));
        check(SchoolLogic.steerInterval(Locomotion.Tier.ACTIVE) == 1);
        check(Math.abs(SchoolLogic.yawOf(0, 1, 0f)) < 1e-4);
        check(Math.abs(SchoolLogic.yawOf(-1, 0, 0f) - 90f) < 1e-4);
        check(SchoolLogic.yawOf(0, 0, 33f) == 33f);
        check(SchoolLogic.pitchOf(1, 1, 0) > 44f && SchoolLogic.pitchOf(0, 0, 0) == 0f);

        // Tank: fish scattered through a 24x10x24 water box form a school, stay inside and below the surface, and
        // regroup after a scatter. Same think/steer cadence as the entity adapter (think every 5, steer every tick).
        for (SchoolLogic.Species species : new SchoolLogic.Species[] {SchoolLogic.Species.COD,
                SchoolLogic.Species.SALMON, SchoolLogic.Species.TROPICAL}) {
            for (long tankSeed = 1; tankSeed <= 3; tankSeed++) tank(species, tankSeed);
        }
        tankPuffers();
        for (SchoolLogic.Species species : new SchoolLogic.Species[] {SchoolLogic.Species.COD,
                SchoolLogic.Species.SALMON, SchoolLogic.Species.TROPICAL}) {
            straggler(species);
        }
    }

    // A fish split off beyond the social radius (but inside the search radius) swims back to a resting school.
    private static void straggler(SchoolLogic.Species species) {
        int n = 7;
        double[][] p = new double[n][3], v = new double[n][3];
        for (int i = 0; i < n - 1; i++) {
            p[i][0] = (i % 3) * 1.0;
            p[i][1] = (i / 3) * 1.0;
        }
        double offset = (species.radius() + SchoolLogic.searchRadius(species)) / 2;
        p[n - 1][0] = 1 + offset;
        SchoolLogic.Input f = new SchoolLogic.Input();
        double[] want = new double[3], d2 = new double[n];
        int[] pick = new int[SchoolLogic.MAX_NEIGHBOURS];
        double[][] next = new double[n][3];
        for (int t = 0; t < 600; t++) {
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    double dd = j == i ? Double.NaN : sq(p[j][0] - p[i][0]) + sq(p[j][1] - p[i][1]) + sq(p[j][2] - p[i][2]);
                    d2[j] = dd > sq(SchoolLogic.searchRadius(species)) ? Double.NaN : dd;
                }
                f.count = SchoolLogic.nearest(d2, n, SchoolLogic.MAX_NEIGHBOURS, pick);
                for (int k = 0; k < f.count; k++) {
                    f.nx[k] = p[pick[k]][0];
                    f.ny[k] = p[pick[k]][1];
                    f.nz[k] = p[pick[k]][2];
                    f.nvx[k] = v[pick[k]][0];
                    f.nvy[k] = v[pick[k]][1];
                    f.nvz[k] = v[pick[k]][2];
                }
                f.px = p[i][0];
                f.py = p[i][1];
                f.pz = p[i][2];
                f.vx = v[i][0];
                f.vy = v[i][1];
                f.vz = v[i][2];
                SchoolLogic.steer(species, f, want);
                SchoolLogic.velocityStep(v[i], want, species.turnDegrees(), 1, next[i]);
            }
            for (int i = 0; i < n; i++) {
                for (int k = 0; k < 3; k++) {
                    v[i][k] = next[i][k];
                    p[i][k] += v[i][k];
                }
            }
        }
        double cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < n - 1; i++) {
            cx += p[i][0];
            cy += p[i][1];
            cz += p[i][2];
        }
        cx /= n - 1;
        cy /= n - 1;
        cz /= n - 1;
        double d = Math.sqrt(sq(p[n - 1][0] - cx) + sq(p[n - 1][1] - cy) + sq(p[n - 1][2] - cz));
        check(offset > species.radius());
        check(d < species.radius());
    }

    private static final double TANK = 24, TANK_DEPTH = 10;

    private static boolean tankWater(double x, double y, double z) {
        return x > 0 && x < TANK && z > 0 && z < TANK && y > 0 && y < TANK_DEPTH;
    }

    // Returns {spread before, spread after schooling, spread right after scatter, spread after regroup}.
    private static double[] tank(SchoolLogic.Species species, long seed) {
        int n = 10;
        Random random = new Random(seed);
        double[][] p = new double[n][3], v = new double[n][3];
        SchoolLogic.Input[] in = new SchoolLogic.Input[n];
        boolean[][] flags = new boolean[n][2];
        for (int i = 0; i < n; i++) {
            p[i][0] = 2 + random.nextDouble() * 20;
            p[i][1] = 1.5 + random.nextDouble() * 6;
            p[i][2] = 2 + random.nextDouble() * 20;
            in[i] = new SchoolLogic.Input();
        }
        double[] xs = new double[n], ys = new double[n], zs = new double[n];
        double before = spreadOf(p, xs, ys, zs);
        double[] want = new double[3], dirs = new double[SchoolLogic.PROBES * 3], tmp = new double[3];
        double[] d2 = new double[n];
        int[] pick = new int[SchoolLogic.MAX_NEIGHBOURS];
        long scatterUntil = -1, regroupUntil = -1;
        double tx = 0, ty = 0, tz = 0;
        double afterSchool = 0, afterScatter = 0, regrouped = 0;
        for (long t = 0; t < 1600; t++) {
            if (t == 900) {
                // A predator appears at the school centre.
                spreadOf(p, xs, ys, zs);
                tx = mean(xs);
                ty = mean(ys);
                tz = mean(zs);
                scatterUntil = t + SchoolLogic.SCATTER_TICKS;
                regroupUntil = scatterUntil + SchoolLogic.REGROUP_TICKS;
            }
            for (int i = 0; i < n; i++) {
                if (Math.floorMod(t + i, 5) == 0) {
                    SchoolLogic.Input f = in[i];
                    int count = 0;
                    for (int j = 0; j < n; j++) {
                        double dd = j == i ? Double.NaN : sq(p[j][0] - p[i][0]) + sq(p[j][1] - p[i][1]) + sq(p[j][2] - p[i][2]);
                        d2[j] = dd > sq(SchoolLogic.searchRadius(species, t < regroupUntil)) ? Double.NaN : dd;
                    }
                    count = SchoolLogic.nearest(d2, n, SchoolLogic.MAX_NEIGHBOURS, pick);
                    f.count = count;
                    for (int k = 0; k < count; k++) {
                        f.nx[k] = p[pick[k]][0];
                        f.ny[k] = p[pick[k]][1];
                        f.nz[k] = p[pick[k]][2];
                        f.nvx[k] = v[pick[k]][0];
                        f.nvy[k] = v[pick[k]][1];
                        f.nvz[k] = v[pick[k]][2];
                    }
                    f.hasLeader = i != 0;
                    f.lx = p[0][0];
                    f.ly = p[0][1];
                    f.lz = p[0][2];
                    SchoolLogic.wander(42L, t, tmp);
                    f.wx = tmp[0];
                    f.wy = tmp[1];
                    f.wz = tmp[2];
                    SchoolLogic.probeDirections(SchoolLogic.yawOf(v[i][0], v[i][2], 0f),
                            SchoolLogic.pitchOf(v[i][0], v[i][1], v[i][2]), dirs);
                    int blocked = 0;
                    for (int k = 0; k < SchoolLogic.PROBES; k++) {
                        if (!tankWater(p[i][0] + dirs[k * 3] * SchoolLogic.PROBE_DISTANCE,
                                p[i][1] + dirs[k * 3 + 1] * SchoolLogic.PROBE_DISTANCE,
                                p[i][2] + dirs[k * 3 + 2] * SchoolLogic.PROBE_DISTANCE)) {
                            blocked |= 1 << k;
                        }
                    }
                    boolean above1 = tankWater(p[i][0], p[i][1] + 1, p[i][2]);
                    boolean above2 = above1 && tankWater(p[i][0], p[i][1] + 2, p[i][2]);
                    boolean below1 = tankWater(p[i][0], p[i][1] - 1, p[i][2]);
                    flags[i][0] = !above1;
                    flags[i][1] = !below1;
                    f.depthBias = SchoolLogic.depthBias(above1, above2, below1);
                    SchoolLogic.avoidance(blocked, dirs, (i & 1) == 0, !above1, tmp);
                    f.ax = tmp[0];
                    f.ay = tmp[1];
                    f.az = tmp[2];
                    if (t < scatterUntil) {
                        SchoolLogic.scatter(p[i][0], p[i][1], p[i][2], tx, ty, tz, mean(xs), mean(ys), mean(zs), i, tmp);
                        f.fx = tmp[0];
                        f.fy = tmp[1];
                        f.fz = tmp[2];
                        f.fleeWeight = SchoolLogic.FLEE_WEIGHT;
                        f.hasLeader = false;
                        f.cohesionBoost = 1;
                    } else {
                        f.fleeWeight = 0;
                        f.cohesionBoost = t < regroupUntil ? SchoolLogic.REGROUP_COHESION : 1;
                    }
                }
                SchoolLogic.Input f = in[i];
                f.px = p[i][0];
                f.py = p[i][1];
                f.pz = p[i][2];
                f.vx = v[i][0];
                f.vy = v[i][1];
                f.vz = v[i][2];
                SchoolLogic.steer(species, f, want);
                SchoolLogic.velocityStep(v[i], want, species.turnDegrees(), 1, v[i]);
                if (flags[i][0] && v[i][1] > 0) v[i][1] = 0;
                if (flags[i][1] && v[i][1] < 0) v[i][1] = 0;
                for (int k = 0; k < 3; k++) check(Double.isFinite(v[i][k]));
                check(len(v[i]) <= species.burst() + 1e-9);
                // Solid walls like the game: a move into a non-water cell is blocked on that axis.
                for (int k = 0; k < 3; k++) {
                    double old = p[i][k];
                    p[i][k] += v[i][k];
                    if (!tankWater(p[i][0], p[i][1], p[i][2])) {
                        p[i][k] = old;
                        v[i][k] = 0;
                    }
                }
                check(tankWater(p[i][0], p[i][1], p[i][2]));
            }
            // Mean spread over the 300 ticks before the scatter (a single instant could catch a turn at a wall).
            if (t >= 600 && t < 900) afterSchool += spreadOf(p, xs, ys, zs) / 300.0;
            if (t == 900 + SchoolLogic.SCATTER_TICKS) afterScatter = spreadOf(p, xs, ys, zs);
            if (t >= 1400) regrouped += spreadOf(p, xs, ys, zs) / 200.0;
        }
        // Formed a school: much tighter than the random start, and a real school (not one heap).
        check(afterSchool < before * 0.4);
        check(afterSchool < 2.5);
        double nn = meanNearest(p);
        check(nn > species.separation() * 0.5);
        // The scatter visibly opened the school and it closed again afterwards.
        check(afterScatter > afterSchool * 1.5);
        check(regrouped < afterScatter);
        check(regrouped < 2.5);
        // Kept away from the surface: no fish in the top half block at the end.
        for (int i = 0; i < n; i++) check(p[i][1] < TANK_DEPTH - 0.5);
        return new double[] {before, afterSchool, afterScatter, regrouped};
    }

    private static void tankPuffers() {
        int n = 4;
        double[][] p = {{10, 5, 10}, {10.3, 5, 10}, {10, 5.2, 10.4}, {10.2, 4.8, 9.8}};
        double[][] v = new double[n][3];
        SchoolLogic.Input f = new SchoolLogic.Input();
        double[] want = new double[3];
        for (int t = 0; t < 200; t++) {
            for (int i = 0; i < n; i++) {
                f.count = 0;
                for (int j = 0; j < n; j++) {
                    if (j == i) continue;
                    f.nx[f.count] = p[j][0];
                    f.ny[f.count] = p[j][1];
                    f.nz[f.count] = p[j][2];
                    f.count++;
                }
                f.px = p[i][0];
                f.py = p[i][1];
                f.pz = p[i][2];
                f.vx = v[i][0];
                f.vy = v[i][1];
                f.vz = v[i][2];
                SchoolLogic.steer(SchoolLogic.Species.PUFFER, f, want);
                SchoolLogic.velocityStep(v[i], want, SchoolLogic.Species.PUFFER.turnDegrees(), 1, v[i]);
                check(len(v[i]) <= SchoolLogic.Species.PUFFER.burst() + 1e-9);
                for (int k = 0; k < 3; k++) p[i][k] += v[i][k];
            }
        }
        // Spaced out to their personal distance and then left alone (no clumping).
        check(meanNearest(p) > SchoolLogic.Species.PUFFER.separation() * 0.8);
    }

    private static double spreadOf(double[][] p, double[] xs, double[] ys, double[] zs) {
        for (int i = 0; i < p.length; i++) {
            xs[i] = p[i][0];
            ys[i] = p[i][1];
            zs[i] = p[i][2];
        }
        return SchoolLogic.spread(xs, ys, zs, p.length);
    }

    private static double meanNearest(double[][] p) {
        double sum = 0;
        for (int i = 0; i < p.length; i++) {
            double best = Double.MAX_VALUE;
            for (int j = 0; j < p.length; j++) {
                if (j != i) best = Math.min(best, Math.sqrt(sq(p[i][0] - p[j][0]) + sq(p[i][1] - p[j][1]) + sq(p[i][2] - p[j][2])));
            }
            sum += best;
        }
        return sum / p.length;
    }

    private static double mean(double[] values) {
        double sum = 0;
        for (double value : values) sum += value;
        return sum / values.length;
    }

    private static double sq(double v) {
        return v * v;
    }

    private static double len(double[] v) {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private static void dolphinsAndSquid() {
        // Config: dolphin, squid and glow squid switches, default on, independent of each other.
        java.util.Properties props = new java.util.Properties();
        try {
            props.load(new java.io.StringReader(ConfigLogic.defaults()));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        for (String key : new String[] {ConfigLogic.WATER_DOLPHIN, ConfigLogic.WATER_SQUID, ConfigLogic.WATER_GLOW_SQUID}) {
            check("true".equals(props.getProperty(key)) && ConfigLogic.water(props, key) && ConfigLogic.water(null, key));
        }
        props.setProperty(ConfigLogic.WATER_SQUID, "no");
        check(!ConfigLogic.water(props, ConfigLogic.WATER_SQUID) && ConfigLogic.water(props, ConfigLogic.WATER_GLOW_SQUID));
        props.setProperty(ConfigLogic.WATER, "off");
        check(!ConfigLogic.water(props, ConfigLogic.WATER_DOLPHIN));

        // Pod: only a straggler with mates, past the cooldown and with plenty of air starts back.
        check(WaterLogic.podStraggler(1, 12, 0, 4800));
        check(!WaterLogic.podStraggler(0, 12, 0, 4800));
        check(!WaterLogic.podStraggler(2, WaterLogic.POD_STRAY, 0, 4800));
        check(!WaterLogic.podStraggler(2, 12, 1, 4800));
        check(!WaterLogic.podStraggler(2, 12, 0, WaterLogic.POD_MIN_AIR - 1));
        check(!WaterLogic.podStraggler(2, Double.NaN, 0, 4800));
        check(!WaterLogic.podStraggler(2, Double.POSITIVE_INFINITY, 0, 4800));
        check(WaterLogic.POD_MIN_AIR > 140 && WaterLogic.POD_ARRIVED < WaterLogic.POD_STRAY);
        check(WaterLogic.podProgress(2, 4, 10, false) == WaterLogic.PodStep.ARRIVED);
        check(WaterLogic.podProgress(2, 8, 10, false) == WaterLogic.PodStep.RETURN);
        check(WaterLogic.podProgress(2, 8, WaterLogic.POD_MAX_TICKS, false) == WaterLogic.PodStep.GIVE_UP);
        check(WaterLogic.podProgress(2, 8, 10, true) == WaterLogic.PodStep.GIVE_UP);
        check(WaterLogic.podProgress(0, 8, 10, false) == WaterLogic.PodStep.GIVE_UP);
        check(WaterLogic.podProgress(2, Double.NaN, 10, false) == WaterLogic.PodStep.GIVE_UP);
        double[] offset = new double[2];
        Random random = new Random(9);
        for (int i = 0; i < 500; i++) {
            long s = random.nextLong();
            WaterLogic.podOffset(s, offset);
            double r = Math.sqrt(offset[0] * offset[0] + offset[1] * offset[1]);
            check(r >= 1.5 - 1e-9 && r <= 3.1 + 1e-9);
            double[] again = new double[2];
            WaterLogic.podOffset(s, again);
            check(again[0] == offset[0] && again[1] == offset[1]);
        }

        // Squid threats: predators within 8, players within 6 (3 while sneaking).
        check(WaterLogic.squidThreat(true, 7.9, false) && !WaterLogic.squidThreat(true, 8.1, false));
        check(WaterLogic.squidThreat(false, 5.9, false) && !WaterLogic.squidThreat(false, 6.1, false));
        check(!WaterLogic.squidThreat(false, 4, true) && WaterLogic.squidThreat(false, 2.9, true));
        check(!WaterLogic.squidThreat(true, Double.NaN, false) && !WaterLogic.squidThreat(false, -1, false));

        // Drift: away from the threat, fixed horizontal speed, gentle vertical part, rotations stay horizontal.
        double[] d = new double[3];
        WaterLogic.squidDrift(0, 0, 0, -3, 0, 0, 0, 1L, d);
        check(d[0] > 0 && Math.abs(d[2]) < 1e-12 && d[1] == 0);
        check(Math.abs(Math.hypot(d[0], d[2]) - WaterLogic.SQUID_DRIFT) < 1e-12);
        WaterLogic.squidDrift(0, 0, 0, -3, -6, 0, 0, 1L, d);
        check(d[1] > 0 && d[1] <= WaterLogic.SQUID_DRIFT_VERTICAL + 1e-12);
        WaterLogic.squidDrift(0, 0, 0, -3, 0, 0, 60, 1L, d);
        check(d[0] > 0 && d[2] > 0 && Math.abs(Math.toDegrees(Math.atan2(d[2], d[0])) - 60) < 1e-6);
        WaterLogic.squidDrift(0, 0, 0, -3, 0, 0, -60, 1L, d);
        check(d[2] < 0);
        WaterLogic.squidDrift(1, 1, 1, 1, 1, 1, 0, 7L, d);
        check(Math.abs(Math.hypot(d[0], d[2]) - WaterLogic.SQUID_DRIFT) < 1e-12);
        WaterLogic.squidDrift(0, 0, 0, Double.NaN, 0, 0, 0, 7L, d);
        check(Double.isFinite(d[0]) && Double.isFinite(d[1]) && Double.isFinite(d[2]));
        // Gentler than vanilla's own random swim (0.2), and slower than its hurt flee.
        check(WaterLogic.SQUID_DRIFT < 0.2);
    }

    private static void drownedAndGuardian() {
        // Config: hearing, tactic and guardian switches, default on; the tactic also follows monsters.tactics.
        java.util.Properties props = new java.util.Properties();
        try {
            props.load(new java.io.StringReader(ConfigLogic.defaults()));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        check("true".equals(props.getProperty(ConfigLogic.DROWNED)) && ConfigLogic.monster(props, ConfigLogic.DROWNED));
        check("true".equals(props.getProperty(ConfigLogic.GUARDIAN)) && ConfigLogic.monster(props, ConfigLogic.GUARDIAN));
        check("true".equals(props.getProperty(ConfigLogic.TACTICS_DROWNED))
                && ConfigLogic.tactic(props, ConfigLogic.TACTICS_DROWNED));
        check(ConfigLogic.monster(null, ConfigLogic.DROWNED) && ConfigLogic.tactic(null, ConfigLogic.TACTICS_DROWNED));
        props.setProperty(ConfigLogic.TACTICS, "false");
        check(!ConfigLogic.tactic(props, ConfigLogic.TACTICS_DROWNED) && ConfigLogic.monster(props, ConfigLogic.DROWNED));
        props.setProperty(ConfigLogic.MONSTERS, "false");
        check(!ConfigLogic.monster(props, ConfigLogic.GUARDIAN) && !ConfigLogic.monster(props, ConfigLogic.DROWNED));

        // Drowned hearing: any noise at night; by day only in water, towards a noise in water.
        for (boolean in : new boolean[] {false, true}) {
            for (boolean noise : new boolean[] {false, true}) {
                check(WaterLogic.drownedHears(false, in, noise));
                check(WaterLogic.drownedHears(true, in, noise) == (in && noise));
            }
        }

        // Trident range: only while standing, start inside 4, keep going until 6.5, never on bad numbers.
        check(WaterLogic.drownedBackOff(false, 3.9, true) && !WaterLogic.drownedBackOff(false, 4.1, true));
        check(WaterLogic.drownedBackOff(true, 6.4, true) && !WaterLogic.drownedBackOff(true, 6.6, true));
        check(!WaterLogic.drownedBackOff(true, 2, false) && !WaterLogic.drownedBackOff(false, 2, false));
        check(!WaterLogic.drownedBackOff(false, Double.NaN, true) && !WaterLogic.drownedBackOff(true, -1, true));
        check(WaterLogic.DROWNED_BACK_OFF < WaterLogic.DROWNED_BACK_OFF_UNTIL
                && WaterLogic.DROWNED_BACK_OFF_UNTIL < WaterLogic.DROWNED_TRIDENT_RANGE);
        // Hysteresis: a distance wobbling around 4 to 6 switches backing on once and off once, not every tick.
        boolean backing = false;
        int switches = 0;
        for (int t = 0; t < 400; t++) {
            double d = t < 100 ? 8.0 - t * 0.05 : t < 300 ? 4.5 + Math.sin(t * 0.3) * 1.2 + (t - 100) * 0.0 : 7.5;
            boolean next = WaterLogic.drownedBackOff(backing, d, true);
            if (next != backing) switches++;
            backing = next;
        }
        check(switches == 2 && !backing);
        // Swim push: horizontal, away from the target, fixed size; zero straight above or with bad numbers.
        double[] n = new double[2];
        WaterLogic.drownedNudge(0, 0, 3, 4, n);
        check(n[0] < 0 && n[1] < 0 && Math.abs(Math.hypot(n[0], n[1]) - WaterLogic.DROWNED_SWIM_NUDGE) < 1e-12);
        WaterLogic.drownedNudge(1, 1, 1, 1, n);
        check(n[0] == 0 && n[1] == 0);
        WaterLogic.drownedNudge(0, 0, Double.NaN, 0, n);
        check(n[0] == 0 && n[1] == 0);
        Random random = new Random(21);
        for (int i = 0; i < 500; i++) {
            double px = random.nextGaussian() * 20, pz = random.nextGaussian() * 20;
            double tx = random.nextGaussian() * 20, tz = random.nextGaussian() * 20;
            WaterLogic.drownedNudge(px, pz, tx, tz, n);
            // Moving by the push never brings the drowned closer to the target.
            check(Math.hypot(px + n[0] - tx, pz + n[1] - tz) >= Math.hypot(px - tx, pz - tz) - 1e-12);
        }
        // Terminal speed under the swim drag (0.9 per tick) stays a gentle back-pedal, below a player's swim speed.
        check(WaterLogic.DROWNED_SWIM_NUDGE / (1 - 0.9) < 0.15);

        // Guardian: follows only in water, towards a noise in water, inside its restriction; loud enough only.
        check(WaterLogic.guardianMayFollow(true, true, true));
        check(!WaterLogic.guardianMayFollow(false, true, true) && !WaterLogic.guardianMayFollow(true, false, true)
                && !WaterLogic.guardianMayFollow(true, true, false));
        check(WaterLogic.guardianInterested(0.25f) && !WaterLogic.guardianInterested(0.24f));
        MonsterLogic.Hearing.Phase idle = MonsterLogic.Hearing.Phase.IDLE;
        check(WaterLogic.guardianStep(idle, 20, 100, Long.MIN_VALUE) == WaterLogic.GuardianStep.IDLE);
        check(WaterLogic.guardianStep(null, 20, 100, Long.MIN_VALUE) == WaterLogic.GuardianStep.IDLE);
        check(WaterLogic.guardianStep(MonsterLogic.Hearing.Phase.TURN, 20, 100, Long.MIN_VALUE)
                == WaterLogic.GuardianStep.TURN);
        check(WaterLogic.guardianStep(MonsterLogic.Hearing.Phase.INVESTIGATE, 8.1, 100, Long.MIN_VALUE)
                == WaterLogic.GuardianStep.DRIFT);
        check(WaterLogic.guardianStep(MonsterLogic.Hearing.Phase.INVESTIGATE, 8.0, 100, Long.MIN_VALUE)
                == WaterLogic.GuardianStep.STOP);
        check(WaterLogic.guardianStep(MonsterLogic.Hearing.Phase.SEARCH, 3, 100, Long.MIN_VALUE)
                == WaterLogic.GuardianStep.STOP);
        check(WaterLogic.guardianStep(MonsterLogic.Hearing.Phase.INVESTIGATE, Double.NaN, 100, Long.MIN_VALUE)
                == WaterLogic.GuardianStep.STOP);
        check(WaterLogic.guardianStep(MonsterLogic.Hearing.Phase.INVESTIGATE, 20, 100, 160)
                == WaterLogic.GuardianStep.LINGER);
        check(WaterLogic.guardianStep(idle, 20, 160, 160) == WaterLogic.GuardianStep.IDLE);
        // Drifting towards a noise never ends closer than the stand-off: simulate a straight approach at 0.07 b/t.
        double d = 20;
        WaterLogic.GuardianStep step = WaterLogic.GuardianStep.DRIFT;
        for (int t = 0; t < 1000 && step == WaterLogic.GuardianStep.DRIFT; t++) {
            step = WaterLogic.guardianStep(MonsterLogic.Hearing.Phase.INVESTIGATE, d, t, Long.MIN_VALUE);
            if (step == WaterLogic.GuardianStep.DRIFT) d -= 0.07;
        }
        check(step == WaterLogic.GuardianStep.STOP && d > WaterLogic.GUARDIAN_STANDOFF - 0.07 - 1e-9);
        check(WaterLogic.GUARDIAN_STANDOFF > EndermanLogic.STANDOFF && WaterLogic.GUARDIAN_SPEED < 1.0);
        // The brake leaves less than a third of the speed; coasting under drag 0.9 then stays below 1.5 blocks
        // from a fast 0.45 b/t.
        check(WaterLogic.GUARDIAN_BRAKE > 0 && WaterLogic.GUARDIAN_BRAKE < 1
                && 0.45 * WaterLogic.GUARDIAN_BRAKE / (1 - 0.9) < 1.5);
    }

    private static void waterQaFixes() {
        // Stagger: fish loaded together (consecutive ids, same tick) start thinking on different ticks, all within
        // one interval, so a fresh chunk does not think in lockstep.
        for (int interval : new int[] {5, 10}) {
            boolean[] used = new boolean[interval];
            for (int id = 100; id < 100 + interval; id++) {
                long first = AdapterMath.firstDecisionTick(1000, id, interval);
                check(first >= 1000 && first < 1000 + interval);
                used[(int) (first - 1000)] = true;
            }
            for (boolean u : used) check(u);
        }
        // Dolphin budget back-off: the retry lands on the entity's own stagger slot, 1-4 ticks ahead, where a fresh
        // budget grants it (instead of rerunning the full start check every tick).
        for (long now = 990; now < 1010; now++) {
            for (int id = 0; id < 9; id++) {
                long slot = PathBudget.nextSlot(now, id);
                check(slot > now && slot <= now + PathBudget.STAGGER && Math.floorMod(slot + id, PathBudget.STAGGER) == 0);
                check(new PathBudget(2).tryAcquire(slot, id, false));
            }
        }
        // Squid: a hit by a mob makes the drift yield for 100 ticks (checked every tick by the adapter).
        check(WaterLogic.squidYieldsToFlee(true, 0) && WaterLogic.squidYieldsToFlee(true, 99));
        check(!WaterLogic.squidYieldsToFlee(true, 100) && !WaterLogic.squidYieldsToFlee(false, 5));
        // Hurt timestamp ahead of tickCount (entity reloaded): no yield, the drift is not stuck.
        check(!WaterLogic.squidYieldsToFlee(true, -3));
        // Drowned by day: dry approach/search points are refused, wet ones allowed; at night everything is allowed.
        check(!WaterLogic.drownedWaypoint(true, false) && WaterLogic.drownedWaypoint(true, true));
        check(WaterLogic.drownedWaypoint(false, false) && WaterLogic.drownedWaypoint(false, true));
        neighbourScan();
        // Confined water: 2x2 and 3x3 tanks, a 2-wide canal and a 4x4 pool yield to vanilla; open water, a 3-wide
        // river and a big pool do not. Hysteresis: once confined, a 5x5 spot is not yet open, 4x6 is.
        check(SchoolLogic.confined(2, 2, false) && SchoolLogic.confined(3, 3, false));
        check(SchoolLogic.confined(2, 9, false) && SchoolLogic.confined(4, 4, false));
        check(!SchoolLogic.confined(9, 9, false) && !SchoolLogic.confined(3, 9, false) && !SchoolLogic.confined(5, 5, false));
        check(SchoolLogic.confined(5, 5, true) && SchoolLogic.confined(3, 9, true));
        check(!SchoolLogic.confined(4, 6, true) && !SchoolLogic.confined(9, 9, true));
        int full = 1 + 2 * SchoolLogic.CONFINE_PROBE;
        check(!SchoolLogic.confined(full, full, true));
        // Water current: push = normalized flow * 0.014; still or broken flow gives none. The drift reaches vanilla's
        // terminal speed (push / 0.1 = 0.14 b/t) and decays again in still water; several ticks at once equal single ticks.
        double[] push = new double[3];
        SchoolLogic.currentPush(3, 0, 4, push);
        check(Math.abs(push[0] - 0.6 * 0.014) < 1e-12 && push[1] == 0 && Math.abs(push[2] - 0.8 * 0.014) < 1e-12);
        SchoolLogic.currentPush(0, 0, 0, push);
        check(push[0] == 0 && push[1] == 0 && push[2] == 0);
        SchoolLogic.currentPush(Double.NaN, 1, 0, push);
        check(push[0] == 0 && push[1] == 0 && push[2] == 0);
        SchoolLogic.currentPush(1, 0, 0, push);
        double[] drift = new double[3];
        for (int t = 0; t < 200; t++) SchoolLogic.carry(drift, push, 1);
        check(Math.abs(drift[0] - 0.14) < 1e-6 && drift[1] == 0 && drift[2] == 0);
        double[] a = {0.05, 0.01, -0.02}, b = a.clone();
        SchoolLogic.carry(a, push, 2);
        SchoolLogic.carry(b, push, 1);
        SchoolLogic.carry(b, push, 1);
        check(Math.abs(a[0] - b[0]) < 1e-15 && Math.abs(a[1] - b[1]) < 1e-15 && Math.abs(a[2] - b[2]) < 1e-15);
        double[] still = new double[3];
        for (int t = 0; t < 60; t++) SchoolLogic.carry(drift, still, 1);
        check(Math.abs(drift[0]) < 0.14 * 0.002);
        double[] bad = {Double.NaN, Double.POSITIVE_INFINITY, 0};
        SchoolLogic.carry(bad, push, 1);
        check(bad[0] == 0 && bad[1] == 0);
    }

    private static void neighbourScan() {
        // offerNearest keeps exactly the k nearest of a stream, sorted, whatever the order (random sets vs sort).
        java.util.Random rnd = new java.util.Random(7);
        int k = SchoolLogic.MAX_NEIGHBOURS;
        for (int round = 0; round < 50; round++) {
            int size = 1 + rnd.nextInt(60);
            double[] all = new double[size];
            double[] best = new double[k];
            Object[] payload = new Object[k];
            int count = 0;
            for (int i = 0; i < size; i++) {
                all[i] = rnd.nextDouble() * 100;
                count = SchoolLogic.offerNearest(best, payload, count, k, all[i], i);
            }
            double[] original = all.clone();
            java.util.Arrays.sort(all);
            check(count == Math.min(k, size));
            for (int i = 0; i < count; i++) {
                check(best[i] == all[i]);
                check(original[(Integer) payload[i]] == best[i]);
            }
        }
        double[] b = new double[k];
        Object[] p = new Object[k];
        check(SchoolLogic.offerNearest(b, p, 0, k, Double.NaN, "x") == 0);
        check(SchoolLogic.offerNearest(b, p, 0, k, -1, "x") == 0);
        // Dense school: 20x15 fish 1 block apart, visited in x-sorted order (as entity storage does). The focal fish
        // in the middle must get a balanced neighbour set (mean offset ~0); the old "first 24 found" cap saw only
        // the western part and pulled the school west.
        double fx = 10, fz = 7;
        int count = 0;
        int visited = 0, taken = 0;
        double rate = SchoolLogic.scanRate(300);
        for (int x = 0; x < 20; x++) {
            for (int z = 0; z < 15; z++) {
                if (x == fx && z == fz) continue;
                double d2 = (x - fx) * (x - fx) + (z - fz) * (z - fz);
                visited++;
                if (!SchoolLogic.scanTakes(d2, 4.0 * 4.0, x * 100L + z, 1234L, rate)) continue;
                taken++;
                count = SchoolLogic.offerNearest(b, p, count, k, d2, new double[] {x - fx, z - fz});
            }
        }
        check(count == k);
        double mx = 0, mz = 0, oldX = 0;
        for (int i = 0; i < count; i++) {
            mx += ((double[]) p[i])[0];
            mz += ((double[]) p[i])[1];
            check(b[i] <= 2.0);
        }
        check(Math.abs(mx / count) < 0.5 && Math.abs(mz / count) < 0.5);
        int firstN = 0;
        for (int x = 0; x < 20 && firstN < SchoolLogic.MAX_CANDIDATES; x++) {
            for (int z = 0; z < 15 && firstN < SchoolLogic.MAX_CANDIDATES; z++) {
                oldX += x - fx;
                firstN++;
            }
        }
        check(oldX / firstN < -8);
        // Everything within the social radius is always taken; farther candidates are sampled at about the rate, and
        // the sample does not depend on the visiting order (a hash of candidate and tick).
        check(SchoolLogic.scanTakes(15.9, 16.0, 1, 1, 0.01) && !SchoolLogic.scanTakes(Double.NaN, 16, 1, 1, 1));
        check(SchoolLogic.scanRate(10) == 1.0 && Math.abs(SchoolLogic.scanRate(640) - 0.1) < 1e-9);
        int hits = 0;
        for (int id = 0; id < 10000; id++) if (SchoolLogic.scanTakes(100, 16, id, 77, 0.25)) hits++;
        check(hits > 2200 && hits < 2800);
        check(taken < visited);
    }

    // A goal at the priority of the vanilla random stroll: only that stroll yields to it at a tie.
    private static void goalTies() {
        // Same priority (7), shares MOVE: the idle stroll yields, any other tied goal still blocks (vanilla rule).
        check(!AdapterMath.goalBlocks(7, 7, true, true));
        check(AdapterMath.goalBlocks(7, 7, true, false));
        // Better priorities always block (go to beach 5, swim up 6, attack 2), stroll or not.
        check(AdapterMath.goalBlocks(7, 6, true, false) && AdapterMath.goalBlocks(7, 2, true, false));
        check(AdapterMath.goalBlocks(7, 5, true, true));
        // Worse priorities never block (look around 8), and nothing blocks without a shared flag.
        check(!AdapterMath.goalBlocks(7, 8, true, false) && !AdapterMath.goalBlocks(7, 8, true, true));
        check(!AdapterMath.goalBlocks(7, 2, false, false) && !AdapterMath.goalBlocks(7, 7, false, false));
        // The skeleton (3) keeps the vanilla tie with flee-sun and avoid-wolf (3): those still block it.
        check(AdapterMath.goalBlocks(3, 3, true, false));
        // Exhaustive: the rule equals vanilla's "better or equal blocks" except for the tied idle stroll.
        for (int own = 0; own < 10; own++) {
            for (int other = 0; other < 10; other++) {
                for (int bits = 0; bits < 4; bits++) {
                    boolean shares = (bits & 1) != 0, stroll = (bits & 2) != 0;
                    boolean vanilla = shares && other <= own;
                    check(AdapterMath.goalBlocks(own, other, shares, stroll) == (vanilla && !(stroll && other == own)));
                }
            }
        }
    }

    // A calf pressing against a mob that does not give way notices it and steps around.
    private static void calfSidestep() {
        int t = DeerLogic.CALF_STUCK_TICKS;
        // Pinned: no progress, no movement, long enough.
        check(DeerLogic.calfStuck(8.6, 8.6, 0.0, t));
        check(!DeerLogic.calfStuck(8.6, 8.6, 0.0, t - 1));
        // Shoving a standing deer along: a little progress and a little movement is still stuck.
        check(DeerLogic.calfStuck(8.6, 8.3, 0.4, t));
        // Real progress, or trailing a mother that walks away (moving but not closing), is not stuck.
        check(!DeerLogic.calfStuck(8.6, 8.0, 0.6, t) && !DeerLogic.calfStuck(8.6, 8.6, 3.0, t));
        check(!DeerLogic.calfStuck(Double.NaN, 1, 0, t) && !DeerLogic.calfStuck(-1, 1, 0, t)
                && !DeerLogic.calfStuck(5, Double.NaN, 0, t));
        // Sidestep: perpendicular SIDESTEP_WIDTH, forward SIDESTEP_AHEAD, sides opposite, any heading.
        java.util.Random random = new java.util.Random(23);
        for (int i = 0; i < 500; i++) {
            double dx = random.nextGaussian() * 10, dz = random.nextGaussian() * 10;
            double len = Math.hypot(dx, dz), fx = dx / len, fz = dz / len;
            double[] left = DeerLogic.sidestep(dx, dz, 1), right = DeerLogic.sidestep(dx, dz, -1);
            check(Math.abs(left[0] * fx + left[1] * fz - DeerLogic.SIDESTEP_AHEAD) < 1e-9);
            check(Math.abs(right[0] * fx + right[1] * fz - DeerLogic.SIDESTEP_AHEAD) < 1e-9);
            double sideL = -left[0] * fz + left[1] * fx, sideR = -right[0] * fz + right[1] * fx;
            check(Math.abs(sideL - DeerLogic.SIDESTEP_WIDTH) < 1e-9 && Math.abs(sideR + DeerLogic.SIDESTEP_WIDTH) < 1e-9);
        }
        // Mother in +x: side +1 steps to +z, one block ahead.
        double[] east = DeerLogic.sidestep(10, 0, 1);
        check(Math.abs(east[0] - DeerLogic.SIDESTEP_AHEAD) < 1e-9 && Math.abs(east[1] - DeerLogic.SIDESTEP_WIDTH) < 1e-9);
        // Degenerate (calf on top of her): a finite sideways step.
        double[] zero = DeerLogic.sidestep(0, 0, -1);
        check(zero[0] == -DeerLogic.SIDESTEP_WIDTH && zero[1] == 0.0);
    }

    private static void performanceTuning() {
        // Profile from the object-share string: lenient, unknown or missing values give balanced.
        check(PerformanceTuning.profile("performance") == PerformanceTuning.Profile.PERFORMANCE);
        check(PerformanceTuning.profile(" ULTRA ") == PerformanceTuning.Profile.ULTRA);
        check(PerformanceTuning.profile("balanced") == PerformanceTuning.Profile.BALANCED);
        check(PerformanceTuning.profile(null) == PerformanceTuning.Profile.BALANCED);
        check(PerformanceTuning.profile("bogus") == PerformanceTuning.Profile.BALANCED);
        check(PerformanceTuning.profile(Integer.valueOf(3)) == PerformanceTuning.Profile.BALANCED);
        check(PerformanceTuning.SHARE_KEY.equals("jonacraft_core:performance_profile"));
        // Mapping table (docs/design/PERFORMANCE.md).
        check(PerformanceTuning.defaults(PerformanceTuning.Profile.PERFORMANCE).fishThinkTicks() == 10);
        check(PerformanceTuning.defaults(PerformanceTuning.Profile.BALANCED).fishThinkTicks() == 5);
        check(PerformanceTuning.defaults(PerformanceTuning.Profile.ULTRA).fishThinkTicks() == 4);
        check(PerformanceTuning.defaults(null).fishThinkTicks() == SchoolLogic.DEFAULT_THINK_TICKS);
        // Balanced keeps exactly the behaviour from before the profile existed.
        for (Locomotion.Tier tier : Locomotion.Tier.values()) {
            check(SchoolLogic.thinkInterval(tier) == SchoolLogic.thinkInterval(tier,
                    PerformanceTuning.defaults(PerformanceTuning.Profile.BALANCED).fishThinkTicks()));
        }
        check(SchoolLogic.thinkInterval(Locomotion.Tier.ACTIVE) == 5 && SchoolLogic.thinkInterval(Locomotion.Tier.NEAR) == 10);
        check(SchoolLogic.thinkInterval(Locomotion.Tier.FAR, 10) == 0 && SchoolLogic.thinkInterval(null, 10) == 0);
        check(SchoolLogic.thinkInterval(Locomotion.Tier.NEAR, 10) == 20 && SchoolLogic.thinkInterval(Locomotion.Tier.ACTIVE, 0) == 1);
        // An explicit value always wins over every profile; unset, blank, "auto" or garbage follow the profile.
        java.util.Properties p = new java.util.Properties();
        for (PerformanceTuning.Profile profile : PerformanceTuning.Profile.values()) {
            check(PerformanceTuning.resolve(p, profile).equals(PerformanceTuning.defaults(profile)));
            check(PerformanceTuning.resolve(null, profile).equals(PerformanceTuning.defaults(profile)));
        }
        check(!PerformanceTuning.isExplicit(p, PerformanceTuning.FISH_THINK_TICKS));
        p.setProperty(PerformanceTuning.FISH_THINK_TICKS, " 7 ");
        check(PerformanceTuning.isExplicit(p, PerformanceTuning.FISH_THINK_TICKS));
        for (PerformanceTuning.Profile profile : PerformanceTuning.Profile.values()) {
            check(PerformanceTuning.resolve(p, profile).fishThinkTicks() == 7);
        }
        p.setProperty(PerformanceTuning.FISH_THINK_TICKS, "5");
        check(PerformanceTuning.resolve(p, PerformanceTuning.Profile.PERFORMANCE).fishThinkTicks() == 5);
        for (String loose : new String[]{"", "auto", "profile", "fast"}) {
            p.setProperty(PerformanceTuning.FISH_THINK_TICKS, loose);
            check(!PerformanceTuning.isExplicit(p, PerformanceTuning.FISH_THINK_TICKS));
            check(PerformanceTuning.resolve(p, PerformanceTuning.Profile.ULTRA).fishThinkTicks() == 4);
        }
        p.setProperty(PerformanceTuning.FISH_THINK_TICKS, "1000");
        check(PerformanceTuning.resolve(p, PerformanceTuning.Profile.BALANCED).fishThinkTicks() == PerformanceTuning.MAX_FISH_THINK);
        p.setProperty(PerformanceTuning.FISH_THINK_TICKS, "-3");
        check(PerformanceTuning.resolve(p, PerformanceTuning.Profile.BALANCED).fishThinkTicks() == PerformanceTuning.MIN_FISH_THINK);
        // The written default file leaves the knob commented out, so it follows the profile.
        java.util.Properties written = new java.util.Properties();
        try {
            written.load(new java.io.StringReader(ConfigLogic.defaults()));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        check(!PerformanceTuning.isExplicit(written, PerformanceTuning.FISH_THINK_TICKS));
        check(ConfigLogic.defaults().contains("#" + PerformanceTuning.FISH_THINK_TICKS + "="));
    }

    // ---- Needs in behaviour: water, sleep rhythm, home range ---------------------------------------------------

    /** Flat test world: ground surface at y=64 (feet cell 64), water columns with their surface block at y=63. */
    private static final class FakeWorld implements WaterSearch.Probe {
        final java.util.Set<Long> water = new java.util.HashSet<>();
        final java.util.Set<Long> unloaded = new java.util.HashSet<>();
        long probes;

        static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }
        void addWater(int x, int z) { water.add(key(x, z)); }
        boolean isWater(int x, int z) { return water.contains(key(x, z)); }

        @Override public boolean loaded(int x, int z) { return !unloaded.contains(key(x >> 4, z >> 4)); }
        @Override public int surface(int x, int z) {
            probes++;
            return 64;
        }
        @Override public boolean water(int x, int y, int z) { return y == 63 && isWater(x, z); }
        @Override public boolean standable(int x, int y, int z) { return y == 64 && !isWater(x, z); }
    }

    private static void needsBehaviour() {
        waterSearchGeometry();
        waterSweep();
        unreachableWater();
        waterPathLegs();
        herdAlarmEnds();
        needsDecisions();
        sleepRhythm();
        homeRange();
        drinkPastureOscillation();
        needsPersistence();
        needsFixes();
    }

    // A herd startled all at once (a noise woke everyone) must calm down: alarm spreads only from fresh first-hand
    // perception. Before the limit every member counted as first-hand for the whole flight and they kept each
    // other at fear 0.7 for ever (seen on the server).
    private static void herdAlarmEnds() {
        check(!DeerLogic.firstHandAlarm(Long.MIN_VALUE, 100));
        check(DeerLogic.firstHandAlarm(100, 100));
        check(DeerLogic.firstHandAlarm(100, 100 + DeerLogic.FIRST_HAND_TICKS));
        check(!DeerLogic.firstHandAlarm(100, 101 + DeerLogic.FIRST_HAND_TICKS));
        check(!DeerLogic.firstHandAlarm(200, 100)); // a future tick (clock reset) is not fresh
        int n = 6;
        long[] direct = new long[n];
        boolean[] fleeing = new boolean[n];
        java.util.Arrays.fill(direct, 0L);
        java.util.Arrays.fill(fleeing, true);
        long calm = -1;
        for (long now = 1; now < 2000 && calm < 0; now++) {
            boolean[] next = new boolean[n];
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    if (j != i && fleeing[j] && DeerLogic.firstHandAlarm(direct[j], now)) next[i] = true;
                }
            }
            fleeing = next;
            boolean any = false;
            for (boolean f : fleeing) any |= f;
            if (!any) calm = now;
        }
        check(calm > 0 && calm <= DeerLogic.FIRST_HAND_TICKS + 1);
    }

    // Partial paths: a leg only for water beyond the path range that the path brings clearly closer, capped.
    private static void waterPathLegs() {
        WaterSearch.PathVerdict reach = WaterSearch.PathVerdict.REACH, leg = WaterSearch.PathVerdict.LEG,
                no = WaterSearch.PathVerdict.UNREACHABLE;
        check(WaterSearch.pathVerdict(false, false, 28, 4, 24, 0) == no);
        check(WaterSearch.pathVerdict(true, true, 28, 0, 24, 0) == reach);
        check(WaterSearch.pathVerdict(true, true, 10, 0, 24, WaterSearch.MAX_LEGS) == reach);
        check(WaterSearch.pathVerdict(true, false, 28, 6, 24, 0) == leg);
        check(WaterSearch.pathVerdict(true, false, 21, 14, 24, 0) == leg); // just inside the margin
        // In range but incomplete: a fence or ring, never a leg.
        check(WaterSearch.pathVerdict(true, false, 15, 2, 24, 0) == no);
        // Beyond range but the path ends no closer (a wall across the way).
        check(WaterSearch.pathVerdict(true, false, 30, 26, 24, 0) == no);
        check(WaterSearch.pathVerdict(true, false, 30, 6, 24, WaterSearch.MAX_LEGS) == no);
        check(WaterSearch.pathVerdict(true, false, Double.NaN, 6, 24, 0) == no);
        check(WaterSearch.pathVerdict(true, false, 30, Double.NaN, 24, 0) == no);
        check(WaterSearch.pathVerdict(true, false, 30, 6, Double.NaN, 0) == no);
        // Walking legs always ends: each leg is >= LEG_GAIN closer and there are at most MAX_LEGS.
        java.util.Random random = new java.util.Random(7);
        for (int run = 0; run < 2000; run++) {
            double distance = 20 + random.nextDouble() * 40, range = 8 + random.nextDouble() * 32;
            int legs = 0;
            for (int step = 0; step < 100; step++) {
                double end = random.nextDouble() * distance * 1.2;
                WaterSearch.PathVerdict v = WaterSearch.pathVerdict(true, end < 1, distance, end, range, legs);
                if (v != leg) break;
                check(end <= distance - WaterSearch.LEG_GAIN);
                legs++;
                distance = end;
            }
            check(legs <= WaterSearch.MAX_LEGS);
        }
    }

    private static void waterSearchGeometry() {
        int total = 0;
        for (int r : new int[] {1, 2, 4, 8, 16, 32}) {
            check(WaterSearch.ringProbes(r) >= WaterSearch.MIN_RING_PROBES);
        }
        check(WaterSearch.totalProbes() > 300 && WaterSearch.totalProbes() < 600);
        check(WaterSearch.totalProbes(12) < WaterSearch.totalProbes(32) && WaterSearch.totalProbes(12) > 50);
        for (int i = 0; i < WaterSearch.totalProbes(); i++) {
            int[] d = WaterSearch.offset(i, 12345L);
            double dist = Math.hypot(d[0], d[1]);
            check(dist <= WaterSearch.MAX_RADIUS + 1);
            // Nearest rings first: the offset never shrinks by more than rounding from one ring to the next.
            check(d[0] == WaterSearch.offset(i, 12345L)[0] && d[1] == WaterSearch.offset(i, 12345L)[1]);
            total++;
        }
        check(total == WaterSearch.totalProbes());
        check(Math.hypot(WaterSearch.offset(0, 0)[0], WaterSearch.offset(0, 0)[1]) <= 1.5);
        // Individual phases spread herd members over different columns.
        int differ = 0;
        for (int i = 0; i < 100; i++) {
            int[] a = WaterSearch.offset(i, 0x9E3779B97F4A7C15L), b = WaterSearch.offset(i, 0x3C6EF372FE94F82AL);
            if (a[0] != b[0] || a[1] != b[1]) differ++;
        }
        check(differ > 30);
        // Drinking spot rule: water one or two blocks below the feet, never level with them or deeper.
        check(WaterSearch.drinkable(64, 63) && WaterSearch.drinkable(64, 62));
        check(!WaterSearch.drinkable(64, 64) && !WaterSearch.drinkable(64, 61) && !WaterSearch.drinkable(64, 65));
        check(WaterSearch.backoff(0) == 0 && WaterSearch.backoff(1) == 200 && WaterSearch.backoff(2) == 400);
        check(WaterSearch.backoff(6) == 4800 && WaterSearch.backoff(60) == 4800 && WaterSearch.backoff(-3) == 0);
        for (int f = 1; f < 20; f++) check(WaterSearch.backoff(f + 1) >= WaterSearch.backoff(f));
        HomeRange home = new HomeRange(0, 64, 0);
        check(WaterSearch.accept(new Spot(10, 64, 0), home, 56, false));
        check(!WaterSearch.accept(new Spot(100, 64, 0), home, 56, false));
        check(WaterSearch.accept(new Spot(100, 64, 0), home, 56, true));
        check(WaterSearch.accept(new Spot(100, 64, 0), null, 56, false) && !WaterSearch.accept(null, null, 56, true));
        FakeWorld world = new FakeWorld();
        world.addWater(5, 0);
        Spot shore = WaterSearch.drinkSpotNear(world, 5, 63, 0);
        check(shore != null && shore.y() == 64 && Math.abs(shore.x() - 5) + Math.abs(shore.z()) == 1);
        check(WaterSearch.waterBeside(world, shore.x(), 64, shore.z()) != null);
        check(WaterSearch.waterBeside(world, 20, 64, 20) == null);
        // A pond's interior is no shore.
        FakeWorld pond = new FakeWorld();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) pond.addWater(x, z);
        check(WaterSearch.drinkSpotNear(pond, 0, 63, 0) == null && WaterSearch.drinkSpotNear(pond, 3, 63, 0) != null);
    }

    private static void waterSweep() {
        // A narrow stream (one block wide, running north-south) 20 blocks east: found within a bounded number of
        // decisions, never more probe columns per decision than the budget.
        FakeWorld world = new FakeWorld();
        for (int z = -200; z <= 200; z++) world.addWater(20, z);
        for (long phase : new long[] {0L, 99L, -5L, 1L << 62}) {
            WaterSearch.Sweep sweep = new WaterSearch.Sweep();
            Spot found = null;
            int decisions = 0;
            long before = world.probes;
            while (found == null && decisions < 40) {
                long probesBefore = sweep.probes();
                found = sweep.step(world, 0, 64, 0, phase, WaterSearch.DEFAULT_PROBES, decisions * 40L, null, 56, false);
                check(sweep.probes() - probesBefore <= WaterSearch.DEFAULT_PROBES);
                decisions++;
            }
            check(found != null && decisions <= 25);
            check(world.probes - before <= (long) decisions * WaterSearch.DEFAULT_PROBES);
            check(Math.abs(found.x() - 20) == 1 && WaterSearch.waterBeside(world, found.x(), found.y(), found.z()) != null);
        }
        // Nothing within reach: the sweep ends, then waits before starting again (no permanent probing).
        FakeWorld dry = new FakeWorld();
        WaterSearch.Sweep sweep = new WaterSearch.Sweep();
        long t = 0;
        int calls = 0;
        while (!sweep.waiting(t) && calls < 1000) {
            check(sweep.step(dry, 0, 64, 0, 3L, WaterSearch.DEFAULT_PROBES, t, null, 56, false) == null);
            calls++;
            t += 40;
        }
        check(calls <= WaterSearch.totalProbes() / WaterSearch.DEFAULT_PROBES + 2);
        check(sweep.waiting(t) && sweep.retryAt() - t <= WaterSearch.EXHAUSTED_WAIT_TICKS);
        long probes = sweep.probes();
        check(sweep.step(dry, 0, 64, 0, 3L, WaterSearch.DEFAULT_PROBES, t + 10, null, 56, false) == null
                && sweep.probes() == probes);
        // Unloaded chunks are skipped without reading them.
        FakeWorld edge = new FakeWorld();
        for (int cx = -3; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++) if (cx != 0 || cz != 0) edge.unloaded.add(FakeWorld.key(cx, cz));
        for (int z = -40; z <= 40; z++) edge.addWater(20, z);
        WaterSearch.Sweep blind = new WaterSearch.Sweep();
        for (int i = 0; i < 40; i++) check(blind.step(edge, 8, 64, 8, 0L, WaterSearch.DEFAULT_PROBES, i * 40L, null, 56, false) == null);
        // Home range: water far outside the range plus margin is ignored unless the animal is desperate.
        FakeWorld far = new FakeWorld();
        for (int z = -100; z <= 100; z++) far.addWater(30, z);
        HomeRange home = new HomeRange(-60, 64, 0);
        WaterSearch.Sweep picky = new WaterSearch.Sweep();
        Spot got = null;
        for (int i = 0; i < 40 && got == null; i++) got = picky.step(far, 0, 64, 0, 0L, 24, i * 40L, home, 56, false);
        check(got == null);
        WaterSearch.Sweep desperate = new WaterSearch.Sweep();
        for (int i = 0; i < 40 && got == null; i++) got = desperate.step(far, 0, 64, 0, 0L, 24, i * 40L, home, 56, true);
        check(got != null);
        // Determinism: the same inputs give the same spot.
        WaterSearch.Sweep a = new WaterSearch.Sweep(), b = new WaterSearch.Sweep();
        Spot sa = null, sb = null;
        for (int i = 0; i < 40 && sa == null; i++) sa = a.step(world, 3, 64, -2, 77L, 24, i * 40L, null, 56, false);
        for (int i = 0; i < 40 && sb == null; i++) sb = b.step(world, 3, 64, -2, 77L, 24, i * 40L, null, 56, false);
        check(sa != null && sa.equals(sb));
    }

    // Water behind a fence: every path attempt fails. Over a whole day the number of attempts stays small and the
    // gaps between them grow; at most one attempt per decision.
    private static void unreachableWater() {
        FakeWorld world = new FakeWorld();
        for (int x = 14; x <= 24; x++) for (int z = -5; z <= 5; z++) world.addWater(x, z);
        WaterSearch.Sweep sweep = new WaterSearch.Sweep();
        AnimalMind mind = new AnimalMind(SpeciesProfile.deer(), Personality.NEUTRAL, new Needs(0.2f, 0.7f, 0.2f, 0f));
        int attempts = 0;
        long lastAttempt = Long.MIN_VALUE, lastGap = 0;
        int growing = 0;
        Status status = Status.RUNNING;
        for (long now = 0; now <= 24000; now += 40) {
            Spot seen = null;
            if (!sweep.waiting(now) && mind.bestWater(now) == null) {
                seen = sweep.step(world, 0, 64, 0, 5L, WaterSearch.DEFAULT_PROBES, now, null, 56, false);
                if (seen != null) mind.rememberWater(seen, now);
            }
            Decision d = mind.think(now, Activity.IDLE, new PerceptionSnapshot(0, 64, 0, 0f, null, seen, true), status);
            status = Status.RUNNING;
            if (d.action() == WildlifeAction.DRINK && d.target() != null) {
                // The adapter asks for one path: it never reaches the cell.
                attempts++;
                if (lastAttempt != Long.MIN_VALUE) {
                    long gap = now - lastAttempt;
                    if (gap >= lastGap) growing++;
                    lastGap = gap;
                }
                lastAttempt = now;
                sweep.failed(d.target(), now);
                mind.forgetWater(d.target());
                status = Status.BLOCKED;
            }
        }
        check(attempts >= 2 && attempts <= 24);
        check(growing >= attempts / 2);
        check(sweep.failures() == attempts);
        check(mind.needs().thirst() <= Needs.CATCH_UP_CEILING + 0.2f);
    }

    private static void needsDecisions() {
        SpeciesProfile deer = SpeciesProfile.deer();
        Spot grass = new Spot(4, 64, 0), water = new Spot(0, 64, 12);
        // A thirsty, safe animal goes for water.
        UtilitySelector s = new UtilitySelector(deer, Personality.NEUTRAL);
        Decision d = s.decide(0, new Needs(0f, 0.5f, 0f, 0f), new PerceptionSnapshot(0, 64, 0, 0f, null, water, true),
                new MemoryStore(), Status.RUNNING);
        check(d.action() == WildlifeAction.DRINK && water.equals(d.target()));
        // Thirst beats mild hunger, even with the grass right underfoot and the water further away.
        for (float hunger = 0.1f; hunger <= 0.4f; hunger += 0.05f) {
            d = new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(hunger, 0.5f, 0f, 0f),
                    new PerceptionSnapshot(0, 64, 0, 0f, grass, water, true), new MemoryStore(), Status.RUNNING);
            check(d.action() == WildlifeAction.DRINK);
        }
        // Real hunger still wins over slight thirst.
        d = new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0.8f, 0.15f, 0f, 0f),
                new PerceptionSnapshot(0, 64, 0, 0f, grass, water, true), new MemoryStore(), Status.RUNNING);
        check(d.action() == WildlifeAction.FORAGE);
        // Slight thirst alone does not send a deer to water, a herd member drinking does.
        d = new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0f, 0.09f, 0f, 0f),
                new PerceptionSnapshot(0, 64, 0, 0f, null, water, true), new MemoryStore(), Status.RUNNING);
        check(d.action() != WildlifeAction.DRINK);
        d = new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0f, 0.09f, 0f, 0f),
                new PerceptionSnapshot(0, 64, 0, 0f, null, water, true, true, 0f, false), new MemoryStore(), Status.RUNNING);
        check(d.action() == WildlifeAction.DRINK);
        d = new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0f, 0.05f, 0f, 0f),
                new PerceptionSnapshot(0, 64, 0, 0f, null, water, true, true, 0f, false), new MemoryStore(), Status.RUNNING);
        check(d.action() != WildlifeAction.DRINK);
        // Fear overrides everything: a drink in progress and a deep sleep both end in flight.
        AnimalMind drinker = new AnimalMind(deer, Personality.NEUTRAL, new Needs(0f, 0.6f, 0f, 0f));
        check(drinker.think(0, Activity.IDLE, new PerceptionSnapshot(0, 64, 0, 0f, null, water, true), Status.RUNNING)
                .action() == WildlifeAction.DRINK);
        check(drinker.think(40, Activity.DRINKING, new PerceptionSnapshot(0, 64, 0, 0f, null, water, true), Status.RUNNING)
                .action() == WildlifeAction.DRINK);
        check(drinker.think(80, Activity.DRINKING, new PerceptionSnapshot(0, 64, 0, 0.95f, null, water, true), Status.RUNNING)
                .action() == WildlifeAction.FLEE);
        AnimalMind sleeper = new AnimalMind(deer, Personality.NEUTRAL, new Needs(0f, 0f, 0.3f, 0f));
        PerceptionSnapshot night = new PerceptionSnapshot(0, 64, 0, 0f, null, null, true, false, 1f, false);
        check(sleeper.think(0, Activity.IDLE, night, Status.RUNNING).action() == WildlifeAction.REST);
        check(sleeper.think(80, Activity.RESTING, night, Status.RUNNING).action() == WildlifeAction.REST);
        sleeper.startle(0.9f);
        check(sleeper.think(160, Activity.RESTING, night, Status.RUNNING).action() == WildlifeAction.FLEE);
        check(sleeper.think(240, Activity.FLEEING, new PerceptionSnapshot(0, 64, 0, 0.9f, null, null, false, false, 1f, false),
                Status.RUNNING).action() == WildlifeAction.FLEE);
        // Rest: the sleep drive alone makes a rested deer lie down at night; the sentinel never lies down; without
        // a drive, behaviour is unchanged (no rest below the old fatigue gate).
        check(new UtilitySelector(deer, Personality.NEUTRAL).decide(0, Needs.CALM, night, new MemoryStore(), Status.RUNNING)
                .action() == WildlifeAction.REST);
        PerceptionSnapshot watch = new PerceptionSnapshot(0, 64, 0, 0f, null, null, true, false, 1f, true);
        check(new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0f, 0f, 0.9f, 0f), watch, new MemoryStore(),
                Status.RUNNING).action() != WildlifeAction.REST);
        check(new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0f, 0f, 0.05f, 0f),
                new PerceptionSnapshot(0, 64, 0, 0f, null, null, true), new MemoryStore(), Status.RUNNING)
                .action() != WildlifeAction.REST);
        check(new UtilitySelector(deer, Personality.NEUTRAL).decide(0, Needs.CALM,
                new PerceptionSnapshot(0, 64, 0, 0f, null, null, false, false, 1f, false), new MemoryStore(), Status.RUNNING)
                .action() != WildlifeAction.REST);
        // A hungry or thirsty deer gets up at night.
        check(new UtilitySelector(deer, Personality.NEUTRAL).decide(0, new Needs(0f, 0.9f, 0f, 0f),
                new PerceptionSnapshot(0, 64, 0, 0f, null, water, true, false, 1f, false), new MemoryStore(), Status.RUNNING)
                .action() == WildlifeAction.DRINK);
        // Rest reduces fatigue.
        AnimalMind tired = new AnimalMind(deer, Personality.NEUTRAL, new Needs(0f, 0f, 0.6f, 0f));
        check(tired.think(0, Activity.IDLE, night, Status.RUNNING).action() == WildlifeAction.REST);
        float before = tired.needs().fatigue();
        for (long t = 80; t <= 1200; t += 80) tired.think(t, Activity.RESTING, night, Status.RUNNING);
        check(tired.needs().fatigue() < before - 0.4f);
        // Overrides from saves or debug commands are sanitised.
        tired.override(new Needs(Float.NaN, 7f, -1f, 0f));
        check(tired.needs().hunger() == 0f && tired.needs().thirst() == 1f && tired.needs().fatigue() == 0f);
        tired.override(null);
        check(tired.needs().thirst() == 1f);
    }

    private static void sleepRhythm() {
        // Deer: awake at dawn and dusk, dozing at midday, deep sleep at midnight.
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.CREPUSCULAR, 0) == 0f);
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.CREPUSCULAR, 12500) == 0f);
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.CREPUSCULAR, 23000) == 0f);
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.CREPUSCULAR, 6000) == 0.5f);
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.CREPUSCULAR, 18000) == 1f);
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.CREPUSCULAR, 18000 + 24000L * 5) == 1f);
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.CREPUSCULAR, -6000) == 1f);
        // Wolves rest more by day than by night; farm animals sleep at night only.
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.DAY_RESTING, 6000) > RhythmLogic.sleepDrive(RhythmLogic.Pattern.DAY_RESTING, 18000));
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.DAY_RESTING, 6000) >= RhythmLogic.SLEEP_DRIVE);
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.DAY_RESTING, 18000) < RhythmLogic.SLEEP_DRIVE);
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.NIGHT_SLEEPING, 18000) == 1f);
        check(RhythmLogic.sleepDrive(RhythmLogic.Pattern.NIGHT_SLEEPING, 6000) == 0f);
        check(RhythmLogic.sleepDrive(null, 18000) == 0f);
        // Continuous: no jumps larger than a ramp step over a day sampled every 10 ticks.
        for (RhythmLogic.Pattern p : RhythmLogic.Pattern.values()) {
            float prev = RhythmLogic.sleepDrive(p, 0);
            for (long t = 10; t <= 24000; t += 10) {
                float v = RhythmLogic.sleepDrive(p, t);
                check(v >= 0f && v <= 1f && Math.abs(v - prev) <= 0.021f);
                prev = v;
            }
        }
        check(RhythmLogic.decisionInterval(40, true) == RhythmLogic.SLEEP_DECISION_TICKS);
        check(RhythmLogic.decisionInterval(10, false) == 10 && RhythmLogic.decisionInterval(200, true) == 200);
        check(RhythmLogic.decisionInterval(0, false) == 1);
        check(RhythmLogic.wakeLoudness(true) < RhythmLogic.wakeLoudness(false));
        // Sentinel: exactly one member of a herd finds itself the watch, whatever the order of its neighbour list;
        // stable within a watch; rotates over the night; a non-sentinel leaving changes nothing.
        Random random = new Random(42);
        long[] herd = new long[6];
        for (int i = 0; i < herd.length; i++) herd[i] = random.nextLong();
        java.util.Set<Integer> watchers = new java.util.HashSet<>();
        for (long t = 0; t < 24000; t += 600) {
            int keepers = 0, keeper = -1;
            for (int self = 0; self < herd.length; self++) {
                long[] view = new long[herd.length];
                view[0] = herd[self];
                int n = 1;
                for (int k = herd.length - 1; k >= 0; k--) if (k != self) view[n++] = herd[k];
                if (RhythmLogic.sentinel(view, n, t) == 0) {
                    keepers++;
                    keeper = self;
                }
            }
            check(keepers == 1);
            watchers.add(keeper);
            // Same watch for the rest of the slot.
            long slotEnd = (t / RhythmLogic.SENTINEL_TICKS + 1) * RhythmLogic.SENTINEL_TICKS - 1;
            check(RhythmLogic.sentinel(herd, herd.length, t) == RhythmLogic.sentinel(herd, herd.length, slotEnd));
            // Removing a member that is not the sentinel keeps the sentinel.
            int s = RhythmLogic.sentinel(herd, herd.length, t);
            int drop = (s + 1) % herd.length;
            long[] smaller = new long[herd.length - 1];
            for (int k = 0, j = 0; k < herd.length; k++) if (k != drop) smaller[j++] = herd[k];
            int s2 = RhythmLogic.sentinel(smaller, smaller.length, t);
            check(smaller[s2] == herd[s]);
        }
        check(watchers.size() >= 3);
        check(RhythmLogic.sentinel(herd, 1, 0) == -1 && RhythmLogic.sentinel(null, 5, 0) == -1);
        check(RhythmLogic.sentinel(herd, 99, 0) >= 0);
    }

    // A point animal over two simulated days: idle shifts, occasional scares that push it far out, the walk back.
    private static void homeRange() {
        HomeRange home = new HomeRange(100, 64, -50);
        double radius = HomeRange.DEER_RADIUS;
        check(HomeRange.returning(false, radius + 1, radius) && !HomeRange.returning(false, radius - 1, radius));
        check(HomeRange.returning(true, radius * 0.7, radius) && !HomeRange.returning(true, radius * 0.5, radius));
        check(!HomeRange.returning(true, Double.NaN, radius) && !HomeRange.returning(true, 50, 0));
        check(HomeRange.stale(null, 0, 0) && !HomeRange.stale(home, 100, -50) && HomeRange.stale(home, 1000, -50));
        check(HomeRange.stale(home, Double.NaN, 0));
        double[] leg = home.legToward(100.5 + 30, -49.5, 12);
        check(Math.abs(home.distanceTo(leg[0], leg[1]) - 18) < 1e-6);
        double[] end = home.legToward(100.5 + 5, -49.5, 12);
        check(home.distanceTo(end[0], end[1]) < 1e-6);
        Random random = new Random(9);
        double x = 100.5, z = -49.5;
        boolean returning = false;
        double maxCalm = 0;
        int scares = 0, back = 0;
        long scaredAt = -1;
        for (long t = 0; t < 48000; t += Locomotion.IDLE_SLOT_TICKS) {
            if (t % 6000 == 3000) {
                // A flight carries the animal 70 blocks out in a random direction.
                double a = random.nextDouble() * Math.PI * 2;
                x += Math.cos(a) * 70;
                z += Math.sin(a) * 70;
                scares++;
                scaredAt = t;
            }
            double d = home.distanceTo(x, z);
            returning = HomeRange.returning(returning, d, radius);
            if (returning) {
                double[] l = home.legToward(x, z, HomeRange.RETURN_LEG);
                x = l[0];
                z = l[1];
            } else {
                if (scaredAt >= 0) {
                    back++;
                    check(t - scaredAt <= 12L * Locomotion.IDLE_SLOT_TICKS);
                    scaredAt = -1;
                }
                if (HomeRange.shiftHome(d, radius)) {
                    double[] l = home.legToward(x, z, 5);
                    x = l[0];
                    z = l[1];
                } else {
                    x += random.nextGaussian() * 3;
                    z += random.nextGaussian() * 3;
                }
                maxCalm = Math.max(maxCalm, home.distanceTo(x, z));
            }
        }
        check(scares == 8 && back == scares);
        check(maxCalm <= radius + 12);
        // Blocked walk back: legs without progress are counted, progress resets the count.
        int stuck = 0;
        double prev = Double.NaN;
        for (int i = 0; i < HomeRange.MAX_STUCK_LEGS; i++) {
            stuck = HomeRange.stuckLegs(stuck, prev, 60.0);
            prev = 60.0;
        }
        check(stuck == HomeRange.MAX_STUCK_LEGS - 1 && HomeRange.stuckLegs(stuck, 60.0, 60.0) == HomeRange.MAX_STUCK_LEGS);
        check(HomeRange.stuckLegs(5, 60.0, 50.0) == 0 && HomeRange.stuckLegs(5, Double.NaN, 60.0) == 0);
        // Saved anchors: garbage is dropped.
        check(new HomeRange(1, 2, 3).equals(HomeRange.decode(new HomeRange(1, 2, 3).encode(), -64, 320)));
        check(HomeRange.decode(null, -64, 320) == null && HomeRange.decode(new int[] {1, 2}, -64, 320) == null);
        check(HomeRange.decode(new int[] {1, 2, 3, 4}, -64, 320) == null);
        check(HomeRange.decode(new int[] {40_000_000, 64, 0}, -64, 320) == null);
        check(HomeRange.decode(new int[] {0, 999, 0}, -64, 320) == null && HomeRange.decode(new int[] {0, -65, 0}, -64, 320) == null);
        check(HomeRange.decode(new int[] {Integer.MIN_VALUE, 64, 0}, -64, 320) == null);
    }

    // A deer between pasture and a pond over two days: one drink per need, no flicker between water and pasture.
    private static void drinkPastureOscillation() {
        SpeciesProfile deer = SpeciesProfile.deer();
        Spot grass = new Spot(0, 64, 0), water = new Spot(0, 64, 20);
        for (int seed = 0; seed < 8; seed++) {
            Random random = new Random(seed);
            AnimalMind mind = new AnimalMind(deer, Personality.NEUTRAL,
                    new Needs(random.nextFloat() * 0.5f, random.nextFloat() * 0.5f, 0.1f, 0f));
            WildlifeAction last = WildlifeAction.IDLE;
            long drinkStart = -1;
            int drinkEpisodes = 0;
            int quickReturns = 0;
            long lastDrinkEnd = Long.MIN_VALUE / 2;
            Activity activity = Activity.IDLE;
            Status status = Status.RUNNING;
            for (long t = 0; t <= 48000; t += 40) {
                Decision d = mind.think(t, activity, new PerceptionSnapshot(0, 64, 0, 0f, grass, water, true), status);
                status = Status.RUNNING;
                if (d.action() == WildlifeAction.DRINK && last != WildlifeAction.DRINK) {
                    drinkEpisodes++;
                    drinkStart = t;
                    if (t - lastDrinkEnd < 400) quickReturns++;
                }
                if (d.action() != WildlifeAction.DRINK && last == WildlifeAction.DRINK) {
                    lastDrinkEnd = t;
                    check(t - drinkStart >= 40);
                }
                activity = switch (d.action()) {
                    case DRINK -> Activity.DRINKING;
                    case FORAGE -> Activity.EATING;
                    case REST -> Activity.RESTING;
                    default -> Activity.IDLE;
                };
                if (d.action() == WildlifeAction.DRINK && mind.needs().thirst() <= UtilitySelector.QUENCHED) {
                    status = Status.COMPLETED;
                }
                if (d.action() == WildlifeAction.FORAGE && mind.needs().hunger() <= 0.02f) status = Status.COMPLETED;
                last = d.action();
            }
            // Thirst grows 1/18000 per tick (2.7 over two days); every drink takes off at least 0.1 of it, so there
            // are a handful of drinks a day, never a flicker of dozens.
            check(drinkEpisodes >= 2 && drinkEpisodes <= 24);
            check(quickReturns == 0);
            check(mind.needs().thirst() < 0.7f);
        }
    }

    private static void needsPersistence() {
        List<WaterSearch.Known> known = List.of(new WaterSearch.Known(10, 64, -3, 5000L, 0.9f),
                new WaterSearch.Known(-29_000_000, -10, 7, 1L << 40, 0.4f),
                new WaterSearch.Known(1, 2, 3, 0L, 1f), new WaterSearch.Known(9, 9, 9, 9L, 0.5f));
        int[] packed = WaterSearch.encode(known);
        check(packed.length == WaterSearch.SAVED_CAP * 6);
        List<WaterSearch.Known> back = WaterSearch.decode(packed, -64, 320, 1L << 41);
        check(back.size() == 3 && back.get(0).equals(known.get(0)) && back.get(1).equals(known.get(1)));
        // A tick in the future is clamped to now; garbage records are dropped.
        check(WaterSearch.decode(packed, -64, 320, 100L).get(1).tick() == 100L);
        int nan = Float.floatToIntBits(Float.NaN), big = Float.floatToIntBits(3f), zero = Float.floatToIntBits(0f);
        int[] garbage = {1, 64, 1, nan, 0, 0, 2, 64, 2, big, 0, 0, 3, 64, 3, zero, 0, 0, 50_000_000, 64, 0,
                Float.floatToIntBits(0.5f), 0, 0, 4, 999, 4, Float.floatToIntBits(0.5f), 0, 0,
                5, 64, 5, Float.floatToIntBits(0.5f), 0, 7, 6, 64};
        List<WaterSearch.Known> clean = WaterSearch.decode(garbage, -64, 320, 1000L);
        check(clean.size() == 1 && clean.get(0).x() == 5 && clean.get(0).tick() == 7L);
        check(WaterSearch.decode(null, -64, 320, 0).isEmpty() && WaterSearch.decode(new int[5], -64, 320, 0).isEmpty());
        check(WaterSearch.encode(null).length == 0 && WaterSearch.encode(List.of()).length == 0);
        // Mind round trip: needs and the best water survive; the restored memory still decays from its old tick.
        AnimalMind mind = new AnimalMind(SpeciesProfile.deer(), Personality.NEUTRAL, new Needs(0.3f, 0.6f, 0.2f, 0.5f));
        mind.rememberWater(new Spot(5, 64, 5), 1000);
        mind.rememberWater(new Spot(-7, 63, 2), 3000);
        mind.rememberFood(new Spot(1, 64, 1), 3000);
        long now = 4000;
        int[] saved = WaterSearch.encode(mind.knownWater(now));
        Needs needs = mind.needs();
        AnimalMind loaded = new AnimalMind(SpeciesProfile.deer(), Personality.NEUTRAL,
                new Needs(needs.hunger(), needs.thirst(), needs.fatigue(), 0f));
        loaded.restoreWater(WaterSearch.decode(saved, -64, 320, now), now);
        check(loaded.waterMemories(now) == 2 && loaded.bestWater(now).equals(mind.bestWater(now)));
        check(loaded.needs().thirst() == needs.thirst() && loaded.needs().fear() == 0f);
        check(Math.abs(loaded.memory().confidenceAt(MemoryStore.Type.WATER_LOCATION, 5, 64, 5, now)
                - mind.memory().confidenceAt(MemoryStore.Type.WATER_LOCATION, 5, 64, 5, now)) < 1e-6f);
        loaded.forgetWater(new Spot(5, 64, 5));
        check(loaded.waterMemories(now) == 1);
        loaded.restoreWater(null, now);
        check(loaded.knownWater(now).size() == 1);
        // More than three remembered: the saved set keeps the three most confident.
        for (int i = 0; i < 6; i++) loaded.rememberWater(new Spot(i * 3, 64, 40), 3000 + i * 100);
        List<WaterSearch.Known> top = loaded.knownWater(now);
        check(top.size() == WaterSearch.SAVED_CAP && top.get(0).confidence() >= top.get(2).confidence());
        // A memory too faint for the selector does not count as known water (the sweep may run again).
        AnimalMind faint = new AnimalMind(SpeciesProfile.deer(), Personality.NEUTRAL, Needs.CALM);
        faint.rememberWater(new Spot(1, 64, 1), 0);
        check(faint.bestWater(0) != null && faint.bestWater(MemoryStore.DURABLE_HALF_LIFE_TICKS * 2) == null);
        WaterSearch.Sweep fresh = new WaterSearch.Sweep();
        check(fresh.backoffLeft(1000) == 0 && !fresh.waiting(0));
        fresh.failed(new Spot(0, 0, 0), 100);
        check(fresh.backoffLeft(100) == WaterSearch.backoff(1) && fresh.backoffLeft(100_000) == 0);
        // Farm thirst: grows slowly, falls while drinking, never jumps to death on a long gap.
        check(FarmLogic.thirst(0f, 24000, false) <= Needs.CATCH_UP_CEILING);
        check(FarmLogic.thirst(0.2f, 1200, false) > 0.2f && FarmLogic.thirst(0.5f, 40, true) < 0.5f);
        check(FarmLogic.thirst(0.9f, 1_000_000, false) == 0.9f + 1200 * FarmLogic.THIRST_RATE
                || FarmLogic.thirst(0.9f, 1_000_000, false) <= 0.9f + 1e-6f);
        check(FarmLogic.thirst(Float.NaN, 100, false) >= 0f && FarmLogic.thirst(0.5f, -50, false) == 0.5f);
        check(FarmLogic.thirst(0.01f, 1000, true) == 0f);
        // MemoryStore.forget by place removes exactly that record.
        MemoryStore store = new MemoryStore();
        store.remember(new Entry(Type.WATER_LOCATION, 0, 1f, 0.8f, 1, 2, 3, true), 0);
        store.remember(new Entry(Type.FOOD_LOCATION, 0, 1f, 0.8f, 1, 2, 3, false), 0);
        check(store.forget(Type.WATER_LOCATION, 1, 2, 3) && !store.forget(Type.WATER_LOCATION, 1, 2, 3));
        check(store.recall(Type.FOOD_LOCATION, 0).size() == 1 && store.recall(Type.WATER_LOCATION, 0).isEmpty());
        // Config: every new switch defaults to on and is written to the default file.
        java.util.Properties none = new java.util.Properties();
        for (String key : new String[] {ConfigLogic.DEER_WATER, ConfigLogic.DEER_SLEEP, ConfigLogic.DEER_HOME,
                ConfigLogic.WOLF_WATER, ConfigLogic.WOLF_SLEEP, ConfigLogic.WOLF_HOME}) {
            check(ConfigLogic.flag(none.getProperty(key), true));
            check(ConfigLogic.defaults().contains(key + "=true"));
        }
        check(ConfigLogic.animal(none, ConfigLogic.ANIMAL_DRINK) && ConfigLogic.animal(none, ConfigLogic.ANIMAL_SLEEP));
        none.setProperty(ConfigLogic.ANIMALS, "false");
        check(!ConfigLogic.animal(none, ConfigLogic.ANIMAL_DRINK));
    }

    // ---- Fixes after the needs scan: fear gate, dawn, sentinel groups, read budget, banks, downhill, legs --------------

    /** Terrain over functions: feet height per column, water on top of a column, walkability, loaded chunks. Counts reads. */
    private static final class Terrain implements WaterSearch.Probe {
        java.util.function.IntBinaryOperator height = (x, z) -> 64;
        java.util.function.BiPredicate<Integer, Integer> water = (x, z) -> false;
        java.util.function.BiPredicate<Integer, Integer> walk = (x, z) -> true;
        java.util.function.BiPredicate<Integer, Integer> loadedAt = (x, z) -> true;
        long reads, unloadedReads;

        private void touch(int x, int z) { if (!loadedAt.test(x, z)) unloadedReads++; }
        @Override public boolean loaded(int x, int z) { return loadedAt.test(x, z); }
        @Override public int surface(int x, int z) {
            touch(x, z);
            reads += WaterSearch.READ_SURFACE;
            return height.applyAsInt(x, z);
        }
        @Override public boolean water(int x, int y, int z) {
            touch(x, z);
            reads += WaterSearch.READ_WATER;
            return water.test(x, z) && y == height.applyAsInt(x, z) - 1;
        }
        @Override public boolean standable(int x, int y, int z) {
            touch(x, z);
            reads += WaterSearch.READ_STANDABLE;
            return walk.test(x, z) && !water.test(x, z) && y == height.applyAsInt(x, z);
        }
    }

    private static void needsFixes() {
        stuckLegsCountOnlyStartedLegs();
        dimensionAndAnchorStamp();
        fearBeatsThirst();
        dawnWakes();
        sentinelGroups();
        readBudget();
        bankAlternatives();
        downhillLegs();
        sweepDetails();
        permanentThirstIsNotALoop();
        combatPause();
    }

    // Finding 1: idle ticks without a started leg (path budget refused, moveTo failed) must not count as stuck legs.
    private static void stuckLegsCountOnlyStartedLegs() {
        HomeRange.LegCounter c = new HomeRange.LegCounter();
        for (int i = 0; i < 1000; i++) check(!c.exhausted(60.0)); // refused ticks start nothing and commit nothing
        check(c.stuck() == 0);
        int started = 0;
        while (!c.exhausted(60.0) && started < 50) {
            c.started(60.0);
            started++;
        }
        check(started == HomeRange.MAX_STUCK_LEGS);
        // Progress resets the count; refusals in between change nothing.
        c.reset();
        for (int i = 0; i < 5; i++) c.started(60.0);
        check(c.stuck() == 4 && !c.exhausted(60.0));
        c.started(40.0);
        check(c.stuck() == 0);
        for (int i = 0; i < 100; i++) check(!c.exhausted(40.0));
        // A walk of 40 refused ticks followed by real legs: the anchor moves only after six real ones.
        HomeRange.LegCounter d = new HomeRange.LegCounter();
        int refused = 0, real = 0;
        for (int tick = 0; tick < 200 && !d.exhausted(55.0); tick++) {
            if (tick % 3 != 0) {
                refused++;
                continue;
            }
            d.started(55.0);
            real++;
        }
        check(real == HomeRange.MAX_STUCK_LEGS && refused > real);
    }

    // Finding 2 and 12: dimension key, anchor stamp, newest anchor wins.
    private static void dimensionAndAnchorStamp() {
        check(HomeRange.sameDimension(null, "minecraft:overworld") && HomeRange.sameDimension("", "minecraft:the_nether"));
        check(HomeRange.sameDimension("minecraft:overworld", "minecraft:overworld"));
        check(!HomeRange.sameDimension("minecraft:overworld", "minecraft:the_nether"));
        check(!HomeRange.sameDimension("minecraft:the_nether", "minecraft:overworld"));
        // An overworld anchor at 100 stays 100 blocks away in the nether: the stale test alone would keep it.
        HomeRange overworld = new HomeRange(100, 64, 100, 5L);
        check(!HomeRange.stale(overworld, 110, 100));
        check(!HomeRange.sameDimension("minecraft:overworld", "minecraft:the_nether"));
        HomeRange stamped = new HomeRange(1, 2, 3, (1L << 40) + 7);
        check(stamped.encode().length == 5 && stamped.equals(HomeRange.decode(stamped.encode(), -64, 320)));
        check(HomeRange.decode(new int[] {1, 2, 3}, -64, 320).stamp() == 0L);
        check(new HomeRange(1, 2, 3, -5L).stamp() == 0L);
        check(HomeRange.decode(new int[] {1, 2, 3, 4}, -64, 320) == null
                && HomeRange.decode(new int[] {1, 2, 3, 4, 5, 6}, -64, 320) == null);
        HomeRange old = new HomeRange(0, 64, 0, 100L), moved = new HomeRange(20, 64, 0, 900L);
        check(moved.newerThan(old) && !old.newerThan(moved) && !old.newerThan(old) && old.newerThan(null));
        check(!new HomeRange(5, 5, 5).newerThan(new HomeRange(6, 6, 6))); // two legacy anchors: nobody switches
        // A herd of 8 around a stuck member whose anchor moved: after one pass everybody within range has the newest.
        HomeRange[] anchors = new HomeRange[8];
        java.util.Arrays.fill(anchors, old);
        anchors[3] = moved;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < anchors.length; i++) {
                HomeRange newest = anchors[i];
                for (HomeRange other : anchors) {
                    if (other.newerThan(newest) && other.distanceTo(18, 0) <= HomeRange.DEER_RADIUS) newest = other;
                }
                anchors[i] = newest;
            }
        }
        for (HomeRange a : anchors) check(a.equals(moved));
    }

    // Finding 6: fear beats thirst and sleep while a threat is perceived.
    private static void fearBeatsThirst() {
        SpeciesProfile deer = SpeciesProfile.deer();
        Spot water = new Spot(0, 64, 12);
        for (float courage : new float[] {0f, 0.25f, 0.5f, 0.75f, 1f}) {
            Personality p = new Personality(0.5f, courage, 0.5f, 0.5f);
            Decision d = new UtilitySelector(deer, p).decide(0, new Needs(0f, 0.9f, 0f, 0.4f),
                    new PerceptionSnapshot(0, 64, 0, 0f, null, water, true), new MemoryStore(), Status.RUNNING);
            check(d.action() != WildlifeAction.DRINK); // thirst 0.9, fear 0.4
            d = new UtilitySelector(deer, p).decide(0, new Needs(0f, 0.9f, 0f, 0f),
                    new PerceptionSnapshot(0, 64, 0, 0.4f, null, water, true), new MemoryStore(), Status.RUNNING);
            check(d.action() != WildlifeAction.DRINK); // a seen threat of 0.4 alone
            d = new UtilitySelector(deer, p).decide(0, new Needs(0f, 0.9f, 0f, 0.1f),
                    new PerceptionSnapshot(0, 64, 0, 0.1f, null, water, true), new MemoryStore(), Status.RUNNING);
            check(d.action() == WildlifeAction.DRINK); // only a faint worry: still drinks
            d = new UtilitySelector(deer, p).decide(0, new Needs(0f, 0.2f, 0.5f, 0.4f),
                    new PerceptionSnapshot(0, 64, 0, 0f, null, null, true, false, 1f, false), new MemoryStore(), Status.RUNNING);
            check(d.action() != WildlifeAction.REST); // no lying down while afraid
        }
        // A drink in progress is interrupted by a threat that is still far below the flee threshold.
        AnimalMind mind = new AnimalMind(deer, Personality.NEUTRAL, new Needs(0f, 0.8f, 0f, 0f));
        PerceptionSnapshot calm = new PerceptionSnapshot(0, 64, 0, 0f, null, water, true);
        check(mind.think(0, Activity.IDLE, calm, Status.RUNNING).action() == WildlifeAction.DRINK);
        check(mind.think(40, Activity.MOVING, calm, Status.RUNNING).action() == WildlifeAction.DRINK);
        Decision interrupted = mind.think(80, Activity.MOVING, new PerceptionSnapshot(0, 64, 0, 0.4f, null, water, true),
                Status.RUNNING);
        check(interrupted.action() != WildlifeAction.DRINK);
        // After the threat is gone (fear decays) the deer drinks again.
        WildlifeAction last = interrupted.action();
        long t = 120;
        for (; t < 4000 && last != WildlifeAction.DRINK; t += 40) {
            last = mind.think(t, Activity.IDLE, calm, Status.RUNNING).action();
        }
        check(last == WildlifeAction.DRINK && t < 4000);
    }

    // Finding 7: a sleeper whose window ended rises (with a short individual margin) unless exhausted.
    private static void dawnWakes() {
        RhythmLogic.Pattern p = RhythmLogic.Pattern.CREPUSCULAR;
        check(!RhythmLogic.wakesAtWindowEnd(p, 18000, 0, 0f));
        check(!RhythmLogic.wakesAtWindowEnd(p, 22150, 0, 0f) && RhythmLogic.wakesAtWindowEnd(p, 22300, 0, 0f));
        check(!RhythmLogic.wakesAtWindowEnd(p, 22300, 300, 0f) && RhythmLogic.wakesAtWindowEnd(p, 22550, 300, 0f));
        check(!RhythmLogic.wakesAtWindowEnd(p, 7800, 0, 0f) && RhythmLogic.wakesAtWindowEnd(p, 8000, 0, 0f));
        check(!RhythmLogic.wakesAtWindowEnd(p, 23000, 0, 0.9f) && RhythmLogic.wakesAtWindowEnd(p, 23000, 0, 0.49f));
        check(RhythmLogic.wakesAtWindowEnd(p, 23000, 0, Float.NaN));
        Random random = new Random(3);
        for (int i = 0; i < 300; i++) {
            long margin = RhythmLogic.wakeMargin(random.nextLong());
            check(margin >= 0 && margin <= RhythmLogic.WAKE_MARGIN_MAX_TICKS);
            // Night: lying from 14500, checked every 10 ticks: wakes in [22200 + margin, +10].
            long night = -1, doze = -1;
            for (long tick = 14500; tick < 24000 && night < 0; tick += 10) {
                if (RhythmLogic.wakesAtWindowEnd(p, tick, margin, 0f)) night = tick;
            }
            for (long tick = 4500; tick < 12000 && doze < 0; tick += 10) {
                if (RhythmLogic.wakesAtWindowEnd(p, tick, margin, 0f)) doze = tick;
            }
            check(night >= 22200 + margin && night <= 22200 + margin + 20 && night <= 22520);
            check(doze >= 7900 + margin && doze <= 7900 + margin + 20 && doze <= 8220);
            // Inside the window nobody wakes, whatever the margin.
            for (long tick = 13800; tick <= 22190; tick += 97) check(!RhythmLogic.wakesAtWindowEnd(p, tick, margin, 0f));
        }
        // An exhausted deer keeps lying; as fatigue falls (resting) it rises: bounded.
        float fatigue = 0.9f;
        long tick = 22600;
        while (!RhythmLogic.wakesAtWindowEnd(p, tick, 0, fatigue) && tick < 23400) {
            tick += 10;
            fatigue -= 0.03f; // resting recovers about 0.4 per 1200 ticks
        }
        check(fatigue < RhythmLogic.EXHAUSTED_FATIGUE && tick < 23400);
    }

    // Finding 11: every member computes the same answer; groups of at most eight each have exactly one sentinel.
    private static void sentinelGroups() {
        Random random = new Random(11);
        for (int n = 0; n <= 70; n++) {
            long[] seeds = new long[n];
            for (int i = 0; i < n; i++) seeds[i] = random.nextLong();
            int used = Math.min(n, RhythmLogic.MAX_WATCH_CANDIDATES);
            int groups = RhythmLogic.watchGroups(used);
            check(groups == Math.max(1, (used + 7) / 8));
            for (long time = 0; time < 24000; time += 777) {
                int[] keepers = new int[groups], sizes = new int[groups];
                for (int rank = 0; rank < used; rank++) {
                    int g = RhythmLogic.watchGroup(rank, used);
                    check(g >= 0 && g < groups && (rank == 0 || g >= RhythmLogic.watchGroup(rank - 1, used)));
                    sizes[g]++;
                    boolean keeps = RhythmLogic.keepsWatch(seeds, n, rank, time);
                    check(keeps == RhythmLogic.keepsWatch(seeds.clone(), n, rank, time));
                    if (keeps) keepers[g]++;
                }
                for (int g = 0; g < groups && used >= 2; g++) {
                    check(sizes[g] <= RhythmLogic.MAX_WATCH_MEMBERS && sizes[g] >= 2);
                    check(keepers[g] == 1);
                    check(Math.abs(sizes[g] - sizes[0]) <= 1);
                }
                if (used < 2) for (int k : keepers) check(k == 0); // a lone deer keeps no watch
            }
        }
        // The same herd seen from every member, in any order, sorted by UUID: the same single keeper per group.
        for (int herd : new int[] {2, 8, 9, 12, 16, 17, 30}) {
            java.util.List<java.util.UUID> ids = new ArrayList<>();
            for (int i = 0; i < herd; i++) ids.add(new java.util.UUID(random.nextLong(), random.nextLong()));
            int groups = RhythmLogic.watchGroups(herd);
            for (long time : new long[] {0L, 2400L, 5000L, 99999L}) {
                int[] keepers = new int[groups];
                for (java.util.UUID self : ids) {
                    java.util.List<java.util.UUID> view = new ArrayList<>(ids);
                    java.util.Collections.shuffle(view, random);
                    view.sort(java.util.UUID::compareTo);
                    long[] seeds = new long[herd];
                    int rank = -1;
                    for (int i = 0; i < herd; i++) {
                        seeds[i] = AdapterMath.seed(view.get(i));
                        if (view.get(i).equals(self)) rank = i;
                    }
                    if (RhythmLogic.keepsWatch(seeds, herd, rank, time)) keepers[RhythmLogic.watchGroup(rank, herd)]++;
                }
                for (int k : keepers) check(k == 1);
            }
        }
        check(!RhythmLogic.keepsWatch(null, 5, 0, 0) && !RhythmLogic.keepsWatch(new long[] {1, 2}, 2, 5, 0)
                && !RhythmLogic.keepsWatch(new long[] {1, 2}, 2, -1, 0));
    }

    // Finding 10 and 13: every block read of a decision is counted and capped; nothing is read in an unloaded chunk.
    private static void readBudget() {
        check(WaterSearch.MAX_READS == 160 && WaterSearch.COLUMN_READS == 22);
        check(WaterSearch.DEFAULT_PROBES * WaterSearch.COLUMN_READS > WaterSearch.MAX_READS); // the old worst case
        // Worst case: water in every other column, every neighbour a shore that is not walkable (each hit costs 22).
        Terrain dense = new Terrain();
        dense.water = (x, z) -> Math.floorMod(x + z, 2) == 0;
        dense.walk = (x, z) -> false;
        WaterSearch.Sweep sweep = new WaterSearch.Sweep();
        int decisions = 0;
        while (!sweep.dry() && decisions < 400) {
            dense.reads = 0;
            check(sweep.step(dense, 0, 64, 0, 9L, WaterSearch.DEFAULT_PROBES, decisions * 40L, null, 56, false) == null);
            check(dense.reads <= WaterSearch.MAX_READS && sweep.lastReads() == dense.reads);
            decisions++;
        }
        check(sweep.dry() && sweep.peakReads() <= WaterSearch.MAX_READS && sweep.peakReads() > 100);
        check(sweep.readsTotal() > 0);
        // The same sweep over empty ground costs few reads and still covers 24 columns per decision.
        Terrain dry = new Terrain();
        WaterSearch.Sweep calm = new WaterSearch.Sweep();
        calm.step(dry, 0, 64, 0, 9L, WaterSearch.DEFAULT_PROBES, 0, null, 56, false);
        check(calm.lastReads() <= 2 * WaterSearch.DEFAULT_PROBES && calm.probes() == WaterSearch.DEFAULT_PROBES);
        // Unloaded chunks: no read at all, in sweeps, shores, banks, and downhill samples.
        Terrain edge = new Terrain();
        edge.loadedAt = (x, z) -> (x >> 4) == 0 && (z >> 4) == 0;
        edge.water = (x, z) -> x == 9;
        WaterSearch.Sweep s2 = new WaterSearch.Sweep();
        for (int i = 0; i < 60; i++) s2.step(edge, 8, 64, 8, 0L, WaterSearch.DEFAULT_PROBES, i * 40L, null, 56, false);
        WaterSearch.drinkSpotNear(edge, 15, 63, 8);
        WaterSearch.waterBeside(edge, 15, 64, 8);
        WaterSearch.bankAlternatives(edge, 15, 63, 8, 8, 8, null, 3);
        WaterSearch.downhillDirection(edge, 8, 64, 8, null, 64, 0L);
        check(edge.unloadedReads == 0);
    }

    // Highlands finding (a): another walkable bank cell of the same water after the path to the first failed.
    private static void bankAlternatives() {
        Terrain lake = new Terrain();
        lake.water = (x, z) -> x >= 0 && x <= 6 && z >= 0 && z <= 6;
        Spot first = new Spot(-1, 64, 3);
        java.util.List<Spot> tried = new ArrayList<>(java.util.List.of(first));
        lake.reads = 0;
        java.util.List<Spot> alts = WaterSearch.bankAlternatives(lake, 0, 63, 3, -10, 3, tried, WaterSearch.MAX_ALT_TRIES);
        check(alts.size() == WaterSearch.MAX_ALT_TRIES && lake.reads <= WaterSearch.MAX_READS);
        for (Spot s : alts) {
            check(!s.equals(first) && WaterSearch.waterBeside(lake, s.x(), s.y(), s.z()) != null && s.y() == 64);
            check(!lake.water.test(s.x(), s.z()));
        }
        for (int i = 1; i < alts.size(); i++) {
            check(Math.hypot(alts.get(i - 1).x() + 10, alts.get(i - 1).z() - 3)
                    <= Math.hypot(alts.get(i).x() + 10, alts.get(i).z() - 3) + 1e-9);
        }
        check(new java.util.HashSet<>(alts).size() == alts.size());
        // Only one walkable bank cell and it was already tried: nothing to offer.
        Terrain narrow = new Terrain();
        narrow.water = lake.water;
        narrow.walk = (x, z) -> x == -1 && z == 3;
        check(WaterSearch.bankAlternatives(narrow, 0, 63, 3, -10, 3, tried, 3).isEmpty());
        check(WaterSearch.bankAlternatives(narrow, 0, 63, 3, -10, 3, null, 3).size() == 1);
        // A cliff: the near bank is two blocks too deep to drink from, the far bank qualifies.
        Terrain cliff = new Terrain();
        cliff.water = lake.water;
        cliff.height = (x, z) -> x < 0 ? 70 : 64;
        java.util.List<Spot> far = WaterSearch.bankAlternatives(cliff, 3, 63, 0, -10, 0, new ArrayList<>(), 3);
        for (Spot s : far) check(s.x() >= 0 && s.y() == 64);
        // Reads stay bounded on a huge shore too.
        Terrain big = new Terrain();
        big.water = (x, z) -> true;
        big.walk = (x, z) -> false;
        big.reads = 0;
        WaterSearch.bankAlternatives(big, 0, 63, 0, 5, 5, null, 3);
        check(big.reads <= WaterSearch.MAX_READS);
    }

    // Highlands finding (b): downhill legs in a dry area.
    private static void downhillLegs() {
        Terrain slope = new Terrain();
        slope.height = (x, z) -> 100 - x;
        int dir = WaterSearch.downhillDirection(slope, 0, 100, 0, null, 64, 0L);
        check(dir == 0);
        int[] t = WaterSearch.downhillTarget(0, 0, dir);
        check(t[0] == WaterSearch.DOWNHILL_LEG && t[1] == 0);
        for (long phase : new long[] {0L, 33L, 1L << 40, -7L}) {
            check(WaterSearch.downhillDirection(slope, 0, 100, 0, null, 64, phase) == 0);
        }
        check(slope.reads <= 5L * 16 * WaterSearch.READ_SURFACE && slope.reads >= 5L * 8);
        Terrain flat = new Terrain();
        check(WaterSearch.downhillDirection(flat, 0, 64, 0, null, 64, 0L) == -1);
        Terrain gentle = new Terrain();
        gentle.height = (x, z) -> 64 - x / 40;
        check(WaterSearch.downhillDirection(gentle, 0, 64, 0, null, 64, 0L) == -1); // a drop of 1 over 42 blocks is not worth a leg
        // A wide basin floor like the Highlands valley: three blocks over sixty, one over fourteen. Still downhill.
        Terrain basin = new Terrain();
        basin.height = (x, z) -> 91 - x / 20;
        check(WaterSearch.downhillDirection(basin, 0, 91, 0, null, 64, 0L) == 0);
        // Inside the home range only.
        HomeRange home = new HomeRange(0, 100, 0);
        check(WaterSearch.downhillDirection(slope, 0, 100, 0, home, 10.0, 0L) == -1);
        check(WaterSearch.downhillDirection(slope, 0, 100, 0, home, 15.0, 0L) == 0);
        // An unloaded target column is skipped (the next best direction is taken).
        Terrain edge = new Terrain();
        edge.height = (x, z) -> 100 - x;
        edge.loadedAt = (x, z) -> x < 14;
        int other = WaterSearch.downhillDirection(edge, 0, 100, 0, null, 64, 0L);
        check(other == 1 || other == 7); // the diagonals reach x=10, still downhill
        check(edge.unloadedReads == 0);
        // Walking legs from the top of a bowl ends in the bowl: bounded legs, each strictly lower, never leaving range.
        Terrain bowl = new Terrain();
        bowl.height = (x, z) -> 40 + (int) Math.round(Math.hypot(x, z) / 2.0);
        HomeRange centre = new HomeRange(0, 40, 0);
        int x = 30, z = 10, legs = 0;
        double lowest = Math.hypot(x, z);
        while (legs < WaterSearch.DOWNHILL_MAX_LEGS) {
            int d = WaterSearch.downhillDirection(bowl, x, bowl.height.applyAsInt(x, z), z, centre, HomeRange.DEER_RADIUS, 5L);
            if (d < 0) break;
            int[] next = WaterSearch.downhillTarget(x, z, d);
            check(bowl.height.applyAsInt(next[0], next[1]) <= bowl.height.applyAsInt(x, z));
            check(centre.distanceTo(next[0] + 0.5, next[1] + 0.5) <= HomeRange.DEER_RADIUS);
            x = next[0];
            z = next[1];
            legs++;
            check(Math.hypot(x, z) < lowest);
            lowest = Math.hypot(x, z);
        }
        check(legs >= 1 && legs <= WaterSearch.DOWNHILL_MAX_LEGS);
    }

    // Finding 14: the sweep's own rules (success, failed list cap, restart distance, vertical limit) and validXZ.
    private static void sweepDetails() {
        WaterSearch.Sweep sweep = new WaterSearch.Sweep();
        for (int i = 0; i < 6; i++) sweep.failed(new Spot(i, 64, 0), 100L);
        check(sweep.failures() == 6);
        check(!sweep.isFailed(new Spot(0, 64, 0)) && !sweep.isFailed(new Spot(1, 64, 0))); // evicted: only 4 are kept
        for (int i = 2; i < 6; i++) check(sweep.isFailed(new Spot(i, 64, 0)));
        check(sweep.waiting(100) && sweep.backoffLeft(100) == WaterSearch.backoff(6));
        sweep.succeeded();
        check(sweep.failures() == 0 && !sweep.waiting(101) && sweep.retryAt() == Long.MIN_VALUE);
        for (int i = 0; i < 6; i++) check(!sweep.isFailed(new Spot(i, 64, 0)));
        check(WaterSearch.FAILED_CAP == 4);
        // The same spot failing twice takes one slot only.
        sweep.failed(new Spot(1, 64, 1), 0);
        sweep.failed(new Spot(1, 64, 1), 0);
        sweep.failed(new Spot(2, 64, 1), 0);
        sweep.failed(new Spot(3, 64, 1), 0);
        sweep.failed(new Spot(4, 64, 1), 0);
        check(sweep.isFailed(new Spot(1, 64, 1)));
        // RESET_DISTANCE: moving that far restarts the sweep; less continues it.
        Terrain dry = new Terrain();
        WaterSearch.Sweep walker = new WaterSearch.Sweep();
        walker.step(dry, 0, 64, 0, 1L, 5, 0, null, 56, false);
        check(walker.cursor() == 5 && walker.sweeps() == 1);
        walker.step(dry, (int) WaterSearch.RESET_DISTANCE, 64, 0, 1L, 5, 0, null, 56, false);
        check(walker.cursor() == 10 && walker.sweeps() == 1);
        walker.step(dry, (int) WaterSearch.RESET_DISTANCE + 1, 64, 0, 1L, 5, 0, null, 56, false);
        check(walker.cursor() == 5 && walker.sweeps() == 2);
        // MAX_VERTICAL: a stream 9 below the feet is ignored, 8 below is found.
        for (int drop : new int[] {WaterSearch.MAX_VERTICAL + 1, WaterSearch.MAX_VERTICAL}) {
            Terrain stream = new Terrain();
            stream.water = (x, z) -> x == 4;
            stream.height = (x, z) -> x == 4 ? 64 : 65;
            // feet at 64 + drop - 1 ... the water block y is 63; animal feet y chosen so that |63 - y| == drop
            WaterSearch.Sweep s = new WaterSearch.Sweep();
            Spot found = null;
            for (int i = 0; i < 40 && found == null; i++) {
                found = s.step(stream, 0, 63 + drop, 0, 0L, WaterSearch.DEFAULT_PROBES, i * 40L, null, 56, false);
            }
            // drinkable() also needs the bank cell within two blocks of the water: the bank (feet 65) is 2 above it
            check((found != null) == (drop <= WaterSearch.MAX_VERTICAL));
        }
        // relocated(): the dry state and the wait are dropped and the next sweep is the short one.
        WaterSearch.Sweep dryOne = new WaterSearch.Sweep();
        long now = 0;
        for (int i = 0; i < 40 && !dryOne.dry(); i++) {
            dryOne.step(dry, 0, 64, 0, 2L, WaterSearch.DEFAULT_PROBES, now, null, 56, false);
            now += 40;
        }
        check(dryOne.dry() && dryOne.waiting(now));
        dryOne.relocated();
        check(!dryOne.dry() && !dryOne.waiting(now));
        long probes = dryOne.probes();
        int calls = 0;
        while (!dryOne.dry() && calls < 100) {
            dryOne.step(dry, 40, 64, 40, 2L, WaterSearch.DEFAULT_PROBES, now, null, 56, false);
            now += 40;
            calls++;
        }
        check(dryOne.dry() && dryOne.probes() - probes <= WaterSearch.totalProbes(WaterSearch.RELOCATED_RADIUS) + 1);
        check(dryOne.probes() - probes < WaterSearch.totalProbes() / 2);
        // validXZ: world limits, the extremes of int.
        check(HomeRange.validXZ(0, 0) && HomeRange.validXZ(HomeRange.WORLD_LIMIT, -HomeRange.WORLD_LIMIT));
        check(!HomeRange.validXZ(HomeRange.WORLD_LIMIT + 1, 0) && !HomeRange.validXZ(0, -HomeRange.WORLD_LIMIT - 1));
        check(!HomeRange.validXZ(Integer.MIN_VALUE, 0) && !HomeRange.validXZ(0, Integer.MAX_VALUE));
    }

    // Highlands finding (c): an animal that can never reach water keeps living: it grazes and idles between tries.
    private static void permanentThirstIsNotALoop() {
        SpeciesProfile deer = SpeciesProfile.deer();
        Terrain lake = new Terrain();
        lake.water = (x, z) -> x >= 14 && x <= 24 && z >= -5 && z <= 5;
        WaterSearch.Sweep sweep = new WaterSearch.Sweep();
        AnimalMind mind = new AnimalMind(deer, Personality.NEUTRAL, new Needs(0.3f, 1f, 0.1f, 0f));
        Spot grass = new Spot(2, 64, 2);
        int decisions = 0, drinkDecisions = 0, calmDecisions = 0, attempts = 0, longestDrinkRun = 0, run = 0;
        Status status = Status.RUNNING;
        Activity activity = Activity.IDLE;
        for (long now = 0; now <= 48000; now += 40) {
            Spot seen = null;
            if (!sweep.waiting(now) && mind.bestWater(now) == null) {
                seen = sweep.step(lake, 0, 64, 0, 5L, WaterSearch.DEFAULT_PROBES, now, null, 56, true);
                if (seen != null) mind.rememberWater(seen, now);
            }
            Decision d = mind.think(now, activity, new PerceptionSnapshot(0, 64, 0, 0f, grass, seen, true), status);
            status = Status.RUNNING;
            activity = Activity.IDLE;
            decisions++;
            if (d.action() == WildlifeAction.DRINK && d.target() != null) {
                drinkDecisions++;
                run++;
                longestDrinkRun = Math.max(longestDrinkRun, run);
                attempts++;
                // The path never reaches (a cliff): the adapter reports it unreachable.
                sweep.failed(d.target(), now);
                mind.forgetWater(d.target());
                status = Status.BLOCKED;
            } else {
                run = 0;
                if (d.action() != WildlifeAction.DRINK && d.action() != WildlifeAction.FLEE) calmDecisions++; // grazing, idling, resting
                if (d.action() == WildlifeAction.FORAGE) {
                    activity = Activity.EATING;
                    if (mind.needs().hunger() <= 0.05f) status = Status.COMPLETED;
                }
            }
        }
        check(attempts >= 2 && attempts <= 30);
        check(longestDrinkRun <= 1);
        check(calmDecisions >= decisions * 9 / 10);
        check(mind.needs().thirst() >= 0.9f); // it stays thirsty ...
        check(mind.needs().hunger() < 0.8f); // ... and still lives its life
    }

    // Combat hook pauses: a goal may act unless a pause is active, except one that holds its flags on purpose.
    private static void combatPause() {
        check(!TacticsLogic.pauseActive(100, 0) && TacticsLogic.pauseActive(100, 101) && !TacticsLogic.pauseActive(100, 100));
        check(TacticsLogic.mayAct(false, 100, 0) && !TacticsLogic.mayAct(false, 100, 140));
        check(TacticsLogic.mayAct(false, 140, 140) && TacticsLogic.mayAct(false, 500, 140));
        check(TacticsLogic.mayAct(true, 100, 140)); // the zombie handles its pause itself
        int active = 0;
        for (long now = 0; now < 200; now++) if (!TacticsLogic.mayAct(false, now, 40 + 20)) active++;
        check(active == 60);
        for (int ticks = -5; ticks < 100; ticks++) check(TacticsLogic.clampPause(ticks) <= TacticsLogic.MAX_HOOK_PAUSE_TICKS);
    }

    /** The deer food tag keeps today's food (apple, sweet berries), adds nothing else and never replaces. */
    private static void deerFoodTag() throws Exception {
        try (java.io.InputStream in = WildlifeSelfTest.class.getResourceAsStream("/data/jonacraft_wildlife/tags/item/deer_food.json")) {
            check(in != null);
            String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            check(text.contains("\"replace\": false"));
            check(text.contains("\"minecraft:apple\"") && text.contains("\"minecraft:sweet_berries\""));
            check(text.split("\"minecraft:", -1).length == 3);      // exactly those two entries
            check(!text.contains("wheat"));
        }
    }

    private static void trustBook() {
        TrustBook book = new TrustBook();
        check(book.trust("a", 0) == 0 && !book.locked("a", 0));
        check(book.feed("a", 0) && book.trust("a", 0) == 10);
        check(!book.feed("a", TrustBook.FEED_COOLDOWN - 1) && book.trust("a", TrustBook.FEED_COOLDOWN - 1) == 10);   // cooldown
        long now = 0;
        int steps = 1;
        while (book.trust("a", now) < TrustBook.MAX_TRUST) {
            now += TrustBook.FEED_COOLDOWN;
            int before = book.trust("a", now);
            check(book.feed("a", now));
            int after = book.trust("a", now);
            check(after - before == Math.min(TrustBook.gain(before), TrustBook.MAX_TRUST - before));
            steps++;
            check(steps < 60);
        }
        check(book.trust("a", now) == TrustBook.MAX_TRUST);
        // Fades by one per game day without contact, never below 0.
        check(book.trust("a", now + 3 * TrustBook.DECAY_TICKS) == TrustBook.MAX_TRUST - 3);
        check(book.trust("a", now + 500 * TrustBook.DECAY_TICKS) == 0);
        // Harm wipes it out and locks gains for three days.
        book.harm("a", now);
        check(book.trust("a", now) == 0 && book.locked("a", now) && !book.feed("a", now + TrustBook.HARM_LOCK - 1));
        check(!book.locked("a", now + TrustBook.HARM_LOCK) && book.feed("a", now + TrustBook.HARM_LOCK));
        // Flight distance shrinks with trust, never below a fifth.
        check(TrustBook.radiusFactor(0) == 1.0 && Math.abs(TrustBook.radiusFactor(100) - 0.2) < 1e-9);
        double last = 2;
        for (int trust = -5; trust <= 120; trust++) {
            double factor = TrustBook.radiusFactor(trust);
            check(factor <= last + 1e-12 && factor >= 0.2 - 1e-12 && factor <= 1.0 + 1e-12);
            last = factor;
        }
        // At most four players are remembered; the least trusted is forgotten, the newest is kept.
        TrustBook many = new TrustBook();
        for (int i = 0; i < 6; i++) {
            for (int k = 0; k <= i; k++) many.feed("p" + i, k * TrustBook.FEED_COOLDOWN);   // p5 gets the most
        }
        int known = 0;
        for (int i = 0; i < 6; i++) if (many.trust("p" + i, 6 * TrustBook.FEED_COOLDOWN) > 0) known++;
        check(known == TrustBook.MAX_ENTRIES && many.trust("p5", 6 * TrustBook.FEED_COOLDOWN) > 0);
        // Save and load round-trip, and bad data is cut down.
        TrustBook copy = TrustBook.fromTag(book.toTag());
        check(copy.trust("a", now + TrustBook.HARM_LOCK) == book.trust("a", now + TrustBook.HARM_LOCK));
        net.minecraft.nbt.CompoundTag bad = new net.minecraft.nbt.CompoundTag();
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < 20; i++) {
            net.minecraft.nbt.CompoundTag item = new net.minecraft.nbt.CompoundTag();
            item.putString("p", i % 5 == 0 ? "" : "x" + i);
            item.putInt("t", 9999);
            list.add(item);
        }
        bad.put("trust", list);
        TrustBook cut = TrustBook.fromTag(bad);
        check(cut.trust("x1", 0) == TrustBook.MAX_TRUST && cut.trust("x2", 0) == TrustBook.MAX_TRUST && cut.trust("x5", 0) == 0);
        check(TrustBook.fromTag(new net.minecraft.nbt.CompoundTag()).trust("z", 0) == 0);
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("Wildlife check failed at " + checks);
        checks++;
    }
}
