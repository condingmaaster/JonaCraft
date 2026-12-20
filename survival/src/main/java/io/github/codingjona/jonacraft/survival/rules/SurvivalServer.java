package io.github.codingjona.jonacraft.survival.rules;

import io.github.codingjona.jonacraft.survival.JonaCraftSurvival;
import io.github.codingjona.jonacraft.survival.logic.DamageFloor;
import io.github.codingjona.jonacraft.survival.logic.HookStatus;
import io.github.codingjona.jonacraft.survival.logic.HookTable.Mechanic;
import io.github.codingjona.jonacraft.survival.logic.Hint;
import io.github.codingjona.jonacraft.survival.logic.MealMemory;
import io.github.codingjona.jonacraft.survival.logic.PlayerSurvival;
import io.github.codingjona.jonacraft.survival.logic.SurvivalConfig;
import io.github.codingjona.jonacraft.survival.logic.SurvivalStep;
import io.github.codingjona.jonacraft.survival.net.SurvivalPayloads;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Server side of the module: the staggered per-player sample, damage, attribute modifiers, hints and the state
 * payload. Runs on the server thread only. Cost per tick: one modulo per online player; a player's sample runs once
 * per {@code sample_interval_ticks}.
 */
public final class SurvivalServer {
    private SurvivalServer() {}

