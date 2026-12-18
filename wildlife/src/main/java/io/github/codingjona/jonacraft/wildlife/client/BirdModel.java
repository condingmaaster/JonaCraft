package io.github.codingjona.jonacraft.wildlife.client;

import io.github.codingjona.jonacraft.wildlife.BirdLogic.State;
import io.github.codingjona.jonacraft.wildlife.entity.BirdEntity;
import io.github.codingjona.jonacraft.wildlife.entity.BirdKind;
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
 * Original box model shared by the birds. Every species supplies its own {@link Shape}; all parts hang from one
 * "bird" part pivoted at the body centre so the whole animal can pitch (flight, clinging to a trunk). A shape
 * whose body is taller than deep is an upright sitter (the owl): its tail hangs from the lower back and it
 * levels out to fly.
 */
public final class BirdModel extends HierarchicalModel<BirdEntity> {
    /**
     * Box sizes in pixels: body, head, beak (w,h,d), folded wing (h,d; 1 thick), tail (w,d; 1 thick), leg h,
     * and how far the head sits back from the default "front of the body" position.
     */
    public record Shape(int bw, int bh, int bd, int hw, int hh, int hd, int bkw, int bkh, int bkd,
                        int wh, int wd, int tw, int td, int leg, float headBack) {
        int headV() { return bd + bh; }
        int beakU() { return 2 * (hw + hd); }
        int legU() { return beakU() + 2 * (bkw + bkd); }
        int wingV() { return headV() + hd + hh; }
        int tailU() { return 2 * (wd + 1); }
        boolean upright() { return bh > bd; }
    }

    public static final Shape SONGBIRD = new Shape(3, 3, 5, 3, 3, 3, 1, 1, 1, 3, 4, 2, 3, 2, 0f);
    /** Long chisel beak, short legs, long stiff tail. */
    public static final Shape WOODPECKER = new Shape(3, 3, 5, 3, 3, 3, 1, 1, 3, 3, 4, 2, 4, 1, 0f);
    /** Tall stocky body under a head wider than the body, tiny hooked beak, broad wings. */
    public static final Shape OWL = new Shape(5, 6, 4, 6, 5, 5, 1, 1, 1, 5, 4, 3, 3, 1, 2f);
    /** Long body, heavy two-pixel beak, long wings and a long tail, tall legs for walking. */
    public static final Shape RAVEN = new Shape(4, 4, 7, 4, 4, 4, 2, 1, 3, 4, 6, 3, 5, 3, 0f);

    private static final float LEVEL_FLIGHT = 1.15f;

    private final BirdKind kind;
    private final boolean upright;
    private final ModelPart root;
    private final ModelPart bird;
    private final ModelPart head;
    private final ModelPart beakLower;
    private final ModelPart wingLeft;
    private final ModelPart wingRight;
    private final ModelPart tail;
    private final ModelPart legLeft;
    private final ModelPart legRight;

    public BirdModel(ModelPart root, BirdKind kind) {
        this.kind = kind;
        this.upright = shape(kind).upright();
        this.root = root;
        this.bird = root.getChild("bird");
        this.head = bird.getChild("head");
        this.beakLower = head.getChild("beak_lower");
        this.wingLeft = bird.getChild("wing_left");
        this.wingRight = bird.getChild("wing_right");
        this.tail = bird.getChild("tail");
        this.legLeft = bird.getChild("leg_left");
        this.legRight = bird.getChild("leg_right");
    }

    public static Shape shape(BirdKind kind) {
        return switch (kind) {
            case WOODPECKER -> WOODPECKER;
            case OWL -> OWL;
            case RAVEN -> RAVEN;
            default -> SONGBIRD;
        };
    }

