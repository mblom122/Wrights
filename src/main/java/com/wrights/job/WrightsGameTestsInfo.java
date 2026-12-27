package com.wrights.job;

import java.util.ArrayList;
import java.util.List;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.compat.jei.JeiTexts;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModCreativeTabs;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What JEI shows of the mod's items: a text for each, and the order they stand in. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsInfo {
    private WrightsGameTestsInfo() {
    }

    @GameTest(template = "test_empty")
    public static void everyShownItemHasAnInfoText(GameTestHelper helper) {
        List<ItemStack> shown = new ArrayList<>();
        ModItems.ITEMS.getEntries().forEach(entry -> shown.add(entry.get().getDefaultInstance()));
        for (int tier = WrightTier.RANGER; tier <= WrightTier.APEX; tier++) {
            shown.add(WrightItem.tierStack(tier));
        }
        List<JeiTexts.Info> all = JeiTexts.all();
        for (ItemStack stack : shown) {
            boolean told = all.stream().anyMatch(info -> info.items().stream().anyMatch(other -> other.is(stack.getItem())
                    && (!(stack.getItem() instanceof WrightItem) || WrightItem.parts(other).equals(WrightItem.parts(stack)))));
            helper.assertTrue(told, "No JEI text for " + stack);
        }
        for (JeiTexts.Info info : all) {
            String key = ((TranslatableContents) info.text().getContents()).getKey();
            helper.assertTrue(Language.getInstance().has(key), "No words for " + key);
        }
        helper.succeed();
    }

    /** JEI lists items as the creative tab does, and puts what is not in the tab last, on its own. */
    @GameTest(template = "test_empty")
    public static void theCreativeTabKeepsFamiliesTogether(GameTestHelper helper) {
        CreativeModeTab tab = ModCreativeTabs.WRIGHTS.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), true, helper.getLevel().registryAccess()));
        List<Item> order = tab.getDisplayItems().stream().map(ItemStack::getItem).toList();
        ModItems.ITEMS.getEntries().forEach(entry -> helper.assertTrue(order.contains(entry.get()), entry.getId() + " is not in the creative tab"));
        together(helper, order, List.of(ModItems.CARRY_MODULE.get(), ModItems.FORTUNE_MODULE_1.get(), ModItems.FORTUNE_MODULE_2.get(), ModItems.FORTUNE_MODULE_3.get(),
                ModItems.SILK_TOUCH_MODULE.get(), ModItems.SURVEY_MODULE.get(), ModItems.SOLAR_MODULE.get(), ModItems.FUEL_MODULE.get(), ModItems.KINETIC_MODULE.get(),
                ModItems.FUSION_CORE_MODULE.get(), ModItems.SCANNING_MODULE.get()));
        List<Item> chests = new ArrayList<>();
        ModBlocks.ROLE_CHEST_ITEMS.forEach(chest -> chests.add(chest.get()));
        ModItems.STACK_UPGRADES.forEach(upgrade -> chests.add(upgrade.get()));
        together(helper, order, chests);
        helper.succeed();
    }

    private static void together(GameTestHelper helper, List<Item> order, List<Item> family) {
        int from = order.indexOf(family.getFirst());
        helper.assertTrue(from >= 0 && from + family.size() <= order.size() && order.subList(from, from + family.size()).equals(family),
                "Not side by side in the creative tab: " + family);
    }
}
