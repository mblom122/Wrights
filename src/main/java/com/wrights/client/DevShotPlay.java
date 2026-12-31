package com.wrights.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import org.lwjgl.glfw.GLFW;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.drone.CraftDeliveries;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.drone.WrightportPlaces;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.learn.Lesson;
import com.wrights.learn.Lessons;
import com.wrights.platform.Players;
import com.wrights.platform.client.ToServer;
import com.wrights.research.ResearchNode;
import com.wrights.platform.client.Keys;

/**
 * Plays the screens of the ports as a player does: clicks where things are drawn, waits, and looks at what came of it. Writes
 * "QA PLAY ok" or "QA PLAY FAILED" for each thing, and takes a picture after it. Development only, see {@link DevShots}.
 */
final class DevShotPlay {
    private record Act(String name, Runnable run, BooleanSupplier worked) {
    }

    private DevShotPlay() {
    }

    static void add(Map<String, Step> steps) {
        play(steps, "play_port", (player, pos) -> {
            DevShotSteps.hangar(player, pos);
            ((WrightportBlockEntity) Players.level(player).getBlockEntity(pos)).setSwarm(crew());
            ready(player);
            DevShotAssembler.forget(player);
            DevShotAssembler.place(player, pos.offset(3, 0, 0), 3, false, 6000L, Direction.NORTH);
        }, DevShots::use, port(true));
        play(steps, "play_personal", (player, pos) -> {
            DevShotSteps.personal(player, pos);
            ItemStack port = player.getMainHandItem().copy();
            Swarm.write(port, crew());
            DevShotAssembler.forget(player);
            DevShotAssembler.place(player, pos.offset(3, 0, 0), 3, false, 6000L, Direction.NORTH);
            player.setItemInHand(InteractionHand.MAIN_HAND, port);
            ready(player);
        }, DevShotSteps::openPersonal, port(false));
        play(steps, "play_research", (player, pos) -> {
            DevShotSteps.hangar(player, pos);
            ((WrightportBlockEntity) Players.level(player).getBlockEntity(pos)).setSwarm(crew());
            DevShotSteps.research(player, true, Arrays.stream(ResearchNode.values()).filter(node -> node != ResearchNode.CHASSIS_VECTOR).toArray(ResearchNode[]::new));
        }, DevShots::use, List.of(new Act("the research link opens the map", () -> click("research"), () -> screen() instanceof MenuFrame frame && frame.page() instanceof ResearchPage)));
        play(steps, "play_spectator", (player, pos) -> {
            DevShotSteps.hangar(player, pos);
            ((WrightportBlockEntity) Players.level(player).getBlockEntity(pos)).setSwarm(crew());
            player.setGameMode(GameType.SPECTATOR);
        }, DevShots::use, List.of(
                new Act("a spectator sees the port", () -> {
                }, () -> screen() instanceof WrightportScreen),
                new Act("a spectator takes nothing", () -> click("take"), () -> swarm(true).units().size() == 3),
                new Act("the lab is put there", () -> {
                    Minecraft.getInstance().player.closeContainer();
                    DevShots.server((player, pos) -> {
                        Players.level(player).setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                        Players.level(player).setBlockAndUpdate(pos, ModBlocks.RESEARCH_LAB.get().defaultBlockState());
                    });
                }, () -> screen() == null),
                new Act("a spectator sees the lab", DevShots::use, () -> screen() instanceof ResearchLabScreen),
                new Act("back to creative", () -> {
                    Minecraft.getInstance().player.closeContainer();
                    DevShots.server((player, pos) -> player.setGameMode(GameType.CREATIVE));
                }, () -> !Minecraft.getInstance().player.isSpectator())));
        play(steps, "play_learn", (player, pos) -> {
            DevShotSteps.menuPlayer(player, pos);
            player.setGameMode(GameType.SURVIVAL);
            player.setExperienceLevels(0);
            player.setExperiencePoints(0);
        }, () -> {
            Minecraft.getInstance().setScreen(MainMenu.front());
            say("Learn has a number", LearnState.news(MainMenu::lock) != 0);
        }, learn());
        play(steps, "play_scan", (player, pos) -> {
            DevShotSteps.wear(player, pos);
            DevShotSteps.research(player, true, ResearchNode.MINING, ResearchNode.SCANNING);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
            Players.level(player).setBlockAndUpdate(pos.below(2), Blocks.DIAMOND_ORE.defaultBlockState());
        }, () -> {
        }, List.of(new Act("a scan finds ore without a module", () -> ToServer.send(new com.wrights.network.BlueprintPayloads.ScanOres()),
                () -> OreMap.count() > 0)));
        for (CameraType camera : new CameraType[] {CameraType.FIRST_PERSON, CameraType.THIRD_PERSON_BACK}) {
            steps.put("dock_" + (camera == CameraType.FIRST_PERSON ? "first" : "third"), new Step((player, pos) -> {
                player.setGameMode(GameType.CREATIVE);
                DevShotSteps.wear(player, pos);
            }, () -> Minecraft.getInstance().options.setCameraType(camera), () -> {
                DevShots.server((player, pos) -> com.wrights.drone.HangarDock.flyIn(player,
                        CraftDeliveries.Hangar.personal(player.getUUID(), WrightportPlaces.CURIO, 0), new Loadout(3, 3, 3, 3)));
                DevShots.burst(20, 4, shot -> {
                    if (shot == 19) {
                        say("the camera is left alone", Minecraft.getInstance().options.getCameraType() == camera
                                && Minecraft.getInstance().getCameraEntity() == Minecraft.getInstance().player && screen() == null);
                        Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON);
                    }
                });
            }));
        }
    }

    private static Swarm crew() {
        return Swarm.EMPTY.addUnit(new Loadout(2, 2, 2, 2), "").addUnit(new Loadout(2, 2, 2, 2), "Berta").addUnit(Loadout.SCOUT, "");
    }

    private static void ready(ServerPlayer player) {
        DevShotSteps.research(player, true, ResearchNode.values());
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).getItem() instanceof WrightItem || player.getInventory().getItem(i).is(ModItems.CARRY_MODULE.get())) {
                player.getInventory().setItem(i, ItemStack.EMPTY);
            }
        }
        player.getInventory().setItem(20, new ItemStack(ModItems.CARRY_MODULE.get(), 2));
    }

    private static List<Act> port(boolean placed) {
        List<Act> acts = new ArrayList<>(List.of(
                new Act("the module goes in", () -> click("module_work"), () -> module(placed) && inBag(ModItems.CARRY_MODULE.get()) == 1),
                new Act("the module comes out", () -> click("module_work"), () -> !module(placed) && inBag(ModItems.CARRY_MODULE.get()) == 2),
                new Act("the bag opens", () -> click("bag"), () -> slot(ModItems.CARRY_MODULE.get()) != null && slot(ModItems.CARRY_MODULE.get()).isActive()),
                new Act("Shift+click in the bag fits the module", () -> {
                    Slot slot = slot(ModItems.CARRY_MODULE.get());
                    ((PortScreen<?>) screen()).slotClicked(slot, slot.index, 0, ClickType.QUICK_MOVE);
                }, () -> module(placed) && inBag(ModItems.CARRY_MODULE.get()) == 1),
                new Act("the bag shuts", () -> Keys.press(screen(), GLFW.GLFW_KEY_ESCAPE, 0, 0), () -> screen() instanceof PortScreen<?> port && !port.picks().bagOpen()),
                new Act("the wright gets a name", () -> {
                    click("name");
                    for (char letter : "Bolt".toCharArray()) {
                        Keys.type(screen(), letter);
                    }
                    Keys.press(screen(), GLFW.GLFW_KEY_ENTER, 0, 0);
                }, () -> swarm(placed).units().getFirst().name().equals("Bolt")),
                new Act("the wright is taken out with its name and module", () -> click("take"), () -> swarm(placed).units().size() == 2 && inBag(ModItems.WRIGHT.get()) == 1
                        && WrightModules.of(slot(ModItems.WRIGHT.get()).getItem()).has(ModuleSlot.WORK) && PortScreen.notice() != null),
                new Act("the free place asks how many", () -> click("bay_2"), () -> area("count_1") != null),
                new Act("the wright is put in again", () -> click("count_1"), () -> swarm(placed).units().size() == 3 && inBag(ModItems.WRIGHT.get()) == 0),
                new Act("the window for adding is shut", () -> {
                    if (area("count_1") != null) {
                        Keys.press(screen(), GLFW.GLFW_KEY_ESCAPE, 0, 0);
                    }
                }, () -> screen() instanceof PortScreen<?> && area("count_1") == null),
                new Act("a right click takes one out", () -> click("bay_1", 1), () -> swarm(placed).units().size() == 2),
                new Act("Shift+click in the bag puts it in", () -> {
                    click("bag");
                    Slot slot = slot(ModItems.WRIGHT.get());
                    ((PortScreen<?>) screen()).slotClicked(slot, slot.index, 0, ClickType.QUICK_MOVE);
                }, () -> swarm(placed).units().size() == 3),
                new Act("the bag shuts again", () -> Keys.press(screen(), GLFW.GLFW_KEY_ESCAPE, 0, 0), () -> screen() instanceof PortScreen<?> port && !port.picks().bagOpen()),
                new Act("the wright is sent to the assembler", () -> click("send"), () -> swarm(placed).units().size() == 2 && area("recall") != null),
                new Act("the wright is called back", () -> click("recall"), () -> area("recall") == null && swarm(placed).units().size() == 3)));
        if (placed) {
            acts.add(new Act("Storage opens its page", () -> click("storage"), () -> screen() instanceof MenuFrame frame && frame.page() instanceof StoragePage));
        }
        return acts;
    }

    private static List<Act> learn() {
        return List.of(
                new Act("Learn opens", () -> menu("learn"), () -> screen() instanceof MenuFrame),
                new Act("the front page is back", () -> Minecraft.getInstance().setScreen(MainMenu.front()), () -> LearnState.news(MainMenu::lock) == 0),
                new Act("a finished lesson gives experience", () -> {
                    Minecraft.getInstance().setScreen(null);
                    DevShots.server((player, pos) -> {
                        Lesson next = Arrays.stream(Lesson.values()).filter(lesson -> lesson.lock(player) == null && !Lessons.get(player.level().getServer()).done(player.getUUID(), lesson)).findFirst().orElseThrow();
                        Lessons.start(player, next);
                        Lessons.did(player, next);
                    });
                }, () -> Minecraft.getInstance().player.experienceLevel > 0 || Minecraft.getInstance().player.experienceProgress > 0));
    }

    private static void menu(String page) {
        MainMenu.open(page);
    }

    // ------------------------------------------------------------------ playing

    /** Three pictures a thing: right after the click, soon after, and when it must have worked. */
    private static void play(Map<String, Step> steps, String name, java.util.function.BiConsumer<ServerPlayer, BlockPos> setup, Runnable open, List<Act> acts) {
        steps.put(name, new Step(setup, open, () -> DevShots.burst(acts.size() * 3 + 1, 14, shot -> {
            int act = (shot - 1) / 3;
            if (act >= acts.size()) {
                return;
            }
            try {
                if ((shot - 1) % 3 == 0) {
                    acts.get(act).run().run();
                } else if ((shot - 1) % 3 == 2) {
                    say(acts.get(act).name(), acts.get(act).worked().getAsBoolean());
                }
            } catch (RuntimeException e) {
                WrightsMod.LOGGER.error("QA PLAY FAILED: {}", acts.get(act).name(), e);
            }
        })));
    }

    private static void say(String what, boolean worked) {
        if (worked) {
            WrightsMod.LOGGER.info("QA PLAY ok: {}", what);
        } else {
            WrightsMod.LOGGER.error("QA PLAY FAILED: {}", what);
        }
    }

    private static net.minecraft.client.gui.screens.Screen screen() {
        return Minecraft.getInstance().screen;
    }

    static AdvancedAssemblerLayout.Area area(String id) {
        return screen() instanceof HoloContainerScreen<?> screen ? screen.onScreen(id) : null;
    }

    private static void click(String id) {
        click(id, 0);
    }

    private static void click(String id, int button) {
        AdvancedAssemblerLayout.Area at = area(id);
        if (at == null) {
            throw new IllegalStateException(id + " is not on the screen");
        }
        double x = at.x() + at.w() / 2.0;
        double y = at.y() + at.h() / 2.0;
        Keys.click(screen(), x, y, button);
        Keys.release(screen(), x, y, button);
    }

    private static Swarm swarm(boolean placed) {
        return ((PortScreen<?>) screen()).swarm();
    }

    private static boolean module(boolean placed) {
        return WrightModules.of(swarm(placed).units().getFirst()).has(ModuleSlot.WORK);
    }

    private static int inBag(net.minecraft.world.item.Item item) {
        return Minecraft.getInstance().player.getInventory().countItem(item);
    }

    private static Slot slot(net.minecraft.world.item.Item item) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player.containerMenu.slots.stream().filter(slot -> slot.container == minecraft.player.getInventory() && slot.getItem().is(item)).findFirst().orElse(null);
    }
}
