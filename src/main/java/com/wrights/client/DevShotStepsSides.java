package com.wrights.client;

import java.util.Map;
import java.util.Optional;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.logistics.ChestRole;
import com.wrights.network.StoragePayloads;

/**
 * Tags for the sides of a furnace as a player sets them, with the same methods the mouse buttons call: the hints, the light
 * on the sides, the settings with the list of tags, the furnace at work, and a Dump Chest whose role the wheel leaves alone.
 * Development only, see {@link DevShots}.
 */
final class DevShotStepsSides {
    private static final int SHOTS = 24;
    private static final int EVERY = 24;

    private DevShotStepsSides() {
    }

    static void add(Map<String, Step> steps) {
        steps.put("chest_sides", new Step(DevShotStepsSides::scene, WrightsClientState::enterStorage, () -> DevShots.burst(SHOTS, EVERY, DevShotStepsSides::show)));
    }

    private static void scene(ServerPlayer player, BlockPos pos) {
        DevShotStepsChests.scene(player, pos, true);
        var level = player.serverLevel();
        BlockPos at = DevShotStepsChests.base.offset(0, 0, 4);
        level.removeBlockEntity(at.offset(0, 0, -1));
        level.setBlockAndUpdate(at.offset(0, 0, -1), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, Blocks.FURNACE.defaultBlockState());
        DevShotStepsChests.CHESTS.put("furnace", at);
        ((Container) level.getBlockEntity(DevShotStepsChests.CHESTS.get("anything"))).setItem(5, new ItemStack(Items.RAW_IRON, 24));
        BlockPos dump = at.offset(-2, 0, 0);
        level.setBlockAndUpdate(dump, ModBlocks.roleChest(ChestRole.DUMP).get().defaultBlockState());
        DevShotStepsChests.CHESTS.put("dump chest", dump);
    }

    private static void pick(ChestRole role) {
        for (int i = 0; i < StorageTool.ROLES.length; i++) {
            if (StorageTool.ROLES[i] == role) {
                StorageTool.pick(i);
            }
        }
    }

    private static void press(String text) {
        var screen = Minecraft.getInstance().screen;
        if (screen != null) {
            for (var child : java.util.List.copyOf(screen.children())) {
                if (child instanceof net.minecraft.client.gui.components.AbstractButton button && button.getMessage().getString().equals(text)) {
                    button.onPress();
                    return;
                }
            }
        }
        WrightsMod.LOGGER.error("QA sides: no button \"{}\" on {}", text, screen);
    }

    private static void show(int shot) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockPos furnace = DevShotStepsChests.CHESTS.get("furnace");
        BlockPos aimed = StorageTool.aimed(minecraft);
        switch (shot) {
            case 1 -> {
                pick(ChestRole.REQUEST);
                DevShotStepsChests.look(0.5D, 2.3D, 16.0F);
            }
            case 2, 4 -> StorageTool.use(aimed);
            case 3 -> DevShotStepsChests.look(0.5D, 2.3D, 35.0F);
            case 5 -> {
                for (var line : Map.of("raw_iron", 32, "coal", 8).entrySet()) {
                    PacketDistributor.sendToServer(new StoragePayloads.SetWant(furnace, ResourceLocation.parse("minecraft:" + line.getKey()), line.getValue(), 1));
                }
                pick(ChestRole.DUMP);
            }
            case 6 -> StorageTool.use(aimed);
            case 7 -> pick(ChestRole.REQUEST);
            case 8 -> StorageTool.settings(furnace);
            case 9 -> press("+ Add tag");
            case 10 -> press("Supply");
            case 11 -> press("Back");
            case 12 -> press("Remove this tag");
            case 13 -> {
                minecraft.setScreen(null);
                DevShotStepsChests.look(1.9D, 2.5D, 25.0F);
            }
            case 14 -> DevShotStepsChests.look(0.5D, 2.3D, 35.0F);
            case 15 -> StorageTool.click(minecraft);
            case 16 -> DevShotStepsChests.look(-1.5D, 2.3D, 30.0F);
            case 17 -> StorageTool.scroll(minecraft, 1);
            case 18 -> {
                DevShotStepsChests.look(2.5D, 4.5D, 4.0F);
                // Fewer rows, so that the furnace is on the first page.
                DevShots.server((player, pos) -> java.util.stream.Stream.of("metals", "stone", "supply", "request")
                        .forEach(name -> com.wrights.logistics.StorageNets.untag(player, player.serverLevel(), DevShotStepsChests.CHESTS.get(name), false)));
            }
            case 19 -> DevShotStepsChests.openPort();
            case 20 -> {
                if (minecraft.screen instanceof WrightportScreen port) {
                    StorageTool.openPage(port.getMenu().pos());
                }
            }
            case 22 -> DevShotStepsChests.tapChest("furnace");
            default -> {
            }
        }
        DevShots.server((player, pos) -> {
            var level = player.serverLevel();
            var tag = com.wrights.logistics.StorageNets.tagAt(level, furnace);
            var inside = (Container) level.getBlockEntity(furnace);
            WrightsMod.LOGGER.info("QA sides: shot {}, aimed {}, the furnace holds {} / {} / {}, tags {}", shot, Optional.ofNullable(aimed), inside.getItem(0), inside.getItem(1), inside.getItem(2),
                    tag == null ? "none" : tag.tags());
        });
    }
}
