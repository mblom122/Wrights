package com.wrights.client;

import java.util.HashMap;
import java.util.List;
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
import com.wrights.platform.Chunks;
import com.wrights.platform.Entities;
import com.wrights.platform.Players;
import com.wrights.research.Research;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.platform.Levels;

/** The screens {@link DevShots} knows how to set up and open. Development only. */
final class DevShotSteps {
    record Step(BiConsumer<ServerPlayer, BlockPos> setup, Runnable open, Runnable after) {
    }

    private static final Map<String, Step> STEPS = new HashMap<>();

    static {
        DevShotAssembler.add(STEPS);
        DevShotStepsPorts.add(STEPS);
        DevShotStepsPortMap.add(STEPS);
        DevShotStepsDig.add(STEPS);
        DevShotStepsOreMap.add(STEPS);
        DevShotStepsDigLive.add(STEPS);
        DevShotStepsPortal.add(STEPS);
        DevShotStepsCrew.add(STEPS);
        DevShotPlay.add(STEPS);
        DevShotStepsFusion.add(STEPS);
        DevShotStepsPanel.add(STEPS);
        DevShotStepsHeld.add(STEPS);
        DevShotStepsChests.add(STEPS);
        DevShotStepsHarvest.add(STEPS);
        DevShotStepsMenus.add(STEPS);
        DevShotStepsControls.add(STEPS);
        DevShotStepsStorage.add(STEPS);
        DevShotStepsLogistics.add(STEPS);
        DevShotStepsBeams.add(STEPS);
        DevShotStepsRules.add(STEPS);
        DevShotStepsTidy.add(STEPS);
        DevShotStepsRoutines.add(STEPS);
        STEPS.put("lab", new Step(DevShotSteps::lab, DevShots::use, () -> {
        }));
        STEPS.put("lab_far", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(null, null, false, false, false)));
        STEPS.put("lab_home", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(null, null, false, false, false)));
        STEPS.put("lab_slice_controller", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(null, ResearchNode.Branch.CONTROLLER, false, false, false)));
        STEPS.put("lab_slice_wrights", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(null, ResearchNode.Branch.WRIGHTS, false, false, false)));
        STEPS.put("lab_slice_digging", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(null, ResearchNode.Branch.DIGGING, false, false, false)));
        STEPS.put("lab_slice_ports", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(null, ResearchNode.Branch.PORTS, false, false, false)));
        STEPS.put("lab_card_done", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(ResearchNode.CHASSIS_RANGER, null, false, false, false)));
        STEPS.put("lab_queue", new Step(DevShotSteps::labQueue, DevShots::use, () -> labScreen(null, null, false, false, true)));
        STEPS.put("lab_card", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(ResearchNode.CHASSIS_VECTOR, null, false, false, false)));
        STEPS.put("lab_card_add", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(ResearchNode.SHAPE, null, false, false, false)));
        STEPS.put("lab_card_later", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(ResearchNode.CHASSIS_TEMPEST, null, false, false, false)));
        STEPS.put("lab_card_unknown", new Step(DevShotSteps::lab, DevShots::use, () -> labScreen(ResearchNode.SCANNING, null, false, false, false)));
        STEPS.put("lab_samples", new Step((player, pos) -> {
            lab(player, pos);
            if (Players.level(player).getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
                lab.samples().setStackInSlot(2, ItemStack.EMPTY);
                lab.samples().insertItem(1, new ItemStack(ModItems.sample(2), 9), false);
            }
            player.getInventory().setItem(3, new ItemStack(ModItems.sample(1), 7));
            player.getInventory().setItem(12, new ItemStack(ModItems.sample(3), 5));
            player.getInventory().setItem(13, new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 32));
        }, DevShots::use, () -> {
        }));
        // Three labs on the same project, and what each slot looks like while they work.
        STEPS.put("lab_team", new Step(DevShotSteps::labTeam, DevShots::use, () -> {
        }));
        STEPS.put("lab_team_samples", new Step(DevShotSteps::labTeam, DevShots::use, () -> labScreen(null, null, true, false, false)));
        STEPS.put("lab_basic_samples", new Step((player, pos) -> basicLab(player, pos, 2), DevShots::use, () -> labScreen(null, null, true, false, false)));
        // The map dragged eight times at each of the three sizes, and then the flight into a slice: names must stay on their platforms.
        STEPS.put("lab_pan", new Step(DevShotSteps::lab, DevShots::use, () -> {
            labScreen(null, ResearchNode.Branch.WRIGHTS, false, false, false);
            DevShots.burst(24, 3, shot -> dragMap(shot % 8 == 0, shot % 2 == 0 ? 31 : -17, shot % 4 < 2 ? 13 : -9));
        }));
        // Free zoom, this many notches in from the whole map.
        for (int notches : new int[] {3, 6, 9, 12, 16}) {
            STEPS.put("lab_zoom_" + notches, new Step(DevShotSteps::lab, DevShots::use, () -> {
                labScreen(null, null, false, false, false);
                if (net.minecraft.client.Minecraft.getInstance().screen instanceof ResearchLabScreen screen) {
                    double x = screen.width * 0.62;
                    double y = screen.height * 0.38;
                    screen.mouseScrolled(x, y, 0, notches);
                }
            }));
        }
        STEPS.put("lab_fly", new Step(DevShotSteps::lab, DevShots::use, () -> {
            labScreen(null, null, false, false, false);
            DevShots.burst(30, 1, shot -> {
                if (shot == 2 && net.minecraft.client.Minecraft.getInstance().screen instanceof ResearchLabScreen screen) {
                    // The Wrights tab at GUI scale 3 in 1920x1080.
                    screen.mouseClicked(280, 68, 0);
                    screen.mouseReleased(280, 68, 0);
                }
            });
        }));
        STEPS.put("lab_ages", new Step((player, pos) -> {
            lab(player, pos);
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            player.setExperienceLevels(9);
            ResearchLedger.get(player.level().getServer()).placed(player.getUUID(), 320, 3);
            player.getInventory().setItem(4, new ItemStack(com.wrights.drone.PartSlot.CORE.item(3)));
            player.getInventory().setItem(5, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));
        }, DevShots::use, () -> labScreen(null, null, false, true, false)));
        STEPS.put("lab_ages_last", new Step((player, pos) -> {
            lab(player, pos);
            ResearchLedger.get(player.level().getServer()).setAge(player.getUUID(), 5);
        }, DevShots::use, () -> labScreen(null, null, false, true, false)));
        STEPS.put("lab_fresh", new Step((player, pos) -> {
            lab(player, pos);
            ResearchLedger.get(player.level().getServer()).setAge(player.getUUID(), 1);
        }, DevShots::use, () -> DevShots.server((player, pos) -> {
            labScreen(null, null, false, false, false);
            ResearchLedger.get(player.level().getServer()).setAge(player.getUUID(), 2);
        })));
        // A basic lab in the Vector age, with one of its projects open that this lab cannot do.
        STEPS.put("lab_basic", new Step((player, pos) -> basicLab(player, pos, 3), DevShots::use, () -> labScreen(ResearchNode.CORE_VECTOR, null, false, false, false)));
        STEPS.put("lab_basic_project", new Step((player, pos) -> basicLab(player, pos, 2), DevShots::use, () -> labScreen(ResearchNode.RESEARCH_LAB, null, false, false, false)));
        STEPS.put("lab_basic_ages", new Step((player, pos) -> basicLab(player, pos, 2), DevShots::use, () -> labScreen(null, null, false, true, false)));
        for (net.minecraft.core.Direction facing : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            STEPS.put("desk_" + facing.getName(), new Step((player, pos) -> desk(player, facing, ResearchNode.ROTOR_RANGER, 5), () -> {
        }, () -> {
        }));
        }
        STEPS.put("desk_one", new Step((player, pos) -> desk(player, net.minecraft.core.Direction.SOUTH, ResearchNode.RESEARCH_LAB, 1), () -> {
        }, () -> {
        }));
        STEPS.put("desk_wait", new Step((player, pos) -> desk(player, net.minecraft.core.Direction.SOUTH, ResearchNode.MIRROR, 0), () -> {
        }, () -> {
        }));
        STEPS.put("desk_off", new Step((player, pos) -> desk(player, net.minecraft.core.Direction.SOUTH, null, 0), () -> {
        }, () -> {
        }));
        // Projects with levels: with none done, some, and all.
        for (int age = 1; age <= 5; age++) {
            // The name of each age where the buttons are, on the lab's screen and in the menu.
            int named = age;
            STEPS.put("levels_age_" + age, new Step((player, pos) -> levels(player, pos, 3, false), DevShots::use, () -> {
                labScreen(ResearchNode.WORK_APEX, null, false, false, false);
                if (net.minecraft.client.Minecraft.getInstance().screen instanceof ResearchLabScreen screen) {
                    ageUnderButton(screen.map(), named, screen.width / 2.0 - 190, screen.height / 2.0 + 80);
                }
            }));
            STEPS.put("levels_menuage_" + age, new Step((player, pos) -> levels(player, pos, 3, false), () -> menuPage("research"), () -> {
                if (net.minecraft.client.Minecraft.getInstance().screen instanceof MenuFrame frame && frame.page() instanceof ResearchPage page) {
                    page.map().open(ResearchNode.WORK_APEX, 0, true);
                    ageUnderButton(page.map(), named, 70, 200);
                }
            }));
        }
        STEPS.put("levels_price", new Step((player, pos) -> {
            levels(player, pos, 3, false);
            charge(player, pos, 143_000);
        }, DevShots::use, () -> labScreen(ResearchNode.WORK_APEX, null, false, false, false)));
        for (ResearchNode node : List.of(ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE)) {
            BiConsumer<ServerPlayer, BlockPos> all = (player, pos) -> {
                levels(player, pos, 11, false);
                if (node == ResearchNode.WORMHOLE) {
                    research(player, true, ResearchNode.ROTOR_RANGER, ResearchNode.ROTOR_VECTOR);
                    ResearchLedger.get(player.level().getServer()).setAge(player.getUUID(), 5);
                }
                charge(player, pos, 143_000);
            };
            STEPS.put("levels_text_" + node.id(), new Step(all, DevShots::use, () -> labScreen(node, null, false, false, false)));
            STEPS.put("levels_menutext_" + node.id(), new Step(all, () -> menuPage("research"), () -> {
                if (net.minecraft.client.Minecraft.getInstance().screen instanceof MenuFrame frame && frame.page() instanceof ResearchPage page) {
                    page.showFirst(node);
                }
            }));
        }
        STEPS.put("levels_chalk_scout", new Step((player, pos) -> desk(player, net.minecraft.core.Direction.SOUTH, ResearchNode.WORK_SCOUT, 0, 5), () -> {
        }, () -> {
        }));
        for (int level : new int[] {0, 1}) {
            STEPS.put("levels_chalk_ranger_" + level, new Step((player, pos) -> desk(player, net.minecraft.core.Direction.SOUTH, ResearchNode.WORK_RANGER, level, 5), () -> {
            }, () -> {
            }));
        }
        for (int level : new int[] {0, 3, 4, 10, 11}) {
            STEPS.put("levels_beams_" + level, new Step((player, pos) -> levels(player, pos, level, false), DevShots::use, () -> labScreen(ResearchNode.STRONGER_BEAMS, null, false, false, false)));
            STEPS.put("levels_card_" + level, new Step((player, pos) -> levels(player, pos, level, false), DevShots::use, () -> labScreen(ResearchNode.WORK_APEX, null, false, false, false)));
            STEPS.put("levels_map_" + level, new Step((player, pos) -> levels(player, pos, level, false), DevShots::use, () -> labScreen(null, ResearchNode.Branch.WRIGHTS, false, false, false)));
            STEPS.put("levels_power_" + level, new Step((player, pos) -> levels(player, pos, level, false), DevShots::use, () -> labScreen(ResearchNode.STRONGER_OVERDRIVE, null, false, false, false)));
            STEPS.put("levels_wormhole_" + level, new Step((player, pos) -> levels(player, pos, level, false), DevShots::use, () -> labScreen(ResearchNode.APEX_WORMHOLE, null, false, false, false)));
            STEPS.put("levels_menu_" + level, new Step((player, pos) -> levels(player, pos, level, false), () -> menuPage("research"), () -> {
                if (net.minecraft.client.Minecraft.getInstance().screen instanceof MenuFrame frame && frame.page() instanceof ResearchPage page) {
                    page.showFirst(ResearchNode.WORK_APEX);
                }
            }));
        }
        STEPS.put("levels_queue", new Step((player, pos) -> levels(player, pos, 3, true), DevShots::use, () -> labScreen(ResearchNode.WORK_APEX, null, false, false, true)));
        STEPS.put("levels_running", new Step((player, pos) -> levels(player, pos, 3, true), DevShots::use, () -> labScreen(ResearchNode.WORK_APEX, null, false, false, false)));
        for (String name : STEPS.keySet().stream().filter(name -> name.startsWith("levels_")).toList()) {
            for (int scale = 2; scale <= 4; scale++) {
                int size = scale;
                Step plain = STEPS.get(name);
                STEPS.put(name + "_scale" + scale, new Step(plain.setup(), () -> {
                    net.minecraft.client.Minecraft.getInstance().options.guiScale().set(size);
                    net.minecraft.client.Minecraft.getInstance().resizeDisplay();
                    plain.open().run();
                }, plain.after()));
            }
        }
        // Labs of a player who pays for the power, as in Survival. The number is how many FE the lab has.
        for (int energy : new int[] {143_000, 0}) {
            String name = energy > 0 ? "lab_power" : "lab_power_none";
            STEPS.put(name, new Step((player, pos) -> {
                lab(player, pos);
                charge(player, pos, energy);
            }, DevShots::use, () -> labScreen(null, null, false, false, false)));
            STEPS.put(name + "_card", new Step((player, pos) -> {
                lab(player, pos);
                charge(player, pos, energy);
            }, DevShots::use, () -> labScreen(ResearchNode.CHASSIS_VECTOR, null, false, false, false)));
            STEPS.put(name + "_basic", new Step((player, pos) -> {
                basicLab(player, pos, 2);
                // A project of the Ranger age, as those of the Scout age need no power.
                for (ResearchNode need : ResearchNode.RESEARCH_LAB.needs()) {
                    ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), need);
                }
                if (Players.level(player).getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
                    lab.pick(ResearchNode.RESEARCH_LAB);
                }
                Research.sync(player);
                charge(player, pos, energy);
            }, DevShots::use, () -> labScreen(null, null, false, false, false)));
            STEPS.put(name + "_team", new Step((player, pos) -> {
                labTeam(player, pos);
                charge(player, pos, energy);
                charge(player, pos.above(), 200_000);
                charge(player, pos.above(2), 200_000);
            }, DevShots::use, () -> labScreen(null, null, false, false, false)));
            STEPS.put(name + "_holo", new Step((player, pos) -> {
                holo(player, ResearchNode.ROTOR_RANGER, 5);
                charge(player, bayLab(player), energy);
            }, () -> {
            }, () -> {
            }));
            STEPS.put(name + "_desk", new Step((player, pos) -> {
                desk(player, net.minecraft.core.Direction.SOUTH, ResearchNode.RESEARCH_LAB, 5);
                charge(player, bayLab(player), energy);
            }, () -> {
            }, () -> {
            }));
        }
        STEPS.put("lab_holo_lab", new Step((player, pos) -> holo(player, ResearchNode.RESEARCH_LAB, 2), () -> {
        }, () -> {
        }));
        STEPS.put("lab_holo_part", new Step((player, pos) -> holo(player, ResearchNode.ROTOR_RANGER, 5), () -> {
        }, () -> {
        }));
        STEPS.put("lab_holo_tool", new Step((player, pos) -> holo(player, ResearchNode.SHAPE, 1), () -> {
        }, () -> {
        }));
        STEPS.put("lab_holo_kit", new Step((player, pos) -> holo(player, ResearchNode.CHASSIS_VECTOR, 2), () -> {
        }, () -> {
        }));
        STEPS.put("lab_holo_off", new Step((player, pos) -> holo(player, null, 0), () -> {
        }, () -> {
        }));
        STEPS.put("lab_empty", new Step(DevShotSteps::labEmpty, DevShots::use, () -> {
        }));
        STEPS.put("menu", new Step((player, pos) -> {
            research(player, true, ResearchNode.MINING);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        },
                () -> net.minecraft.client.Minecraft.getInstance().setScreen(MainMenu.front()), () -> {
                }));
        // Fills a world for someone to try the mod in. Run it once, then keep the world.
        STEPS.put("fill_world", new Step(DevShotSteps::fillWorld, () -> {
        }, () -> {
        }));
        // The pages as they are in the open world, which these do not change.
        for (String name : new String[] {"build", "dig", "blueprints", "jobs", "learn", "settings", "hangar", "research"}) {
            STEPS.put("see_" + name, new Step((player, pos) -> {
            }, () -> menuPage(name), () -> {
            }));
        }
        STEPS.put("see_front", new Step((player, pos) -> {
        }, () -> net.minecraft.client.Minecraft.getInstance().setScreen(MainMenu.front()), () -> {
        }));
        STEPS.put("see_lab", new Step((player, pos) -> {
        }, () -> {
            // The controller would mark a corner instead.
            Players.select(net.minecraft.client.Minecraft.getInstance().player.getInventory(), 5);
            DevShots.use();
        }, () -> {
        }));
        STEPS.put("menu_front", new Step((player, pos) -> {
            wear(player, pos);
            research(player, true, ResearchNode.MINING, ResearchNode.SHAPE);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        }, () -> net.minecraft.client.Minecraft.getInstance().setScreen(MainMenu.front()), () -> {
        }));
        // The menu key itself, and then the Build platform.
        STEPS.put("menu_key", new Step(DevShotSteps::menuPlayer, () -> net.minecraft.client.KeyMapping.click(WrightsInput.MENU.getKey()), () -> {
        }));
        STEPS.put("menu_key_build", new Step(DevShotSteps::menuPlayer, () -> net.minecraft.client.KeyMapping.click(WrightsInput.MENU.getKey()), () -> MainMenu.open("build")));
        for (String tool : List.of("shape", "place", "copy", "swap", "mirror", "quarry", "stairs_down", "mine_ores")) {
            STEPS.put("menu_" + tool, new Step(DevShotSteps::menuPlayer, () -> menuPage(toolPage(tool)), () -> {
            }));
        }
        STEPS.put("menu_shapes", new Step(DevShotSteps::menuPlayer, () -> menuPage(new ShapesPage(() -> {
        })), () -> {
        }));
        for (ToolView.Category category : ToolView.Category.values()) {
            String tool = category == ToolView.Category.DIG ? "mirror" : "shape";
            STEPS.put("menu_more_" + category.name().toLowerCase(java.util.Locale.ROOT), new Step(DevShotSteps::menuPlayer,
                    () -> menuPage(new MorePage(toolPage(tool)::view, category)), () -> {
                    }));
        }
        STEPS.put("menu_plans", new Step(DevShotSteps::plans, () -> menuPage("blueprints"), () -> WrightsClientState.selected = null));
        STEPS.put("menu_plans_one", new Step(DevShotSteps::plans, () -> menuPage("blueprints"), () -> choosePlan(1)));
        STEPS.put("menu_plans_short", new Step(DevShotSteps::plans, () -> menuPage("blueprints"), () -> choosePlan(3)));
        STEPS.put("menu_plans_folders", new Step(DevShotSteps::plans, () -> menuPage("blueprints"), () -> {
            PlanShelf.view = PlanShelf.View.FOLDERS;
            choosePlan(100);
        }));
        STEPS.put("menu_plans_more", new Step(DevShotSteps::plans, () -> menuPage("blueprints"), () -> {
            choosePlan(2);
            if (net.minecraft.client.Minecraft.getInstance().screen instanceof MenuFrame frame && frame.page() instanceof BlueprintsPage page) {
                page.shelf().select(new java.util.UUID(7, 2), false, false);
                frame.open(new BlueprintMorePage(page.shelf(), page.doing()));
            }
        }));
        STEPS.put("menu_learn", new Step(DevShotSteps::menuPlayer, () -> menuPage("learn"), () -> {
            lessons(3, -1, -1);
            press("lesson/PARTS");
        }));
        STEPS.put("menu_learn_going", new Step(DevShotSteps::menuPlayer, () -> {
            lessons(3, com.wrights.learn.Lesson.SHAPE.ordinal(), -1);
            menuPage("learn");
        }, () -> {
        }));
        STEPS.put("menu_learn_locked", new Step((player, pos) -> {
            menuPlayer(player, pos);
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            research(player, true);
        }, () -> menuPage("learn"), () -> {
            lessons(3, -1, -1);
            press("lesson/COPY");
        }));
        STEPS.put("menu_help", new Step(DevShotSteps::menuPlayer, () -> menuPage(new HelpPage(key -> net.minecraft.network.chat.Component.translatable(key).getString())), () -> {
        }));
        STEPS.put("menu_offer", new Step(DevShotSteps::menuPlayer, () -> menuPage(new OfferPage(() -> {
        }, () -> {
        })), () -> {
        }));
        STEPS.put("lesson_card", new Step(DevShotSteps::menuPlayer, () -> lessons(0, com.wrights.learn.Lesson.SHAPE.ordinal(), -1), () -> {
        }));
        STEPS.put("lesson_card_done", new Step(DevShotSteps::menuPlayer, () -> {
        }, () -> lessons(4, -1, com.wrights.learn.Lesson.SHAPE.ordinal())));
        STEPS.put("menu_research", new Step((player, pos) -> {
            menuPlayer(player, pos);
            research(player, true, ResearchNode.MINING, ResearchNode.SHAPE, ResearchNode.CHASSIS_RANGER);
            ResearchLedger.get(player.level().getServer()).setAge(player.getUUID(), 2);
            Research.sync(player);
        }, () -> menuPage("research"), () -> {
        }));
        STEPS.put("menu_research_slice", new Step((player, pos) -> {
        }, () -> menuPage("research"), () -> press("slice/WRIGHTS")));
        STEPS.put("menu_research_one", new Step((player, pos) -> {
        }, () -> {
            menuPage("research");
            press("slice/WRIGHTS");
        }, () -> {
            if (net.minecraft.client.Minecraft.getInstance().screen instanceof MenuFrame frame && frame.page() instanceof ResearchPage page) {
                page.show(ResearchNode.ROTOR_RANGER);
            }
        }));
        STEPS.put("menu_hangar", new Step(DevShotSteps::plans, () -> menuPage("hangar"), () -> {
        }));
        STEPS.put("menu_hangar_placed", new Step(DevShotSteps::plans, () -> menuPage("hangar"), () -> {
            if (net.minecraft.client.Minecraft.getInstance().screen instanceof MenuFrame frame && frame.page() instanceof HangarPage page && !WrightsClientState.placedPorts.isEmpty()) {
                page.choose(WrightsClientState.placedPorts.getFirst());
            }
        }));
        STEPS.put("menu_set_look", new Step((player, pos) -> {
        }, () -> menuPage("settings"), () -> press("category/LOOK")));
        STEPS.put("menu_set_building", new Step((player, pos) -> {
        }, () -> menuPage("settings"), () -> press("category/BUILDING")));
        STEPS.put("menu_set_supply", new Step((player, pos) -> {
        }, () -> menuPage("settings"), () -> press("category/SUPPLY")));
        STEPS.put("menu_set_messages", new Step((player, pos) -> {
        }, () -> menuPage("settings"), () -> press("category/MESSAGES")));
        STEPS.put("menu_set_screen", new Step((player, pos) -> {
        }, () -> menuPage("settings"), () -> press("category/SCREEN")));
        STEPS.put("menu_set_all", new Step((player, pos) -> {
        }, () -> menuPage("settings"), () -> press("all")));
        STEPS.put("menu_set_modes", new Step((player, pos) -> {
        }, () -> menuPage("settings"), () -> net.minecraft.client.Minecraft.getInstance().setScreen(new ModePlaceScreen(null))));
        STEPS.put("menu_jobs", new Step(DevShotSteps::plans, () -> menuPage("jobs"), () -> jobPage(JobsPage.live(), 3)));
        STEPS.put("menu_jobs_many", new Step(DevShotSteps::plans, () -> menuPage("jobs"), () -> jobPage(JobsPage.live(), 9)));
        // Those that wait and those that are finished stand under the running ones.
        STEPS.put("menu_jobs_rows", new Step(DevShotSteps::plans, () -> {
            menuPage("jobs");
            jobPage(JobsPage.live(), 3);
        }, () -> DevShots.burst(6, 3, shot -> {
            var screen = net.minecraft.client.Minecraft.getInstance().screen;
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
        })));
        STEPS.put("menu_job_waits", new Step(DevShotSteps::plans, () -> menuPage("jobs"), () -> jobPage(JobsPage.live().page(new java.util.UUID(8, 3)), 3)));
        STEPS.put("menu_job_done", new Step(DevShotSteps::plans, () -> menuPage("jobs"), () -> jobPage(JobsPage.live().page(new java.util.UUID(8, 6)), 3)));
        STEPS.put("menu_job", new Step(DevShotSteps::plans, () -> menuPage("jobs"), () -> {
            jobPage(JobsPage.live().page(new java.util.UUID(8, 0)), 3);
        }));
        STEPS.put("menu_crew", new Step(DevShotSteps::plans, () -> menuPage("jobs"), () -> {
            jobs(3);
            CrewPage page = new CrewPage(payload -> {
            }, () -> null);
            jobPage(page, 3);
            MenuParts parts = new MenuParts();
            page.parts(parts);
            parts.all().stream().filter(part -> part.id().startsWith("wright/")).findFirst().ifPresent(part -> part.click().run());
        }));
        STEPS.put("menu_stock", new Step(DevShotSteps::plans, () -> menuPage("jobs"), () -> {
            WrightsClientState.digitalBound = true;
            WrightsClientState.digitalOnline = true;
            WrightsClientState.digitalInfoAt = 0L;
            WrightsClientState.digitalLines = java.util.stream.Stream.of(net.minecraft.world.item.Items.STONE_BRICKS, net.minecraft.world.item.Items.OAK_PLANKS, net.minecraft.world.item.Items.GLASS)
                    .map(item -> new com.wrights.network.BlueprintPayloads.DigitalInfoLine(net.minecraft.world.item.Item.getId(item), 1234, item == net.minecraft.world.item.Items.GLASS)).toList();
            jobPage(new StockPage());
        }));
        STEPS.put("menu_link", new Step(DevShotSteps::plans, () -> menuPage("jobs"), () -> {
            WrightsClientState.digitalBound = false;
            jobPage(new LinkPage(payload -> {
            }, () -> null));
        }));
        STEPS.put("menu_history", new Step(DevShotSteps::plans, () -> menuPage("jobs"), () -> {
            WrightsClientState.history = java.util.stream.IntStream.range(0, 8).mapToObj(i -> new com.wrights.network.BlueprintPayloads.HistoryLine(i, "Small house " + i, i % 2 == 0 ? "" : "You stopped it",
                    "Overworld at 12, 64, -30", 0L, 9, 6, 7, 240, 75)).toList();
            jobPage(new HistoryPage());
        }));
        STEPS.put("hangar", new Step(DevShotSteps::hangar, DevShots::use, () -> {
        }));
        STEPS.put("personal", new Step(DevShotSteps::personal, DevShotSteps::openPersonal, () -> {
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
            Players.select(minecraft.player.getInventory(), 8);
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
                            Levels.setTime(Players.level(player), time);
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
            ((com.wrights.block.BasicAssemblerBlockEntity) Players.level(player).getBlockEntity(pos)).items().setStackInSlot(
                    com.wrights.block.BasicAssemblerBlockEntity.WRIGHT, ItemStack.EMPTY);
        }, DevShots::use, () -> {
        }));
        STEPS.put("assembler_night", new Step((player, pos) -> assembler(player, 1, false), () -> DevShots.server((player, pos) -> Levels.setTime(Players.level(player), 18000L)), () -> {
        }));
        STEPS.put("assembler_night_run", new Step((player, pos) -> assembler(player, 3, true), () -> DevShots.server((player, pos) -> Levels.setTime(Players.level(player), 18000L)),
                () -> DevShots.burst(16, 24)));
        for (boolean build : new boolean[] {false, true}) {
            STEPS.put(build ? "shift_menu_build" : "shift_menu", new Step((player, pos) -> {
                research(player, true, ResearchNode.values());
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
            }, () -> net.minecraft.client.Minecraft.getInstance().options.keyShift.setDown(true), () -> {
                WrightsInput.HOLD_MENU.openTop();
                if (build) {
                    WrightsInput.HOLD_MENU.enter();
                }
            }));
        }
        STEPS.put("assembler_menu", new Step((player, pos) -> bench(player, pos), DevShots::use, () -> {
        }));
        STEPS.put("assembler_menu_run", new Step((player, pos) -> {
            bench(player, pos, 1);
            ((com.wrights.block.BasicAssemblerBlockEntity) Players.level(player).getBlockEntity(pos)).start(player);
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
    /** Everything researched, and some blocks to build with. */
    static void menuPlayer(ServerPlayer player, BlockPos pos) {
        wear(player, pos);
        research(player, true, ResearchNode.values());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        player.getInventory().add(new ItemStack(net.minecraft.world.item.Items.STONE_BRICKS, 64));
    }

    static ToolPage toolPage(String tool) {
        boolean dig = !List.of("shape", "place", "copy", "swap", "mirror").contains(tool);
        com.wrights.WrightsClientConfig.setShapeMaterials(List.of(new com.wrights.blueprint.ShapeMaterials.Entry(net.minecraft.world.item.Items.STONE_BRICKS, 1)));
        return new ToolPage(dig ? "dig" : "build", tool, HoldMenuTree::build, MainMenu::open);
    }

    static void menuPage(MenuPage page) {
        MenuFrame frame = MainMenu.front();
        net.minecraft.client.Minecraft.getInstance().setScreen(frame);
        frame.open(page);
    }

    static void menuPage(String name) {
        PlanShelf.view = PlanShelf.View.ALL;
        net.minecraft.client.Minecraft.getInstance().setScreen(MainMenu.at(name));
    }

    private static void jobPage(MenuPage page) {
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof MenuFrame frame) {
            frame.open(page);
        }
    }

    /** Keeps made-up jobs in the list; the server sends the real ones all the time. */
    static void jobPage(MenuPage page, int running) {
        jobPage(new MenuPage() {
            @Override
            public net.minecraft.network.chat.Component title() {
                return page.title();
            }

            @Override
            public net.minecraft.network.chat.Component corner() {
                return page.corner();
            }

            @Override
            public void parts(MenuParts parts) {
                if (WrightsClientState.jobs.stream().noneMatch(job -> job.id().getMostSignificantBits() == 8)) {
                    jobs(running);
                }
                page.parts(parts);
            }
        });
    }

    /** Pretends some jobs run: the first ones run, then two wait, then the rest is finished. */
    private static void jobs(int running) {
        String[] called = {"Small bridge", "Round tower", "The long name of my very big castle wall"};
        var hand = new com.wrights.network.BlueprintPayloads.CrewHand(new java.util.UUID(9, 1), com.wrights.entity.DroneEntity.WAIT_ITEMS, false, true, 0, 2, new BlockPos(3, 64, 5), new BlockPos(4, 64, 5),
                new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS), false);
        var player = net.minecraft.client.Minecraft.getInstance().player;
        List<java.util.UUID> crew = new java.util.ArrayList<>(com.wrights.drone.Wrightports.swarm(player).units().stream().map(com.wrights.drone.Swarm.Unit::id).limit(1).toList());
        crew.add(new java.util.UUID(9, 1));
        List<com.wrights.network.BlueprintPayloads.JobLine> lines = new java.util.ArrayList<>();
        for (int i = 0; i < running + 5; i++) {
            boolean waits = i >= running && i < running + 2;
            boolean finished = i >= running + 2;
            java.util.UUID id = new java.util.UUID(8, i);
            lines.add(new com.wrights.network.BlueprintPayloads.JobLine(id, called[i % 3], finished ? 300 : 40 + i * 30, 300, 0, 0, i == 1, false, finished, finished && i % 2 == 0, false, i == running + 3, i == running + 4,
                    "minecraft:overworld", new BlockPos(120, 64, -30), new BlockPos(120, 64, -30), 9, 6, 7, i == 1 ? 0 : 2, i == 0 ? crew : List.of(), 2400, i == 1 ? com.wrights.job.BuildJob.HOLD_MANUAL : com.wrights.job.BuildJob.HOLD_NONE,
                    i == running ? com.wrights.job.BuildJob.WAIT_ITEMS : com.wrights.job.BuildJob.WAIT_NONE, 1, BlockPos.ZERO, false, i == running + 1, 2, 5, "", false, List.of(hand), finished ? 300 : 40 + i * 30, 7 + i * 5));
            if (!finished) {
                var bits = new java.util.ArrayList<com.wrights.network.BlueprintPayloads.Bit>();
                var kinds = com.wrights.blueprint.Shapes.Kind.values();
                List<BlockPos> cells = com.wrights.blueprint.Shapes.blocks(kinds[i % kinds.length], new BlockPos(20, 20, 20), 7, 5, 5, false, 0, 0);
                BlockPos min = com.wrights.blueprint.Shapes.origin(cells);
                for (BlockPos cell : cells) {
                    BlockPos at = cell.subtract(min);
                    var block = at.getY() % 2 == 0 ? net.minecraft.world.level.block.Blocks.OAK_PLANKS : net.minecraft.world.level.block.Blocks.STONE_BRICKS;
                    bits.add(new com.wrights.network.BlueprintPayloads.Bit((short) at.getX(), (short) at.getY(), (short) at.getZ(), net.minecraft.world.level.block.Block.getId(block.defaultBlockState())));
                }
                WrightsClientState.applyJobHologram(new com.wrights.network.BlueprintPayloads.JobHologram(id, BlockPos.ZERO, 64, 64, 64, false, bits, "minecraft:overworld", false));
            }
        }
        WrightsClientState.jobs = lines;
    }

    /** Clicks a part of the page that is open. */
    /** Shows lessons as if the server had told of them. */
    private static void lessons(int done, int active, int finished) {
        LearnState.accept(new com.wrights.network.LearnPayloads.LessonSync(done, active, done, 100, finished, finished < 0 ? 0 : 10));
    }

    /** Clicks that thing on the page, or the first one of a kind when the name ends with a slash. */
    static void press(String id) {
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof MenuFrame frame) {
            MenuParts parts = new MenuParts();
            frame.page().parts(parts);
            parts.all().stream().filter(part -> id.endsWith("/") ? part.id().startsWith(id) : part.id().equals(id)).findFirst().ifPresent(part -> part.click().run());
        }
    }

    private static void choosePlan(int n) {
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof MenuFrame frame && frame.page() instanceof BlueprintsPage page) {
            page.shelf().select(new java.util.UUID(7, n), false, false);
        }
    }

    /** Some blueprints of many forms, and two folders. */
    private static void plans(ServerPlayer player, BlockPos pos) {
        menuPlayer(player, pos);
        var library = com.wrights.schematic.SchematicLibrary.get(player.level().getServer());
        var names = new java.util.HashMap<java.util.UUID, String>();
        library.shelf().createFolder(new java.util.UUID(7, 100), net.minecraft.Util.NIL_UUID, "Houses", names);
        library.shelf().createFolder(new java.util.UUID(7, 101), new java.util.UUID(7, 100), "Towers", names);
        String[] called = {"Small bridge", "Round tower", "The long name of my very big castle wall", "Glass dome", "Pyramid", "Ring", "Pillar", "Garden floor", "Cube"};
        var kinds = com.wrights.blueprint.Shapes.Kind.values();
        var blocks = List.of(net.minecraft.world.level.block.Blocks.STONE_BRICKS, net.minecraft.world.level.block.Blocks.OAK_PLANKS, net.minecraft.world.level.block.Blocks.WHITE_CONCRETE,
                net.minecraft.world.level.block.Blocks.GLASS, net.minecraft.world.level.block.Blocks.SANDSTONE);
        for (int i = 0; i < called.length; i++) {
            java.util.List<com.wrights.schematic.Schematic.Entry> entries = new java.util.ArrayList<>();
            java.util.List<BlockPos> cells = com.wrights.blueprint.Shapes.blocks(kinds[i % kinds.length], new BlockPos(20, 20, 20), 5 + i, 4, 3, false, 0, 0);
            BlockPos min = com.wrights.blueprint.Shapes.origin(cells);
            BlockPos size = com.wrights.blueprint.Shapes.extent(cells);
            for (BlockPos cell : cells) {
                BlockPos at = cell.subtract(min);
                entries.add(new com.wrights.schematic.Schematic.Entry((short) at.getX(), (short) at.getY(), (short) at.getZ(), blocks.get((i + at.getY() / 2) % blocks.size()).defaultBlockState(), false));
            }
            java.util.UUID id = new java.util.UUID(7, i + 1);
            names.put(id, called[i]);
            library.putSchematic(new com.wrights.schematic.Schematic(id, called[i], size.getX(), size.getY(), size.getZ(), entries, BlockPos.ZERO, BlockPos.ZERO, "minecraft:overworld"));
            if (i % 4 == 1 && !library.shelf().favorite(player.getUUID(), id)) {
                library.shelf().toggleFavorite(player.getUUID(), id);
            }
        }
        com.wrights.network.BlueprintNetwork.syncLibrary(player);
    }

    static void wear(ServerPlayer player, BlockPos pos) {
        personal(player, pos);
        ItemStack port = player.getItemInHand(InteractionHand.MAIN_HAND).copy();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.getInventory().setItem(8, port.copy());
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .ifPresent(handler -> handler.setEquippedCurio(com.wrights.drone.Wrightports.SLOT, 0, port));
        var level = Players.level(player);
        Levels.setTime(level, 6000L);
        level.setWeatherParameters(6000, 0, false, false);
        BlockPos at = level.getSharedSpawnPos().offset(-12, 0, -12).atY(260);
        for (BlockPos clear : BlockPos.betweenClosed(at.offset(-5, 0, -5), at.offset(5, 4, 5))) {
            level.setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
        }
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-5, -1, -5), at.offset(5, -1, 5))) {
            level.setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        Players.teleport(player, level, at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, 180.0F, 15.0F);
    }

    /** Both controllers in the hotbar, one in a frame ahead and one on the floor, on the platform {@link #wear} builds. */
    private static void controllers(ServerPlayer player, BlockPos pos) {
        wear(player, pos);
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .ifPresent(handler -> handler.setEquippedCurio(com.wrights.drone.Wrightports.SLOT, 0, ItemStack.EMPTY));
        player.getInventory().setItem(0, new ItemStack(ModItems.CONTROLLER.get()));
        player.getInventory().setItem(1, new ItemStack(ModItems.CREATIVE_CONTROLLER.get()));
        var level = Players.level(player);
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
        var level = Players.level(player);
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
        Players.select(minecraft.player.getInventory(), slot);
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
        var drone = new com.wrights.entity.DroneEntity(com.wrights.entity.ModEntities.DRONE.get(), Players.level(player)) {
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
        Entities.put(drone, player.getX() + 1.0D, player.getY() + 2.5D, player.getZ() + 3.0D, 0.0F, 0.0F);
        Players.level(player).addFreshEntity(drone);
        drone.flyHome(player, 0, 1, null);
    }

    private static void flyOut(ServerPlayer player) {
        var drone = scout(player, true);
        drone.departFromPlayer(player, player.position().add(0.0D, 4.0D, 20.0D), 0, 1);
        Players.level(player).addFreshEntity(drone);
    }

    static Step get(String name) {
        return STEPS.get(name);
    }

    private static void clearSpot(ServerPlayer player, BlockPos pos) {
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Players.level(player).setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        Players.level(player).setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
    }

    static ResearchLabBlockEntity placeLab(ServerPlayer player, BlockPos pos) {
        clearSpot(player, pos);
        Players.level(player).setBlockAndUpdate(pos, ModBlocks.RESEARCH_LAB.get().defaultBlockState());
        if (Players.level(player).getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
            lab.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
            return lab;
        }
        return null;
    }

    static void research(ServerPlayer player, boolean on, ResearchNode... nodes) {
        ResearchLedger ledger = ResearchLedger.get(player.level().getServer());
        for (ResearchNode node : ResearchNode.values()) {
            ledger.forget(player.getUUID(), node);
        }
        // Labs of earlier pictures would work along on this one.
        var here = player.chunkPosition();
        net.minecraft.world.level.ChunkPos.rangeClosed(here, 6).forEach(chunk -> List.copyOf(Players.level(player).getChunk(Chunks.x(chunk), Chunks.z(chunk)).getBlockEntities().values())
                .forEach(block -> {
                    if (block instanceof ResearchLabBlockEntity lab) {
                        lab.takeSamples();
                    }
                }));
        // The queue goes with the player and not the lab, so an earlier picture would leave its own.
        var line = ledger.of(player.getUUID()).line();
        while (line.target() != null) {
            line.pick(line.target(), com.wrights.research.ResearchSet.EMPTY, com.wrights.research.Ages.LAST, com.wrights.research.Ages.LAST);
        }
        if (on) {
            for (ResearchNode node : nodes) {
                ledger.finish(player.getUUID(), node);
            }
        }
        Research.sync(player);
    }

    static void lab(ServerPlayer player, BlockPos pos) {
        research(player, true, ResearchNode.MINING, ResearchNode.MODULES, ResearchNode.CHASSIS_RANGER,
                ResearchNode.ROTOR_RANGER, ResearchNode.CORE_RANGER, ResearchNode.PERSONAL_PORT, ResearchNode.SOLAR);
        ResearchLedger ledger = ResearchLedger.get(player.level().getServer());
        for (int i = 0; i < 6; i++) {
            ledger.add(player.getUUID(), ResearchNode.CHASSIS_VECTOR, Research.cost(ResearchNode.CHASSIS_VECTOR, 1));
        }
        ResearchLabBlockEntity lab = placeLab(player, pos);
        if (lab == null) {
            return;
        }
        ledger.setAge(player.getUUID(), 3);
        lab.samples().insertItem(2, new ItemStack(ModItems.sample(3), 12), false);
        lab.pick(ResearchNode.CHASSIS_VECTOR);
        lab.toggleQueue(ResearchNode.ROTOR_VECTOR);
        lab.toggleQueue(ResearchNode.FABRICATOR_RANGER);
        lab.toggleQueue(ResearchNode.ENERGY_UPGRADE_1);
        lab.toggleQueue(ResearchNode.BLUEPRINTS);
    }

    /** Everything done but the projects with levels, which have that many, and what needs them. {@code queue}: the labs are on one, and more wait. */
    private static void levels(ServerPlayer player, BlockPos pos, int level, boolean queue) {
        List<ResearchNode> rest = java.util.Arrays.stream(ResearchNode.values()).filter(node -> !node.leveled() && node != ResearchNode.APEX_WORMHOLE && node != ResearchNode.CORE_APEX).toList();
        research(player, true, rest.toArray(ResearchNode[]::new));
        ResearchLedger ledger = ResearchLedger.get(player.level().getServer());
        ledger.setAge(player.getUUID(), 5);
        for (ResearchNode node : ResearchNode.values()) {
            if (node.leveled() && level > 0) {
                ledger.finish(player.getUUID(), node, level < node.levels() ? level : level == 3 ? 1 : node.levels());
            }
        }
        if (level == 11) {
            ledger.finish(player.getUUID(), ResearchNode.CORE_APEX);
        }
        ResearchLabBlockEntity lab = placeLab(player, pos);
        if (lab != null) {
            lab.samples().insertItem(4, new ItemStack(ModItems.sample(5), 32), false);
            if (queue) {
                lab.pick(ResearchNode.WORK_APEX);
                lab.toggleQueue(ResearchNode.WORK_APEX);
                lab.toggleQueue(ResearchNode.CORE_APEX);
                lab.toggleQueue(ResearchNode.WORK_APEX);
                lab.toggleQueue(ResearchNode.STRONGER_OVERDRIVE);
            }
        }
        Research.sync(player);
    }

    private static void labTeam(ServerPlayer player, BlockPos pos) {
        lab(player, pos);
        for (int i = 1; i < 3; i++) {
            Players.level(player).setBlockAndUpdate(pos.above(i), ModBlocks.RESEARCH_LAB.get().defaultBlockState());
            if (Players.level(player).getBlockEntity(pos.above(i)) instanceof ResearchLabBlockEntity more) {
                more.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
                more.samples().insertItem(2, new ItemStack(ModItems.sample(3), 5), false);
            }
        }
    }

    /** The player pays for power from here, and the lab there has that much. */
    private static void charge(ServerPlayer player, BlockPos pos, int energy) {
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        if (Players.level(player).getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
            lab.power().set(energy);
        }
    }

    private static void labQueue(ServerPlayer player, BlockPos pos) {
        lab(player, pos);
        if (Players.level(player).getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
            for (ResearchNode node : ResearchNode.values()) {
                if (!lab.queue().contains(node)) {
                    lab.toggleQueue(node);
                }
            }
        }
    }

    static void labScreen(ResearchNode node, ResearchNode.Branch slice, boolean samples, boolean ages, boolean queue) {
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof ResearchLabScreen screen) {
            screen.pose(node, slice, samples, ages, queue);
        }
    }

    /** Drags the map with the mouse, or zooms one step closer with the wheel. */
    private static void dragMap(boolean closer, double x, double y) {
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof ResearchLabScreen screen) {
            double midX = screen.width / 2.0;
            double midY = screen.height / 2.0;
            if (closer) {
                screen.mouseScrolled(midX, midY, 0, 1);
                return;
            }
            screen.mouseClicked(midX, midY, 0);
            screen.mouseDragged(midX + x, midY + y, 0, x, y);
            screen.mouseReleased(midX + x, midY + y, 0);
        }
    }

    private static void labEmpty(ServerPlayer player, BlockPos pos) {
        research(player, false);
        placeLab(player, pos);
    }

    /** A few wrights: Ranger, Scout, a Vector one rotor short, Tempest and Scout. */
    static com.wrights.drone.Swarm crew() {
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

    static void hangar(ServerPlayer player, BlockPos pos) {
        research(player, true, ResearchNode.MODULES, ResearchNode.SOLAR, ResearchNode.ENERGY_UPGRADE_1, ResearchNode.BAY_UPGRADE_1);
        clearSpot(player, pos);
        Players.level(player).setBlockAndUpdate(pos, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        if (!(Players.level(player).getBlockEntity(pos) instanceof com.wrights.block.WrightportBlockEntity port)) {
            return;
        }
        port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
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
        var level = Players.level(player);
        BlockPos port = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                level.getSharedSpawnPos().offset(6, 0, 6));
        while (level.getBlockState(port.below()).is(ModBlocks.WRIGHTPORT.get())) {
            port = port.below();
        }
        for (BlockPos clear : BlockPos.betweenClosed(port.offset(-2, 0, -2), port.offset(3, 3, 3))) {
            Players.level(player).setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
        }
        Levels.setTime(Players.level(player), 6000L);
        var state = ModBlocks.WRIGHTPORT.get().defaultBlockState();
        Players.level(player).setBlockAndUpdate(port, state);
        Players.level(player).setBlockAndUpdate(port.above(), state.setValue(com.wrights.block.WrightportBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        if (Players.level(player).getBlockEntity(port) instanceof com.wrights.block.WrightportBlockEntity entity) {
            entity.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
            entity.setSwarm(crew());
            entity.energyStorage().loadAmount(entity.energyCapacity() * 62 / 100);
        }
        ItemStack item = new ItemStack(ModBlocks.WRIGHTPORT_ITEM.get());
        com.wrights.drone.Swarm.write(item, crew());
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        Players.teleport(player, Players.level(player), port.getX() + 2.8D, port.getY(), port.getZ() + 2.8D, 135.0F, 9.0F);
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
        var level = Players.level(player);
        BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                level.getSharedSpawnPos().offset(-6, 0, 6));
        while (level.getBlockState(at.below()).is(ModBlocks.RESEARCH_LAB.get())) {
            at = at.below();
        }
        for (BlockPos clear : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 3, 3))) {
            if (level.getBlockEntity(clear) instanceof ResearchLabBlockEntity old) {
                old.takeSamples();
            }
            level.setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
        }
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(4.0D))
                .forEach(net.minecraft.world.entity.Entity::discard);
        Levels.setTime(level, time);
        level.setBlockAndUpdate(at, ModBlocks.RESEARCH_LAB.get().defaultBlockState()
                .setValue(com.wrights.block.ResearchLabBlock.FACING, net.minecraft.core.Direction.SOUTH));
        if (level.getBlockEntity(at) instanceof ResearchLabBlockEntity lab) {
            lab.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
            lab.samples().insertItem(0, new ItemStack(ModItems.sample(1), samples), false);
            lab.pick(ResearchNode.CHASSIS_VECTOR);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.getInventory().setItem(1, new ItemStack(ModBlocks.RESEARCH_LAB_ITEM.get()));
        player.getInventory().setItem(2, new ItemStack(ModItems.sample(1), 12));
        Players.teleport(player, level, at.getX() + 0.5D + dx, at.getY(), at.getZ() + 0.5D + dz, yaw, pitch);
    }

    /** The same with finished wrights of the tier below, and parts and kits to take them up to that tier. */
    private static void upgrade(ServerPlayer player, int tier, int count, boolean start) {
        assembler(player, tier, false);
        BlockPos at = Players.level(player).getSharedSpawnPos().offset(-24, 0, 12).atY(262);
        if (Players.level(player).getBlockEntity(at) instanceof com.wrights.block.BasicAssemblerBlockEntity bench) {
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
        var level = Players.level(player);
        BlockPos at = level.getSharedSpawnPos().offset(-24, 0, 12).atY(262);
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, -1, 3))) {
            level.setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        research(player, true, ResearchNode.values());
        bench(player, at, tier);
        if (start && level.getBlockEntity(at) instanceof com.wrights.block.BasicAssemblerBlockEntity bench) {
            bench.start(player);
        }
        Levels.setTime(level, 6000L);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Players.teleport(player, level, at.getX() + 0.85D, at.getY(), at.getZ() + 1.6D, 168.0F, 40.0F);
    }

    private static void bench(ServerPlayer player, BlockPos at) {
        bench(player, at, 2);
        ((com.wrights.block.BasicAssemblerBlockEntity) Players.level(player).getBlockEntity(at)).items().setStackInSlot(
                com.wrights.block.BasicAssemblerBlockEntity.WRIGHT, com.wrights.item.WrightItem.tierStack(1));
    }

    private static void bench(ServerPlayer player, BlockPos at, int tier) {
        var level = Players.level(player);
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
        bay(player, ResearchNode.ROTOR_RANGER, 1);
    }

    private static void basicLab(ServerPlayer player, BlockPos pos, int age) {
        lab(player, pos);
        ResearchLedger ledger = ResearchLedger.get(player.level().getServer());
        ledger.setAge(player.getUUID(), age);
        ledger.finish(player.getUUID(), ResearchNode.FABRICATOR_RANGER);
        Research.sync(player);
        Players.level(player).setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        Players.level(player).setBlockAndUpdate(pos, ModBlocks.BASIC_RESEARCH_LAB.get().defaultBlockState());
        if (Players.level(player).getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
            lab.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
            lab.samples().insertItem(1, new ItemStack(ModItems.sample(2), 12), false);
            lab.pick(ResearchNode.BLUEPRINTS);
            lab.toggleQueue(ResearchNode.SHAPE);
        }
    }

    /** Drags the map until the name of that age lies there. */
    private static void ageUnderButton(ResearchMap map, int age, double x, double y) {
        map.drag(x - map.ageX(age, 0), y - map.ageY(age, 0));
    }

    /** A Basic Research Lab turned that way, seen from its front, with that project about two thirds done. */
    private static void desk(ServerPlayer player, net.minecraft.core.Direction facing, ResearchNode node, int samples) {
        desk(player, facing, node, 0, samples);
    }

    /** @param level how many levels of it are done already */
    private static void desk(ServerPlayer player, net.minecraft.core.Direction facing, ResearchNode node, int level, int samples) {
        bay(player, null, 0);
        ResearchLedger ledger = ResearchLedger.get(player.level().getServer());
        for (ResearchNode need : node == null ? java.util.List.<ResearchNode>of() : node.needs()) {
            ledger.finish(player.getUUID(), need);
        }
        if (level > 0) {
            ledger.finish(player.getUUID(), node, level);
        }
        for (int i = 0; node != null && i < Research.cost(node, level + 1) * 2 / 3; i++) {
            ledger.add(player.getUUID(), node, Research.cost(node, level + 1));
        }
        BlockPos at = bayLab(player);
        Players.level(player).setBlockAndUpdate(at, ModBlocks.BASIC_RESEARCH_LAB.get().defaultBlockState()
                .setValue(com.wrights.block.ResearchLabBlock.FACING, facing));
        if (Players.level(player).getBlockEntity(at) instanceof ResearchLabBlockEntity lab) {
            lab.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
            if (node != null) {
                if (samples > 0) {
                    lab.samples().insertItem(1, new ItemStack(ModItems.sample(2), samples), false);
                }
                lab.pick(node);
            }
        }
        double x = at.getX() + 0.5D + facing.getStepX() * 1.9D + facing.getCounterClockWise().getStepX() * 0.5D;
        double z = at.getZ() + 0.5D + facing.getStepZ() * 1.9D + facing.getCounterClockWise().getStepZ() * 0.5D;
        player.getInventory().setItem(Players.slot(player.getInventory()), new ItemStack(ModBlocks.BASIC_RESEARCH_LAB.get()));
        Players.level(player).setBlockAndUpdate(BlockPos.containing(x, at.getY() - 0.5D, z), Blocks.SMOOTH_STONE.defaultBlockState());
        Players.teleport(player, Players.level(player), x, at.getY() + 0.05D, z, facing.getOpposite().toYRot() - 14.0F, 24.0F);
    }

    /** The whole lab seen from in front, for what floats over it. */
    private static void holo(ServerPlayer player, ResearchNode node, int samples) {
        bay(player, node, samples);
        BlockPos at = bayLab(player);
        Players.teleport(player, Players.level(player), at.getX() + 0.6D, at.getY() - 0.4D, at.getZ() + 3.4D, 178.0F, 8.0F);
    }

    /** The same with a project of the player's choice, or none, and that many samples. */
    private static void bay(ServerPlayer player, ResearchNode node, int samples) {
        research(player, true, ResearchNode.CHASSIS_RANGER);
        ResearchLedger.get(player.level().getServer()).setAge(player.getUUID(), 2);
        for (ResearchNode need : node == null ? java.util.List.<ResearchNode>of() : node.needs()) {
            ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), need);
        }
        var level = Players.level(player);
        BlockPos at = bayLab(player);
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, -2, 3))) {
            level.setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, ModBlocks.RESEARCH_LAB.get().defaultBlockState()
                .setValue(com.wrights.block.ResearchLabBlock.FACING, net.minecraft.core.Direction.SOUTH));
        Levels.setTime(level, 6000L);
        if (level.getBlockEntity(at) instanceof ResearchLabBlockEntity lab) {
            lab.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
            if (node != null) {
                lab.samples().insertItem(1, new ItemStack(ModItems.sample(2), samples), false);
                lab.pick(node);
            }
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Players.teleport(player, level, at.getX() + 0.65D, at.getY() - 1.0D, at.getZ() + 1.75D, 180.0F, 24.0F);
    }

    private static BlockPos bayLab(ServerPlayer player) {
        return Players.level(player).getSharedSpawnPos().offset(-24, 0, -12).atY(262);
    }

    /** Starts or stops the project of the lab that {@link #bay} placed. */
    private static void toggleResearch(ServerPlayer player) {
        if (Players.level(player).getBlockEntity(bayLab(player)) instanceof ResearchLabBlockEntity lab) {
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
            Entities.put(drone, port.getX() + spots[i][0], port.getY() + spots[i][1], port.getZ() + spots[i][2], 200.0F, 0.0F);
            minecraft.level.addEntity(drone);
        }
    }

    static void openPersonal() {
        DevShots.server((player, pos) -> com.wrights.drone.PersonalHangars.open(player,
                new com.wrights.drone.WrightportPlaces.Spot(com.wrights.drone.WrightportPlaces.MAIN, Players.slot(player.getInventory()))));
    }

    static void personal(ServerPlayer player, BlockPos pos) {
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

    /** Projects open in every slice, blueprints, two jobs, blocks and power, all where the player stands. */
    private static void fillWorld(ServerPlayer player, BlockPos pos) {
        var level = Players.level(player);
        var from = player.position();
        BlockPos at = player.blockPosition();
        player.getInventory().clearContent();
        plans(player, pos);
        BlockPos platform = level.getSharedSpawnPos().offset(-12, 0, -12).atY(259);
        for (BlockPos floor : BlockPos.betweenClosed(platform.offset(-5, 0, -5), platform.offset(5, 0, 5))) {
            level.setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
        }
        Players.teleport(player, level, from.x, from.y, from.z, 0.0F, 25.0F);
        Players.select(player.getInventory(), 0);
        player.getInventory().clearContent();
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).flatMap(handler -> handler.findFirstCurio(ModItems.PERSONAL_WRIGHTPORT.get()))
                .ifPresent(found -> com.wrights.energy.PortEnergy.writeItem(found.stack(), com.wrights.energy.PortEnergy.itemCapacity(found.stack())));
        player.getInventory().setItem(0, new ItemStack(ModItems.CONTROLLER.get()));
        for (int age = 1; age <= 3; age++) {
            player.getInventory().setItem(age, new ItemStack(ModItems.sample(age), 64));
        }
        var blocks = List.of(net.minecraft.world.item.Items.STONE_BRICKS, net.minecraft.world.item.Items.OAK_PLANKS, net.minecraft.world.item.Items.WHITE_CONCRETE,
                net.minecraft.world.item.Items.GLASS, net.minecraft.world.item.Items.SANDSTONE);
        for (int slot = 9; slot < 34; slot++) {
            player.getInventory().setItem(slot, new ItemStack(slot < 25 ? blocks.get(0) : blocks.get(slot % 5), 64));
        }
        research(player, true, ResearchNode.BLUEPRINTS, ResearchNode.SHAPE, ResearchNode.MINING, ResearchNode.MODULES, ResearchNode.CHASSIS_RANGER, ResearchNode.ROTOR_RANGER,
                ResearchNode.CORE_RANGER, ResearchNode.FABRICATOR_RANGER, ResearchNode.RESEARCH_LAB, ResearchNode.PERSONAL_PORT, ResearchNode.SOLAR);
        ResearchLedger.get(player.level().getServer()).setAge(player.getUUID(), 3);
        Research.sync(player);
        level.setBlockAndUpdate(pos, ModBlocks.RESEARCH_LAB.get().defaultBlockState());
        if (level.getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
            lab.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
            lab.samples().insertItem(2, new ItemStack(ModItems.sample(3), 32), false);
            lab.pick(ResearchNode.CHASSIS_VECTOR);
            lab.toggleQueue(ResearchNode.EXCHANGE);
            lab.toggleQueue(ResearchNode.ENERGY_UPGRADE_1);
        }
        var library = com.wrights.schematic.SchematicLibrary.get(player.level().getServer());
        int[][] sizes = {{16, 6, 10}, {8, 8, 8}};
        String[] called = {"Big stone hall", "Stone cube"};
        for (int i = 0; i < 2; i++) {
            java.util.List<com.wrights.schematic.Schematic.Entry> entries = new java.util.ArrayList<>();
            for (BlockPos cell : BlockPos.betweenClosed(0, 0, 0, sizes[i][0] - 1, sizes[i][1] - 1, sizes[i][2] - 1)) {
                entries.add(new com.wrights.schematic.Schematic.Entry((short) cell.getX(), (short) cell.getY(), (short) cell.getZ(), Blocks.STONE_BRICKS.defaultBlockState(), false));
            }
            java.util.UUID id = new java.util.UUID(7, 50 + i);
            library.putSchematic(new com.wrights.schematic.Schematic(id, called[i], sizes[i][0], sizes[i][1], sizes[i][2], entries, BlockPos.ZERO, BlockPos.ZERO, "minecraft:overworld"));
            BlockPos origin = i == 0 ? at.offset(-8, 8, 8) : at.offset(10, 6, -4);
            boolean started = com.wrights.job.JobManager.startBlueprintBuild(player, id, origin, sizes[i][0], sizes[i][1], sizes[i][2], i == 0 ? 2 : 1);
            com.wrights.WrightsMod.LOGGER.info("QA: {} started: {}", called[i], started);
            if (i == 1) {
                library.jobsFor(player.getUUID()).stream().filter(job -> id.equals(job.schematicId())).findFirst()
                        .ifPresent(job -> com.wrights.job.JobManager.control(player, job.id(), com.wrights.network.BlueprintPayloads.JobControl.PAUSE));
            }
        }
        com.wrights.network.BlueprintNetwork.syncLibrary(player);
        com.wrights.network.BlueprintNetwork.syncJobs(player);
    }
}