    public static volatile SurvivalConfig config = SurvivalConfig.DEFAULTS;
    public static final ResourceKey<DamageType> DEHYDRATION = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(JonaCraftSurvival.MOD_ID, "dehydration"));
    public static final ResourceKey<DamageType> OVERHEATING = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(JonaCraftSurvival.MOD_ID, "overheating"));
    static final ResourceLocation SLOW_ID = ResourceLocation.fromNamespaceAndPath(JonaCraftSurvival.MOD_ID, "very_cold");
    static final ResourceLocation MINING_ID = ResourceLocation.fromNamespaceAndPath(JonaCraftSurvival.MOD_ID, "exhausted");
    private static final AttributeModifier SLOW = new AttributeModifier(SLOW_ID, -0.10,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final AttributeModifier MINING = new AttributeModifier(MINING_ID, -0.10,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    public static void tick(MinecraftServer server) {
        SurvivalConfig cfg = config;
        int interval = cfg.sampleInterval();
        int now = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.isSprinting()) {
                enforceSprint(p); // every tick: the client restarts sprinting each tick while its key is held
            }
            if (Math.floorMod(now + p.getId(), interval) == 0) {
                sample(p, interval);
            }
        }
    }

    /**
     * Thirst at 2 or less forbids sprinting. The client predicts it (mixin) but the server does not rely on that:
     * a sprinting player whose state forbids it is stopped here. Returns whether sprinting was stopped.
     */
    public static boolean enforceSprint(ServerPlayer p) {
        if (!p.isSprinting()) {
            return false;
        }
        if (!SurvivalStep.mustStopSprint(SurvivalData.of(p), config, p.isPassenger(), p.getAbilities().mayfly)) {
            return false;
        }
        p.setSprinting(false);
        return true;
    }

    public static DamageFloor.Difficulty difficulty(ServerLevel level) {
        Difficulty d = level.getDifficulty();
        return switch (d) {
            case PEACEFUL -> DamageFloor.Difficulty.PEACEFUL;
            case EASY -> DamageFloor.Difficulty.EASY;
            case NORMAL -> DamageFloor.Difficulty.NORMAL;
            case HARD -> DamageFloor.Difficulty.HARD;
        };
    }

    public static boolean exempt(Player p) {
        return p.isCreative() || p.isSpectator() || p.getAbilities().invulnerable;
    }

    public static boolean sitting(Player p) {
        Entity v = p.getVehicle();
        return v != null && v.getType().is(SurvivalTags.SEATS);
    }

    /** What one sample did, for the debug commands. */
    public record Report(EnvironmentSampler.Sample sample, SurvivalStep.Result result, float healthBefore,
                         float healthAfter) {}

    /** The per-player update, identical for real players and the debug fake player. */
    public static Report sample(ServerPlayer p, int ticks) {
        SurvivalConfig cfg = config;
        PlayerSurvival s = SurvivalData.of(p);
        ServerLevel level = p.serverLevel();
        boolean exempt = exempt(p);
        boolean sitting = cfg.restOn() && sitting(p);
        EnvironmentSampler.Sample env = null;
        if (!exempt && (cfg.temperatureOn() || sitting)) {
            env = EnvironmentSampler.sample(level, p.blockPosition(), p, s, cfg, ticks, sitting, false);
        }
        float before = p.getHealth();
        SurvivalStep.Context ctx = new SurvivalStep.Context(ticks, difficulty(level), before, exempt, sitting,
                env != null && env.nearCampfire());
        SurvivalStep.Result r = SurvivalStep.sample(s, cfg, cfg.temperatureOn() && env != null ? env.inputs() : null,
                ctx);
        if (r.thirstDamage() > 0) {
            hurt(p, source(level, DEHYDRATION), r.thirstDamage());
        }
        if (r.temperatureDamage() > 0) {
            hurt(p, s.zone.cold() ? level.damageSources().freeze() : source(level, OVERHEATING), r.temperatureDamage());
        }
        applyModifiers(p, s);
        sendHints(p, r.newHints());
        sync(p, s, false);
        return new Report(env, r, before, p.getHealth());
    }

    static DamageSource source(ServerLevel level, ResourceKey<DamageType> key) {
        Holder<DamageType> holder = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key);
        return new DamageSource(holder);
    }

    /**
     * Real players take normal damage (armour-bypassing damage types). The debug fake player is invulnerable by
     * design, so the same allowed amount is subtracted directly; the floor decision is identical.
     */
    static void hurt(ServerPlayer p, DamageSource source, float amount) {
        if (p instanceof FakePlayer) {
            p.setHealth(Math.max(0f, p.getHealth() - amount));
        } else {
            p.hurt(source, amount);
        }
    }

    static void applyModifiers(ServerPlayer p, PlayerSurvival s) {
        toggle(p.getAttribute(Attributes.MOVEMENT_SPEED), SLOW, s.slowed);
        toggle(p.getAttribute(Attributes.BLOCK_BREAK_SPEED), MINING, s.miningSlowed);
    }

    private static void toggle(AttributeInstance inst, AttributeModifier mod, boolean on) {
        if (inst == null) {
            return;
        }
        if (on) {
            if (!inst.hasModifier(mod.id())) {
                inst.addTransientModifier(mod);
            }
        } else if (inst.hasModifier(mod.id())) {
            inst.removeModifier(mod.id());
        }
    }

    /** One-time hints: a chat line (stays readable) and the same text on the action bar. */
    public static void sendHints(ServerPlayer p, int bits) {
        if (bits == 0 || p instanceof FakePlayer) {
            return;
        }
        for (Hint h : Hint.values()) {
            if ((bits & h.bit()) != 0) {
                // Without the client hook for drinking by hand the hint must not teach it (see HookTable).
                boolean noHand = h == Hint.THIRSTY && !HookStatus.on(Mechanic.HAND_DRINK);
                Component text = noHand
                        ? Component.translatableWithFallback(h.langKey() + ".no_hand",
                                "You are thirsty. Drink a water bottle.")
                        : Component.translatableWithFallback(h.langKey(), h.english);
                p.sendSystemMessage(text);
                p.displayClientMessage(text, true);
            }
        }
    }

    /** Sets a hint bit and shows it if it is new. */
    public static void hintOnce(ServerPlayer p, PlayerSurvival s, Hint h) {
        if (!config.hints() || (s.hints & h.bit()) != 0) {
            return;
        }
        s.hints |= h.bit();
        sendHints(p, h.bit());
    }

    public static void sync(ServerPlayer p, PlayerSurvival s, boolean force) {
        if (p instanceof FakePlayer || !ServerPlayNetworking.canSend(p, SurvivalPayloads.State.TYPE)) {
            return;
        }
        SurvivalConfig cfg = config;
        int flags = (cfg.thirstOn() ? SurvivalPayloads.THIRST_ON : 0)
                | (cfg.temperatureOn() ? SurvivalPayloads.TEMPERATURE_ON : 0)
                | (cfg.restOn() ? SurvivalPayloads.REST_ON : 0)
                | (cfg.foodVarietyOn() ? SurvivalPayloads.VARIETY_ON : 0)
                | (s.sprintBlocked ? SurvivalPayloads.NO_SPRINT : 0)
                | (s.wellFed ? SurvivalPayloads.WELL_FED : 0)
                | (cfg.varietyFloorPercent() & 0xFF) << 8 | (cfg.varietyStepPercent() & 0xFF) << 16;
        int thirst = (int) Math.ceil(s.thirst);
        int body = Math.round(s.body * 10f);
        int tired = Math.round(s.tiredness);
        List<String> meals = new ArrayList<>();
        for (MealMemory.Meal m : s.meals.meals()) {
            meals.add(m.id());
        }
        int signature = ((flags * 31 + thirst) * 31 + Math.round(s.body * 2f)) * 31 + s.zone.level;
        signature = (signature * 31 + tired) * 31 + meals.hashCode();
        if (!force && signature == s.lastSyncSignature) {
            return;
        }
        s.lastSyncSignature = signature;
        ServerPlayNetworking.send(p, new SurvivalPayloads.State(flags, thirst, body, s.zone.level, tired, meals));
    }

    /** Respawn: death resets per {@link PlayerSurvival#resetOnDeath()}; the End exit keeps everything. */
    public static void afterRespawn(ServerPlayer oldPlayer, ServerPlayer newPlayer, boolean alive) {
        PlayerSurvival s = SurvivalData.of(newPlayer);
        if (!alive) {
            s.resetOnDeath();
        }
        s.lastSyncSignature = Integer.MIN_VALUE;
        applyModifiers(newPlayer, s);
        sync(newPlayer, s, true);
    }
}
