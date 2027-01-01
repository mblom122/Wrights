package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.research.ResearchNode;
import com.wrights.platform.Sockets;

/** Research Labs from when labs grew crystals: what was in them goes back to their owner, once. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCrystal {
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    // Saved by the last version whose labs grew crystals, with the owner left out.
    /** Too few to start with, and more of one thing than a crystal takes. */
    private static final String INGREDIENTS = "{Crystal:{Grown:0,Items:{Items:[{Slot:0,count:3,id:\"minecraft:amethyst_shard\"},{Slot:2,count:11,id:\"wrigh"
            + "ts:swarm_thread\"}],Size:4}},Cycle:0,OwnerName:\"Grower\",Queue:[],Samples:{Items:[],Size:1}}";
    private static final String HALF_GROWN = "{Crystal:{Grown:3000,Items:{Items:[{Slot:0,count:4,id:\"minecraft:amethyst_shard\"},{Slot:1,count:1,id:\"min"
            + "ecraft:diamond\"},{Slot:2,count:2,id:\"wrights:swarm_thread\"}],Size:4}},Cycle:0,OwnerName:\"Grower\",Queue:[]"
            + ",Samples:{Items:[],Size:1}}";
    private static final String FINISHED = "{Crystal:{Grown:0,Items:{Items:[{Slot:3,count:1,id:\"wrights:resonance_crystal\"}],Size:4}},Cycle:0,OwnerNa"
            + "me:\"Grower\",Queue:[],Samples:{Items:[],Size:1}}";
    private static final String EVERYTHING = "{Crystal:{Grown:3000,Items:{Items:[{Slot:0,count:8,id:\"minecraft:amethyst_shard\"},{Slot:1,count:2,id:\"min"
            + "ecraft:diamond\"},{Slot:2,count:4,id:\"wrights:swarm_thread\"},{Slot:3,count:1,id:\"wrights:resonance_crystal"
            + "\"}],Size:4}},Cycle:0,OwnerName:\"Grower\",Queue:[\"modules\",\"solar\"],Samples:{Items:[{Slot:0,count:7,id:\"wrights:res"
            + "earch_sample_vector\"}],Size:1},Target:\"mining\"}";
    private static final String EMPTY = "{Crystal:{Grown:0,Items:{Items:[],Size:4}},Cycle:0,OwnerName:\"Grower\",Queue:[],Samples:{Items:[],Size:1}}";

    /** How many of each: shards, diamonds, Swarm Thread, crystals. */
    private static final String[] LABS = {INGREDIENTS, HALF_GROWN, FINISHED, EVERYTHING, EMPTY};
    private static final String[] HELD = {"3 0 11 0", "4 1 2 0", "0 0 0 1", "8 2 4 1", "0 0 0 0"};
    private static final String NOTHING = "0 0 0 0";

    private WrightsGameTestsCrystal() {
    }

    private static Item[] kinds() {
        return new Item[] {Items.AMETHYST_SHARD, Items.DIAMOND, ModItems.SWARM_THREAD.get(), ModItems.RESONANCE_CRYSTAL.get()};
    }

    /** Someone who can open screens, unlike a machine that clicks, and remembers what they were told. */
    private static final class Visitor extends FakePlayer {
        private final List<Component> told = new ArrayList<>();
        private final boolean machine;

        Visitor(GameTestHelper helper, boolean machine) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Visitor"));
            this.machine = machine;
            com.wrights.platform.Entities.put(this, helper.absoluteVec(AT.getCenter().add(0, 1.5, 0)));
        }

        @Override
        public java.util.OptionalInt openMenu(net.minecraft.world.MenuProvider menu, java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf> extra) {
            if (machine) {
                return java.util.OptionalInt.empty();
            }
            containerMenu = menu.createMenu(1, getInventory(), this);
            return java.util.OptionalInt.of(1);
        }

        @Override
        public void sendSystemMessage(Component message) {
            told.add(message);
        }
    }

    private static CompoundTag saved(String text) {
        try {
            return Nbt.parse(text);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An old lab standing in the world, loaded as the game loads it. */
    private static ResearchLabBlockEntity lab(GameTestHelper helper, String text, UUID owner) {
        helper.setBlock(AT, Blocks.AIR);
        helper.getEntities(net.minecraft.world.entity.EntityType.ITEM).forEach(ItemEntity::discard);
        helper.setBlock(AT, ModBlocks.RESEARCH_LAB.get());
        CompoundTag tag = saved(text);
        if (owner != null) {
            Nbt.putUUID(tag, "Owner", owner);
        }
        ResearchLabBlockEntity lab = WrightsGameTestsHelp.blockEntity(helper, AT);
        Levels.load(lab, tag, helper.getLevel().registryAccess());
        return lab;
    }

    private static CompoundTag save(ResearchLabBlockEntity lab) {
        return lab.saveWithoutMetadata(lab.getLevel().registryAccess());
    }

    /** Saves the lab and puts what was saved into a new one in its place, as leaving a world and coming back does. */
    private static ResearchLabBlockEntity reloaded(GameTestHelper helper, ResearchLabBlockEntity lab) {
        CompoundTag tag = save(lab);
        var back = new ResearchLabBlockEntity(lab.getBlockPos(), lab.getBlockState());
        Levels.load(back, tag, helper.getLevel().registryAccess());
        helper.getLevel().setBlockEntity(back);
        return back;
    }

    private static void open(GameTestHelper helper, ServerPlayer player) {
        BlockPos pos = helper.absolutePos(AT);
        player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    private static String counts(java.util.function.ToIntFunction<Item> count) {
        var text = new StringBuilder();
        for (Item item : kinds()) {
            text.append(text.isEmpty() ? "" : " ").append(count.applyAsInt(item));
        }
        return text.toString();
    }

    private static String has(ServerPlayer player) {
        return counts(player.getInventory()::countItem);
    }

    private static int onTheGround(GameTestHelper helper, Item item) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(3.0), each -> each.getItem().is(item)).stream()
                .mapToInt(each -> each.getItem().getCount()).sum();
    }

    private static String dropped(GameTestHelper helper) {
        return counts(item -> onTheGround(helper, item));
    }

    private static void same(GameTestHelper helper, String found, String expected, String when) {
        helper.assertTrue(found.equals(expected), when + ": expected " + expected + ", got " + found);
    }

    @GameTest(template = "test_empty")
    public static void theOwnerGetsEverythingBackOnce(GameTestHelper helper) {
        for (int i = 0; i < LABS.length; i++) {
            var owner = new Visitor(helper, false);
            var lab = lab(helper, LABS[i], owner.getUUID());
            open(helper, owner);
            same(helper, has(owner), HELD[i], "Opened lab " + i);
            helper.assertTrue(owner.containerMenu instanceof ResearchLabMenu, "The lab did not open");
            helper.assertTrue(owner.told.size() == (HELD[i].equals(NOTHING) ? 0 : 1), "Lab " + i + " said " + owner.told);
            helper.assertTrue(!save(lab).contains("Crystal"), "Lab " + i + " still saves it");
            open(helper, owner);
            reloaded(helper, lab);
            open(helper, owner);
            same(helper, has(owner), HELD[i], "Opened lab " + i + " three times");
            helper.destroyBlock(AT);
            same(helper, dropped(helper), NOTHING, "Broke lab " + i + " after that");
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void itWaitsForItsOwner(GameTestHelper helper) {
        for (int i = 0; i < LABS.length; i++) {
            var owner = new Visitor(helper, false);
            var other = new Visitor(helper, false);
            var lab = lab(helper, LABS[i], owner.getUUID());
            // The owner is away for long: others look in, it works on, and the world is closed and opened again.
            for (int day = 0; day < 3; day++) {
                open(helper, other);
                helper.assertTrue(other.containerMenu instanceof ResearchLabMenu, "Others cannot look into it any more");
                for (int tick = 0; tick < 100; tick++) {
                    ResearchLabBlockEntity.serverTick(lab.getLevel(), lab.getBlockPos(), lab.getBlockState(), lab);
                }
                lab = reloaded(helper, lab);
            }
            same(helper, has(other), NOTHING, "Another player opened lab " + i);
            helper.assertTrue(other.told.isEmpty(), "Another player was told " + other.told);
            var pipe = Sockets.items(helper.getLevel(), helper.absolutePos(AT), Direction.DOWN);
            helper.assertTrue(pipe.getSlots() == 5, "Pipes see " + pipe.getSlots() + " slots");
            open(helper, owner);
            same(helper, has(owner), HELD[i], "The owner came back to lab " + i);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLabThatIsBrokenFirstDropsIt(GameTestHelper helper) {
        for (int i = 0; i < LABS.length; i++) {
            var owner = new Visitor(helper, false);
            var lab = lab(helper, LABS[i], owner.getUUID());
            reloaded(helper, lab);
            helper.destroyBlock(AT);
            same(helper, dropped(helper), HELD[i], "Broke lab " + i);
            helper.assertTrue(onTheGround(helper, ModItems.sample(3)) == (LABS[i].equals(EVERYTHING) ? 7 : 0), "The samples of lab " + i + " did not drop");
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void whatThereIsNoRoomForLandsOnTheGround(GameTestHelper helper) {
        var owner = new Visitor(helper, false);
        lab(helper, EVERYTHING, owner.getUUID());
        for (int slot = 0; slot < Players.items(owner.getInventory()).size(); slot++) {
            Players.items(owner.getInventory()).set(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        // Room for three more shards and nothing else.
        Players.items(owner.getInventory()).set(20, new ItemStack(Items.AMETHYST_SHARD, 61));
        open(helper, owner);
        same(helper, has(owner), "64 0 0 0", "With a full inventory");
        same(helper, dropped(helper), "5 2 4 1", "Beside the owner");
        helper.succeed();
    }

    /** A machine that clicks for the owner has no use for it, and may lose it. */
    @GameTest(template = "test_empty")
    public static void aMachineThatClicksGetsNothing(GameTestHelper helper) {
        var machine = new Visitor(helper, true);
        lab(helper, EVERYTHING, machine.getUUID());
        open(helper, machine);
        same(helper, has(machine), NOTHING, "A machine clicked");
        helper.destroyBlock(AT);
        same(helper, dropped(helper), "8 2 4 1", "Broken after that");
        helper.succeed();
    }

    /** A lab placed by a machine belongs to the first player who opens it. */
    @GameTest(template = "test_empty")
    public static void aLabNobodyOwnsGivesItToWhoTakesItOver(GameTestHelper helper) {
        var first = new Visitor(helper, false);
        lab(helper, FINISHED, null);
        open(helper, first);
        same(helper, has(first), "0 0 0 1", "The first to open it");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theResearchOfAnOldLabIsKept(GameTestHelper helper) {
        var owner = new Visitor(helper, false);
        var lab = lab(helper, EVERYTHING, owner.getUUID());
        CompoundTag before = saved(EVERYTHING);
        CompoundTag after = save(lab);
        // Newer versions of the game say on each item which version saved it.
        CompoundTag things = Nbt.getCompound(Nbt.getCompound(after, "Crystal"), "Items").copy();
        Nbt.getList(things, "Items", net.minecraft.nbt.Tag.TAG_COMPOUND).forEach(item -> ((CompoundTag) item).remove("DataVersion"));
        helper.assertTrue(things.equals(Nbt.getCompound(Nbt.getCompound(before, "Crystal"), "Items")),
                "The crystal's things are saved as " + Nbt.getCompound(after, "Crystal"));
        open(helper, owner);
        for (int i = 0; i < 2; i++) {
            var each = i == 0 ? lab : reloaded(helper, lab);
            ResearchLabBlockEntity.serverTick(helper.getLevel(), each.getBlockPos(), each.getBlockState(), each);
            helper.assertTrue(each.sampleCount() == 7 && each.samples().getStackInSlot(2).is(ModItems.sample(3)),
                    "The samples are " + each.samples().getStackInSlot(2));
            helper.assertTrue(each.target() == ResearchNode.MINING && each.queue().equals(List.of(ResearchNode.SOLAR)),
                    "It works on " + each.target() + " and then " + each.queue());
        }
        helper.succeed();
    }

    /** An old lab in the world, with the project, queue, half-worked sample and samples it was saved with. */
    private static ResearchLabBlockEntity oldLab(GameTestHelper helper, BlockPos at, net.minecraft.world.level.block.Block block, UUID owner,
            int age, int count, int cycle, String target, String... queue) {
        helper.setBlock(at, block);
        ResearchLabBlockEntity lab = WrightsGameTestsHelp.blockEntity(helper, at);
        var tag = new CompoundTag();
        var items = new com.wrights.platform.KeptItems(1);
        items.setStackInSlot(0, new ItemStack(ModItems.sample(age), count));
        tag.put("Samples", items.serializeNBT(helper.getLevel().registryAccess()));
        Nbt.putUUID(tag, "Owner", owner);
        tag.putString("Target", target);
        tag.putInt("Cycle", cycle);
        var waiting = new net.minecraft.nbt.ListTag();
        for (String id : queue) {
            waiting.add(net.minecraft.nbt.StringTag.valueOf(id));
        }
        tag.put("Queue", waiting);
        Levels.load(lab, tag, helper.getLevel().registryAccess());
        return lab;
    }

    private static void tick(ResearchLabBlockEntity lab, int ticks) {
        for (int i = 0; i < ticks; i++) {
            ResearchLabBlockEntity.serverTick(lab.getLevel(), lab.getBlockPos(), lab.getBlockState(), lab);
        }
    }

    /** Two labs from before the queue was shared: one queue, and every sample and the time in it is kept. */
    @GameTest(template = "test_empty")
    public static void oldLabsJoinTheirQueues(GameTestHelper helper) {
        var owner = new Visitor(helper, false).getUUID();
        int whole = com.wrights.WrightsConfig.researchSampleTicks();
        var one = oldLab(helper, AT, ModBlocks.RESEARCH_LAB.get(), owner, 1, 9, whole - 5, "mining", "blueprints");
        var two = oldLab(helper, AT.above(), ModBlocks.BASIC_RESEARCH_LAB.get(), owner, 1, 3, 0, "solar", "blueprints", "mining");
        // Saved again before it got to tick: still nothing lost.
        Levels.load(two, two.saveWithoutMetadata(helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        var ledger = com.wrights.research.ResearchLedger.get(helper.getLevel().getServer());
        tick(one, 5);
        tick(two, 1);
        helper.assertTrue(one.target() == ResearchNode.MINING && one.queue().equals(List.of(ResearchNode.BLUEPRINTS, ResearchNode.SOLAR)) && two.queue().equals(one.queue()),
                "The queue is " + one.target() + one.queue());
        helper.assertTrue(ledger.points(owner, ResearchNode.MINING, 9) == 1 && one.sampleCount() == 8 && two.sampleCount() == 3, "The time in the sample was lost");
        two.toggleQueue(ResearchNode.SOLAR);
        tick(two, 1);
        helper.assertTrue(!save(two).contains("Queue") && one.queue().equals(List.of(ResearchNode.BLUEPRINTS)), "Its old queue came back");
        helper.succeed();
    }

    /** What an old basic lab has no slot for any more lies beside it. */
    @GameTest(template = "test_empty")
    public static void samplesWithoutASlotDropAtTheLab(GameTestHelper helper) {
        var owner = new Visitor(helper, false).getUUID();
        var lab = oldLab(helper, AT, ModBlocks.BASIC_RESEARCH_LAB.get(), owner, 4, 11, 0, "");
        Levels.load(lab, save(lab), helper.getLevel().registryAccess());
        tick(lab, 2);
        helper.assertTrue(lab.sampleCount() == 0 && onTheGround(helper, ModItems.sample(4)) == 11, "On the ground: " + onTheGround(helper, ModItems.sample(4)));
        helper.succeed();
    }

    /** By hand and by pipe, each kind has its own slot. */
    @GameTest(template = "test_empty")
    public static void eachSampleGoesToItsOwnSlot(GameTestHelper helper) {
        for (var block : List.of(ModBlocks.RESEARCH_LAB.get(), ModBlocks.BASIC_RESEARCH_LAB.get())) {
            helper.setBlock(AT, Blocks.AIR);
            helper.setBlock(AT, block);
            ResearchLabBlockEntity lab = WrightsGameTestsHelp.blockEntity(helper, AT);
            var owner = new Visitor(helper, false);
            lab.assignOwner(owner.getUUID(), "Visitor");
            var menu = new ResearchLabMenu(1, owner.getInventory(), lab);
            for (int age = 1; age <= 5; age++) {
                owner.getInventory().setItem(8 + age, new ItemStack(ModItems.sample(age), 3));
                for (int slot = 0; slot < lab.highestAge(); slot++) {
                    boolean own = slot == age - 1;
                    helper.assertTrue(menu.getSlot(slot).mayPlace(new ItemStack(ModItems.sample(age))) == own
                            && lab.pipes().insertItem(slot, new ItemStack(ModItems.sample(age)), true).isEmpty() == own, "Sample " + age + " in slot " + slot);
                }
                menu.quickMoveStack(owner, menu.inventoryStart() + age - 1);
                helper.assertTrue(menu.samples(age) == (age <= lab.highestAge() ? 3 : 0), "Shift-click left " + menu.samples(age) + " of " + age);
                net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(lab.pipes(), new ItemStack(ModItems.sample(age), 2), false);
                helper.assertTrue(menu.samples(age) == (age <= lab.highestAge() ? 5 : 0), "A pipe left " + menu.samples(age) + " of " + age);
            }
        }
        helper.succeed();
    }

    /** In the world: one sample missing and ten labs with one each. */
    @GameTest(template = "test_empty")
    public static void tenLabsWasteNothing(GameTestHelper helper) {
        var owner = new Visitor(helper, false).getUUID();
        var ledger = com.wrights.research.ResearchLedger.get(helper.getLevel().getServer());
        int cost = com.wrights.research.Research.cost(ResearchNode.MINING, 1);
        for (int i = 1; i < cost; i++) {
            ledger.add(owner, ResearchNode.MINING, cost);
        }
        List<ResearchLabBlockEntity> labs = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            BlockPos at = new BlockPos(1 + i % 2, 1 + i / 4, 1 + i / 2 % 2);
            helper.setBlock(at, ModBlocks.RESEARCH_LAB.get());
            ResearchLabBlockEntity lab = WrightsGameTestsHelp.blockEntity(helper, at);
            lab.assignOwner(owner, "Visitor");
            lab.samples().insertItem(0, new ItemStack(ModItems.sample(1)), false);
            labs.add(lab);
        }
        labs.get(3).pick(ResearchNode.MINING);
        var menus = List.of(new ResearchLabMenu(1, new Visitor(helper, false).getInventory(), labs.get(0)), new ResearchLabMenu(2, new Visitor(helper, false).getInventory(), labs.get(9)));
        labs.forEach(lab -> tick(lab, 1));
        helper.assertTrue(menus.stream().allMatch(menu -> menu.labs() == 1 && menu.target() == ResearchNode.MINING), "They all started");
        // The one that works is broken: its sample drops, and another lab takes over.
        var broken = labs.removeFirst();
        helper.getLevel().destroyBlock(broken.getBlockPos(), false);
        helper.assertTrue(onTheGround(helper, ModItems.sample(1)) == 1, "The started sample was lost");
        for (int i = 0; i <= com.wrights.WrightsConfig.researchSampleTicks(); i++) {
            labs.forEach(lab -> tick(lab, 1));
        }
        helper.assertTrue(ledger.has(owner, ResearchNode.MINING) && menus.get(1).target() == null && menus.get(1).labs() == 0, "It is not done");
        helper.assertTrue(labs.stream().mapToInt(ResearchLabBlockEntity::sampleCount).sum() == 8, "Samples were wasted");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLabGrowsNoCrystals(GameTestHelper helper) {
        for (var block : List.of(ModBlocks.RESEARCH_LAB.get(), ModBlocks.BASIC_RESEARCH_LAB.get())) {
            var owner = new Visitor(helper, false);
            helper.setBlock(AT, Blocks.AIR);
            helper.setBlock(AT, block);
            ResearchLabBlockEntity lab = WrightsGameTestsHelp.blockEntity(helper, AT);
            lab.assignOwner(owner.getUUID(), "Visitor");
            for (Direction side : Direction.values()) {
                var pipe = Sockets.items(helper.getLevel(), helper.absolutePos(AT), side);
                helper.assertTrue(pipe.getSlots() == lab.highestAge(), "Pipes see " + pipe.getSlots() + " slots");
                for (Item item : kinds()) {
                    helper.assertTrue(pipe.insertItem(0, new ItemStack(item), true).getCount() == 1, "A lab took " + item);
                }
            }
            for (Item item : kinds()) {
                owner.getInventory().add(new ItemStack(item, 2));
            }
            var menu = new ResearchLabMenu(1, owner.getInventory(), lab);
            helper.assertTrue(menu.slots.size() == lab.highestAge() + 36, "It has " + menu.slots.size() + " slots");
            for (int slot = menu.inventoryStart(); slot < menu.slots.size(); slot++) {
                menu.quickMoveStack(owner, slot);
            }
            same(helper, has(owner), "2 2 2 2", "After Shift-click");
            helper.assertTrue(!save(lab).contains("Crystal") && !lab.getUpdateTag(helper.getLevel().registryAccess()).contains("Crystal"), "It saves or sends a crystal");
        }
        helper.succeed();
    }

    /** A hopper put under a Research Lab for its crystals must not empty it of samples. */
    @GameTest(template = "test_empty")
    public static void pipesPutSamplesInAndTakeNoneOut(GameTestHelper helper) {
        for (var block : List.of(ModBlocks.RESEARCH_LAB.get(), ModBlocks.BASIC_RESEARCH_LAB.get())) {
            helper.setBlock(AT, Blocks.AIR);
            helper.setBlock(AT, block);
            ResearchLabBlockEntity lab = WrightsGameTestsHelp.blockEntity(helper, AT);
            for (Direction side : Direction.values()) {
                lab.samples().setStackInSlot(0, ItemStack.EMPTY);
                var pipe = Sockets.items(helper.getLevel(), helper.absolutePos(AT), side);
                helper.assertTrue(pipe.insertItem(0, new ItemStack(ModItems.sample(1), 5), false).isEmpty() && lab.samples().getStackInSlot(0).getCount() == 5,
                        side + " did not take the samples");
                for (boolean simulate : new boolean[] {true, false}) {
                    int out = pipe.extractItem(0, 2, simulate).getCount();
                    helper.assertTrue(out == 0, side + " gave " + out + " samples");
                }
                helper.assertTrue(lab.samples().getStackInSlot(0).getCount() == 5, "It has " + lab.samples().getStackInSlot(0));
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aHopperUnderAResearchLabLeavesTheSamples(GameTestHelper helper) {
        BlockPos middle = AT.above();
        helper.setBlock(AT, Blocks.HOPPER);
        helper.setBlock(middle, ModBlocks.RESEARCH_LAB.get());
        helper.setBlock(middle.above(), Blocks.HOPPER);
        ResearchLabBlockEntity lab = WrightsGameTestsHelp.blockEntity(helper, middle);
        net.minecraft.world.level.block.entity.HopperBlockEntity under = WrightsGameTestsHelp.blockEntity(helper, AT);
        net.minecraft.world.level.block.entity.HopperBlockEntity over = WrightsGameTestsHelp.blockEntity(helper, middle.above());
        over.setItem(0, new ItemStack(ModItems.sample(1), 4));
        helper.runAtTickTime(100, () -> {
            helper.assertTrue(lab.samples().getStackInSlot(0).getCount() == 4, "The hopper over it left " + lab.samples().getStackInSlot(0) + " in the lab");
            helper.assertTrue(under.isEmpty(), "The hopper under it took samples");
            helper.succeed();
        });
    }
}
