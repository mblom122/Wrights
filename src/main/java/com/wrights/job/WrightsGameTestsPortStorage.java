package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.dig.DigMode;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.PortStorage;
import com.wrights.logistics.PortStorage.Choice;
import com.wrights.logistics.PortStorage.Problem;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalLink.Kind;
import com.wrights.storage.DigitalNetworks;

/** The player's choice of storage for each placed port. Every stone is counted all the way. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsPortStorage {
    private static final int STONES = 6;

    private WrightsGameTestsPortStorage() {
    }

    /** Ports in a row with a wright each. Every port has its own chest behind it, and there is one more chest in the net of the first. */
    private static final class Site {
        final GameTestHelper helper;
        final ServerLevel level;
        final ServerPlayer player;
        final BlockPos corner;
        final BlockPos beside;
        final BlockPos heart;
        final List<WrightportBlockEntity> ports = new ArrayList<>();
        final List<BuildJob> jobs = new ArrayList<>();
        final List<BlockPos> stones = new ArrayList<>();
        DigitalLink link = DigitalLink.NONE;
        BlockState on;

        Site(GameTestHelper helper, int floor, int count, @Nullable Kind network) {
            this.helper = helper;
            level = helper.getLevel();
            player = WrightsGameTestsStorage.player(helper, "Chooser");
            BlockPos test = helper.absolutePos(BlockPos.ZERO);
            corner = new ChunkPos(test).getBlockAt(2, test.getY() + 60 + floor * 12, 2);
            beside = corner.offset(4, 0, 10);
            heart = corner.offset(11, 0, 9);
            player.moveTo(corner.getX() + 0.5, corner.getY(), corner.getZ() + 5.5);
            level.setBlockAndUpdate(beside, Blocks.CHEST.defaultBlockState());
            for (int i = 0; i < count; i++) {
                BlockPos at = corner.offset(i * 4, 0, 4);
                level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
                var port = (WrightportBlockEntity) level.getBlockEntity(at);
                port.assignOwner(player.getUUID(), "Chooser");
                port.refundEnergy(100_000);
                port.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(WrightTier.SCOUT), null));
                ports.add(port);
                level.setBlockAndUpdate(chestAt(i), Blocks.CHEST.defaultBlockState());
            }
            if (network == Kind.AE2) {
                WrightsGameTestsAe2Network.build(level, heart, Map.of());
            } else if (network != null) {
                WrightsGameTestsAssembler.place(level, heart, "refinedstorage:creative_controller");
                WrightsGameTestsAssembler.place(level, heart.south(), "refinedstorage:1k_storage_block");
            }
            if (network != null) {
                on = level.getBlockState(heart);
                link = new DigitalLink(network, GlobalPos.of(level.dimension(), heart));
                BlueprintSessions.get(player).setDigitalLink(link);
                SchematicLibrary.get(level.getServer()).setDigital(player.getUUID(), link);
            }
        }

        boolean ready() {
            return !link.bound() || DigitalNetworks.online(level, link);
        }

        BlockPos chestAt(int port) {
            return corner.offset(port * 4, 0, 7);
        }

        Container chest(int port) {
            return (Container) level.getBlockEntity(chestAt(port));
        }

        Container other() {
            return (Container) level.getBlockEntity(beside);
        }

        BlockPos at(int port) {
            return ports.get(port).getBlockPos();
        }

        void bind(int port) {
            JobManager.bindPortChest(player, at(port), chestAt(port), false);
            check(chestAt(port).equals(ports.get(port).supplyChest()), "Not bound");
        }

        void unbind(int port) {
            JobManager.bindPortChest(player, at(port), BlockPos.ZERO, true);
        }

        void pick(int port, Choice choice) {
            check(StorageNets.pickStorage(player, at(port), choice) && ports.get(port).storage() == choice, "Not picked");
        }

        void tag(BlockPos chest, ChestRole role, int port) {
            check(StorageNets.tag(player, level, chest, role, null, at(port)).ok(), "Not tagged as " + role);
        }

        PortStorage storage(int port) {
            return PortStorage.of(level, at(port));
        }

        /** Full of dirt but for so many cobblestones. */
        void fill(int port, int room) {
            for (int slot = 0; slot < 27; slot++) {
                chest(port).setItem(slot, new ItemStack(Items.DIRT, 64));
            }
            if (room > 0) {
                chest(port).setItem(5, new ItemStack(Items.COBBLESTONE, 64 - room));
            }
        }

        BuildJob dig(int column, int wide, int wrights) {
            BlockPos foot = corner.offset(column * 4, 0, 0);
            List<Schematic.Entry> entries = new ArrayList<>();
            for (int x = 0; x < wide; x++) {
                for (int y = 0; y < STONES; y++) {
                    BlockPos pos = foot.offset(x, y, 0);
                    level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                    stones.add(pos);
                    entries.add(new Schematic.Entry((short) x, (short) y, (short) 0, Blocks.STONE.defaultBlockState(), false));
                }
            }
            var schematic = new Schematic(UUID.randomUUID(), "Mine - Quarry", wide, STONES, 1, entries, foot, foot.offset(wide - 1, STONES - 1, 0),
                    level.dimension().location().toString(), 0, 0, 0, true);
            check(JobManager.startMine(player, schematic, foot, true, DigMode.KEEP, "Mine - Quarry", wrights), "The job did not start");
            jobs.add(SchematicLibrary.get(level.getServer()).jobsFor(player.getUUID()).stream().filter(job -> !jobs.contains(job)).findFirst().orElseThrow());
            return jobs.getLast();
        }

        void run(Runnable look) {
            helper.onEachTick(() -> {
                WrightsGameTestsMeasure.online(player, true);
                try {
                    for (BuildJob job : jobs) {
                        if (!job.finished()) {
                            JobManager.tickPaste(level.getServer(), SchematicLibrary.get(level.getServer()), job);
                        }
                    }
                } finally {
                    WrightsGameTestsMeasure.online(player, false);
                }
                look.run();
            });
        }

        boolean done() {
            return jobs.stream().allMatch(BuildJob::finished);
        }

        int dug() {
            return (int) stones.stream().filter(pos -> level.getBlockState(pos).isAir()).count();
        }

        int bag() {
            return player.getInventory().countItem(Items.COBBLESTONE);
        }

        int network() {
            return link.bound() ? (int) DigitalNetworks.count(level, link, Items.COBBLESTONE) : 0;
        }

        int held() {
            return jobs.stream().flatMap(job -> job.allHeld().stream()).mapToInt(ItemStack::getCount).sum()
                    + ports.stream().mapToInt(port -> StorageLedger.get(level.getServer()).heldCount(GlobalPos.of(level.dimension(), port.getBlockPos()), Items.COBBLESTONE)).sum();
        }

        int air() {
            return StorageLedger.get(level.getServer()).trips().stream().filter(trip -> ports.stream().anyMatch(port -> trip.port().equals(GlobalPos.of(level.dimension(), port.getBlockPos()))))
                    .mapToInt(HaulTrip::carried).sum();
        }

        int ground() {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(14.0D, 0.0D, 14.0D).expandTowards(0.0D, 9.0D, 0.0D),
                    item -> item.getItem().is(Items.COBBLESTONE)).stream().mapToInt(item -> item.getItem().getCount()).sum();
        }

        int inside(int port) {
            return chest(port).countItem(Items.COBBLESTONE);
        }

        int beside() {
            return other().countItem(Items.COBBLESTONE);
        }

        String where() {
            return "dug " + dug() + ", chests " + java.util.stream.IntStream.range(0, ports.size()).map(this::inside).boxed().toList() + ", other " + beside() + ", network " + network()
                    + ", bag " + bag() + ", held " + held() + ", air " + air() + ", ground " + ground() + ", waits " + jobs.stream().map(job -> job.finished() ? "done" : "" + job.waitKind()).toList();
        }

        void check(boolean ok, String otherwise) {
            helper.assertTrue(ok, otherwise);
        }

        void counts(int dug, int chest, int other, int network, int bag) {
            check(dug() == dug && inside(0) == chest && beside() == other && network() == network && bag() == bag && held() == 0 && ground() == 0,
                    "Wanted dug " + dug + ", chest " + chest + ", other " + other + ", network " + network + ", bag " + bag + ", and there is " + where());
        }

        boolean waits(int kind) {
            return jobs.getFirst().waitKind() == kind;
        }

        void end() {
            BlueprintSessions.get(player).setDigitalLink(DigitalLink.NONE);
        }
    }

    private static boolean missing(GameTestHelper helper, @Nullable Kind kind) {
        boolean there = kind == null || (kind == Kind.AE2 ? DigitalNetworks.ae2Loaded() : DigitalNetworks.rsLoaded());
        if (!there) {
            helper.succeed();
        }
        return !there;
    }

    // ------------------------------------------------------------------ what counts

    @GameTest(template = "test_empty")
    public static void aBoundChestIsTheDefaultAndWhatThePlayerPickedStays(GameTestHelper helper) {
        var site = new Site(helper, 0, 1, null);
        var port = site.ports.getFirst();
        site.check(port.storage() == Choice.ALL && port.pickedStorage() == null, "Without a chest it is " + port.storage());
        site.bind(0);
        site.check(port.storage() == Choice.CHEST && port.pickedStorage() == null, "With a chest it is " + port.storage());
        site.unbind(0);
        site.check(port.storage() == Choice.ALL, "Without its chest again it is " + port.storage());
        for (Choice choice : Choice.values()) {
            site.pick(0, choice);
            site.bind(0);
            site.check(port.storage() == choice, "Binding made " + choice + " into " + port.storage());
            site.unbind(0);
            site.check(port.storage() == choice, "Letting go made " + choice + " into " + port.storage());
        }
        site.pick(0, Choice.CHEST);
        site.check(site.storage(0).missing(DigitalLink.NONE) == Problem.NO_CHEST && site.storage(0).chest() == null && site.storage(0).stock() == null, "Only the chest, and there is none");
        var stranger = WrightsGameTestsStorage.player(helper, "Stranger");
        site.check(!StorageNets.pickStorage(stranger, site.at(0), Choice.NONE) && port.storage() == Choice.CHEST, "A stranger changed it");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theChoiceIsSavedAndAnOldPortWithAChestUsesOnlyThat(GameTestHelper helper) {
        var site = new Site(helper, 1, 2, null);
        var registries = site.level.registryAccess();
        site.bind(0);
        for (Choice choice : new Choice[] {null, Choice.ALL, Choice.CHEST, Choice.DIGITAL, Choice.NONE}) {
            if (choice != null) {
                site.pick(0, choice);
            }
            CompoundTag saved = site.ports.getFirst().saveWithFullMetadata(registries);
            // A port from before this has no such line, and neither has one whose player picked nothing.
            site.check(saved.contains("Storage") == (choice != null), "Saved as " + saved);
            var again = (WrightportBlockEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(site.at(0), site.ports.getFirst().getBlockState(), saved, registries);
            site.check(again.storage() == (choice == null ? Choice.CHEST : choice) && again.pickedStorage() == choice, choice + " came back as " + again.storage());
            var ledger = StorageLedger.load(StorageLedger.get(site.level.getServer()).save(new CompoundTag(), registries), registries);
            var home = GlobalPos.of(site.level.dimension(), site.at(0));
            site.check(ledger.storage(home) == (choice == null ? Choice.CHEST : choice), choice + " came back from the ledger as " + ledger.storage(home));
            site.check(ledger.storage(GlobalPos.of(site.level.dimension(), site.at(1))) == Choice.ALL, "The other port changed too");
        }
        helper.succeed();
    }

    /** Fetching: only from what the port may use, and never from another storage when that is empty. */
    private static void fetches(GameTestHelper helper, int floor, @Nullable Kind kind) {
        if (missing(helper, kind)) {
            return;
        }
        var site = new Site(helper, floor, 1, kind);
        site.bind(0);
        site.tag(site.beside, ChestRole.STORAGE, 0);
        helper.succeedWhen(() -> {
            site.check(site.ready(), "Not ready");
            site.chest(0).setItem(0, new ItemStack(Items.GLASS, 1));
            site.other().setItem(0, new ItemStack(Items.GLASS, 2));
            site.player.getInventory().items.set(3, new ItemStack(Items.GLASS, 4));
            if (site.link.bound() && DigitalNetworks.count(site.level, site.link, Items.GLASS) == 0) {
                site.check(DigitalNetworks.insert(site.player, site.level, site.link, new ItemStack(Items.GLASS, 8)) == 8, "No room in the network");
            }
            var job = BuildJob.shape(site.player.getUUID(), UUID.randomUUID(), site.level.dimension(), site.corner, site.corner);
            var hand = BuildJob.Hand.of(site.at(0));
            for (Choice choice : Choice.values()) {
                site.pick(0, choice);
                int most = switch (choice) {
                    case ALL -> 3 + (site.link.bound() ? 8 : 0);
                    case CHEST -> 1;
                    case DIGITAL -> site.link.bound() ? 8 : 0;
                    case NONE -> 0;
                };
                for (int amount = 1; amount <= 16; amount++) {
                    boolean has = JobSupply.hasAmount(site.player, site.level, job, hand, Items.GLASS, amount);
                    // With everything it is no matter here whether the bag is counted.
                    site.check(has == amount <= most || choice == Choice.ALL && amount > most, choice + " says " + has + " to " + amount + " of " + most);
                }
                int before = site.chest(0).countItem(Items.GLASS) + site.other().countItem(Items.GLASS) + site.player.getInventory().countItem(Items.GLASS);
                try (var payment = new JobSupply.Payment()) {
                    boolean paid = payment.take(site.level, site.player, job, hand, Items.GLASS, List.of());
                    site.check(paid == most > 0, choice + " paid: " + paid);
                }
                int after = site.chest(0).countItem(Items.GLASS) + site.other().countItem(Items.GLASS) + site.player.getInventory().countItem(Items.GLASS);
                site.check(before == 7 && after == 7 && (!site.link.bound() || DigitalNetworks.count(site.level, site.link, Items.GLASS) == 8), choice + " did not give the glass back: " + after);
            }
            site.end();
        });
    }

    @GameTest(template = "test_empty")
    public static void wrightsFetchOnlyFromWhatIsPicked(GameTestHelper helper) {
        fetches(helper, 2, null);
    }

    @GameTest(template = "test_empty")
    public static void wrightsFetchOnlyFromWhatIsPickedWithAe2(GameTestHelper helper) {
        fetches(helper, 3, Kind.AE2);
    }

    @GameTest(template = "test_empty")
    public static void wrightsFetchOnlyFromWhatIsPickedWithRefinedStorage(GameTestHelper helper) {
        fetches(helper, 4, Kind.RS);
    }

    // ------------------------------------------------------------------ only the bound chest

    /** Room for four in the bound chest. The bag, the other chest and the network are empty, and stay empty. */
    private static void onlyTheChest(GameTestHelper helper, int floor, @Nullable Kind kind) {
        if (missing(helper, kind)) {
            return;
        }
        var site = new Site(helper, floor, 1, kind);
        site.bind(0);
        site.tag(site.beside, ChestRole.STORAGE, 0);
        site.fill(0, 4);
        long[] full = {-1};
        site.run(() -> {
            if (site.jobs.isEmpty()) {
                if (site.ready()) {
                    site.dig(0, 1, 1);
                }
                return;
            }
            if (full[0] < 0) {
                site.counts(site.dug(), 60 + site.dug(), 0, 0, 0);
                if (site.waits(BuildJob.WAIT_CHEST_FULL)) {
                    full[0] = helper.getTick();
                }
            } else if (helper.getTick() == full[0] + 80) {
                site.counts(4, 64, 0, 0, 0);
                site.check(site.waits(BuildJob.WAIT_CHEST_FULL), "It does not wait: " + site.where());
                site.chest(0).setItem(0, ItemStack.EMPTY);
            } else if (site.done()) {
                site.counts(STONES, 66, 0, 0, 0);
                site.end();
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aFullBoundChestDoesNotOverflow(GameTestHelper helper) {
        onlyTheChest(helper, 5, null);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aFullBoundChestDoesNotOverflowToAe2(GameTestHelper helper) {
        onlyTheChest(helper, 6, Kind.AE2);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aFullBoundChestDoesNotOverflowToRefinedStorage(GameTestHelper helper) {
        onlyTheChest(helper, 7, Kind.RS);
    }

    /** The same with Everything: the chest, then the other chest of the net and the bag. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void everythingGoesOnToTheNextStorage(GameTestHelper helper) {
        var site = new Site(helper, 8, 1, null);
        site.bind(0);
        site.pick(0, Choice.ALL);
        site.fill(0, 2);
        site.dig(0, 1, 1);
        site.run(() -> {
            if (site.done()) {
                site.counts(STONES, 64, 0, 0, 4);
                helper.succeed();
            }
        });
    }

    /** A bound chest that the player gave another role is still the chest the player bound. */
    private static void role(GameTestHelper helper, int floor, ChestRole role) {
        var site = new Site(helper, floor, 1, null);
        site.bind(0);
        site.tag(site.chestAt(0), role, 0);
        site.check(site.ports.getFirst().storage() == Choice.CHEST, "It is " + site.ports.getFirst().storage());
        site.dig(0, 1, 1);
        site.run(() -> {
            site.check(!DropRoom.waiting(site.jobs.getFirst()), "It says there is no room: " + site.where());
            if (site.done()) {
                site.counts(STONES, STONES, 0, 0, 0);
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aBoundDumpChestIsFilled(GameTestHelper helper) {
        role(helper, 9, ChestRole.DUMP);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aBoundSupplyChestIsFilled(GameTestHelper helper) {
        role(helper, 10, ChestRole.SUPPLY);
    }

    // ------------------------------------------------------------------ only digital storage, and none

    /** All goes to the network. While it is off nothing goes to the chest that is bound. */
    private static void onlyDigital(GameTestHelper helper, int floor, Kind kind) {
        if (missing(helper, kind)) {
            return;
        }
        var site = new Site(helper, floor, 1, kind);
        site.bind(0);
        site.pick(0, Choice.DIGITAL);
        long[] off = {-1};
        int[] before = {0};
        site.run(() -> {
            if (site.jobs.isEmpty()) {
                if (site.ready()) {
                    site.dig(0, 1, 1);
                }
            } else if (off[0] < 0) {
                site.counts(site.dug(), 0, 0, site.dug(), 0);
                if (site.dug() >= 2) {
                    before[0] = site.dug();
                    off[0] = helper.getTick();
                    site.level.setBlockAndUpdate(site.heart, Blocks.AIR.defaultBlockState());
                }
            } else if (helper.getTick() < off[0] + 100) {
                site.check(site.inside(0) == 0 && site.bag() == 0 && site.ground() == 0 && site.dug() - before[0] == site.held(), "The network is off, and there is " + site.where());
            } else if (helper.getTick() == off[0] + 100) {
                site.check(site.waits(BuildJob.WAIT_NET_OFF), "It does not say the network is off: " + site.where());
                site.level.setBlockAndUpdate(site.heart, site.on);
            } else if (site.done()) {
                site.counts(STONES, 0, 0, STONES, 0);
                site.end();
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void onlyDigitalStorageWithAe2(GameTestHelper helper) {
        onlyDigital(helper, 11, Kind.AE2);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void onlyDigitalStorageWithRefinedStorage(GameTestHelper helper) {
        onlyDigital(helper, 12, Kind.RS);
    }

    /** It waits and says why, with room in the chest and in the bag. Then the player picks the chest. */
    private static void waitsFor(GameTestHelper helper, int floor, Choice choice, int kind, String says) {
        var site = new Site(helper, floor, 1, null);
        site.bind(0);
        var job = site.dig(0, 1, 1);
        site.pick(0, choice);
        site.run(() -> {
            if (helper.getTick() < 100) {
                site.counts(0, 0, 0, 0, 0);
            } else if (helper.getTick() == 100) {
                var text = CrewRoster.waitingText(site.player, SchematicLibrary.get(site.level.getServer()), job);
                site.check(site.waits(kind) || text != null && text.getString().contains(says), "It says " + (text == null ? "nothing" : text.getString()) + ", " + site.where());
                site.pick(0, Choice.CHEST);
            } else if (site.done()) {
                site.counts(STONES, STONES, 0, 0, 0);
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void withoutALinkOnlyDigitalStorageWaits(GameTestHelper helper) {
        waitsFor(helper, 13, Choice.DIGITAL, BuildJob.WAIT_NO_NETWORK, "digital storage");
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void withNoStorageTheJobWaitsAndNothingIsDropped(GameTestHelper helper) {
        waitsFor(helper, 14, Choice.NONE, BuildJob.WAIT_NO_STORAGE, "None");
    }

    // ------------------------------------------------------------------ only the wrights of that port wait

    /** Two wrights from two ports on one job. The chest of the first is full, so the other digs it all. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void onlyTheWrightsOfAFullPortWait(GameTestHelper helper) {
        var site = new Site(helper, 15, 2, null);
        site.bind(0);
        site.bind(1);
        site.fill(0, 1);
        var job = site.dig(0, 4, 2);
        site.check(job.hands().size() == 2, "It has " + job.hands().size() + " wrights");
        boolean[] waited = {false};
        site.run(() -> {
            site.check(site.inside(0) <= 64 && site.inside(0) - 63 + site.inside(1) + site.held() == site.dug() && site.bag() == 0 && site.beside() == 0 && site.ground() == 0, "Items went astray: " + site.where());
            waited[0] |= job.portWaits.containsKey(site.at(0));
            site.check(job.finished() || !DropRoom.waiting(job), "The whole job waits: " + site.where());
            if (site.done()) {
                site.check(waited[0] && site.dug() == 4 * STONES && site.held() == 0 && site.inside(1) >= 4 * STONES - 1, "Not all was dug: " + site.where());
                helper.succeed();
            }
        });
    }

    // ------------------------------------------------------------------ changed on the way

    /** The choice changes all the time while three ports dig. At each tick every stone is there once. */
    private static void changes(GameTestHelper helper, int floor, @Nullable Kind kind) {
        if (missing(helper, kind)) {
            return;
        }
        var site = new Site(helper, floor, 2, kind);
        site.bind(0);
        site.bind(1);
        int[] turn = {0};
        site.run(() -> {
            if (site.jobs.isEmpty()) {
                if (site.ready()) {
                    site.dig(0, 3, 2);
                }
                return;
            }
            int all = site.inside(0) + site.inside(1) + site.beside() + site.network() + site.bag() + site.held();
            site.check(all == site.dug() && site.ground() == 0, "There are " + all + " of " + site.where());
            if (turn[0] < 24 && helper.getTick() % 7 == 0) {
                site.pick(turn[0] % 2, Choice.values()[turn[0] * 3 % 4]);
                turn[0]++;
            } else if (turn[0] == 24) {
                site.pick(0, Choice.CHEST);
                site.pick(1, Choice.ALL);
                turn[0]++;
            }
            if (site.done()) {
                site.check(site.dug() == 3 * STONES && site.held() == 0, "Not all was stored: " + site.where());
                site.end();
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void changingTheChoiceWhileDiggingLosesNothing(GameTestHelper helper) {
        changes(helper, 16, null);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void changingTheChoiceWhileDiggingLosesNothingWithAe2(GameTestHelper helper) {
        changes(helper, 17, Kind.AE2);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void changingTheChoiceWhileDiggingLosesNothingWithRefinedStorage(GameTestHelper helper) {
        changes(helper, 18, Kind.RS);
    }

    /** A wright flies with a load from the Dump chest when the port may use nothing any more. The load goes back, and later it is carried after all. */
    private static void carries(GameTestHelper helper, int floor, Choice choice) {
        var site = new Site(helper, floor, 1, null);
        site.tag(site.chestAt(0), ChestRole.DUMP, 0);
        site.tag(site.beside, ChestRole.STORAGE, 0);
        site.chest(0).setItem(0, new ItemStack(Items.COBBLESTONE, 40));
        long[] changed = {-1};
        helper.onEachTick(() -> {
            int all = site.inside(0) + site.beside() + site.air() + site.held();
            site.check(all == 40 && site.bag() == 0 && site.ground() == 0, "There are " + all + " of 40: " + site.where());
            if (changed[0] < 0 && site.air() > 0) {
                changed[0] = helper.getTick();
                site.pick(0, choice);
            } else if (changed[0] >= 0 && helper.getTick() == changed[0] + 200) {
                site.check(site.beside() == 0 && site.air() == 0 && site.inside(0) + site.held() == 40, "It was brought where it may not go: " + site.where());
                site.pick(0, Choice.ALL);
            } else if (changed[0] >= 0 && helper.getTick() > changed[0] + 200 && site.beside() == 40) {
                helper.succeed();
            }
            site.check(helper.getTick() < 2390, "Picked at " + changed[0] + ", and still " + site.where() + StorageLedger.get(site.level.getServer()).trips().stream()
                    .filter(trip -> trip.port().equals(GlobalPos.of(site.level.dimension(), site.at(0))))
                    .map(trip -> ", " + trip.phase() + " since " + (site.level.getGameTime() - trip.started()) + " with " + (trip.entityId() == null ? null : site.level.getEntity(trip.entityId()))).toList());
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aLoadInTheAirGoesBackWhenNoStorageIsPicked(GameTestHelper helper) {
        carries(helper, 19, Choice.NONE);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aLoadInTheAirGoesBackWhenOnlyDigitalStorageIsPicked(GameTestHelper helper) {
        carries(helper, 20, Choice.DIGITAL);
    }

    /** What a job keeps for a port is saved with it. When the job is stopped it waits at the port, and comes to the chest once that is picked. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void whatAJobKeepsForItsPortIsNeverLost(GameTestHelper helper) {
        var site = new Site(helper, 22, 1, null);
        site.bind(0);
        var job = site.dig(0, 1, 1);
        site.pick(0, Choice.NONE);
        job.hold(site.at(0), new ItemStack(Items.COBBLESTONE, 3));
        var registries = site.level.registryAccess();
        var again = BuildJob.load(job.save(registries), Schematic.lookup(registries), registries);
        site.check(again.portHeld().keySet().equals(java.util.Set.of(site.at(0))) && again.allHeld().size() == 1 && again.allHeld().getFirst().getCount() == 3, "Saved it holds " + again.portHeld());
        long[] stopped = {-1};
        site.run(() -> {
            int all = site.inside(0) + site.held() + site.air();
            site.check(all == 3 && site.dug() == 0 && site.bag() == 0 && site.beside() == 0 && site.ground() == 0, "Three are not three: " + site.where());
            if (helper.getTick() == 60) {
                site.check(site.inside(0) == 0 && !job.finished(), "It did not wait: " + site.where());
                JobManager.stop(site.player, job);
                site.check(job.finished() && job.allHeld().isEmpty(), "The stopped job still holds it: " + site.where());
                stopped[0] = helper.getTick();
            } else if (stopped[0] >= 0 && helper.getTick() == stopped[0] + 100) {
                site.check(site.held() == 3, "It does not wait at the port: " + site.where());
                site.pick(0, Choice.CHEST);
            } else if (site.inside(0) == 3) {
                helper.succeed();
            }
        });
    }

    // ------------------------------------------------------------------ taking a job back

    /** What an undo takes down goes to the bound chest, and while that is full nothing is taken down. */
    @GameTest(template = "test_empty")
    public static void anUndoUsesTheSameStorage(GameTestHelper helper) {
        var site = new Site(helper, 21, 1, null);
        site.bind(0);
        site.chest(0).setItem(0, new ItemStack(Items.GLASS));
        BlockPos at = site.corner;
        var library = SchematicLibrary.get(site.level.getServer());
        var job = BuildJob.shape(site.player.getUUID(), UUID.randomUUID(), site.level.dimension(), at, at);
        job.setPasteOptions(false, false, false, false);
        var hand = BuildJob.Hand.of(site.at(0));
        hand.fit(com.wrights.drone.Loadout.SCOUT);
        CellPlacement.placeOne(site.level, site.player, job, at, new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.GLASS.defaultBlockState(), false), true, hand);
        site.check(site.level.getBlockState(at).is(Blocks.GLASS) && site.chest(0).isEmpty(), "The glass was not placed from the chest");
        site.fill(0, 0);
        site.check(job.beginUndo(), "Nothing to undo");
        var refund = job.pollRefund();
        site.check(!JobManager.removeOne(site.level, site.player, library, job, hand, at, refund, true) && site.level.getBlockState(at).is(Blocks.GLASS), "It was taken down with no room");
        site.check(site.chest(0).countItem(Items.GLASS) == 0 && site.player.getInventory().countItem(Items.GLASS) == 0 && job.allHeld().isEmpty(), "The glass was given while it stands there");
        site.chest(0).setItem(0, ItemStack.EMPTY);
        site.check(job.hasRefunds() || job.beginUndo(), "It cannot be tried again");
        site.check(JobManager.removeOne(site.level, site.player, library, job, hand, at, job.pollRefund(), true) && site.level.getBlockState(at).isAir(), "It was not taken down");
        site.check(site.chest(0).countItem(Items.GLASS) == 1 && site.player.getInventory().countItem(Items.GLASS) == 0 && job.allHeld().isEmpty(), "The glass went elsewhere");
        helper.succeed();
    }

    // ------------------------------------------------------------------ ore orders

    /** The order says what is missing, with room in the chest and in the bag. Then the chest is picked, and it mines what was asked for. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOreOrderSaysWhatIsMissing(GameTestHelper helper) {
        var camp = WrightsGameTestsOrders.camp(helper, 900, 1);
        WrightsGameTestsOrders.vein(camp);
        WrightsGameTestsOrders.survey(camp, 2);
        Choice[] picks = {Choice.DIGITAL, Choice.NONE};
        String[] says = {"No digital storage is linked. Link one", "The wrightport's storage is set to None. Pick another one"};
        var sequence = helper.startSequence()
                .thenWaitUntil(() -> camp.check(WrightsGameTestsOrders.awake(camp) && camp.count(camp.middle, WrightsGameTestsOrders.IRON) == WrightsGameTestsOrders.VEIN, "Not ready"));
        for (int i = 0; i < picks.length; i++) {
            Choice pick = picks[i];
            String text = says[i];
            sequence = sequence.thenExecute(() -> {
                camp.port.setStorage(pick);
                camp.check(WrightsGameTestsOrders.order(camp, camp.at, DigMode.KEEP, Map.of(WrightsGameTestsOrders.IRON, 4)), "No order was made");
            }).thenIdle(100).thenExecute(() -> {
                String said = WrightsGameTestsOrders.order(camp).text().getString();
                camp.check(said.contains(text) && WrightsGameTestsOrders.left(camp) == WrightsGameTestsOrders.VEIN, pick + ": it says " + said);
            });
        }
        sequence.thenExecute(() -> camp.port.setStorage(Choice.CHEST))
                .thenWaitUntil(() -> camp.check(WrightsGameTestsOrders.order(camp).state() == com.wrights.ore.OreOrder.State.DONE, WrightsGameTestsOrders.order(camp).text().getString()))
                .thenExecute(() -> {
                    int iron = WrightsGameTestsOrders.chest(camp, camp.at.pos()).countItem(Items.RAW_IRON);
                    camp.check(iron == 4 && WrightsGameTestsOrders.left(camp) == WrightsGameTestsOrders.VEIN - 4 && camp.player.getInventory().countItem(Items.RAW_IRON) == 0, "Iron in the chest: " + iron);
                    WrightsGameTestsOrders.over(camp);
                })
                .thenSucceed();
    }
}
