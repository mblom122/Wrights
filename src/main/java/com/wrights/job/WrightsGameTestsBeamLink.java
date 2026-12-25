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
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamLinking;
import com.wrights.power.BeamLinking.Result;
import com.wrights.power.BeamMode;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.power.EnergyCableBlock;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.storage.DigitalBinder;

/** The Beam Link: what a Send link takes and where it goes, how links are joined by hand, its reach and its limit. */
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
        CoalGeneratorBlockEntity generator = helper.getBlockEntity(at);
        generator.buffer().add(energy);
        return generator;
    }

    /** A machine that takes power and uses none while it has nothing to work on. */
    private static ResearchLabBlockEntity machine(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.RESEARCH_LAB.get());
        return helper.getBlockEntity(at);
    }

    private static BeamLinkBlockEntity link(GameTestHelper helper, BlockPos at, Direction facing, BeamMode mode, ServerPlayer owner) {
        helper.setBlock(at, ModBlocks.BEAM_LINK.get().defaultBlockState().setValue(BeamLinkBlock.FACING, facing).setValue(BeamLinkBlock.MODE, mode));
        BeamLinkBlockEntity link = helper.getBlockEntity(at);
        link.claim(owner);
        return link;
    }

    private static void tick(BeamLinkBlockEntity link) {
        BeamLinkBlockEntity.serverTick(link.getLevel(), link.getBlockPos(), link.getBlockState(), link);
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
        helper.assertTrue(WrightsConfig.beamLinkPerTick(1) == 4_000 && WrightsConfig.beamLinkRange(1) == 32 && WrightsConfig.beamLinkPerTick(2) == 16_000
                && WrightsConfig.beamLinkRange(2) == 64 && WrightsConfig.beamLinkMostLinks() == 16, "The settings are not the standard ones");
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var source = source(helper, SOURCE, FULL);
        var machine = machine(helper, MACHINE);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        tick(send);
        helper.assertTrue(held(machine) == 0 && source.buffer().getEnergyStored() == FULL && !active(send), "Power went before they were joined");
        send.connect(receive.getBlockPos());
        tick(send);
        tick(receive);
        helper.assertTrue(held(machine) == 4_000 && source.buffer().getEnergyStored() == FULL - 4_000, "After a tick the machine holds " + held(machine));
        helper.assertTrue(active(send) && active(receive) && send.live(receive.getBlockPos()), "The tips are dark while power goes through");
        helper.assertTrue(send.carry() == 0, "It kept " + send.carry());
        // The same tick again moves nothing more: 4,000 is its limit for a tick.
        tick(send);
        helper.assertTrue(held(machine) == 4_000, "A second go in the same tick came to " + held(machine));
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void itBeamsFourThousandATickAndGoesDarkWhenThePowerEnds(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var source = source(helper, SOURCE, FULL);
        var machine = machine(helper, MACHINE);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        send.connect(receive.getBlockPos());
        int[] at = new int[1];
        helper.runAtTickTime(3, () -> at[0] = held(machine));
        helper.runAtTickTime(13, () -> {
            helper.assertTrue(held(machine) - at[0] == 40_000, "Ten ticks moved " + (held(machine) - at[0]));
            helper.assertTrue(held(machine) + source.buffer().getEnergyStored() == FULL, "Power was made or lost on the way");
        });
        helper.runAtTickTime(45, () -> {
            helper.assertTrue(held(machine) == FULL && source.buffer().getEnergyStored() == 0, "All of it should be over: " + held(machine));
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
        var source = source(helper, SOURCE, FULL);
        var one = machine(helper, MACHINE);
        var two = machine(helper, MACHINE_2);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        send.connect(link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
        send.connect(link(helper, RECEIVE_2, Direction.UP, BeamMode.RECEIVE, owner).getBlockPos());
        tick(send);
        helper.assertTrue(held(one) == 2_000 && held(two) == 2_000, "They got " + held(one) + " and " + held(two));
        // One of them has room for only 500 more.
        one.power().set(one.power().getMaxEnergyStored() - 500);
        int before = held(two);
        helper.runAfterDelay(1, () -> {
            tick(send);
            helper.assertTrue(held(one) == one.power().getMaxEnergyStored() && held(two) - before == 3_500, "The other got " + (held(two) - before));
            helper.runAfterDelay(1, () -> {
                tick(send);
                helper.assertTrue(held(two) - before == 7_500, "With one full the other got " + (held(two) - before - 3_500));
                helper.assertTrue(source.buffer().getEnergyStored() == FULL - 4_000 - 4_000 - 4_000, "The generator holds " + source.buffer().getEnergyStored());
                helper.succeed();
            });
        });
    }

    @GameTest(template = "test_empty")
    public static void twoSendLinksFeedOneReceiveLink(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        source(helper, SOURCE, FULL);
        source(helper, new BlockPos(0, 1, 2), FULL);
        var machine = machine(helper, MACHINE);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        var first = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        // The second sits on top of the other generator. The two generators touch and even out, which changes nothing here.
        var second = link(helper, new BlockPos(0, 2, 2), Direction.UP, BeamMode.SEND, owner);
        first.connect(receive.getBlockPos());
        second.connect(receive.getBlockPos());
        tick(first);
        tick(second);
        helper.assertTrue(held(machine) == 8_000, "Two Send links gave " + held(machine));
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
        tick(send);
        helper.assertTrue(source.buffer().getEnergyStored() == FULL && send.carry() == 0 && !active(send), "It took power nobody had room for");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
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
        helper.assertTrue(socket.receiveEnergy(1_500, true) == 1_500 && held(machine) == 0, "Only looking moved power");
        helper.assertTrue(socket.receiveEnergy(1_500, false) == 1_500 && held(machine) == 1_500, "Pushed in 1,500 and the machine holds " + held(machine));
        helper.assertTrue(socket.receiveEnergy(9_000, false) == 2_500 && held(machine) == 4_000, "It took more than its limit for a tick");
        helper.runAtTickTime(20, () -> {
            helper.assertTrue(held(machine) > 4_000 && held(machine) + source.buffer().getEnergyStored() == FULL + 4_000,
                    "Through the cables came " + held(machine) + ", and the generator holds " + source.buffer().getEnergyStored());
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
            tick(send);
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
        ResearchLedger.get(helper.getLevel().getServer()).finish(owner.getUUID(), ResearchNode.BEAM_LINKS_2);
        links = tower(helper, owner, 64);
        try {
            BeamLinking.click(owner, links[1]);
            helper.assertTrue(BeamLinking.click(owner, links[0]) == Result.CONNECTED, "64 blocks is out of reach with the research");
            helper.assertTrue(links[0].tier() == 2, "The link does not know its owner's research");
        } finally {
            clear(helper, 64);
        }
        links = tower(helper, owner, 65);
        try {
            BeamLinking.click(owner, links[0]);
            helper.assertTrue(BeamLinking.click(owner, links[1]) == Result.TOO_FAR, "65 blocks is in reach");
        } finally {
            clear(helper, 65);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theSecondResearchBeamsSixteenThousandAndOnlyTheOwnersCounts(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS, ResearchNode.BEAM_LINKS_2);
        var other = player(helper, ResearchNode.BEAM_LINKS);
        source(helper, SOURCE, FULL);
        var one = machine(helper, MACHINE);
        var two = machine(helper, MACHINE_2);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        // The Receive links are another player's: it is the Send link's owner that counts.
        send.connect(link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, other).getBlockPos());
        send.connect(link(helper, RECEIVE_2, Direction.UP, BeamMode.RECEIVE, other).getBlockPos());
        tick(send);
        helper.assertTrue(held(one) == 8_000 && held(two) == 8_000, "With the research they got " + held(one) + " and " + held(two));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLinkTooFarAwayWaitsAndIsNotForgotten(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var links = tower(helper, owner, 40);
        try {
            // Joined when the reach was longer, as after a change of the settings.
            links[0].connect(links[1].getBlockPos());
            tick(links[0]);
            helper.assertTrue(links[0].targets().size() == 1 && !active(links[0]), "A link out of reach was dropped or used");
            // One that is gone is forgotten.
            helper.setBlock(new BlockPos(1, 42, 1), Blocks.AIR);
            helper.runAfterDelay(1, () -> {
                tick(links[0]);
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
        helper.assertTrue(ResearchNode.BEAM_LINKS.age() == 4 && ResearchNode.BEAM_LINKS.needs().equals(List.of(ResearchNode.ADVANCED_ASSEMBLER)) && ResearchNode.BEAM_LINKS_2.age() == 5
                && ResearchNode.BEAM_LINKS_2.needs().equals(List.of(ResearchNode.BEAM_LINKS)), "The two projects are not where they should be");
        helper.assertTrue(ResearchNode.BEAM_LINKS.id().equals("beam_links") && ResearchNode.BEAM_LINKS_2.id().equals("beam_links_2"), "The projects are saved under other names");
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
        helper.assertTrue(BeamLinking.click(owner, receive) == Result.PICKED && BeamLinking.click(owner, second) == Result.SAME_KIND && send.targets().isEmpty(),
                "Two Receive links were joined");
        // Either one first.
        BeamLinking.click(owner, receive);
        helper.assertTrue(BeamLinking.click(owner, send) == Result.CONNECTED, "Receive first, then Send, did not join");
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
        DigitalBinder.bind(owner, to, false);
        DigitalBinder.bind(owner, from, false);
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
    public static void sneakClickChangesSendToReceiveAndItsLinksGo(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        source(helper, SOURCE, FULL);
        var machine = machine(helper, MACHINE);
        var send = link(helper, SEND, Direction.NORTH, BeamMode.SEND, owner);
        var receive = link(helper, RECEIVE, Direction.NORTH, BeamMode.RECEIVE, owner);
        send.connect(receive.getBlockPos());
        BeamLinking.change(owner, send);
        helper.assertTrue(send.mode() == BeamMode.RECEIVE && send.targets().isEmpty() && helper.getBlockEntity(SEND) == send, "It did not become a Receive link");
        tick(send);
        helper.assertTrue(held(machine) == 0, "A Receive link sent power");
        BeamLinking.change(owner, send);
        helper.assertTrue(send.mode() == BeamMode.SEND && send.targets().isEmpty(), "It did not become a Send link again");
        // A Receive link that becomes a Send link is forgotten by the Send link that fed it.
        send.connect(receive.getBlockPos());
        BeamLinking.change(owner, receive);
        helper.runAfterDelay(1, () -> {
            tick(send);
            helper.assertTrue(send.targets().isEmpty() && held(machine) == 0, "It still beams to a link that now sends");
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void aSendLinkIsFullAtSixteen(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        var send = link(helper, new BlockPos(1, 2, 1), Direction.UP, BeamMode.SEND, owner);
        // A column of stones beside it with a Receive link on each side of each.
        int made = 0;
        Result last = null;
        for (int y = 3; y < 9 && made < 17; y++) {
            helper.setBlock(new BlockPos(1, y, 1), Blocks.STONE);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (made == 17) {
                    break;
                }
                var receive = link(helper, new BlockPos(1, y, 1).relative(side), side, BeamMode.RECEIVE, owner);
                BeamLinking.click(owner, send);
                last = BeamLinking.click(owner, receive);
                made++;
                if (made <= 16) {
                    helper.assertTrue(last == Result.CONNECTED, "Link " + made + " was not joined");
                }
            }
        }
        helper.assertTrue(made == 17 && last == Result.FULL && send.targets().size() == 16, "The seventeenth was " + last);
        for (int y = 3; y < 9; y++) {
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
        helper.assertTrue(helper.getBlockEntity(SEND) == link && link.mode() == BeamMode.RECEIVE, "It is not the same link");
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
        tick(send);
        var registries = helper.getLevel().registryAccess();
        var back = new BeamLinkBlockEntity(send.getBlockPos(), send.getBlockState());
        back.setLevel(helper.getLevel());
        back.loadWithComponents(send.saveWithoutMetadata(registries), registries);
        helper.assertTrue(back.targets().equals(send.targets()) && back.targets().size() == 2 && owner.getUUID().equals(back.owner()), "Loaded " + back.targets());
        // What the client is told: where the beams go and which carry power.
        var shown = new BeamLinkBlockEntity(send.getBlockPos(), send.getBlockState());
        shown.setLevel(helper.getLevel());
        shown.loadWithComponents(send.getUpdateTag(registries), registries);
        helper.assertTrue(shown.targets().equals(send.targets()) && shown.tier() == 1, "The client is told " + shown.targets());
        helper.runAfterDelay(2, () -> {
            var later = new BeamLinkBlockEntity(send.getBlockPos(), send.getBlockState());
            later.setLevel(helper.getLevel());
            later.loadWithComponents(send.getUpdateTag(registries), registries);
            helper.assertTrue(later.live(helper.absolutePos(RECEIVE)) && later.live(helper.absolutePos(RECEIVE_2)), "The client is not told which beams carry power");
            helper.succeed();
        });
    }
}
