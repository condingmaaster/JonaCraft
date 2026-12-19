package io.github.codingjona.jonacraft.furniture;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import io.github.codingjona.jonacraft.furniture.logic.LampCharge;
import io.github.codingjona.jonacraft.furniture.logic.LampFuel;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /jonacraft_furniture_debug heldlamp} (permission 2): drives the real lamp item with a Fabric
 * {@link FakePlayer}: fill, light from the off hand, burn through the item tick, moving into another slot. Every line
 * is logged as {@code [jonacraft_furniture] TEST PASS|FAIL ...} so a headless run can be read from the console.
 * Not exercised: the client (swing, model, bar drawing), real input, the network.
 */
final class FurnitureDebug {
    private static int failures;
    private static int checks;

    private FurnitureDebug() {
    }

    private record Task(long at, Runnable run) {
    }

    private static final java.util.List<Task> TASKS = new java.util.ArrayList<>();

    /** Runs {@code run} on the server thread {@code ticks} game ticks from now. */
    static void later(ServerLevel level, long ticks, Runnable run) {
        TASKS.add(new Task(level.getGameTime() + ticks, run));
    }

    static void tick(net.minecraft.server.MinecraftServer server) {
        if (TASKS.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        java.util.List<Task> due = new java.util.ArrayList<>();
        for (java.util.Iterator<Task> it = TASKS.iterator(); it.hasNext();) {
            Task t = it.next();
            if (t.at <= now) {
                due.add(t);
                it.remove();
            }
        }
        due.forEach(t -> t.run.run());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("jonacraft_furniture_debug").requires(s -> s.hasPermission(2))
                .then(Commands.literal("heldlamp").executes(FurnitureDebug::heldLamp))
                .then(Commands.literal("placebreak").executes(FurnitureDebug::placeBreak)));
    }

    static void report(CommandSourceStack src, String what, boolean ok, String detail) {
        checks++;
        if (!ok) {
            failures++;
        }
        String line = "TEST " + (ok ? "PASS" : "FAIL") + " " + what + (detail.isEmpty() ? "" : " | " + detail);
        JonaCraftFurniture.LOGGER.info("[jonacraft_furniture] {}", line);
        src.sendSuccess(() -> Component.literal(line), false);
    }

    static void say(CommandSourceStack src, String text) {
        JonaCraftFurniture.LOGGER.info("[jonacraft_furniture] {}", text);
        src.sendSuccess(() -> Component.literal(text), false);
    }

    private static int summary(CommandSourceStack src, String name) {
        say(src, "TEST SUMMARY " + name + ": " + checks + " checks, " + failures + " failures");
        int bad = failures;
        failures = 0;
        checks = 0;
        return bad == 0 ? 1 : 0;
    }

    static Item lampItem() {
        return BuiltInRegistries.ITEM.get(JonaCraftFurniture.id("oil_lamp"));
    }

    /** First item of the lamp oil tag (seed oil when Industry is loaded), or null. */
    static Item oilItem() {
        return BuiltInRegistries.ITEM.getTag(JonaCraftFurniture.LAMP_OIL)
                .flatMap(tag -> tag.stream().findFirst()).map(holder -> holder.value()).orElse(null);
    }

    static FakePlayer fake(CommandSourceStack src) {
        FakePlayer fake = FakePlayer.get(src.getLevel());
        fake.getInventory().clearContent();
        Vec3 at = src.getPosition();
        fake.moveTo(at.x, at.y, at.z, 0f, 0f);
        return fake;
    }

