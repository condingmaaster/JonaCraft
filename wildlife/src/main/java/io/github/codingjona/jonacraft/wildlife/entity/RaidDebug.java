package io.github.codingjona.jonacraft.wildlife.entity;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Developer test aid for a headless server (operator level 2, developer English, nothing a player sees otherwise):
 * starts a vanilla raid without a real player and counts what raiders and villagers do, so raids can be compared
 * with the wildlife switches on and off. {@code raid start} calls the vanilla {@code Raids.createOrExtendRaid} with a
 * Fabric fake player (no Raid Omen, so the vanilla wave count for the difficulty and no bonus wave); everything after
 * that is vanilla. Counters are always on (a few increments per shot or hit) and reset with {@code raid reset}.
 */
final class RaidDebug {
    private static final int STILL_SAMPLE_TICKS = 20;
    private static final int STILL_REPORT_TICKS = 200;
    private static final double REPORT_RANGE = 96.0;

    private static final List<Raid> WATCHED = new ArrayList<>();
    private static final Map<Raid, String> LAST_STATE = new HashMap<>();
    private static final Map<UUID, Still> STILL = new HashMap<>();
    private static final Map<String, Long> COUNTS = new TreeMap<>();
    private static long resetAt;

    private record Still(Vec3 anchor, long since) {}

    private RaidDebug() {}

