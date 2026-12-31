package com.wrights.drone.carry;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.drone.carry.CarryEntry.Phase;
import com.wrights.drone.carry.CarryLedger.Change;
import com.wrights.drone.carry.CarryTrail.Spot;
import com.wrights.job.WrightsGameTestsHelp;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;

/**
 * The carry list over a stop, with lists of their own. The stop: the list is saved and read again, and the chunk
 * is given the block and the numbers it would have had in an older file.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCarryLedger {
    private static final BlockPos A = new BlockPos(1, 1, 1);
    private static final BlockPos B = new BlockPos(1, 2, 1);
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID WRIGHT = UUID.randomUUID();

    private WrightsGameTestsCarryLedger() {
    }

    private static Spot spot(GameTestHelper helper, BlockPos at) {
        return CarryLedger.spot(helper.getLevel(), helper.absolutePos(at));
    }

    private static Change lift(GameTestHelper helper, CarryLedger ledger, BlockPos at, Block block) {
        return ledger.lift(OWNER, WRIGHT, spot(helper, at), block.defaultBlockState(), null, null);
    }

    /** Reads the list as after a start, and loads the chunk with these numbers in it. */
    private static CarryLedger restart(GameTestHelper helper, CarryLedger ledger, Long... numbers) {
        var registries = helper.getLevel().registryAccess();
        CarryLedger read = CarryLedger.load(ledger.save(new CompoundTag(), registries), registries);
        LevelChunk chunk = helper.getLevel().getChunkAt(helper.absolutePos(A));
        helper.assertTrue(chunk == helper.getLevel().getChunkAt(helper.absolutePos(B)), "one chunk");
        Set<Long> others = CarryStamps.of(chunk);
        CarryStamps.set(chunk, new HashSet<>(List.of(numbers)));
        read.settle(helper.getLevel(), chunk);
        helper.assertFalse(read.unsettled(spot(helper, A).area()), "every chunk is settled once");
        Set<Long> left = CarryStamps.of(chunk);
        helper.assertTrue(read.entries().stream().allMatch(entry -> left.containsAll(entry.trail().in(spot(helper, A).area()))), "open moves are in the chunk");
        CarryStamps.set(chunk, others);
        return read;
    }

    private static CarryEntry held(GameTestHelper helper, CarryLedger ledger) {
        return ledger.of(OWNER).orElseThrow(() -> WrightsGameTestsHelp.wrong("the wright has nothing"));
    }

    private static void phase(GameTestHelper helper, CarryLedger ledger, Phase expected) {
        Phase got = ledger.entries().getFirst().phase();
        helper.assertTrue(got == expected, "expected " + expected + ", got " + got);
    }

    @GameTest(template = "test_empty")
    public static void carryListSavesEveryPhase(GameTestHelper helper) {
        CarryLedger ledger = new CarryLedger();
        Change lift = lift(helper, ledger, A, Blocks.CHEST);
        phase(helper, ledger, Phase.LIFTING);
        var registries = helper.getLevel().registryAccess();
        CarryLedger read = CarryLedger.load(ledger.save(new CompoundTag(), registries), registries);
        helper.assertTrue(read.entries().equals(ledger.entries()), "lifting is saved");
        helper.assertTrue(ledger.carries(WRIGHT), "the wright is busy");
        ledger.confirm(spot(helper, A).area(), Set.of(lift.number()));
        phase(helper, ledger, Phase.HELD);
        read = CarryLedger.load(ledger.save(new CompoundTag(), registries), registries);
        helper.assertTrue(read.entries().equals(ledger.entries()), "held is saved");
        Change drop = ledger.drop(held(helper, ledger), spot(helper, B));
        phase(helper, ledger, Phase.DROPPING);
        helper.assertFalse(ledger.carries(WRIGHT), "the wright is free");
        read = CarryLedger.load(ledger.save(new CompoundTag(), registries), registries);
        helper.assertTrue(read.entries().equals(ledger.entries()), "dropping is saved");
        ledger.confirm(spot(helper, B).area(), Set.of(drop.number()));
        helper.assertTrue(ledger.entries().isEmpty(), "nothing left to remember");
        helper.succeed();
    }

    /** Written to a file and read again. */
    static CarryLedger throughDisk(GameTestHelper helper, CarryLedger ledger) {
        var registries = helper.getLevel().registryAccess();
        var folder = helper.getLevel().getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
        var file = folder.resolve("carry_disk_" + UUID.randomUUID() + ".dat");
        ledger.setDirty();
        ledger.save(file.toFile(), registries);
        try {
            CompoundTag read = net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            java.nio.file.Files.delete(file);
            return CarryLedger.load(Nbt.getCompound(read, "data"), registries);
        } catch (java.io.IOException failed) {
            throw new java.io.UncheckedIOException(failed);
        }
    }

    /** Lifted, held and set down again, with the list on the disk each time. */
    private static void everyPhaseThroughDisk(GameTestHelper helper, Block block, CompoundTag mark, java.util.function.Consumer<CompoundTag> check) {
        CompoundTag data = WrightsGameTestsHelp.blockEntity(helper, A).saveWithFullMetadata(helper.getLevel().registryAccess());
        CarryLedger ledger = new CarryLedger();
        Change lift = ledger.lift(OWNER, WRIGHT, spot(helper, A), block.defaultBlockState(), data.copy(), mark);
        for (Phase phase : new Phase[] {Phase.LIFTING, Phase.HELD, Phase.DROPPING}) {
            if (phase == Phase.HELD) {
                ledger.confirm(spot(helper, A).area(), Set.of(lift.number()));
            } else if (phase == Phase.DROPPING) {
                ledger.drop(held(helper, ledger), spot(helper, B));
            }
            CarryLedger read = throughDisk(helper, ledger);
            phase(helper, read, phase);
            helper.assertTrue(read.entries().equals(ledger.entries()), phase + ": the list changed on the disk");
            CarryEntry entry = read.entries().getFirst();
            helper.assertTrue(entry.is(block) && data.equals(entry.data()), phase + ": the contents changed on the disk");
            helper.assertTrue(java.util.Objects.equals(mark, entry.mark()), phase + ": the tag changed on the disk: " + entry.mark());
            check.accept(entry.data());
            // The next phase goes on from what was read.
            ledger = read;
        }
    }

    @GameTest(template = "test_empty")
    public static void carriedContentsAreOnTheDiskInEveryPhase(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        helper.setBlock(A, Blocks.CHEST);
        ChestBlockEntity chest = WrightsGameTestsHelp.blockEntity(helper, A);
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = slot % 3 == 0 ? new ItemStack(Items.DIAMOND_PICKAXE) : new ItemStack(Items.COBBLESTONE, slot + 1);
            if (slot % 3 == 0) {
                stack.setDamageValue(100 + slot);
            }
            if (slot % 2 == 0) {
                stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Nr. " + slot));
            }
            chest.setItem(slot, stack);
        }
        List<ItemStack> before = new java.util.ArrayList<>();
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            before.add(chest.getItem(slot).copy());
        }
        CompoundTag mark = new CompoundTag();
        mark.putInt("v", 1);
        mark.putString("name", "Tools");
        for (CompoundTag tag : new CompoundTag[] {null, mark}) {
            everyPhaseThroughDisk(helper, Blocks.CHEST, tag, data -> {
                ChestBlockEntity read = new ChestBlockEntity(helper.absolutePos(A), Blocks.CHEST.defaultBlockState());
                Levels.load(read, data, registries);
                for (int slot = 0; slot < before.size(); slot++) {
                    helper.assertTrue(ItemStack.matches(before.get(slot), read.getItem(slot)), "slot " + slot + ": " + before.get(slot) + " became " + read.getItem(slot));
                }
            });
        }
        chest.clearContent();
        helper.setBlock(A, Blocks.SPAWNER);
        ((net.minecraft.world.level.block.entity.SpawnerBlockEntity) WrightsGameTestsHelp.blockEntity(helper, A)).setEntityId(net.minecraft.world.entity.EntityType.BLAZE, helper.getLevel().getRandom());
        everyPhaseThroughDisk(helper, Blocks.SPAWNER, null, data ->
                helper.assertTrue(Nbt.getString(Nbt.getCompound(Nbt.getCompound(data, "SpawnData"), "entity"), "id").equals("minecraft:blaze"), "not a blaze: " + data));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryListFromBeforeTagsLoads(GameTestHelper helper) {
        CarryLedger ledger = new CarryLedger();
        lift(helper, ledger, A, Blocks.CHEST);
        var registries = helper.getLevel().registryAccess();
        CompoundTag saved = ledger.save(new CompoundTag(), registries);
        helper.assertFalse(Nbt.getCompound(Nbt.getList(saved, "blocks", net.minecraft.nbt.Tag.TAG_COMPOUND), 0).contains("mark"), "without a tag the entry is as it was before");
        helper.assertTrue(CarryLedger.load(saved, registries).entries().equals(ledger.entries()), "an old entry loads");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryListHoldsOneBlockForEachPlayer(GameTestHelper helper) {
        CarryLedger ledger = new CarryLedger();
        helper.assertTrue(lift(helper, ledger, A, Blocks.CHEST) != null, "first");
        helper.assertTrue(lift(helper, ledger, B, Blocks.SPAWNER) == null, "second is refused");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryLiftNotOnDiskTakesTheOldBlockWhateverIsInIt(GameTestHelper helper) {
        CarryLedger ledger = new CarryLedger();
        lift(helper, ledger, A, Blocks.CHEST);
        helper.setBlock(A, Blocks.CHEST);
        ((ChestBlockEntity) WrightsGameTestsHelp.blockEntity(helper, A)).setItem(0, new ItemStack(Items.DIAMOND, 5));
        CarryLedger read = restart(helper, ledger);
        helper.assertBlockPresent(Blocks.AIR, A);
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(helper.absolutePos(A)).inflate(1)).isEmpty(),
                "nothing on the ground");
        held(helper, read);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryLeavesAnyOtherBlockAlone(GameTestHelper helper) {
        CarryLedger ledger = new CarryLedger();
        Change lift = lift(helper, ledger, A, Blocks.CHEST);
        helper.setBlock(A, Blocks.BARREL);
        held(helper, restart(helper, ledger));
        helper.assertBlockPresent(Blocks.BARREL, A);
        // On the disk: a chest there now is a new one.
        helper.setBlock(A, Blocks.CHEST);
        CarryLedger read = restart(helper, ledger, lift.number());
        helper.assertBlockPresent(Blocks.CHEST, A);
        helper.assertTrue(held(helper, read).phase() == Phase.HELD, "the lift is confirmed");
        helper.setBlock(A, Blocks.AIR);
        held(helper, restart(helper, ledger));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryDropIsOnDiskOrComesBack(GameTestHelper helper) {
        CarryLedger ledger = new CarryLedger();
        Change lift = lift(helper, ledger, A, Blocks.BUDDING_AMETHYST);
        ledger.confirm(spot(helper, A).area(), Set.of(lift.number()));
        Change drop = ledger.drop(held(helper, ledger), spot(helper, B));
        helper.setBlock(B, Blocks.BUDDING_AMETHYST);
        helper.assertTrue(restart(helper, ledger, drop.number()).entries().isEmpty(), "written: forgotten");
        helper.assertBlockPresent(Blocks.BUDDING_AMETHYST, B);
        helper.setBlock(B, Blocks.AIR);
        helper.assertTrue(held(helper, restart(helper, ledger)).is(Blocks.BUDDING_AMETHYST), "not written: carried again");
        helper.succeed();
    }

    /** A drop at B that may not be on the disk, then lifted from B: one entry, one block, wherever it stops. */
    @GameTest(template = "test_empty")
    public static void carryLiftFromAnOpenDropGoesOnWithIt(GameTestHelper helper) {
        CarryLedger ledger = new CarryLedger();
        Change first = lift(helper, ledger, A, Blocks.SPAWNER);
        Change drop = ledger.drop(held(helper, ledger), spot(helper, B));
        // By another player, too.
        UUID other = UUID.randomUUID();
        Change second = ledger.lift(other, null, spot(helper, B), Blocks.SPAWNER.defaultBlockState(), null, null);
        helper.assertTrue(ledger.entries().size() == 1 && second.entry().id().equals(first.entry().id()), "the same entry goes on");
        helper.assertTrue(ledger.of(OWNER).isEmpty() && ledger.of(other).isPresent(), "it is the other player's now");

        // Nothing written since before the first lift: the block still stands at A.
        helper.setBlock(A, Blocks.SPAWNER);
        helper.assertTrue(restart(helper, ledger).held(other).size() == 1, "one block");
        helper.assertBlockPresent(Blocks.AIR, A);
        // Written after the drop: it stands at B.
        helper.setBlock(B, Blocks.SPAWNER);
        CarryLedger read = restart(helper, ledger, first.number(), drop.number());
        helper.assertTrue(read.held(other).size() == 1 && read.held(OWNER).isEmpty(), "one block");
        helper.assertBlockPresent(Blocks.AIR, B);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryKeepsBothWhenAnOlderDropComesBack(GameTestHelper helper) {
        CarryLedger ledger = new CarryLedger();
        Change lift = lift(helper, ledger, A, Blocks.SPAWNER);
        ledger.confirm(spot(helper, A).area(), Set.of(lift.number()));
        ledger.drop(held(helper, ledger), spot(helper, B));
        Change newer = lift(helper, ledger, A, Blocks.CHEST);
        ledger.confirm(spot(helper, A).area(), Set.of(newer.number()));
        CarryLedger read = restart(helper, ledger);
        helper.assertTrue(read.held(OWNER).size() == 2, "both are kept");
        helper.assertTrue(held(helper, read).is(Blocks.CHEST), "the newer one is shown first");
        helper.assertTrue(read.carries(WRIGHT), "by the wright that had it");
        read.drop(held(helper, read), spot(helper, A));
        helper.assertTrue(held(helper, read).is(Blocks.SPAWNER), "then the older one");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryNumbersLeaveTheChunk(GameTestHelper helper) {
        var level = helper.getLevel();
        LevelChunk chunk = level.getChunkAt(helper.absolutePos(A));
        CarryLedger ledger = new CarryLedger();
        Change lift = lift(helper, ledger, A, Blocks.CHEST);
        CarryStamps.add(chunk, lift.number());
        ledger.confirm(spot(helper, A).area(), Set.of(lift.number()));
        ledger.wash(level.getServer());
        helper.assertTrue(CarryStamps.of(chunk).contains(lift.number()), "stays while the file still asks for it");
        ledger.save(level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("carry_test.dat").toFile(), level.registryAccess());
        ledger.wash(level.getServer());
        helper.assertFalse(CarryStamps.of(chunk).contains(lift.number()), "gone once it is on the disk");
        WrightsMod.LOGGER.info("Carry list written in {} ms", ledger.lastWriteNanos() / 1.0E6D);

        // From a backup or a copied world: no block is touched and the number goes.
        helper.setBlock(A, Blocks.CHEST);
        CarryStamps.add(chunk, 12345L);
        Set<Long> others = CarryStamps.of(chunk);
        new CarryLedger().settle(level, chunk);
        helper.assertBlockPresent(Blocks.CHEST, A);
        helper.assertFalse(CarryStamps.of(chunk).contains(12345L), "unknown numbers go");
        others.remove(12345L);
        CarryStamps.set(chunk, others);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryKeepsABlockOfAModThatIsGone(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        CompoundTag state = new CompoundTag();
        state.putString("Name", "gonemod:engine");
        CompoundTag facing = new CompoundTag();
        facing.putString("facing", "north");
        state.put("Properties", facing);
        CompoundTag data = new CompoundTag();
        data.putInt("heat", 7);
        CompoundTag list = new CompoundTag();
        var blocks = new net.minecraft.nbt.ListTag();
        blocks.add(new CarryEntry(UUID.randomUUID(), OWNER, WRIGHT, state, data, null, new CarryTrail(List.of(), true)).save());
        CompoundTag broken = new CompoundTag();
        broken.putString("what", "ever");
        blocks.add(broken);
        list.put("blocks", blocks);
        CarryLedger read = CarryLedger.load(list, registries);
        helper.assertTrue(held(helper, read).block().isEmpty(), "unknown now");
        helper.assertTrue(read.save(new CompoundTag(), registries).equals(list), "saved as it was, also what cannot be read");
        helper.succeed();
    }
}
