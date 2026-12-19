package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import io.github.codingjona.jonacraft.industry.logic.TransportRules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Shaft-driven conveyor belt, 6 pixels high. Items ride towards {@link #FACING} and are handed to the
 * block in front: another belt (straight on, or from the side for a corner), a chute, a machine or any
 * container. A full or missing target stops the belt's front item; nothing is ever spilled. To the rotation
 * network a belt is a small consumer that also passes rotation on along both horizontal axes, so one shaft
 * at any belt drives the whole connected line. No redstone of any kind.
 *
 * <p>Slopes ({@link #SLOPE}): a belt climbs or descends one block over its one block of length. They shape
 * themselves when placed, like rails: a belt placed below and behind another belt of the same direction
 * climbs to it, one placed below and in front of it descends from it, and an existing flat belt of the same
 * direction turns into the matching slope when the belt it would reach is placed. Sneaking places a flat
 * belt and changes nothing around it. A climbing belt hands its items to the block one up in front; a belt
 * whose front block takes nothing hands them to a descending belt of the same direction just below it.
 */
public final class BeltBlock extends Block implements EntityBlock, RotationPart {
    public static final MapCodec<BeltBlock> CODEC = simpleCodec(BeltBlock::new);
    /** Direction the items travel. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** Flat, climbing towards the front, or descending towards the front. */
    public static final EnumProperty<BeltSlope> SLOPE = EnumProperty.create("slope", BeltSlope.class);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);
    /** Shapes of sloped belts, by the direction the surface climbs towards: a low step and a high step. */
    private static final VoxelShape RISE_NORTH = Shapes.or(Block.box(0, 0, 0, 16, 8, 16), Block.box(0, 8, 0, 16, 16, 8));
    private static final VoxelShape RISE_SOUTH = Shapes.or(Block.box(0, 0, 0, 16, 8, 16), Block.box(0, 8, 8, 16, 16, 16));
    private static final VoxelShape RISE_WEST = Shapes.or(Block.box(0, 0, 0, 16, 8, 16), Block.box(0, 8, 0, 8, 16, 16));
    private static final VoxelShape RISE_EAST = Shapes.or(Block.box(0, 0, 0, 16, 8, 16), Block.box(8, 8, 0, 16, 16, 16));

    public BeltBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SLOPE, BeltSlope.FLAT));
    }

    @Override protected MapCodec<BeltBlock> codec() { return CODEC; }

    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        if (!IndustryConfig.features().enabled(IndustryIds.FEATURE_BELT)) return RotationNetwork.Part.NONE;
        Direction rise = riseDirection(state);
        return rise == null ? RotationNetwork.Part.BELT : RotationNetwork.Part.slope(rise.getStepX(), rise.getStepZ());
    }

    /** The direction the surface climbs towards, or null for a flat belt. */
    public static Direction riseDirection(BlockState state) {
        Direction facing = state.getValue(FACING);
        return switch (state.getValue(SLOPE)) {
            case UP -> facing;
            case DOWN -> facing.getOpposite();
            case FLAT -> null;
        };
    }

    /**
     * Where this belt hands its front item: the block in front (one up for a climbing belt); when that
     * block takes nothing and just below it lies a descending belt of the same direction, that belt.
     */
    public static BlockPos frontTarget(Level level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        BlockPos front = pos.relative(facing);
        if (state.getValue(SLOPE) == BeltSlope.UP) front = front.above();
        if (!level.isLoaded(front)) return front;
        if (level.getBlockEntity(front) instanceof ItemTransfer.Receiver || ItemTransfer.containerAt(level, front) != null) {
            return front;
        }
        BlockPos below = front.below();
        if (level.isLoaded(below)) {
            BlockState under = level.getBlockState(below);
            if (under.getBlock() instanceof BeltBlock && under.getValue(FACING) == facing
                    && under.getValue(SLOPE) == BeltSlope.DOWN) {
                return below;
            }
        }
        return front;
    }

    /**
     * A running belt carries mobs and players standing on it along its direction at the items' speed: a small
     * push each tick (both sides, so the local player moves smoothly), far weaker than walking. Item entities
     * are never touched (the belt does not pick anything up), nor anyone sneaking, flying or riding.
     */
    @Override public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        super.stepOn(level, pos, state, entity);
        if (!(entity instanceof LivingEntity) || entity.isSteppingCarefully() || entity.isPassenger()
                || !entity.onGround() || (entity instanceof Player player && player.getAbilities().flying)) return;
        if (!IndustryConfig.features().beltCarry() || !IndustryConfig.features().enabled(IndustryIds.FEATURE_BELT)) return;
        if (!(level.getBlockEntity(pos) instanceof BeltBlockEntity belt) || belt.speed() <= 0) return;
        Direction facing = state.getValue(FACING);
        double target = TransportRules.carrySpeed(belt.speed());
        net.minecraft.world.phys.Vec3 motion = entity.getDeltaMovement();
        double along = motion.x * facing.getStepX() + motion.z * facing.getStepZ();
        // The ground slows the entity after this push: never push past what settles at the carrying speed, so
        // someone walking along the belt gets no boost.
        double room = target / TransportRules.GROUND_KEEP - along;
        if (room <= 0) return;
        double push = Math.min(TransportRules.carryPush(belt.speed()), room);
        entity.setDeltaMovement(motion.add(facing.getStepX() * push, 0, facing.getStepZ() * push));
    }

    private static boolean sameBelt(Level level, BlockPos pos, Direction facing) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof BeltBlock && state.getValue(FACING) == facing;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SLOPE);
    }

    /** Items run away from the player who places it; the slope follows the belts around (see the class). */
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection();
        BlockState state = defaultBlockState().setValue(FACING, facing);
        if (context.isSecondaryUseActive()) return state;
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (sameBelt(level, pos.relative(facing).above(), facing)) return state.setValue(SLOPE, BeltSlope.UP);
        if (sameBelt(level, pos.relative(facing.getOpposite()).above(), facing)) return state.setValue(SLOPE, BeltSlope.DOWN);
        return state;
    }

    /**
     * A placed belt (not sneaking) turns the flat belt of the same direction that would now reach it from
     * below and behind into a climbing one, and the flat one just below and in front, which it now feeds
     * from above, into a descending one. Only the block state changes; the items on them stay.
     */
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer,
                                      ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide || (placer != null && placer.isShiftKeyDown())) return;
        Direction facing = state.getValue(FACING);
        reshape(level, pos.relative(facing.getOpposite()).below(), facing, BeltSlope.UP);
        reshape(level, pos.relative(facing).below(), facing, BeltSlope.DOWN);
    }

    private static void reshape(Level level, BlockPos at, Direction facing, BeltSlope slope) {
        BlockState other = level.getBlockState(at);
        if (other.getBlock() instanceof BeltBlock && other.getValue(FACING) == facing && other.getValue(SLOPE) == BeltSlope.FLAT) {
            level.setBlock(at, other.setValue(SLOPE, slope), Block.UPDATE_ALL);
        }
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction rise = riseDirection(state);
        if (rise == null) return SHAPE;
        return switch (rise) {
            case SOUTH -> RISE_SOUTH;
            case WEST -> RISE_WEST;
            case EAST -> RISE_EAST;
            default -> RISE_NORTH;
        };
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BeltBlockEntity(pos, state); }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != JonaCraftIndustry.BELT_ENTITY) return null;
        return level.isClientSide
                ? (BlockEntityTicker<T>) (BlockEntityTicker<BeltBlockEntity>) BeltBlockEntity::clientTick
                : (BlockEntityTicker<T>) (BlockEntityTicker<BeltBlockEntity>) BeltBlockEntity::serverTick;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from,
                                             boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BeltBlockEntity belt) belt.wake();
    }

    /** Breaking a belt drops every item on it; nothing is lost. */
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof BeltBlockEntity belt) {
            belt.dropAll();
        }
        super.onRemove(state, level, pos, newState, moving);
    }

    /** Empty hand: what the belt carries and why it does or does not run, in the action bar. */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BeltBlockEntity belt) {
            player.displayClientMessage(belt.statusText(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.belt").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.belt.power").withStyle(ChatFormatting.GRAY));
    }
}
