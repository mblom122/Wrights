package com.wrights.job;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestLabel;
import com.wrights.logistics.ChestPlates;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.network.StoragePayloads;
import com.wrights.network.StoragePayloads.LabelSet;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;

/** The name plate on a tagged chest's front and the label bar over the open chest, as the server keeps and sends them. Uses live Minecraft registries. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsLabels {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation DIAMOND = ResourceLocation.parse("minecraft:diamond");
    private static final BlockPos STORE = new BlockPos(2, 1, 0);
    private static final BlockPos PLAIN = new BlockPos(2, 1, 2);

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    private static ChestTag tag(GameTestHelper helper, ServerPlayer player, BlockPos relative, ChestRole role, ChestFilter filter) {
        var result = StorageNets.tag(player, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(result.ok(), "Could not tag " + relative + ": " + result.outcome());
        return result.tag();
    }

    private static ChestTag kept(GameTestHelper helper, GlobalPos pos) {
        return StorageLedger.get(helper.getLevel().getServer()).tag(pos);
    }

    private static Optional<StoragePayloads.PlateView> plate(GameTestHelper helper, ServerPlayer viewer, BlockPos absolute) {
        return ChestPlates.near(StorageLedger.get(helper.getLevel().getServer()), viewer).stream().filter(plate -> plate.pos().equals(absolute)).findFirst();
    }

    /** What the index knows of a chest, looked at now. */
    private static void look(GameTestHelper helper, GlobalPos pos) {
        StorageIndex.look(helper.getLevel().getServer(), StorageLedger.get(helper.getLevel().getServer()), pos);
    }

    @GameTest(template = "test_empty")
    public static void theOwnerNamesAChestFromTheOpenChestAndNobodyElseDoes(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Namer");
        var visitor = WrightsGameTestsStorage.player(helper, "Guest");
        var watcher = WrightsGameTestsStorage.player(helper, "Ghost");
        watcher.setGameMode(GameType.SPECTATOR);
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE);
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        GlobalPos pos = at(helper, STORE);

        helper.assertTrue(ChestPlates.labelFor(owner, pos.pos(), 4).isPresent(), "The owner gets no label bar over their own tagged chest");
        helper.assertTrue(ChestPlates.labelFor(visitor, pos.pos(), 4).isEmpty(), "Another player gets a label bar over a chest that is not theirs");
        helper.assertTrue(ChestPlates.labelFor(watcher, pos.pos(), 4).isEmpty(), "A spectator gets a label bar");

        var named = StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "  Ores and ingots  "));
        helper.assertTrue(named.ok() && "Ores and ingots".equals(kept(helper, pos).name()), "The owner's name gave " + named.outcome() + " and " + kept(helper, pos).name());
        helper.assertTrue(StorageBoards.rename(visitor, new StoragePayloads.PageRename(pos, "Mine now")).outcome() == Outcome.NOT_YOURS, "Another player renamed the chest");
        helper.assertTrue(StorageBoards.rename(watcher, new StoragePayloads.PageRename(pos, "Boo")).outcome() == Outcome.LOOK_ONLY, "A spectator renamed the chest");
        helper.assertTrue("Ores and ingots".equals(kept(helper, pos).name()), "The name is now " + kept(helper, pos).name());
        var label = ChestPlates.labelFor(owner, pos.pos(), 9).orElseThrow();
        helper.assertTrue(label.container() == 9 && label.pos().equals(pos) && label.name().equals("Ores and ingots") && label.glow() && label.color() == ChestLabel.ROLE_COLOR
                && label.role() == ChestRole.STORAGE, "The owner's bar shows " + label);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aChestWithoutATagGetsNoLabelBarAndAChestWithoutANameNoPlate(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Plain");
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE, new ItemStack(Items.COAL, 5));
        WrightsGameTestsStorage.barrel(helper, PLAIN, new ItemStack(Items.COAL, 5));
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        helper.assertTrue(ChestPlates.labelFor(owner, helper.absolutePos(PLAIN), 1).isEmpty(), "A chest without a tag got a label bar");
        helper.assertTrue(plate(helper, owner, helper.absolutePos(PLAIN)).isEmpty(), "A chest without a tag has a plate");
        helper.assertTrue(plate(helper, owner, helper.absolutePos(STORE)).isEmpty(), "A tagged chest without a name has a plate");
        // As the game does it: the click on the block, then the container that opens.
        ChestPlates.clicked(owner, helper.absolutePos(PLAIN));
        ChestPlates.opened(owner, new ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x3, 5, owner.getInventory(), (Container) helper.getLevel().getBlockEntity(helper.absolutePos(PLAIN)), 3));
        helper.assertTrue(StorageBoards.label(owner, LabelSet.glow(at(helper, PLAIN), false)).outcome() == Outcome.NO_TAG, "A label was set on a chest without a tag");
        helper.assertTrue(StorageLedger.get(helper.getLevel().getServer()).tag(at(helper, PLAIN)) == null, "Setting a label made a tag");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void glowColourAndPictureAreSetByTheOwnerOnlyAndKeptOnTheTag(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Painter");
        var visitor = WrightsGameTestsStorage.player(helper, "Guest");
        var watcher = WrightsGameTestsStorage.player(helper, "Ghost");
        watcher.setGameMode(GameType.SPECTATOR);
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE);
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        GlobalPos pos = at(helper, STORE);
        helper.assertTrue(kept(helper, pos).label().equals(ChestLabel.DEFAULT), "A new tag starts with " + kept(helper, pos).label());

        helper.assertTrue(StorageBoards.label(owner, LabelSet.glow(pos, false)).ok() && !kept(helper, pos).label().glow(), "Glow was not turned off");
        helper.assertTrue(StorageBoards.label(owner, LabelSet.color(pos, DyeColor.BLUE.getId())).ok() && kept(helper, pos).label().color() == DyeColor.BLUE.getId(), "The colour was not set");
        helper.assertTrue(StorageBoards.label(owner, LabelSet.icon(pos, DIAMOND)).ok() && DIAMOND.equals(kept(helper, pos).label().icon()), "The picture was not set");
        ChestLabel set = new ChestLabel(false, DyeColor.BLUE.getId(), DIAMOND);
        helper.assertTrue(kept(helper, pos).label().equals(set), "The label is " + kept(helper, pos).label());

        for (LabelSet ask : List.of(LabelSet.glow(pos, true), LabelSet.color(pos, 1), LabelSet.icon(pos, COAL), LabelSet.icon(pos, null))) {
            helper.assertTrue(StorageBoards.label(visitor, ask).outcome() == Outcome.NOT_YOURS, "Another player changed the label with " + ask);
            helper.assertTrue(StorageBoards.label(watcher, ask).outcome() == Outcome.LOOK_ONLY, "A spectator changed the label with " + ask);
        }
        helper.assertTrue(!StorageBoards.label(owner, LabelSet.icon(pos, ResourceLocation.parse("wrights:no_such_item"))).ok(), "An item that does not exist became the picture");
        helper.assertTrue(!StorageBoards.label(owner, new LabelSet(pos, 9, 0, Optional.empty())).ok(), "An unknown change was taken");
        helper.assertTrue(kept(helper, pos).label().equals(set), "After the refused changes the label is " + kept(helper, pos).label());

        // It follows the tag through the other edits, a new role and being saved.
        StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "Gems"));
        tag(helper, owner, STORE, ChestRole.SUPPLY, null);
        helper.assertTrue(kept(helper, pos).label().equals(set) && kept(helper, pos).name().equals("Gems"), "After a new role: " + kept(helper, pos));
        helper.assertTrue(ChestTag.load(kept(helper, pos).save()).equals(kept(helper, pos)), "The label is lost in saving");
        // Back to the plain ones.
        StorageBoards.label(owner, LabelSet.color(pos, ChestLabel.ROLE_COLOR));
        StorageBoards.label(owner, LabelSet.icon(pos, null));
        StorageBoards.label(owner, LabelSet.glow(pos, true));
        helper.assertTrue(kept(helper, pos).label().equals(ChestLabel.DEFAULT), "Set back, the label is " + kept(helper, pos).label());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void everyoneNearSeesThePlateWithThePictureFollowingTheChest(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Keeper");
        var visitor = WrightsGameTestsStorage.player(helper, "Passer");
        // The visitor has researched nothing and holds nothing: the plate is still theirs to read.
        var stranger = net.neoforged.neoforge.common.util.FakePlayerFactory.get(helper.getLevel(), new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Stranger"));
        stranger.setPos(owner.position());
        WrightsGameTestsStorage.port(helper, owner);
        Container barrel = WrightsGameTestsStorage.barrel(helper, STORE, new ItemStack(Items.COAL, 5), new ItemStack(Items.IRON_INGOT, 40));
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        GlobalPos pos = at(helper, STORE);
        StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "Metals"));
        look(helper, pos);

        for (ServerPlayer viewer : List.of(owner, visitor, stranger)) {
            var plate = plate(helper, viewer, pos.pos()).orElse(null);
            helper.assertTrue(plate != null && plate.name().equals("Metals") && plate.role() == ChestRole.STORAGE && plate.glow() && plate.color() == ChestLabel.ROLE_COLOR
                    && plate.other().isEmpty() && plate.icon().equals(Optional.of(IRON)), Players.name(viewer.getGameProfile()) + " sees " + plate);
        }
        // What there is most of changes: the picture follows when the chest is next looked at.
        barrel.setItem(2, new ItemStack(Items.COAL, 64));
        look(helper, pos);
        helper.assertTrue(plate(helper, visitor, pos.pos()).orElseThrow().icon().equals(Optional.of(COAL)), "With more coal the picture is " + plate(helper, visitor, pos.pos()));
        // A filter names the picture before the contents do.
        StorageNets.tag(owner, helper.getLevel(), pos.pos(), ChestRole.STORAGE, ChestFilter.pick(List.of(DIAMOND, IRON), List.of()));
        helper.assertTrue(plate(helper, visitor, pos.pos()).orElseThrow().icon().equals(Optional.of(DIAMOND)), "With a filter the picture is " + plate(helper, visitor, pos.pos()));
        // The owner's own pick before both, and gone again when it is cleared.
        StorageBoards.label(owner, LabelSet.icon(pos, COAL));
        StorageBoards.label(owner, LabelSet.color(pos, DyeColor.RED.getId()));
        StorageBoards.label(owner, LabelSet.glow(pos, false));
        var picked = plate(helper, stranger, pos.pos()).orElseThrow();
        helper.assertTrue(picked.icon().equals(Optional.of(COAL)) && picked.color() == DyeColor.RED.getId() && !picked.glow(), "With the owner's pick a stranger sees " + picked);
        StorageBoards.label(owner, LabelSet.icon(pos, null));
        helper.assertTrue(plate(helper, visitor, pos.pos()).orElseThrow().icon().equals(Optional.of(DIAMOND)), "Cleared, the picture is " + plate(helper, visitor, pos.pos()));
        var bar = ChestPlates.labelFor(owner, pos.pos(), 2).orElseThrow();
        helper.assertTrue(bar.icon().isEmpty() && bar.proposed().equals(Optional.of(DIAMOND)), "The owner's bar proposes " + bar);
        // Far away it is not sent.
        visitor.setPos(owner.getX() + ChestPlates.RANGE + 8, owner.getY(), owner.getZ());
        helper.assertTrue(plate(helper, visitor, pos.pos()).isEmpty(), "A plate was sent to a player far away");
        // Without a name there is no plate.
        StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, ""));
        helper.assertTrue(plate(helper, owner, pos.pos()).isEmpty(), "A chest whose name was taken away still has a plate");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aDoubleChestHasOnePlateAndOneLabelFromEitherHalf(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Pair");
        WrightsGameTestsStorage.port(helper, owner);
        BlockPos left = WrightsGameTestsLogistics.doubleChest(level, helper.absolutePos(new BlockPos(1, 1, 2)));
        ((Container) level.getBlockEntity(left.east())).setItem(0, new ItemStack(Items.DIAMOND, 3));
        var result = StorageNets.tag(owner, level, left.east(), ChestRole.STORAGE, null);
        helper.assertTrue(result.ok(), "Could not tag the pair: " + result.outcome());
        GlobalPos pos = result.tag().pos();
        StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "Treasure"));
        look(helper, pos);

        var plates = ChestPlates.near(StorageLedger.get(level.getServer()), owner).stream().filter(plate -> plate.name().equals("Treasure")).toList();
        helper.assertTrue(plates.size() == 1, "A double chest has " + plates.size() + " plates");
        var plate = plates.get(0);
        BlockPos other = plate.pos().equals(left) ? left.east() : left;
        helper.assertTrue((plate.pos().equals(left) || plate.pos().equals(left.east())) && plate.other().equals(Optional.of(other)), "The plate names the halves " + plate);
        helper.assertTrue(plate.icon().equals(Optional.of(DIAMOND)), "What lies in the other half is not counted for the picture: " + plate);
        var fromLeft = ChestPlates.labelFor(owner, left, 1).orElse(null);
        var fromRight = ChestPlates.labelFor(owner, left.east(), 1).orElse(null);
        helper.assertTrue(fromLeft != null && fromLeft.equals(fromRight) && fromLeft.pos().equals(pos), "The halves give " + fromLeft + " and " + fromRight);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void pickingAPictureNeverTakesOrMakesAnItem(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Picker");
        WrightsGameTestsStorage.port(helper, owner);
        Container barrel = WrightsGameTestsStorage.barrel(helper, STORE, new ItemStack(Items.COAL, 5), new ItemStack(Items.DIAMOND, 2));
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        GlobalPos pos = at(helper, STORE);
        owner.getInventory().clearContent();
        owner.getInventory().setItem(3, new ItemStack(Items.IRON_INGOT, 7));
        var menu = new ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x3, 6, owner.getInventory(), barrel, 3);
        owner.containerMenu = menu;
        menu.setCarried(new ItemStack(Items.DIAMOND, 11));
        ChestPlates.clicked(owner, pos.pos());
        ChestPlates.opened(owner, menu);

        // Set from the cursor, set from another item, cleared, and set again: as often as a player may click.
        for (int round = 0; round < 3; round++) {
            StorageBoards.label(owner, LabelSet.icon(pos, DIAMOND));
            StorageBoards.label(owner, LabelSet.icon(pos, IRON));
            StorageBoards.label(owner, LabelSet.icon(pos, null));
        }
        StorageBoards.label(owner, LabelSet.icon(pos, DIAMOND));
        helper.assertTrue(DIAMOND.equals(kept(helper, pos).label().icon()), "The picture is " + kept(helper, pos).label().icon());
        helper.assertTrue(menu.getCarried().is(Items.DIAMOND) && menu.getCarried().getCount() == 11, "The cursor now holds " + menu.getCarried());
        helper.assertTrue(barrel.countItem(Items.COAL) == 5 && barrel.countItem(Items.DIAMOND) == 2 && barrel.countItem(Items.IRON_INGOT) == 0,
                "The chest holds coal " + barrel.countItem(Items.COAL) + ", diamond " + barrel.countItem(Items.DIAMOND) + ", iron " + barrel.countItem(Items.IRON_INGOT));
        helper.assertTrue(owner.getInventory().countItem(Items.IRON_INGOT) == 7 && owner.getInventory().countItem(Items.DIAMOND) == 0,
                "The player has iron " + owner.getInventory().countItem(Items.IRON_INGOT) + ", diamond " + owner.getInventory().countItem(Items.DIAMOND));
        for (int slot = 0; slot < menu.slots.size(); slot++) {
            ItemStack stack = menu.slots.get(slot).getItem();
            boolean known = stack.isEmpty() || slot == 0 && stack.getCount() == 5 || slot == 1 && stack.getCount() == 2 || stack.is(Items.IRON_INGOT) && stack.getCount() == 7;
            helper.assertTrue(known, "Slot " + slot + " of the open chest holds " + stack);
        }
        owner.containerMenu = owner.inventoryMenu;
        ChestPlates.closed(owner);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theLabelMovesWithACarriedChestAndOldCarriedDataGetsThePlainOne(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Mover");
        WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, STORE);
        WrightsGameTestsStorage.barrel(helper, PLAIN);
        tag(helper, owner, STORE, ChestRole.STORAGE, null);
        GlobalPos from = at(helper, STORE);
        GlobalPos to = at(helper, PLAIN);
        StorageBoards.rename(owner, new StoragePayloads.PageRename(from, "Moved"));
        StorageBoards.label(owner, LabelSet.glow(from, false));
        StorageBoards.label(owner, LabelSet.color(from, DyeColor.YELLOW.getId()));
        StorageBoards.label(owner, LabelSet.icon(from, COAL));
        ChestLabel label = kept(helper, from).label();

        var data = StorageNets.takeTag(level, from.pos());
        helper.assertTrue(kept(helper, from) == null && Nbt.getInt(data, "v") == 1, "Taken off, the tag is " + kept(helper, from) + " and the data is version " + Nbt.getInt(data, "v"));
        helper.assertTrue(StorageNets.putTag(level, to.pos(), data), "The tag was refused on the new chest");
        helper.assertTrue(kept(helper, to).label().equals(label) && kept(helper, to).name().equals("Moved"), "Set down, the tag is " + kept(helper, to));

        // Data taken before there were labels: everything it has is kept, and the label is the plain one.
        var old = StorageNets.takeTag(level, to.pos());
        old.remove("glow");
        old.remove("color");
        old.remove("icon");
        helper.assertTrue(StorageNets.putTag(level, from.pos(), old), "Data without a label was refused");
        helper.assertTrue(kept(helper, from).label().equals(ChestLabel.DEFAULT) && kept(helper, from).name().equals("Moved") && kept(helper, from).role() == ChestRole.STORAGE,
                "From data without a label the tag is " + kept(helper, from));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void ourOwnChestsGetTheLabelBarAndThePlateToo(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Builder");
        WrightsGameTestsStorage.port(helper, owner);
        BlockPos spot = helper.absolutePos(STORE);
        level.setBlockAndUpdate(spot, ModBlocks.ROLE_CHESTS.get(ChestRole.DUMP.ordinal()).get().defaultBlockState());
        var result = StorageNets.tag(owner, level, spot, ChestRole.DUMP, null);
        helper.assertTrue(result.ok(), "Could not tag our own chest: " + result.outcome());
        GlobalPos pos = result.tag().pos();
        helper.assertTrue(ChestPlates.labelFor(owner, spot, 3).isPresent(), "Our own chest gets no label bar");
        StorageBoards.rename(owner, new StoragePayloads.PageRename(pos, "Drop here"));
        var plate = plate(helper, owner, spot).orElse(null);
        helper.assertTrue(plate != null && plate.role() == ChestRole.DUMP && plate.name().equals("Drop here"), "Our own chest's plate is " + plate);
        helper.succeed();
    }
}
