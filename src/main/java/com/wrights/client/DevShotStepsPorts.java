package com.wrights.client;

import java.util.Arrays;

import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.energy.FusionCore;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModItems;
import com.wrights.item.PortItems;
import com.wrights.item.PortUpgrades;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.research.ResearchNode;

/** The pictures of the Wright Hangar, one for each thing it can show. */
final class DevShotStepsPorts {
    private DevShotStepsPorts() {
    }

    static void add(Map<String, Step> steps) {
        Swarm rangers = Swarm.EMPTY.addUnit(new Loadout(2, 2, 2, 2), "").addUnit(new Loadout(2, 2, 2, 2), "Berta").addUnit(Loadout.SCOUT, "");
        placed(steps, "port_ranger", rangers, node -> true);
        placed(steps, "port_research", rangers, node -> node != ResearchNode.CHASSIS_VECTOR && node != ResearchNode.FABRICATOR_VECTOR);
        placed(steps, "port_by_hand", Swarm.EMPTY.addUnit(Loadout.SCOUT, "").addUnit(Loadout.SCOUT, "").addUnit(Loadout.SCOUT, ""),
                node -> node != ResearchNode.ADVANCED_ASSEMBLER && node.age() < 4);
        placed(steps, "port_apex", Swarm.EMPTY.addUnit(new Loadout(5, 5, 5, 5), "The fastest wright here"), node -> true);
        placed(steps, "port_mixed", DevShotSteps.crew(), node -> true, "bay_2");
        placed(steps, "port_empty", Swarm.EMPTY, node -> true);
        placed(steps, "port_card", rangers, node -> true, "plate_ROTOR");
        placed(steps, "port_bag", rangers, node -> true, "bag");
        placed(steps, "port_add", rangers, node -> true, "bay_3");
        pick(steps, "port_pick", rangers, "bay_3");
        pick(steps, "port_pick_many", rangers, "bay_3", "several");
        pick(steps, "port_pick_scrolled", rangers, "bay_3");
        Step scrolled = steps.get("port_pick_scrolled");
        steps.put("port_pick_scrolled", new Step(scrolled.setup(), scrolled.open(), () -> {
            scrolled.after().run();
            DevShots.burst(3, 10, shot -> scroll(-2));
        }));
        pick(steps, "port_pick_full", rangers, "bay_3");
        Step full = steps.get("port_pick_full");
        steps.put("port_pick_full", new Step(full.setup(), full.open(), () -> {
            full.after().run();
            // Another player takes the last bays while the list is open.
            var server = Minecraft.getInstance().getSingleplayerServer();
            server.execute(() -> {
                if (server.getPlayerList().getPlayers().getFirst().containerMenu instanceof com.wrights.menu.WrightportMenu menu && menu.port() != null) {
                    var port = (WrightportBlockEntity) server.getPlayerList().getPlayers().getFirst().level().getBlockEntity(menu.pos());
                    Swarm crew = port.swarm();
                    while (crew.room() > 0) {
                        crew = crew.addUnit();
                    }
                    port.setSwarm(crew);
                }
            });
        }));
        placed(steps, "port_store", rangers, node -> true, "store");
        stored(steps, "port_store_chest", rangers, true, "store");
        stored(steps, "port_store_gone", rangers, false, "store");
        stored(steps, "port_store_side", rangers, true);
        stored(steps, "port_store_two", rangers, true, "store", "store_digital");
        stored(steps, "port_store_digital", rangers, true, "store", "store_digital", "store_chest", "store_shut");
        stored(steps, "port_store_none", rangers, true, "store", "store_chest");
        stored(steps, "port_store_none_side", rangers, true, "store", "store_chest", "store_shut");
        placed(steps, "port_long", Swarm.EMPTY.addUnit(new Loadout(4, 4, 4, 4), "ABCDEFGHIJKLMNOPQRSTUVWX"), node -> true);
        placed(steps, "port_marked", rangers, node -> true, "mark_all");
        placed(steps, "port_name", rangers, node -> true, "bay_1", "name");
        Step ranger = steps.get("port_ranger");
        steps.put("port_away", new Step((player, pos) -> {
            ranger.setup().accept(player, pos);
            DevShotAssembler.place(player, pos.offset(3, 0, 0), 3, false, 6000L, net.minecraft.core.Direction.NORTH);
        }, ranger.open(), () -> press("send")));
        placed(steps, "port_work", rangers, node -> true, "work", "work_any", "work_quarry", "work_haul");
        placed(steps, "port_work_set", rangers, node -> true, "work", "work_any", "work_quarry", "work_haul", "work_shut");
        placed(steps, "port_work_one", rangers, node -> true, "work", "work_any", "work_copy", "work_shut");
        hint(steps, "port_hint", rangers);
        hint(steps, "port_hint_work", rangers, MessageBox.ID);
        personal(steps, "personal_work", many(4), 6, false, node -> true, "work", "work_any", "work_quarry", "work_haul");
        personal(steps, "personal_work_set", many(4), 6, false, node -> true, "work", "work_any", "work_quarry", "work_haul", "close");
        personal(steps, "personal_1", many(1), 4, false, node -> node != ResearchNode.BAY_UPGRADE_1);
        personal(steps, "personal_2", many(2), 5, false, node -> node != ResearchNode.BAY_UPGRADE_2);
        personal(steps, "personal_4", many(4), 5, false, node -> node != ResearchNode.BAY_UPGRADE_2);
        personal(steps, "personal_7", many(7), 7, false, node -> node != ResearchNode.BAY_UPGRADE_3, "bay_3");
        personal(steps, "personal_10", many(10), 10, true, node -> true);
        personal(steps, "personal_named", many(4), 6, false, node -> true, "bay_1");
        personal(steps, "personal_empty", Swarm.EMPTY, 4, false, node -> node.age() < 3);
        personal(steps, "personal_research", many(5), 6, false, node -> node.age() < 3, "bay_1");
        tidy(steps, "personal_tidy", 0);
        tidy(steps, "personal_tidy_locked", 0, "place_15");
        tidy(steps, "personal_tidy_keep", 0, "place_9");
        tidy(steps, "personal_tidy_choose", 0, "place_10", "mode/2");
        tidy(steps, "personal_tidy_choose_all", 0, "place_9", "other", "pick_all");
        tidy(steps, "personal_tidy_picked", 0, "place_9", "other", "pick_1");
        tidy(steps, "personal_tidy_pick_full", 2, "place_9", "other", "pick_1");
        tidy(steps, "personal_tidy_done", 0, "place_11", "tidy_now");
        tidy(steps, "personal_tidy_full", 2, "tidy_now");
        tidy(steps, "personal_tidy_none", 1, "place_0");
        // On its way, waiting for the only wright, and without one.
        tidy(steps, "personal_tidy_way", 0, "tidy_now");
        tidy(steps, "personal_tidy_busy", 0, "tidy_now");
        tidy(steps, "personal_tidy_no_wright", 0);
        tidy(steps, "personal_tidy_ports", 3, "tidy_uses");
        tidy(steps, "personal_tidy_went", 3, "tidy_now");
        tidy(steps, "personal_tidy_went_more", 3, "tidy_now", "tidy_more");
        for (String name : new String[] {"personal_tidy", "personal_tidy_ports", "personal_tidy_went", "personal_tidy_went_more"}) {
            for (int scale = 2; scale <= 4; scale++) {
                int size = scale;
                Step plain = steps.get(name);
                steps.put(name + "_scale" + scale, new Step(plain.setup(), () -> {
                    Minecraft.getInstance().options.guiScale().set(size);
                    Minecraft.getInstance().resizeDisplay();
                    plain.open().run();
                }, plain.after()));
            }
        }
        personal(steps, "personal_bag", many(4), 6, false, node -> true, "bag");
        personal(steps, "personal_add", many(3), 6, false, node -> true, "bay_3");
        personal(steps, "personal_pick", many(3), 6, false, node -> true, "bay_3");
        Step picks = steps.get("personal_pick");
        steps.put("personal_pick", new Step((player, pos) -> {
            picks.setup().accept(player, pos);
            wrights(player.getInventory(), 9);
        }, picks.open(), picks.after()));
        personal(steps, "personal_marked", many(6), 8, false, node -> true, "mark_all", "bay_2", "name");
    }

