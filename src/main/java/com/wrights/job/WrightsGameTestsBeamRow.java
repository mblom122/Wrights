package com.wrights.job;

import static com.wrights.job.WrightsGameTestsBeamNet.guarded;
import static com.wrights.job.WrightsGameTestsBeamNet.held;
import static com.wrights.job.WrightsGameTestsBeamNet.player;
import static com.wrights.job.WrightsGameTestsBeamNet.reload;
import static com.wrights.job.WrightsGameTestsBeamNet.stronger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.CrystalGrowerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.block.WrightportBlock;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.job.WrightsGameTestsBeamNet.Column;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamLinking;
import com.wrights.power.BeamLinking.Result;
import com.wrights.power.BeamMode;
import com.wrights.power.BeamNets;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.power.CrystalGeneratorBlock;
import com.wrights.power.CrystalGeneratorBlockEntity;
import com.wrights.research.ResearchNode;

/**
 * Rows of Beam Links as a player builds them: a generator, and one machine after the other, joined by clicks. The first machine takes
 * all it can in a tick, and the rest goes on to the next in the same tick. That holds whether the links on the machines send or
 * receive, whichever end was joined, built or ticked first, and for each kind of machine. All counts are exact.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsBeamRow {
    private static final int MADE = 100_000;

    private WrightsGameTestsBeamRow() {
    }

    /** A generator, and labs after it, each with a link. The order they are built, joined and ticked in may be turned round. */
    private static final class Row {
        final Column column;
        final CoalGeneratorBlockEntity source;
        final ResearchLabBlockEntity[] labs;
        final BeamLinkBlockEntity[] links;

        Row(Column column, ServerPlayer owner, boolean lastBuiltFirst, boolean lastJoinedFirst, BeamMode... modes) {
            this.column = column;
            int count = modes.length;
            labs = new ResearchLabBlockEntity[count];
            links = new BeamLinkBlockEntity[count + 1];
            CoalGeneratorBlockEntity made = null;
            for (int k = 0; k <= count; k++) {
                int i = lastBuiltFirst ? count - k : k;
                if (i == 0) {
                    made = column.generator(1, 0);
                } else {
                    labs[i - 1] = column.machine(1 + 2 * i);
                }
                links[i] = column.link(1 + 2 * i, Direction.NORTH, i == 0 ? BeamMode.SEND : modes[i - 1], owner);
            }
            source = made;
            for (int k = 0; k < count; k++) {
                int i = lastJoinedFirst ? count - 1 - k : k;
                join(column.helper, owner, links[i], links[i + 1]);
            }
        }

        /** Leaves each machine room for that much: what it uses in a tick. */
        void rooms(int... rooms) {
            for (int i = 0; i < rooms.length; i++) {
                var power = labs[i].power();
                power.set(power.getMaxEnergyStored() - rooms[i]);
            }
        }

        /** A tick in which the generator makes {@code made}. Returns what each machine got. */
        List<Integer> tick(int made, long now, boolean lastTickedFirst) {
            int before = all();
            source.buffer().take(Integer.MAX_VALUE);
            source.buffer().add(made);
            int start = all();
            int[] had = Arrays.stream(labs).mapToInt(WrightsGameTestsBeamNet::held).toArray();
            for (int k = 0; k < links.length; k++) {
                BeamNets.tick(links[lastTickedFirst ? links.length - 1 - k : k], now);
            }
            List<Integer> got = new ArrayList<>();
            for (int i = 0; i < labs.length; i++) {
                got.add(held(labs[i]) - had[i]);
            }
            column.helper.assertTrue(all() == start, "Power was made or lost: " + before + ", " + start + " became " + all() + " and they got " + got);
            return got;
        }

        private int all() {
            return held(source) + Arrays.stream(labs).mapToInt(WrightsGameTestsBeamNet::held).sum() + Arrays.stream(links).mapToInt(BeamLinkBlockEntity::carry).sum();
        }
    }

    /** The two clicks a player joins them with. */
    private static void join(GameTestHelper helper, ServerPlayer owner, BeamLinkBlockEntity from, BeamLinkBlockEntity to) {
        BeamLinking.click(owner, from);
        Result result = BeamLinking.click(owner, to);
        helper.assertTrue(result == Result.CONNECTED, "The two clicks gave " + result);
    }

    // ------------------------------------------------------------------ the row

    @GameTest(template = "test_empty")
    public static void aRowOfAnyKindsOfLinksFillsTheFirstMachineFirst(GameTestHelper helper) {
        var owner = stronger(player(helper, ResearchNode.BEAM_LINKS));
        var column = new Column(helper);
        List<String> wrong = new ArrayList<>();
        guarded(column, () -> {
            // What each machine has room for in a tick, and what each gets of the 100,000.
            int[][] cases = {{50_000, MADE, MADE, 50_000, 50_000, 0}, {MADE, MADE, MADE, MADE, 0, 0}, {0, MADE, MADE, 0, MADE, 0}, {50_000, 30_000, MADE, 50_000, 30_000, 20_000},
                    {0, 0, 7, 0, 0, 7}, {0, 0, 0, 0, 0, 0}, {33_333, 0, 50_000, 33_333, 0, 50_000}};
            long now = helper.getLevel().getGameTime() + 1;
            for (int kinds = 0; kinds < 8; kinds++) {
                BeamMode[] modes = new BeamMode[3];
                for (int i = 0; i < 3; i++) {
                    modes[i] = (kinds & 1 << i) != 0 ? BeamMode.SEND : BeamMode.RECEIVE;
                }
                for (int order = 0; order < 8; order++) {
                    var row = new Row(column, owner, (order & 1) != 0, (order & 2) != 0, modes);
                    for (int[] one : cases) {
                        List<Integer> want = List.of(one[3], one[4], one[5]);
                        for (int go = 0; go < 3; go++) {
                            row.rooms(one[0], one[1], one[2]);
                            var got = row.tick(MADE, now++, (order & 4) != 0);
                            if (go == 0 && order == 0) {
                                WrightsMod.LOGGER.info("Beam row {}: room for {}, {}, {} a tick: got {}", Arrays.toString(modes), one[0], one[1], one[2], got);
                            }
                            if (!got.equals(want)) {
                                wrong.add(Arrays.toString(modes) + " order " + order + " got " + got + " and not " + want);
                            }
                        }
                    }
                    column.clear();
                }
            }
        });
        column.clear();
        helper.assertTrue(wrong.isEmpty(), wrong.size() + " ticks went wrong, first: " + (wrong.isEmpty() ? "" : wrong.getFirst()));
        helper.succeed();
    }

    /** What a beam carries at each level is all that comes to the first link. Above that, more power does not help. */
    @GameTest(template = "test_empty")
    public static void whatOneBeamCarriesIsAllTheRowGets(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var strong = stronger(player(helper, ResearchNode.BEAM_LINKS));
        var strongest = player(helper, ResearchNode.BEAM_LINKS, ResearchNode.STRONGER_BEAMS);
        var column = new Column(helper);
        guarded(column, () -> {
            long now = helper.getLevel().getGameTime() + 1;
            int[] carried = {10_000, 100_000, 500_000};
            for (int level = 0; level < 3; level++) {
                var row = new Row(column, List.of(owner, strong, strongest).get(level), false, false, BeamMode.RECEIVE, BeamMode.RECEIVE);
                for (int uses : new int[] {4_000, 50_000, 0}) {
                    row.rooms(uses, 1_000_000);
                    var got = row.tick(600_000, now++, false);
                    int first = Math.min(uses, carried[level]);
                    WrightsMod.LOGGER.info("Beam row, level {}: 600,000 made, the first uses {}: got {}", level, uses, got);
                    helper.assertTrue(got.equals(List.of(first, carried[level] - first)), "At level " + level + " with " + uses + " used they got " + got);
                }
                column.clear();
            }
        });
        column.clear();
        helper.succeed();
    }

    // ------------------------------------------------------------------ each kind of machine

    private enum Kind {
        LAB, PORT, GROWER, ASSEMBLER
    }

    /** One machine of that kind three blocks up, which holds {@code part} halves of what it can, and the link on it. */
    private static BeamLinkBlockEntity machine(Column column, ServerPlayer owner, Kind kind, int part, BeamMode mode, List<IEnergyStorage> power) {
        BlockPos at = column.at(4);
        switch (kind) {
            case LAB -> {
                var lab = column.machine(4);
                lab.power().set(lab.power().getMaxEnergyStored() / 2 * part);
                power.add(lab.power());
            }
            case PORT -> power.add(port(column, 4, owner, part).energyStorage());
            case GROWER -> {
                column.set(at, ModBlocks.CRYSTAL_GROWER.get().defaultBlockState());
                var grower = ((CrystalGrowerBlockEntity) column.level.getBlockEntity(at)).power();
                grower.set(grower.getMaxEnergyStored() / 2 * part);
                power.add(grower);
            }
            case ASSEMBLER -> {
                column.set(at, ModBlocks.ADVANCED_ASSEMBLER.get().defaultBlockState());
                var energy = ((AdvancedAssemblerBlockEntity) column.level.getBlockEntity(at)).energy();
                energy.receiveEnergy(energy.getMaxEnergyStored() / 2 * part, false);
                power.add(energy);
            }
        }
        // All of a Crystal Grower's joints are underneath.
        return column.link(4, kind == Kind.GROWER ? Direction.DOWN : Direction.NORTH, mode, owner);
    }

    private static WrightportBlockEntity port(Column column, int y, ServerPlayer owner, int part) {
        BlockState state = ModBlocks.WRIGHTPORT.get().defaultBlockState();
        column.set(column.at(y), state);
        column.set(column.at(y + 1), state.setValue(WrightportBlock.HALF, DoubleBlockHalf.UPPER));
        var port = (WrightportBlockEntity) column.level.getBlockEntity(column.at(y));
        port.assignOwner(owner.getUUID(), "Beam");
        port.energyStorage().loadAmount(port.energyStorage().limit() / 2 * part);
        return port;
    }

    /** With the settings as they are: a machine that takes 10,000 a tick gets that, and the next gets power in the same tick. */
    @GameTest(template = "test_empty")
    public static void everyKindOfMachineIsFilledFirstAndNeverEmptied(GameTestHelper helper) {
        var owner = stronger(player(helper, ResearchNode.BEAM_LINKS));
        var column = new Column(helper);
        List<String> wrong = new ArrayList<>();
        try {
            for (Kind kind : Kind.values()) {
                for (BeamMode mode : BeamMode.values()) {
                    for (int part = 0; part <= 2; part++) {
                        var source = column.generator(1, MADE);
                        var send = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
                        List<IEnergyStorage> power = new ArrayList<>();
                        var first = machine(column, owner, kind, part, mode, power);
                        var lab = column.machine(8);
                        var last = column.link(8, Direction.NORTH, BeamMode.RECEIVE, owner);
                        join(helper, owner, send, first);
                        join(helper, owner, first, last);
                        int made = held(source) + send.carry();
                        int before = power.getFirst().getEnergyStored();
                        BeamNets.pass(send);
                        int got = power.getFirst().getEnergyStored() - before;
                        int want = part == 2 ? 0 : kind == Kind.ASSEMBLER ? MADE : 10_000;
                        int next = Math.min(10_000, MADE - want);
                        String what = kind + " with a " + mode + " link, " + part + " halves full: it got " + got + " and the next " + held(lab);
                        WrightsMod.LOGGER.info("Beam row, {}", what);
                        if (got != want || held(lab) != next) {
                            wrong.add(what + ", and not " + want + " and " + next);
                        }
                        helper.assertTrue(held(source) + send.carry() + first.carry() + got + held(lab) == made, what + ", and power was made or lost");
                        column.clear();
                    }
                }
            }
        } finally {
            column.clear();
        }
        helper.assertTrue(wrong.isEmpty(), wrong.size() + " were wrong: " + wrong);
        helper.succeed();
    }

    /** A machine with one link that gets the power and another that sends it on. */
    @GameTest(template = "test_empty")
    public static void aLinkInAndALinkOutOnTheSameMachine(GameTestHelper helper) {
        var owner = stronger(player(helper, ResearchNode.BEAM_LINKS));
        var column = new Column(helper);
        try {
            for (Kind kind : new Kind[] {Kind.LAB, Kind.PORT}) {
                for (BeamMode mode : BeamMode.values()) {
                    column.generator(1, MADE);
                    var send = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
                    List<IEnergyStorage> power = new ArrayList<>();
                    var in = machine(column, owner, kind, 1, mode, power);
                    var out = column.link(4, Direction.SOUTH, BeamMode.SEND, owner);
                    var lab = column.machine(8);
                    var last = column.link(8, Direction.NORTH, BeamMode.RECEIVE, owner);
                    join(helper, owner, send, in);
                    join(helper, owner, in, out);
                    join(helper, owner, out, last);
                    int before = power.getFirst().getEnergyStored();
                    BeamNets.pass(send);
                    int got = power.getFirst().getEnergyStored() - before;
                    WrightsMod.LOGGER.info("Beam row, {} with a {} link in and a Send link out: it got {} and the next {}", kind, mode, got, held(lab));
                    helper.assertTrue(got == 10_000 && held(lab) == 10_000, kind + " with a " + mode + " link in and a Send link out got " + got + " and the next " + held(lab));
                    column.clear();
                }
            }
        } finally {
            column.clear();
        }
        helper.succeed();
    }

    /** The link that beams to it is in a chunk that is not loaded: the port still belongs to a row, and is not emptied meanwhile. */
    @GameTest(template = "test_empty")
    public static void aWrightportIsNotEmptiedWhileTheLinkBeforeItIsAway(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        try {
            var source = column.generator(1, MADE);
            var send = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var port = port(column, 4, owner, 1);
            int half = port.energyStorage().stored();
            var middle = column.link(4, Direction.NORTH, BeamMode.SEND, owner);
            var lab = column.machine(8);
            var last = column.link(8, Direction.NORTH, BeamMode.RECEIVE, owner);
            join(helper, owner, send, middle);
            join(helper, owner, middle, last);
            BeamNets.pass(send);
            helper.assertTrue(port.energyStorage().stored() == half + 10_000 && held(lab) == 0, "The port got " + (port.energyStorage().stored() - half) + " and the lab " + held(lab));
            // It remembers who beams to it. That one is somewhere far away now.
            var registries = helper.getLevel().registryAccess();
            var saved = middle.saveWithFullMetadata(registries);
            helper.assertTrue(Arrays.equals(Nbt.getLongArray(saved, "From"), new long[] {send.getBlockPos().asLong()}), "It is saved with " + Arrays.toString(Nbt.getLongArray(saved, "From")));
            send.disconnect(middle.getBlockPos());
            BlockPos away = send.getBlockPos().offset(20_000, 0, 20_000);
            helper.assertTrue(!helper.getLevel().isLoaded(away), "The place far away is loaded");
            saved.putLongArray("From", new long[] {away.asLong()});
            Levels.load(middle, saved, registries);
            BeamNets.pass(middle);
            helper.assertTrue(port.energyStorage().stored() == half + 10_000 && held(lab) == 0, "With the link before it away the port went to " + port.energyStorage().stored());
            // With none before it, it is the start of a row.
            saved.remove("From");
            Levels.load(middle, saved, registries);
            BeamNets.pass(middle);
            helper.assertTrue(port.energyStorage().stored() == half && held(lab) == 10_000 && held(source) + send.carry() == MADE - 10_000, "At the start of a row the port holds " + port.energyStorage().stored());
        } finally {
            column.clear();
        }
        helper.succeed();
    }

    /** A block that has given power to the link on it, as a cable of another mod does, is no machine: the link does not feed it. */
    @GameTest(template = "test_empty")
    public static void aBlockThatGivesTheLinkPowerIsNotFed(GameTestHelper helper) {
        var owner = stronger(player(helper, ResearchNode.BEAM_LINKS));
        var column = new Column(helper);
        guarded(column, () -> {
            var row = new Row(column, owner, false, false, BeamMode.SEND, BeamMode.RECEIVE);
            var middle = row.links[1];
            row.rooms(MADE, MADE);
            BeamNets.pass(row.links[0]);
            row.source.buffer().add(MADE);
            int first = held(row.labs[0]);
            // From beside it nothing changes. From under it, it does.
            helper.assertTrue(middle.socket(Direction.EAST).receiveEnergy(1_000, false) == 1_000, "It took nothing from beside it");
            BeamNets.pass(middle);
            helper.assertTrue(held(row.labs[0]) == first + MADE, "With power from beside it too the lab got " + (held(row.labs[0]) - first));
            row.rooms(MADE, MADE);
            int had = held(row.labs[0]);
            row.source.buffer().add(MADE);
            BeamNets.pass(middle);
            helper.assertTrue(held(row.labs[0]) == had + MADE, "After power from beside it the lab got " + (held(row.labs[0]) - had));
            helper.assertTrue(middle.socket(middle.facing().getOpposite()).receiveEnergy(1_000, false) == 1_000, "It took nothing from the block it sits on");
            row.rooms(MADE, MADE);
            had = held(row.labs[0]);
            int next = held(row.labs[1]);
            row.source.buffer().add(MADE);
            BeamNets.pass(middle);
            helper.assertTrue(held(row.labs[0]) == had && held(row.labs[1]) > next, "A block that gives power was fed " + (held(row.labs[0]) - had));
        });
        column.clear();
        helper.succeed();
    }

    /** At the start of a row a Send link takes power out of what gives it, a Wrightport too, and a generator further on still helps. */
    @GameTest(template = "test_empty")
    public static void atTheStartOfARowASendLinkStillTakesPowerOut(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        try {
            var port = port(column, 1, owner, 1);
            int before = port.energyStorage().stored();
            var send = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            var second = column.generator(4, 4_000);
            var middle = column.link(4, Direction.NORTH, BeamMode.SEND, owner);
            var lab = column.machine(6);
            var last = column.link(6, Direction.NORTH, BeamMode.RECEIVE, owner);
            join(helper, owner, send, middle);
            join(helper, owner, middle, last);
            BeamNets.pass(send);
            int out = before - port.energyStorage().stored();
            helper.assertTrue(held(lab) == 10_000 && held(second) < 4_000 && out + 4_000 - held(second) == 10_000, "The lab got " + held(lab) + ", the port gave " + out + " and the generator holds " + held(second));
        } finally {
            column.clear();
        }
        helper.succeed();
    }

    /** A Receive link on a cable that leads to two machines: both are full before anything goes on, also when one of them is full already. */
    @GameTest(template = "test_empty")
    public static void machinesOnACableAreFilledBeforeTheNextLink(GameTestHelper helper) {
        var owner = stronger(player(helper, ResearchNode.BEAM_LINKS));
        var column = new Column(helper);
        List<String> wrong = new ArrayList<>();
        guarded(column, () -> {
            var source = column.generator(1, 0);
            var send = column.link(1, Direction.NORTH, BeamMode.SEND, owner);
            column.set(column.at(3), ModBlocks.RESONANCE_CABLE.get().defaultBlockState());
            var sides = new ResearchLabBlockEntity[2];
            for (int i = 0; i < 2; i++) {
                BlockPos at = i == 0 ? column.at(3).east() : column.at(3).west();
                column.set(at, ModBlocks.RESEARCH_LAB.get().defaultBlockState());
                sides[i] = (ResearchLabBlockEntity) column.level.getBlockEntity(at);
            }
            var first = column.link(3, Direction.NORTH, BeamMode.RECEIVE, owner);
            var next = column.machine(6);
            var last = column.link(6, Direction.NORTH, BeamMode.RECEIVE, owner);
            join(helper, owner, send, first);
            join(helper, owner, first, last);
            for (int go = 0; go < 4; go++) {
                source.buffer().add(MADE - held(source) - send.carry());
                int full = go / 2;
                for (int i = 0; i < 2; i++) {
                    sides[i].power().set(sides[i].power().getMaxEnergyStored() - (i == full ? 0 : 80_000));
                }
                int before = held(sides[1 - full]);
                int had = held(next);
                BeamNets.pass(send);
                int got = held(sides[1 - full]) - before;
                WrightsMod.LOGGER.info("Beam row over a cable, room for 80,000: got {} and the next {}", got, held(next) - had);
                if (got != 80_000 || held(next) - had != 20_000) {
                    wrong.add(got + " and " + (held(next) - had));
                }
            }
        });
        column.clear();
        helper.assertTrue(wrong.isEmpty(), "The machine on the cable and the next one got " + wrong);
        helper.succeed();
    }

    // ------------------------------------------------------------------ as the game runs it

    /**
     * Three Wrightports after a strong generator, with settings as they are. A port takes 10,000 a tick however much the beam brings, so
     * all three fill at the same time, each with what the ones before it did not take. The links say how much goes where.
     */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void threeWrightportsAfterAStrongGeneratorAllFillAtOnce(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS, ResearchNode.STRONGER_BEAMS);
        var column = new Column(helper);
        BlockState state = ModBlocks.CRYSTAL_GENERATOR.get().defaultBlockState();
        column.set(column.at(1), state);
        column.set(column.at(2), state.setValue(CrystalGeneratorBlock.HALF, DoubleBlockHalf.UPPER));
        var source = (CrystalGeneratorBlockEntity) column.level.getBlockEntity(column.at(1));
        source.buffer().set(20_000_000);
        var send = column.link(2, Direction.UP, BeamMode.SEND, owner);
        List<WrightportBlockEntity> ports = new ArrayList<>();
        List<BeamLinkBlockEntity> links = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ports.add(port(column, 5 + 3 * i, owner, 0));
            links.add(column.link(5 + 3 * i, Direction.NORTH, BeamMode.RECEIVE, owner));
        }
        // The first is nearly full, and beams to both the others.
        ports.getFirst().energyStorage().loadAmount(186_000);
        join(helper, owner, send, links.get(0));
        join(helper, owner, links.get(0), links.get(1));
        join(helper, owner, links.get(0), links.get(2));
        int[] had = ports.stream().mapToInt(WrightportBlockEntity::energyStored).toArray();
        int full = ports.getFirst().energyStorage().limit();
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick < 40) {
                StringBuilder line = new StringBuilder();
                for (int i = 0; i < 3; i++) {
                    int got = ports.get(i).energyStored() - had[i];
                    line.append(' ').append(ports.get(i).energyStored()).append(" (+").append(got).append(')');
                    helper.assertTrue(got == 0 && tick <= 2 || got == Math.min(10_000, full - had[i]), "In tick " + tick + " port " + i + " got " + got);
                    had[i] = ports.get(i).energyStored();
                }
                WrightsMod.LOGGER.info("Beam row, three ports, tick {}:{}", tick, line);
            } else {
                // From now on each uses all it has, all the time.
                ports.forEach(port -> port.energyStorage().loadAmount(0));
            }
        });
        helper.runAtTickTime(110, () -> {
            var first = links.getFirst();
            String said = "The first says " + first.rate() + " with " + first.rateOn() + " sent on, the others " + links.get(1).rate() + " and " + links.get(2).rate() + ", and the generator's " + send.rate();
            WrightsMod.LOGGER.info("Beam row, three ports: {}", said);
            column.clear();
            helper.assertTrue(first.rate() == 30_000 && first.rateOn() == 20_000 && links.get(1).rate() == 10_000 && links.get(2).rate() == 10_000 && send.rate() == 30_000, said);
            helper.succeed();
        });
    }

    /** Send links all the way, saved and loaded in the middle of it: the numbers and the lit beams say what the machines get. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aRowOfSendLinksShowsWhatEachMachineGetsAlsoAfterLoading(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.BEAM_LINKS);
        var column = new Column(helper);
        var row = new Row(column, owner, false, false, BeamMode.SEND, BeamMode.SEND);
        helper.onEachTick(() -> {
            row.rooms(4_000, 9_000);
            row.source.buffer().add(MADE);
        });
        helper.runAtTickTime(20, () -> {
            for (int i = row.links.length - 1; i >= 0; i--) {
                row.links[i] = reload(helper.getLevel(), row.links[i]);
            }
        });
        helper.runAtTickTime(90, () -> {
            var send = row.links[0];
            var first = row.links[1];
            var last = row.links[2];
            String said = "The generator's link says " + send.rate() + ", the first " + first.rate() + " with " + first.rateOn() + " sent on, and the last " + last.rate() + " with " + last.rateOn();
            boolean lit = send.live(first.getBlockPos()) && first.live(last.getBlockPos());
            column.clear();
            helper.assertTrue(send.rate() == 10_000 && first.rate() == 10_000 && first.rateOn() == 6_000 && last.rate() == 6_000 && last.rateOn() == 0 && lit, said + ", lit " + lit);
            helper.succeed();
        });
    }
}
