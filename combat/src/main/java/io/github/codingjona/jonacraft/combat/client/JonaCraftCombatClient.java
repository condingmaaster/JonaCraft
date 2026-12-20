package io.github.codingjona.jonacraft.combat.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.codingjona.jonacraft.combat.JonaCraftCombat;
import io.github.codingjona.jonacraft.combat.logic.CombatMath;
import io.github.codingjona.jonacraft.combat.logic.KeyDefaults;
import io.github.codingjona.jonacraft.combat.logic.Move;
import io.github.codingjona.jonacraft.combat.logic.Reaction;
import io.github.codingjona.jonacraft.combat.logic.Reject;
import io.github.codingjona.jonacraft.combat.net.CombatPayloads;
import io.github.codingjona.jonacraft.combat.net.CombatPayloads.MoveRequest;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;

/** Client: key mappings, move requests, synced animation state and the stamina bar. */
public final class JonaCraftCombatClient implements ClientModInitializer {
    private static final String CATEGORY = "key.categories.jonacraft_combat";
    static KeyMapping dodge;
    static KeyMapping kick;
    static KeyMapping heavy;
    static KeyMapping grab;
    private static boolean heavyWasDown;
    private static float stamina = 100f;
    private static float staminaMax = 100f;
    private static int rejectFlash;
    private static Reject lastReject = Reject.OK;

    @Override
    public void onInitializeClient() {
        dodge = KeyBindingHelper.registerKeyBinding(new KeyMapping(KeyDefaults.DODGE_ID,
                InputConstants.Type.KEYSYM, KeyDefaults.DODGE, CATEGORY));
        kick = KeyBindingHelper.registerKeyBinding(new KeyMapping(KeyDefaults.KICK_ID,
                InputConstants.Type.KEYSYM, KeyDefaults.KICK, CATEGORY));
        heavy = KeyBindingHelper.registerKeyBinding(new KeyMapping(KeyDefaults.HEAVY_ID,
                InputConstants.Type.KEYSYM, KeyDefaults.HEAVY, CATEGORY));
        grab = KeyBindingHelper.registerKeyBinding(new KeyMapping(KeyDefaults.GRAB_ID,
                InputConstants.Type.KEYSYM, KeyDefaults.GRAB, CATEGORY));

        ClientPlayNetworking.registerGlobalReceiver(CombatPayloads.MoveState.TYPE, (payload, context) -> {
            if (context.client().level == null) {
                return;
            }
            Entity e = context.client().level.getEntity(payload.entityId());
            if (e != null) {
                ClientAnim.start(e, Move.byOrdinal(payload.move()), payload.total());
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(CombatPayloads.Stamina.TYPE, (payload, context) -> {
            stamina = payload.stamina();
            staminaMax = Math.max(1f, payload.max());
            Reject r = Reject.byOrdinal(payload.reject());
            if (r != Reject.OK) {
                lastReject = r;
                rejectFlash = 12;
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(CombatPayloads.ReactionState.TYPE, (payload, context) -> {
            if (context.client().level == null) {
                return;
            }
            Entity e = context.client().level.getEntity(payload.entityId());
            if (e != null) {
                ClientReactions.start(e, Reaction.byOrdinal(payload.reaction()), payload.ticks());
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientAnim.clear();
            ClientReactions.clear();
        });
        ClientTickEvents.END_CLIENT_TICK.register(JonaCraftCombatClient::tick);
        HudRenderCallback.EVENT.register((graphics, delta) -> renderHud(graphics));
    }

    private static boolean canSend() {
        return ClientPlayNetworking.canSend(MoveRequest.TYPE);
    }

    private static int targetHint(Minecraft mc) {
        return mc.hitResult instanceof EntityHitResult ehr ? ehr.getEntity().getId() : -1;
    }

    private static void tick(Minecraft mc) {
        ClientAnim.tick();
        ClientReactions.tick();
        if (rejectFlash > 0) {
            rejectFlash--;
        }
        if (mc.player == null || mc.screen != null || !canSend() || !JonaCraftCombat.config().enabled()) {
            while (dodge.consumeClick() || kick.consumeClick() || grab.consumeClick()) {
                // drop presses made while a screen was open
            }
            if (heavyWasDown && mc.player != null && canSend()) {
                ClientPlayNetworking.send(new MoveRequest(MoveRequest.HEAVY_RELEASE, (byte) 0, -1));
            }
            heavyWasDown = false;
            return;
        }
        while (dodge.consumeClick()) {
            int keys = 0;
            if (mc.options.keyUp.isDown()) keys |= CombatMath.FORWARD;
            if (mc.options.keyDown.isDown()) keys |= CombatMath.BACK;
            if (mc.options.keyLeft.isDown()) keys |= CombatMath.LEFT;
            if (mc.options.keyRight.isDown()) keys |= CombatMath.RIGHT;
            ClientPlayNetworking.send(new MoveRequest(MoveRequest.DODGE, (byte) keys, -1));
        }
        while (kick.consumeClick()) {
            ClientPlayNetworking.send(new MoveRequest(MoveRequest.KICK, (byte) 0, targetHint(mc)));
        }
        while (grab.consumeClick()) {
            ClientPlayNetworking.send(new MoveRequest(MoveRequest.GRAB, (byte) 0, targetHint(mc)));
        }
        boolean down = heavy.isDown();
        if (down != heavyWasDown) {
            ClientPlayNetworking.send(new MoveRequest(down ? MoveRequest.HEAVY_START : MoveRequest.HEAVY_RELEASE,
                    (byte) 0, targetHint(mc)));
            heavyWasDown = down;
        }
    }

    /** Small, unobtrusive bar under the crosshair; hidden while full and nothing was refused. */
    private static void renderHud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || !JonaCraftCombat.config().hud() || !canSend()) {
            return;
        }
        if (stamina >= staminaMax && rejectFlash == 0) {
            return;
        }
        int w = 40;
        int x = g.guiWidth() / 2 - w / 2;
        int y = g.guiHeight() / 2 + 10;
        int filled = Math.round(w * Math.max(0f, Math.min(1f, stamina / staminaMax)));
        g.fill(x - 1, y - 1, x + w + 1, y + 3, 0x80000000);
        int color = rejectFlash > 0 && lastReject == Reject.NO_STAMINA ? 0xE0D04040
                : stamina < 25 ? 0xE0E0A030 : 0xE070C8E0;
        g.fill(x, y, x + filled, y + 2, color);
    }
}
