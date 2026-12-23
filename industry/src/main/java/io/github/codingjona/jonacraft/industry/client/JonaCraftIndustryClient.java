package io.github.codingjona.jonacraft.industry.client;

import io.github.codingjona.jonacraft.industry.IndustryConfig;

import io.github.codingjona.jonacraft.industry.HandMillBlock;
import io.github.codingjona.jonacraft.industry.ProcessingBlockEntity;
import io.github.codingjona.jonacraft.industry.JonaCraftIndustry;
import io.github.codingjona.jonacraft.industry.PowerGaugeBlock;
import io.github.codingjona.jonacraft.industry.PowerGaugeBlockEntity;
import io.github.codingjona.jonacraft.industry.ReductionGearBlock;
import io.github.codingjona.jonacraft.industry.ShaftBlock;
import io.github.codingjona.jonacraft.industry.WindRotorBlock;
import io.github.codingjona.jonacraft.industry.WindRotorBlockEntity;
import io.github.codingjona.jonacraft.industry.ShaftBlockEntity;
import io.github.codingjona.jonacraft.industry.WaterWheelBlock;
import io.github.codingjona.jonacraft.industry.WaterWheelBlockEntity;
import io.github.codingjona.jonacraft.industry.logic.GearPose;
import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.MillMotion;
import io.github.codingjona.jonacraft.industry.logic.PowerGauge;
import io.github.codingjona.jonacraft.industry.logic.SpinMotion;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Client entrypoint of the Industry module; the only place that references client-only classes. */
public final class JonaCraftIndustryClient implements ClientModInitializer {
    /** Turning parts are not part of any blockstate, so they are requested as extra models. */
    public static ResourceLocation rotorModel(String block) {
        return JonaCraftIndustry.id("block/" + block + "_rotor");
    }

    /** The second, larger rotor of a block with two: {@code <block>_rotor_big}, the file name the models use. */
    public static ResourceLocation bigRotorModel(String block) {
        return JonaCraftIndustry.id("block/" + block + "_rotor_big");
    }