    private static int heldLamp(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        FakePlayer fake = fake(src);
        Item lamp = lampItem();
        long now = level.getGameTime();

        // Stacking rule: a plain lamp stacks to 64, one with oil or flame does not, a drained one is plain again.
        ItemStack plain = new ItemStack(lamp, 5);
        report(src, "plain lamps stack", plain.getMaxStackSize() == 64 && !plain.has(LampComponents.LAMP_CHARGE),
                "max=" + plain.getMaxStackSize());
        ItemStack charged = new ItemStack(lamp);
        LampComponents.set(charged, new LampCharge(500, false, 0));
        report(src, "charged lamp does not stack", charged.getMaxStackSize() == 1, "max=" + charged.getMaxStackSize());
        LampComponents.set(charged, LampCharge.EMPTY);
        report(src, "drained lamp is a plain lamp again",
                charged.getMaxStackSize() == 64 && ItemStack.isSameItemSameComponents(charged, new ItemStack(lamp)),
                "max=" + charged.getMaxStackSize());

        // Fill (needs the tag item; Industry's seed oil in the candidate).
        Item oil = oilItem();
        ItemStack stack = new ItemStack(lamp);
        fake.setItemInHand(InteractionHand.MAIN_HAND, stack);
        if (oil == null) {
            say(src, "SKIP fill: the lamp_oil tag is empty (no Industry loaded)");
            LampComponents.set(stack, new LampCharge(LampFuel.TICKS_PER_BOTTLE, false, 0));
        } else {
            fake.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(oil, 2));
            InteractionResultHolder<ItemStack> r = ((OilLampItem) lamp).use(level, fake, InteractionHand.MAIN_HAND);
            fake.setItemInHand(InteractionHand.MAIN_HAND, r.getObject());
            stack = fake.getMainHandItem();
            report(src, "fill: one bottle of oil", LampComponents.get(stack).fuel() == LampFuel.TICKS_PER_BOTTLE
                    && r.getResult().consumesAction(), "fuel=" + LampComponents.get(stack).fuel());
            ItemStack off = fake.getOffhandItem();
            report(src, "fill: one oil used, bottle returned to the inventory",
                    off.is(oil) && off.getCount() == 1 && fake.getInventory().contains(new ItemStack(Items.GLASS_BOTTLE)),
                    "off=" + off + " bottles=" + fake.getInventory().countItem(Items.GLASS_BOTTLE));
            report(src, "filled lamp: stack 1, bar visible", stack.getMaxStackSize() == 1 && lamp.isBarVisible(stack),
                    "max=" + stack.getMaxStackSize());
        }

        // Light from the off hand with flint and steel.
        ItemStack flint = new ItemStack(Items.FLINT_AND_STEEL);
        fake.setItemInHand(InteractionHand.OFF_HAND, flint);
        InteractionResultHolder<ItemStack> r = lamp.use(level, fake, InteractionHand.MAIN_HAND);
        fake.setItemInHand(InteractionHand.MAIN_HAND, r.getObject());
        stack = fake.getMainHandItem();
        LampCharge c = LampComponents.get(stack);
        report(src, "light with flint and steel from the off hand", c.lit() && c.since() == now && flint.getDamageValue() == 1,
                "charge=" + c + " flintDamage=" + flint.getDamageValue());
        int fuel0 = c.fuel();

        // Burn: the item tick charges one 200-tick step once 200 ticks have passed; nothing before.
        stack.inventoryTick(level, fake, 0, true);
        report(src, "no charge before 200 ticks", LampComponents.get(stack).fuel() == fuel0, "fuel=" + LampComponents.get(stack).fuel());
        LampComponents.set(stack, new LampCharge(fuel0, true, now - LampFuel.CHECK_INTERVAL));
        stack.inventoryTick(level, fake, 0, true);
        c = LampComponents.get(stack);
        report(src, "one step: fuel -200, clock moved to now",
                c.lit() && c.fuel() == fuel0 - 200 && c.since() == now, "charge=" + c + " expected fuel " + (fuel0 - 200));

        // The off hand also counts as in the hand.
        ItemStack off = stack.copy();
        LampComponents.set(off, new LampCharge(c.fuel(), true, now - LampFuel.CHECK_INTERVAL));
        fake.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        fake.setItemInHand(InteractionHand.OFF_HAND, off);
        off.inventoryTick(level, fake, 0, false);
        report(src, "off hand burns too", LampComponents.get(off).lit() && LampComponents.get(off).fuel() == c.fuel() - 200,
                "charge=" + LampComponents.get(off));

