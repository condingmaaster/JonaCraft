package io.github.codingjona.jonacraft.furniture;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Furniture with a plain inventory: {@code rows} rows of nine slots shown with the vanilla chest screen, or (wall
 * shelf) five slots shown with the vanilla hopper screen. {@link #showsContents()} says whether the contents are drawn
 * in the world and therefore sent to clients.
 */
public class StorageBlock extends FurnitureBlock implements EntityBlock {
    private final double[][] boxes;
    private final int slots;
    private final boolean showsContents;

    public StorageBlock(Properties properties, double[][] boxes, int rows) {
        this(properties, boxes, rows * 9, false, rows == 1);
        if (rows != 1 && rows != 3) {
            throw new IllegalArgumentException("rows must be 1 or 3");
        }
    }

    protected StorageBlock(Properties properties, double[][] boxes, int slots, boolean wallMounted,
            boolean showsContents) {
        super(properties, boxes, wallMounted);
        if (slots != 5 && slots != 9 && slots != 27) {
            throw new IllegalArgumentException("slots must be 5, 9 or 27");
        }
        this.boxes = boxes;
        this.slots = slots;
        this.showsContents = showsContents;
    }

    public int slots() {
        return slots;
    }

    /** True for pieces whose contents are drawn in the world (shelf unit, wall shelf). */
    public boolean showsContents() {
        return showsContents;
    }

    @Override
    protected MapCodec<StorageBlock> codec() {
        return simpleCodec(properties -> new StorageBlock(properties, boxes, slots / 9));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StorageBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof StorageBlockEntity storage) {
            player.openMenu(storage);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        // Drops the contents once, and only when the block really goes away (not on a facing change).
        Containers.dropContentsOnDestroy(state, newState, level, pos);
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int id, int param) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        return blockEntity != null && blockEntity.triggerEvent(id, param);
    }

    static Direction front(BlockState state) {
        return state.getValue(FACING);
    }
}
