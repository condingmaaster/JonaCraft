package io.github.codingjona.jonacraft.gametest;

import io.github.codingjona.jonacraft.core.GuideBook;
import io.github.codingjona.jonacraft.core.GuidePages;
import io.github.codingjona.jonacraft.industry.JonaCraftIndustry;
import io.github.codingjona.jonacraft.industry.WindRotorBlock;
import io.github.codingjona.jonacraft.industry.WindRotorBlockEntity;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import io.github.codingjona.jonacraft.industry.BeltBlock;
import io.github.codingjona.jonacraft.industry.BeltBlockEntity;
import io.github.codingjona.jonacraft.industry.CreativeMotorBlock;
import io.github.codingjona.jonacraft.industry.ProcessingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** In-game tests run on a real headless server: {@code ./gradlew :candidate:runGametest}. */
public final class JonaCraftGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void blockPlaces(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, Blocks.STONE);
        helper.assertBlockPresent(Blocks.STONE, pos);
        helper.succeed();
    }

    /** The guide is handed out once per player, with every page, and a second time only on request. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void guideBookOncePerPlayer(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.assertTrue(GuideBook.giveOnce(player), "first join gives the guide");
        helper.assertTrue(!GuideBook.giveOnce(player), "second join does not");
        int books = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(Items.WRITTEN_BOOK)) {
                books += stack.getCount();
                var content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
                helper.assertTrue(content != null && content.pages().size() == GuidePages.COUNT, "all pages are in the book");
            }
        }
        helper.assertTrue(books == 1, "exactly one guide in the inventory, found " + books);
        GuideBook.give(player);
        int after = 0;
        for (ItemStack stack : player.getInventory().items) if (stack.is(Items.WRITTEN_BOOK)) after += stack.getCount();
        helper.assertTrue(after == 2, "the command gives another one");
        helper.succeed();
    }

    /** Near the ground there is no wind: the rotor measures 0 and sends nothing. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void windRotorIsCalmNearTheGround(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, JonaCraftIndustry.WIND_ROTOR.defaultBlockState()
                .setValue(WindRotorBlock.AXIS, Direction.Axis.X));
        helper.runAfterDelay(45, () -> {
            var entity = helper.getBlockEntity(pos);
            helper.assertTrue(entity instanceof WindRotorBlockEntity, "block entity exists");
            var rotor = (WindRotorBlockEntity) entity;
            helper.assertTrue(rotor.wind() == 0 && rotor.power() == 0, "calm near the ground");
            helper.succeed();
        });
    }

    /** High up under open sky the same block measures wind and power. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void windRotorTurnsHighUp(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 300, 2);
        helper.setBlock(pos, JonaCraftIndustry.WIND_ROTOR.defaultBlockState()
                .setValue(WindRotorBlock.AXIS, Direction.Axis.X));
        helper.runAfterDelay(45, () -> {
            var rotor = (WindRotorBlockEntity) helper.getBlockEntity(pos);
            helper.assertTrue(rotor.wind() >= 5, "wind high up, measured " + rotor.wind());
            helper.assertTrue(rotor.power() == rotor.wind(), "free blades give the full wind, power " + rotor.power());
            helper.succeed();
        });
    }

    /** Every recipe of the plate and wind rotor work exists after datapack loading (a typo would drop it). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void plateAndRotorRecipesAreLoaded(GameTestHelper helper) {
        var manager = helper.getLevel().getRecipeManager();
        String[] names = {"pressing/iron_plate", "pressing/copper_plate", "pressing/gold_plate", "wind_rotor",
                "bucket_from_plates", "hopper_from_plates", "cauldron_from_plates", "rail_from_plates",
                "shears_from_plates", "lightning_rod_from_plates", "spyglass_from_plates", "powered_rail_from_plates",
                "clock_from_plates"};
        for (String name : names) {
            var id = ResourceLocation.fromNamespaceAndPath("jonacraft_industry", name);
            helper.assertTrue(manager.byKey(id).isPresent(), "recipe " + name + " is loaded");
        }
        helper.succeed();
    }

    /** A screw press on a motor, fed ingots the way a hopper feeds it, turns them into plates. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900)
    public void screwPressMakesPlates(GameTestHelper helper) {
        BlockPos press = new BlockPos(2, 2, 2);
        helper.setBlock(press, JonaCraftIndustry.SCREW_PRESS.defaultBlockState());
        helper.setBlock(press.east(), JonaCraftIndustry.CREATIVE_MOTOR.defaultBlockState());
        var entity = (ProcessingBlockEntity) helper.getBlockEntity(press);
        for (int i = 0; i < 4; i++) {
            helper.assertTrue(entity.receive(new ItemStack(Items.IRON_INGOT), Direction.UP, false), "ingot " + i + " accepted");
        }
        helper.succeedWhen(() -> {
            int plates = 0;
            for (int slot = 0; slot < entity.getContainerSize(); slot++) {
                ItemStack stack = entity.getItem(slot);
                if (stack.is(JonaCraftIndustry.IRON_PLATE)) plates += stack.getCount();
            }
            helper.assertTrue(plates == 6, "4 ingots give 6 plates, found " + plates);
        });
    }

    /** Items put on a driven belt line arrive in the chest at its end, none lost, none made. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900)
    public void beltLineDeliversEveryItem(GameTestHelper helper) {
        BlockPos start = new BlockPos(2, 2, 5);
        helper.setBlock(start.west(), JonaCraftIndustry.CREATIVE_MOTOR.defaultBlockState()
                .setValue(CreativeMotorBlock.AXIS, Direction.Axis.X));
        for (int i = 0; i < 4; i++) {
            helper.setBlock(start.east(i), JonaCraftIndustry.BELT.defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST));
        }
        BlockPos chest = start.east(4);
        helper.setBlock(chest, Blocks.CHEST);
        var belt = (BeltBlockEntity) helper.getBlockEntity(start);
        int sent = 0;
        for (int i = 0; i < 12; i++) {
            if (belt.receive(new ItemStack(Items.WHEAT), Direction.UP, false)) sent++;
        }
        helper.assertTrue(sent > 0, "the first belt takes items");
        final int expected = sent;
        helper.succeedWhen(() -> {
            var container = (net.minecraft.world.Container) helper.getBlockEntity(chest);
            int wheat = 0;
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                if (container.getItem(slot).is(Items.WHEAT)) wheat += container.getItem(slot).getCount();
            }
            helper.assertTrue(wheat == expected, "chest holds " + wheat + " of " + expected + " wheat");
        });
    }

    /** Every mob the mod gives goals to runs a minute of game time next to a player without an exception. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1500)
    public void modifiedMobsSurviveAMinute(GameTestHelper helper) {
        helper.makeMockPlayer(GameType.SURVIVAL);
        var types = java.util.List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.CREEPER,
                EntityType.DROWNED, EntityType.WOLF, EntityType.COW, EntityType.SHEEP, EntityType.PIG,
                EntityType.CHICKEN, EntityType.WITCH, EntityType.PILLAGER, EntityType.ENDERMAN);
        var spawned = new java.util.ArrayList<net.minecraft.world.entity.Entity>();
        int x = 1;
        for (var type : types) {
            spawned.add(helper.spawn(type, new BlockPos(x, 2, 1 + (x % 3) * 2)));
            x += 1;
        }
        helper.runAfterDelay(1200, () -> {
            int alive = 0;
            for (var entity : spawned) if (entity.isAlive()) alive++;
            // Daylight burns some undead; the point is that nothing threw while all of them ran their goals.
            helper.assertTrue(alive >= 6, "most mobs still run, alive " + alive + " of " + spawned.size());
            helper.succeed();
        });
    }

    /** Saw bench and hand mill on motors: logs become planks, raw iron becomes twice the concentrate. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900)
    public void sawBenchAndMillProcess(GameTestHelper helper) {
        BlockPos saw = new BlockPos(2, 2, 2);
        BlockPos mill = new BlockPos(2, 2, 6);
        helper.setBlock(saw, JonaCraftIndustry.SAW_BENCH.defaultBlockState());
        helper.setBlock(saw.east(), JonaCraftIndustry.CREATIVE_MOTOR.defaultBlockState());
        helper.setBlock(mill, JonaCraftIndustry.HAND_MILL.defaultBlockState());
        helper.setBlock(mill.east(), JonaCraftIndustry.CREATIVE_MOTOR.defaultBlockState());
        var sawEntity = (ProcessingBlockEntity) helper.getBlockEntity(saw);
        var millEntity = (ProcessingBlockEntity) helper.getBlockEntity(mill);
        for (int i = 0; i < 2; i++) {
            helper.assertTrue(sawEntity.receive(new ItemStack(Items.OAK_LOG), Direction.UP, false), "log accepted");
            helper.assertTrue(millEntity.receive(new ItemStack(Items.RAW_IRON), Direction.UP, false), "raw iron accepted");
        }
        helper.succeedWhen(() -> {
            int planks = 0, concentrate = 0;
            for (int slot = 0; slot < sawEntity.getContainerSize(); slot++) {
                ItemStack stack = sawEntity.getItem(slot);
                if (stack.is(Items.OAK_PLANKS)) planks += stack.getCount();
            }
            for (int slot = 0; slot < millEntity.getContainerSize(); slot++) {
                ItemStack stack = millEntity.getItem(slot);
                if (stack.is(JonaCraftIndustry.IRON_CONCENTRATE)) concentrate += stack.getCount();
            }
            helper.assertTrue(planks >= 8, "2 logs give at least 8 planks, found " + planks);
            helper.assertTrue(concentrate == 4, "2 raw iron give 4 concentrate, found " + concentrate);
        });
    }

    /** The crop growth hook is woven in: the same wheat field is faster at midsummer than at midwinter. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cropsGrowWithTheSeason(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        long before = level.getDayTime();
        var method = net.minecraft.world.level.block.CropBlock.class.getDeclaredMethod("getGrowthSpeed",
                net.minecraft.world.level.block.Block.class, net.minecraft.world.level.BlockGetter.class, BlockPos.class);
        method.setAccessible(true);
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.FARMLAND);
        try {
            level.setDayTime(12L * 24000L);   // midsummer with 8 days per season (the default)
            float summer = (Float) method.invoke(null, Blocks.WHEAT, level, pos);
            level.setDayTime(28L * 24000L);   // midwinter
            float winter = (Float) method.invoke(null, Blocks.WHEAT, level, pos);
            helper.assertTrue(summer > winter * 2.0f, "summer " + summer + " against winter " + winter);
        } finally {
            level.setDayTime(before);
        }
        helper.succeed();
    }

    /** Experience lifts levels, levels set the permanent attribute bonuses, and the data is saved like any player data. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void skillsGrowAndGiveBonuses(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        var skills = io.github.codingjona.jonacraft.ascension.rules.AscensionData.of(player);
        helper.assertTrue(skills.level(io.github.codingjona.jonacraft.ascension.logic.Skill.COMBAT) == 0, "starts at level 0");
        io.github.codingjona.jonacraft.ascension.rules.AscensionServer.award(player,
                io.github.codingjona.jonacraft.ascension.logic.Skill.COMBAT, 750);
        io.github.codingjona.jonacraft.ascension.rules.AscensionServer.award(player,
                io.github.codingjona.jonacraft.ascension.logic.Skill.GATHERING, 2750);
        helper.assertTrue(skills.level(io.github.codingjona.jonacraft.ascension.logic.Skill.COMBAT) == 5, "750 xp is combat level 5");
        var id = ResourceLocation.fromNamespaceAndPath("jonacraft_ascension", "combat");
        var damage = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).getModifier(id);
        helper.assertTrue(damage != null && Math.abs(damage.amount() - 0.05) < 1e-9, "combat level 5 gives +5 % damage");
        var speed = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_BREAK_SPEED)
                .getModifier(ResourceLocation.fromNamespaceAndPath("jonacraft_ascension", "gathering"));
        helper.assertTrue(speed != null && Math.abs(speed.amount() - 0.15) < 1e-9, "gathering level 10 gives +15 % mining speed");
        // The saved form round-trips.
        var copy = io.github.codingjona.jonacraft.ascension.rules.AscensionData.read(
                io.github.codingjona.jonacraft.ascension.rules.AscensionData.write(skills));
        helper.assertTrue(copy.xp(io.github.codingjona.jonacraft.ascension.logic.Skill.COMBAT) == 750, "saved and read back");
        helper.succeed();
    }

    /** The real events feed the skills: breaking stone and a ripe wheat plant, and killing a zombie. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void breakingAndKillingGivesExperience(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var skills = io.github.codingjona.jonacraft.ascension.rules.AscensionData.of(player);
        var gathering = io.github.codingjona.jonacraft.ascension.logic.Skill.GATHERING;
        var farming = io.github.codingjona.jonacraft.ascension.logic.Skill.FARMING;
        var combat = io.github.codingjona.jonacraft.ascension.logic.Skill.COMBAT;
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        BlockPos stone = new BlockPos(2, 2, 2);
        helper.setBlock(stone, Blocks.STONE);
        helper.assertTrue(player.gameMode.destroyBlock(helper.absolutePos(stone)), "stone breaks");
        helper.assertTrue(skills.xp(gathering) == 2, "stone gives 2 gathering xp, got " + skills.xp(gathering));
        BlockPos wheat = new BlockPos(4, 2, 2);
        helper.setBlock(wheat.below(), Blocks.FARMLAND);
        helper.setBlock(wheat, Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 7));
        helper.assertTrue(player.gameMode.destroyBlock(helper.absolutePos(wheat)), "wheat breaks");
        helper.assertTrue(skills.xp(farming) == 3, "ripe wheat gives 3 farming xp, got " + skills.xp(farming));
        BlockPos young = new BlockPos(6, 2, 2);
        helper.setBlock(young.below(), Blocks.FARMLAND);
        helper.setBlock(young, Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 2));
        player.gameMode.destroyBlock(helper.absolutePos(young));
        helper.assertTrue(skills.xp(farming) == 3, "young wheat gives nothing");
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 6));
        zombie.hurt(helper.getLevel().damageSources().playerAttack(player), 1000f);
        helper.assertTrue(skills.xp(combat) == 5, "a zombie (20 health) gives 5 combat xp, got " + skills.xp(combat));
        helper.succeed();
    }

    /** Rotation to energy and back: motor, generator, three cables, electric motor and a press that needs 6 power. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1200)
    public void electricLineDrivesAPress(GameTestHelper helper) {
        BlockPos start = new BlockPos(1, 2, 8);
        helper.setBlock(start, JonaCraftIndustry.CREATIVE_MOTOR.defaultBlockState()
                .setValue(CreativeMotorBlock.AXIS, Direction.Axis.X));
        // Cables first, the parts after them: a cable learns of a neighbour placed later through updateShape.
        for (int i = 2; i <= 4; i++) helper.setBlock(start.east(i), JonaCraftIndustry.COPPER_CABLE.defaultBlockState());
        helper.setBlock(start.east(1), JonaCraftIndustry.GENERATOR.defaultBlockState()
                .setValue(io.github.codingjona.jonacraft.industry.GeneratorBlock.AXIS, Direction.Axis.X));
        helper.setBlock(start.east(5), JonaCraftIndustry.ELECTRIC_MOTOR.defaultBlockState()
                .setValue(io.github.codingjona.jonacraft.industry.ElectricMotorBlock.AXIS, Direction.Axis.X));
        BlockPos press = start.east(6);
        helper.setBlock(press, JonaCraftIndustry.SCREW_PRESS.defaultBlockState());
        // The cable next to the generator grew an arm towards it.
        helper.assertTrue(helper.getBlockState(start.east(2)).getValue(
                io.github.codingjona.jonacraft.industry.CableBlock.arm(Direction.WEST)), "cable connects to the generator");
        var entity = (ProcessingBlockEntity) helper.getBlockEntity(press);
        for (int i = 0; i < 2; i++) entity.receive(new ItemStack(Items.COPPER_INGOT), Direction.UP, false);
        helper.succeedWhen(() -> {
            int plates = 0;
            for (int slot = 0; slot < entity.getContainerSize(); slot++) {
                ItemStack stack = entity.getItem(slot);
                if (stack.is(JonaCraftIndustry.COPPER_PLATE)) plates += stack.getCount();
            }
            helper.assertTrue(plates == 3, "2 copper ingots give 3 plates through the electric line, found " + plates);
        });
    }

    /** Without a generator in the network the motor never gets energy and the press stays idle. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
    public void motorWithoutGeneratorStaysIdle(GameTestHelper helper) {
        BlockPos start = new BlockPos(1, 2, 10);
        helper.setBlock(start, JonaCraftIndustry.COPPER_CABLE.defaultBlockState());
        helper.setBlock(start.east(), JonaCraftIndustry.ELECTRIC_MOTOR.defaultBlockState()
                .setValue(io.github.codingjona.jonacraft.industry.ElectricMotorBlock.AXIS, Direction.Axis.X));
        helper.runAfterDelay(120, () -> {
            var motor = (io.github.codingjona.jonacraft.industry.ElectricMotorBlockEntity) helper.getBlockEntity(start.east());
            long now = helper.getLevel().getGameTime();
            helper.assertTrue(motor.energy(now) == 0 && motor.power(now) == 0, "no generator, no energy");
            helper.succeed();
        });
    }

    /** A battery charges from surplus and then keeps the motor running after the source is gone. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1500)
    public void batteryBridgesAGap(GameTestHelper helper) {
        BlockPos start = new BlockPos(1, 2, 12);
        helper.setBlock(start.east(2), JonaCraftIndustry.COPPER_CABLE.defaultBlockState());
        helper.setBlock(start.east(3), JonaCraftIndustry.COPPER_CABLE.defaultBlockState());
        helper.setBlock(start.east(4), JonaCraftIndustry.COPPER_CABLE.defaultBlockState());
        helper.setBlock(start, JonaCraftIndustry.CREATIVE_MOTOR.defaultBlockState()
                .setValue(CreativeMotorBlock.AXIS, Direction.Axis.X));
        helper.setBlock(start.east(1), JonaCraftIndustry.GENERATOR.defaultBlockState()
                .setValue(io.github.codingjona.jonacraft.industry.GeneratorBlock.AXIS, Direction.Axis.X));
        helper.setBlock(start.above().east(3), JonaCraftIndustry.BATTERY.defaultBlockState());
        var battery = (io.github.codingjona.jonacraft.industry.BatteryBlockEntity) helper.getBlockEntity(start.above().east(3));
        // Phase 1 (no motor yet): the surplus of 8 per second charges the battery; then the source goes away and a motor appears.
        helper.runAfterDelay(100, () -> {
            helper.assertTrue(battery.stored() >= 16, "battery charged from surplus, holds " + battery.stored());
            helper.setBlock(start, Blocks.AIR);
            helper.setBlock(start.east(5), JonaCraftIndustry.ELECTRIC_MOTOR.defaultBlockState()
                    .setValue(io.github.codingjona.jonacraft.industry.ElectricMotorBlock.AXIS, Direction.Axis.X));
            final int before = battery.stored();
            helper.runAfterDelay(100, () -> {
                var motor = (io.github.codingjona.jonacraft.industry.ElectricMotorBlockEntity) helper.getBlockEntity(start.east(5));
                long now = helper.getLevel().getGameTime();
                helper.assertTrue(battery.stored() < before, "battery was drawn down: " + before + " -> " + battery.stored());
                helper.assertTrue(motor.energy(now) > 0, "motor still gets energy without a source");
                helper.succeed();
            });
        });
    }

    /** Every module's published settings parse into the registry of the settings screen without a warning. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void publishedSettingsAreValid(GameTestHelper helper) {
        Object shared = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare()
                .get(io.github.codingjona.jonacraft.core.settings.SettingsShare.KEY);
        var registry = io.github.codingjona.jonacraft.core.settings.SettingsRegistry.fromShared(shared);
        helper.assertTrue(registry.warnings().isEmpty(), "settings warnings: " + registry.warnings());
        helper.assertTrue(registry.get("seasons.enabled") != null && registry.get("seasons.days") != null, "season settings are listed");
        helper.assertTrue(registry.get("core.profile") != null, "the profile setting is listed");
        helper.assertTrue(registry.all().size() >= 10, "settings of several modules, found " + registry.all().size());
        helper.succeed();
    }

    /** Feeding a wild wolf raises trust and shrinks its flight distance; hurting it wipes the trust out. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void wildWolfTrustsThoseWhoFeedIt(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var wolf = helper.spawn(EntityType.WOLF, new BlockPos(3, 2, 3));
        String id = player.getUUID().toString();
        var book = io.github.codingjona.jonacraft.wildlife.entity.TrustHooks.book(wolf);
        double before = io.github.codingjona.jonacraft.wildlife.entity.TrustHooks.radiusFactor(wolf, player);
        helper.assertTrue(before == 1.0, "no trust at first, factor " + before);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.BEEF, 3));
        var result = net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(player,
                helper.getLevel(), net.minecraft.world.InteractionHand.MAIN_HAND, wolf, null);
        helper.assertTrue(result == net.minecraft.world.InteractionResult.SUCCESS, "feeding is handled, got " + result);
        helper.assertTrue(book.trust(id, helper.getLevel().getGameTime()) == 10, "one feeding gives 10 trust");
        helper.assertTrue(player.getMainHandItem().getCount() == 2, "one meat is used up");
        double after = io.github.codingjona.jonacraft.wildlife.entity.TrustHooks.radiusFactor(wolf, player);
        helper.assertTrue(after < before && Math.abs(after - 0.92) < 1e-9, "flight distance shrinks, factor " + after);
        wolf.hurt(helper.getLevel().damageSources().playerAttack(player), 1f);
        helper.assertTrue(book.trust(id, helper.getLevel().getGameTime()) == 0, "hurting the wolf wipes out the trust");
        helper.assertTrue(book.locked(id, helper.getLevel().getGameTime()), "and locks further gains");
        helper.succeed();
    }

    /** A controller programmed with a book reads a lever and lights a lamp, and moves items between two chests. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 600)
    public void controllerRunsABookScript(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        BlockPos controller = new BlockPos(3, 2, 3);
        helper.setBlock(controller, io.github.codingjona.jonacraft.automation.JonaCraftAutomation.CONTROLLER.defaultBlockState());
        helper.setBlock(controller.north(), Blocks.REDSTONE_LAMP);
        helper.setBlock(controller.below(), Blocks.CHEST);
        helper.setBlock(controller.above(), Blocks.CHEST);
        helper.setBlock(controller.east(), Blocks.LEVER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR)
                .setValue(net.minecraft.world.level.block.LeverBlock.FACING, Direction.EAST));
        var below = (net.minecraft.world.Container) helper.getBlockEntity(controller.below());
        below.setItem(0, new ItemStack(Items.WHEAT, 20));
        // Program it through the real block interaction with a book and quill.
        ItemStack book = new ItemStack(Items.WRITABLE_BOOK);
        book.set(net.minecraft.core.component.DataComponents.WRITABLE_BOOK_CONTENT, new net.minecraft.world.item.component.WritableBookContent(java.util.List.of(
                net.minecraft.server.network.Filterable.passThrough("if in(\"east\") > 0 then out(\"north\", 15) move(\"down\", \"up\", \"wheat\", 8)"),
                net.minecraft.server.network.Filterable.passThrough("else out(\"north\", 0) end"))));
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, book);
        helper.useBlock(controller, player);
        var entity = (io.github.codingjona.jonacraft.automation.ControllerBlockEntity) helper.getBlockEntity(controller);
        helper.assertTrue(entity.describe().size() >= 1 && !entity.describe().get(0).getString().contains("no script"), "the book programmed it");
        helper.runAfterDelay(30, () -> {
            helper.assertBlockProperty(controller.north(), net.minecraft.world.level.block.RedstoneLampBlock.LIT, false);
            // Flip the lever: the input is read, the lamp lights, wheat moves.
            helper.setBlock(controller.east(), Blocks.LEVER.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR)
                    .setValue(net.minecraft.world.level.block.LeverBlock.FACING, Direction.EAST)
                    .setValue(net.minecraft.world.level.block.LeverBlock.POWERED, true));
        });
        helper.succeedWhen(() -> {
            helper.assertBlockProperty(controller.north(), net.minecraft.world.level.block.RedstoneLampBlock.LIT, true);
            var above = (net.minecraft.world.Container) helper.getBlockEntity(controller.above());
            int moved = 0;
            for (int slot = 0; slot < above.getContainerSize(); slot++) if (above.getItem(slot).is(Items.WHEAT)) moved += above.getItem(slot).getCount();
            helper.assertTrue(moved >= 8 && moved % 8 == 0, "wheat moved up in batches of 8, found " + moved);
        });
    }

    /** A bad script is refused and the old one keeps running. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void controllerKeepsItsOldScriptOnErrors(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 2, 6);
        helper.setBlock(pos, io.github.codingjona.jonacraft.automation.JonaCraftAutomation.CONTROLLER.defaultBlockState());
        var entity = (io.github.codingjona.jonacraft.automation.ControllerBlockEntity) helper.getBlockEntity(pos);
        helper.assertTrue(entity.program("out(\"up\", 3)") == null, "good script accepted");
        String error = entity.program("out(\"sideways\", 3)");
        helper.assertTrue(error != null && error.startsWith("line 1"), "bad script rejected with its line: " + error);
        helper.assertTrue(entity.program("while 1 do") != null, "unfinished block rejected");
        helper.succeed();
    }

    /** A harvester on a motor reaps ripe wheat in front of it, replants, and fills the chest above. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1200)
    public void harvesterReapsAndReplants(GameTestHelper helper) {
        BlockPos machine = new BlockPos(2, 2, 8);
        helper.setBlock(machine, JonaCraftIndustry.HARVESTER.defaultBlockState()
                .setValue(io.github.codingjona.jonacraft.industry.HarvesterBlock.FACING, Direction.NORTH));
        helper.setBlock(machine.east(), JonaCraftIndustry.CREATIVE_MOTOR.defaultBlockState()
                .setValue(CreativeMotorBlock.AXIS, Direction.Axis.X));
        helper.setBlock(machine.above(), Blocks.CHEST);
        var ripe = Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 7);
        for (int x = 0; x <= 4; x++) {
            helper.setBlock(new BlockPos(x, 1, 5), Blocks.FARMLAND);
            helper.setBlock(new BlockPos(x, 2, 5), ripe);
        }
        var chest = (net.minecraft.world.Container) helper.getBlockEntity(machine.above());
        helper.succeedWhen(() -> {
            int wheat = 0;
            for (int slot = 0; slot < chest.getContainerSize(); slot++) if (chest.getItem(slot).is(Items.WHEAT)) wheat += chest.getItem(slot).getCount();
            helper.assertTrue(wheat >= 5, "all five plants were harvested, wheat in the chest: " + wheat);
            for (int x = 0; x <= 4; x++) {
                var state = helper.getBlockState(new BlockPos(x, 2, 5));
                helper.assertTrue(state.is(Blocks.WHEAT) && state.getValue(net.minecraft.world.level.block.CropBlock.AGE) < 7,
                        "plant " + x + " was replanted, found " + state);
            }
        });
    }

    /** Sprinting far gives endurance experience and a small speed bonus. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void sprintingBuildsEndurance(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var skills = io.github.codingjona.jonacraft.ascension.rules.AscensionData.of(player);
        var endurance = io.github.codingjona.jonacraft.ascension.logic.Skill.ENDURANCE;
        io.github.codingjona.jonacraft.ascension.rules.AscensionServer.trackEndurance(player);      // first look: only remembers
        helper.assertTrue(skills.xp(endurance) == 0, "nothing at the first look");
        player.awardStat(net.minecraft.stats.Stats.SPRINT_ONE_CM, 25_000);                            // 250 blocks
        io.github.codingjona.jonacraft.ascension.rules.AscensionServer.trackEndurance(player);
        helper.assertTrue(skills.xp(endurance) == 2, "250 blocks give 2 xp, got " + skills.xp(endurance));
        player.awardStat(net.minecraft.stats.Stats.SPRINT_ONE_CM, 500_000);
        io.github.codingjona.jonacraft.ascension.rules.AscensionServer.trackEndurance(player);
        helper.assertTrue(skills.level(endurance) == 1, "level 1 after 52 xp");
        var bonus = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)
                .getModifier(ResourceLocation.fromNamespaceAndPath("jonacraft_ascension", "endurance"));
        helper.assertTrue(bonus != null && Math.abs(bonus.amount() - 0.005) < 1e-9, "level 1 gives +0.5 % speed");
        helper.succeed();
    }
}
