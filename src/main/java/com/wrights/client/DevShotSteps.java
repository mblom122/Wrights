package com.wrights.client;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.research.Research;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/** The screens {@link DevShots} knows how to set up and open. Development only. */
final class DevShotSteps {
    record Step(BiConsumer<ServerPlayer, BlockPos> setup, Runnable open, Runnable after) {
    }

    private static final Map<String, Step> STEPS = new HashMap<>();

    static {
        STEPS.put("lab", new Step(DevShotSteps::lab, DevShots::use, () -> {
        }));
        STEPS.put("lab_empty", new Step(DevShotSteps::labEmpty, DevShots::use, () -> {
        }));
        STEPS.put("menu", new Step((player, pos) -> {
            research(player, true, ResearchNode.MINING);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        },
                () -> net.minecraft.client.Minecraft.getInstance().setScreen(new WrightsMenuScreen()), () -> {
                }));
        STEPS.put("hangar", new Step(DevShotSteps::hangar, DevShots::use, () -> {
        }));
        STEPS.put("personal", new Step(DevShotSteps::personal,
                () -> DevShots.server((player, pos) -> com.wrights.drone.PersonalHangars.open(player,
                        new com.wrights.drone.WrightportPlaces.Spot(com.wrights.drone.WrightportPlaces.MAIN, player.getInventory().selected))),
                () -> {
                }));
        STEPS.put("worn", new Step(DevShotSteps::wear, () -> view(35.0F, 30, false), () -> {
        }));
        STEPS.put("worn_sneak", new Step(DevShotSteps::wear, () -> view(35.0F, 30, true), () -> {
        }));
        STEPS.put("worn_icon", new Step(DevShotSteps::wear, () -> {
            view(0.0F, 70, false);
            var minecraft = net.minecraft.client.Minecraft.getInstance();
            minecraft.options.hideGui = false;
            minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
        }, () -> {
        }));
        for (int percent : new int[] {0, 10, 30, 45, 60, 80, 100}) {
            STEPS.put("worn_energy_" + percent, new Step((player, pos) -> {
                wear(player, pos);
                top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                        .flatMap(handler -> handler.findCurio(com.wrights.drone.Wrightports.SLOT, 0))
                        .ifPresent(curio -> {
                            // Without its solar module, which would charge an empty port at once.
                            com.wrights.item.PortItems.write(curio.stack(), net.minecraft.core.NonNullList.withSize(
                                    com.wrights.item.PortItems.read(curio.stack()).size(), ItemStack.EMPTY));
                            com.wrights.energy.PortEnergy.writeItem(curio.stack(),
                                    (int) (com.wrights.energy.PortEnergy.itemCapacity(curio.stack()) * (long) percent / 100L));
                        });
            }, () -> view(55.0F, 30, false), () -> {
            }));
        }
        STEPS.put("worn_front", new Step(DevShotSteps::wear, () -> {
            view(-30.0F, 40, false);
            net.minecraft.client.Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        }, () -> {
        }));
        STEPS.put("worn_hand", new Step(DevShotSteps::wear, () -> {
            view(0.0F, 70, false);
            var minecraft = net.minecraft.client.Minecraft.getInstance();
            minecraft.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            minecraft.player.getInventory().selected = 8;
        }, () -> {
        }));
        STEPS.put("ctl_first", new Step(DevShotSteps::controllers, () -> hold(net.minecraft.client.CameraType.FIRST_PERSON, 0.0F, 0), () -> {
        }));
        STEPS.put("ctl_creative", new Step(DevShotSteps::controllers, () -> hold(net.minecraft.client.CameraType.FIRST_PERSON, 0.0F, 1), () -> {
        }));
        STEPS.put("ctl_front", new Step(DevShotSteps::controllers, () -> hold(net.minecraft.client.CameraType.THIRD_PERSON_FRONT, 35.0F, 0), () -> {
        }));
        STEPS.put("ctl_back", new Step(DevShotSteps::controllers, () -> hold(net.minecraft.client.CameraType.THIRD_PERSON_BACK, -50.0F, 0), () -> {
        }));
        STEPS.put("ctl_icon", new Step(DevShotSteps::controllers, () -> {
            hold(net.minecraft.client.CameraType.FIRST_PERSON, 0.0F, 0);
            var minecraft = net.minecraft.client.Minecraft.getInstance();
            minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
        }, () -> {
        }));
        for (int page = 0; page < 2; page++) {
            int first = page * 6;
            STEPS.put("gear_icons_" + page, new Step((player, pos) -> gear(player, pos, first), () -> {
                hold(net.minecraft.client.CameraType.FIRST_PERSON, 0.0F, 0);
                var minecraft = net.minecraft.client.Minecraft.getInstance();
                minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
            }, () -> {
            }));
            for (int slot = 0; slot < 6; slot++) {
                int held = slot;
                STEPS.put("gear_" + (first + slot), new Step((player, pos) -> gear(player, pos, first), () -> hold(net.minecraft.client.CameraType.FIRST_PERSON, 0.0F, held), () -> {
                }));
                STEPS.put("gear_third_" + (first + slot), new Step((player, pos) -> gear(player, pos, first),
                        () -> hold(net.minecraft.client.CameraType.THIRD_PERSON_FRONT, 35.0F, held), () -> {
                        }));
            }
        }
        STEPS.put("worn_in", new Step(DevShotSteps::wear, () -> view(30.0F, 30, false), () -> {
            DevShots.server((player, pos) -> flyIn(player));
            DevShots.burst(30, 2);
        }));
        STEPS.put("worn_out", new Step(DevShotSteps::wear, () -> view(30.0F, 30, false), () -> {
            DevShots.server((player, pos) -> flyOut(player));
            DevShots.burst(20, 2);
        }));
        STEPS.put("dock", new Step(DevShotSteps::dock, DevShotSteps::dockDrones, () -> {
        }));
        STEPS.put("holoforge", new Step((player, pos) -> holoforge(player, 6000L, -1.8D, 2.8D, 225.0F, 22.0F), () -> {
        }, () -> {
        }));
        STEPS.put("holoforge_close", new Step((player, pos) -> holoforge(player, 6000L, -0.9D, 1.6D, 209.0F, 26.0F), () -> {
        }, () -> {
        }));
        STEPS.put("holoforge_night", new Step((player, pos) -> holoforge(player, 18000L, -1.8D, 2.8D, 225.0F, 22.0F), () -> {
        }, () -> {
        }));
        STEPS.put("holoforge_back", new Step((player, pos) -> holoforge(player, 6000L, 2.4D, -1.8D, 53.0F, 24.0F), () -> {
        }, () -> {
        }));
        STEPS.put("holoforge_bay", new Step((player, pos) -> holoforge(player, 6000L, 0.2D, 1.7D, 180.0F, 38.0F), () -> {
        }, () -> {
        }));
        STEPS.put("holoforge_one", new Step((player, pos) -> holoforge(player, 18000L, 0.2D, 1.7D, 180.0F, 38.0F, 1), () -> {
        }, () -> {
        }));
        for (int tier = 1; tier <= 3; tier++) {
            int built = tier;
            STEPS.put("assembler_idle_" + tier, new Step((player, pos) -> assembler(player, built, false), () -> {
            }, () -> {
            }));
            STEPS.put("assembler_run_" + tier, new Step((player, pos) -> assembler(player, built, false), () -> {
            }, () -> {
                DevShots.server((player, pos) -> assembler(player, built, true));
                DevShots.burst(42, 4);
            }));
        }
        for (long time : new long[] {6000L, 18000L}) {
            STEPS.put(time < 12000L ? "assembler_weld" : "assembler_weld_night", new Step((player, pos) -> assembler(player, 1, false),
                    () -> net.minecraft.client.Minecraft.getInstance().options.fov().set(30), () -> {
                        DevShots.server((player, pos) -> {
                            assembler(player, 1, true);
                            player.serverLevel().setDayTime(time);
                        });
                        DevShots.burst(120, 1);
                    }));
        }
        for (int tier = 2; tier <= 3; tier++) {
            int built = tier;
            STEPS.put("assembler_upgrade_" + tier, new Step((player, pos) -> upgrade(player, built, 1, false), () -> {
            }, () -> {
                DevShots.server((player, pos) -> upgrade(player, built, 1, true));
                DevShots.burst(84, 2);
            }));
        }
        STEPS.put("assembler_upgrade_row", new Step((player, pos) -> upgrade(player, 2, 3, false), () -> {
        }, () -> {
            DevShots.server((player, pos) -> upgrade(player, 2, 3, true));
            DevShots.burst(52, 10);
        }));
        STEPS.put("assembler_upgrade_menu", new Step((player, pos) -> {
            bench(player, pos, 2);
            ((com.wrights.block.BasicAssemblerBlockEntity) player.serverLevel().getBlockEntity(pos)).items().setStackInSlot(
                    com.wrights.block.BasicAssemblerBlockEntity.WRIGHT, ItemStack.EMPTY);
        }, DevShots::use, () -> {
        }));
        STEPS.put("assembler_night", new Step((player, pos) -> assembler(player, 1, false), () -> DevShots.server((player, pos) -> player.serverLevel().setDayTime(18000L)), () -> {
        }));
        STEPS.put("assembler_night_run", new Step((player, pos) -> assembler(player, 3, true), () -> DevShots.server((player, pos) -> player.serverLevel().setDayTime(18000L)),
                () -> DevShots.burst(16, 24)));
        for (boolean build : new boolean[] {false, true}) {
            STEPS.put(build ? "shift_menu_build" : "shift_menu", new Step((player, pos) -> {
                research(player, true, ResearchNode.values());
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
            }, () -> net.minecraft.client.Minecraft.getInstance().options.keyShift.setDown(true), () -> {
                if (build) {
                    WrightsInput.HOLD_MENU.enter();
                }
            }));
        }
        STEPS.put("assembler_menu", new Step((player, pos) -> bench(player, pos), DevShots::use, () -> {
        }));
        STEPS.put("assembler_menu_run", new Step((player, pos) -> {
            bench(player, pos, 1);
            ((com.wrights.block.BasicAssemblerBlockEntity) player.serverLevel().getBlockEntity(pos)).start(player);
        }, DevShots::use, () -> {
        }));
        STEPS.put("bay_run", new Step((player, pos) -> bay(player), () -> {
        }, () -> DevShots.burst(16, 3)));
        STEPS.put("bay_start", new Step((player, pos) -> {
            bay(player);
            toggleResearch(player);
        }, () -> {
        }, () -> {
            DevShots.server((player, pos) -> toggleResearch(player));
            DevShots.burst(10, 2);
        }));
        STEPS.put("bay_stop", new Step((player, pos) -> bay(player), () -> {
        }, () -> {
            DevShots.server((player, pos) -> toggleResearch(player));
            DevShots.burst(10, 2);
        }));
        STEPS.put("holoforge_window", new Step((player, pos) -> holoforge(player, 6000L, -1.6D, 0.05D, 270.0F, 36.0F), () -> {
        }, () -> {
        }));
        STEPS.put("holoforge_holo", new Step((player, pos) -> holoforge(player, 6000L, -1.0D, 1.3D, 217.0F, 27.0F), () -> {
        }, () -> {
        }));
        STEPS.put("wright_icons", new Step((player, pos) -> {
        }, () -> DevShots.server((player, pos) -> {
            var shown = new net.minecraft.world.SimpleContainer(27);
            for (int at = 0; at < ModItems.CHASSIS.size(); at++) {
                shown.setItem(at, com.wrights.item.WrightItem.tierStack(com.wrights.drone.WrightTier.SCOUT + at));
                shown.setItem(9 + at, new ItemStack(ModItems.CHASSIS.get(at).get()));
                shown.setItem(18 + at, new ItemStack(ModItems.ROTORS.get(at).get()));
            }
            shown.setItem(6, new ItemStack(ModItems.CONTROLLER.get()));
            shown.setItem(7, new ItemStack(ModItems.SOLAR_MODULE.get()));
            shown.setItem(15, new ItemStack(ModItems.BLUEPRINT.get()));
            player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, opener) ->
                    net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory, shown),
                    net.minecraft.network.chat.Component.literal("Icons")));
        }), () -> {
        }));
        STEPS.put("holoforge_icons", new Step((player, pos) -> holoforge(player, 6000L, -1.8D, 2.8D, 225.0F, 22.0F), () -> {
            var minecraft = net.minecraft.client.Minecraft.getInstance();
            minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
        }, () -> {
        }));
    }

    private DevShotSteps() {
    }

    /** Puts a filled personal port on the player's back, on cleared ground near spawn. */
    private static void wear(ServerPlayer player, BlockPos pos) {
        personal(player, pos);
        ItemStack port = player.getItemInHand(InteractionHand.MAIN_HAND).copy();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.getInventory().setItem(8, port.copy());
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .ifPresent(handler -> handler.setEquippedCurio(com.wrights.drone.Wrightports.SLOT, 0, port));
        var level = player.serverLevel();
        level.setDayTime(6000L);
        level.setWeatherParameters(6000, 0, false, false);
        BlockPos at = level.getSharedSpawnPos().offset(-12, 0, -12).atY(260);
        for (BlockPos clear : BlockPos.betweenClosed(at.offset(-5, 0, -5), at.offset(5, 4, 5))) {
            level.setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
        }
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-5, -1, -5), at.offset(5, -1, 5))) {
            level.setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        player.teleportTo(level, at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, 180.0F, 15.0F);
    }

    /** Both controllers in the hotbar, one in a frame ahead and one on the floor, on the platform {@link #wear} builds. */
    private static void controllers(ServerPlayer player, BlockPos pos) {
        wear(player, pos);
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .ifPresent(handler -> handler.setEquippedCurio(com.wrights.drone.Wrightports.SLOT, 0, ItemStack.EMPTY));
        player.getInventory().setItem(0, new ItemStack(ModItems.CONTROLLER.get()));
        player.getInventory().setItem(1, new ItemStack(ModItems.CREATIVE_CONTROLLER.get()));
        var level = player.serverLevel();
        BlockPos at = level.getSharedSpawnPos().offset(-12, 0, -12).atY(260);
        level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(at).inflate(8.0D),
                entity -> !(entity instanceof net.minecraft.world.entity.player.Player)).forEach(net.minecraft.world.entity.Entity::discard);
        for (int side = -2; side <= 0; side++) {
            level.setBlockAndUpdate(at.offset(side, 1, -3), Blocks.SMOOTH_STONE.defaultBlockState());
        }
        var frame = new net.minecraft.world.entity.decoration.ItemFrame(level, at.offset(-1, 1, -2), net.minecraft.core.Direction.SOUTH);
        frame.setItem(new ItemStack(ModItems.CONTROLLER.get()), false);
        level.addFreshEntity(frame);
        var dropped = new net.minecraft.world.entity.item.ItemEntity(level, at.getX() - 0.6D, at.getY(), at.getZ() - 1.0D,
                new ItemStack(ModItems.CONTROLLER.get()), 0.0D, 0.0D, 0.0D);
        dropped.setNeverPickUp();
        level.addFreshEntity(dropped);
    }

    private static ItemStack[] gear() {
        ItemStack plan = new ItemStack(ModItems.BLUEPRINT.get());
        ItemStack folder = new ItemStack(ModItems.BLUEPRINT_FOLDER.get());
        var blocks = new net.minecraft.nbt.CompoundTag();
        blocks.put("blocks", new net.minecraft.nbt.ListTag());
        plan.set(com.wrights.item.ModDataComponents.BLUEPRINT.get(), blocks);
        var entries = new net.minecraft.nbt.CompoundTag();
        entries.put("entries", new net.minecraft.nbt.ListTag());
        folder.set(com.wrights.item.ModDataComponents.FOLDER.get(), entries);
        return new ItemStack[] {new ItemStack(ModItems.FUEL_MODULE.get()), new ItemStack(ModItems.SOLAR_MODULE.get()),
                new ItemStack(ModItems.KINETIC_MODULE.get()), new ItemStack(ModItems.SCANNING_MODULE.get()),
                new ItemStack(ModItems.BLUEPRINT_FOLDER.get()), folder,
                new ItemStack(ModItems.ENERGY_UPGRADE.get()), new ItemStack(ModItems.BAY_UPGRADE.get()),
                new ItemStack(ModItems.ENERGY_UPGRADE.get(), 6), new ItemStack(ModItems.BAY_UPGRADE.get(), 6),
                new ItemStack(ModItems.BLUEPRINT.get()), plan};
    }

    /** Six of the small items from {@code first} in the hotbar, in frames ahead and on the floor, on the platform. */
    private static void gear(ServerPlayer player, BlockPos pos, int first) {
        controllers(player, pos);
        var level = player.serverLevel();
        BlockPos at = level.getSharedSpawnPos().offset(-12, 0, -12).atY(260);
        level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(at).inflate(8.0D),
                entity -> !(entity instanceof net.minecraft.world.entity.player.Player)).forEach(net.minecraft.world.entity.Entity::discard);
        for (int i = 0; i < 6; i++) {
            ItemStack stack = gear()[first + i];
            player.getInventory().setItem(i, stack.copy());
            BlockPos wall = at.offset(i % 3 - 1, 1 + i / 3, -3);
            level.setBlockAndUpdate(wall, Blocks.SMOOTH_STONE.defaultBlockState());
            var frame = new net.minecraft.world.entity.decoration.ItemFrame(level, wall.south(), net.minecraft.core.Direction.SOUTH);
            frame.setItem(stack.copy(), false);
            level.addFreshEntity(frame);
            var dropped = new net.minecraft.world.entity.item.ItemEntity(level, at.getX() - 1.0D + i * 0.6D, at.getY(), at.getZ() - 1.2D,
                    stack.copy(), 0.0D, 0.0D, 0.0D);
            dropped.setNeverPickUp();
            level.addFreshEntity(dropped);
        }
    }

    private static void hold(net.minecraft.client.CameraType camera, float side, int slot) {
        view(side, camera == net.minecraft.client.CameraType.FIRST_PERSON ? 70 : 30, false);
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        minecraft.options.setCameraType(camera);
        minecraft.options.hideGui = camera != net.minecraft.client.CameraType.FIRST_PERSON;
        minecraft.player.getInventory().selected = slot;
    }

    /** Third person from behind, the camera turned {@code side} degrees off the player's back. */
    private static void view(float side, int fov, boolean sneak) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        minecraft.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        minecraft.options.fov().set(fov);
        minecraft.options.hideGui = true;
        minecraft.options.keyShift.setDown(sneak);
        minecraft.player.yBodyRot = 180.0F;
        minecraft.player.yBodyRotO = 180.0F;
        minecraft.player.setYRot(180.0F + side);
    }

    private static com.wrights.entity.DroneEntity scout(ServerPlayer player, boolean keep) {
        int s = com.wrights.drone.WrightTier.SCOUT;
        var drone = new com.wrights.entity.DroneEntity(com.wrights.entity.ModEntities.DRONE.get(), player.serverLevel()) {
            @Override
            public void remove(RemovalReason reason) {
                // Without a job it would be put away at once; let it finish leaving first.
                if (!keep || !launching()) {
                    super.remove(reason);
                }
            }
        };
        drone.setParts(new com.wrights.drone.Loadout(s, s, s, s, 4));
        return drone;
    }

    private static void flyIn(ServerPlayer player) {
        var drone = scout(player, false);
        drone.moveTo(player.getX() + 1.0D, player.getY() + 2.5D, player.getZ() + 3.0D, 0.0F, 0.0F);
        player.serverLevel().addFreshEntity(drone);
        drone.flyHome(player, 0, 1, null);
    }

    private static void flyOut(ServerPlayer player) {
        var drone = scout(player, true);
        drone.departFromPlayer(player, player.position().add(0.0D, 4.0D, 20.0D), 0, 1);
        player.serverLevel().addFreshEntity(drone);
    }

    static Step get(String name) {
        return STEPS.get(name);
    }

    private static void clearSpot(ServerPlayer player, BlockPos pos) {
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.serverLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        player.serverLevel().setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
    }

    private static ResearchLabBlockEntity placeLab(ServerPlayer player, BlockPos pos) {
        clearSpot(player, pos);
        player.serverLevel().setBlockAndUpdate(pos, ModBlocks.RESEARCH_LAB.get().defaultBlockState());
        if (player.serverLevel().getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
            lab.assignOwner(player.getUUID(), player.getGameProfile().getName());
            return lab;
        }
        return null;
    }

    private static void research(ServerPlayer player, boolean on, ResearchNode... nodes) {
        ResearchLedger ledger = ResearchLedger.get(player.getServer());
        for (ResearchNode node : ResearchNode.values()) {
            ledger.forget(player.getUUID(), node);
        }
        if (on) {
            for (ResearchNode node : nodes) {
                ledger.finish(player.getUUID(), node);
            }
        }
        Research.sync(player);
    }

    private static void lab(ServerPlayer player, BlockPos pos) {
        research(player, true, ResearchNode.MINING, ResearchNode.MODULES, ResearchNode.CHASSIS_RANGER,
                ResearchNode.ROTOR_RANGER, ResearchNode.CORE_RANGER, ResearchNode.PERSONAL_PORT, ResearchNode.SOLAR);
        ResearchLedger ledger = ResearchLedger.get(player.getServer());
        for (int i = 0; i < 6; i++) {
            ledger.add(player.getUUID(), ResearchNode.CHASSIS_VECTOR, Research.cost(ResearchNode.CHASSIS_VECTOR));
        }
        ResearchLabBlockEntity lab = placeLab(player, pos);
        if (lab == null) {
            return;
        }
        lab.samples().insertItem(0, new ItemStack(ModItems.RESEARCH_SAMPLE.get(), 12), false);
        lab.pick(ResearchNode.CHASSIS_VECTOR);
        lab.toggleQueue(ResearchNode.ROTOR_VECTOR);
        lab.toggleQueue(ResearchNode.FABRICATOR_RANGER);
        lab.toggleQueue(ResearchNode.ENERGY_UPGRADE_1);
        lab.toggleQueue(ResearchNode.CHASSIS_TEMPEST);
    }

    private static void labEmpty(ServerPlayer player, BlockPos pos) {
        research(player, false);
        placeLab(player, pos);
    }

    /** A few wrights: Ranger, Scout, a Vector one rotor short, Tempest and Scout. */
    private static com.wrights.drone.Swarm crew() {
        com.wrights.drone.Swarm swarm = new com.wrights.drone.Swarm(java.util.List.of(), 1);
        int s = com.wrights.drone.WrightTier.SCOUT;
        int r = com.wrights.drone.WrightTier.RANGER;
        int v = com.wrights.drone.WrightTier.VECTOR;
        int t = com.wrights.drone.WrightTier.TEMPEST;
        swarm = swarm.addUnit(new com.wrights.drone.Loadout(r, s, r, r, 4), "");
        swarm = swarm.addUnit(new com.wrights.drone.Loadout(s, s, s, s, 4), "");
        swarm = swarm.addUnit(new com.wrights.drone.Loadout(v, r, v, v, 3), "");
        swarm = swarm.addUnit(new com.wrights.drone.Loadout(t, t, v, t, 4), "");
        swarm = swarm.addUnit(new com.wrights.drone.Loadout(s, s, s, s, 4), "");
        return swarm;
    }

    private static void hangar(ServerPlayer player, BlockPos pos) {
        research(player, true, ResearchNode.MODULES, ResearchNode.SOLAR, ResearchNode.ENERGY_UPGRADE_1, ResearchNode.BAY_UPGRADE_1);
        clearSpot(player, pos);
        player.serverLevel().setBlockAndUpdate(pos, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        if (!(player.serverLevel().getBlockEntity(pos) instanceof com.wrights.block.WrightportBlockEntity port)) {
            return;
        }
        port.assignOwner(player.getUUID(), player.getGameProfile().getName());
        port.modules().setItem(com.wrights.item.PortUpgrades.Kind.ENERGY.slot(), new ItemStack(ModItems.ENERGY_UPGRADE.get(), 2));
        port.modules().setItem(com.wrights.item.PortUpgrades.Kind.BAYS.slot(), new ItemStack(ModItems.BAY_UPGRADE.get(), 2));
        port.setSwarm(crew());
        port.energyStorage().loadAmount(port.energyCapacity() * 62 / 100);
        port.modules().setItem(0, new ItemStack(ModItems.SOLAR_MODULE.get()));
        port.modules().setItem(1, new ItemStack(ModItems.FUEL_MODULE.get()));
        port.modules().setItem(com.wrights.item.PortItems.FUEL, new ItemStack(net.minecraft.world.item.Items.COAL, 16));
        port.setBurn(900, 1600);
    }

    /** A placed wrightport seen from its front corner (console and east gauge), the port item in hand. */
    private static void dock(ServerPlayer player, BlockPos pos) {
        research(player, true, ResearchNode.PERSONAL_PORT);
        // On the ground near spawn, so it does not depend on where the player last stood (or flew).
        var level = player.serverLevel();
        BlockPos port = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                level.getSharedSpawnPos().offset(6, 0, 6));
        while (level.getBlockState(port.below()).is(ModBlocks.WRIGHTPORT.get())) {
            port = port.below();
        }
        for (BlockPos clear : BlockPos.betweenClosed(port.offset(-2, 0, -2), port.offset(3, 3, 3))) {
            player.serverLevel().setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
        }
        player.serverLevel().setDayTime(6000L);
        var state = ModBlocks.WRIGHTPORT.get().defaultBlockState();
        player.serverLevel().setBlockAndUpdate(port, state);
        player.serverLevel().setBlockAndUpdate(port.above(), state.setValue(com.wrights.block.WrightportBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        if (player.serverLevel().getBlockEntity(port) instanceof com.wrights.block.WrightportBlockEntity entity) {
            entity.assignOwner(player.getUUID(), player.getGameProfile().getName());
            entity.setSwarm(crew());
            entity.energyStorage().loadAmount(entity.energyCapacity() * 62 / 100);
        }
        ItemStack item = new ItemStack(ModBlocks.WRIGHTPORT_ITEM.get());
        com.wrights.drone.Swarm.write(item, crew());
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        player.teleportTo(player.serverLevel(), port.getX() + 2.8D, port.getY(), port.getZ() + 2.8D, 135.0F, 9.0F);
    }

    /**
     * A Research Lab on the ground near spawn, its bay to the south, working on Vector chassis with samples in the bay,
     * seen from {@code dx, dz} blocks off its south-west corner. The lab item and samples are in the hotbar.
     */
    private static void holoforge(ServerPlayer player, long time, double dx, double dz, float yaw, float pitch) {
        holoforge(player, time, dx, dz, yaw, pitch, 12);
    }

    private static void holoforge(ServerPlayer player, long time, double dx, double dz, float yaw, float pitch, int samples) {
        research(player, true, ResearchNode.CHASSIS_RANGER);
        var level = player.serverLevel();
        BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                level.getSharedSpawnPos().offset(-6, 0, 6));
        while (level.getBlockState(at.below()).is(ModBlocks.RESEARCH_LAB.get())) {
            at = at.below();
        }
        for (BlockPos clear : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 3, 3))) {
            if (level.getBlockEntity(clear) instanceof ResearchLabBlockEntity old) {
                old.samples().setStackInSlot(0, ItemStack.EMPTY);
            }
            level.setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
        }
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(4.0D))
                .forEach(net.minecraft.world.entity.Entity::discard);
        level.setDayTime(time);
        level.setBlockAndUpdate(at, ModBlocks.RESEARCH_LAB.get().defaultBlockState()
                .setValue(com.wrights.block.ResearchLabBlock.FACING, net.minecraft.core.Direction.SOUTH));
        if (level.getBlockEntity(at) instanceof ResearchLabBlockEntity lab) {
            lab.assignOwner(player.getUUID(), player.getGameProfile().getName());
            lab.samples().insertItem(0, new ItemStack(ModItems.RESEARCH_SAMPLE.get(), samples), false);
            lab.pick(ResearchNode.CHASSIS_VECTOR);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.getInventory().setItem(1, new ItemStack(ModBlocks.RESEARCH_LAB_ITEM.get()));
        player.getInventory().setItem(2, new ItemStack(ModItems.RESEARCH_SAMPLE.get(), 12));
        player.teleportTo(level, at.getX() + 0.5D + dx, at.getY(), at.getZ() + 0.5D + dz, yaw, pitch);
    }

    /** The same with finished wrights of the tier below, and parts and kits to take them up to that tier. */
    private static void upgrade(ServerPlayer player, int tier, int count, boolean start) {
        assembler(player, tier, false);
        BlockPos at = player.serverLevel().getSharedSpawnPos().offset(-24, 0, 12).atY(262);
        if (player.serverLevel().getBlockEntity(at) instanceof com.wrights.block.BasicAssemblerBlockEntity bench) {
            for (var slot : com.wrights.drone.PartSlot.values()) {
                bench.items().setStackInSlot(com.wrights.block.BasicAssemblerBlockEntity.PARTS + slot.ordinal(),
                        new ItemStack(slot.item(tier), count * slot.perWright()));
            }
            bench.items().setStackInSlot(com.wrights.block.BasicAssemblerBlockEntity.WRIGHT, com.wrights.item.WrightItem.tierStack(tier - 1).copyWithCount(count));
            if (start) {
                bench.start(player);
            }
        }
    }

    /** A Basic Assembler in the sky with the parts of a wright of that tier. */
    private static void assembler(ServerPlayer player, int tier, boolean start) {
        var level = player.serverLevel();
        BlockPos at = level.getSharedSpawnPos().offset(-24, 0, 12).atY(262);
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, -1, 3))) {
            level.setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        research(player, true, ResearchNode.values());
        bench(player, at, tier);
        if (start && level.getBlockEntity(at) instanceof com.wrights.block.BasicAssemblerBlockEntity bench) {
            bench.start(player);
        }
        level.setDayTime(6000L);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.teleportTo(level, at.getX() + 0.85D, at.getY(), at.getZ() + 1.6D, 168.0F, 40.0F);
    }

    private static void bench(ServerPlayer player, BlockPos at) {
        bench(player, at, 2);
        ((com.wrights.block.BasicAssemblerBlockEntity) player.serverLevel().getBlockEntity(at)).items().setStackInSlot(
                com.wrights.block.BasicAssemblerBlockEntity.WRIGHT, com.wrights.item.WrightItem.tierStack(1));
    }

    private static void bench(ServerPlayer player, BlockPos at, int tier) {
        var level = player.serverLevel();
        level.removeBlockEntity(at);
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, ModBlocks.BASIC_ASSEMBLER.get().defaultBlockState()
                .setValue(com.wrights.block.BasicAssemblerBlock.FACING, net.minecraft.core.Direction.SOUTH));
        if (level.getBlockEntity(at) instanceof com.wrights.block.BasicAssemblerBlockEntity bench) {
            for (var slot : com.wrights.drone.PartSlot.values()) {
                bench.items().setStackInSlot(com.wrights.block.BasicAssemblerBlockEntity.PARTS + slot.ordinal(),
                        new ItemStack(slot.item(tier), slot.perWright()));
            }
        }
        player.getInventory().setItem(1, new ItemStack(ModBlocks.BASIC_ASSEMBLER_ITEM.get()));
    }

    /** A Research Lab with one sample, at work, on a platform in the sky with its bay just below eye height. */
    private static void bay(ServerPlayer player) {
        research(player, true, ResearchNode.CHASSIS_RANGER);
        var level = player.serverLevel();
        BlockPos at = bayLab(player);
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, -2, 3))) {
            level.setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, ModBlocks.RESEARCH_LAB.get().defaultBlockState()
                .setValue(com.wrights.block.ResearchLabBlock.FACING, net.minecraft.core.Direction.SOUTH));
        level.setDayTime(6000L);
        if (level.getBlockEntity(at) instanceof ResearchLabBlockEntity lab) {
            lab.assignOwner(player.getUUID(), player.getGameProfile().getName());
            lab.samples().insertItem(0, new ItemStack(ModItems.RESEARCH_SAMPLE.get()), false);
            lab.pick(ResearchNode.CHASSIS_VECTOR);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.teleportTo(level, at.getX() + 0.65D, at.getY() - 1.0D, at.getZ() + 1.75D, 180.0F, 24.0F);
    }

    private static BlockPos bayLab(ServerPlayer player) {
        return player.serverLevel().getSharedSpawnPos().offset(-24, 0, -12).atY(262);
    }

    /** Starts or stops the project of the lab that {@link #bay} placed. */
    private static void toggleResearch(ServerPlayer player) {
        if (player.serverLevel().getBlockEntity(bayLab(player)) instanceof ResearchLabBlockEntity lab) {
            lab.pick(ResearchNode.CHASSIS_VECTOR);
        }
    }

    /** Two wrights beside the port (client side only, for scale); the nearer one opens the iris. */
    private static void dockDrones() {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        BlockPos port = minecraft.player.blockPosition().offset(-2, 0, -2);
        int s = com.wrights.drone.WrightTier.SCOUT;
        int t = com.wrights.drone.WrightTier.TEMPEST;
        double[][] spots = {{0.5D, 1.45D, 0.5D}, {1.3D, 0.45D, 1.1D}};
        com.wrights.drone.Loadout[] parts = {new com.wrights.drone.Loadout(s, s, s, s, 4), new com.wrights.drone.Loadout(t, t, t, t, 4)};
        for (int i = 0; i < spots.length; i++) {
            com.wrights.entity.DroneEntity drone = new com.wrights.entity.DroneEntity(com.wrights.entity.ModEntities.DRONE.get(), minecraft.level);
            drone.setParts(parts[i]);
            drone.moveTo(port.getX() + spots[i][0], port.getY() + spots[i][1], port.getZ() + spots[i][2], 200.0F, 0.0F);
            minecraft.level.addEntity(drone);
        }
    }

    private static void personal(ServerPlayer player, BlockPos pos) {
        research(player, true, ResearchNode.PERSONAL_PORT, ResearchNode.ENERGY_UPGRADE_1, ResearchNode.BAY_UPGRADE_1,
                ResearchNode.SOLAR, ResearchNode.KINETIC);
        clearSpot(player, pos);
        ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        net.minecraft.core.NonNullList<ItemStack> items = com.wrights.item.PortItems.read(port);
        items.set(0, new ItemStack(ModItems.SOLAR_MODULE.get()));
        items.set(1, new ItemStack(ModItems.KINETIC_MODULE.get()));
        items.set(com.wrights.item.PortUpgrades.Kind.ENERGY.slot(), new ItemStack(ModItems.ENERGY_UPGRADE.get(), 2));
        items.set(com.wrights.item.PortUpgrades.Kind.BAYS.slot(), new ItemStack(ModItems.BAY_UPGRADE.get(), 2));
        com.wrights.item.PortItems.write(port, items);
        com.wrights.drone.Swarm.write(port, crew());
        com.wrights.energy.PortEnergy.writeItem(port, com.wrights.energy.PortEnergy.itemCapacity(port) * 46 / 100);
        player.setItemInHand(InteractionHand.MAIN_HAND, port);
    }
}