    private static void placed(Map<String, Step> steps, String name, Swarm crew, java.util.function.Predicate<ResearchNode> done, String... clicks) {
        steps.put(name, new Step((player, pos) -> {
            DevShotSteps.hangar(player, pos);
            if (Players.level(player).getBlockEntity(pos) instanceof WrightportBlockEntity port) {
                port.setSwarm(crew);
            }
            DevShotSteps.research(player, true, Arrays.stream(ResearchNode.values()).filter(done).toArray(ResearchNode[]::new));
        }, DevShots::use, () -> press(clicks)));
    }

    /** A quarry beside the port waits, as every wright in it is set to other work. */
    private static void hint(Map<String, Step> steps, String name, Swarm crew, String... clicks) {
        stored(steps, name, crew, true, clicks);
        Step plain = steps.get(name);
        steps.put(name, new Step((player, pos) -> {
            plain.setup().accept(player, pos);
            var level = Players.level(player);
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            player.setInvulnerable(true);
            var library = com.wrights.schematic.SchematicLibrary.get(player.level().getServer());
            library.jobsFor(player.getUUID()).stream().filter(job -> !job.finished()).toList().forEach(job -> com.wrights.job.JobManager.stop(player, job));
            if (level.getBlockEntity(pos) instanceof WrightportBlockEntity port) {
                port.refundEnergy(100_000);
                // Those the player carries and those of other ports too, or one of them would take the job.
                var all = new java.util.ArrayList<>(com.wrights.drone.WrightHomes.nearby(player).units());
                for (var placed : com.wrights.drone.WrightLedger.get(player.level().getServer()).listed(player.getUUID())) {
                    if (level.isLoaded(placed.pos()) && level.getBlockEntity(placed.pos()) instanceof WrightportBlockEntity other) {
                        all.addAll(other.swarm().units());
                    }
                }
                all.forEach(unit -> com.wrights.job.CrewRoster.setWork(player, unit.id(), java.util.Set.of(com.wrights.crew.JobType.HARVEST)));
                com.wrights.crew.CrewBook.sync(player);
            }
            var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
            var at = pos.offset(-3, 1, 0);
            level.setBlockAndUpdate(at, stone);
            var block = new com.wrights.schematic.Schematic(java.util.UUID.randomUUID(), "Mine - Quarry", 1, 1, 1, java.util.List.of(new com.wrights.schematic.Schematic.Entry((short) 0, (short) 0, (short) 0, stone, false)),
                    at, at, Ids.of(level.dimension()).toString(), 0, 0, 0, true);
            com.wrights.WrightsMod.LOGGER.info("QA: a quarry waits: {}", com.wrights.job.JobManager.startMine(player, block, at, true, com.wrights.dig.DigMode.VOID, "Mine - Quarry", 0, true));
        }, plain.open(), plain.after()));
    }

