package io.github.codingjona.jonacraft.furniture;

import static io.github.codingjona.jonacraft.furniture.FurnitureDebug.cleanFake;
import static io.github.codingjona.jonacraft.furniture.FurnitureDebug.later;
import static io.github.codingjona.jonacraft.furniture.FurnitureDebug.report;
import static io.github.codingjona.jonacraft.furniture.FurnitureDebug.requireAir;
import static io.github.codingjona.jonacraft.furniture.FurnitureDebug.say;
import static io.github.codingjona.jonacraft.furniture.FurnitureDebug.summary;

import com.mojang.brigadier.context.CommandContext;
import io.github.codingjona.jonacraft.furniture.FurnitureDebug.Snapshot;
import io.github.codingjona.jonacraft.furniture.logic.LampCharge;
import io.github.codingjona.jonacraft.furniture.logic.LampFuel;
import java.util.List;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Debug scenarios of the lamp fixes ({@code /jonacraft_furniture_debug lampfixes|lightblock}), kept apart from
 * {@link FurnitureDebug}: clock values, dropped lamps, aiming at a block, creative filling, pick block, and the
 * properties of the carried light block. Both refuse unless their box is air, and put the box back when they end or
 * abort. Not exercised: a client (the sync is shown as the update tag built and read back the way the client does).
 */
final class LampFixDebug {
    private LampFixDebug() {
    }

    private static ItemStack litLamp(int fuel, long since) {
        ItemStack stack = new ItemStack(FurnitureDebug.lampItem());
        LampComponents.set(stack, new LampCharge(fuel, true, since));
        return stack;
    }

    private static HitResult aim(FakePlayer fake) {
        Vec3 from = fake.getEyePosition();
        return fake.level().clip(new ClipContext(from, from.add(fake.getLookAngle().scale(fake.blockInteractionRange())),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, fake));
    }

    // ------------------------------------------------------------------ lampfixes
    static int lampFixes(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        if (FurnitureDebug.deferUntilAge(src, "lampfixes", () -> lampFixes(ctx))) {
            return 1;
        }
        BlockPos origin = BlockPos.containing(src.getPosition()).offset(10, 0, -10);
        Snapshot snapshot = requireAir(src, "lampfixes", origin.offset(-4, 0, -4), origin.offset(4, 4, 6));
        if (snapshot == null) {
            return 0;
        }
        Runnable cleanup = () -> {
            snapshot.restore();
            cleanFake(FakePlayer.get(level));
        };
        try {
            part1(src, level, origin, cleanup);
        } catch (RuntimeException e) {
            cleanup.run();
            throw e;
        }
        return 1;
    }

