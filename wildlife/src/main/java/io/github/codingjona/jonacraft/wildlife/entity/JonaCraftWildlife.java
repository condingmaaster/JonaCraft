package io.github.codingjona.jonacraft.wildlife.entity;

import com.mojang.brigadier.arguments.BoolArgumentType;
import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Development prototype: registers the wildlife entities, attaches the wildlife goal to vanilla wolves and the
 * positioning goals to vanilla zombies and skeletons, and registers the debug commands.
 */
public final class JonaCraftWildlife implements ModInitializer {
    public static final String MOD_ID = "jonacraft_wildlife";
    private static final double INSPECT_RANGE = 32.0;
    private static final int NAME_SYNC_INTERVAL_TICKS = 20;
    private static final float BLOCK_BREAK_RANGE = 16f;
    private static final float SPRINT_RANGE = 10f;
    private static final int SPRINT_SAMPLE_TICKS = 10;

    // Server thread only. Goals of currently loaded creatures, used solely for the debug name tags.
    private static final Set<WildWolfGoal> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Set<MonsterGoal> MONSTERS = Collections.newSetFromMap(new IdentityHashMap<>());
    private static boolean debugNames;

    @Override
    public void onInitialize() {
        WildlifeEntities.register();
        WildlifeRuntime.loadConfig();
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Wolf wolf) {
                LOADED.add(attach(wolf));
            } else if (entity instanceof Monster monster) {
                MonsterGoal goal = attach(monster);
                if (goal != null) MONSTERS.add(goal);
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof Wolf wolf) {
                WildWolfGoal goal = find(wolf);
                if (goal != null) LOADED.remove(goal);
            } else if (entity instanceof Monster monster) {
                MonsterGoal goal = MonsterGoal.find(monster);
                if (goal != null) MONSTERS.remove(goal);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % NAME_SYNC_INTERVAL_TICKS == 0) syncNames();
            // Second noise source: sprinting players, sampled twice a second (merged per place by the buffer).
            if (server.getTickCount() % SPRINT_SAMPLE_TICKS == 0) {
                for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers()) {
                    if (player.isSprinting() && !player.isSpectator() && player.isAlive()) {
                        WildlifeRuntime.postNoise(player.serverLevel(), player.getX(), player.getY(), player.getZ(),
                                SPRINT_RANGE, NoiseBuffer.Source.PLAYER_SPRINT, player.getUUID());
                    }
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LOADED.clear();
            MONSTERS.clear();
            WildlifeRuntime.reset();
            debugNames = false;
        });
        // First noise source: a player breaking a block is heard by monsters nearby.
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
            if (level instanceof ServerLevel server) {
                WildlifeRuntime.postNoise(server, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        BLOCK_BREAK_RANGE, NoiseBuffer.Source.BLOCK_BREAK, player.getUUID());
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                Commands.literal(MOD_ID).requires(source -> source.hasPermission(2))
                        .then(Commands.literal("inspect").executes(context -> inspect(context.getSource())))
                        .then(Commands.literal("scare").executes(context -> scare(context.getSource())))
                        .then(Commands.literal("debug").then(Commands.argument("enabled", BoolArgumentType.bool())
                                .executes(context -> debug(context.getSource(),
                                        BoolArgumentType.getBool(context, "enabled")))))));
    }

    /** Adds exactly one goal per wolf; a wolf that already carries one keeps it. */
    private static WildWolfGoal attach(Wolf wolf) {
        WildWolfGoal goal = find(wolf);
        if (goal == null) {
            goal = new WildWolfGoal(wolf, SmoothMoveControl.install(wolf));
            wolf.goalSelector.addGoal(WildWolfGoal.PRIORITY, goal);
        }
        return goal;
    }

    /**
     * Exactly the vanilla zombie and skeleton types: husks, drowned, zombie villagers, strays, bogged and
     * wither skeletons are subclasses or siblings with their own types and stay untouched. At most one goal
     * per monster; baby zombies (and with them chicken jockeys) are left alone; with the config switch off nothing is added and the move control is not replaced.
     */
    private static MonsterGoal attach(Monster monster) {
        MonsterGoal goal = MonsterGoal.find(monster);
        if (goal != null) return goal;
        EntityType<?> type = monster.getType();
        if (type == EntityType.ZOMBIE && monster instanceof Zombie zombie && !zombie.isBaby()
                && WildlifeRuntime.zombiesEnabled()) {
            goal = new ZombieGoal(zombie, SmoothMoveControl.install(zombie));
            monster.goalSelector.addGoal(ZombieGoal.PRIORITY, goal);
        } else if (type == EntityType.SKELETON && monster instanceof Skeleton skeleton
                && WildlifeRuntime.skeletonsEnabled()) {
            goal = new SkeletonGoal(skeleton, SmoothMoveControl.install(skeleton));
            monster.goalSelector.addGoal(SkeletonGoal.PRIORITY, goal);
        }
        return goal;
    }

    private static WildWolfGoal find(Wolf wolf) {
        for (WrappedGoal wrapped : wolf.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof WildWolfGoal goal) return goal;
        }
        return null;
    }

    private static void syncNames() {
        for (WildWolfGoal goal : LOADED) goal.syncDebugName(debugNames);
        for (MonsterGoal goal : MONSTERS) goal.syncDebugName(debugNames);
    }

    private static int inspect(CommandSourceStack source) {
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, INSPECT_RANGE * 2, INSPECT_RANGE * 2, INSPECT_RANGE * 2);
        Entity nearest = null;
        double best = INSPECT_RANGE * INSPECT_RANGE;
        for (Entity entity : source.getLevel().getEntitiesOfClass(Entity.class, box, JonaCraftWildlife::inspectable)) {
            double distance = entity.distanceToSqr(origin);
            if (distance <= best) {
                nearest = entity;
                best = distance;
            }
        }
        if (nearest == null) {
            source.sendFailure(Component.literal("No wild wolf, bird, deer or affected monster within "
                    + (int) INSPECT_RANGE + " blocks."));
            return 0;
        }
        String kind = nearest instanceof Wolf ? "Wild wolf" : nearest.getType().toShortString();
        String header = String.format(java.util.Locale.ROOT, "%s %s at %.1f %.1f %.1f (%.1f blocks)", kind,
                nearest.getUUID().toString().substring(0, 8), nearest.getX(), nearest.getY(), nearest.getZ(),
                Math.sqrt(best));
        source.sendSuccess(() -> Component.literal(header), false);
        for (String line : lines(nearest)) source.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static boolean inspectable(Entity entity) {
        if (!entity.isAlive()) return false;
        if (entity instanceof Wolf wolf) {
            WildWolfGoal goal = find(wolf);
            return goal != null && goal.wild();
        }
        if (entity instanceof Monster monster) return MonsterGoal.find(monster) != null;
        return entity instanceof BirdEntity || entity instanceof DeerEntity;
    }

    private static String[] lines(Entity entity) {
        if (entity instanceof Wolf wolf) return find(wolf).describe();
        if (entity instanceof Monster monster) return MonsterGoal.find(monster).describe();
        if (entity instanceof BirdEntity bird) return bird.describe();
        if (entity instanceof DeerEntity deer && deer.goal() != null) return deer.goal().describe();
        return new String[0];
    }

    /** Test aid: the nearest deer within range perceives a full threat at the command position. */
    private static int scare(CommandSourceStack source) {
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, INSPECT_RANGE * 2, INSPECT_RANGE * 2, INSPECT_RANGE * 2);
        DeerEntity nearest = null;
        for (DeerEntity deer : source.getLevel().getEntitiesOfClass(DeerEntity.class, box, DeerEntity::isAlive)) {
            if (nearest == null || deer.distanceToSqr(origin) < nearest.distanceToSqr(origin)) nearest = deer;
        }
        if (nearest == null) {
            source.sendFailure(Component.literal("No deer within " + (int) INSPECT_RANGE + " blocks."));
            return 0;
        }
        nearest.startle(origin, source.getLevel().getGameTime());
        String id = nearest.getUUID().toString().substring(0, 8);
        source.sendSuccess(() -> Component.literal("Startled deer " + id + "."), false);
        return 1;
    }

    private static int debug(CommandSourceStack source, boolean enabled) {
        debugNames = enabled;
        syncNames();
        source.sendSuccess(() -> Component.literal("Wildlife debug name tags " + (enabled ? "on" : "off")
                + " (" + LOADED.size() + " loaded wolves, " + MONSTERS.size() + " affected monsters)."), false);
        return 1;
    }
}
