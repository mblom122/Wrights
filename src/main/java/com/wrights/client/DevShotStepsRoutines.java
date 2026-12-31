package com.wrights.client;

import static com.wrights.client.DevShotWalk.move;
import static com.wrights.client.DevShotWalk.over;
import static com.wrights.client.DevShotWalk.tap;

import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.client.DevShotSteps.Step;
import com.wrights.logistics.HaulRoute.Much;
import com.wrights.platform.Players;

/** The lists of routes, harvests and ore orders with their Edit buttons, and each of them edited and saved or not. */
final class DevShotStepsRoutines {
    private static final int EVERY = 22;

    private DevShotStepsRoutines() {
    }

    /** After {@link DevShotStepsOreMap}, whose order it uses. */
    static void add(Map<String, Step> steps) {
        for (int scale = 2; scale <= 4; scale++) {
            steps.put("edit_routes_scale" + scale, DevShotWalk.at(scale, "edit_routes_scale" + scale, EVERY, DevShotStepsLogistics::scene,
                    () -> Minecraft.getInstance().setScreen(MainMenu.at("logistics")), () -> List.of(
                            move("one route", () -> DevShots.server((player, pos) -> {
                                var metals = (Container) Players.level(player).getBlockEntity(DevShotStepsChests.chestAt("metals"));
                                metals.setItem(8, new ItemStack(Items.RAW_IRON, 32));
                                metals.setItem(9, new ItemStack(Items.DIRT, 16));
                                DevShotStepsLogistics.route(player, "Dirt to the furnace", "metals", "smelter", Much.ALL, 0, false, "minecraft:dirt");
                                DevShotStepsLogistics.route(player, "Iron to the furnace", "metals", "smelter", Much.ALL, 0, false, "minecraft:raw_iron");
                                DevShotStepsLogistics.routes(player);
                            })),
                            move("all routes", () -> { }),
                            move("no side takes it", () -> { }),
                            over("Edit under the pointer", "edit/*"),
                            tap("Delete, pressed once", "delete/*"),
                            tap("Delete all, pressed once", "delete_all"),
                            tap("a route edited", "edit/*"),
                            tap("moved down", "down"),
                            tap("where it goes", "to"),
                            over("a side under the pointer", "side/up"),
                            over("All sides under the pointer", "sides/all"),
                            tap("only the top", "side/up"),
                            tap("back on the route", "back"),
                            over("Save under the pointer", "action"),
                            tap("saved", "action"),
                            move("the list a moment later", () -> { }),
                            move("Routines", () -> DevShotSteps.menuPage(RoutinesPage.live())))));
            steps.put("edit_harvest_scale" + scale, DevShotWalk.at(scale, "edit_harvest_scale" + scale, EVERY, DevShotStepsHarvest::several,
                    () -> DevShotSteps.menuPage(HarvestListPage.live()), () -> List.of(
                            tap("a harvest edited", "edit/*"),
                            over("Save with nothing changed", "action"),
                            tap("one wright more", "more"),
                            over("Edit area with a change that is not saved", "area"),
                            tap("who does it", "who"),
                            tap("back", "back"),
                            tap("Delete, pressed once", "delete"),
                            tap("Cancel", "back"))));
            steps.put("edit_order_scale" + scale, DevShotWalk.at(scale, "edit_order_scale" + scale, EVERY, steps.get("ore_orders_" + scale).setup(),
                    () -> DevShotSteps.menuPage(OreOrdersPage.live()), () -> List.of(
                            move("the ore orders", () -> { }),
                            tap("an order edited", "edit/*"),
                            move("the answer is there", () -> { }),
                            tap("one kind less", "remove/*"),
                            over("End order under the pointer", "end"),
                            tap("Cancel", "back"))));
            steps.put("help_scale" + scale, DevShotWalk.at(scale, "help_scale" + scale, 12, DevShotSteps::menuPlayer, () -> help("chests"), () -> List.of(
                    move("chests, further down", () -> down(4)),
                    move("chests, further down again", () -> down(4)),
                    move("chests, near the end", () -> down(40)),
                    move("energy", () -> help("energy")),
                    move("energy, further down", () -> down(4)),
                    move("energy, further down again", () -> down(4)),
                    move("energy, near the end", () -> down(40)))));
        }
    }

    private static void help(String topic) {
        DevShotSteps.menuPage(new HelpPage(key -> Component.translatable(key).getString()).at(topic));
    }

    private static void down(int turns) {
        DevShotWalk.roll(300, 140, -turns);
    }
}
