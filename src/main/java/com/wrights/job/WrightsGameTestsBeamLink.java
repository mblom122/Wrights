package com.wrights.job;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.network.BeamPayloads;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Levels;
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamLinking;
import com.wrights.power.BeamLinking.Result;
import com.wrights.power.BeamMode;
import com.wrights.power.BeamNets;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.power.EnergyCableBlock;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.storage.DigitalBinder;

/**
 * The Beam Link: what a Send link takes and where it goes, how links are joined by hand, its reach and what a beam carries at each
 * level. Networks of many links are in {@link WrightsGameTestsBeamNet}.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsBeamLink {
    /** A generator with a Send link on its north face, and two machines with a Receive link each. */
    private static final BlockPos SOURCE = new BlockPos(0, 1, 1);
    private static final BlockPos SEND = new BlockPos(0, 1, 0);
    private static final BlockPos MACHINE = new BlockPos(2, 1, 1);
    private static final BlockPos RECEIVE = new BlockPos(2, 1, 0);
    private static final BlockPos MACHINE_2 = new BlockPos(2, 1, 2);
    private static final BlockPos RECEIVE_2 = new BlockPos(2, 2, 2);
    private static final int FULL = 100_000;

    private WrightsGameTestsBeamLink() {
    }

    private static ServerPlayer player(GameTestHelper helper, ResearchNode... done) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Beam"));
        for (ResearchNode node : done) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        return player;
    }

    /** A Coal Generator that burns nothing and holds {@code energy}: a block that lets power out. */
    private static CoalGeneratorBlockEntity source(GameTestHelper helper, BlockPos at, int energy) {
        helper.setBlock(at, ModBlocks.COAL_GENERATOR.get());
        CoalGeneratorBlockEntity generator = WrightsGameTestsHelp.blockEntity(helper, at);
        generator.buffer().add(energy);
        return generator;
    }

    /** A machine that takes power and uses none while it has nothing to work on. */
    private static ResearchLabBlockEntity machine(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.RESEARCH_LAB.get());
        return WrightsGameTestsHelp.blockEntity(helper, at);
    }

    private static BeamLinkBlockEntity link(GameTestHelper helper, BlockPos at, Direction facing, BeamMode mode, ServerPlayer owner) {
        helper.setBlock(at, ModBlocks.BEAM_LINK.get().defaultBlockState().setValue(BeamLinkBlock.FACING, facing).setValue(BeamLinkBlock.MODE, mode));
        BeamLinkBlockEntity link = WrightsGameTestsHelp.blockEntity(helper, at);
        link.claim(owner);
        return link;
    }

    /** The link's own tick. Its network moves power once in a game tick, so a second one in the same tick moves nothing. */
    private static void tick(BeamLinkBlockEntity link) {
        BeamLinkBlockEntity.serverTick(link.getLevel(), link.getBlockPos(), link.getBlockState(), link);
    }

    /** Lets the link's network move power now, as its next tick would. */
    private static void pass(BeamLinkBlockEntity link) {
        BeamNets.pass(link);
    }

    /** With machines that take, and generators that hold, any amount: for the higher levels, and for more than one go in the same tick,
     * as a machine also has a limit of its own for each tick. Put back by the Runnable it returns. */
    private static Runnable wide() {
        int input = WrightsConfig.LAB_MAX_INPUT.get();
        int room = WrightsConfig.LAB_CAPACITY.get();
        int capacity = WrightsConfig.COAL_GENERATOR_CAPACITY.get();
        WrightsConfig.LAB_MAX_INPUT.set(1_000_000_000);
        WrightsConfig.LAB_CAPACITY.set(1_000_000_000);
        WrightsConfig.COAL_GENERATOR_CAPACITY.set(1_000_000_000);
        return () -> {
            WrightsConfig.LAB_MAX_INPUT.set(input);
            WrightsConfig.LAB_CAPACITY.set(room);
            WrightsConfig.COAL_GENERATOR_CAPACITY.set(capacity);
        };
    }

    private static int held(ResearchLabBlockEntity machine) {
        return machine.power().getEnergyStored();
    }

    private static boolean active(BeamLinkBlockEntity link) {
        return link.getBlockState().getValue(BeamLinkBlock.ACTIVE);
    }

    // ------------------------------------------------------------------ power

    @GameTest(template = "test_empty")
    public static void aSendLinkBeamsThePowerOfItsBlockToAReceiveLink(GameTestHelper helper) {
        helper.assertTrue(WrightsConfig.beamLinkPerTick(1) == 10_000 && WrightsConfig.beamLinkRange(1) == 32 && WrightsConfig.beamLinkPerTick(2) == 100_000
                && WrightsConfig.beamLinkRange(2) == 64 && WrightsConfig.beamLinkPerTick(3) == 500_000 && WrightsConfig.beamLinkRange(3) == 64, "The settings are not the standard ones");
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var source = source(helper, SOURCE, FULL);
        var machine = machine(helper, MACHINE);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        tick(send);
        helper.assertTrue(held(machine) == 0 && source.buffer().getEnergyStored() == FULL && !active(send), "Power went before they were joined");
        send.connect(receive.getBlockPos());
        // Joining is a change: the network is found anew, and moves power in the same tick.
        pass(send);
        tick(send);
        tick(receive);
        helper.assertTrue(held(machine) == 10_000 && source.buffer().getEnergyStored() == FULL - 10_000, "After a tick the machine holds " + held(machine));
        helper.assertTrue(active(send) && active(receive) && send.live(receive.getBlockPos()), "The tips are dark while power goes through");
        helper.assertTrue(send.carry() == 0, "It kept " + send.carry());
        helper.assertTrue(BeamNets.size(send) == 2 && BeamNets.size(receive) == 2, "The two are not one network");
        // The links' own ticks in the same game tick move nothing more: a network moves power once in a tick.
        tick(send);
        tick(receive);
        helper.assertTrue(held(machine) == 10_000, "A second go in the same tick came to " + held(machine));
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void itBeamsTenThousandATickAndGoesDarkWhenThePowerEnds(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var source = source(helper, SOURCE, FULL);
        var machine = machine(helper, MACHINE);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        send.connect(receive.getBlockPos());
        int[] at = new int[1];
        helper.runAtTickTime(3, () -> at[0] = held(machine));
        helper.runAtTickTime(7, () -> {
            helper.assertTrue(held(machine) - at[0] == 40_000, "Four ticks moved " + (held(machine) - at[0]));
            // The generator also hands the link power by itself, which waits in the link for the next tick.
            helper.assertTrue(held(machine) + source.buffer().getEnergyStored() + send.carry() == FULL, "Power was made or lost on the way");
        });
        helper.runAtTickTime(45, () -> {
            helper.assertTrue(held(machine) == FULL && source.buffer().getEnergyStored() == 0 && send.carry() == 0, "All of it should be over: " + held(machine));
            helper.assertTrue(active(send) && active(receive), "The tips went dark at once");
        });
        helper.runAtTickTime(120, () -> {
            helper.assertTrue(!active(send) && !active(receive) && !send.live(receive.getBlockPos()), "The tips are lit long after the power stopped");
            helper.assertTrue(send.rate() == 0, "It still says " + send.rate());
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void twoReceiveLinksGetEqualSharesAndAFullOneLeavesItsShareToTheOther(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        Runnable back = wide();
        try {
            // Less than the two beams could carry, so there is something to share.
            var source = source(helper, SOURCE, 9_000);
            var one = machine(helper, MACHINE);
            var two = machine(helper, MACHINE_2);
            var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
            send.connect(link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
            send.connect(link(helper, RECEIVE_2, Direction.UP, BeamMode.RECEIVE, owner).getBlockPos());
            pass(send);
            helper.assertTrue(held(one) == 4_500 && held(two) == 4_500 && source.buffer().getEnergyStored() == 0, "They got " + held(one) + " and " + held(two));
            // One of them has room for only 500 more.
            one.power().set(one.power().getMaxEnergyStored() - 500);
            source.buffer().add(9_000);
            pass(send);
            helper.assertTrue(held(one) == one.power().getMaxEnergyStored() && held(two) == 4_500 + 8_500, "The other got " + (held(two) - 4_500));
            // With one full, the other gets all of it, up to what its own beam carries.
            source.buffer().add(50_000);
            pass(send);
            helper.assertTrue(held(two) == 4_500 + 8_500 + 10_000 && source.buffer().getEnergyStored() == 40_000 && send.carry() == 0,
                    "With one full the other got " + (held(two) - 13_000) + ", and the generator holds " + source.buffer().getEnergyStored());
        } finally {
            back.run();
        }
        helper.succeed();
    }

    /** The limit is each beam's own: a Send link with two beams sends twice as much as one with one. */
    @GameTest(template = "test_empty")
    public static void eachBeamCarriesItsOwnTenThousand(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var source = source(helper, SOURCE, FULL);
        var one = machine(helper, MACHINE);
        var two = machine(helper, MACHINE_2);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        send.connect(link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
        send.connect(link(helper, RECEIVE_2, Direction.UP, BeamMode.RECEIVE, owner).getBlockPos());
        pass(send);
        helper.assertTrue(held(one) == 10_000 && held(two) == 10_000 && source.buffer().getEnergyStored() == FULL - 20_000, "They got " + held(one) + " and " + held(two));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void twoSendLinksFeedOneReceiveLink(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        Runnable back = wide();
        try {
            var near = source(helper, SOURCE, FULL);
            var far = source(helper, new BlockPos(0, 1, 2), FULL);
            var machine = machine(helper, MACHINE);
            var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
            var first = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
            // The second sits on top of the other generator.
            var second = link(helper, new BlockPos(0, 2, 2), Direction.UP, BeamMode.SEND, owner);
            first.connect(receive.getBlockPos());
            second.connect(receive.getBlockPos());
            pass(first);
            helper.assertTrue(held(machine) == 20_000 && near.buffer().getEnergyStored() == FULL - 10_000 && far.buffer().getEnergyStored() == FULL - 10_000,
                    "Two Send links gave " + held(machine));
            helper.assertTrue(BeamNets.size(first) == 3 && BeamNets.size(second) == 3, "The three are not one network");
        } finally {
            back.run();
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aFullMachineTakesNothingAndNothingLeavesTheGenerator(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var source = source(helper, SOURCE, FULL);
        var machine = machine(helper, MACHINE);
        machine.power().set(machine.power().getMaxEnergyStored());
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        send.connect(receive.getBlockPos());
        pass(send);
        helper.assertTrue(source.buffer().getEnergyStored() == FULL && send.carry() == 0 && !active(send), "It took power nobody had room for");
        // And it takes nothing that is pushed into it, now that it knows nobody has room.
        helper.assertTrue(send.socket().receiveEnergy(1_000, false) == 0 && send.carry() == 0, "It took in power nobody has room for");
        helper.runAtTickTime(30, () -> {
            helper.assertTrue(source.buffer().getEnergyStored() == FULL && send.carry() == 0, "With a full machine the generator lost " + (FULL - source.buffer().getEnergyStored()));
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aCableFeedsASendLinkAndAReceiveLinkFeedsACable(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        // generator, cable, and a Send link that sits on a stone beside the cable
        var source = source(helper, new BlockPos(0, 1, 2), FULL);
        helper.setBlock(new BlockPos(0, 2, 0), Blocks.STONE);
        var send = link(helper, new BlockPos(0, 2, 1), Direction.SOUTH, BeamMode.SEND, owner);
        var cable = helper.absolutePos(new BlockPos(0, 2, 2));
        helper.getLevel().setBlockAndUpdate(cable, Block.updateFromNeighbourShapes(ModBlocks.ENERGY_CABLE.get().defaultBlockState(), helper.getLevel(), cable));
        helper.assertTrue(helper.getLevel().getBlockState(cable).getValue(EnergyCableBlock.ARMS.get(Direction.NORTH)), "The cable has no arm to the Send link");
        // a Receive link on a cable that leads to a machine
        var machine = machine(helper, MACHINE);
        var far = helper.absolutePos(new BlockPos(2, 2, 1));
        helper.getLevel().setBlockAndUpdate(far, Block.updateFromNeighbourShapes(ModBlocks.ENERGY_CABLE.get().defaultBlockState(), helper.getLevel(), far));
        var receive = link(helper, new BlockPos(2, 3, 1), Direction.UP, BeamMode.RECEIVE, owner);
        send.connect(receive.getBlockPos());
        // The stone gives nothing: all that moves comes through the cable, which the generator fills by itself.
        IEnergyStorage socket = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, send.getBlockPos(), Direction.SOUTH);
        helper.assertTrue(socket != null && socket.canReceive() && !socket.canExtract(), "A Send link has no socket for a cable");
        IEnergyStorage none = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, receive.getBlockPos(), Direction.DOWN);
        helper.assertTrue(none != null && !none.canReceive() && none.receiveEnergy(1_000, false) == 0, "A Receive link takes power from what is beside it");
        helper.assertTrue(socket.receiveEnergy(1_500, true) == 1_500 && send.carry() == 0, "Only looking moved power");
        // What is pushed in waits in the link, and goes out when its network next moves power.
        helper.assertTrue(socket.receiveEnergy(1_500, false) == 1_500 && send.carry() == 1_500 && held(machine) == 0, "Pushed in 1,500 and it holds " + send.carry());
        helper.assertTrue(socket.receiveEnergy(20_000, false) == 8_500 && send.carry() == 10_000 && socket.receiveEnergy(1, false) == 0, "It took in more than one tick of its level");
        pass(send);
        helper.assertTrue(send.carry() == 0 && held(machine) == 10_000, "Of 10,000 the machine got " + held(machine) + " and the link kept " + send.carry());
        helper.runAtTickTime(60, () -> {
            helper.assertTrue(held(machine) == FULL + 10_000 && source.buffer().getEnergyStored() == 0 && send.carry() == 0,
                    "Through the cables came " + held(machine) + ", the generator holds " + source.buffer().getEnergyStored() + " and the link " + send.carry());
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void energySwitchedOffInTheConfigStopsIt(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var source = source(helper, SOURCE, FULL);
        var machine = machine(helper, MACHINE);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        send.connect(link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
        WrightsConfig.ENERGY.set(false);
        try {
            pass(send);
            helper.assertTrue(held(machine) == 0 && source.buffer().getEnergyStored() == FULL, "Switched off it moved " + held(machine));
        } finally {
            WrightsConfig.ENERGY.set(true);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ reach and research

    /** A Send link on a stone, and a Receive link that hangs under a stone {@code up} blocks above it. */
    private static BeamLinkBlockEntity[] tower(GameTestHelper helper, ServerPlayer owner, int up) {
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        var send = link(helper, new BlockPos(1, 2, 1), Direction.UP, BeamMode.SEND, owner);
        helper.setBlock(new BlockPos(1, 3 + up, 1), Blocks.STONE);
        var receive = link(helper, new BlockPos(1, 2 + up, 1), Direction.DOWN, BeamMode.RECEIVE, owner);
        return new BeamLinkBlockEntity[] {send, receive};
    }

    private static void clear(GameTestHelper helper, int up) {
        helper.setBlock(new BlockPos(1, 2 + up, 1), Blocks.AIR);
        helper.setBlock(new BlockPos(1, 3 + up, 1), Blocks.AIR);
    }

    @GameTest(template = "test_empty")
    public static void itReachesThirtyTwoBlocksAndSixtyFourWithTheSecondResearch(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var links = tower(helper, owner, 33);
        try {
            helper.assertTrue(BeamLinking.click(owner, links[0]) == Result.PICKED, "The first click did not pick");
            helper.assertTrue(BeamLinking.click(owner, links[1]) == Result.TOO_FAR && links[0].targets().isEmpty(), "33 blocks is in reach without the research");
        } finally {
            clear(helper, 33);
        }
        links = tower(helper, owner, 32);
        try {
            BeamLinking.click(owner, links[0]);
            helper.assertTrue(BeamLinking.click(owner, links[1]) == Result.CONNECTED && links[0].targets().equals(List.of(links[1].getBlockPos())), "32 blocks is out of reach");
        } finally {
            clear(helper, 32);
        }
        // Research reaches a link that already stands.
        ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.STRONGER_BEAMS, 1);
        links = tower(helper, owner, 64);
        try {
            BeamLinking.click(owner, links[0]);
            helper.assertTrue(BeamLinking.click(owner, links[1]) == Result.CONNECTED, "64 blocks is out of reach with the research");
            helper.assertTrue(links[0].tier() == 2, "The link does not know its owner's research");
        } finally {
            clear(helper, 64);
        }
        links = tower(helper, owner, 65);
        try {
            BeamLinking.click(owner, links[0]);
            helper.assertTrue(BeamLinking.click(owner, links[1]) == Result.TOO_FAR, "65 blocks is in reach");
            // The third research carries more, and reaches as far as the second.
            ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.STRONGER_BEAMS, 2);
            BeamLinking.click(owner, links[0]);
            helper.assertTrue(BeamLinking.click(owner, links[1]) == Result.TOO_FAR && links[0].tier() == 3, "65 blocks is in reach with the third research");
        } finally {
            clear(helper, 65);
        }
        helper.succeed();
    }

    /** One beam at each level: 10,000, then 100,000, then 500,000 a tick. It is the research of the Send link's owner that counts. */
    @GameTest(template = "test_empty")
    public static void theSecondAndThirdResearchCarryMoreAndOnlyTheOwnersCounts(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var other = player(helper, ResearchNode.BEAM_LINKS, ResearchNode.STRONGER_BEAMS);
        Runnable back = wide();
        try {
            var source = source(helper, SOURCE, 5_000_000);
            var one = machine(helper, MACHINE);
            var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
            // The Receive link is another player's, who has all the research: that changes nothing.
            send.connect(link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, other).getBlockPos());
            pass(send);
            helper.assertTrue(held(one) == 10_000, "Without the research it got " + held(one));
            ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.STRONGER_BEAMS, 1);
            helper.assertTrue(send.lookUpTier() == 2, "The link does not know the second research");
            pass(send);
            helper.assertTrue(held(one) == 110_000, "With the second research it got " + (held(one) - 10_000));
            ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.STRONGER_BEAMS, 2);
            helper.assertTrue(send.lookUpTier() == 3, "The link does not know the third research");
            pass(send);
            helper.assertTrue(held(one) == 610_000 && source.buffer().getEnergyStored() == 5_000_000 - 610_000, "With the third research it got " + (held(one) - 110_000));
        } finally {
            back.run();
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLinkTooFarAwayWaitsAndIsNotForgotten(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var links = tower(helper, owner, 40);
        try {
            // Joined when the reach was longer, as after a change of the settings.
            links[0].connect(links[1].getBlockPos());
            pass(links[0]);
            helper.assertTrue(links[0].targets().size() == 1 && !active(links[0]) && BeamNets.size(links[0]) == 1, "A link out of reach was dropped or used");
            // One that is gone is forgotten.
            helper.setBlock(new BlockPos(1, 42, 1), Blocks.AIR);
            helper.runAfterDelay(1, () -> {
                pass(links[0]);
                helper.assertTrue(links[0].targets().isEmpty(), "It still knows a link that is gone");
                clear(helper, 40);
                helper.succeed();
            });
        } catch (RuntimeException failed) {
            clear(helper, 40);
            throw failed;
        }
    }

    @GameTest(template = "test_empty")
    public static void itIsLockedBehindItsResearch(GameTestHelper helper) {
        helper.assertTrue(ResearchCrafting.nodeFor(new ItemStack(ModBlocks.BEAM_LINK_ITEM.get())) == ResearchNode.BEAM_LINKS, "A Beam Link can be made without research");
        helper.assertTrue(ResearchNode.BEAM_LINKS.age() == 4 && ResearchNode.BEAM_LINKS.needs().equals(List.of(ResearchNode.ADVANCED_ASSEMBLER)) && ResearchNode.STRONGER_BEAMS.age() == 5
                && ResearchNode.STRONGER_BEAMS.needs().equals(List.of(ResearchNode.BEAM_LINKS)) && ResearchNode.STRONGER_BEAMS.levels() == 2,
                "The projects are not where they should be");
        helper.assertTrue(ResearchNode.BEAM_LINKS.id().equals("beam_links") && ResearchNode.STRONGER_BEAMS.stepId(1).equals("beam_links_2") && ResearchNode.STRONGER_BEAMS.stepId(2).equals("beam_links_3"),
                "The projects are saved under other names");
        helper.succeed();
    }

    // ------------------------------------------------------------------ by hand

    @GameTest(template = "test_empty")
    public static void clicksJoinAndPartLinks(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        source(helper, SOURCE, FULL);
        machine(helper, MACHINE);
        machine(helper, MACHINE_2);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        var second = link(helper, RECEIVE_2, Direction.UP, BeamMode.RECEIVE, owner);
        helper.assertTrue(BeamLinking.click(owner, send) == Result.PICKED && BeamLinking.click(owner, send) == Result.CANCELLED, "A second click on the same link did not let go");
        // Two Receive links: the first sends on to the second. The same two clicks part them.
        helper.assertTrue(BeamLinking.click(owner, receive) == Result.PICKED && BeamLinking.click(owner, second) == Result.CONNECTED && receive.targets().equals(List.of(second.getBlockPos())),
                "Two Receive links were not joined");
        BeamLinking.click(owner, receive);
        helper.assertTrue(BeamLinking.click(owner, second) == Result.DISCONNECTED && receive.targets().isEmpty() && second.targets().isEmpty(), "Two Receive links were not parted");
        // The first is always where the power comes from. The two in the other order turn the beam round.
        BeamLinking.click(owner, receive);
        helper.assertTrue(BeamLinking.click(owner, send) == Result.CONNECTED && receive.targets().equals(List.of(send.getBlockPos())) && send.targets().isEmpty(), "Receive first, then Send, beams the wrong way");
        BeamLinking.click(owner, send);
        helper.assertTrue(BeamLinking.click(owner, receive) == Result.TURNED && send.targets().equals(List.of(receive.getBlockPos())) && receive.targets().isEmpty(), "The other order did not turn the beam round");
        BeamLinking.click(owner, send);
        helper.assertTrue(BeamLinking.click(owner, second) == Result.CONNECTED && send.targets().size() == 2, "A second Receive link was not joined");
        BeamLinking.click(owner, send);
        helper.assertTrue(BeamLinking.click(owner, receive) == Result.DISCONNECTED && send.targets().equals(List.of(second.getBlockPos())), "The same two clicks did not part them");
        // A picked link that is broken before the second click.
        BeamLinking.click(owner, second);
        helper.setBlock(RECEIVE_2, Blocks.AIR);
        helper.assertTrue(BeamLinking.click(owner, send) == Result.GONE, "A link that is gone was joined");
        helper.assertTrue(BeamLinking.click(owner, send) == Result.CANCELLED, "After that the click had not picked the link");
        helper.succeed();
    }

    /** Two Send links are joined like any two links. The beam is the one's that was clicked first, and there is only ever one. */
    @GameTest(template = "test_empty")
    public static void clicksJoinTwoSendLinksIntoAChain(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        source(helper, SOURCE, FULL);
        helper.setBlock(new BlockPos(1, 1, 2), Blocks.STONE);
        var machine = machine(helper, MACHINE);
        var first = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var second = link(helper, new BlockPos(1, 2, 2), Direction.UP, BeamMode.SEND, owner);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        BeamLinking.click(owner, first);
        helper.assertTrue(BeamLinking.click(owner, second) == Result.CONNECTED && first.targets().equals(List.of(second.getBlockPos())) && second.targets().isEmpty(),
                "Two Send links were not joined, or the beam is not the first one's");
        BeamLinking.click(owner, second);
        helper.assertTrue(BeamLinking.click(owner, receive) == Result.CONNECTED && BeamNets.size(first) == 3, "The chain has " + BeamNets.size(first) + " links");
        pass(first);
        helper.assertTrue(held(machine) == 10_000, "Over the chain came " + held(machine));
        // The other way round turns the beam: there is never a second one back. The generator's power now goes nowhere.
        BeamLinking.click(owner, second);
        helper.assertTrue(BeamLinking.click(owner, first) == Result.TURNED && first.targets().isEmpty() && second.targets().equals(List.of(receive.getBlockPos(), first.getBlockPos())),
                "The same two clicks, the other way round, did not turn the beam");
        pass(first);
        helper.assertTrue(held(machine) == 10_000 && BeamNets.size(first) == 3, "Power went back over a beam");
        BeamLinking.click(owner, second);
        helper.assertTrue(BeamLinking.click(owner, first) == Result.DISCONNECTED, "The same two clicks did not part them");
        pass(first);
        helper.assertTrue(held(machine) == 10_000 && BeamNets.size(first) == 1 && BeamNets.size(second) == 2, "Power went over a beam that is gone");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theControllerJoinsAndPartsLinksInLinkMode(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        source(helper, SOURCE, FULL);
        machine(helper, MACHINE);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        BlockPos from = send.getBlockPos();
        BlockPos to = receive.getBlockPos();
        owner.setPos(from.getX() + 1.5, from.getY(), from.getZ() - 1.5);
        DigitalBinder.bind(owner, from, false);
        helper.assertTrue(!BeamLinking.picking(owner), "A link was picked with no controller in the hand");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        owner.setPos(from.getX() + 0.5, from.getY() + 40, from.getZ() + 0.5);
        DigitalBinder.bind(owner, from, false);
        helper.assertTrue(!BeamLinking.picking(owner), "A link was picked from 40 blocks away");
        owner.setPos(from.getX() + 1.5, from.getY(), from.getZ() - 1.5);
        DigitalBinder.bind(owner, from, false);
        helper.assertTrue(BeamLinking.picking(owner), "The controller did not pick the link");
        DigitalBinder.bind(owner, to, false);
        helper.assertTrue(!BeamLinking.picking(owner) && send.targets().equals(List.of(to)), "The controller did not join them");
        DigitalBinder.bind(owner, from, false);
        DigitalBinder.bind(owner, to, false);
        helper.assertTrue(!BeamLinking.picking(owner) && send.targets().isEmpty(), "The same two clicks did not part them");
        // One with the controller, the other with empty hands.
        DigitalBinder.bind(owner, from, false);
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(BeamLinking.click(owner, receive) == Result.CONNECTED, "Empty hands did not finish what the controller began");
        // Letting go forgets the pick and changes nothing else.
        BeamLinking.click(owner, send);
        BeamLinking.letGo(owner);
        helper.assertTrue(!BeamLinking.picking(owner) && send.targets().equals(List.of(to)), "It did not let go, or it parted the links");
        helper.assertTrue(BeamLinking.click(owner, receive) == Result.PICKED, "The click after that was not a new pick");
        BeamLinking.letGo(owner);
        helper.succeed();
    }

    /** What a real player's game sends and is told: once when a pick starts and once when it ends. */
    @GameTest(template = "test_empty")
    public static void aPlayersGameIsToldOfThePick(GameTestHelper helper) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        try {
            var owner = guest.player();
            source(helper, SOURCE, FULL);
            machine(helper, MACHINE);
            var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
            var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
            BlockPos from = send.getBlockPos();
            owner.setPos(from.getX() + 1.5, from.getY(), from.getZ() - 1.5);
            told(guest);
            ItemStack controller = new ItemStack(ModItems.CONTROLLER.get());
            // In the main hand the message picks, and the click the game sends of itself does nothing.
            owner.setItemInHand(InteractionHand.MAIN_HAND, controller);
            guest.send(new BlueprintPayloads.BindDigital(from, false));
            use(helper, owner, from, InteractionHand.MAIN_HAND);
            helper.assertTrue(BeamLinking.picking(owner), "Not one pick with the controller in the main hand");
            helper.assertTrue(told(guest).equals(List.of(true)), "Their game was not told once that a link is picked");
            guest.send(new BeamPayloads.LetGo());
            helper.assertTrue(!BeamLinking.picking(owner) && told(guest).equals(List.of(false)), "Their game could not let go");
            guest.send(new BeamPayloads.LetGo());
            helper.assertTrue(told(guest).isEmpty(), "Told of a pick that was not there");
            // In the other hand the click is the link's own.
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            owner.setItemInHand(InteractionHand.OFF_HAND, controller);
            use(helper, owner, from, InteractionHand.MAIN_HAND);
            helper.assertTrue(BeamLinking.picking(owner) && told(guest).equals(List.of(true)), "Not one pick with the controller in the other hand");
            guest.send(new BlueprintPayloads.BindDigital(receive.getBlockPos(), false));
            helper.assertTrue(send.targets().equals(List.of(receive.getBlockPos())) && told(guest).equals(List.of(false)), "Not told that the pick ended when they were joined");
            BeamLinking.click(owner, send);
            BeamLinking.change(owner, receive);
            helper.assertTrue(told(guest).equals(List.of(true, false)), "Not told that the pick ended when a link was changed");
        } finally {
            guest.leave();
        }
        helper.assertTrue(!BeamLinking.picking(guest.player()), "The pick is kept for a player who left");
        helper.succeed();
    }

    private static void use(GameTestHelper helper, ServerPlayer player, BlockPos at, InteractionHand hand) {
        player.gameMode.useItemOn(player, helper.getLevel(), player.getItemInHand(hand), hand, new BlockHitResult(at.getCenter(), Direction.NORTH, at, false));
    }

    /** What their game has been told of picks since the last time. */
    private static List<Boolean> told(WrightsGameTestsSpectator.Guest guest) {
        guest.sent().runPendingTasks();
        List<Boolean> picks = new java.util.ArrayList<>();
        for (Object message : guest.sent().outboundMessages()) {
            if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom && custom.payload() instanceof BeamPayloads.Picked picked) {
                picks.add(picked.on());
            }
        }
        guest.sent().outboundMessages().clear();
        return picks;
    }

    @GameTest(template = "test_empty")
    public static void sneakClickChangesSendToReceiveAndItsOwnBeamsGo(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        source(helper, SOURCE, FULL);
        var machine = machine(helper, MACHINE);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        send.connect(receive.getBlockPos());
        BeamLinking.change(owner, send);
        helper.assertTrue(send.mode() == BeamMode.RECEIVE && send.targets().isEmpty() && WrightsGameTestsHelp.blockEntity(helper, SEND) == send, "It did not become a Receive link");
        pass(send);
        helper.assertTrue(held(machine) == 0, "A Receive link sent power");
        BeamLinking.change(owner, send);
        helper.assertTrue(send.mode() == BeamMode.SEND && send.targets().isEmpty(), "It did not become a Send link again");
        // A Receive link that becomes a Send link keeps the beam another link has to it: the two are a row now, and it
        // still fills its own machine.
        send.connect(receive.getBlockPos());
        BeamLinking.change(owner, receive);
        pass(send);
        helper.assertTrue(send.targets().equals(List.of(receive.getBlockPos())) && BeamNets.size(send) == 2 && held(machine) == 10_000, "The beam to a link that now sends is gone, or the machine got " + held(machine));
        // And when it receives again, the power still comes. The machine has had what it takes in this tick, so it may take more now.
        BeamLinking.change(owner, receive);
        Runnable back = wide();
        try {
            pass(send);
        } finally {
            back.run();
        }
        helper.assertTrue(held(machine) == 20_000, "Back as a Receive link the machine holds " + held(machine));
        helper.succeed();
    }

    /** Older versions stopped at sixteen. */
    @GameTest(template = "test_empty")
    public static void aSendLinkHasNoLimitOfLinks(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        var send = link(helper, new BlockPos(1, 2, 1), Direction.UP, BeamMode.SEND, owner);
        // A column of stones over it with a Receive link on each side of each.
        int made = 0;
        for (int y = 3; y < 13; y++) {
            helper.setBlock(new BlockPos(1, y, 1), Blocks.STONE);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                var receive = link(helper, new BlockPos(1, y, 1).relative(side), side, BeamMode.RECEIVE, owner);
                BeamLinking.click(owner, send);
                Result joined = BeamLinking.click(owner, receive);
                made++;
                helper.assertTrue(joined == Result.CONNECTED, "Link " + made + " was " + joined);
            }
        }
        helper.assertTrue(made == 40 && send.targets().size() == 40 && BeamNets.size(send) == 41, "It is joined to " + send.targets().size());
        for (int y = 3; y < 13; y++) {
            helper.setBlock(new BlockPos(1, y, 1), Blocks.AIR);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ the block

    @GameTest(template = "test_empty")
    public static void itSitsOnEveryFaceAndComesOffWithItsBlock(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        BlockPos middle = new BlockPos(1, 2, 1);
        helper.setBlock(middle, Blocks.STONE);
        for (Direction side : Direction.values()) {
            var link = link(helper, middle.relative(side), side, BeamMode.SEND, owner);
            helper.assertTrue(link.getBlockState().canSurvive(helper.getLevel(), link.getBlockPos()) && BeamLinkBlock.host(link.getBlockState(), link.getBlockPos())
                    .equals(helper.absolutePos(middle)), "It does not sit on the " + side + " face");
        }
        // Not in the air and not on another link.
        var state = ModBlocks.BEAM_LINK.get().defaultBlockState();
        BlockPos air = helper.absolutePos(new BlockPos(0, 2, 0)).above(10);
        helper.assertTrue(!state.canSurvive(helper.getLevel(), air), "It stays in the air, on " + helper.getLevel().getBlockState(air.below()));
        helper.assertTrue(!state.canSurvive(helper.getLevel(), helper.absolutePos(middle).above(2)), "It sits on another link");
        helper.getLevel().destroyBlock(helper.absolutePos(middle), false);
        helper.runAfterDelay(2, () -> {
            for (Direction side : Direction.values()) {
                helper.assertTrue(helper.getBlockState(middle.relative(side)).isAir(), "The link on the " + side + " face stayed when its block went");
            }
            int dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(middle)).inflate(2.5)).stream()
                    .filter(item -> item.getItem().is(ModBlocks.BEAM_LINK_ITEM.get())).mapToInt(item -> item.getItem().getCount()).sum();
            helper.assertTrue(dropped == 6, "Six links dropped " + dropped + " items");
            helper.succeed();
        });
    }

    /** Its arms move for ten ticks, and it stays sunk as deep in the machine as before. */
    @GameTest(template = "test_empty")
    public static void itsArmsFoldWhenItChangesAndItStaysInItsMachine(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        source(helper, SOURCE, 0);
        var link = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var level = helper.getLevel();
        var shape = link.getBlockState().getShape(level, link.getBlockPos()).bounds();
        helper.assertTrue(shape.maxZ > 1.0, "It is not sunk into the generator: " + shape);
        helper.assertTrue(link.fold(100) == 1.0F, "The arms of a new Send link are not in");
        BeamLinking.change(owner, link);
        helper.assertTrue(WrightsGameTestsHelp.blockEntity(helper, SEND) == link && link.mode() == BeamMode.RECEIVE, "It is not the same link");
        helper.assertTrue(link.getBlockState().getShape(level, link.getBlockPos()).bounds().equals(shape), "It moved when it changed");
        float last = link.fold(100);
        helper.assertTrue(last == 1.0F, "The arms jumped to " + last);
        for (int tick = 101; tick <= 110; tick++) {
            float now = link.fold(tick);
            helper.assertTrue(now < last, "At tick " + tick + " the arms are at " + now + " after " + last);
            last = now;
        }
        helper.assertTrue(last < 0.001F && link.fold(111) == 0.0F, "The arms of a Receive link stop at " + last);
        // Changed back halfway: they turn round from where they are.
        BeamLinking.change(owner, link);
        float half = link.fold(116);
        helper.assertTrue(half > 0.4F && half < 0.6F, "Halfway in they are at " + half);
        BeamLinking.change(owner, link);
        helper.assertTrue(link.fold(116) == half && link.fold(118) < half && link.fold(122) == 0.0F, "They did not turn round");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void itDoesNotSitOnAClosedSideOfAMachine(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = new BlockPos(1, 1, 1);
        for (var machine : List.of(ModBlocks.WRIGHTPORT.get(), ModBlocks.CRYSTAL_GENERATOR.get(), ModBlocks.CRYSTAL_GROWER.get())) {
            boolean tall = machine != ModBlocks.CRYSTAL_GROWER.get();
            helper.setBlock(at, machine.defaultBlockState());
            if (tall) {
                helper.setBlock(at.above(), machine.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                sits(helper, level, at, side, tall);
                if (tall) {
                    sits(helper, level, at.above(), side, false);
                }
            }
            sits(helper, level, tall ? at.above() : at, Direction.UP, machine == ModBlocks.CRYSTAL_GENERATOR.get());
            sits(helper, level, at, Direction.DOWN, true);
            helper.setBlock(at.above(), Blocks.AIR);
            helper.setBlock(at, Blocks.AIR);
        }
        helper.succeed();
    }

    private static void sits(GameTestHelper helper, Level level, BlockPos machine, Direction side, boolean open) {
        var link = ModBlocks.BEAM_LINK.get().defaultBlockState().setValue(BeamLinkBlock.FACING, side);
        helper.assertTrue(link.canSurvive(level, helper.absolutePos(machine).relative(side)) == open,
                "A link on the " + side + " side of " + helper.getBlockState(machine) + (open ? " comes off" : " stays"));
    }

    @GameTest(template = "test_empty")
    public static void itsLinksAndItsOwnerAreSaved(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        source(helper, SOURCE, FULL);
        machine(helper, MACHINE);
        machine(helper, MACHINE_2);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        send.connect(link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
        send.connect(link(helper, RECEIVE_2, Direction.UP, BeamMode.RECEIVE, owner).getBlockPos());
        pass(send);
        tick(send);
        var registries = helper.getLevel().registryAccess();
        var back = new BeamLinkBlockEntity(send.getBlockPos(), send.getBlockState());
        back.setLevel(helper.getLevel());
        Levels.load(back, send.saveWithoutMetadata(registries), registries);
        helper.assertTrue(back.targets().equals(send.targets()) && back.targets().size() == 2 && owner.getUUID().equals(back.owner()), "Loaded " + back.targets());
        // What the client is told: where the beams go and which carry power.
        var shown = new BeamLinkBlockEntity(send.getBlockPos(), send.getBlockState());
        shown.setLevel(helper.getLevel());
        Levels.load(shown, send.getUpdateTag(registries), registries);
        helper.assertTrue(shown.targets().equals(send.targets()) && shown.tier() == 1, "The client is told " + shown.targets());
        helper.runAfterDelay(2, () -> {
            var later = new BeamLinkBlockEntity(send.getBlockPos(), send.getBlockState());
            later.setLevel(helper.getLevel());
            Levels.load(later, send.getUpdateTag(registries), registries);
            helper.assertTrue(later.live(helper.absolutePos(RECEIVE)) && later.live(helper.absolutePos(RECEIVE_2)), "The client is not told which beams carry power");
            helper.succeed();
        });
    }
}
