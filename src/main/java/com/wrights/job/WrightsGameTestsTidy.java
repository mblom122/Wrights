package com.wrights.job;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

import com.wrights.WrightsMod;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.drone.PersonalHangars;
import com.wrights.drone.WrightportPlaces;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.StorageNets;
import com.wrights.network.TidyPayloads;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.tidy.InventoryTidy;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.TidyBook;
import com.wrights.tidy.TidyPort;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyRules.Mode;
import com.wrights.tidy.TidyRules.Place;
import com.wrights.tidy.TidyWait;
import com.wrights.tidy.WrightsGameTestsTidyRush;

/** The Tidy page of the Personal Wrightport: every item is counted before and after, in chests and in digital storage. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsTidy {
    private static final BlockPos CHEST = new BlockPos(2, 1, 0);
    private static final BlockPos SECOND = new BlockPos(2, 1, 1);
    private static final BlockPos THIRD = new BlockPos(1, 1, 0);
    private static final BlockPos FOURTH = new BlockPos(0, 1, 0);
    private static final int PORT = 35;
    private static final int JOIN_TICKS = 60;

    private WrightsGameTestsTidy() {
    }

    private interface Check {
        void run(WrightsGameTestsSpectator.Guest guest);
    }

    /** Somebody really on the server, with a Personal Wrightport in the last place of the inventory. */
    private static WrightsGameTestsSpectator.Guest guest(GameTestHelper helper) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        WrightsGameTestsStorage.researched(helper, guest.player());
        guest.player().getInventory().clearContent();
        Players.select(guest.player().getInventory(), 0);
        guest.player().getInventory().setItem(PORT, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
        return guest;
    }

    private static void with(GameTestHelper helper, Check check) {
        var guest = guest(helper);
        try {
            check.run(guest);
        } finally {
            guest.leave();
        }
        helper.succeed();
    }

    /** Once the digital storage has joined up. Passes at once when there is none in the game. */
    private static void digital(GameTestHelper helper, boolean room, java.util.function.BiConsumer<ServerPlayer, DigitalLink> check) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var guest = guest(helper);
        DigitalLink link = WrightsGameTestsDigital.network(helper, guest.player(), room);
        helper.runAfterDelay(JOIN_TICKS, () -> {
            try {
                check.accept(guest.player(), link);
            } finally {
                guest.leave();
            }
            helper.succeed();
        });
    }

    private static void bind(GameTestHelper helper, ServerPlayer player, BlockPos relative) {
        GlobalPos at = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
        BlueprintSessions.get(player).setSupply(at.pos(), at.dimension());
        SchematicLibrary.get(player.level().getServer()).setSupply(player.getUUID(), at);
        StorageNets.playerChestBound(player, at);
    }

    private static Container tagged(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, ChestFilter filter, ItemStack... stacks) {
        return WrightsGameTestsDigital.tagged(helper, owner, relative, role, filter, stacks);
    }

    private static TidyRules free() {
        TidyRules rules = TidyRules.first(new java.util.ArrayList<>(java.util.Collections.nCopies(TidyRules.PLACES, ItemStack.EMPTY)));
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            rules = rules.with(slot, Place.FREE);
        }
        return rules;
    }

    private static ItemStack named(Item item, int count, String name) {
        ItemStack stack = new ItemStack(item, count);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    private static int has(ServerPlayer player, Item item) {
        return player.getInventory().countItem(item);
    }

    private static void same(GameTestHelper helper, String what, long is, long should) {
        helper.assertTrue(is == should, what + ": " + is + ", not " + should);
    }

    private static void lies(GameTestHelper helper, ServerPlayer player, int slot, ItemStack should) {
        ItemStack there = player.getInventory().getItem(slot);
        helper.assertTrue(ItemStack.matches(there, should), "Place " + slot + " has " + there + ", not " + should);
    }

    /** What a player may carry, with a place of each kind. The storage has 40 coal, 10 iron and 5 iron with a name. */
    private static TidyRules fill(ServerPlayer player) {
        var bag = player.getInventory();
        bag.setItem(0, new ItemStack(Items.DIRT, 5));
        bag.setItem(1, new ItemStack(Items.TORCH, 50));
        bag.setItem(9, new ItemStack(Items.COBBLESTONE, 64));
        bag.setItem(10, new ItemStack(Items.COBBLESTONE, 10));
        bag.setItem(12, new ItemStack(Items.DIRT, 7));
        ItemStack used = new ItemStack(Items.IRON_PICKAXE);
        used.setDamageValue(20);
        bag.setItem(13, used);
        bag.setItem(14, new ItemStack(ModItems.CONTROLLER.get()));
        bag.setItem(16, new ItemStack(Items.GRAVEL, 3));
        bag.setItem(18, named(Items.GLASS, 6, "Window"));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COBBLESTONE, 9));
        return free().with(1, Place.keep(new ItemStack(Items.TORCH), 32)).with(11, Place.keep(named(Items.IRON_INGOT, 1, "Mine"), 8)).with(12, Place.LOCKED)
                .with(15, Place.keep(new ItemStack(Items.COAL), 16)).with(16, Place.keep(new ItemStack(Items.COAL), 4));
    }

    private static List<ItemStack> stock() {
        return List.of(new ItemStack(Items.COAL, 40), new ItemStack(Items.IRON_INGOT, 10), named(Items.IRON_INGOT, 5, "Mine"));
    }

    private static final List<Item> KINDS = List.of(Items.DIRT, Items.TORCH, Items.COBBLESTONE, Items.IRON_PICKAXE, Items.GRAVEL, Items.GLASS, Items.LEATHER_BOOTS, Items.COAL, Items.IRON_INGOT);

    private static Map<Item, Long> all(ServerPlayer player, java.util.function.ToLongFunction<Item> stored) {
        Map<Item, Long> all = new LinkedHashMap<>();
        KINDS.forEach(item -> all.put(item, has(player, item) + stored.applyAsLong(item)));
        return all;
    }

    /**
     * The same in every kind of storage. The steps are done in order, for digital storage some ticks apart: Applied Energistics counts
     * its items once a tick, so what it says in the tick of a move is from before the move.
     */
    private static List<Runnable> tidied(GameTestHelper helper, ServerPlayer player, java.util.function.ToLongFunction<Item> stored) {
        TidyRules[] rules = new TidyRules[1];
        Map<Item, Long> before = new LinkedHashMap<>();
        return List.of(() -> {
            rules[0] = fill(player);
            before.putAll(all(player, stored));
            Result result = WrightsGameTestsTidyRush.run(player, rules[0]);
            lies(helper, player, 0, new ItemStack(Items.DIRT, 5));
            lies(helper, player, 1, new ItemStack(Items.TORCH, 32));
            lies(helper, player, 9, ItemStack.EMPTY);
            lies(helper, player, 10, ItemStack.EMPTY);
            lies(helper, player, 11, named(Items.IRON_INGOT, 5, "Mine"));
            lies(helper, player, 12, new ItemStack(Items.DIRT, 7));
            helper.assertTrue(player.getInventory().getItem(13).is(Items.IRON_PICKAXE) && player.getInventory().getItem(14).is(ModItems.CONTROLLER.get())
                    && player.getInventory().getItem(PORT).is(ModItems.PERSONAL_WRIGHTPORT.get()), "A tool or the port was sent away");
            lies(helper, player, 15, new ItemStack(Items.COAL, 16));
            lies(helper, player, 16, new ItemStack(Items.COAL, 4));
            lies(helper, player, 18, ItemStack.EMPTY);
            helper.assertTrue(player.getItemBySlot(EquipmentSlot.FEET).is(Items.LEATHER_BOOTS) && player.getOffhandItem().getCount() == 9, "Armour or the off hand was touched");
            same(helper, "stored", result.stored(), 18 + 74 + 3 + 6);
            same(helper, "fetched", result.fetched(), 5 + 16 + 4);
            helper.assertTrue(result.trouble() == Trouble.SHORT && ItemStack.isSameItemSameComponents(result.about(), named(Items.IRON_INGOT, 1, "Mine")), "The missing iron is not told of: " + result);
        }, () -> {
            counted(helper, "The first time", before, all(player, stored));
            // Once more changes nothing.
            Result again = WrightsGameTestsTidyRush.run(player, rules[0]);
            same(helper, "moved the second time", again.stored() + again.fetched(), 0);
        }, () -> {
            counted(helper, "The second time", before, all(player, stored));
            // The plain tool goes when the player says so. The controller and the port never do.
            WrightsGameTestsTidyRush.run(player, rules[0].with(TidyRules.Switch.TOOLS, false));
            helper.assertTrue(player.getInventory().getItem(13).isEmpty() && player.getInventory().getItem(14).is(ModItems.CONTROLLER.get())
                    && player.getInventory().getItem(PORT).is(ModItems.PERSONAL_WRIGHTPORT.get()), "The pickaxe stayed, or the controller or the port went");
        }, () -> counted(helper, "With the pickaxe", before, all(player, stored)));
    }

    private static void counted(GameTestHelper helper, String when, Map<Item, Long> before, Map<Item, Long> now) {
        helper.assertTrue(before.equals(now), when + " items were lost or doubled: " + before + " became " + now);
    }

    /** Runs the steps some ticks apart, once the digital storage has joined up. Passes at once when there is none in the game. */
    private static void digitalSteps(GameTestHelper helper, java.util.function.BiFunction<ServerPlayer, DigitalLink, List<Runnable>> plan) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var guest = guest(helper);
        DigitalLink link = WrightsGameTestsDigital.network(helper, guest.player(), true);
        List<Runnable> steps = plan.apply(guest.player(), link);
        for (int i = 0; i < steps.size(); i++) {
            int step = i;
            helper.runAfterDelay(JOIN_TICKS + 5L * i, () -> {
                boolean fine = false;
                try {
                    steps.get(step).run();
                    fine = true;
                } finally {
                    if (!fine || step == steps.size() - 1) {
                        guest.leave();
                    }
                }
                if (step == steps.size() - 1) {
                    helper.succeed();
                }
            });
        }
    }

    @GameTest(template = "test_empty")
    public static void theInventoryIsTidiedIntoTheBoundChest(GameTestHelper helper) {
        with(helper, guest -> {
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, stock().toArray(ItemStack[]::new));
            bind(helper, guest.player(), CHEST);
            tidied(helper, guest.player(), chest::countItem).forEach(Runnable::run);
        });
    }

    @GameTest(template = "test_empty")
    public static void theInventoryIsTidiedIntoABoundDumpChest(GameTestHelper helper) {
        with(helper, guest -> {
            Container chest = tagged(helper, guest.player(), CHEST, ChestRole.DUMP, null, stock().toArray(ItemStack[]::new));
            bind(helper, guest.player(), CHEST);
            tidied(helper, guest.player(), chest::countItem).forEach(Runnable::run);
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void theInventoryIsTidiedIntoDigitalStorage(GameTestHelper helper) {
        digitalSteps(helper, (player, link) -> {
            List<Runnable> steps = new java.util.ArrayList<>();
            steps.add(() -> {
                for (ItemStack stack : stock()) {
                    same(helper, "put in", DigitalNetworks.insert(player, Players.level(player), link, stack), stack.getCount());
                }
                long walks = DigitalNetworks.walks(link);
                player.getInventory().setItem(10, new ItemStack(Items.COAL, 3));
                WrightsGameTestsTidyRush.run(player, free().with(9, Place.keep(new ItemStack(Items.COAL), 1)));
                same(helper, "times the whole storage was read", DigitalNetworks.walks(link) - walks, 0);
            });
            steps.add(() -> {
                same(helper, "coal in the storage", WrightsGameTestsDigital.held(helper, link, Items.COAL), 42);
                same(helper, "taken out", DigitalNetworks.extractExact(player, Players.level(player), link, new ItemStack(Items.COAL), 2), 2);
                player.getInventory().setItem(9, ItemStack.EMPTY);
            });
            steps.addAll(tidied(helper, player, item -> WrightsGameTestsDigital.held(helper, link, item)));
            return steps;
        });
    }

    /** With room for only a part, that part goes and the rest comes back to its place. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aNearlyFullDigitalStorageTakesOnlyWhatItHasRoomFor(GameTestHelper helper) {
        digitalSteps(helper, (player, link) -> {
            long[] full = new long[1];
            return List.of(() -> {
                // More than the small storage holds, then four out again.
                full[0] = DigitalNetworks.insert(player, Players.level(player), link, new ItemStack(Items.DIRT, 100_000));
                helper.assertTrue(full[0] > 100 && full[0] < 100_000, "The storage is not full: " + full[0]);
                same(helper, "taken out", DigitalNetworks.extractExact(player, Players.level(player), link, new ItemStack(Items.DIRT), 4), 4);
                player.getInventory().setItem(9, new ItemStack(Items.DIRT, 10));
            }, () -> {
                same(helper, "dirt in the storage before", WrightsGameTestsDigital.held(helper, link, Items.DIRT), full[0] - 4);
                Result result = WrightsGameTestsTidyRush.run(player, free());
                helper.assertTrue(result.stored() == 4 && result.trouble() == Trouble.FULL && result.about().is(Items.DIRT), "A part of the stack: " + result);
                lies(helper, player, 9, new ItemStack(Items.DIRT, 6));
            }, () -> {
                same(helper, "dirt in the storage", WrightsGameTestsDigital.held(helper, link, Items.DIRT), full[0]);
                // Fetching more than there is gives what there is, once.
                same(helper, "taken out", DigitalNetworks.extractExact(player, Players.level(player), link, new ItemStack(Items.DIRT), (int) full[0] - 5), full[0] - 5);
                Result result = WrightsGameTestsTidyRush.run(player, free().with(9, Place.keep(new ItemStack(Items.DIRT), 64)));
                helper.assertTrue(result.fetched() == 5 && result.trouble() == Trouble.SHORT, "Too few: " + result);
                lies(helper, player, 9, new ItemStack(Items.DIRT, 11));
            }, () -> same(helper, "dirt left in the storage", WrightsGameTestsDigital.held(helper, link, Items.DIRT), 0));
        });
    }

    /** The rules of the chests decide, as for what a wright brings. Nothing is taken out of a dump or a request chest. */
    @GameTest(template = "test_empty")
    public static void theChestsRulesDecideWhereThingsGo(GameTestHelper helper) {
        with(helper, guest -> {
            ServerPlayer player = guest.player();
            ResourceLocation cobble = ResourceLocation.parse("minecraft:cobblestone");
            Container any = tagged(helper, player, CHEST, ChestRole.STORAGE, null);
            Container stone = tagged(helper, player, SECOND, ChestRole.STORAGE, ChestFilter.pick(List.of(cobble), List.of()));
            Container asked = tagged(helper, player, THIRD, ChestRole.REQUEST, ChestFilter.request(Map.of(cobble, 4)), new ItemStack(Items.COAL, 9));
            Container dump = tagged(helper, player, FOURTH, ChestRole.DUMP, null, new ItemStack(Items.COAL, 9));
            var bag = player.getInventory();
            bag.setItem(9, new ItemStack(Items.COBBLESTONE, 30));
            bag.setItem(10, new ItemStack(Items.DIRT, 7));
            Result result = WrightsGameTestsTidyRush.run(player, free().with(11, Place.keep(new ItemStack(Items.COAL), 5)));
            same(helper, "cobblestone asked for", asked.countItem(Items.COBBLESTONE), 4);
            same(helper, "cobblestone in its chest", stone.countItem(Items.COBBLESTONE), 26);
            same(helper, "dirt", any.countItem(Items.DIRT), 7);
            helper.assertTrue(dump.countItem(Items.COAL) == 9 && asked.countItem(Items.COAL) == 9 && bag.getItem(11).isEmpty() && result.trouble() == Trouble.SHORT,
                    "Coal was taken out of a dump or a request chest: " + result);
            // The highest priority comes first.
            helper.assertTrue(StorageNets.setPriority(player, Players.level(player), helper.absolutePos(CHEST), 9, false).ok(), "priority");
            bag.setItem(9, new ItemStack(Items.COBBLESTONE, 5));
            WrightsGameTestsTidyRush.run(player, free());
            same(helper, "cobblestone by priority", any.countItem(Items.COBBLESTONE), 5);
        });
    }

    /** What the player carries fills a kept place before the storage does. */
    @GameTest(template = "test_empty")
    public static void aKeptPlaceIsFilledFromTheInventoryFirst(GameTestHelper helper) {
        with(helper, guest -> {
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 64));
            bind(helper, guest.player(), CHEST);
            var bag = guest.player().getInventory();
            bag.setItem(1, new ItemStack(Items.TORCH, 10));
            bag.setItem(20, new ItemStack(Items.TORCH, 30));
            bag.setItem(21, new ItemStack(Items.TORCH, 6));
            Result result = WrightsGameTestsTidyRush.run(guest.player(), free().with(1, Place.keep(new ItemStack(Items.TORCH), 64)).with(21, Place.LOCKED));
            lies(helper, guest.player(), 1, new ItemStack(Items.TORCH, 64));
            lies(helper, guest.player(), 20, ItemStack.EMPTY);
            lies(helper, guest.player(), 21, new ItemStack(Items.TORCH, 6));
            helper.assertTrue(result.stored() == 0 && result.fetched() == 24 && chest.countItem(Items.TORCH) == 40, "Carried back and forth: " + result);
        });
    }

    @GameTest(template = "test_empty")
    public static void onlyTheChosenPartIsTidied(GameTestHelper helper) {
        with(helper, guest -> {
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST);
            bind(helper, guest.player(), CHEST);
            var bag = guest.player().getInventory();
            bag.setItem(3, new ItemStack(Items.DIRT, 8));
            bag.setItem(20, new ItemStack(Items.GRAVEL, 8));
            TidyRules rules = free();
            WrightsGameTestsTidyRush.run(guest.player(), rules.with(TidyRules.Switch.INVENTORY, false).with(TidyRules.Switch.HOTBAR, false));
            helper.assertTrue(chest.isEmpty(), "Something went with both parts off");
            WrightsGameTestsTidyRush.run(guest.player(), rules.with(TidyRules.Switch.HOTBAR, false));
            helper.assertTrue(chest.countItem(Items.GRAVEL) == 8 && chest.countItem(Items.DIRT) == 0, "Not only the inventory");
            WrightsGameTestsTidyRush.run(guest.player(), rules.with(TidyRules.Switch.INVENTORY, false));
            same(helper, "dirt", chest.countItem(Items.DIRT), 8);
        });
    }

    // ------------------------------------------------------------------ what can be in the way

    /** Nothing moves, and the reason is told. */
    private static void stands(GameTestHelper helper, ServerPlayer player, Trouble why) {
        player.getInventory().setItem(9, new ItemStack(Items.COBBLESTONE, 33));
        player.getInventory().setItem(1, new ItemStack(Items.COBBLESTONE, 2));
        Result result = WrightsGameTestsTidyRush.run(player, free().with(1, Place.keep(new ItemStack(Items.COBBLESTONE), 5)).with(2, Place.keep(new ItemStack(Items.COAL), 5)));
        same(helper, "moved with " + why, result.stored() + result.fetched(), 0);
        same(helper, "cobblestone with " + why, has(player, Items.COBBLESTONE), 35);
        helper.assertTrue(result.trouble() == why, "The reason is " + result.trouble() + ", not " + why);
    }

    @GameTest(template = "test_empty")
    public static void withoutAStorageThatWorksNothingMoves(GameTestHelper helper) {
        with(helper, guest -> {
            ServerPlayer player = guest.player();
            stands(helper, player, Trouble.NO_STORAGE);
            helper.setBlock(CHEST, Blocks.CHEST);
            bind(helper, player, CHEST);
            helper.setBlock(CHEST.above(), Blocks.STONE);
            stands(helper, player, Trouble.CHEST_SHUT);
            helper.setBlock(CHEST.above(), Blocks.AIR);
            helper.setBlock(CHEST, Blocks.AIR);
            stands(helper, player, Trouble.CHEST_GONE);
            GlobalPos far = GlobalPos.of(player.level().dimension(), helper.absolutePos(CHEST).offset(100_000, 0, 0));
            BlueprintSessions.get(player).setSupply(far.pos(), far.dimension());
            StorageNets.playerChestBound(player, null);
            stands(helper, player, Trouble.AWAY);
            helper.assertTrue(Players.level(player).getChunkSource().getChunkNow(far.pos().getX() >> 4, far.pos().getZ() >> 4) == null, "The chunk was loaded");
        });
    }

    @GameTest(template = "test_empty")
    public static void aFullChestTakesOnlyWhatItHasRoomFor(GameTestHelper helper) {
        with(helper, guest -> {
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST);
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                chest.setItem(slot, new ItemStack(Items.GRAVEL, 64));
            }
            bind(helper, guest.player(), CHEST);
            stands(helper, guest.player(), Trouble.FULL);
            chest.setItem(4, new ItemStack(Items.DIRT, 60));
            guest.player().getInventory().clearContent();
            guest.player().getInventory().setItem(9, new ItemStack(Items.DIRT, 10));
            // Only this chest: tests beside this one carry with what is known of theirs.
            com.wrights.logistics.StorageIndex.look(guest.player().level().getServer(), com.wrights.logistics.StorageLedger.get(guest.player().level().getServer()), GlobalPos.of(guest.player().level().dimension(), helper.absolutePos(CHEST)));
            Result result = WrightsGameTestsTidyRush.run(guest.player(), free());
            helper.assertTrue(result.stored() == 4 && result.trouble() == Trouble.FULL && result.about().is(Items.DIRT), "A part of the stack: " + result);
            helper.assertTrue(has(guest.player(), Items.DIRT) == 6 && chest.countItem(Items.DIRT) == 64, "Dirt was lost or doubled");
        });
    }

    @GameTest(template = "test_empty")
    public static void aChestThatRefusesAnItemIsTold(GameTestHelper helper) {
        with(helper, guest -> {
            tagged(helper, guest.player(), CHEST, ChestRole.STORAGE, ChestFilter.pick(List.of(ResourceLocation.parse("minecraft:dirt")), List.of()));
            stands(helper, guest.player(), Trouble.REFUSED);
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aDigitalStorageWithoutRoomTakesNothing(GameTestHelper helper) {
        digital(helper, false, (player, link) -> stands(helper, player, Trouble.FULL));
    }

    /** Without power, and when it is gone. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aDigitalStorageThatIsOffTakesNothing(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var guest = guest(helper);
        DigitalLink link = WrightsGameTestsDigital.network(helper, guest.player(), true);
        helper.runAfterDelay(JOIN_TICKS, () -> {
            helper.assertTrue(DigitalNetworks.online(helper.getLevel(), link), "It never came on");
            BlockPos at = link.pos().pos();
            helper.getLevel().setBlockAndUpdate(link.kind() == DigitalLink.Kind.AE2 ? at.east(2) : at, Blocks.AIR.defaultBlockState());
        });
        helper.runAfterDelay(JOIN_TICKS * 3, () -> {
            try {
                stands(helper, guest.player(), Trouble.OFF);
            } finally {
                guest.leave();
            }
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ the page

    /** The hotbar and what does not stack start locked. The server takes nothing without the open screen. */
    @GameTest(template = "test_empty")
    public static void thePageStartsSafeAndNeedsThePort(GameTestHelper helper) {
        with(helper, guest -> {
            ServerPlayer player = guest.player();
            var bag = player.getInventory();
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST);
            bind(helper, player, CHEST);
            bag.setItem(3, new ItemStack(Items.DIRT, 8));
            bag.setItem(12, new ItemStack(Items.DIAMOND_PICKAXE));
            bag.setItem(20, new ItemStack(Items.GRAVEL, 8));
            WrightsGameTestsTidyRush.wear(player, 5, 1);
            TidyBook book = TidyBook.get(player.level().getServer());
            guest.send(new TidyPayloads.Ask(true));
            guest.send(new TidyPayloads.Set(20, Place.LOCKED));
            guest.send(new TidyPayloads.Turn(TidyRules.Switch.AUTO_TIDY, true));
            guest.send(new TidyPayloads.Now());
            helper.assertTrue(book.of(player.getUUID()) == null && chest.isEmpty(), "It was done without the screen of the port");
            open(player);
            guest.send(new TidyPayloads.Ask(true));
            TidyRules rules = book.of(player.getUUID());
            helper.assertTrue(rules != null && !rules.autoTidy() && !rules.autoFill() && rules.tools(), "It does not start safe");
            for (int slot = 0; slot < TidyRules.PLACES; slot++) {
                boolean locked = slot < TidyRules.HOTBAR || slot == 12 || slot == PORT;
                helper.assertTrue((rules.place(slot).mode() == Mode.LOCKED) == locked, "Place " + slot + " starts " + rules.place(slot).mode());
            }
            guest.send(new TidyPayloads.Set(40, Place.LOCKED));
            guest.send(new TidyPayloads.Set(-1, Place.LOCKED));
            helper.assertTrue(book.of(player.getUUID()).equals(rules), "A place that is not there was set");
            StringBuilder name = new StringBuilder();
            for (int i = 0; i < 900; i++) {
                name.append("ten letters");
            }
            guest.send(new TidyPayloads.Set(21, Place.keep(named(Items.DIRT, 1, name.toString()), 1)));
            helper.assertTrue(book.of(player.getUUID()).equals(rules), "An item with too much data was remembered");
            guest.send(new TidyPayloads.Set(21, Place.keep(new ItemStack(Items.TORCH), 500)));
            same(helper, "kept", book.of(player.getUUID()).place(21).count(), 64);
            guest.send(new TidyPayloads.Now());
            helper.assertTrue(chest.isEmpty() && WrightsGameTestsTidyRush.trips(player) == 1, "It was done without a wright");
            WrightsGameTestsTidyRush.land(player);
            helper.assertTrue(chest.countItem(Items.GRAVEL) == 8 && chest.countItem(Items.DIRT) == 0 && bag.getItem(12).is(Items.DIAMOND_PICKAXE), "Now: " + chest.countItem(Items.GRAVEL));
            // A port that is gone from its place gives nothing more.
            bag.setItem(PORT, ItemStack.EMPTY);
            bag.setItem(20, new ItemStack(Items.GRAVEL, 8));

            guest.send(new TidyPayloads.Set(20, Place.LOCKED));
            helper.assertTrue(book.of(player.getUUID()).place(20).mode() == Mode.FREE, "Set without a port");
        });
    }

    // ------------------------------------------------------------------ another item for a place

    /** A chest with torches, and the rules with torches for the place. */
    private static TidyRules torches(int slot) {
        return free().with(slot, Place.keep(new ItemStack(Items.TORCH), 64));
    }

    /** What lies there goes to the storage first. The rest of the inventory is left alone, and nothing is lost. */
    @GameTest(template = "test_empty")
    public static void anotherItemForAPlaceClearsAndFillsIt(GameTestHelper helper) {
        with(helper, guest -> {
            ServerPlayer player = guest.player();
            var bag = player.getInventory();
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 64), new ItemStack(Items.TORCH, 20));
            bind(helper, player, CHEST);
            bag.setItem(12, new ItemStack(Items.COBBLESTONE, 40));
            bag.setItem(20, new ItemStack(Items.GRAVEL, 8));
            bag.setItem(21, new ItemStack(Items.TORCH, 6));
            TidyBook.get(player.level().getServer()).put(player.getUUID(), free().with(21, Place.LOCKED));
            WrightsGameTestsTidyRush.wear(player, 5, 1);
            open(player);
            guest.send(new TidyPayloads.Set(12, Place.keep(new ItemStack(Items.TORCH), 64)));
            WrightsGameTestsTidyRush.land(player);
            lies(helper, player, 12, new ItemStack(Items.TORCH, 64));
            lies(helper, player, 20, new ItemStack(Items.GRAVEL, 8));
            lies(helper, player, 21, new ItemStack(Items.TORCH, 6));
            helper.assertTrue(chest.countItem(Items.COBBLESTONE) == 40 && chest.countItem(Items.TORCH) == 20, "The chest has " + chest.countItem(Items.COBBLESTONE) + " and " + chest.countItem(Items.TORCH));
            // Another amount of the same item is no other item.
            guest.send(new TidyPayloads.Set(12, Place.keep(new ItemStack(Items.TORCH), 10)));
            helper.assertTrue(WrightsGameTestsTidyRush.trips(player) == 0, "A wright went for another amount");
            lies(helper, player, 12, new ItemStack(Items.TORCH, 64));
            // Back again: the torches go, and the 40 come.
            guest.send(new TidyPayloads.Set(12, Place.keep(new ItemStack(Items.COBBLESTONE), 64)));
            WrightsGameTestsTidyRush.land(player);
            lies(helper, player, 12, new ItemStack(Items.COBBLESTONE, 40));
            same(helper, "torches in the chest", chest.countItem(Items.TORCH), 84);
            // Without the screen of the port nothing is set and nothing moves.
            player.closeContainer();
            guest.send(new TidyPayloads.Set(12, Place.keep(new ItemStack(Items.TORCH), 64)));
            WrightsGameTestsTidyRush.land(player);
            lies(helper, player, 12, new ItemStack(Items.COBBLESTONE, 40));
        });
    }

    /** What finds no room stays, with the reason, and nothing is fetched on top of it. */
    @GameTest(template = "test_empty")
    public static void withoutRoomThePlaceKeepsWhatItHas(GameTestHelper helper) {
        with(helper, guest -> {
            ServerPlayer player = guest.player();
            var bag = player.getInventory();
            bag.setItem(12, new ItemStack(Items.COBBLESTONE, 40));
            Result none = WrightsGameTestsTidyRush.pick(player, torches(12), 12);
            helper.assertTrue(none.stays().equals(List.of(new InventoryTidy.Stay(12, Trouble.NO_STORAGE))), "Without a storage: " + none);
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST);
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                chest.setItem(slot, new ItemStack(Items.TORCH, 64));
            }
            bind(helper, player, CHEST);
            int torches = chest.countItem(Items.TORCH);
            Result full = WrightsGameTestsTidyRush.pick(player, torches(12), 12);
            helper.assertTrue(full.stays().equals(List.of(new InventoryTidy.Stay(12, Trouble.FULL))) && full.stored() + full.fetched() == 0, "Into a full chest: " + full);
            lies(helper, player, 12, new ItemStack(Items.COBBLESTONE, 40));
            // Room for a part: that part goes, and the rest stays.
            chest.setItem(3, new ItemStack(Items.COBBLESTONE, 54));
            Result part = WrightsGameTestsTidyRush.pick(player, torches(12), 12);
            helper.assertTrue(part.stored() == 10 && part.fetched() == 0 && part.trouble() == Trouble.FULL, "Room for ten: " + part);
            lies(helper, player, 12, new ItemStack(Items.COBBLESTONE, 30));
            same(helper, "torches", chest.countItem(Items.TORCH), torches - 64);
            // Room for it all, but none of the new item: the place is free and says so.
            chest.clearContent();
            // A chest that was full is not opened again for some seconds, unless somebody looks at it, as when the player closes it.
            com.wrights.logistics.StorageIndex.look(player.level().getServer(), com.wrights.logistics.StorageLedger.get(player.level().getServer()), GlobalPos.of(player.level().dimension(), helper.absolutePos(CHEST)));
            Result empty = WrightsGameTestsTidyRush.pick(player, torches(12), 12);
            helper.assertTrue(empty.stored() == 30 && empty.stays().equals(List.of(new InventoryTidy.Stay(12, Trouble.SHORT))) && bag.getItem(12).isEmpty(), "None in the storage: " + empty);
        });
    }

    /** A tool goes when the player asks for its place, also from the hand. A port, a wright and the controller never do. */
    @GameTest(template = "test_empty")
    public static void whatThePlayerNeedsIsNotSentAwayForAnotherItem(GameTestHelper helper) {
        with(helper, guest -> {
            ServerPlayer player = guest.player();
            var bag = player.getInventory();
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 64), new ItemStack(Items.TORCH, 64));
            bind(helper, player, CHEST);
            for (int slot : new int[] {PORT, 14}) {
                if (slot == 14) {
                    bag.setItem(slot, new ItemStack(ModItems.CONTROLLER.get()));
                }
                ItemStack there = bag.getItem(slot).copy();
                Result result = WrightsGameTestsTidyRush.pick(player, torches(slot), slot);
                helper.assertTrue(result.stays().equals(List.of(new InventoryTidy.Stay(slot, Trouble.STAYS))) && result.fetched() == 0, "In place " + slot + ": " + result);
                lies(helper, player, slot, there);
            }
            bag.setItem(0, new ItemStack(Items.IRON_PICKAXE));
            bag.setItem(20, new ItemStack(Items.TORCH, 30));
            // The hotbar is off, but the player asked for this place. What they carry loose goes there first.
            Result result = WrightsGameTestsTidyRush.pick(player, torches(0).with(TidyRules.Switch.HOTBAR, false), 0);
            helper.assertTrue(result.stored() == 1 && result.fetched() == 34 && result.trouble() == Trouble.NONE, "From the hand: " + result);
            lies(helper, player, 0, new ItemStack(Items.TORCH, 64));
            lies(helper, player, 20, ItemStack.EMPTY);
            helper.assertTrue(chest.countItem(Items.IRON_PICKAXE) == 1 && chest.countItem(Items.TORCH) == 94, "The chest has " + chest.countItem(Items.TORCH));
        });
    }

    private static void open(ServerPlayer player) {
        PersonalHangars.open(player, new WrightportPlaces.Spot(WrightportPlaces.BAG, PORT));
    }

    /** Off until it is turned on, and never while something the player does could be disturbed. */
    @GameTest(template = "test_empty")
    public static void itTidiesByItselfOnlyWhenNothingIsDisturbed(GameTestHelper helper) {
        with(helper, guest -> {
            ServerPlayer player = guest.player();
            var bag = player.getInventory();
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST);
            bind(helper, player, CHEST);
            bag.setItem(20, new ItemStack(Items.GRAVEL, 8));
            WrightsGameTestsTidyRush.wear(player, 5, 3);
            TidyBook book = TidyBook.get(player.level().getServer());
            helper.assertTrue(!TidyPort.auto(player), "For a player who never opened the page");
            book.put(player.getUUID(), free());
            helper.assertTrue(!TidyPort.auto(player), "Though it is off");
            book.put(player.getUUID(), free().with(TidyRules.Switch.AUTO_TIDY, true));
            player.inventoryMenu.setCarried(new ItemStack(Items.STONE));
            helper.assertTrue(!TidyPort.auto(player), "With an item on the cursor");
            player.inventoryMenu.setCarried(ItemStack.EMPTY);
            open(player);
            helper.assertTrue(!TidyPort.auto(player), "With a screen open");
            player.closeContainer();
            guest.send(new TidyPayloads.Looking(true));
            helper.assertTrue(!TidyPort.auto(player), "With the inventory open");
            guest.send(new TidyPayloads.Looking(false));
            bag.setItem(PORT, ItemStack.EMPTY);
            WrightsGameTestsTidyRush.wear(player, 5, 0);
            helper.assertTrue(!TidyPort.auto(player), "Without a port");
            WrightsGameTestsTidyRush.wear(player, 5, 3);
            bag.setItem(PORT, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
            helper.assertTrue(chest.isEmpty() && WrightsGameTestsTidyRush.trips(player) == 0, "Something moved");
            helper.assertTrue(TidyPort.auto(player), "No wright went");
            WrightsGameTestsTidyRush.land(player);
            helper.assertTrue(chest.countItem(Items.GRAVEL) == 8, "It did not tidy");
            helper.assertTrue(!TidyPort.auto(player), "There was nothing left to do");
            // One wright takes as much as it can, and no other goes with it.
            for (int slot = 9; slot < 29; slot++) {
                bag.setItem(slot, new ItemStack(Items.DIRT, 2));
            }
            helper.assertTrue(TidyPort.auto(player) && !TidyPort.auto(player), "Not one wright went");
            same(helper, "wrights", WrightsGameTestsTidyRush.trips(player), 1);
            same(helper, "dirt with the wright", WrightsGameTestsTidyRush.held(player, Items.DIRT), 40);
            WrightsGameTestsTidyRush.land(player);
            same(helper, "dirt in the chest", chest.countItem(Items.DIRT), 40);
        });
    }

    /** Kept with the player: still there when they come back, and after a restart. */
    @GameTest(template = "test_empty")
    public static void theChoicesAreSavedAndSent(GameTestHelper helper) {
        with(helper, guest -> {
            ServerPlayer player = guest.player();
            var registries = player.registryAccess();
            TidyRules rules = free().with(3, Place.LOCKED).with(20, Place.keep(named(Items.IRON_INGOT, 1, "Mine"), 17)).with(TidyRules.Switch.AUTO_TIDY, true)
                    .with(TidyRules.Switch.TOOLS, false).with(TidyRules.Switch.HOTBAR, false);
            TidyBook book = new TidyBook();
            book.put(player.getUUID(), rules);
            alike(helper, rules, TidyBook.load(book.save(new CompoundTag(), registries), registries).of(player.getUUID()));
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries, ConnectionType.NEOFORGE);
            var state = new TidyPayloads.State(java.util.Optional.of(rules), true, new Result(3, 4, Trouble.SHORT, named(Items.IRON_INGOT, 1, "Mine")), List.of(),
                    List.of(new TidyPort.Way(7, new ItemStack(Items.DIRT, 5), true)), TidyWait.BUSY, 12);
            TidyPayloads.State.STREAM_CODEC.encode(buf, state);
            var read = TidyPayloads.State.STREAM_CODEC.decode(buf);
            alike(helper, rules, read.rules().orElseThrow());
            helper.assertTrue(buf.readableBytes() == 0 && read.done() && read.result().stored() == 3 && read.result().fetched() == 4 && read.result().trouble() == Trouble.SHORT
                    && read.why() == TidyWait.BUSY && read.pile() == 12 && read.ways().size() == 1 && read.ways().getFirst().slot() == 7 && read.ways().getFirst().item().getCount() == 5 && read.ways().getFirst().out(), "sent as " + read);
            // From before there were two switches: one did both.
            CompoundTag before = book.save(new CompoundTag(), registries);
            CompoundTag mine = Nbt.getCompound(Nbt.getList(before, "players", 10), 0);
            mine.remove("auto_tidy");
            mine.remove("auto_fill");
            TidyRules off = TidyBook.load(before, registries).of(player.getUUID());
            mine.putBoolean("auto", true);
            TidyRules on = TidyBook.load(before, registries).of(player.getUUID());
            helper.assertTrue(!off.autoTidy() && !off.autoFill() && on.autoTidy() && on.autoFill(), "An older world has not both switches as the one was");
            // An item that is not in the game any more, and a kind of place from a newer version, leave the place locked.
            CompoundTag saved = book.save(new CompoundTag(), registries);
            var places = Nbt.getList(Nbt.getCompound(Nbt.getList(saved, "players", 10), 0), "places", 10);
            Nbt.getCompound(Nbt.getCompound(places, 20), "item").putString("id", "gone:gone");
            Nbt.getCompound(places, 21).putString("mode", "newer");
            TidyRules old = TidyBook.load(saved, registries).of(player.getUUID());
            helper.assertTrue(old.place(20).mode() == Mode.LOCKED && old.place(21).mode() == Mode.LOCKED && old.place(22).mode() == Mode.FREE, "A place that is not known is not locked");
        });
    }

    private static void alike(GameTestHelper helper, TidyRules one, TidyRules two) {
        for (TidyRules.Switch each : TidyRules.Switch.values()) {
            helper.assertTrue(one.on(each) == two.on(each), "The switch " + each);
        }
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            Place a = one.place(slot);
            Place b = two.place(slot);
            helper.assertTrue(a.mode() == b.mode() && a.count() == b.count() && ItemStack.matches(a.item(), b.item()), "Place " + slot + ": " + a + " and " + b);
        }
    }
}
