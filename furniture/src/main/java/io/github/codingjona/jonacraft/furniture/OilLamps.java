package io.github.codingjona.jonacraft.furniture;

import io.github.codingjona.jonacraft.furniture.logic.LampFuel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * Behaviour shared by the standing and the wall oil lamp. Rules (like vanilla candles): a bottle from the item tag
 * {@code jonacraft_furniture:lamp_oil} fills one bottle's worth if it all fits and gives the bottle back; flint and
 * steel or a fire charge lights a lamp that has oil and is not under water; an empty hand puts it out. A lit lamp is
 * checked by a scheduled block tick (see {@link LampFuel}) and goes out when the oil is gone, when water floods it or
 * when the lamp is switched off in the config.
 */
final class OilLamps {
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    static final IntegerProperty OIL = IntegerProperty.create("oil", 0, LampFuel.LEVELS);
    /** Light of a lit lamp; 0 when out. */
    static final int LIGHT = 14;

    private OilLamps() {
    }

    static int light(BlockState state) {
        return state.getValue(LIT) ? LIGHT : 0;
    }

    static ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand) {
        boolean oil = stack.is(JonaCraftFurniture.LAMP_OIL);
        boolean fire = stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE);
        if (!oil && !fire) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (fire && state.getValue(LIT)) {
            // Already burning: swallow the click so flint and steel does not set fire next to the lamp.
            return ItemInteractionResult.CONSUME;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!JonaCraftFurniture.config().oilLamp()) {
            return refuse(player, "disabled");
        }
        if (!(level.getBlockEntity(pos) instanceof OilLampBlockEntity lamp)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (oil) {
            if (!lamp.fill()) {
                return refuse(player, "full");
            }
            Item remainder = stack.getItem().getCraftingRemainingItem();
            if (player.hasInfiniteMaterials()) {
                // Creative: the oil is not used up and no bottle is handed out (as with the lamp in the hand).
            } else if (remainder != null) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(remainder)));
            } else {
                stack.consume(1, player);
            }
            syncLevel(state, level, pos, lamp);
            level.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1.0f, 1.0f);
            level.gameEvent(player, GameEvent.FLUID_PLACE, pos);
            return ItemInteractionResult.SUCCESS;
        }
        if (state.getValue(WATERLOGGED)) {
            return refuse(player, "wet");
        }
        if (lamp.fuel() <= 0) {
            return refuse(player, "empty");
        }
        if (stack.is(Items.FLINT_AND_STEEL)) {
            level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0f,
                    level.getRandom().nextFloat() * 0.4f + 0.8f);
            stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
        } else {
            level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0f,
                    level.getRandom().nextFloat() * 0.4f + 0.8f);
            stack.consume(1, player);
        }
        level.setBlock(pos, state.setValue(LIT, true).setValue(OIL, LampFuel.level(lamp.fuel())), Block.UPDATE_ALL);
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        return ItemInteractionResult.SUCCESS;
    }

    /**
     * Empty main hand: puts a lit lamp out. On an unlit lamp it passes, so the off hand can still fill or light it (as
     * with vanilla candles); only with both hands empty it says how to light the lamp.
     */
    static InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!state.getValue(LIT)) {
            if (!player.getOffhandItem().isEmpty()) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.jonacraft_furniture.oil_lamp.how_to_light"),
                        true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(LIT, false), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 1.0f, 1.0f);
            level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * Every state change on the server passes here: lighting starts the burn accounting and schedules the first check;
     * going out (by hand, water, empty tank, config, command) charges the last partial interval.
     */
    static void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState) {
        if (level.isClientSide) {
            return;
        }
        boolean lit = state.getValue(LIT);
        boolean wasLit = oldState.is(state.getBlock()) && oldState.getValue(LIT);
        if (lit == wasLit) {
            return;
        }
        // A newly placed block gets its block entity only after this call; the first check then starts the accounting.
        if (level.getBlockEntity(pos) instanceof OilLampBlockEntity lamp) {
            if (lit) {
                lamp.startBurning(level.getGameTime());
            } else {
                lamp.stopBurning(level.getGameTime());
            }
        }
        if (lit) {
            checkNextTick(level, pos, state.getBlock());
        }
    }

    /**
     * Brings the check forward to the next tick. A check still pending from an earlier burn (up to one interval away)
     * would make the game drop the new one, since it keeps only one scheduled tick per position and block; a relit or
     * refilled lamp with little oil would then burn on past its fuel until that old check. So the old one is removed
     * first. This runs only on lighting and on a data command, never per check.
     */
    static void checkNextTick(Level level, BlockPos pos, Block block) {
        if (level instanceof ServerLevel server) {
            LevelTicks<Block> ticks = server.getBlockTicks();
            if (ticks.hasScheduledTick(pos, block)) {
                ticks.clearArea(new BoundingBox(pos));
            }
            server.scheduleTick(pos, block, 1);
        }
    }

    /** The scheduled check: charges the oil, updates level and flame, and schedules the next check while lit. */
    static void tick(BlockState state, ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof OilLampBlockEntity lamp)) {
            return;
        }
        boolean lit = state.getValue(LIT);
        if (lit) {
            lamp.burnTo(level.getGameTime());
        }
        boolean keep = lit && LampFuel.canBurn(lamp.fuel(), state.getValue(WATERLOGGED))
                && JonaCraftFurniture.config().oilLamp();
        BlockState next = state.setValue(LIT, keep).setValue(OIL, LampFuel.level(lamp.fuel()));
        if (next != state) {
            // Only going out changes the light; a level change only redraws the model.
            level.setBlock(pos, next, keep == lit ? Block.UPDATE_CLIENTS : Block.UPDATE_ALL);
        }
        if (keep) {
            level.scheduleTick(pos, state.getBlock(), LampFuel.nextCheck(lamp.fuel()));
        }
    }

    /** Water flowing in (or a bucket) puts the flame out; the oil stays. */
    static boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        if (state.getValue(WATERLOGGED) || fluid.getType() != Fluids.WATER) {
            return false;
        }
        if (!level.isClientSide()) {
            if (state.getValue(LIT)) {
                level.playSound(null, pos, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 1.0f, 1.0f);
            }
            level.setBlock(pos, state.setValue(WATERLOGGED, true).setValue(LIT, false), Block.UPDATE_ALL);
            level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        }
        return true;
    }

    private static void syncLevel(BlockState state, Level level, BlockPos pos, OilLampBlockEntity lamp) {
        BlockState next = state.setValue(OIL, LampFuel.level(lamp.fuel()));
        if (next != state) {
            level.setBlock(pos, next, Block.UPDATE_CLIENTS);
        }
    }

    private static ItemInteractionResult refuse(Player player, String reason) {
        player.displayClientMessage(Component.translatable("message.jonacraft_furniture.oil_lamp." + reason), true);
        return ItemInteractionResult.CONSUME;
    }
}
