package io.github.codingjona.jonacraft.furniture.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.codingjona.jonacraft.furniture.JonaCraftFurniture;
import io.github.codingjona.jonacraft.furniture.ShelfUnitBlock;
import io.github.codingjona.jonacraft.furniture.StorageBlockEntity;
import io.github.codingjona.jonacraft.furniture.WallShelfBlock;
import io.github.codingjona.jonacraft.furniture.logic.FurnitureConfig;
import io.github.codingjona.jonacraft.furniture.logic.ShelfLayout;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;

/**
 * Draws the nine slots of a shelf unit as small items in its two compartments, and the five slots of a wall shelf on
 * its board: blocks as little cubes standing on the board, flat items upright and leaning slightly against the back
 * (or the wall). Positions come from {@link ShelfLayout} (authored for a piece whose front faces north) and turn with
 * the piece. Chests of drawers and empty shelves draw nothing.
 */
public final class ShelfUnitRenderer implements BlockEntityRenderer<StorageBlockEntity> {
    private static final float PX = 1f / 16f;
    private final ItemRenderer items;
    /** Reused for every rotation; rendering happens on the render thread only. */
    private final Quaternionf rotation = new Quaternionf();

    /** Shelf contents are small; on the performance profile they are only drawn up close. */
    private final int viewDistance;

    public ShelfUnitRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.getItemRenderer();
        Object profile = FabricLoader.getInstance().getObjectShare().get(FurnitureConfig.PROFILE_SHARE_KEY);
        this.viewDistance = JonaCraftFurniture.config().shelfItemDistance(profile instanceof String s ? s : null);
    }

    @Override
    public int getViewDistance() {
        return viewDistance;
    }

    @Override
    public void render(StorageBlockEntity shelf, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        if (!shelf.showsContents() || shelf.isEmpty() || shelf.getLevel() == null) {
            return;
        }
        BlockState state = shelf.getBlockState();
        if (!state.hasProperty(HorizontalDirectionalBlock.FACING)) {
            return;
        }
        Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
        boolean down = state.hasProperty(ShelfUnitBlock.DOWN) && state.getValue(ShelfUnitBlock.DOWN);
        boolean wall = state.getBlock() instanceof WallShelfBlock;
        long seed = shelf.getBlockPos().asLong();
        pose.pushPose();
        pose.translate(0.5f, 0f, 0.5f);
        // Clockwise seen from above: north 0, east 1, south 2, west 3 quarter turns (like Boxes.rotate).
        pose.mulPose(rotation.rotationY((float) Math.toRadians(-90.0 * facing.get2DDataValue() + 180.0)));
        pose.translate(-0.5f, 0f, -0.5f);
        for (int slot = 0; slot < ShelfLayout.slots(wall) && slot < shelf.getContainerSize(); slot++) {
            ItemStack stack = shelf.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            boolean block = items.getModel(stack, shelf.getLevel(), null, 0).isGui3d();
            float yaw = ShelfLayout.yawDegrees(seed, slot, block);
            pose.pushPose();
            pose.translate(ShelfLayout.x(wall, slot) * PX, ShelfLayout.y(wall, slot, down) * PX,
                    ShelfLayout.z(wall, slot, block) * PX);
            pose.mulPose(rotation.rotationY((float) Math.toRadians(yaw)));
            if (block) {
                float size = ShelfLayout.BLOCK_SIZE;
                pose.translate(0f, size * 0.5f * PX, 0f);
                // The fixed display context draws a block item at half size.
                pose.scale(size * PX * 2f, size * PX * 2f, size * PX * 2f);
            } else {
                // Lean back from the foot of the item.
                pose.mulPose(rotation.rotationX((float) Math.toRadians(ShelfLayout.LEAN_DEGREES)));
                float size = ShelfLayout.FLAT_SIZE;
                pose.translate(0f, size * 0.5f * PX, 0f);
                pose.scale(size * PX, size * PX, size * PX);
            }
            items.renderStatic(stack, ItemDisplayContext.FIXED, light, overlay, pose, buffers, shelf.getLevel(),
                    (int) seed + slot);
            pose.popPose();
        }
        pose.popPose();
    }
}
