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
    private static Swarm crew() {
        return Swarm.EMPTY.withBays(6).addUnit(new Loadout(2, 2, 2, 2), "Digger").addUnit(new Loadout(3, 3, 3, 3), "Molly").addUnit(Loadout.SCOUT, "Annabelle the Great One")
                .withModules(1, WrightModules.NONE.with(ModuleSlot.MINING, new ItemStack(ModItems.FORTUNE_MODULE_2.get())));
    }
}
