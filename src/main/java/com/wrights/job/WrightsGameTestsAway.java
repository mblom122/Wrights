package com.wrights.job;

import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.AssemblerPlaces;
import com.wrights.drone.AssemblyTransfers.Recall;
import com.wrights.drone.AssemblyTransfers.Send;
import com.wrights.drone.AssemblyTransfers.Stage;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.CraftDeliveries;
import com.wrights.drone.HangarOps;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.PlacedPortManage;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightActions;
import com.wrights.drone.WrightportOps;
import com.wrights.drone.WrightportPlaces;
import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.WrightportMenu;
import com.wrights.network.UpgradePayloads;
import com.wrights.platform.Chunks;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;

import static com.wrights.job.WrightsGameTestsAssembler.*;

/** A wright that is out on a job stays one wright, whatever is done to the port it came from. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsAway {
    private WrightsGameTestsAway() {
    }

    /** Two wrights in a port, of which the second is out on a job. */
    private static Swarm crew() {
        return Swarm.EMPTY.addUnit(Loadout.SCOUT, "Home").addUnit(Loadout.SCOUT, "Out");
    }

    /** Puts that wright on a job of the owner's. Its drone flies in the level, unless {@code flying} is false. */
    static BuildJob out(GameTestHelper helper, UUID owner, UUID unit, BlockPos home, boolean flying) {
        var level = helper.getLevel();
        BlockPos site = helper.absolutePos(new BlockPos(1, 1, 1));
        var job = BuildJob.shape(owner, UUID.randomUUID(), level.dimension(), site, site);
        job.setCrew(List.of(1), 1, 1, 1);
        job.setCrewUnits(List.of(unit));
        var hand = job.hands().getFirst();
        hand.homePort = home;
        if (flying) {
            var drone = new DroneEntity(ModEntities.DRONE.get(), level);
            drone.setPos(site.getX() + 0.5D, site.getY() + 1.0D, site.getZ() + 0.5D);
            drone.setHomePort(home);
            level.addFreshEntity(drone);
            hand.entityId = drone.getUUID();
        }
        SchematicLibrary.get(level.getServer()).addJob(job);
        return job;
    }

    static void end(GameTestHelper helper, BuildJob job) {
        var level = helper.getLevel();
        for (var hand : job.hands()) {
            if (hand.entityId != null && level.getEntity(hand.entityId) instanceof DroneEntity drone) {
                drone.discard();
            }
        }
        SchematicLibrary.get(level.getServer()).removeJob(job);
        level.getEntitiesOfClass(ItemEntity.class, new AABB(job.min()).inflate(6.0D)).forEach(ItemEntity::discard);
    }

    private static int wrights(ItemStack stack) {
        return stack.is(ModItems.WRIGHT.get()) ? stack.getCount() : Swarm.from(stack).units().size() * stack.getCount();
    }

    /**
     * Keeps the land just round the test area loaded. The area itself is three blocks wide, and what stands beside it can be in the
     * next chunk, which otherwise only wakes when another test happens to lie there. Not let go again, as other tests may stand there.
     */
    static void keepAwake(GameTestHelper helper) {
        var low = Chunks.at(helper.absolutePos(new BlockPos(-2, 1, -2)));
        var high = Chunks.at(helper.absolutePos(new BlockPos(6, 1, 6)));
        net.minecraft.world.level.ChunkPos.rangeClosed(low, high).forEach(chunk -> helper.getLevel().setChunkForced(Chunks.x(chunk), Chunks.z(chunk), true));
    }

    /** Starts when a thing that is dropped here can be found again. In a chunk that is not all up yet it is there, but no search finds it. */
    static void whenDropsAreSeen(GameTestHelper helper, Runnable test) {
        var level = helper.getLevel();
        keepAwake(helper);
        helper.startSequence().thenWaitUntil(() -> {
            for (BlockPos corner : List.of(new BlockPos(-2, 1, -2), new BlockPos(6, 1, -2), new BlockPos(-2, 1, 6), new BlockPos(6, 1, 6), new BlockPos(1, 1, 1))) {
                var at = helper.absolutePos(corner).getCenter();
                var item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(net.minecraft.world.item.Items.STICK));
                level.addFreshEntity(item);
                boolean seen = level.getEntitiesOfClass(ItemEntity.class, item.getBoundingBox()).contains(item);
                item.discard();
                helper.assertTrue(seen, "The area is not ready");
            }
        }).thenExecute(test);
    }

    /** How many wrights there are in all: in the player's inventory, in the port there, and on the ground. A copy may have lost its name. */
    private static int copies(GameTestHelper helper, ServerPlayer player, BlockPos port) {
        int count = Players.items(player.getInventory()).stream().mapToInt(WrightsGameTestsAway::wrights).sum();
        if (helper.getLevel().getBlockEntity(port) instanceof WrightportBlockEntity there) {
            count += there.swarm().units().size();
        }
        return count + helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(port).inflate(6.0D)).stream().mapToInt(item -> wrights(item.getItem())).sum();
    }

    private static void menu(ServerPlayer player, BlockPos pos, java.util.function.Consumer<WrightportMenu> body) {
        var before = player.containerMenu;
        var menu = new WrightportMenu(1, player.getInventory(), pos);
        player.containerMenu = menu;
        try {
            body.accept(menu);
        } finally {
            player.containerMenu = before;
        }
    }

    /** Every way to take a wright out or away, from all three screens. */
    @GameTest(template = "test_empty")
    public static void aWrightThatIsOutStaysInItsBay(GameTestHelper helper) {
        var player = login(helper);
        try {
            research(helper, player);
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            BlockPos pos = port.getBlockPos();
            String dimension = Ids.of(helper.getLevel().dimension()).toString();
            BiConsumer<Integer, Integer> hangar = (action, unit) -> menu(player, pos, menu -> WrightportOps.apply(player, menu, action, unit));
            BiConsumer<Integer, Integer> list = (action, unit) -> PlacedPortManage.edit(player, dimension, pos, action, unit);
            int[][] edits = {{HangarOps.TAKE, 1}, {HangarOps.REMOVE, 1}, {HangarOps.UP, 1}, {HangarOps.SEND, 1}, {HangarOps.EXTRACT, HangarOps.ONE}, {HangarOps.EXTRACT, HangarOps.ALL}};
            StringBuilder wrong = new StringBuilder();
            for (int[] edit : edits) {
                for (String way : List.of("hangar", "list", "personal")) {
                    player.getInventory().clearContent();
                    Swarm swarm = crew();
                    UUID out = swarm.units().get(1).id();
                    boolean personal = way.equals("personal");
                    BuildJob job = out(helper, player.getUUID(), out, personal ? null : pos, true);
                    Swarm after;
                    if (personal) {
                        ItemStack stack = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
                        Swarm.write(stack, swarm);
                        player.getInventory().setItem(8, stack);
                        var spot = WrightportPlaces.list(player).getFirst();
                        HangarOps.editPort(player, spot.kind(), spot.index(), edit[0], edit[1]);
                        after = Swarm.from(player.getInventory().getItem(8));
                    } else {
                        port.setSwarm(swarm);
                        (way.equals("hangar") ? hangar : list).accept(edit[0], edit[1]);
                        after = port.swarm();
                        port.setSwarm(Swarm.EMPTY);
                    }
                    if (!after.contains(out) || edit[0] == HangarOps.UP && !after.equals(swarm)) {
                        wrong.append(way).append(" action ").append(edit[0]).append('/').append(edit[1]).append("; ");
                    }
                    end(helper, job);
                }
            }
            helper.assertTrue(wrong.isEmpty() && assembler.orders().isEmpty(), "Out, and taken by: " + wrong);
        } finally {
            logout(player);
        }
        helper.succeed();
    }

    /** Taking many leaves the ones that are out, and gives the others. */
    @GameTest(template = "test_empty")
    public static void takingAllTakesThoseAtHome(GameTestHelper helper) {
        var player = login(helper);
        try {
            var port = port(helper, player);
            port.setSwarm(crew());
            UUID out = port.swarm().units().get(1).id();
            BuildJob job = out(helper, player.getUUID(), out, port.getBlockPos(), true);
            menu(player, port.getBlockPos(), menu -> WrightportOps.apply(player, menu, HangarOps.EXTRACT, HangarOps.ALL));
            int got = player.getInventory().countItem(ModItems.WRIGHT.get());
            int left = port.swarm().units().size();
            end(helper, job);
            helper.assertTrue(got == 1 && left == 1 && port.swarm().contains(out), "Got " + got + ", left " + left);
        } finally {
            logout(player);
        }
        helper.succeed();
    }

    /** Somebody else in the hangar, also while the owner has logged out. */
    @GameTest(template = "test_empty")
    public static void aVisitorCannotTakeAWrightThatIsOut(GameTestHelper helper) {
        var owner = fake(helper);
        var visitor = fake(helper);
        var port = port(helper, owner);
        port.setSwarm(crew());
        UUID out = port.swarm().units().get(1).id();
        BuildJob job = out(helper, owner.getUUID(), out, port.getBlockPos(), true);
        menu(visitor, port.getBlockPos(), menu -> WrightportOps.apply(visitor, menu, HangarOps.TAKE, 1));
        boolean one = port.swarm().contains(out);
        menu(visitor, port.getBlockPos(), menu -> WrightportOps.batch(visitor, menu, HangarOps.TAKE_MARKED, 0, new int[] {1}));
        boolean marked = port.swarm().contains(out);
        end(helper, job);
        helper.assertTrue(one && marked, "A visitor took it: " + one + " " + marked);
        helper.succeed();
    }

    /** Taken out while it was at home between two trips, and then the port is broken: the job has no claim on it any more. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aTakenWrightDoesNotComeBackWhenThePortBreaks(GameTestHelper helper) {
        whenDropsAreSeen(helper, () -> aTakenWrightDoesNotComeBackWhenThePortBreaksNow(helper));
    }

    private static void aTakenWrightDoesNotComeBackWhenThePortBreaksNow(GameTestHelper helper) {
        var player = login(helper);
        try {
            for (boolean online : new boolean[] {true, false}) {
                player.getInventory().clearContent();
                var port = port(helper, player);
                port.setSwarm(crew());
                BlockPos pos = port.getBlockPos();
                BuildJob job = out(helper, player.getUUID(), port.swarm().units().get(1).id(), pos, false);
                menu(player, pos, menu -> WrightportOps.apply(player, menu, HangarOps.TAKE, 1));
                int taken = copies(helper, player, pos);
                helper.getLevel().destroyBlock(pos, true, player);
                DroneFleet.shelterLost(helper.getLevel(), online ? player : null, SchematicLibrary.get(helper.getLevel().getServer()), job);
                int after = copies(helper, player, pos);
                end(helper, job);
                helper.assertTrue(taken == 2 && after == 2, "Of 2, with one taken " + taken + ", after the port broke " + after + (online ? "" : ", owner away"));
            }
        } finally {
            logout(player);
        }
        helper.succeed();
    }

    /** The port is broken while the wright is out: the port item leaves it behind, and it comes back once. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aBrokenPortGivesTheWrightBackOnce(GameTestHelper helper) {
        whenDropsAreSeen(helper, () -> aBrokenPortGivesTheWrightBackOnceNow(helper));
    }

    private static void aBrokenPortGivesTheWrightBackOnceNow(GameTestHelper helper) {
        var player = login(helper);
        try {
            for (boolean online : new boolean[] {true, false}) {
                player.getInventory().clearContent();
                var port = port(helper, player);
                port.setSwarm(crew());
                BlockPos pos = port.getBlockPos();
                BuildJob job = out(helper, player.getUUID(), port.swarm().units().get(1).id(), pos, true);
                helper.getLevel().destroyBlock(pos, true, player);
                int broken = copies(helper, player, pos);
                for (int i = 0; i < 3; i++) {
                    DroneFleet.shelterLost(helper.getLevel(), online ? player : null, SchematicLibrary.get(helper.getLevel().getServer()), job);
                }
                int after = copies(helper, player, pos);
                end(helper, job);
                helper.assertTrue(broken == 1 && after == 2, "Of 2, in the port item " + broken + ", in the end " + after + (online ? "" : ", owner away"));
            }
        } finally {
            logout(player);
        }
        helper.succeed();
    }

    /** The personal port is put in a chest or dropped while its wright is out. The port still holds it, so it is not given out again. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aStowedPersonalPortKeepsItsWright(GameTestHelper helper) {
        whenDropsAreSeen(helper, () -> aStowedPersonalPortKeepsItsWrightNow(helper));
    }

    private static void aStowedPersonalPortKeepsItsWrightNow(GameTestHelper helper) {
        var player = login(helper);
        try {
            var other = port(helper, player);
            ItemStack stowed = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(stowed, crew());
            BuildJob job = out(helper, player.getUUID(), Swarm.from(stowed).units().get(1).id(), null, true);
            for (int i = 0; i < 3; i++) {
                DroneFleet.shelterLost(helper.getLevel(), player, SchematicLibrary.get(helper.getLevel().getServer()), job);
            }
            for (var hand : job.hands()) {
                if (hand.entityId != null && helper.getLevel().getEntity(hand.entityId) instanceof DroneEntity drone) {
                    drone.recoverIfStranded();
                }
            }
            int more = copies(helper, player, other.getBlockPos());
            end(helper, job);
            helper.assertTrue(more == 0, "The stowed port holds it, and there are " + more + " more");
        } finally {
            logout(player);
        }
        helper.succeed();
    }

    /** Sent to an assembler over and over: it is there once. */
    @GameTest(template = "test_empty")
    public static void aWrightIsSentOnce(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            port.setSwarm(crew());
            var home = home(helper, player, port);
            UUID id = port.swarm().units().get(1).id();
            helper.assertTrue(AssemblyTransfers.send(player, home, id) == Send.SENT, "Not sent");
            helper.assertTrue(AssemblyTransfers.send(player, home, id) != Send.SENT && assembler.orders().size() == 1 && !port.swarm().contains(id), "Sent twice");
        });
    }

    /** The personal port is moved from its slot to the bag while its wright is out: it lands in another port, once, with its name. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aPersonalPortInTheBagGivesTheWrightOnce(GameTestHelper helper) {
        whenDropsAreSeen(helper, () -> aPersonalPortInTheBagGivesTheWrightOnceNow(helper));
    }

    private static void aPersonalPortInTheBagGivesTheWrightOnceNow(GameTestHelper helper) {
        var player = login(helper);
        try {
            var other = port(helper, player);
            ItemStack bag = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(bag, crew());
            player.getInventory().setItem(20, bag);
            BuildJob job = out(helper, player.getUUID(), Swarm.from(bag).units().get(1).id(), null, false);
            for (int i = 0; i < 3; i++) {
                DroneFleet.shelterLost(helper.getLevel(), player, SchematicLibrary.get(helper.getLevel().getServer()), job);
            }
            int all = copies(helper, player, other.getBlockPos());
            var there = other.swarm().units();
            end(helper, job);
            helper.assertTrue(all == 2 && there.size() == 1 && there.getFirst().name().equals("Out"), "Of 2 there are " + all + ", docked " + there);
        } finally {
            logout(player);
        }
        helper.succeed();
    }

    /** Called back while it waits in line and while it is worked on: the same wright is home, and nothing is used. */
    @GameTest(template = "test_empty")
    public static void aWrightIsCalledBack(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            Swarm before = crew();
            port.setSwarm(before);
            var home = home(helper, player, port);
            UUID first = before.units().get(0).id();
            UUID second = before.units().get(1).id();
            helper.assertTrue(AssemblyTransfers.away(player, home).equals(new AssemblyTransfers.AwayList(List.of(), false)), "Away before any was sent");
            AssemblyTransfers.send(player, home, first);
            AssemblyTransfers.send(player, home, second);
            for (PartSlot part : PartSlot.values()) {
                assembler.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(part, 2), new ItemStack(part.item(2), 4));
            }
            for (int i = 0; i < 100; i++) {
                assembler.energy().receiveEnergy(Integer.MAX_VALUE, false);
            }
            var parts = stock(assembler);
            int energy = assembler.energy().getEnergyStored();
            run(assembler, 50);
            var away = AssemblyTransfers.away(player, home).wrights();
            helper.assertTrue(away.size() == 2 && away.get(0).id().equals(first) && away.get(0).stage() == Stage.WORKING && away.get(0).ticksLeft() > 0
                    && away.get(0).target() == 2 && away.get(1).id().equals(second) && away.get(1).stage() == Stage.QUEUED && away.get(1).ticksLeft() == 0, "The list: " + away);
            helper.assertTrue(assembler.energy().getEnergyStored() < energy && !stock(assembler).equals(parts), "It has not begun");

            var stranger = fake(helper);
            var theirs = CraftDeliveries.Hangar.placed(stranger.getUUID(), home.dimension(), home.pos());
            helper.assertTrue(AssemblyTransfers.recall(stranger, theirs, first) == Recall.NOT_FOUND && AssemblyTransfers.recall(stranger, home, first) == Recall.NOT_FOUND
                    && AssemblyTransfers.away(stranger, home).wrights().isEmpty(), "A stranger called it back");
            var elsewhere = CraftDeliveries.Hangar.placed(player.getUUID(), home.dimension(), home.pos().above(9));
            helper.assertTrue(AssemblyTransfers.recall(player, elsewhere, first) == Recall.NOT_FOUND, "Called back from another port");

            helper.assertTrue(AssemblyTransfers.recall(player, home, second) == Recall.RECALLED && AssemblyTransfers.recall(player, home, first) == Recall.RECALLED, "Not called back");
            helper.assertTrue(port.swarm().units().size() == 2 && port.swarm().units().containsAll(before.units()), "Not the same ones: " + port.swarm().units());
            helper.assertTrue(assembler.energy().getEnergyStored() == energy && stock(assembler).equals(parts), "Something was used");
            helper.assertTrue(assembler.orders().isEmpty() && assembler.job() == null && AssemblyTransfers.recall(player, home, first) == Recall.NOT_FOUND
                    && port.swarm().units().size() == 2, "Called back twice");
        });
    }

    /** Built, it can not be called back. With its port full it waits, and is shown as the new one it is. */
    @GameTest(template = "test_empty")
    public static void aBuiltWrightIsNotCalledBack(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            port.setSwarm(crew());
            var home = home(helper, player, port);
            UUID id = port.swarm().units().get(1).id();
            AssemblyTransfers.send(player, home, id);
            for (PartSlot part : PartSlot.values()) {
                assembler.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(part, 2), new ItemStack(part.item(2), 4));
            }
            for (int i = 0; i < 100; i++) {
                assembler.energy().receiveEnergy(Integer.MAX_VALUE, false);
            }
            for (int i = 0; i < 4000 && assembler.mode() != AdvancedAssemblerBlockEntity.Mode.LEAVING; i++) {
                run(assembler, 1);
            }
            var leaving = AssemblyTransfers.away(player, home).wrights().getFirst();
            helper.assertTrue(leaving.stage() == Stage.LEAVING && leaving.target() == 0 && WrightItem.parts(leaving.wright()).chassis() == 2
                    && AssemblyTransfers.recall(player, home, id) == Recall.TOO_LATE, "While leaving: " + leaving);
            Swarm full = port.swarm();
            while (full.room() > 0) {
                full = full.addUnit(Loadout.SCOUT, "");
            }
            port.setSwarm(full);
            run(assembler, 60);
            var waiting = AssemblyTransfers.away(player, home).wrights().getFirst();
            helper.assertTrue(waiting.id().equals(id) && waiting.stage() == Stage.WAITING_FOR_PORT && AssemblyTransfers.recall(player, home, id) == Recall.TOO_LATE,
                    "While waiting: " + waiting);
        });
    }

    /** The personal port has been moved since: its wright is shown in the one the player carries, and comes back to it. */
    @GameTest(template = "test_empty")
    public static void aMovedPersonalPortStillCallsBack(GameTestHelper helper) {
        online(helper, player -> {
            assembler(helper, player);
            ItemStack stack = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(stack, crew());
            player.getInventory().setItem(8, stack);
            var before = WrightportPlaces.list(player).getFirst();
            UUID id = Swarm.from(stack).units().get(1).id();
            AssemblyTransfers.send(player, CraftDeliveries.Hangar.personal(player.getUUID(), before.kind(), before.index()), id);
            player.getInventory().setItem(20, player.getInventory().getItem(8));
            player.getInventory().setItem(8, ItemStack.EMPTY);
            var now = WrightportPlaces.list(player).getFirst();
            var home = CraftDeliveries.Hangar.personal(player.getUUID(), now.kind(), now.index());
            helper.assertTrue(AssemblyTransfers.away(player, home).wrights().size() == 1 && AssemblyTransfers.recall(player, home, id) == Recall.RECALLED
                    && Swarm.from(player.getInventory().getItem(20)).contains(id), "It did not come back to the port where it is now");
        });
    }

    /** An assembler in a chunk that is not loaded may have the wright, and the player is told so. */
    @GameTest(template = "test_empty")
    public static void anAssemblerThatIsNotLoadedIsTold(GameTestHelper helper) {
        online(helper, player -> {
            var home = home(helper, player, port(helper, player));
            var level = helper.getLevel();
            var far = GlobalPos.of(level.dimension(), new BlockPos(20000000, 64, 20000000));
            AssemblerPlaces.get(level.getServer()).remember(player.getUUID(), far);
            var away = AssemblyTransfers.away(player, home);
            var answer = AssemblyTransfers.recall(player, home, UUID.randomUUID());
            AssemblerPlaces.get(level.getServer()).forget(far);
            helper.assertTrue(away.incomplete() && answer == Recall.NOT_LOADED, "Not told: " + away + " " + answer);
        });
    }

    /** What is sent between the port's screen and the server arrives as it was. */
    @GameTest(template = "test_empty")
    public static void theAwayListSurvivesTheNetwork(GameTestHelper helper) {
        var owner = UUID.randomUUID();
        for (var home : List.of(CraftDeliveries.Hangar.placed(owner, helper.getLevel().dimension(), new BlockPos(-5, 70, 9)), CraftDeliveries.Hangar.personal(owner, 2, 4))) {
            var list = new AssemblyTransfers.AwayList(List.of(new AssemblyTransfers.Away(UUID.randomUUID(), WrightItem.stack(Loadout.SCOUT, "Out", 1), 2, Stage.WORKING, 77)), true);
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
            UpgradePayloads.AwayAnswer.STREAM_CODEC.encode(buf, new UpgradePayloads.AwayAnswer(home, list));
            var got = UpgradePayloads.AwayAnswer.STREAM_CODEC.decode(buf);
            var sent = list.wrights().getFirst();
            var back = got.list().wrights().getFirst();
            helper.assertTrue(buf.readableBytes() == 0 && got.home().equals(home) && got.list().incomplete() && ItemStack.matches(sent.wright(), back.wright())
                    && back.id().equals(sent.id()) && back.stage() == sent.stage() && back.ticksLeft() == 77 && back.target() == 2, "Got " + got);
        }
        helper.succeed();
    }

    /** Bays move while a screen is open. By its id the right wright is reached all the same, in all three ways, or none is. */
    @GameTest(template = "test_empty")
    public static void clicksReachTheWrightTheyWereOn(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            var placed = home(helper, player, port);
            for (String way : List.of("hangar", "list", "personal")) {
                boolean personal = way.equals("personal");
                player.getInventory().clearContent();
                Swarm swarm = Swarm.EMPTY.addUnit(Loadout.SCOUT, "A").addUnit(Loadout.SCOUT, "B").addUnit(Loadout.SCOUT, "C").addUnit(Loadout.SCOUT, "D").addUnit(Loadout.SCOUT, "E");
                List<UUID> ids = swarm.units().stream().map(Swarm.Unit::id).toList();
                port.setSwarm(personal ? Swarm.EMPTY : swarm);
                if (personal) {
                    ItemStack stack = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
                    Swarm.write(stack, swarm);
                    player.getInventory().setItem(8, stack);
                }
                var spot = personal ? WrightportPlaces.list(player).getFirst() : null;
                var home = personal ? CraftDeliveries.Hangar.personal(player.getUUID(), spot.kind(), spot.index()) : placed;
                java.util.function.Supplier<Swarm> now = () -> personal ? Swarm.from(player.getInventory().getItem(8)) : port.swarm();
                java.util.function.Consumer<Runnable> in = body -> {
                    if (way.equals("hangar")) {
                        menu(player, port.getBlockPos(), menu -> body.run());
                    } else {
                        body.run();
                    }
                };
                in.accept(() -> {
                    helper.assertTrue(WrightActions.act(player, home, ids.get(0), HangarOps.TAKE) && !WrightActions.act(player, home, ids.get(0), HangarOps.TAKE)
                            && names(now.get()).equals("BCDE") && player.getInventory().countItem(ModItems.WRIGHT.get()) == 1, way + ", taken: " + names(now.get()));
                    helper.assertTrue(WrightActions.act(player, home, ids.get(2), HangarOps.UP) && names(now.get()).equals("CBDE")
                            && WrightActions.act(player, home, ids.get(2), HangarOps.DOWN) && names(now.get()).equals("BCDE"), way + ", moved: " + names(now.get()));
                    helper.assertTrue(WrightActions.rename(player, home, ids.get(3), "X") && names(now.get()).equals("BCXE")
                            && !WrightActions.rename(player, home, ids.get(0), "Y") && names(now.get()).equals("BCXE"), way + ", renamed: " + names(now.get()));
                    helper.assertTrue(WrightActions.act(player, home, ids.get(1), HangarOps.SEND) && assembler.orders().size() == 1 && assembler.orders().getFirst().id().equals(ids.get(1))
                            && !WrightActions.act(player, home, ids.get(1), HangarOps.SEND) && names(now.get()).equals("CXE"), way + ", sent: " + names(now.get()));
                    helper.assertTrue(!WrightActions.act(player, home, ids.get(2), HangarOps.EXTRACT) && names(now.get()).equals("CXE"), way + ", an action that is not on one wright");
                    helper.assertTrue(WrightActions.takeMarked(player, home, List.of(ids.get(0), ids.get(3), ids.get(2))) && names(now.get()).equals("E")
                            && !WrightActions.takeMarked(player, home, List.of(ids.get(0), ids.get(3))) && names(now.get()).equals("E"), way + ", marked: " + names(now.get()));
                });
                assembler.orders().stream().toList().forEach(order -> assembler.cancel(order.id()));
            }
        });
    }

    /** By id, too, a wright that is out stays, and nobody reaches into a port that is not theirs without its hangar open. */
    @GameTest(template = "test_empty")
    public static void clicksByIdFollowTheSameRules(GameTestHelper helper) {
        online(helper, player -> {
            var port = port(helper, player);
            port.setSwarm(crew());
            var home = home(helper, player, port);
            UUID first = port.swarm().units().get(0).id();
            UUID out = port.swarm().units().get(1).id();
            BuildJob job = out(helper, player.getUUID(), out, port.getBlockPos(), true);
            WrightActions.act(player, home, out, HangarOps.TAKE);
            WrightActions.takeMarked(player, home, List.of(out));
            WrightActions.rename(player, home, out, "Y");
            var after = names(port.swarm());
            end(helper, job);
            helper.assertTrue(after.equals("HomeOut"), "Changed while out: " + after);
            var stranger = fake(helper);
            helper.assertTrue(!WrightActions.act(stranger, home.of(stranger.getUUID()), first, HangarOps.TAKE) && port.swarm().contains(first), "A stranger took it");
        });
    }

    /** Two players look into the same hangar and click on the same wright: one gets it, and the other's click hits no other. */
    @GameTest(template = "test_empty")
    public static void twoPlayersInOneHangarGetOneWrightEach(GameTestHelper helper) {
        var owner = fake(helper);
        var visitor = fake(helper);
        var port = port(helper, owner);
        Swarm swarm = Swarm.EMPTY.addUnit(Loadout.SCOUT, "A").addUnit(Loadout.SCOUT, "B").addUnit(Loadout.SCOUT, "C");
        port.setSwarm(swarm);
        UUID first = swarm.units().get(0).id();
        UUID last = swarm.units().get(2).id();
        var his = home(helper, owner, port);
        boolean[] got = new boolean[4];
        menu(owner, port.getBlockPos(), one -> menu(visitor, port.getBlockPos(), two -> {
            got[0] = WrightActions.act(owner, his, first, HangarOps.TAKE);
            got[1] = WrightActions.act(visitor, his.of(visitor.getUUID()), first, HangarOps.TAKE);
            got[2] = WrightActions.act(visitor, his.of(visitor.getUUID()), last, HangarOps.TAKE);
            got[3] = WrightActions.takeMarked(owner, his, List.of(first, last));
        }));
        helper.assertTrue(got[0] && !got[1] && got[2] && !got[3] && names(port.swarm()).equals("B"),
                "Clicks " + java.util.Arrays.toString(got) + ", left " + names(port.swarm()));
        helper.assertTrue(owner.getInventory().countItem(ModItems.WRIGHT.get()) == 1 && visitor.getInventory().countItem(ModItems.WRIGHT.get()) == 1, "They did not get one each");
        helper.succeed();
    }

    /** With no room in the inventory a wright that is taken out is still there: in its bay or on the ground, and only once. */
    @GameTest(template = "test_empty")
    public static void aFullInventoryLosesNoWright(GameTestHelper helper) {
        online(helper, player -> {
            var port = port(helper, player);
            for (boolean marked : new boolean[] {false, true}) {
                Swarm swarm = Swarm.EMPTY.addUnit(Loadout.SCOUT, "A").addUnit(Loadout.SCOUT, "B");
                port.setSwarm(swarm);
                for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                    player.getInventory().setItem(i, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
                }
                var home = home(helper, player, port);
                var ids = swarm.units().stream().map(Swarm.Unit::id).toList();
                menu(player, port.getBlockPos(), menu -> {
                    if (marked) {
                        WrightActions.takeMarked(player, home, ids);
                    } else {
                        WrightActions.act(player, home, ids.getFirst(), HangarOps.TAKE);
                    }
                });
                int all = copies(helper, player, port.getBlockPos());
                helper.assertTrue(all == 2, "Of 2 wrights " + all + " are left, marked " + marked);
                helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(port.getBlockPos()).inflate(6.0D))
                        .forEach(ItemEntity::discard);
            }
        });
    }

    private static String names(Swarm swarm) {
        return swarm.units().stream().map(Swarm.Unit::name).collect(java.util.stream.Collectors.joining());
    }

    private static List<Integer> stock(AdvancedAssemblerBlockEntity assembler) {
        return java.util.stream.IntStream.range(0, assembler.stock().getSlots()).mapToObj(slot -> assembler.stock().getStackInSlot(slot).getCount()).toList();
    }
}
