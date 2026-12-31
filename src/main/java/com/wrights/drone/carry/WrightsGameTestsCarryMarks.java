package com.wrights.drone.carry;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.carry.CarryActions.Result;
import com.wrights.drone.carry.CarryEntry.Phase;
import com.wrights.entity.DroneEntity;
import com.wrights.item.ModItems;
import com.wrights.job.WrightsGameTestsCarry;
import com.wrights.job.WrightsGameTestsHelp;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.platform.Entities;
import com.wrights.platform.Nbt;

/** The storage tag of a carried chest: it goes along, and a stop at any moment neither loses it nor leaves a copy. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCarryMarks {
    private static final BlockPos PORT = new BlockPos(0, 1, 0);
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    private static final BlockPos FLOOR = new BlockPos(1, 1, 2);
    private static final BlockPos TO = FLOOR.above();
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final int ENERGY = 1_000_000;

    private WrightsGameTestsCarryMarks() {
    }

    private static MinecraftServer server(GameTestHelper helper) {
        return helper.getLevel().getServer();
    }

    private static GlobalPos at(GameTestHelper helper, BlockPos pos) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(pos));
    }

    private static ChestTag tag(GameTestHelper helper, BlockPos pos) {
        return StorageNets.tagAt(helper.getLevel(), helper.absolutePos(pos));
    }

    /** A player ready to carry, their placed port, and a chest with a diamond and a full tag at AT. */
    private static ServerPlayer start(GameTestHelper helper) {
        ServerPlayer player = WrightsGameTestsCarry.carrier(helper, ENERGY);
        helper.setBlock(PORT, ModBlocks.WRIGHTPORT.get());
        ((WrightportBlockEntity) WrightsGameTestsHelp.blockEntity(helper, PORT)).assignOwner(player.getUUID(), "Carry");
        chest(helper, AT);
        mark(helper, player, AT);
        return player;
    }

    private static void chest(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, Blocks.CHEST);
        ((Container) WrightsGameTestsHelp.blockEntity(helper, pos)).setItem(3, new ItemStack(Items.DIAMOND, 7));
    }

    private static void mark(GameTestHelper helper, ServerPlayer owner, BlockPos pos) {
        StorageLedger.get(server(helper)).put(new ChestTag(at(helper, pos), null, owner.getUUID(), at(helper, PORT), ChestRole.REQUEST,
                ChestFilter.request(Map.of(COAL, 48)), 3, "Fuel box", false));
    }

    private static void whole(GameTestHelper helper, ChestTag tag, UUID owner, GlobalPos port) {
        helper.assertTrue(tag != null && tag.role() == ChestRole.REQUEST && tag.filter().wanted().equals(Map.of(COAL, 48)) && tag.priority() == 3
                && tag.name().equals("Fuel box") && tag.owner().equals(owner) && java.util.Objects.equals(tag.port(), port), "the tag is " + tag);
    }

    private static void none(GameTestHelper helper, BlockPos pos) {
        helper.assertTrue(tag(helper, pos) == null && StorageLedger.get(server(helper)).tag(at(helper, pos)) == null, "a tag is left at " + pos);
    }

    private static CarryEntry entry(CarryLedger ledger, ServerPlayer player) {
        return ledger.entries().stream().filter(entry -> entry.owner().equals(player.getUUID())).findFirst()
                .orElseThrow(() -> WrightsGameTestsHelp.wrong("the list does not have it"));
    }

    private static CarryLedger ledger(GameTestHelper helper) {
        return CarryLedger.get(server(helper));
    }

    private static void up(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
        // One on its way home from the last time is not free yet.
        helper.getLevel().getEntitiesOfClass(DroneEntity.class, new AABB(helper.absolutePos(AT)).inflate(16),
                drone -> player.getUUID().equals(drone.ownerId())).forEach(DroneEntity::discard);
        // Many lifts without paying.
        player.setGameMode(GameType.CREATIVE);
        WrightsGameTestsCarry.open(() -> WrightsGameTestsCarry.done(helper, WrightsGameTestsCarry.up(helper, player, pos)));
    }

    private static Result drop(GameTestHelper helper, ServerPlayer player, BlockPos floor) {
        Result result = CarryActions.drop(player, helper.absolutePos(floor), Direction.UP, 0);
        WrightsGameTestsCarry.done(helper, result);
        return result;
    }

    @GameTest(template = "test_empty")
    public static void carriedChestKeepsItsTag(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        up(helper, player, AT);
        none(helper, AT);
        helper.assertTrue(Nbt.getInt(entry(ledger(helper), player).mark(), "v") == 1, "the tag is with the block");
        helper.assertTrue(drop(helper, player, FLOOR).note() == null, "nothing to say");
        whole(helper, tag(helper, TO), player.getUUID(), at(helper, PORT));
        none(helper, AT);
        helper.assertTrue(((Container) WrightsGameTestsHelp.blockEntity(helper, TO)).getItem(3).getCount() == 7, "and its contents");
        // And back to where it stood, over the block below.
        helper.setBlock(AT.below(), Blocks.STONE);
        up(helper, player, TO);
        drop(helper, player, AT.below());
        whole(helper, tag(helper, AT), player.getUUID(), at(helper, PORT));
        none(helper, TO);
        // Lifted and set down on the same spot.
        up(helper, player, AT);
        drop(helper, player, AT.below());
        whole(helper, tag(helper, AT), player.getUUID(), at(helper, PORT));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carriedChestKeepsItsTagInAnotherDimension(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        up(helper, player, AT);
        ServerLevel nether = server(helper).getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "no Nether in the test world");
        BlockPos floor = helper.absolutePos(AT).atY(200);
        nether.getChunk(floor);
        nether.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        nether.setBlockAndUpdate(floor.above(), Blocks.AIR.defaultBlockState());
        var there = new FakePlayer(nether, new GameProfile(player.getUUID(), "Carry"));
        Entities.put(there, floor.above(2).getCenter());
        there.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        Result result = CarryActions.drop(there, floor, Direction.UP, 0);
        WrightsGameTestsCarry.done(helper, result);
        helper.assertTrue(result.note() == null, "nothing to say");
        // No port there: the owner's personal net.
        whole(helper, StorageNets.tagAt(nether, floor.above()), player.getUUID(), null);
        none(helper, AT);
        StorageNets.takeTag(nether, floor.above());
        nether.removeBlockEntity(floor.above());
        nether.setBlockAndUpdate(floor.above(), Blocks.AIR.defaultBlockState());
        helper.succeed();
    }

    /** The list the game uses is written, read again in its place, and settled as at a start. */
    @GameTest(template = "test_empty")
    public static void carriedChestKeepsItsTagOverARestart(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        up(helper, player, AT);
        MinecraftServer server = server(helper);
        CarryLedger read = WrightsGameTestsCarryLedger.throughDisk(helper, ledger(helper));
        server.overworld().getDataStorage().set(CarryLedger.DATA_ID, read);
        CarrySaves.onStarted(new ServerStartedEvent(server));
        helper.assertTrue(ledger(helper) == read, "the read list is used");
        none(helper, AT);
        drop(helper, player, FLOOR);
        whole(helper, tag(helper, TO), player.getUUID(), at(helper, PORT));
        helper.assertTrue(((Container) WrightsGameTestsHelp.blockEntity(helper, TO)).getItem(3).getCount() == 7, "and its contents");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void halfOfADoubleChestLeavesTheTag(GameTestHelper helper) {
        ServerPlayer player = WrightsGameTestsCarry.carrier(helper, ENERGY);
        BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        BlockPos other = AT.relative(ChestBlock.getConnectedDirection(chest.setValue(ChestBlock.TYPE, ChestType.LEFT)));
        // Either half: the one the tag is kept on, and the other.
        for (boolean first : new boolean[] {true, false}) {
            helper.setBlock(PORT, ModBlocks.WRIGHTPORT.get());
            ((WrightportBlockEntity) WrightsGameTestsHelp.blockEntity(helper, PORT)).assignOwner(player.getUUID(), "Carry");
            helper.setBlock(TO, Blocks.AIR);
            helper.setBlock(AT, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
            helper.setBlock(other, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
            BlockPos lifted = first ? AT : other;
            BlockPos stays = first ? other : AT;
            StorageNets.takeTag(helper.getLevel(), helper.absolutePos(AT));
            GlobalPos normal = com.wrights.logistics.ChestSpots.normal(helper.getLevel(), helper.absolutePos(AT));
            StorageLedger.get(server(helper)).put(new ChestTag(normal, null, player.getUUID(), at(helper, PORT), ChestRole.REQUEST,
                    ChestFilter.request(Map.of(COAL, 48)), 3, "Fuel box", false));
            up(helper, player, lifted);
            helper.assertTrue(entry(ledger(helper), player).mark() == null, "nothing goes along");
            none(helper, lifted);
            whole(helper, tag(helper, stays), player.getUUID(), at(helper, PORT));
            helper.assertTrue(drop(helper, player, FLOOR).note() == null, "it had no tag of its own");
            none(helper, TO);
            whole(helper, tag(helper, stays), player.getUUID(), at(helper, PORT));
            StorageNets.takeTag(helper.getLevel(), helper.absolutePos(stays));
            helper.setBlock(AT, Blocks.AIR);
            helper.setBlock(other, Blocks.AIR);
        }
        helper.succeed();
    }

    /** The mod's own chests have the role in the block, and breaking one takes its tag away. A lift is not breaking. */
    @GameTest(template = "test_empty")
    public static void ownChestsKeepRoleSettingsAndContents(GameTestHelper helper) {
        ServerPlayer player = WrightsGameTestsCarry.carrier(helper, ENERGY);
        helper.setBlock(PORT, ModBlocks.WRIGHTPORT.get());
        ((WrightportBlockEntity) WrightsGameTestsHelp.blockEntity(helper, PORT)).assignOwner(player.getUUID(), "Carry");
        for (ChestRole role : ChestRole.CHESTS) {
            var block = ModBlocks.roleChest(role).get();
            helper.setBlock(TO, Blocks.AIR);
            helper.setBlock(AT, block.defaultBlockState().setValue(com.wrights.block.RoleChestBlock.FACING, Direction.EAST));
            var from = (com.wrights.block.RoleChestBlockEntity) WrightsGameTestsHelp.blockEntity(helper, AT);
            for (int slot = 0; slot < from.inside().getContainerSize(); slot++) {
                // With a Stack Upgrade IV in the chest: up to 972 in a slot, far more than a stack.
                from.inside().setItem(slot, new ItemStack(Items.DIAMOND, (slot + 1) * 18));
            }
            from.upgrades().setItem(0, new ItemStack(com.wrights.item.ModItems.stackUpgrade(4)));
            ChestFilter filter = role == ChestRole.REQUEST ? ChestFilter.request(Map.of(COAL, 48)) : ChestFilter.pick(List.of(COAL), List.of());
            StorageLedger.get(server(helper)).put(new ChestTag(at(helper, AT), null, player.getUUID(), at(helper, PORT), role, filter, 4, "Box", false));
            up(helper, player, AT);
            helper.assertBlockPresent(Blocks.AIR, AT);
            none(helper, AT);
            helper.assertTrue(entry(ledger(helper), player).mark() != null, role + ": the tag goes along");
            helper.assertTrue(drop(helper, player, FLOOR).note() == null, role + ": nothing to say");
            helper.assertBlockPresent(block, TO);
            ChestTag tag = tag(helper, TO);
            helper.assertTrue(new ChestTag(at(helper, TO), null, player.getUUID(), at(helper, PORT), role, filter, 4, "Box", false).equals(tag), role + ": the tag is " + tag);
            var moved = (com.wrights.block.RoleChestBlockEntity) WrightsGameTestsHelp.blockEntity(helper, TO);
            Container to = moved.inside();
            for (int slot = 0; slot < to.getContainerSize(); slot++) {
                helper.assertTrue(to.getItem(slot).is(Items.DIAMOND) && to.getItem(slot).getCount() == (slot + 1) * 18, role + " slot " + slot + ": " + to.getItem(slot));
            }
            helper.assertTrue(moved.upgrade().is(com.wrights.item.ModItems.stackUpgrade(4)) && moved.stacks() == 16, role + ": the upgrade is " + moved.upgrade());
            // Emptied as a command does it, so that the chest throws nothing when the next one takes its place.
            moved.clearContent();
        }
        var items = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(4));
        helper.assertTrue(items.isEmpty(), "on the ground: " + items);
        helper.succeed();
    }

    /** Under a solid block a chest cannot be opened, and has its tag all the same. */
    @GameTest(template = "test_empty")
    public static void chestSetDownUnderABlockKeepsItsTag(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        up(helper, player, AT);
        helper.setBlock(TO.above(), Blocks.STONE);
        helper.assertTrue(drop(helper, player, FLOOR).note() == null, "nothing to say");
        whole(helper, tag(helper, TO), player.getUUID(), at(helper, PORT));
        helper.succeed();
    }

    /** What the server does with the click that the client sends along with every tool. */
    @GameTest(template = "test_empty")
    public static void aClickTheToolHasDoesNotOpenTheChest(GameTestHelper helper) {
        ServerPlayer player = WrightsGameTestsCarry.carrier(helper, ENERGY);
        for (var block : new net.minecraft.world.level.block.Block[] {Blocks.CHEST, Blocks.BARREL, Blocks.FURNACE, ModBlocks.roleChest(ChestRole.DUMP).get()}) {
            helper.setBlock(AT, block);
            BlockPos pos = helper.absolutePos(AT);
            var hit = new net.minecraft.world.phys.BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
            for (InteractionHand hand : InteractionHand.values()) {
                // The controller may be in the other hand.
                player.setItemInHand(InteractionHand.MAIN_HAND, hand == InteractionHand.MAIN_HAND ? new ItemStack(ModItems.CONTROLLER.get()) : new ItemStack(Items.STICK));
                player.setItemInHand(InteractionHand.OFF_HAND, hand == InteractionHand.OFF_HAND ? new ItemStack(ModItems.CONTROLLER.get()) : ItemStack.EMPTY);
                com.wrights.network.ControllerClicks.take(player, pos);
                var event = net.neoforged.neoforge.common.CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit);
                helper.assertTrue(event.getUseBlock().isFalse() && event.getUseItem().isFalse(), block + " opened with the controller in " + hand);
                event = net.neoforged.neoforge.common.CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit);
                helper.assertFalse(event.getUseBlock().isFalse(), "only that one click");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void tagThatCannotBePutBackIsToldOnce(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        up(helper, player, AT);
        // From a newer version of the mod.
        CarryEntry entry = entry(ledger(helper), player);
        entry.mark().putInt("v", 99);
        Result result = drop(helper, player, FLOOR);
        helper.assertTrue(result.note() != null && result.note().getContents() instanceof TranslatableContents text
                && text.getKey().equals("message.wrights.carry_tag_lost"), "said: " + result.note());
        helper.assertTrue(((Container) WrightsGameTestsHelp.blockEntity(helper, TO)).getItem(3).getCount() == 7, "the chest stands with its contents");
        none(helper, TO);
        helper.assertTrue(entry(ledger(helper), player).mark() == null, "and is not tried again after a stop");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void refusedOrUndoneLiftKeepsTheTag(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        ChestTag before = tag(helper, AT);
        ServerPlayer poor = WrightsGameTestsCarry.carrier(helper, 0);
        WrightsGameTestsCarry.open(() -> helper.assertFalse(WrightsGameTestsCarry.up(helper, poor, AT).ok(), "no energy"));
        helper.assertTrue(before.equals(tag(helper, AT)), "refused: " + tag(helper, AT));
        // Taken, and then the list could not be written.
        CarryMarks.Taken taken = CarryMarks.take(helper.getLevel(), helper.absolutePos(AT));
        none(helper, AT);
        taken.giveBack(helper.getLevel());
        helper.assertTrue(before.equals(tag(helper, AT)), "undone: " + tag(helper, AT));
        up(helper, player, AT);
        helper.succeed();
    }

    // A stop at any moment. The carry list is always the newest; the chunk and the storage list are each old or new.

    /** This player's part of the list, read as after a stop, with the chunk loaded as its file has it. */
    private static CarryEntry stop(GameTestHelper helper, ServerPlayer player, CompoundTag saved, boolean chunkWritten) {
        ServerLevel level = helper.getLevel();
        ListTag mine = new ListTag();
        for (Tag tag : Nbt.getList(saved, "blocks", Tag.TAG_COMPOUND)) {
            if (Nbt.getUUID(((CompoundTag) tag), "owner").equals(player.getUUID())) {
                mine.add(tag);
            }
        }
        CompoundTag list = new CompoundTag();
        list.put("blocks", mine);
        CarryLedger read = CarryLedger.load(list, level.registryAccess());
        CarryEntry entry = entry(read, player);
        // The test may lie across a chunk border.
        Set<LevelChunk> chunks = new HashSet<>();
        chunks.add(level.getChunkAt(helper.absolutePos(AT)));
        chunks.add(level.getChunkAt(helper.absolutePos(TO)));
        for (LevelChunk chunk : chunks) {
            Set<Long> others = CarryStamps.of(chunk);
            CarryStamps.set(chunk, chunkWritten ? entry.trail().in(CarryLedger.area(level, chunk)) : new HashSet<>());
            read.settle(level, chunk);
            CarryStamps.set(chunk, others);
        }
        List<CarryEntry> left = read.entries();
        return left.isEmpty() ? null : left.getFirst();
    }

    private static CompoundTag saved(GameTestHelper helper) {
        return ledger(helper).save(new CompoundTag(), helper.getLevel().registryAccess()).copy();
    }

    @GameTest(template = "test_empty")
    public static void tagSurvivesAStopWhileLifting(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        up(helper, player, AT);
        CompoundTag saved = saved(helper);
        CompoundTag mark = entry(ledger(helper), player).mark().copy();
        for (boolean chunk : new boolean[] {false, true}) {
            for (boolean tags : new boolean[] {false, true}) {
                String when = "chunk written " + chunk + ", tags written " + tags;
                if (!chunk) {
                    chest(helper, AT);
                }
                if (!tags) {
                    mark(helper, player, AT);
                }
                CarryEntry entry = stop(helper, player, saved, chunk);
                helper.assertBlockPresent(Blocks.AIR, AT);
                none(helper, AT);
                helper.assertTrue(entry != null && entry.trail().held() && mark.equals(entry.mark()), when + ": " + entry);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void tagSurvivesAStopWhileHeld(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        up(helper, player, AT);
        CarryLedger ledger = ledger(helper);
        CompoundTag mark = entry(ledger, player).mark().copy();
        ledger.confirm(at(ledger, player), entry(ledger, player).trail().in(at(ledger, player)));
        CarryEntry entry = entry(WrightsGameTestsCarryLedger.throughDisk(helper, ledger), player);
        helper.assertTrue(entry.phase() == Phase.HELD && mark.equals(entry.mark()), "held: " + entry);
        none(helper, AT);
        helper.succeed();
    }

    private static CarryTrail.Area at(CarryLedger ledger, ServerPlayer player) {
        return entry(ledger, player).trail().moves().getFirst().at().area();
    }

    @GameTest(template = "test_empty")
    public static void tagSurvivesAStopWhileDropping(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        up(helper, player, AT);
        CarryLedger ledger = ledger(helper);
        ledger.confirm(at(ledger, player), entry(ledger, player).trail().in(at(ledger, player)));
        drop(helper, player, FLOOR);
        CarryEntry dropping = entry(ledger, player);
        helper.assertTrue(dropping.phase() == Phase.DROPPING && dropping.mark() != null, "kept until the storage list is written");
        CompoundTag mark = dropping.mark().copy();
        CompoundTag before = saved(helper);
        long number = dropping.trail().moves().getLast().number();
        ledger.forgetMark(dropping.id(), number);
        helper.assertTrue(entry(ledger, player).mark() == null, "then that list has it alone");
        CompoundTag after = saved(helper);

        for (boolean tags : new boolean[] {false, true}) {
            // The chunk is old: the wright has the chest again, and its tag, from whichever list has it.
            StorageNets.takeTag(helper.getLevel(), helper.absolutePos(TO));
            if (tags) {
                mark(helper, player, TO);
            }
            CarryWorld.take(helper.getLevel(), helper.absolutePos(TO));
            CarryEntry entry = stop(helper, player, tags ? after : before, false);
            helper.assertTrue(entry != null && entry.trail().held() && mark.equals(entry.mark()), "chunk old, tags written " + tags + ": " + entry);
            none(helper, TO);
            // The chunk is new: the chest stands there and has its tag.
            chest(helper, TO);
            if (tags) {
                mark(helper, player, TO);
            }
            helper.assertTrue(stop(helper, player, tags ? after : before, true) == null, "nothing left to remember");
            helper.assertBlockPresent(Blocks.CHEST, TO);
            whole(helper, tag(helper, TO), player.getUUID(), at(helper, PORT));
        }
        // Taken off by the player since: it does not come back.
        StorageNets.takeTag(helper.getLevel(), helper.absolutePos(TO));
        stop(helper, player, after, true);
        none(helper, TO);
        helper.succeed();
    }

    /** The write behind it: both lists let go of the tag only when the other has it. */
    @GameTest(template = "test_empty", timeoutTicks = 100000)
    public static void tagIsForgottenOnceTheStorageListIsWritten(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        up(helper, player, AT);
        drop(helper, player, FLOOR);
        helper.assertTrue(entry(ledger(helper), player).mark() != null, "not yet");
        helper.succeedWhen(() -> {
            helper.assertTrue(ledger(helper).entries().stream().noneMatch(entry -> entry.owner().equals(player.getUUID()) && entry.mark() != null), "still there");
            whole(helper, tag(helper, TO), player.getUUID(), at(helper, PORT));
        });
    }
}
