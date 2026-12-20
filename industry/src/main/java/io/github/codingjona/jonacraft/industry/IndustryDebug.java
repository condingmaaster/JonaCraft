package io.github.codingjona.jonacraft.industry;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.codingjona.jonacraft.industry.logic.BeltShape;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;

/**
 * Operator-only helpers for headless server checks (permission level 2); nothing here is used in play.
 *
 * <ul>
 *   <li>{@code /jonacraft_industry place_belt <pos> <facing>}: places a belt the way a player does (the state
 *       {@link BeltBlock#getStateForPlacement} gives, then {@link BeltBlock#setPlacedBy}), which {@code setblock}
 *       skips; breaking goes through {@code setblock ... destroy} as usual.</li>
 *   <li>{@code /jonacraft_industry turntable_syncs <pos>}: how many turntable block updates the mill there sent.</li>
 *   <li>{@code /jonacraft_industry motor_send <pos>}: the creative motor there sends its setting to the line now
 *       (a {@code setblock} that changes the setting is otherwise picked up at its next once-a-second renewal).</li>
 *   <li>{@code /jonacraft_industry feed <pos> <item>}: whether the machine there takes the item (with components)
 *       by hand, chute/belt or hopper; a hopper insert really happens when it is accepted.</li>
 *   <li>{@code /jonacraft_industry isfood <animals> <item>}: whether each animal takes the item as food.</li>
 * </ul>
 */
final class IndustryDebug {
    private IndustryDebug() {}

    static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("jonacraft_industry").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("place_belt")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("facing", StringArgumentType.word())
                                                .executes(IndustryDebug::placeBelt))))
                        .then(Commands.literal("turntable_syncs")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(IndustryDebug::turntableSyncs)))
                        .then(Commands.literal("motor_send")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(IndustryDebug::motorSend)))
                        .then(Commands.literal("feed")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("item", ItemArgument.item(registryAccess))
                                                .executes(IndustryDebug::feed))))
                        .then(Commands.literal("isfood")
                                .then(Commands.argument("animals", EntityArgument.entities())
                                        .then(Commands.argument("item", ResourceLocationArgument.id())
                                                .executes(IndustryDebug::isFood))))));
    }

    private static int placeBelt(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerLevel level = context.getSource().getLevel();
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        Direction facing = Direction.byName(StringArgumentType.getString(context, "facing").toLowerCase(Locale.ROOT));
        if (facing == null || facing.getAxis().isVertical()) {
            context.getSource().sendFailure(Component.literal("facing must be north, east, south or west"));
            return 0;
        }
        BeltShape.Shape shape = BeltShape.placed(BeltBlock.grid(level), pos.getX(), pos.getY(), pos.getZ(),
                facing.getStepX(), facing.getStepZ());
        BlockState state = JonaCraftIndustry.BELT.defaultBlockState().setValue(BeltBlock.FACING, facing)
                .setValue(BeltBlock.SLOPE, BeltBlock.slopeOf(shape));
        level.setBlock(pos, state, Block.UPDATE_ALL);
        JonaCraftIndustry.BELT.setPlacedBy(level, pos, state, null, ItemStack.EMPTY);
        context.getSource().sendSuccess(() -> Component.literal("belt " + facing.getName() + " " + level.getBlockState(pos)
                .getValue(BeltBlock.SLOPE).getSerializedName()), false);
        return 1;
    }

    private static int turntableSyncs(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        if (!(context.getSource().getLevel().getBlockEntity(pos) instanceof ProcessingBlockEntity mill)) {
            context.getSource().sendFailure(Component.literal("no mill there"));
            return 0;
        }
        int syncs = mill.turntableSyncs();
        context.getSource().sendSuccess(() -> Component.literal("turntable syncs " + syncs), false);
        return syncs;
    }

    private static int motorSend(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerLevel level = context.getSource().getLevel();
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        if (!(level.getBlockEntity(pos) instanceof CreativeMotorBlockEntity motor)) {
            context.getSource().sendFailure(Component.literal("no creative motor there"));
            return 0;
        }
        motor.send(level, pos, level.getBlockState(pos));
        return 1;
    }

    private static int feed(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerLevel level = context.getSource().getLevel();
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        if (!(level.getBlockEntity(pos) instanceof ProcessingBlockEntity mill)) {
            context.getSource().sendFailure(Component.literal("no machine there"));
            return 0;
        }
        ItemStack stack = ItemArgument.getItem(context, "item").createItemStack(1, false);
        boolean hand = mill.machine().accepts(level, stack) || mill.machine().acceptsVessel(level, stack);
        boolean chute = mill.receive(stack, Direction.UP, true);
        boolean hopperRule = mill.canPlaceItemThroughFace(0, stack, Direction.UP)
                || mill.canPlaceItemThroughFace(3, stack, Direction.UP);
        ItemStack hopperStack = stack.copy();
        ItemStack left = net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(null, mill, hopperStack, Direction.UP);
        String line = "feed " + BuiltInRegistries.ITEM.getKey(stack.getItem()) + " patch=" + !stack.getComponentsPatch().isEmpty()
                + " hand=" + hand + " chuteBelt=" + chute + " hopperRule=" + hopperRule
                + " hopperTookIt=" + (left.getCount() < 1);
        context.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int isFood(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocationArgument.getId(context, "item"));
        ItemStack stack = new ItemStack(item);
        int yes = 0;
        for (Entity entity : EntityArgument.getEntities(context, "animals")) {
            if (!(entity instanceof Animal animal)) continue;
            boolean food = animal.isFood(stack);
            if (food) yes++;
            String line = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()) + " isFood(" + BuiltInRegistries.ITEM.getKey(item) + ") = " + food;
            context.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        return yes;
    }
}
