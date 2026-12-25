package com.wrights.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import com.wrights.block.AdvancedAssemblerBlock;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlock;

/**
 * How a cable and a Beam Link reach the machine they are on. Few machines fill their block, so what ends at the edge of the block
 * ends in the air. All in pixels, measured on the models.
 *
 * @param in   how far past the edge a cable goes before it is inside the machine
 * @param down the height it then goes down to, or -1 when it goes straight in
 * @param sink how far a Beam Link itself moves in
 * @param neck how wide the piece is that joins a Beam Link to the machine when it still does not reach
 */
public record PowerJoint(float in, float down, float sink, float neck) {
    public static final PowerJoint NONE = new PowerJoint(0.0F, -1.0F, 0.0F, 0.0F);
    private static final float NECK = 4.4F;
    /** An outlet that is part of the model: the cable goes into it, and the foot of a Beam Link closes round it. */
    private static final PowerJoint OUTLET = straight(0.6F, 1.5F);
    private static final PowerJoint SEAT = straight(4.2F, 3.6F);
    private static final PowerJoint WRIGHTPORT = straight(3.2F, 2.0F);
    private static final PowerJoint COAL_FRONT = straight(2.5F, 1.0F);
    private static final PowerJoint COAL_TOP = new PowerJoint(6.0F, -1.0F, 0.0F, 3.0F);
    private static final PowerJoint ASSEMBLER_BACK = straight(1.0F, 0.0F);
    private static final PowerJoint ASSEMBLER_SIDE = new PowerJoint(1.6F, 5.0F, 0.0F, NECK);
    private static final PowerJoint BASIC_LAB = straight(3.0F, 1.5F);
    private static final PowerJoint BASIC_LAB_TOP = straight(6.8F, 0.0F);
    private static final PowerJoint LAB = straight(1.0F, 0.3F);
    private static final PowerJoint LAB_TOP = straight(4.0F, 0.0F);
    private static final PowerJoint SOLAR = new PowerJoint(7.5F, -1.0F, 0.0F, 2.4F);
    private static final PowerJoint SOLAR_FRONT = new PowerJoint(9.0F, -1.0F, 0.0F, 2.4F);
    private static final PowerJoint UNDER = straight(1.2F, 0.0F);

    private static PowerJoint straight(float in, float sink) {
        return new PowerJoint(in, -1.0F, sink, NECK);
    }

    /** What sits at {@code pos}, on the block that is that way from it. */
    public static PowerJoint at(BlockGetter level, BlockPos pos, Direction toMachine) {
        return of(level.getBlockState(pos.relative(toMachine)), toMachine.getOpposite());
    }

    /** On that side of a machine. */
    public static PowerJoint of(BlockState machine, Direction side) {
        var block = machine.getBlock();
        boolean level = side.getAxis().isHorizontal();
        boolean top = side == Direction.UP;
        boolean front = machine.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && machine.getValue(BlockStateProperties.HORIZONTAL_FACING) == side;
        if (!PowerFaces.open(machine, side)) {
            return NONE;
        }
        if (block instanceof CrystalGeneratorBlock) {
            return level ? OUTLET : top ? SEAT : NONE;
        }
        if (block instanceof CoalGeneratorBlock) {
            return front ? COAL_FRONT : level ? OUTLET : top ? COAL_TOP : NONE;
        }
        if (block instanceof WrightportBlock) {
            return level ? WRIGHTPORT : NONE;
        }
        if (block instanceof AdvancedAssemblerBlock) {
            boolean back = level && machine.getValue(BlockStateProperties.HORIZONTAL_FACING) == side.getOpposite();
            return back ? ASSEMBLER_BACK : level ? ASSEMBLER_SIDE : NONE;
        }
        if (block instanceof SolarPanelBlock) {
            return front ? SOLAR_FRONT : level ? SOLAR : NONE;
        }
        if (machine.is(ModBlocks.BASIC_RESEARCH_LAB.get())) {
            return level ? BASIC_LAB : top ? BASIC_LAB_TOP : UNDER;
        }
        if (machine.is(ModBlocks.RESEARCH_LAB.get())) {
            return level ? LAB : top ? LAB_TOP : NONE;
        }
        return NONE;
    }
}