        // Another slot: out at the next tick, oil kept (minus the partial interval).
        ItemStack inBag = off.copy();
        LampCharge before = new LampCharge(c.fuel() - 200, true, now - 50);
        LampComponents.set(inBag, before);
        fake.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        fake.getInventory().setItem(5, inBag);
        inBag.inventoryTick(level, fake, 5, false);
        c = LampComponents.get(inBag);
        report(src, "other slot: out, oil kept minus 50", !c.lit() && c.fuel() == before.fuel() - 50 && inBag.getMaxStackSize() == 1,
                "charge=" + c);

        // Putting out by hand (empty other hand), then bar values.
        LampComponents.set(inBag, new LampCharge(LampFuel.CAPACITY / 2, true, now));
        fake.getInventory().setItem(5, ItemStack.EMPTY);
        fake.setItemInHand(InteractionHand.MAIN_HAND, inBag);
        fake.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        r = lamp.use(level, fake, InteractionHand.MAIN_HAND);
        c = LampComponents.get(r.getObject());
        report(src, "empty hand puts a lit lamp out", !c.lit() && c.fuel() == LampFuel.CAPACITY / 2, "charge=" + c);
        ItemStack full = r.getObject().copy();
        LampComponents.set(full, new LampCharge(LampFuel.CAPACITY, false, 0));
        ItemStack tiny = full.copy();
        LampComponents.set(tiny, new LampCharge(1, false, 0));
        report(src, "bar: full 13, half 6-7, tiny 1, empty hidden",
                lamp.getBarWidth(full) == 13 && lamp.getBarWidth(tiny) == 1 && lamp.getBarWidth(r.getObject()) >= 6
                        && lamp.getBarWidth(r.getObject()) <= 7 && !lamp.isBarVisible(new ItemStack(lamp)),
                "full=" + lamp.getBarWidth(full) + " half=" + lamp.getBarWidth(r.getObject()) + " tiny=" + lamp.getBarWidth(tiny)
                        + " color=" + Integer.toHexString(lamp.getBarColor(full)));
        report(src, "no re-equip animation on component updates",
                !lamp.allowComponentsUpdateAnimation(fake, InteractionHand.MAIN_HAND, full, tiny), "");

