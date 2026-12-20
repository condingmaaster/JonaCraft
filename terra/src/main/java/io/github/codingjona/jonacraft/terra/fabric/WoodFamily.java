package io.github.codingjona.jonacraft.terra.fabric;

import io.github.codingjona.jonacraft.terra.TerraIds;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.block.type.BlockSetTypeBuilder;
import net.fabricmc.fabric.api.object.builder.v1.block.type.WoodTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.registry.StrippableBlockRegistry;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.HangingSignItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SignItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CeilingHangingSignBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The thirteen wood blocks of one wood: log, wood, their stripped forms, planks, stairs, slab, fence, fence
 * gate, door, trapdoor, pressure plate and button. Properties follow the vanilla overworld wood sets; block
 * set type and wood type copy oak (sounds, opened by hand) under our own name. The four sign blocks are kept
 * apart in {@link #signBlocks()} because they share two items; boats are not part of a family.
 */
public final class WoodFamily {
    public final TerraIds.Wood ids;
    public final BlockSetType setType;
    public final WoodType woodType;
    private final Map<String, Block> blocks = new LinkedHashMap<>();
    private final Map<String, Block> signs = new LinkedHashMap<>();

    /**
     * Creates the blocks; nothing is registered in the block registry yet.
     *
     * @param plankColour map colour of planks, stripped wood and everything made of planks
     * @param barkColour  map colour of bark
     */
    public WoodFamily(TerraIds.Wood ids, MapColor plankColour, MapColor barkColour) {
        this.ids = ids;
        ResourceLocation typeId = ResourceLocation.fromNamespaceAndPath(TerraIds.MOD_ID, ids.name());
        this.setType = BlockSetTypeBuilder.copyOf(BlockSetType.OAK).register(typeId);
        this.woodType = WoodTypeBuilder.copyOf(WoodType.OAK).register(typeId, setType);

        Block planks = new Block(wooden(plankColour).strength(2.0f, 3.0f));
        blocks.put(ids.log(), pillar(plankColour, barkColour));
        blocks.put(ids.wood(), pillar(barkColour, barkColour));
        blocks.put(ids.strippedLog(), pillar(plankColour, plankColour));
        blocks.put(ids.strippedWood(), pillar(plankColour, plankColour));
        blocks.put(ids.planks(), planks);
        blocks.put(ids.stairs(), new Stairs(planks.defaultBlockState(), BlockBehaviour.Properties.ofFullCopy(planks)));
        blocks.put(ids.slab(), new SlabBlock(wooden(plankColour).strength(2.0f, 3.0f)));
        blocks.put(ids.fence(), new FenceBlock(wooden(plankColour).forceSolidOn().strength(2.0f, 3.0f)));
        blocks.put(ids.fenceGate(), new FenceGateBlock(woodType,
                wooden(plankColour).forceSolidOn().strength(2.0f, 3.0f)));
        blocks.put(ids.door(), new Door(setType, wooden(plankColour).strength(3.0f).noOcclusion()
                .pushReaction(PushReaction.DESTROY)));
        blocks.put(ids.trapdoor(), new Trapdoor(setType, wooden(plankColour).strength(3.0f).noOcclusion()
                .isValidSpawn((state, level, pos, type) -> false)));
        blocks.put(ids.pressurePlate(), new PressurePlate(setType, wooden(plankColour).forceSolidOn()
                .noCollission().strength(0.5f).pushReaction(PushReaction.DESTROY)));
        // Like vanilla wooden buttons: stays pressed for 30 ticks, no map colour, does not catch fire from lava.
        blocks.put(ids.button(), new Button(setType, 30, BlockBehaviour.Properties.of().noCollission()
                .strength(0.5f).pushReaction(PushReaction.DESTROY)));
        // Like the vanilla oak signs: walk-through, strength 1; the block classes take their sound from the
        // wood type. Vanilla's dropsLike(standing sign) must not be used here: it reads the loot table key of
        // the other block immediately, and for a block that is not registered yet that key is
        // minecraft:blocks/air, cached in both blocks (seen on the test server: no drops). The wall blocks
        // have their own loot tables instead.
        signs.put(ids.sign(), new StandingSignBlock(woodType, signProperties(plankColour)));
        signs.put(ids.wallSign(), new WallSignBlock(woodType, signProperties(plankColour)));
        signs.put(ids.hangingSign(), new CeilingHangingSignBlock(woodType, signProperties(plankColour)));
        signs.put(ids.wallHangingSign(), new WallHangingSignBlock(woodType, signProperties(plankColour)));
        if (!blocks.keySet().stream().toList().equals(ids.woodBlocks())
                || !signs.keySet().stream().toList().equals(ids.signBlocks())) {
            throw new IllegalStateException("Wood family " + ids.name() + " differs from its id list");
        }
    }

    /** Sign blocks by path, in {@link TerraIds.Wood#signBlocks()} order. */
    public Map<String, Block> signBlocks() {
        return Collections.unmodifiableMap(signs);
    }

    /**
     * Lets the vanilla sign block entity types accept this family's sign blocks (Fabric injects
     * {@code addSupportedBlock} into {@link BlockEntityType}; without it the block entity would be rejected
     * as invalid for the block). Call after the blocks are registered.
     */
    public void registerSignBlockEntities() {
        BlockEntityType.SIGN.addSupportedBlock(signs.get(ids.sign()));
        BlockEntityType.SIGN.addSupportedBlock(signs.get(ids.wallSign()));
        BlockEntityType.HANGING_SIGN.addSupportedBlock(signs.get(ids.hangingSign()));
        BlockEntityType.HANGING_SIGN.addSupportedBlock(signs.get(ids.wallHangingSign()));
    }

    /** One sign item for the standing and wall block, one hanging sign item; both stack to 16 like vanilla. */
    public Map<String, Item> createSignItems() {
        Map<String, Item> items = new LinkedHashMap<>();
        items.put(ids.sign(), new SignItem(new Item.Properties().stacksTo(16),
                signs.get(ids.sign()), signs.get(ids.wallSign())));
        items.put(ids.hangingSign(), new HangingSignItem(signs.get(ids.hangingSign()),
                signs.get(ids.wallHangingSign()), new Item.Properties().stacksTo(16)));
        return items;
    }

    /** Wood blocks by path, in {@link TerraIds.Wood#woodBlocks()} order. */
    public Map<String, Block> blocks() {
        return Collections.unmodifiableMap(blocks);
    }

    public Block get(String path) {
        Block block = blocks.get(path);
        if (block == null) throw new IllegalArgumentException("Not a block of " + ids.name() + ": " + path);
        return block;
    }

    /** Axe stripping and the vanilla burn values (logs 5/5, planks and plank shapes 5/20). Call after registration. */
    public void registerBehaviour() {
        StrippableBlockRegistry.register(get(ids.log()), get(ids.strippedLog()));
        StrippableBlockRegistry.register(get(ids.wood()), get(ids.strippedWood()));
        FlammableBlockRegistry flammable = FlammableBlockRegistry.getDefaultInstance();
        for (String pillar : ids.pillars()) flammable.add(get(pillar), 5, 5);
        for (String path : new String[] {ids.planks(), ids.stairs(), ids.slab(), ids.fence(), ids.fenceGate()}) {
            flammable.add(get(path), 5, 20);
        }
    }

    private static BlockBehaviour.Properties wooden(MapColor colour) {
        return BlockBehaviour.Properties.of()
                .mapColor(colour)
                .instrument(NoteBlockInstrument.BASS)
                .sound(SoundType.WOOD)
                .ignitedByLava();
    }

    private static BlockBehaviour.Properties signProperties(MapColor colour) {
        return BlockBehaviour.Properties.of()
                .mapColor(colour)
                .forceSolidOn()
                .instrument(NoteBlockInstrument.BASS)
                .noCollission()
                .strength(1.0f)
                .ignitedByLava();
    }

    /** Like a vanilla log: the map colour depends on whether the end grain or the side faces up. */
    private static Block pillar(MapColor end, MapColor side) {
        return new RotatedPillarBlock(BlockBehaviour.Properties.of()
                .mapColor(state -> state.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y ? end : side)
                .instrument(NoteBlockInstrument.BASS)
                .strength(2.0f)
                .sound(SoundType.WOOD)
                .ignitedByLava());
    }

    // Vanilla behaviour; the subclasses only exist because the vanilla constructors are protected.

    private static final class Stairs extends StairBlock {
        Stairs(BlockState base, BlockBehaviour.Properties properties) {
            super(base, properties);
        }
    }

    private static final class Door extends DoorBlock {
        Door(BlockSetType type, BlockBehaviour.Properties properties) {
            super(type, properties);
        }
    }

    private static final class Trapdoor extends TrapDoorBlock {
        Trapdoor(BlockSetType type, BlockBehaviour.Properties properties) {
            super(type, properties);
        }
    }

    private static final class PressurePlate extends PressurePlateBlock {
        PressurePlate(BlockSetType type, BlockBehaviour.Properties properties) {
            super(type, properties);
        }
    }

    private static final class Button extends ButtonBlock {
        Button(BlockSetType type, int ticksToStayPressed, BlockBehaviour.Properties properties) {
            super(type, ticksToStayPressed, properties);
        }
    }
}
