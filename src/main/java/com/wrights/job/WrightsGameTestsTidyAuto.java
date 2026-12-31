package com.wrights.job;

import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.StorageNets;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.tidy.TidyBook;
import com.wrights.tidy.TidyPort;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyRules.Place;
import com.wrights.tidy.WrightsGameTestsTidyRush;

/** Tidying and filling by itself while the game runs, with no window open and nobody pressing anything. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsTidyAuto {
    private static final BlockPos CHEST = new BlockPos(2, 1, 0);
    private static final int PORT = 35;
    /** Longer than it waits between two times, and than the flights take. */
    private static final int SOON = 400;

    private WrightsGameTestsTidyAuto() {
    }

    private static TidyRules auto() {
        TidyRules rules = TidyRules.first(java.util.Collections.nCopies(TidyRules.PLACES, ItemStack.EMPTY));
        return rules.with(TidyRules.Switch.AUTO_TIDY, true).with(TidyRules.Switch.AUTO_FILL, true);
    }

    private static Place torches() {
        return Place.keep(new ItemStack(Items.TORCH), 64);
    }

    private static void equip(ServerPlayer player) {
        player.getInventory().clearContent();
        Players.select(player.getInventory(), 0);
        player.getInventory().setItem(PORT, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
        WrightsGameTestsTidyRush.wear(player, 5, 1);
    }

    /** The game ticks a player for each tick of their connection, which a guest in a test does not have. */
    private static void after(GameTestHelper helper, WrightsGameTestsSpectator.Guest guest, int ticks, Consumer<ServerPlayer> check) {
        boolean[] over = new boolean[1];
        helper.onEachTick(() -> {
            if (!over[0]) {
                guest.player().doTick();
            }
        });
        helper.runAfterDelay(ticks, () -> {
            over[0] = true;
            try {
                check.accept(guest.player());
            } finally {
                guest.leave();
            }
            helper.succeed();
        });
    }

    private static void bind(GameTestHelper helper, ServerPlayer player) {
        GlobalPos at = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CHEST));
        BlueprintSessions.get(player).setSupply(at.pos(), at.dimension());
        SchematicLibrary.get(player.level().getServer()).setSupply(player.getUUID(), at);
        StorageNets.playerChestBound(player, at);
    }

    private static void has(GameTestHelper helper, ServerPlayer player, int slot, int torches) {
        ItemStack there = player.getInventory().getItem(slot);
        helper.assertTrue(torches == 0 ? there.isEmpty() : there.is(Items.TORCH) && there.getCount() == torches, "Place " + slot + " has " + there + ", not " + torches + " torches");
    }

    private static void works(GameTestHelper helper, GameType mode, boolean again) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, mode);
        WrightsGameTestsStorage.researched(helper, guest.player());
        equip(guest.player());
        Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 64));
        bind(helper, guest.player());
        guest.player().getInventory().setItem(20, new ItemStack(Items.GRAVEL, 8));
        TidyBook.get(guest.player().level().getServer()).put(guest.player().getUUID(), auto().with(12, torches()));
        if (again) {
            var profile = guest.player().getGameProfile();
            guest.leave();
            guest = WrightsGameTestsSpectator.Guest.join(helper, profile);
        }
        after(helper, guest, SOON, player -> {
            has(helper, player, 12, 64);
            helper.assertTrue(chest.countItem(Items.GRAVEL) == 8 && chest.countItem(Items.TORCH) == 0 && player.getInventory().getItem(20).isEmpty(), "The gravel was not put away");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void itWorksWithNoWindowOpen(GameTestHelper helper) {
        works(helper, GameType.SURVIVAL, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void itWorksInCreative(GameTestHelper helper) {
        works(helper, GameType.CREATIVE, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void itWorksAfterThePlayerComesBack(GameTestHelper helper) {
        works(helper, GameType.SURVIVAL, true);
    }

    /** The storage had none at first. The player puts some in, and nothing they carry changes. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void itFillsSoonAfterTheStorageGetsSome(GameTestHelper helper) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        WrightsGameTestsStorage.researched(helper, guest.player());
        equip(guest.player());
        Container chest = WrightsGameTestsDigital.tagged(helper, guest.player(), CHEST, ChestRole.STORAGE, null);
        TidyBook.get(guest.player().level().getServer()).put(guest.player().getUUID(), auto().with(12, torches()));
        helper.runAfterDelay(SOON, () -> chest.setItem(0, new ItemStack(Items.TORCH, 64)));
        after(helper, guest, SOON * 2, player -> has(helper, player, 12, 64));
    }

    /** What is in the hand is what gets used up. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void theStackInTheHandIsFilledUp(GameTestHelper helper) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        WrightsGameTestsStorage.researched(helper, guest.player());
        equip(guest.player());
        Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 64));
        bind(helper, guest.player());
        guest.player().getInventory().setItem(0, new ItemStack(Items.TORCH, 10));
        TidyBook.get(guest.player().level().getServer()).put(guest.player().getUUID(), auto().with(0, torches()));
        after(helper, guest, SOON, player -> {
            has(helper, player, 0, 64);
            helper.assertTrue(chest.countItem(Items.TORCH) == 10, "The chest has " + chest.countItem(Items.TORCH));
        });
    }

    /** With the last one used up, the empty hand gets more. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void theEmptyHandGetsItsItemAgain(GameTestHelper helper) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        WrightsGameTestsStorage.researched(helper, guest.player());
        equip(guest.player());
        WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 64));
        bind(helper, guest.player());
        TidyBook.get(guest.player().level().getServer()).put(guest.player().getUUID(), auto().with(0, torches()));
        after(helper, guest, SOON, player -> has(helper, player, 0, 64));
    }

    /** Nothing is taken out of the hand: not another item, not what is too many, and not in a free place. */
    @GameTest(template = "test_empty")
    public static void nothingIsTakenOutOfTheHand(GameTestHelper helper) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        try {
            ServerPlayer player = guest.player();
            WrightsGameTestsStorage.researched(helper, player);
            equip(player);
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 64));
            bind(helper, player);
            var book = TidyBook.get(player.level().getServer());
            Place[] places = {torches(), Place.keep(new ItemStack(Items.DIRT), 4), Place.FREE};
            for (Place place : places) {
                player.getInventory().setItem(0, new ItemStack(Items.DIRT, 30));
                book.put(player.getUUID(), auto().with(0, place));
                helper.assertTrue(!TidyPort.auto(player), "Something moved with " + place);
                WrightsGameTestsTidyRush.run(player, auto().with(0, place));
                helper.assertTrue(player.getInventory().getItem(0).is(Items.DIRT) && player.getInventory().getItem(0).getCount() == 30 && chest.countItem(Items.DIRT) == 0, "Taken out of the hand with " + place);
            }
        } finally {
            guest.leave();
        }
        helper.succeed();
    }

    /** Each of the two does its own part and nothing of the other's. */
    @GameTest(template = "test_empty")
    public static void eachSwitchWorksAlone(GameTestHelper helper) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        try {
            ServerPlayer player = guest.player();
            WrightsGameTestsStorage.researched(helper, player);
            equip(player);
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 64));
            bind(helper, player);
            var bag = player.getInventory();
            var book = TidyBook.get(player.level().getServer());
            TidyRules both = auto().with(12, torches()).with(13, torches());
            bag.setItem(13, new ItemStack(Items.DIRT, 5));
            bag.setItem(20, new ItemStack(Items.GRAVEL, 8));
            book.put(player.getUUID(), both.with(TidyRules.Switch.AUTO_TIDY, false).with(TidyRules.Switch.AUTO_FILL, false));
            helper.assertTrue(!TidyPort.auto(player), "With both off");
            book.put(player.getUUID(), both.with(TidyRules.Switch.AUTO_TIDY, false));
            helper.assertTrue(TidyPort.auto(player), "Auto fill did nothing");
            WrightsGameTestsTidyRush.land(player);
            has(helper, player, 12, 64);
            helper.assertTrue(bag.getItem(13).getCount() == 5 && bag.getItem(20).getCount() == 8 && chest.isEmpty(), "Auto fill sent something away");
            helper.assertTrue(!TidyPort.auto(player), "Auto fill has nothing left to do");
            chest.setItem(0, new ItemStack(Items.TORCH, 64));
            bag.setItem(12, ItemStack.EMPTY);
            book.put(player.getUUID(), both.with(TidyRules.Switch.AUTO_FILL, false));
            helper.assertTrue(TidyPort.auto(player), "Auto tidy did nothing");
            WrightsGameTestsTidyRush.land(player);
            helper.assertTrue(bag.getItem(12).isEmpty() && bag.getItem(13).isEmpty() && bag.getItem(20).isEmpty() && chest.countItem(Items.TORCH) == 64
                    && chest.countItem(Items.DIRT) == 5 && chest.countItem(Items.GRAVEL) == 8, "Auto tidy did not only send away");
            helper.assertTrue(!TidyPort.auto(player), "Auto tidy has nothing left to do");
        } finally {
            guest.leave();
        }
        helper.succeed();
    }
}
