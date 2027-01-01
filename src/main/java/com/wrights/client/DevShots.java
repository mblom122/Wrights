package com.wrights.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BiConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import com.wrights.WrightsMod;
import com.wrights.platform.Players;
import com.wrights.platform.client.Widgets;

/**
 * Development only, and off unless the environment variable {@code WRIGHTS_QA} is set: opens the
 * world {@code WRIGHTS_QA_WORLD} (default "WrightsQA"), sets up and opens each screen listed in
 * {@code WRIGHTS_QA} (comma separated), saves a screenshot of each as {@code qa_<name>.png} in the
 * run folder's screenshots, and quits. It lets the screens be checked in the real game without a
 * person at the keyboard, and {@link QuietGame} keeps it from their mouse. {@code WRIGHTS_QA_LABEL} is added to the
 * title of the window.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class DevShots {
    private static final String STEPS = System.getenv("WRIGHTS_QA");
    private static boolean opened;
    private static boolean worldOpened;
    /** The question last answered on the way into the world. */
    @org.jetbrains.annotations.Nullable
    private static Screen answered;
    private static int tick;
    private static Deque<String> todo;
    private static String current;
    private static int stepTick;
    private static int burst;
    private static int burstEvery = 1;
    private static int burstShot;
    @org.jetbrains.annotations.Nullable
    private static java.util.function.IntConsumer burstMove;
    /** While this is true the row of pictures goes on, up to 80 of them, so that the next step does not clear away what still runs. */
    static volatile boolean burstHolds;

    private DevShots() {
    }

    private static boolean on() {
        return STEPS != null && !STEPS.isBlank();
    }

    @SubscribeEvent
    public static void onScreen(ScreenEvent.Opening event) {
        if (on() && todo == null) {
            WrightsMod.LOGGER.info("QA: on the way in: {}", event.getNewScreen() == null ? "the world" : event.getNewScreen().getClass().getSimpleName() + ", " + event.getNewScreen().getTitle().getString());
        }
        if (!on() || opened || !(event.getNewScreen() instanceof TitleScreen)) {
            return;
        }
        opened = true;
        Minecraft mc = Minecraft.getInstance();
        if (!QuietGame.start(mc)) {
            mc.stop();
            return;
        }
        int w = Integer.parseInt(System.getenv().getOrDefault("WRIGHTS_QA_W", "1920"));
        int h = Integer.parseInt(System.getenv().getOrDefault("WRIGHTS_QA_H", "1080"));
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(Integer.parseInt(System.getenv().getOrDefault("WRIGHTS_QA_SCALE", "3")));
        mc.options.hideGui = false;
        DevShotHands.resize();
    }

    private static void openWorld(Minecraft minecraft) {
        String world = System.getenv().getOrDefault("WRIGHTS_QA_WORLD", "WrightsQA");
        minecraft.createWorldOpenFlows().openWorld(world, () -> WrightsMod.LOGGER.error("QA: no world {}", world));
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (on() && opened) {
            QuietGame.tick(minecraft);
            // Not while the title screen opens: it would end up on top of what the world asks.
            if (!worldOpened && minecraft.screen instanceof TitleScreen) {
                worldOpened = true;
                openWorld(minecraft);
            }
            upgrade(minecraft);
        }
        if (!on() || minecraft.player == null || minecraft.level == null || minecraft.getSingleplayerServer() == null) {
            return;
        }
        tick++;
        if (todo == null) {
            if (tick < 60) {
                return;
            }
            todo = new ArrayDeque<>();
            for (String step : STEPS.split(",")) {
                if (!step.isBlank()) {
                    todo.add(step.trim());
                }
            }
        }
        if (current == null) {
            current = todo.poll();
            stepTick = 0;
            if (current == null) {
                WrightsMod.LOGGER.info("QA: done");
                minecraft.stop();
                return;
            }
            WrightsMod.LOGGER.info("QA: step {}", current);
        }
        stepTick++;
        DevShotSteps.Step step = DevShotSteps.get(current);
        if (step == null) {
            WrightsMod.LOGGER.error("QA: unknown step {}", current);
            current = null;
            return;
        }
        if (stepTick == 5) {
            if (minecraft.screen != null) {
                minecraft.player.closeContainer();
                minecraft.setScreen(null);
            }
            server(step.setup());
        } else if (stepTick == 25) {
            step.open().run();
        } else if (stepTick == 50) {
            step.after().run();
        } else if (burst > 0 && stepTick > 50) {
            // A row of screenshots instead of one, for things that move.
            if ((stepTick - 50) % burstEvery == 0) {
                String name = String.format("qa_%s_%02d.png", current, burstShot++);
                DevShotHands.picture(name, message -> {
                });
                if (--burst == 0 && burstHolds && burstShot < 80) {
                    burst = 1;
                }
                if (burst == 0) {
                    burstMove = null;
                    current = null;
                } else if (burstMove != null) {
                    burstMove.accept(burstShot);
                }
            }
        } else if (stepTick == 80) {
            String name = "qa_" + current + "_s" + minecraft.options.guiScale().get() + ".png";
            DevShotHands.picture(name,
                    message -> WrightsMod.LOGGER.info("QA: {}", message.getString()));
            current = null;
        }
    }

    /**
     * A world from an older version asks whether to keep a copy first, and newer versions ask whether to go in once it is
     * brought up to date. The world for pictures is a copy already.
     */
    private static void upgrade(Minecraft minecraft) {
        if (minecraft.player != null || minecraft.screen == answered) {
            return;
        }
        String answer = minecraft.screen instanceof BackupConfirmScreen ? "selectWorld.backupJoinSkipButton" : minecraft.screen instanceof ConfirmScreen ? "gui.yes" : null;
        if (answer == null) {
            return;
        }
        for (var child : java.util.List.copyOf(minecraft.screen.children())) {
            if (child instanceof Button button && button.getMessage().getContents() instanceof TranslatableContents label && label.getKey().equals(answer)) {
                answered = minecraft.screen;
                WrightsMod.LOGGER.info("QA: answers {}", answer);
                Widgets.press(button);
                return;
            }
        }
    }

    /** Makes the current step take {@code shots} screenshots, one every {@code every} ticks, as qa_step_00.png and on. */
    static void burst(int shots, int every) {
        burst(shots, every, null);
    }

    /** @param move what happens before each picture but the first, told which one it is */
    static void burst(int shots, int every, @org.jetbrains.annotations.Nullable java.util.function.IntConsumer move) {
        burstMove = move;
        burst = shots;
        burstEvery = every;
        burstShot = 0;
        burstHolds = false;
    }

    /** Runs {@code work} on the server thread with the player and the block two ahead of them. */
    static void server(BiConsumer<ServerPlayer, BlockPos> work) {
        Minecraft minecraft = Minecraft.getInstance();
        MinecraftServer server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            return;
        }
        java.util.UUID id = minecraft.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                work.accept(player, spot(player));
            }
        });
    }

    /** Where screens' blocks go: two blocks south of the player, at their feet. */
    static BlockPos spot(net.minecraft.world.entity.player.Player player) {
        return player.blockPosition().south(2);
    }

    /** Right-clicks the block at the spot, as the player would. */
    static void use() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.gameMode == null) {
            return;
        }
        BlockPos pos = spot(minecraft.player);
        minecraft.gameMode.useItemOn(minecraft.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
    }

    static ServerLevel level(ServerPlayer player) {
        return Players.level(player);
    }
}
