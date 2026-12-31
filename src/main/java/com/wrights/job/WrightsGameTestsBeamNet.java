package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.platform.Chunks;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamMode;
import com.wrights.power.BeamNets;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/**
 * Networks of Beam Links: chains and branches of Send links, rings, what each beam carries, and what happens to the power when a
 * network is saved and loaded, when a part of it is not loaded, and when a link in it is broken. All the counts are exact.
 * <p>
 * Each test builds a column: a block every second block up, with links on its sides.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsBeamNet {
    private static final int FULL = 100_000;

    private WrightsGameTestsBeamNet() {
    }

    static ServerPlayer player(GameTestHelper helper, ResearchNode... done) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Beam"));
        for (ResearchNode node : done) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        return player;
    }

    /** Gives them the first level of Stronger Beams too, and not the second. */
    static ServerPlayer stronger(ServerPlayer player) {
        ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), ResearchNode.STRONGER_BEAMS, 1);
        return player;
    }

    /** What a test has built, so that all of it can be taken away again. */
    static final class Column {
        final GameTestHelper helper;
        final ServerLevel level;
        final List<BlockPos> placed = new ArrayList<>();

        Column(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
        }

        BlockPos at(int y) {
            return helper.absolutePos(new BlockPos(1, y, 1));
        }

        void set(BlockPos at, BlockState state) {
            level.setBlockAndUpdate(at, state);
            placed.add(at);
        }

        /** A Coal Generator that burns nothing and holds {@code energy}: a block that lets power out. */
        CoalGeneratorBlockEntity generator(int y, int energy) {
            set(at(y), ModBlocks.COAL_GENERATOR.get().defaultBlockState());
            CoalGeneratorBlockEntity generator = (CoalGeneratorBlockEntity) level.getBlockEntity(at(y));
            generator.buffer().add(energy);
            return generator;
        }

        /** A machine that takes power and uses none while it has nothing to work on. */
        ResearchLabBlockEntity machine(int y) {
            set(at(y), ModBlocks.RESEARCH_LAB.get().defaultBlockState());
            return (ResearchLabBlockEntity) level.getBlockEntity(at(y));
        }

        void stone(int y) {
            set(at(y), Blocks.STONE.defaultBlockState());
        }

        BeamLinkBlockEntity link(int y, Direction side, BeamMode mode, ServerPlayer owner) {
            BlockPos at = at(y).relative(side);
            set(at, ModBlocks.BEAM_LINK.get().defaultBlockState().setValue(BeamLinkBlock.FACING, side).setValue(BeamLinkBlock.MODE, mode));
            BeamLinkBlockEntity link = (BeamLinkBlockEntity) level.getBlockEntity(at);
            link.claim(owner);
            return link;
        }

        void clear() {
            // Links first, so that none drops as an item when its block goes.
            for (int round = 0; round < 2; round++) {
                for (BlockPos at : placed) {
                    if ((round == 0) == level.getBlockState(at).is(ModBlocks.BEAM_LINK.get())) {
                        level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    }
                }
            }
            placed.clear();
        }
    }

    static int held(ResearchLabBlockEntity machine) {
        return machine.power().getEnergyStored();
    }

    static int held(CoalGeneratorBlockEntity generator) {
        return generator.buffer().getEnergyStored();
    }

    static void tick(BeamLinkBlockEntity link) {
        BeamLinkBlockEntity.serverTick(link.getLevel(), link.getBlockPos(), link.getBlockState(), link);
    }

    static boolean active(BeamLinkBlockEntity link) {
        return link.getBlockState().getValue(BeamLinkBlock.ACTIVE);
    }

    /** With machines that take, and generators that hold, any amount. Put back by the Runnable it returns. */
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

    /**
     * Ends a test that failed with its blocks taken away. Meanwhile the machines take any amount: many goes in one game tick would
     * else be held back by what a machine itself takes in a tick, and not by the beams.
     */
    static void guarded(Column column, Runnable test) {
        Runnable back = wide();
        try {
            test.run();
        } catch (RuntimeException | Error failed) {
            column.clear();
            throw failed;
        } finally {
            back.run();
        }
    }

    // ------------------------------------------------------------------ chains and branches

    @GameTest(template = "test_empty")
    public static void powerCrossesAChainOfSendLinksInOneTick(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var source = column.generator(1, FULL);
            column.stone(3);
            column.stone(5);
            var machine = column.machine(7);
            var a = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var b = column.link(3, Direction.NORTH, BeamMode.SEND, owner);
            var c = column.link(5, Direction.NORTH, BeamMode.SEND, owner);
            var r = column.link(7, Direction.NORTH, BeamMode.RECEIVE, owner);
            a.connect(b.getBlockPos());
            b.connect(c.getBlockPos());
            c.connect(r.getBlockPos());
            helper.assertTrue(BeamNets.size(a) == 4 && BeamNets.size(r) == 4, "The chain is a network of " + BeamNets.size(a));
            BeamNets.pass(c);
            helper.assertTrue(held(machine) == 10_000 && held(source) == FULL - 10_000, "Over three beams came " + held(machine));
            helper.assertTrue(a.carry() == 0 && b.carry() == 0 && c.carry() == 0, "A link on the way kept power");
            for (var link : List.of(a, b, c, r)) {
                tick(link);
            }
            helper.assertTrue(active(a) && active(b) && active(c) && active(r) && a.live(b.getBlockPos()) && b.live(c.getBlockPos()) && c.live(r.getBlockPos()),
                    "A link or a beam on the way is dark");
        });
        column.clear();
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void everySendLinkFeedsEveryReceiveLinkInEvenShares(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var first = column.generator(1, 6_000);
            var second = column.generator(3, 3_000);
            var one = column.machine(5);
            var two = column.machine(7);
            var three = column.machine(9);
            var s1 = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var s2 = column.link(3, Direction.NORTH, BeamMode.SEND, owner);
            s1.connect(s2.getBlockPos());
            s1.connect(column.link(5, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
            s2.connect(column.link(7, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
            s2.connect(column.link(9, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
            BeamNets.pass(s1);
            helper.assertTrue(held(one) == 3_000 && held(two) == 3_000 && held(three) == 3_000 && held(first) == 0 && held(second) == 0,
                    "9,000 from two generators came as " + held(one) + ", " + held(two) + " and " + held(three));
            // All of it from the first generator now. The two machines behind the beam between the Send links share what that beam
            // carries, and the machine on the first Send link's own beam gets what its beam carries.
            first.buffer().add(50_000);
            BeamNets.pass(s2);
            helper.assertTrue(held(one) == 13_000 && held(two) == 8_000 && held(three) == 8_000 && held(first) == 30_000,
                    "Past a full beam came " + (held(one) - 3_000) + ", " + (held(two) - 3_000) + " and " + (held(three) - 3_000));
            helper.assertTrue(s1.carry() == 0 && s2.carry() == 0, "A Send link kept power");
        });
        column.clear();
        helper.succeed();
    }

    /** Between two Send links the beam is the one's that owns it: its level says what the beam carries. */
    @GameTest(template = "test_empty")
    public static void aBeamCarriesWhatItsOwnersLevelAllows(GameTestHelper helper) {
        var low = player(helper, ResearchNode.BEAM_LINKS);
        var high = stronger(player(helper, ResearchNode.BEAM_LINKS));
        var column = new Column(helper);
        Runnable back = wide();
        try {
            var source = column.generator(1, 5_000_000);
            column.stone(3);
            var machines = List.of(column.machine(5), column.machine(7), column.machine(9));
            var a = column.link(1, Direction.NORTH, BeamMode.SEND, low);
            var hub = column.link(3, Direction.NORTH, BeamMode.SEND, high);
            for (int y = 5; y <= 9; y += 2) {
                hub.connect(column.link(y, Direction.NORTH, BeamMode.RECEIVE, low).getBlockPos());
            }
            a.connect(hub.getBlockPos());
            BeamNets.pass(a);
            int sum = machines.stream().mapToInt(WrightsGameTestsBeamNet::held).sum();
            helper.assertTrue(sum == 10_000 && machines.stream().allMatch(machine -> held(machine) == 3_333 || held(machine) == 3_334) && held(source) == 5_000_000 - 10_000,
                    "Over a beam of the first level came " + sum);
            // The same two links, placed by the other player: it is the link the beam comes from that counts.
            helper.getLevel().setBlock(a.getBlockPos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            a = column.link(1, Direction.NORTH, BeamMode.SEND, high);
            a.connect(hub.getBlockPos());
            BeamNets.pass(a);
            sum = machines.stream().mapToInt(WrightsGameTestsBeamNet::held).sum();
            helper.assertTrue(sum == 110_000 && machines.stream().allMatch(machine -> held(machine) >= 36_666 && held(machine) <= 36_668) && held(source) == 5_000_000 - 110_000,
                    "Over a beam of the second level came " + (sum - 10_000));
        } finally {
            back.run();
            column.clear();
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aRingOfSendLinksNeverSendsPowerRound(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var source = column.generator(1, FULL);
            column.stone(3);
            column.stone(5);
            var machine = column.machine(7);
            var a = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var b = column.link(3, Direction.NORTH, BeamMode.SEND, owner);
            var c = column.link(5, Direction.NORTH, BeamMode.SEND, owner);
            var r = column.link(7, Direction.NORTH, BeamMode.RECEIVE, owner);
            a.connect(b.getBlockPos());
            b.connect(c.getBlockPos());
            c.connect(a.getBlockPos());
            c.connect(r.getBlockPos());
            helper.assertTrue(BeamNets.size(b) == 4, "The ring is a network of " + BeamNets.size(b));
            for (int go = 1; go <= 5; go++) {
                BeamNets.pass(b);
                helper.assertTrue(held(machine) == go * 10_000 && held(source) == FULL - go * 10_000 && a.carry() + b.carry() + c.carry() == 0,
                        "After " + go + " goes the machine holds " + held(machine) + " and the generator " + held(source));
            }
            // A second ring through a second generator: still one beam into the machine, and nothing made.
            var other = column.generator(9, FULL);
            var d = column.link(9, Direction.NORTH, BeamMode.SEND, owner);
            d.connect(a.getBlockPos());
            b.connect(d.getBlockPos());
            BeamNets.pass(d);
            helper.assertTrue(BeamNets.size(d) == 5 && held(machine) == 60_000 && held(source) + held(other) == 2 * FULL - 60_000, "With a second ring the machine holds " + held(machine));
        });
        column.clear();
        helper.succeed();
    }

    /** The network is found once and kept. Only a change makes it look again. */
    @GameTest(template = "test_empty")
    public static void theNetworkIsFoundAnewOnlyWhenSomethingChanges(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            column.generator(1, FULL);
            column.stone(3);
            var machine = column.machine(5);
            column.stone(7);
            var a = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var b = column.link(3, Direction.NORTH, BeamMode.SEND, owner);
            var r = column.link(5, Direction.NORTH, BeamMode.RECEIVE, owner);
            a.connect(b.getBlockPos());
            b.connect(r.getBlockPos());
            BeamNets.pass(a);
            long found = BeamNets.built();
            for (int go = 0; go < 20; go++) {
                BeamNets.pass(go % 2 == 0 ? a : r);
                tick(a);
                tick(b);
                tick(r);
            }
            helper.assertTrue(BeamNets.built() == found, "It was found anew " + (BeamNets.built() - found) + " times with nothing changed");
            // A join, a parting, a change of kind and a broken link each make it look once.
            var extra = column.link(7, Direction.NORTH, BeamMode.RECEIVE, owner);
            b.connect(extra.getBlockPos());
            helper.assertTrue(BeamNets.size(a) == 4 && BeamNets.built() > found, "A join did not change the network");
            found = BeamNets.built();
            b.disconnect(extra.getBlockPos());
            helper.assertTrue(BeamNets.size(a) == 3 && BeamNets.size(extra) == 1 && BeamNets.built() > found, "A parting did not change the network");
            found = BeamNets.built();
            r.change();
            BeamNets.pass(a);
            int before = held(machine);
            helper.assertTrue(BeamNets.built() > found, "A change of kind did not change the network");
            BeamNets.pass(a);
            helper.assertTrue(held(machine) == before, "A Send link fed its machine");
            r.change();
            found = BeamNets.built();
            helper.getLevel().setBlock(b.getBlockPos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            helper.assertTrue(BeamNets.size(a) == 1 && BeamNets.size(r) == 1 && BeamNets.built() > found && a.targets().isEmpty(), "A broken link did not change the network");
            found = BeamNets.built();
            BeamNets.pass(a);
            BeamNets.pass(r);
            helper.assertTrue(BeamNets.built() == found, "It looked again after that");
        });
        column.clear();
        helper.succeed();
    }

    // ------------------------------------------------------------------ saving, loading and chunks

    /** As the game does it when a chunk is saved and loaded: a new block entity from what the old one saved. */
    static BeamLinkBlockEntity reload(ServerLevel level, BeamLinkBlockEntity link) {
        var registries = level.registryAccess();
        CompoundTag saved = link.saveWithFullMetadata(registries);
        BlockEntity fresh = BlockEntity.loadStatic(link.getBlockPos(), link.getBlockState(), saved, registries);
        level.setBlockEntity(fresh);
        return (BeamLinkBlockEntity) fresh;
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void savedAndLoadedWhilePowerFlowsItGoesOnAndNothingIsLost(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        var source = column.generator(1, FULL);
        column.stone(3);
        var machine = column.machine(5);
        BeamLinkBlockEntity[] links = {column.link(1, Direction.NORTH, BeamMode.SEND, owner), column.link(3, Direction.NORTH, BeamMode.SEND, owner),
                column.link(5, Direction.NORTH, BeamMode.RECEIVE, owner)};
        links[0].connect(links[1].getBlockPos());
        links[1].connect(links[2].getBlockPos());
        int[] at = new int[1];
        helper.runAtTickTime(4, () -> guarded(column, () -> {
            // Power that waits in the middle link right now: pushed in as a cable beside it would.
            helper.assertTrue(links[1].socket().receiveEnergy(2_500, false) == 2_500 && links[1].carry() == 2_500, "The middle link took in " + links[1].carry());
            int waiting = links[0].carry() + links[1].carry();
            helper.assertTrue(held(machine) > 0 && held(machine) < FULL && held(machine) + held(source) + waiting == FULL + 2_500, "Before the save the machine holds " + held(machine));
            List<List<BlockPos>> joins = List.of(links[0].targets(), links[1].targets(), links[2].targets());
            for (int i = 0; i < links.length; i++) {
                var old = links[i];
                links[i] = reload(helper.getLevel(), old);
                helper.assertTrue(links[i] != old && old.isRemoved() && links[i].targets().equals(joins.get(i)) && owner.getUUID().equals(links[i].owner()), "Link " + i + " loaded " + links[i].targets());
            }
            helper.assertTrue(links[1].carry() == 2_500 && links[0].carry() + links[1].carry() == waiting && held(machine) + held(source) + waiting == FULL + 2_500,
                    "The save lost what waited in a link");
            at[0] = held(machine);
        }));
        helper.runAtTickTime(7, () -> guarded(column, () -> {
            helper.assertTrue(held(machine) - at[0] == 30_000, "Three ticks after the load came " + (held(machine) - at[0]));
            helper.assertTrue(held(machine) + held(source) + links[0].carry() + links[1].carry() == FULL + 2_500, "Power was made or lost");
        }));
        helper.runAtTickTime(40, () -> {
            guarded(column, () -> helper.assertTrue(held(machine) == FULL + 2_500 && held(source) == 0 && links[0].carry() + links[1].carry() == 0, "In the end the machine holds " + held(machine)));
            column.clear();
            helper.succeed();
        });
    }

    /**
     * A real chunk that is not loaded. Far from the other tests, a Send link on a generator beams to a machine beside it and to
     * one 33 blocks away, three chunks on. That chunk is let go until the game has unloaded it, and then loaded again.
     */
    @GameTest(template = "test_empty", timeoutTicks = 2_400)
    public static void aPartInAChunkThatIsNotLoadedWaitsAndNothingGoesIntoTheVoid(GameTestHelper helper) {
        var owner = stronger(player(helper, ResearchNode.BEAM_LINKS));
        ServerLevel level = helper.getLevel();
        ChunkPos near = new ChunkPos(-300, -300);
        ChunkPos far = new ChunkPos(Chunks.x(near) + 3, Chunks.z(near));
        BlockPos generatorAt = new BlockPos(near.getMaxBlockX(), 100, near.getMinBlockZ() + 8);
        BlockPos nearAt = generatorAt.west(3);
        BlockPos farAt = new BlockPos(far.getMinBlockX(), 100, near.getMinBlockZ() + 8);
        level.setChunkForced(Chunks.x(near), Chunks.z(near), true);
        level.setChunkForced(Chunks.x(far), Chunks.z(far), true);
        level.setBlockAndUpdate(generatorAt, ModBlocks.COAL_GENERATOR.get().defaultBlockState());
        var source = (CoalGeneratorBlockEntity) level.getBlockEntity(generatorAt);
        BlockState up = ModBlocks.BEAM_LINK.get().defaultBlockState().setValue(BeamLinkBlock.FACING, Direction.UP);
        level.setBlockAndUpdate(generatorAt.above(), up);
        var send = (BeamLinkBlockEntity) level.getBlockEntity(generatorAt.above());
        send.claim(owner);
        ResearchLabBlockEntity[] machines = new ResearchLabBlockEntity[2];
        BlockPos[] spots = {nearAt, farAt};
        for (int i = 0; i < 2; i++) {
            level.setBlockAndUpdate(spots[i], ModBlocks.RESEARCH_LAB.get().defaultBlockState());
            machines[i] = (ResearchLabBlockEntity) level.getBlockEntity(spots[i]);
            level.setBlockAndUpdate(spots[i].above(), up.setValue(BeamLinkBlock.MODE, BeamMode.RECEIVE));
            ((BeamLinkBlockEntity) level.getBlockEntity(spots[i].above())).claim(owner);
            send.connect(spots[i].above());
        }
        Runnable clear = () -> {
            level.setChunkForced(Chunks.x(far), Chunks.z(far), true);
            for (BlockPos at : List.of(generatorAt.above(), nearAt.above(), farAt.above(), generatorAt, nearAt, farAt)) {
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            level.setChunkForced(Chunks.x(near), Chunks.z(near), false);
            level.setChunkForced(Chunks.x(far), Chunks.z(far), false);
        };
        // What the generator was given in all. It is topped up every tick, and never runs dry.
        long[] given = new long[1];
        // 0: both loaded. 1: the far chunk is let go. 2: it is not loaded. 3: it is asked for again. 4: it is back.
        int[] stage = new int[1];
        int[] since = new int[1];
        int[] farHeld = new int[1];
        int[] nearHeld = new int[1];
        helper.onEachTick(() -> {
            try {
                given[0] += source.buffer().add(30_000);
                since[0]++;
                // Once the far chunk is asked for again, the machine in it is a new one, loaded from what was saved.
                if (stage[0] >= 3 && level.isLoaded(farAt) && level.getBlockEntity(farAt) instanceof ResearchLabBlockEntity back) {
                    machines[1] = back;
                }
                // Every tick, through all of it: what the generator was given is what the four of them hold. Nothing went anywhere else.
                long all = held(source) + send.carry() + held(machines[0]) + held(machines[1]);
                helper.assertTrue(all == given[0], "In stage " + stage[0] + " there is " + all + " of " + given[0]);
                switch (stage[0]) {
                    case 0 -> {
                        // It takes the game some ticks to load the two chunks and let them tick. The count begins when power has come to both.
                        if (held(machines[0]) == 0 || held(machines[1]) == 0) {
                            since[0] = 0;
                        }
                        if (since[0] == 6) {
                            helper.assertTrue(held(machines[0]) >= 40_000 && held(machines[1]) >= 40_000 && BeamNets.size(send) == 3, "With both loaded they hold " + held(machines[0]) + " and " + held(machines[1]));
                            level.setChunkForced(Chunks.x(far), Chunks.z(far), false);
                            stage[0] = 1;
                        }
                    }
                    case 1 -> {
                        if (!level.isLoaded(farAt)) {
                            // The block entity the test still holds is the one that was saved: what it holds is what is on disk.
                            farHeld[0] = held(machines[1]);
                            // The machine that stays is emptied, so that it has room for all that comes while the other is away.
                            given[0] -= held(machines[0]);
                            machines[0].power().set(0);
                            stage[0] = 2;
                            since[0] = 0;
                            WrightsMod.LOGGER.info("Beam Link test: the far chunk was unloaded at tick {}", helper.getTick());
                        } else {
                            // Never full, so that power still flows to it in the tick it goes.
                            for (ResearchLabBlockEntity machine : machines) {
                                if (held(machine) > 100_000) {
                                    given[0] -= held(machine) - 50_000;
                                    machine.power().set(50_000);
                                    machine.setChanged();
                                }
                            }
                        }
                    }
                    case 2 -> {
                        if (since[0] == 10) {
                            helper.assertTrue(!level.isLoaded(farAt), "The far chunk came back by itself");
                            helper.assertTrue(send.targets().equals(List.of(nearAt.above(), farAt.above())), "The join to the part that is not loaded is gone: " + send.targets());
                            helper.assertTrue(BeamNets.size(send) == 2, "The network has " + BeamNets.size(send) + " links with one not loaded");
                            helper.assertTrue(held(machines[1]) == farHeld[0], "Power went into a chunk that is not loaded");
                            helper.assertTrue(held(machines[0]) == 100_000, "The machine that is loaded got " + held(machines[0]) + " in ten ticks");
                            level.setChunkForced(Chunks.x(far), Chunks.z(far), true);
                            stage[0] = 3;
                            since[0] = 0;
                        }
                    }
                    case 3 -> {
                        if (level.isLoaded(farAt) && held(machines[1]) > farHeld[0]) {
                            helper.assertTrue(level.getBlockEntity(farAt) == machines[1] && BeamNets.size(send) == 3, "The far link is not back in the network");
                            farHeld[0] = held(machines[1]);
                            stage[0] = 4;
                            since[0] = 0;
                        }
                    }
                    default -> {
                        if (since[0] == 5) {
                            helper.assertTrue(held(machines[1]) - farHeld[0] == 50_000, "Loaded again it got " + (held(machines[1]) - farHeld[0]) + " in five ticks");
                            clear.run();
                            helper.succeed();
                        }
                    }
                }
            } catch (RuntimeException | Error failed) {
                clear.run();
                throw failed;
            }
        });
    }

    // ------------------------------------------------------------------ broken links

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aLinkBrokenInTheMiddleCutsTheChainAndItsPowerGoesToTheOthers(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        var source = column.generator(1, FULL);
        column.stone(3);
        column.stone(5);
        var machine = column.machine(7);
        var a = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
        var b = column.link(3, Direction.NORTH, BeamMode.SEND, owner);
        var c = column.link(5, Direction.NORTH, BeamMode.SEND, owner);
        var r = column.link(7, Direction.NORTH, BeamMode.RECEIVE, owner);
        a.connect(b.getBlockPos());
        b.connect(c.getBlockPos());
        c.connect(r.getBlockPos());
        int[] at = new int[1];
        helper.runAtTickTime(4, () -> guarded(column, () -> {
            helper.assertTrue(held(machine) >= 30_000, "Nothing flowed: " + held(machine));
            // Power that waits in the middle link when it is broken: pushed in as a cable beside it would.
            helper.assertTrue(b.socket().receiveEnergy(3_000, false) == 3_000 && b.carry() == 3_000, "The middle link took in " + b.carry());
            int others = a.carry() + c.carry();
            helper.getLevel().destroyBlock(b.getBlockPos(), false);
            helper.assertTrue(a.carry() + c.carry() == others + 3_000, "What the broken link held did not go to the other Send links: " + (a.carry() + c.carry() - others));
            helper.assertTrue(held(machine) + held(source) + a.carry() + c.carry() == FULL + 3_000, "Breaking it made or lost power");
        }));
        helper.runAtTickTime(8, () -> guarded(column, () -> {
            at[0] = held(machine);
            helper.assertTrue(a.targets().isEmpty() && c.targets().equals(List.of(r.getBlockPos())) && BeamNets.size(a) == 1 && BeamNets.size(c) == 2,
                    "After the break the first link beams to " + a.targets());
            helper.assertTrue(held(machine) + held(source) + a.carry() + c.carry() == FULL + 3_000, "Power was made or lost after the break");
        }));
        helper.runAtTickTime(30, () -> {
            guarded(column, () -> {
                helper.assertTrue(held(machine) == at[0], "Power crossed a chain that is cut: " + (held(machine) - at[0]));
                helper.assertTrue(held(machine) + held(source) + a.carry() + c.carry() == FULL + 3_000, "Power was made or lost in the end");
            });
            column.clear();
            helper.succeed();
        });
    }

    /** What waits in a Send link that is broken finds a place: in its own block, or in the Receive link, which hands it on. */
    @GameTest(template = "test_empty")
    public static void theLastSendLinkThatIsBrokenLeavesItsPowerToTheReceiveLink(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var source = column.generator(1, FULL);
            var machine = column.machine(3);
            var a = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var r = column.link(3, Direction.NORTH, BeamMode.RECEIVE, owner);
            a.connect(r.getBlockPos());
            helper.assertTrue(a.socket().receiveEnergy(50_000, false) == 10_000 && a.carry() == 10_000, "It took in " + a.carry());
            helper.getLevel().destroyBlock(a.getBlockPos(), false);
            helper.assertTrue(r.carry() == 10_000 && held(source) == FULL && BeamNets.size(r) == 1, "The Receive link was left " + r.carry());
            tick(r);
            helper.assertTrue(r.carry() == 0 && held(machine) == 10_000, "The machine got " + held(machine) + " of what waited");
            // On a block that takes power, that block gets it.
            var b = column.link(3, Direction.SOUTH, BeamMode.SEND, owner);
            var other = column.machine(5);
            var far = column.link(5, Direction.NORTH, BeamMode.RECEIVE, owner);
            b.connect(far.getBlockPos());
            helper.assertTrue(b.socket().receiveEnergy(4_000, false) == 4_000, "The second link took in " + b.carry());
            helper.getLevel().destroyBlock(b.getBlockPos(), false);
            helper.assertTrue(held(machine) == 14_000 && far.carry() == 0 && held(other) == 0, "The block it sat on holds " + held(machine));
        });
        column.clear();
        helper.succeed();
    }

    /** Two links on one block do not count its power, or its room, twice. */
    @GameTest(template = "test_empty")
    public static void linksOnTheSameBlockShareItAndNothingPilesUp(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var source = column.generator(1, 9_000);
            var both = column.machine(3);
            var single = column.machine(5);
            var a = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var b = column.link(1, Direction.SOUTH, BeamMode.SEND, owner);
            a.connect(b.getBlockPos());
            a.connect(column.link(3, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
            b.connect(column.link(3, Direction.SOUTH, BeamMode.RECEIVE, owner).getBlockPos());
            b.connect(column.link(5, Direction.SOUTH, BeamMode.RECEIVE, owner).getBlockPos());
            BeamNets.pass(a);
            // Each takes half. The first shares its 4,500 between its machine and the second link, and that one its 6,750 between its two.
            helper.assertTrue(held(both) == 2_250 + 3_375 && held(single) == 3_375 && held(source) == 0, "Three links shared 9,000 as " + held(both) + " and " + held(single));
            // The block with two links has room for 100 in all, not for 100 through each.
            both.power().set(both.power().getMaxEnergyStored() - 100);
            source.buffer().add(9_000);
            BeamNets.pass(a);
            helper.assertTrue(held(both) == both.power().getMaxEnergyStored() && held(single) == 3_375 + 8_900 && held(source) == 0 && a.carry() + b.carry() == 0,
                    "With room for 100 the other got " + (held(single) - 3_375) + ", and the links kept " + (a.carry() + b.carry()));
        });
        column.clear();
        helper.succeed();
    }

    /** A Receive link that feeds a cable which leads back to a Send link of its own network: nothing goes round. */
    @GameTest(template = "test_empty", timeoutTicks = 100)
    public static void aCableBackToTheNetworkCarriesNothingRound(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        var source = column.generator(1, FULL);
        column.stone(3);
        column.set(column.at(5), ModBlocks.ENERGY_CABLE.get().defaultBlockState());
        column.set(column.at(4), ModBlocks.ENERGY_CABLE.get().defaultBlockState());
        var machine = column.machine(7);
        var a = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
        // Both sit on the run of cable: this one is fed by it, and the next one feeds it.
        var b = column.link(5, Direction.SOUTH, BeamMode.SEND, owner);
        var loop = column.link(4, Direction.NORTH, BeamMode.RECEIVE, owner);
        var r = column.link(7, Direction.NORTH, BeamMode.RECEIVE, owner);
        a.connect(b.getBlockPos());
        a.connect(loop.getBlockPos());
        b.connect(r.getBlockPos());
        helper.onEachTick(() -> guarded(column, () -> {
            helper.assertTrue(held(source) + held(machine) + a.carry() + b.carry() + loop.carry() == FULL, "Power was made or lost: " + held(source) + ", " + held(machine) + ", " + a.carry() + ", " + b.carry());
            helper.assertTrue(a.carry() <= 20_000 && b.carry() <= 20_000, "Power piles up in a link: " + a.carry() + " and " + b.carry());
        }));
        helper.runAtTickTime(60, () -> {
            guarded(column, () -> helper.assertTrue(held(machine) == FULL, "In the end the machine holds " + held(machine)));
            column.clear();
            helper.succeed();
        });
    }

    /** A Send link from an older world, as it was saved then: only where its beams go. */
    private static void older(BeamLinkBlockEntity link, ServerPlayer owner, BlockPos... targets) {
        CompoundTag old = new CompoundTag();
        Nbt.putUUID(old, "Owner", owner.getUUID());
        old.putLongArray("Targets", java.util.Arrays.stream(targets).mapToLong(BlockPos::asLong).toArray());
        Levels.load(link, old, link.getLevel().registryAccess());
    }

    /**
     * In older worlds power went over the beams of Send links any way it was needed. They keep the way they were joined, and only one that
     * could never carry anything that way, and always carried power the other way, is turned round.
     */
    @GameTest(template = "test_empty")
    public static void beamsOfAnOlderWorldKeepTheirWayAndOnlyOnesThatWentBackwardsAreTurned(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            // Joined from the machine's end: the hub to the next hub, that one to the generator, and the first to the machine.
            var source = column.generator(1, 30_000);
            column.stone(3);
            column.stone(5);
            var machine = column.machine(7);
            var giver = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var near = column.link(3, Direction.NORTH, BeamMode.SEND, owner);
            var far = column.link(5, Direction.NORTH, BeamMode.SEND, owner);
            var r = column.link(7, Direction.NORTH, BeamMode.RECEIVE, owner);
            older(near, owner, giver.getBlockPos());
            older(far, owner, near.getBlockPos(), r.getBlockPos());
            BeamNets.pass(far);
            helper.assertTrue(giver.targets().equals(List.of(near.getBlockPos())) && near.targets().equals(List.of(far.getBlockPos())) && far.targets().equals(List.of(r.getBlockPos())),
                    "They beam to " + giver.targets() + ", " + near.targets() + " and " + far.targets());
            helper.assertTrue(held(machine) == 10_000 && held(source) == 20_000, "Over the old beams came " + held(machine));
            // With power on both ends the way they were joined stays, also after another save. Two joined now are never turned.
            var second = column.generator(9, 0);
            var other = column.link(9, Direction.NORTH, BeamMode.SEND, owner);
            var end = column.link(9, Direction.SOUTH, BeamMode.SEND, owner);
            older(other, owner, giver.getBlockPos());
            BeamNets.pass(other);
            other = reload(helper.getLevel(), other);
            helper.assertTrue(other.targets().equals(List.of(giver.getBlockPos())) && giver.targets().size() == 1, "A beam between two generators was turned");
            column.stone(11);
            var idle = column.link(11, Direction.NORTH, BeamMode.SEND, owner);
            var dark = column.link(11, Direction.SOUTH, BeamMode.RECEIVE, owner);
            idle.connect(end.getBlockPos());
            idle.connect(dark.getBlockPos());
            idle = reload(helper.getLevel(), idle);
            BeamNets.pass(idle);
            helper.assertTrue(idle.targets().equals(List.of(end.getBlockPos(), dark.getBlockPos())) && end.targets().isEmpty() && held(second) == 0, "A beam that was joined now was turned");
        });
        column.clear();
        helper.succeed();
    }

    /** A cable that takes the place of the block under a link is found, though it has no block entity to say so. */
    @GameTest(template = "test_empty")
    public static void aCableThatTakesThePlaceOfItsBlockIsFed(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            column.generator(1, FULL);
            column.stone(3);
            var machine = column.machine(4);
            var a = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var r = column.link(3, Direction.NORTH, BeamMode.RECEIVE, owner);
            a.connect(r.getBlockPos());
            BeamNets.pass(a);
            helper.assertTrue(held(machine) == 0, "Stone carried power");
            helper.getLevel().setBlockAndUpdate(column.at(3), ModBlocks.ENERGY_CABLE.get().defaultBlockState());
            BeamNets.pass(a);
            helper.assertTrue(held(machine) == 10_000, "Through the cable came " + held(machine));
        });
        column.clear();
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void theBlockUnderASendLinkGoesAndTheLinkLeavesTheNetwork(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        var source = column.generator(1, FULL);
        column.stone(3);
        var machine = column.machine(5);
        var a = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
        var b = column.link(3, Direction.NORTH, BeamMode.SEND, owner);
        var r = column.link(5, Direction.NORTH, BeamMode.RECEIVE, owner);
        a.connect(b.getBlockPos());
        b.connect(r.getBlockPos());
        int[] at = new int[1];
        helper.runAtTickTime(4, () -> guarded(column, () -> {
            helper.assertTrue(held(machine) >= 30_000, "Nothing flowed: " + held(machine));
            helper.getLevel().destroyBlock(column.at(3), false);
        }));
        helper.runAtTickTime(8, () -> guarded(column, () -> {
            helper.assertTrue(helper.getLevel().getBlockState(b.getBlockPos()).isAir() && b.isRemoved(), "The link stayed in the air");
            helper.assertTrue(a.targets().isEmpty() && BeamNets.size(a) == 1 && BeamNets.size(r) == 1, "The link that fell is still in the network: " + a.targets());
            helper.assertTrue(held(machine) + held(source) + a.carry() == FULL, "Power was made or lost when the block went");
            at[0] = held(machine);
        }));
        helper.runAtTickTime(30, () -> {
            guarded(column, () -> helper.assertTrue(held(machine) == at[0] && held(machine) + held(source) + a.carry() == FULL, "Power crossed after the link fell: " + (held(machine) - at[0])));
            helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(column.at(3)).inflate(3.0)).forEach(item -> item.discard());
            column.clear();
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ older saves and settings

    /** What a Send link saved before networks: its owner and up to sixteen Receive links. It loads as it was, and works. */
    @GameTest(template = "test_empty")
    public static void aSendLinkOfAnOlderSaveKeepsItsSixteenReceiveLinks(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var source = column.generator(1, 9_000);
            var send = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var one = column.machine(3);
            var two = column.machine(5);
            List<BlockPos> joined = new ArrayList<>();
            joined.add(column.link(3, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
            joined.add(column.link(5, Direction.NORTH, BeamMode.RECEIVE, owner).getBlockPos());
            for (int y = 7; joined.size() < 16; y += 2) {
                column.stone(y);
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (joined.size() < 16) {
                        joined.add(column.link(y, side, BeamMode.RECEIVE, owner).getBlockPos());
                    }
                }
            }
            CompoundTag old = new CompoundTag();
            Nbt.putUUID(old, "Owner", owner.getUUID());
            old.putLongArray("Targets", joined.stream().mapToLong(BlockPos::asLong).toArray());
            Levels.load(send, old, helper.getLevel().registryAccess());
            helper.assertTrue(send.targets().equals(joined) && owner.getUUID().equals(send.owner()) && send.carry() == 0, "It loaded " + send.targets().size() + " links");
            helper.assertTrue(BeamNets.size(send) == 17, "The network has " + BeamNets.size(send) + " links");
            BeamNets.pass(send);
            helper.assertTrue(held(one) == 4_500 && held(two) == 4_500 && held(source) == 0, "Its machines got " + held(one) + " and " + held(two));
            source.buffer().add(FULL);
            BeamNets.pass(send);
            helper.assertTrue(held(one) == 14_500 && held(two) == 14_500 && held(source) == FULL - 20_000, "Then they got " + (held(one) - 4_500) + " and " + (held(two) - 4_500));
            // And it is saved with all of them.
            var again = reload(helper.getLevel(), send);
            helper.assertTrue(again.targets().equals(joined), "Saved again it has " + again.targets().size());
        });
        column.clear();
        helper.succeed();
    }

    /** What a beam carried in older versions becomes the new standard once. What the owner of a server chose stays. */
    @GameTest(template = "test_empty")
    public static void oldBeamLevelsMoveOnce(GameTestHelper helper) {
        int first = WrightsConfig.BEAM_LINK_FE_PER_TICK.get();
        int second = WrightsConfig.BEAM_LINK_2_FE_PER_TICK.get();
        try {
            WrightsConfig.BEAM_LINK_LEVELS.set(0);
            WrightsConfig.BEAM_LINK_FE_PER_TICK.set(4_000);
            WrightsConfig.BEAM_LINK_2_FE_PER_TICK.set(16_000);
            helper.assertTrue(WrightsConfig.movedBeamLinkLevels(), "It did not move them");
            helper.assertTrue(WrightsConfig.BEAM_LINK_FE_PER_TICK.get() == 10_000 && WrightsConfig.BEAM_LINK_2_FE_PER_TICK.get() == 100_000 && WrightsConfig.BEAM_LINK_LEVELS.get() == 1,
                    "The old levels became " + WrightsConfig.BEAM_LINK_FE_PER_TICK.get() + " and " + WrightsConfig.BEAM_LINK_2_FE_PER_TICK.get());
            // Set back to the old numbers after that, they are the owner's choice.
            WrightsConfig.BEAM_LINK_FE_PER_TICK.set(4_000);
            helper.assertTrue(!WrightsConfig.movedBeamLinkLevels() && WrightsConfig.BEAM_LINK_FE_PER_TICK.get() == 4_000, "Moved twice");
            // Numbers that were never the standard stay.
            WrightsConfig.BEAM_LINK_LEVELS.set(0);
            WrightsConfig.BEAM_LINK_FE_PER_TICK.set(6_000);
            WrightsConfig.BEAM_LINK_2_FE_PER_TICK.set(16_000);
            WrightsConfig.movedBeamLinkLevels();
            helper.assertTrue(WrightsConfig.BEAM_LINK_FE_PER_TICK.get() == 6_000 && WrightsConfig.BEAM_LINK_2_FE_PER_TICK.get() == 100_000, "A chosen level was moved");
        } finally {
            WrightsConfig.BEAM_LINK_FE_PER_TICK.set(first);
            WrightsConfig.BEAM_LINK_2_FE_PER_TICK.set(second);
            WrightsConfig.BEAM_LINK_LEVELS.set(1);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ cost

    /**
     * Sixty links in one chain with power flowing: what a tick of all of them costs. Measured properly, with thousands of links, by
     * the measurement run; this only catches a change that makes it many times slower. The bound is generous.
     */
    @GameTest(template = "test_empty")
    public static void sixtyLinksWithPowerFlowingCostLittle(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        guarded(column, () -> {
            var source = column.generator(1, FULL);
            List<BeamLinkBlockEntity> links = new ArrayList<>();
            links.add(column.link(1, Direction.NORTH, BeamMode.SEND, owner));
            int y = 3;
            for (; links.size() < 59; y += 2) {
                column.stone(y);
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (links.size() < 59) {
                        links.add(column.link(y, side, BeamMode.SEND, owner));
                    }
                }
            }
            var machine = column.machine(y);
            links.add(column.link(y, Direction.NORTH, BeamMode.RECEIVE, owner));
            for (int i = 0; i + 1 < links.size(); i++) {
                links.get(i).connect(links.get(i + 1).getBlockPos());
            }
            helper.assertTrue(links.size() == 60 && BeamNets.size(links.get(0)) == 60, "The chain has " + BeamNets.size(links.get(0)) + " links");
            long now = helper.getLevel().getGameTime();
            BeamNets.pass(links.get(0));
            long found = BeamNets.built();
            long spent = 0;
            long worst = 0;
            int rounds = 400;
            for (int round = 0; round < rounds; round++) {
                source.buffer().add(FULL);
                machine.power().set(0);
                long start = System.nanoTime();
                // A tick of every link, as the game does it, each time as if it were the next game tick.
                for (int i = 0; i < links.size(); i++) {
                    BeamNets.tick(links.get(i), now + 1 + round);
                }
                long took = System.nanoTime() - start;
                helper.assertTrue(held(machine) == 10_000, "In round " + round + " the machine got " + held(machine));
                if (round >= 100) {
                    spent += took;
                    worst = Math.max(worst, took);
                }
            }
            long average = spent / (rounds - 100) / 1_000;
            WrightsMod.LOGGER.info("Beam Links, 60 in a chain: {} us a tick on average, {} us at worst", average, worst / 1_000);
            helper.assertTrue(BeamNets.built() == found, "The network was found anew while nothing changed");
            helper.assertTrue(average < 500, "A tick of sixty links took " + average + " microseconds on average");
        });
        column.clear();
        helper.succeed();
    }
}
