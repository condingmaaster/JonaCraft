package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.WheelGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Invisible piece of a water wheel's body in one of the eight positions around the hub. It gives the drawn
 * wheel (which the hub's renderer draws) its outline and collision there, and drags along whatever touches
 * it while the wheel turns. It has no item, no drops and no block entity; the blockstate says where the hub
 * is ({@link #SIDE} and {@link #UP} are the offsets from the hub plus one).
 *
 * <p>A part only exists together with its hub: removing a part removes the hub (which drops the wheel and
 * removes the other parts), and a part whose hub is gone removes itself on the next neighbour update.
 */
public final class WaterWheelPartBlock extends Block {
    public static final MapCodec<WaterWheelPartBlock> CODEC = simpleCodec(WaterWheelPartBlock::new);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final IntegerProperty SIDE = IntegerProperty.create("side", 0, 2);
    public static final IntegerProperty UP = IntegerProperty.create("up", 0, 2);
    /** How close (in blocks) something must be to the body to be dragged. */
    private static final double TOUCH = 1.0 / 16.0;

    private static final VoxelShape[] SHAPES = new VoxelShape[18];
    private static final AABB[][] BOXES = new AABB[18][];

    static {
        for (int alongX = 0; alongX <= 1; alongX++) {
            for (int side = 0; side <= 2; side++) {
                for (int up = 0; up <= 2; up++) {
                    VoxelShape shape = Shapes.empty();
                    for (int[] box : WheelGeometry.slice(side - 1, up - 1)) {
                        shape = Shapes.or(shape, alongX == 1
                                ? Block.box(2, box[1], box[0], 14, box[3], box[2])
                                : Block.box(box[0], box[1], 2, box[2], box[3], 14));
                    }
                    int index = alongX * 9 + side * 3 + up;
                    SHAPES[index] = shape;
                    BOXES[index] = shape.toAabbs().toArray(new AABB[0]);
                }
            }
        }
    }

    public WaterWheelPartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z).setValue(SIDE, 1).setValue(UP, 2));
    }

    @Override protected MapCodec<WaterWheelPartBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, SIDE, UP);
    }

    private static int index(BlockState state) {
        return (state.getValue(AXIS) == Direction.Axis.X ? 9 : 0) + state.getValue(SIDE) * 3 + state.getValue(UP);
    }

    /** Where the hub of this part is. */
    public static BlockPos hubPos(BlockPos pos, BlockState state) {
        int side = state.getValue(SIDE) - 1;
        int up = state.getValue(UP) - 1;
        boolean alongX = state.getValue(AXIS) == Direction.Axis.X;
        return pos.offset(alongX ? 0 : -side, -up, alongX ? -side : 0);
    }

    private static boolean isHub(BlockState part, BlockState candidate) {
        return candidate.is(JonaCraftIndustry.WATER_WHEEL)
                && candidate.getValue(WaterWheelBlock.AXIS) == part.getValue(AXIS)
                && WheelGeometry.isSpot(part.getValue(SIDE) - 1, part.getValue(UP) - 1);
    }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[index(state)];
    }

    @Override protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }

    @Override protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) { return 1.0f; }

    @Override protected boolean isPathfindable(BlockState state, PathComputationType type) { return false; }

    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(JonaCraftIndustry.WATER_WHEEL_ITEM);
    }

    /** Using any part of the wheel with an empty hand asks its hub, like using the hub itself. */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        return WaterWheelBlock.explain(level, hubPos(pos, state), player);
    }

    /** A part without its hub (left behind where the hub's removal could not reach it) removes itself. */
    @Override protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbourState,
                                               LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        BlockPos hub = hubPos(pos, state);
        if (!level.hasChunkAt(hub)) return state;
        return isHub(state, level.getBlockState(hub)) ? state : Blocks.AIR.defaultBlockState();
    }

    /** In creative mode the wheel goes without a drop; otherwise {@link #onRemove} lets the hub drop it. */
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()) {
            BlockPos hub = hubPos(pos, state);
            if (level.isLoaded(hub) && isHub(state, level.getBlockState(hub))) level.destroyBlock(hub, false);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Whatever removed this part (a player, an explosion, a command) takes the whole wheel with it. */
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (level.isClientSide || state.is(newState.getBlock())) return;
        BlockPos hub = hubPos(pos, state);
        if (level.isLoaded(hub) && isHub(state, level.getBlockState(hub))) level.destroyBlock(hub, true);
    }

    /**
     * Called on both sides for every entity whose box reaches into this position, so the local player (who
     * moves on the client) and everything else (which moves on the server) are dragged by the same rule
     * from the same synced power value. Constant work per call.
     */
    @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (entity.isSpectator() || entity.noPhysics || entity.isPassenger()) return;
        if (entity instanceof Player player && player.getAbilities().flying) return;
        BlockPos hub = hubPos(pos, state);
        if (!(level.getBlockEntity(hub) instanceof WaterWheelBlockEntity wheel)) return;
        float degrees = wheel.degreesPerTick();
        if (degrees == 0.0f || !touches(state, pos, entity.getBoundingBox())) return;
        Vec3 motion = entity.getDeltaMovement();
        double[] push = new double[3];
        if (WheelGeometry.carry(state.getValue(AXIS) == Direction.Axis.X,
                entity.getX() - (hub.getX() + 0.5), entity.getY() - (hub.getY() + 0.5), entity.getZ() - (hub.getZ() + 0.5),
                degrees, motion.x, motion.y, motion.z, push)) {
            entity.setDeltaMovement(motion.x + push[0], motion.y + push[1], motion.z + push[2]);
        }
    }

    private static boolean touches(BlockState state, BlockPos pos, AABB box) {
        double minX = box.minX - pos.getX() - TOUCH, maxX = box.maxX - pos.getX() + TOUCH;
        double minY = box.minY - pos.getY() - TOUCH, maxY = box.maxY - pos.getY() + TOUCH;
        double minZ = box.minZ - pos.getZ() - TOUCH, maxZ = box.maxZ - pos.getZ() + TOUCH;
        for (AABB part : BOXES[index(state)]) {
            if (part.intersects(minX, minY, minZ, maxX, maxY, maxZ)) return true;
        }
        return false;
    }
}
