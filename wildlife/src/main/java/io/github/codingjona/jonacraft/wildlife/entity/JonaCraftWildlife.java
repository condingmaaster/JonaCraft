package io.github.codingjona.jonacraft.wildlife.entity;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.SchoolLogic;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic;
import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.ai.goal.FollowFlockLeaderGoal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Spider;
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
    private static final double NOISE_LIST_RANGE = 64.0;
    private static final int NAME_SYNC_INTERVAL_TICKS = 20;
    private static final float BLOCK_BREAK_RANGE = 16f;
    private static final float SPRINT_RANGE = 10f;
    private static final int SPRINT_SAMPLE_TICKS = 10;
    private static final float FIGHT_RANGE = 12f;

    // Server thread only. Goals of currently loaded creatures, used solely for the debug name tags.
    private static final Set<WildWolfGoal> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Set<MonsterGoal> MONSTERS = Collections.newSetFromMap(new IdentityHashMap<>());
    private static boolean debugNames;
    // Log lines without name tags (a tagged mob counts as name-tagged and is protected from the player combat moves).
    private static boolean debugLog;

    /** Whether {@code debug true} is on: birds then log every landing with its height numbers. */
    static boolean debugEnabled() { return debugNames; }

    /** Whether monster goals log their tactic mode changes: {@code debug true} or {@code debuglog true}. */
    static boolean tacticLogEnabled() { return debugNames || debugLog; }

    static org.slf4j.Logger logger() { return LOGGER; }
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(MOD_ID);
    private static final int TRACE_STEP_TICKS = 2;
    private static Mob traced;
    private static long traceUntil;
    private static Vec3 tracePos;

    @Override
    public void onInitialize() {
        WildlifeSounds.register();
        WildlifeEntities.register();
        WildlifeRuntime.loadConfig();
        WildlifeSettings.publish();
        WildWolfGoal.registerState();
        TrustHooks.register();
        FarmAnimalGoal.registerState();
        RaidDebug.register();
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Wolf wolf) {
                LOADED.add(attach(wolf));
            } else if (entity instanceof Monster monster) {
                MonsterGoal goal = attach(monster);
                if (goal != null) MONSTERS.add(goal);
            } else if (entity instanceof Animal animal) {
                attachFarm(animal);
            } else if (entity instanceof Villager villager) {
                attachVillager(villager);
            } else if (entity instanceof AbstractFish fish) {
                attachFish(fish);
            } else if (entity instanceof Dolphin dolphin) {
                attachDolphin(dolphin);
            } else if (entity instanceof Squid squid) {
                attachSquid(squid);
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof Wolf wolf) {
                WildWolfGoal goal = find(wolf);
                if (goal != null) {
                    LOADED.remove(goal);
                    goal.save();
                }
            } else if (entity instanceof Monster monster) {
                MonsterGoal goal = MonsterGoal.find(monster);
                if (goal != null) MONSTERS.remove(goal);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ShieldProbe.tick();
            if (server.getTickCount() % NAME_SYNC_INTERVAL_TICKS == 0) syncNames();
            if (traced != null && server.getTickCount() % TRACE_STEP_TICKS == 0) trace();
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
        ServerLifecycleEvents.SERVER_STARTING.register(server -> WildlifeRuntime.applyProfile());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LOADED.clear();
            MONSTERS.clear();
            traced = null;
            WildlifeRuntime.reset();
            ShieldProbe.reset();
            debugNames = false;
            debugLog = false;
        });
        // Fourth noise source: a fight involving a hostile mob (only villagers listen to it).
        ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, damageSource, baseDamage, damage, blocked) -> {
            Entity attacker = damageSource.getEntity();
            if (attacker == null || attacker == victim || !(victim.level() instanceof ServerLevel server)) return;
            if (!(attacker instanceof Enemy) && !(victim instanceof Enemy)) return;
            // Only villagers listen to fights: no villager in hearing range, no noise (keeps the shared buffer free).
            if (server.getEntitiesOfClass(Villager.class, AABB.ofSize(victim.position(), FIGHT_RANGE * 2,
                    FIGHT_RANGE * 2, FIGHT_RANGE * 2), Villager::isAlive).isEmpty()) {
                return;
            }
            WildlifeRuntime.postNoise(server, victim.getX(), victim.getY(), victim.getZ(), FIGHT_RANGE,
                    NoiseBuffer.Source.FIGHT, attacker.getUUID());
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
                        .then(Commands.literal("needs").then(Commands.argument("hunger", FloatArgumentType.floatArg(0f, 1f))
                                .then(Commands.argument("thirst", FloatArgumentType.floatArg(0f, 1f))
                                        .then(Commands.argument("fatigue", FloatArgumentType.floatArg(0f, 1f))
                                                .executes(context -> needs(context.getSource(),
                                                        FloatArgumentType.getFloat(context, "hunger"),
                                                        FloatArgumentType.getFloat(context, "thirst"),
                                                        FloatArgumentType.getFloat(context, "fatigue"), 16))
                                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 64))
                                                        .executes(context -> needs(context.getSource(),
                                                                FloatArgumentType.getFloat(context, "hunger"),
                                                                FloatArgumentType.getFloat(context, "thirst"),
                                                                FloatArgumentType.getFloat(context, "fatigue"),
                                                                IntegerArgumentType.getInteger(context, "radius"))))))))
                        .then(Commands.literal("herd").executes(context -> herd(context.getSource(), 32))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 128))
                                        .executes(context -> herd(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "radius")))))
                        .then(Commands.literal("trace").then(Commands.argument("ticks",
                                        IntegerArgumentType.integer(2, 1200))
                                .executes(context -> trace(context.getSource(),
                                        IntegerArgumentType.getInteger(context, "ticks")))))
                        .then(Commands.literal("stagger").then(Commands.argument("ticks",
                                        IntegerArgumentType.integer(1, 40))
                                .executes(context -> stagger(context.getSource(),
                                        IntegerArgumentType.getInteger(context, "ticks")))))
                        .then(Commands.literal("target").executes(context -> target(context.getSource())))
                        .then(Commands.literal("shieldfake").then(Commands.argument("raised", BoolArgumentType.bool())
                                .executes(context -> ShieldProbe.set(context.getSource(),
                                        BoolArgumentType.getBool(context, "raised")))))
                        .then(Commands.literal("shield").then(Commands.argument("raised", BoolArgumentType.bool())
                                .executes(context -> shield(context.getSource(),
                                        BoolArgumentType.getBool(context, "raised")))))
                        .then(Commands.literal("school").executes(context -> school(context.getSource())))
                        .then(Commands.literal("fishtier").then(Commands.argument("tier", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (String option : new String[] {"auto", "active", "near", "far"}) builder.suggest(option);
                                    return builder.buildFuture();
                                })
                                .executes(context -> fishTier(context.getSource(),
                                        StringArgumentType.getString(context, "tier")))))
                        .then(RaidDebug.command())
                        .then(Commands.literal("noises").executes(context -> noises(context.getSource())))
                        .then(Commands.literal("noise").then(Commands.argument("range",
                                        FloatArgumentType.floatArg(1f, NoiseBuffer.MAX_RANGE))
                                .executes(context -> noise(context.getSource(),
                                        FloatArgumentType.getFloat(context, "range")))))
                        .then(Commands.literal("debuglog").then(Commands.argument("enabled", BoolArgumentType.bool())
                                .executes(context -> {
                                    debugLog = BoolArgumentType.getBool(context, "enabled");
                                    context.getSource().sendSuccess(() -> Component.literal("Debug log " + (debugLog ? "on" : "off")
                                            + " (no name tags)."), false);
                                    return 1;
                                })))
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
        } else if (type == EntityType.SPIDER && monster instanceof Spider spider && WildlifeRuntime.spiderTactics()) {
            // Exactly the spider type: cave spiders (a subclass with their own type) stay vanilla on purpose.
            goal = new SpiderGoal(spider);
            monster.goalSelector.addGoal(SpiderGoal.PRIORITY, goal);
        } else if (type == EntityType.CREEPER && monster instanceof Creeper creeper && WildlifeRuntime.creeperTactics()) {
            goal = new CreeperGoal(creeper);
            monster.goalSelector.addGoal(CreeperGoal.PRIORITY, goal);
        } else if (type == EntityType.PILLAGER && monster instanceof Pillager pillager && WildlifeRuntime.pillagerTactics()) {
            // Flagless and without a move control of ours: the vanilla crossbow goal is never interrupted.
            goal = new PillagerGoal(pillager);
            monster.goalSelector.addGoal(PillagerGoal.PRIORITY, goal);
        } else if (type == EntityType.VINDICATOR && monster instanceof Vindicator vindicator
                && WildlifeRuntime.vindicatorTactics()) {
            goal = new VindicatorGoal(vindicator, ownMovesOnly(vindicator));
            monster.goalSelector.addGoal(VindicatorGoal.PRIORITY, goal);
        } else if (type == EntityType.WITCH && monster instanceof Witch witch && WildlifeRuntime.witchTactics()) {
            goal = new WitchGoal(witch, ownMovesOnly(witch));
            monster.goalSelector.addGoal(WitchGoal.PRIORITY, goal);
        } else if (type == EntityType.ENDERMAN && monster instanceof EnderMan enderman && WildlifeRuntime.endermenEnabled()) {
            goal = new EndermanGoal(enderman, SmoothMoveControl.install(enderman));
            monster.goalSelector.addGoal(EndermanGoal.PRIORITY, goal);
        } else if (type == EntityType.DROWNED && monster instanceof Drowned drowned
                && (WildlifeRuntime.drownedEnabled() || WildlifeRuntime.drownedTactics())) {
            // The vanilla DrownedMoveControl is kept. The range keeping is its own flagless goal so it can never
            // interrupt the trident goal; the hearing goal carries it for inspect output.
            DrownedRangeGoal range = null;
            if (WildlifeRuntime.drownedTactics()) {
                range = new DrownedRangeGoal(drowned);
                monster.goalSelector.addGoal(DrownedRangeGoal.PRIORITY, range);
            }
            goal = new DrownedGoal(drowned, range);
            monster.goalSelector.addGoal(DrownedGoal.PRIORITY, goal);
        } else if (type == EntityType.GUARDIAN && monster instanceof Guardian guardian
                && WildlifeRuntime.guardiansEnabled()) {
            // Exactly the guardian type: the elder guardian (own type) stays completely vanilla.
            goal = new GuardianGoal(guardian);
            monster.goalSelector.addGoal(GuardianGoal.PRIORITY, goal);
        }
        return goal;
    }

    /** Smooth control that only shapes our own moves (raid pathing, patrols and every vanilla move stay exact). */
    private static SmoothMoveControl ownMovesOnly(Monster monster) {
        SmoothMoveControl control = SmoothMoveControl.install(monster);
        if (control != null) {
            control.setOwnMoveOnly(true);
            control.setSmooth(true);
        }
        return control;
    }

    /**
     * Exactly the vanilla cow, mooshroom, sheep, pig and chicken types, behind their config switches: at most one
     * goal, at the priority of the vanilla random stroll (so every other vanilla goal outranks it). With the switch
     * off nothing is added and the move control is not replaced, i.e. the animal is completely vanilla.
     */
    private static void attachFarm(Animal animal) {
        io.github.codingjona.jonacraft.wildlife.FarmLogic.Species species = FarmAnimalGoal.speciesOf(animal.getType());
        if (species == null || !WildlifeRuntime.animalEnabled(species) || FarmAnimalGoal.find(animal) != null) return;
        int priority = FarmAnimalGoal.strollPriority(animal);
        if (priority < 0) return;
        SmoothMoveControl control = SmoothMoveControl.install(animal);
        if (control != null) {
            // Smoothing only for our own walks; panic, tempt, breed, follow-parent and leads stay vanilla.
            control.setOwnMoveOnly(true);
            control.setSmooth(true);
        }
        animal.goalSelector.addGoal(priority, new FarmAnimalGoal(animal, species, control));
    }

    /**
     * Exactly the vanilla villager type (wandering traders and zombie villagers are other types): one flagless goal
     * that never touches the brain's behaviours. The move control is only replaced when the gait switch is on.
     */
    private static void attachVillager(Villager villager) {
        if (villager.getType() != EntityType.VILLAGER || !WildlifeRuntime.villagersEnabled()
                || VillagerGoal.find(villager) != null) {
            return;
        }
        SmoothMoveControl control = WildlifeRuntime.villagerGait() ? SmoothMoveControl.install(villager) : null;
        villager.goalSelector.addGoal(0, new VillagerGoal(villager, control));
    }

    /**
     * Exactly the vanilla cod, salmon, tropical fish and pufferfish types, behind their config switches: one school
     * goal at priority 3 (panic and fleeing from players outrank it) and, for schooling fish, the vanilla
     * follow-the-leader goal wrapped at its own priority so its path to the leader pauses while the school goal steers.
     * With the switch off nothing is added or replaced.
     */
    private static void attachFish(AbstractFish fish) {
        SchoolLogic.Species species = FishSchoolGoal.speciesOf(fish.getType());
        if (species == null || !WildlifeRuntime.fishEnabled(species) || FishSchoolGoal.find(fish) != null) return;
        FishSchoolGoal school = new FishSchoolGoal(fish, species);
        WrappedGoal flock = null;
        for (WrappedGoal wrapped : fish.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof FollowFlockLeaderGoal) flock = wrapped;
        }
        if (flock != null) {
            int priority = flock.getPriority();
            net.minecraft.world.entity.ai.goal.Goal vanilla = flock.getGoal();
            fish.goalSelector.removeGoal(vanilla);
            fish.goalSelector.addGoal(priority, new FlockGate(vanilla, school));
        }
        fish.goalSelector.addGoal(FishSchoolGoal.PRIORITY, school);
    }

    /** Exactly the vanilla dolphin type, behind its switch: one pod goal (priority 3, see {@link DolphinPodGoal}). */
    private static void attachDolphin(Dolphin dolphin) {
        if (dolphin.getType() != EntityType.DOLPHIN || !WildlifeRuntime.dolphinsEnabled()
                || DolphinPodGoal.find(dolphin) != null) {
            return;
        }
        dolphin.goalSelector.addGoal(DolphinPodGoal.PRIORITY, new DolphinPodGoal(dolphin));
    }

    /** Vanilla squid and glow squid, each behind its own switch: one flagless drift goal after the vanilla goals. */
    private static void attachSquid(Squid squid) {
        EntityType<?> type = squid.getType();
        if ((type != EntityType.SQUID && type != EntityType.GLOW_SQUID) || !SquidDriftGoal.enabledFor(squid)
                || SquidDriftGoal.find(squid) != null) {
            return;
        }
        squid.goalSelector.addGoal(SquidDriftGoal.PRIORITY, new SquidDriftGoal(squid));
    }

    static WildWolfGoal findWolfGoal(Wolf wolf) { return find(wolf); }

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
            source.sendFailure(Component.literal("No wild wolf, bird, deer, farm animal, villager, water mob or affected monster within "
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
        if (entity instanceof Animal animal && FarmAnimalGoal.speciesOf(animal.getType()) != null) return true;
        if (entity instanceof Villager villager && villager.getType() == EntityType.VILLAGER) return true;
        if (entity instanceof AbstractFish fish && FishSchoolGoal.speciesOf(fish.getType()) != null) return true;
        if (entity instanceof Dolphin dolphin && dolphin.getType() == EntityType.DOLPHIN) return true;
        if (entity instanceof Squid squid && (squid.getType() == EntityType.SQUID
                || squid.getType() == EntityType.GLOW_SQUID)) {
            return true;
        }
        return entity instanceof BirdEntity || entity instanceof DeerEntity;
    }

    private static String[] lines(Entity entity) {
        if (entity instanceof Wolf wolf) return find(wolf).describe();
        if (entity instanceof Monster monster) return MonsterGoal.find(monster).describe();
        if (entity instanceof BirdEntity bird) return bird.describe();
        if (entity instanceof DeerEntity deer && deer.goal() != null) return deer.goal().describe();
        if (entity instanceof Villager villager) {
            VillagerGoal goal = VillagerGoal.find(villager);
            return goal != null ? goal.describe() : new String[] {"villager: no wildlife goal attached (switch off),"
                    + " completely VANILLA; move control " + villager.getMoveControl().getClass().getSimpleName()};
        }
        if (entity instanceof Dolphin dolphin) {
            DolphinPodGoal goal = DolphinPodGoal.find(dolphin);
            return goal != null ? goal.describe() : new String[] {"dolphin: no pod goal attached (switch off),"
                    + " completely VANILLA"};
        }
        if (entity instanceof Squid squid) {
            SquidDriftGoal goal = SquidDriftGoal.find(squid);
            return goal != null ? goal.describe() : new String[] {"squid: no drift goal attached (switch off),"
                    + " completely VANILLA"};
        }
        if (entity instanceof AbstractFish fish) {
            FishSchoolGoal goal = FishSchoolGoal.find(fish);
            return goal != null ? goal.describe() : new String[] {"fish: no school goal attached (switch off),"
                    + " completely VANILLA"};
        }
        if (entity instanceof Animal animal) {
            FarmAnimalGoal goal = FarmAnimalGoal.find(animal);
            return goal != null ? goal.describe() : new String[] {"farm animal: no wildlife goal attached (switch off),"
                    + " completely VANILLA; move control " + animal.getMoveControl().getClass().getSimpleName()};
        }
        return new String[0];
    }

    /**
     * Test aid (op level 2): sets hunger, thirst and fatigue of every deer and wild wolf within the radius (farm
     * animals: thirst only, they keep no other need). Fear is left as it is.
     */
    private static int needs(CommandSourceStack source, float hunger, float thirst, float fatigue, int radius) {
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, radius * 2.0, radius * 2.0, radius * 2.0);
        long now = source.getLevel().getGameTime();
        int deer = 0, wolves = 0, farm = 0;
        for (Entity entity : source.getLevel().getEntitiesOfClass(Entity.class, box, Entity::isAlive)) {
            if (entity instanceof DeerEntity d) {
                float fear = d.mind().needs().fear();
                d.mind().override(new io.github.codingjona.jonacraft.wildlife.Needs(hunger, thirst, fatigue, fear));
                deer++;
            } else if (entity instanceof Wolf wolf && find(wolf) != null && find(wolf).wild()) {
                io.github.codingjona.jonacraft.wildlife.AnimalMind mind = find(wolf).mind();
                mind.override(new io.github.codingjona.jonacraft.wildlife.Needs(hunger, thirst, fatigue, mind.needs().fear()));
                wolves++;
            } else if (entity instanceof Animal animal && FarmAnimalGoal.find(animal) != null) {
                FarmAnimalGoal.find(animal).setThirst(thirst, now);
                farm++;
            }
        }
        String text = String.format(java.util.Locale.ROOT,
                "Needs set (hunger=%.2f thirst=%.2f fatigue=%.2f) on %d deer, %d wild wolves, %d farm animals (thirst).",
                hunger, thirst, fatigue, deer, wolves, farm);
        source.sendSuccess(() -> Component.literal(text), false);
        return deer + wolves + farm;
    }

    /** Test aid: one line per deer, wild wolf and farm animal within the radius, then totals. */
    private static int herd(CommandSourceStack source, int radius) {
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, radius * 2.0, radius * 2.0, radius * 2.0);
        java.util.Locale root = java.util.Locale.ROOT;
        long now = source.getLevel().getGameTime();
        int deer = 0, asleep = 0, sentinels = 0, drinking = 0, returning = 0, wolves = 0, farm = 0, farmAsleep = 0;
        long drinks = 0, paths = 0, unreachable = 0, wakes = 0, probes = 0;
        double thirst = 0;
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (Entity entity : source.getLevel().getEntitiesOfClass(Entity.class, box, Entity::isAlive)) {
            if (entity instanceof DeerEntity d && d.goal() != null) {
                DeerGoal g = d.goal();
                io.github.codingjona.jonacraft.wildlife.Needs n = d.mind().needs();
                io.github.codingjona.jonacraft.wildlife.HomeRange home = d.home();
                deer++;
                if (g.asleep()) asleep++;
                if (g.sentinel()) sentinels++;
                if (d.posture() == DeerEntity.Posture.DRINK) drinking++;
                if (g.returningHome()) returning++;
                drinks += g.drinks();
                paths += g.waterPaths();
                unreachable += g.waterUnreachable();
                wakes += g.wakes();
                probes += g.probes();
                thirst += n.thirst();
                lines.add(String.format(root, " deer %s%s %s/%s pos=%.1f,%.1f,%.1f h=%.2f t=%.3f f=%.2f fear=%.2f%s%s"
                                + " home=%.1f water=%d drinks=%d paths=%d/%d wakes=%d grp=%d/%d reads=%d",
                        d.getUUID().toString().substring(0, 8), d.isBaby() ? "(calf)" : "", g.action(), d.posture(),
                        d.getX(), d.getY(), d.getZ(), n.hunger(), n.thirst(), n.fatigue(), n.fear(),
                        g.asleep() ? " ASLEEP" : "", g.sentinel() ? " SENTINEL" : "",
                        home == null ? -1.0 : home.distanceTo(d.getX(), d.getZ()), d.mind().waterMemories(now),
                        g.drinks(), g.waterUnreachable(), g.waterPaths(), g.wakes(), g.watchGroup() + 1, g.watchGroups(),
                        g.peakReads()));
            } else if (entity instanceof Wolf wolf && find(wolf) != null && find(wolf).wild()) {
                WildWolfGoal g = find(wolf);
                io.github.codingjona.jonacraft.wildlife.Needs n = g.mind().needs();
                wolves++;
                drinks += g.drinks();
                paths += g.waterPaths();
                unreachable += g.waterUnreachable();
                wakes += g.wakes();
                probes += g.probes();
                lines.add(String.format(root, " wolf %s %s pos=%.1f,%.1f,%.1f h=%.2f t=%.3f f=%.2f home=%.1f water=%d"
                                + " drinks=%d paths=%d/%d wakes=%d", wolf.getUUID().toString().substring(0, 8), g.action(),
                        wolf.getX(), wolf.getY(), wolf.getZ(), n.hunger(), n.thirst(), n.fatigue(),
                        g.home() == null ? -1.0 : g.home().distanceTo(wolf.getX(), wolf.getZ()),
                        g.mind().waterMemories(now), g.drinks(), g.waterUnreachable(), g.waterPaths(), g.wakes()));
            } else if (entity instanceof Animal animal && FarmAnimalGoal.find(animal) != null) {
                FarmAnimalGoal g = FarmAnimalGoal.find(animal);
                farm++;
                if (g.asleep()) farmAsleep++;
                lines.add(String.format(root, " %s %s %s pos=%.1f,%.1f,%.1f thirst=%.3f drinks=%d",
                        animal.getType().toShortString(), animal.getUUID().toString().substring(0, 8), g.traceInfo(),
                        animal.getX(), animal.getY(), animal.getZ(), g.thirst(), g.drinks()));
            }
        }
        long day = source.getLevel().getDayTime() % 24000L;
        String total = String.format(root, "herd t=%d day=%d: deer=%d asleep=%d sentinels=%d drinking=%d returning=%d"
                        + " meanThirst=%.3f | wolves=%d | farm=%d asleep=%d | drinks=%d waterPaths=%d unreachable=%d"
                        + " probes=%d wakes=%d | budget granted=%d refused=%d",
                now, day, deer, asleep, sentinels, drinking, returning, deer == 0 ? 0.0 : thirst / deer, wolves, farm,
                farmAsleep, drinks, paths, unreachable, probes, wakes, WildlifeRuntime.budget().granted(),
                WildlifeRuntime.budget().refused());
        source.sendSuccess(() -> Component.literal(total), false);
        for (String line : lines) source.sendSuccess(() -> Component.literal(line), false);
        return deer + wolves + farm;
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

    /**
     * Test aid (no player on a headless server): the nearest affected monster takes the nearest non-monster
     * living entity (e.g. a villager) within range as its attack target, as if it had spotted it.
     */
    private static int target(CommandSourceStack source) {
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, INSPECT_RANGE * 2, INSPECT_RANGE * 2, INSPECT_RANGE * 2);
        Monster mob = null;
        for (Monster monster : source.getLevel().getEntitiesOfClass(Monster.class, box,
                m -> m.isAlive() && MonsterGoal.find(m) != null)) {
            if (mob == null || monster.distanceToSqr(origin) < mob.distanceToSqr(origin)) mob = monster;
        }
        net.minecraft.world.entity.LivingEntity prey = null;
        for (net.minecraft.world.entity.LivingEntity living : source.getLevel().getEntitiesOfClass(
                net.minecraft.world.entity.LivingEntity.class, box, l -> l.isAlive() && !(l instanceof Monster))) {
            if (prey == null || living.distanceToSqr(origin) < prey.distanceToSqr(origin)) prey = living;
        }
        if (mob == null || prey == null) {
            source.sendFailure(Component.literal("Need an affected monster and a non-monster within " + (int) INSPECT_RANGE + " blocks."));
            return 0;
        }
        mob.setTarget(prey);
        String text = mob.getType().toShortString() + " " + mob.getUUID().toString().substring(0, 8) + " now targets "
                + prey.getType().toShortString() + ".";
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    /**
     * Test aid (a headless server has no player who can raise a shield): the non-monster, non-player living entities
     * within range (the stand-in targets of the other test aids) count as holding a raised shield, or stop doing so.
     * Players, including the operator who types the command, are never marked. Only the monsters' reading of "is the
     * target blocking" is affected (see {@link WildlifeRuntime#blocking}); the flags are weak, dropped when the entity
     * is removed and cleared when the server stops. {@code shieldfake} uses a real shield instead.
     */
    private static int shield(CommandSourceStack source, boolean raised) {
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, INSPECT_RANGE * 2, INSPECT_RANGE * 2, INSPECT_RANGE * 2);
        int count = 0;
        int players = 0;
        for (net.minecraft.world.entity.LivingEntity living : source.getLevel().getEntitiesOfClass(
                net.minecraft.world.entity.LivingEntity.class, box, l -> l.isAlive() && !(l instanceof Monster))) {
            if (living instanceof net.minecraft.world.entity.player.Player) players++;
            else if (WildlifeRuntime.testBlocking(living, raised)) count++;
        }
        int total = count;
        int skipped = players;
        source.sendSuccess(() -> Component.literal("Shield " + (raised ? "raised" : "lowered") + " for " + total
                + " non-monster entit" + (total == 1 ? "y" : "ies") + " within " + (int) INSPECT_RANGE + " blocks; "
                + skipped + " player(s) left out (players are never marked)."), false);
        return count;
    }

    /** Test aid for the player-combat hook: {@link WildlifeRuntime#postStagger} on the nearest affected monster. */
    private static int stagger(CommandSourceStack source, int ticks) {
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, INSPECT_RANGE * 2, INSPECT_RANGE * 2, INSPECT_RANGE * 2);
        Monster nearest = null;
        for (Monster monster : source.getLevel().getEntitiesOfClass(Monster.class, box,
                m -> m.isAlive() && MonsterGoal.find(m) != null)) {
            if (nearest == null || monster.distanceToSqr(origin) < nearest.distanceToSqr(origin)) nearest = monster;
        }
        if (nearest == null) {
            source.sendFailure(Component.literal("No affected monster within " + (int) INSPECT_RANGE + " blocks."));
            return 0;
        }
        WildlifeRuntime.postStagger(nearest, ticks);
        String id = nearest.getType().toShortString() + " " + nearest.getUUID().toString().substring(0, 8);
        source.sendSuccess(() -> Component.literal("Posted stagger " + ticks + "t to " + id + "."), false);
        return 1;
    }

    /** Diagnostics: logs position, real speed, movement heading and facing of the nearest affected monster. */
    private static int trace(CommandSourceStack source, int ticks) {
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, INSPECT_RANGE * 2, INSPECT_RANGE * 2, INSPECT_RANGE * 2);
        Mob nearest = null;
        for (Mob candidate : source.getLevel().getEntitiesOfClass(Mob.class, box, m -> m.isAlive()
                && ((m instanceof Monster monster && MonsterGoal.find(monster) != null)
                || (m instanceof Animal animal && FarmAnimalGoal.find(animal) != null)))) {
            if (nearest == null || candidate.distanceToSqr(origin) < nearest.distanceToSqr(origin)) nearest = candidate;
        }
        if (nearest == null) {
            source.sendFailure(Component.literal("No affected monster or farm animal within " + (int) INSPECT_RANGE + " blocks."));
            return 0;
        }
        traced = nearest;
        tracePos = nearest.position();
        traceUntil = source.getLevel().getGameTime() + ticks;
        String id = nearest.getType().toShortString() + " " + nearest.getUUID().toString().substring(0, 8);
        source.sendSuccess(() -> Component.literal("Tracing " + id + " for " + ticks + " ticks (see the server log)."), false);
        return 1;
    }

    private static void trace() {
        Mob mob = traced;
        long now = mob.level().getGameTime();
        String modeName = mob instanceof Monster monster && MonsterGoal.find(monster) != null
                ? MonsterGoal.find(monster).modeName()
                : mob instanceof Animal animal && FarmAnimalGoal.find(animal) != null
                ? FarmAnimalGoal.find(animal).traceInfo() + " " + farmMovement(animal) : null;
        if (!mob.isAlive() || mob.isRemoved() || modeName == null || now > traceUntil) {
            traced = null;
            return;
        }
        Vec3 pos = mob.position();
        double dx = pos.x - tracePos.x, dz = pos.z - tracePos.z;
        double speed = Math.sqrt(dx * dx + dz * dz) / TRACE_STEP_TICKS;
        // Same convention as entity yaw: 0 = south (+z), 90 = west (-x).
        String heading = speed < 0.005 ? "-" : String.format(java.util.Locale.ROOT, "%.0f",
                net.minecraft.util.Mth.wrapDegrees(Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
        tracePos = pos;
        LOGGER.info(String.format(java.util.Locale.ROOT, "trace %s t=%d mode=%s pos=%.2f,%.2f,%.2f speed=%.3f b/t"
                        + " moveHeading=%s bodyYaw=%.0f headYaw=%.0f target=%s", mob.getType().toShortString(), now,
                modeName, pos.x, pos.y, pos.z, speed, heading, net.minecraft.util.Mth.wrapDegrees(mob.yBodyRot),
                net.minecraft.util.Mth.wrapDegrees(mob.getYHeadRot()),
                mob.getTarget() == null ? "-" : mob.getTarget().getType().toShortString()));
    }

    // Ramped speed of the smooth control and, for a baby, the distance to the nearest adult of its kind.
    private static String farmMovement(Animal animal) {
        String speed = animal.getMoveControl() instanceof SmoothMoveControl smooth
                ? String.format(java.util.Locale.ROOT, "ramp=%.3f", smooth.currentSpeed()) : "ramp=-";
        if (!animal.isBaby()) return speed;
        double best = Double.NaN;
        for (Animal adult : animal.level().getEntitiesOfClass(Animal.class, animal.getBoundingBox().inflate(8.0, 4.0, 8.0),
                a -> a != animal && a.getType() == animal.getType() && !a.isBaby())) {
            double d = animal.distanceTo(adult);
            if (!(d >= best)) best = d;
        }
        return speed + String.format(java.util.Locale.ROOT, " parentDist=%.2f", best);
    }

    private static final double SCHOOL_RANGE = 48.0;

    /**
     * Diagnostics: per fish species within range, the count, how many are in water, how many school goals steer,
     * the mode counts, centroid, mean and largest distance to the centroid, mean nearest-neighbour distance and the
     * smallest water depth above a fish (blocks of water up to the surface, capped at 4). Also written to the log.
     */
    private static int school(CommandSourceStack source) {
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, SCHOOL_RANGE * 2, SCHOOL_RANGE * 2, SCHOOL_RANGE * 2);
        java.util.List<AbstractFish> all = source.getLevel().getEntitiesOfClass(AbstractFish.class, box,
                f -> f.isAlive() && FishSchoolGoal.speciesOf(f.getType()) != null);
        int lines = 0;
        for (SchoolLogic.Species species : SchoolLogic.Species.values()) {
            java.util.List<AbstractFish> fish = new java.util.ArrayList<>();
            for (AbstractFish f : all) if (FishSchoolGoal.speciesOf(f.getType()) == species) fish.add(f);
            if (fish.isEmpty()) continue;
            int n = fish.size(), inWater = 0, running = 0;
            java.util.EnumMap<FishSchoolGoal.Mode, Integer> modes = new java.util.EnumMap<>(FishSchoolGoal.Mode.class);
            double[] xs = new double[n], ys = new double[n], zs = new double[n];
            int minDepth = 4;
            double biasX = 0, biasZ = 0;
            int biased = 0;
            int confinedCount = 0, goals = 0;
            double speedSum = 0, turnSum = 0;
            for (int i = 0; i < n; i++) {
                AbstractFish f = fish.get(i);
                xs[i] = f.getX();
                ys[i] = f.getY();
                zs[i] = f.getZ();
                if (f.isInWater()) inWater++;
                FishSchoolGoal goal = FishSchoolGoal.find(f);
                if (goal != null) {
                    if (goal.steering()) running++;
                    if (goal.confined()) confinedCount++;
                    speedSum += goal.avgSpeed();
                    turnSum += goal.avgTurn();
                    goals++;
                    modes.merge(goal.mode(), 1, Integer::sum);
                    // Where each fish's chosen neighbours lie relative to it (an unbiased choice averages near 0).
                    double[] bias = goal.neighbourOffset();
                    if (bias != null) {
                        biasX += bias[0];
                        biasZ += bias[1];
                        biased++;
                    }
                }
                int depth = 0;
                net.minecraft.core.BlockPos.MutableBlockPos pos = f.blockPosition().mutable();
                while (depth < 4 && source.getLevel().getFluidState(pos.move(0, 1, 0))
                        .is(net.minecraft.tags.FluidTags.WATER)) {
                    depth++;
                }
                minDepth = Math.min(minDepth, depth);
            }
            double cx = 0, cy = 0, cz = 0;
            for (int i = 0; i < n; i++) {
                cx += xs[i];
                cy += ys[i];
                cz += zs[i];
            }
            cx /= n;
            cy /= n;
            cz /= n;
            double max = 0, nnSum = 0;
            for (int i = 0; i < n; i++) {
                max = Math.max(max, Math.sqrt(sq(xs[i] - cx) + sq(ys[i] - cy) + sq(zs[i] - cz)));
                double nn = Double.MAX_VALUE;
                for (int j = 0; j < n; j++) {
                    if (j != i) nn = Math.min(nn, Math.sqrt(sq(xs[i] - xs[j]) + sq(ys[i] - ys[j]) + sq(zs[i] - zs[j])));
                }
                if (n > 1) nnSum += nn;
            }
            String line = String.format(java.util.Locale.ROOT, "school %s n=%d inWater=%d running=%d modes=%s"
                            + " centroid=%.1f %.1f %.1f spread=%.2f maxSpread=%.2f nearestNeighbour=%.2f minWaterAbove=%d"
                            + " neighbourBias=%.2f %.2f confined=%d avgSpeed=%.3f avgTurn=%.1f t=%d", species, n, inWater,
                    running, modes, cx, cy, cz,
                    SchoolLogic.spread(xs, ys, zs, n), max, n > 1 ? nnSum / n : 0.0, minDepth,
                    biased > 0 ? biasX / biased : 0.0, biased > 0 ? biasZ / biased : 0.0,
                    confinedCount, goals > 0 ? speedSum / goals : 0.0, goals > 0 ? turnSum / goals : 0.0,
                    source.getLevel().getGameTime());
            LOGGER.info(line);
            source.sendSuccess(() -> Component.literal(line), false);
            lines++;
        }
        if (lines == 0) {
            source.sendFailure(Component.literal("No cod, salmon, tropical fish or pufferfish within "
                    + (int) SCHOOL_RANGE + " blocks."));
        }
        return lines;
    }

    private static double sq(double v) {
        return v * v;
    }

    /** Test aid (no player on a headless server): forces the tier of every water goal, or {@code auto}. */
    private static int fishTier(CommandSourceStack source, String value) {
        String key = value.toLowerCase(java.util.Locale.ROOT);
        if (!key.equals("auto") && !key.equals("active") && !key.equals("near") && !key.equals("far")) {
            source.sendFailure(Component.literal("Use auto, active, near or far."));
            return 0;
        }
        Locomotion.Tier tier = switch (key) {
            case "active" -> Locomotion.Tier.ACTIVE;
            case "near" -> Locomotion.Tier.NEAR;
            case "far" -> Locomotion.Tier.FAR;
            default -> null;
        };
        WildlifeRuntime.forceWaterTier(tier);
        source.sendSuccess(() -> Component.literal("Water mob tier " + (tier == null ? "measured from players"
                : "forced to " + tier) + " (applies within a second)."), false);
        return 1;
    }

    /** Diagnostics: every unexpired noise within reach of the command position, newest first. */
    private static int noises(CommandSourceStack source) {
        Vec3 origin = source.getPosition();
        long now = source.getLevel().getGameTime();
        java.util.List<NoiseBuffer.Noise> all = WildlifeRuntime.noise(source.getLevel()).snapshot(now);
        int shown = 0;
        for (NoiseBuffer.Noise n : all) {
            double distance = Math.sqrt(origin.distanceToSqr(n.x(), n.y(), n.z()));
            if (distance > NOISE_LIST_RANGE) continue;
            shown++;
            float here = n.loudnessAt(origin.x, origin.y, origin.z);
            String line = String.format(java.util.Locale.ROOT, "%s at %.1f %.1f %.1f range=%.1f age=%dt source=%s"
                            + " distance=%.1f loudnessHere=%.2f%s", n.source(), n.x(), n.y(), n.z(), n.range(),
                    now - n.time(), n.sourceId() == null ? "-" : n.sourceId().toString().substring(0, 8), distance,
                    here, here >= MonsterLogic.HEARING_MIN_LOUDNESS ? "" : " (below monster threshold, walls not counted)");
            source.sendSuccess(() -> Component.literal(line), false);
        }
        int count = shown;
        source.sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT, "%d noise(s) within %d blocks"
                        + " (%d in this dimension, lifetime %dt, monsters.hearing=%s, threshold %.2f).", count,
                (int) NOISE_LIST_RANGE, all.size(), NoiseBuffer.LIFETIME_TICKS, WildlifeRuntime.hearingEnabled(),
                MonsterLogic.HEARING_MIN_LOUDNESS)), false);
        return count;
    }

    /** Test aid: posts an EXTERNAL noise (the kind the voice bridge posts) at the command position. */
    private static int noise(CommandSourceStack source, float range) {
        Vec3 origin = source.getPosition();
        Entity entity = source.getEntity();
        WildlifeRuntime.postNoise(source.getLevel(), origin.x, origin.y, origin.z, range, NoiseBuffer.Source.EXTERNAL,
                entity == null ? null : entity.getUUID());
        source.sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "Posted EXTERNAL test noise at %.1f %.1f %.1f range=%.1f (monsters.hearing=%s).", origin.x, origin.y,
                origin.z, range, WildlifeRuntime.hearingEnabled())), false);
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