    public static LayerDefinition createLayer(Shape s) {
        MeshDefinition mesh = new MeshDefinition();
        float centreY = 24f - s.leg() - s.bh() / 2f;
        PartDefinition bird = mesh.getRoot().addOrReplaceChild("bird", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-s.bw() / 2f, -s.bh() / 2f, -s.bd() / 2f, s.bw(), s.bh(), s.bd()),
                PartPose.offset(0f, centreY, 0f));
        float headFront = -s.hd() + 1f;
        float beakTop = -s.hh() / 2f - s.bkh() / 2f + 0.5f;
        PartDefinition head = bird.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, s.headV())
                        .addBox(-s.hw() / 2f, -s.hh(), headFront, s.hw(), s.hh(), s.hd())
                        .texOffs(s.beakU(), s.headV())
                        .addBox(-s.bkw() / 2f, beakTop, headFront - s.bkd(), s.bkw(), s.bkh(), s.bkd()),
                PartPose.offset(0f, -s.bh() / 2f + 1f, -s.bd() / 2f + 1f + s.headBack()));
        head.addOrReplaceChild("beak_lower", CubeListBuilder.create().texOffs(s.beakU(), s.headV())
                        .addBox(-s.bkw() / 2f, -0.5f, -s.bkd(), s.bkw(), s.bkh(), s.bkd(), new CubeDeformation(-0.2f)),
                PartPose.offset(0f, beakTop + s.bkh(), headFront));
        float wingY = -s.bh() / 2f + 0.5f, wingZ = -s.wd() / 2f + 0.5f;
        bird.addOrReplaceChild("wing_left", CubeListBuilder.create().texOffs(0, s.wingV())
                .addBox(0f, 0f, 0f, 1, s.wh(), s.wd()), PartPose.offset(s.bw() / 2f, wingY, wingZ));
        bird.addOrReplaceChild("wing_right", CubeListBuilder.create().texOffs(0, s.wingV()).mirror()
                .addBox(-1f, 0f, 0f, 1, s.wh(), s.wd()), PartPose.offset(-s.bw() / 2f, wingY, wingZ));
        PartPose tailPose = s.upright()
                ? PartPose.offsetAndRotation(0f, s.bh() / 2f - 2f, s.bd() / 2f - 0.5f, 1.0f, 0f, 0f)
                : PartPose.offsetAndRotation(0f, -s.bh() / 2f + 0.5f, s.bd() / 2f - 0.5f, 0.2f, 0f, 0f);
        bird.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(s.tailU(), s.wingV())
                        .addBox(-s.tw() / 2f, 0f, 0f, s.tw(), 1, s.td()), tailPose);
        float legX = s.bw() >= 5 ? 1.5f : 1f;
        bird.addOrReplaceChild("leg_left", CubeListBuilder.create().texOffs(s.legU(), s.headV())
                .addBox(-0.5f, 0f, -0.5f, 1, s.leg(), 1), PartPose.offset(legX, s.bh() / 2f, 0.5f));
        bird.addOrReplaceChild("leg_right", CubeListBuilder.create().texOffs(s.legU(), s.headV())
                .addBox(-0.5f, 0f, -0.5f, 1, s.leg(), 1), PartPose.offset(-legX, s.bh() / 2f, 0.5f));
        return LayerDefinition.create(mesh, 32, 32);
    }

    @Override
    public ModelPart root() { return root; }

    @Override
    public void setupAnim(BirdEntity entity, float limbSwing, float limbSwingAmount, float age, float headYaw,
                          float headPitch) {
        pose(entity.birdState(), entity.isClinging(), entity.onGround(), limbSwing, limbSwingAmount, age, headYaw,
                headPitch, entity.getId());
    }

    /** The whole pose from plain values, so it can be rendered and checked without an entity. */
    public void pose(State state, boolean clinging, boolean onGround, float limbSwing, float limbSwingAmount,
                     float age, float headYaw, float headPitch, int id) {
        root.getAllParts().forEach(ModelPart::resetPose);
        boolean flying = !clinging && (state == State.FLYING || state == State.FLEEING || !onGround);
        head.yRot = headYaw * Mth.DEG_TO_RAD;
        head.xRot = headPitch * Mth.DEG_TO_RAD;
        if (flying) {
            // Wings swing through the horizontal; legs tuck back; the body levels out. Big birds beat slowly.
            float rate = kind == BirdKind.OWL ? 0.5f : kind == BirdKind.RAVEN ? 0.75f : 1.25f;
            float beat = Mth.sin(age * (state == State.FLEEING ? rate * 1.3f : rate));
            float spread = 1.45f + (kind == BirdKind.OWL ? 0.5f : 0.75f) * beat;
            wingLeft.zRot = -spread;
            wingRight.zRot = spread;
            bird.y += -0.6f * beat;
            if (upright) {
                bird.xRot = LEVEL_FLIGHT;
                head.xRot -= LEVEL_FLIGHT;
                head.z -= 1f;
                tail.xRot = 0.1f;
            } else {
                bird.xRot = 0.12f;
                tail.xRot = 0.05f;
            }
            legLeft.xRot = 1.2f;
            legRight.xRot = 1.2f;
            return;
        }
        // Folded wings rest slightly open at the tips; a slow breathing bob keeps the perched bird alive.
        wingLeft.zRot = -0.06f;
        wingRight.zRot = 0.06f;
        float breath = Mth.sin(age * 0.12f + id);
        bird.y += 0.12f * breath;
        if (clinging) {
            // Upright against the trunk, belly to the bark, leaning back a little from the feet, with the
            // stiff tail propped against the bark below.
            bird.xRot = -1.75f;
            bird.z -= 1.6f;
            tail.xRot = -0.5f;
            legLeft.xRot = 0.6f;
            legRight.xRot = 0.6f;
            head.xRot = 1.55f;
            if (state == State.DRUMMING) {
                // Hammering: the head whips back and strikes about eight times a second.
                float strike = Mth.abs(Mth.sin(age * 1.3f));
                head.xRot = 1.0f + 0.7f * strike;
                bird.xRot += 0.06f * strike;
            } else if (state == State.ROOSTING) {
                head.xRot = 1.9f;
                head.y += 0.5f;
            } else {
                int glance = Mth.floor(age / 40f) + id;
                head.zRot = ((glance * 31 % 3) - 1) * 0.35f;
            }
            return;
        }
        switch (state) {
            case SINGING -> {
                float trill = Mth.sin(age * 1.9f);
                if (kind == BirdKind.OWL) {
                    // Hooting: a slow forward bow with the throat pushed out, beak barely open.
                    float hoot = Mth.sin(age * 0.35f);
                    bird.xRot = 0.16f + 0.05f * hoot;
                    head.xRot += -0.1f;
                    beakLower.xRot = 0.2f + 0.1f * hoot;
                } else if (kind == BirdKind.RAVEN) {
                    // Cawing: leaning forward, neck stretched, beak wide, tail fanned down, wings shrugged.
                    float caw = Math.max(0f, Mth.sin(age * 0.5f));
                    bird.xRot = 0.22f;
                    head.xRot = -0.25f - 0.2f * caw;
                    beakLower.xRot = 0.25f + 0.45f * caw;
                    tail.xRot = 0.45f;
                    wingLeft.zRot = -0.12f - 0.15f * caw;
                    wingRight.zRot = 0.12f + 0.15f * caw;
                } else {
                    bird.xRot = -0.22f;
                    head.xRot = -0.55f + 0.05f * trill;
                    beakLower.xRot = 0.45f + 0.2f * trill;
                    tail.xRot = 0.05f + 0.06f * trill;
                }
            }
            case ROOSTING -> {
                // Fluffed up and sunk onto the feet, head drawn in.
                float sink = Math.min(1f, shape(kind).leg() - 0.5f);
                bird.y += sink;
                legLeft.y -= sink;
                legRight.y -= sink;
                bird.xRot = upright ? 0f : -0.1f;
                head.xRot = upright ? 0.12f : 0.25f;
                head.y += upright ? 0.9f : 0.6f;
                head.yRot = 0f;
            }
            case GROUND -> {
                float step = Mth.cos(limbSwing * 1.3f) * 0.9f * Math.min(1f, limbSwingAmount);
                legLeft.xRot = step;
                legRight.xRot = -step;
                // The walking bob: the head is thrust forward once per step.
                head.z += -0.6f * Math.abs(step);
                head.xRot += 0.15f * Math.abs(step);
                bird.xRot = 0.06f;
            }
            default -> {
                if (kind == BirdKind.OWL) {
                    // Still and upright; the head is steered by the look control only.
                    bird.xRot = 0f;
                } else {
                    // Quick, discrete head turns: a new glance every second and a half (a raven takes longer).
                    int glance = Mth.floor(age / (kind == BirdKind.RAVEN ? 50f : 30f)) + id;
                    head.yRot += ((glance * 31 % 5) - 2) * 0.22f;
                    bird.xRot = kind == BirdKind.RAVEN ? -0.06f : -0.12f;
                    tail.xRot += 0.08f * Math.max(0f, Mth.sin(age * 0.35f + id));
                }
            }
        }
    }
}
