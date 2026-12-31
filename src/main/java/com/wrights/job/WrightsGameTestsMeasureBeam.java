package com.wrights.job;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.platform.Chunks;
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamMode;
import com.wrights.power.BeamNets;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/**
 * Measures what Beam Links cost the server in a tick. Not part of the normal test run: it is in the measurement namespace, which
 * only {@code runBuildMeasure} enables. The links are kept from ticking by themselves, and a tick of all of them, as the game
 * does it, is timed from the outside, a thousand times after a warm-up that lets Java finish
 * its work on the code, as on a server that has run for some minutes. The blocks the links sit on (Coal Generators that hold
 * power, Research Labs that take it, stone) answer as they do in the game; their own ticks are not counted.
 */
@GameTestHolder(WrightsGameTestsMeasure.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsMeasureBeam {
    private static final BlockPos SITE = new BlockPos(8192, 80, 8192);
    private static final int WARM = 3_000;
    private static final int ROUNDS = 1_000;

    private WrightsGameTestsMeasureBeam() {
    }

    /** What was built: the links, in the order they tick, and what they sit on. */
    private static final class Field {
        final ServerLevel level;
        final ServerPlayer owner;
        final List<BeamLinkBlockEntity> links = new ArrayList<>();
        final List<CoalGeneratorBlockEntity> generators = new ArrayList<>();
        final List<ResearchLabBlockEntity> machines = new ArrayList<>();
        final List<BlockPos> placed = new ArrayList<>();
        long now;

        Field(GameTestHelper helper) {
            level = helper.getLevel();
            owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MeasureBeam"));
            ResearchLedger.get(level.getServer()).finish(owner.getUUID(), ResearchNode.BEAM_LINKS);
            now = level.getGameTime() + 10;
        }

        private void set(BlockPos at, BlockState state) {
            ChunkPos chunk = Chunks.at(at);
            level.setChunkForced(Chunks.x(chunk), Chunks.z(chunk), true);
            level.setBlock(at, state, Block.UPDATE_CLIENTS);
            placed.add(at);
        }

        /** A block with a link on top of it. {@code kind}: 'g' a generator, 'm' a machine, 's' stone. */
        BeamLinkBlockEntity link(BlockPos host, char kind, BeamMode mode) {
            switch (kind) {
                case 'g' -> {
                    set(host, ModBlocks.COAL_GENERATOR.get().defaultBlockState());
                    generators.add((CoalGeneratorBlockEntity) level.getBlockEntity(host));
                }
                case 'm' -> {
                    set(host, ModBlocks.RESEARCH_LAB.get().defaultBlockState());
                    var machine = (ResearchLabBlockEntity) level.getBlockEntity(host);
                    machines.add(machine);
                }
                default -> set(host, Blocks.STONE.defaultBlockState());
            }
            set(host.above(), ModBlocks.BEAM_LINK.get().defaultBlockState().setValue(BeamLinkBlock.FACING, Direction.UP).setValue(BeamLinkBlock.MODE, mode));
            var link = (BeamLinkBlockEntity) level.getBlockEntity(host.above());
            link.claim(owner);
            links.add(link);
            return link;
        }

        /**
         * One network of 500 links: a chain of 100 Send links, three blocks apart, each with four Receive links on machines beside
         * it. Every tenth link of the chain sits on a generator. Returns the chain.
         */
        List<BeamLinkBlockEntity> chain(BlockPos start) {
            List<BeamLinkBlockEntity> chain = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                BlockPos at = start.offset(i * 3, 0, 0);
                var send = link(at, i % 10 == 0 ? 'g' : 's', BeamMode.SEND);
                if (i > 0) {
                    chain.get(i - 1).connect(send.getBlockPos());
                }
                chain.add(send);
                for (int z : new int[] {-4, -2, 2, 4}) {
                    send.connect(link(at.offset(0, 0, z), 'm', BeamMode.RECEIVE).getBlockPos());
                }
            }
            return chain;
        }

        /** One network of 10 links: a Send link on a generator, a second Send link, and eight Receive links on machines. */
        void small(BlockPos start) {
            var first = link(start, 'g', BeamMode.SEND);
            var second = link(start.offset(2, 0, 0), 's', BeamMode.SEND);
            first.connect(second.getBlockPos());
            for (int i = 0; i < 8; i++) {
                (i < 4 ? first : second).connect(link(start.offset(4 + i * 2, 0, 0), 'm', BeamMode.RECEIVE).getBlockPos());
            }
        }

        void fill(int energy) {
            for (var generator : generators) {
                generator.buffer().take(Integer.MAX_VALUE);
                generator.buffer().add(energy);
            }
            for (var machine : machines) {
                machine.power().set(0);
            }
        }

        /** A tick of every link, as if it were the next game tick. Returns the nanoseconds it took. */
        long round() {
            now++;
            long start = System.nanoTime();
            for (int i = 0; i < links.size(); i++) {
                var link = links.get(i);
                if (!link.isRemoved()) {
                    BeamNets.tick(link, now);
                }
            }
            return System.nanoTime() - start;
        }

        long moved() {
            long sum = 0;
            for (var machine : machines) {
                sum += machine.power().getEnergyStored();
            }
            return sum;
        }

        /** As {@link #time}, but only the networks' own work: asking the blocks, the sums, and moving the power. */
        double[] timeNetworks(List<BeamLinkBlockEntity> one) {
            long[] took = new long[ROUNDS];
            long sum = 0;
            for (int i = 0; i < ROUNDS; i++) {
                long start = System.nanoTime();
                for (int k = 0; k < one.size(); k++) {
                    BeamNets.pass(one.get(k));
                }
                took[i] = System.nanoTime() - start;
                sum += took[i];
            }
            Arrays.sort(took);
            return new double[] {sum / (double) ROUNDS / 1_000.0, took[ROUNDS * 99 / 100] / 1_000.0, took[ROUNDS - 1] / 1_000.0};
        }

        /** Warms up, then times {@link #ROUNDS} rounds. Returns the average, the 99th percentile and the worst, in microseconds. */
        double[] time(int warm) {
            for (int i = 0; i < warm; i++) {
                round();
            }
            long[] took = new long[ROUNDS];
            long sum = 0;
            for (int i = 0; i < ROUNDS; i++) {
                took[i] = round();
                sum += took[i];
            }
            Arrays.sort(took);
            return new double[] {sum / (double) ROUNDS / 1_000.0, took[ROUNDS * 99 / 100] / 1_000.0, took[ROUNDS - 1] / 1_000.0};
        }

        void clear() {
            for (int round = 0; round < 2; round++) {
                for (BlockPos at : placed) {
                    if ((round == 0) == level.getBlockState(at).is(ModBlocks.BEAM_LINK.get())) {
                        level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    }
                }
            }
            for (BlockPos at : placed) {
                ChunkPos chunk = Chunks.at(at);
                level.setChunkForced(Chunks.x(chunk), Chunks.z(chunk), false);
            }
        }
    }

    private static String row(String what, int links, int networks, double[] took, String note) {
        return String.format(Locale.ROOT, "| %s | %d | %d | %.1f | %.1f | %.1f | %s |", what, links, networks, took[0], took[1], took[2], note);
    }

    @GameTest(template = "test_empty", timeoutTicks = 5_000_000)
    public static void measureBeamLinks(GameTestHelper helper) {
        List<String> rows = new ArrayList<>();
        int input = WrightsConfig.LAB_MAX_INPUT.get();
        int room = WrightsConfig.LAB_CAPACITY.get();
        int capacity = WrightsConfig.COAL_GENERATOR_CAPACITY.get();
        WrightsConfig.LAB_MAX_INPUT.set(1_000_000_000);
        WrightsConfig.LAB_CAPACITY.set(1_000_000_000);
        WrightsConfig.COAL_GENERATOR_CAPACITY.set(1_000_000_000);
        BeamNets.hold(true);
        try {
            // (a) one network of 500 links
            Field one = new Field(helper);
            List<BeamLinkBlockEntity> chain = one.chain(SITE);
            one.fill(1_000_000_000);
            long before = one.moved();
            double[] flowing = one.time(WARM);
            long each = (one.moved() - before) / (WARM + ROUNDS);
            rows.add(row("(a) one network of 500 links, power flowing", one.links.size(), 1, flowing, each + " FE moved a tick"));
            // A link in the middle of the chain breaks, and is put back: the tick after each, in which the network is found anew.
            double breakSum = 0;
            double breakWorst = 0;
            double joinSum = 0;
            double joinWorst = 0;
            double removeSum = 0;
            int cycles = 30;
            var owner = one.owner;
            for (int cycle = 0; cycle < cycles; cycle++) {
                var middle = chain.get(50);
                BlockPos at = middle.getBlockPos();
                List<BlockPos> targets = new ArrayList<>(middle.targets());
                BlockState state = middle.getBlockState();
                long start = System.nanoTime();
                one.level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                removeSum += (System.nanoTime() - start) / 1_000.0;
                double took = one.round() / 1_000.0;
                breakSum += took;
                breakWorst = Math.max(breakWorst, took);
                for (int i = 0; i < 20; i++) {
                    one.round();
                }
                one.level.setBlock(at, state.setValue(BeamLinkBlock.ACTIVE, false), Block.UPDATE_CLIENTS);
                var back = (BeamLinkBlockEntity) one.level.getBlockEntity(at);
                back.claim(owner);
                for (BlockPos target : targets) {
                    back.connect(target);
                }
                chain.get(49).connect(at);
                chain.set(50, back);
                one.links.set(one.links.indexOf(middle), back);
                took = one.round() / 1_000.0;
                joinSum += took;
                joinWorst = Math.max(joinWorst, took);
                for (int i = 0; i < 20; i++) {
                    one.round();
                }
            }
            rows.add(String.format(Locale.ROOT, "| (a) the tick after a link in the middle breaks | 499 | 2 | %.1f | - | %.1f | both halves found anew; breaking the block itself took %.1f |",
                    breakSum / cycles, breakWorst, removeSum / cycles));
            rows.add(String.format(Locale.ROOT, "| (a) the tick after it is put back and joined | 500 | 1 | %.1f | - | %.1f | the whole network found anew |", joinSum / cycles, joinWorst));
            one.fill(0);
            double[] idle = one.time(WARM);
            rows.add(row("(a) the same, no power anywhere", one.links.size(), 1, idle, "it looks every tenth tick"));

            // (c) 2,000 links with power flowing, as four networks of 500
            Field four = new Field(helper);
            four.links.addAll(one.links);
            four.generators.addAll(one.generators);
            four.machines.addAll(one.machines);
            four.now = one.now;
            for (int i = 1; i < 4; i++) {
                four.chain(SITE.offset(0, 0, i * 16));
            }
            four.fill(1_000_000_000);
            before = four.moved();
            double[] large = four.time(WARM);
            each = (four.moved() - before) / (WARM + ROUNDS);
            rows.add(row("(c) 2,000 links with power flowing, four networks of 500", four.links.size(), 4, large, each + " FE moved a tick"));
            // The same four, joined into one network.
            for (int i = 1; i < 4; i++) {
                four.links.get(four.links.size() / 4 * (i - 1)).connect(four.links.get(four.links.size() / 4 * i).getBlockPos());
            }
            four.fill(1_000_000_000);
            before = four.moved();
            double[] single = four.time(WARM);
            each = (four.moved() - before) / (WARM + ROUNDS);
            rows.add(row("(c) 2,000 links with power flowing, one network", BeamNets.size(four.links.get(0)), 1, single, each + " FE moved a tick"));
            rows.add(row("(c) of that, the network's own work", four.links.size(), 1, four.timeNetworks(four.links.subList(0, 1)), "the rest is the links' own ticks"));
            four.fill(0);
            rows.add(row("(c) the same, no power anywhere", four.links.size(), 4, four.time(WARM), ""));
            four.clear();
            one.clear();

            // (b) 200 networks of 10 links; with power flowing that is the other shape of (c)
            Field many = new Field(helper);
            for (int i = 0; i < 200; i++) {
                many.small(SITE.offset((i % 10) * 24, 0, 100 + (i / 10) * 2));
            }
            many.fill(1_000_000_000);
            before = many.moved();
            double[] small = many.time(WARM);
            each = (many.moved() - before) / (WARM + ROUNDS);
            rows.add(row("(b), (c) 200 networks of 10 links, power flowing", many.links.size(), 200, small, each + " FE moved a tick"));
            many.fill(0);
            rows.add(row("(b) the same, no power anywhere", many.links.size(), 200, many.time(WARM), ""));
            many.clear();
        } finally {
            BeamNets.hold(false);
            WrightsConfig.LAB_MAX_INPUT.set(input);
            WrightsConfig.LAB_CAPACITY.set(room);
            WrightsConfig.COAL_GENERATOR_CAPACITY.set(capacity);
        }
        List<String> out = new ArrayList<>();
        out.add("# Beam Links: what a server tick costs");
        out.add("");
        out.add("Microseconds for one tick of all the links, " + ROUNDS + " ticks after " + WARM + " to warm up.");
        out.add("");
        out.add("| case | links | networks | average | 99 of 100 | worst | |");
        out.add("|---|---|---|---|---|---|---|");
        out.addAll(rows);
        for (String row : rows) {
            WrightsMod.LOGGER.info("MEASURE beam {}", row);
        }
        try {
            Path dir = Path.of(System.getProperty("wrights.measure.out", "build/measure"));
            Files.createDirectories(dir);
            Files.write(dir.resolve("measure-beam.md"), out);
        } catch (IOException ex) {
            WrightsMod.LOGGER.error("Could not write the Beam Link measurement", ex);
        }
        helper.succeed();
    }
}