        // A stack of lamps: filling takes one lamp out of the stack.
        ItemStack many = new ItemStack(lamp, 3);
        fake.getInventory().clearContent();
        fake.setItemInHand(InteractionHand.MAIN_HAND, many);
        LampComponents.set(new ItemStack(lamp), LampCharge.EMPTY);
        if (oil != null) {
            fake.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(oil));
            r = lamp.use(level, fake, InteractionHand.MAIN_HAND);
            fake.setItemInHand(InteractionHand.MAIN_HAND, r.getObject());
            int filled = 0;
            int plainLeft = 0;
            for (ItemStack s : fake.getInventory().items) {
                if (s.is(lamp)) {
                    if (LampComponents.get(s).fuel() > 0) {
                        filled++;
                    } else {
                        plainLeft += s.getCount();
                    }
                }
            }
            report(src, "stack of 3 lamps: one filled and split off, 2 stay plain", filled == 1 && plainLeft == 2,
                    "filled=" + filled + " plain=" + plainLeft);
        }
        fake.getInventory().clearContent();
        return summary(src, "heldlamp");
    }

    // ------------------------------------------------------------------ placing and breaking keep the oil
    private static int placeBreak(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        FakePlayer fake = fake(src);
        Item lamp = lampItem();
        BlockPos base = BlockPos.containing(src.getPosition()).offset(3, -1, 3);
        BlockPos wallSupport = base.offset(2, 1, 0);
        level.setBlock(base, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(base.above(), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(wallSupport, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(wallSupport.east(), Blocks.AIR.defaultBlockState(), 3);

        // Lit lamp with 30000 ticks of oil, placed on top of the stone.
        ItemStack stack = new ItemStack(lamp);
        LampComponents.set(stack, new LampCharge(30000, true, level.getGameTime()));
        fake.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = base.above();
        stack.useOn(new UseOnContext(level, fake, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(Vec3.atCenterOf(base).add(0, 0.5, 0), Direction.UP, base, false)));
        BlockState state = level.getBlockState(at);
        OilLampBlockEntity be = level.getBlockEntity(at) instanceof OilLampBlockEntity b ? b : null;
        report(src, "place lit lamp: lit block with the same oil level and fuel",
                state.is(JonaCraftFurniture.BLOCKS.get("oil_lamp")) && state.getValue(OilLamps.LIT)
                        && state.getValue(OilLamps.OIL) == LampFuel.level(30000) && be != null && be.fuel() == 30000,
                "state=" + state + " fuel=" + (be == null ? "no block entity" : be.fuel()));

        // Wall lamp from an unlit lamp with oil: clicked on the east face of a stone block.
        ItemStack wallStack = new ItemStack(lamp);
        LampComponents.set(wallStack, new LampCharge(50000, false, 0));
        fake.setItemInHand(InteractionHand.MAIN_HAND, wallStack);
        wallStack.useOn(new UseOnContext(level, fake, InteractionHand.MAIN_HAND, wallStack,
                new BlockHitResult(Vec3.atCenterOf(wallSupport).add(0.5, 0, 0), Direction.EAST, wallSupport, false)));
        BlockState wallState = level.getBlockState(wallSupport.east());
        report(src, "place unlit lamp on a wall: wall lamp, unlit, oil kept",
                wallState.is(JonaCraftFurniture.BLOCKS.get("wall_oil_lamp")) && !wallState.getValue(OilLamps.LIT)
                        && level.getBlockEntity(wallSupport.east()) instanceof OilLampBlockEntity w && w.fuel() == 50000,
                "state=" + wallState);

        // After 60 ticks the standing lamp has burned about 60 and is broken with a pickaxe: it drops unlit with the
        // oil that is left (charged up to now), not stacking; the wall lamp drops with exactly 50000.
        later(level, 60, () -> {
            OilLampBlockEntity lit = (OilLampBlockEntity) level.getBlockEntity(at);
            int burning = lit == null ? -1 : lit.fuel();
            fake.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            AABB area = new AABB(base).inflate(8);
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
            fake.gameMode.destroyBlock(at);
            fake.gameMode.destroyBlock(wallSupport.east());
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, area);
            ItemStack standing = null;
            ItemStack wall = null;
            for (ItemEntity e : drops) {
                int fuel = LampComponents.get(e.getItem()).fuel();
                if (fuel == 50000) {
                    wall = e.getItem();
                } else if (fuel > 0) {
                    standing = e.getItem();
                }
            }
            LampCharge sc = standing == null ? null : LampComponents.get(standing);
            report(src, "break lit lamp: drops unlit with the oil left (30000 minus about 60 burnt), stack of 1",
                    sc != null && !sc.lit() && sc.fuel() >= 30000 - 70 && sc.fuel() <= 30000 - 50
                            && standing.getMaxStackSize() == 1,
                    "dropped=" + sc + " blockEntityBeforeBreak=" + burning + " drops=" + drops.size());
            LampCharge wc = wall == null ? null : LampComponents.get(wall);
            report(src, "break wall lamp: drops with exactly its 50000, unlit, stack of 1",
                    wc != null && !wc.lit() && wc.fuel() == 50000 && wall.getMaxStackSize() == 1, "dropped=" + wc);
            // An empty lamp drops as a plain lamp that stacks with every other plain lamp.
            level.setBlock(at, JonaCraftFurniture.BLOCKS.get("oil_lamp").defaultBlockState(), 3);
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
            fake.gameMode.destroyBlock(at);
            List<ItemEntity> plain = level.getEntitiesOfClass(ItemEntity.class, area);
            report(src, "break empty lamp: plain lamp without component",
                    plain.size() == 1 && !plain.get(0).getItem().has(LampComponents.LAMP_CHARGE)
                            && plain.get(0).getItem().getMaxStackSize() == 64,
                    "drops=" + plain.size());
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
            fake.getInventory().clearContent();
            summary(src, "placebreak");
        });
        return 1;
    }
}