    @Override public void onInitializeClient() {
        // Belt loops start only within range of the camera (the listener), not of any player.
        io.github.codingjona.jonacraft.industry.BeltBlockEntity.listener = (x, y, z, range) -> {
            net.minecraft.client.Camera camera = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera();
            return camera.isInitialized() && camera.getPosition().distanceToSqr(x, y, z) <= range * range;
        };
        // The local player is carried by a running hand mill here, on their own client (see TurntableClient).
        ClientTickEvents.START_CLIENT_TICK.register(TurntableClient::tick);
        MenuScreens.register(JonaCraftIndustry.HAND_MILL_MENU, ProcessingScreen::new);
        MenuScreens.register(JonaCraftIndustry.SAW_BENCH_MENU, ProcessingScreen::new);
        MenuScreens.register(JonaCraftIndustry.SCREW_PRESS_MENU, ProcessingScreen::new);
        BlockEntityRenderers.register(JonaCraftIndustry.SCREW_PRESS_ENTITY, context ->
                new RotatingPartRenderer<>(rotorModel(IndustryIds.SCREW_PRESS), JonaCraftIndustryClient::aimPress));
        // The gauge draws two turning parts: its needle, and a piece of shaft running through the housing.
        BlockEntityRenderers.register(JonaCraftIndustry.POWER_GAUGE_ENTITY, context -> {
            RotatingPartRenderer<PowerGaugeBlockEntity> needle =
                    new RotatingPartRenderer<>(rotorModel(IndustryIds.POWER_GAUGE), JonaCraftIndustryClient::aimNeedle);
            RotatingPartRenderer<PowerGaugeBlockEntity> axle =
                    new RotatingPartRenderer<>(rotorModel(IndustryIds.SHAFT), JonaCraftIndustryClient::aimGaugeAxle);
            // Axle first, then the needle in front of it; the part distance applies (see CompositeRenderer).
            return new CompositeRenderer<>(List.of(axle, needle));
        });
        BlockEntityRenderers.register(JonaCraftIndustry.BELT_ENTITY, BeltRenderer::new);
        BlockEntityRenderers.register(JonaCraftIndustry.SAW_BENCH_ENTITY, context ->
                new RotatingPartRenderer<>(rotorModel(IndustryIds.SAW_BENCH), JonaCraftIndustryClient::aimSaw));
        ModelLoadingPlugin.register(context -> {
            for (String block : IndustryIds.ROTOR_BLOCKS) context.addModels(rotorModel(block));
            context.addModels(bigRotorModel(IndustryIds.REDUCTION_GEAR));
        });
        BlockEntityRenderers.register(JonaCraftIndustry.WIND_ROTOR_ENTITY, context ->
                new RotatingPartRenderer<>(rotorModel(IndustryIds.WIND_ROTOR), JonaCraftIndustryClient::aimWindRotor,
                        IndustryConfig.clientDetail().wheelDistance()));
        BlockEntityRenderers.register(JonaCraftIndustry.HAND_MILL_ENTITY, context ->
                new RotatingPartRenderer<>(rotorModel(IndustryIds.HAND_MILL), JonaCraftIndustryClient::aimMill));
        BlockEntityRenderers.register(JonaCraftIndustry.SHAFT_ENTITY, context ->
                new RotatingPartRenderer<>(rotorModel(IndustryIds.SHAFT), JonaCraftIndustryClient::aimShaft));
        // One rotor model (an axle with a gear near each end), drawn once along each of the three axes.
        BlockEntityRenderers.register(JonaCraftIndustry.GEARBOX_ENTITY, context -> {
            List<RotatingPartRenderer<ShaftBlockEntity>> axles = List.of(
                    new RotatingPartRenderer<>(rotorModel(IndustryIds.GEARBOX), (box, partial, turn) -> aimGear(box, partial, turn, Direction.Axis.X)),
                    new RotatingPartRenderer<>(rotorModel(IndustryIds.GEARBOX), (box, partial, turn) -> aimGear(box, partial, turn, Direction.Axis.Y)),
                    new RotatingPartRenderer<>(rotorModel(IndustryIds.GEARBOX), (box, partial, turn) -> aimGear(box, partial, turn, Direction.Axis.Z)));
            return new CompositeRenderer<>(axles);
        });
        // The reduction gear: the small half turns with its shaft, the big half at half that speed.
        BlockEntityRenderers.register(JonaCraftIndustry.REDUCTION_GEAR_ENTITY, context -> new CompositeRenderer<>(List.of(
                new RotatingPartRenderer<ShaftBlockEntity>(rotorModel(IndustryIds.REDUCTION_GEAR),
                        (gear, partial, turn) -> aimReduction(gear, partial, turn, 1.0f)),
                new RotatingPartRenderer<ShaftBlockEntity>(bigRotorModel(IndustryIds.REDUCTION_GEAR),
                        (gear, partial, turn) -> aimReduction(gear, partial, turn, 0.5f)))));
        // The wheel is three blocks across; it stays visible from further away than small parts (128 on balanced).
        BlockEntityRenderers.register(JonaCraftIndustry.WATER_WHEEL_ENTITY, context ->
                new RotatingPartRenderer<>(rotorModel(IndustryIds.WATER_WHEEL), JonaCraftIndustryClient::aimWheel,
                        IndustryConfig.clientDetail().wheelDistance()));
    }

    /** The rotor model lies along Y like a shaft; the state rotation lays it along the block's horizontal axis. */
    private static boolean aimWindRotor(WindRotorBlockEntity rotor, float partialTick, RotatingPartRenderer.Turn turn) {
        BlockState state = rotor.getBlockState();
        if (!state.hasProperty(WindRotorBlock.AXIS) || rotor.getLevel() == null) return false;
        SpinMotion motion = rotor.motion();
        motion.advance(rotor.getLevel().getGameTime());
        turn.degrees = motion.angle(partialTick);
        turn.stateX = 90.0f;
        turn.stateY = state.getValue(WindRotorBlock.AXIS) == Direction.Axis.X ? 90.0f : 0.0f;
        return true;
    }

