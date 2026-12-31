package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsMod;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.platform.Players;

/**
 * The Shift menu, the wheel of tools used last, Storage and the page the menu was closed on, played with the clicks,
 * scrolls and keys the window sends to the game. What each press should lead to is checked and written to the log.
 */
final class DevShotStepsControls {
    private static final int EVERY = 14;
    private static int before;

    /** @param right whether it went as it should, looked at after the picture */
    private record Move(String name, Runnable act, BooleanSupplier right) {
    }

    private DevShotStepsControls() {
    }

    static void add(Map<String, Step> steps) {
        walk(steps, "controls_menu", menu());
        walk(steps, "controls_storage", storage());
        walk(steps, "controls_page", page());
    }

    private static List<Move> menu() {
        Minecraft game = Minecraft.getInstance();
        List<Move> moves = new ArrayList<>();
        moves.add(new Move("shift opens the menu", () -> shift(true), WrightsInput.HOLD_MENU::isOpen));
        moves.add(new Move("the tools", WrightsInput.HOLD_MENU::openTop, () -> WrightsInput.HOLD_MENU.level() == 0));
        moves.add(new Move("link at the top", () -> DevShotStepsChests.pick("link"), () -> "link".equals(WrightsInput.HOLD_MENU.path())));
        moves.add(new Move("one click on link opens its settings", () -> click(0), () -> game.screen instanceof SupplyBindScreen));
        moves.add(closed());
        for (String form : new String[] {"build/shape/box", "build/shape/dome", "build/place/bridge", "dig/quarry"}) {
            moves.add(new Move("shift at " + form, () -> {
                HoldMenuTree.choose(form);
                shift(true);
            }, WrightsInput.HOLD_MENU::isOpen));
            moves.add(new Move("one scroll", () -> scroll(-1), () -> !form.equals(WrightsInput.HOLD_MENU.path())));
            moves.add(new Move("one click", () -> click(0), () -> game.screen != null));
            moves.add(closed());
        }
        moves.add(new Move("shift again", () -> {
            HoldMenuTree.choose("build/shape/box");
            shift(true);
        }, WrightsInput.HOLD_MENU::isOpen));
        moves.add(new Move("scroll and click in one tick", () -> {
            scroll(-1);
            click(0);
        }, () -> game.screen instanceof ShapeTweakScreen));
        moves.add(closed());
        moves.add(new Move("shift once more", () -> shift(true), WrightsInput.HOLD_MENU::isOpen));
        moves.add(new Move("the tools again", WrightsInput.HOLD_MENU::openTop, () -> WrightsInput.HOLD_MENU.level() == 0));
        moves.add(new Move("build", () -> {
            DevShotStepsChests.pick("build");
            click(0);
        }, () -> WrightsInput.HOLD_MENU.level() == 1));
        moves.add(new Move("shift let go", () -> shift(false), () -> !WrightsInput.HOLD_MENU.isOpen()));
        moves.add(new Move("the wheel of tools used last", () -> {
            for (String path : new String[] {"link", "storage/dump", "build/shape/dome", "dig/quarry"}) {
                HoldMenuTree.choose(path);
                WrightsInput.RECENT.use(path);
            }
            shift(true);
            click(2);
        }, () -> WrightsInput.HOLD_MENU.isOpen() && "build/shape/dome".equals(WrightsInput.RECENT.marked())));
        moves.add(new Move("one click there opens the settings", () -> click(0),
                () -> game.screen instanceof ShapeTweakScreen && "build/shape/dome".equals(HoldMenuTree.used())));
        moves.add(closed());
        moves.add(new Move("the wheel at a tool without settings", () -> {
            shift(true);
            click(2);
        }, () -> marked("dig/quarry")));
        moves.add(new Move("scrolled on in it", () -> scroll(-1), () -> marked("storage/dump")));
        moves.add(new Move("one click there takes it and closes", () -> click(0),
                () -> "storage/dump".equals(HoldMenuTree.used()) && game.screen == null && !WrightsInput.HOLD_MENU.isOpen()));
        moves.add(closed());
        moves.add(new Move("the wheel, and shift let go", () -> {
            shift(true);
            click(2);
        }, () -> marked("build/shape/dome")));
        moves.add(new Move("switches to it", () -> shift(false), () -> "build/shape/dome".equals(HoldMenuTree.used()) && game.screen == null));
        // Dome is in use now, and a middle-click without Shift would pick the block looked at as its material.
        moves.add(new Move("shift and middle-click in one tick, with a shape", () -> {
            before = WrightsClientConfig.shapeMaterials().hashCode();
            shift(true);
            click(2);
        }, () -> marked("storage/dump") && before == WrightsClientConfig.shapeMaterials().hashCode()));
        moves.add(closed());
        moves.add(new Move("shift and scroll in one tick", () -> {
            before = Players.slot(game.player.getInventory());
            shift(true);
            scroll(-1);
        }, () -> WrightsInput.HOLD_MENU.isOpen() && Players.slot(game.player.getInventory()) == before));
        moves.add(closed());
        moves.add(new Move("shift and left-click in one tick", () -> {
            shift(true);
            click(0);
        }, () -> game.screen != null || WrightsInput.HOLD_MENU.isOpen()));
        moves.add(closed());
        return moves;
    }

