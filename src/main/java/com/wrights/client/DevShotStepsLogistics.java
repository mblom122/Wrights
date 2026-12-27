package com.wrights.client;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import com.wrights.WrightsMod;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.crew.CrewChoice;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.HaulRoute;
import com.wrights.logistics.HaulRoute.Much;
import com.wrights.logistics.LogisticsBoard;

/** Logistics in one walk, in three sizes: the switches, writing a route, the list with routes in every state, and picking a chest in the world. */
final class DevShotStepsLogistics {
    private static final int EVERY = 24;

    private DevShotStepsLogistics() {
    }

    static void add(Map<String, Step> steps) {
        tour(steps, "logistics_scale3", 1920, 1080, 3);
        tour(steps, "logistics_scale4", 1920, 1080, 4);
        tour(steps, "logistics_small", 960, 720, 3);
    }

    private static List<Map.Entry<String, Runnable>> walk() {
        Minecraft game = Minecraft.getInstance();
        return List.of(
                Map.entry("logistics without routes", () -> game.setScreen(MainMenu.at("logistics"))),
                Map.entry("machines paused", () -> tap("pause/machine")),
                Map.entry("who empties Dump chests", () -> tap("who/dump")),
                Map.entry("logistics again", () -> game.setScreen(MainMenu.at("logistics"))),
                Map.entry("a new route", () -> tap("action")),
                Map.entry("the chests it can come from", () -> tap("from")),
                Map.entry("from Metals", () -> tapChest("metals")),
                Map.entry("and from Stone", () -> tapChest("stone")),
                Map.entry("only Metals", () -> tap("drop/" + DevShotStepsChests.chestAt("stone").toShortString())),
                Map.entry("done with from", () -> tap("back")),
                Map.entry("the chests it can go to", () -> tap("to")),
                Map.entry("to the furnace", () -> tapChest("smelter")),
                Map.entry("only its top", () -> tap("side/up")),
                Map.entry("and its front", () -> tap("side/north")),
                Map.entry("done with to", () -> tap("back")),
                Map.entry("items to carry", () -> tap("item")),
                Map.entry("an item chosen", () -> tap("item/minecraft:cobblestone")),
                Map.entry("back on the route", () -> tap("back")),
                Map.entry("tags to carry", () -> tap("tag")),
                Map.entry("the tags of an item", () -> tap("item/minecraft:oak_planks")),
                Map.entry("a tag chosen", () -> tap("tag/*")),
                Map.entry("the whole route", () -> tap("back")),
                Map.entry("leave a number", () -> tap("much/leave")),
                Map.entry("over half full", () -> tap("much/half")),
                Map.entry("saved", () -> tap("action")),
                Map.entry("one route in the list", () -> DevShots.server((player, pos) -> routes(player))),
                Map.entry("routes in every state", () -> {
                }),
                Map.entry("further down the list", () -> DevShotStepsChests.roll(200, 180, -1)),
                Map.entry("at the end of the list", () -> DevShotStepsChests.roll(200, 180, -3)),
                Map.entry("change a route", () -> DevShotStepsChests.tapPart("row/*", 0.1D, 0.2D)),
                Map.entry("storage with paused chests", () -> MainMenu.open("storage")),
                Map.entry("its problems", () -> tap("tab/problems")),
                Map.entry("the list again", () -> game.setScreen(MainMenu.at("logistics"))),
                Map.entry("both ends in the world", () -> tap("show/*")),
                Map.entry("the world with the ends", () -> game.setScreen(null)),
                Map.entry("picking a chest in the world", () -> {
                    DevShots.server((player, pos) -> player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(com.wrights.item.ModItems.CONTROLLER.get())));
                    RouteAim.start(RouteDraft.fresh(LogisticsPage.heard()), true);
                }),
                Map.entry("the pick with the controller in hand", () -> {
                    if (!RouteAim.active()) {
                        RouteAim.start(RouteDraft.fresh(LogisticsPage.heard()), true);
                    }
                }),
                Map.entry("the chest is picked", () -> RouteAim.click(DevShotStepsChests.chestAt("metals"))),
                Map.entry("done in the world", RouteAim::back),
                Map.entry("end", () -> game.setScreen(null)));
    }

    private static void tap(String id) {
        DevShotStepsChests.tapPart(id);
    }

    private static void tapChest(String name) {
        tap("chest/" + DevShotStepsChests.chestAt(name).toShortString());
    }

    /** Routes that run, wait, lack something, are paused, and one that would go in a circle. */
    private static void routes(ServerPlayer player) {
        route(player, "Stone away", "stone", "supply", Much.LEAVE, 8, false, "minecraft:stone");
        route(player, "Stone back", "supply", "stone", Much.ALL, 0, false, "minecraft:stone");
        route(player, "Glass here", null, "supply", Much.KEEP, 64, false, "minecraft:glass");
        route(player, "Sand clean-up", "sand", "supply", Much.HALF, 0, false);
        route(player, "Diamonds", "metals", "supply", Much.KEEP, 5, false, "minecraft:diamond");
        route(player, "Old one", "metals", "stone", Much.ALL, 0, true);
        LogisticsBoard.ask(player, java.util.Optional.empty());
    }

    private static void route(ServerPlayer player, String name, String from, String to, Much much, int count, boolean paused, String... what) {
        var saved = LogisticsBoard.save(player, new HaulRoute(new UUID(0L, 0L), player.getUUID(), name, from == null ? null : at(player.level(), from), at(player.level(), to),
                java.util.Arrays.stream(what).map(item -> Rule.take(ResourceLocation.parse(item))).toList(), much, count, CrewChoice.EVERYONE, 0, paused, at(player.level(), to)));
        WrightsMod.LOGGER.info("QA logistics: route {} is {}", name, saved);
    }

    private static GlobalPos at(Level level, String chest) {
        return GlobalPos.of(level.dimension(), DevShotStepsChests.chestAt(chest));
    }

    /** The scene of the Storage walk, without the routes of the walk before. */
    private static void scene(ServerPlayer player, BlockPos pos) {
        var book = com.wrights.logistics.StorageLedger.get(player.getServer()).routes();
        List.copyOf(book.routes(player.getUUID())).forEach(old -> book.remove(player.getUUID(), old.id()));
        DevShotStepsStorage.scene(player, pos);
    }

    private static void tour(Map<String, Step> steps, String name, int width, int height, int scale) {
        steps.put(name, new Step(DevShotStepsLogistics::scene, () -> {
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
                WrightsMod.LOGGER.info("QA logistics: {} shot {} is {}", name, shot, step.getKey());
                step.getValue().run();
            });
        }));
    }
}
