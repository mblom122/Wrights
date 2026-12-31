package com.wrights.client;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import com.wrights.WrightsClientConfig;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.dig.DigMode;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModItems;
import com.wrights.platform.Players;
import com.wrights.research.ResearchNode;

/** The pictures of digging: the four ways, the levels, the Shift menu and the modules on a wright. */
final class DevShotStepsDig {
    private DevShotStepsDig() {
    }

    static void add(Map<String, Step> steps) {
        page(steps, "dig_fresh", "quarry", DigMode.KEEP, 100, node -> node == ResearchNode.MINING);
        page(steps, "dig_keep", "quarry", DigMode.KEEP, 100, node -> true);
        page(steps, "dig_fortune", "tunnel", DigMode.FORTUNE, 100, node -> true);
        page(steps, "dig_silk", "stairs_down", DigMode.SILK, 100, node -> true);
        page(steps, "dig_poor", "quarry", DigMode.KEEP, 2, node -> node != ResearchNode.SILK_TOUCH);
        page(steps, "dig_ores", "mine_ores", DigMode.FORTUNE, 60, node -> true);
        page(steps, "dig_scan", "scan", DigMode.KEEP, 60, node -> true);
        ores(steps, "ore_none", 0, 0, "mine_ores");
        ores(steps, "ore_metals", 1, 1, "mine_ores");
        ores(steps, "ore_deep", 4, 3, "mine_ores");
        ores(steps, "ore_shift_metals", 1, 1, null);
        ores(steps, "ore_shift_deep", 4, 3, null);
        ores(steps, "ore_marks", 1, 0, "");
        Step keep = steps.get("dig_keep");
        steps.put("dig_more", new Step(keep.setup(), () -> DevShotSteps.menuPage(new MorePage(tool("quarry")::view, ToolView.Category.BLOCKS)), () -> {
        }));
        steps.put("dig_levels", new Step(steps.get("dig_fresh").setup(), () -> DevShotSteps.menuPage(new DigLevelsPage()), () -> {
        }));
        for (int style : new int[] {MineTool.QUARRY, MineTool.STAIRS_DOWN}) {
            steps.put(style == MineTool.QUARRY ? "dig_shift" : "dig_shift_stairs", new Step(style == MineTool.QUARRY ? keep.setup() : steps.get("dig_fresh").setup(), () -> {
                WrightsClientConfig.setMineStyle(style);
                WrightsClientState.enterMine();
                Minecraft.getInstance().setScreen(new MineTweakScreen());
            }, () -> {
            }));
        }
        steps.put("dig_modules", new Step((player, pos) -> {
            DevShotSteps.personal(player, pos);
            Swarm.write(player.getMainHandItem(), crew());
            DevShotSteps.research(player, true, ResearchNode.values());
        }, DevShotSteps::openPersonal, () -> DevShotStepsPorts.press("bay_1")));
    }

    /** The ore filter with that lens and so many ores picked: a tool's page, the Shift menu for null, or the marks in the world for "". */
    private static void ores(Map<String, Step> steps, String name, int lens, int picks, String tool) {
        page(steps, name, "mine_ores", DigMode.KEEP, 100, node -> true);
        Step page = steps.get(name);
        steps.put(name, new Step((player, pos) -> {
            page.setup().accept(player, pos);
            var ledger = com.wrights.research.ResearchLedger.get(player.level().getServer());
            ledger.takeLenses(player.getUUID());
            for (int level = 1; level <= lens; level++) {
                ledger.fitLens(player.getUUID(), level);
            }
            com.wrights.ore.OreSight.pickAll(player);
            com.wrights.ore.OreKinds.known(lens).stream().limit(picks).forEach(kind -> com.wrights.ore.OreSight.pick(player, kind));
            var blocks = new net.minecraft.world.level.block.Block[] {net.minecraft.world.level.block.Blocks.IRON_ORE, net.minecraft.world.level.block.Blocks.GOLD_ORE,
                    net.minecraft.world.level.block.Blocks.DIAMOND_ORE, net.minecraft.world.level.block.Blocks.COPPER_ORE};
            for (int i = 0; i < blocks.length; i++) {
                Players.level(player).setBlockAndUpdate(player.blockPosition().offset(i * 2 - 3, 1, 4), blocks[i].defaultBlockState());
            }
        }, () -> {
            WrightsClientConfig.setMineStyle("".equals(tool) ? MineTool.SCAN : MineTool.MINE_ORES);
            WrightsClientState.enterMine();
            if (tool == null) {
                Minecraft.getInstance().setScreen(new MineTweakScreen());
            } else if (tool.isEmpty()) {
                Minecraft.getInstance().player.setYRot(0);
                Minecraft.getInstance().player.setXRot(0);
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.wrights.network.BlueprintPayloads.ScanOres());
            } else {
                page.open().run();
            }
        }, () -> {
        }));
    }

    private static ToolPage tool(String tool) {
        return new ToolPage("dig", tool, HoldMenuTree::build, MainMenu::open);
    }

    private static void page(Map<String, Step> steps, String name, String tool, DigMode mode, int percent, Predicate<ResearchNode> done) {
        steps.put(name, new Step((player, pos) -> {
            DevShotSteps.wear(player, pos);
            // Everything is open and free in creative mode.
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
            ItemStack worn = com.wrights.drone.Wrightports.worn(player);
            Swarm.write(worn, crew());
            PortEnergy.writeItem(worn, (int) (PortEnergy.itemCapacity(worn) * (long) percent / 100));
            DevShotSteps.research(player, true, Arrays.stream(ResearchNode.values()).filter(done).toArray(ResearchNode[]::new));
        }, () -> {
            WrightsClientConfig.setDigMode(mode);
            DevShotSteps.menuPage(tool(tool));
        }, () -> {
        }));
    }

    /** One plain, one with Fortune, and one more plain with a long name. None has Silk Touch. */
    static Swarm crew() {
        return Swarm.EMPTY.withBays(6).addUnit(new Loadout(2, 2, 2, 2), "Digger").addUnit(new Loadout(3, 3, 3, 3), "Molly").addUnit(Loadout.SCOUT, "Annabelle the Great One")
                .withModules(1, WrightModules.NONE.with(ModuleSlot.MINING, new ItemStack(ModItems.FORTUNE_MODULE_2.get())));
    }
}
