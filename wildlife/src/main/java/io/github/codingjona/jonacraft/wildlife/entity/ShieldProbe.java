package io.github.codingjona.jonacraft.wildlife.entity;

import java.lang.reflect.Field;
import java.util.Locale;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Test aid ({@code jonacraft_wildlife shieldfake <true|false>}, permission 2): a Fabric {@link FakePlayer} that really
 * uses a shield, so the monsters read the vanilla {@code LivingEntity.isBlocking()} (using item, shield animation,
 * five ticks of warm-up) instead of the {@code shield} test flag. A fake player is never ticked by the game, so this
 * class counts the use time down itself, one tick per server tick, through the private {@code useItemRemaining} field
 * (found by name; where the names differ the command says so and does nothing). The fake player stands at the command
 * position facing south (yaw 0), is not part of the world's entity list and is the attack target of the nearest
 * affected monster. Nothing here is used outside this command.
 */
final class ShieldProbe {
    private static FakePlayer fake;
    private static boolean active;
    private static long since;
    private static Field remaining;

    private ShieldProbe() {}

    static int set(CommandSourceStack source, boolean raised) {
        if (!raised) {
            reset();
            source.sendSuccess(() -> Component.literal("Fake player lowered its shield."), false);
            return 1;
        }
        try {
            if (remaining == null) {
                remaining = net.minecraft.world.entity.LivingEntity.class.getDeclaredField("useItemRemaining");
                remaining.setAccessible(true);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            source.sendFailure(Component.literal("Cannot count the shield use time here (field not found: " + e + ")."));
            return 0;
        }
        Vec3 origin = source.getPosition();
        AABB box = AABB.ofSize(origin, 64, 64, 64);
        Monster nearest = null;
        for (Monster monster : source.getLevel().getEntitiesOfClass(Monster.class, box,
                m -> m.isAlive() && MonsterGoal.find(m) != null)) {
            if (nearest == null || monster.distanceToSqr(origin) < nearest.distanceToSqr(origin)) nearest = monster;
        }
        if (nearest == null) {
            source.sendFailure(Component.literal("No affected monster within 32 blocks."));
            return 0;
        }
        fake = FakePlayer.get(source.getLevel());
        fake.moveTo(origin.x, origin.y, origin.z, 0f, 0f);
        fake.setYHeadRot(0f);
        fake.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
        fake.startUsingItem(InteractionHand.MAIN_HAND);
        active = true;
        since = source.getLevel().getGameTime();
        nearest.setTarget(fake);
        String text = String.format(Locale.ROOT, "Fake player raised a shield at %.1f %.1f %.1f facing south; %s %s targets it.",
                origin.x, origin.y, origin.z, nearest.getType().toShortString(), nearest.getUUID().toString().substring(0, 8));
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    /** One server tick: the use time of the fake player runs down like a real player's. */
    static void tick() {
        if (!active || fake == null) return;
        try {
            int left = remaining.getInt(fake);
            remaining.setInt(fake, left - 1);
        } catch (IllegalAccessException e) {
            active = false;
            return;
        }
        // Evidence for the run: the vanilla answer every second (and the five tick warm-up at the start).
        long age = fake.level().getGameTime() - since;
        if (age <= 6 || age % 20 == 0) {
            JonaCraftWildlife.logger().info(String.format(Locale.ROOT,
                    "fake shield age=%dt isUsingItem=%s isBlocking=%s health=%.1f", age, fake.isUsingItem(),
                    fake.isBlocking(), fake.getHealth()));
        }
    }

    /** Debug line: what the vanilla method says right now. */
    static String describe() {
        if (fake == null || !active) return "fake shield: off";
        return String.format(Locale.ROOT, "fake shield: isUsingItem=%s isBlocking=%s", fake.isUsingItem(), fake.isBlocking());
    }

    static void reset() {
        if (fake != null) {
            try {
                fake.stopUsingItem();
            } catch (RuntimeException ignored) {
                // the fake player belongs to a level that is shutting down
            }
        }
        active = false;
        fake = null;
    }

    static long since() { return since; }
}