    /** The same with a chest bound to the port. @param there the chest still stands there */
    private static void stored(Map<String, Step> steps, String name, Swarm crew, boolean there, String... clicks) {
        placed(steps, name, crew, node -> true, clicks);
        Step plain = steps.get(name);
        steps.put(name, new Step((player, pos) -> {
            plain.setup().accept(player, pos);
            var level = Players.level(player);
            var chest = pos.offset(3, 0, 0);
            level.setBlockAndUpdate(chest, (there ? net.minecraft.world.level.block.Blocks.CHEST : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState());
            if (level.getBlockEntity(pos) instanceof WrightportBlockEntity port) {
                port.setSupplyChest(chest);
                port.setStorage(null);
            }
        }, plain.open(), plain.after()));
    }

    /** The list of a free bay, with wrights in the bag and in the port's chest. */
    private static void pick(Map<String, Step> steps, String name, Swarm crew, String... clicks) {
        stored(steps, name, crew, true, clicks);
        Step plain = steps.get(name);
        steps.put(name, new Step((player, pos) -> {
            plain.setup().accept(player, pos);
            wrights(player.getInventory(), 9);
            if (Players.level(player).getBlockEntity(pos.offset(3, 0, 0)) instanceof net.minecraft.world.Container chest) {
                wrights(chest, 0);
                chest.setItem(8, com.wrights.item.WrightItem.stack(new Loadout(5, 5, 5, 5), "", 2));
            }
        }, plain.open(), plain.after()));
    }

    private static void wrights(net.minecraft.world.Container into, int at) {
        into.setItem(at, com.wrights.item.WrightItem.stack(Loadout.SCOUT, "", 12));
        into.setItem(at + 1, com.wrights.item.WrightItem.stack(new Loadout(3, 3, 3, 3), "Annabelle the Great One of all", 1));
        into.setItem(at + 2, com.wrights.item.WrightItem.stack(new Loadout(1, 2, 2, 3), "", 1));
        ItemStack fitted = com.wrights.item.WrightItem.stack(new Loadout(4, 4, 4, 4), "", 1);
        com.wrights.drone.WrightModules.NONE.with(com.wrights.drone.ModuleSlot.MINING, new ItemStack(ModItems.FORTUNE_MODULE_3.get()))
                .with(com.wrights.drone.ModuleSlot.TOOL, new ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE)).write(fitted);
        into.setItem(at + 3, fitted);
        into.setItem(at + 4, com.wrights.item.WrightItem.tierStack(2));
    }

