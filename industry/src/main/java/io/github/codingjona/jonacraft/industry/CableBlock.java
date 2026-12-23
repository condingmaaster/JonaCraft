package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Copper cable: a thin post that grows an arm towards every neighbouring electric part. No block entity. */
public final class CableBlock extends Block implements ElectricPart {
    public static final MapCodec<CableBlock> CODEC = simpleCodec(CableBlock::new);
    private static final Map<Direction, BooleanProperty> ARMS = new EnumMap<>(Direction.class);
    static {
        for (Direction direction : Direction.values()) ARMS.put(direction, BooleanProperty.create(direction.getName()));
    }
    private static final VoxelShape CORE = Block.box(6, 6, 6, 10, 10, 10);
    private static final Map<Direction, VoxelShape> ARM_SHAPES = new EnumMap<>(Direction.class);
    static {
        ARM_SHAPES.put(Direction.DOWN, Block.box(6, 0, 6, 10, 6, 10));
        ARM_SHAPES.put(Direction.UP, Block.box(6, 10, 6, 10, 16, 10));
        ARM_SHAPES.put(Direction.NORTH, Block.box(6, 6, 0, 10, 10, 6));
        ARM_SHAPES.put(Direction.SOUTH, Block.box(6, 6, 10, 10, 10, 16));
        ARM_SHAPES.put(Direction.WEST, Block.box(0, 6, 6, 6, 10, 10));
        ARM_SHAPES.put(Direction.EAST, Block.box(10, 6, 6, 16, 10, 10));
    }

    public CableBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any();
        for (BooleanProperty arm : ARMS.values()) state = state.setValue(arm, false);
        registerDefaultState(state);
    }

    public static BooleanProperty arm(Direction direction) { return ARMS.get(direction); }

    @Override protected MapCodec<CableBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        for (BooleanProperty arm : ARMS.values()) builder.add(arm);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connections(context.getLevel(), context.getClickedPos());
    }

    private BlockState connections(BlockGetter level, BlockPos pos) {
        BlockState state = defaultBlockState();
        for (Direction direction : Direction.values()) {
            state = state.setValue(ARMS.get(direction), level.getBlockState(pos.relative(direction)).getBlock() instanceof ElectricPart);
        }
        return state;
    }

    @Override protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour,
                                               LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        return state.setValue(ARMS.get(direction), neighbour.getBlock() instanceof ElectricPart);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = CORE;
        for (Direction direction : Direction.values()) {
            if (state.getValue(ARMS.get(direction))) shape = Shapes.or(shape, ARM_SHAPES.get(direction));
        }
        return shape;
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.copper_cable").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.copper_cable.2").withStyle(ChatFormatting.GRAY));
    }
}
