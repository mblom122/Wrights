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
import net.minecraft.nbt.TagParser;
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
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.research.ResearchNode;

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
            + "\"}],Size:4}},Cycle:0,OwnerName:\"Grower\",Queue:[\"modules\"],Samples:{Items:[{Slot:0,count:7,id:\"wrights:res"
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
            moveTo(helper.absoluteVec(AT.getCenter().add(0, 1.5, 0)));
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
            return TagParser.parseTag(text);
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
            tag.putUUID("Owner", owner);
        }
        ResearchLabBlockEntity lab = helper.getBlockEntity(AT);
        lab.loadWithComponents(tag, helper.getLevel().registryAccess());
        return lab;
    }

    private static CompoundTag save(ResearchLabBlockEntity lab) {
        return lab.saveWithoutMetadata(lab.getLevel().registryAccess());
    }

    /** Saves the lab and puts what was saved into a new one in its place, as leaving a world and coming back does. */
    private static ResearchLabBlockEntity reloaded(GameTestHelper helper, ResearchLabBlockEntity lab) {
        CompoundTag tag = save(lab);
        var back = new ResearchLabBlockEntity(lab.getBlockPos(), lab.getBlockState());
        back.loadWithComponents(tag, helper.getLevel().registryAccess());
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
            var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), Direction.DOWN);
            helper.assertTrue(pipe.getSlots() == 1, "Pipes see " + pipe.getSlots() + " slots");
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
        for (int slot = 0; slot < owner.getInventory().items.size(); slot++) {
            owner.getInventory().items.set(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        // Room for three more shards and nothing else.
        owner.getInventory().items.set(20, new ItemStack(Items.AMETHYST_SHARD, 61));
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
        helper.assertTrue(after.getCompound("Crystal").getCompound("Items").equals(before.getCompound("Crystal").getCompound("Items")),
                "The crystal's things are saved as " + after.getCompound("Crystal"));
        open(helper, owner);
        for (var each : new ResearchLabBlockEntity[] {lab, reloaded(helper, lab)}) {
            helper.assertTrue(each.samples().getStackInSlot(0).is(ModItems.sample(3)) && each.samples().getStackInSlot(0).getCount() == 7,
                    "The samples are " + each.samples().getStackInSlot(0));
            helper.assertTrue(each.target() == ResearchNode.MINING && each.queue().equals(List.of(ResearchNode.MODULES)),
                    "It works on " + each.target() + " and then " + each.queue());
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLabGrowsNoCrystals(GameTestHelper helper) {
        for (var block : List.of(ModBlocks.RESEARCH_LAB.get(), ModBlocks.BASIC_RESEARCH_LAB.get())) {
            var owner = new Visitor(helper, false);
            helper.setBlock(AT, Blocks.AIR);
            helper.setBlock(AT, block);
            ResearchLabBlockEntity lab = helper.getBlockEntity(AT);
            lab.assignOwner(owner.getUUID(), "Visitor");
            for (Direction side : Direction.values()) {
                var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), side);
                helper.assertTrue(pipe.getSlots() == 1, "Pipes see " + pipe.getSlots() + " slots");
                for (Item item : kinds()) {
                    helper.assertTrue(pipe.insertItem(0, new ItemStack(item), true).getCount() == 1, "A lab took " + item);
                }
            }
            for (Item item : kinds()) {
                owner.getInventory().add(new ItemStack(item, 2));
            }
            var menu = new ResearchLabMenu(1, owner.getInventory(), lab);
            helper.assertTrue(menu.slots.size() == ResearchLabMenu.HOTBAR_END, "It has " + menu.slots.size() + " slots");
            for (int slot = ResearchLabMenu.PLAYER_INV_START; slot < ResearchLabMenu.HOTBAR_END; slot++) {
                menu.quickMoveStack(owner, slot);
            }
            same(helper, has(owner), "2 2 2 2", "After Shift-click");
            helper.assertTrue(!save(lab).contains("Crystal") && !lab.getUpdateTag(helper.getLevel().registryAccess()).contains("Crystal"), "It saves or sends a crystal");
        }
        helper.succeed();
    }

    /** A hopper put under a Research Lab for its crystals must not empty it of samples. */
    @GameTest(template = "test_empty")
    public static void pipesPutSamplesInAndTakeThemOutOfABasicLabOnly(GameTestHelper helper) {
        for (var block : List.of(ModBlocks.RESEARCH_LAB.get(), ModBlocks.BASIC_RESEARCH_LAB.get())) {
            boolean basic = block == ModBlocks.BASIC_RESEARCH_LAB.get();
            helper.setBlock(AT, Blocks.AIR);
            helper.setBlock(AT, block);
            ResearchLabBlockEntity lab = helper.getBlockEntity(AT);
            for (Direction side : Direction.values()) {
                lab.samples().setStackInSlot(0, ItemStack.EMPTY);
                var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), side);
                helper.assertTrue(pipe.insertItem(0, new ItemStack(ModItems.sample(1), 5), false).isEmpty() && lab.samples().getStackInSlot(0).getCount() == 5,
                        side + " did not take the samples");
                for (boolean simulate : new boolean[] {true, false}) {
                    int out = pipe.extractItem(0, 2, simulate).getCount();
                    helper.assertTrue(out == (basic ? 2 : 0), side + " gave " + out + " samples");
                }
                helper.assertTrue(lab.samples().getStackInSlot(0).getCount() == (basic ? 3 : 5), "It has " + lab.samples().getStackInSlot(0));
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
        ResearchLabBlockEntity lab = helper.getBlockEntity(middle);
        net.minecraft.world.level.block.entity.HopperBlockEntity under = helper.getBlockEntity(AT);
        net.minecraft.world.level.block.entity.HopperBlockEntity over = helper.getBlockEntity(middle.above());
        over.setItem(0, new ItemStack(ModItems.sample(1), 4));
        helper.runAtTickTime(100, () -> {
            helper.assertTrue(lab.samples().getStackInSlot(0).getCount() == 4, "The hopper over it left " + lab.samples().getStackInSlot(0) + " in the lab");
            helper.assertTrue(under.isEmpty(), "The hopper under it took samples");
            helper.succeed();
        });
    }
}
