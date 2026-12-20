package io.github.codingjona.jonacraft.survival.rules;

import io.github.codingjona.jonacraft.survival.logic.Hint;
import io.github.codingjona.jonacraft.survival.logic.HookStatus;
import io.github.codingjona.jonacraft.survival.logic.HookTable.Mechanic;
import io.github.codingjona.jonacraft.survival.logic.PlayerSurvival;
import io.github.codingjona.jonacraft.survival.logic.SurvivalConfig;
import io.github.codingjona.jonacraft.survival.logic.ThirstRules;
import io.github.codingjona.jonacraft.survival.logic.WaterQuality;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Every way to drink. Rule for drinking by hand: <b>sneak</b> and use with an <b>empty main hand</b> while looking at
 * water (source or flowing) within reach. Without sneaking, or with anything in the main hand, vanilla behaves exactly
 * as before (buckets and bottles fill, boats are entered: entity hits are never intercepted).
 */
public final class Drinking {
    private Drinking() {}

    /** Key in the vanilla {@code minecraft:custom_data} component, so removing the mod never breaks the item. */
    public static final String MARKER = "jonacraft_survival_water";
    public static final int BOIL_TICKS = 60;
    /** A gap longer than this between two use packets restarts boiling (the client repeats every 4 ticks). */
    static final int BOIL_GAP = 10;

    /** Set by the client entrypoint from the state payload; lets the client predict cauldron and boiling uses. */
    public static volatile boolean clientThirstActive;
    /** Client: the last synced thirst is the maximum (a cauldron sip would give nothing). */
    public static volatile boolean clientThirstFull;

    public record Result(WaterQuality quality, int amount, boolean source, float thirstBefore, float thirstAfter) {}