    private static boolean marked(String path) {
        return WrightsInput.HOLD_MENU.isOpen() && path.equals(WrightsInput.RECENT.marked());
    }

    private static List<Move> storage() {
        Minecraft game = Minecraft.getInstance();
        List<Move> moves = new ArrayList<>();
        moves.add(new Move("past a shape and on to storage", () -> {
            HoldMenuTree.choose("info");
            HoldMenuTree.choose("build/shape/dome");
            HoldMenuTree.choose("storage/request");
        }, StorageTool::active));
        moves.add(new Move("storage, looking in the air", () -> {
            HoldMenuTree.choose("storage/dump");
            game.player.setXRot(-80);
            before = Players.slot(game.player.getInventory());
        }, StorageTool::active));
        for (int i = 1; i <= 3; i++) {
            int role = i;
            moves.add(new Move("shift and scroll in the air " + i, () -> shiftScroll(-1), () -> StorageTool.picked() == role && Players.slot(game.player.getInventory()) == before));
        }
        moves.add(new Move("the plain wheel goes along the hotbar", () -> scroll(-1), () -> Players.slot(game.player.getInventory()) != before && !StorageTool.active()));
        moves.add(new Move("and back", () -> key(GLFW.GLFW_KEY_1 + before), () -> StorageTool.active() && StorageTool.picked() == 3));
        moves.add(new Move("over a block", () -> {
            game.player.setXRot(4);
            shiftScroll(1);
        }, () -> StorageTool.active() && StorageTool.picked() == 2));
        moves.add(new Move("out of the world and in again", DevShotStepsControls::relog, StorageTool::active));
        moves.add(new Move("the same role", () -> { }, () -> StorageTool.active() && StorageTool.picked() == 2));
        moves.add(new Move("a shield in the other hand", () -> DevShots.server((player, pos) -> player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD))),
                () -> !game.player.getOffhandItem().isEmpty()));
        moves.add(new Move("what is changed stands clear of its slot", () -> shiftScroll(1), () -> StorageTool.picked() == 1));
        return moves;
    }

    private static List<Move> page() {
        Minecraft game = Minecraft.getInstance();
        List<Move> moves = new ArrayList<>();
        moves.add(new Move("the front page", () -> game.setScreen(MainMenu.front()), () -> page(FrontPage.class)));
        moves.add(new Move("settings, screen", () -> ((MenuFrame) game.screen).open(MainMenu.settings(SettingsViews.Category.SCREEN)), () -> page(SettingsPage.class)));
        String[] names = {"escape", "the menu key", "the inventory key"};
        int[] keys = {GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_E};
        for (int i = 0; i < keys.length; i++) {
            int key = keys[i];
            moves.add(new Move("closed with " + names[i], () -> key(key), () -> game.screen == null));
            moves.add(new Move("opened again", () -> key(GLFW.GLFW_KEY_B), () -> page(SettingsPage.class)));
        }
        moves.add(new Move("jobs, history", () -> {
            game.setScreen(MainMenu.at("jobs"));
            ((MenuFrame) game.screen).open(new HistoryPage());
        }, () -> page(HistoryPage.class)));
        moves.add(new Move("another screen comes", () -> game.setScreen(new ShapeTweakScreen(false)), () -> game.screen instanceof ShapeTweakScreen));
        moves.add(new Move("and is closed", () -> key(GLFW.GLFW_KEY_ESCAPE), () -> !(game.screen instanceof ShapeTweakScreen)));
        moves.add(again(HistoryPage.class));
        moves.add(new Move("the player dies", () -> DevShots.server((player, pos) -> player.kill()), () -> game.screen instanceof DeathScreen));
        moves.add(new Move("and comes back", () -> {
            game.player.respawn();
            game.setScreen(null);
        }, () -> game.player.isAlive() && game.screen == null));
        moves.add(again(HistoryPage.class));
        moves.add(new Move("closed", () -> key(GLFW.GLFW_KEY_ESCAPE), () -> game.screen == null));
        moves.add(new Move("out of the world and in again", DevShotStepsControls::relog, () -> game.screen == null));
        moves.add(again(HistoryPage.class));
        moves.add(new Move("home", () -> ((MenuFrame) game.screen).home(), () -> page(FrontPage.class)));
        moves.add(new Move("closed on the front page", () -> key(GLFW.GLFW_KEY_ESCAPE), () -> game.screen == null));
        moves.add(again(FrontPage.class));
        return moves;
    }

    private static Move again(Class<? extends MenuPage> page) {
        return new Move("the menu key opens " + page.getSimpleName(), () -> {
            if (Minecraft.getInstance().screen == null) {
                key(GLFW.GLFW_KEY_B);
            }
        }, () -> page(page));
    }

    private static Move closed() {
        return new Move("closed again", () -> {
            shift(false);
            if (Minecraft.getInstance().screen != null) {
                key(GLFW.GLFW_KEY_ESCAPE);
            }
        }, () -> Minecraft.getInstance().screen == null && !WrightsInput.HOLD_MENU.isOpen());
    }

    private static boolean page(Class<? extends MenuPage> page) {
        return Minecraft.getInstance().screen instanceof MenuFrame frame && page.isInstance(frame.page());
    }

    /** As the player leaves a world to the title screen and opens it again. */
    private static void relog() {
        Minecraft game = Minecraft.getInstance();
        String world = game.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
        game.tell(() -> {
            game.level.disconnect();
            game.disconnect(new TitleScreen());
            game.createWorldOpenFlows().openWorld(world, () -> WrightsMod.LOGGER.error("QA controls: FAULT the world does not open again"));
        });
    }

    private static void shift(boolean down) {
        Minecraft.getInstance().options.keyShift.setDown(down);
    }

    static void shiftScroll(double way) {
        shift(true);
        scroll(way);
        shift(false);
    }

    /** Pressed and let go of at once, as the window tells it. */
    private static void click(int button) {
        mouse("onPress", new Class<?>[] {long.class, int.class, int.class, int.class}, window(), button, GLFW.GLFW_PRESS, 0);
        mouse("onPress", new Class<?>[] {long.class, int.class, int.class, int.class}, window(), button, GLFW.GLFW_RELEASE, 0);
    }

    static void scroll(double way) {
        mouse("onScroll", new Class<?>[] {long.class, double.class, double.class}, window(), 0.0D, way);
    }

    private static void key(int key) {
        Minecraft.getInstance().keyboardHandler.keyPress(window(), key, 0, GLFW.GLFW_PRESS, 0);
        Minecraft.getInstance().keyboardHandler.keyPress(window(), key, 0, GLFW.GLFW_RELEASE, 0);
    }

    private static long window() {
        return Minecraft.getInstance().getWindow().getWindow();
    }

    static void mouse(String name, Class<?>[] kinds, Object... values) {
        try {
            var method = MouseHandler.class.getDeclaredMethod(name, kinds);
            method.setAccessible(true);
            method.invoke(Minecraft.getInstance().mouseHandler, values);
        } catch (ReflectiveOperationException e) {
            WrightsMod.LOGGER.error("QA controls: FAULT {}", name, e);
        }
    }

    private static void walk(Map<String, Step> steps, String name, List<Move> moves) {
        steps.put(name, new Step((player, pos) -> {
            DevShotStepsMenus.stand(player, pos, Blocks.STONE);
            // What another step left there would keep a tool on when the hotbar moves.
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        }, () -> {
            shift(false);
            WrightsClientConfig.setMenuIntroSeen(true);
            Minecraft.getInstance().getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            Minecraft.getInstance().getToasts().clear();
            Minecraft.getInstance().player.setYRot(0);
            Minecraft.getInstance().player.setXRot(4);
        }, () -> DevShots.burst(moves.size() + 2, EVERY, shot -> {
            if (shot > 1) {
                Move last = moves.get(shot - 2);
                WrightsMod.LOGGER.info("QA controls: {} {} shot {}: {}", last.right().getAsBoolean() ? "ok" : "FAULT", name, shot - 1, last.name());
            }
            if (shot <= moves.size()) {
                moves.get(shot - 1).act().run();
            }
        })));
    }
}
