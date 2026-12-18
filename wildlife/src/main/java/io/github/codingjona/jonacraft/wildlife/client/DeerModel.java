package io.github.codingjona.jonacraft.wildlife.client;

import io.github.codingjona.jonacraft.wildlife.entity.DeerEntity;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * Original deer: a 9-pixel barrel behind a deeper 6-pixel chest with raised withers, 8-pixel legs jointed at
 * the knee, a short neck carried forward at about 40 degrees, and a skull that tapers through a muzzle into a
 * narrow nose. Everything hangs from one "deer" part at hip height so the animal can settle onto the ground.
 */
public final class DeerModel extends HierarchicalModel<DeerEntity> {
    private static final float NECK_REST = 0.7f;
    private static final float HEAD_REST = -0.55f;
    private static final float NECK_GRAZE = 2.35f;
    private static final float HEAD_GRAZE = -1.27f;
    /** While grazing the shoulders sink and the forelegs straddle, so the short neck reaches the ground. */
    private static final float GRAZE_SHOULDER_DROP = 1.5f;
    private static final float GRAZE_PITCH = 0.07f;
    private static final float GRAZE_STRADDLE = 0.42f;
    private static final float HALF_LENGTH = 5f;

    private final ModelPart root;
    private final ModelPart deer;
    private final ModelPart neck;
    private final ModelPart head;
    private final ModelPart earLeft;
    private final ModelPart earRight;
    private final ModelPart antlerLeft;
    private final ModelPart antlerRight;
    private final ModelPart tail;
    private final ModelPart[] upper = new ModelPart[4];
    private final ModelPart[] lower = new ModelPart[4];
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
        String[] legs = {"leg_front_left", "leg_front_right", "leg_hind_left", "leg_hind_right"};
        for (int i = 0; i < 4; i++) {
            upper[i] = deer.getChild(legs[i]);
            lower[i] = upper[i].getChild("lower");
        }
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition deer = mesh.getRoot().addOrReplaceChild("deer", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-2.5f, -6f, -2f, 5, 6, 9)
                        .texOffs(28, 0).addBox(-2.5f, -7f, -7f, 5, 8, 6, new CubeDeformation(0.2f)),
                PartPose.offset(0f, 16f, 0f));
        PartDefinition neck = deer.addOrReplaceChild("neck", CubeListBuilder.create().texOffs(0, 16)
                .addBox(-1.5f, -5f, -1.5f, 3, 6, 3), PartPose.offsetAndRotation(0f, -4.5f, -6f, NECK_REST, 0f, 0f));
        PartDefinition head = neck.addOrReplaceChild("head", CubeListBuilder.create()
                        .texOffs(12, 16).addBox(-2f, -3.5f, -2.5f, 4, 4, 4)
                        .texOffs(28, 16).addBox(-1.5f, -2.5f, -4.5f, 3, 3, 2)
                        .texOffs(38, 16).addBox(-1f, -1.5f, -6.5f, 2, 2, 2),
                PartPose.offsetAndRotation(0f, -4.5f, 0f, HEAD_REST, 0f, 0f));
        head.addOrReplaceChild("ear_left", CubeListBuilder.create().texOffs(46, 16)
                .addBox(-1f, -3f, -0.5f, 2, 3, 1), PartPose.offsetAndRotation(1.6f, -3f, 1f, 0f, 0f, 0.75f));
        head.addOrReplaceChild("ear_right", CubeListBuilder.create().texOffs(46, 16).mirror()
                .addBox(-1f, -3f, -0.5f, 2, 3, 1), PartPose.offsetAndRotation(-1.6f, -3f, 1f, 0f, 0f, -0.75f));
        // Compact pair: a 4-pixel beam with a brow tine forward and a rear tine at the tip.
        CubeListBuilder antler = CubeListBuilder.create()
                .texOffs(0, 26).addBox(-0.5f, -4f, -0.5f, 1, 4, 1)
                .texOffs(4, 26).addBox(-0.5f, -2.5f, -2.5f, 1, 1, 2)
                .texOffs(4, 26).addBox(-0.5f, -4f, 0.5f, 1, 1, 2);
        head.addOrReplaceChild("antler_left", antler, PartPose.offsetAndRotation(1.1f, -3.3f, 0.2f, -0.3f, 0f, 0.3f));
        head.addOrReplaceChild("antler_right", antler, PartPose.offsetAndRotation(-1.1f, -3.3f, 0.2f, -0.3f, 0f, -0.3f));
        deer.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(52, 16)
                .addBox(-1f, 0f, 0f, 2, 3, 1), PartPose.offsetAndRotation(0f, -5.5f, 7f, 0.35f, 0f, 0f));
        leg(deer, "leg_front_left", 12, 1.4f, -4.5f);
        leg(deer, "leg_front_right", 12, -1.4f, -4.5f);
        leg(deer, "leg_hind_left", 28, 1.4f, 5.5f);
        leg(deer, "leg_hind_right", 28, -1.4f, 5.5f);
        return LayerDefinition.create(mesh, 64, 32);
    }

    private static void leg(PartDefinition deer, String name, int u, float x, float z) {
        PartDefinition upperLeg = deer.addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, 26)
                .addBox(-1f, 0f, -1f, 2, 4, 2), PartPose.offset(x, 0f, z));
        upperLeg.addOrReplaceChild("lower", CubeListBuilder.create().texOffs(u + 8, 26)
                .addBox(-1f, 0f, -1f, 2, 4, 2, new CubeDeformation(-0.15f, 0f, -0.15f)), PartPose.offset(0f, 4f, 0f));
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
        pose(limbSwing, limbSwingAmount, age, headYaw, headPitch, entity.headDown(partial), entity.alert(partial),
                entity.lying(partial), entity.posture() == DeerEntity.Posture.FLEE, entity.hasAntlers(), entity.getId());
    }

    /** The whole pose from plain numbers, so it can be rendered and checked without an entity. */
    public void pose(float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch,
                     float down, float alert, float lying, boolean fleeing, boolean antlers, int id) {
        root.getAllParts().forEach(ModelPart::resetPose);
        antlerLeft.visible = antlers;
        antlerRight.visible = antlers;

        // Legs: diagonal pairs; the lifted leg bends at the knee, the body bobs as the animal speeds up.
        float amount = Math.min(1f, limbSwingAmount) * (1f - lying);
        float phase = limbSwing * 0.6662f;
        for (int i = 0; i < 4; i++) {
            float legPhase = phase + (i == 0 || i == 3 ? 0f : Mth.PI);
            upper[i].xRot = Mth.cos(legPhase) * 0.95f * amount;
            lower[i].xRot = Math.max(0f, Mth.sin(legPhase)) * (i < 2 ? 0.9f : 0.6f) * amount;
        }
        deer.y += Mth.abs(Mth.sin(phase)) * -0.7f * amount;
        deer.xRot = Mth.sin(phase * 2f) * 0.04f * amount;

        // Neck and head: rest pose, lowered to graze or drink, raised when alert, stretched forward in flight.
        float calm = fleeing ? 0f : alert;
        float neckRot = NECK_REST + (NECK_GRAZE - NECK_REST) * down + (0.22f - NECK_REST) * calm
                + (fleeing ? 0.25f * alert : 0f);
        float headRot = HEAD_REST + (HEAD_GRAZE - HEAD_REST) * down + (-0.2f - HEAD_REST) * calm
                + (fleeing ? -0.25f * alert : 0f);
        float look = 1f - down;
        neck.xRot = neckRot + headPitch * Mth.DEG_TO_RAD * 0.3f * look;
        neck.yRot = headYaw * Mth.DEG_TO_RAD * 0.5f * look;
        head.xRot = headRot + headPitch * Mth.DEG_TO_RAD * 0.4f * look;
        head.yRot = headYaw * Mth.DEG_TO_RAD * 0.4f * look;
        if (down > 0.9f) head.xRot += Mth.sin(age * 0.45f) * 0.06f;
        if (down > 0f) {
            // Shoulders sink: the body tips about the hips, the hind legs stay upright, the forelegs straddle.
            float pitch = GRAZE_PITCH * down;
            neck.y += GRAZE_SHOULDER_DROP * down;
            deer.xRot += pitch;
            deer.y += HALF_LENGTH * Mth.sin(pitch);
            float straddle = GRAZE_STRADDLE * down;
            upper[0].xRot += -pitch - straddle;
            upper[1].xRot += -pitch + straddle;
            upper[2].xRot += -pitch;
            upper[3].xRot += -pitch;
        }

        // Ears: turned forward when alert, an occasional flick otherwise.
        float flick = Math.max(0f, Mth.sin(age * 0.23f + id)) > 0.97f ? 0.35f : 0f;
        earLeft.zRot = 0.75f - 0.35f * alert + flick;
        earRight.zRot = -0.75f + 0.35f * alert;
        earLeft.yRot = -0.3f * alert;
        earRight.yRot = 0.3f * alert;

        // Tail: flagged upright in flight, a lazy swish at rest.
        tail.xRot = fleeing ? 0.35f + 2.0f * alert : 0.35f + Mth.sin(age * 0.15f + id) * 0.08f;
        tail.zRot = fleeing ? 0f : Mth.sin(age * 0.31f + id) * 0.12f;

        // Lying down: the belly settles on the ground, the upper legs fold forward along it and the thinner
        // lower legs double back inside them, so only the folded knees show ahead of the chest.
        if (lying > 0f) {
            deer.y += 7f * lying;
            for (int i = 0; i < 4; i++) {
                upper[i].xRot = -1.5f * lying;
                lower[i].xRot = 3.0f * lying;
            }
            neck.xRot += -0.25f * lying;
            head.xRot += 0.15f * lying;
        }
    }
}