    /** Runner stone and crank: clockwise seen from above, around the vertical axis through the block centre. */
    private static boolean aimMill(ProcessingBlockEntity mill, float partialTick, RotatingPartRenderer.Turn turn) {
        BlockState state = mill.getBlockState();
        if (!state.hasProperty(HandMillBlock.FACING) || mill.getLevel() == null) return false;
        MillMotion motion = mill.motion();
        motion.advance(mill.getLevel().getGameTime());
        turn.degrees = -motion.angle(partialTick);
        turn.stateY = horizontalStateY(state.getValue(HandMillBlock.FACING));
        return true;
    }

    /**
     * Saw blade and arbor: around the left-right axis of the bench (where the shafts connect), through the
     * arbor at (8, 7, 8) pixels, three times as fast as a millstone.
     */
    private static boolean aimSaw(ProcessingBlockEntity bench, float partialTick, RotatingPartRenderer.Turn turn) {
        BlockState state = bench.getBlockState();
        if (!state.hasProperty(HandMillBlock.FACING) || bench.getLevel() == null) return false;
        MillMotion motion = bench.motion();
        motion.advance(bench.getLevel().getGameTime());
        turn.axis = Direction.Axis.X;
        turn.pivotY = 7.0f / 16.0f;
        turn.degrees = motion.angle(partialTick) * 3.0f;
        turn.stateY = horizontalStateY(state.getValue(HandMillBlock.FACING));
        return true;
    }

    /**
     * Screw, gear and pressing plate of the press: around the vertical axis through the block centre, at
     * half the millstone's pace, so the heavy screw visibly turns slower than the mill.
     */
    private static boolean aimPress(ProcessingBlockEntity press, float partialTick, RotatingPartRenderer.Turn turn) {
        BlockState state = press.getBlockState();
        if (!state.hasProperty(HandMillBlock.FACING) || press.getLevel() == null) return false;
        MillMotion motion = press.motion();
        motion.advance(press.getLevel().getGameTime());
        turn.degrees = -motion.angle(partialTick) * 0.5f;
        turn.stateY = horizontalStateY(state.getValue(HandMillBlock.FACING));
        return true;
    }

    /**
     * Gauge needle: around the axis through the dial (Z as authored facing north), pivot at (8, 7, 2.75)
     * pixels. Positive degrees turn it clockwise as seen from the front; it eases towards the synced value.
     */
    private static boolean aimNeedle(PowerGaugeBlockEntity gauge, float partialTick, RotatingPartRenderer.Turn turn) {
        BlockState state = gauge.getBlockState();
        if (!state.hasProperty(PowerGaugeBlock.FACING) || gauge.getLevel() == null) return false;
        PowerGauge.Needle needle = gauge.needle();
        needle.setPower(gauge.enabled() ? gauge.reading().force() : 0);
        needle.advance(gauge.getLevel().getGameTime());
        turn.axis = Direction.Axis.Z;
        turn.pivotX = 8.0f / 16.0f;
        turn.pivotY = 7.0f / 16.0f;
        turn.pivotZ = 2.75f / 16.0f;
        turn.degrees = needle.angle(partialTick);
        turn.stateY = horizontalStateY(state.getValue(PowerGaugeBlock.FACING));
        return true;
    }

    /** The shaft rotor laid along the gauge's shaft axis, turning like the shafts beside it. */
    private static boolean aimGaugeAxle(PowerGaugeBlockEntity gauge, float partialTick, RotatingPartRenderer.Turn turn) {
        BlockState state = gauge.getBlockState();
        if (!state.hasProperty(PowerGaugeBlock.FACING) || gauge.getLevel() == null) return false;
        SpinMotion motion = gauge.motion();
        motion.setPower(gauge.reading().power(), gauge.reading().gear());
        motion.advance(gauge.getLevel().getGameTime());
        turn.degrees = motion.angle(partialTick);
        turn.stateX = 90.0f;
        turn.stateY = PowerGaugeBlock.shaftAxis(state) == Direction.Axis.X ? 90.0f : 0.0f;
        return true;
    }

