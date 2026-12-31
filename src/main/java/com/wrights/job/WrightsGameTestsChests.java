package com.wrights.job;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.RoleChestBlock;
import com.wrights.block.RoleChestBlockEntity;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.network.StoragePayloads;
import com.wrights.network.StoragePayloads.PageSet;
import com.wrights.platform.Levels;
import com.wrights.platform.Sockets;

/** The mod's own chests with a role built in, and the rule that a spectator changes nothing. Uses live Minecraft registries. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsChests {
    /**
     * The kinds of item this class's tests use. A check for items on the ground counts these and the mod's own
     * items only: other tests run close by, and a torch that fell from one of them is none of this test's business.
     */
    private static final java.util.Set<net.minecraft.world.item.Item> OWN_KINDS = java.util.Set.of(net.minecraft.world.item.Items.CHEST, net.minecraft.world.item.Items.COAL, net.minecraft.world.item.Items.COBBLESTONE, net.minecraft.world.item.Items.DIRT);

    private static boolean own(net.minecraft.world.entity.item.ItemEntity lying) {
        return OWN_KINDS.contains(lying.getItem().getItem())
                || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(lying.getItem().getItem()).getNamespace().equals("wrights");
    }

    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final BlockPos FIRST = new BlockPos(2, 1, 0);
    private static final BlockPos SECOND = new BlockPos(0, 1, 2);
    private static final BlockPos THIRD = new BlockPos(2, 1, 2);

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    /** Places one of the chests as a player does: the block, then the call a placed block gets. */
    private static RoleChestBlockEntity place(GameTestHelper helper, ServerPlayer placer, BlockPos relative, ChestRole role, ItemStack... stacks) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(relative);
        var block = ModBlocks.roleChest(role).get();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(level, pos, level.getBlockState(pos), placer, new ItemStack(block));
        var chest = (RoleChestBlockEntity) level.getBlockEntity(pos);
        for (int i = 0; i < stacks.length; i++) {
            chest.inside().setItem(i, stacks[i]);
        }
        return chest;
    }

    /**
     * Takes away every tag this test made. The tags are kept with the world, not with the test's blocks, and each
     * one left behind makes the index's round longer for the tests that wait for it.
     */
    private static void tidy(GameTestHelper helper) {
        StorageLedger ledger = StorageLedger.get(helper.getLevel().getServer());
        var bounds = helper.getBounds();
        for (ChestTag tag : List.copyOf(ledger.all())) {
            if (tag.pos().dimension().equals(helper.getLevel().dimension()) && bounds.contains(net.minecraft.world.phys.Vec3.atCenterOf(tag.pos().pos()))) {
                ledger.remove(tag.pos());
            }
        }
    }

    private static WrightportBlockEntity crewedPort(GameTestHelper helper, ServerPlayer owner, int wrights) {
        var port = WrightsGameTestsStorage.port(helper, owner);
        var swarm = port.swarm();
        for (int i = 0; i < wrights; i++) {
            swarm = swarm.addUnit();
        }
        port.setSwarm(swarm);
        port.energyStorage().loadAmount(1000);
        return port;
    }

    @GameTest(template = "test_empty")
    public static void placingAChestTagsItForThePlacerAndBreakingItTakesTheTagAwayAndDropsWhatIsInIt(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Placer");
        var port = WrightsGameTestsStorage.port(helper, owner);
        StorageLedger ledger = StorageLedger.get(level.getServer());
        ChestRole[] roles = ChestRole.CHESTS.toArray(ChestRole[]::new);
        BlockPos[] spots = {FIRST, SECOND, THIRD, FIRST.above(2)};
        for (int i = 0; i < roles.length; i++) {
            place(helper, owner, spots[i], roles[i]);
            ChestTag tag = ledger.tag(at(helper, spots[i]));
            helper.assertTrue(tag != null && tag.role() == roles[i] && tag.owner().equals(owner.getUUID())
                    && GlobalPos.of(level.dimension(), port.getBlockPos()).equals(tag.port()), "A placed " + roles[i] + " chest has the tag " + tag);
            helper.assertTrue(RoleChestBlock.fixedRole(level.getBlockState(helper.absolutePos(spots[i]))) == roles[i], "The block does not know its role");
        }
        // Not placed by a player: a chest like any other, with no tag.
        level.setBlockAndUpdate(helper.absolutePos(SECOND.above(2)), ModBlocks.roleChest(ChestRole.DUMP).get().defaultBlockState());
        helper.assertTrue(ledger.tag(at(helper, SECOND.above(2))) == null, "A chest nobody placed has a tag");

        var chest = (RoleChestBlockEntity) level.getBlockEntity(helper.absolutePos(FIRST));
        // It opens as a chest of six rows, three of them open without more research: its own 54 slots, the player's 36 and the upgrade slot.
        var menu = chest.createMenu(1, owner.getInventory(), owner);
        helper.assertTrue(menu instanceof com.wrights.menu.RoleChestMenu rows && rows.open() == 27 && menu.slots.size() == 91,
                "The chest opens as " + menu);
        chest.inside().setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        chest.inside().setItem(26, new ItemStack(Items.COAL, 2));
        level.destroyBlock(helper.absolutePos(FIRST), false);
        helper.assertTrue(ledger.tag(at(helper, FIRST)) == null, "The tag stayed after the chest was broken");
        // One item, the chest itself, with the seven cobblestone and the two coal in it.
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(helper.absolutePos(FIRST)).inflate(2.0D),
                WrightsGameTestsChests::own);
        helper.assertTrue(drops.size() == 1 && com.wrights.item.RoleChestItem.filled(drops.getFirst().getItem()), "The broken chest dropped " + drops.stream().map(net.minecraft.world.entity.item.ItemEntity::getItem).toList());
        var held = com.wrights.item.RoleChestItem.held(drops.getFirst().getItem(), level.registryAccess());
        helper.assertTrue(held.size() == 2 && held.get(0).item().is(Items.COBBLESTONE) && held.get(0).count() == 7 && held.get(1).item().is(Items.COAL) && held.get(1).count() == 2,
                "The chest's item holds " + held);
        drops.getFirst().discard();
        helper.assertTrue(ledger.tag(at(helper, SECOND)) != null, "Another chest lost its tag");
        tidy(helper);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theRoleOfAChestIsBuiltInButWhatItTakesItsNameAndItsPriorityAreSetAsOnAnyTaggedChest(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Keeper");
        WrightsGameTestsStorage.port(helper, owner);
        place(helper, owner, FIRST, ChestRole.STORAGE, new ItemStack(Items.COBBLESTONE, 4));
        place(helper, owner, SECOND, ChestRole.REQUEST);
        GlobalPos store = at(helper, FIRST);
        GlobalPos request = at(helper, SECOND);
        StorageLedger ledger = StorageLedger.get(level.getServer());

        for (ChestRole other : new ChestRole[] {ChestRole.DUMP, ChestRole.SUPPLY, ChestRole.REQUEST}) {
            helper.assertTrue(StorageNets.tag(owner, level, store.pos(), other, null).outcome() == Outcome.ROLE_FIXED, "A storage chest was made a " + other + " chest");
        }
        helper.assertTrue(StorageNets.untag(owner, level, store.pos(), false).outcome() == Outcome.ROLE_FIXED, "The tag was taken off with the tool");
        helper.assertTrue(StorageBoards.set(owner, new PageSet(store, PageSet.REMOVE, 0)).outcome() == Outcome.ROLE_FIXED, "The tag was taken off from the page");
        helper.assertTrue(ledger.tag(store) != null && ledger.tag(store).role() == ChestRole.STORAGE, "The storage chest's tag is " + ledger.tag(store));
        // Its own role may be set again, which changes nothing.
        helper.assertTrue(StorageNets.tag(owner, level, store.pos(), ChestRole.STORAGE, null).ok(), "Its own role was refused");

        helper.assertTrue(StorageBoards.set(owner, PageSet.mode(store, ChestFilter.Mode.PICK)).ok() && ledger.tag(store).filter().items().equals(java.util.Set.of(COBBLE)),
                "Pick gave " + ledger.tag(store).filter());
        helper.assertTrue(StorageBoards.rename(owner, new StoragePayloads.PageRename(store, "Stone")).ok() && ledger.tag(store).name().equals("Stone"), "It was not named");
        helper.assertTrue(StorageBoards.set(owner, new PageSet(store, PageSet.PRIORITY, 4)).ok() && ledger.tag(store).priority() == 4, "Its priority was not set");
        helper.assertTrue(StorageBoards.want(owner, new StoragePayloads.PageWant(request, COAL, 32)).ok() && ledger.tag(request).filter().wanted().equals(Map.of(COAL, 32)),
                "The request chest asks for " + ledger.tag(request).filter());
        // The page names the block, which is how it knows to lock Remove tag.
        var row = StorageBoards.view(owner, Optional.empty(), true, 0).rows().stream().filter(found -> found.pos().equals(store)).findFirst().orElse(null);
        helper.assertTrue(row != null && com.wrights.logistics.StorageBoard.fixedRole(row.block()) == ChestRole.STORAGE, "The page's row is " + row);
        // An operator's forced removal still works, for a tag that has gone wrong.
        helper.assertTrue(StorageNets.untag(owner, level, store.pos(), true).ok() && ledger.tag(store) == null, "A forced removal was refused");
        tidy(helper);
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void wrightsCarryFromADumpChestToAStorageChestAndFillARequestChestFromASupplyChest(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Hauler");
        var port = crewedPort(helper, owner, 2);
        var dump = place(helper, owner, FIRST, ChestRole.DUMP, new ItemStack(Items.COBBLESTONE, 6));
        var store = place(helper, owner, SECOND, ChestRole.STORAGE);
        var supply = place(helper, owner, THIRD, ChestRole.SUPPLY, new ItemStack(Items.COAL, 9));
        var request = place(helper, owner, FIRST.above(2), ChestRole.REQUEST);
        helper.assertTrue(StorageBoards.want(owner, new StoragePayloads.PageWant(at(helper, FIRST.above(2)), COAL, 5)).ok(), "Could not ask for coal");
        GlobalPos home = GlobalPos.of(level.dimension(), port.getBlockPos());
        helper.succeedWhen(() -> {
            boolean out = StorageLedger.get(level.getServer()).trips().stream().anyMatch(trip -> trip.port().equals(home));
            helper.assertTrue(dump.inside().isEmpty() && !out, "The dump chest still holds items or a wright is still out");
            helper.assertTrue(store.inside().countItem(Items.COBBLESTONE) == 6, "The storage chest holds " + store.inside().countItem(Items.COBBLESTONE) + " cobblestone");
            helper.assertTrue(request.inside().countItem(Items.COAL) == 5 && supply.inside().countItem(Items.COAL) == 4,
                    "Coal: " + request.inside().countItem(Items.COAL) + " asked for and fetched, " + supply.inside().countItem(Items.COAL) + " left");
            tidy(helper);
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void hoppersFillAndEmptyAChestAndAComparatorReadsIt(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Piper");
        BlockPos middle = new BlockPos(1, 3, 1);
        var chest = place(helper, owner, middle, ChestRole.SUPPLY);
        var state = level.getBlockState(helper.absolutePos(middle));
        helper.assertTrue(state.hasAnalogOutputSignal() && Levels.signal(state, level, helper.absolutePos(middle)) == 0, "An empty chest gives a signal");
        chest.inside().setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        int some = Levels.signal(state, level, helper.absolutePos(middle));
        for (int i = 0; i < chest.inside().getContainerSize(); i++) {
            chest.inside().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        helper.assertTrue(some == 1 && Levels.signal(state, level, helper.absolutePos(middle)) == 15, "Signals: " + some + " for one stack, "
                + Levels.signal(state, level, helper.absolutePos(middle)) + " when full");
        chest.inside().clearContent();
        // Pipes of other mods use the item capability, from any side.
        var pipe = Sockets.items(level, helper.absolutePos(middle), Direction.EAST);
        helper.assertTrue(pipe != null && pipe.getSlots() == RoleChestBlockEntity.SLOTS, "No item capability with 27 slots");

        // A hopper above with dirt fills the chest. Only then a hopper is set below, with a barrel under it to catch what it takes out.
        level.setBlockAndUpdate(helper.absolutePos(middle.above()), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        ((HopperBlockEntity) level.getBlockEntity(helper.absolutePos(middle.above()))).setItem(0, new ItemStack(Items.DIRT, 5));
        var barrel = WrightsGameTestsStorage.barrel(helper, middle.below(2));
        boolean[] filled = new boolean[1];
        helper.onEachTick(() -> {
            if (!filled[0] && chest.inside().countItem(Items.DIRT) == 5) {
                filled[0] = true;
                level.setBlockAndUpdate(helper.absolutePos(middle.below()), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(filled[0], "The hopper above put " + chest.inside().countItem(Items.DIRT) + " of 5 dirt into the chest");
            helper.assertTrue(barrel.countItem(Items.DIRT) == 5 && chest.inside().isEmpty(), "The barrel under the lower hopper holds " + barrel.countItem(Items.DIRT) + " dirt");
            tidy(helper);
        });
    }

    /** A player who has researched nothing, standing where the other test players stand, with a controller in hand. */
    private static ServerPlayer unlearned(GameTestHelper helper, String name) {
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(helper.getLevel(), new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), name));
        var at = helper.absolutePos(new BlockPos(1, 2, 1));
        player.setPos(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(com.wrights.item.ModItems.CONTROLLER.get()));
        return player;
    }

    /** Chest Tags is a research project. Without it nothing new is tagged; chests tagged before keep their tags and their work. */
    @GameTest(template = "test_empty")
    public static void taggingChestsNeedsItsResearchAndChestsTaggedBeforeGoOn(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = unlearned(helper, "Novice");
        var port = WrightsGameTestsStorage.port(helper, owner);
        var research = com.wrights.research.ResearchLedger.get(server);
        var node = com.wrights.research.ResearchNode.CHEST_TAGS;
        helper.assertTrue(!com.wrights.research.Research.has(owner, node), "A new player has Chest Tags already");
        WrightsGameTestsStorage.barrel(helper, FIRST, new ItemStack(Items.COBBLESTONE, 3));
        WrightsGameTestsStorage.barrel(helper, SECOND);
        // Tagged in an older version, before tagging was a project.
        helper.assertTrue(StorageNets.tag(owner, level, helper.absolutePos(FIRST), ChestRole.STORAGE, null).ok(), "Could not tag");
        GlobalPos old = at(helper, FIRST);
        StorageLedger ledger = StorageLedger.get(server);
        ChestTag before = ledger.tag(old);

        helper.assertTrue(StorageEdits.setRole(owner, new StoragePayloads.SetRole(helper.absolutePos(SECOND), ChestRole.DUMP)).outcome() == Outcome.NEEDS_RESEARCH,
                "A chest was tagged without the research");
        helper.assertTrue(StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(old.pos(), 5)).outcome() == Outcome.NEEDS_RESEARCH, "A priority was set without the research");
        helper.assertTrue(StorageEdits.setRole(owner, new StoragePayloads.SetRole(old.pos(), null)).outcome() == Outcome.NEEDS_RESEARCH, "A tag was removed without the research");
        helper.assertTrue(StorageBoards.set(owner, new PageSet(old, PageSet.PRIORITY, 5)).outcome() == Outcome.NEEDS_RESEARCH, "The page set a priority without the research");
        helper.assertTrue(StorageBoards.rename(owner, new StoragePayloads.PageRename(old, "Mine")).outcome() == Outcome.NEEDS_RESEARCH, "The page named a chest without the research");
        Optional<GlobalPos> home = Optional.of(GlobalPos.of(level.dimension(), port.getBlockPos()));
        helper.assertTrue(StorageBoards.view(owner, home, false, 0).rows().isEmpty(), "The page is shown without the research");
        helper.assertTrue(StorageEdits.message(Outcome.NEEDS_RESEARCH).equals(com.wrights.research.Research.needs(node)), "The player is told " + StorageEdits.message(Outcome.NEEDS_RESEARCH));
        // The old tag is as it was, and the chest is still looked at and counted for hauling.
        helper.assertTrue(before.equals(ledger.tag(old)) && ledger.tag(at(helper, SECOND)) == null, "Something changed: " + ledger.tag(old) + ", " + ledger.tag(at(helper, SECOND)));
        helper.assertTrue(com.wrights.logistics.StorageIndex.look(server, ledger, old) != null && com.wrights.logistics.StorageIndex.of(old).count(Items.COBBLESTONE) == 3,
                "A chest tagged before is no longer counted");

        // In creative mode nothing is locked, as with every other project.
        owner.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        helper.assertTrue(StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(old.pos(), 5)).ok(), "Creative mode is locked out");
        owner.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        // Nor is the operator's command, which goes past the player's research.
        helper.assertTrue(StorageNets.setPriority(owner, level, old.pos(), 0, true).ok(), "The command's way is locked");

        research.finish(owner.getUUID(), node);
        helper.assertTrue(StorageEdits.setRole(owner, new StoragePayloads.SetRole(helper.absolutePos(SECOND), ChestRole.DUMP)).ok(), "Tagging is still locked after the research");
        helper.assertTrue(StorageBoards.view(owner, home, false, 0).rows().size() == 2, "The page is still empty after the research");
        tidy(helper);
        helper.succeed();
    }

    /** The mod's own chests are a project of their own: making one, and the tag it gets when it is placed. */
    @GameTest(template = "test_empty")
    public static void theModsOwnChestsNeedTheirResearchToBeMadeAndToBeTaggedWhenPlaced(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = unlearned(helper, "Crafter");
        WrightsGameTestsStorage.port(helper, owner);
        var research = com.wrights.research.ResearchLedger.get(level.getServer());
        var tags = com.wrights.research.ResearchNode.CHEST_TAGS;
        var chests = com.wrights.research.ResearchNode.WRIGHTS_CHESTS;
        helper.assertTrue(chests.needs().equals(List.of(tags)) && tags.age() == 1 && chests.age() == 2, "The two projects are not in their places");
        for (ChestRole role : ChestRole.CHESTS) {
            ItemStack stack = new ItemStack(ModBlocks.roleChest(role).get());
            helper.assertTrue(com.wrights.research.ResearchCrafting.nodeFor(stack) == chests && com.wrights.research.ResearchCrafting.lockedFor(owner, stack, null) == chests,
                    "A " + role + " chest can be made without the research");
        }
        helper.assertTrue(com.wrights.research.ResearchCrafting.nodeFor(new ItemStack(Items.CHEST)) == null, "A vanilla chest is locked");
        StorageLedger ledger = StorageLedger.get(level.getServer());
        // Placed without the research: a chest like any other, with no tag.
        place(helper, owner, FIRST, ChestRole.DUMP);
        helper.assertTrue(ledger.tag(at(helper, FIRST)) == null, "A chest placed without the research was tagged");
        // Chest Tags alone does not tag it either.
        research.finish(owner.getUUID(), tags);
        helper.assertTrue(StorageEdits.setRole(owner, new StoragePayloads.SetRole(helper.absolutePos(FIRST), ChestRole.DUMP)).outcome() == Outcome.NEEDS_CHESTS,
                "One of the mod's chests was tagged with only Chest Tags");
        helper.assertTrue(StorageEdits.message(Outcome.NEEDS_CHESTS).equals(com.wrights.research.Research.needs(chests)), "The player is told " + StorageEdits.message(Outcome.NEEDS_CHESTS));
        place(helper, owner, SECOND, ChestRole.SUPPLY);
        helper.assertTrue(ledger.tag(at(helper, SECOND)) == null, "A chest placed with only Chest Tags was tagged");

        research.finish(owner.getUUID(), chests);
        for (ChestRole role : ChestRole.CHESTS) {
            helper.assertTrue(com.wrights.research.ResearchCrafting.lockedFor(owner, new ItemStack(ModBlocks.roleChest(role).get()), null) == null, "A " + role + " chest is locked after the research");
        }
        place(helper, owner, THIRD, ChestRole.REQUEST);
        helper.assertTrue(ledger.tag(at(helper, THIRD)) != null && ledger.tag(at(helper, THIRD)).role() == ChestRole.REQUEST, "A chest placed after the research has no tag");
        // The one placed too early gets its tag from the Storage task now.
        helper.assertTrue(StorageEdits.setRole(owner, new StoragePayloads.SetRole(helper.absolutePos(FIRST), ChestRole.DUMP)).ok(), "The early chest cannot be tagged after the research");
        tidy(helper);
        helper.succeed();
    }

    /** The two Storage projects made the first two ages ask for more. Who had opened the next age before keeps it. */
    @GameTest(template = "test_empty")
    public static void anAgeThatIsOpenStaysOpenThoughStorageMadeItAskForMore(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var ledger = com.wrights.research.ResearchLedger.get(server);
        var player = unlearned(helper, "Veteran");
        var id = player.getUUID();
        // An old world: every project of the first two ages except the two new ones, and the Vector age opened.
        for (var node : com.wrights.research.ResearchNode.values()) {
            if (node.age() <= 2 && node.branch() != com.wrights.research.ResearchNode.Branch.STORAGE) {
                ledger.finish(id, node);
            }
        }
        helper.assertTrue(ledger.advance(id) && ledger.advance(id) && ledger.age(id) == 3, "The old world is in age " + ledger.age(id));
        var registries = server.registryAccess();
        var back = com.wrights.research.ResearchLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), registries), registries);
        helper.assertTrue(back.age(id) == 3, "After loading they are in age " + back.age(id));
        helper.assertTrue(com.wrights.research.Breakthrough.check(player).age() == 3, "Their age is counted as " + com.wrights.research.Breakthrough.check(player).age());
        var tags = com.wrights.research.ResearchNode.CHEST_TAGS;
        var chests = com.wrights.research.ResearchNode.WRIGHTS_CHESTS;
        helper.assertTrue(!back.has(id, tags) && tags.available(back.mask(id), back.age(id)), "Chest Tags is not open to them");
        helper.assertTrue(!chests.available(back.mask(id), back.age(id)), "Wrights Chests is open before Chest Tags");
        helper.assertTrue(com.wrights.research.ResearchNode.CHASSIS_VECTOR.available(back.mask(id), back.age(id)), "A Vector project is closed to them");
        helper.succeed();
    }

    /**
     * A real right-click, as the server gets it: a player with the controller in the main hand opens a chest like
     * anyone else. Sneaking, the click belongs to the controller and the chest stays shut.
     */
    @GameTest(template = "test_empty")
    public static void aPlayerHoldingTheControllerOpensAChestWithAPlainRightClick(GameTestHelper helper) {
        var level = helper.getLevel();
        // Really on the server: only then does a screen open.
        var owner = WrightsGameTestsCarryPlayer.join(helper, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Opener"));
        owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        WrightsGameTestsCarryPlayer.toTest(helper, owner);
        WrightsGameTestsStorage.researched(helper, owner);
        WrightsGameTestsStorage.port(helper, owner);
        place(helper, owner, FIRST, ChestRole.STORAGE);
        level.setBlockAndUpdate(helper.absolutePos(SECOND), Blocks.CHEST.defaultBlockState());
        helper.assertTrue(StorageNets.tag(owner, level, helper.absolutePos(SECOND), ChestRole.DUMP, null).ok(), "Could not tag the vanilla chest");
        level.setBlockAndUpdate(helper.absolutePos(THIRD), Blocks.BARREL.defaultBlockState());
        ItemStack controller = new ItemStack(com.wrights.item.ModItems.CONTROLLER.get());
        owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, controller);
        for (BlockPos spot : List.of(FIRST, SECOND, THIRD)) {
            BlockPos pos = helper.absolutePos(spot);
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.UP, pos, false);
            owner.setShiftKeyDown(false);
            var result = owner.gameMode.useItemOn(owner, level, controller, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
            helper.assertTrue(result.consumesAction() && owner.containerMenu != owner.inventoryMenu,
                    "A plain right-click with the controller on " + level.getBlockState(pos).getBlock() + " gave " + result + ", not the block's own answer");
            owner.doCloseContainer();
            owner.setShiftKeyDown(true);
            owner.gameMode.useItemOn(owner, level, controller, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
            helper.assertTrue(owner.containerMenu == owner.inventoryMenu,
                    "Shift + right-click with the controller opened " + level.getBlockState(pos).getBlock());
        }
        owner.setShiftKeyDown(false);
        level.getServer().getPlayerList().remove(owner);
        tidy(helper);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorReadsThePageButChangesNothing(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Ghost");
        var port = WrightsGameTestsStorage.port(helper, owner);
        WrightsGameTestsStorage.barrel(helper, FIRST, new ItemStack(Items.COBBLESTONE, 3));
        WrightsGameTestsStorage.barrel(helper, SECOND);
        WrightsGameTestsStorage.barrel(helper, THIRD);
        helper.assertTrue(StorageNets.tag(owner, level, helper.absolutePos(FIRST), ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of())).ok()
                && StorageNets.tag(owner, level, helper.absolutePos(SECOND), ChestRole.REQUEST, null).ok(), "Could not tag");
        GlobalPos store = at(helper, FIRST);
        GlobalPos request = at(helper, SECOND);
        StorageLedger ledger = StorageLedger.get(level.getServer());
        ChestTag before = ledger.tag(store);
        ChestTag asked = ledger.tag(request);
        owner.gameMode.changeGameModeForPlayer(GameType.SPECTATOR);
        helper.assertTrue(owner.isSpectator(), "The player is not a spectator");

        // The Storage page.
        helper.assertTrue(StorageEdits.messageKey(Outcome.LOOK_ONLY).equals("message.wrights.spectator_look"), "A spectator is told " + StorageEdits.messageKey(Outcome.LOOK_ONLY));
        helper.assertTrue(StorageBoards.rename(owner, new StoragePayloads.PageRename(store, "Mine")).outcome() == Outcome.LOOK_ONLY, "A spectator named a chest");
        helper.assertTrue(StorageBoards.set(owner, new PageSet(store, PageSet.PRIORITY, 5)).outcome() == Outcome.LOOK_ONLY, "A spectator set a priority");
        helper.assertTrue(StorageBoards.set(owner, PageSet.mode(store, ChestFilter.Mode.ANY)).outcome() == Outcome.LOOK_ONLY, "A spectator set what a chest takes");
        helper.assertTrue(StorageBoards.toggle(owner, new StoragePayloads.PageToggle(store, COAL)).outcome() == Outcome.LOOK_ONLY, "A spectator picked an item");
        helper.assertTrue(StorageBoards.want(owner, new StoragePayloads.PageWant(request, COAL, 8)).outcome() == Outcome.LOOK_ONLY, "A spectator set a request");
        helper.assertTrue(StorageBoards.set(owner, new PageSet(store, PageSet.REMOVE, 0)).outcome() == Outcome.LOOK_ONLY, "A spectator removed a tag");
        // Tagging in the world and the quick menu.
        helper.assertTrue(StorageEdits.setRole(owner, new StoragePayloads.SetRole(helper.absolutePos(THIRD), ChestRole.DUMP)).outcome() == Outcome.LOOK_ONLY, "A spectator tagged a chest");
        helper.assertTrue(StorageEdits.setRole(owner, new StoragePayloads.SetRole(store.pos(), null)).outcome() == Outcome.LOOK_ONLY, "A spectator untagged a chest");
        helper.assertTrue(StorageEdits.setFilter(owner, new StoragePayloads.SetFilter(store.pos(), ChestFilter.Mode.ANY, List.of(), List.of())).outcome() == Outcome.LOOK_ONLY,
                "A spectator set a filter");
        helper.assertTrue(StorageEdits.setWant(owner, new StoragePayloads.SetWant(request.pos(), COAL, 8)).outcome() == Outcome.LOOK_ONLY, "A spectator set a request line");
        helper.assertTrue(StorageEdits.setPriority(owner, new StoragePayloads.SetPriority(store.pos(), 5)).outcome() == Outcome.LOOK_ONLY, "A spectator set a priority in the world");

        helper.assertTrue(before.equals(ledger.tag(store)) && asked.equals(ledger.tag(request)) && ledger.tag(at(helper, THIRD)) == null,
                "Something changed: " + ledger.tag(store) + ", " + ledger.tag(request) + ", " + ledger.tag(at(helper, THIRD)));
        // Reading is still allowed.
        var view = StorageBoards.view(owner, Optional.of(GlobalPos.of(level.dimension(), port.getBlockPos())), false, 0);
        helper.assertTrue(view.rows().size() == 2 && !view.totals().isEmpty(), "A spectator's page has " + view.rows().size() + " rows and " + view.totals().size() + " kinds");
        owner.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        tidy(helper);
        helper.succeed();
    }
}
