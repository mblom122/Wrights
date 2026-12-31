package com.wrights.client;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.Shapes;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.item.ModItems;
import com.wrights.job.ShapeJobs;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestLabel;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.network.StoragePayloads;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.platform.client.ToServer;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;

/**
 * Wrights sorting chests, as a row of pictures and a line in the log for each. Development only, see {@link DevShots}.
 * <p>
 * A placed port with four wrights, a dump chest with mixed items, storage for metals and for stone that
 * remember what they hold, one that takes anything, a supply chest, a request for 64 coal, and a chest with
 * no tag. A small build of stone starts part way in and takes two of the wrights.
 */
final class DevShotStepsChests {
    private static final int SHOTS = 48;
    private static final int EVERY = 25;
    private static final int BUILD_AT = 8;
    private static final int TAG_SHOTS = 18;
    private static final int TAG_EVERY = 20;
    private static final int MACHINE_SHOTS = 16;
    private static final int PAGE_SHOTS = 19;
    private static final int BLOCK_SHOTS = 12;
    private static final int RESEARCH_SHOTS = 14;
    private static final int LABEL_SHOTS = 24;
    private static final int RULE_SHOTS = 31;
    private static final int SPACE_SHOTS = 15;
    private static final int STACK_SHOTS = 12;
    /** Open, pick up, then nine points with a moving mouse and nine with a still one, each to lay and to take; then the tab beside the slot, a right-click and the sum. */
    private static final int UPGRADE_SHOTS = 2 + 36 + 4;
    private static int upgradeOk;
    private static int upgradeTried;
    private static final int KEPT_SHOTS = 9;
    static final Map<String, BlockPos> CHESTS = new LinkedHashMap<>();
    static BlockPos base;

    private DevShotStepsChests() {
    }

    static void add(Map<String, Step> steps) {
        DevShotStepsSides.add(steps);
        steps.put("chest_sorting", new Step(DevShotStepsChests::scene, () -> {
        }, () -> DevShots.burst(SHOTS, EVERY, shot -> DevShots.server((player, pos) -> {
            if (shot == BUILD_AT) {
                build(player);
            }
            report(player, shot);
        }))));
        steps.put("chest_page", new Step(DevShotStepsChests::pageScene, DevShotStepsChests::openPort,
                () -> DevShots.burst(PAGE_SHOTS, TAG_EVERY, DevShotStepsChests::paging)));
        steps.put("chest_blocks", new Step(DevShotStepsChests::blockScene, () -> {
        }, () -> DevShots.burst(BLOCK_SHOTS, TAG_EVERY, DevShotStepsChests::blocks)));
        steps.put("chest_research", new Step((player, pos) -> {
            DevShotSteps.lab(player, pos);
            // Survival: in creative mode nothing is locked. Empty hands: a controller with a build tool on keeps the click from the lab.
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }, DevShots::use, () -> DevShots.burst(RESEARCH_SHOTS, TAG_EVERY, DevShotStepsChests::researching)));
        steps.put("chest_labels", new Step(DevShotStepsChests::labelScene, () -> {
        }, () -> DevShots.burst(LABEL_SHOTS, TAG_EVERY, DevShotStepsChests::labels)));
        steps.put("chest_rules", new Step(DevShotStepsChests::ruleScene, () -> {
        }, () -> DevShots.burst(RULE_SHOTS, TAG_EVERY, DevShotStepsChests::ruling)));
        steps.put("chest_space", new Step(DevShotStepsChests::spaceScene, () -> {
        }, () -> DevShots.burst(SPACE_SHOTS, TAG_EVERY, DevShotStepsChests::spacing)));
        steps.put("chest_digital", new Step(DevShotStepsChests::digitalScene, DevShotStepsChests::openPort,
                () -> DevShots.burst(8, TAG_EVERY * 2, DevShotStepsChests::digital)));
        steps.put("chest_held", new Step(DevShotStepsChests::pageScene, DevShotStepsChests::openPort,
                () -> DevShots.burst(7, TAG_EVERY * 2, DevShotStepsChests::held)));
        steps.put("chest_unreadable", new Step(DevShotStepsChests::unreadableScene, () -> {
        }, () -> DevShots.burst(4, TAG_EVERY, shot -> {
            switch (shot) {
                case 1 -> open("space");
                case 2 -> pointAt(5);
                case 3 -> pointAt(0);
                default -> {
                }
            }
        })));
        steps.put("chest_kept", new Step(DevShotStepsChests::keptScene, () -> {
        }, () -> DevShots.burst(KEPT_SHOTS, TAG_EVERY, DevShotStepsChests::keeping)));
        steps.put("chest_stacks", new Step(DevShotStepsChests::stackScene, () -> {
        }, () -> DevShots.burst(STACK_SHOTS, TAG_EVERY, DevShotStepsChests::stacking)));
        steps.put("chest_upgrade_click", new Step((player, pos) -> {
            stackScene(player, pos);
            var own = (com.wrights.block.RoleChestBlockEntity) Players.level(player).getBlockEntity(CHESTS.get("space"));
            own.inside().clearContent();
            own.upgrades().clearContent();
            own.inside().setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        }, () -> {
        }, () -> DevShots.burst(UPGRADE_SHOTS, 8, DevShotStepsChests::upgradeClicks)));
        steps.put("chest_machine", new Step(DevShotStepsChests::machineScene, WrightsClientState::enterStorage,
                () -> DevShots.burst(MACHINE_SHOTS, TAG_EVERY, DevShotStepsChests::machines)));
        steps.put("chest_tags", new Step((player, pos) -> scene(player, pos, true), WrightsClientState::enterStorage,
                () -> DevShots.burst(TAG_SHOTS, TAG_EVERY, DevShotStepsChests::tagging)));
    }

    /**
     * The tagging scene with two machines in it: a furnace that is fed raw materials but not raw gold, with raw iron
     * and coal in a chest for it, and a blast furnace that has the role and no rules yet.
     */
    private static void machineScene(ServerPlayer player, BlockPos pos) {
        scene(player, pos, true);
        smelter(player);
        ServerLevel level = Players.level(player);
        chest(player, "ore", -3, 6, ChestRole.STORAGE, ChestFilter.rules(List.of(ChestFilter.Rule.take(ResourceLocation.parse("minecraft:raw_iron")),
                ChestFilter.Rule.take(ResourceLocation.parse("minecraft:raw_gold")))), new ItemStack(Items.RAW_IRON, 24), new ItemStack(Items.RAW_GOLD, 9));
        BlockPos empty = base.offset(0, 0, 4);
        level.setBlockAndUpdate(empty, Blocks.BLAST_FURNACE.defaultBlockState());
        CHESTS.put("blast", empty);
        var bare = StorageNets.tag(player, level, empty, ChestRole.MACHINE, null);
        player.getInventory().add(new ItemStack(Items.RAW_COPPER, 6));
        player.getInventory().add(new ItemStack(Items.OAK_PLANKS, 6));
        Players.teleport(player, level, base.getX() - 1.5D, base.getY(), base.getZ() + 1.3D, 0.0F, 12.0F);
        WrightsMod.LOGGER.info("QA machines: scene, the blast furnace tagged {}", bare.ok() ? "ok" : bare.outcome());
    }

    /** A furnace that is fed raw materials but not raw gold. */
    static void smelter(ServerPlayer player) {
        BlockPos smelter = base.offset(-2, 0, 4);
        Players.level(player).setBlockAndUpdate(smelter, Blocks.FURNACE.defaultBlockState());
        CHESTS.put("smelter", smelter);
        var fed = StorageNets.tag(player, Players.level(player), smelter, ChestRole.MACHINE, ChestFilter.rules(List.of(
                ChestFilter.Rule.not(ResourceLocation.parse("minecraft:raw_gold")), ChestFilter.Rule.takeTag(ResourceLocation.parse("c:raw_materials")))));
        WrightsMod.LOGGER.info("QA machines: the furnace tagged {}", fed.ok() ? "ok" : fed.outcome());
    }

    /** The machines as the player sees them: the text over them, the row of roles, their settings, and the furnace at work. */
    private static void machines(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        switch (shot) {
            case 3 -> look(-1.5D, 2.3D, 22.0F);
            case 5 -> StorageTool.settings(CHESTS.get("smelter"));
            case 8 -> {
                minecraft.setScreen(null);
                look(0.5D, 2.3D, 22.0F);
            }
            case 10 -> StorageTool.settings(CHESTS.get("blast"));
            case 12 -> {
                minecraft.setScreen(null);
                look(-0.5D, 0.3D, 10.0F);
            }
            default -> {
            }
        }
        DevShots.server((player, pos) -> {
            ServerLevel level = Players.level(player);
            var furnace = (Container) level.getBlockEntity(CHESTS.get("smelter"));
            var blast = (Container) level.getBlockEntity(CHESTS.get("blast"));
            var ore = (Container) level.getBlockEntity(CHESTS.get("ore"));
            WrightsMod.LOGGER.info("QA machines: shot {}, the furnace holds {} / {} / {}, the blast furnace {} / {} / {}, the ore chest {} raw iron and {} raw gold, ingots in chests {}",
                    shot, furnace.getItem(0), furnace.getItem(1), furnace.getItem(2), blast.getItem(0), blast.getItem(1), blast.getItem(2),
                    ore.countItem(Items.RAW_IRON), ore.countItem(Items.RAW_GOLD),
                    CHESTS.values().stream().mapToInt(at -> level.getBlockEntity(at) instanceof Container chest && !(chest instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity)
                            ? chest.countItem(Items.IRON_INGOT) : 0).sum());
        });
    }

