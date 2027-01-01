package com.wrights.job;

import com.wrights.WrightsMod;
import com.wrights.drone.Wrightports;
import com.wrights.gametest.GameTest;
import com.wrights.gametest.GameTestHolder;
import com.wrights.gametest.PrefixGameTestTemplate;
import com.wrights.item.ModItems;
import com.wrights.platform.OlderWorn;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;

/** A wrightport worn in a world of Minecraft 1.21.1 is still worn when the world is opened in this version. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsOlderWorn {
    private static final int SAVED_BY = 3955;

    private WrightsGameTestsOlderWorn() {
    }

    // As Curios 9.5.1 saved one slot with one item in it.
    private static String slot(String name, String item) {
        return "{Identifier:\"" + name + "\",StacksHandler:{SavedBaseSize:1,RenderToggle:1b,Visible:1b,HasCosmetic:0b,DropRule:\"DEFAULT\","
                + "Renders:{Size:1,Renders:[{Render:0b,Slot:0}]},ActiveStates:{Size:1,ActiveStates:[{Slot:0,ActiveState:1b}]},"
                + "Stacks:{Size:1,Items:[{Slot:0,count:1," + item + "}]},Cosmetics:{Size:1,Items:[]}}}";
    }

    @GameTest(template = "test_empty")
    public static void whatWasWornInAnOlderVersionIsStillWorn(GameTestHelper helper) throws Exception {
        var port = ModItems.PERSONAL_WRIGHTPORT.get();
        String id = BuiltInRegistries.ITEM.getKey(port).toString();
        // The port first: Curios would put what comes after in its place.
        CompoundTag saved = TagParser.parseCompoundFully("{Curios:["
                + slot(Wrightports.SLOT, "id:\"" + id + "\",components:{\"minecraft:custom_name\":'{\"text\":\"Old friend\"}'}") + ","
                + slot("no_such_slot", "id:\"minecraft:diamond\"") + "]}");
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        ICuriosItemHandler worn = CuriosApi.getCuriosInventory(player).orElseThrow();
        worn.readTag(saved);
        helper.assertTrue(worn.getCurios().containsKey("StacksHandler"), "Curios reads its old way itself now: OlderWorn can go");

        OlderWorn.read(worn, saved, SAVED_BY);
        // What Curios does when a player has come in: what has no slot any more is given to the player.
        worn.loadDatapacks();
        worn.handleInvalidStacks();
        ItemStack kept = Wrightports.worn(player);
        helper.assertTrue(kept.is(port) && kept.getHoverName().getString().equals("Old friend"), "The port worn is " + kept + ", " + kept.getHoverName().getString());
        var place = worn.getStacksHandler(Wrightports.SLOT).orElseThrow();
        helper.assertTrue(place.getStacks().getStackInSlot(0) == kept && place.getSlots() == 1, "It is not in its own slot, which has " + place.getSlots() + " places");
        helper.assertTrue(!place.getRenders().getFirst() && place.getActiveStates().getFirst(), "It was hidden and is shown now");
        helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 1 && player.getInventory().countItem(port) == 0,
                "The player was given " + player.getInventory().countItem(Items.DIAMOND) + " of 1 from the slot that is gone");
        helper.succeed();
    }
}
