package io.github.codingjona.jonacraft.furniture;

import io.github.codingjona.jonacraft.furniture.logic.HeldLamp;
import io.github.codingjona.jonacraft.furniture.logic.LampCharge;
import io.github.codingjona.jonacraft.furniture.logic.LampFuel;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;

/**
 * The oil lamp item. Right-click on a block places it (standing or on a wall, as before). Right-click into the air
 * uses it as a lamp in the hand, see {@link HeldLamp} for the rules; its oil and flame live in the
 * {@code lamp_charge} component. A lit lamp burns from the item's tick, only while it is in the main or off hand of
 * its holder; in any other slot it goes out and keeps its oil. A lamp that leaves the hands is always unlit: when it
 * becomes an item entity (thrown, dropped, death) it is put out at once ({@link #register}); one that sat lit in a
 * container or on the cursor goes out at its next tick without being charged for the time ({@link HeldLamp#stale}).
 * In a frame, on an armour stand or in a container nothing ticks it, so it neither burns nor is lit as a model.
 */
public class OilLampItem extends StandingAndWallBlockItem {
    private static final int BAR_COLOR = 0xE8A21C;

    public OilLampItem(Block standing, Block wall, Properties properties) {
        super(standing, wall, properties, Direction.DOWN);
    }

    /** Item entities: a lamp that enters the world as one (dropped, thrown, death, chunk load) is unlit, oil kept. */
    static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof ItemEntity item && item.getItem().getItem() instanceof OilLampItem
                    && LampComponents.get(item.getItem()).lit()) {
                ItemStack out = item.getItem().copy();
                LampComponents.set(out, LampComponents.get(out).out());
                item.setItem(out);
            }
        });
    }

    static boolean enabled() {
        return JonaCraftFurniture.config().oilLamp() && JonaCraftFurniture.config().handheld();
    }

    // ------------------------------------------------------------------ use in the air
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        InteractionHand otherHand = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack other = player.getItemInHand(otherHand);
        LampCharge charge = LampComponents.get(stack);
        // The hand rules are for the air only: aiming at a block leaves the click to the other hand's own use (a flint
        // and steel lights the block, not the lamp). The block hit is the same one the game used for the click.
        if (getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE).getType() == HitResult.Type.BLOCK) {
            return InteractionResultHolder.pass(stack);
        }
        HeldLamp.Action action = HeldLamp.decide(otherKind(other), charge.fuel(), charge.lit(),
                player.isEyeInFluid(FluidTags.WATER), enabled());
        if (level.isClientSide) {
            // The server decides; the arm swings only for what changes something.
            return HeldLamp.acts(action) ? InteractionResultHolder.sidedSuccess(stack, true)
                    : InteractionResultHolder.pass(stack);
        }
        long now = level.getGameTime();
        LampCharge next;
        switch (action) {
            case FILL -> {
                next = HeldLamp.fill(charge);
                Item remainder = other.getItem().getCraftingRemainingItem();
                if (player.hasInfiniteMaterials()) {
                    // Creative: the oil is not used up and no bottle is handed out (as at the placed lamp).
                } else if (remainder != null) {
                    player.setItemInHand(otherHand, ItemUtils.createFilledResult(other, player, new ItemStack(remainder)));
                } else {
                    other.consume(1, player);
                }
                level.playSound(null, player.blockPosition(), SoundEvents.BOTTLE_EMPTY, SoundSource.PLAYERS, 1.0f, 1.0f);
            }
            case LIGHT -> {
                next = charge.lit(now);
                if (other.is(Items.FLINT_AND_STEEL)) {
                    level.playSound(null, player.blockPosition(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS,
                            1.0f, level.getRandom().nextFloat() * 0.4f + 0.8f);
                    other.hurtAndBreak(1, player, LivingEntity.getSlotForHand(otherHand));
                } else {
                    level.playSound(null, player.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS,
                            1.0f, level.getRandom().nextFloat() * 0.4f + 0.8f);
                    other.consume(1, player);
                }
            }
            case PUT_OUT -> {
                next = HeldLamp.stop(charge, now);
                level.playSound(null, player.blockPosition(), SoundEvents.CANDLE_EXTINGUISH, SoundSource.PLAYERS, 1.0f, 1.0f);
            }
            case ALREADY_LIT -> {
                return InteractionResultHolder.consume(stack);
            }
            default -> {
                String key = switch (action) {
                    case FULL -> "full";
                    case EMPTY -> "empty";
                    case WET -> "wet";
                    case DISABLED -> "disabled";
                    default -> "held_hint";
                };
                player.displayClientMessage(Component.translatable("message.jonacraft_furniture.oil_lamp." + key), true);
                return InteractionResultHolder.consume(stack);
            }
        }
        return InteractionResultHolder.sidedSuccess(write(stack, next, player), false);
    }

    private static HeldLamp.Other otherKind(ItemStack other) {
        if (other.isEmpty()) {
            return HeldLamp.Other.NOTHING;
        }
        if (other.is(JonaCraftFurniture.LAMP_OIL)) {
            return HeldLamp.Other.OIL;
        }
        if (other.is(Items.FLINT_AND_STEEL) || other.is(Items.FIRE_CHARGE)) {
            return HeldLamp.Other.FIRE;
        }
        return HeldLamp.Other.SOMETHING_ELSE;
    }

    /**
     * Writes a changed charge. From a stack of several plain lamps one lamp is split off (a charged lamp does not
     * stack); the original stack is returned and keeps the rest.
     */
    private static ItemStack write(ItemStack stack, LampCharge next, Player player) {
        if (stack.getCount() <= 1) {
            LampComponents.set(stack, next);
            return stack;
        }
        ItemStack single = stack.copyWithCount(1);
        LampComponents.set(single, next);
        stack.shrink(1);
        if (!player.getInventory().add(single)) {
            player.drop(single, false);
        }
        return stack;
    }

    // ------------------------------------------------------------------ burning in the inventory
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, level, entity, slot, selected);
        if (level.isClientSide) {
            return;
        }
        LampCharge charge = stack.get(LampComponents.LAMP_CHARGE);
        if (charge == null || !charge.lit()) {
            return;
        }
        boolean inHand = entity instanceof Player player
                && (player.getMainHandItem() == stack || player.getOffhandItem() == stack);
        LampCharge next = HeldLamp.step(charge, level.getGameTime(), inHand, entity.isEyeInFluid(FluidTags.WATER), enabled());
        if (next != charge) {
            LampComponents.set(stack, next);
            if (!next.lit()) {
                level.playSound(null, entity.blockPosition(), SoundEvents.CANDLE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 1.0f);
            }
        }
    }

    /** Oil level changes must not replay the hand's raise animation. */
    @Override
    public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack oldStack,
            ItemStack newStack) {
        return false;
    }

    // ------------------------------------------------------------------ bar and tooltip
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return LampComponents.get(stack).fuel() > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return HeldLamp.barWidth(LampComponents.get(stack).fuel());
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return BAR_COLOR;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        LampCharge charge = LampComponents.get(stack);
        if (charge.fuel() > 0) {
            tooltip.add(Component.translatable("item.jonacraft_furniture.oil_lamp.oil",
                    HeldLamp.minutesLeft(charge.fuel())).withStyle(ChatFormatting.GOLD));
        } else {
            tooltip.add(Component.translatable("item.jonacraft_furniture.oil_lamp.no_oil").withStyle(ChatFormatting.GRAY));
        }
        if (charge.lit()) {
            tooltip.add(Component.translatable("item.jonacraft_furniture.oil_lamp.lit").withStyle(ChatFormatting.YELLOW));
        }
        tooltip.add(Component.translatable("item.jonacraft_furniture.oil_lamp.hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    // ------------------------------------------------------------------ placing keeps oil and flame
    @Override
    protected BlockState getPlacementState(BlockPlaceContext context) {
        BlockState state = super.getPlacementState(context);
        if (state == null) {
            return null;
        }
        LampCharge charge = LampComponents.get(context.getItemInHand());
        if (charge.fuel() > 0) {
            state = state.setValue(OilLamps.OIL, LampFuel.level(charge.fuel()));
            if (charge.lit() && enabled() && !state.getValue(OilLamps.WATERLOGGED)) {
                state = state.setValue(OilLamps.LIT, true);
            }
        }
        return state;
    }
}
