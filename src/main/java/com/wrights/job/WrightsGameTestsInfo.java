package com.wrights.job;

import java.util.ArrayList;
import java.util.List;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.compat.jei.JeiTexts;
import com.wrights.compat.jei.WrightBuilds;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModCreativeTabs;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.recipe.AssemblerRecipe;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What JEI shows of the mod's items: a text or an assembler's page for each, and the order they stand in. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsInfo {
    private WrightsGameTestsInfo() {
    }

    @GameTest(template = "test_empty")
    public static void everyShownItemHasAnInfoTextOrAnAssemblerPage(GameTestHelper helper) {
        List<ItemStack> shown = new ArrayList<>();
        ModItems.ITEMS.getEntries().forEach(entry -> shown.add(entry.get().getDefaultInstance()));
        for (int tier = WrightTier.RANGER; tier <= WrightTier.APEX; tier++) {
            shown.add(WrightItem.tierStack(tier));
        }
        List<JeiTexts.Info> all = JeiTexts.all(helper.getLevel());
        for (ItemStack stack : shown) {
            boolean told = all.stream().anyMatch(info -> info.items().stream().anyMatch(other -> other.is(stack.getItem())));
            boolean page = java.util.stream.Stream.concat(WrightBuilds.of(AssemblerRecipe.Maker.ADVANCED).stream(), AssemblerRecipe.all(helper.getLevel()).stream())
                    .anyMatch(recipe -> ItemStack.isSameItemSameComponents(recipe.makes(), stack));
            helper.assertTrue(told || page, "No JEI text or page for " + stack);
            // JEI would open the text first and hide the assembler behind it.
            helper.assertTrue(!told || !JeiTexts.onlyAssembled(stack, helper.getLevel()), "A JEI text hides the assembler's page of " + stack);
        }
        for (JeiTexts.Info info : all) {
            String key = ((TranslatableContents) info.text().getContents()).getKey();
            helper.assertTrue(Language.getInstance().has(key), "No words for " + key);
        }
        helper.succeed();
    }

    /** Each assembler's JEI page has the wrights it builds, with what the bench itself asks for. */
    @GameTest(template = "test_empty")
    public static void theAssemblerPagesShowTheWrightsTheyBuild(GameTestHelper helper) {
        for (AssemblerRecipe.Maker maker : AssemblerRecipe.Maker.values()) {
            List<AssemblerRecipe> builds = WrightBuilds.of(maker);
            int top = maker == AssemblerRecipe.Maker.BASIC ? AssemblyPlan.BASIC_TOP : WrightTier.APEX;
            helper.assertTrue(builds.stream().map(AssemblerRecipe::tier).toList().equals(java.util.stream.IntStream.rangeClosed(WrightTier.SCOUT, top).boxed().toList()),
                    "The page of " + maker + " has other tiers than it builds");
            for (AssemblerRecipe build : builds) {
                int tier = build.tier();
                helper.assertTrue(WrightItem.parts(build.makes()).equals(new Loadout(tier, tier, tier, tier)), "Tier " + tier + " shows another wright");
                List<ItemStack> wrights = build.takes().stream().filter(each -> each.getItem() instanceof WrightItem).toList();
                helper.assertTrue(tier == WrightTier.SCOUT ? wrights.isEmpty()
                        : wrights.size() == 1 && wrights.getFirst().getCount() == 1 && WrightItem.parts(wrights.getFirst()).equals(new Loadout(tier - 1, tier - 1, tier - 1, tier - 1)),
                        "Tier " + tier + " is made from the wrong wright");
                for (PartSlot slot : PartSlot.values()) {
                    int count = build.needs().getOrDefault(slot.item(tier), 0);
                    helper.assertTrue(count == slot.perWright(), "Tier " + tier + " takes " + count + " of " + slot);
                }
                helper.assertTrue(build.takes().size() == PartSlot.values().length + wrights.size(), "Tier " + tier + " takes something else too");
            }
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
