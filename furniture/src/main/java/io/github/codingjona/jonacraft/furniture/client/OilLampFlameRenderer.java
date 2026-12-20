package io.github.codingjona.jonacraft.furniture.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.codingjona.jonacraft.furniture.JonaCraftFurniture;
import io.github.codingjona.jonacraft.furniture.OilLampBlockEntity;
import io.github.codingjona.jonacraft.furniture.WallOilLampBlock;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The flame of a lit oil lamp, drawn full-bright so it reads as a light source in the dark: one quad, 3 x 4.2 px,
 * standing on the wick and turned about the vertical towards the camera (a flat-wick flame seen edge-on from above
 * looks thin, as a real one does). Plain block models in 1.21.1 cannot give a face its own light, so the flame is
 * not part of the block model; the model's lit part is only the glowing wick tip, which also stands in for the flame
 * beyond {@link #VIEW_DISTANCE}.
 *
 * <p>Cost: nothing for unlit lamps, one quad per lit lamp within {@value #VIEW_DISTANCE} blocks, no allocation per
 * frame. A gentle flicker scales the height (and, inversely, the width) with two sines of game time, offset per
 * position so neighbouring lamps do not pulse together.
 */
public final class OilLampFlameRenderer implements BlockEntityRenderer<OilLampBlockEntity> {
    /** Blocks; beyond this the dispatcher skips the lamp and only the model's glowing wick tip shows. */
    static final int VIEW_DISTANCE = 48;
    private static final float PX = 1f / 16f;
    private static final float WIDTH = 3 * PX;
    private static final float HEIGHT = 4.2f * PX;
    /** Flame base above the wick top: overlaps the 0.5 px glowing tip so the root sits on the wick. */
    private static final float BASE_STANDING = 8.6f * PX;
    private static final float BASE_WALL = 11.6f * PX;
    /** The wall lamp's wick stands 2 px out from the block centre towards the wall. */
    private static final float WALL_OFFSET = 2 * PX;
    /** Texture region of the flame in {@code oil_lamp_flame.png}: columns 6-10, rows 1-7 (5 x 7 texels, 0.6 px each). */
    private static final float U0 = 6 / 16f, U1 = 11 / 16f, V0 = 1 / 16f, V1 = 8 / 16f;
    private static final int WHITE = 0xFFFFFFFF;
    /** Looked up once: the factory memoizes, but allocates a key on every call. Client-only class. */
    private static final RenderType FLAME = RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS);

    private TextureAtlasSprite sprite;
    private final Matrix4f matrix = new Matrix4f();
    private final Matrix3f normalMatrix = new Matrix3f();
    private final Vector3f position = new Vector3f();
    private final Vector3f normal = new Vector3f();

    public OilLampFlameRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public int getViewDistance() {
        return VIEW_DISTANCE;
    }

    @Override
    public void render(OilLampBlockEntity lamp, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
            int packedLight, int packedOverlay) {
        BlockState state = lamp.getBlockState();
        if (lamp.getLevel() == null || !state.hasProperty(BlockStateProperties.LIT)
                || !state.getValue(BlockStateProperties.LIT)) {
            return;
        }
        if (sprite == null) {
            // Resolved on first use: renderers are rebuilt on every resource reload, after the atlas is stitched.
            sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS)
                    .apply(JonaCraftFurniture.id("block/oil_lamp_flame"));
        }
        float x = 0.5f;
        float z = 0.5f;
        float base = BASE_STANDING;
        if (state.getBlock() instanceof WallOilLampBlock && state.hasProperty(HorizontalDirectionalBlock.FACING)) {
            Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
            x -= facing.getStepX() * WALL_OFFSET;
            z -= facing.getStepZ() * WALL_OFFSET;
            base = BASE_WALL;
        }

        // Turn the quad about the vertical so it faces the camera.
        BlockPos pos = lamp.getBlockPos();
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        float dx = (float) (camera.getPosition().x - (pos.getX() + x));
        float dz = (float) (camera.getPosition().z - (pos.getZ() + z));
        float length = Mth.sqrt(dx * dx + dz * dz);
        float rx = 1f;
        float rz = 0f;
        if (length > 1.0e-4f) {
            rx = -dz / length;
            rz = dx / length;
        }

        // Flicker: two slow sines of game time, phase-shifted by position; height up, width a little down.
        long seed = pos.asLong() * 0x9E3779B97F4A7C15L;
        float phase = (seed >>> 40) * (1f / (1 << 24)) * Mth.TWO_PI;
        float time = (lamp.getLevel().getGameTime() % 24000L) + partialTick;
        float flicker = 0.05f * Mth.sin(time * 0.31f + phase) + 0.03f * Mth.sin(time * 1.07f + phase * 2.3f);
        float halfWidth = WIDTH * 0.5f * (1f - 0.5f * flicker);
        float top = base + HEIGHT * (1f + flicker);

        float u0 = sprite.getU(U0);
        float u1 = sprite.getU(U1);
        float v0 = sprite.getV(V0);
        float v1 = sprite.getV(V1);

        PoseStack.Pose pose = poseStack.last();
        matrix.set(pose.pose());
        normalMatrix.set(pose.normal());
        // Normal straight up: entity lighting then shades the quad at full strength from either side.
        normalMatrix.transform(0f, 1f, 0f, normal);
        VertexConsumer consumer = buffers.getBuffer(FLAME);
        float ax = rx * halfWidth;
        float az = rz * halfWidth;
        vertex(consumer, x - ax, base, z - az, u0, v1);
        vertex(consumer, x + ax, base, z + az, u1, v1);
        vertex(consumer, x + ax, top, z + az, u1, v0);
        vertex(consumer, x - ax, top, z - az, u0, v0);
    }

    private void vertex(VertexConsumer consumer, float x, float y, float z, float u, float v) {
        matrix.transformPosition(x, y, z, position);
        consumer.addVertex(position.x, position.y, position.z, WHITE, u, v, OverlayTexture.NO_OVERLAY,
                LightTexture.FULL_BRIGHT, normal.x, normal.y, normal.z);
    }
}
