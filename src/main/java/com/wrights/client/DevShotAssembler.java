package com.wrights.client;

import java.util.Map;

import com.wrights.block.AdvancedAssemblerBlock;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.platform.Players;
import com.wrights.platform.client.ToServer;
import com.wrights.research.ResearchNode;
import com.wrights.platform.Levels;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** The pictures of the Advanced Assembler. Development only, see {@link DevShots}. */
final class DevShotAssembler {
    private static final Runnable NOTHING = () -> {
    };

    /** The components of the numbered pictures. */
    private static final java.util.List<java.util.function.Supplier<net.minecraft.world.item.Item>> COMPONENTS = java.util.List.of(() -> PartSlot.CORE.item(4),
            () -> ModItems.PLATINGS.get(3).get(), () -> PartSlot.CORE.item(5), () -> ModItems.FUSION_CORE_MODULE.get(), () -> ModItems.PLATINGS.get(4).get(),
            () -> PartSlot.ROTOR.item(5), () -> ModItems.LIFT_COIL.get());

    private DevShotAssembler() {
    }

    private static com.wrights.recipe.AssemblerRecipe recipe(net.minecraft.world.level.Level level, net.minecraft.world.item.Item item) {
        return com.wrights.recipe.AssemblerRecipe.making(com.wrights.recipe.AssemblerRecipe.all(level), item);
    }

    /** The Components page of a Basic Assembler with that chosen and ingredients for {@code sets}, after {@code change}. */
    private static Step make(java.util.function.Supplier<net.minecraft.world.item.Item> item, int sets, boolean researched,
            java.util.function.BiConsumer<ServerPlayer, com.wrights.block.BasicAssemblerBlockEntity> change) {
        return new Step((player, pos) -> {
            // In Creative everything counts as researched.
            player.setGameMode(researched ? net.minecraft.world.level.GameType.CREATIVE : net.minecraft.world.level.GameType.SURVIVAL);
            if (researched) {
                DevShotSteps.research(player, true, ResearchNode.values());
            } else {
                DevShotSteps.research(player, true, ResearchNode.CHASSIS_RANGER);
            }
            change.accept(player, makes(player, pos, item.get(), sets));
        }, DevShots::use, () -> {
            if (Minecraft.getInstance().screen instanceof BasicAssemblerScreen screen) {
                screen.show(true);
                if (!researched) {
                    // The tile of Swarm Thread, whose tooltip names what it needs.
                    point(screen, new AdvancedAssemblerLayout.Area(screen.getGuiLeft() + 43, screen.getGuiTop() + 83, 4, 4));
                }
            }
        });
    }

