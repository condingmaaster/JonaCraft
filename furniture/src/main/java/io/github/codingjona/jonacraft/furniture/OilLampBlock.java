package io.github.codingjona.jonacraft.furniture;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.furniture.logic.Boxes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Standing oil lamp. It is a {@link LanternBlock} so that it needs and keeps exactly a lantern's support: vanilla's
 * centre support check, and where JonaCraft Building is installed (the lamp is an optional entry of its
 * {@code low_support_objects} tag) also slabs, carpets, closed trapdoors and side tables, seated on the real surface.
 * The inherited {@code hanging} property is never set by placement; a hanging state from a command still draws the
 * standing model.
 */
public class OilLampBlock extends LanternBlock implements EntityBlock {
    private static final VoxelShape SHAPE = FurnitureBlock.shapeOf(Boxes.OIL_LAMP);
    private static final MapCodec<OilLampBlock> CODEC = simpleCodec(OilLampBlock::new);

    public OilLampBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OilLamps.LIT, false).setValue(OilLamps.OIL, 0));
    }

    @Override
    @SuppressWarnings("unchecked")
    public MapCodec<LanternBlock> codec() {
        // LanternBlock fixes the codec's type argument; the codec still builds this class.
        return (MapCodec<LanternBlock>) (MapCodec<?>) CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(OilLamps.LIT, OilLamps.OIL);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
        return defaultBlockState().setValue(WATERLOGGED, fluid.getType() == Fluids.WATER);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new OilLampBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        return OilLamps.useItemOn(stack, state, level, pos, player, hand);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        return OilLamps.useWithoutItem(state, level, pos, player);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
        super.onPlace(state, level, pos, oldState, moved);
        OilLamps.onPlace(state, level, pos, oldState);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        OilLamps.tick(state, level, pos);
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        return OilLamps.placeLiquid(level, pos, state, fluid);
    }
}
