package io.github.codingjona.jonacraft.combat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.codingjona.jonacraft.combat.logic.MoveCatalog;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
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

    private static java.util.Properties propsOf(String key, String value) {
        java.util.Properties p = new java.util.Properties();
        p.setProperty(key, value);
        return p;
    }

    private static String armor(LivingEntity t) {
        return String.format(Locale.ROOT, "%.1f", t.getAttributeValue(Attributes.ARMOR));
    }

    /** Turns the target to look at the fake actor (so a turn-away is measurable); returns its yaw before the move. */
    private static float faceActor(LivingEntity target, FakePlayer fake) {
        double dx = fake.getX() - target.getX();
        double dz = fake.getZ() - target.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        target.setYRot(yaw);
        target.yRotO = yaw;
        target.setYBodyRot(yaw);
        target.setYHeadRot(yaw);
        return yaw;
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
        say(src, move + " BEFORE " + target.getType().getDescriptionId() + " protectedTarget="
                + CombatServer.protectedTarget(target) + " " + probe(target));
        switch (move) {
            case "kick", "roundhouse" -> {
                float yawBefore = faceActor(target, fake);
                Vec3 posBefore = target.position();
                Reject r = CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id));
                say(src, move + " request -> " + r + " move=" + CombatServer.stateOf(fake).move()
                        + " stamina=" + CombatServer.stateOf(fake).stamina()
                        + " wildlife bridge calls=" + CombatServer.wildlife.calls());
                double[] maxSpeed = {0};
                for (int k = 1; k <= 14; k++) {
                    final int kk = k;
                    later(now + k, () -> {
                        Vec3 v = target.getDeltaMovement();
                        maxSpeed[0] = Math.max(maxSpeed[0], Math.hypot(v.x, v.z));
                        if (kk == 3 || kk == 6) {
                            say(src, move + " +" + kk + " " + probe(target));
                        }
                    });
                }
                later(now + 14, () -> say(src, move + " CHECK hspeed max over 14 ticks=" + String.format(Locale.ROOT, "%.3f", maxSpeed[0])
                        + " blocks/tick, yaw change=" + String.format(Locale.ROOT, "%.1f",
                        Math.abs(net.minecraft.util.Mth.wrapDegrees(target.getYRot() - yawBefore))) + " degrees, moved "
                        + String.format(Locale.ROOT, "%.2f", target.position().subtract(posBefore).horizontalDistance()) + " blocks"));
                later(now + 30, () -> {
                    say(src, move + " AFTER(+30) " + probe(target));
                    CombatServer.debugRemove(fake);
                });
            }
            case "throw", "takedown", "throwceiling", "throwpane", "throwledge", "throwledge3", "throwlava", "throwwater" -> {
                List<Runnable> restore = new ArrayList<>();
                if (move.equals("throwpane")) {
                    // a thin pane wall across the flight path; only 1 of the 6 sample points is used so a sample
                    // cannot hit it: the swept check has to
                    CombatServer.configure(CombatServer.config, MoveCatalog.parse(MoveCatalog.bundledDefaults(),
                            propsOf("move.throw.x_samples", "1")));
                    int bx = (int) Math.floor(fake.getX() - 0.9);
                    for (int z = target.blockPosition().getZ() - 3; z <= target.blockPosition().getZ() + 3; z++) {
                        for (int y = target.blockPosition().getY(); y <= target.blockPosition().getY() + 2; y++) {
                            net.minecraft.core.BlockPos bp = new net.minecraft.core.BlockPos(bx, y, z);
                            var old = level.getBlockState(bp);
                            level.setBlock(bp, net.minecraft.world.level.block.Blocks.GLASS_PANE.defaultBlockState(), 3);
                            restore.add(() -> level.setBlock(bp, old, 3));
                        }
                    }
                    restore.add(() -> CombatServer.configure(CombatServer.config, MoveCatalog.parse(MoveCatalog.bundledDefaults(), null)));
                    say(src, "glass pane wall placed at x=" + bx + ", only 1 arc sample point");
                }
                if (move.equals("throwlava") || move.equals("throwwater")) {
                    // the floor behind the actor (where the arc lands, 2 blocks behind it) becomes lava or water
                    var fluid = move.equals("throwlava") ? net.minecraft.world.level.block.Blocks.LAVA : net.minecraft.world.level.block.Blocks.WATER;
                    int fy = target.blockPosition().getY() - 1;
                    for (int x = (int) Math.floor(fake.getX()) - 5; x <= (int) Math.floor(fake.getX()); x++) {
                        for (int z = target.blockPosition().getZ() - 3; z <= target.blockPosition().getZ() + 3; z++) {
                            net.minecraft.core.BlockPos bp = new net.minecraft.core.BlockPos(x, fy, z);
                            var old = level.getBlockState(bp);
                            level.setBlock(bp, fluid.defaultBlockState(), 3);
                            restore.add(() -> level.setBlock(bp, old, 3));
                        }
                    }
                    say(src, move + ": the floor at y=" + fy + " from x=" + ((int) Math.floor(fake.getX()) - 5) + " to x="
                            + (int) Math.floor(fake.getX()) + " is now " + (move.equals("throwlava") ? "lava" : "water"));
                }
                if (move.equals("throwledge") || move.equals("throwledge3")) {
                    // a platform under the actor and the target: behind it the ground is 4 (or 3) blocks lower
                    int top = target.blockPosition().getY() + (move.equals("throwledge3") ? 3 : 4);
                    for (int x = (int) Math.floor(fake.getX()); x <= target.blockPosition().getX() + 5; x++) {
                        for (int z = target.blockPosition().getZ() - 3; z <= target.blockPosition().getZ() + 3; z++) {
                            for (int y = target.blockPosition().getY(); y < top; y++) {
                                net.minecraft.core.BlockPos bp = new net.minecraft.core.BlockPos(x, y, z);
                                var old = level.getBlockState(bp);
                                level.setBlock(bp, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
                                restore.add(() -> level.setBlock(bp, old, 3));
                            }
                        }
                    }
                    target.teleportTo(target.getX(), top, target.getZ());
                    fake.moveTo(target.getX() - 1.6, top, target.getZ(), -90f, 0f);
                    say(src, "platform built, actor and target now stand at y=" + top + ", the ground behind is "
                            + (move.equals("throwledge3") ? 3 : 4) + " blocks lower");
                }
                if (move.equals("throwceiling")) {
                    // a ceiling two blocks above the floor over the whole area: the arc cannot fly
                    int y = target.blockPosition().getY() + 2;
                    for (int x = target.blockPosition().getX() - 6; x <= target.blockPosition().getX() + 6; x++) {
                        for (int z = target.blockPosition().getZ() - 4; z <= target.blockPosition().getZ() + 4; z++) {
                            net.minecraft.core.BlockPos bp = new net.minecraft.core.BlockPos(x, y, z);
                            var old = level.getBlockState(bp);
                            level.setBlock(bp, net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState(), 3);
                            restore.add(() -> level.setBlock(bp, old, 3));
                        }
                    }
                    say(src, "ceiling of barriers placed at y=" + y);
                }
                Vec3 actorPos = fake.position();
                Vec3 facing = fake.getLookAngle();
                double fx = facing.x;
                double fz = facing.z;
                double flen = Math.hypot(fx, fz);
                faceActor(target, fake);
                Reject r = CombatServer.handle(fake, new MoveRequest(MoveRequest.GRAB, (byte) 0, id));
                say(src, "grab request -> " + r);
                for (int k : new int[] {3, 5}) {
                    later(now + k, () -> say(src, move + " HELD(+" + k + ") " + probe(target)));
                }
                later(now + 6, () -> {
                    Reject r2 = CombatServer.handle(fake, new MoveRequest(
                            move.equals("takedown") ? MoveRequest.KICK : MoveRequest.GRAB, (byte) 0, id));
                    say(src, move + " request -> " + r2 + " move=" + CombatServer.stateOf(fake).move());
                });
                later(now + 8, () -> say(src, move + " HOISTED(+8) " + probe(target)));
                later(now + 12, () -> say(src, move + " AIRBORNE(+12) " + probe(target) + " | " + CombatServer.lastThrow));
                later(now + 45, () -> {
                    Vec3 rel = target.position().subtract(actorPos);
                    double dot = (rel.x * fx + rel.z * fz) / flen;
                    say(src, move + " AFTER(+45) " + probe(target));
                    say(src, move + " CHECK " + CombatServer.lastThrow + " | landed at " + fmt(target.position())
                            + " relative to the player " + fmt(rel) + " dot with facing=" + String.format(Locale.ROOT, "%.2f", dot)
                            + " (negative = behind) arcs=" + CombatServer.arcThrows + " slams=" + CombatServer.slams
                            + " fallDamageCancelled=" + CombatServer.fallCancelled);
                });
                later(now + 70, () -> {
                    say(src, move + " AFTER(+70) " + probe(target));
                    restore.forEach(Runnable::run);
                    CombatServer.debugRemove(fake);
                });
            }
            case "immunity" -> {
                // knockdown of 10 ticks, then a new stun / knockdown / stumble inside and after the 40 immunity ticks
                CombatServer.debugRemove(fake);
                Reactions.apply(target, Reaction.KNOCKDOWN, 10, now);
                say(src, "immunity: knockdown applied for 10 ticks " + probe(target));
                later(now + 12, () -> {
                    int r0 = Reactions.refusedImmune;
                    var k = Reactions.apply(target, Reaction.KNOCKDOWN, 10, level.getGameTime());
                    var u = Reactions.apply(target, Reaction.STUN, 10, level.getGameTime());
                    say(src, "immunity +12 (knockdown over, " + probe(target) + "): new knockdown -> " + k + ", new stun -> " + u
                            + ", refused so far=" + (Reactions.refusedImmune - r0));
                    var st = Reactions.apply(target, Reaction.STUMBLE, 8, level.getGameTime());
                    say(src, "immunity +12: a stumble -> " + st + " " + probe(target));
                });
                later(now + 30, () -> say(src, "immunity +30 (still inside the window) " + probe(target) + " grabbable by actor="
                        + CombatServer.grabbable(fake, target)));
                later(now + 10 + 40 + 2, () -> {
                    var k = Reactions.apply(target, Reaction.KNOCKDOWN, 10, level.getGameTime());
                    say(src, "immunity +52 (40 ticks after the end): new knockdown -> " + k + " " + probe(target)
                            + " grabbable now=" + CombatServer.grabbable(fake, target));
                });
                later(now + 80, () -> say(src, "immunity +80 " + probe(target) + " refusedImmune=" + Reactions.refusedImmune));
            }
            case "airzero" -> {
                // a stunned mob that sets its own velocity in the air (a goat or breeze jump): horizontal motion is stopped
                CombatServer.debugRemove(fake);
                Reactions.apply(target, Reaction.STUN, 40, now);
                Vec3[] startPos = new Vec3[1];
                later(now + 6, () -> {
                    startPos[0] = target.position();
                    target.setDeltaMovement(0.45, 0.5, 0.0);
                    target.setOnGround(false);
                    target.hurtMarked = true;
                    say(src, "airzero +6: own jump velocity (0.45, 0.5, 0) set; airZeroed so far " + Reactions.airZeroed);
                });
                later(now + 8, () -> say(src, "airzero +8 " + probe(target) + " moved " + String.format(Locale.ROOT, "%.2f",
                        target.position().subtract(startPos[0]).horizontalDistance()) + " blocks, airZeroed=" + Reactions.airZeroed));
                later(now + 14, () -> say(src, "airzero +14 " + probe(target) + " moved " + String.format(Locale.ROOT, "%.2f",
                        target.position().subtract(startPos[0]).horizontalDistance()) + " blocks (no stun: it would have flown about 3)"));
                later(now + 60, () -> say(src, "airzero AFTER " + probe(target)));
            }
            case "holdlong" -> {
                // a grab hold kept for 25 ticks: the wildlife pause must be renewed (calls) and reach the end of the hold
                CombatServer.debugRemove(fake);
                int w0 = Reactions.wildlifeCalls();
                for (int k = 0; k < 25; k++) {
                    later(now + k, () -> Reactions.hold(target, level.getGameTime()));
                }
                for (int k : new int[] {3, 10, 20, 26}) {
                    later(now + k, () -> say(src, "holdlong +" + k + " wildlife calls=" + (Reactions.wildlifeCalls() - w0) + " "
                            + probe(target)));
                }
            }
            case "shoot", "shootstun" -> {
                // a brain mob (piglin with a crossbow, breeze) with a victim to shoot at; "shootstun" knocks it down first
                CombatServer.debugRemove(fake);
                boolean stun = move.equals("shootstun");
                LivingEntity victim = null;
                for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(24),
                        o -> o != target && o.isAlive() && !(o instanceof net.minecraft.world.entity.player.Player))) {
                    victim = o;
                    break;
                }
                if (victim == null || !(target instanceof net.minecraft.world.entity.Mob mob)) {
                    say(src, "shoot: needs a mob as target and another living entity within 24 blocks as the victim");
                    CombatServer.debugRemove(fake);
                    return 0;
                }
                final LivingEntity vic = victim;
                mob.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET, vic);
                mob.setTarget(vic);
                int ref0 = CombatServer.refusedLaunches;
                java.util.Set<Integer> seen = new java.util.HashSet<>();
                say(src, move + ": " + target.getType().getDescriptionId() + " holds " + target.getMainHandItem().getItem() + ", victim "
                        + vic.getType().getDescriptionId() + " at " + String.format(Locale.ROOT, "%.1f", target.distanceTo(vic))
                        + " blocks" + (stun ? ", knocked down for 120 ticks" : ", control run (no reaction)"));
                if (stun) {
                    Reactions.apply(target, Reaction.KNOCKDOWN, 120, now);
                }
                for (int k = 1; k <= 120; k++) {
                    final int kk = k;
                    later(now + k, () -> {
                        for (var pr : level.getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class,
                                target.getBoundingBox().inflate(32))) {
                            if (pr.getOwner() == target && seen.add(pr.getId()) && seen.size() == 1) {
                                say(src, move + " +" + kk + " first projectile in the world: " + pr.getType().getDescriptionId());
                            }
                        }
                        if (kk % 40 == 0) {
                            say(src, move + " +" + kk + " projectiles of this mob in the world so far=" + seen.size()
                                    + ", spawns refused=" + (CombatServer.refusedLaunches - ref0) + " (" + CombatServer.lastRefused
                                    + ") brainTarget=" + mob.getBrain().getMemory(
                                    net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET).isPresent()
                                    + " " + probe(target));
                        }
                    });
                }
            }
            case "spawnshot" -> {
                // the spawn hook itself: a projectile / evoker fang owned by the target is added to the level before and
                // during a knockdown (for brains that cannot be provoked headless: breeze needs a player as victim)
                CombatServer.debugRemove(fake);
                if (!(target instanceof net.minecraft.world.entity.Mob owner)) {
                    say(src, "spawnshot: needs a mob");
                    return 0;
                }
                java.util.function.Supplier<List<Entity>> make = () -> {
                    List<Entity> out = new ArrayList<>();
                    var wc = net.minecraft.world.entity.EntityType.BREEZE_WIND_CHARGE.create(level);
                    if (wc != null) {
                        wc.setOwner(owner);
                        wc.moveTo(owner.getX(), owner.getEyeY(), owner.getZ());
                        out.add(wc);
                    }
                    var arrow = new net.minecraft.world.entity.projectile.Arrow(level, owner.getX(), owner.getEyeY(), owner.getZ(),
                            new ItemStack(Items.ARROW), null);
                    arrow.setOwner(owner);
                    out.add(arrow);
                    out.add(new net.minecraft.world.entity.projectile.EvokerFangs(level, owner.getX(), owner.getY(), owner.getZ(),
                            0f, 0, owner));
                    return out;
                };
                String before = "";
                for (Entity ent : make.get()) {
                    boolean added = level.addFreshEntity(ent);
                    before += ent.getType().getDescriptionId() + "->" + (added ? "added" : "REFUSED") + " ";
                    ent.discard();
                }
                say(src, "spawnshot control (no reaction): " + before);
                Reactions.apply(target, Reaction.KNOCKDOWN, 20, now);
                String during = "";
                for (Entity ent : make.get()) {
                    boolean added = level.addFreshEntity(ent);
                    during += ent.getType().getDescriptionId() + "->" + (added ? "added" : "REFUSED") + " ";
                    ent.discard();
                }
                say(src, "spawnshot during the knockdown: " + during + " refusedLaunches=" + CombatServer.refusedLaunches
                        + " last=" + CombatServer.lastRefused);
                later(now + 24, () -> {
                    String after = "";
                    for (Entity ent : make.get()) {
                        boolean added = level.addFreshEntity(ent);
                        after += ent.getType().getDescriptionId() + "->" + (added ? "added" : "REFUSED") + " ";
                        ent.discard();
                    }
                    say(src, "spawnshot +24 (knockdown over): " + after + probe(target));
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
                // the fake actor is never ticked by vanilla: give it a full attack strength so the release is accepted
                fake.attackStrengthTicker = 1000;
                faceActor(target, fake);
                target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
                Reject r = CombatServer.handle(fake, new MoveRequest(MoveRequest.HEAVY_START, (byte) 0, id));
                say(src, "heavy charge -> " + r + " target armour " + armor(target));
                later(now + 30, () -> {
                    Reject r2 = CombatServer.handle(fake, new MoveRequest(MoveRequest.HEAVY_RELEASE, (byte) 0, id));
                    say(src, "heavy release after 30 ticks (full charge) -> " + r2 + " attack strength "
                            + fake.getAttackStrengthScale(0.5f) + " target armour right after " + armor(target)
                            + " armourBroken=" + Reactions.armorBroken(target));
                    say(src, "heavy +0 " + probe(target));
                });
                later(now + 60, () -> say(src, "heavy +30 after the hit: " + probe(target) + " armour " + armor(target)));
                later(now + 128, () -> say(src, "heavy +98 after the hit (still reduced): armour " + armor(target)
                        + " armourBroken=" + Reactions.armorBroken(target)));
                later(now + 136, () -> {
                    say(src, "heavy +106 after the hit (restored): armour " + armor(target) + " armourBroken="
                            + Reactions.armorBroken(target));
                    CombatServer.debugRemove(fake);
                });
            }
            case "hold6" -> {
                // a mob held by a grab for 6 ticks: how many packets and wildlife calls does that cost?
                CombatServer.debugRemove(fake);
                int s0 = Reactions.syncs;
                int w0 = Reactions.wildlifeCalls();
                for (int k = 0; k < 6; k++) {
                    final int kk = k;
                    later(now + k, () -> Reactions.hold(target, level.getGameTime()));
                }
                later(now + 8, () -> say(src, "hold6: held 6 ticks -> messages composed " + (Reactions.syncs - s0)
                        + " (last: " + Reactions.lastSync + "), wildlife stagger calls " + (Reactions.wildlifeCalls() - w0)
                        + ", " + probe(target)));
                later(now + 14, () -> say(src, "hold6 AFTER the hold ends: " + probe(target) + " messages composed in all "
                        + (Reactions.syncs - s0)));
            }
            case "rehit" -> {
                // a knocked-down mob that is hit again: one message with the remaining time, the client does not restart
                CombatServer.debugRemove(fake);
                int s0 = Reactions.syncs;
                Reactions.apply(target, Reaction.KNOCKDOWN, 30, now);
                say(src, "rehit: first knockdown -> messages " + (Reactions.syncs - s0) + " last: " + Reactions.lastSync);
                later(now + 10, () -> {
                    int s1 = Reactions.syncs;
                    var o = Reactions.apply(target, Reaction.KNOCKDOWN, 30, level.getGameTime());
                    say(src, "rehit: second knockdown at +10 -> " + o + ", messages " + (Reactions.syncs - s1) + " last: "
                            + Reactions.lastSync + " (remaining time 10 + 30 = 40 on the server, " + probe(target) + ")");
                });
                later(now + 12, () -> {
                    int s1 = Reactions.syncs;
                    var o = Reactions.apply(target, Reaction.STUMBLE, 12, level.getGameTime());
                    say(src, "rehit: a stumble during the knockdown -> " + o + ", messages " + (Reactions.syncs - s1));
                });
                later(now + 55, () -> say(src, "rehit AFTER: " + probe(target)));
            }
            case "tacklemiss" -> {
                // nothing in reach: the sprint is lost, a third of the stamina stays spent, no self-slow
                CombatServer.debugSprint(fake, 12);
                fake.moveTo(target.getX() - 9, target.getY(), target.getZ(), -90f, 0f);
                float st0 = CombatServer.stateOf(fake).stamina();
                Reject r = CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id));
                say(src, "tacklemiss request -> " + r + " move=" + CombatServer.stateOf(fake).move() + " stamina " + st0
                        + " -> " + CombatServer.stateOf(fake).stamina() + " (cost 35, a third = 11.67) sprinting=" + fake.isSprinting()
                        + " selfSlow=" + CombatServer.debugTackleSlow(fake));
                later(now + 3, () -> {
                    say(src, "tacklemiss +3 selfSlow=" + CombatServer.debugTackleSlow(fake));
                    CombatServer.debugRemove(fake);
                });
            }
            case "lockout" -> {
                // kick, then roundhouse and tackle right after the kick ends, then after the shared lockout
                CombatServer.debugRegister(fake);
                fake.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
                faceActor(target, fake);
                Reject a = CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id));
                say(src, "lockout: snap kick -> " + a + " (ends after 6 ticks, own cooldown 10, lockout 12)");
                later(now + 6, () -> {
                    fake.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    Reject b = CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id));
                    CombatServer.debugSprint(fake, 12);
                    Reject c = CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id));
                    say(src, "lockout: +6 roundhouse -> " + b + ", tackle -> " + c + ", dodge -> "
                            + CombatServer.handle(fake, new MoveRequest(MoveRequest.DODGE, (byte) 1, -1)));
                });
                later(now + 17, () -> say(src, "lockout: +17 roundhouse -> "
                        + CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id))));
                later(now + 18, () -> {
                    CombatServer.debugSprint(fake, 12);
                    say(src, "lockout: +18 (6 + 12) tackle -> " + CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id))
                            + " move=" + CombatServer.stateOf(fake).move());
                });
                later(now + 60, () -> CombatServer.debugRemove(fake));
            }
            case "tackle" -> {
                faceActor(target, fake);
                CombatServer.debugSprint(fake, 12);
                Reject r = CombatServer.handle(fake, new MoveRequest(MoveRequest.KICK, (byte) 0, id));
                say(src, "tackle request (kick key while sprinting) -> " + r + " move=" + CombatServer.stateOf(fake).move()
                        + " stamina=" + CombatServer.stateOf(fake).stamina() + " sprinting after=" + fake.isSprinting()
                        + " selfSlow=" + CombatServer.debugTackleSlow(fake));
                for (int k : new int[] {1, 4, 10, 20}) {
                    later(now + k, () -> say(src, "tackle +" + k + " " + probe(target)));
                }
                later(now + 50, () -> {
                    say(src, "tackle AFTER(+50) " + probe(target));
                    CombatServer.debugRemove(fake);
                });
            }
            case "stumble", "stun", "knockdown" -> {
                // no actor needed: applies the reaction directly and shows the flags, navigation and the restore
                CombatServer.debugRemove(fake);
                Reaction r = Reaction.byId(move);
                int ticks = CombatServer.catalog.reactionTicks(r);
                if (target instanceof net.minecraft.world.entity.Mob mob) {
                    mob.setTarget(fake);
                    fake.moveTo(target.getX() - 8, target.getY(), target.getZ(), -90f, 0f);
                    say(src, move + " target set to the fake player 8 blocks away; goals: " + Reactions.describe(target, now));
                }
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
                say(src, "unknown move '" + move + "' (kick, roundhouse, throw, throwceiling, throwpane, throwledge, throwledge3, throwlava, throwwater, takedown, tackle, tacklemiss, lockout, hold6, holdlong, rehit, immunity, airzero, shoot, shootstun, spawnshot, reject, dodge, heavy, stagger, stumble, stun, knockdown)");
                CombatServer.debugRemove(fake);
                return 0;
            }
        }
        return 1;
    }
}