    private static com.wrights.block.BasicAssemblerBlockEntity makes(ServerPlayer player, BlockPos at, net.minecraft.world.item.Item item, int sets) {
        var level = Players.level(player);
        level.removeBlockEntity(at);
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, ModBlocks.BASIC_ASSEMBLER.get().defaultBlockState());
        var bench = (com.wrights.block.BasicAssemblerBlockEntity) level.getBlockEntity(at);
        var recipe = recipe(level, item);
        bench.make().choose(recipe);
        for (int i = 0; i < recipe.takes().size(); i++) {
            bench.make().boxes().setStackInSlot(i, recipe.takes().get(i).copyWithCount(sets * recipe.takes().get(i).getCount()));
        }
        return bench;
    }

    private static Step jei(java.util.function.Supplier<ItemStack> made) {
        return new Step((player, pos) -> {
        }, () -> Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(Minecraft.getInstance().player)),
                () -> DevShotStepsTidy.Jei.recipes(made.get()));
    }

    static void add(Map<String, Step> steps) {
        for (int i = 1; i <= 5; i++) {
            int tier = i;
            steps.put("advanced_run_" + tier, run(tier, false, 6000L, 3, 50));
            steps.put("advanced_night_" + tier, run(tier, false, 18000L, 3, 50));
            steps.put("advanced_hyper_" + tier, run(tier, true, 6000L, 2, 46));
            steps.put("advanced_menu_ready_" + tier, menu(tier, false, (player, at) -> {
            }));
        }
        for (int i = 1; i <= 4; i++) {
            int scale = i;
            steps.put("scale_" + scale, new Step((player, pos) -> {
            }, () -> {
                Minecraft.getInstance().options.guiScale().set(scale);
                Minecraft.getInstance().resizeDisplay();
            }, NOTHING));
        }
        // JEI's pages of how a wright and a part are made.
        for (int i = 1; i <= 5; i++) {
            int tier = i;
            steps.put("jei_wright_" + tier, jei(() -> WrightItem.tierStack(tier)));
            steps.put("jei_part_" + tier, jei(() -> new ItemStack(PartSlot.CHASSIS.item(tier))));
        }
        // A whole way up from nothing, with every part there.
        steps.put("chain_menu", menu(5, false, (player, at) -> {
            at.wrights().setStackInSlot(0, ItemStack.EMPTY);
            at.wrights().setStackInSlot(1, WrightItem.tierStack(3));
            at.wrights().setStackInSlot(2, WrightItem.tierStack(1));
        }));
        steps.put("chain_menu_lacks", menu(5, false, (player, at) -> {
            at.wrights().setStackInSlot(0, ItemStack.EMPTY);
            stock(at, PartSlot.CORE, 4, 0);
            stock(at, PartSlot.ROTOR, 5, 0);
        }));
        steps.put("chain_menu_steps", new Step(steps.get("chain_menu_lacks").setup(), DevShots::use, () -> {
            if (Minecraft.getInstance().screen instanceof AdvancedAssemblerScreen screen) {
                screen.pose(5, false);
                point(screen, screen.starts());
            }
        }));
        steps.put("chain_menu_run", menu(5, false, (player, at) -> {
            at.wrights().setStackInSlot(0, ItemStack.EMPTY);
            at.wrights().setStackInSlot(1, WrightItem.tierStack(1));
            at.order(5, 1);
            for (int tick = 0; tick < 50; tick++) {
                AdvancedAssemblerBlockEntity.serverTick(at.getLevel(), at.getBlockPos(), at.getBlockState(), at);
            }
        }));
        steps.put("chain_run", new Step((player, pos) -> build(player, at(player), 1, true, 6000L), NOTHING, () -> {
            order(5);
            DevShots.burst(78, 8);
        }));
        // Core 3 is missing: the wright waits on the bench, then the core comes.
        steps.put("chain_waits", new Step((player, pos) -> stock(build(player, at(player), 1, true, 6000L), PartSlot.CORE, 3, 0), NOTHING, () -> {
            order(3);
            DevShots.burst(60, 8, shot -> {
                if (shot == 40) {
                    DevShots.server((player, pos) -> stock((AdvancedAssemblerBlockEntity) Players.level(player).getBlockEntity(at(player)), PartSlot.CORE, 3, 1));
                }
            });
        }));
        steps.put("rests", new Step((player, pos) -> {
            var bench = build(player, at(player), 5, true, 6000L);
            supply(bench, 64);
            bench.order(5, 1);
            bench.order(recipe(player.level(), PartSlot.CORE.item(5)), 1);
            for (int tick = 0; tick < 700; tick++) {
                AdvancedAssemblerBlockEntity.serverTick(bench.getLevel(), bench.getBlockPos(), bench.getBlockState(), bench);
            }
        }, NOTHING, NOTHING));
        // One rests there and is put down before another comes up, and one that a port sent.
        steps.put("wright_room", new Step((player, pos) -> {
            var bench = build(player, at(player), 3, true, 6000L);
            bench.order(3, 1);
            for (int tick = 0; tick < 300; tick++) {
                AdvancedAssemblerBlockEntity.serverTick(bench.getLevel(), bench.getBlockPos(), bench.getBlockState(), bench);
            }
            for (PartSlot part : PartSlot.values()) {
                stock(bench, part, 1, part.perWright());
            }
        }, NOTHING, () -> {
            order(1);
            DevShots.burst(80, 2);
        }));
        steps.put("wright_port", new Step((player, pos) -> build(player, at(player), 3, true, 6000L), NOTHING, () -> {
            DevShots.server((player, pos) -> {
                if (Players.level(player).getBlockEntity(at(player)) instanceof AdvancedAssemblerBlockEntity bench) {
                    var home = com.wrights.drone.CraftDeliveries.Hangar.placed(player.getUUID(), Players.level(player).dimension(), at(player).offset(-2, 0, 0));
                    bench.add(new com.wrights.drone.AssemblyQueue.Order(java.util.UUID.randomUUID(), bench.wrights().extractItem(0, 1, false), home, 3));
                }
            });
            DevShots.burst(70, 2);
        }));
        java.util.function.BiConsumer<ServerPlayer, com.wrights.block.BasicAssemblerBlockEntity> plain = (player, bench) -> {
        };
        steps.put("make_menu_rotors", make(() -> PartSlot.ROTOR.item(2), 3, true, plain));
        steps.put("make_menu_lacks", make(() -> PartSlot.CHASSIS.item(3), 0, true, plain));
        steps.put("make_menu_locked", make(() -> ModItems.SWARM_THREAD.get(), 1, false, plain));
        steps.put("make_menu_run", make(() -> ModItems.LIFT_COIL.get(), 4, true, (player, bench) -> {
            bench.make(player);
            for (int tick = 0; tick < 130; tick++) {
                com.wrights.block.BasicAssemblerBlockEntity.serverTick(bench.getLevel(), bench.getBlockPos(), bench.getBlockState(), bench);
            }
        }));
        steps.put("make_menu_build", new Step(steps.get("make_menu_rotors").setup(), DevShots::use, NOTHING));
        steps.put("make_run", new Step((player, pos) -> {
            var at = at(player);
            for (BlockPos floor : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, -1, 3))) {
                Players.level(player).setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
            }
            DevShotSteps.research(player, true, ResearchNode.values());
            makes(player, at, PartSlot.ROTOR.item(3), 1);
            Levels.setTime(Players.level(player), 6000L);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            Players.teleport(player, Players.level(player), at.getX() + 0.85D, at.getY(), at.getZ() + 1.6D, 168.0F, 40.0F);
        }, NOTHING, () -> {
            DevShots.server((player, pos) -> ((com.wrights.block.BasicAssemblerBlockEntity) Players.level(player).getBlockEntity(at(player))).make(player));
            DevShots.burst(20, 6);
        }));
        for (int i = 0; i < COMPONENTS.size(); i++) {
            int index = i;
            steps.put("component_menu_" + index, componentMenu(index, (player, at) -> supply(at, 64)));
            steps.put("component_run_" + index, new Step((player, pos) -> supply(build(player, at(player), 1, false, 6000L), 64), NOTHING, () -> {
                DevShots.server((player, pos) -> {
                    if (Players.level(player).getBlockEntity(at(player)) instanceof AdvancedAssemblerBlockEntity bench) {
                        bench.order(recipe(player.level(), COMPONENTS.get(index).get()), 1);
                    }
                });
                DevShots.burst(50, 3);
            }));
        }
        steps.put("component_menu_first", componentMenu(2, (player, at) -> {
            supply(at, 64);
            at.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(PartSlot.CORE, 4), ItemStack.EMPTY);
            platings(at);
        }));
        steps.put("component_menu_lacks", componentMenu(0, (player, at) -> {
        }));
        steps.put("component_menu_queue", componentMenu(2, (player, at) -> {
            supply(at, 64);
            platings(at);
            at.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(PartSlot.CORE, 4), ItemStack.EMPTY);
            at.order(recipe(player.level(), COMPONENTS.get(2).get()), 1);
        }));
        steps.put("component_menu_locked", componentMenu(3, (player, at) -> {
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            DevShotSteps.research(player, true, ResearchNode.ADVANCED_ASSEMBLER);
        }));
        // Rotors that are one batch short and being made, with others that are full or lack something.
        steps.put("keep_making", keep(() -> PartSlot.ROTOR.item(2), (player, at) -> {
            supply(at, 64);
            stock(at, PartSlot.ROTOR, 1, 16);
            stock(at, PartSlot.ROTOR, 2, 4);
            stock(at, PartSlot.CHASSIS, 2, 2);
            keep(at, PartSlot.ROTOR.item(2), 2);
            keep(at, PartSlot.CHASSIS.item(2), 2);
            keep(at, ModItems.PLATINGS.get(1).get(), 5);
            keep(at, PartSlot.CORE.item(3), 1);
            keep(at, ModItems.LIFT_COIL.get(), 10);
        }));
        Step making = steps.get("keep_making");
        steps.put("keep_tip", new Step(making.setup(), making.open(), () -> {
            making.after().run();
            if (Minecraft.getInstance().screen instanceof AdvancedAssemblerScreen screen) {
                point(screen, screen.keepArea());
            }
        }));
        steps.put("keep_full", keep(() -> PartSlot.CHASSIS.item(2), (player, at) -> {
            stock(at, PartSlot.CHASSIS, 2, 2);
            keep(at, PartSlot.CHASSIS.item(2), 2);
        }));
        steps.put("keep_off", keep(() -> PartSlot.ROTOR.item(2), (player, at) -> supply(at, 64)));
        steps.put("keep_waits", keep(() -> PartSlot.CORE.item(4), (player, at) -> {
            supply(at, 64);
            for (int slot = 0; slot < AdvancedAssemblerBlockEntity.SUPPLIES; slot++) {
                if (at.supplies().getStackInSlot(slot).is(ModItems.RESONANCE_CRYSTAL.get())) {
                    at.supplies().setStackInSlot(slot, ItemStack.EMPTY);
                }
            }
            stock(at, PartSlot.CORE, 3, 4);
            keep(at, PartSlot.CORE.item(4), 2);
        }));
        // Two orders of the player's go before the rotors that are short.
        steps.put("keep_orders", keep(() -> PartSlot.ROTOR.item(2), (player, at) -> {
            supply(at, 64);
            stock(at, PartSlot.ROTOR, 1, 16);
            keep(at, PartSlot.ROTOR.item(2), 2);
            at.order(recipe(player.level(), ModItems.LIFT_COIL.get()), 2);
        }));
        steps.put("keep_eight", keep(() -> ModItems.FUSION_CORE_MODULE.get(), (player, at) -> {
            supply(at, 64);
            keep(at, ModItems.FUSION_CORE_MODULE.get(), 1);
        }));
        // The pages one by one, with work in the queue, things that are done and a full inventory.
        java.util.function.BiConsumer<ServerPlayer, AdvancedAssemblerBlockEntity> busy = (player, at) -> {
            supply(at, 40);
            keep(at, PartSlot.ROTOR.item(4), 2);
            keep(at, ModItems.PLATINGS.get(1).get(), 2);
            at.order(4, 1);
            at.order(recipe(player.level(), ModItems.PLATINGS.get(3).get()), 2);
            at.wrights().setStackInSlot(0, WrightItem.tierStack(4));
            at.wrights().setStackInSlot(1, WrightItem.tierStack(3));
            at.wrights().setStackInSlot(AdvancedAssemblerBlockEntity.GOODS, new ItemStack(ModItems.FUSION_CORE_MODULE.get()));
            at.wrights().setStackInSlot(AdvancedAssemblerBlockEntity.GOODS + 1, new ItemStack(ModItems.LIFT_COIL.get(), 12));
            player.getInventory().setItem(9, new ItemStack(PartSlot.ROTOR.item(3), 8));
            player.getInventory().setItem(10, new ItemStack(ModItems.PLATINGS.get(2).get(), 20));
            player.getInventory().setItem(11, WrightItem.tierStack(2));
            player.getInventory().setItem(12, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 12));
        };
        steps.put("assembler_build_wright", menu(5, false, busy));
        steps.put("assembler_storage", menu(5, true, busy));
        Step busyMenu = steps.get("assembler_build_wright");
        for (Map.Entry<String, java.util.function.Supplier<net.minecraft.world.item.Item>> each : Map.<String, java.util.function.Supplier<net.minecraft.world.item.Item>>of(
                "part", () -> PartSlot.ROTOR.item(4), "material", () -> ModItems.PLATINGS.get(1).get()).entrySet()) {
            steps.put("assembler_build_" + each.getKey(), new Step(busyMenu.setup(), busyMenu.open(), () -> {
                if (Minecraft.getInstance().screen instanceof AdvancedAssemblerScreen screen) {
                    noToasts();
                    screen.poseComponent(each.getValue().get(), 1);
                }
            }));
        }
        // Digital storage that is not linked, and an access point that is gone. The mouse is over what the header says.
        steps.put("assembler_not_linked", linked(null));
        steps.put("assembler_offline", linked(at -> new com.wrights.storage.DigitalLink(com.wrights.storage.DigitalLink.Kind.AE2,
                net.minecraft.core.GlobalPos.of(at.getLevel().dimension(), at.getBlockPos().above(20)))));
        steps.put("assembler_locked", pointed(menu(5, false, (player, at) -> {
            busy.accept(player, at);
            // In Creative nothing is locked.
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            DevShotSteps.research(player, true, ResearchNode.ADVANCED_ASSEMBLER, ResearchNode.CORE_RANGER, ResearchNode.ROTOR_RANGER, ResearchNode.CHASSIS_RANGER,
                    ResearchNode.FABRICATOR_RANGER);
        }), screen -> screen.tileOf(PartSlot.CORE.item(4))));
        // An Apex core that lacks its crystal, and an Apex that lacks rotors and what they are made of.
        steps.put("assembler_build_missing", keep(() -> PartSlot.CORE.item(5), (player, at) -> {
            busy.accept(player, at);
            supply(at, 6);
            for (int slot = 0; slot < AdvancedAssemblerBlockEntity.SUPPLIES; slot++) {
                if (at.supplies().belongs(slot) == ModItems.RESONANCE_CRYSTAL.get()) {
                    at.supplies().setStackInSlot(slot, ItemStack.EMPTY);
                }
            }
            stock(at, PartSlot.CORE, 4, 1);
            keep(at, PartSlot.CORE.item(5), 2);
        }));
        steps.put("assembler_build_wright_missing", menu(5, false, (player, at) -> {
            stock(at, PartSlot.ROTOR, 5, 1);
            at.wrights().setStackInSlot(0, ItemStack.EMPTY);
        }));
        steps.put("component_menu_parts", menu(3, true, (player, at) -> supply(at, 12)));
        Step more = steps.get("component_menu_parts");
        steps.put("component_menu_parts_2", new Step(more.setup(), more.open(), () -> {
            more.after().run();
            if (Minecraft.getInstance().screen instanceof AdvancedAssemblerScreen screen) {
                screen.getMenu().showSupplies(1);
            }
        }));
        steps.put("advanced_idle", new Step((player, pos) -> build(player, at(player), 1, false, 6000L), NOTHING, () -> DevShots.burst(8, 12)));
        steps.put("advanced_menu_parts", menu(3, true, (player, at) -> at.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(PartSlot.CORE, 2), ItemStack.EMPTY)));
        steps.put("advanced_menu_missing", menu(3, false, (player, at) -> at.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(PartSlot.ROTOR, 3),
                new ItemStack(PartSlot.ROTOR.item(3), 2))));
        steps.put("advanced_menu_wright", menu(3, false, (player, at) -> at.wrights().setStackInSlot(0, ItemStack.EMPTY)));
        steps.put("advanced_menu_locked", menu(5, false, (player, at) -> DevShotSteps.research(player, true, ResearchNode.ADVANCED_ASSEMBLER, ResearchNode.CORE_RANGER,
                ResearchNode.ROTOR_RANGER, ResearchNode.CHASSIS_RANGER, ResearchNode.FABRICATOR_RANGER)));
        steps.put("advanced_menu_queue", menu(4, false, (player, at) -> {
            at.order(4, 1);
            for (int tier = 1; tier <= 3; tier++) {
                at.wrights().setStackInSlot(0, tier == 1 ? ItemStack.EMPTY : WrightItem.tierStack(tier - 1));
                at.order(tier, 1);
            }
            at.wrights().setStackInSlot(0, WrightItem.tierStack(3));
        }));
        steps.put("advanced_row", new Step((player, pos) -> {
            for (int i = 0; i < 10; i++) {
                var bench = build(player, at(player).offset(i % 5 * 2 - 4, 0, -i / 5 * 2), 1 + i % 5, i > 4, 6000L);
                bench.order(1 + i % 5, 1);
            }
            Players.teleport(player, Players.level(player), at(player).getX() + 0.5D, at(player).getY() + 1, at(player).getZ() + 4.5D, 180.0F, 30.0F);
        }, NOTHING, () -> DevShots.burst(6, 20)));
        for (boolean unlocked : new boolean[] {false, true}) {
            String end = unlocked ? "_open" : "_locked";
            Runnable pick = () -> DevShots.server((player, pos) -> {
                if (unlocked) {
                    DevShotSteps.research(player, true, ResearchNode.values());
                }
            });
            steps.put("send_hangar" + end, new Step(DevShotSteps::hangar, DevShots::use, pick));
            steps.put("send_personal" + end, new Step(DevShotSteps::personal, DevShotSteps::openPersonal, pick));
        }
        for (ResearchNode node : new ResearchNode[] {ResearchNode.ADVANCED_ASSEMBLER, ResearchNode.ASSEMBLER_HYPER}) {
            steps.put("card_" + node.name().toLowerCase(java.util.Locale.ROOT), new Step(DevShotSteps::lab, DevShots::use, () -> DevShotSteps.labScreen(node, null, false, false, false)));
        }
        steps.put("card_hyper_open", new Step((player, pos) -> {
            DevShotSteps.lab(player, pos);
            DevShotSteps.research(player, true, java.util.Arrays.stream(ResearchNode.values()).filter(node -> node != ResearchNode.ASSEMBLER_HYPER).toArray(ResearchNode[]::new));
        }, DevShots::use, () -> DevShotSteps.labScreen(ResearchNode.ASSEMBLER_HYPER, null, false, false, false)));
        // With a lab in reach the text of a tier that is not researched is a link to it.
        java.util.function.BiConsumer<ServerPlayer, AdvancedAssemblerBlockEntity> labBeside = (player, at) -> {
            DevShotSteps.placeLab(player, at.getBlockPos().east(2));
            DevShotSteps.research(player, true, ResearchNode.ADVANCED_ASSEMBLER);
        };
        steps.put("advanced_menu_lab", menu(3, false, labBeside));
        Step linked = menu(3, false, labBeside);
        steps.put("advanced_menu_link", new Step(linked.setup(), linked.open(), () -> {
            linked.after().run();
            if (Minecraft.getInstance().screen instanceof AdvancedAssemblerScreen screen) {
                var link = screen.link();
                float factor = WrightsGuiScale.factor();
                double x = (link.x() + 20 - screen.width / 2.0) * factor + screen.width / 2.0;
                double y = (link.y() + 6 - screen.height / 2.0) * factor + screen.height / 2.0;
                screen.mouseClicked(x, y, 0);
            }
        }));
        // With an AE2 network: all in it, rotors that it has to make, and a core it has not got and cannot make.
        // The network needs a few seconds to start, so it is a step of its own before each of these.
        steps.put("ae2_network", new Step((player, old) -> {
            // Away from the networks and assemblers of the other pictures.
            BlockPos pos = beside(player);
            for (BlockPos floor : BlockPos.betweenClosed(pos.offset(-5, -1, -4), pos.offset(4, -1, 5))) {
                Players.level(player).setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
            }
            Players.teleport(player, Players.level(player), pos.getX() + 0.5D, pos.getY(), pos.getZ() - 1.5D, 0.0F, 30.0F);
            place(player, pos, 3, false, 6000L, Direction.NORTH);
            network(player, pos, 3);
        }, NOTHING, NOTHING));
        steps.put("advanced_ae2_ready", stored(PartSlot.values().length, 4));
        steps.put("advanced_ae2_makes", stored(PartSlot.values().length, 1));
        steps.put("advanced_ae2_lacks", stored(PartSlot.CORE.ordinal(), 4));
        steps.put("advanced_ae2_run", new Step((player, pos) -> {
            build(player, at(player), 4, false, 6000L);
            network(player, at(player), 4);
        }, () -> DevShots.server((player, pos) -> fill(player, at(player), 4, PartSlot.values().length, 4)), () -> {
            DevShots.server((player, pos) -> ((AdvancedAssemblerBlockEntity) Players.level(player).getBlockEntity(at(player))).order(4, 1));
            DevShots.burst(40, 4);
        }));
        // Someone else's: it can be looked at, but not used.
        steps.put("advanced_menu_stranger", menu(3, false, (player, bench) -> bench.own(java.util.UUID.randomUUID())));
        // An access point that touches no network, in the assembler's screen and when the controller is put in it.
        java.util.function.BiConsumer<ServerPlayer, AdvancedAssemblerBlockEntity> alone = (player, bench) -> {
            BlockPos point = bench.getBlockPos().offset(-2, 0, 1);
            com.wrights.job.WrightsGameTestsAe2Network.accessPoint(Players.level(player), point);
            com.wrights.storage.DigitalBinder.bindLinked(player, net.minecraft.core.GlobalPos.of(Players.level(player).dimension(), point));
            bench.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(PartSlot.CORE, 3), ItemStack.EMPTY);
        };
        steps.put("advanced_menu_unwired", menu(3, false, alone));
        steps.put("bind_unwired", new Step((player, pos) -> build(player, at(player), 3, false, 6000L), NOTHING,
                () -> DevShots.server((player, pos) -> alone.accept(player, (AdvancedAssemblerBlockEntity) Players.level(player).getBlockEntity(at(player))))));
        steps.put("advanced_menu_unpowered", menu(3, false, (player, bench) -> {
            network(player, bench.getBlockPos(), 3);
            Players.level(player).setBlockAndUpdate(bench.getBlockPos().offset(-3, 0, 4), Blocks.AIR.defaultBlockState());
        }));
        // The storage page of the menu with that access point.
        steps.put("info_unwired", new Step((player, pos) -> {
            alone.accept(player, build(player, at(player), 3, false, 6000L));
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        }, () -> {
            com.wrights.WrightsClientConfig.setMenuIntroSeen(true);
            DevShotSteps.menuPage(new StockPage());
            ToServer.send(new com.wrights.network.BlueprintPayloads.DigitalInfoRequest());
        }, NOTHING));
        // Two orders from storage networks and one of the player's.
        steps.put("component_menu_network", componentMenu(6, (player, at) -> {
            at.bring(recipe(player.level(), ModItems.PLATINGS.get(1).get()).needs(), made -> true, false);
            at.bring(recipe(player.level(), PartSlot.CHASSIS.item(2)).needs(), made -> true, false);
            supply(at, 64);
            at.order(recipe(player.level(), ModItems.LIFT_COIL.get()), 1);
        }));
        // The mouse on UPGRADE, with raw materials and Scout parts in the assembler and no network.
        steps.put("upgrade_made", new Step((player, pos) -> {
            forget(player);
            var bench = place(player, beside(player).east(3), 3, false, 6000L, Direction.NORTH);
            for (int slot = 0; slot < bench.stock().getSlots(); slot++) {
                bench.stock().setStackInSlot(slot, ItemStack.EMPTY);
            }
            supply(bench, 64);
            for (PartSlot part : PartSlot.values()) {
                bench.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(part, 1), new ItemStack(part.item(1), 4 * part.perWright()));
            }
            DevShotSteps.hangar(player, pos);
            ((com.wrights.block.WrightportBlockEntity) Players.level(player).getBlockEntity(pos)).setSwarm(Swarm.EMPTY.addUnit(new Loadout(2, 2, 2, 2), "Berta"));
            DevShotSteps.research(player, true, ResearchNode.values());
        }, DevShots::use, () -> {
            if (DevShotPlay.area("send") != null) {
                point(Minecraft.getInstance().screen, DevShotPlay.area("send"));
            }
        }));
        // A Spectator's right-click. Last in a run: the player stays one.
        for (boolean advanced : new boolean[] {false, true}) {
            steps.put(advanced ? "spectator_advanced" : "spectator_basic", new Step((player, pos) -> {
                if (advanced) {
                    place(player, pos, 3, false, 6000L, Direction.NORTH);
                } else {
                    makes(player, pos, ModItems.LIFT_COIL.get(), 1);
                }
                player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
            }, DevShots::use, () -> com.wrights.WrightsMod.LOGGER.info("QA: a Spectator sees {}", Minecraft.getInstance().screen)));
        }
        // The mouse on UPGRADE in both ports: of a Vector the kit is missing, and three rotors have to be made. Needs ae2_network before it.
        for (boolean personal : new boolean[] {false, true}) {
            steps.put(personal ? "upgrade_personal" : "upgrade_hangar", new Step((player, pos) -> {
                fill(player, beside(player), 3, PartSlot.CHASSIS.ordinal(), 1);
                // The port takes the place in front of the player, so the only assembler goes to one side, with an empty stock.
                for (var place : com.wrights.drone.AssemblerPlaces.get(player.level().getServer()).of(player.getUUID())) {
                    Players.level(player).removeBlockEntity(place.pos());
                    Players.level(player).setBlockAndUpdate(place.pos(), Blocks.AIR.defaultBlockState());
                    com.wrights.drone.AssemblerPlaces.get(player.level().getServer()).forget(place);
                }
                var stock = place(player, beside(player).east(3), 3, false, 6000L, Direction.NORTH).stock();
                for (int slot = 0; slot < stock.getSlots(); slot++) {
                    stock.setStackInSlot(slot, ItemStack.EMPTY);
                }
                Swarm crew = Swarm.EMPTY.addUnit(new Loadout(2, 2, 2, 2), "Berta").addUnit(Loadout.SCOUT, "Carl");
                if (personal) {
                    DevShotSteps.personal(player, pos);
                    Swarm.write(player.getMainHandItem(), crew);
                } else {
                    DevShotSteps.hangar(player, pos);
                    ((com.wrights.block.WrightportBlockEntity) Players.level(player).getBlockEntity(pos)).setSwarm(crew);
                }
                DevShotSteps.research(player, true, ResearchNode.values());
            }, personal ? DevShotSteps::openPersonal : DevShots::use, () -> {
                if (Minecraft.getInstance().screen instanceof HoloContainerScreen<?> screen) {
                    AdvancedAssemblerLayout.Area at = screen.onScreen("send");
                    if (at != null) {
                        point(screen, at);
                    }
                }
            }));
        }
        // From a port in view to the assembler and back.
        steps.put("send_round", new Step((player, pos) -> {
            BlockPos at = at(player);
            var level = Players.level(player);
            // Only one assembler may be left, or the wright goes to another.
            for (BlockPos each : BlockPos.betweenClosed(at.offset(-12, -2, -12), at.offset(12, 4, 12))) {
                if (level.getBlockEntity(each) instanceof AdvancedAssemblerBlockEntity) {
                    level.setBlockAndUpdate(each, Blocks.AIR.defaultBlockState());
                }
            }
            level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(16)).forEach(net.minecraft.world.entity.Entity::discard);
            build(player, at, 2, false, 6000L);
            BlockPos home = at.offset(-2, 0, 0);
            level.setBlockAndUpdate(home, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            if (level.getBlockEntity(home) instanceof com.wrights.block.WrightportBlockEntity port) {
                port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
                port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Berta"));
            }
            Players.teleport(player, level, at.getX() - 0.5D, at.getY(), at.getZ() + 2.6D, 180.0F, 30.0F);
        }, () -> DevShots.server((player, pos) -> com.wrights.drone.AssemblyTransfers.sendBay(player,
                com.wrights.drone.CraftDeliveries.Hangar.placed(player.getUUID(), Players.level(player).dimension(), at(player).offset(-2, 0, 0)), 0)),
                () -> DevShots.burst(50, 4)));
    }

    private static void order(int tier) {
        DevShots.server((player, pos) -> {
            if (Players.level(player).getBlockEntity(at(player)) instanceof AdvancedAssemblerBlockEntity bench) {
                bench.order(tier, 1);
            }
        });
    }

    private static Step run(int tier, boolean hyper, long time, int every, int shots) {
        return new Step((player, pos) -> build(player, at(player), tier, hyper, time), () -> {
        }, () -> {
            order(tier);
            DevShots.burst(shots, every);
        });
    }

    private static Step componentMenu(int index, java.util.function.BiConsumer<ServerPlayer, AdvancedAssemblerBlockEntity> change) {
        Step menu = menu(3, false, change);
        return new Step(menu.setup(), menu.open(), () -> {
            if (Minecraft.getInstance().screen instanceof AdvancedAssemblerScreen screen) {
                screen.poseComponent(COMPONENTS.get(index).get(), 1);
            }
        });
    }

    /** The Build page with that chosen, of an assembler with no parts in it before {@code change}. */
    private static Step keep(java.util.function.Supplier<net.minecraft.world.item.Item> item, java.util.function.BiConsumer<ServerPlayer, AdvancedAssemblerBlockEntity> change) {
        Step menu = menu(3, false, (player, at) -> {
            for (int slot = 0; slot < at.stock().getSlots(); slot++) {
                at.stock().setStackInSlot(slot, ItemStack.EMPTY);
            }
            change.accept(player, at);
        });
        return new Step(menu.setup(), menu.open(), () -> {
            if (Minecraft.getInstance().screen instanceof AdvancedAssemblerScreen screen) {
                noToasts();
                screen.poseComponent(item.get(), 1);
            }
        });
    }

    private static void keep(AdvancedAssemblerBlockEntity bench, net.minecraft.world.item.Item item, int batches) {
        bench.keep(recipe(bench.getLevel(), item), batches);
    }

    private static void stock(AdvancedAssemblerBlockEntity bench, PartSlot part, int tier, int count) {
        bench.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(part, tier), new ItemStack(part.item(tier), count));
    }

    static void supply(AdvancedAssemblerBlockEntity bench, int count) {
        for (int slot = 0; slot < AdvancedAssemblerBlockEntity.SUPPLIES; slot++) {
            var item = bench.supplies().belongs(slot);
            if (item != null) {
                bench.supplies().setStackInSlot(slot, new ItemStack(item, count));
            }
        }
    }

    /** Takes the platings out, so that they have to be made first. */
    private static void platings(AdvancedAssemblerBlockEntity bench) {
        for (int slot = 0; slot < AdvancedAssemblerBlockEntity.SUPPLIES; slot++) {
            if (ModItems.PLATINGS.get(3).get() == bench.supplies().belongs(slot) || ModItems.PLATINGS.get(4).get() == bench.supplies().belongs(slot)) {
                bench.supplies().setStackInSlot(slot, ItemStack.EMPTY);
            }
        }
    }

    private static Step pointed(Step step, java.util.function.Function<AdvancedAssemblerScreen, AdvancedAssemblerLayout.Area> over) {
        return new Step(step.setup(), step.open(), () -> {
            step.after().run();
            if (Minecraft.getInstance().screen instanceof AdvancedAssemblerScreen screen) {
                point(screen, over.apply(screen));
            }
        });
    }

    private static Step linked(@org.jetbrains.annotations.Nullable java.util.function.Function<AdvancedAssemblerBlockEntity, com.wrights.storage.DigitalLink> to) {
        return pointed(menu(5, false, (player, at) -> {
            var link = to == null ? com.wrights.storage.DigitalLink.NONE : to.apply(at);
            com.wrights.schematic.SchematicLibrary.get(player.level().getServer()).setDigital(player.getUUID(), link);
            com.wrights.blueprint.BlueprintSessions.get(player).setDigitalLink(link);
            stock(at, PartSlot.ROTOR, 5, 1);
        }), AdvancedAssemblerScreen::digital);
    }

    /** Nothing in front of the menu. */
    private static void noToasts() {
        Minecraft.getInstance().getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        Minecraft.getInstance().getToasts().clear();
    }

    private static Step menu(int tier, boolean parts, java.util.function.BiConsumer<ServerPlayer, AdvancedAssemblerBlockEntity> change) {
        return new Step((player, pos) -> {
            change.accept(player, place(player, pos, tier, false, 6000L, Direction.NORTH));
        }, DevShots::use, () -> {
            if (Minecraft.getInstance().screen instanceof AdvancedAssemblerScreen screen) {
                noToasts();
                screen.pose(tier, parts);
            }
        });
    }

    /** The menu of an assembler with an empty stock beside an AE2 network without the part {@code none}, and with so many rotors. */
    private static Step stored(int none, int rotors) {
        return new Step((player, pos) -> {
            fill(player, beside(player), 3, none, rotors);
        }, () -> {
            DevShots.use();
        }, () -> {
            if (Minecraft.getInstance().screen instanceof AdvancedAssemblerScreen screen) {
                screen.pose(3, false);
                // The mouse over the first tile, for what it says.
                point(screen, screen.tile(0));
            }
        });
    }

    private static void point(net.minecraft.client.gui.screens.Screen screen, AdvancedAssemblerLayout.Area over) {
        try {
            var window = Minecraft.getInstance().getWindow();
            float factor = WrightsGuiScale.factor();
            double x = ((over.x() + over.w() / 2.0 - screen.width / 2.0) * factor + screen.width / 2.0) * window.getScreenWidth() / window.getGuiScaledWidth();
            double y = ((over.y() + over.h() / 2.0 - screen.height / 2.0) * factor + screen.height / 2.0) * window.getScreenHeight() / window.getGuiScaledHeight();
            for (String name : new String[] {"xpos", "ypos"}) {
                var field = net.minecraft.client.MouseHandler.class.getDeclaredField(name);
                field.setAccessible(true);
                field.setDouble(Minecraft.getInstance().mouseHandler, name.equals("xpos") ? x : y);
            }
        } catch (ReflectiveOperationException e) {
            com.wrights.WrightsMod.LOGGER.error("QA: no mouse", e);
        }
    }

    private static com.wrights.storage.DigitalLink link(ServerPlayer player, BlockPos assembler) {
        return new com.wrights.storage.DigitalLink(com.wrights.storage.DigitalLink.Kind.AE2,
                net.minecraft.core.GlobalPos.of(Players.level(player).dimension(), assembler.offset(-3, 0, 3)));
    }

    /** Links the player to a new AE2 network that makes rotors of that tier, and empties the assembler's stock. */
    private static void network(ServerPlayer player, BlockPos assembler, int tier) {
        com.wrights.job.WrightsGameTestsAe2Network.build(Players.level(player), assembler.offset(-3, 0, 3), new ItemStack(net.minecraft.world.item.Items.STONE),
                new ItemStack(PartSlot.ROTOR.item(tier)));
        com.wrights.schematic.SchematicLibrary.get(player.level().getServer()).setDigital(player.getUUID(), link(player, assembler));
        com.wrights.blueprint.BlueprintSessions.get(player).setDigitalLink(link(player, assembler));
        var stock = ((AdvancedAssemblerBlockEntity) Players.level(player).getBlockEntity(assembler)).stock();
        for (int slot = 0; slot < stock.getSlots(); slot++) {
            stock.setStackInSlot(slot, ItemStack.EMPTY);
        }
    }

    private static void fill(ServerPlayer player, BlockPos assembler, int tier, int none, int rotors) {
        for (PartSlot part : PartSlot.values()) {
            com.wrights.storage.DigitalNetworks.extract(player, Players.level(player), link(player, assembler), part.item(tier), 10_000);
            if (part.ordinal() != none) {
                com.wrights.storage.DigitalNetworks.insert(player, Players.level(player), link(player, assembler),
                        new ItemStack(part.item(tier), part == PartSlot.ROTOR ? rotors : 2));
            }
        }
        com.wrights.storage.DigitalNetworks.insert(player, Players.level(player), link(player, assembler), new ItemStack(net.minecraft.world.item.Items.STONE, 64));
    }

    /** Where the assembler of ae2_network stands. */
    private static BlockPos beside(ServerPlayer player) {
        return at(player).offset(48, 0, 48);
    }

    private static BlockPos at(ServerPlayer player) {
        return Players.level(player).getSharedSpawnPos().offset(-24, 0, 12).atY(262);
    }

    /** An Advanced Assembler with full power, every part and the wright that tier begins with, the player in front of it. */
    private static AdvancedAssemblerBlockEntity build(ServerPlayer player, BlockPos at, int tier, boolean hyper, long time) {
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-3, -1, -2), at.offset(2, -1, 5))) {
            Players.level(player).setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        var bench = place(player, at, tier, hyper, time, Direction.SOUTH);
        Players.teleport(player, Players.level(player), at.getX() + 0.85D, at.getY(), at.getZ() + 1.9D, 168.0F, 32.0F);
        return bench;
    }

    /** Takes away the player's assemblers from earlier pictures, with the wrights in them. */
    static void forget(ServerPlayer player) {
        for (var place : com.wrights.drone.AssemblerPlaces.get(player.level().getServer()).of(player.getUUID())) {
            Players.level(player).removeBlockEntity(place.pos());
            Players.level(player).setBlockAndUpdate(place.pos(), Blocks.AIR.defaultBlockState());
            com.wrights.drone.AssemblerPlaces.get(player.level().getServer()).forget(place);
        }
    }

    static AdvancedAssemblerBlockEntity place(ServerPlayer player, BlockPos at, int tier, boolean hyper, long time, Direction facing) {
        var level = Players.level(player);
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        ResearchNode[] nodes = java.util.Arrays.stream(ResearchNode.values()).filter(node -> hyper || node != ResearchNode.ASSEMBLER_HYPER).toArray(ResearchNode[]::new);
        DevShotSteps.research(player, true, nodes);
        level.removeBlockEntity(at);
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, ModBlocks.ADVANCED_ASSEMBLER.get().defaultBlockState().setValue(AdvancedAssemblerBlock.FACING, facing));
        var bench = (AdvancedAssemblerBlockEntity) level.getBlockEntity(at);
        bench.own(player.getUUID());
        while (bench.energy().receiveEnergy(Integer.MAX_VALUE, false) > 0) {
            continue;
        }
        for (PartSlot part : PartSlot.values()) {
            for (int i = 1; i <= 5; i++) {
                if (part.item(i) != null) {
                    bench.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(part, i), new ItemStack(part.item(i), 4 * part.perWright()));
                }
            }
        }
        if (tier > 1) {
            bench.wrights().setStackInSlot(0, WrightItem.tierStack(tier - 1));
        }
        Levels.setTime(level, time);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.getInventory().setItem(1, new ItemStack(ModBlocks.ADVANCED_ASSEMBLER_ITEM.get()));
        player.getInventory().setItem(2, new ItemStack(ModItems.CONTROLLER.get()));
        return bench;
    }
}
