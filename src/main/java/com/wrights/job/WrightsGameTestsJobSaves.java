package com.wrights.job;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.wrights.WrightsMod;
import com.wrights.job.WrightsGameTestsDryPort.Work;
import com.wrights.job.WrightsGameTestsDryPort.Yard;
import com.wrights.platform.Chunks;
import com.wrights.platform.Nbt;
import com.wrights.schematic.SchematicLibrary;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The list of jobs and the chunks they work in are the same age on the disk, also right after another save. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsJobSaves {
    private static final int ROW = 7600;

    private WrightsGameTestsJobSaves() {
    }

    /** Two saves shortly after each other in the middle of a job. The game leaves the chunk out of the second one. */
    @GameTest(template = "test_empty", batch = "jobSaves1", timeoutTicks = 2400)
    public static void aSaveHasTheJobAndItsBlocks(GameTestHelper helper) {
        List<Yard> yards = new ArrayList<>();
        for (Work work : Work.values()) {
            yards.add(new Yard(helper.getLevel(), ROW + yards.size() * 4, ROW, work));
        }
        List<String> wrong = new ArrayList<>();
        WrightsGameTestsDryPort.run(helper, yards, 1200, 1, (yard, i) -> yard.port(5, WrightsGameTestsDryPort.FULL), (yard, now) -> {
            if (yard != yards.getLast() || now != 14 && now != 16) {
                return;
            }
            // However slow the computer is: this looks at the disk in the same tick.
            JobSaves.slice = Long.MAX_VALUE / 4;
            save(yard.level, false);
            JobSaves.slice = JobSaves.SLICE;
            CompoundTag expected = SchematicLibrary.get(yard.level.getServer()).save(new CompoundTag(), yard.level.registryAccess());
            CompoundTag there = list(yard.level);
            if (!Nbt.getList(expected, "jobs", Tag.TAG_COMPOUND).equals(Nbt.getList(there, "jobs", Tag.TAG_COMPOUND))
                    || !Set.copyOf(Nbt.getList(expected, "schematics", Tag.TAG_COMPOUND)).equals(Set.copyOf(Nbt.getList(there, "schematics", Tag.TAG_COMPOUND)))) {
                wrong.add("The file is not the same as the list at " + now);
            }
            for (Yard each : yards) {
                int done = each.changed();
                int blocks = blocksOnDisk(each);
                int listed = listedOnDisk(each);
                int items = itemsOnDisk(each);
                int shouldHave = each.chest().getItem(0).getCount() + each.chest().getItem(1).getCount();
                if (done == 0 || done == WrightsGameTestsDryPort.BLOCKS || blocks != done || listed != blocks || items != shouldHave) {
                    wrong.add(each.work + " at " + now + ": " + done + " done, " + blocks + " in the saved chunk, " + listed + " in the list, " + items + " items in the saved chest and not " + shouldHave);
                }
            }
        }, (yard, i) -> wrong.isEmpty() ? WrightsGameTestsDryPort.finished(yard, 3) : String.join(" / ", wrong));
    }

    /** With many chunks they are saved over several ticks, and the list on the disk stays the old one until they are all there. */
    @GameTest(template = "test_empty", batch = "jobSaves2", timeoutTicks = 1200)
    public static void theListWaitsForManyChunks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SchematicLibrary library = SchematicLibrary.get(level.getServer());
        List<BlockPos> spots = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            spots.add(new BlockPos((ROW + i) * 16 + 8, 150, (ROW + 20) * 16 + 8));
            level.setChunkForced(ROW + i, ROW + 20, true);
        }
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (tick[0] == 0) {
                WrightsGameTestsLand.awaken(level, () -> spots.stream().allMatch(level::isPositionEntityTicking));
            }
            if (tick[0] > 40 || tick[0] == 0 && !spots.stream().allMatch(level::isPositionEntityTicking)) {
                return;
            }
            int now = tick[0]++;
            if (now == 0) {
                // What tests before this one left goes first. A full save does not start the ten seconds, an ordinary one does.
                save(level, true);
                change(level, spots, Blocks.STONE.defaultBlockState());
                save(level, false);
                helper.assertTrue(!JobSaves.waiting(), "the first save left something");
                JobSaves.slice = 0L;
                change(level, spots, Blocks.GOLD_BLOCK.defaultBlockState());
                library.setSupply(new UUID(76, 1), net.minecraft.core.GlobalPos.of(level.dimension(), spots.getFirst()));
                save(level, false);
                helper.assertTrue(JobSaves.waiting() && !supplyOnDisk(1), "the list did not wait for its chunks");
            } else if (now == 3) {
                helper.assertTrue(JobSaves.waiting() && !supplyOnDisk(1), "all chunks were saved in three ticks");
            } else if (now == 20) {
                IOUtilities.waitUntilIOWorkerComplete();
                helper.assertTrue(!JobSaves.waiting() && JobSaves.lastCost().chunks() >= spots.size(), "waiting " + JobSaves.waiting() + ", " + JobSaves.lastCost());
                helper.assertTrue(supplyOnDisk(1) && spots.stream().allMatch(pos -> onDisk(level, pos).is(Blocks.GOLD_BLOCK)), "something is not on the disk");
                // Nothing has changed since, so no chunk is saved again.
                library.setDirty();
                save(level, false);
                helper.assertTrue(!JobSaves.waiting() && JobSaves.lastCost().chunks() == 0, "saved again: " + JobSaves.lastCost());
                // A save that waits for the disk, as when the server stops, must not wait for a later tick.
                change(level, spots, Blocks.IRON_BLOCK.defaultBlockState());
                library.setSupply(new UUID(76, 2), net.minecraft.core.GlobalPos.of(level.dimension(), spots.getFirst()));
                save(level, false);
                helper.assertTrue(JobSaves.waiting(), "the list did not wait the second time");
                save(level, true);
                helper.assertTrue(!JobSaves.waiting() && supplyOnDisk(2), "the list is not on the disk after a full save");
            } else if (now == 21) {
                JobSaves.slice = JobSaves.SLICE;
                library.setSupply(new UUID(76, 1), null);
                library.setSupply(new UUID(76, 2), null);
                change(level, spots, Blocks.AIR.defaultBlockState());
                spots.forEach(pos -> level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, false));
                helper.succeed();
            }
        });
    }

    private static void change(ServerLevel level, List<BlockPos> spots, BlockState state) {
        for (BlockPos pos : spots) {
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            JobSaves.changed(level, pos);
        }
    }

    /** As the game saves by itself every five minutes, or in full as when it stops. */
    private static void save(ServerLevel level, boolean full) {
        level.getServer().saveAllChunks(true, full, false);
        IOUtilities.waitUntilIOWorkerComplete();
    }

    private static CompoundTag list(ServerLevel level) {
        Path file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(SchematicLibrary.DATA_ID + ".dat");
        try {
            return Files.exists(file) ? Nbt.getCompound(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()), "data") : new CompoundTag();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean supplyOnDisk(int which) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        ListTag supplies = Nbt.getList(list(server.overworld()), "supplies", Tag.TAG_COMPOUND);
        return supplies.stream().anyMatch(each -> new UUID(76, which).equals(Nbt.getUUID(((CompoundTag) each), "player")));
    }

    private static int listedOnDisk(Yard yard) {
        for (Tag job : Nbt.getList(list(yard.level), "jobs", Tag.TAG_COMPOUND)) {
            if (Nbt.getUUID(((CompoundTag) job), "id").equals(yard.job.id())) {
                return Nbt.getInt(((CompoundTag) job), "placed");
            }
        }
        return Integer.MAX_VALUE;
    }

    private static int blocksOnDisk(Yard yard) {
        int done = 0;
        for (int i = 0; i < WrightsGameTestsDryPort.BLOCKS; i++) {
            done += onDisk(yard.level, yard.cell(i)).is(Blocks.STONE) != (yard.work == Work.DIG) ? 1 : 0;
        }
        return done;
    }

    private static int itemsOnDisk(Yard yard) {
        for (Tag entity : Nbt.getList(chunk(yard.level, yard.box()), "block_entities", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) entity;
            if (new BlockPos(Nbt.getInt(tag, "x"), Nbt.getInt(tag, "y"), Nbt.getInt(tag, "z")).equals(yard.box())) {
                return Nbt.getList(tag, "Items", Tag.TAG_COMPOUND).stream().mapToInt(item -> Nbt.getInt(((CompoundTag) item), "count")).sum();
            }
        }
        return -1;
    }

    private static CompoundTag chunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().chunkMap.read(Chunks.at(pos)).join().orElseThrow();
    }

    private static BlockState onDisk(ServerLevel level, BlockPos pos) {
        var codec = PalettedContainer.codecRW(Block.BLOCK_STATE_REGISTRY, BlockState.CODEC, PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());
        for (Tag each : Nbt.getList(chunk(level, pos), "sections", Tag.TAG_COMPOUND)) {
            CompoundTag section = (CompoundTag) each;
            if (Nbt.getByte(section, "Y") == pos.getY() >> 4 && section.contains("block_states")) {
                return codec.parse(NbtOps.INSTANCE, Nbt.getCompound(section, "block_states")).getOrThrow().get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
            }
        }
        return Blocks.AIR.defaultBlockState();
    }
}
