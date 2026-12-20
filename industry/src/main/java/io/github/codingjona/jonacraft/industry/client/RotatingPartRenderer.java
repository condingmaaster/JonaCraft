package io.github.codingjona.jonacraft.industry.client;

import io.github.codingjona.jonacraft.industry.IndustryConfig;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.codingjona.jonacraft.core.JonaCraftCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the turning part of a machine: one JSON model, baked by the game like any block model but not
 * referenced by a blockstate, turned around one axis.
 *
 * <p>The quads are unpacked once per renderer instance (the game creates new instances on every resource
 * reload) into flat arrays. A frame asks the {@link Aim} for the pose, builds one matrix and writes the
 * vertices out; no objects are allocated per frame. Face normals are computed from the geometry, so
 * model elements that are themselves rotated are lit correctly.
 *
 * <p>Pose, in the order applied to a model vertex: turn by {@link Turn#degrees} around {@link Turn#axis}
 * through the pivot, then the blockstate rotation ({@link Turn#stateX}, {@link Turn#stateY}, exactly as
 * the "x" and "y" of a blockstate variant) around the block centre. A rotor model is therefore authored
 * in the same orientation as its static model.
 */
public final class RotatingPartRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    /** The pose of one frame; reset to the defaults before every {@link Aim#aim} call. */
    public static final class Turn {
        public float pivotX;
        public float pivotY;
        public float pivotZ;
        public Direction.Axis axis;
        /** Right-handed angle around the positive axis, in degrees. */
        public float degrees;
        public float stateX;
        public float stateY;

        void reset() {
            pivotX = pivotY = pivotZ = 0.5f;
            axis = Direction.Axis.Y;
            degrees = stateX = stateY = 0.0f;
        }
    }

    /** Fills in the pose for a block entity; returns false when nothing should be drawn. */
    @FunctionalInterface public interface Aim<T> {
        boolean aim(T entity, float partialTick, Turn turn);
    }

    /** Ints per vertex in a baked quad (position 3, colour 1, texture 2, light 1, normal 1). */
    private static final int QUAD_STRIDE = 8;
    /** Floats kept per vertex: model position (x, y, z) and texture (u, v). */
    private static final int VERTEX_SIZE = 5;
    private static final int WHITE = 0xFFFFFFFF;
    private static final float RADIANS = (float) (Math.PI / 180.0);

    private final ResourceLocation modelId;
    private final Aim<T> aim;
    private final int viewDistance;
    private boolean resolved;
    private int quadCount;
    private float[] vertices = new float[0];
    private float[] normals = new float[0];
    private final Turn turn = new Turn();
    private final Matrix4f matrix = new Matrix4f();
    private final Matrix3f normalMatrix = new Matrix3f();
    private final Vector3f position = new Vector3f();
    private final Vector3f normal = new Vector3f();

    /** Drawn up to the profile's part distance ({@code render.part_distance}, 64 on balanced). */
    public RotatingPartRenderer(ResourceLocation modelId, Aim<T> aim) {
        this(modelId, aim, IndustryConfig.clientDetail().partDistance());
    }

    public RotatingPartRenderer(ResourceLocation modelId, Aim<T> aim, int viewDistance) {
        this.modelId = modelId;
        this.aim = aim;
        this.viewDistance = viewDistance;
    }

    @Override public int getViewDistance() { return viewDistance; }

    @Override public void render(T entity, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                                 int packedLight, int packedOverlay) {
        if (!resolved) resolve();
        if (quadCount == 0 || entity.getLevel() == null) return;
        turn.reset();
        if (!aim.aim(entity, partialTick, turn)) return;

        PoseStack.Pose pose = poseStack.last();
        matrix.set(pose.pose());
        normalMatrix.set(pose.normal());
        if (turn.stateX != 0.0f || turn.stateY != 0.0f) {
            matrix.translate(0.5f, 0.5f, 0.5f);
            if (turn.stateY != 0.0f) {
                matrix.rotateY(-turn.stateY * RADIANS);
                normalMatrix.rotateY(-turn.stateY * RADIANS);
            }
            if (turn.stateX != 0.0f) {
                matrix.rotateX(-turn.stateX * RADIANS);
                normalMatrix.rotateX(-turn.stateX * RADIANS);
            }
            matrix.translate(-0.5f, -0.5f, -0.5f);
        }
        matrix.translate(turn.pivotX, turn.pivotY, turn.pivotZ);
        float angle = turn.degrees * RADIANS;
        switch (turn.axis) {
            case X -> { matrix.rotateX(angle); normalMatrix.rotateX(angle); }
            case Y -> { matrix.rotateY(angle); normalMatrix.rotateY(angle); }
            case Z -> { matrix.rotateZ(angle); normalMatrix.rotateZ(angle); }
        }

        VertexConsumer consumer = buffers.getBuffer(Sheets.solidBlockSheet());
        for (int quad = 0; quad < quadCount; quad++) {
            int n = quad * 3;
            normalMatrix.transform(normals[n], normals[n + 1], normals[n + 2], normal);
            for (int corner = 0; corner < 4; corner++) {
                int v = (quad * 4 + corner) * VERTEX_SIZE;
                matrix.transformPosition(vertices[v] - turn.pivotX, vertices[v + 1] - turn.pivotY,
                        vertices[v + 2] - turn.pivotZ, position);
                consumer.addVertex(position.x, position.y, position.z, WHITE, vertices[v + 3], vertices[v + 4],
                        OverlayTexture.NO_OVERLAY, packedLight, normal.x, normal.y, normal.z);
            }
        }
    }

    /** Unpacks the baked model. A missing model leaves the part undrawn and is reported once. */
    private void resolve() {
        resolved = true;
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(modelId);
        if (model == null) {
            JonaCraftCore.LOGGER.warn("Rotating part model {} is not loaded; it will not be drawn", modelId);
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
            int base = count * 4 * VERTEX_SIZE;
            for (int corner = 0; corner < 4; corner++) {
                int from = corner * QUAD_STRIDE;
                int to = base + corner * VERTEX_SIZE;
                unpacked[to] = Float.intBitsToFloat(data[from]);
                unpacked[to + 1] = Float.intBitsToFloat(data[from + 1]);
                unpacked[to + 2] = Float.intBitsToFloat(data[from + 2]);
                unpacked[to + 3] = Float.intBitsToFloat(data[from + 4]);
                unpacked[to + 4] = Float.intBitsToFloat(data[from + 5]);
            }
            // Normal from the two diagonals; falls back to the baked direction for a degenerate quad.
            float ax = unpacked[base + 2 * VERTEX_SIZE] - unpacked[base];
            float ay = unpacked[base + 2 * VERTEX_SIZE + 1] - unpacked[base + 1];
            float az = unpacked[base + 2 * VERTEX_SIZE + 2] - unpacked[base + 2];
            float bx = unpacked[base + 3 * VERTEX_SIZE] - unpacked[base + VERTEX_SIZE];
            float by = unpacked[base + 3 * VERTEX_SIZE + 1] - unpacked[base + VERTEX_SIZE + 1];
            float bz = unpacked[base + 3 * VERTEX_SIZE + 2] - unpacked[base + VERTEX_SIZE + 2];
            float nx = ay * bz - az * by;
            float ny = az * bx - ax * bz;
            float nz = ax * by - ay * bx;
            float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            Direction direction = quad.getDirection();
            if (length > 1.0e-6f) {
                nx /= length;
                ny /= length;
                nz /= length;
                // The baked direction settles the sign, whatever the winding.
                if (nx * direction.getStepX() + ny * direction.getStepY() + nz * direction.getStepZ() < 0) {
                    nx = -nx;
                    ny = -ny;
                    nz = -nz;
                }
            } else {
                nx = direction.getStepX();
                ny = direction.getStepY();
                nz = direction.getStepZ();
            }
            quadNormals[count * 3] = nx;
            quadNormals[count * 3 + 1] = ny;
            quadNormals[count * 3 + 2] = nz;
            count++;
        }
        vertices = unpacked;
        normals = quadNormals;
        quadCount = count;
    }
}