    /**
     * Tagging as the player sees it, from the ground: the tags over the chests, then the row of roles at a dump
     * chest, a tag set on the chest that had none, and the quick settings of a storage and a request chest.
     */
    private static void tagging(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        switch (shot) {
            case 6 -> look(-3.5D, 2.3D, 22.0F);
            case 7 -> StorageTool.scroll(minecraft, 1);
            case 8 -> look(0.5D, 1.3D, 22.0F);
            case 9 -> StorageTool.use(StorageTool.aimed(minecraft));
            case 10 -> look(-1.5D, 7.3D, 22.0F);
            case 11 -> StorageTool.settings(CHESTS.get("metals"));
            case 12 -> ToServer.send(new com.wrights.network.StoragePayloads.SetFilter(
                    CHESTS.get("metals"), ChestFilter.Mode.PICK, List.of(ResourceLocation.parse("minecraft:iron_ingot")), List.of()));
            case 13 -> {
                minecraft.setScreen(null);
                look(-3.5D, 6.3D, 22.0F);
            }
            case 14 -> StorageTool.settings(CHESTS.get("request"));
            case 15 -> {
                minecraft.setScreen(null);
                look(0.5D, -0.5D, 4.0F);
            }
            default -> {
            }
        }
        DevShots.server((player, pos) -> report(player, shot));
    }

