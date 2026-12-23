package io.github.codingjona.jonacraft.automation;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class JonaCraftAutomation implements ModInitializer {
    public static final String MOD_ID = "jonacraft_automation";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final Block CONTROLLER = new ControllerBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(3.0f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final Item CONTROLLER_ITEM = new BlockItem(CONTROLLER, new Item.Properties());
    public static final BlockEntityType<ControllerBlockEntity> CONTROLLER_ENTITY =
            BlockEntityType.Builder.of(ControllerBlockEntity::new, CONTROLLER).build(null);

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(MOD_ID, path); }

    @Override public void onInitialize() {
        Registry.register(BuiltInRegistries.BLOCK, id("controller"), CONTROLLER);
        Registry.register(BuiltInRegistries.ITEM, id("controller"), CONTROLLER_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("controller"), CONTROLLER_ENTITY);
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(entries -> entries.accept(CONTROLLER_ITEM));
        LOGGER.info("JonaCraft Automation initialized (programmable controller)");
    }
}