    /** C2S drink request: re-validated completely on the server. */
    public static void onRequest(ServerPlayer p) {
        SurvivalConfig cfg = SurvivalServer.config;
        if (!cfg.thirstOn() || !p.isAlive() || SurvivalServer.exempt(p) || !p.getMainHandItem().isEmpty()
                || !p.isShiftKeyDown()) {
            return;
        }
        PlayerSurvival s = SurvivalData.of(p);
        if (p.level().getGameTime() - s.lastDrinkTick < ThirstRules.DRINK_COOLDOWN) {
            return;
        }
        BlockHitResult hit = look(p, ClipContext.Fluid.ANY);
        if (hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        drinkFromWater(p, p.serverLevel(), hit.getBlockPos());
    }

    static BlockHitResult look(Player p, ClipContext.Fluid fluid) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getViewVector(1f).scale(p.blockInteractionRange()));
        return p.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, fluid, p));
    }

    public static WaterQuality qualityAt(Level level, BlockPos pos) {
        if (!HookStatus.on(Mechanic.WATER_QUALITY)) {
            return WaterQuality.FRESH; // the bottle hook is missing: nothing could be marked or boiled
        }
        var biome = level.getBiome(pos);
        return WaterQuality.classify(biome.is(SurvivalTags.SALTY_WATER), biome.is(SurvivalTags.MURKY_WATER));
    }

    /** Drinks from the water at {@code pos} (shared by the request handler and the debug command). */
    public static Result drinkFromWater(ServerPlayer p, ServerLevel level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        if (!fluid.is(FluidTags.WATER)) {
            return null;
        }
        boolean source = fluid.isSource();
        WaterQuality q = qualityAt(level, pos);
        return apply(p, SurvivalData.of(p), q, source ? ThirstRules.SOURCE_WATER : ThirstRules.FLOWING_WATER, source);
    }

    static Result apply(ServerPlayer p, PlayerSurvival s, WaterQuality q, int base, boolean source) {
        float before = s.thirst;
        s.lastDrinkTick = p.level().getGameTime();
        int amount = ThirstRules.drinkAmount(q, base);
        if (q == WaterQuality.SALTY) {
            SurvivalServer.hintOnce(p, s, Hint.SALTY);
            p.displayClientMessage(Component.translatableWithFallback("message.jonacraft_survival.salty",
                    "Salt water - boil it first"), true);
            return new Result(q, 0, source, before, before);
        }
        s.thirst = ThirstRules.clamp(s.thirst + amount);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.5f,
                p.level().random.nextFloat() * 0.1f + 0.9f);
        if (q == WaterQuality.MURKY) {
            int ticks = SurvivalServer.config.murkyHungerTicks();
            if (ticks > 0) {
                p.addEffect(new MobEffectInstance(MobEffects.HUNGER, ticks, 0));
            }
            SurvivalServer.hintOnce(p, s, Hint.MURKY);
        }
        SurvivalServer.sync(p, s, false);
        return new Result(q, amount, source, before, s.thirst);
    }

    public static boolean isWaterBottle(ItemStack stack) {
        return stack.is(Items.POTION)
                && stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.WATER);
    }

    /** Quality of a water bottle: unmarked (old worlds, other mods, cauldrons) is fresh. */
    public static WaterQuality bottleQuality(ItemStack stack) {
        if (!HookStatus.on(Mechanic.WATER_QUALITY)) {
            return WaterQuality.FRESH;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(MARKER)) {
            return WaterQuality.FRESH;
        }
        WaterQuality q = WaterQuality.byId(data.copyTag().getString(MARKER));
        return q == null ? WaterQuality.FRESH : q;
    }

    public static void setBottleQuality(ItemStack stack, WaterQuality q) {
        if (q == WaterQuality.FRESH) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(MARKER));
        } else {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(MARKER, q.id()));
        }
    }

    /** Called when a glass bottle is filled: marks it with the quality of the water source the player looks at. */
    public static ItemStack markFilledBottle(Player p, ItemStack filled) {
        if (p.level().isClientSide() || !SurvivalServer.config.thirstOn() || !isWaterBottle(filled)
                || !HookStatus.on(Mechanic.WATER_QUALITY)) {
            return filled;
        }
        BlockHitResult hit = look(p, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() == HitResult.Type.BLOCK) {
            WaterQuality q = qualityAt(p.level(), hit.getBlockPos());
            if (q != WaterQuality.FRESH) {
                setBottleQuality(filled, q);
            }
        }
        return filled;
    }

    /** Called just before an item finishes being used (drunk or eaten). */
    public static void onFinishUsing(ServerPlayer p, ItemStack stack) {
        SurvivalConfig cfg = SurvivalServer.config;
        if (!cfg.thirstOn() || SurvivalServer.exempt(p)) {
            return;
        }
        PlayerSurvival s = SurvivalData.of(p);
        if (isWaterBottle(stack)) {
            apply(p, s, bottleQuality(stack), ThirstRules.WATER_BOTTLE, false);
            return;
        }
        DrinkMap.Drink d = DrinkMap.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        if (d != null && d.thirst() > 0 && !(d.harmlessOnly() && hasHarmfulEffect(stack))) {
            apply(p, s, d.quality(), d.thirst(), false);
        }
    }

    /**
     * True if the item carries an effect of the harmful category: a potion's effects, a suspicious stew's effects or
     * the effects a food applies (poison, instant damage, weakness, slowness, wither, hunger, blindness...).
     */
    public static boolean hasHarmfulEffect(ItemStack stack) {
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null) {
            for (MobEffectInstance e : potion.getAllEffects()) {
                if (e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                    return true;
                }
            }
        }
        SuspiciousStewEffects stew = stack.get(DataComponents.SUSPICIOUS_STEW_EFFECTS);
        if (stew != null) {
            for (SuspiciousStewEffects.Entry e : stew.effects()) {
                if (e.effect().value().getCategory() == MobEffectCategory.HARMFUL) {
                    return true;
                }
            }
        }
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food != null) {
            for (FoodProperties.PossibleEffect e : food.effects()) {
                if (e.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * A salt-water bottle is refused instead of being drunk for nothing, so it can still be boiled. Runs on both
     * sides (the quality marker is synced item data); the client shows the reason and sends nothing.
     */
    public static net.minecraft.world.InteractionResultHolder<ItemStack> onUseItem(Player player, Level level,
            InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSpectator() || player.isCreative() || !isWaterBottle(stack)
                || bottleQuality(stack) != WaterQuality.SALTY) {
            return net.minecraft.world.InteractionResultHolder.pass(stack);
        }
        if (level.isClientSide()) {
            if (!clientThirstActive) {
                return net.minecraft.world.InteractionResultHolder.pass(stack);
            }
        } else if (!SurvivalServer.config.thirstOn()) {
            return net.minecraft.world.InteractionResultHolder.pass(stack);
        }
        player.displayClientMessage(Component.translatableWithFallback("message.jonacraft_survival.salty",
                "Salt water - boil it first"), true);
        return net.minecraft.world.InteractionResultHolder.fail(stack);
    }

    /** Sneak + empty main hand on a water cauldron (fresh, collected rain), and boiling a marked bottle on a campfire. */
    public static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) {
            return InteractionResult.PASS;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        ItemStack held = player.getMainHandItem();
        boolean cauldron = held.isEmpty() && player.isShiftKeyDown() && state.is(Blocks.WATER_CAULDRON);
        boolean boil = isWaterBottle(held) && bottleQuality(held) != WaterQuality.FRESH
                && CampfireBlock.isLitCampfire(state);
        if (!cauldron && !boil) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            if (!clientThirstActive || player.isCreative()) {
                return InteractionResult.PASS;
            }
            // Prediction only (the server decides): a cauldron sip at full thirst gives nothing.
            return cauldron && clientThirstFull ? InteractionResult.PASS : InteractionResult.SUCCESS;
        }
        ServerPlayer p = (ServerPlayer) player;
        if (!SurvivalServer.config.thirstOn() || SurvivalServer.exempt(p)) {
            return InteractionResult.PASS;
        }
        PlayerSurvival s = SurvivalData.of(p);
        if (cauldron) {
            // A level is taken only for a drink that gains thirst: not at full thirst, not within the cooldown.
            // A gain that is clamped at 20 (thirst 19 + 2) still takes the level. Nothing to drink: vanilla decides.
            if (!ThirstRules.cauldronGivesThirst(s.thirst, level.getGameTime(), s.lastDrinkTick)) {
                return InteractionResult.PASS;
            }
            apply(p, s, WaterQuality.FRESH, ThirstRules.CAULDRON, false);
            LayeredCauldronBlock.lowerFillLevel(state, level, pos);
            return InteractionResult.SUCCESS;
        }
        long now = level.getGameTime();
        long packed = pos.asLong();
        if (s.boilPos != packed || now - s.boilLast > BOIL_GAP) {
            s.boilPos = packed;
            s.boilStart = now;
        }
        s.boilLast = now;
        long progress = now - s.boilStart;
        if (progress >= BOIL_TICKS) {
            setBottleQuality(held, WaterQuality.FRESH);
            s.boilStart = now;
            level.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.6f, 1.2f);
            p.displayClientMessage(Component.translatableWithFallback("message.jonacraft_survival.boiled",
                    "The water is boiled and clean"), true);
        } else {
            int percent = (int) (progress * 100 / BOIL_TICKS);
            p.displayClientMessage(Component.translatableWithFallback("message.jonacraft_survival.boiling",
                    "Boiling... %s%%", percent), true);
        }
        return InteractionResult.SUCCESS;
    }
}
