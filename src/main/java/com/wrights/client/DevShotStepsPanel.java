package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import top.theillusivec4.curios.api.CuriosApi;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsMod;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.dig.DigMode;
import com.wrights.drone.Wrightports;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModItems;
import com.wrights.item.PortItems;
import com.wrights.item.PortUpgrades;
import com.wrights.job.JobManager;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** The panel about the worn port and the help while one is held, each at three sizes of the game's screens. */
final class DevShotStepsPanel {
    private static final Runnable NOTHING = () -> {
    };

    private DevShotStepsPanel() {
    }

    static void add(Map<String, Step> steps) {
        for (int scale : new int[] {2, 3, 4}) {
            // Worn: power only, a core that waits, and one that runs while the wrights dig.
            steps.put("panel_plain_" + scale, new Step((player, pos) -> wear(player, pos, 30_000, false, ItemStack.EMPTY), () -> view(scale, 0), NOTHING));
            steps.put("panel_wait_" + scale, new Step((player, pos) -> wear(player, pos, 32_000, true, ItemStack.EMPTY), () -> view(scale, 0), NOTHING));
            steps.put("panel_job_" + scale, new Step((player, pos) -> {
                wear(player, pos, 230_000, true, ItemStack.EMPTY);
                dig(player);
            }, () -> view(scale, 0), NOTHING));
            for (int corner = 0; corner < 4; corner++) {
                int at = corner;
                // Everything that can be in the way: the controller's help, effects and the chat.
                steps.put("panel_corner" + corner + "_" + scale, new Step((player, pos) -> {
                    wear(player, pos, 230_000, true, new ItemStack(ModItems.CONTROLLER.get()));
                    dig(player);
                    player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 400));
                    player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 400));
                }, () -> {
                    view(scale, at);
                    WrightsHud.wakeKeyHints();
                }, () -> {
                    for (int i = 0; i < 12; i++) {
                        Minecraft.getInstance().gui.getChat().addMessage(Component.literal("Line " + i + " of the chat, about as long as people write here"));
                    }
                    Minecraft.getInstance().gui.setOverlayMessage(Component.translatable("message.wrights.port_wrights_out"), false);
                }));
            }
            steps.put("port_held_" + scale, new Step((player, pos) -> {
                wear(player, pos, 0, false, ItemStack.EMPTY);
                ItemStack port = Wrightports.worn(player).copy();
                CuriosApi.getCuriosInventory(player).ifPresent(handler -> handler.setEquippedCurio(Wrightports.SLOT, 0, ItemStack.EMPTY));
                player.getInventory().setItem(0, port);
            }, () -> view(scale, 0), NOTHING));
            // Clicked with one in the hand, and one worn: they swap, and the game says so over the help.
            steps.put("port_swapped_" + scale, new Step((player, pos) -> {
                wear(player, pos, 120_000, false, ItemStack.EMPTY);
                ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
                PortEnergy.writeItem(port, 200_000);
                player.getInventory().setItem(0, port);
            }, () -> view(scale, 0), () -> Minecraft.getInstance().gameMode.useItem(Minecraft.getInstance().player, InteractionHand.MAIN_HAND)));
            steps.put("panel_settings_" + scale, new Step((player, pos) -> wear(player, pos, 230_000, true, ItemStack.EMPTY), () -> {
                view(scale, 0);
                Minecraft.getInstance().setScreen(MainMenu.at("settings"));
            }, () -> DevShotSteps.press("category/SCREEN")));
        }
    }

    private static void wear(ServerPlayer player, BlockPos pos, int energy, boolean core, ItemStack held) {
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        library.jobsFor(player.getUUID()).stream().filter(job -> !job.finished()).toList().forEach(job -> JobManager.stop(player, job));
        DevShotSteps.wear(player, pos);
        DevShotSteps.research(player, true, ResearchNode.values());
        player.setGameMode(GameType.SURVIVAL);
        player.removeAllEffects();
        ItemStack port = Wrightports.worn(player);
        PortEnergy.writeItem(port, 0);
        NonNullList<ItemStack> items = PortItems.read(port);
        for (int slot = 0; slot < PortItems.MODULE_SLOTS; slot++) {
            items.set(slot, slot == 0 && core ? new ItemStack(ModItems.FUSION_CORE_MODULE.get()) : ItemStack.EMPTY);
        }
        items.set(PortUpgrades.Kind.ENERGY.slot(), new ItemStack(ModItems.ENERGY_UPGRADE.get(), 2));
        PortItems.write(port, items);
        PortEnergy.writeItem(port, energy);
        CuriosApi.getCuriosInventory(player).ifPresent(handler -> handler.setEquippedCurio(Wrightports.SLOT, 0, port));
        player.getInventory().clearContent();
        player.getInventory().setItem(0, held);
    }

    /** A long low wall that takes the wrights longer than the picture. */
    private static void dig(ServerPlayer player) {
        ServerLevel level = Players.level(player);
        BlockPos low = player.blockPosition().offset(-12, 0, -34);
        List<Schematic.Entry> entries = new ArrayList<>();
        for (BlockPos cell : BlockPos.betweenClosed(low, low.offset(23, 5, 23))) {
            level.setBlock(cell, Blocks.STONE.defaultBlockState(), 2);
            entries.add(new Schematic.Entry((short) (cell.getX() - low.getX()), (short) (cell.getY() - low.getY()), (short) (cell.getZ() - low.getZ()), Blocks.STONE.defaultBlockState(), false));
        }
        Schematic schematic = new Schematic(UUID.randomUUID(), "Mine - Quarry", 24, 6, 24, entries, low, low.offset(23, 5, 23), Ids.of(level.dimension()).toString(), 0, 0, 0, true);
        WrightsMod.LOGGER.info("QA: the panel's job started: {}", JobManager.startMine(player, schematic, low, true, DigMode.VOID, "Mine - Quarry", 0));
    }

    private static void view(int scale, int corner) {
        Minecraft game = Minecraft.getInstance();
        game.options.guiScale().set(scale);
        game.resizeDisplay();
        game.options.setCameraType(CameraType.FIRST_PERSON);
        game.options.fov().set(70);
        game.options.hideGui = false;
        Players.select(game.player.getInventory(), 0);
        game.player.setYRot(180F);
        game.player.setXRot(10F);
        game.gui.getChat().clearMessages(true);
        WrightsClientConfig.PORT_PANEL_CORNER.set(corner);
    }
}
