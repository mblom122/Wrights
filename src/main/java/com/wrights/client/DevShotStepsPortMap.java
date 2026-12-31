package com.wrights.client;

import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.drone.WrightLedger;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;

/** Pictures of the map of the placed ports, and of holding one. Development only, see {@link DevShots}. */
final class DevShotStepsPortMap {
    private DevShotStepsPortMap() {
    }

    static void add(Map<String, Step> steps) {
        steps.put("ports_list", new Step(DevShotStepsPortMap::ports, () -> DevShotSteps.menuPage("hangar"), () -> {
        }));
        steps.put("ports_map", new Step(DevShotStepsPortMap::ports, DevShotStepsPortMap::map, () -> {
        }));
        steps.put("ports_map_all", chosen("A port"));
        steps.put("ports_map_off", chosen("Alone"));
        opens(steps, "ports_open_own", null, false);
        opens(steps, "ports_open_placed", "Home", false);
        opens(steps, "ports_open_far", "Iron mine", false);
        opens(steps, "ports_opened", "Sawmill", true);
        opens(steps, "ports_opened_own", null, true);
        steps.put("ports_link_twice", new Step((player, pos) -> {
            DevShotSteps.menuPlayer(player, pos);
            for (int x = 0; x < 2; x++) {
                Players.level(player).setBlockAndUpdate(pos.offset(x, 0, 0), net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
            }
        }, () -> {
            Minecraft.getInstance().setScreen(MainMenu.front());
            MainMenu.open("link_now");
        }, () -> {
            Minecraft game = Minecraft.getInstance();
            for (int x = 0; x < 2; x++) {
                // The button is let go between the two.
                WrightsInput.swallowUse = false;
                BlockPos chest = DevShots.spot(game.player).offset(x, 0, 0);
                game.gameMode.useItemOn(game.player, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(chest), net.minecraft.core.Direction.NORTH, chest, false));
                com.wrights.WrightsMod.LOGGER.info("QA: link {} of 2: linked {}, mode {}", x + 1, chest.equals(WrightsClientState.supplyPos), WrightsClientState.mode);
            }
        }));
        steps.put("ports_stays", new Step(DevShotSteps::hangar, DevShots::use, () -> {
            if (Minecraft.getInstance().screen instanceof PortScreen<?> port) {
                port.swarm().units().forEach(unit -> CrewState.stay(unit.id(), true));
            }
        }));
        steps.put("ports_scale_4", new Step((player, pos) -> {
        }, () -> {
            Minecraft.getInstance().options.guiScale().set(4);
            Minecraft.getInstance().resizeDisplay();
        }, () -> {
        }));
        steps.put("ports_hold", hold(0));
        steps.put("ports_hold_alone", hold(400));
        Step hold = hold(0);
        steps.put("ports_hold_air", new Step((player, pos) -> {
            hold.setup().accept(player, pos);
            Players.teleport(player, Players.level(player), player.getX(), player.getY() + 12, player.getZ(), -50.0F, 8.0F);
        }, hold.open(), hold.after()));
    }

    /** The list with the port of that name chosen, or the one the player wears for null, and with {@code open} its whole screen from there. */
    private static void opens(Map<String, Step> steps, String step, String name, boolean open) {
        steps.put(step, new Step((player, pos) -> {
            ports(player, pos);
            if ("Iron mine".equals(name)) {
                // It has to stand there, as a port that is gone leaves the list when it is chosen.
                BlockPos mine = pos.offset(20 * 16, 0, 0);
                DevShotSteps.hangar(player, mine);
                name(player, mine, name);
            }
        }, () -> DevShotSteps.menuPage("hangar"), () -> {
            if (Minecraft.getInstance().screen instanceof MenuFrame frame && frame.page() instanceof HangarPage page) {
                if (name != null) {
                    WrightsClientState.placedPorts.stream().filter(port -> name.equals(port.name())).findFirst().ifPresent(page::choose);
                }
                if (open && page.action() != null && page.action().lock() == null) {
                    page.action().run().run();
                }
            }
        }));
    }

    /** All of the map, with the port of that name chosen. */
    private static Step chosen(String name) {
        return new Step(DevShotStepsPortMap::ports, DevShotStepsPortMap::map, () -> {
            if (Minecraft.getInstance().screen instanceof MenuFrame frame && frame.page() instanceof PortMapPage page) {
                MenuParts parts = new MenuParts();
                page.parts(parts);
                parts.all().stream().filter(part -> part.id().equals("all")).forEach(part -> part.click().run());
                PortSpots.all().stream().filter(port -> port.name().startsWith(name)).findFirst().ifPresent(page::choose);
            }
        });
    }

    private static void map() {
        DevShotSteps.menuPage(PortMapPage.live(null));
    }

    /** Two ports that stand there, and some of which only the list knows, as their chunks are not loaded. */
    private static void ports(ServerPlayer player, BlockPos pos) {
        // The world of the pictures has ports of other steps.
        var ledger = WrightLedger.get(player.level().getServer());
        for (WrightLedger.Placed old : ledger.listed(player.getUUID())) {
            if (old.dimension().equals(Ids.of(player.level().dimension()).toString())) {
                // One far away stays: loading its land would hold up the pictures.
                if (Players.level(player).isLoaded(old.pos())) {
                    Players.level(player).removeBlock(old.pos(), false);
                }
                ledger.forget(player.level().dimension(), old.pos());
            }
        }
        DevShotSteps.menuPlayer(player, pos);
        DevShotSteps.hangar(player, pos);
        name(player, pos, "Home");
        BlockPos beside = pos.offset(4 * 16, 0, 16);
        DevShotSteps.hangar(player, beside);
        name(player, beside, "Sawmill");
        far(player, pos.offset(20 * 16, 0, 0), "Iron mine", true);
        far(player, pos.offset(25 * 16, 0, 5 * 16), "", true);
        far(player, pos.offset(30 * 16, 0, 0), "A port with a long name", true);
        far(player, pos.offset(23 * 16, 0, -9 * 16), "Alone", false);
    }

    private static void name(ServerPlayer player, BlockPos pos, String name) {
        if (Players.level(player).getBlockEntity(pos) instanceof WrightportBlockEntity port) {
            port.setLabel(name);
        }
    }

    private static void far(ServerPlayer player, BlockPos pos, String name, boolean joins) {
        WrightLedger.get(player.level().getServer()).remember(player.getUUID(), player.level().dimension(), pos, 4, name, 6, joins);
    }

    /** A port in the hand, that many blocks from the others, with the ground in sight. */
    private static Step hold(int away) {
        return new Step((player, pos) -> {
            if (away == 0) {
                ports(player, pos);
            }
            // Hovering, so that no fall ends the pictures, now or when the world is opened again.
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModBlocks.WRIGHTPORT.get()));
            var level = Players.level(player);
            BlockPos ground = player.blockPosition().offset(0, 0, -away - 24);
            for (BlockPos floor : BlockPos.betweenClosed(ground.offset(-4, -1, -6), ground.offset(4, -1, 2))) {
                level.setBlockAndUpdate(floor, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            }
            Players.teleport(player, level, ground.getX() + 0.5D, ground.getY(), ground.getZ() + 0.5D, 180.0F, 40.0F);
        }, () -> {
        }, () -> {
        });
    }
}
