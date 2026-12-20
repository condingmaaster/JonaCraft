package io.github.codingjona.jonacraft.industry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.codingjona.jonacraft.industry.BeltBlock;
import io.github.codingjona.jonacraft.industry.BeltBlockEntity;
import io.github.codingjona.jonacraft.industry.IndustryConfig;
import io.github.codingjona.jonacraft.industry.BeltSlope;
import io.github.codingjona.jonacraft.industry.logic.BeltCurve;
import io.github.codingjona.jonacraft.industry.logic.BeltTrack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws the items riding on a belt, lying flat on the belt surface. Positions come from the client copy
 * of the track (synced on change, moved every client tick by the same rules); between ticks each item is
 * pushed on by the partial tick, never past the front edge or the item ahead.
 */
public final class BeltRenderer implements BlockEntityRenderer<BeltBlockEntity> {
    private static final float SURFACE = 6.0f / 16.0f;
    private static final float SCALE = 0.42f;
    private final ItemRenderer items;

    /** Items on belts are small; on the performance profile they are only drawn up close. */
    private final int viewDistance;

    public BeltRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.getItemRenderer();
        this.viewDistance = IndustryConfig.clientDetail().itemDistance();
    }

    @Override public int getViewDistance() { return viewDistance; }

    @Override public void render(BeltBlockEntity belt, float partialTick, PoseStack pose, MultiBufferSource buffers,
                                 int light, int overlay) {
        if (belt.track().isEmpty()) return;
        BlockState state = belt.getBlockState();
        if (!state.hasProperty(BeltBlock.FACING)) return;
        Direction facing = state.getValue(BeltBlock.FACING);
        BeltSlope slope = state.hasProperty(BeltBlock.SLOPE) ? state.getValue(BeltBlock.SLOPE) : BeltSlope.FLAT;
        float limit = BeltTrack.LENGTH;
        int index = 0;
        for (BeltTrack.Entry<ItemStack> entry : belt.track().entries()) {
            float position = Math.min(entry.position() + belt.speed() * partialTick, limit);
            position = Math.max(position, entry.position());
            limit = position - BeltTrack.GAP;
            float along = position / BeltTrack.LENGTH - 0.5f;
            // On a slope the surface climbs (or falls) one block over the segment, at 45 degrees.
            float lift = switch (slope) {
                case UP -> along + 0.5f;
                case DOWN -> 0.5f - along;
                case FLAT, CURVE_LEFT, CURVE_RIGHT -> 0.0f;
            };
            pose.pushPose();
            Direction feeder = BeltBlock.feederSide(state);
            if (feeder != null) {
                // On a curve the item rides the quarter arc and turns with it.
                double t = BeltCurve.t(Math.round(position));
                double[] at = BeltCurve.point(t, facing.getStepX(), facing.getStepZ(), feeder.getStepX(), feeder.getStepZ());
                double[] heading = BeltCurve.heading(t, facing.getStepX(), facing.getStepZ(), feeder.getStepX(), feeder.getStepZ());
                pose.translate(0.5 + at[0], SURFACE + 0.02 + index * 0.001, 0.5 + at[1]);
                // Local +Z should point along the heading: a turn about Y by atan2(hx, hz) does that.
                pose.mulPose(Axis.YP.rotation((float) Math.atan2(heading[0], heading[1])));
                pose.mulPose(Axis.XP.rotationDegrees(90.0f));
                pose.scale(SCALE, SCALE, SCALE);
                items.renderStatic(entry.item(), ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers,
                        belt.getLevel(), (int) belt.getBlockPos().asLong() + index);
                pose.popPose();
                index++;
                continue;
            }
            pose.translate(0.5 + facing.getStepX() * along, SURFACE + lift + 0.02 + index * 0.001, 0.5 + facing.getStepZ() * along);
            // After this turn local +Z points along the facing for all four directions (south 0, west 90, north 180,
            // east 270 degrees). A turn by a about local X sends +Z to (y = -sin a, z = cos a): the front edge
            // rises for a = -45 (climbing) and falls for a = +45 (descending).
            pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
            if (slope != BeltSlope.FLAT) pose.mulPose(Axis.XP.rotationDegrees(slope == BeltSlope.UP ? -45.0f : 45.0f));
            pose.mulPose(Axis.XP.rotationDegrees(90.0f));
            pose.scale(SCALE, SCALE, SCALE);
            items.renderStatic(entry.item(), ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers,
                    belt.getLevel(), (int) belt.getBlockPos().asLong() + index);
            pose.popPose();
            index++;
        }
    }
}
