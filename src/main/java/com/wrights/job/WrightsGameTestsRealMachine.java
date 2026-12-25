package com.wrights.job;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.logistics.MachineAccess;

/** How real machines of another mod answer when asked for their sides. Runs only where Mekanism is loaded. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsRealMachine {
    private WrightsGameTestsRealMachine() {
    }

    @GameTest(template = "test_empty")
    public static void whatMekanismMachinesAnswer(GameTestHelper helper) {
        if (!ModList.get().isLoaded("mekanism")) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        String[] ids = {"mekanism:energized_smelter", "mekanism:enrichment_chamber", "mekanism:crusher", "mekanism:basic_smelting_factory"};
        for (int i = 0; i < ids.length; i++) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(ids[i]));
            if (block != Blocks.AIR) {
                level.setBlockAndUpdate(helper.absolutePos(new BlockPos(i % 2 * 2, 1, i / 2 * 2)), block.defaultBlockState());
            }
        }
        // A machine answers for its sides once it has been in the world for a moment.
        helper.runAfterDelay(20, () -> {
            for (int i = 0; i < ids.length; i++) {
                BlockPos pos = helper.absolutePos(new BlockPos(i % 2 * 2, 1, i / 2 * 2));
                StringBuilder sides = new StringBuilder();
                for (Direction side : Direction.values()) {
                    var handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
                    sides.append(side).append('=').append(handler == null ? "none" : handler.getSlots() + " slots").append(' ');
                }
                var unsided = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
                helper.assertTrue(!MachineAccess.is(level, pos) || sides.indexOf("up=none") < 0 && sides.indexOf("down=none") < 0,
                        ids[i] + " counts as a machine without a side above and below");
                WrightsMod.LOGGER.info("Real machine: {} is {}, a machine: {}; {}no side={}", ids[i], BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()),
                        MachineAccess.is(level, pos), sides, unsided == null ? "none" : unsided.getSlots() + " slots");
            }
            helper.succeed();
        });
    }

    /**
     * What is no machine is refused the role, whatever its sides answer: bins, tanks, heaters, a personal chest and
     * barrel, a pump, a teleporter and a drive array took items from above as placed, and a bin or tank swallows
     * what it is fed. Passes without a word where Mekanism is not installed.
     */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void mekanismBlocksThatAreNoMachinesAreRefusedTheRole(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "NoBins");
        level.setBlockAndUpdate(helper.absolutePos(new BlockPos(0, 1, 0)), com.wrights.block.ModBlocks.WRIGHTPORT.get().defaultBlockState());
        ((com.wrights.block.WrightportBlockEntity) level.getBlockEntity(helper.absolutePos(new BlockPos(0, 1, 0)))).assignOwner(owner.getUUID(), "NoBins");
        String[] ids = {"basic_bin", "advanced_bin", "elite_bin", "ultimate_bin", "creative_bin", "personal_barrel", "personal_chest", "basic_fluid_tank",
                "advanced_fluid_tank", "elite_fluid_tank", "ultimate_fluid_tank", "creative_fluid_tank", "teleporter", "electric_pump", "seismic_vibrator",
                "fluidic_plenisher", "laser_tractor_beam", "fuelwood_heater", "resistive_heater", "modification_station", "qio_drive_array",
                "energized_smelter", "enrichment_chamber", "crusher", "basic_smelting_factory"};
        BlockPos pos = helper.absolutePos(new BlockPos(2, 1, 2));
        int[] at = {0};
        int[] asked = {0};
        helper.onEachTick(() -> {
            if (level.getGameTime() % 4L != 0L || at[0] > ids.length) {
                return;
            }
            if (at[0] > 0) {
                // The block placed four ticks ago has had time to answer for its sides.
                var said = com.wrights.logistics.StorageNets.tag(owner, level, pos, com.wrights.logistics.ChestRole.MACHINE, com.wrights.logistics.ChestFilter.any()).outcome();
                helper.assertTrue(said == com.wrights.logistics.StorageNets.Outcome.NOT_MACHINE || said == com.wrights.logistics.StorageNets.Outcome.NOT_STORAGE,
                        "mekanism:" + ids[at[0] - 1] + " was offered the Machine role: " + said);
                helper.assertTrue(!MachineAccess.is(level, pos), "mekanism:" + ids[at[0] - 1] + " counts as a machine");
                asked[0]++;
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
            while (at[0] < ids.length && BuiltInRegistries.BLOCK.get(ResourceLocation.parse("mekanism:" + ids[at[0]])) == Blocks.AIR) {
                at[0]++;
            }
            if (at[0] < ids.length) {
                level.setBlockAndUpdate(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("mekanism:" + ids[at[0]])).defaultBlockState());
            }
            at[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(at[0] > ids.length, "Still asking");
            WrightsMod.LOGGER.info("Real machine: {} Mekanism blocks were asked and none was offered the Machine role", asked[0]);
        });
    }
}
