package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.BeltCurve;
import io.github.codingjona.jonacraft.industry.logic.BeltShape;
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
 * themselves when placed, like rails, but only where a line really ends ({@link BeltShape}): a belt placed
 * below and behind the free back end of a same-direction belt climbs to it, one placed below and in front of
 * its free front end descends from it, a flat belt turns into the matching slope when such a belt is placed,
 * and a slope that lost its reason (its high end removed, or a belt placed where its items would now go on
 * the level) goes back to flat. Lines stacked one block apart never shape each other. Sneaking places a flat
 * belt and changes nothing around it. Items are handed on exactly where rotation joins
 * ({@link BeltShape#frontTarget}).
 *
 * <p>Curves ({@link BeltSlope#CURVE_LEFT}, {@link BeltSlope#CURVE_RIGHT}): a flat belt that exactly one belt
 * feeds from a side, and none from behind, is a quarter-turn curve ({@link BeltShape#curveFor}); it goes
 * straight again when the feeder is removed or a belt is placed behind it. A curve is always flat (a belt
 * that slopes never curves), it joins only its feeder and its front for rotation and item hand-over, and
 * its items ride a quarter arc ({@link BeltCurve}).
 */
public final class BeltBlock extends Block implements EntityBlock, RotationPart {
    public static final MapCodec<BeltBlock> CODEC = simpleCodec(BeltBlock::new);
    /** Direction the items travel. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** Flat, climbing towards the front, or descending towards the front. */
    public static final EnumProperty<BeltSlope> SLOPE = EnumProperty.create("slope", BeltSlope.class);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);
    /** Shapes of sloped belts, by the direction the surface climbs towards: four steps of 4 px, like the ramp. */
    private static final VoxelShape RISE_NORTH = stairs(Direction.NORTH);
    private static final VoxelShape RISE_SOUTH = stairs(Direction.SOUTH);
    private static final VoxelShape RISE_WEST = stairs(Direction.WEST);
    private static final VoxelShape RISE_EAST = stairs(Direction.EAST);

    /** Four steps, 4, 8, 12 and 16 px high, each a quarter block deep, rising towards {@code rise}. */
    private static VoxelShape stairs(Direction rise) {
        VoxelShape shape = Shapes.empty();
        for (int step = 0; step < 4; step++) {
            int near = step * 4, far = near + 4;      // distance from the low edge, in pixels; the step is far high
            VoxelShape box = switch (rise) {
                case NORTH -> Block.box(0, 0, 16 - far, 16, far, 16 - near);
                case SOUTH -> Block.box(0, 0, near, 16, far, far);
                case WEST -> Block.box(16 - far, 0, 0, 16 - near, far, 16);
                default -> Block.box(near, 0, 0, far, far, 16);
            };
            shape = Shapes.or(shape, box);
        }
        return shape.optimize();
    }

    public BeltBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SLOPE, BeltSlope.FLAT));
    }

    @Override protected MapCodec<BeltBlock> codec() { return CODEC; }

    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        if (!IndustryConfig.features().enabled(IndustryIds.FEATURE_BELT)) return RotationNetwork.Part.NONE;
        if (isCurve(state)) {
            Direction facing = state.getValue(FACING);
            return RotationNetwork.Part.curve(facing.getStepX(), facing.getStepZ(), state.getValue(SLOPE) == BeltSlope.CURVE_LEFT);
        }
        Direction rise = riseDirection(state);
        return rise == null ? RotationNetwork.Part.BELT : RotationNetwork.Part.slope(rise.getStepX(), rise.getStepZ());
    }

    /** The direction the surface climbs towards, or null for a flat belt. */
    public static Direction riseDirection(BlockState state) {
        Direction facing = state.getValue(FACING);
        return switch (state.getValue(SLOPE)) {
            case UP -> facing;
            case DOWN -> facing.getOpposite();
            case FLAT, CURVE_LEFT, CURVE_RIGHT -> null;
        };
    }

    /** Whether this belt is a curve. */
    public static boolean isCurve(BlockState state) {
        BeltSlope slope = state.getValue(SLOPE);
        return slope == BeltSlope.CURVE_LEFT || slope == BeltSlope.CURVE_RIGHT;
    }

    /** The side the items of a curve come in from (the face of this block), or null for any other belt. */
    public static Direction feederSide(BlockState state) {
        Direction facing = state.getValue(FACING);
        return switch (state.getValue(SLOPE)) {
            case CURVE_LEFT -> facing.getCounterClockWise();
            case CURVE_RIGHT -> facing.getClockWise();
            default -> null;
        };
    }

    /**
     * Where this belt hands its front item, or null when nothing there may take it: the block in front (one
     * up for a climbing belt), a belt there only when it joins this one as rotation does, else a joining
     * descending belt just below it ({@link BeltShape#frontTarget}).
     */
    public static BlockPos frontTarget(Level level, BlockPos pos, BlockState state) {
        int[] at = BeltShape.frontTarget(grid(level), pos.getX(), pos.getY(), pos.getZ(), belt(state));
        return at == null ? null : new BlockPos(at[0], at[1], at[2]);
    }

    static BeltShape.Shape shapeOf(BeltSlope slope) {
        return switch (slope) {
            case FLAT -> BeltShape.Shape.FLAT;
            case UP -> BeltShape.Shape.UP;
            case DOWN -> BeltShape.Shape.DOWN;
            case CURVE_LEFT -> BeltShape.Shape.CURVE_LEFT;
            case CURVE_RIGHT -> BeltShape.Shape.CURVE_RIGHT;
        };
    }

    static BeltSlope slopeOf(BeltShape.Shape shape) {
        return switch (shape) {
            case FLAT -> BeltSlope.FLAT;
            case UP -> BeltSlope.UP;
            case DOWN -> BeltSlope.DOWN;
            case CURVE_LEFT -> BeltSlope.CURVE_LEFT;
            case CURVE_RIGHT -> BeltSlope.CURVE_RIGHT;
        };
    }

    static BeltShape.Belt belt(BlockState state) {
        Direction facing = state.getValue(FACING);
        return new BeltShape.Belt(facing.getStepX(), facing.getStepZ(), shapeOf(state.getValue(SLOPE)));
    }

    /** The level seen by {@link BeltShape}: belts, other blocks that take items, and reshaping (items stay). */
    static BeltShape.Grid grid(Level level) {
        return new BeltShape.Grid() {
            @Override public BeltShape.Belt belt(int x, int y, int z) {
                BlockPos at = new BlockPos(x, y, z);
                if (!level.isLoaded(at)) return null;
                BlockState state = level.getBlockState(at);
                return state.getBlock() instanceof BeltBlock ? BeltBlock.belt(state) : null;
            }

            @Override public boolean takes(int x, int y, int z) {
                BlockPos at = new BlockPos(x, y, z);
                if (!level.isLoaded(at) || level.getBlockState(at).getBlock() instanceof BeltBlock) return false;
                return level.getBlockEntity(at) instanceof ItemTransfer.Receiver || ItemTransfer.containerAt(level, at) != null;
            }

            @Override public void shape(int x, int y, int z, BeltShape.Shape shape) {
                BlockPos at = new BlockPos(x, y, z);
                BlockState state = level.getBlockState(at);
                if (state.getBlock() instanceof BeltBlock) {
                    // Same block: the block entity and the items on it stay.
                    level.setBlock(at, state.setValue(SLOPE, slopeOf(shape)), Block.UPDATE_ALL);
                }
            }
        };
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
        // Whether belts carry is decided by the server and synced with the belt (players move on their client).
        if (!(level.getBlockEntity(pos) instanceof BeltBlockEntity belt) || !belt.carries() || belt.speed() <= 0) return;
        Direction facing = state.getValue(FACING);
        double target = TransportRules.carrySpeed(belt.speed());
        net.minecraft.world.phys.Vec3 motion = entity.getDeltaMovement();
        // On a curve the push turns along the bend (the tangent of the arc where the entity stands).
        double dirX = facing.getStepX();
        double dirZ = facing.getStepZ();
        Direction feeder = feederSide(state);
        if (feeder != null) {
            double[] tangent = BeltCurve.pushDirection(entity.getX() - pos.getX() - 0.5, entity.getZ() - pos.getZ() - 0.5,
                    facing.getStepX(), facing.getStepZ(), feeder.getStepX(), feeder.getStepZ());
            dirX = tangent[0];
            dirZ = tangent[1];
        }
        double along = motion.x * dirX + motion.z * dirZ;
        // The ground slows the entity after this push: never push past what settles at the carrying speed, so
        // someone walking along the belt gets no boost.
        double room = target / TransportRules.GROUND_KEEP - along;
        if (room <= 0) return;
        double push = Math.min(TransportRules.carryPush(belt.speed()), room);
        entity.setDeltaMovement(motion.add(dirX * push, 0, dirZ * push));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SLOPE);
    }

    /** Items run away from the player who places it; the slope follows the belts around (see the class). */
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection();
        BlockState state = defaultBlockState().setValue(FACING, facing);
        if (context.isSecondaryUseActive()) return state;
        BlockPos pos = context.getClickedPos();
        BeltShape.Shape shape = BeltShape.placed(grid(context.getLevel()), pos.getX(), pos.getY(), pos.getZ(),
                facing.getStepX(), facing.getStepZ());
        return state.setValue(SLOPE, slopeOf(shape));
    }

    /**
     * A placed belt (not sneaking) shapes the same-direction belts one down behind and ahead of it that now
     * have the reason to slope, and flattens neighbouring slopes that lost theirs ({@link BeltShape#afterPlaced}).
     * Only block states change; the items on them stay.
     */
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer,
                                      ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide || (placer != null && placer.isShiftKeyDown())) return;
        Direction facing = state.getValue(FACING);
        BeltShape.afterPlaced(grid(level), pos.getX(), pos.getY(), pos.getZ(), facing.getStepX(), facing.getStepZ());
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

    /**
     * Breaking a belt drops every item on it; nothing is lost. Slopes next to it that lose their reason (it
     * was their high end) go back to flat, keeping their items.
     */
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        boolean removed = !state.is(newState.getBlock());
        if (removed && level.getBlockEntity(pos) instanceof BeltBlockEntity belt) {
            belt.dropAll();
        }
        super.onRemove(state, level, pos, newState, moving);
        if (removed && !level.isClientSide) {
            Direction facing = state.getValue(FACING);
            BeltShape.afterRemoved(grid(level), pos.getX(), pos.getY(), pos.getZ(), facing.getStepX(), facing.getStepZ());
        }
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
