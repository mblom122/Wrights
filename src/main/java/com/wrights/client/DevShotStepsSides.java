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
import com.wrights.platform.Players;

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
        settings(steps, "tag_page_scale2", 1280, 720, 2);
        settings(steps, "tag_page_scale3", 1920, 1080, 3);
        settings(steps, "tag_page_scale4", 1920, 1080, 4);
    }

    /** The settings of a furnace, a chest and a block without a tag, in one walk for each size of the window. */
    private static void settings(Map<String, Step> steps, String name, int width, int height, int scale) {
        steps.put(name, new Step((player, pos) -> {
            scene(player, pos);
            com.wrights.research.ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), com.wrights.research.ResearchNode.MACHINE_FEEDING);
            int slot = 0;
            for (var item : java.util.List.of(Items.COAL, Items.CHARCOAL, Items.RAW_IRON, Items.RAW_COPPER, Items.IRON_INGOT, Items.GOLD_INGOT, Items.OAK_PLANKS, Items.SAND, Items.DIAMOND_PICKAXE)) {
                player.getInventory().setItem(9 + slot++ * 2, new ItemStack(item));
            }
        }, () -> {
            Minecraft game = Minecraft.getInstance();
            game.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            game.getToasts().clear();
            game.getWindow().setWindowed(width, height);
            game.options.guiScale().set(scale);
            game.resizeDisplay();
        }, () -> {
            var walk = pages();
            DevShots.burst(walk.size() + 1, EVERY, shot -> {
                var step = walk.get(shot - 1);
                WrightsMod.LOGGER.info("QA sides: {} shot {} is {}", name, shot, step.getKey());
                step.getValue().run();
            });
        }));
    }

    private static java.util.List<Map.Entry<String, Runnable>> pages() {
        Minecraft game = Minecraft.getInstance();
        BlockPos furnace = DevShotStepsChests.CHESTS.get("furnace");
        var at = net.minecraft.core.GlobalPos.of(game.level.dimension(), furnace);
        ResourceLocation iron = ResourceLocation.parse("minecraft:raw_iron");
        return java.util.List.of(
                Map.entry("a furnace without a tag", () -> game.setScreen(TagPage.screen(furnace))),
                Map.entry("the top is chosen", () -> DevShotStepsChests.tapPart("side/up")),
                Map.entry("request there", () -> DevShotStepsChests.tapPart("role/request")),
                Map.entry("raw iron from the inventory", () -> DevShotStepsChests.tapPart("bag/13")),
                Map.entry("thirty-two of it", () -> PacketDistributor.sendToServer(new StoragePayloads.SetAmount(at, 1, false, iron, 32))),
                Map.entry("the groups it is in", () -> DevShotStepsChests.tapPart("kinds")),
                Map.entry("and back", () -> DevShotStepsChests.tapPart("kinds")),
                Map.entry("one more tag", () -> DevShotStepsChests.tapPart("add")),
                Map.entry("for a side", () -> DevShotStepsChests.tapPart("side/west")),
                Map.entry("that takes coal", () -> DevShotStepsChests.tapPart("role/request")),
                Map.entry("coal", () -> DevShotStepsChests.tapPart("bag/9")),
                Map.entry("and a Dump tag", () -> DevShotStepsChests.tapPart("add")),
                Map.entry("below", () -> DevShotStepsChests.tapPart("role/dump")),
                Map.entry("for ingots", () -> DevShotStepsChests.tapPart("bag/17")),
                Map.entry("that leaves eight", () -> PacketDistributor.sendToServer(new StoragePayloads.SetAmount(at, 3, false, ResourceLocation.parse("minecraft:iron_ingot"), 8))),
                Map.entry("all items", () -> DevShotStepsChests.tapPart("search")),
                Map.entry("groups", () -> {
                    DevShotStepsChests.tapPart("back");
                    DevShotStepsChests.tapPart("groups");
                }),
                Map.entry("the first tag again", () -> {
                    DevShotStepsChests.tapPart("back");
                    DevShotStepsChests.tapPart("tag/1");
                }),
                Map.entry("another type for it", () -> DevShotStepsChests.tapPart("change")),
                Map.entry("or not", () -> DevShotStepsChests.tapPart("cancel")),
                Map.entry("coal where it cannot go in", () -> PacketDistributor.sendToServer(new StoragePayloads.SetAmount(at, 1, false, ResourceLocation.parse("minecraft:coal"), 8))),
                Map.entry("and gone again", () -> PacketDistributor.sendToServer(new StoragePayloads.SetAmount(at, 1, false, ResourceLocation.parse("minecraft:coal"), 0))),
                Map.entry("a machine", () -> {
                    PacketDistributor.sendToServer(StoragePayloads.SideEdit.remove(furnace, 2));
                    PacketDistributor.sendToServer(StoragePayloads.SideEdit.remove(furnace, 3));
                    PacketDistributor.sendToServer(StoragePayloads.SideEdit.sides(furnace, 1, com.wrights.logistics.SideTag.ALL));
                    PacketDistributor.sendToServer(StoragePayloads.SideEdit.role(furnace, 1, ChestRole.MACHINE));
                }),
                Map.entry("it is fed iron", () -> DevShotStepsChests.tapPart("bag/13")),
                Map.entry("its fuel", () -> DevShotStepsChests.tapPart("into/fuel")),
                Map.entry("and its fuel is picked", () -> DevShotStepsChests.tapPart("fuel/0")),
                Map.entry("a storage chest", () -> game.setScreen(TagPage.screen(DevShotStepsChests.CHESTS.get("anything")))),
                Map.entry("with a list of its own", () -> DevShotStepsChests.tapPart("mode/pick")),
                Map.entry("one thing it never takes", () -> {
                    DevShotStepsChests.tapPart("slot/0");
                    DevShotStepsChests.tapPart("flip");
                }),
                Map.entry("a request chest", () -> game.setScreen(TagPage.screen(DevShotStepsChests.CHESTS.get("request")))),
                Map.entry("a Dump Chest", () -> game.setScreen(TagPage.screen(DevShotStepsChests.CHESTS.get("dump chest")))),
                Map.entry("end", () -> game.setScreen(null)));
    }

    static void scene(ServerPlayer player, BlockPos pos) {
        DevShotStepsChests.scene(player, pos, true);
        var level = Players.level(player);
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
            case 9 -> DevShotStepsChests.tapPart("add");
            case 10 -> DevShotStepsChests.tapPart("role/supply");
            case 11 -> DevShotStepsChests.tapPart("side/west");
            case 12 -> DevShotStepsChests.tapPart("remove");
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
                        .forEach(name -> com.wrights.logistics.StorageNets.untag(player, Players.level(player), DevShotStepsChests.CHESTS.get(name), false)));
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
            var level = Players.level(player);
            var tag = com.wrights.logistics.StorageNets.tagAt(level, furnace);
            var inside = (Container) level.getBlockEntity(furnace);
            WrightsMod.LOGGER.info("QA sides: shot {}, aimed {}, the furnace holds {} / {} / {}, tags {}", shot, Optional.ofNullable(aimed), inside.getItem(0), inside.getItem(1), inside.getItem(2),
                    tag == null ? "none" : tag.tags());
        });
    }
}
