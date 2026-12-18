package io.github.codingjona.jonacraft.wildlife.entity;

import com.mojang.brigadier.arguments.BoolArgumentType;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Development prototype: attaches the wildlife goal to vanilla wolves and registers the debug commands. */
public final class JonaCraftWildlife implements ModInitializer {
    public static final String MOD_ID = "jonacraft_wildlife";
    private static final double INSPECT_RANGE = 32.0;
    private static final int NAME_SYNC_INTERVAL_TICKS = 20;

    // Server thread only. Goals of currently loaded wolves, used solely for the debug name tags.
    private static final Set<WildWolfGoal> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static boolean debugNames;

    @Override
    public void onInitialize() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Wolf wolf) LOADED.add(attach(wolf));
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof Wolf wolf) {
                WildWolfGoal goal = find(wolf);
                if (goal != null) LOADED.remove(goal);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % NAME_SYNC_INTERVAL_TICKS == 0) syncNames();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LOADED.clear();
            debugNames = false;
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                Commands.literal(MOD_ID).requires(source -> source.hasPermission(2))
                        .then(Commands.literal("inspect").executes(context -> inspect(context.getSource())))
                        .then(Commands.literal("debug").then(Commands.argument("enabled", BoolArgumentType.bool())
                                .executes(context -> debug(context.getSource(),
                                        BoolArgumentType.getBool(context, "enabled")))))));
    }

    /** Adds exactly one goal per wolf; a wolf that already carries one keeps it. */
    private static WildWolfGoal attach(Wolf wolf) {
        WildWolfGoal goal = find(wolf);
        if (goal == null) {
            goal = new WildWolfGoal(wolf);
            wolf.goalSelector.addGoal(WildWolfGoal.PRIORITY, goal);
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
    }

    private static int inspect(CommandSourceStack source) {
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, INSPECT_RANGE * 2, INSPECT_RANGE * 2, INSPECT_RANGE * 2);
        WildWolfGoal nearest = null;
        double best = INSPECT_RANGE * INSPECT_RANGE;
        for (Wolf wolf : source.getLevel().getEntitiesOfClass(Wolf.class, box)) {
            WildWolfGoal goal = find(wolf);
            double distance = wolf.distanceToSqr(origin);
            if (goal != null && goal.wild() && distance <= best) {
                nearest = goal;
                best = distance;
            }
        }
        if (nearest == null) {
            source.sendFailure(Component.literal("No wild wolf within " + (int) INSPECT_RANGE + " blocks."));
            return 0;
        }
        Wolf wolf = nearest.wolf();
        String header = String.format(java.util.Locale.ROOT, "Wild wolf %s at %d %d %d (%.1f blocks)",
                wolf.getUUID().toString().substring(0, 8), wolf.getBlockX(), wolf.getBlockY(), wolf.getBlockZ(),
                Math.sqrt(best));
        source.sendSuccess(() -> Component.literal(header), false);
        for (String line : nearest.describe()) source.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int debug(CommandSourceStack source, boolean enabled) {
        debugNames = enabled;
        syncNames();
        source.sendSuccess(() -> Component.literal("Wildlife debug name tags " + (enabled ? "on" : "off")
                + " (" + LOADED.size() + " loaded wolves)."), false);
        return 1;
    }
}
