package com.wrights.job;

import static com.wrights.job.WrightsGameTestsBeamNet.active;
import static com.wrights.job.WrightsGameTestsBeamNet.guarded;
import static com.wrights.job.WrightsGameTestsBeamNet.held;
import static com.wrights.job.WrightsGameTestsBeamNet.player;
import static com.wrights.job.WrightsGameTestsBeamNet.reload;
import static com.wrights.job.WrightsGameTestsBeamNet.stronger;
import static com.wrights.job.WrightsGameTestsBeamNet.tick;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.item.ModItems;
import com.wrights.job.WrightsGameTestsBeamNet.Column;
import com.wrights.network.BeamPayloads;
import com.wrights.platform.Chunks;
import com.wrights.platform.Levels;
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamLinking;
import com.wrights.power.BeamLinking.Result;
import com.wrights.power.BeamMode;
import com.wrights.power.BeamNets;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.research.ResearchNode;
import com.wrights.storage.DigitalBinder;
import com.wrights.storage.DigitalLink;

/**
 * Receive links that send on: the order machines are filled in, how they are joined by hand, rings, chunks that are not loaded, and
 * clearing the links of a block with a middle-click. All the counts are exact.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsBeamChain {
    private static final int FULL = 100_000;

    private WrightsGameTestsBeamChain() {
    }

    /** A generator at the bottom with a Send link, and machines above it, each with a Receive link that nothing is joined to yet. */
    private static final class Rig {
        final Column column;
        final CoalGeneratorBlockEntity source;
        final BeamLinkBlockEntity send;
        final List<ResearchLabBlockEntity> machines = new ArrayList<>();
        final List<BeamLinkBlockEntity> links = new ArrayList<>();

        Rig(Column column, ServerPlayer owner, int energy, int count) {
            this.column = column;
            source = column.generator(1, energy);
            send = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            for (int i = 0; i < count; i++) {
                machines.add(column.machine(3 + 2 * i));
                links.add(column.link(3 + 2 * i, Direction.NORTH, BeamMode.RECEIVE, owner));
            }
        }

        BeamLinkBlockEntity link(int number) {
            return links.get(number - 1);
        }

        BlockPos at(int number) {
            return link(number).getBlockPos();
        }

        /** Leaves machine {@code number} room for only that much. */
        void room(int number, int room) {
            var power = machines.get(number - 1).power();
            power.set(power.getMaxEnergyStored() - room);
        }

        /** What each machine gets when the generator holds {@code energy} and nothing else. */
        List<Integer> pass(int energy) {
            source.buffer().take(Integer.MAX_VALUE);
            source.buffer().add(energy);
            int[] before = machines.stream().mapToInt(WrightsGameTestsBeamNet::held).toArray();
            BeamNets.pass(send);
            List<Integer> got = new ArrayList<>();
            int sum = 0;
            for (int i = 0; i < before.length; i++) {
                got.add(held(machines.get(i)) - before[i]);
                sum += got.get(i);
            }
            column.helper.assertTrue(held(source) + send.carry() + sum == energy, "Power was made or lost: " + energy + " became " + held(source) + ", " + send.carry() + " and " + got);
            return got;
        }
    }

    private static void got(GameTestHelper helper, List<Integer> got, Integer... wanted) {
        helper.assertTrue(got.equals(Arrays.asList(wanted)), "The machines got " + got + " and not " + Arrays.toString(wanted));
    }

    // ------------------------------------------------------------------ who gets what

    @GameTest(template = "test_empty")
    public static void aLineFillsTheFirstMachineBeforeTheNext(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var rig = new Rig(column, owner, 0, 3);
            rig.send.connect(rig.at(1));
            rig.link(1).connect(rig.at(2));
            rig.link(2).connect(rig.at(3));
            helper.assertTrue(BeamNets.size(rig.send) == 4 && BeamNets.size(rig.link(3)) == 4, "The line is a network of " + BeamNets.size(rig.send));
            got(helper, rig.pass(9_000), 9_000, 0, 0);
            rig.room(1, 2_000);
            // All the way to the second in the same tick.
            got(helper, rig.pass(9_000), 2_000, 7_000, 0);
            rig.room(2, 500);
            got(helper, rig.pass(9_000), 0, 500, 8_500);
            // One beam into the line, so no more than one beam carries.
            got(helper, rig.pass(50_000), 0, 0, 10_000);
            rig.room(3, 0);
            got(helper, rig.pass(9_000), 0, 0, 0);
            helper.assertTrue(rig.links.stream().allMatch(link -> link.carry() == 0), "A Receive link on the way kept power");
        });
        column.clear();
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLineThatPartsSharesWhatIsLeftEvenly(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            // The Send link to 1 and to 5; 1 on to 2 and 3; 3 on to 4.
            var rig = new Rig(column, owner, 0, 5);
            rig.send.connect(rig.at(1));
            rig.link(1).connect(rig.at(2));
            rig.link(1).connect(rig.at(3));
            rig.link(3).connect(rig.at(4));
            rig.room(5, 0);
            rig.room(1, 1_000);
            got(helper, rig.pass(9_000), 1_000, 4_000, 4_000, 0, 0);
            rig.room(3, 1_000);
            got(helper, rig.pass(9_000), 0, 4_500, 1_000, 3_500, 0);
            // A branch that is full leaves its share to the other.
            rig.room(4, 0);
            got(helper, rig.pass(9_000), 0, 9_000, 0, 0, 0);
            // The Send link shares evenly between the whole line and the one beside it.
            rig.machines.forEach(machine -> machine.power().set(0));
            rig.room(1, 1_000);
            rig.send.connect(rig.at(5));
            got(helper, rig.pass(8_000), 1_000, 1_500, 1_500, 0, 4_000);
            // What does not divide goes round.
            rig.room(1, 0);
            rig.room(5, 0);
            int[] sum = new int[2];
            for (int go = 0; go < 4; go++) {
                var got = rig.pass(1);
                sum[0] += got.get(1);
                sum[1] += got.get(2);
            }
            helper.assertTrue(sum[0] == 2 && sum[1] == 2, "Of four times one they got " + sum[0] + " and " + sum[1]);
        });
        column.clear();
        helper.succeed();
    }

    /** Two generators into one Receive link, and one more at the end of the line: all of them count, and none is fed by the line. */
    @GameTest(template = "test_empty")
    public static void moreSendLinksIntoALineAllHelp(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var rig = new Rig(column, owner, 6_000, 2);
            var second = column.generator(9, 6_000);
            var third = column.generator(11, 1_000);
            rig.send.connect(rig.at(1));
            column.link(9, Direction.NORTH, BeamMode.SEND, owner).connect(rig.at(1));
            rig.link(1).connect(rig.at(2));
            var end = column.link(11, Direction.NORTH, BeamMode.SEND, owner);
            end.connect(rig.at(2));
            rig.room(1, 3_000);
            BeamNets.pass(end);
            helper.assertTrue(held(rig.machines.get(1)) == 10_000 && held(third) == 0 && held(rig.source) + held(second) == 0, "The second machine got " + held(rig.machines.get(1))
                    + ", and the generators hold " + held(rig.source) + ", " + held(second) + " and " + held(third));
            // With the first full and the last nearly so, the end's own generator is used and nothing goes back up the line.
            rig.room(1, 5_000);
            rig.room(2, 400);
            third.buffer().add(1_000);
            BeamNets.pass(end);
            helper.assertTrue(held(third) == 600 && held(rig.machines.get(0)) == rig.machines.get(0).power().getMaxEnergyStored() - 5_000, "Power went back up the line");
        });
        column.clear();
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void theLineShowsWhereThePowerGoes(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        var rig = new Rig(column, owner, FULL, 3);
        rig.send.connect(rig.at(1));
        rig.link(1).connect(rig.at(2));
        rig.link(1).connect(rig.at(3));
        // The first takes 4,000 a tick, as its power is used up; the second has no room, the third all of it.
        helper.onEachTick(() -> {
            rig.room(1, 4_000);
            rig.room(2, 0);
            rig.machines.get(2).power().set(0);
            rig.source.buffer().add(FULL);
        });
        helper.runAtTickTime(60, () -> {
            guarded(column, () -> {
                var first = rig.link(1);
                helper.assertTrue(active(first) && active(rig.link(3)) && !active(rig.link(2)), "The wrong links are lit");
                helper.assertTrue(rig.send.live(rig.at(1)) && first.live(rig.at(3)) && !first.live(rig.at(2)), "The wrong beams are lit");
                helper.assertTrue(first.rate() == 10_000 && first.rateOn() == 6_000 && rig.link(3).rate() == 6_000 && rig.link(3).rateOn() == 0,
                        "The first says " + first.rate() + " with " + first.rateOn() + " sent on, and the third " + rig.link(3).rate());
                var registries = helper.getLevel().registryAccess();
                var shown = new BeamLinkBlockEntity(first.getBlockPos(), first.getBlockState());
                Levels.load(shown, first.getUpdateTag(registries), registries);
                helper.assertTrue(shown.targets().equals(first.targets()) && shown.live(rig.at(3)) && !shown.live(rig.at(2)), "The client is not told of its beams");
            });
            column.clear();
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ joining by hand

    /** The first click is where the power comes from and the second where it goes, for each two kinds of links. */
    @GameTest(template = "test_empty")
    public static void theFirstClickIsFromAndTheSecondIsTo(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            for (BeamMode first : BeamMode.values()) {
                for (BeamMode second : BeamMode.values()) {
                    column.stone(1);
                    column.stone(3);
                    var one = column.link(1, Direction.NORTH, first, owner);
                    var two = column.link(3, Direction.NORTH, second, owner);
                    String what = first + " to " + second + ": ";
                    helper.assertTrue(BeamLinking.click(owner, one) == Result.PICKED && BeamLinking.click(owner, two) == Result.CONNECTED && one.targets().equals(List.of(two.getBlockPos())) && two.targets().isEmpty(),
                            what + "the beam does not go from the first to the second");
                    helper.assertTrue(BeamLinking.click(owner, two) == Result.PICKED && BeamLinking.click(owner, one) == Result.TURNED && two.targets().equals(List.of(one.getBlockPos())) && one.targets().isEmpty(),
                            what + "the other order did not turn the beam round");
                    BeamLinking.click(owner, two);
                    helper.assertTrue(BeamLinking.click(owner, one) == Result.DISCONNECTED && two.targets().isEmpty() && one.targets().isEmpty(), what + "the same two clicks did not part them");
                    column.clear();
                }
            }
        });
        column.clear();
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aClickThatClosesARingIsRefused(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var rig = new Rig(column, owner, FULL, 4);
            rig.send.connect(rig.at(1));
            for (int number = 1; number <= 2; number++) {
                BeamLinking.click(owner, rig.link(number));
                helper.assertTrue(BeamLinking.click(owner, rig.link(number + 1)) == Result.CONNECTED, "Link " + number + " was not joined to the next");
            }
            BeamLinking.click(owner, rig.link(3));
            helper.assertTrue(BeamLinking.click(owner, rig.link(1)) == Result.RING && rig.link(3).targets().isEmpty(), "A ring of Receive links was joined");
            BeamLinking.click(owner, rig.link(3));
            helper.assertTrue(BeamLinking.click(owner, rig.send) == Result.RING && rig.link(3).targets().isEmpty(), "A ring through a Send link was joined");
            // A second way to the same link is no ring. Turned round, it would close one, so it stays.
            BeamLinking.click(owner, rig.link(1));
            helper.assertTrue(BeamLinking.click(owner, rig.link(3)) == Result.CONNECTED && rig.link(1).targets().size() == 2, "A second way to the same link was refused");
            BeamLinking.click(owner, rig.link(3));
            helper.assertTrue(BeamLinking.click(owner, rig.link(1)) == Result.RING && rig.link(3).targets().isEmpty() && rig.link(1).targets().size() == 2, "The beam was turned into a ring, or is gone");
            // A second line into the third: both count.
            var other = column.link(9, Direction.SOUTH, BeamMode.RECEIVE, owner);
            column.link(1, Direction.SOUTH, BeamMode.SEND, owner).connect(other.getBlockPos());
            BeamLinking.click(owner, other);
            helper.assertTrue(BeamLinking.click(owner, rig.link(3)) == Result.CONNECTED && other.targets().equals(List.of(rig.at(3))), "Two lines do not meet in one link");
            // Changed to Send, a link lets go of what it sent on to, and keeps the beam to it.
            BeamLinking.change(owner, rig.link(2));
            helper.assertTrue(rig.link(2).mode() == BeamMode.SEND && rig.link(2).targets().isEmpty() && rig.link(1).targets().contains(rig.at(2)), "After the change it beams to " + rig.link(2).targets());
        });
        column.clear();
        helper.succeed();
    }

    // ------------------------------------------------------------------ links that help each other

    /**
     * Send link A beams to Receive link B, and B on to Send link C, which sits on a generator of its own and beams to two machines. B's
     * machine is filled first. What is left helps C, within what each beam carries. Everything is added up after each go.
     */
    @GameTest(template = "test_empty")
    public static void aReceiveLinkThatBeamsToASendLinkHelpsIt(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var rig = new Rig(column, owner, 0, 3);
            var own = column.generator(9, 0);
            var c = column.link(9, Direction.NORTH, BeamMode.SEND, owner);
            rig.send.connect(rig.at(1));
            BeamLinking.click(owner, rig.link(1));
            helper.assertTrue(BeamLinking.click(owner, c) == Result.CONNECTED, "A Receive link was not joined to a Send link");
            c.connect(rig.at(2));
            c.connect(rig.at(3));
            // What the two generators hold before each go, what the machine at B has room for, and what the three machines get.
            int[][] goes = {{9_000, 2_000, 1_000, 1_000, 5_000, 5_000}, {0, 2_000, 1_000, 0, 1_000, 1_000}, {9_000, 0, 0, 0, 4_500, 4_500}, {9_000, 2_000, 50_000, 9_000, 1_000, 1_000},
                    {50_000, 50_000, 0, 0, 10_000, 10_000}};
            for (int[] go : goes) {
                own.buffer().take(Integer.MAX_VALUE);
                own.buffer().add(go[1]);
                rig.source.buffer().take(Integer.MAX_VALUE);
                rig.source.buffer().add(go[0]);
                rig.machines.forEach(machine -> machine.power().set(0));
                rig.room(1, go[2]);
                int[] before = rig.machines.stream().mapToInt(WrightsGameTestsBeamNet::held).toArray();
                BeamNets.pass(c);
                int[] got = new int[3];
                for (int i = 0; i < 3; i++) {
                    got[i] = held(rig.machines.get(i)) - before[i];
                }
                String what = "With " + go[0] + " and " + go[1] + " they got " + Arrays.toString(got);
                helper.assertTrue(got[0] == go[3] && got[1] == go[4] && got[2] == go[5], what);
                helper.assertTrue(held(rig.source) + held(own) + got[0] + got[1] + got[2] == go[0] + go[1] && rig.send.carry() + c.carry() + rig.link(1).carry() == 0, what + ", and power was made or lost");
            }
            tick(rig.link(1));
            helper.assertTrue(rig.link(1).live(c.getBlockPos()), "The beam from the Receive link to the Send link is dark");
        });
        column.clear();
        helper.succeed();
    }

    /** The same in the running game, for some seconds, with cables' pushes and all: what was put in is what is there, every tick. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void linesThatMeetNeitherMakeNorLosePower(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        var rig = new Rig(column, owner, FULL, 3);
        var own = column.generator(9, FULL);
        var c = column.link(9, Direction.NORTH, BeamMode.SEND, owner);
        rig.send.connect(rig.at(1));
        rig.send.connect(rig.at(2));
        rig.link(1).connect(c.getBlockPos());
        rig.link(2).connect(c.getBlockPos());
        c.connect(rig.at(3));
        // Past the clicks, a beam that closes a ring.
        rig.link(3).connect(rig.at(1));
        helper.onEachTick(() -> guarded(column, () -> {
            int all = held(rig.source) + held(own) + rig.send.carry() + c.carry() + rig.links.stream().mapToInt(BeamLinkBlockEntity::carry).sum() + rig.machines.stream().mapToInt(WrightsGameTestsBeamNet::held).sum();
            helper.assertTrue(all == 2 * FULL, "Of " + 2 * FULL + " there is " + all);
        }));
        helper.runAtTickTime(80, () -> {
            guarded(column, () -> helper.assertTrue(held(rig.source) == 0 && held(own) < FULL && held(rig.machines.get(0)) + held(rig.machines.get(1)) > 0 && held(rig.machines.get(2)) > 0,
                    "The generators hold " + held(rig.source) + " and " + held(own) + ", and the machines " + rig.machines.stream().map(WrightsGameTestsBeamNet::held).toList()));
            column.clear();
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ rings, saves and chunks

    /** Joined past the clicks, as by a change of kind: a ring and a second way. Whichever link is asked first, the same comes out. */
    @GameTest(template = "test_empty")
    public static void aRingIsHarmlessAndTheOrderOfTheLinksDoesNotMatter(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var rig = new Rig(column, owner, 0, 4);
            // 4 -> 1 -> 2 -> 3 -> 1 with the Send link into 1 and, over 4, a beam that would come from nowhere.
            rig.link(4).connect(rig.at(1));
            rig.link(3).connect(rig.at(1));
            rig.link(1).connect(rig.at(2));
            rig.link(2).connect(rig.at(3));
            rig.send.connect(rig.at(1));
            List<BeamLinkBlockEntity> all = new ArrayList<>(rig.links);
            all.add(rig.send);
            for (var first : all) {
                // Forgotten, and found again from this one.
                rig.send.disconnect(rig.at(1));
                rig.send.connect(rig.at(1));
                helper.assertTrue(BeamNets.size(first) == 5, "The network has " + BeamNets.size(first) + " links");
                rig.machines.forEach(machine -> machine.power().set(0));
                rig.room(1, 1_000);
                rig.room(2, 1_000);
                got(helper, rig.pass(9_000), 1_000, 1_000, 7_000, 0);
                rig.room(3, 0);
                got(helper, rig.pass(9_000), 0, 0, 0, 0);
            }
            helper.assertTrue(rig.links.stream().allMatch(link -> link.carry() == 0), "A link in the ring kept power");
        });
        column.clear();
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLineIsSavedAndABreakInItLosesNothing(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var rig = new Rig(column, owner, 0, 3);
            rig.send.connect(rig.at(1));
            rig.link(1).connect(rig.at(2));
            rig.link(2).connect(rig.at(3));
            // Loaded in the wrong order, from the end in.
            for (int number = 3; number >= 1; number--) {
                rig.links.set(number - 1, reload(helper.getLevel(), rig.link(number)));
            }
            helper.assertTrue(rig.link(1).targets().equals(List.of(rig.at(2))) && rig.link(2).targets().equals(List.of(rig.at(3))) && owner.getUUID().equals(rig.link(1).owner()), "The line was not saved");
            rig.room(1, 1_000);
            rig.room(2, 1_000);
            got(helper, rig.pass(9_000), 1_000, 1_000, 7_000);
            helper.getLevel().setBlock(rig.at(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            got(helper, rig.pass(9_000), 0, 0, 0);
            helper.assertTrue(rig.link(1).targets().isEmpty() && BeamNets.size(rig.send) == 2 && BeamNets.size(rig.link(3)) == 1, "The broken link is still in the line");
        });
        column.clear();
        helper.succeed();
    }

    /**
     * A line that goes out to a chunk that is not loaded, and is joined into a ring meanwhile, where nobody can see that it is one.
     * When the chunk is back, all of them get power and none is made.
     */
    @GameTest(template = "test_empty", timeoutTicks = 2_400)
    public static void aRingThroughAChunkThatIsNotLoadedIsHarmless(GameTestHelper helper) {
        var owner = stronger(player(helper, ResearchNode.BEAM_LINKS));
        ServerLevel level = helper.getLevel();
        ChunkPos near = new ChunkPos(-300, -340);
        ChunkPos far = new ChunkPos(Chunks.x(near) + 3, Chunks.z(near));
        BlockPos generatorAt = new BlockPos(near.getMaxBlockX(), 100, near.getMinBlockZ() + 8);
        // Machine 1 and 3 beside the generator, machine 2 in the far chunk.
        BlockPos[] spots = {generatorAt.west(3), new BlockPos(far.getMinBlockX(), 100, near.getMinBlockZ() + 8), generatorAt.west(6)};
        level.setChunkForced(Chunks.x(near), Chunks.z(near), true);
        level.setChunkForced(Chunks.x(far), Chunks.z(far), true);
        level.setBlockAndUpdate(generatorAt, ModBlocks.COAL_GENERATOR.get().defaultBlockState());
        var source = (CoalGeneratorBlockEntity) level.getBlockEntity(generatorAt);
        BlockState up = ModBlocks.BEAM_LINK.get().defaultBlockState().setValue(BeamLinkBlock.FACING, Direction.UP);
        level.setBlockAndUpdate(generatorAt.above(), up);
        var send = (BeamLinkBlockEntity) level.getBlockEntity(generatorAt.above());
        send.claim(owner);
        for (BlockPos spot : spots) {
            level.setBlockAndUpdate(spot, ModBlocks.RESEARCH_LAB.get().defaultBlockState());
            level.setBlockAndUpdate(spot.above(), up.setValue(BeamLinkBlock.MODE, BeamMode.RECEIVE));
            ((BeamLinkBlockEntity) level.getBlockEntity(spot.above())).claim(owner);
        }
        var first = (BeamLinkBlockEntity) level.getBlockEntity(spots[0].above());
        var third = (BeamLinkBlockEntity) level.getBlockEntity(spots[2].above());
        send.connect(spots[0].above());
        first.connect(spots[1].above());
        ((BeamLinkBlockEntity) level.getBlockEntity(spots[1].above())).connect(spots[2].above());
        Runnable clear = () -> {
            level.setChunkForced(Chunks.x(far), Chunks.z(far), true);
            for (BlockPos at : List.of(generatorAt, spots[0], spots[1], spots[2])) {
                level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            level.setChunkForced(Chunks.x(near), Chunks.z(near), false);
            level.setChunkForced(Chunks.x(far), Chunks.z(far), false);
        };
        level.setChunkForced(Chunks.x(far), Chunks.z(far), false);
        // 0: the far chunk is on its way out. 1: it is gone, and the ring is joined. 2: it is on its way back. 3: it is back.
        int[] stage = new int[1];
        int[] since = new int[1];
        helper.onEachTick(() -> {
            try {
                since[0]++;
                switch (stage[0]) {
                    case 0 -> {
                        if (!level.isLoaded(spots[1])) {
                            helper.assertTrue(BeamNets.size(send) == 2 && BeamNets.size(third) == 1 && first.targets().equals(List.of(spots[1].above())), "The line has " + BeamNets.size(send) + " links with one away");
                            // A click would join them too: from here nobody can see that it is a ring.
                            third.connect(spots[0].above());
                            stage[0] = 1;
                            since[0] = 0;
                        }
                    }
                    case 1 -> {
                        if (since[0] == 5) {
                            helper.assertTrue(BeamNets.size(send) == 3, "With the third there are " + BeamNets.size(send));
                            level.setChunkForced(Chunks.x(far), Chunks.z(far), true);
                            stage[0] = 2;
                        }
                    }
                    case 2 -> {
                        if (level.isLoaded(spots[1]) && level.shouldTickBlocksAt(Chunks.key(spots[1])) && BeamNets.size(send) == 4) {
                            ResearchLabBlockEntity[] machines = new ResearchLabBlockEntity[3];
                            for (int i = 0; i < 3; i++) {
                                machines[i] = (ResearchLabBlockEntity) level.getBlockEntity(spots[i]);
                                machines[i].power().set(0);
                            }
                            for (int i = 0; i < 2; i++) {
                                machines[i].power().set(machines[i].power().getMaxEnergyStored() - 1_000);
                            }
                            int before = held(machines[0]) + held(machines[1]) + send.carry();
                            source.buffer().take(Integer.MAX_VALUE);
                            source.buffer().add(5_000);
                            BeamNets.pass(first);
                            helper.assertTrue(held(machines[2]) == 3_000, "The last in the ring got " + held(machines[2]));
                            helper.assertTrue(held(source) + send.carry() + held(machines[0]) + held(machines[1]) + held(machines[2]) == before + 5_000, "The ring made or lost power");
                            clear.run();
                            helper.succeed();
                            stage[0] = 3;
                        }
                    }
                    default -> {
                    }
                }
            } catch (RuntimeException | Error failed) {
                clear.run();
                throw failed;
            }
        });
    }

    // ------------------------------------------------------------------ middle-click in Link mode

    @GameTest(template = "test_empty")
    public static void aMiddleClickClearsTheLinksOfABeamLink(GameTestHelper helper) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        var column = new Column(helper);
        try {
            var owner = guest.player();
            var rig = new Rig(column, owner, FULL, 4);
            rig.send.connect(rig.at(1));
            rig.link(1).connect(rig.at(2));
            rig.link(1).connect(rig.at(3));
            rig.link(3).connect(rig.at(4));
            BlockPos at = rig.at(1);
            BeamPayloads.Unlink ask = new BeamPayloads.Unlink(at);
            owner.setPos(at.getX() + 1.5, at.getY(), at.getZ() - 1.5);
            guest.send(ask);
            helper.assertTrue(rig.link(1).targets().size() == 2, "It was cleared with no controller in the hand");
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
            owner.setPos(at.getX() + 0.5, at.getY() + 40, at.getZ() + 0.5);
            guest.send(ask);
            helper.assertTrue(rig.link(1).targets().size() == 2, "It was cleared from 40 blocks away");
            owner.setPos(at.getX() + 1.5, at.getY(), at.getZ() - 1.5);
            owner.setGameMode(GameType.SPECTATOR);
            guest.send(ask);
            helper.assertTrue(rig.link(1).targets().size() == 2, "A spectator cleared it");
            owner.setGameMode(GameType.SURVIVAL);
            guest.send(ask);
            helper.assertTrue(rig.link(1).targets().isEmpty() && rig.send.targets().isEmpty() && rig.link(3).targets().equals(List.of(rig.at(4))), "Not all of its links, or more than those, went");
            helper.assertTrue(BeamNets.size(rig.send) == 1 && BeamNets.size(rig.link(1)) == 1 && BeamNets.size(rig.link(2)) == 1 && BeamNets.size(rig.link(3)) == 2, "They are still one network");
            helper.assertTrue(BeamLinking.clear(owner, rig.link(1)) == 0, "There was more to clear");
        } finally {
            column.clear();
            guest.leave();
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aMiddleClickUnlinksTheChestAndTheDigitalStorage(GameTestHelper helper) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        try {
            var owner = guest.player();
            var session = BlueprintSessions.get(owner);
            BlockPos chest = helper.absolutePos(new BlockPos(1, 1, 1));
            BlockPos other = helper.absolutePos(new BlockPos(1, 1, 3));
            helper.getLevel().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            helper.getLevel().setBlockAndUpdate(other, Blocks.BARREL.defaultBlockState());
            owner.setPos(chest.getX() + 2.5, chest.getY(), chest.getZ() + 0.5);
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
            JobManager.bindSupply(owner, chest, false);
            helper.assertTrue(chest.equals(session.supplyPos()), "The chest was not linked");
            guest.send(new BeamPayloads.Unlink(other));
            helper.assertTrue(chest.equals(session.supplyPos()), "A middle-click on another block unlinked the chest");
            // The digital storage is another thing, and stays when the chest goes.
            var storage = new DigitalLink(DigitalLink.Kind.RS, GlobalPos.of(helper.getLevel().dimension(), other));
            session.setDigitalLink(storage);
            guest.send(new BeamPayloads.Unlink(chest));
            helper.assertTrue(session.supplyPos() == null && storage.equals(session.digitalLink()), "The chest is still linked, or the storage went with it");
            DigitalBinder.unlink(owner, other);
            helper.assertTrue(!session.digitalLink().bound(), "The digital storage is still linked");
        } finally {
            guest.leave();
        }
        helper.succeed();
    }

    /** A Receive link looks up its owner's research for the beams it sends on over, as a Send link does. */
    @GameTest(template = "test_empty")
    public static void theBeamOfAReceiveLinkCarriesWhatItsOwnersLevelAllows(GameTestHelper helper) {
        var low = player(helper, ResearchNode.BEAM_LINKS);
        var high = stronger(player(helper, ResearchNode.BEAM_LINKS));
        var column = new Column(helper);
        guarded(column, () -> {
            var source = column.generator(1, 500_000);
            var one = column.machine(3);
            var two = column.machine(5);
            var send = column.link(1, Direction.NORTH, BeamMode.SEND, high);
            var first = column.link(3, Direction.NORTH, BeamMode.RECEIVE, low);
            var second = column.link(5, Direction.NORTH, BeamMode.RECEIVE, low);
            send.connect(first.getBlockPos());
            first.connect(second.getBlockPos());
            one.power().set(one.power().getMaxEnergyStored() - 40_000);
            BeamNets.pass(send);
            helper.assertTrue(held(one) == one.power().getMaxEnergyStored() && held(two) == 10_000 && held(source) == 450_000, "The second got " + held(two) + ", and the generator holds " + held(source));
            for (var link : List.of(send, first, second)) {
                tick(link);
            }
            helper.assertTrue(first.live(second.getBlockPos()) && first.tier() == 1 && send.tier() == 2, "The beam onward is dark, or of the wrong level");
        });
        column.clear();
        helper.succeed();
    }
}