    /**
     * The scene for the Storage page: no chest that takes anything, so planks and dirt have nowhere to go, and a
     * storage chest for sand that is nearly full. The player stands at the port with the controller in the other hand.
     */
    private static void pageScene(ServerPlayer player, BlockPos pos) {
        scene(player, pos, true);
        ServerLevel level = Players.level(player);
        var gone = StorageNets.untag(player, level, CHESTS.get("anything"), false);
        ItemStack[] sand = new ItemStack[26];
        java.util.Arrays.fill(sand, new ItemStack(Items.SAND, 64));
        for (int i = 0; i < sand.length; i++) {
            sand[i] = sand[i].copy();
        }
        chest(player, "sand", 2, 3, ChestRole.STORAGE, ChestFilter.pick(List.of(ResourceLocation.parse("minecraft:sand")), List.of()), sand);
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, player.getMainHandItem().copy());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Players.teleport(player, level, base.getX() + 0.5D, base.getY(), base.getZ() + 4.5D, 0.0F, 30.0F);
        WrightsMod.LOGGER.info("QA chests: page scene, the chest that takes anything lost its tag: {}", gone.ok());
    }

    /** Opens the placed port as a right-click on it does. */
    static void openPort() {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        BlockPos home = base.offset(0, 0, 6);
        minecraft.gameMode.useItemOn(minecraft.player, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(home), net.minecraft.core.Direction.NORTH, home, false));
    }

    /**
     * The Storage page from the port's screen: a chest picked, set to take picked items, an item added from the
     * grid, the priorities, the page at smaller sizes, a chest renamed and shown in the world, and last the
     * page as the main menu opens it.
     */
    private static void paging(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        switch (shot) {
            case 1 -> {
                if (minecraft.screen instanceof WrightportScreen port) {
                    StorageTool.openPage(port.getMenu().pos());
                } else {
                    WrightsMod.LOGGER.error("QA chests: the port's screen is not open, but {}", minecraft.screen);
                }
            }
            // The metals chest remembers. Adding an item gives it a list to add to.
            case 3 -> tapChest("metals");
            case 4 -> tapPart("add");
            case 5 -> tapPart("total/minecraft:cobblestone");
            case 6 -> tapPart("done");
            case 7 -> {
                tapPart("higher");
                scale(minecraft, 4);
            }
            case 8 -> scale(minecraft, 5);
            case 9 -> scale(minecraft, 6);
            case 10 -> {
                scale(minecraft, 3);
                // The sand chest is nearly full.
                tapChest("sand");
            }
            case 12 -> tapPart("rename");
            case 11 -> {
                if (minecraft.screen != null) {
                    net.minecraft.client.gui.components.EditBox last = null;
                    for (var child : minecraft.screen.children()) {
                        if (child instanceof net.minecraft.client.gui.components.EditBox box && box.visible) {
                            last = box;
                        }
                    }
                    if (last != null) {
                        last.setValue("Sand pit");
                    }
                }
            }
            // The request chest: one more coal, and what else it keeps.
            case 13 -> tapChest("request");
            case 14 -> tapPart("more/minecraft:coal");
            case 15 -> tapChest("sand");
            case 16 -> {
                look(1.5D, 0.6D, 25.0F);
                tapPart("show");
            }
            case 17 -> minecraft.setScreen(MainMenu.at("storage"));
            default -> {
            }
        }
        DevShots.server((player, pos) -> {
            var view = com.wrights.logistics.StorageBoards.view(player, java.util.Optional.of(GlobalPos.of(player.level().dimension(), base.offset(0, 0, 6))), false, 0);
            WrightsMod.LOGGER.info("QA chests: page shot {} screen {} rows {} kinds {} carrying {} of {} no room {}", shot,
                    minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName(), view.rows().size(), view.totals().size(),
                    view.carrying(), view.wrights(), view.noRoom());
        });
    }

    /** A click at a place on the main menu's canvas, as the menu itself would get it from the mouse. */
    private static void tap(double x, double y) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        if (minecraft.screen instanceof MenuFrame frame) {
            MenuLayout layout = frame.layout();
            frame.mouseClicked(layout.toScreenX(x), layout.toScreenY(y), 0);
            frame.mouseReleased(layout.toScreenX(x), layout.toScreenY(y), 0);
        } else {
            WrightsMod.LOGGER.error("QA chests: no menu to click in, but {}", minecraft.screen);
        }
    }

    private static void scale(net.minecraft.client.Minecraft minecraft, int scale) {
        minecraft.options.guiScale().set(scale);
        minecraft.resizeDisplay();
    }

    /**
     * The Storage slice of the research map and the card of Chest Tags, then Storage in the Shift menu while it is
     * locked, and the same menu and map once Chest Tags is researched.
     */
    private static void researching(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        switch (shot) {
            case 1 -> DevShotSteps.labScreen(null, ResearchNode.Branch.STORAGE, false, false, false);
            case 2 -> DevShotSteps.labScreen(ResearchNode.CHEST_TAGS, null, false, false, false);
            case 3 -> DevShotSteps.labScreen(ResearchNode.WRIGHTS_CHESTS, null, false, false, false);
            case 4 -> {
                minecraft.setScreen(null);
                hold(new ItemStack(ModItems.CONTROLLER.get()));
            }
            case 5 -> minecraft.options.keyShift.setDown(true);
            case 6, 9 -> {
                WrightsInput.HOLD_MENU.openTop();
                pick("storage");
            }
            case 8 -> DevShots.server((player, pos) -> DevShotSteps.research(player, true, ResearchNode.MINING, ResearchNode.PERSONAL_PORT, ResearchNode.SOLAR, ResearchNode.CHEST_TAGS));
            case 10 -> {
                minecraft.options.keyShift.setDown(false);
                hold(ItemStack.EMPTY);
            }
            case 11 -> DevShots.use();
            case 12 -> DevShotSteps.labScreen(null, ResearchNode.Branch.STORAGE, false, false, false);
            case 13 -> DevShotSteps.labScreen(ResearchNode.WRIGHTS_CHESTS, null, false, false, false);
            default -> {
            }
        }
        var menu = WrightsInput.HOLD_MENU;
        WrightsMod.LOGGER.info("QA chests: research shot {} screen {} menu open {} level {} at {} locked {}", shot,
                minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName(), menu.isOpen(), menu.isOpen() ? menu.level() : -1,
                menu.isOpen() && !menu.entries().isEmpty() ? menu.entries().get(menu.selected()).id() : "-", menu.isOpen() && menu.selectionLocked());
    }

    private static void hold(ItemStack stack) {
        DevShots.server((player, pos) -> player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack));
    }

    /** Turns the Shift menu to the entry of that name at the level it is on. */
    static void pick(String id) {
        var menu = WrightsInput.HOLD_MENU;
        for (int i = 0; menu.isOpen() && i < menu.entries().size() && !menu.entries().get(menu.selected()).id().endsWith(id); i++) {
            menu.scroll(1);
        }
    }

    /**
     * The mod's own four chests in a row, latch towards the player, between a Wrightport on the left and a vanilla
     * chest on the right. Each was placed by the player, so each has its tag.
     */
    private static void blockScene(ServerPlayer player, BlockPos pos) {
        ServerLevel level = Players.level(player);
        base = player.blockPosition();
        CHESTS.clear();
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        Levels.setTime(level, 6000L);
        level.setWeatherParameters(20000, 0, false, false);
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-8, -1, -4), base.offset(8, 9, 13))) {
            level.setBlockAndUpdate(at, (at.getY() < base.getY() ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState());
        }
        level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(base).inflate(16.0D), entity -> !(entity instanceof ServerPlayer))
                .forEach(net.minecraft.world.entity.Entity::discard);
        BlockPos home = base.offset(-3, 0, 3);
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        ((WrightportBlockEntity) level.getBlockEntity(home)).assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
        ChestRole[] roles = ChestRole.CHESTS.toArray(ChestRole[]::new);
        for (int i = 0; i < roles.length; i++) {
            BlockPos at = base.offset(i - 1, 0, 3);
            var block = ModBlocks.roleChest(roles[i]).get();
            level.setBlockAndUpdate(at, block.defaultBlockState().setValue(com.wrights.block.RoleChestBlock.FACING, net.minecraft.core.Direction.NORTH));
            block.setPlacedBy(level, at, level.getBlockState(at), player, new ItemStack(block));
            ((Container) level.getBlockEntity(at)).setItem(0, new ItemStack(Items.COBBLESTONE, 16 * (i + 1)));
            CHESTS.put(roles[i].id(), at);
            WrightsMod.LOGGER.info("QA chests: {} chest at {}, tag {}", roles[i].id(), at.toShortString(), StorageNets.tagAt(level, at));
        }
        level.setBlockAndUpdate(base.offset(3, 0, 3), Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, net.minecraft.core.Direction.NORTH));
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        Players.teleport(player, level, base.getX() + 0.5D, base.getY(), base.getZ() - 1.0D, 0.0F, 14.0F);
    }

    /** The four chests by day and by night, from the front, close and from the side; then the locked row of roles and the quick settings. */
    private static void blocks(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        switch (shot) {
            case 2 -> stand(1.0D, 0.8D, 0.0F, 28.0F);
            case 3 -> stand(-1.6D, 1.2D, -52.0F, 24.0F);
            case 4 -> {
                DevShots.server((player, pos) -> Levels.setTime(Players.level(player), 18000L));
                stand(0.5D, -1.0D, 0.0F, 14.0F);
            }
            case 6 -> stand(1.0D, 0.8D, 0.0F, 28.0F);
            case 7 -> stand(-1.6D, 1.2D, -52.0F, 24.0F);
            case 8 -> {
                DevShots.server((player, pos) -> Levels.setTime(Players.level(player), 6000L));
                // Right in front of the dump chest, with the Storage task on: its row of roles is locked.
                stand(-0.5D, 1.4D, 0.0F, 30.0F);
                WrightsClientState.enterStorage();
            }
            case 10 -> StorageTool.settings(CHESTS.get("dump"));
            case 11 -> {
                minecraft.setScreen(null);
                WrightsClientState.mode = WrightsClientState.Mode.NONE;
            }
            default -> {
            }
        }
        WrightsMod.LOGGER.info("QA chests: blocks shot {} screen {}", shot, minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName());
    }

    /**
     * Named chests in a row, fronts towards the player: one of the mod's own, a vanilla chest, a barrel with a long
     * name and no glow, a double chest with a picked picture, and a chest with no tag. No controller in hand.
     */
    private static void labelScene(ServerPlayer player, BlockPos pos) {
        ServerLevel level = Players.level(player);
        base = player.blockPosition();
        CHESTS.clear();
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        DevShotSteps.research(player, true, ResearchNode.values());
        Levels.setTime(level, 6000L);
        level.setWeatherParameters(20000, 0, false, false);
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-9, -1, -4), base.offset(9, 9, 13))) {
            level.setBlockAndUpdate(at, (at.getY() < base.getY() ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState());
        }
        level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(base).inflate(16.0D), entity -> !(entity instanceof ServerPlayer))
                .forEach(net.minecraft.world.entity.Entity::discard);
        BlockPos home = base.offset(-7, 0, 5);
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        ((WrightportBlockEntity) level.getBlockEntity(home)).assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
        var north = net.minecraft.core.Direction.NORTH;
        var chest = Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, north);

        BlockPos ours = base.offset(-3, 0, 3);
        var block = ModBlocks.roleChest(ChestRole.STORAGE).get();
        level.setBlockAndUpdate(ours, block.defaultBlockState().setValue(com.wrights.block.RoleChestBlock.FACING, north));
        block.setPlacedBy(level, ours, level.getBlockState(ours), player, new ItemStack(block));
        fill(level, ours, new ItemStack(Items.IRON_INGOT, 40), new ItemStack(Items.GOLD_INGOT, 12));
        named(player, "ours", ours, null, "Metals", ChestLabel.DEFAULT);

        BlockPos single = base.offset(-1, 0, 3);
        level.setBlockAndUpdate(single, chest);
        fill(level, single, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.STONE, 20));
        named(player, "vanilla", single, ChestRole.STORAGE, "Stone and cobble", ChestLabel.DEFAULT.withColor(net.minecraft.world.item.DyeColor.LIGHT_BLUE.getId()));

        BlockPos barrel = base.offset(1, 0, 3);
        level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, north));
        fill(level, barrel, new ItemStack(Items.COAL, 30));
        named(player, "barrel", barrel, ChestRole.SUPPLY, "A very long name for one barrel", ChestLabel.DEFAULT.withGlow(false).withColor(net.minecraft.world.item.DyeColor.BLACK.getId()));

        BlockPos left = base.offset(3, 0, 3);
        level.setBlockAndUpdate(left, chest.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.LEFT));
        level.setBlockAndUpdate(left.east(), chest.setValue(net.minecraft.world.level.block.ChestBlock.TYPE, net.minecraft.world.level.block.state.properties.ChestType.RIGHT));
        fill(level, left, new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.EMERALD, 3));
        named(player, "double", left, ChestRole.DUMP, "Treasure hall", ChestLabel.DEFAULT.withIcon(ResourceLocation.parse("minecraft:diamond")).withColor(net.minecraft.world.item.DyeColor.YELLOW.getId()));

        BlockPos plain = base.offset(-5, 0, 3);
        level.setBlockAndUpdate(plain, chest);
        fill(level, plain, new ItemStack(Items.DIRT, 9));
        CHESTS.put("untagged", plain);
        Players.teleport(player, level, base.getX() + 0.5D, base.getY(), base.getZ() - 2.0D, 0.0F, 8.0F);
        WrightsMod.LOGGER.info("QA labels: scene at {}, {}, {}", base.getX(), base.getY(), base.getZ());
    }

    /**
     * The scene for rules and sorting: a storage barrel that takes all ingots but not gold, one of the mod's own
     * chests with its stacks scattered about, and a dump chest so that the page has items to pick from. No wrights,
     * so nothing moves by itself between the pictures.
     */
    private static void ruleScene(ServerPlayer player, BlockPos pos) {
        ServerLevel level = Players.level(player);
        base = player.blockPosition();
        CHESTS.clear();
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        DevShotSteps.research(player, true, ResearchNode.values());
        Levels.setTime(level, 6000L);
        level.setWeatherParameters(20000, 0, false, false);
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-9, -1, -4), base.offset(9, 9, 13))) {
            level.setBlockAndUpdate(at, (at.getY() < base.getY() ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState());
        }
        level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(base).inflate(16.0D), entity -> !(entity instanceof ServerPlayer))
                .forEach(net.minecraft.world.entity.Entity::discard);
        // The ports of earlier looks in this test world go too: their wrights would carry this scene's items about.
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-24, -12, -24), base.offset(24, 12, 24))) {
            if (level.getBlockState(at).is(ModBlocks.WRIGHTPORT.get())) {
                level.removeBlockEntity(at);
                level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            }
        }
        // The tags of earlier looks in this test world go, so that the page lists only this scene's chests.
        var ledger = com.wrights.logistics.StorageLedger.get(level.getServer());
        for (var old : List.copyOf(ledger.ownedBy(player.getUUID()))) {
            ledger.remove(old.pos());
        }
        BlockPos home = base.offset(-7, 0, 5);
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        ((WrightportBlockEntity) level.getBlockEntity(home)).assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
        var north = net.minecraft.core.Direction.NORTH;

        BlockPos metals = base.offset(-2, 0, 3);
        level.setBlockAndUpdate(metals, Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, north));
        fill(level, metals, new ItemStack(Items.IRON_INGOT, 40), new ItemStack(Items.COPPER_INGOT, 20));
        StorageNets.tag(player, level, metals, ChestRole.STORAGE, ChestFilter.rules(List.of(ChestFilter.Rule.not(ResourceLocation.parse("minecraft:gold_ingot")),
                ChestFilter.Rule.takeTag(ResourceLocation.parse("c:ingots")))));
        named(player, "metals", metals, null, "Metals", ChestLabel.DEFAULT);

        BlockPos messy = base.offset(1, 0, 3);
        var block = ModBlocks.roleChest(ChestRole.STORAGE).get();
        level.setBlockAndUpdate(messy, block.defaultBlockState().setValue(com.wrights.block.RoleChestBlock.FACING, north));
        block.setPlacedBy(level, messy, level.getBlockState(messy), player, new ItemStack(block));
        Container chest = ((com.wrights.block.RoleChestBlockEntity) level.getBlockEntity(messy)).inside();
        ItemStack worn = new ItemStack(Items.DIAMOND_PICKAXE);
        worn.setDamageValue(400);
        chest.setItem(1, new ItemStack(Items.IRON_INGOT, 40));
        chest.setItem(3, new ItemStack(Items.COBBLESTONE, 50));
        chest.setItem(4, new ItemStack(Items.DIAMOND_PICKAXE));
        chest.setItem(8, new ItemStack(Items.IRON_INGOT, 40));
        chest.setItem(9, new ItemStack(Items.ENDER_PEARL, 9));
        chest.setItem(13, new ItemStack(Items.COBBLESTONE, 60));
        chest.setItem(15, new ItemStack(Items.OAK_LOG, 33));
        chest.setItem(17, worn);
        chest.setItem(20, new ItemStack(Items.ENDER_PEARL, 12));
        chest.setItem(22, new ItemStack(Items.BREAD, 5));
        chest.setItem(24, new ItemStack(Items.OAK_LOG, 40));
        chest.setItem(26, new ItemStack(Items.APPLE, 3));
        named(player, "messy", messy, null, "Odds and ends", ChestLabel.DEFAULT);

        BlockPos dump = base.offset(4, 0, 3);
        level.setBlockAndUpdate(dump, Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, north));
        fill(level, dump, new ItemStack(Items.GOLD_INGOT, 12), new ItemStack(Items.COAL, 30), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.DIRT, 9));
        named(player, "dump", dump, ChestRole.DUMP, "Drop here", ChestLabel.DEFAULT);

        // Empty hands, so that a click on the chest opens it. The controller and a few items come after the sorting.
        Players.teleport(player, level, base.getX() + 1.5D, base.getY(), base.getZ() + 1.2D, 0.0F, 22.0F);
        WrightsMod.LOGGER.info("QA rules: scene at {}, {}, {}", base.getX(), base.getY(), base.getZ());
    }

    /** One turn of the wheel at a place on the menu's canvas. Down is less than zero. */
    static void roll(double x, double y, int by) {
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof MenuFrame frame) {
            MenuLayout layout = frame.layout();
            frame.mouseScrolled(layout.toScreenX(x), layout.toScreenY(y), 0, by);
        }
    }

    static BlockPos chestAt(String name) {
        return CHESTS.get(name);
    }

    static void tapChest(String name) {
        tapPart("chest/" + CHESTS.get(name).toShortString());
    }

    /** A click on a part of the open menu page by its name, as the mouse would do it. */
    static void tapPart(String id) {
        tapPart(id, 0.5D, 0.5D);
    }

    /** The same click, so far across the part and down it. */
    static void tapPart(String id, double across, double down) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        if (!(minecraft.screen instanceof MenuFrame frame)) {
            WrightsMod.LOGGER.error("QA rules: no menu to click {} in, but {}", id, minecraft.screen);
            return;
        }
        try {
            var field = MenuFrame.class.getDeclaredField("parts");
            field.setAccessible(true);
            for (MenuParts.Part part : ((MenuParts) field.get(frame)).all()) {
                if (id.endsWith("*") ? part.id().startsWith(id.substring(0, id.length() - 1)) : part.id().equals(id)) {
                    WrightsMod.LOGGER.info("QA rules: click on {}", part.id());
                    tap(part.area().x() + part.area().w() * across, part.area().y() + part.area().h() * down);
                    return;
                }
            }
            WrightsMod.LOGGER.error("QA rules: the page has no part {}", id);
        } catch (ReflectiveOperationException e) {
            WrightsMod.LOGGER.error("QA rules: could not read the page's parts", e);
        }
    }

    /** A lab, and beside it a Storage Chest of a player who has the chests and none of the Chest Space projects yet. */
    private static void spaceScene(ServerPlayer player, BlockPos pos) {
        ServerLevel level = Players.level(player);
        CHESTS.clear();
        DevShotSteps.lab(player, pos);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        var research = com.wrights.research.ResearchLedger.get(level.getServer());
        research.finish(player.getUUID(), ResearchNode.CHEST_TAGS);
        research.finish(player.getUUID(), ResearchNode.WRIGHTS_CHESTS);
        research.setAge(player.getUUID(), com.wrights.research.Ages.LAST);
        var ledger = com.wrights.logistics.StorageLedger.get(level.getServer());
        for (var old : List.copyOf(ledger.ownedBy(player.getUUID()))) {
            ledger.remove(old.pos());
        }
        BlockPos at = pos.east(2);
        var block = ModBlocks.roleChest(ChestRole.STORAGE).get();
        level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, block.defaultBlockState());
        block.setPlacedBy(level, at, level.getBlockState(at), player, new ItemStack(block));
        com.wrights.block.RoleChestBlockEntity own = (com.wrights.block.RoleChestBlockEntity) level.getBlockEntity(at);
        Container chest = own.inside();
        net.minecraft.world.item.Item[] things = {Items.IRON_INGOT, Items.COPPER_INGOT, Items.GOLD_INGOT, Items.COAL, Items.COBBLESTONE, Items.OAK_LOG, Items.BREAD};
        for (int slot = 0; slot < 21; slot++) {
            chest.setItem(slot, new ItemStack(things[slot % things.length], 8 + slot * 2));
        }
        named(player, "space", at, null, "Metals and more", ChestLabel.DEFAULT);
        com.wrights.research.Research.sync(player);
        WrightsMod.LOGGER.info("QA space: chest at {}, open {}", at.toShortString(), own.open());
    }

    /** The Storage page's scene with a small Applied Energistics 2 network that the player has bound. */
    static void digitalScene(ServerPlayer player, BlockPos pos) {
        pageScene(player, pos);
        ServerLevel level = Players.level(player);
        BlockPos core = base.offset(6, 0, 6);
        String[] ids = {"ae2:controller", "ae2:creative_energy_cell", "ae2:drive"};
        BlockPos[] at = {core, core.above(), core.east()};
        for (int i = 0; i < ids.length; i++) {
            var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.parse(ids[i]));
            level.setBlockAndUpdate(at[i], block.defaultBlockState());
        }
        com.wrights.schematic.SchematicLibrary.get(player.level().getServer()).setDigital(player.getUUID(),
                new com.wrights.storage.DigitalLink(com.wrights.storage.DigitalLink.Kind.AE2, net.minecraft.core.GlobalPos.of(level.dimension(), core)));
        WrightsMod.LOGGER.info("QA digital: network at {} is {}", core, level.getBlockState(core));
    }

    /** What waits at the port on the Storage page: nothing, then the red line with its button, then after the owner took it. */
    private static void held(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        if (shot == 1) {
            if (minecraft.screen instanceof WrightportScreen port) {
                StorageTool.openPage(port.getMenu().pos());
            } else {
                WrightsMod.LOGGER.error("QA held: the port's screen is not open, but {}", minecraft.screen);
            }
            return;
        }
        var heard = StoragePage.heard();
        WrightsMod.LOGGER.info("QA held: before shot {} the client has the page of {} with held {}, screen {}", shot, heard == null ? null : heard.port(),
                heard == null ? null : heard.held(), minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName());
        if (shot == 3 || shot == 5) {
            DevShots.server((player, pos) -> {
                var port = net.minecraft.core.GlobalPos.of(Players.level(player).dimension(), base.offset(0, 0, 6));
                var ledger = com.wrights.logistics.StorageLedger.get(player.level().getServer());
                if (shot == 3) {
                    // A full inventory: who stands by their port with room is handed what waits there at once, and the line is gone.
                    for (int slot = 0; slot < 36; slot++) {
                        player.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
                    }
                    ledger.hold(port, new ItemStack(Items.IRON_INGOT, 12));
                    ledger.hold(port, new ItemStack(Items.NETHER_STAR, 3));
                    var sent = com.wrights.logistics.StorageBoards.ask(player, new com.wrights.network.StoragePayloads.PageAsk(java.util.Optional.of(port), false, 0));
                    WrightsMod.LOGGER.info("QA held: the server sent the page of {} with held {}", sent.port(), sent.held());
                } else {
                    // Room again, and what the Take button asks for.
                    player.getInventory().clearContent();
                    var said = com.wrights.logistics.StorageBoards.takeHeld(player, new com.wrights.network.StoragePayloads.PageHeld(port));
                    WrightsMod.LOGGER.info("QA held: taking answered {}, the player has {} ingots and {} stars", said, player.getInventory().countItem(Items.IRON_INGOT),
                            player.getInventory().countItem(Items.NETHER_STAR));
                }
                WrightsMod.LOGGER.info("QA held: shot {}, {} ingots and {} stars wait at the port", shot, ledger.heldCount(port, Items.IRON_INGOT), ledger.heldCount(port, Items.NETHER_STAR));
            });
        }
    }

    /** The network's row on the Storage page: off, switched on, with a higher priority, and when the port does not use it. */
    private static void digital(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        if (shot == 1) {
            if (minecraft.screen instanceof WrightportScreen port) {
                StorageTool.openPage(port.getMenu().pos());
            } else {
                WrightsMod.LOGGER.error("QA digital: the port's screen is not open, but {}", minecraft.screen);
            }
            return;
        }
        if (shot == 7) {
            DevShots.server((player, pos) -> WrightsMod.LOGGER.info("QA digital: ticked off {}", com.wrights.logistics.StorageNets.tickStorage(player,
                    base.offset(0, 0, 6), com.wrights.logistics.PortStorage.Place.DIGITAL, false)));
            return;
        }
        if (shot == 3 || shot == 5) {
            DevShots.server((player, pos) -> {
                var port = net.minecraft.core.GlobalPos.of(Players.level(player).dimension(), base.offset(0, 0, 6));
                var ask = shot == 3 ? new com.wrights.network.StoragePayloads.PageDigital(port, com.wrights.network.StoragePayloads.PageDigital.SWITCH, 1)
                        : new com.wrights.network.StoragePayloads.PageDigital(port, com.wrights.network.StoragePayloads.PageDigital.PRIORITY, 5);
                WrightsMod.LOGGER.info("QA digital: shot {} answered {}", shot, com.wrights.logistics.StorageBoards.digital(player, ask));
            });
        }
    }

    /** The upgraded chest with one slot that holds an item of a mod that is not there. */
    private static void unreadableScene(ServerPlayer player, BlockPos pos) {
        stackScene(player, pos);
        var level = Players.level(player);
        var own = (com.wrights.block.RoleChestBlockEntity) level.getBlockEntity(CHESTS.get("space"));
        own.inside().setItem(5, ItemStack.EMPTY);
        var saved = own.saveWithoutMetadata(level.registryAccess());
        var item = new net.minecraft.nbt.CompoundTag();
        item.putString("id", "gone_mod:strange_gear");
        item.putInt("count", 1);
        var entry = new net.minecraft.nbt.CompoundTag();
        entry.putByte("Slot", (byte) 5);
        entry.putInt(com.wrights.block.RoleChestBlockEntity.COUNT, 300);
        entry.put(com.wrights.block.RoleChestBlockEntity.ITEM, item);
        Nbt.getList(saved, com.wrights.block.RoleChestBlockEntity.STORED, net.minecraft.nbt.Tag.TAG_COMPOUND).add(entry);
        Levels.load(own, saved, level.registryAccess());
        WrightsMod.LOGGER.info("QA unreadable: the chest's unreadable slots are {}", Long.toBinaryString(own.unreadable()));
    }

    /** The chest of the Stack Upgrade look, with a label and a rule, for breaking and setting down again. */
    private static void keptScene(ServerPlayer player, BlockPos pos) {
        stackScene(player, pos);
        var ledger = com.wrights.logistics.StorageLedger.get(player.level().getServer());
        var at = net.minecraft.core.GlobalPos.of(Players.level(player).dimension(), CHESTS.get("space"));
        var tag = ledger.tag(at);
        if (tag != null) {
            ledger.put(tag.withName("Metals and more").withPriority(3));
        }
        player.getInventory().clearContent();
    }

    /** The upgraded chest as it is, broken into one item, that item in the player's slots with what it says, and set down again. */
    private static void keeping(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        switch (shot) {
            case 1 -> open("space");
            case 2 -> {
                minecraft.player.closeContainer();
                // Broken as a player in survival breaks it, by the server; the item is put in the player's first slot.
                DevShots.server((player, pos) -> {
                    var level = Players.level(player);
                    var chest = CHESTS.get("space");
                    var state = level.getBlockState(chest);
                    level.destroyBlock(chest, false);
                    var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(chest).inflate(3.0D));
                    WrightsMod.LOGGER.info("QA kept: broke {} and {} items lie there: {}", state.getBlock(), drops.size(), drops.stream().map(drop -> drop.getItem().toString()).toList());
                    KEPT_FACING = state;
                });
            }
            // The item on the ground where the chest stood.
            case 3 -> DevShots.server((player, pos) -> {
                var level = Players.level(player);
                for (var drop : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(CHESTS.get("space")).inflate(3.0D))) {
                    player.getInventory().setItem(9, drop.getItem().copy());
                    drop.discard();
                }
                player.getInventory().setItem(10, new ItemStack(ModBlocks.roleChest(ChestRole.STORAGE).get(), 5));
            });
            case 4 -> minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
            case 5 -> pointAt(9);
            case 6 -> pointAt(10);
            case 7 -> {
                minecraft.player.closeContainer();
                minecraft.setScreen(null);
                // Set down again where it stood, as a player places it.
                DevShots.server((player, pos) -> {
                    var level = Players.level(player);
                    var chest = CHESTS.get("space");
                    ItemStack stack = player.getInventory().getItem(9);
                    player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
                    var hit = new net.minecraft.world.phys.BlockHitResult(chest.below().getCenter().add(0.0D, 0.5D, 0.0D), net.minecraft.core.Direction.UP, chest.below(), false);
                    var result = ((net.minecraft.world.item.BlockItem) stack.getItem()).place(new net.minecraft.world.item.context.BlockPlaceContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, stack, hit));
                    if (KEPT_FACING != null && level.getBlockState(chest).getBlock() == KEPT_FACING.getBlock()) {
                        level.setBlockAndUpdate(chest, KEPT_FACING);
                    }
                    player.getInventory().setItem(9, ItemStack.EMPTY);
                    WrightsMod.LOGGER.info("QA kept: set down {} tag {}", result, com.wrights.logistics.StorageLedger.get(player.level().getServer()).tag(net.minecraft.core.GlobalPos.of(level.dimension(), chest)));
                });
            }
            case 8 -> open("space");
            case 9 -> pointAt(0);
        }
        WrightsMod.LOGGER.info("QA kept: shot {} screen {}", shot, minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName());
    }

    private static volatile net.minecraft.world.level.block.state.BlockState KEPT_FACING;

    /** The chest of the Chest Space look, with every row open, a Stack Upgrade IV in it and slots that hold far more than a stack. */
    private static void stackScene(ServerPlayer player, BlockPos pos) {
        spaceScene(player, pos);
        var research = com.wrights.research.ResearchLedger.get(player.level().getServer());
        for (ResearchNode node : List.of(ResearchNode.CHEST_SPACE_1, ResearchNode.CHEST_SPACE_2, ResearchNode.CHEST_SPACE_3, ResearchNode.STACK_UPGRADE_1,
                ResearchNode.STACK_UPGRADE_2, ResearchNode.STACK_UPGRADE_3)) {
            research.finish(player.getUUID(), node);
        }
        com.wrights.research.Research.sync(player);
        var own = (com.wrights.block.RoleChestBlockEntity) Players.level(player).getBlockEntity(CHESTS.get("space"));
        own.upgrades().setItem(0, new ItemStack(ModItems.stackUpgrade(3)));
        Container chest = own.inside();
        chest.clearContent();
        int[] counts = {512, 500, 129, 64, 12, 1, 128, 100, 300, 65, 480, 7};
        net.minecraft.world.item.Item[] things = {Items.IRON_INGOT, Items.COBBLESTONE, Items.OAK_LOG, Items.COAL, Items.BREAD, Items.DIAMOND_PICKAXE, Items.ENDER_PEARL,
                Items.ENDER_PEARL, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.DIRT, Items.IRON_SWORD};
        for (int slot = 0; slot < counts.length; slot++) {
            chest.setItem(slot * 2, new ItemStack(things[slot], counts[slot]));
        }
        for (int tier = 1; tier <= 4; tier++) {
            player.getInventory().setItem(8 + tier, new ItemStack(ModItems.stackUpgrade(tier)));
        }
        player.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE, 64));
    }

    /** One press of a mouse button on the open screen as the mouse sends it: down, perhaps a pixel of movement, and up. */
    private static void gesture(double x, double y, int button, boolean moving) {
        var screen = net.minecraft.client.Minecraft.getInstance().screen;
        if (!net.neoforged.neoforge.client.ClientHooks.onScreenMouseClickedPre(screen, x, y, button)) {
            screen.mouseClicked(x, y, button);
        }
        double upX = x;
        if (moving) {
            // A hand is seldom still for a whole click: the mouse moves a little while the button is down.
            upX = x + 0.4D;
            if (!net.neoforged.neoforge.client.ClientHooks.onScreenMouseDragPre(screen, upX, y, button, 0.4D, 0.0D)) {
                screen.mouseDragged(upX, y, button, 0.4D, 0.0D);
            }
        }
        if (!net.neoforged.neoforge.client.ClientHooks.onScreenMouseReleasedPre(screen, upX, y, button)) {
            screen.mouseReleased(upX, y, button);
        }
    }

    /**
     * A Stack Upgrade laid into the upgrade slot and taken out again by clicks all over the slot, through the
     * screen's own handling of the mouse, first with a mouse that moves a little during the click and then with a
     * still one.
     */
    private static void upgradeClicks(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        if (shot == 1) {
            upgradeOk = 0;
            upgradeTried = 0;
            open("space");
            return;
        }
        if (!(minecraft.screen instanceof RoleChestScreen screen)) {
            WrightsMod.LOGGER.error("QA upgrade: shot {} and no chest is open", shot);
            return;
        }
        var menu = screen.getMenu();
        var slot = menu.slots.get(com.wrights.menu.RoleChestMenu.UPGRADE);
        double left = screen.getGuiLeft() + slot.x;
        double top = screen.getGuiTop() + slot.y;
        if (shot == 2) {
            // The first upgrade in the player's own slots, with a still mouse.
            var from = menu.slots.get(54);
            gesture(screen.getGuiLeft() + from.x + 8.0D, screen.getGuiTop() + from.y + 8.0D, 0, false);
            WrightsMod.LOGGER.info("QA upgrade: in hand {}", menu.getCarried());
            return;
        }
        if (shot <= 38) {
            int step = shot - 3;
            boolean moving = step < 18;
            int point = step % 18 / 2;
            boolean lay = step % 2 == 0;
            double[] offsets = {0.5D, 8.0D, 15.2D};
            double x = left + offsets[point % 3];
            double y = top + offsets[point / 3];
            gesture(x, y, 0, moving);
            boolean ok = lay ? slot.hasItem() && menu.getCarried().isEmpty() : !slot.hasItem() && !menu.getCarried().isEmpty();
            upgradeTried++;
            upgradeOk += ok ? 1 : 0;
            WrightsMod.LOGGER.info("QA upgrade: {} mouse, {} at {}, {} in the slot: {}; slot {} hand {}", moving ? "moving" : "still", lay ? "lay" : "take",
                    String.format(java.util.Locale.ROOT, "%.1f", offsets[point % 3]), String.format(java.util.Locale.ROOT, "%.1f", offsets[point / 3]), ok ? "OK" : "NOTHING HAPPENED",
                    slot.getItem(), menu.getCarried());
            return;
        }
        switch (shot) {
            case 39 -> {
                // On the tab beside the slot with the upgrade in hand: nothing is thrown on the ground.
                if (menu.getCarried().isEmpty()) {
                    gesture(left + 8.0D, top + 8.0D, 0, false);
                }
                ItemStack before = menu.getCarried().copy();
                gesture(left - 3.0D, top + 19.0D, 0, true);
                WrightsMod.LOGGER.info("QA upgrade: a click on the tab beside the slot with {} in hand leaves {} in hand: {}", before, menu.getCarried(),
                        ItemStack.matches(before, menu.getCarried()) && !before.isEmpty() ? "OK" : "LOST");
            }
            case 40 -> {
                // A right-click lays it in as well.
                gesture(left + 8.0D, top + 8.0D, 1, true);
                WrightsMod.LOGGER.info("QA upgrade: a right-click lays it in: {}; slot {} hand {}", slot.hasItem() && menu.getCarried().isEmpty() ? "OK" : "NOTHING HAPPENED",
                        slot.getItem(), menu.getCarried());
            }
            case 41 -> WrightsMod.LOGGER.info("QA upgrade: {} of {} clicks on the upgrade slot did what they should", upgradeOk, upgradeTried);
            default -> {
            }
        }
    }

    /** Slots with large counts, what one says, the upgrade slot with and without an upgrade, and the projects on the map. */
    private static void stacking(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        switch (shot) {
            case 1 -> open("space");
            case 2 -> pointAt(0);
            case 3 -> pointAt(com.wrights.menu.RoleChestMenu.UPGRADE);
            // A click on the slot with 500: one stack in hand, 436 left.
            case 4 -> press(2);
            case 5 -> press(2);
            // Shift-click on the stack in the player's own slots: it goes to the slot that holds the same kind.
            case 6 -> minecraft.gameMode.handleInventoryMouseClick(minecraft.player.containerMenu.containerId, 54 + 27, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, minecraft.player);
            case 7 -> {
                pointAt(60);
                DevShots.server((player, pos) -> {
                    var own = (com.wrights.block.RoleChestBlockEntity) Players.level(player).getBlockEntity(CHESTS.get("space"));
                    own.inside().clearContent();
                    own.upgrades().clearContent();
                    own.inside().setItem(0, new ItemStack(Items.COBBLESTONE, 64));
                });
            }
            case 8 -> pointAt(com.wrights.menu.RoleChestMenu.UPGRADE);
            case 9 -> minecraft.player.closeContainer();
            case 10 -> DevShots.use();
            case 11 -> DevShotSteps.labScreen(ResearchNode.STACK_UPGRADE_1, null, false, false, false);
            case 12 -> DevShotSteps.labScreen(ResearchNode.STACK_UPGRADE_4, null, false, false, false);
        }
        if (minecraft.screen instanceof RoleChestScreen screen) {
            WrightsMod.LOGGER.info("QA stacks: shot {} stacks {} slot2 {} carried {}", shot, screen.getMenu().stacks(), screen.getMenu().slots.get(2).getItem(), screen.getMenu().getCarried());
        } else {
            WrightsMod.LOGGER.info("QA stacks: shot {} screen {}", shot, minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName());
        }
    }

    /** A click on a slot of the open chest, as the game sends it. */
    private static void press(int slot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        minecraft.gameMode.handleInventoryMouseClick(minecraft.player.containerMenu.containerId, slot, 0, net.minecraft.world.inventory.ClickType.PICKUP, minecraft.player);
    }

    /** Moves the game's own pointer over a slot of the open chest, so that the picture shows what the slot says. */
    private static void pointAt(int slot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        if (!(minecraft.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen)) {
            WrightsMod.LOGGER.error("QA space: no chest is open");
            return;
        }
        try {
            var window = minecraft.getWindow();
            var at = screen.getMenu().slots.get(slot);
            double x = (screen.getGuiLeft() + at.x + 8.0D) * window.getScreenWidth() / window.getGuiScaledWidth();
            double y = (screen.getGuiTop() + at.y + 8.0D) * window.getScreenHeight() / window.getGuiScaledHeight();
            for (String name : new String[] {"xpos", "ypos"}) {
                var field = net.minecraft.client.MouseHandler.class.getDeclaredField(name);
                field.setAccessible(true);
                field.setDouble(minecraft.mouseHandler, name.equals("xpos") ? x : y);
            }
        } catch (ReflectiveOperationException e) {
            WrightsMod.LOGGER.error("QA space: no pointer", e);
        }
    }

    private static void space(ResearchNode... more) {
        DevShots.server((player, pos) -> {
            var research = com.wrights.research.ResearchLedger.get(player.level().getServer());
            for (ResearchNode node : List.of(ResearchNode.CHEST_SPACE_1, ResearchNode.CHEST_SPACE_2, ResearchNode.CHEST_SPACE_3)) {
                research.forget(player.getUUID(), node);
            }
            for (ResearchNode node : more) {
                research.finish(player.getUUID(), node);
            }
            com.wrights.research.Research.sync(player);
        });
    }

    /** The open chest with three, four, five and six rows, what a locked slot says, a stack left in a locked row, and the three projects on the map. */
    private static void spacing(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        switch (shot) {
            case 1 -> open("space");
            case 2 -> pointAt(31);
            case 3 -> pointAt(49);
            case 4 -> {
                pointAt(60);
                space(ResearchNode.CHEST_SPACE_1);
            }
            case 5 -> space(ResearchNode.CHEST_SPACE_1, ResearchNode.CHEST_SPACE_2);
            case 6 -> space(ResearchNode.CHEST_SPACE_1, ResearchNode.CHEST_SPACE_2, ResearchNode.CHEST_SPACE_3);
            case 7 -> DevShots.server((player, pos) -> {
                Container chest = ((com.wrights.block.RoleChestBlockEntity) Players.level(player).getBlockEntity(CHESTS.get("space"))).inside();
                for (int slot = 27; slot < 54; slot += 2) {
                    chest.setItem(slot, new ItemStack(Items.DIAMOND, slot));
                }
            });
            // The owner has one project only, in a world where the chest was filled with all three.
            case 8 -> space(ResearchNode.CHEST_SPACE_1);
            case 9 -> pointAt(47);
            case 10 -> pointAt(46);
            case 11 -> {
                minecraft.player.closeContainer();
                space();
            }
            case 12 -> DevShots.use();
            case 13 -> DevShotSteps.labScreen(null, ResearchNode.Branch.STORAGE, false, false, false);
            case 14 -> DevShotSteps.labScreen(ResearchNode.CHEST_SPACE_1, null, false, false, false);
            case 15 -> DevShotSteps.labScreen(ResearchNode.CHEST_SPACE_3, null, false, false, false);
        }
        if (minecraft.screen instanceof RoleChestScreen screen) {
            WrightsMod.LOGGER.info("QA space: shot {} open {} top {} of {} bar {}", shot, screen.getMenu().open(), screen.getGuiTop(), screen.height, bar() != null);
        } else {
            WrightsMod.LOGGER.info("QA space: shot {} screen {}", shot, minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName());
        }
    }

    /** The open chest sorted in its three ways, then the rule list of the Storage page, then the rules in the quick menu. */
    private static void ruling(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        ChestLabelBar bar = bar();
        GlobalPos metals = GlobalPos.of(minecraft.level.dimension(), CHESTS.get("metals"));
        switch (shot) {
            case 1 -> open("messy");
            // Sort by type, then the way changed to name and sorted, then to count and sorted.
            case 3, 5, 7 -> {
                if (bar != null) {
                    press(bar.sortX() + 8, bar.y() + 8);
                }
            }
            case 4, 6 -> {
                if (bar != null) {
                    press(bar.modeX() + 8, bar.y() + 8);
                }
            }
            case 8 -> {
                minecraft.player.closeContainer();
                DevShots.server((player, pos) -> {
                    player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new ItemStack(ModItems.CONTROLLER.get()));
                    player.getInventory().add(new ItemStack(Items.IRON_INGOT, 4));
                    player.getInventory().add(new ItemStack(Items.GOLD_INGOT, 4));
                    player.getInventory().add(new ItemStack(Items.COAL, 8));
                    player.getInventory().add(new ItemStack(Items.OAK_PLANKS, 8));
                });
                minecraft.setScreen(MainMenu.at("storage"));
            }
            case 9 -> tapPart("chest/" + metals.pos().toShortString());
            case 10 -> tapPart("rules");
            case 11 -> tapPart("add");
            case 12 -> tapPart("total/minecraft:coal");
            case 13 -> tapPart("total/minecraft:cobblestone");
            case 14 -> tapPart("notting");
            case 15 -> tapPart("total/minecraft:dirt");
            case 16 -> tapPart("done");
            case 17 -> tapPart("add_tag");
            case 18 -> tapPart("total/minecraft:iron_ingot");
            case 19 -> tapPart("tag/*");
            case 20 -> tapPart("up/minecraft:coal");
            case 21 -> tapPart("flip/minecraft:coal");
            // Iron after all ingots: a rule that is never reached.
            case 22 -> ToServer.send(
                    com.wrights.network.StoragePayloads.RuleEdit.add(metals, ChestFilter.Rule.take(ResourceLocation.parse("minecraft:iron_ingot"))));
            case 23 -> tapPart("rule/minecraft:iron_ingot");
            case 24 -> tapPart("drop/minecraft:coal");
            case 25 -> tapPart("chests");
            case 26 -> {
                minecraft.setScreen(null);
                DevShots.server((player, pos) -> {
                    player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
                });
            }
            case 27 -> WrightsClientState.enterStorage();
            case 28 -> StorageTool.settings(CHESTS.get("metals"));
            case 30 -> minecraft.setScreen(null);
            default -> {
            }
        }
        DevShots.server((player, pos) -> {
            StringBuilder lay = new StringBuilder();
            Container chest = (Container) Players.level(player).getBlockEntity(CHESTS.get("messy"));
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                ItemStack stack = chest.getItem(slot);
                lay.append(stack.isEmpty() ? "." : stack.getCount() + " " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()).append(slot < 26 ? " | " : "");
            }
            var tag = StorageNets.tagAt(Players.level(player), CHESTS.get("metals"));
            WrightsMod.LOGGER.info("QA rules: shot {} sort {} rules {}", shot, StorageNets.tagAt(Players.level(player), CHESTS.get("messy")).label().sort(), tag.filter().rules());
            WrightsMod.LOGGER.info("QA rules: shot {} chest {}", shot, lay);
        });
        WrightsMod.LOGGER.info("QA rules: shot {} screen {} bar {}", shot, minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName(), ChestLabelOverlay.showing());
    }

    private static void fill(ServerLevel level, BlockPos at, ItemStack... stacks) {
        Container chest = (Container) level.getBlockEntity(at);
        for (int slot = 0; slot < stacks.length; slot++) {
            chest.setItem(slot, stacks[slot]);
        }
    }

    /** Tags the chest when a role is given, names it and sets its label, as the owner would from the open chest. */
    private static void named(ServerPlayer player, String key, BlockPos at, ChestRole role, String name, ChestLabel label) {
        ServerLevel level = Players.level(player);
        if (role != null) {
            StorageNets.tag(player, level, at, role, null);
        }
        ChestTag tag = StorageNets.tagAt(level, at);
        CHESTS.put(key, at);
        if (tag == null) {
            WrightsMod.LOGGER.error("QA labels: {} has no tag", key);
            return;
        }
        com.wrights.logistics.StorageIndex.look(level.getServer(), com.wrights.logistics.StorageLedger.get(level.getServer()), tag.pos());
        com.wrights.logistics.StorageBoards.rename(player, new StoragePayloads.PageRename(tag.pos(), name));
        com.wrights.logistics.StorageBoards.label(player, StoragePayloads.LabelSet.glow(tag.pos(), label.glow()));
        com.wrights.logistics.StorageBoards.label(player, StoragePayloads.LabelSet.color(tag.pos(), label.color()));
        com.wrights.logistics.StorageBoards.label(player, StoragePayloads.LabelSet.icon(tag.pos(), label.icon()));
        WrightsMod.LOGGER.info("QA labels: {} at {} is {}", key, at.toShortString(), StorageNets.tagAt(level, at));
    }

    /** Right-clicks a chest of the scene, as the player would. */
    private static void open(String key) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        BlockPos at = CHESTS.get(key);
        minecraft.gameMode.useItemOn(minecraft.player, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at), net.minecraft.core.Direction.NORTH, at, false));
    }

    /** The label bar of the open chest, or null when it has none. */
    private static ChestLabelBar bar() {
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> chest && ChestLabelOverlay.showing()) {
            return ChestLabelBar.place(chest.getGuiLeft(), chest.getGuiTop(), chest.getXSize(), chest.getYSize(), chest.height);
        }
        return null;
    }

    /** A press and release of the mouse at a place on the screen, through the same events the mouse itself goes through. */
    private static void press(double x, double y) {
        var screen = net.minecraft.client.Minecraft.getInstance().screen;
        boolean taken = net.neoforged.neoforge.client.ClientHooks.onScreenMouseClickedPre(screen, x, y, 0);
        if (!taken) {
            screen.mouseClicked(x, y, 0);
        }
        if (!net.neoforged.neoforge.client.ClientHooks.onScreenMouseReleasedPre(screen, x, y, 0)) {
            screen.mouseReleased(x, y, 0);
        }
        WrightsMod.LOGGER.info("QA labels: press at {}, {} taken by the bar {}", (int) x, (int) y, taken);
    }

    /** A key as the keyboard sends it: first to the events, then to the screen when no one took it. */
    private static void key(int key) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        var screen = minecraft.screen;
        boolean taken = net.neoforged.neoforge.client.ClientHooks.onScreenKeyPressedPre(screen, key, 0, 0);
        if (!taken) {
            screen.keyPressed(key, 0, 0);
        }
        WrightsMod.LOGGER.info("QA labels: key {} taken by the bar {}, screen after {}", key, taken, minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName());
    }

    private static void type(String text) {
        var screen = net.minecraft.client.Minecraft.getInstance().screen;
        for (char letter : text.toCharArray()) {
            // The key of the letter first, as the keyboard sends both.
            key(Character.toUpperCase(letter));
            if (net.minecraft.client.Minecraft.getInstance().screen == screen && !net.neoforged.neoforge.client.ClientHooks.onScreenCharTypedPre(screen, letter, 0)) {
                screen.charTyped(letter, 0);
            }
        }
    }

    /** The plates by day and by night, from the front, the side and behind; then the open chests and every part of the label bar. */
    private static void labels(int shot) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        ChestLabelBar bar = bar();
        switch (shot) {
            case 1 -> stand(-1.5D, 1.2D, 0.0F, 22.0F);
            case 2 -> stand(4.0D, 1.0D, 0.0F, 22.0F);
            case 3 -> stand(-6.5D, 0.5D, -62.0F, 10.0F);
            case 4 -> stand(0.5D, 7.0D, 180.0F, 14.0F);
            case 5 -> {
                DevShots.server((player, pos) -> Levels.setTime(Players.level(player), 18000L));
                stand(0.5D, -2.0D, 0.0F, 8.0F);
            }
            case 6 -> stand(-1.5D, 1.2D, 0.0F, 22.0F);
            case 7 -> stand(4.0D, 1.0D, 0.0F, 22.0F);
            case 8 -> {
                DevShots.server((player, pos) -> Levels.setTime(Players.level(player), 6000L));
                stand(-2.5D, 1.0D, 0.0F, 22.0F);
            }
            case 9 -> open("ours");
            case 10 -> {
                if (bar != null) {
                    // Into the name, and a name with an E in it: the chest must stay open.
                    press(bar.nameX() + bar.nameWidth() - 4, bar.y() + 8);
                    for (int i = 0; i < 6; i++) {
                        key(259);
                    }
                    type("Iron here");
                }
            }
            case 11 -> key(ChestLabelBar.ENTER);
            case 12 -> {
                if (bar != null) {
                    press(bar.colorX() + 4, bar.y() + 8);
                }
            }
            case 13 -> {
                if (bar != null) {
                    // Lime: the role's own colour first, then the dyes in their order.
                    press(bar.x() + (1 + net.minecraft.world.item.DyeColor.LIME.getId()) * bar.swatchWidth() + 2, bar.y() + 8);
                }
            }
            case 14 -> DevShots.server((player, pos) -> {
                player.containerMenu.setCarried(new ItemStack(Items.DIAMOND, 5));
                player.containerMenu.broadcastChanges();
            });
            case 15 -> {
                if (bar != null) {
                    press(bar.iconX() + 8, bar.y() + 8);
                }
            }
            case 16 -> {
                if (bar != null) {
                    press(bar.glowX() + 8, bar.y() + 8);
                }
                DevShots.server((player, pos) -> WrightsMod.LOGGER.info("QA labels: after the picture was picked the cursor holds {} and the chest {} diamonds",
                        player.containerMenu.getCarried(), ((Container) Players.level(player).getBlockEntity(CHESTS.get("ours"))).countItem(Items.DIAMOND)));
            }
            case 17 -> {
                DevShots.server((player, pos) -> player.containerMenu.setCarried(ItemStack.EMPTY));
                // E with the name not being typed closes the chest as always.
                key(69);
            }
            case 18 -> open("vanilla");
            case 19 -> {
                minecraft.player.closeContainer();
                open("double");
            }
            case 20 -> {
                minecraft.player.closeContainer();
                open("untagged");
            }
            case 21 -> {
                minecraft.player.closeContainer();
                stand(-1.5D, 1.2D, 0.0F, 22.0F);
            }
            case 22 -> DevShots.server((player, pos) -> Levels.setTime(Players.level(player), 18000L));
            default -> {
            }
        }
        DevShots.server((player, pos) -> WrightsMod.LOGGER.info("QA labels: shot {} ours {}", shot, StorageNets.tagAt(Players.level(player), CHESTS.get("ours"))));
        WrightsMod.LOGGER.info("QA labels: shot {} screen {} bar {} plates {}", shot, minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName(),
                ChestLabelOverlay.showing(), ChestPlateRenderer.plates().size());
    }

    /** Stands the player on the floor at a place counted from the scene's corner, turned and tilted as given. */
    private static void stand(double x, double z, float yaw, float pitch) {
        DevShots.server((player, pos) -> Players.teleport(player, Players.level(player), base.getX() + x, base.getY(), base.getZ() + z, yaw, pitch));
    }

    /** Stands the player on the floor at a place counted from the scene's corner, facing south. */
    static void look(double x, double z, float pitch) {
        DevShots.server((player, pos) -> Players.teleport(player, Players.level(player), base.getX() + x, base.getY(), base.getZ() + z, 0.0F, pitch));
    }

    private static void scene(ServerPlayer player, BlockPos pos) {
        scene(player, pos, false);
    }

    /** @param low true for the tagging pictures: the player stays on the floor with a controller and a few items */
    static void scene(ServerPlayer player, BlockPos pos, boolean low) {
        ServerLevel level = Players.level(player);
        base = player.blockPosition();
        CHESTS.clear();
        // Survival and empty hands: a creative player builds for free, and then no chest is asked for stone.
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .flatMap(handler -> handler.findFirstCurio(ModItems.PERSONAL_WRIGHTPORT.get())).ifPresent(found -> found.stack().setCount(0));
        DevShotSteps.research(player, true, ResearchNode.values());
        Levels.setTime(level, 6000L);
        level.setWeatherParameters(20000, 0, false, false);
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-8, -1, -2), base.offset(8, 9, 13))) {
            level.setBlockAndUpdate(at, (at.getY() < base.getY() ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState());
        }
        level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(base).inflate(16.0D), entity -> !(entity instanceof ServerPlayer))
                .forEach(net.minecraft.world.entity.Entity::discard);

        BlockPos home = base.offset(0, 0, 6);
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        WrightportBlockEntity port = (WrightportBlockEntity) level.getBlockEntity(home);
        port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
        Swarm swarm = Swarm.EMPTY;
        swarm = swarm.addUnit(Loadout.SCOUT, "Ada").addUnit(Loadout.SCOUT, "Bo");
        Loadout ranger = new Loadout(WrightTier.RANGER, WrightTier.RANGER, WrightTier.RANGER, WrightTier.RANGER);
        swarm = swarm.addUnit(ranger, "Cy").addUnit(ranger, "Di");
        port.setSwarm(swarm);
        port.energyStorage().loadAmount(1_000_000);

        chest(player, "dump", -4, 4, ChestRole.DUMP, null, new ItemStack(Items.IRON_INGOT, 20), new ItemStack(Items.GOLD_INGOT, 12),
                new ItemStack(Items.COBBLESTONE, 48), new ItemStack(Items.STONE, 30), new ItemStack(Items.COAL, 40),
                new ItemStack(Items.OAK_PLANKS, 16), new ItemStack(Items.DIRT, 10));
        chest(player, "metals", -2, 9, ChestRole.STORAGE, ChestFilter.remember(List.of()), new ItemStack(Items.IRON_INGOT, 1), new ItemStack(Items.GOLD_INGOT, 1));
        chest(player, "stone", 2, 9, ChestRole.STORAGE, ChestFilter.remember(List.of()), new ItemStack(Items.COBBLESTONE, 1), new ItemStack(Items.STONE, 16));
        chest(player, "anything", 4, 7, ChestRole.STORAGE, null, new ItemStack(Items.COAL, 40));
        chest(player, "supply", 4, 4, ChestRole.SUPPLY, null, new ItemStack(Items.GLASS, 16));
        chest(player, "request", -4, 8, ChestRole.REQUEST, ChestFilter.request(Map.of(ResourceLocation.parse("minecraft:coal"), 64)));
        chest(player, "untagged", 0, 3, null, null, new ItemStack(Items.DIAMOND, 10), new ItemStack(Items.COAL, 32), new ItemStack(Items.COBBLESTONE, 20));

        if (low) {
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
            player.getInventory().add(new ItemStack(Items.IRON_INGOT, 4));
            player.getInventory().add(new ItemStack(Items.GOLD_INGOT, 4));
            player.getInventory().add(new ItemStack(Items.COAL, 8));
            player.getInventory().add(new ItemStack(Items.COBBLESTONE, 8));
            // Near the dump chest first, looking a little up at the wrights that come for its items.
            Players.teleport(player, level, base.getX() - 3.5D, base.getY(), base.getZ() + 1.0D, 0.0F, -12.0F);
            WrightsMod.LOGGER.info("QA chests: tagging scene at {}, {}, {}", base.getX(), base.getY(), base.getZ());
            return;
        }
        // Up on a glass plate, looking down over the chests.
        BlockPos stand = base.offset(0, 6, -1);
        for (BlockPos at : BlockPos.betweenClosed(stand.offset(-1, -1, -1), stand.offset(1, -1, 1))) {
            level.setBlockAndUpdate(at, Blocks.GLASS.defaultBlockState());
        }
        Players.teleport(player, level, stand.getX() + 0.5D, stand.getY(), stand.getZ() + 0.5D, 0.0F, 38.0F);
        WrightsMod.LOGGER.info("QA chests: scene at {}, {}, {}", base.getX(), base.getY(), base.getZ());
    }

    private static void chest(ServerPlayer player, String name, int x, int z, ChestRole role, ChestFilter filter, ItemStack... stacks) {
        ServerLevel level = Players.level(player);
        BlockPos at = base.offset(x, 0, z);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        Container chest = (Container) level.getBlockEntity(at);
        for (int slot = 0; slot < stacks.length; slot++) {
            chest.setItem(slot, stacks[slot]);
        }
        CHESTS.put(name, at);
        if (role != null) {
            var result = StorageNets.tag(player, level, at, role, filter);
            WrightsMod.LOGGER.info("QA chests: tag {} as {}: {}", name, role, result.ok() ? "ok" : result);
        }
    }

    /** A two by two by two cube of stone beside the port. The stone is only in the stone chest. */
    private static void build(ServerPlayer player) {
        var local = Shapes.bounds(Shapes.Kind.CUBE, BlockPos.ZERO, 2, 2, 2, false, 0, 0);
        BlockPos center = base.offset(-1, -local.min().getY(), 2);
        var box = Shapes.bounds(Shapes.Kind.CUBE, center, 2, 2, 2, false, 0, 0);
        boolean ok = ShapeJobs.startShapeBuild(player, box.min(), box.max(), center, Shapes.Kind.CUBE.ordinal(), 2, 2, 2, 0, 0,
                Shapes.PIVOT_CENTER, false, false, "minecraft:stone", 0, 1, 1L, "", false, false, "", false, 2, false, false);
        WrightsMod.LOGGER.info("QA chests: build started {} from {} to {}", ok, box.min().toShortString(), box.max().toShortString());
    }

    private static void report(ServerPlayer player, int shot) {
        ServerLevel level = Players.level(player);
        StringBuilder line = new StringBuilder();
        CHESTS.forEach((name, at) -> {
            Map<String, Integer> counts = new TreeMap<>();
            if (level.getBlockEntity(at) instanceof Container chest) {
                for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                    ItemStack stack = chest.getItem(slot);
                    if (!stack.isEmpty()) {
                        counts.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), stack.getCount(), Integer::sum);
                    }
                }
            }
            line.append(' ').append(name).append(counts);
        });
        GlobalPos home = GlobalPos.of(level.dimension(), base.offset(0, 0, 6));
        var trips = StorageLedger.get(level.getServer()).trips().stream().filter(trip -> trip.port().equals(home)).toList();
        int carried = trips.stream().mapToInt(trip -> trip.carried()).sum();
        var jobs = SchematicLibrary.get(level.getServer()).jobsFor(player.getUUID()).stream().filter(job -> !job.finished()).toList();
        StringBuilder states = new StringBuilder();
        jobs.forEach(job -> states.append(job.awaitingDrones() ? 'w' : job.paused() ? 'p' : job.queued() ? 'q' : 'r').append(job.crewUnits().size()));
        line.append(" jobstates ").append(states);
        int flyers = level.getEntitiesOfClass(DroneEntity.class, new AABB(base).inflate(24.0D)).size();
        int stone = 0;
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-4, 0, 0), base.offset(2, 3, 3))) {
            stone += level.getBlockState(at).is(Blocks.STONE) ? 1 : 0;
        }
        int energy = level.getBlockEntity(home.pos()) instanceof WrightportBlockEntity port ? port.energyStored() : -1;
        int held = 0;
        for (ItemStack stack : Players.items(player.getInventory())) {
            held += stack.getCount();
        }
        WrightsMod.LOGGER.info("QA chests: shot {} hauls {} carrying {} flyers {} jobs {} built {} energy {} player holds {} |{}",
                shot, trips.size(), carried, flyers, jobs.size(), stone, energy, held, line);
    }
}