    private static void part1(CommandSourceStack src, ServerLevel level, BlockPos origin, Runnable cleanup) {
        FakePlayer fake = FakePlayer.get(level);
        fake.getInventory().clearContent();
        Vec3 stand = Vec3.atBottomCenterOf(origin);
        fake.moveTo(stand.x, stand.y, stand.z, 0f, 0f); // yaw 0 looks along +z
        HolderLookup.Provider registries = level.registryAccess();

        // 1. Clock values: a hand-edited since cannot stop burning.
        CompoundTag edited = new CompoundTag();
        edited.putInt("fuel", 5000);
        edited.putBoolean("lit", true);
        edited.putLong("since", Long.MIN_VALUE);
        LampCharge parsed = LampComponents.CODEC.parse(NbtOps.INSTANCE, edited).result().orElse(null);
        report(src, "edited since=Long.MIN_VALUE is clamped to 0 by the codec",
                parsed != null && parsed.lit() && parsed.since() == 0L, "parsed=" + parsed);
        ItemStack editedStack = litLamp(5000, 0L);
        fake.setItemInHand(InteractionHand.MAIN_HAND, editedStack);
        editedStack.inventoryTick(level, fake, 0, true);
        LampCharge after = LampComponents.get(editedStack);
        report(src, "an item with that clock is not frozen: out with its oil (stale) or its clock moved to now",
                !after.lit() && after.fuel() == 5000 || after.lit() && after.since() == level.getGameTime(),
                "gametime=" + level.getGameTime() + " after=" + after);
        ItemStack near = litLamp(5000, level.getGameTime() - 300);
        fake.setItemInHand(InteractionHand.MAIN_HAND, near);
        near.inventoryTick(level, fake, 0, true);
        report(src, "a clock 300 ticks old in the hand: one interval charged, clock moved to now",
                LampComponents.get(near).lit() && LampComponents.get(near).fuel() == 4800
                        && LampComponents.get(near).since() == level.getGameTime(), "after=" + LampComponents.get(near));
        ItemStack future = litLamp(5000, level.getGameTime() + 1_000_000L);
        fake.setItemInHand(InteractionHand.MAIN_HAND, future);
        future.inventoryTick(level, fake, 0, true);
        report(src, "a clock in the future: nothing charged, clock reset to now, still burning",
                LampComponents.get(future).lit() && LampComponents.get(future).fuel() == 5000
                        && LampComponents.get(future).since() == level.getGameTime(), "after=" + LampComponents.get(future));
        ItemStack sat = litLamp(5000, level.getGameTime() - 5000);
        fake.setItemInHand(InteractionHand.MAIN_HAND, sat);
        sat.inventoryTick(level, fake, 0, true);
        report(src, "lit lamp that sat 5000 ticks in a chest, now in the hand: out, oil 5000, not charged for the time",
                !LampComponents.get(sat).lit() && LampComponents.get(sat).fuel() == 5000, "after=" + LampComponents.get(sat));
        fake.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

        // 2. A lit lamp that is dropped is unlit with its oil.
        AABB around = new AABB(origin).inflate(10);
        level.getEntitiesOfClass(ItemEntity.class, around).forEach(ItemEntity::discard);
        ItemEntity dropped = fake.drop(litLamp(5000, level.getGameTime() - 50), false);
        LampCharge dc = dropped == null ? null : LampComponents.get(dropped.getItem());
        report(src, "dropped lit lamp is an item entity that is unlit, oil 5000 kept, stack of 1",
                dc != null && !dc.lit() && dc.fuel() == 5000 && dropped.getItem().getMaxStackSize() == 1, "item=" + dc);

        // 3. Aiming: pitch 30 looks at the ground in front.
        fake.setXRot(30f);
        HitResult onBlock = aim(fake);
        ItemStack lampStack = new ItemStack(FurnitureDebug.lampItem());
        LampComponents.set(lampStack, new LampCharge(LampFuel.TICKS_PER_BOTTLE, false, 0));
        ItemStack flint = new ItemStack(Items.FLINT_AND_STEEL);
        fake.setItemInHand(InteractionHand.MAIN_HAND, lampStack);
        fake.setItemInHand(InteractionHand.OFF_HAND, flint);
        OilLampItem lamp = (OilLampItem) FurnitureDebug.lampItem();
        InteractionResultHolder<ItemStack> r = lamp.use(level, fake, InteractionHand.MAIN_HAND);
        report(src, "flint in the off hand, crosshair on a block: the lamp passes, stays unlit, flint untouched",
                onBlock.getType() == HitResult.Type.BLOCK && r.getResult() == InteractionResult.PASS
                        && !LampComponents.get(lampStack).lit() && flint.getDamageValue() == 0,
                "hit=" + onBlock.getType() + " result=" + r.getResult() + " charge=" + LampComponents.get(lampStack)
                        + " flintDamage=" + flint.getDamageValue());
        InteractionResult flintResult = onBlock instanceof BlockHitResult hit
                ? flint.useOn(new UseOnContext(level, fake, InteractionHand.OFF_HAND, flint, hit)) : InteractionResult.FAIL;
        BlockPos fire = onBlock instanceof BlockHitResult hit ? hit.getBlockPos().above() : BlockPos.ZERO;
        report(src, "the game then runs the flint's own use on that block: fire above it, 1 durability",
                flintResult.consumesAction() && level.getBlockState(fire).is(Blocks.FIRE) && flint.getDamageValue() == 1,
                "result=" + flintResult + " block=" + level.getBlockState(fire).getBlock() + " damage=" + flint.getDamageValue());
        level.setBlock(fire, Blocks.AIR.defaultBlockState(), 3);
        fake.setXRot(0f);
        HitResult none = aim(fake);
        long now = level.getGameTime();
        r = lamp.use(level, fake, InteractionHand.MAIN_HAND);
        LampCharge lit = LampComponents.get(r.getObject());
        report(src, "flint in the off hand, no block targeted: the lamp is lit, flint 2 durability",
                none.getType() == HitResult.Type.MISS && lit.lit() && lit.since() == now && flint.getDamageValue() == 2,
                "hit=" + none.getType() + " charge=" + lit + " flintDamage=" + flint.getDamageValue());
        fake.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        fake.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

        // 4. Creative: oil not used up, no bottle handed out, in the hand and at the placed lamp.
        Item oil = FurnitureDebug.oilItem();
        if (oil == null) {
            say(src, "SKIP creative fill: the lamp_oil tag is empty (no Industry loaded)");
        } else {
            fake.getInventory().clearContent();
            fake.getAbilities().instabuild = true;
            fake.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FurnitureDebug.lampItem()));
            fake.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(oil, 2));
            InteractionResultHolder<ItemStack> filled = lamp.use(level, fake, InteractionHand.MAIN_HAND);
            report(src, "creative fill in the hand: one bottle of fuel, oil still 2, no glass bottle given",
                    LampComponents.get(filled.getObject()).fuel() == LampFuel.TICKS_PER_BOTTLE
                            && fake.getOffhandItem().getCount() == 2 && fake.getInventory().countItem(Items.GLASS_BOTTLE) == 0,
                    "fuel=" + LampComponents.get(filled.getObject()).fuel() + " oil=" + fake.getOffhandItem().getCount()
                            + " bottles=" + fake.getInventory().countItem(Items.GLASS_BOTTLE));
            BlockPos at = origin.offset(-2, 0, 0);
            level.setBlock(at, JonaCraftFurniture.BLOCKS.get("oil_lamp").defaultBlockState(), 3);
            ItemStack blockOil = new ItemStack(oil, 2);
            fake.setItemInHand(InteractionHand.MAIN_HAND, blockOil);
            ItemInteractionResult br = OilLamps.useItemOn(blockOil, level.getBlockState(at), level, at, fake,
                    InteractionHand.MAIN_HAND);
            report(src, "creative fill at the placed lamp: one bottle in, oil still 2, no glass bottle given",
                    level.getBlockEntity(at) instanceof OilLampBlockEntity be && be.fuel() == LampFuel.TICKS_PER_BOTTLE
                            && blockOil.getCount() == 2 && fake.getInventory().countItem(Items.GLASS_BOTTLE) == 0,
                    "result=" + br + " oil=" + blockOil.getCount() + " bottles="
                            + fake.getInventory().countItem(Items.GLASS_BOTTLE));
            fake.getAbilities().instabuild = false;
            fake.getInventory().clearContent();
        }

        // 5. Pick block: the client's block entity reads the update tag; the item built from it has the oil.
        BlockPos placed = origin.offset(2, 0, 0);
        level.setBlock(placed, JonaCraftFurniture.BLOCKS.get("oil_lamp").defaultBlockState(), 3);
        OilLampBlockEntity be = (OilLampBlockEntity) level.getBlockEntity(placed);
        be.fill();
        be.fill();
        int serverFuel = be.fuel();
        CompoundTag update = be.getUpdateTag(registries);
        OilLampBlockEntity client = new OilLampBlockEntity(placed, level.getBlockState(placed));
        client.loadWithComponents(update, registries);
        ItemStack pick = new ItemStack(FurnitureDebug.lampItem());
        pick.applyComponents(client.collectComponents());
        report(src, "pick block: the update tag carries Fuel=" + serverFuel + "; the client's copy gives a lamp with that oil, unlit, stack 1",
                update.getInt("Fuel") == serverFuel && serverFuel > 0 && LampComponents.get(pick).fuel() == serverFuel
                        && !LampComponents.get(pick).lit() && pick.getMaxStackSize() == 1 && be.getUpdatePacket() != null,
                "tag=" + update + " pick=" + LampComponents.get(pick) + " packet=" + (be.getUpdatePacket() != null));
        level.setBlock(placed, level.getBlockState(placed).setValue(OilLamps.LIT, true), 3);
        be = (OilLampBlockEntity) level.getBlockEntity(placed);
        be.startBurning(level.getGameTime());
        OilLampBlockEntity litClient = new OilLampBlockEntity(placed, level.getBlockState(placed));
        litClient.loadWithComponents(be.getUpdateTag(registries), registries);
        ItemStack litPick = new ItemStack(FurnitureDebug.lampItem());
        litPick.applyComponents(litClient.collectComponents());
        report(src, "pick block of a burning lamp: a lamp with that oil, unlit",
                LampComponents.get(litPick).fuel() == serverFuel && !LampComponents.get(litPick).lit(),
                "pick=" + LampComponents.get(litPick));
        // The picked copy also carries the block entity data (Burning, LastBurn); placing and breaking it at once must
        // not charge for a stale clock.
        BlockPos second = origin.offset(0, 0, 4);
        CompoundTag stale = new CompoundTag();
        stale.putInt("Fuel", 4000);
        stale.putBoolean("Burning", true);
        stale.putLong("LastBurn", 3L);
        ItemStack copy = new ItemStack(FurnitureDebug.lampItem());
        LampComponents.set(copy, new LampCharge(4000, false, 0));
        BlockItem.setBlockEntityData(copy, JonaCraftFurniture.OIL_LAMP, stale);
        fake.setItemInHand(InteractionHand.MAIN_HAND, copy);
        BlockPos floor = second.below();
        copy.useOn(new UseOnContext(level, fake, InteractionHand.MAIN_HAND, copy,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false)));
        fake.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        boolean wasLamp = level.getBlockState(second).is(JonaCraftFurniture.BLOCKS.get("oil_lamp"));
        level.getEntitiesOfClass(ItemEntity.class, new AABB(second).inflate(3)).forEach(ItemEntity::discard);
        fake.gameMode.destroyBlock(second);
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(second).inflate(3));
        int dropFuel = drops.isEmpty() ? -1 : LampComponents.get(drops.get(0).getItem()).fuel();
        report(src, "placing a pick-block copy with stale Burning/LastBurn data and breaking it at once: the drop has all 4000",
                wasLamp && dropFuel == 4000, "placed=" + wasLamp + " dropFuel=" + dropFuel);
        drops.forEach(ItemEntity::discard);

        // 6. A hand-edited LastBurn on a lit block lamp: charged one interval at the next check, not frozen, not emptied.
        BlockPos burn = origin.offset(-2, 0, 3);
        level.setBlock(burn, JonaCraftFurniture.BLOCKS.get("oil_lamp").defaultBlockState().setValue(OilLamps.LIT, true), 3);
        CompoundTag edit = new CompoundTag();
        edit.putInt("Fuel", 5000);
        edit.putBoolean("Burning", true);
        edit.putLong("LastBurn", Long.MIN_VALUE);
        level.getBlockEntity(burn).loadCustomOnly(edit, registries);
        later(level, 8, () -> {
            OilLampBlockEntity b = level.getBlockEntity(burn) instanceof OilLampBlockEntity x ? x : null;
            report(src, "placed lamp with LastBurn=Long.MIN_VALUE: charged one interval at its next check (not frozen, not emptied)",
                    b != null && b.fuel() == 4800 && level.getBlockState(burn).getValue(OilLamps.LIT),
                    "fuel=" + (b == null ? "none" : b.fuel()) + " lit=" + level.getBlockState(burn).getValue(OilLamps.LIT));
        });

        // 7. The dropped lamp, 260 ticks later: still unlit, not charged for the time on the ground.
        later(level, 260, () -> {
            try {
                if (dropped == null || dropped.isRemoved()) {
                    report(src, "dropped lamp 260 ticks later", false, "entity gone");
                } else {
                    ItemStack picked = dropped.getItem().copy();
                    fake.setItemInHand(InteractionHand.MAIN_HAND, picked);
                    picked.inventoryTick(level, fake, 0, true);
                    LampCharge pc = LampComponents.get(picked);
                    report(src, "dropped lamp picked up 260 ticks later: still unlit, fuel 5000 (the time on the ground is not charged)",
                            !pc.lit() && pc.fuel() == 5000, "item=" + pc);
                    dropped.discard();
                }
            } finally {
                cleanup.run();
                summary(src, "lampfixes");
            }
        });
        say(src, "lampfixes: results follow in the log (the last one after about 260 ticks)");
    }

    // ------------------------------------------------------------------ lightblock
    static int lightBlock(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        BlockPos base = BlockPos.containing(src.getPosition()).offset(-14, 0, 6);
        Snapshot snapshot = requireAir(src, "lightblock", base.offset(-1, 0, -1), base.offset(11, 3, 12));
        if (snapshot == null) {
            return 0;
        }
        Runnable cleanup = snapshot::restore;
        try {
            lightBlockBody(src, level, base, cleanup);
        } catch (RuntimeException e) {
            cleanup.run();
            throw e;
        }
        return 1;
    }

    private static Path path(ServerLevel level, BlockPos from, BlockPos to) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.moveTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, 0f, 0f);
        zombie.setOnGround(true); // navigation only plans for a mob that stands
        return zombie.getNavigation().createPath(to, 0);
    }

    private static void lightBlockBody(CommandSourceStack src, ServerLevel level, BlockPos base, Runnable cleanup) {
        FakePlayer fake = FakePlayer.get(level);
        BlockState light = HeldLight.LIGHT.defaultBlockState();
        BlockPos probe = base.offset(5, 0, 8);
        // Static properties.
        report(src, "light block: no outline, no collision, replaceable, destroyed by pistons, not air, no pick item",
                light.getShape(level, probe, CollisionContext.empty()).isEmpty()
                        && light.getCollisionShape(level, probe).isEmpty() && light.canBeReplaced()
                        && light.getPistonPushReaction() == net.minecraft.world.level.material.PushReaction.DESTROY
                        && !light.isAir() && light.getBlock().asItem() == Items.AIR && light.getRenderShape()
                        == net.minecraft.world.level.block.RenderShape.INVISIBLE,
                "shape=" + light.getShape(level, probe, CollisionContext.empty()) + " push=" + light.getPistonPushReaction()
                        + " pick=" + light.getBlock().asItem());
        // Not selectable: a ray through it passes (a block behind it is hit, the light itself never).
        BlockPos in = base.offset(2, 1, 6);
        level.setBlock(in, HeldLight.LIGHT.defaultBlockState(), 2);
        level.setBlock(in.south(), Blocks.STONE.defaultBlockState(), 2);
        Vec3 from = Vec3.atCenterOf(in.north());
        HitResult ray = level.clip(new ClipContext(from, from.add(0, 0, 3), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, fake));
        report(src, "a ray through the light block hits the stone behind it, never the light (not selectable, not pickable)",
                ray instanceof BlockHitResult hit && hit.getBlockPos().equals(in.south()), "hit=" + ray);
        level.setBlock(in, Blocks.AIR.defaultBlockState(), 2);
        level.setBlock(in.south(), Blocks.AIR.defaultBlockState(), 2);

        // Pathfinding: a closed corridor, a zombie at one end, the target at the other; light blocks across it.
        BlockPos fromPos = base.offset(1, 0, 3);
        BlockPos toPos = base.offset(9, 0, 3);
        for (int x = 0; x <= 10; x++) {
            for (int y = 0; y <= 2; y++) {
                for (int z = 2; z <= 4; z++) {
                    boolean inside = x >= 1 && x <= 9 && z == 3 && y <= 1;
                    if (!inside) {
                        level.setBlock(base.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2);
                    }
                }
            }
        }
        for (int y = 0; y <= 1; y++) {
            level.setBlock(base.offset(5, y, 3), HeldLight.LIGHT.defaultBlockState(), 2);
        }
        Path through = path(level, fromPos, toPos);
        for (int y = 0; y <= 1; y++) {
            level.setBlock(base.offset(5, y, 3), Blocks.STONE.defaultBlockState(), 2);
        }
        Path blocked = path(level, fromPos, toPos);
        report(src, "zombie path through a corridor with light blocks across it exists and reaches the target (stone there: no path)",
                through != null && through.canReach() && (blocked == null || !blocked.canReach()),
                "light=" + (through == null ? "none" : "reach=" + through.canReach()) + " stone="
                        + (blocked == null ? "none" : "reach=" + blocked.canReach()));
        report(src, "light block is pathfindable on land and in air",
                light.isPathfindable(PathComputationType.LAND) && light.isPathfindable(PathComputationType.AIR), "");
        for (int x = 0; x <= 10; x++) {
            for (int y = 0; y <= 2; y++) {
                for (int z = 2; z <= 4; z++) {
                    level.setBlock(base.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }

        // Piston: a piston pushes into a light block; it is destroyed (no orphan).
        BlockPos piston = base.offset(6, 0, 6);
        level.setBlock(piston.east(), HeldLight.LIGHT.defaultBlockState(), 2);
        level.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST), 3);
        level.setBlock(piston.south(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);

        // Water: a source above a light block in a closed cell flows into its place.
        BlockPos cell = base.offset(2, 0, 9);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x != 0 || z != 0) {
                    level.setBlock(cell.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
                    level.setBlock(cell.offset(x, 1, z), Blocks.STONE.defaultBlockState(), 2);
                }
            }
        }
        level.setBlock(cell, HeldLight.LIGHT.defaultBlockState(), 2);
        level.setBlock(cell.above(), Blocks.WATER.defaultBlockState(), 3);

        later(level, 12, () -> {
            try {
                BlockState there = level.getBlockEntity(piston.east()) instanceof net.minecraft.world.level.block.piston.PistonMovingBlockEntity moving
                        ? moving.getMovedState() : level.getBlockState(piston.east());
                boolean head = there.is(Blocks.PISTON_HEAD);
                report(src, "piston pushing into a light block: it is destroyed, the piston head (or its moving block) is what is there, no light left",
                        head && !level.getBlockState(piston.east()).is(HeldLight.LIGHT), "state=" + level.getBlockState(piston.east()) + " moved=" + there);
                report(src, "flowing water takes the light block's place: water there, no light left in the cell",
                        !level.getFluidState(cell).isEmpty() && !level.getBlockState(cell).is(HeldLight.LIGHT),
                        "state=" + level.getBlockState(cell) + " fluid=" + level.getFluidState(cell));
                report(src, "no light block left anywhere in the test box",
                        FurnitureDebug.countLights(level, base.offset(5, 1, 6), 8) == 0,
                        "lights=" + FurnitureDebug.countLights(level, base.offset(5, 1, 6), 8));
            } finally {
                cleanup.run();
                cleanFake(fake);
                summary(src, "lightblock");
            }
        });
        say(src, "lightblock: results follow in the log (after about 12 ticks)");
    }
}
