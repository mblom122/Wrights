package com.wrights.job;

import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.platform.Chunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(com.wrights.WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsEnergySave {
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private WrightsGameTestsEnergySave() {
    }

    @GameTest(template = "test_empty")
    public static void generatorChangesSurviveAnImmediateSave(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.COAL_GENERATOR.get());
        CoalGeneratorBlockEntity generator = WrightsGameTestsHelp.blockEntity(helper, AT);
        var power = generator.buffer();
        var chunk = helper.getLevel().getChunkAt(generator.getBlockPos());
        try {
            // A snapshot just cleared the flag. A second save may happen before the next tick.
            Chunks.saved(chunk);
            helper.assertTrue(power.add(100) == 100 && chunk.isUnsaved(), "Generation left a clean chunk");
            Chunks.saved(chunk);
            helper.assertTrue(power.extractEnergy(40, true) == 40 && !chunk.isUnsaved(), "Simulation wrote energy");
            helper.assertTrue(power.extractEnergy(40, false) == 40 && chunk.isUnsaved(), "Extraction left a clean chunk");
            helper.assertTrue(power.getEnergyStored() == 60, "Wrong generator balance");
        } finally {
            Chunks.changed(chunk);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void labChangesSurviveAnImmediateSave(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.RESEARCH_LAB.get());
        ResearchLabBlockEntity lab = WrightsGameTestsHelp.blockEntity(helper, AT);
        var power = lab.power();
        var chunk = helper.getLevel().getChunkAt(lab.getBlockPos());
        try {
            Chunks.saved(chunk);
            int offered = power.receiveEnergy(100, true);
            helper.assertTrue(offered > 0 && !chunk.isUnsaved(), "Unexpected simulated input");
            helper.assertTrue(power.receiveEnergy(100, false) == offered && chunk.isUnsaved(), "Lab input left a clean chunk");
            Chunks.saved(chunk);
            power.set(0);
            helper.assertTrue(chunk.isUnsaved(), "Lab consumption left a clean chunk");
        } finally {
            Chunks.changed(chunk);
        }
        helper.succeed();
    }
}
