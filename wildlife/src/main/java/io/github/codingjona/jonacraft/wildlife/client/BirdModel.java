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
    private static final int CLOCK_WRAP = 24000;
    /** Time in state used when no transition is known: long settled. */
    private static final float SETTLED = 1000f;
    private static final float TAKEOFF_TICKS = 6f;
    private static final float LANDING_TICKS = 8f;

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
        float partial = age - Mth.floor(age);
        // Idle events run on the shared world clock, not the per-client tick count, so every viewer sees the
        // same glance, stretch or peck at the same moment.
        float clock = (float) Math.floorMod(entity.level().getGameTime(), (long) CLOCK_WRAP) + partial;
        pose(entity.birdState(), entity.isClinging(), entity.onGround(), limbSwing, limbSwingAmount, age, headYaw,
                headPitch, entity.getId(), entity.previousShownState(), entity.ticksInShownState(partial), clock);
    }

    /** The whole pose from plain values, so it can be rendered and checked without an entity. */
    public void pose(State state, boolean clinging, boolean onGround, float limbSwing, float limbSwingAmount,
                     float age, float headYaw, float headPitch, int id) {
        pose(state, clinging, onGround, limbSwing, limbSwingAmount, age, headYaw, headPitch, id, state, SETTLED, age);
    }

    /**
     * The pose with transition timing: {@code previous} is the state before the current one and
     * {@code sinceChange} the ticks spent in the current one (take-off crouch, landing flare, caw rhythm);
     * {@code clock} drives idle events (glances, wing stretch, tail fan, pecks).
     */
    public void pose(State state, boolean clinging, boolean onGround, float limbSwing, float limbSwingAmount,
                     float age, float headYaw, float headPitch, int id, State previous, float sinceChange,
                     float clock) {
        root.getAllParts().forEach(ModelPart::resetPose);
        tail.xScale = 1f;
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
            if (!clinging && kind != BirdKind.WOODPECKER && settled(previous) && (state == State.FLYING || state == State.FLEEING)
                    && sinceChange < TAKEOFF_TICKS) {
                takeOff(sinceChange / TAKEOFF_TICKS);
            }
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
                    caw(sinceChange);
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
            case GROUND -> hop(limbSwing, limbSwingAmount, clock, id);
            default -> {
                if (kind == BirdKind.OWL) {
                    // Still and upright; the head is steered by the look control, with a slow curious tilt now
                    // and then.
                    bird.xRot = 0f;
                    head.zRot = 0.3f * pulse(clock, id * 53L, 160, 40);
                } else {
                    perchedIdle(clock, id);
                }
            }
        }
        if (kind != BirdKind.WOODPECKER && settled(state) && (previous == State.FLYING || previous == State.FLEEING) && sinceChange < LANDING_TICKS) {
            flare(1f - sinceChange / LANDING_TICKS);
        }
    }

    private static boolean settled(State state) {
        return state == State.PERCHED || state == State.SINGING || state == State.ROOSTING || state == State.GROUND;
    }

    /**
     * Glances and small shifts of a perched bird: a new head direction every second or so, turned to quickly
     * (the raven also tilts its head and turns more often), a weight shift from foot to foot, a tail flick,
     * and for the raven an occasional wing flick, a slow wing stretch and a tail fan.
     */
    private void perchedIdle(float clock, int id) {
        boolean raven = kind == BirdKind.RAVEN;
        float period = raven ? 22f : 30f;
        float slot = (clock + id * 7f) / period;
        int glance = Mth.floor(slot);
        float into = (slot - glance) * period;
        float turn = Math.min(1f, into / 3f);
        float from = glanceYaw(glance - 1, raven), to = glanceYaw(glance, raven);
        head.yRot += from + (to - from) * turn;
        if (raven) {
            // Every third glance comes with the inquisitive sideways tilt; every fifth with a quick nod.
            head.zRot = (Math.floorMod(glance * 7 + id, 3) == 0 ? 0.38f : 0f) * (glance % 2 == 0 ? 1f : -1f) * turn;
            if (Math.floorMod(glance * 11 + id, 5) == 0) head.xRot += 0.35f * Mth.sin(Math.min(1f, into / 6f) * Mth.PI);
        }
        bird.xRot = raven ? -0.06f : -0.12f;
        bird.zRot = 0.04f * Mth.sin(clock * 0.05f + id);
        tail.xRot += 0.08f * Math.max(0f, Mth.sin(clock * 0.35f + id));
        if (!raven) return;
        // Wing flick: both wings lift briefly.
        float flick = pulse(clock, id * 31L, 90, 5);
        wingLeft.zRot -= 0.35f * flick;
        wingRight.zRot += 0.35f * flick;
        // Wing stretch: one wing (alternating) slowly stretched down and back, the tail fanned with it.
        float stretch = pulse(clock, id * 17L, 260, 34);
        if (stretch > 0f) {
            boolean left = Math.floorMod(Mth.floor((clock + id * 17L) / 260f), 2) == 0;
            ModelPart wing = left ? wingLeft : wingRight;
            wing.zRot += (left ? -1f : 1f) * 0.85f * stretch;
            wing.xRot += 0.55f * stretch;
            (left ? legLeft : legRight).xRot += 0.5f * stretch;
            bird.zRot += (left ? 0.08f : -0.08f) * stretch;
        }
        float fan = Math.max(stretch, pulse(clock, id * 13L, 150, 20));
        tail.xScale = 1f + 0.6f * fan;
        tail.xRot += 0.18f * fan;
    }

    private static float glanceYaw(int glance, boolean raven) {
        return ((Math.floorMod(glance * 31, 5)) - 2) * (raven ? 0.3f : 0.22f);
    }

    /** 0..1..0 over {@code length} ticks once every {@code period} ticks, phase-shifted per individual. */
    private static float pulse(float clock, long shift, int period, int length) {
        float t = (float) Math.floorMod((long) Mth.floor(clock) + shift, (long) period) + (clock - Mth.floor(clock));
        return t >= length ? 0f : Mth.sin(t / length * Mth.PI);
    }

    /**
     * Two-footed hop on the ground: the body bobs once per hop, driven by the distance actually walked, so a
     * bird that stands still stands still; feet push off together, wings and tail flick at the top. Standing,
     * the bird pecks at the ground now and then.
     */
    private void hop(float limbSwing, float limbSwingAmount, float clock, int id) {
        float moving = Math.min(1f, limbSwingAmount * 2.5f);
        float phase = limbSwing * (kind == BirdKind.RAVEN ? 1.2f : 1.8f);
        float air = Mth.abs(Mth.sin(phase));
        float lift = (kind == BirdKind.RAVEN ? 1.6f : 1.1f) * air * moving;
        float crouch = (1f - air) * moving;
        bird.y += -lift + 0.45f * crouch;
        bird.xRot = 0.08f + 0.14f * crouch - 0.08f * air * moving;
        legLeft.xRot = 0.55f * air * moving;
        legRight.xRot = 0.55f * air * moving;
        wingLeft.zRot -= 0.22f * air * moving;
        wingRight.zRot += 0.22f * air * moving;
        tail.xRot -= 0.25f * crouch;
        head.xRot -= 0.12f * air * moving;
        // Pecking while standing, fading out when the bird moves.
        float peck = pulse(clock, id * 41L, kind == BirdKind.RAVEN ? 70 : 45, 10) * (1f - moving);
        head.xRot += 1.0f * peck;
        head.z -= 0.8f * peck;
        bird.xRot += 0.25f * peck;
        if (peck == 0f) head.yRot += glanceYaw(Mth.floor((clock + id * 7f) / 20f), kind == BirdKind.RAVEN);
    }

    /** The raven's caw: leaning forward, head forward and down, neck stretched, beak wide, wings out. */
    private void caw(float sinceChange) {
        float caw = Math.max(0f, Mth.sin(sinceChange * 0.55f));
        bird.xRot = 0.32f + 0.06f * caw;
        head.z -= 0.6f + 0.8f * caw;
        head.y += 0.3f + 0.4f * caw;
        head.xRot = 0.08f + 0.18f * caw;
        beakLower.xRot = 0.3f + 0.55f * caw;
        tail.xRot = -0.3f - 0.1f * caw;
        tail.xScale = 1.25f;
        wingLeft.zRot = -0.22f - 0.25f * caw;
        wingRight.zRot = 0.22f + 0.25f * caw;
    }

    /**
     * Take-off, {@code t} from 0 to 1: first a short crouch, then the spring with the wings raised high and
     * the legs pushing down, blending into the normal wingbeat.
     */
    private void takeOff(float t) {
        if (t < 0.35f) {
            float c = Mth.sin(t / 0.35f * Mth.HALF_PI);
            bird.y += 1.0f * c;
            bird.xRot = (upright ? 0.4f : 0.3f) * c + (1f - c) * bird.xRot;
            wingLeft.zRot = -0.5f * c;
            wingRight.zRot = 0.5f * c;
            legLeft.xRot = 0.2f;
            legRight.xRot = 0.2f;
            tail.xRot = -0.3f * c;
            return;
        }
        float k = 1f - (t - 0.35f) / 0.65f;
        wingLeft.zRot = wingLeft.zRot * (1f - k) - 2.6f * k;
        wingRight.zRot = wingRight.zRot * (1f - k) + 2.6f * k;
        bird.xRot -= 0.45f * k;
        legLeft.xRot = legLeft.xRot * (1f - k) - 0.3f * k;
        legRight.xRot = legRight.xRot * (1f - k) - 0.3f * k;
        tail.xRot += 0.35f * k;
    }

    /** Landing flare, {@code k} from 1 at touchdown to 0: wings spread and raised, body back, tail fanned down. */
    private void flare(float k) {
        wingLeft.zRot = wingLeft.zRot * (1f - k) - 2.1f * k;
        wingRight.zRot = wingRight.zRot * (1f - k) + 2.1f * k;
        wingLeft.xRot -= 0.3f * k;
        wingRight.xRot -= 0.3f * k;
        bird.xRot -= 0.4f * k;
        tail.xRot += 0.55f * k;
        tail.xScale = Math.max(tail.xScale, 1f + 0.5f * k);
        legLeft.xRot -= 0.5f * k;
        legRight.xRot -= 0.5f * k;
    }
}
