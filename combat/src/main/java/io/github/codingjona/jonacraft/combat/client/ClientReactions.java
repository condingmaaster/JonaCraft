package io.github.codingjona.jonacraft.combat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.codingjona.jonacraft.combat.JonaCraftCombat;
import io.github.codingjona.jonacraft.combat.logic.Reaction;
import io.github.codingjona.jonacraft.combat.logic.ReactionPlayback;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Client-side mob reactions: synced state per entity id, applied as a pose-stack rotation in the renderer. */
public final class ClientReactions {
    private static final ReactionPlayback PLAYBACK = new ReactionPlayback();
    private static long clientTicks;
    private static int received;

    private ClientReactions() {}

    static void start(Entity e, Reaction reaction, int ticks) {
        received++;
        PLAYBACK.start(e.getId(), reaction, ticks, e.tickCount, clientTicks);
    }

    static void clear() {
        PLAYBACK.clear();
    }

    /** Once per client tick: hard expiry of every entry. */
    static void tick() {
        PLAYBACK.prune(++clientTicks);
    }

    /** Messages received since the game started (for the debug overlay of a later slice, and tests). */
    static int received() {
        return received;
    }

    /**
     * Called at the end of {@code LivingEntityRenderer.setupRotations}, where the pose stack origin is at the mob's
     * feet and the stack is rotated to the body yaw. In that frame +Z points behind the mob, so a positive rotation
     * about X tips the head backwards (the mob falls on its back); a rotation about Z rolls it sideways.
     */
    public static void applyRotations(LivingEntity entity, PoseStack pose, float ageInTicks) {
        if (PLAYBACK.size() == 0 || entity.deathTime > 0 || !JonaCraftCombat.config().animReactions()) {
            return;
        }
        ReactionPlayback.Pose p = PLAYBACK.poseAt(entity.getId(), ageInTicks);
        if (p == null) {
            return;
        }
        if (p.downDegrees() != 0f) {
            pose.mulPose(Axis.XP.rotationDegrees(p.downDegrees()));
        }
        if (p.rollDegrees() != 0f) {
            pose.mulPose(Axis.ZP.rotationDegrees(p.rollDegrees()));
        }
    }
}
