package io.github.codingjona.jonacraft.combat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.codingjona.jonacraft.combat.logic.Reaction;
import io.github.codingjona.jonacraft.combat.logic.Reject;
import io.github.codingjona.jonacraft.combat.net.CombatPayloads.MoveRequest;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /jonacraft_combat test <move> <target>} (permission 2): runs the real server request handler with a
 * Fabric {@link FakePlayer} as actor, placed 1.6 blocks west of the target and facing it, and logs the effect
 * a few ticks later. Exercises: request validation, state machine, target selection (cone, reach, line of
 * sight), damage, knockback, stagger, grab/throw landing. Not exercised: client input, network transport,
 * animations, a real fight (the fake actor is not ticked by vanilla, so its attack strength stays 0).
 */
final class CombatDebug {
    private record Task(long at, Runnable run) {}

    private static final List<Task> TASKS = new ArrayList<>();

    private CombatDebug() {}

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("jonacraft_combat").requires(s -> s.hasPermission(2))
                .then(Commands.literal("test")
                        .then(Commands.argument("move", StringArgumentType.word())
                                .then(Commands.argument("target", EntityArgument.entity())
                                        .executes(CombatDebug::test)))));
    }

    static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        List<Task> due = new ArrayList<>();
        for (Iterator<Task> it = TASKS.iterator(); it.hasNext();) {
            Task t = it.next();
            if (t.at <= now) {
                due.add(t);
                it.remove();
            }
        }
        due.forEach(t -> t.run.run());
    }

    private static void later(long at, Runnable r) {
        TASKS.add(new Task(at, r));
    }

    private static void say(CommandSourceStack src, String msg) {
        JonaCraftCombat.LOG.info("[jonacraft_combat] TEST {}", msg);
        src.sendSuccess(() -> Component.literal(msg), false);
    }

    private static String fmt(Vec3 v) {
        return String.format(Locale.ROOT, "(%.2f, %.2f, %.2f)", v.x, v.y, v.z);
    }

    private static String probe(LivingEntity t) {
        return String.format(Locale.ROOT, "pos=%s vel=%s health=%.1f slowness=%s staggered=%s onGround=%s yaw=%.1f | %s",
                fmt(t.position()), fmt(t.getDeltaMovement()), t.getHealth(), t.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                CombatServer.staggered(t, t.level().getGameTime()), t.onGround(), t.getYRot(),
                Reactions.describe(t, t.level().getGameTime()));
    }

    private static int test(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        String move = StringArgumentType.getString(ctx, "move").toLowerCase(Locale.ROOT);
        Entity e = EntityArgument.getEntity(ctx, "target");
        if (!(e instanceof LivingEntity target) || !(e.level() instanceof ServerLevel level)) {
            say(src, "target must be a living entity");
            return 0;
        }
        FakePlayer fake = FakePlayer.get(level);
        Vec3 at = target.position().add(-1.6, 0, 0);
        double dy = target.getY(0.5) - (at.y + fake.getEyeHeight());
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, 1.6));
        fake.moveTo(at.x, at.y, at.z, -90f, pitch);
        fake.setYHeadRot(-90f);
        fake.setItemInHand(InteractionHand.MAIN_HAND, move.equals("kick") || move.equals("heavy")
                ? new ItemStack(move.equals("kick") ? Items.STICK : Items.IRON_SWORD) : ItemStack.EMPTY);
        CombatServer.debugRegister(fake);
        long now = level.getGameTime();
        int id = target.getId();
        say(src, "actor=FakePlayer at " + fmt(fake.position()) + " yaw=-90 pitch=" + String.format(Locale.ROOT, "%.1f", pitch)
                + " main hand=" + fake.getMainHandItem().getItem() + " stamina=" + CombatServer.stateOf(fake).stamina());
        say(src, move + " BEFORE " + target.getType().getDescriptionId() + " " + probe(target));
        switch (move) {
            case "kick", "roundhouse" -> {
                Reject r = CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id));
                say(src, move + " request -> " + r + " move=" + CombatServer.stateOf(fake).move()
                        + " stamina=" + CombatServer.stateOf(fake).stamina()
                        + " wildlife bridge calls=" + CombatServer.wildlife.calls());
                later(now + 8, () -> say(src, move + " AFTER(+8) " + probe(target)));
                later(now + 25, () -> {
                    say(src, move + " AFTER(+25) " + probe(target));
                    CombatServer.debugRemove(fake);
                });
            }
            case "throw", "takedown" -> {
                Reject r = CombatServer.handle(fake, new MoveRequest(MoveRequest.GRAB, (byte) 0, id));
                say(src, "grab request -> " + r);
                later(now + 6, () -> {
                    say(src, move + " HELD(+6) " + probe(target));
                    Reject r2 = CombatServer.handle(fake, new MoveRequest(
                            move.equals("throw") ? MoveRequest.GRAB : MoveRequest.KICK, (byte) 0, id));
                    say(src, move + " request -> " + r2 + " move=" + CombatServer.stateOf(fake).move());
                });
                later(now + 12, () -> say(src, move + " AIRBORNE(+12) " + probe(target)));
                later(now + 50, () -> {
                    say(src, move + " AFTER(+50) " + probe(target));
                    CombatServer.debugRemove(fake);
                });
            }
            case "reject" -> {
                Reject a = CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id));
                Reject b = CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id));
                Reject c = CombatServer.handle(fake, new MoveRequest(MoveRequest.DODGE, (byte) 1, -1));
                say(src, "reject: first kick -> " + a + ", second kick same tick -> " + b + ", dodge during kick -> " + c);
                later(now + 60, () -> {
                    CombatServer.stateOf(fake).debugSetStamina(5f, level.getGameTime());
                    float before = CombatServer.stateOf(fake).stamina();
                    Reject d = CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id));
                    Reject f = CombatServer.handle(fake, new MoveRequest(MoveRequest.DODGE, (byte) 0, -1));
                    say(src, "reject: stamina " + before + " -> kick " + d + ", dodge " + f + ", stamina after "
                            + CombatServer.stateOf(fake).stamina() + " phase " + CombatServer.stateOf(fake).phase(level.getGameTime()));
                    CombatServer.debugRemove(fake);
                });
            }
            case "dodge" -> {
                Reject r = CombatServer.handle(fake, new MoveRequest(MoveRequest.DODGE, (byte) 4, -1));
                var src2 = level.damageSources().mobAttack(target);
                say(src, "dodge request -> " + r + " velocity " + fmt(fake.getDeltaMovement())
                        + " | allowDamage(mob attack) now=" + CombatServer.allowDamage(fake, src2, 3f));
                for (int k = 1; k <= 6; k++) {
                    final int kk = k;
                    later(now + k, () -> say(src, "dodge +" + kk + " allowDamage(mob attack)="
                            + CombatServer.allowDamage(fake, src2, 3f) + " allowDamage(fall)="
                            + CombatServer.allowDamage(fake, level.damageSources().fall(), 3f)));
                }
                later(now + 7, () -> CombatServer.debugRemove(fake));
            }
            case "heavy" -> {
                Reject r = CombatServer.handle(fake, new MoveRequest(MoveRequest.HEAVY_START, (byte) 0, id));
                say(src, "heavy charge -> " + r);
                later(now + 20, () -> {
                    Reject r2 = CombatServer.handle(fake, new MoveRequest(MoveRequest.HEAVY_RELEASE, (byte) 0, id));
                    say(src, "heavy release after 20 ticks -> " + r2 + " (fake actor is never ticked: attack strength "
                            + fake.getAttackStrengthScale(0.5f) + ")");
                    say(src, "heavy AFTER " + probe(target));
                    CombatServer.debugRemove(fake);
                });
            }
            case "stumble", "stun", "knockdown" -> {
                // no actor needed: applies the reaction directly and shows the flags, navigation and the restore
                CombatServer.debugRemove(fake);
                Reaction r = Reaction.byId(move);
                int ticks = CombatServer.catalog.reactionTicks(r);
                var outcome = Reactions.apply(target, r, ticks, now);
                say(src, move + " applied for " + ticks + " ticks -> " + outcome + " " + probe(target));
                later(now + 2, () -> say(src, move + " +2 " + probe(target)));
                later(now + ticks / 2, () -> say(src, move + " +" + ticks / 2 + " " + probe(target)));
                later(now + ticks + 2, () -> say(src, move + " AFTER(+" + (ticks + 2) + ") " + probe(target)));
            }
            case "stagger" -> {
                // no actor needed: applies a 60-tick stagger directly (explosion / wildlife bridge checks)
                CombatServer.debugRemove(fake);
                CombatServer.stagger(target, 60, now);
                say(src, "stagger applied, wildlife bridge " + (CombatServer.wildlife.enabled() ? "on" : "off")
                        + " calls=" + CombatServer.wildlife.calls() + " " + probe(target));
            }
            default -> {
                say(src, "unknown move '" + move + "' (kick, roundhouse, throw, takedown, reject, dodge, heavy, stagger, stumble, stun, knockdown)");
                CombatServer.debugRemove(fake);
                return 0;
            }
        }
        return 1;
    }
}
