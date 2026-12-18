package io.github.codingjona.jonacraft.industry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.codingjona.jonacraft.core.JonaCraftCore;
import io.github.codingjona.jonacraft.industry.HandMillBlock;
import io.github.codingjona.jonacraft.industry.HandMillBlockEntity;
import io.github.codingjona.jonacraft.industry.JonaCraftIndustry;
import io.github.codingjona.jonacraft.industry.logic.MillMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the mill's rotor (upper millstone and crank), which the static block model leaves out.
 *
 * <p>The geometry comes from the JSON model {@link #ROTOR_MODEL}, baked by the game like any block model.
 * Its quads are unpacked once per renderer instance (the game creates a new instance on every resource
 * reload) into flat arrays; each frame only turns them around the vertical axis through the block centre
 * and writes them out. No objects are allocated per frame.
 */
public final class HandMillRenderer implements BlockEntityRenderer<HandMillBlockEntity> {
    /** Extra model registered by the client entrypoint: {@code models/block/hand_mill_rotor.json}. */
    public static final ResourceLocation ROTOR_MODEL = JonaCraftIndustry.id("block/hand_mill_rotor");

    /** Ints per vertex in a baked quad (position 3, colour 1, texture 2, light 1, normal 1). */
    private static final int QUAD_STRIDE = 8;
    /** Floats kept per vertex: position relative to the rotation axis (x, y, z) and texture (u, v). */
    private static final int VERTEX_SIZE = 5;
    private static final int WHITE = 0xFFFFFFFF;

    private boolean resolved;
    private int quadCount;
    private float[] vertices = new float[0];
    private float[] normals = new float[0];
    private final Vector3f position = new Vector3f();
    private final Vector3f normal = new Vector3f();

    public HandMillRenderer(BlockEntityRendererProvider.Context context) { }

    @Override public void render(HandMillBlockEntity mill, float partialTick, PoseStack poseStack,
                                 MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (!resolved) resolve();
        Level level = mill.getLevel();
        if (quadCount == 0 || level == null) return;
        BlockState blockState = mill.getBlockState();
        if (!blockState.hasProperty(HandMillBlock.FACING)) return;

        MillMotion motion = mill.motion();
        motion.advance(level.getGameTime());
        motion.aim(partialTick);
        float spinSin = motion.sin();
        float spinCos = motion.cos();
        // Rest pose: the model faces north; the blockstate turns it clockwise (seen from above) by 90
        // degrees per step north -> east -> south -> west. The spin adds a clockwise angle on top.
        // A clockwise turn by a maps (x, z) to (x cos a - z sin a, x sin a + z cos a).
        float cos;
        float sin;
        switch (blockState.getValue(HandMillBlock.FACING)) {
            case EAST -> { cos = -spinSin; sin = spinCos; }
            case SOUTH -> { cos = -spinCos; sin = -spinSin; }
            case WEST -> { cos = spinSin; sin = -spinCos; }
            default -> { cos = spinCos; sin = spinSin; }
        }

        VertexConsumer consumer = buffers.getBuffer(Sheets.solidBlockSheet());
        PoseStack.Pose pose = poseStack.last();
        Matrix4f matrix = pose.pose();
        for (int quad = 0; quad < quadCount; quad++) {
            int n = quad * 3;
            pose.transformNormal(normals[n] * cos - normals[n + 2] * sin, normals[n + 1],
                    normals[n] * sin + normals[n + 2] * cos, normal);
            for (int corner = 0; corner < 4; corner++) {
                int v = (quad * 4 + corner) * VERTEX_SIZE;
                float x = vertices[v];
                float z = vertices[v + 2];
                matrix.transformPosition(0.5f + x * cos - z * sin, vertices[v + 1], 0.5f + x * sin + z * cos, position);
                consumer.addVertex(position.x, position.y, position.z, WHITE, vertices[v + 3], vertices[v + 4],
                        OverlayTexture.NO_OVERLAY, packedLight, normal.x, normal.y, normal.z);
            }
        }
    }

    /** Unpacks the baked rotor model. A missing model leaves the rotor undrawn and is reported once. */
    private void resolve() {
        resolved = true;
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(ROTOR_MODEL);
        if (model == null) {
            JonaCraftCore.LOGGER.warn("Hand mill rotor model {} is not loaded; the crank will not be drawn", ROTOR_MODEL);
            return;
        }
        RandomSource random = RandomSource.create(42L);
        List<BakedQuad> quads = new ArrayList<>(model.getQuads(null, null, random));
        for (Direction side : Direction.values()) quads.addAll(model.getQuads(null, side, random));
        float[] unpacked = new float[quads.size() * 4 * VERTEX_SIZE];
        float[] quadNormals = new float[quads.size() * 3];
        int count = 0;
        for (BakedQuad quad : quads) {
            int[] data = quad.getVertices();
            if (data.length != 4 * QUAD_STRIDE) continue;
            for (int corner = 0; corner < 4; corner++) {
                int from = corner * QUAD_STRIDE;
                int to = (count * 4 + corner) * VERTEX_SIZE;
                unpacked[to] = Float.intBitsToFloat(data[from]) - 0.5f;
                unpacked[to + 1] = Float.intBitsToFloat(data[from + 1]);
                unpacked[to + 2] = Float.intBitsToFloat(data[from + 2]) - 0.5f;
                unpacked[to + 3] = Float.intBitsToFloat(data[from + 4]);
                unpacked[to + 4] = Float.intBitsToFloat(data[from + 5]);
            }
            Vec3i direction = quad.getDirection().getNormal();
            quadNormals[count * 3] = direction.getX();
            quadNormals[count * 3 + 1] = direction.getY();
            quadNormals[count * 3 + 2] = direction.getZ();
            count++;
        }
        vertices = unpacked;
        normals = quadNormals;
        quadCount = count;
    }
}