    /** The shaft model lies along Y; the blockstate rotations are those of a log. */
    private static boolean aimShaft(ShaftBlockEntity shaft, float partialTick, RotatingPartRenderer.Turn turn) {
        BlockState state = shaft.getBlockState();
        if (!state.hasProperty(ShaftBlock.AXIS) || shaft.getLevel() == null) return false;
        SpinMotion motion = shaft.motion();
        motion.advance(shaft.getLevel().getGameTime());
        turn.degrees = motion.angle(partialTick);
        Direction.Axis axis = state.getValue(ShaftBlock.AXIS);
        turn.stateX = axis == Direction.Axis.Y ? 0.0f : 90.0f;
        turn.stateY = axis == Direction.Axis.X ? 90.0f : 0.0f;
        return true;
    }

    /**
     * One of the gearbox's three axles. The rotor model lies along Y and is laid over like a shaft; the
     * axle along Y turns against the other two and half a tooth ahead, as meshing gears do.
     */
    private static boolean aimGear(ShaftBlockEntity box, float partialTick, RotatingPartRenderer.Turn turn, Direction.Axis axis) {
        if (box.getLevel() == null) return false;
        SpinMotion motion = box.motion();
        motion.advance(box.getLevel().getGameTime());
        float angle = motion.angle(partialTick);
        turn.degrees = axis == Direction.Axis.Y ? 22.5f - angle : angle;
        turn.stateX = axis == Direction.Axis.Y ? 0.0f : 90.0f;
        turn.stateY = axis == Direction.Axis.X ? 90.0f : 0.0f;
        return true;
    }

    /**
     * One half of the reduction gear. The models are authored along Y with the big wheel up; the blockstate
     * rotations are those of its {@code facing} variants. The big half turns at {@code ratio} (half) of the
     * small half, which turns like the shafts before it.
     */
    private static boolean aimReduction(ShaftBlockEntity gear, float partialTick, RotatingPartRenderer.Turn turn, float ratio) {
        BlockState state = gear.getBlockState();
        if (!state.hasProperty(ReductionGearBlock.FACING) || gear.getLevel() == null) return false;
        SpinMotion motion = gear.motion();
        motion.advance(gear.getLevel().getGameTime());
        turn.degrees = motion.angle(partialTick) * ratio;
        Direction facing = state.getValue(ReductionGearBlock.FACING);
        turn.stateX = GearPose.stateX(facing.getSerializedName());
        turn.stateY = GearPose.stateY(facing.getSerializedName());
        return true;
    }

    /** The wheel model has its axle along Z; the blockstate turns it by 90 degrees for an X axle. */
    private static boolean aimWheel(WaterWheelBlockEntity wheel, float partialTick, RotatingPartRenderer.Turn turn) {
        BlockState state = wheel.getBlockState();
        if (!state.hasProperty(WaterWheelBlock.AXIS) || wheel.getLevel() == null) return false;
        SpinMotion motion = wheel.motion();
        motion.advance(wheel.getLevel().getGameTime());
        turn.axis = Direction.Axis.Z;
        turn.degrees = motion.angle(partialTick);
        turn.stateY = state.getValue(WaterWheelBlock.AXIS) == Direction.Axis.X ? 90.0f : 0.0f;
        return true;
    }

    /** The "y" of the usual four-way blockstate whose model faces north. */
    static float horizontalStateY(Direction facing) {
        return switch (facing) {
            case EAST -> 90.0f;
            case SOUTH -> 180.0f;
            case WEST -> 270.0f;
            default -> 0.0f;
        };
    }
}
