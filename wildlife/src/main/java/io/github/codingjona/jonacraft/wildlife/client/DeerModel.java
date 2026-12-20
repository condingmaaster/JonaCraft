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
 * Original deer in two builds that share part names and the posing code.
 *
 * <p>Adult: a 9-pixel barrel behind a deeper 6-pixel chest with raised withers, 8-pixel legs jointed at the knee,
 * a short neck carried forward at about 40 degrees, and a skull that tapers through a muzzle into a narrow nose.
 *
 * <p>Fawn (calf): its own proportions, not the adult scaled down: a short 4-pixel-wide body, long thin legs
 * (9 pixels against a 5-pixel body), a more upright neck, a skull as wide as the body with a short muzzle, and
 * large ears. No antlers. The renderer scales it from 0.5 at birth to 0.72 when grown.
 *
 * <p>Everything hangs from one "deer" part at hip height so the animal can settle onto the ground.
 */
public final class DeerModel extends HierarchicalModel<DeerEntity> {
    /** Pose tuning of one build (radians and model pixels). */
    public record Shape(float neckRest, float headRest, float neckGraze, float headGraze, float grazeShoulderDrop,
                        float grazePitch, float grazeStraddle, float halfLength, float lieDrop, float earRest) {}

    public static final Shape ADULT = new Shape(0.7f, -0.55f, 2.35f, -1.27f, 1.5f, 0.07f, 0.42f, 5f, 7f, 0.75f);
    /** The fawn keeps its head higher; when it copies its mother's grazing it can only sniff at the grass. */
    public static final Shape FAWN = new Shape(0.42f, -0.38f, 2.05f, -0.95f, 2.0f, 0.12f, 0.55f, 4f, 8f, 0.95f);