    static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (!(entity instanceof Projectile projectile) || entity.tickCount > 0) return;
            Entity owner = projectile.getOwner();
            if (owner instanceof Pillager) count("pillager.shots");
            if (owner instanceof Witch && projectile instanceof ThrownPotion potion) {
                // The vanilla witch clears its target before throwing at an ally, so the potion itself tells: healing
                // and regeneration go to raiders, everything else is an attack.
                PotionContents contents = potion.getItem().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
                count(contents.is(Potions.HEALING) || contents.is(Potions.REGENERATION) ? "witch.potions.ally"
                        : "witch.potions.attack");
            }
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, damage, blocked) -> {
            Entity attacker = source.getEntity();
            if (attacker instanceof Vindicator && source.getDirectEntity() == attacker) count("vindicator.hits");
            if (attacker instanceof Pillager && source.getDirectEntity() != attacker) count("pillager.hits");
            if (attacker instanceof Raider && victim instanceof Villager) count("raiders.hit.villager");
            if (attacker instanceof Raider && victim instanceof IronGolem) count("raiders.hit.golem");
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof Villager) count("deaths.villager");
            else if (entity instanceof IronGolem) count("deaths.golem");
            else if (entity instanceof Raider raider) count("deaths." + raider.getType().toShortString());
        });
        ServerTickEvents.END_SERVER_TICK.register(RaidDebug::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            WATCHED.clear();
            LAST_STATE.clear();
            STILL.clear();
            COUNTS.clear();
        });
    }

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("raid")
                .then(Commands.literal("start").executes(context -> start(context.getSource())))
                .then(Commands.literal("status").executes(context -> status(context.getSource())))
                .then(Commands.literal("reset").executes(context -> reset(context.getSource())));
    }

    private static void count(String key) {
        COUNTS.merge(key, 1L, Long::sum);
    }

    private static int start(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        // Vanilla entry point; the fake player carries no Raid Omen, so nothing is absorbed.
        Raid raid = level.getRaids().createOrExtendRaid(FakePlayer.get(level), pos);
        if (raid == null) {
            source.sendFailure(Component.literal("No raid started (raids disabled, spectator or dimension without raids)."));
            return 0;
        }
        if (!WATCHED.contains(raid)) WATCHED.add(raid);
        String text = String.format(Locale.ROOT, "raid %d started/extended at %s, center %s, village=%s, waves=%d",
                raid.getId(), pos.toShortString(), raid.getCenter().toShortString(), level.isVillage(raid.getCenter()),
                raid.getNumGroups(level.getDifficulty()));
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int reset(CommandSourceStack source) {
        COUNTS.clear();
        STILL.clear();
        resetAt = source.getLevel().getGameTime();
        source.sendSuccess(() -> Component.literal("raid probe counters reset at t=" + resetAt), false);
        return 1;
    }

    private static String describe(Raid raid) {
        CompoundTag tag = raid.save(new CompoundTag());
        return String.format(Locale.ROOT, "raid %d status=%s ticksActive=%d started=%s waves=%d/%d alive=%d"
                        + " betweenWaves=%s stopped=%s center=%s", raid.getId(), tag.getString("Status"),
                tag.getLong("TicksActive"), raid.isStarted(), raid.getGroupsSpawned(),
                raid.getNumGroups(raid.getLevel().getDifficulty()), raid.getTotalRaidersAlive(), raid.isBetweenWaves(),
                raid.isStopped(), raid.getCenter().toShortString());
    }

    private static void tick(MinecraftServer server) {
        if (server.getTickCount() % STILL_SAMPLE_TICKS != 0) return;
        long now = server.overworld().getGameTime();
        for (Raid raid : WATCHED) {
            CompoundTag tag = raid.save(new CompoundTag());
            String state = tag.getString("Status") + "/" + raid.getGroupsSpawned() + "/" + raid.isStopped();
            if (!state.equals(LAST_STATE.put(raid, state))) {
                JonaCraftWildlife.logger().info("raidprobe t={} {}", now, describe(raid));
            }
        }
        // Position anchors: a raider counts as still while it stays within one block of its anchor.
        for (Entity entity : server.overworld().getAllEntities()) {
            if (!(entity instanceof Raider raider) || !raider.isAlive()) continue;
            Still still = STILL.get(raider.getUUID());
            if (still == null || still.anchor().distanceTo(raider.position()) > 1.0) {
                STILL.put(raider.getUUID(), new Still(raider.position(), now));
            }
        }
        STILL.keySet().removeIf(id -> {
            Entity e = server.overworld().getEntity(id);
            return e == null || !e.isAlive();
        });
    }

    private static int status(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        long now = level.getGameTime();
        Vec3 origin = source.getPosition();
        List<String> lines = new ArrayList<>();
        Raid near = level.getRaids().getNearbyRaid(BlockPos.containing(origin), (int) (REPORT_RANGE * REPORT_RANGE));
        lines.add(near == null ? "no raid near" : describe(near));
        AABB box = AABB.ofSize(origin, REPORT_RANGE * 2, 64, REPORT_RANGE * 2);
        Map<String, Integer> raiders = new TreeMap<>();
        long asked = 0, failed = 0, starved = 0;
        int withTarget = 0, raidMembers = 0, patrolling = 0;
        List<String> stuck = new ArrayList<>();
        for (Raider raider : level.getEntitiesOfClass(Raider.class, box, Raider::isAlive)) {
            raiders.merge(raider.getType().toShortString(), 1, Integer::sum);
            if (raider.getCurrentRaid() != null) raidMembers++;
            if (raider.isPatrolling()) patrolling++;
            LivingEntity target = raider.getTarget();
            if (target != null) withTarget++;
            if (raider instanceof Monster monster && MonsterGoal.find(monster) != null) {
                long[] c = MonsterGoal.find(monster).pathCounters();
                asked += c[0];
                failed += c[1];
                starved += c[2];
            }
            Still still = STILL.get(raider.getUUID());
            long stillFor = still == null ? 0 : now - still.since();
            if (stillFor >= STILL_REPORT_TICKS && (target != null || raider.getCurrentRaid() != null)) {
                MonsterGoal goal = raider instanceof Monster monster ? MonsterGoal.find(monster) : null;
                stuck.add(String.format(Locale.ROOT, "  still %s %s %ds at %.0f,%.0f,%.0f target=%s dist=%s sight=%s"
                                + " mode=%s raid=%s navDone=%s", raider.getType().toShortString(),
                        raider.getUUID().toString().substring(0, 8), stillFor / 20, raider.getX(), raider.getY(),
                        raider.getZ(), target == null ? "-" : target.getType().toShortString(),
                        target == null ? "-" : String.format(Locale.ROOT, "%.1f", raider.distanceTo(target)),
                        target != null && raider.getSensing().hasLineOfSight(target),
                        goal == null ? "vanilla(no goal)" : goal.modeName(), raider.getCurrentRaid() != null,
                        raider.getNavigation().isDone()));
            }
        }
        lines.add(String.format(Locale.ROOT, "raiders %s raidMembers=%d patrolling=%d withTarget=%d still>=%ds=%d",
                raiders, raidMembers, patrolling, withTarget, STILL_REPORT_TICKS / 20, stuck.size()));
        Map<String, Integer> activities = new TreeMap<>();
        int villagers = 0;
        for (Villager villager : level.getEntitiesOfClass(Villager.class, box, Villager::isAlive)) {
            villagers++;
            Activity activity = villager.getBrain().getActiveNonCoreActivity().orElse(null);
            activities.merge(activity == null ? "-" : activity.getName(), 1, Integer::sum);
        }
        int golems = level.getEntitiesOfClass(IronGolem.class, box, IronGolem::isAlive).size();
        lines.add(String.format(Locale.ROOT, "villagers=%d activities=%s golems=%d", villagers, activities, golems));
        lines.add(String.format(Locale.ROOT, "counts since t=%d: %s", resetAt, COUNTS));
        lines.add(String.format(Locale.ROOT, "paths (affected raiders here): requests=%d noPath=%d starved=%d;"
                        + " shared budget granted=%d refused=%d perTick=%d", asked, failed, starved,
                WildlifeRuntime.budget().granted(), WildlifeRuntime.budget().refused(), WildlifeRuntime.budget().perTick()));
        lines.addAll(stuck.size() > 12 ? stuck.subList(0, 12) : stuck);
        // Running goals of a few raiders per kind with a target: shows who owns movement right now.
        Map<String, Integer> shown = new HashMap<>();
        for (Raider raider : level.getEntitiesOfClass(Raider.class, box, r -> r.isAlive() && r.getTarget() != null)) {
            String kind = raider.getType().toShortString();
            if (shown.merge(kind, 1, Integer::sum) > 4) continue;
            StringBuilder running = new StringBuilder();
            for (net.minecraft.world.entity.ai.goal.WrappedGoal wrapped : raider.goalSelector.getAvailableGoals()) {
                if (wrapped.isRunning()) {
                    running.append(' ').append(wrapped.getPriority()).append(':')
                            .append(wrapped.getGoal().getClass().getSimpleName());
                }
            }
            lines.add(String.format(Locale.ROOT, "  goals %s %s dist=%.1f aggressive=%s navDone=%s speed=%.3f running=[%s ]",
                    kind, raider.getUUID().toString().substring(0, 8), raider.distanceTo(raider.getTarget()),
                    raider.isAggressive(), raider.getNavigation().isDone(), raider.getDeltaMovement().horizontalDistance(),
                    running));
        }
        for (String line : lines) {
            JonaCraftWildlife.logger().info("raidprobe-status t={} {}", now, line);
        }
        source.sendSuccess(() -> Component.literal("raid probe: " + lines.size() + " line(s) in the server log"), false);
        return 1;
    }
}
