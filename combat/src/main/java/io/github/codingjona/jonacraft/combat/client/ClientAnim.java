package io.github.codingjona.jonacraft.combat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.codingjona.jonacraft.combat.JonaCraftCombat;
import io.github.codingjona.jonacraft.combat.logic.Move;
import io.github.codingjona.jonacraft.combat.logic.PoseLibrary;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Client-side move playback: synced move per entity id, sampled into model rotations and first-person offsets. */
public final class ClientAnim {
    /** start = entity age (tickCount) when the state arrived; total 0 = charging pose. */
    record Playing(Move move, float start, int total) {}

    private static final Map<Integer, Playing> PLAYING = new HashMap<>();

    private ClientAnim() {}

    static void start(Entity e, Move move, int total) {
        if (move == Move.NONE || !PoseLibrary.has(move)) {
            PLAYING.remove(e.getId());
            return;
        }
        PLAYING.put(e.getId(), new Playing(move, e.tickCount, total));
    }

    static void clear() {
        PLAYING.clear();
    }

    /** Current pose offsets for this entity at {@code age} (tickCount + partial tick), or null. */
    static float[] poseFor(Entity e, float age) {
        Playing p = PLAYING.get(e.getId());
        if (p == null) {
            return null;
        }
        float elapsed = age - p.start;
        if (p.total <= 0) {
            return PoseLibrary.sampleCharge(elapsed);
        }
        if (elapsed >= p.total || elapsed < -1) {
            PLAYING.remove(e.getId());
            return null;
        }
        return PoseLibrary.sample(p.move, Math.max(0f, elapsed) / p.total);
    }

    /** Called at the tail of HumanoidModel.setupAnim (third person, every humanoid model). */
    public static void applyThirdPerson(HumanoidModel<?> model, Entity entity, float ageInTicks) {
        if (!(entity instanceof Player) || !JonaCraftCombat.config().animThirdPerson()) {
            return;
        }
        float[] p = poseFor(entity, ageInTicks);
        if (p == null) {
            return;
        }
        model.body.xRot += p[PoseLibrary.BODY_X];
        float twist = p[PoseLibrary.BODY_Y];
        if (twist != 0f) {
            // same shoulder placement rule vanilla uses in HumanoidModel.setupAttackAnimation
            model.body.yRot += twist;
            float yaw = model.body.yRot;
            model.rightArm.z = (float) Math.sin(yaw) * 5f;
            model.rightArm.x = (float) -Math.cos(yaw) * 5f;
            model.leftArm.z = (float) -Math.sin(yaw) * 5f;
            model.leftArm.x = (float) Math.cos(yaw) * 5f;
            model.rightArm.yRot += twist;
            model.leftArm.yRot += twist;
        }
        model.rightArm.xRot += p[PoseLibrary.R_ARM_X];
        model.rightArm.yRot += p[PoseLibrary.R_ARM_Y];
        model.rightArm.zRot += p[PoseLibrary.R_ARM_Z];
        model.leftArm.xRot += p[PoseLibrary.L_ARM_X];
        model.leftArm.yRot += p[PoseLibrary.L_ARM_Y];
        model.leftArm.zRot += p[PoseLibrary.L_ARM_Z];
        model.rightLeg.xRot += p[PoseLibrary.R_LEG_X];
        model.rightLeg.zRot += p[PoseLibrary.R_LEG_Z];
        model.leftLeg.xRot += p[PoseLibrary.L_LEG_X];
        model.leftLeg.zRot += p[PoseLibrary.L_LEG_Z];
    }

    /** Called right after the first pushPose of ItemInHandRenderer.renderArmWithItem (first person, main hand). */
    public static void applyFirstPerson(Player player, boolean mainHand, float partialTick, PoseStack pose) {
        if (!mainHand || !JonaCraftCombat.config().animFirstPerson()) {
            return;
        }
        float[] p = poseFor(player, player.tickCount + partialTick);
        if (p == null) {
            return;
        }
        pose.translate(p[PoseLibrary.FP_X], p[PoseLibrary.FP_Y], p[PoseLibrary.FP_Z]);
        pose.mulPose(Axis.XP.rotation(p[PoseLibrary.FP_ROT_X]));
        pose.mulPose(Axis.YP.rotation(p[PoseLibrary.FP_ROT_Y]));
    }
}