    private final Shape shape;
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
        this(root, ADULT);
    }

    public DeerModel(ModelPart root, Shape shape) {
        this.shape = shape;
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
                .addBox(-1.5f, -5f, -1.5f, 3, 6, 3), PartPose.offsetAndRotation(0f, -4.5f, -6f, ADULT.neckRest, 0f, 0f));
        PartDefinition head = neck.addOrReplaceChild("head", CubeListBuilder.create()
                        .texOffs(12, 16).addBox(-2f, -3.5f, -2.5f, 4, 4, 4)
                        .texOffs(28, 16).addBox(-1.5f, -2.5f, -4.5f, 3, 3, 2)
                        .texOffs(38, 16).addBox(-1f, -1.5f, -6.5f, 2, 2, 2),
                PartPose.offsetAndRotation(0f, -4.5f, 0f, ADULT.headRest, 0f, 0f));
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
        leg(deer, "leg_front_left", 12, 26, 20, 26, 4, 4, 1.4f, -4.5f, false);
        leg(deer, "leg_front_right", 12, 26, 20, 26, 4, 4, -1.4f, -4.5f, false);
        leg(deer, "leg_hind_left", 28, 26, 36, 26, 4, 4, 1.4f, 5.5f, false);
        leg(deer, "leg_hind_right", 28, 26, 36, 26, 4, 4, -1.4f, 5.5f, false);
        return LayerDefinition.create(mesh, 64, 32);
    }

    /**
     * Fawn build, texture {@code deer_fawn.png} (64x32). UV map: barrel 0,0; chest 22,0; skull 38,0; muzzle 38,9;
     * nose 48,9; neck 0,12; ear 12,12; tail 18,12; front leg upper/lower 0,19 / 8,19; hind leg 16,19 / 24,19.
     */
    public static LayerDefinition createFawnLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition deer = mesh.getRoot().addOrReplaceChild("deer", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-2f, -5f, -1.5f, 4, 5, 7)
                        .texOffs(22, 0).addBox(-2f, -5.5f, -5f, 4, 6, 4, new CubeDeformation(0.15f)),
                PartPose.offset(0f, 15f, 0f));
        PartDefinition neck = deer.addOrReplaceChild("neck", CubeListBuilder.create().texOffs(0, 12)
                .addBox(-1.5f, -4f, -1.5f, 3, 4, 3), PartPose.offsetAndRotation(0f, -4f, -4f, FAWN.neckRest, 0f, 0f));
        PartDefinition head = neck.addOrReplaceChild("head", CubeListBuilder.create()
                        .texOffs(38, 0).addBox(-2.5f, -4f, -3f, 5, 4, 5)
                        .texOffs(38, 9).addBox(-1.5f, -2.5f, -5f, 3, 2, 2)
                        .texOffs(48, 9).addBox(-1f, -2.2f, -6f, 2, 2, 1, new CubeDeformation(-0.1f)),
                PartPose.offsetAndRotation(0f, -3.5f, 0f, FAWN.headRest, 0f, 0f));
        head.addOrReplaceChild("ear_left", CubeListBuilder.create().texOffs(12, 12)
                .addBox(-1f, -4f, -0.5f, 2, 4, 1), PartPose.offsetAndRotation(2.0f, -3.4f, 0.8f, 0f, 0f, FAWN.earRest));
        head.addOrReplaceChild("ear_right", CubeListBuilder.create().texOffs(12, 12).mirror()
                .addBox(-1f, -4f, -0.5f, 2, 4, 1), PartPose.offsetAndRotation(-2.0f, -3.4f, 0.8f, 0f, 0f, -FAWN.earRest));
        // No antlers on a calf; the empty parts keep one part tree for both builds.
        head.addOrReplaceChild("antler_left", CubeListBuilder.create(), PartPose.ZERO);
        head.addOrReplaceChild("antler_right", CubeListBuilder.create(), PartPose.ZERO);
        deer.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(18, 12)
                .addBox(-1f, 0f, 0f, 2, 2, 1), PartPose.offsetAndRotation(0f, -4.6f, 5.3f, 0.35f, 0f, 0f));
        leg(deer, "leg_front_left", 0, 19, 8, 19, 4, 5, 1.2f, -3.3f, true);
        leg(deer, "leg_front_right", 0, 19, 8, 19, 4, 5, -1.2f, -3.3f, true);
        leg(deer, "leg_hind_left", 16, 19, 24, 19, 4, 5, 1.2f, 4.1f, true);
        leg(deer, "leg_hind_right", 16, 19, 24, 19, 4, 5, -1.2f, 4.1f, true);
        return LayerDefinition.create(mesh, 64, 32);
    }

    private static void leg(PartDefinition deer, String name, int u, int v, int lowerU, int lowerV, int upperLength,
                            int lowerLength, float x, float z, boolean thin) {
        PartDefinition upperLeg = deer.addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, v)
                .addBox(-1f, 0f, -1f, 2, upperLength, 2, thin ? new CubeDeformation(-0.15f, 0f, -0.15f) : CubeDeformation.NONE),
                PartPose.offset(x, 0f, z));
        float lowerShrink = thin ? -0.3f : -0.15f;
        upperLeg.addOrReplaceChild("lower", CubeListBuilder.create().texOffs(lowerU, lowerV)
                .addBox(-1f, 0f, -1f, 2, lowerLength, 2, new CubeDeformation(lowerShrink, 0f, lowerShrink)),
                PartPose.offset(0f, upperLength, 0f));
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
        float neckRot = shape.neckRest + (shape.neckGraze - shape.neckRest) * down + (0.22f - shape.neckRest) * calm
                + (fleeing ? 0.25f * alert : 0f);
        float headRot = shape.headRest + (shape.headGraze - shape.headRest) * down + (-0.2f - shape.headRest) * calm
                + (fleeing ? -0.25f * alert : 0f);
        float look = 1f - down;
        neck.xRot = neckRot + headPitch * Mth.DEG_TO_RAD * 0.3f * look;
        neck.yRot = headYaw * Mth.DEG_TO_RAD * 0.5f * look;
        head.xRot = headRot + headPitch * Mth.DEG_TO_RAD * 0.4f * look;
        head.yRot = headYaw * Mth.DEG_TO_RAD * 0.4f * look;
        if (down > 0.9f) head.xRot += Mth.sin(age * 0.45f) * 0.06f;
        if (down > 0f) {
            // Shoulders sink: the body tips about the hips, the hind legs stay upright, the forelegs straddle.
            float pitch = shape.grazePitch * down;
            neck.y += shape.grazeShoulderDrop * down;
            deer.xRot += pitch;
            deer.y += shape.halfLength * Mth.sin(pitch);
            float straddle = shape.grazeStraddle * down;
            upper[0].xRot += -pitch - straddle;
            upper[1].xRot += -pitch + straddle;
            upper[2].xRot += -pitch;
            upper[3].xRot += -pitch;
        }

        // Ears: turned forward when alert, an occasional flick otherwise.
        float flick = Math.max(0f, Mth.sin(age * 0.23f + id)) > 0.97f ? 0.35f : 0f;
        earLeft.zRot = shape.earRest - 0.35f * alert + flick;
        earRight.zRot = -shape.earRest + 0.35f * alert;
        earLeft.yRot = -0.3f * alert;
        earRight.yRot = 0.3f * alert;

        // Tail: flagged upright in flight, a lazy swish at rest.
        tail.xRot = fleeing ? 0.35f + 2.0f * alert : 0.35f + Mth.sin(age * 0.15f + id) * 0.08f;
        tail.zRot = fleeing ? 0f : Mth.sin(age * 0.31f + id) * 0.12f;

        // Lying down: the belly settles on the ground, the upper legs fold forward along it and the thinner
        // lower legs double back inside them, so only the folded knees show ahead of the chest.
        if (lying > 0f) {
            deer.y += shape.lieDrop * lying;
            for (int i = 0; i < 4; i++) {
                upper[i].xRot = -1.5f * lying;
                lower[i].xRot = 3.0f * lying;
            }
            neck.xRot += -0.25f * lying;
            head.xRot += 0.15f * lying;
        }
    }
}
