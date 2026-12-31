package com.wrights.client;

import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.capabilities.Capabilities;

import com.wrights.WrightsMod;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.item.ModItems;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalNetworks;

/** Every look of Storage in one walk, in three sizes: the front page, the Storage page, Logistics and the Shift menu. */
final class DevShotStepsStorage {
    private static final int EVERY = 24;

    private DevShotStepsStorage() {
    }

    static void add(Map<String, Step> steps) {
        tour(steps, "storage_scale3", 1920, 1080, 3);
        tour(steps, "storage_scale4", 1920, 1080, 4);
        tour(steps, "storage_small", 960, 720, 3);
    }

    /** What is done before each picture. The name of each is written to the log beside its number. */
    private static List<Map.Entry<String, Runnable>> walk() {
        Minecraft game = Minecraft.getInstance();
        return List.of(
                Map.entry("front page", () -> {
                    DevShots.server((player, pos) -> fill(player));
                    game.setScreen(MainMenu.front());
                }),
                Map.entry("chests, off", () -> {
                    DevShots.server((player, pos) -> fill(player));
                    DevShotStepsChests.tapPart("storage");
                }),
                Map.entry("digital storage on", () -> DevShotStepsChests.tapPart("digital/switch")),
                Map.entry("a storage chest", () -> tapChest("metals")),
                Map.entry("add an item", () -> DevShotStepsChests.tapPart("add")),
                Map.entry("an item added", () -> DevShotStepsChests.tapPart("total/minecraft:cobblestone")),
                Map.entry("add done", () -> DevShotStepsChests.tapPart("done")),
                Map.entry("add a tag", () -> DevShotStepsChests.tapPart("add_tag")),
                Map.entry("the tags of an item", () -> DevShotStepsChests.tapPart("total/minecraft:iron_ingot")),
                Map.entry("a tag added", () -> DevShotStepsChests.tapPart("tag/*")),
                Map.entry("all rules", () -> DevShotStepsChests.tapPart("rules")),
                Map.entry("back to the chests", () -> DevShotStepsChests.tapPart("chests")),
                Map.entry("further down the list", () -> DevShotStepsChests.roll(100, 120, -1)),
                Map.entry("at the end of the list", () -> DevShotStepsChests.roll(100, 120, -1)),
                Map.entry("a request chest", () -> tapChest("request")),
                Map.entry("a machine", () -> tapChest("smelter")),
                Map.entry("up the list again", () -> DevShotStepsChests.roll(100, 120, 1)),
                Map.entry("at the top of the list", () -> DevShotStepsChests.roll(100, 120, 1)),
                Map.entry("a dump chest", () -> tapChest("dump")),
                Map.entry("a picture to choose", () -> DevShotStepsChests.tapPart("icon")),
                Map.entry("a picture chosen", () -> DevShotStepsChests.tapPart("total/minecraft:glass")),
                Map.entry("items", () -> DevShotStepsChests.tapPart("tab/items")),
                Map.entry("items, next page", () -> DevShotStepsChests.tapPart("page/next")),
                Map.entry("problems", () -> DevShotStepsChests.tapPart("tab/problems")),
                Map.entry("logistics", () -> DevShotStepsChests.tapPart("logistics")),
                Map.entry("front page with problems", () -> game.setScreen(MainMenu.front())),
                Map.entry("routines", () -> MainMenu.open("routines")),
                Map.entry("shift menu", () -> {
                    game.setScreen(null);
                    DevShots.server((player, pos) -> player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get())));
                    game.options.keyShift.setDown(true);
                }),
                Map.entry("shift menu, Storage", () -> {
                    WrightsInput.HOLD_MENU.openTop();
                    DevShotStepsChests.pick("storage");
                }),
                Map.entry("shift menu, roles", () -> WrightsInput.HOLD_MENU.enter()),
                Map.entry("end", () -> game.options.keyShift.setDown(false)));
    }

    private static void tapChest(String name) {
        DevShotStepsChests.tapPart("chest/" + DevShotStepsChests.chestAt(name).toShortString());
    }

    private static void tour(Map<String, Step> steps, String name, int width, int height, int scale) {
        steps.put(name, new Step(DevShotStepsStorage::scene, () -> {
            Minecraft game = Minecraft.getInstance();
            game.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            game.getToasts().clear();
            game.getWindow().setWindowed(width, height);
            game.options.guiScale().set(scale);
            game.resizeDisplay();
        }, () -> {
            var walk = walk();
            DevShots.burst(walk.size() + 1, EVERY, shot -> {
                var step = walk.get(shot - 1);
                WrightsMod.LOGGER.info("QA storage: {} shot {} is {}", name, shot, step.getKey());
                step.getValue().run();
            });
        }));
    }

    /** The scene of the Storage page with items in the digital storage too, more kinds than one page shows. */
    static void scene(ServerPlayer player, BlockPos pos) {
        var level = Players.level(player);
        // The walk before this one left its chests and its switch.
        var ledger = com.wrights.logistics.StorageLedger.get(player.level().getServer());
        List.copyOf(ledger.ownedBy(player.getUUID())).forEach(old -> ledger.remove(old.pos()));
        ledger.setDigital(player.getUUID(), old -> com.wrights.logistics.DigitalMember.OFF);
        DevShotStepsChests.digitalScene(player, pos);
        var link = SchematicLibrary.get(player.level().getServer()).digital(player.getUUID());
        com.wrights.blueprint.BlueprintSessions.get(player).setDigitalLink(link);
        Map.of("dump", "Front door", "metals", "Metals", "stone", "Stone", "supply", "Glass", "request", "Workbench").forEach((chest, name) -> com.wrights.logistics.StorageBoards.rename(player,
                new com.wrights.network.StoragePayloads.PageRename(GlobalPos.of(level.dimension(), DevShotStepsChests.chestAt(chest)), name)));
        DevShotStepsChests.smelter(player);
        var drive = level.getCapability(Capabilities.ItemHandler.BLOCK, link.pos().pos().east(), net.minecraft.core.Direction.UP);
        for (int slot = 0; drive != null && slot < 5; slot++) {
            drive.insertItem(slot, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:item_storage_cell_16k"))), false);
        }
        player.getInventory().add(new ItemStack(Items.OAK_LOG, 5));
    }

    /** Fills the network, once it has had a moment to join up. Asked twice, since the first time can be too early. */
    private static void fill(ServerPlayer player) {
        var level = Players.level(player);
        var link = SchematicLibrary.get(player.level().getServer()).digital(player.getUUID());
        if (!DigitalNetworks.all(level, link).isEmpty()) {
            return;
        }
        int count = 0;
        for (var item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("minecraft") && ++count <= 280) {
                DigitalNetworks.insert(player, level, link, new ItemStack(item, Math.min(item.getDefaultMaxStackSize(), 1 + count % 64)));
            }
        }
        DigitalNetworks.insert(player, level, link, new ItemStack(Items.COBBLESTONE, 64));
        WrightsMod.LOGGER.info("QA storage: the network is {} and holds {} kinds", DigitalNetworks.online(level, link) ? "on" : "off", DigitalNetworks.all(level, link).size());
    }
}
