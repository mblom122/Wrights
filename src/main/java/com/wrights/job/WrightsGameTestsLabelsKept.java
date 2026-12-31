package com.wrights.job;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.carry.CarryActions;
import com.wrights.entity.DroneEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.ChestLabel;
import com.wrights.logistics.ChestPlates;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestSort;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.network.StoragePayloads;
import com.wrights.platform.Nbt;

/**
 * A chest's label and rules are not lost: through the file the storage list is kept in, through being carried by a
 * wright, and when a double chest loses a half. Uses live Minecraft registries.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsLabelsKept {
    private static final ResourceLocation DIAMOND = ResourceLocation.parse("minecraft:diamond");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation INGOTS = ResourceLocation.parse("c:ingots");
    private static final BlockPos PORT = new BlockPos(0, 1, 0);
    private static final BlockPos AT = WrightsGameTestsCarry.AT;
    private static final BlockPos FLOOR = WrightsGameTestsCarry.FLOOR;
    private static final BlockPos TO = WrightsGameTestsCarry.TO;
    /** Everything a label can be set to that is not what a new one has. */
    private static final ChestLabel LABEL = new ChestLabel(false, DyeColor.LIME.getId(), DIAMOND, ChestSort.COUNT);
    private static final ChestFilter RULES = ChestFilter.rules(List.of(Rule.not(GOLD), Rule.takeTag(INGOTS), Rule.take(COAL)));

    private WrightsGameTestsLabelsKept() {
    }

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    private static StorageLedger ledger(GameTestHelper helper) {
        return StorageLedger.get(helper.getLevel().getServer());
    }

    private static void whole(GameTestHelper helper, ChestTag tag, String where) {
        helper.assertTrue(tag != null, "No tag " + where);
        helper.assertTrue(tag.label().equals(LABEL), "The label " + where + " is " + tag.label());
        helper.assertTrue(tag.name().equals("Gems and metals") && tag.priority() == 4 && tag.role() == ChestRole.STORAGE, "Name, priority or role " + where + ": " + tag);
        helper.assertTrue(tag.filter().rules().equals(RULES.rules()), "The rules " + where + " are " + tag.filter().rules());
    }

    private static void plated(GameTestHelper helper, ServerPlayer viewer, BlockPos absolute, boolean pair, String where) {
        Optional<StoragePayloads.PlateView> plate = ChestPlates.near(ledger(helper), viewer).stream().filter(view -> view.pos().equals(absolute)).findFirst();
        helper.assertTrue(plate.isPresent(), "No plate " + where);
        helper.assertTrue(plate.get().name().equals("Gems and metals") && !plate.get().glow() && plate.get().color() == DyeColor.LIME.getId()
                && plate.get().icon().equals(Optional.of(DIAMOND)) && plate.get().other().isPresent() == pair, "The plate " + where + " is " + plate.get());
    }

    /** Waits until every file handed to the thread that writes them is on disk. */
    private static void written() {
        // A list first waits for the chunks that jobs have changed, over some ticks.
        while (JobSaves.waiting()) {
            JobSaves.onTick(null);
        }
        java.util.concurrent.CompletableFuture<Void> done = new java.util.concurrent.CompletableFuture<>();
        net.neoforged.neoforge.common.IOUtilities.withIOWorker(() -> done.complete(null));
        done.orTimeout(30, java.util.concurrent.TimeUnit.SECONDS).join();
    }

    @GameTest(template = "test_empty")
    public static void theStorageListComesBackFromItsFileOnDiskWithLabelsAndRules(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Keeper");
        GlobalPos port = at(helper, PORT);
        // A list of its own, so that the world's own file is left alone.
        StorageLedger written = StorageLedger.load(new CompoundTag(), level.registryAccess());
        ChestTag full = new ChestTag(at(helper, AT), null, owner.getUUID(), port, ChestRole.STORAGE, RULES, 4, "Gems and metals", false, LABEL);
        ChestTag pair = new ChestTag(at(helper, TO), helper.absolutePos(TO).east(), owner.getUUID(), null, ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 48)), -2,
                "Fuel", false, new ChestLabel(true, ChestLabel.ROLE_COLOR, null, ChestSort.NAME));
        ChestTag plain = new ChestTag(at(helper, FLOOR), null, owner.getUUID(), port, ChestRole.DUMP, ChestFilter.any(), 0, "", false);
        ChestTag old = new ChestTag(at(helper, PORT.above(2)), null, owner.getUUID(), port, ChestRole.STORAGE, ChestFilter.remember(List.of(COAL)), 0, "Old", false);
        for (ChestTag tag : List.of(full, pair, plain, old)) {
            written.put(tag);
        }
        written.setDirty();
        File file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve("wrights_storage_round_trip_test.dat").toFile();
        Files.deleteIfExists(file.toPath());
        try {
            written.save(file, level.registryAccess());
            written();
            helper.assertTrue(file.isFile() && file.length() > 0, "No file was written at " + file);
            // As the game reads it when the world is opened: from the bytes on disk, nothing kept in memory.
            CompoundTag read = NbtIo.readCompressed(file.toPath(), NbtAccounter.unlimitedHeap());
            StorageLedger back = StorageLedger.load(Nbt.getCompound(read, "data"), level.registryAccess());
            for (ChestTag tag : List.of(full, pair, plain, old)) {
                helper.assertTrue(tag.equals(back.tag(tag.pos())), "From the file came " + back.tag(tag.pos()) + " and not " + tag);
            }
            whole(helper, back.tag(full.pos()), "read from the file");
            helper.assertTrue(back.tag(pair.pos()).label().sort() == ChestSort.NAME && back.tag(pair.pos()).filter().wanted(COAL) == 48
                    && helper.absolutePos(TO).east().equals(back.tag(pair.pos()).other()), "The request chest came back as " + back.tag(pair.pos()));
            helper.assertTrue(back.tag(plain.pos()).label().equals(ChestLabel.DEFAULT) && back.all().size() == 4, "A plain label did not stay plain, or tags were made or lost");
            // The same bytes a second time give the same list: nothing depends on what was read first.
            written.setDirty();
            written.save(file, level.registryAccess());
            written();
            StorageLedger again = StorageLedger.load(Nbt.getCompound(NbtIo.readCompressed(file.toPath(), NbtAccounter.unlimitedHeap()), "data"), level.registryAccess());
            helper.assertTrue(List.copyOf(again.all()).equals(List.copyOf(back.all())), "A second save and read gave another list");
        } finally {
            Files.deleteIfExists(file.toPath());
        }
        helper.succeed();
    }

    /** A carrier with a placed port of theirs and a labelled chest with rules at AT. */
    private static ServerPlayer carrierWithChest(GameTestHelper helper) {
        ServerPlayer player = WrightsGameTestsCarry.carrier(helper, 1_000_000);
        helper.setBlock(PORT, ModBlocks.WRIGHTPORT.get());
        ((WrightportBlockEntity) WrightsGameTestsHelp.blockEntity(helper, PORT)).assignOwner(player.getUUID(), "Carry");
        helper.setBlock(AT, Blocks.CHEST);
        ((Container) WrightsGameTestsHelp.blockEntity(helper, AT)).setItem(3, new ItemStack(Items.DIAMOND, 7));
        ledger(helper).put(new ChestTag(at(helper, AT), null, player.getUUID(), at(helper, PORT), ChestRole.STORAGE, RULES, 4, "Gems and metals", false, LABEL));
        return player;
    }

    private static void up(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
        // A wright on its way home from the last lift is not free yet.
        helper.getLevel().getEntitiesOfClass(DroneEntity.class, new AABB(helper.absolutePos(AT)).inflate(16),
                drone -> player.getUUID().equals(drone.ownerId())).forEach(DroneEntity::discard);
        player.setGameMode(GameType.CREATIVE);
        WrightsGameTestsCarry.open(() -> WrightsGameTestsCarry.done(helper, WrightsGameTestsCarry.up(helper, player, pos)));
    }

    private static void down(GameTestHelper helper, ServerPlayer player, BlockPos floor) {
        WrightsGameTestsCarry.done(helper, CarryActions.drop(player, helper.absolutePos(floor), Direction.UP, 0));
    }

    @GameTest(template = "test_empty")
    public static void aCarriedChestKeepsItsLabelColourPictureGlowSortAndRules(GameTestHelper helper) {
        ServerPlayer player = carrierWithChest(helper);
        plated(helper, player, helper.absolutePos(AT), false, "before the lift");
        up(helper, player, AT);
        helper.assertTrue(StorageNets.tagAt(helper.getLevel(), helper.absolutePos(AT)) == null && ledger(helper).tag(at(helper, AT)) == null, "A tag stayed where the chest stood");
        helper.assertTrue(ChestPlates.near(ledger(helper), player).stream().noneMatch(plate -> plate.pos().equals(helper.absolutePos(AT))), "A plate hangs in the air where the chest stood");
        down(helper, player, FLOOR);
        whole(helper, StorageNets.tagAt(helper.getLevel(), helper.absolutePos(TO)), "after the chest was set down");
        plated(helper, player, helper.absolutePos(TO), false, "after the chest was set down");
        helper.assertTrue(((Container) WrightsGameTestsHelp.blockEntity(helper, TO)).getItem(3).getCount() == 7, "The chest lost its contents");
        // And back again, and once more on the same spot.
        helper.setBlock(AT.below(), Blocks.STONE);
        up(helper, player, TO);
        down(helper, player, AT.below());
        whole(helper, StorageNets.tagAt(helper.getLevel(), helper.absolutePos(AT)), "after the second carry");
        up(helper, player, AT);
        down(helper, player, AT.below());
        whole(helper, StorageNets.tagAt(helper.getLevel(), helper.absolutePos(AT)), "after a lift and set down on the same spot");
        helper.assertTrue(ledger(helper).tag(at(helper, TO)) == null && ledger(helper).ownedBy(player.getUUID()).size() == 1, "A copy of the tag was left behind");
        helper.succeed();
    }

    /** A labelled double chest with its first half at AT. Returns the other half. */
    private static BlockPos labelledPair(GameTestHelper helper, ServerPlayer owner) {
        var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        BlockPos other = AT.relative(ChestBlock.getConnectedDirection(chest.setValue(ChestBlock.TYPE, ChestType.LEFT)));
        helper.setBlock(AT, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        helper.setBlock(other, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        ((Container) WrightsGameTestsHelp.blockEntity(helper, AT)).setItem(3, new ItemStack(Items.DIAMOND, 7));
        ((Container) WrightsGameTestsHelp.blockEntity(helper, other)).setItem(5, new ItemStack(Items.COAL, 9));
        var tagged = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(AT), ChestRole.STORAGE, RULES);
        helper.assertTrue(tagged.ok(), "Could not tag the double chest: " + tagged.outcome());
        ledger(helper).put(tagged.tag().withName("Gems and metals").withPriority(4).withLabel(LABEL));
        return other;
    }

    @GameTest(template = "test_empty")
    public static void aLabelledDoubleChestThatLosesAHalfKeepsItsLabelOnTheHalfThatIsLeft(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Splitter");
        WrightsGameTestsStorage.port(helper, owner);
        // Either half broken: the one the tag is kept on, and the other.
        for (boolean first : new boolean[] {true, false}) {
            BlockPos other = labelledPair(helper, owner);
            GlobalPos kept = ledger(helper).ownedBy(owner.getUUID()).getFirst().pos();
            plated(helper, owner, kept.pos(), true, "on the double chest");
            BlockPos broken = first ? kept.pos() : helper.absolutePos(kept.pos().equals(helper.absolutePos(AT)) ? other : AT);
            BlockPos stays = broken.equals(helper.absolutePos(AT)) ? helper.absolutePos(other) : helper.absolutePos(AT);
            Container left = (Container) level.getBlockEntity(stays);
            int held = left.countItem(Items.DIAMOND) + left.countItem(Items.COAL);
            level.destroyBlock(broken, true);
            ChestTag tag = StorageIndex.look(level.getServer(), ledger(helper), kept);
            if (tag == null) {
                tag = StorageNets.tagAt(level, stays);
            }
            whole(helper, tag, "on the half that is left after " + (first ? "the tagged" : "the other") + " half was broken");
            helper.assertTrue(tag.pos().pos().equals(stays) && tag.other() == null, "The tag is at " + tag.pos().pos() + " with " + tag.other() + ", the chest at " + stays);
            helper.assertTrue(ledger(helper).ownedBy(owner.getUUID()).size() == 1, "The broken half kept a tag: " + ledger(helper).ownedBy(owner.getUUID()));
            plated(helper, owner, stays, false, "on the single chest that is left");
            helper.assertTrue(left.countItem(Items.DIAMOND) + left.countItem(Items.COAL) == held && held > 0, "The half that is left lost items");
            // What the broken half held lies on the ground: nothing is gone.
            int dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(broken).inflate(3)).stream()
                    .filter(item -> item.getItem().is(Items.DIAMOND) || item.getItem().is(Items.COAL)).mapToInt(item -> item.getItem().getCount()).sum();
            helper.assertTrue(dropped + held == 16, "Of 7 diamonds and 9 coal, " + held + " are in the chest and " + dropped + " on the ground");
            level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(broken).inflate(3)).forEach(net.minecraft.world.entity.Entity::discard);
            StorageNets.takeTag(level, stays);
            ((Container) level.getBlockEntity(stays)).clearContent();
            helper.setBlock(AT, Blocks.AIR);
            helper.setBlock(other, Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLabelledDoubleChestWithOneHalfCarriedAwayKeepsItsLabelOnTheHalfThatStays(GameTestHelper helper) {
        ServerPlayer player = WrightsGameTestsCarry.carrier(helper, 1_000_000);
        for (boolean first : new boolean[] {true, false}) {
            helper.setBlock(PORT, ModBlocks.WRIGHTPORT.get());
            ((WrightportBlockEntity) WrightsGameTestsHelp.blockEntity(helper, PORT)).assignOwner(player.getUUID(), "Carry");
            helper.setBlock(TO, Blocks.AIR);
            BlockPos other = labelledPair(helper, player);
            BlockPos keptOn = ledger(helper).ownedBy(player.getUUID()).getFirst().pos().pos();
            BlockPos lifted = first == keptOn.equals(helper.absolutePos(AT)) ? AT : other;
            BlockPos stays = lifted.equals(AT) ? other : AT;
            up(helper, player, lifted);
            ChestTag tag = StorageNets.tagAt(helper.getLevel(), helper.absolutePos(stays));
            whole(helper, tag, "on the half that stays when " + (first ? "the tagged" : "the other") + " half is carried away");
            helper.assertTrue(tag.pos().pos().equals(helper.absolutePos(stays)) && tag.other() == null, "The tag is at " + tag.pos().pos() + " with " + tag.other());
            plated(helper, player, helper.absolutePos(stays), false, "on the half that stays");
            helper.assertTrue(StorageNets.tagAt(helper.getLevel(), helper.absolutePos(lifted)) == null, "A tag stayed where the carried half stood");
            down(helper, player, FLOOR);
            // The half that went is a chest of its own without a tag; the label is with the half that stayed.
            helper.assertTrue(StorageNets.tagAt(helper.getLevel(), helper.absolutePos(TO)) == null && ledger(helper).ownedBy(player.getUUID()).size() == 1,
                    "The carried half has a tag, or there is more than one: " + ledger(helper).ownedBy(player.getUUID()));
            whole(helper, StorageNets.tagAt(helper.getLevel(), helper.absolutePos(stays)), "on the half that stayed, after the other was set down");
            Container here = (Container) WrightsGameTestsHelp.blockEntity(helper, stays);
            Container there = (Container) WrightsGameTestsHelp.blockEntity(helper, TO);
            helper.assertTrue(here.countItem(Items.DIAMOND) + there.countItem(Items.DIAMOND) == 7 && here.countItem(Items.COAL) + there.countItem(Items.COAL) == 9,
                    "Items were lost or made when a half was carried away");
            StorageNets.takeTag(helper.getLevel(), helper.absolutePos(stays));
            here.clearContent();
            there.clearContent();
            helper.setBlock(AT, Blocks.AIR);
            helper.setBlock(other, Blocks.AIR);
            helper.setBlock(TO, Blocks.AIR);
        }
        helper.succeed();
    }
}