    private static void scroll(double by) {
        var screen = Minecraft.getInstance().screen;
        if (screen != null) {
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, by);
        }
    }

    /** The personal port in the hand, with that many wrights and bays. */
    private static void personal(Map<String, Step> steps, String name, Swarm crew, int bays, boolean fusion, java.util.function.Predicate<ResearchNode> done, String... clicks) {
        steps.put(name, new Step((player, pos) -> {
            DevShotSteps.personal(player, pos);
            ItemStack port = player.getMainHandItem();
            var items = PortItems.read(port);
            items.set(PortUpgrades.Kind.BAYS.slot(), bays > 4 ? new ItemStack(ModItems.BAY_UPGRADE.get(), bays - 4) : ItemStack.EMPTY);
            if (fusion) {
                items.set(0, new ItemStack(ModItems.FUSION_CORE_MODULE.get()));
            }
            PortItems.write(port, items);
            Swarm.write(port, crew);
            if (fusion) {
                PortEnergy.writeItem(port, PortEnergy.itemCapacity(port));
                FusionCore.ignite(port);
            }
            DevShotSteps.research(player, true, Arrays.stream(ResearchNode.values()).filter(done).toArray(ResearchNode[]::new));
        }, DevShotSteps::openPersonal, () -> press(clicks)));
    }

    /** The Tidy page over some things in the inventory. The clicks after the first wait for the server's answer. @param kind 0 a chest, 1 no storage, 2 a full chest, 3 the chests of placed ports and digital storage that is off */
    private static void tidy(Map<String, Step> steps, String name, int kind, String... clicks) {
        personal(steps, name, many(4), 6, false, node -> true);
        Step plain = steps.get(name);
        steps.put(name, new Step((player, pos) -> {
            plain.setup().accept(player, pos);
            var bag = player.getInventory();
            ItemStack port = player.getMainHandItem();
            bag.clearContent();
            bag.setItem(Players.slot(bag), port);
            // The wrights of the worn port do it.
            ItemStack worn = name.equals("personal_tidy_no_wright") ? ItemStack.EMPTY : new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            if (!worn.isEmpty()) {
                Swarm.write(worn, name.equals("personal_tidy_busy") ? Swarm.EMPTY.addUnit(Loadout.SCOUT, "") : many(4));
            }
            top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).ifPresent(handler -> handler.setEquippedCurio(com.wrights.drone.Wrightports.SLOT, 0, worn));
            var things = java.util.List.of(new ItemStack(Items.TORCH, 50), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 12), new ItemStack(Items.IRON_PICKAXE),
                    new ItemStack(Items.OAK_LOG, 33), new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.REDSTONE, 5), new ItemStack(ModItems.CONTROLLER.get()), new ItemStack(Items.GLASS, 64));
            for (int i = 0; i < things.size(); i++) {
                bag.setItem(9 + i * 2, things.get(i));
                bag.setItem(i == Players.slot(bag) ? 8 : i, i % 2 == 0 ? things.get(i).copy() : ItemStack.EMPTY);
            }
            var rules = com.wrights.tidy.TidyRules.first(Players.items(bag)).with(20, com.wrights.tidy.TidyRules.Place.keep(new ItemStack(Items.BREAD), 16))
                    .with(9, com.wrights.tidy.TidyRules.Place.keep(new ItemStack(Items.TORCH), 32));
            com.wrights.tidy.TidyBook.get(player.level().getServer()).put(player.getUUID(), rules);
            var chest = pos.offset(3, 0, 0);
            Players.level(player).setBlockAndUpdate(chest, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
            if (kind == 2 && Players.level(player).getBlockEntity(chest) instanceof net.minecraft.world.Container full) {
                for (int i = 0; i < full.getContainerSize(); i++) {
                    full.setItem(i, new ItemStack(Items.GRAVEL, 64));
                }
            }
            if (kind == 3) {
                tidyPorts(player, pos);
            }
            var at = kind == 1 || kind == 3 ? null : net.minecraft.core.GlobalPos.of(player.level().dimension(), chest);
            com.wrights.blueprint.BlueprintSessions.get(player).setSupply(at == null ? null : chest, at == null ? null : at.dimension());
            com.wrights.schematic.SchematicLibrary.get(player.level().getServer()).setSupply(player.getUUID(), at);
            com.wrights.logistics.StorageNets.playerChestBound(player, at);
        }, plain.open(), () -> {
            // The hint on how to walk would lie over the page.
            Minecraft.getInstance().getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            Minecraft.getInstance().getToasts().clear();
            press("tidy");
            for (int i = 0; i < clicks.length; i++) {
                String click = clicks[i];
                java.util.concurrent.CompletableFuture.delayedExecutor(400L + 150L * i, java.util.concurrent.TimeUnit.MILLISECONDS).execute(() -> Minecraft.getInstance().execute(() -> press(click)));
            }
        }));
    }

    /** Two placed ports with chests for some of the things, and digital storage that does not answer. */
    private static void tidyPorts(net.minecraft.server.level.ServerPlayer player, net.minecraft.core.BlockPos pos) {
        var level = Players.level(player);
        String[] names = {"Main Base", "The Old Wrightport Behind the Hill"};
        for (int i = 0; i < names.length; i++) {
            var at = pos.offset(5, 0, 3 + i * 3);
            level.setBlockAndUpdate(at, com.wrights.block.ModBlocks.WRIGHTPORT.get().defaultBlockState());
            if (level.getBlockEntity(at) instanceof WrightportBlockEntity port) {
                port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
                port.setLabel(names[i]);
            }
        }
        DevShotSteps.research(player, true, ResearchNode.CHEST_TAGS);
        String[] takes = {"cobblestone", "torch", "redstone", "oak_log"};
        for (int i = 0; i < takes.length; i++) {
            var at = pos.offset(3, 0, 2 + i * 2);
            level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
            com.wrights.logistics.StorageNets.tag(player, level, at, com.wrights.logistics.ChestRole.STORAGE,
                    com.wrights.logistics.ChestFilter.pick(java.util.List.of(net.minecraft.resources.ResourceLocation.withDefaultNamespace(takes[i])), java.util.List.of()));
            com.wrights.logistics.StorageNets.setName(player, level, at, i == 1 ? "Torches and all other lights" : i == 0 ? "Stone" : "", false);
        }
        com.wrights.schematic.SchematicLibrary.get(player.level().getServer()).setDigital(player.getUUID(), new com.wrights.storage.DigitalLink(com.wrights.storage.DigitalLink.Kind.AE2, net.minecraft.core.GlobalPos.of(level.dimension(), pos.offset(8, 0, 0))));
    }

    private static Swarm many(int count) {
        Swarm crew = Swarm.EMPTY.withBays(10);
        for (int i = 0; i < count; i++) {
            int tier = new int[] {3, 2, 1, 5, 2, 4, 3, 1, 2, 3}[i];
            crew = crew.addUnit(new Loadout(tier, tier, tier, tier), i == 1 ? "Annabelle the Great One" : "");
        }
        return crew;
    }

    static void press(String... ids) {
        for (String id : ids) {
            if (Minecraft.getInstance().screen instanceof HoloContainerScreen<?> screen) {
                screen.press(id);
            }
        }
    }
}
