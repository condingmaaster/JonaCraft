package io.github.codingjona.jonacraft.wildlife.client;

import io.github.codingjona.jonacraft.wildlife.entity.DeerEntity;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * Original deer: slender 5x6x13 body on 9-pixel legs, an 8-pixel neck carried forward, skull with a separate
 * snout, ears, a short tail and optional antlers. Everything hangs from one "deer" part at hip height so the
 * animal can settle onto the ground when it lies down.
 */
public final class DeerModel extends HierarchicalModel<DeerEntity> {
    private static final float NECK_REST = 0.45f;
    private static final float HEAD_REST = -0.35f;

    private final ModelPart root;
    private final ModelPart deer;
    private final ModelPart neck;
    private final ModelPart head;
    private final ModelPart earLeft;
    private final ModelPart earRight;
    private final ModelPart antlerLeft;
    private final ModelPart antlerRight;
    private final ModelPart tail;
    private final ModelPart legFrontLeft;
    private final ModelPart legFrontRight;
    private final ModelPart legHindLeft;
    private final ModelPart legHindRight;
    private float partial;

    public DeerModel(ModelPart root) {
        this.root = root;
        this.deer = root.getChild("deer");
        this.neck = deer.getChild("neck");
        this.head = neck.getChild("head");
        this.earLeft = head.getChild("ear_left");
        this.earRight = head.getChild("ear_right");
        this.antlerLeft = head.getChild("antler_left");
        this.antlerRight = head.getChild("antler_right");
        this.tail = deer.getChild("tail");
        this.legFrontLeft = deer.getChild("leg_front_left");
        this.legFrontRight = deer.getChild("leg_front_right");
        this.legHindLeft = deer.getChild("leg_hind_left");
        this.legHindRight = deer.getChild("leg_hind_right");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition deer = mesh.getRoot().addOrReplaceChild("deer", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-2.5f, -6f, -6.5f, 5, 6, 13), PartPose.offset(0f, 15f, 0f));
        PartDefinition neck = deer.addOrReplaceChild("neck", CubeListBuilder.create().texOffs(36, 0)
                .addBox(-1.5f, -8f, -1.5f, 3, 8, 3), PartPose.offsetAndRotation(0f, -4.5f, -5.5f, NECK_REST, 0f, 0f));
        PartDefinition head = neck.addOrReplaceChild("head", CubeListBuilder.create()
                        .texOffs(0, 19).addBox(-2f, -3.5f, -2.5f, 4, 4, 4)
                        .texOffs(16, 19).addBox(-1.5f, -2.5f, -5.5f, 3, 3, 3),
                PartPose.offsetAndRotation(0f, -7.5f, 0f, HEAD_REST, 0f, 0f));
        head.addOrReplaceChild("ear_left", CubeListBuilder.create().texOffs(28, 19)
                .addBox(-1f, -3f, -0.5f, 2, 3, 1), PartPose.offsetAndRotation(1.8f, -3f, 1f, 0f, 0f, 0.75f));
        head.addOrReplaceChild("ear_right", CubeListBuilder.create().texOffs(28, 19).mirror()
                .addBox(-1f, -3f, -0.5f, 2, 3, 1), PartPose.offsetAndRotation(-1.8f, -3f, 1f, 0f, 0f, -0.75f));
        CubeListBuilder antler = CubeListBuilder.create()
                .texOffs(40, 19).addBox(-0.5f, -5f, -0.5f, 1, 5, 1)
                .texOffs(44, 19).addBox(-0.5f, -3f, -2.5f, 1, 1, 2)
                .texOffs(44, 19).addBox(-0.5f, -5f, 0.5f, 1, 1, 2);
        head.addOrReplaceChild("antler_left", antler, PartPose.offsetAndRotation(1.1f, -3.3f, 0.3f, -0.25f, 0f, 0.35f));
        head.addOrReplaceChild("antler_right", antler, PartPose.offsetAndRotation(-1.1f, -3.3f, 0.3f, -0.25f, 0f, -0.35f));
        deer.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(34, 19)
                .addBox(-1f, 0f, 0f, 2, 3, 1), PartPose.offsetAndRotation(0f, -5.5f, 6.5f, 0.35f, 0f, 0f));
        CubeListBuilder front = CubeListBuilder.create().texOffs(0, 27).addBox(-1f, 0f, -1f, 2, 9, 2);
        CubeListBuilder hind = CubeListBuilder.create().texOffs(8, 27).addBox(-1f, 0f, -1f, 2, 9, 2);
        deer.addOrReplaceChild("leg_front_left", front, PartPose.offset(1.5f, 0f, -5f));
        deer.addOrReplaceChild("leg_front_right", front, PartPose.offset(-1.5f, 0f, -5f));
        deer.addOrReplaceChild("leg_hind_left", hind, PartPose.offset(1.5f, 0f, 5f));
        deer.addOrReplaceChild("leg_hind_right", hind, PartPose.offset(-1.5f, 0f, 5f));
        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public ModelPart root() { return root; }

    @Override
    public void prepareMobModel(DeerEntity entity, float limbSwing, float limbSwingAmount, float partialTick) {
        partial = partialTick;
    }

    @Override
    public void setupAnim(DeerEntity entity, float limbSwing, float limbSwingAmount, float age, float headYaw,
                          float headPitch) {
        root.getAllParts().forEach(ModelPart::resetPose);
        boolean antlers = entity.hasAntlers();
        antlerLeft.visible = antlers;
        antlerRight.visible = antlers;
        float down = entity.headDown(partial), alert = entity.alert(partial), lying = entity.lying(partial);
        boolean fleeing = entity.posture() == DeerEntity.Posture.FLEE;

        // Legs: diagonal pairs; the stride lengthens and the body bobs as the animal speeds up.
        float amount = Math.min(1f, limbSwingAmount) * (1f - lying);
        float swing = Mth.cos(limbSwing * 0.6662f) * 1.15f * amount;
        legFrontLeft.xRot = swing;
        legHindRight.xRot = swing;
        legFrontRight.xRot = -swing;
        legHindLeft.xRot = -swing;
        deer.y += Mth.abs(Mth.sin(limbSwing * 0.6662f)) * -0.8f * amount;
        deer.xRot = Mth.sin(limbSwing * 0.6662f * 2f) * 0.04f * amount;

        // Neck and head: rest pose, lowered to graze or drink, raised when alert, stretched forward in flight.
        float neckRot = NECK_REST + (2.25f - NECK_REST) * down + (0.08f - NECK_REST) * alert * (fleeing ? 0f : 1f)
                + (fleeing ? 0.3f * alert : 0f);
        float headRot = HEAD_REST + (-1.0f - HEAD_REST) * down + (-0.02f - HEAD_REST) * alert * (fleeing ? 0f : 1f)
                + (fleeing ? -0.3f * alert : 0f);
        float look = 1f - down;
        neck.xRot = neckRot + headPitch * Mth.DEG_TO_RAD * 0.3f * look;
        neck.yRot = headYaw * Mth.DEG_TO_RAD * 0.5f * look;
        head.xRot = headRot + headPitch * Mth.DEG_TO_RAD * 0.4f * look;
        head.yRot = headYaw * Mth.DEG_TO_RAD * 0.4f * look;
        if (down > 0.9f) head.xRot += Mth.sin(age * 0.45f) * 0.06f;

        // Ears: turned forward when alert, an occasional flick otherwise.
        float flick = Math.max(0f, Mth.sin(age * 0.23f + entity.getId())) > 0.97f ? 0.35f : 0f;
        earLeft.zRot = 0.75f - 0.35f * alert + flick;
        earRight.zRot = -0.75f + 0.35f * alert;
        earLeft.yRot = -0.3f * alert;
        earRight.yRot = 0.3f * alert;

        // Tail: flagged upright in flight, a lazy swish at rest.
        tail.xRot = fleeing ? 0.35f + 2.0f * alert : 0.35f + Mth.sin(age * 0.15f + entity.getId()) * 0.08f;
        tail.zRot = fleeing ? 0f : Mth.sin(age * 0.31f + entity.getId()) * 0.12f;

        // Lying down: the body settles, legs fold forward under it, the neck stays up.
        if (lying > 0f) {
            deer.y += 7f * lying;
            float fold = -1.5f * lying;
            legFrontLeft.xRot = fold;
            legFrontRight.xRot = fold;
            legHindLeft.xRot = fold;
            legHindRight.xRot = fold;
            neck.xRot += -0.15f * lying;
        }
    }
}
